package com.arisgear.combat;

import com.arisgear.entity.ArisLaserBeamEntity;
import com.arisgear.item.ArisSupernovaRailgunItem;
import com.arisgear.network.ArisSupernovaSyncPayload;
import com.arisgear.network.ArisNetworking;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent;
import org.joml.Vector3f;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative 3-tier Sword of Light: Supernova combat, mobility, & invincible Blue Laser Barrier engine:
 * - Charging (Tier 2 RMB & Tier 3 Mouse5): 100% free movement & sprinting (no vanilla startUsingItem slowdown!).
 * - Releasing (Tier 2 Charged Laser & Tier 3 Ultimate 『光！啊！』):
 *   Player is rooted in place, immune to all combat damage & knockback, and wrapped in a full-body Blue Laser Barrier!
 * - Zero particles are ever spawned on the player's head; all effects anchor strictly at the weapon barrel muzzle.
 */
public final class ArisSupernovaCombat {
    public static final int TIER2_CHARGE_TICKS = 12;
    public static final int TIER3_ULT_CHARGE_TICKS = 20;

    public static final int BARRIER_TICKS_CHARGED = 26;
    public static final int BARRIER_TICKS_ULTIMATE = 72;
    public static final int ULT_ACTIVE_TICKS = BARRIER_TICKS_ULTIMATE + 16; // 88t = exact Ultimate beam end tick!
    public static final int ULT_RECHARGE_TICKS_T2 = 2000; // 100 seconds after Ultimate finishes
    public static final int ULT_RECHARGE_TICKS_T3 = 200;  // 10 seconds after Ultimate finishes
    public static final int MAX_ULT_CHARGE_PERCENT = 99_999;

    private static final double RANGE_T1 = 56.0;
    private static final double RANGE_T2 = 88.0;
    private static final double RANGE_T3 = 112.0;

    private static final int CD_NORMAL = 12;
    private static final int CD_CHARGED = 32;

    private record UltChargeSchedule(long rechargeStartTick, int rechargeDurationTicks) {
        long readyTick() {
            return rechargeStartTick + rechargeDurationTicks;
        }

        int activeRemaining(long now) {
            return now < rechargeStartTick ? (int) (rechargeStartTick - now) : 0;
        }

        int rechargeRemaining(long now) {
            if (now < rechargeStartTick) {
                return rechargeDurationTicks;
            }
            long rem = readyTick() - now;
            return rem > 0L ? (int) rem : 0;
        }

        boolean isReady(long now) {
            return now >= readyTick();
        }
    }

    private static final class FiringLockState {
        final long endTick;
        final int maxTicks;
        final int mode;
        final Vec3 anchorPos;
        long lastBlockSoundTick = -100L;

        FiringLockState(long endTick, int maxTicks, int mode, Vec3 anchorPos) {
            this.endTick = endTick;
            this.maxTicks = maxTicks;
            this.mode = mode;
            this.anchorPos = anchorPos;
        }
    }

    private static final Map<UUID, Long> T2_START_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ULT_START_TICK = new ConcurrentHashMap<>();
    private static final Map<UUID, UltChargeSchedule> T2_ULT_SCHEDULE = new ConcurrentHashMap<>();
    private static final Map<UUID, UltChargeSchedule> T3_ULT_SCHEDULE = new ConcurrentHashMap<>();
    private static final Map<UUID, FiringLockState> FIRING_LOCKS = new ConcurrentHashMap<>();

    private static final DustParticleOptions CYAN_SPARK = new DustParticleOptions(new Vector3f(0.22F, 0.92F, 1.00F), 1.35F);
    private static final DustParticleOptions WHITE_SPARK = new DustParticleOptions(new Vector3f(0.96F, 0.99F, 1.00F), 1.10F);

    private ArisSupernovaCombat() {
    }

    public static void clearPlayer(UUID uuid) {
        T2_START_TICK.remove(uuid);
        ULT_START_TICK.remove(uuid);
        T2_ULT_SCHEDULE.remove(uuid);
        T3_ULT_SCHEDULE.remove(uuid);
        FIRING_LOCKS.remove(uuid);
    }

    public static int getUltRechargeTicksForTier(int weaponTier) {
        return weaponTier >= 3 ? ULT_RECHARGE_TICKS_T3 : ULT_RECHARGE_TICKS_T2;
    }

    private static Map<UUID, UltChargeSchedule> scheduleMapForTier(int weaponTier) {
        return weaponTier >= 3 ? T3_ULT_SCHEDULE : T2_ULT_SCHEDULE;
    }

