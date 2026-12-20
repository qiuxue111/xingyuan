package com.castoricescythe.entity;

import com.castoricescythe.registry.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Synced 3D blooming amethyst spider-lily sigil / Mooncocoon shockwave / Pollux dive detonation visual entity.
 */
public class NetherRiftEntity extends Entity {
    public static final int MODE_FLOWER_BURST = 0;
    public static final int MODE_MOONCOCOON = 1;
    public static final int MODE_BREATH_IMPACT = 2;
    public static final int MODE_DIVE_FINALE = 3;

    private static final EntityDataAccessor<Float> RADIUS = SynchedEntityData.defineId(NetherRiftEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> LIFETIME = SynchedEntityData.defineId(NetherRiftEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MODE = SynchedEntityData.defineId(NetherRiftEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> ULTIMATE = SynchedEntityData.defineId(NetherRiftEntity.class, EntityDataSerializers.BOOLEAN);

    public NetherRiftEntity(EntityType<? extends NetherRiftEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static void spawnFlowerBurst(ServerLevel level, Vec3 pos, float radius, boolean ultimate) {
        spawn(level, pos, radius, 34, MODE_FLOWER_BURST, ultimate);
    }

    public static void spawnMooncocoon(ServerLevel level, Vec3 pos, float radius) {
        spawn(level, pos, radius, 38, MODE_MOONCOCOON, false);
    }

    public static void spawnBreathImpact(ServerLevel level, Vec3 pos, float radius, boolean ultimate) {
        spawn(level, pos, radius, 26, MODE_BREATH_IMPACT, ultimate);
    }

    public static void spawnDiveFinale(ServerLevel level, Vec3 pos, float radius, boolean ultimate) {
        spawn(level, pos, radius, 52, MODE_DIVE_FINALE, ultimate);
    }

    private static void spawn(ServerLevel level, Vec3 pos, float radius, int lifetime, int mode, boolean ultimate) {
        NetherRiftEntity rift = new NetherRiftEntity(ModEntities.NETHER_RIFT.get(), level);
        rift.setPos(pos);
        rift.entityData.set(RADIUS, radius);
        rift.entityData.set(LIFETIME, lifetime);
        rift.entityData.set(MODE, mode);
        rift.entityData.set(ULTIMATE, ultimate);
        level.addFreshEntity(rift);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(RADIUS, 5.0F);
        builder.define(LIFETIME, 34);
        builder.define(MODE, MODE_FLOWER_BURST);
        builder.define(ULTIMATE, false);
    }

    public float getRadius() { return this.entityData.get(RADIUS); }
    public int getLifetime() { return this.entityData.get(LIFETIME); }
    public int getMode() { return this.entityData.get(MODE); }
    public boolean isUltimate() { return this.entityData.get(ULTIMATE); }

    @Override
    public void tick() {
        super.tick();
        if (this.level() instanceof ServerLevel) {
            if (this.tickCount >= getLifetime()) {
                this.discard();
            }
        } else if (this.tickCount % 2 == 0) {
            float r = Math.min(getRadius(), 18.0F);
            int count = getMode() == MODE_DIVE_FINALE ? 6 : 2;
            for (int i = 0; i < count; i++) {
                double ang = this.random.nextDouble() * Math.PI * 2.0;
                double d = Math.sqrt(this.random.nextDouble()) * r * 0.7;
                this.level().addParticle(
                        i % 2 == 0 ? ParticleTypes.WITCH : ParticleTypes.END_ROD,
                        this.getX() + Math.cos(ang) * d,
                        this.getY() + 0.3 + this.random.nextDouble() * 2.5,
                        this.getZ() + Math.sin(ang) * d,
                        0, 0.12, 0
                );
            }
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        this.entityData.set(RADIUS, tag.getFloat("Radius"));
        this.entityData.set(LIFETIME, tag.getInt("Lifetime"));
        this.entityData.set(MODE, tag.getInt("Mode"));
        this.entityData.set(ULTIMATE, tag.getBoolean("Ultimate"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putFloat("Radius", getRadius());
        tag.putInt("Lifetime", getLifetime());
        tag.putInt("Mode", getMode());
        tag.putBoolean("Ultimate", isUltimate());
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 220.0 * 220.0;
    }
}
