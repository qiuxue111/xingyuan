package com.modaoqianren.core;

import com.modaoqianren.entity.ThousandBladesEntity;
import com.modaoqianren.item.ModaoQianrenItem;
import com.modaoqianren.network.BladeStateSyncPayload;
import com.modaoqianren.registry.ModEntities;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side combat coordinator for Thousand Demon Daggers (魔刀千刃):
 * - Manages Tier 3 LMB -> RMB combo prime window (16 ticks / 0.8s)
 * - Spawns & tracks each player's active ThousandBladesEntity controller
 * - Syncs visual blade_state (full / shattered) to all tracking clients
 * - Provides 24m / 60m smart target filtering (prioritizing hostile monsters)
 */
public final class ModaoCombatEngine {
    private static final long COMBO_WINDOW_TICKS = 24L;
    private static final long STAGE1_DEBOUNCE_NANOS = 140_000_000L;     // 0.14s anti-double-trigger guard (NO cooldown!)
    private static final long STAGE1_FAST_CHAIN_NANOS = 780_000_000L;   // Brisk beat-to-beat follow-up within 0.78s triggers Fast 1.38x tempo!
    private static final long STAGE1_COMBO_RESET_NANOS = 1_650_000_000L;// Pause cleanly up to 1.65s to continue Beat 2/3, or stop longer to reset to Beat 1!
    private static final long STAGE3_COOLDOWN_TICKS = 160L; // 8s in survival; 0s in creative

    private static final Map<UUID, Long> COMBO_PRIME_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> ULT_CHARGING = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> STAGE1_LAST_CAST_NANOS = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> STAGE1_COMBO_STEP = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ULT_COOLDOWN_UNTIL = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> ACTIVE_SWARM_IDS = new ConcurrentHashMap<>();

