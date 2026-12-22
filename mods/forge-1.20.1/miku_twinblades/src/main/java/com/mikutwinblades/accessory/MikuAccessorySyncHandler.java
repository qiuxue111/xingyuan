package com.mikutwinblades.accessory;

import com.mikutwinblades.accessory.MikuEquippedSlotResolver.EquippedInfo;
import com.mikutwinblades.core.MikuTwinCombatEngine;
import com.mikutwinblades.entity.MikuBoomerangBladeEntity;
import com.mikutwinblades.network.SyncAccessoryVisualPayload;
import com.mikutwinblades.registry.ModEntities;
import com.mikutwinblades.registry.ModParticles;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import com.mikutwinblades.network.ModNetworking;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side sync, lifecycle, and autonomous dual floating-blade monster auto-lock controller
 * driven by Curios / Accessories mod slots OR Vanilla Helmet slot (EquipmentSlot.HEAD)!
 */
public final class MikuAccessorySyncHandler {
    private static final class FunnelState {
        int rightBladeId = -1;
        int leftBladeId = -1;
        long rightReadyTick = 0L;
        long leftReadyTick = 0L;
        long lastLaunchTick = -40L;
        boolean nextLeft = false;
        boolean syncedActive = false;
        int syncedTier = 0;
        int syncedForm = 0;
    }

    private static final Map<UUID, FunnelState> FUNNELS = new ConcurrentHashMap<>();

    private MikuAccessorySyncHandler() {
    }

    private static FunnelState funnelOf(ServerPlayer player) {
        return FUNNELS.computeIfAbsent(player.getUUID(), k -> new FunnelState());
    }

    /** Strictly targets hostile monsters (Enemy) or mobs actively aggroed on the player — never harms passive animals! */
    public static boolean isAutoLockMonster(ServerPlayer owner, LivingEntity cand) {
        if (!MikuTwinCombatEngine.isValidHostileTarget(owner, cand)) {
            return false;
        }
        if (cand instanceof Enemy) {
            return true;
        }
        return cand instanceof Mob mob && mob.getTarget() == owner;
    }

    public static void broadcastPlayerVisuals(ServerPlayer player) {
        if (player == null) return;
        EquippedInfo info = MikuEquippedSlotResolver.inspect(player);
        FunnelState fs = funnelOf(player);
        fs.syncedActive = info.active();
        fs.syncedTier = info.highestTier();
        fs.syncedForm = info.weaponForm();

        boolean rightAir = info.active() && fs.rightBladeId >= 0;
        boolean leftAir = info.active() && fs.leftBladeId >= 0;

        ModNetworking.sendToPlayersTrackingEntityAndSelf(
                player, new SyncAccessoryVisualPayload(
                        player.getId(), info.active(), info.highestTier(), info.weaponForm(), rightAir, leftAir));
    }

    public static void onFloatingBladeReturned(ServerPlayer player, boolean isLeft, int entityId) {
        if (player == null) return;
        FunnelState fs = FUNNELS.get(player.getUUID());
        if (fs == null) return;
        long now = player.level().getGameTime();
        boolean changed = false;
        if (isLeft && (fs.leftBladeId == entityId || fs.leftBladeId >= 0)) {
            fs.leftBladeId = -1;
            fs.leftReadyTick = now + 8L;
            changed = true;
        } else if (!isLeft && (fs.rightBladeId == entityId || fs.rightBladeId >= 0)) {
            fs.rightBladeId = -1;
            fs.rightReadyTick = now + 8L;
            changed = true;
        }
        if (changed) {
            broadcastPlayerVisuals(player);
        }
    }

