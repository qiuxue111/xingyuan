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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Piercing 3D amethyst crystal crescent reaping wave (紫晶弯月镰气).
 */
public class ScytheCrescentEntity extends Entity {
    private static final EntityDataAccessor<Float> ROLL = SynchedEntityData.defineId(ScytheCrescentEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> SCALE = SynchedEntityData.defineId(ScytheCrescentEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> LIFETIME = SynchedEntityData.defineId(ScytheCrescentEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> EMPOWERED = SynchedEntityData.defineId(ScytheCrescentEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> ULTIMATE = SynchedEntityData.defineId(ScytheCrescentEntity.class, EntityDataSerializers.BOOLEAN);

    private UUID ownerUuid;
    private float damage = 10.0F;
    private boolean healOnHit = false;
    private final Set<UUID> alreadyHit = new HashSet<>();

    public ScytheCrescentEntity(EntityType<? extends ScytheCrescentEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static ScytheCrescentEntity create(
            ServerLevel level,
            Player owner,
            Vec3 origin,
            Vec3 dir,
            float speed,
            float rollDeg,
            float scale,
            float damage,
            int lifetime,
            boolean empowered,
            boolean healOnHit
    ) {
        ScytheCrescentEntity e = new ScytheCrescentEntity(ModEntities.SCYTHE_CRESCENT.get(), level);
        e.setPos(origin);
        e.ownerUuid = owner.getUUID();
        e.damage = damage;
        e.healOnHit = healOnHit;
        e.setRoll(rollDeg);
        e.setScale(scale);
        e.setLifetime(lifetime);
        e.setEmpowered(empowered);

        Vec3 norm = dir.lengthSqr() > 1.0E-5 ? dir.normalize() : owner.getLookAngle().normalize();
        e.setDeltaMovement(norm.scale(speed));
        e.alignRotationToVector(norm);
        return e;
    }

    public ScytheCrescentEntity withUltimateAnnihilation() {
        this.entityData.set(ULTIMATE, true);
        return this;
    }

    private void alignRotationToVector(Vec3 v) {
        double horiz = Math.sqrt(v.x * v.x + v.z * v.z);
        float yaw = (float) (Mth.atan2(v.x, v.z) * (180.0 / Math.PI));
        float pitch = (float) (Mth.atan2(v.y, horiz) * (180.0 / Math.PI));
        this.setYRot(yaw);
        this.setXRot(pitch);
        this.yRotO = yaw;
        this.xRotO = pitch;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(ROLL, 0.0F);
        this.entityData.define(SCALE, 1.35F);
        this.entityData.define(LIFETIME, 160);
        this.entityData.define(EMPOWERED, false);
        this.entityData.define(ULTIMATE, false);
    }

    public float getRoll() { return this.entityData.get(ROLL); }
    public void setRoll(float v) { this.entityData.set(ROLL, v); }
    public float getScale() { return this.entityData.get(SCALE); }
    public void setScale(float v) { this.entityData.set(SCALE, v); }
    public int getLifetime() { return this.entityData.get(LIFETIME); }
    public void setLifetime(int v) { this.entityData.set(LIFETIME, v); }
    public boolean isEmpowered() { return this.entityData.get(EMPOWERED); }
    public void setEmpowered(boolean v) { this.entityData.set(EMPOWERED, v); }
    public boolean isUltimate() { return this.entityData.get(ULTIMATE); }

    @Override
    public void tick() {
        super.tick();
        Vec3 pos = this.position();
        Vec3 vel = this.getDeltaMovement();
        Vec3 next = pos.add(vel);

        if (this.level() instanceof ServerLevel serverLevel) {
            Player owner = this.ownerUuid != null ? serverLevel.getPlayerByUUID(this.ownerUuid) : null;
            float r = Math.max(1.2F, getScale() * 1.15F);
            AABB hitBox = new AABB(pos, next).inflate(r, r * 0.72, r);
            List<Entity> candidates = serverLevel.getEntities(this, hitBox, e -> e.isAlive() && e != owner);
            var dmgSrc = owner != null ? serverLevel.damageSources().indirectMagic(this, owner) : serverLevel.damageSources().magic();

            for (Entity raw : candidates) {
                Entity unwrapped = raw instanceof PartEntity<?> p && p.getParent() != null ? p.getParent() : raw;
                if (!(unwrapped instanceof LivingEntity target) || target == owner || target instanceof Player) {
                    continue;
                }
                if (owner != null && target.isAlliedTo(owner)) {
                    continue;
                }
                if (!this.alreadyHit.add(target.getUUID())) {
                    continue;
                }
                if (isUltimate()) {
                    CastoriceCombatEngine.annihilateEntity(serverLevel, owner, raw, false);
                } else {
                    CastoriceCombatEngine.applyButterflyMark(serverLevel, target);
                    target.invulnerableTime = 0;
                    target.hurt(dmgSrc, this.damage);
                }
                if (this.healOnHit && owner != null && owner.getHealth() < owner.getMaxHealth()) {
                    owner.heal(0.8F);
                }
                serverLevel.sendParticles(ParticleTypes.WITCH, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                        8, 0.35, 0.35, 0.35, 0.04);
                serverLevel.playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55F, 1.45F);
            }

            HitResult clip = serverLevel.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (clip.getType() == HitResult.Type.BLOCK) {
                Vec3 loc = clip.getLocation();
                serverLevel.sendParticles(ParticleTypes.WITCH, loc.x, loc.y, loc.z, 10, 0.35, 0.35, 0.35, 0.05);
                this.discard();
                return;
            }
            this.setPos(next);
            if (this.tickCount >= getLifetime()) {
                this.discard();
            }
        } else {
            this.setPos(next);
            if (this.tickCount % 2 == 0) {
                this.level().addParticle(ParticleTypes.WITCH, pos.x, pos.y, pos.z, 0, 0.02, 0);
                if (isEmpowered() || isUltimate()) {
                    this.level().addParticle(ParticleTypes.END_ROD, pos.x, pos.y, pos.z,
                            (this.random.nextDouble() - 0.5) * 0.04, 0.03, (this.random.nextDouble() - 0.5) * 0.04);
                }
            }
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) this.ownerUuid = tag.getUUID("Owner");
        this.damage = tag.getFloat("Damage");
        this.healOnHit = tag.getBoolean("HealOnHit");
        setRoll(tag.getFloat("Roll"));
        setScale(tag.getFloat("Scale"));
        setLifetime(tag.getInt("Lifetime"));
        setEmpowered(tag.getBoolean("Empowered"));
        this.entityData.set(ULTIMATE, tag.getBoolean("Ultimate"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (this.ownerUuid != null) tag.putUUID("Owner", this.ownerUuid);
        tag.putFloat("Damage", this.damage);
        tag.putBoolean("HealOnHit", this.healOnHit);
        tag.putFloat("Roll", getRoll());
        tag.putFloat("Scale", getScale());
        tag.putInt("Lifetime", getLifetime());
        tag.putBoolean("Empowered", isEmpowered());
        tag.putBoolean("Ultimate", isUltimate());
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 160.0 * 160.0;
    }
}
