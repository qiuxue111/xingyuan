package com.cyrenebow.entity;

import com.cyrenebow.core.CyreneCombatEngine;
import com.cyrenebow.core.CyrenePowerScanner;
import com.cyrenebow.registry.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Orbiting Mem-Spirit Crystal Sentinel (忆灵 · 星晶织梦灵) summoned during 【往昔的涟漪】.
 * Smoothly orbits Cyrene's shoulder and fires homing 《花与箭的舞曲》 crystal petal arrows at hostile mobs!
 */
public class MemSpiritEntity extends Entity {
    private static final EntityDataAccessor<Integer> DATA_TIER =
            SynchedEntityData.defineId(MemSpiritEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_SLOT =
            SynchedEntityData.defineId(MemSpiritEntity.class, EntityDataSerializers.INT);

    private UUID ownerUuid;
    private int maxLife = 400;
    private int slotCount = 1;

    public MemSpiritEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static MemSpiritEntity create(ServerLevel level, ServerPlayer owner, int tier, int durationTicks, int slotIdx, int totalSlots) {
        MemSpiritEntity spirit = new MemSpiritEntity(ModEntities.MEM_SPIRIT.get(), level);
        spirit.setPos(owner.getX(), owner.getY() + 1.8, owner.getZ());
        spirit.ownerUuid = owner.getUUID();
        spirit.maxLife = durationTicks;
        spirit.slotCount = Math.max(1, totalSlots);
        spirit.entityData.set(DATA_TIER, tier);
        spirit.entityData.set(DATA_SLOT, slotIdx);
        return spirit;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_TIER, 2);
        builder.define(DATA_SLOT, 0);
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public int getTier() {
        return this.entityData.get(DATA_TIER);
    }

    public int getSlotIndex() {
        return this.entityData.get(DATA_SLOT);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            if (this.tickCount % 3 == 0) {
                this.level().addParticle(ParticleTypes.END_ROD, getX(), getY(), getZ(), 0.0, 0.015, 0.0);
            }
            return;
        }
        if (this.tickCount > this.maxLife) {
            this.discard();
            return;
        }

        ServerLevel sl = (ServerLevel) this.level();
        ServerPlayer owner = ownerUuid == null ? null : sl.getServer().getPlayerList().getPlayer(ownerUuid);
        if (owner == null || !owner.isAlive() || owner.level() != sl) {
            this.discard();
            return;
        }

        // Smooth figure-8 / orbital hover flanking the owner's shoulder
        double phase = (this.tickCount * 0.075) + (getSlotIndex() * Math.PI * 2.0 / Math.max(1, slotCount));
        double radius = 1.65;
        Vec3 targetPos = owner.position().add(
                Math.cos(phase) * radius,
                1.75 + Math.sin(phase * 2.0) * 0.35,
                Math.sin(phase) * radius
        );
        Vec3 next = this.position().lerp(targetPos, 0.25);
        this.setPos(next);

        // Fire homing 《花与箭的舞曲》 crystal arrow every 14 ticks (Tier 3) / 18 ticks (Tier 2)
        int fireInterval = getTier() >= 3 ? 14 : 18;
        if ((this.tickCount + getSlotIndex() * 7) % fireInterval == 0) {
            LivingEntity mob = findTarget(sl, owner, 28.0);
            if (mob != null) {
                Vec3 dir = mob.position().add(0.0, mob.getBbHeight() * 0.5, 0.0).subtract(next).normalize();
                float dmg = (float) (CyrenePowerScanner.getTierDamage(getTier()) * 0.55);
                StarlightArrowEntity bolt = StarlightArrowEntity.create(
                        sl, owner, next, dir.scale(2.8), dmg, StarlightArrowEntity.MODE_PETAL_HOMING, getTier()
                );
                sl.addFreshEntity(bolt);
                sl.playSound(null, next.x, next.y, next.z,
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.45F, 1.9F);
                CyreneCombatEngine.addRecollection(owner, 1);
            }
        }
    }

    private LivingEntity findTarget(ServerLevel sl, ServerPlayer owner, double range) {
        AABB box = owner.getBoundingBox().inflate(range);
        LivingEntity best = null;
        double bestDist = range * range;
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, t -> CyreneCombatEngine.isValidHostileTarget(owner, t))) {
            double d = e.distanceToSqr(owner);
            if (d < bestDist) {
                bestDist = d;
                best = e;
            }
        }
        return best;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) ownerUuid = tag.getUUID("Owner");
        maxLife = Math.max(40, tag.getInt("MaxLife"));
        slotCount = Math.max(1, tag.getInt("SlotCount"));
        this.entityData.set(DATA_TIER, Math.max(2, tag.getInt("Tier")));
        this.entityData.set(DATA_SLOT, tag.getInt("Slot"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
        tag.putInt("MaxLife", maxLife);
        tag.putInt("SlotCount", slotCount);
        tag.putInt("Tier", getTier());
        tag.putInt("Slot", getSlotIndex());
    }
}
