package com.mikutwinblades.entity;

import com.mikutwinblades.accessory.MikuAccessorySyncHandler;
import com.mikutwinblades.accessory.MikuEquippedSlotResolver;
import com.mikutwinblades.core.MikuTwinCombatEngine;
import com.mikutwinblades.core.MikuTwinPhase;
import com.mikutwinblades.item.MikuTwinBladesItem;
import com.mikutwinblades.registry.ModParticles;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Spinning curved-arc boomerang Tang-Dao projectile entity (② 旋转飞出 -> ③ 划弧从左侧飞回手里).
 * Shares exact parametric trajectory math between server swept-hit checks and client 60-240 FPS rendering!
 */
public class MikuBoomerangBladeEntity extends Entity {
    private static final EntityDataAccessor<Integer> DATA_OWNER_ID =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_IS_LEFT =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_WEAPON_FORM =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_FLIGHT_TICKS =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_FLIGHT_DURATION =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_DIR_X =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_DIR_Y =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_DIR_Z =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_ORIGIN_X =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_ORIGIN_Y =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_ORIGIN_Z =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_REACH =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_HOMING =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_TARGET_ID =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_ACCESSORY_FUNNEL =
            SynchedEntityData.defineId(MikuBoomerangBladeEntity.class, EntityDataSerializers.BOOLEAN);

    private static final float BOOMERANG_DAMAGE = 9.0F;
    private static final float STAGE2_BOOMERANG_DAMAGE = 12.5F;
    private static final int HIT_COOLDOWN_TICKS = 5;

    private final Map<UUID, Integer> recentHits = new HashMap<>();
    private boolean deflected = false;

