package com.fireflysword.entity;

import com.fireflysword.registry.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Pure synced 3D VFX entity for Firefly's signature burst effects:
 * - MODE_SUPER_BREAK (0): Fast expanding holographic cyan shockwave ring for SE 2 ("焦土共鸣" 超击破)
 * - MODE_DYING_STAR_CUT (1): Huge Scorched Starlight Judgement Cut Rift (multi-angle 3D giant
 *   FireflySlashParticle slashes + dual tilted energy rings + rising emerald Starlight Pillar!)
 */
public class FireflyNovaEntity extends Entity {
	public static final int MODE_SUPER_BREAK = 0;
	public static final int MODE_DYING_STAR_CUT = 1;

	private static final EntityDataAccessor<Integer> MODE = SynchedEntityData.defineId(FireflyNovaEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Float> MAX_RADIUS = SynchedEntityData.defineId(FireflyNovaEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Integer> LIFETIME = SynchedEntityData.defineId(FireflyNovaEntity.class, EntityDataSerializers.INT);

	public FireflyNovaEntity(EntityType<? extends FireflyNovaEntity> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	public static void spawnSuperBreak(ServerLevel level, Vec3 pos, float maxRadius) {
		FireflyNovaEntity nova = new FireflyNovaEntity(ModEntities.FIREFLY_NOVA.get(), level);
		nova.setPos(pos);
		nova.setMode(MODE_SUPER_BREAK);
		nova.setMaxRadius(maxRadius);
		nova.setLifetime(11);
		level.addFreshEntity(nova);
	}

	public static void spawnDyingStarCut(ServerLevel level, Vec3 pos, float maxRadius, boolean isJust) {
		FireflyNovaEntity nova = new FireflyNovaEntity(ModEntities.FIREFLY_NOVA.get(), level);
		nova.setPos(pos);
		nova.setMode(MODE_DYING_STAR_CUT);
		nova.setMaxRadius(maxRadius);
		nova.setLifetime(isJust ? 18 : 15);
		level.addFreshEntity(nova);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(MODE, MODE_SUPER_BREAK);
		builder.define(MAX_RADIUS, 3.2F);
		builder.define(LIFETIME, 12);
	}

	public int getMode() {
		return this.entityData.get(MODE);
	}

	public void setMode(int mode) {
		this.entityData.set(MODE, mode);
	}

	public float getMaxRadius() {
		return this.entityData.get(MAX_RADIUS);
	}

	public void setMaxRadius(float r) {
		this.entityData.set(MAX_RADIUS, r);
	}

	public int getLifetime() {
		return this.entityData.get(LIFETIME);
	}

	public void setLifetime(int life) {
		this.entityData.set(LIFETIME, life);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			if (getMode() == MODE_DYING_STAR_CUT && this.tickCount <= 10) {
				// Crisp rising luminous firefly sparks complementing the 3D crystal-glass & additive light rift!
				float r = getMaxRadius();
				for (int i = 0; i < 3; i++) {
					double ang = this.random.nextDouble() * Math.PI * 2.0;
					double rad = r * (0.25 + this.random.nextDouble() * 0.65);
					this.level().addParticle(
							ParticleTypes.END_ROD,
							this.getX() + Math.cos(ang) * rad,
							this.getY() + 0.3 + this.random.nextDouble() * 2.4,
							this.getZ() + Math.sin(ang) * rad,
							Math.cos(ang) * 0.05, 0.10 + this.random.nextDouble() * 0.09, Math.sin(ang) * 0.05
					);
				}
				if (this.tickCount % 2 == 0) {
					this.level().addParticle(
							ParticleTypes.GLOW,
							this.getX() + (this.random.nextDouble() - 0.5) * r * 0.9,
							this.getY() + 0.4 + this.random.nextDouble() * 2.2,
							this.getZ() + (this.random.nextDouble() - 0.5) * r * 0.9,
							0.0, 0.08, 0.0
					);
				}
			}
			return;
		}

		if (this.tickCount >= getLifetime()) {
			this.discard();
		}
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		double r = Math.max(2.0, getMaxRadius() + 1.2);
		double h = getMode() == MODE_DYING_STAR_CUT ? 6.5 : 2.5;
		return new AABB(
				this.getX() - r, this.getY() - 1.0, this.getZ() - r,
				this.getX() + r, this.getY() + h, this.getZ() + r
		);
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 256.0 * 256.0;
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		setMode(tag.getInt("Mode"));
		setMaxRadius(tag.contains("MaxRadius") ? tag.getFloat("MaxRadius") : 3.2F);
		setLifetime(tag.contains("Lifetime") ? tag.getInt("Lifetime") : 12);
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		tag.putInt("Mode", getMode());
		tag.putFloat("MaxRadius", getMaxRadius());
		tag.putInt("Lifetime", getLifetime());
	}
}