    private ModaoCombatEngine() {
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        COMBO_PRIME_UNTIL.remove(id);
        ULT_CHARGING.remove(id);
        STAGE1_LAST_CAST_NANOS.remove(id);
        STAGE1_COMBO_STEP.remove(id);
        ULT_COOLDOWN_UNTIL.remove(id);
        ACTIVE_SWARM_IDS.remove(id);
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer observer)
                || !(event.getTarget() instanceof ServerPlayer owner)) {
            return;
        }
        // New observers need the current blade state even if they missed the cast packet.
        ThousandBladesEntity active = getActiveSwarm(owner.serverLevel(), owner);
        if (active != null) {
            PacketDistributor.sendToPlayer(observer, new BladeStateSyncPayload(owner.getId(),
                    ModaoClientState.STATE_SHATTERED, active.getMode(), active.getPhase(), active.getId()));
        } else {
            PacketDistributor.sendToPlayer(observer, new BladeStateSyncPayload(owner.getId(),
                    ModaoClientState.STATE_FULL, 0, 0, -1));
        }
    }

    public static void startUltimateKeyCharge(ServerPlayer player) {
        if (!(player.getMainHandItem().getItem() instanceof ModaoQianrenItem item) || item.getWeaponTier() < 3) {
            return;
        }
        if (getActiveSwarm(player.serverLevel(), player) != null) {
            return;
        }
        long now = player.level().getGameTime();
        COMBO_PRIME_UNTIL.put(player.getUUID(), now);
        ULT_CHARGING.put(player.getUUID(), Boolean.TRUE);
    }

    public static void cancelUltimateKeyCharge(ServerPlayer player) {
        COMBO_PRIME_UNTIL.remove(player.getUUID());
        ULT_CHARGING.remove(player.getUUID());
    }

    public static void releaseUltimateKeyCharge(ServerPlayer player) {
        UUID id = player.getUUID();
        Long startTick = COMBO_PRIME_UNTIL.remove(id);
        boolean was = Boolean.TRUE.equals(ULT_CHARGING.remove(id));
        if (!was || startTick == null) {
            return;
        }
        if (!(player.getMainHandItem().getItem() instanceof ModaoQianrenItem item) || item.getWeaponTier() < 3) {
            return;
        }
        long elapsed = player.level().getGameTime() - startTick;
        if (elapsed >= 9L) {
            triggerStage3Ultimate(player.serverLevel(), player);
        }
    }

    public static boolean isUltimateCharging(ServerPlayer player) {
        return Boolean.TRUE.equals(ULT_CHARGING.get(player.getUUID()));
    }

    public static boolean consumeUltimateCharge(ServerPlayer player) {
        return Boolean.TRUE.equals(ULT_CHARGING.remove(player.getUUID()));
    }

    public static ThousandBladesEntity getActiveSwarm(ServerLevel level, Player player) {
        Integer id = ACTIVE_SWARM_IDS.get(player.getUUID());
        if (id == null) {
            return null;
        }
        if (level.getEntity(id) instanceof ThousandBladesEntity swarm && swarm.isAlive()) {
            return swarm;
        }
        ACTIVE_SWARM_IDS.remove(player.getUUID());
        return null;
    }

    public static void clearActiveSwarm(ServerLevel level, UUID ownerId, int entityId) {
        if (ACTIVE_SWARM_IDS.remove(ownerId, entityId)) {
            Player player = level.getPlayerByUUID(ownerId);
            if (player != null) {
                syncBladeState(level, player, ModaoClientState.STATE_FULL, 0, 0);
            }
        }
    }

    public static void syncBladeState(ServerLevel level, Player player, int bladeState, int mode, int phase, int swarmEntityId) {
        BladeStateSyncPayload payload = new BladeStateSyncPayload(player.getId(), bladeState, mode, phase, swarmEntityId);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, payload);
    }

    public static void syncBladeState(ServerLevel level, Player player, int bladeState, int mode, int phase) {
        syncBladeState(level, player, bladeState, mode, phase, -1);
    }

    /**
     * Stage 1: Split 3-beat variable-speed diagonal whip-slash combo.
     * Each RMB click performs ONE independent beat (1 -> 2 -> 3 -> 1) so the player can cleanly stop
     * after any beat, or chain briskly (1.38x) / deliberately (1.00x) within the 1.65s combo window!
     */
    public static void triggerStage1Slash(ServerLevel level, ServerPlayer player, int tier) {
        ThousandBladesEntity existing = getActiveSwarm(level, player);
        if (existing != null) {
            if (existing.getMode() == ThousandBladesEntity.MODE_STAGE3_ULTIMATE) {
                return; // Never interrupt active Stage 3 Ultimate
            }
            if (existing.getMode() == ThousandBladesEntity.MODE_STAGE1_SLASH && !existing.isStage1ReadyToChain()) {
                return; // Current beat is still crossing screen — never cancel mid-slash or twitch!
            }
        }

        UUID playerId = player.getUUID();
        long nowNanos = System.nanoTime();
        long prevNanos = STAGE1_LAST_CAST_NANOS.getOrDefault(playerId, 0L);
        long elapsed = nowNanos - prevNanos;
        if (prevNanos != 0L && elapsed < STAGE1_DEBOUNCE_NANOS) {
            return;
        }

        int prevBeat = STAGE1_COMBO_STEP.getOrDefault(playerId, 0);
        boolean inComboWindow = (prevNanos != 0L && elapsed <= STAGE1_COMBO_RESET_NANOS);
        int nextBeat = (inComboWindow && prevBeat >= 1 && prevBeat < 3) ? (prevBeat + 1) : 1;

        boolean fastMode = (prevNanos != 0L && elapsed <= STAGE1_FAST_CHAIN_NANOS);
        float speedMult = fastMode ? 1.38F : 1.00F;
        boolean chainedDirectly = existing != null
                && existing.getMode() == ThousandBladesEntity.MODE_STAGE1_SLASH
                && existing.getStage1FloatAge() <= ThousandBladesEntity.getStage1RecallEnd(existing.getStage1Beat());
        boolean chainedFromPrev = chainedDirectly && (nextBeat > 1);

        STAGE1_LAST_CAST_NANOS.put(playerId, nowNanos);
        STAGE1_COMBO_STEP.put(playerId, nextBeat);

        ThousandBladesEntity swarm = new ThousandBladesEntity(ModEntities.THOUSAND_BLADES.get(), level);
        swarm.initStage1Beat(player, tier, speedMult, nextBeat, chainedFromPrev);
        level.addFreshEntity(swarm);
        // Register new active swarm BEFORE discarding/unlinking previous swarm so onRemovedFromLevel never resets STATE_SHATTERED!
        ACTIVE_SWARM_IDS.put(playerId, swarm.getId());
        if (existing != null) {
            if (existing.getMode() == ThousandBladesEntity.MODE_STAGE1_SLASH) {
                existing.discard();
            } else if (!existing.isRecalling()) {
                existing.interruptForFadeOut();
            }
        }
        syncBladeState(level, player, ModaoClientState.STATE_SHATTERED, ThousandBladesEntity.MODE_STAGE1_SLASH, 0, swarm.getId());

        if (!chainedFromPrev) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.15F, fastMode ? 1.55F : 1.35F);
        } else {
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.75F, fastMode ? 1.65F : 1.45F);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.85F, fastMode ? 1.45F : 1.25F);
    }

    /** Stage 2: Sustained hold Right-click -> maintain shattered swarm with continuous auto-homing. */
    public static void maintainStage2Homing(ServerLevel level, ServerPlayer player, int tier) {
        ThousandBladesEntity existing = getActiveSwarm(level, player);
        if (existing != null) {
            if (existing.getMode() == ThousandBladesEntity.MODE_STAGE3_ULTIMATE) {
                return;
            }
            if (existing.getMode() == ThousandBladesEntity.MODE_STAGE1_SLASH) {
                if (!existing.isStage1ReadyToChain()) {
                    return; // Wait until the active split slash finishes sweeping before entering Stage 2 hold.
                }
            } else {
                if (!existing.isRecalling()) {
                    existing.refreshStage2Hold();
                    return;
                }
                // An earlier cast may still be coasting. Leave its particles to finish fading.
            }
        }
        STAGE1_COMBO_STEP.remove(player.getUUID());
        ThousandBladesEntity swarm = new ThousandBladesEntity(ModEntities.THOUSAND_BLADES.get(), level);
        swarm.initSwarm(player, ThousandBladesEntity.MODE_STAGE2_HOMING, tier);
        level.addFreshEntity(swarm);
        ACTIVE_SWARM_IDS.put(player.getUUID(), swarm.getId());
        if (existing != null && existing.getMode() == ThousandBladesEntity.MODE_STAGE1_SLASH && !existing.isRecalling()) {
            existing.interruptForFadeOut();
        }
        syncBladeState(level, player, ModaoClientState.STATE_SHATTERED, ThousandBladesEntity.MODE_STAGE2_HOMING, 0, swarm.getId());

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.2F, 1.2F);
        player.swing(InteractionHand.MAIN_HAND, true);
    }

    public static void releaseStage2Homing(ServerLevel level, ServerPlayer player) {
        ThousandBladesEntity existing = getActiveSwarm(level, player);
        if (existing != null && existing.getMode() == ThousandBladesEntity.MODE_STAGE2_HOMING) {
            existing.beginRecall();
        }
    }

    /** Stage 2 LMB-while-holding-RMB: radially detonate straight-line shards outward, then snap back into formation! */
    public static void triggerStage2Burst(ServerPlayer player) {
        if (!player.isUsingItem() || player.getUsedItemHand() != InteractionHand.MAIN_HAND
                || !(player.getUseItem().getItem() instanceof ModaoQianrenItem item) || item.getWeaponTier() < 2) {
            return;
        }
        ServerLevel level = player.serverLevel();
        ThousandBladesEntity existing = getActiveSwarm(level, player);
        if (existing != null && existing.getMode() == ThousandBladesEntity.MODE_STAGE2_HOMING && !existing.isRecalling()) {
            existing.triggerStage2Burst(level, player);
        }
    }

    /** Stage 3 Ultimate (LMB -> RMB): Cone burst -> Self orbit -> 60m straight-line storm -> In-hand piece-by-piece reassembly. */
    public static boolean triggerStage3Ultimate(ServerLevel level, ServerPlayer player) {
        if (getActiveSwarm(level, player) != null) {
            return false;
        }
        long now = level.getGameTime();
        if (!player.isCreative()) {
            long readyAt = ULT_COOLDOWN_UNTIL.getOrDefault(player.getUUID(), 0L);
            if (now < readyAt) {
                return false;
            }
            ULT_COOLDOWN_UNTIL.put(player.getUUID(), now + STAGE3_COOLDOWN_TICKS);
        }

        STAGE1_COMBO_STEP.remove(player.getUUID());
        ThousandBladesEntity swarm = new ThousandBladesEntity(ModEntities.THOUSAND_BLADES.get(), level);
        swarm.initSwarm(player, ThousandBladesEntity.MODE_STAGE3_ULTIMATE, 3);
        level.addFreshEntity(swarm);
        ACTIVE_SWARM_IDS.put(player.getUUID(), swarm.getId());
        syncBladeState(level, player, ModaoClientState.STATE_SHATTERED, ThousandBladesEntity.MODE_STAGE3_ULTIMATE, 0, swarm.getId());

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.5F, 0.9F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.PLAYERS, 1.25F, 1.35F);
        player.swing(InteractionHand.MAIN_HAND, true);
        return true;
    }

    public static boolean isValidTarget(Player owner, LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity == owner || entity.isSpectator() || owner.isAlliedTo(entity)) {
            return false;
        }
        if (entity instanceof ArmorStand || entity instanceof AbstractVillager) {
            return false;
        }
        if (entity instanceof Player other && other.isCreative()) {
            return false;
        }
        if (entity instanceof OwnableEntity ownable && owner.getUUID().equals(ownable.getOwnerUUID())) {
            return false;
        }
        return true;
    }

    public static boolean isEnemyTarget(Player owner, LivingEntity entity) {
        return entity instanceof Enemy && isValidTarget(owner, entity);
    }

    /** Auto-target hostile mobs only, never nearby players, pets, villagers or livestock. */
    public static List<LivingEntity> findTargets(ServerLevel level, Player owner, double radius, int maxCount) {
        AABB box = owner.getBoundingBox().inflate(radius);
        Vec3 eye = owner.getEyePosition();
        List<LivingEntity> list = level.getEntitiesOfClass(LivingEntity.class, box,
                e -> isEnemyTarget(owner, e) && e.position().distanceToSqr(owner.position()) <= radius * radius);
        list.sort(Comparator.comparingDouble(e -> e.getEyePosition().distanceToSqr(eye)));
        if (list.size() > maxCount) {
            return list.subList(0, maxCount);
        }
        return list;
    }
}