    public MikuBoomerangBladeEntity(EntityType<? extends MikuBoomerangBladeEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_OWNER_ID, -1);
        this.entityData.define(DATA_IS_LEFT, false);
        this.entityData.define(DATA_WEAPON_FORM, MikuTwinBladesItem.FORM_TANGDAO);
        this.entityData.define(DATA_FLIGHT_TICKS, 0);
        this.entityData.define(DATA_FLIGHT_DURATION, MikuTwinPhase.BOOMERANG_FLIGHT_TICKS);
        this.entityData.define(DATA_DIR_X, 0.0F);
        this.entityData.define(DATA_DIR_Y, 0.0F);
        this.entityData.define(DATA_DIR_Z, 1.0F);
        this.entityData.define(DATA_ORIGIN_X, 0.0F);
        this.entityData.define(DATA_ORIGIN_Y, 0.0F);
        this.entityData.define(DATA_ORIGIN_Z, 0.0F);
        this.entityData.define(DATA_REACH, 10.5F);
        this.entityData.define(DATA_HOMING, false);
        this.entityData.define(DATA_TARGET_ID, -1);
        this.entityData.define(DATA_ACCESSORY_FUNNEL, false);
    }

    public void configureLaunch(ServerPlayer owner, Vec3 origin, Vec3 aimDir, boolean isLeft, int weaponForm, int durationTicks, boolean homing) {
        Vec3 dir = aimDir.lengthSqr() > 1e-6 ? aimDir.normalize() : new Vec3(0.0, 0.0, 1.0);
        this.entityData.set(DATA_OWNER_ID, owner.getId());
        this.entityData.set(DATA_IS_LEFT, isLeft);
        this.entityData.set(DATA_WEAPON_FORM, weaponForm);
        this.entityData.set(DATA_FLIGHT_TICKS, 0);
        this.entityData.set(DATA_FLIGHT_DURATION, Math.max(8, durationTicks));
        this.entityData.set(DATA_DIR_X, (float) dir.x);
        this.entityData.set(DATA_DIR_Y, (float) dir.y);
        this.entityData.set(DATA_DIR_Z, (float) dir.z);
        this.entityData.set(DATA_ORIGIN_X, (float) origin.x);
        this.entityData.set(DATA_ORIGIN_Y, (float) origin.y);
        this.entityData.set(DATA_ORIGIN_Z, (float) origin.z);
        this.entityData.set(DATA_REACH, homing ? (isLeft ? 12.0F : 13.0F) : (isLeft ? 9.8F : 10.6F));
        this.entityData.set(DATA_HOMING, homing);
        this.entityData.set(DATA_TARGET_ID, -1);
        this.entityData.set(DATA_ACCESSORY_FUNNEL, false);
        this.setPos(origin.x, origin.y, origin.z);
        this.xo = origin.x;
        this.yo = origin.y;
        this.zo = origin.z;
    }

    /** Launches an autonomous homing funnel blade/leek directly from one of the player's upper-back twin-tail origins! */
    public void configureAccessoryFunnelLaunch(
            ServerPlayer owner, Vec3 origin, LivingEntity initialTarget,
            boolean isLeft, int weaponForm, int durationTicks, float reach
    ) {
        Vec3 targetPos = initialTarget.position().add(0.0, initialTarget.getBbHeight() * 0.52, 0.0);
        Vec3 dir = targetPos.subtract(origin);
        dir = dir.lengthSqr() > 1e-6 ? dir.normalize() : owner.getLookAngle().normalize();
        this.entityData.set(DATA_OWNER_ID, owner.getId());
        this.entityData.set(DATA_IS_LEFT, isLeft);
        this.entityData.set(DATA_WEAPON_FORM, weaponForm);
        this.entityData.set(DATA_FLIGHT_TICKS, 0);
        this.entityData.set(DATA_FLIGHT_DURATION, Math.max(12, durationTicks));
        this.entityData.set(DATA_DIR_X, (float) dir.x);
        this.entityData.set(DATA_DIR_Y, (float) dir.y);
        this.entityData.set(DATA_DIR_Z, (float) dir.z);
        this.entityData.set(DATA_ORIGIN_X, (float) origin.x);
        this.entityData.set(DATA_ORIGIN_Y, (float) origin.y);
        this.entityData.set(DATA_ORIGIN_Z, (float) origin.z);
        this.entityData.set(DATA_REACH, Mth.clamp(reach, 8.0F, 22.0F));
        this.entityData.set(DATA_HOMING, true);
        this.entityData.set(DATA_TARGET_ID, initialTarget.getId());
        this.entityData.set(DATA_ACCESSORY_FUNNEL, true);
        this.setPos(origin.x, origin.y, origin.z);
        this.xo = origin.x;
        this.yo = origin.y;
        this.zo = origin.z;
    }

    public boolean isAccessoryFunnel() {
        return this.entityData.get(DATA_ACCESSORY_FUNNEL);
    }

    public boolean isHoming() {
        return this.entityData.get(DATA_HOMING);
    }

    public int getTargetId() {
        return this.entityData.get(DATA_TARGET_ID);
    }

    public int getOwnerId() {
        return this.entityData.get(DATA_OWNER_ID);
    }

    public boolean isLeftHandBlade() {
        return this.entityData.get(DATA_IS_LEFT);
    }

    public int getWeaponForm() {
        return this.entityData.get(DATA_WEAPON_FORM);
    }

    public int getFlightTicks() {
        return this.entityData.get(DATA_FLIGHT_TICKS);
    }

    public int getFlightDuration() {
        return Math.max(1, this.entityData.get(DATA_FLIGHT_DURATION));
    }

    public Vec3 getThrowDir() {
        Vec3 d = new Vec3(this.entityData.get(DATA_DIR_X), this.entityData.get(DATA_DIR_Y), this.entityData.get(DATA_DIR_Z));
        return d.lengthSqr() > 1e-6 ? d.normalize() : new Vec3(0.0, 0.0, 1.0);
    }

    public Vec3 getLaunchOrigin() {
        return new Vec3(this.entityData.get(DATA_ORIGIN_X), this.entityData.get(DATA_ORIGIN_Y), this.entityData.get(DATA_ORIGIN_Z));
    }

    public LivingEntity resolveOwner() {
        Entity e = this.level().getEntity(getOwnerId());
        return (e instanceof LivingEntity le) ? le : null;
    }

    /**
     * Exact parametric curved boomerang position for u in [0, 1]:
     * - Outbound (u: 0.00 -> 0.46): whips swiftly forward and slightly outward RIGHT
     * - Return Arc (u: 0.46 -> 1.00): sweeps wide around the LEFT side (-2.6m) and curves smoothly back into the hand!
     * Dynamically tracks moving owner's live hand position so the blade ALWAYS catches smoothly in-hand.
     */
    public Vec3 sampleWorldPosition(float u, float partialTick) {
        u = Mth.clamp(u, 0.0F, 1.0F);
        Vec3 fwd = getThrowDir();
        Vec3 horiz = new Vec3(fwd.x, 0.0, fwd.z);
        if (horiz.lengthSqr() < 1e-5) {
            horiz = new Vec3(0.0, 0.0, 1.0);
        } else {
            horiz = horiz.normalize();
        }
        // Right vector in MC world space (+Y up): forward x UP points right
        Vec3 right = horiz.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
        Vec3 up = right.cross(fwd).normalize();

        boolean isLeft = isLeftHandBlade();
        double reach = this.entityData.get(DATA_REACH);

        // Smooth origin -> live owner anchor tracking blend (hand for manual throw; upper-back head origin for accessory funnel!)
        boolean accessoryFunnel = isAccessoryFunnel();
        Vec3 launchOrigin = getLaunchOrigin();
        Vec3 liveAnchor = launchOrigin;
        LivingEntity owner = resolveOwner();
        if (owner != null) {
            if (accessoryFunnel) {
                liveAnchor = computeHeadOriginWorld(owner, isLeft, partialTick);
            } else {
                Vec3 eye = owner.getEyePosition(partialTick);
                Vec3 look = owner.getViewVector(partialTick).normalize();
                Vec3 oh = new Vec3(look.x, 0.0, look.z);
                Vec3 oright = (oh.lengthSqr() > 1e-5 ? oh.normalize() : horiz).cross(new Vec3(0.0, 1.0, 0.0)).normalize();
                liveAnchor = eye.add(oright.scale(isLeft ? -0.38 : 0.38)).add(look.scale(0.42)).add(0.0, -0.26, 0.0);
            }
        }
        float smoothTrack = u * u * (3.0F - 2.0F * u);
        Vec3 anchor = launchOrigin.lerp(liveAnchor, smoothTrack);

        // Forward extension: brisk launch out, graceful curved apex, rapid zip back!
        double forwardDist = reach * Math.sin(Math.PI * Math.pow(u, 0.86));

        // Lateral sweep: accessory funnels curve symmetrically outward per side; manual throws sweep right->left!
        double latScale = accessoryFunnel ? (isLeft ? -0.92 : 0.92) : (isLeft ? 0.84 : 1.0);
        double lateral = (Math.sin(2.0 * Math.PI * u) * (1.72 * (1.0 - u) + 2.68 * u)
                - 0.52 * Math.pow(Math.sin(Math.PI * u), 2.0)) * latScale;

        // Subtle airy elevation lift along mid-flight so the spinning blade slices cleanly at chest height
        double vertical = 0.24 * Math.sin(Math.PI * u) * (isLeft ? 0.82 : 1.0);

        Vec3 basePos = anchor
                .add(fwd.scale(forwardDist))
                .add(right.scale(lateral))
                .add(up.scale(vertical));

        // Stage 2 Auto-Homing: smoothly bends mid-flight trajectory straight through locked enemy center, then arcs cleanly back!
        if (isHoming()) {
            int tid = getTargetId();
            if (tid >= 0) {
                Entity target = this.level().getEntity(tid);
                if (target instanceof LivingEntity le && le.isAlive()) {
                    Vec3 tPos = le.getPosition(partialTick).add(0.0, le.getBbHeight() * 0.52, 0.0);
                    // Bell envelope: 0 at hand launch/catch (u=0,1), peaks at 0.92 across mid-flight (u=0.22..0.76)!
                    float homingWeight = (float) Math.pow(Math.sin(Math.PI * u), 0.72) * 0.92F;
                    return basePos.lerp(tPos, homingWeight);
                }
            }
        }
        return basePos;
    }

    @Override
    public void tick() {
        super.tick();
        int age = getFlightTicks();
        int dur = getFlightDuration();

        if (!this.level().isClientSide()) {
            LivingEntity owner = resolveOwner();
            if (!(owner instanceof ServerPlayer sp) || !sp.isAlive() || sp.level() != this.level()) {
                this.discard();
                return;
            }
            boolean funnel = isAccessoryFunnel();
            if (funnel) {
                if (!MikuEquippedSlotResolver.hasMikuWeaponEquipped(sp)) {
                    MikuAccessorySyncHandler.onFloatingBladeReturned(sp, isLeftHandBlade(), this.getId());
                    this.discard();
                    return;
                }
            } else if (!(sp.getMainHandItem().getItem() instanceof MikuTwinBladesItem)) {
                this.discard();
                return;
            }

            Vec3 prev = this.position();
            int nextAge = age + 1;
            float uNext = Math.min(1.0F, (float) nextAge / (float) dur);

            // Stage 2 Homing target lock & retargeting (chains cleanly from hit enemy to next enemy!)
            if (isHoming() && uNext < 0.80F) {
                refreshHomingTarget(sp, prev);
            }

            Vec3 nextPos = sampleWorldPosition(uNext, 1.0F);

            // Wall bounce deflection on outbound: smoothly shortens reach and transitions into the left-return arc!
            if (!deflected && uNext < 0.48F) {
                BlockHitResult hit = this.level().clip(new ClipContext(
                        prev, nextPos, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
                if (hit.getType() == HitResult.Type.BLOCK) {
                    deflected = true;
                    float currDist = (float) Math.max(2.6, hit.getLocation().distanceTo(getLaunchOrigin()) * 0.92);
                    this.entityData.set(DATA_REACH, Math.min(this.entityData.get(DATA_REACH), currDist));
                    nextAge = Math.max(nextAge, (int) (dur * 0.48F));
                    uNext = Math.min(1.0F, (float) nextAge / (float) dur);
                    nextPos = sampleWorldPosition(uNext, 1.0F);
                    if (this.level() instanceof ServerLevel sl) {
                        Vec3 hp = hit.getLocation();
                        sl.sendParticles(ModParticles.MIKU_NOTE.get(), hp.x, hp.y, hp.z, 6, 0.2, 0.2, 0.2, 0.08);
                    }
                }
            }

            this.xo = prev.x;
            this.yo = prev.y;
            this.zo = prev.z;
            this.setPos(nextPos.x, nextPos.y, nextPos.z);
            this.entityData.set(DATA_FLIGHT_TICKS, nextAge);

            // Continuous swept hit checks along segment prev -> nextPos
            sweepEnemies(sp, prev, nextPos);

            // Subtle music note sparkles emitted along mid-arc only (skip near-eye launch/return window so crosshair stays clean!)
            if (this.level() instanceof ServerLevel sl && (nextAge % 2 == 0) && uNext >= 0.14F && uNext <= 0.86F) {
                sl.sendParticles(ModParticles.MIKU_NOTE.get(), nextPos.x, nextPos.y, nextPos.z, 1, 0.14, 0.08, 0.14, 0.02);
            }

            if (nextAge >= dur) {
                if (funnel) {
                    MikuAccessorySyncHandler.onFloatingBladeReturned(sp, isLeftHandBlade(), this.getId());
                } else {
                    MikuTwinCombatEngine.onBladeReturned(sp, isLeftHandBlade(), this.getId());
                }
                this.discard();
            }
        } else {
            // Keep client bounding box synced smoothly so frustum culling never clips the spinning blade
            float u = Math.min(1.0F, (float) age / (float) dur);
            Vec3 p = sampleWorldPosition(u, 1.0F);
            this.xo = this.getX();
            this.yo = this.getY();
            this.zo = this.getZ();
            this.setPos(p.x, p.y, p.z);
        }
    }

    private void sweepEnemies(ServerPlayer owner, Vec3 from, Vec3 to) {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        AABB sweepBox = new AABB(from, to).inflate(0.95);
        int nowTick = this.tickCount;
        float dmg = isHoming() ? STAGE2_BOOMERANG_DAMAGE : BOOMERANG_DAMAGE;
        int hitCd = Mth.clamp(Math.round(HIT_COOLDOWN_TICKS * getFlightDuration() / 17.0F), 3, 6);
        boolean funnel = isAccessoryFunnel();
        for (LivingEntity target : sl.getEntitiesOfClass(LivingEntity.class, sweepBox,
                e -> funnel ? MikuAccessorySyncHandler.isAutoLockMonster(owner, e)
                            : (e != owner && e.isAlive() && !e.isAlliedTo(owner)))) {
            Integer lastHit = recentHits.get(target.getUUID());
            if (lastHit != null && (nowTick - lastHit) < hitCd) {
                continue;
            }
            // Closest point on segment [from, to] to target center
            Vec3 center = target.position().add(0, target.getBbHeight() * 0.5, 0);
            Vec3 seg = to.subtract(from);
            double lenSq = seg.lengthSqr();
            double t = lenSq > 1e-6 ? Mth.clamp(center.subtract(from).dot(seg) / lenSq, 0.0, 1.0) : 0.0;
            Vec3 closest = from.add(seg.scale(t));
            if (target.getBoundingBox().inflate(isHoming() ? 0.85 : 0.68).contains(closest)) {
                recentHits.put(target.getUUID(), nowTick);
                target.invulnerableTime = 0;
                if (target.hurt(owner.damageSources().playerAttack(owner), dmg)) {
                    Vec3 hitPos = closest.lerp(center, 0.45);
                    sl.sendParticles(ModParticles.MIKU_NOTE.get(), hitPos.x, hitPos.y, hitPos.z, 7, 0.28, 0.24, 0.28, 0.09);
                }
            }
        }
    }

    private void refreshHomingTarget(ServerPlayer owner, Vec3 bladePos) {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        boolean funnel = isAccessoryFunnel();
        double maxRange = funnel ? 24.0 : 18.0;
        int curId = getTargetId();
        if (curId >= 0) {
            Entity cur = sl.getEntity(curId);
            if (cur instanceof LivingEntity le && le.isAlive()
                    && le.distanceToSqr(owner) <= maxRange * maxRange
                    && !recentHits.containsKey(le.getUUID())) {
                return;
            }
        }
        Vec3 aim = getThrowDir();
        Vec3 ownerEye = owner.getEyePosition();
        AABB search = new AABB(bladePos, bladePos).inflate(funnel ? 16.0 : 13.5);
        LivingEntity best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (LivingEntity cand : sl.getEntitiesOfClass(LivingEntity.class, search,
                e -> funnel ? MikuAccessorySyncHandler.isAutoLockMonster(owner, e)
                            : MikuTwinCombatEngine.isValidHostileTarget(owner, e))) {
            Vec3 cPos = cand.position().add(0.0, cand.getBbHeight() * 0.5, 0.0);
            double dist = cPos.distanceTo(bladePos);
            double ownerDist = cPos.distanceTo(ownerEye);
            if (ownerDist > maxRange) continue;
            Vec3 toCand = cPos.subtract(ownerEye).normalize();
            double aimPenalty = (1.0 - toCand.dot(aim)) * 5.0;
            double hitPenalty = recentHits.containsKey(cand.getUUID()) ? 14.0 : 0.0;
            double score = dist + aimPenalty + hitPenalty;
            if (score < bestScore) {
                bestScore = score;
                best = cand;
            }
        }
        this.entityData.set(DATA_TARGET_ID, best != null ? best.getId() : -1);
    }

    /** Exact world-space upper-back left/right twin-tail origin where floating accessory blades launch & return! */
    public static Vec3 computeHeadOriginWorld(LivingEntity owner, boolean isLeft, float partialTick) {
        double yawRad = Math.toRadians(Mth.lerp(partialTick, owner.yHeadRotO, owner.yHeadRot));
        Vec3 headFwd = new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
        Vec3 headRight = new Vec3(-Math.cos(yawRad), 0.0, -Math.sin(yawRad));
        Vec3 eye = owner.getEyePosition(partialTick);
        double side = isLeft ? -0.34 : 0.34;
        return eye.add(0.0, 0.22, 0.0).add(headFwd.scale(-0.34)).add(headRight.scale(side));
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag compound) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag compound) {
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128.0 * 128.0;
    }
}