    @SubscribeEvent
    public static void onEquipmentChanged(LivingEquipmentChangeEvent event) {
        if (event.getSlot() == EquipmentSlot.HEAD && event.getEntity() instanceof ServerPlayer sp) {
            broadcastPlayerVisuals(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || player.level().isClientSide()) {
            return;
        }
        if (!(player.level() instanceof ServerLevel sl)) {
            return;
        }
        EquippedInfo info = MikuEquippedSlotResolver.inspect(player);
        FunnelState fs = funnelOf(player);
        boolean stateChanged = (fs.syncedActive != info.active())
                || (fs.syncedTier != info.highestTier())
                || (fs.syncedForm != info.weaponForm());

        int tier = info.highestTier();
        if (tier <= 0 || !player.isAlive() || player.isSpectator()) {
            boolean hadAirborne = (fs.rightBladeId >= 0 || fs.leftBladeId >= 0);
            if (hadAirborne) {
                fs.rightBladeId = -1;
                fs.leftBladeId = -1;
            }
            if (stateChanged || hadAirborne) {
                broadcastPlayerVisuals(player);
            }
            return;
        }

        long now = sl.getGameTime();
        boolean dirty = stateChanged;

        // Clean up any stale blade reference if entity discarded externally
        if (fs.rightBladeId >= 0 && !isBladeAlive(sl, fs.rightBladeId)) {
            fs.rightBladeId = -1;
            fs.rightReadyTick = now + 6L;
            dirty = true;
        }
        if (fs.leftBladeId >= 0 && !isBladeAlive(sl, fs.leftBladeId)) {
            fs.leftBladeId = -1;
            fs.leftReadyTick = now + 6L;
            dirty = true;
        }

        // Scan for nearby hostile monsters every 3 ticks and auto-launch floating head-origin blades!
        if ((now % 3L == 0L) && (now - fs.lastLaunchTick) >= 10L) {
            boolean rightAvail = fs.rightBladeId < 0 && now >= fs.rightReadyTick;
            boolean leftAvail = fs.leftBladeId < 0 && now >= fs.leftReadyTick;
            if (rightAvail || leftAvail) {
                double range = (tier >= 3) ? 22.0 : ((tier >= 2) ? 19.0 : 16.0);
                LivingEntity target = findNearestVisibleMonster(sl, player, range);
                if (target != null) {
                    boolean useLeft = fs.nextLeft ? leftAvail : !rightAvail;
                    fs.nextLeft = !useLeft;
                    fs.lastLaunchTick = now;

                    Vec3 launchOrigin = MikuBoomerangBladeEntity.computeHeadOriginWorld(player, useLeft, 1.0F);
                    float dist = (float) launchOrigin.distanceTo(target.position().add(0.0, target.getBbHeight() * 0.5, 0.0));
                    int flightTicks = (tier >= 3) ? 17 : ((tier >= 2) ? 18 : 20);

                    MikuBoomerangBladeEntity blade = new MikuBoomerangBladeEntity(ModEntities.BOOMERANG_BLADE.get(), sl);
                    blade.configureAccessoryFunnelLaunch(
                            player, launchOrigin, target, useLeft, info.weaponForm(),
                            flightTicks, Math.max(10.0F, dist + 2.0F));
                    sl.addFreshEntity(blade);

                    if (useLeft) {
                        fs.leftBladeId = blade.getId();
                    } else {
                        fs.rightBladeId = blade.getId();
                    }
                    sl.sendParticles(ModParticles.MIKU_NOTE.get(),
                            launchOrigin.x, launchOrigin.y, launchOrigin.z, 3, 0.14, 0.10, 0.14, 0.04);
                    dirty = true;
                }
            }
        }

        if (dirty) {
            broadcastPlayerVisuals(player);
        }
    }

    private static boolean isBladeAlive(ServerLevel sl, int id) {
        Entity e = sl.getEntity(id);
        return e instanceof MikuBoomerangBladeEntity b && b.isAlive();
    }

    private static LivingEntity findNearestVisibleMonster(ServerLevel sl, ServerPlayer player, double range) {
        AABB box = player.getBoundingBox().inflate(range, 10.0, range);
        double maxSq = range * range;
        List<LivingEntity> cands = sl.getEntitiesOfClass(LivingEntity.class, box,
                e -> isAutoLockMonster(player, e) && e.distanceToSqr(player) <= maxSq && player.hasLineOfSight(e));
        if (cands.isEmpty()) {
            return null;
        }
        cands.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
        return cands.get(0);
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            broadcastPlayerVisuals(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            broadcastPlayerVisuals(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            broadcastPlayerVisuals(sp);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        FUNNELS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer target && event.getEntity() instanceof ServerPlayer viewer) {
            EquippedInfo info = MikuEquippedSlotResolver.inspect(target);
            FunnelState fs = FUNNELS.get(target.getUUID());
            ModNetworking.sendToPlayer(viewer, new SyncAccessoryVisualPayload(
                    target.getId(), info.active(), info.highestTier(), info.weaponForm(),
                    info.active() && fs != null && fs.rightBladeId >= 0,
                    info.active() && fs != null && fs.leftBladeId >= 0));
        }
    }
}
