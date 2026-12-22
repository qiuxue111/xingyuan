package com.mikutwinblades.entity;

import com.mikutwinblades.core.MikuTwinCombatEngine;
import com.mikutwinblades.registry.ModEntities;
import com.mikutwinblades.registry.ModParticles;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/**
 * Stage 2 Converged Twin-Blade Miku Wave Beam (葱绿+纯白渐变流动圆柱光波):
 * Unleashed when releasing Right-Click after sustained homing throw on Stage 2!
 * Uses the same organic flowing irregular cylinder pouring dynamics as Cyrene's Iridescent Stream,
 * rendered in luminous Miku leek-teal & pearl-white gradients with zero terrain destruction.
 */
public class MikuWaveBeamEntity extends Entity {
    private static final EntityDataAccessor<Float> DATA_LENGTH =
            SynchedEntityData.defineId(MikuWaveBeamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_RADIUS =
            SynchedEntityData.defineId(MikuWaveBeamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_DIR_X =
            SynchedEntityData.defineId(MikuWaveBeamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_DIR_Y =
            SynchedEntityData.defineId(MikuWaveBeamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_DIR_Z =
            SynchedEntityData.defineId(MikuWaveBeamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_SEED =
            SynchedEntityData.defineId(MikuWaveBeamEntity.class, EntityDataSerializers.INT);

    private UUID ownerUuid;
    private float pulseDamage = 13.5F;

    public MikuWaveBeamEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
    }

    public static MikuWaveBeamEntity create(
            ServerLevel level, ServerPlayer owner, Vec3 origin, Vec3 dir, float pulseDamage
    ) {
        MikuWaveBeamEntity e = new MikuWaveBeamEntity(ModEntities.MIKU_WAVE_BEAM.get(), level);
        Vec3 norm = dir.lengthSqr() > 1e-6 ? dir.normalize() : new Vec3(0, 0, 1);
        e.setPos(origin);
        e.ownerUuid = owner.getUUID();
        e.pulseDamage = pulseDamage;
        e.entityData.set(DATA_LENGTH, 62.0F);
        e.entityData.set(DATA_RADIUS, 1.18F);
        e.entityData.set(DATA_DIR_X, (float) norm.x);
        e.entityData.set(DATA_DIR_Y, (float) norm.y);
        e.entityData.set(DATA_DIR_Z, (float) norm.z);
        e.entityData.set(DATA_SEED, level.random.nextInt(10000));
        return e;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_LENGTH, 62.0F);
        this.entityData.define(DATA_RADIUS, 1.18F);
        this.entityData.define(DATA_DIR_X, 0.0F);
        this.entityData.define(DATA_DIR_Y, 0.0F);
        this.entityData.define(DATA_DIR_Z, 1.0F);
        this.entityData.define(DATA_SEED, 39);
    }

    public float getStreamLength() {
        return this.entityData.get(DATA_LENGTH);
    }

    public float getBaseRadius() {
        return this.entityData.get(DATA_RADIUS);
    }

    public Vec3 getFlowDir() {
        Vec3 d = new Vec3(this.entityData.get(DATA_DIR_X), this.entityData.get(DATA_DIR_Y), this.entityData.get(DATA_DIR_Z));
        return d.lengthSqr() > 1e-6 ? d.normalize() : new Vec3(0, 0, 1);
    }

    public int getShapeSeed() {
        return this.entityData.get(DATA_SEED);
    }

    public int getMaxLifeTicks() {
        return 38;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 256.0 * 256.0;
    }

    @Override
    public void tick() {
        super.tick();
        int maxLife = getMaxLifeTicks();
        if (this.tickCount > maxLife) {
            this.discard();
            return;
        }

        Vec3 origin = this.position();
        Vec3 dir = getFlowDir();
        float pourFrac = Mth.clamp(this.tickCount / 10.0F, 0.0F, 1.0F);
        float easePour = 1.0F - (1.0F - pourFrac) * (1.0F - pourFrac);
        float fullLen = getStreamLength();
        float headDist = fullLen * easePour;
        float detachFrac = Mth.clamp((this.tickCount - 13.0F) / (float) Math.max(1, maxLife - 13), 0.0F, 1.0F);
        float tailDist = fullLen * 0.78F * (detachFrac * detachFrac);

        if (this.level().isClientSide) {
            spawnClientWakeParticles(origin, dir, tailDist, headDist);
            return;
        }

        ServerLevel sl = (ServerLevel) this.level();
        ServerPlayer owner = (ownerUuid == null) ? null : sl.getServer().getPlayerList().getPlayer(ownerUuid);
        if (owner == null) {
            return;
        }

        if (this.tickCount <= 26 && (this.tickCount == 1 || this.tickCount % 3 == 0)) {
            Vec3 startPt = origin.add(dir.scale(tailDist));
            Vec3 endPt = origin.add(dir.scale(headDist));
            float hitRad = getBaseRadius() * 1.45F;
            AABB bounds = new AABB(startPt, endPt).inflate(hitRad + 0.8);
            List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class, bounds);
            for (LivingEntity target : candidates) {
                if (!MikuTwinCombatEngine.isValidHostileTarget(owner, target)) {
                    continue;
                }
                Vec3 center = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
                Vec3 rel = center.subtract(origin);
                double proj = rel.dot(dir);
                if (proj < tailDist - 0.5 || proj > headDist + 1.2) continue;
                Vec3 closest = origin.add(dir.scale(Mth.clamp(proj, tailDist, headDist)));
                double maxR = hitRad + target.getBbWidth() * 0.5;
                if (center.distanceToSqr(closest) > maxR * maxR) continue;

                target.invulnerableTime = 0;
                if (target.hurt(owner.damageSources().playerAttack(owner), this.pulseDamage)) {
                    target.push(dir.x * 0.24, Math.max(0.06, dir.y * 0.24), dir.z * 0.24);
                    sl.sendParticles(ModParticles.MIKU_NOTE.get(), center.x, center.y, center.z, 4, 0.3, 0.3, 0.3, 0.08);
                }
            }
        }
    }

    private void spawnClientWakeParticles(Vec3 origin, Vec3 dir, float tailDist, float headDist) {
        float rad = getBaseRadius() * 1.05F;
        double span = Math.max(1.0, headDist - tailDist);
        for (int i = 0; i < 6; i++) {
            double dist = Math.max(2.8, tailDist + random.nextDouble() * span);
            double ox = (random.nextDouble() - 0.5) * 2.0 * rad;
            double oy = (random.nextDouble() - 0.5) * 2.0 * rad;
            double oz = (random.nextDouble() - 0.5) * 2.0 * rad;
            Vec3 p = origin.add(dir.scale(dist)).add(ox, oy, oz);
            this.level().addParticle(
                    (i % 2 == 0) ? ParticleTypes.END_ROD : ModParticles.MIKU_NOTE.get(),
                    p.x, p.y, p.z,
                    dir.x * 0.24, dir.y * 0.24 + 0.02, dir.z * 0.24
            );
        }
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        Vec3 o = this.position();
        Vec3 e = o.add(getFlowDir().scale(getStreamLength() + 2.0));
        return new AABB(o, e).inflate(getBaseRadius() * 2.4 + 2.0);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
