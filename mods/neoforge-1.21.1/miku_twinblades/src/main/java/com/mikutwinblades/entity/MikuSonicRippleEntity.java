package com.mikutwinblades.entity;

import com.mikutwinblades.core.MikuTwinCombatEngine;
import com.mikutwinblades.registry.ModEntities;
import com.mikutwinblades.registry.ModParticles;
import com.mikutwinblades.util.MikuTerrainSurface;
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

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Expanding ground sonic ripple released from under the player's feet in sync with music beat frequency!
 * Deals real ring-wavefront collision damage the exact moment the luminous leek-teal & white ripple sweeps through enemies.
 */
public class MikuSonicRippleEntity extends Entity {
    private static final EntityDataAccessor<Float> DATA_MAX_RADIUS =
            SynchedEntityData.defineId(MikuSonicRippleEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_INTENSITY =
            SynchedEntityData.defineId(MikuSonicRippleEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_DURATION =
            SynchedEntityData.defineId(MikuSonicRippleEntity.class, EntityDataSerializers.INT);

    private UUID ownerUuid;
    private final Set<UUID> hitTargets = new HashSet<>();

    public MikuSonicRippleEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
    }

    public static MikuSonicRippleEntity create(
            ServerLevel level, ServerPlayer owner, float maxRadius, float intensity, int durationTicks
    ) {
        MikuSonicRippleEntity e = new MikuSonicRippleEntity(ModEntities.SONIC_RIPPLE.get(), level);
        // Always anchor on the real ground block underneath the player (even if flying high in the sky!)
        double groundY = MikuTerrainSurface.findGroundBelow(
                level, owner.getX(), owner.getY(), owner.getZ(), MikuTerrainSurface.MAX_FLY_GROUND_DROP);
        e.setPos(owner.getX(), groundY, owner.getZ());
        e.ownerUuid = owner.getUUID();
        e.entityData.set(DATA_MAX_RADIUS, Math.max(6.0F, maxRadius));
        e.entityData.set(DATA_INTENSITY, Mth.clamp(intensity, 0.25F, 1.0F));
        e.entityData.set(DATA_DURATION, Mth.clamp(durationTicks, 14, 48));
        return e;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_MAX_RADIUS, 22.0F);
        builder.define(DATA_INTENSITY, 0.7F);
        builder.define(DATA_DURATION, 26);
    }

    public float getMaxRadius() {
        return this.entityData.get(DATA_MAX_RADIUS);
    }

    public float getIntensity() {
        return this.entityData.get(DATA_INTENSITY);
    }

    public int getDurationTicks() {
        return Math.max(10, this.entityData.get(DATA_DURATION));
    }

    public float sampleRadius(float age) {
        float u = Mth.clamp(age / (float) getDurationTicks(), 0.0F, 1.0F);
        // Brisk initial expansion slowing slightly toward outer audio visualizer perimeter
        float ease = 1.0F - (1.0F - u) * (1.0F - u) * 0.65F;
        return Mth.lerp(ease, 0.65F, getMaxRadius());
    }

    @Override
    public void tick() {
        super.tick();
        int dur = getDurationTicks();
        if (this.tickCount > dur) {
            this.discard();
            return;
        }
        if (this.level().isClientSide) {
            return;
        }
        ServerLevel sl = (ServerLevel) this.level();
        ServerPlayer owner = (ownerUuid == null) ? null : sl.getServer().getPlayerList().getPlayer(ownerUuid);
        if (owner == null || !owner.isAlive() || owner.level() != sl) {
            return;
        }

        float prevR = (this.tickCount <= 1) ? 0.4F : sampleRadius(this.tickCount - 1);
        float curR = sampleRadius(this.tickCount);
        float bandHalf = Math.max(1.15F, (curR - prevR) * 0.72F + 0.65F);
        float midR = (prevR + curR) * 0.5F;

        AABB box = new AABB(getX() - curR - 1.5, getY() - 28.0, getZ() - curR - 1.5,
                getX() + curR + 1.5, getY() + 24.0, getZ() + curR + 1.5);
        float dmg = 9.5F + getIntensity() * 5.5F;

        for (LivingEntity target : sl.getEntitiesOfClass(LivingEntity.class, box,
                e -> MikuTwinCombatEngine.isValidHostileTarget(owner, e))) {
            if (hitTargets.contains(target.getUUID())) {
                continue;
            }
            double dx = target.getX() - this.getX();
            double dz = target.getZ() - this.getZ();
            double horiz = Math.sqrt(dx * dx + dz * dz);
            if (Math.abs(horiz - midR) <= bandHalf + target.getBbWidth() * 0.45) {
                // Verify target is actually on/near the undulating ground surface where the ripple sweeps!
                double localGroundY = MikuTerrainSurface.sampleTerrainSurfaceY(sl, target.getX(), target.getZ(), this.getY());
                double dyFromGround = target.getY() - localGroundY;
                if (dyFromGround < -1.25 || dyFromGround > 2.85) {
                    continue;
                }
                hitTargets.add(target.getUUID());
                target.invulnerableTime = 0;
                if (target.hurt(owner.damageSources().playerAttack(owner), dmg)) {
                    double len = Math.max(0.2, horiz);
                    double push = 0.22 + getIntensity() * 0.16;
                    target.push((dx / len) * push, 0.14, (dz / len) * push);
                    Vec3 p = target.position().add(0.0, 0.35, 0.0);
                    sl.sendParticles(ModParticles.MIKU_NOTE.get(), p.x, p.y, p.z, 4, 0.28, 0.20, 0.28, 0.06);
                }
            }
        }
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 256.0 * 256.0;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        float r = getMaxRadius() + 2.5F;
        return new AABB(getX() - r, getY() - 32.0, getZ() - r, getX() + r, getY() + 32.0, getZ() + r);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
