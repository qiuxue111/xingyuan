package com.cyrenebow.entity;

import com.cyrenebow.core.CyreneCombatEngine;
import com.cyrenebow.registry.ModEntities;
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
 * Flowing Irregular Cylindrical Iridescent Light-Stream (炫彩流光 / 超级炫彩流光):
 * Pours forward from Cyrene's Bow during Tier 2 / Tier 3 infinite Right-Click charge when Left-Click is triggered!
 * - Normal Stream (普通流光): 24m flowing irregular cylinder, moderate radius, crisp iridescent wake
 * - Super Stream  (超级流光 · 精准释放): 42m billowing grand irregular cylinder, 2.2x damage, armor-piercing waves,
 *   triple helical rainbow ribbons, chromatic shockrings & dense stardust spray! Zero terrain destruction.
 */
public class IridescentStreamEntity extends Entity {
    private static final EntityDataAccessor<Boolean> DATA_SUPER =
            SynchedEntityData.defineId(IridescentStreamEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DATA_TIER =
            SynchedEntityData.defineId(IridescentStreamEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_LENGTH =
            SynchedEntityData.defineId(IridescentStreamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_RADIUS =
            SynchedEntityData.defineId(IridescentStreamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_DIR_X =
            SynchedEntityData.defineId(IridescentStreamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_DIR_Y =
            SynchedEntityData.defineId(IridescentStreamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_DIR_Z =
            SynchedEntityData.defineId(IridescentStreamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_SEED =
            SynchedEntityData.defineId(IridescentStreamEntity.class, EntityDataSerializers.INT);

    private UUID ownerUuid;
    private float pulseDamage = 20.0F;

    public IridescentStreamEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
    }

    public static IridescentStreamEntity create(
            ServerLevel level, ServerPlayer owner, Vec3 origin, Vec3 dir,
            boolean isSuper, int tier, float pulseDamage
    ) {
        IridescentStreamEntity e = new IridescentStreamEntity(ModEntities.IRIDESCENT_STREAM.get(), level);
        Vec3 norm = dir.normalize();
        e.setPos(origin);
        e.ownerUuid = owner.getUUID();
        e.pulseDamage = pulseDamage;
        e.entityData.set(DATA_SUPER, isSuper);
        e.entityData.set(DATA_TIER, tier);
        e.entityData.set(DATA_LENGTH, isSuper ? (tier >= 3 ? 92.0F : 84.0F) : 56.0F);
        e.entityData.set(DATA_RADIUS, isSuper ? 1.55F : 0.78F);
        e.entityData.set(DATA_DIR_X, (float) norm.x);
        e.entityData.set(DATA_DIR_Y, (float) norm.y);
        e.entityData.set(DATA_DIR_Z, (float) norm.z);
        e.entityData.set(DATA_SEED, level.random.nextInt(10000));
        return e;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_SUPER, false);
        this.entityData.define(DATA_TIER, 2);
        this.entityData.define(DATA_LENGTH, 24.0F);
        this.entityData.define(DATA_RADIUS, 0.70F);
        this.entityData.define(DATA_DIR_X, 0.0F);
        this.entityData.define(DATA_DIR_Y, 0.0F);
        this.entityData.define(DATA_DIR_Z, 1.0F);
        this.entityData.define(DATA_SEED, 1);
    }

    public boolean isSuperStream() {
        return this.entityData.get(DATA_SUPER);
    }

    public int getTier() {
        return this.entityData.get(DATA_TIER);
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
        return isSuperStream() ? 44 : 34;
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
        float pourTicks = isSuperStream() ? 12.0F : 10.0F;
        float pourFrac = Mth.clamp(this.tickCount / pourTicks, 0.0F, 1.0F);
        float easePour = 1.0F - (1.0F - pourFrac) * (1.0F - pourFrac);
        float fullLen = getStreamLength();
        float headDist = fullLen * easePour;
        float detachFrac = Mth.clamp((this.tickCount - 14.0F) / (float) Math.max(1, maxLife - 14), 0.0F, 1.0F);
        float tailDist = fullLen * 0.78F * (detachFrac * detachFrac);

        if (this.level().isClientSide) {
            spawnClientStreamParticles(origin, dir, tailDist, headDist);
            return;
        }

        ServerLevel sl = (ServerLevel) this.level();
        ServerPlayer owner = ownerUuid == null ? null : sl.getServer().getPlayerList().getPlayer(ownerUuid);
        if (owner == null) return;

        // Rhythmic flowing damage waves along the detached 84-block irregular cylinder [tailDist .. headDist]!
        int activeEnd = isSuperStream() ? 32 : 22;
        if (this.tickCount <= activeEnd && (this.tickCount == 1 || this.tickCount % 3 == 0)) {
            Vec3 startPt = origin.add(dir.scale(tailDist));
            Vec3 endPt = origin.add(dir.scale(headDist));
            float hitRad = getBaseRadius() * (isSuperStream() ? 1.55F : 1.35F);
            AABB bounds = new AABB(startPt, endPt).inflate(hitRad + 0.8);
            List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class, bounds);
            for (LivingEntity target : candidates) {
                Vec3 center = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
                Vec3 rel = center.subtract(origin);
                double proj = rel.dot(dir);
                if (proj < tailDist - 0.5 || proj > headDist + 1.0) continue;
                Vec3 closest = origin.add(dir.scale(Mth.clamp(proj, tailDist, headDist)));
                double perpSq = center.distanceToSqr(closest);
                double maxR = hitRad + target.getBbWidth() * 0.5;
                if (perpSq > maxR * maxR) continue;

                if (CyreneCombatEngine.isValidHostileTarget(owner, target)) {
                    boolean trueHit = isSuperStream() && (getTier() >= 3 || this.tickCount == 1);
                    CyreneCombatEngine.dealStarlightDamage(sl, owner, target, this.pulseDamage, trueHit);
                    if (this.tickCount == 1 && isSuperStream()) {
                        CyreneCombatEngine.applyHostileMaxDebuffs(sl, target, false);
                    }
                    double push = isSuperStream() ? 0.34 : 0.16;
                    target.push(dir.x * push, Math.max(0.08, dir.y * push), dir.z * push);
                } else if (this.tickCount == 1 && target != owner && CyreneCombatEngine.isFriendlyEntity(target)) {
                    // Zero damage to friendlies — sweeping iridescent stream heals & buffs allies instead!
                    CyreneCombatEngine.applyFriendlyMaxBuffs(sl, target, false);
                }
            }
        }
    }

    private void spawnClientStreamParticles(Vec3 origin, Vec3 dir, float tailDist, float headDist) {
        int count = isSuperStream() ? 8 : 4;
        float rad = getBaseRadius() * 1.05F;
        double span = Math.max(1.0, headDist - tailDist);
        for (int i = 0; i < count; i++) {
            double dist = tailDist + random.nextDouble() * span;
            double ox = (random.nextDouble() - 0.5) * 2.0 * rad;
            double oy = (random.nextDouble() - 0.5) * 2.0 * rad;
            double oz = (random.nextDouble() - 0.5) * 2.0 * rad;
            Vec3 p = origin.add(dir.scale(dist)).add(ox, oy, oz);
            this.level().addParticle(
                    (i % 2 == 0) ? ParticleTypes.END_ROD : ParticleTypes.CHERRY_LEAVES,
                    p.x, p.y, p.z,
                    dir.x * 0.25, dir.y * 0.25 + 0.02, dir.z * 0.25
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
        if (tag.hasUUID("Owner")) ownerUuid = tag.getUUID("Owner");
        pulseDamage = tag.getFloat("Damage");
        this.entityData.set(DATA_SUPER, tag.getBoolean("Super"));
        this.entityData.set(DATA_TIER, Math.max(2, tag.getInt("Tier")));
        this.entityData.set(DATA_LENGTH, Math.max(8.0F, tag.getFloat("Length")));
        this.entityData.set(DATA_RADIUS, Math.max(0.3F, tag.getFloat("Radius")));
        this.entityData.set(DATA_DIR_X, tag.getFloat("DirX"));
        this.entityData.set(DATA_DIR_Y, tag.getFloat("DirY"));
        this.entityData.set(DATA_DIR_Z, tag.getFloat("DirZ"));
        this.entityData.set(DATA_SEED, tag.getInt("Seed"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
        tag.putFloat("Damage", pulseDamage);
        tag.putBoolean("Super", isSuperStream());
        tag.putInt("Tier", getTier());
        tag.putFloat("Length", getStreamLength());
        tag.putFloat("Radius", getBaseRadius());
        tag.putFloat("DirX", this.entityData.get(DATA_DIR_X));
        tag.putFloat("DirY", this.entityData.get(DATA_DIR_Y));
        tag.putFloat("DirZ", this.entityData.get(DATA_DIR_Z));
        tag.putInt("Seed", getShapeSeed());
    }
}
