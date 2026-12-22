package com.arisgear.flight;

import com.arisgear.compat.ArisYsmBridge;
import com.arisgear.compat.ArisYsmMorphController;
import com.arisgear.item.ArisArmorItem;
import com.arisgear.network.ArisStateSyncPayload;
import com.arisgear.network.ArisNetworking;
import com.arisgear.registry.ModItems;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative flight energy, real-time 4-stage flight speed ramp, and floating gear state controller.
 *
 * Flight duration spec:
 * - Boots:       +5s  (100 ticks)  -> Max Speed Stage I   (12..20 m/s)
 * - Leggings:    +10s (200 ticks)  -> Max Speed Stage II  (30 m/s at 11s)
 * - Chestplate:  +30s (600 ticks)  -> Max Speed Stage III (100 m/s at 16s)
 * - Helmet:      +0s  (0 ticks; full-set resonance trigger)
 * - Full 4/4:    60s  (1200 ticks) -> Max Speed Stage IV OVERDRIVE (200 m/s at 20s!)
 *
 * Real-Time Progressive Acceleration Spec (exact 1:1 flight time, 20 ticks/s):
 * - 0s  .. 11s (  0 .. 220 ticks): Stage I   (12 -> 20 m/s calm takeoff & climb)
 * - 11s .. 16s (220 .. 320 ticks): Stage II  (30.0 m/s cruise)
 * - 16s .. 20s (320 .. 400 ticks): Stage III (100.0 m/s high-speed jet)
 * - >= 20s     (>= 400 ticks):     Stage IV  (200.0 m/s OVERDRIVE max speed!)
 */
public final class ArisFlightController {
    private static final float VANILLA_FLY_SPEED = 0.05F;

    /** Exact MC 1.21.1 steady-state blocks/sec per 1.0 Player#getFlyingSpeed(): 20 * 0.98 / (1 - 0.91). */
    public static final float BLOCKS_PER_SEC_PER_FLY_SPEED = 217.7778F;

    // Exact stage shift thresholds (real-time ticks at 20 ticks/sec)
    public static final int STAGE2_TICKS = 11 * 20; // 11s -> Stage II
    public static final int STAGE3_TICKS = 16 * 20; // 16s -> Stage III
    public static final int STAGE4_TICKS = 20 * 20; // 20s -> Stage IV MAX

    // Exact target speeds in true blocks/sec (m/s)
    public static final float SPEED_STAGE1_START_MS = 12.0F;
    public static final float SPEED_STAGE1_END_MS = 20.0F;
    public static final float SPEED_STAGE2_MS = 30.0F;
    public static final float SPEED_STAGE3_MS = 100.0F;
    public static final float SPEED_STAGE4_MS = 200.0F;

    private static final float SPEED_TAKEOFF_VERT = 0.052F;

    private static final class ServerState {
        int energyTicks = 0;
        int lastMaxTicks = 0;
        boolean grantedMayfly = false;
        boolean modifiedFlySpeed = false;
        int safeFallTicks = 0;
        boolean steveBootsVisible = true;
        int syncCooldown = 0;
        boolean lastFlying = false;

        // Real-time 4-stage acceleration state
        float accelTicks = 0.0F;                      // 0 .. 400 ticks (0s .. 20s)
        float currentSpeedMs = SPEED_STAGE1_START_MS; // smooth slewed target speed (12 .. 200 m/s)
        float boostCharge = 0.0F;                     // 0.00 .. 1.00 (0.25 per stage)
        int speedStage = 0;                           // 0 = idle, 1..4 = active flight stage
        int coastGraceTicks = 0;                      // 0.75s grace so F5 switches & sharp turns never lose momentum!
        int lastSentBoostPct = -1;
        int lastSentStage = -1;
        int lastSentSpeedDeci = -1;
        double lastX = Double.NaN;
        double lastY = Double.NaN;
        double lastZ = Double.NaN;
        double prevMoveSpeed = 0.0;
    }

    private static final Map<UUID, ServerState> STATES = new ConcurrentHashMap<>();