    public static boolean isUltimateReady(UUID uuid, int weaponTier, long now) {
        if (weaponTier < 2) {
            return false;
        }
        UltChargeSchedule sc = scheduleMapForTier(weaponTier).get(uuid);
        return sc == null || sc.isReady(now);
    }

    public static boolean isFiringBarrierActive(Player player) {
        if (player == null) {
            return false;
        }
        FiringLockState st = FIRING_LOCKS.get(player.getUUID());
        if (st == null) {
            return false;
        }
        return player.level().getGameTime() < st.endTick;
    }

    private static byte currentChargeTier(UUID uuid) {
        if (ULT_START_TICK.containsKey(uuid)) {
            return 3;
        }
        if (T2_START_TICK.containsKey(uuid)) {
            return 2;
        }
        return 0;
    }

    private static ArisSupernovaSyncPayload buildSyncPayload(ServerPlayer player) {
        long now = player.serverLevel().getGameTime();
        UUID uuid = player.getUUID();
        FiringLockState lock = FIRING_LOCKS.get(uuid);
        int rem = 0;
        int max = 0;
        byte mode = 0;
        if (lock != null && now < lock.endTick) {
            rem = (int) Math.max(1L, lock.endTick - now);
            max = lock.maxTicks;
            mode = (byte) lock.mode;
        }
        byte charge = currentChargeTier(uuid);
        UltChargeSchedule s2 = T2_ULT_SCHEDULE.get(uuid);
        UltChargeSchedule s3 = T3_ULT_SCHEDULE.get(uuid);
        int t2Act = s2 != null ? s2.activeRemaining(now) : 0;
        int t2Rec = s2 != null ? s2.rechargeRemaining(now) : 0;
        int t3Act = s3 != null ? s3.activeRemaining(now) : 0;
        int t3Rec = s3 != null ? s3.rechargeRemaining(now) : 0;
        return new ArisSupernovaSyncPayload(player.getId(), rem, max, mode, charge, t2Act, t2Rec, t3Act, t3Rec);
    }

    private static void broadcastSync(ServerPlayer player) {
        ArisNetworking.sendToPlayersTrackingEntityAndSelf(player, buildSyncPayload(player));
    }

    private static void activateFiringBarrier(ServerPlayer player, int durationTicks, int beamMode) {
        long now = player.serverLevel().getGameTime();
        Vec3 anchor = player.position();
        FIRING_LOCKS.put(player.getUUID(), new FiringLockState(now + durationTicks, durationTicks, beamMode, anchor));
        if (player.getAbilities().flying) {
            player.setDeltaMovement(Vec3.ZERO);
        } else {
            // Preserve downward gravity so player stays firmly grounded (never triggering airborne/jump pose!)
            Vec3 cur = player.getDeltaMovement();
            player.setDeltaMovement(0.0, Math.min(0.0, cur.y), 0.0);
        }
        player.setSprinting(false);
        player.fallDistance = 0.0F;
        player.hurtMarked = true;
        broadcastSync(player);
    }

    /**
     * Validates the client-reported 3D weapon muzzle coordinate (or falls back to the exact shoulder-barrel tip).
     * Never places the muzzle at the player's eye/head!
     */
    public static Vec3 resolveSafeWeaponMuzzle(ServerPlayer player, InteractionHand hand, Vec3 clientMuzzle) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
        if (right.lengthSqr() < 1e-4) {
            right = new Vec3(1.0, 0.0, 0.0);
        } else {
            right = right.normalize();
        }
        Vec3 up = right.cross(look).normalize();

        HumanoidArm arm = (hand == InteractionHand.MAIN_HAND) ? player.getMainArm() : player.getMainArm().getOpposite();
        double sideSign = (arm == HumanoidArm.RIGHT) ? 1.0 : -1.0;

