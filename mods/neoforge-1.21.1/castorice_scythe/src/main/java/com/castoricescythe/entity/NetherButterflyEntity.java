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
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Animated 3D homing spectral amethyst butterfly projectile (追踪冥蝶).
 */
public class NetherButterflyEntity extends Entity {
    private static final EntityDataAccessor<Integer> SLOT = SynchedEntityData.defineId(NetherButterflyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DELAY = SynchedEntityData.defineId(NetherButterflyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> ULTIMATE = SynchedEntityData.defineId(NetherButterflyEntity.class, EntityDataSerializers.BOOLEAN);

    private UUID ownerUuid;
    private int targetEntityId = -1;
    private float damage = 8.0F;
    private boolean healOnHit = false;
    private int lifetime = 110;

    public NetherButterflyEntity(EntityType<? extends NetherButterflyEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static NetherButterflyEntity create(
            ServerLevel level,
            Player owner,
            LivingEntity lockedTarget,
            int slotIndex,
            int delayTicks,
            float damage,
            boolean ultimate,
            boolean healOnHit
    ) {
        NetherButterflyEntity b = new NetherButterflyEntity(ModEntities.NETHER_BUTTERFLY.get(), level);
        b.ownerUuid = owner.getUUID();
        b.targetEntityId = lockedTarget != null ? lockedTarget.getId() : -1;
        b.damage = damage;
        b.healOnHit = healOnHit;
        b.entityData.set(SLOT, slotIndex);
        b.entityData.set(DELAY, delayTicks);
        b.entityData.set(ULTIMATE, ultimate);

        Vec3 offset = hoverOffset(owner, slotIndex, 0.0F);
        b.setPos(owner.position().add(offset));
        b.setYRot(owner.getYRot());
        b.yRotO = owner.getYRot();
        return b;
    }

    private static Vec3 hoverOffset(Player owner, int slot, float age) {
        float yawRad = (float) Math.toRadians(owner.getYRot());
        Vec3 right = new Vec3(-Mth.cos(yawRad), 0.0, -Mth.sin(yawRad));
        Vec3 back = new Vec3(Mth.sin(yawRad), 0.0, -Mth.cos(yawRad));
        float side = (slot % 2 == 0 ? 1.0F : -1.0F) * (0.95F + (slot / 2) * 0.55F);
        float height = 1.35F + (slot % 3) * 0.35F + Mth.sin(age * 0.35F + slot) * 0.14F;
        return right.scale(side).add(back.scale(0.65)).add(0.0, height, 0.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(SLOT, 0);
        builder.define(DELAY, 6);
        builder.define(ULTIMATE, false);
    }

    public int getSlot() { return this.entityData.get(SLOT); }
    public int getDelay() { return this.entityData.get(DELAY); }
    public boolean isUltimate() { return this.entityData.get(ULTIMATE); }

    @Override
    public void tick() {
        super.tick();
        if (this.level() instanceof ServerLevel serverLevel) {
            Player owner = this.ownerUuid != null ? serverLevel.getPlayerByUUID(this.ownerUuid) : null;
            int delay = getDelay();

            if (this.tickCount <= delay && owner != null && owner.isAlive()) {
                Vec3 desired = owner.position().add(hoverOffset(owner, getSlot(), this.tickCount));
                this.setPos(this.position().lerp(desired, 0.55));
                Vec3 look = owner.getLookAngle();
                alignTo(look);
                return;
            }

            LivingEntity target = resolveTarget(serverLevel, owner);
            Vec3 vel = this.getDeltaMovement();
            Vec3 desiredDir;
            if (target != null) {
                desiredDir = target.getBoundingBox().getCenter().subtract(this.position());
                if (desiredDir.lengthSqr() > 1.0E-5) {
                    desiredDir = desiredDir.normalize();
                } else {
                    desiredDir = new Vec3(0, 0, 1);
                }
            } else if (vel.lengthSqr() > 0.01) {
                desiredDir = vel.normalize();
            } else if (owner != null) {
                desiredDir = owner.getLookAngle().normalize();
            } else {
                desiredDir = new Vec3(0, 0, 1);
            }

            double speed = isUltimate() ? 1.48 : 1.24;
            Vec3 nextVel = vel.lengthSqr() < 0.02
                    ? desiredDir.scale(speed)
                    : vel.normalize().lerp(desiredDir, 0.32).normalize().scale(speed);
            this.setDeltaMovement(nextVel);
            alignTo(nextVel);

            Vec3 nextPos = this.position().add(nextVel);
            AABB hitBox = new AABB(this.position(), nextPos).inflate(0.95);
            List<LivingEntity> hits = serverLevel.getEntitiesOfClass(
                    LivingEntity.class, hitBox,
                    e -> e != owner && e.isAlive() && !(e instanceof Player) && (owner == null || !e.isAlliedTo(owner))
            );
            if (!hits.isEmpty()) {
                impact(serverLevel, owner, hits.get(0));
                return;
            }

            this.setPos(nextPos);
            if (this.tickCount >= this.lifetime) {
                this.discard();
            }
        } else {
            this.setPos(this.position().add(this.getDeltaMovement()));
            if (this.tickCount % 2 == 0) {
                this.level().addParticle(ParticleTypes.WITCH, this.getX(), this.getY(), this.getZ(), 0, 0.01, 0);
            }
        }
    }

    private void impact(ServerLevel level, Player owner, LivingEntity primary) {
        Vec3 hitPos = primary.getBoundingBox().getCenter();
        var dmgSrc = owner != null ? level.damageSources().indirectMagic(this, owner) : level.damageSources().magic();

        AABB splashBox = AABB.ofSize(hitPos, 5.0, 3.2, 5.0);
        List<LivingEntity> targets = level.getEntitiesOfClass(
                LivingEntity.class, splashBox,
                e -> e != owner && e.isAlive() && !(e instanceof Player) && (owner == null || !e.isAlliedTo(owner))
                        && e.distanceToSqr(hitPos) <= 2.6 * 2.6
        );
        if (!targets.contains(primary)) {
            targets.add(primary);
        }

        for (LivingEntity victim : targets) {
            if (isUltimate()) {
                CastoriceCombatEngine.annihilateEntity(level, owner, victim, false);
            } else {
                CastoriceCombatEngine.applyButterflyMark(level, victim);
                victim.invulnerableTime = 0;
                float amt = victim == primary ? this.damage : this.damage * 0.55F;
                victim.hurt(dmgSrc, amt);
            }
        }
        if (this.healOnHit && owner != null && owner.getHealth() < owner.getMaxHealth()) {
            owner.heal(0.6F);
        }

        level.sendParticles(ParticleTypes.WITCH, hitPos.x, hitPos.y, hitPos.z, 10, 0.35, 0.35, 0.35, 0.05);
        level.sendParticles(ParticleTypes.END_ROD, hitPos.x, hitPos.y, hitPos.z, 5, 0.25, 0.25, 0.25, 0.04);
        level.playSound(null, hitPos.x, hitPos.y, hitPos.z,
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.50F, 1.65F);
        this.discard();
    }

    private LivingEntity resolveTarget(ServerLevel level, Player owner) {
        if (this.targetEntityId >= 0) {
            Entity e = level.getEntity(this.targetEntityId);
            if (e instanceof LivingEntity living && living.isAlive() && !living.isRemoved()
                    && living.distanceToSqr(this) <= 44.0 * 44.0) {
                return living;
            }
            this.targetEntityId = -1;
        }
        AABB search = this.getBoundingBox().inflate(24.0, 14.0, 24.0);
        return level.getEntitiesOfClass(LivingEntity.class, search,
                        e -> CastoriceCombatEngine.isHostileOrValidTarget(level, owner, e))
                .stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(this)))
                .orElse(null);
    }

    private void alignTo(Vec3 v) {
        double horiz = Math.sqrt(v.x * v.x + v.z * v.z);
        float yaw = (float) (Mth.atan2(v.x, v.z) * (180.0 / Math.PI));
        float pitch = (float) (Mth.atan2(v.y, horiz) * (180.0 / Math.PI));
        this.setYRot(yaw);
        this.setXRot(pitch);
        this.yRotO = yaw;
        this.xRotO = pitch;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) this.ownerUuid = tag.getUUID("Owner");
        this.damage = tag.getFloat("Damage");
        this.healOnHit = tag.getBoolean("HealOnHit");
        this.entityData.set(SLOT, tag.getInt("Slot"));
        this.entityData.set(DELAY, tag.getInt("Delay"));
        this.entityData.set(ULTIMATE, tag.getBoolean("Ultimate"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (this.ownerUuid != null) tag.putUUID("Owner", this.ownerUuid);
        tag.putFloat("Damage", this.damage);
        tag.putBoolean("HealOnHit", this.healOnHit);
        tag.putInt("Slot", getSlot());
        tag.putInt("Delay", getDelay());
        tag.putBoolean("Ultimate", isUltimate());
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 140.0 * 140.0;
    }
}
