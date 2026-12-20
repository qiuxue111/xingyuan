package com.castoricescythe.entity;

import com.castoricescythe.registry.ModEntities;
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
 * Synced world-space 3D melee scythe slash VFX matching Video 1:
 * - STYLE_HORIZONTAL_SWEEP (0): Video 1 Beat 1 — wide dark-core neon-magenta horizontal crescent ribbon
 * - STYLE_MOON_VORTEX      (1): Video 1 Beat 2 — 300° vertical-diagonal full-moon obsidian-void vortex + pink-violet rays!
 */
public class ScytheSlashVfxEntity extends Entity {
    public static final int STYLE_HORIZONTAL_SWEEP = 0;
    public static final int STYLE_MOON_VORTEX = 1;

    private static final EntityDataAccessor<Integer> STYLE = SynchedEntityData.defineId(ScytheSlashVfxEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> SCALE = SynchedEntityData.defineId(ScytheSlashVfxEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> LIFETIME = SynchedEntityData.defineId(ScytheSlashVfxEntity.class, EntityDataSerializers.INT);

    public ScytheSlashVfxEntity(EntityType<? extends ScytheSlashVfxEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static void spawn(ServerLevel level, Vec3 pos, float yawDeg, float pitchDeg, int style, float scale) {
        ScytheSlashVfxEntity vfx = new ScytheSlashVfxEntity(ModEntities.SCYTHE_SLASH_VFX.get(), level);
        vfx.setPos(pos);
        vfx.setYRot(yawDeg);
        vfx.setXRot(pitchDeg);
        vfx.yRotO = yawDeg;
        vfx.xRotO = pitchDeg;
        vfx.entityData.set(STYLE, style);
        vfx.entityData.set(SCALE, scale);
        vfx.entityData.set(LIFETIME, style == STYLE_MOON_VORTEX ? 16 : 12);
        level.addFreshEntity(vfx);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(STYLE, STYLE_HORIZONTAL_SWEEP);
        builder.define(SCALE, 1.0F);
        builder.define(LIFETIME, 14);
    }

    public int getStyle() { return this.entityData.get(STYLE); }
    public float getScale() { return this.entityData.get(SCALE); }
    public int getLifetime() { return this.entityData.get(LIFETIME); }

    @Override
    public void tick() {
        super.tick();
        if (this.level() instanceof ServerLevel && this.tickCount >= getLifetime()) {
            this.discard();
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        this.entityData.set(STYLE, tag.getInt("Style"));
        this.entityData.set(SCALE, tag.getFloat("Scale"));
        this.entityData.set(LIFETIME, tag.getInt("Lifetime"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("Style", getStyle());
        tag.putFloat("Scale", getScale());
        tag.putInt("Lifetime", getLifetime());
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 140.0 * 140.0;
    }
}