        // Default hand-carried giant barrel tip (~1.85m ahead, hip-height offset to weapon side, never in front of face)
        Vec3 fallback = eye.add(look.scale(1.85)).add(right.scale(0.48 * sideSign)).add(up.scale(-0.58));
        if (clientMuzzle != null && Double.isFinite(clientMuzzle.x) && Double.isFinite(clientMuzzle.y) && Double.isFinite(clientMuzzle.z)) {
            if (clientMuzzle.distanceToSqr(eye) <= 4.5 * 4.5 && clientMuzzle.distanceToSqr(eye) >= 0.45 * 0.45) {
                return clientMuzzle;
            }
        }
        return fallback;
    }

    public static Vec3 resolveAimTarget(Level level, ServerPlayer player, double maxRange) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        Vec3 farEnd = eye.add(look.scale(maxRange));
        HitResult blockHit = level.clip(new ClipContext(
                eye, farEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
        ));
        double dist = blockHit.getType() == HitResult.Type.MISS ? maxRange : eye.distanceTo(blockHit.getLocation());
        return eye.add(look.scale(Math.max(6.0, dist)));
    }

    // =========================================================================
    // Tier 1/2/3 Normal Right-Click Laser
    // =========================================================================
    public static void fireNormalLaser(ServerPlayer player, InteractionHand hand, Vec3 clientMuzzle) {
        if (isFiringBarrierActive(player)) {
            return;
        }
        T2_START_TICK.remove(player.getUUID());
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof ArisSupernovaRailgunItem item)) {
            broadcastSync(player);
            return;
        }
        if (player.getCooldowns().isOnCooldown(item)) {
            broadcastSync(player);
            return;
        }
        player.getCooldowns().addCooldown(item, CD_NORMAL);

        ServerLevel level = player.serverLevel();
        Vec3 muzzle = resolveSafeWeaponMuzzle(player, hand, clientMuzzle);
        Vec3 target = resolveAimTarget(level, player, RANGE_T1);

        float dmg = 16.0F + item.getWeaponTier() * 3.0F;
        damageBeamCorridor(level, player, muzzle, target, 0.90, dmg, 0.65);

        ArisLaserBeamEntity beam = ArisLaserBeamEntity.create(
                level, player, muzzle, target, ArisLaserBeamEntity.MODE_NORMAL, 10, 0.0F, 0.90);
        level.addFreshEntity(beam);

        spawnImpactParticles(level, target, 12);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.85F, 1.75F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 0.65F, 1.55F);

        if (!player.getAbilities().instabuild) {
            stack.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
        }
        broadcastSync(player);
    }

    // =========================================================================
    // Tier 1/2/3 Charged Right-Click Super Laser (4x+ Massive Beam + Invincible Blue Barrier!)
    // =========================================================================
    public static void startTier2Charge(ServerPlayer player, InteractionHand hand) {
        if (isFiringBarrierActive(player)) {
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof ArisSupernovaRailgunItem item) || item.getWeaponTier() < 1) {
            return;
        }
        if (player.getCooldowns().isOnCooldown(item)) {
            return;
        }
        T2_START_TICK.put(player.getUUID(), player.serverLevel().getGameTime());
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.48F, 1.38F);
        broadcastSync(player);
    }

    public static void cancelTier2Charge(ServerPlayer player) {
        if (T2_START_TICK.remove(player.getUUID()) != null) {
            broadcastSync(player);
        }
    }

    public static void fireChargedLaser(ServerPlayer player, InteractionHand hand, Vec3 clientMuzzle) {
        if (isFiringBarrierActive(player)) {
            return;
        }
        T2_START_TICK.remove(player.getUUID());
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof ArisSupernovaRailgunItem item) || item.getWeaponTier() < 1) {
            broadcastSync(player);
            return;
        }
        if (player.getCooldowns().isOnCooldown(item)) {
            broadcastSync(player);
            return;
        }
        player.getCooldowns().addCooldown(item, CD_CHARGED);

        ServerLevel level = player.serverLevel();
        Vec3 muzzle = resolveSafeWeaponMuzzle(player, hand, clientMuzzle);
        Vec3 target = resolveAimTarget(level, player, RANGE_T2);

        // Colossal 4x+ Charged beam piercing hitbox (radius = 4.6 blocks) + sustained pulses during 28-tick blast!
        float dmg = item.getWeaponTier() >= 3 ? 58.0F : (item.getWeaponTier() == 2 ? 48.0F : 38.0F);
        damageBeamCorridor(level, player, muzzle, target, 4.6, dmg, 1.45);

        ArisLaserBeamEntity beam = ArisLaserBeamEntity.create(
                level, player, hand, muzzle, target, ArisLaserBeamEntity.MODE_CHARGED, 28, 14.0F, 4.6, RANGE_T2);
        level.addFreshEntity(beam);

        // Root player & engage full-body invincible Blue Laser Barrier during release!
        activateFiringBarrier(player, BARRIER_TICKS_CHARGED, ArisLaserBeamEntity.MODE_CHARGED);

        spawnImpactParticles(level, target, 36);
        level.sendParticles(ParticleTypes.SONIC_BOOM, target.x, target.y, target.z, 2, 0.8, 0.8, 0.8, 0.0);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.05F, 1.20F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.10F, 1.45F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.85F, 1.15F);

        if (!player.getAbilities().instabuild) {
            stack.hurtAndBreak(3, player, p -> p.broadcastBreakEvent(hand));
        }
    }

    // =========================================================================
    // Tier 2 / Tier 3 Mouse5 Ultimate: 『光！啊！』 (999999% Charge Engine: T2=100s, T3=10s post-Ultimate!)
    // =========================================================================
    public static void startUltimateCharge(ServerPlayer player) {
        if (isFiringBarrierActive(player)) {
            return;
        }
        ItemStack main = player.getMainHandItem();
        if (!(main.getItem() instanceof ArisSupernovaRailgunItem item) || item.getWeaponTier() < 2) {
            return;
        }
        long now = player.serverLevel().getGameTime();
        if (!isUltimateReady(player.getUUID(), item.getWeaponTier(), now)) {
            broadcastSync(player);
            return;
        }
        T2_START_TICK.remove(player.getUUID());
        ULT_START_TICK.put(player.getUUID(), now);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 0.95F, 1.65F);
        broadcastSync(player);
    }

    public static void cancelUltimateCharge(ServerPlayer player) {
        if (ULT_START_TICK.remove(player.getUUID()) != null) {
            broadcastSync(player);
        }
    }

    public static void releaseUltimate(ServerPlayer player, Vec3 clientMuzzle) {
        if (isFiringBarrierActive(player)) {
            return;
        }
        Long start = ULT_START_TICK.remove(player.getUUID());
        if (start == null) {
            broadcastSync(player);
            return;
        }
        ItemStack main = player.getMainHandItem();
        if (!(main.getItem() instanceof ArisSupernovaRailgunItem item) || item.getWeaponTier() < 2) {
            broadcastSync(player);
            return;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        long elapsed = now - start;
        if (elapsed < TIER3_ULT_CHARGE_TICKS - 2) {
            broadcastSync(player);
            return;
        }
        int weaponTier = item.getWeaponTier();
        if (!isUltimateReady(player.getUUID(), weaponTier, now)) {
            broadcastSync(player);
            return;
        }
        // Start post-Ultimate recharge schedule: stays 0% during ULT_ACTIVE_TICKS (88t), then counts T2=100s / T3=10s!
        int rechargeTicks = getUltRechargeTicksForTier(weaponTier);
        scheduleMapForTier(weaponTier).put(player.getUUID(), new UltChargeSchedule(now + ULT_ACTIVE_TICKS, rechargeTicks));

        Vec3 muzzle = resolveSafeWeaponMuzzle(player, InteractionHand.MAIN_HAND, clientMuzzle);
        Vec3 aimDir = player.getLookAngle().normalize();

        // Launch 1000m ground-refracting / sky-piercing Ultimate 『光！啊！』 with 15s post-Ultimate ground fade!
        ArisUltimateBeamManager.launchUltimate(level, player, muzzle, aimDir);

        // Root player & engage full-body invincible Blue Laser Barrier for the full main blast!
        activateFiringBarrier(player, BARRIER_TICKS_ULTIMATE, ArisLaserBeamEntity.MODE_ULTIMATE);

        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.45F, 0.80F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 0.78F, 1.45F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.15F, 1.65F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.20F, 0.75F);

        if (!player.getAbilities().instabuild) {
            main.hurtAndBreak(8, player, p -> p.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        }
    }

    // =========================================================================
    // Server Event Handlers: Immobile Firing Lock & Full Barrier Invincibility
    // =========================================================================
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        UUID uuid = player.getUUID();
        long now = player.serverLevel().getGameTime();

        // Keep post-Ultimate 999999% recharge timers cleanly synced & chime upon reaching 999999% READY!
        boolean completedAny = false;
        boolean hasAnySchedule = false;
        UltChargeSchedule s2 = T2_ULT_SCHEDULE.get(uuid);
        if (s2 != null) {
            if (s2.isReady(now)) {
                T2_ULT_SCHEDULE.remove(uuid);
                completedAny = true;
            } else {
                hasAnySchedule = true;
            }
        }
        UltChargeSchedule s3 = T3_ULT_SCHEDULE.get(uuid);
        if (s3 != null) {
            if (s3.isReady(now)) {
                T3_ULT_SCHEDULE.remove(uuid);
                completedAny = true;
            } else {
                hasAnySchedule = true;
            }
        }
        if (completedAny) {
            player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.58F, 1.92F);
            broadcastSync(player);
        } else if (hasAnySchedule && (now % 20L == 0L)) {
            broadcastSync(player);
        }

        FiringLockState st = FIRING_LOCKS.get(uuid);
        if (st == null) {
            return;
        }
        if (now >= st.endTick || !player.isAlive()) {
            FIRING_LOCKS.remove(uuid);
            player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.45F, 1.65F);
            broadcastSync(player);
            return;
        }

        player.setSprinting(false);
        player.fallDistance = 0.0F;
        if (player.getAbilities().flying) {
            // Mid-air flight firing: lock clean 3D hover in place
            player.setDeltaMovement(Vec3.ZERO);
            double dist2 = player.position().distanceToSqr(st.anchorPos);
            if (dist2 > 0.45 * 0.45) {
                player.connection.teleport(st.anchorPos.x, st.anchorPos.y, st.anchorPos.z, player.getYRot(), player.getXRot());
            } else if (dist2 > 0.0009) {
                player.setPos(st.anchorPos.x, st.anchorPos.y, st.anchorPos.z);
            }
            player.hurtMarked = true;
        } else {
            // Grounded / non-flying firing: lock ONLY horizontal X/Z and preserve downward gravity so player.onGround()
            // stays 100% TRUE (never clearing verticalCollisionBelow or putting YSM into an airborne/jump state!)
            Vec3 cur = player.getDeltaMovement();
            if (Math.abs(cur.x) > 1.0E-4 || Math.abs(cur.z) > 1.0E-4 || cur.y > 0.0) {
                player.setDeltaMovement(0.0, Math.min(0.0, cur.y), 0.0);
                player.hurtMarked = true;
            }
            double dx = player.getX() - st.anchorPos.x;
            double dz = player.getZ() - st.anchorPos.z;
            double hDist2 = dx * dx + dz * dz;
            if (hDist2 > 0.45 * 0.45) {
                player.connection.teleport(st.anchorPos.x, player.getY(), st.anchorPos.z, player.getYRot(), player.getXRot());
            } else if (hDist2 > 0.0016) {
                player.setPos(st.anchorPos.x, player.getY(), st.anchorPos.z);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingIncomingDamage(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getSource().is(DamageTypes.GENERIC_KILL)) {
            return;
        }
        FiringLockState st = FIRING_LOCKS.get(player.getUUID());
        if (st == null || player.serverLevel().getGameTime() >= st.endTick) {
            return;
        }
        // Full invincibility inside the Blue Laser Barrier!
        event.setCanceled(true);
        long now = player.serverLevel().getGameTime();
        if (now - st.lastBlockSoundTick >= 4L) {
            st.lastBlockSoundTick = now;
            player.serverLevel().playSound(null, player.getX(), player.getY() + 1.0, player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.72F, 1.85F);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingKnockBack(LivingKnockBackEvent event) {
        if (event.getEntity() instanceof Player player && isFiringBarrierActive(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer tracked && event.getEntity() instanceof ServerPlayer viewer) {
            ArisSupernovaSyncPayload payload = buildSyncPayload(tracked);
            if (payload.barrierRemainingTicks() > 0 || payload.chargeTier() > 0) {
                ArisNetworking.sendToPlayer(viewer, payload);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            ArisNetworking.sendToPlayer(sp, buildSyncPayload(sp));
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        clearPlayer(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            clearPlayer(sp.getUUID());
            broadcastSync(sp);
        }
    }

    private static void damageBeamCorridor(
            ServerLevel level, ServerPlayer player, Vec3 start, Vec3 end,
            double radius, float damage, double knockback
    ) {
        Vec3 dir = end.subtract(start);
        double len = dir.length();
        Vec3 unit = len > 1e-4 ? dir.scale(1.0 / len) : player.getLookAngle().normalize();
        AABB box = new AABB(start, end).inflate(radius + 1.5);
        List<Entity> candidates = level.getEntities(player, box,
                e -> !e.isSpectator() && e.isPickable() && e instanceof LivingEntity && e != player);
        for (Entity entity : candidates) {
            if (!(entity instanceof LivingEntity living)) continue;
            AABB hitBox = living.getBoundingBox().inflate(radius);
            if (hitBox.clip(start, end).isPresent() || hitBox.contains(start) || hitBox.contains(end)) {
                living.invulnerableTime = 0;
                living.hurt(player.damageSources().playerAttack(player), damage);
                living.push(unit.x * knockback, 0.28 + knockback * 0.12, unit.z * knockback);
            }
        }
    }

    private static void spawnImpactParticles(ServerLevel level, Vec3 end, int count) {
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, count, 0.75, 0.75, 0.75, 0.20);
        level.sendParticles(CYAN_SPARK, end.x, end.y, end.z, Math.max(10, count / 2), 0.65, 0.65, 0.65, 0.02);
        level.sendParticles(WHITE_SPARK, end.x, end.y, end.z, Math.max(8, count / 3), 0.35, 0.35, 0.35, 0.02);
    }
}
