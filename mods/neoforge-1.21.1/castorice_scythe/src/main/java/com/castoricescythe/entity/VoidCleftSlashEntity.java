package com.castoricescythe.entity;

import com.castoricescythe.core.CastoriceCombatEngine;
import com.castoricescythe.registry.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/**
 * Image 2 & Video 2 Tier-2 Signature Skill Entity:
 * Diagonal Jagged Black-Violet Space-Tear Rift revealing a 3D Spherical Vertical-Slit Dragon Eye!
 * Stores MC player yaw/pitch directly so local +Z = FORWARD away from caster and XY = plane facing the caster!
 */
public class VoidCleftSlashEntity extends Entity {
    public static final int DEFAULT_LIFETIME = 34; // 1.70s dramatic tear -> spherical dragon eye glare -> zip shut

    private static final EntityDataAccessor<Float> SCALE = SynchedEntityData.defineId(VoidCleftSlashEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> IS_JUST = SynchedEntityData.defineId(VoidCleftSlashEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> IS_ULTIMATE = SynchedEntityData.defineId(VoidCleftSlashEntity.class, EntityDataSerializers.BOOLEAN);

    private UUID ownerUuid;
    private float baseDamage = 65.0F;

    public VoidCleftSlashEntity(EntityType<? extends VoidCleftSlashEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static VoidCleftSlashEntity spawn(
            ServerLevel level,
            Player owner,
            Vec3 centerPos,
            float yawDeg,
            float pitchDeg,
            float scale,
            float damage,
            boolean isJust,
            boolean isUltimate
    ) {
        VoidCleftSlashEntity e = new VoidCleftSlashEntity(ModEntities.VOID_CLEFT_SLASH.get(), level);
        e.setPos(centerPos);
        e.ownerUuid = owner != null ? owner.getUUID() : null;
        e.baseDamage = damage;
        e.setYRot(yawDeg);
        e.setXRot(pitchDeg);
        e.yRotO = yawDeg;
        e.xRotO = pitchDeg;
        e.entityData.set(SCALE, scale);
        e.entityData.set(IS_JUST, isJust);
        e.entityData.set(IS_ULTIMATE, isUltimate);
        level.addFreshEntity(e);
        return e;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(SCALE, 1.0F);
        builder.define(IS_JUST, false);
        builder.define(IS_ULTIMATE, false);
    }

    public float getScale() { return this.entityData.get(SCALE); }
    public boolean isJust() { return this.entityData.get(IS_JUST); }
    public boolean isUltimate() { return this.entityData.get(IS_ULTIMATE); }

    @Override
    public void tick() {
        super.tick();
        if (this.level() instanceof ServerLevel serverLevel) {
            Player owner = this.ownerUuid != null ? serverLevel.getPlayerByUUID(this.ownerUuid) : null;

            if (this.tickCount == 1) {
                serverLevel.playSound(null, this.getX(), this.getY(), this.getZ(),
                        SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.35F, 0.72F);
                serverLevel.playSound(null, this.getX(), this.getY(), this.getZ(),
                        SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.30F, 0.85F);
                serverLevel.playSound(null, this.getX(), this.getY(), this.getZ(),
                        SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.90F, 1.35F);
                serverLevel.sendParticles(ParticleTypes.FLASH, this.getX(), this.getY(), this.getZ(), 2, 0.5, 0.5, 0.5, 0.0);
                applyCleaveDamage(serverLevel, owner, 1.0F);
            } else if (this.tickCount == 7) {
                // Dragon-eye glare opening pulse (Video 2 second hit burst!)
                serverLevel.playSound(null, this.getX(), this.getY(), this.getZ(),
                        SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 0.75F, 0.72F);
                serverLevel.playSound(null, this.getX(), this.getY(), this.getZ(),
                        SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.PLAYERS, 1.05F, 0.80F);
                serverLevel.playSound(null, this.getX(), this.getY(), this.getZ(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.25F, 1.48F);
                applyCleaveDamage(serverLevel, owner, 0.78F);
            }

            if (this.tickCount >= DEFAULT_LIFETIME) {
                this.discard();
            }
        } else if (this.tickCount <= 26) {
            float r = 7.0F * getScale();
            for (int i = 0; i < 4; i++) {
                double ox = (this.random.nextDouble() - 0.5) * r * 2.0;
                double oy = (this.random.nextDouble() - 0.5) * 4.2;
                double oz = (this.random.nextDouble() - 0.5) * r * 2.0;
                this.level().addParticle(
                        i % 2 == 0 ? ParticleTypes.WITCH : ParticleTypes.END_ROD,
                        this.getX() + ox, this.getY() + oy, this.getZ() + oz,
                        (this.random.nextDouble() - 0.5) * 0.12,
                        0.08 + this.random.nextDouble() * 0.10,
                        (this.random.nextDouble() - 0.5) * 0.12
                );
            }
        }
    }

    private void applyCleaveDamage(ServerLevel level, Player owner, float hitRatio) {
        float sc = getScale();
        double halfExtent = 12.5 * sc;
        AABB area = AABB.ofSize(this.position(), halfExtent * 2.0, 9.0 * sc, halfExtent * 2.0);
        List<Entity> candidates = level.getEntities(this, area, e -> e.isAlive() && e != owner);
        var magicSrc = owner != null ? level.damageSources().indirectMagic(this, owner) : level.damageSources().magic();
        float dmg = this.baseDamage * hitRatio;

        int hitCount = 0;
        for (Entity raw : candidates) {
            if (raw.distanceToSqr(this) > halfExtent * halfExtent) {
                continue;
            }
            if (isUltimate()) {
                CastoriceCombatEngine.annihilateEntity(level, owner, raw, false);
                hitCount++;
            } else if (raw instanceof LivingEntity target && target != owner && !(target instanceof Player)
                    && (owner == null || !target.isAlliedTo(owner))) {
                // Tier 2 blast does NOT penetrate solid walls: verify line-of-sight from blast center to target!
                HitResult los = level.clip(new ClipContext(
                        this.position(),
                        target.getBoundingBox().getCenter(),
                        ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE,
                        this
                ));
                if (los.getType() == HitResult.Type.BLOCK) {
                    continue;
                }
                CastoriceCombatEngine.applyButterflyMark(level, target);
                target.invulnerableTime = 0;
                target.hurt(magicSrc, dmg);
                hitCount++;
            }
        }
        if (hitCount > 0 && owner != null && owner.isAlive() && owner.getHealth() < owner.getMaxHealth()) {
            owner.heal(Math.min(6.0F, 1.8F + hitCount * 0.8F));
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) this.ownerUuid = tag.getUUID("Owner");
        this.baseDamage = tag.getFloat("Damage");
        this.entityData.set(SCALE, tag.getFloat("Scale"));
        this.entityData.set(IS_JUST, tag.getBoolean("IsJust"));
        this.entityData.set(IS_ULTIMATE, tag.getBoolean("IsUltimate"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (this.ownerUuid != null) tag.putUUID("Owner", this.ownerUuid);
        tag.putFloat("Damage", this.baseDamage);
        tag.putFloat("Scale", getScale());
        tag.putBoolean("IsJust", isJust());
        tag.putBoolean("IsUltimate", isUltimate());
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 260.0 * 260.0;
    }
}
