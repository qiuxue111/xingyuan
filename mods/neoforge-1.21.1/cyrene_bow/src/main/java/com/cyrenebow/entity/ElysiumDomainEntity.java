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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

/**
 * Skill Domain Entity: 《盛放吧！来世的乐土》 (Elysium of Beyond)
 * Grants allies inside True-Damage bursts on every hit + periodic healing & buffs.
 */
public class ElysiumDomainEntity extends Entity {
    private static final EntityDataAccessor<Float> DATA_RADIUS =
            SynchedEntityData.defineId(ElysiumDomainEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_TIER =
            SynchedEntityData.defineId(ElysiumDomainEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_MAX_LIFE =
            SynchedEntityData.defineId(ElysiumDomainEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_ETERNAL =
            SynchedEntityData.defineId(ElysiumDomainEntity.class, EntityDataSerializers.BOOLEAN);

    private UUID ownerUuid;

    public ElysiumDomainEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static ElysiumDomainEntity create(
            ServerLevel level, ServerPlayer owner, int tier, float radius, int durationTicks, boolean eternal
    ) {
        ElysiumDomainEntity dom = new ElysiumDomainEntity(ModEntities.ELYSIUM_DOMAIN.get(), level);
        dom.setPos(owner.getX(), owner.getY() + 0.05, owner.getZ());
        dom.ownerUuid = owner.getUUID();
        dom.entityData.set(DATA_RADIUS, radius);
        dom.entityData.set(DATA_TIER, tier);
        dom.entityData.set(DATA_MAX_LIFE, durationTicks);
        dom.entityData.set(DATA_ETERNAL, eternal);
        return dom;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_RADIUS, 22.0F);
        builder.define(DATA_TIER, 2);
        builder.define(DATA_MAX_LIFE, 360);
        builder.define(DATA_ETERNAL, false);
    }

    public float getRadius() {
        return this.entityData.get(DATA_RADIUS);
    }

    public int getTier() {
        return this.entityData.get(DATA_TIER);
    }

    public int getMaxLife() {
        return this.entityData.get(DATA_MAX_LIFE);
    }

    public boolean isEternal() {
        return this.entityData.get(DATA_ETERNAL);
    }

    public int getRemainingTicks() {
        return Math.max(0, getMaxLife() - this.tickCount);
    }

    public Player getOwnerPlayer(ServerLevel sl) {
        return ownerUuid == null ? null : sl.getServer().getPlayerList().getPlayer(ownerUuid);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            spawnClientPetals();
            return;
        }
        ServerLevel sl = (ServerLevel) this.level();
        Player owner = getOwnerPlayer(sl);
        if (owner == null || !owner.isAlive() || owner.level() != sl) {
            this.discard();
            return;
        }

        // Immediately clean up any legacy persistent/following Eternal circle saved in older worlds!
        if (isEternal() || this.tickCount >= getMaxLife()) {
            this.discard();
            return;
        }

        // Periodic friendly blessing for ALL friendly living entities & players inside Elysium Domain!
        if (this.tickCount % 40 == 0) {
            float r = getRadius();
            AABB box = new AABB(this.position(), this.position()).inflate(r, 12.0, r);
            for (net.minecraft.world.entity.LivingEntity entity : sl.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, box)) {
                if (entity.distanceToSqr(this) <= r * r && CyreneCombatEngine.isFriendlyEntity(entity)) {
                    entity.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 65, getTier() >= 3 ? 1 : 0, true, false));
                    entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 65, 0, true, false));
                    if (getTier() >= 3) {
                        entity.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 65, 0, true, false));
                    }
                }
            }
        }
    }

    private void spawnClientPetals() {
        float r = getRadius();
        int count = getTier() >= 3 ? 4 : 2;
        for (int i = 0; i < count; i++) {
            double ang = random.nextDouble() * Math.PI * 2.0;
            double dist = Math.sqrt(random.nextDouble()) * r * 0.92;
            double px = getX() + Math.cos(ang) * dist;
            double pz = getZ() + Math.sin(ang) * dist;
            double py = getY() + 0.4 + random.nextDouble() * 4.5;
            this.level().addParticle(i % 2 == 0 ? ParticleTypes.CHERRY_LEAVES : ParticleTypes.END_ROD,
                    px, py, pz, 0.0, 0.035, 0.0);
        }
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        float r = getRadius() + 4.0F;
        return new AABB(getX() - r, getY() - 2.0, getZ() - r, getX() + r, getY() + 38.0, getZ() + r);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) ownerUuid = tag.getUUID("Owner");
        this.entityData.set(DATA_RADIUS, Math.max(8.0F, tag.getFloat("Radius")));
        this.entityData.set(DATA_TIER, Math.max(2, tag.getInt("Tier")));
        this.entityData.set(DATA_MAX_LIFE, Math.max(40, tag.getInt("MaxLife")));
        this.entityData.set(DATA_ETERNAL, tag.getBoolean("Eternal"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
        tag.putFloat("Radius", getRadius());
        tag.putInt("Tier", getTier());
        tag.putInt("MaxLife", getMaxLife());
        tag.putBoolean("Eternal", isEternal());
    }
}
