package com.arisgear.flight;

import com.arisgear.item.ArisArmorItem;
import com.arisgear.network.ArisStateSyncPayload;
import com.arisgear.registry.ModItems;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative flight energy & dual-mode avatar state controller.
 *
 * Flight duration spec:
 * - Boots:       +5s  (100 ticks)
 * - Leggings:    +10s (200 ticks)
 * - Chestplate:  +30s (600 ticks)
 * - Helmet:      +0s  (0 ticks; full-set controller)
 * - Full 4/4:    60s  (1200 ticks = 1 full minute!)
 */
public final class ArisFlightController {
    private static final float VANILLA_FLY_SPEED = 0.05F;
    private static final float PARTIAL_FLY_SPEED = 0.058F;
    private static final float FULL_SET_FLY_SPEED = 0.072F;

    private static final class ServerState {
        int energyTicks = 0;
        int lastMaxTicks = 0;
        boolean grantedMayfly = false;
        int safeFallTicks = 0;
        boolean arisAvatarMode = false;
        boolean steveBootsVisible = true;
        int syncCooldown = 0;
        boolean lastFlying = false;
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
        // Helmet alone adds +0s
        return ticks;
    }

    private static ServerState stateOf(Player p) {
        return STATES.computeIfAbsent(p.getUUID(), id -> new ServerState());
    }

    public static void toggleAvatarMode(ServerPlayer player) {
        ServerState st = stateOf(player);
        st.arisAvatarMode = !st.arisAvatarMode;
        player.displayClientMessage(
                Component.translatable(st.arisAvatarMode ? "message.aris_gear.mode_aris" : "message.aris_gear.mode_steve"),
                true
        );
        syncToTracking(player, st, computeMaxFlightTicks(player), hasFullSet(player));
    }

    public static void setAvatarMode(ServerPlayer player, boolean arisMode) {
        ServerState st = stateOf(player);
        st.arisAvatarMode = arisMode;
        player.displayClientMessage(
                Component.translatable(st.arisAvatarMode ? "message.aris_gear.mode_aris" : "message.aris_gear.mode_steve"),
                true
        );
        syncToTracking(player, st, computeMaxFlightTicks(player), hasFullSet(player));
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
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerState st = stateOf(player);
        if (st.safeFallTicks > 0) {
            st.safeFallTicks--;
        }

        int maxTicks = computeMaxFlightTicks(player);
        boolean fullSet = hasFullSet(player);
        boolean creativeOrSpec = player.isCreative() || player.isSpectator();
        boolean dirty = false;

        // When equipping armor on ground (or increasing max cap on ground), grant initial charge immediately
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

        boolean isFlying = player.getAbilities().flying && maxTicks > 0;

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
                        float targetSpeed = fullSet ? FULL_SET_FLY_SPEED : PARTIAL_FLY_SPEED;
                        if (Math.abs(player.getAbilities().getFlyingSpeed() - targetSpeed) > 1e-4F) {
                            player.getAbilities().setFlyingSpeed(targetSpeed);
                            player.onUpdateAbilities();
                        }
                        dirty = true;
                    }
                    if (st.energyTicks <= 0) {
                        // Flight time depleted: turn off smoothly and provide brief safe glide
                        player.getAbilities().flying = false;
                        player.getAbilities().mayfly = false;
                        player.getAbilities().setFlyingSpeed(VANILLA_FLY_SPEED);
                        player.onUpdateAbilities();
                        st.grantedMayfly = false;
                        st.safeFallTicks = 100;
                        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, false, false, true));
                        isFlying = false;
                        dirty = true;
                    }
                } else {
                    // Recharge on ground or in water
                    if ((player.onGround() || player.isInWater()) && st.energyTicks < maxTicks) {
                        int rechargeRate = Math.max(2, maxTicks / 100);
                        st.energyTicks = Math.min(maxTicks, st.energyTicks + rechargeRate);
                        dirty = true;
                    }
                    boolean shouldAllowFly = st.energyTicks > 0;
                    if (shouldAllowFly && !player.getAbilities().mayfly) {
                        player.getAbilities().mayfly = true;
                        player.getAbilities().setFlyingSpeed(fullSet ? FULL_SET_FLY_SPEED : PARTIAL_FLY_SPEED);
                        player.onUpdateAbilities();
                        st.grantedMayfly = true;
                    } else if (!shouldAllowFly && st.grantedMayfly) {
                        player.getAbilities().mayfly = false;
                        player.getAbilities().flying = false;
                        player.getAbilities().setFlyingSpeed(VANILLA_FLY_SPEED);
                        player.onUpdateAbilities();
                        st.grantedMayfly = false;
                    }
                }
            } else if (st.grantedMayfly) {
                // Armor removed: revoke mod-granted flight cleanly
                boolean wasFlyingMidAir = player.getAbilities().flying;
                player.getAbilities().flying = false;
                player.getAbilities().mayfly = false;
                player.getAbilities().setFlyingSpeed(VANILLA_FLY_SPEED);
                player.onUpdateAbilities();
                st.grantedMayfly = false;
                if (wasFlyingMidAir) {
                    st.safeFallTicks = 100;
                    player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, false, false, true));
                }
                dirty = true;
            }
        }

        if (isFlying != st.lastFlying) {
            st.lastFlying = isFlying;
            dirty = true;
        }

        if (dirty || --st.syncCooldown <= 0) {
            st.syncCooldown = isFlying ? 1 : 10;
            syncToTracking(player, st, maxTicks, fullSet);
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
            PacketDistributor.sendToPlayer(viewer, makePayload(tracked, st, maxTicks, hasFullSet(tracked)));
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
                    ctx.getSource().sendSuccess(() -> Component.literal("§b[临战爱丽丝武装] §f已发放全套四件装备 + 电磁炮！"), false);
                    return 1;
                }))
                .then(Commands.literal("mode")
                        .then(Commands.literal("aris").executes(ctx -> {
                            setAvatarMode(ctx.getSource().getPlayerOrException(), true);
                            return 1;
                        }))
                        .then(Commands.literal("steve").executes(ctx -> {
                            setAvatarMode(ctx.getSource().getPlayerOrException(), false);
                            return 1;
                        })))
                .then(Commands.literal("boots")
                        .then(Commands.literal("on").executes(ctx -> {
                            setSteveBootsVisible(ctx.getSource().getPlayerOrException(), true);
                            return 1;
                        }))
                        .then(Commands.literal("off").executes(ctx -> {
                            setSteveBootsVisible(ctx.getSource().getPlayerOrException(), false);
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
        boolean flying = player.getAbilities().flying && maxTicks > 0;
        return new ArisStateSyncPayload(
                player.getId(),
                st.energyTicks,
                maxTicks,
                flying,
                fullSet,
                st.arisAvatarMode,
                st.steveBootsVisible
        );
    }

    private static void syncToTracking(ServerPlayer player, ServerState st, int maxTicks, boolean fullSet) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, makePayload(player, st, maxTicks, fullSet));
    }
}