    private ArisFlightController() {
    }

    public static boolean hasHead(Player p) {
        return p.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof ArisArmorItem;
    }

    public static boolean hasChest(Player p) {
        return p.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ArisArmorItem;
    }

    public static boolean hasLegs(Player p) {
        return p.getItemBySlot(EquipmentSlot.LEGS).getItem() instanceof ArisArmorItem;
    }

    public static boolean hasFeet(Player p) {
        return p.getItemBySlot(EquipmentSlot.FEET).getItem() instanceof ArisArmorItem;
    }

    public static boolean hasFullSet(Player p) {
        return hasHead(p) && hasChest(p) && hasLegs(p) && hasFeet(p);
    }

    public static boolean hasAnyArmor(Player p) {
        return hasHead(p) || hasChest(p) || hasLegs(p) || hasFeet(p);
    }

    public static int computeMaxFlightTicks(Player player) {
        boolean head = hasHead(player);
        boolean chest = hasChest(player);
        boolean legs = hasLegs(player);
        boolean feet = hasFeet(player);
        if (head && chest && legs && feet) {
            return 60 * 20; // Full set = 60 seconds (1200 ticks)
        }
        int ticks = 0;
        if (feet) ticks += 5 * 20;   // +5s
        if (legs) ticks += 10 * 20;  // +10s
        if (chest) ticks += 30 * 20; // +30s
        return ticks;
    }

    public static int computeMaxSpeedStage(Player player) {
        if (hasFullSet(player)) return 4;
        if (hasChest(player)) return 3;
        if (hasLegs(player)) return 2;
        if (hasFeet(player)) return 1;
        return 0;
    }

    /** Server-side live target horizontal speed in m/s (read by ArisPlayerFlightMixin). */
    public static float getLiveTargetSpeedMs(Player player) {
        ServerState st = STATES.get(player.getUUID());
        return st != null ? st.currentSpeedMs : SPEED_STAGE1_START_MS;
    }

    private static float maxAccelTicksForStage(int maxStage) {
        return switch (maxStage) {
            case 1 -> STAGE2_TICKS - 1.0F;
            case 2 -> STAGE3_TICKS - 1.0F;
            case 3 -> STAGE4_TICKS - 1.0F;
            default -> (float) STAGE4_TICKS;
        };
    }

    private static int stageFromAccelTicks(float accelTicks, int maxStage) {
        if (maxStage <= 0) return 0;
        int stage;
        if (accelTicks >= STAGE4_TICKS) {
            stage = 4;
        } else if (accelTicks >= STAGE3_TICKS) {
            stage = 3;
        } else if (accelTicks >= STAGE2_TICKS) {
            stage = 2;
        } else {
            stage = 1;
        }
        return Mth.clamp(stage, 1, maxStage);
    }

    private static float goalSpeedMsForState(float accelTicks, int stage) {
        return switch (stage) {
            case 4 -> SPEED_STAGE4_MS;
            case 3 -> SPEED_STAGE3_MS;
            case 2 -> SPEED_STAGE2_MS;
            default -> Mth.lerp(Mth.clamp(accelTicks / (float) STAGE2_TICKS, 0.0F, 1.0F),
                    SPEED_STAGE1_START_MS, SPEED_STAGE1_END_MS);
        };
    }

    private static float computeBoostCharge(float accelTicks, float currentSpeedMs) {
        if (accelTicks < STAGE2_TICKS) {
            return 0.25F * Mth.clamp(accelTicks / (float) STAGE2_TICKS, 0.0F, 1.0F);
        }
        if (accelTicks < STAGE3_TICKS) {
            return 0.25F + 0.25F * Mth.clamp((accelTicks - STAGE2_TICKS) / (float) (STAGE3_TICKS - STAGE2_TICKS), 0.0F, 1.0F);
        }
        if (accelTicks < STAGE4_TICKS) {
            return 0.50F + 0.25F * Mth.clamp((accelTicks - STAGE3_TICKS) / (float) (STAGE4_TICKS - STAGE3_TICKS), 0.0F, 1.0F);
        }
        float overdriveFill = Mth.clamp((currentSpeedMs - SPEED_STAGE3_MS) / (SPEED_STAGE4_MS - SPEED_STAGE3_MS), 0.0F, 1.0F);
        return 0.75F + 0.25F * overdriveFill;
    }

    private static ServerState stateOf(Player p) {
        return STATES.computeIfAbsent(p.getUUID(), id -> new ServerState());
    }

    public static void toggleSteveBootsVisible(ServerPlayer player) {
        ServerState st = stateOf(player);
        st.steveBootsVisible = !st.steveBootsVisible;
        player.displayClientMessage(
                Component.translatable(st.steveBootsVisible ? "message.aris_gear.steve_boots_on" : "message.aris_gear.steve_boots_off"),
                true
        );
        syncToTracking(player, st, computeMaxFlightTicks(player), hasFullSet(player));
    }

    public static void forceSync(ServerPlayer player) {
        if (player == null) {
            return;
        }
        ServerState st = stateOf(player);
        syncToTracking(player, st, computeMaxFlightTicks(player), hasFullSet(player));
    }

    public static void setSteveBootsVisible(ServerPlayer player, boolean visible) {
        ServerState st = stateOf(player);
        st.steveBootsVisible = visible;
        player.displayClientMessage(
                Component.translatable(st.steveBootsVisible ? "message.aris_gear.steve_boots_on" : "message.aris_gear.steve_boots_off"),
                true
        );
        syncToTracking(player, st, computeMaxFlightTicks(player), hasFullSet(player));
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        ServerState st = stateOf(player);
        if (st.safeFallTicks > 0) {
            st.safeFallTicks--;
        }

        double moveSpeed = 0.0;
        if (!Double.isNaN(st.lastX) && !Double.isNaN(st.lastZ)) {
            double dx = player.getX() - st.lastX;
            double dy = Double.isNaN(st.lastY) ? 0.0 : (player.getY() - st.lastY);
            double dz = player.getZ() - st.lastZ;
            moveSpeed = Math.sqrt(dx * dx + dz * dz + 0.30 * dy * dy);
        }
        st.lastX = player.getX();
        st.lastY = player.getY();
        st.lastZ = player.getZ();

        int maxTicks = computeMaxFlightTicks(player);
        int maxStage = computeMaxSpeedStage(player);
        boolean fullSet = hasFullSet(player);
        boolean creativeOrSpec = player.isCreative() || player.isSpectator();
        boolean dirty = false;

        if (maxTicks > st.lastMaxTicks && (player.onGround() || creativeOrSpec)) {
            st.energyTicks = Math.min(maxTicks, st.energyTicks + (maxTicks - st.lastMaxTicks));
            dirty = true;
        }
        if (st.energyTicks > maxTicks) {
            st.energyTicks = maxTicks;
            dirty = true;
        }
        if (maxTicks != st.lastMaxTicks) {
            st.lastMaxTicks = maxTicks;
            dirty = true;
        }

        boolean isFlying = player.getAbilities().flying && maxTicks > 0 && !player.isSpectator();

        if (creativeOrSpec) {
            if (maxTicks > 0) {
                st.energyTicks = maxTicks;
            }
            if (st.grantedMayfly) {
                st.grantedMayfly = false;
            }
        } else {
            if (maxTicks > 0) {
                if (player.getAbilities().flying) {
                    if (st.energyTicks > 0) {
                        st.energyTicks = Math.max(0, st.energyTicks - 1);
                        player.fallDistance = 0.0F;
                        st.safeFallTicks = 80;
                        dirty = true;
                    }
                    if (st.energyTicks <= 0) {
                        player.getAbilities().flying = false;
                        player.getAbilities().mayfly = false;
                        player.getAbilities().setFlyingSpeed(VANILLA_FLY_SPEED);
                        player.onUpdateAbilities();
                        st.grantedMayfly = false;
                        st.modifiedFlySpeed = false;
                        st.safeFallTicks = 100;
                        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, false, false, true));
                        isFlying = false;
                        dirty = true;
                    }
                } else {
                    if ((player.onGround() || player.isInWater()) && st.energyTicks < maxTicks) {
                        int rechargeRate = Math.max(2, maxTicks / 100);
                        st.energyTicks = Math.min(maxTicks, st.energyTicks + rechargeRate);
                        dirty = true;
                    }
                    boolean shouldAllowFly = st.energyTicks > 0;
                    if (shouldAllowFly && !player.getAbilities().mayfly) {
                        player.getAbilities().mayfly = true;
                        player.getAbilities().setFlyingSpeed(SPEED_TAKEOFF_VERT);
                        player.onUpdateAbilities();
                        st.grantedMayfly = true;
                        st.modifiedFlySpeed = true;
                    } else if (!shouldAllowFly && st.grantedMayfly) {
                        player.getAbilities().mayfly = false;
                        player.getAbilities().flying = false;
                        player.getAbilities().setFlyingSpeed(VANILLA_FLY_SPEED);
                        player.onUpdateAbilities();
                        st.grantedMayfly = false;
                        st.modifiedFlySpeed = false;
                    }
                }
            } else if (st.grantedMayfly) {
                boolean wasFlyingMidAir = player.getAbilities().flying;
                player.getAbilities().flying = false;
                player.getAbilities().mayfly = false;
                player.getAbilities().setFlyingSpeed(VANILLA_FLY_SPEED);
                player.onUpdateAbilities();
                st.grantedMayfly = false;
                st.modifiedFlySpeed = false;
                if (wasFlyingMidAir) {
                    st.safeFallTicks = 100;
                    player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, false, false, true));
                }
                dirty = true;
            }
        }

        // Real-time 4-stage flight speed ramp:
        // Stage I (0-11s: 12->20 m/s) -> Stage II (11s: 30 m/s) -> Stage III (16s: 100 m/s) -> Stage IV (20s: 200 m/s!)
        if (isFlying && maxStage > 0) {
            float maxAccel = maxAccelTicksForStage(maxStage);
            // Detect coasting/braking instantly even at 200 m/s (air drag drops unpowered speed by 9%/tick!)
            boolean coastingDown = st.prevMoveSpeed > 0.35 && moveSpeed < st.prevMoveSpeed * 0.945;
            boolean activelyPushing = moveSpeed > 0.14 && !coastingDown;

            if (activelyPushing) {
                st.accelTicks = Math.min(maxAccel, st.accelTicks + 1.0F);
                st.coastGraceTicks = 15; // 0.75s grace so F5 switches & sharp turns never drop progress
            } else if (st.coastGraceTicks > 0) {
                st.coastGraceTicks--;
            } else {
                // Deliberately hovering/braking -> decay smoothly back to agile Stage I takeoff
                st.accelTicks = Math.max(0.0F, st.accelTicks - 4.0F);
            }

            int prevStage = st.speedStage;
            int newStage = stageFromAccelTicks(st.accelTicks, maxStage);
            st.speedStage = newStage;

            if (newStage > prevStage && prevStage >= 1) {
                playStageUpSound(player, newStage);
            }

            float goalMs = goalSpeedMsForState(st.accelTicks, newStage);
            if (st.currentSpeedMs < goalMs) {
                float stepUp = switch (newStage) {
                    case 4 -> 4.0F;   // 100 -> 200 m/s surge in ~1.25s
                    case 3 -> 3.2F;   // 30 -> 100 m/s surge in ~1.10s
                    case 2 -> 0.85F;  // 20 -> 30 m/s kick in ~0.60s
                    default -> 0.35F;
                };
                st.currentSpeedMs = Math.min(goalMs, st.currentSpeedMs + stepUp);
            } else if (st.currentSpeedMs > goalMs) {
                float stepDown = Math.max(2.5F, (st.currentSpeedMs - goalMs) * 0.18F);
                st.currentSpeedMs = Math.max(goalMs, st.currentSpeedMs - stepDown);
            }

            st.boostCharge = computeBoostCharge(st.accelTicks, st.currentSpeedMs);

            // Keep abilities.flyingSpeed calibrated for comfortable vertical Space/Shift climb/dive (up to ~36 m/s)
            // while ArisPlayerFlightMixin supplies exact horizontal velocity up to 200 m/s!
            float horizFly = st.currentSpeedMs / BLOCKS_PER_SEC_PER_FLY_SPEED;
            float vertFly = Mth.clamp(SPEED_TAKEOFF_VERT + (horizFly - 0.055F) * 0.22F, SPEED_TAKEOFF_VERT, 0.24F);
            if (Math.abs(player.getAbilities().getFlyingSpeed() - vertFly) > 0.005F || newStage != prevStage) {
                player.getAbilities().setFlyingSpeed(vertFly);
                player.onUpdateAbilities();
                st.modifiedFlySpeed = true;
            }
        } else {
            if (st.accelTicks > 0.0F || st.boostCharge > 0.0F || st.speedStage != 0 || Math.abs(st.currentSpeedMs - SPEED_STAGE1_START_MS) > 0.1F) {
                st.accelTicks = 0.0F;
                st.currentSpeedMs = SPEED_STAGE1_START_MS;
                st.boostCharge = 0.0F;
                st.speedStage = 0;
                st.coastGraceTicks = 0;
                dirty = true;
            }
            if (st.modifiedFlySpeed) {
                float restSpeed = (maxTicks > 0 && !creativeOrSpec) ? SPEED_TAKEOFF_VERT : VANILLA_FLY_SPEED;
                if (Math.abs(player.getAbilities().getFlyingSpeed() - restSpeed) > 1e-4F) {
                    player.getAbilities().setFlyingSpeed(restSpeed);
                    player.onUpdateAbilities();
                }
                if (maxTicks == 0 || creativeOrSpec) {
                    st.modifiedFlySpeed = false;
                }
            }
        }

        st.prevMoveSpeed = moveSpeed;

        int boostPct = Mth.clamp(Math.round(st.boostCharge * 100.0F), 0, 100);
        int speedDeci = Mth.clamp(Math.round(st.currentSpeedMs * 10.0F), 100, 2500);
        if (isFlying != st.lastFlying
                || st.speedStage != st.lastSentStage
                || Math.abs(boostPct - st.lastSentBoostPct) >= 1
                || Math.abs(speedDeci - st.lastSentSpeedDeci) >= 3) {
            st.lastFlying = isFlying;
            st.lastSentStage = st.speedStage;
            st.lastSentBoostPct = boostPct;
            st.lastSentSpeedDeci = speedDeci;
            dirty = true;
        }

        if (dirty || --st.syncCooldown <= 0) {
            st.syncCooldown = isFlying ? 1 : 10;
            syncToTracking(player, st, maxTicks, fullSet);
        }
    }

    private static void playStageUpSound(ServerPlayer player, int stage) {
        if (stage == 2) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.48F, 1.35F);
        } else if (stage == 3) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 0.42F, 1.55F);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.52F, 1.65F);
        } else if (stage >= 4) {
            // Stage IV OVERDRIVE (200 m/s): crisp supersonic Millennium afterburner chime!
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.58F, 1.85F);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 0.40F, 1.75F);
        }
    }

    @SubscribeEvent
    public static void onLivingFall(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerState st = STATES.get(player.getUUID());
            if (computeMaxFlightTicks(player) > 0 || (st != null && st.safeFallTicks > 0)) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer tracked && event.getEntity() instanceof ServerPlayer viewer) {
            ServerState st = stateOf(tracked);
            int maxTicks = computeMaxFlightTicks(tracked);
            ArisNetworking.sendToPlayer(viewer, makePayload(tracked, st, maxTicks, hasFullSet(tracked)));
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerState st = stateOf(player);
            int maxTicks = computeMaxFlightTicks(player);
            if (maxTicks > 0 && st.energyTicks == 0) {
                st.energyTicks = maxTicks;
            }
            syncToTracking(player, st, maxTicks, hasFullSet(player));
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        STATES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        d.register(Commands.literal("arisgear")
                .then(Commands.literal("kit").executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    p.getInventory().add(new ItemStack(ModItems.ARIS_HELMET.get()));
                    p.getInventory().add(new ItemStack(ModItems.ARIS_CHESTPLATE.get()));
                    p.getInventory().add(new ItemStack(ModItems.ARIS_LEGGINGS.get()));
                    p.getInventory().add(new ItemStack(ModItems.ARIS_BOOTS.get()));
                    p.getInventory().add(new ItemStack(ModItems.ARIS_RAILGUN.get()));
                    ctx.getSource().sendSuccess(() -> Component.literal("§b[临战爱丽丝武装] §f已发放全套四件浮游武装 + 光之剑电磁炮！"), false);
                    return 1;
                }))
                .then(Commands.literal("boots")
                        .then(Commands.literal("on").executes(ctx -> {
                            setSteveBootsVisible(ctx.getSource().getPlayerOrException(), true);
                            return 1;
                        }))
                        .then(Commands.literal("off").executes(ctx -> {
                            setSteveBootsVisible(ctx.getSource().getPlayerOrException(), false);
                            return 1;
                        })))
                .then(Commands.literal("morph")
                        .executes(ctx -> {
                            ArisYsmMorphController.toggleMorph(ctx.getSource().getPlayerOrException());
                            return 1;
                        })
                        .then(Commands.literal("on").executes(ctx -> {
                            ArisYsmMorphController.setMorph(ctx.getSource().getPlayerOrException(), true);
                            return 1;
                        }))
                        .then(Commands.literal("off").executes(ctx -> {
                            ArisYsmMorphController.setMorph(ctx.getSource().getPlayerOrException(), false);
                            return 1;
                        }))
                        .then(Commands.literal("reload").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            if (!ArisYsmBridge.isYsmLoaded()) {
                                p.displayClientMessage(Component.translatable("message.aris_gear.ysm_not_loaded"), false);
                                return 0;
                            }
                            ArisYsmBridge.triggerYsmReload(ctx.getSource().getServer(), true);
                            ctx.getSource().sendSuccess(() -> Component.translatable("message.aris_gear.ysm_reload_triggered"), false);
                            return 1;
                        })))
                .then(Commands.literal("refill").executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    ServerState st = stateOf(p);
                    int maxTicks = computeMaxFlightTicks(p);
                    st.energyTicks = maxTicks;
                    syncToTracking(p, st, maxTicks, hasFullSet(p));
                    ctx.getSource().sendSuccess(() -> Component.literal("§b[临战爱丽丝武装] §f推进能源已充满！"), false);
                    return 1;
                }))
        );
    }

    private static ArisStateSyncPayload makePayload(ServerPlayer player, ServerState st, int maxTicks, boolean fullSet) {
        boolean flying = player.getAbilities().flying && maxTicks > 0 && !player.isSpectator();
        int boostPct = Mth.clamp(Math.round(st.boostCharge * 100.0F), 0, 100);
        int speedDeci = Mth.clamp(Math.round(st.currentSpeedMs * 10.0F), 100, 2500);
        int accelInt = Mth.clamp(Math.round(st.accelTicks), 0, STAGE4_TICKS);
        return new ArisStateSyncPayload(
                player.getId(),
                st.energyTicks,
                maxTicks,
                flying,
                fullSet,
                st.steveBootsVisible,
                ArisYsmMorphController.isMorphed(player),
                flying ? st.speedStage : 0,
                flying ? boostPct : 0,
                flying ? speedDeci : Math.round(SPEED_STAGE1_START_MS * 10.0F),
                flying ? accelInt : 0
        );
    }

    private static void syncToTracking(ServerPlayer player, ServerState st, int maxTicks, boolean fullSet) {
        ArisNetworking.sendToPlayersTrackingEntityAndSelf(player, makePayload(player, st, maxTicks, fullSet));
    }
}
