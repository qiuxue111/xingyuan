package com.fireflysword.entity;

import com.fireflysword.core.FireflyResonantCombat;
import com.fireflysword.registry.ModEntities;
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

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Native 3D flying crescent sword-wave projectile (萤火月牙剑气波).
 * Pierces enemies along its trajectory at arbitrary roll angle, trails glowing cyan-mint
 * firefly particles, and triggers Complete Combustion siphon & Scorched Earth Resonance on hit!
 */
public class FireflyDriveEntity extends Entity {
	private static final EntityDataAccessor<Float> ROLL = SynchedEntityData.defineId(FireflyDriveEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> SCALE = SynchedEntityData.defineId(FireflyDriveEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Integer> LIFETIME = SynchedEntityData.defineId(FireflyDriveEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> EMPOWERED = SynchedEntityData.defineId(FireflyDriveEntity.class, EntityDataSerializers.BOOLEAN);

	private UUID ownerUuid;
	private float damage = 6.5F;
	private boolean triggerSe = true;
	private boolean carryStarlightRift = false;
	private boolean riftIsJust = false;
	private boolean riftDetonated = false;
	private boolean ultimateAnnihilate = false;
	private final Set<UUID> alreadyHit = new HashSet<>();

	public FireflyDriveEntity(EntityType<? extends FireflyDriveEntity> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	public static FireflyDriveEntity create(
			ServerLevel level,
			Player owner,
			Vec3 origin,
			Vec3 dir,
			float speed,
			float rollDeg,
			float scale,
			float damage,
			int lifetime,
			boolean empowered
	) {
		return create(level, owner, origin, dir, speed, rollDeg, scale, damage, lifetime, empowered, true);
	}

	public static FireflyDriveEntity create(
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
			boolean triggerSe
	) {
		FireflyDriveEntity e = new FireflyDriveEntity(ModEntities.FIREFLY_DRIVE.get(), level);
		e.setPos(origin);
		e.ownerUuid = owner.getUUID();
		e.damage = damage;
		e.triggerSe = triggerSe;
		e.setRoll(rollDeg);
		e.setScale(scale);
		e.setLifetime(lifetime);
		e.setEmpowered(empowered);

		Vec3 norm = dir.lengthSqr() > 1.0E-5 ? dir.normalize() : owner.getLookAngle().normalize();
		e.setDeltaMovement(norm.scale(speed));
		e.alignRotationToVector(norm);
		return e;
	}

	public FireflyDriveEntity withRemoteStarlightRift(boolean isJust) {
		this.carryStarlightRift = true;
		this.riftIsJust = isJust;
		return this;
	}

	public FireflyDriveEntity withUltimateAnnihilation() {
		this.ultimateAnnihilate = true;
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
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(ROLL, 0.0F);
		builder.define(SCALE, 1.35F);
		builder.define(LIFETIME, 200);
		builder.define(EMPOWERED, false);
	}

	public float getRoll() {
		return this.entityData.get(ROLL);
	}

	public void setRoll(float roll) {
		this.entityData.set(ROLL, roll);
	}

	public float getScale() {
		return this.entityData.get(SCALE);
	}

	public void setScale(float scale) {
		this.entityData.set(SCALE, scale);
	}

	public int getLifetime() {
		return this.entityData.get(LIFETIME);
	}

	public void setLifetime(int lifetime) {
		this.entityData.set(LIFETIME, lifetime);
	}

	public boolean isEmpowered() {
		return this.entityData.get(EMPOWERED);
	}

	public void setEmpowered(boolean empowered) {
		this.entityData.set(EMPOWERED, empowered);
	}

	@Override
	public void tick() {
		super.tick();
		Vec3 vel = this.getDeltaMovement();
		// Fast snappy launch for first 10 ticks, then graceful aerodynamic cruise glide so the 10-second wave
		// remains vividly visible in flight (~105 blocks over 200 ticks) without vanishing into unloaded chunks!
		if (this.tickCount > 10) {
			double speed = vel.length();
			if (speed > 0.34) {
				double nextSpeed = Math.max(0.34, speed * 0.985);
				vel = vel.scale(nextSpeed / speed);
				this.setDeltaMovement(vel);
			}
		}
		Vec3 from = this.position();
		Vec3 to = from.add(vel);

		if (vel.lengthSqr() > 1.0E-5) {
			alignRotationToVector(vel);
		}

		if (this.level() instanceof ServerLevel serverLevel) {
			Player owner = this.ownerUuid != null ? serverLevel.getPlayerByUUID(this.ownerUuid) : null;

			// Check solid block impact
			HitResult blockHit = serverLevel.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
			if (blockHit.getType() == HitResult.Type.BLOCK) {
				Vec3 hitPos = blockHit.getLocation();
				if (this.carryStarlightRift && !this.riftDetonated && owner != null) {
					this.riftDetonated = true;
					FireflyResonantCombat.detonateRemoteStarlightRift(serverLevel, owner, hitPos, this.riftIsJust, isEmpowered());
				} else {
					serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, hitPos.x, hitPos.y, hitPos.z, 8, 0.35, 0.35, 0.35, 0.05);
					serverLevel.sendParticles(ParticleTypes.GLOW, hitPos.x, hitPos.y, hitPos.z, 10, 0.4, 0.4, 0.4, 0.04);
				}
				this.discard();
				return;
			}

			// Pierce living enemies along swept segment
			float radius = 0.95F * getScale();
			AABB sweepBox = new AABB(from, to).inflate(radius);
			List<LivingEntity> victims = serverLevel.getEntitiesOfClass(
					LivingEntity.class,
					sweepBox,
					e -> e.isAlive() && (owner == null || (e != owner && !e.isAlliedTo(owner)))
			);
			for (LivingEntity victim : victims) {
				if (this.alreadyHit.add(victim.getUUID())) {
					if (this.ultimateAnnihilate) {
						FireflyResonantCombat.annihilateEntity(serverLevel, owner, victim, true);
						if (this.carryStarlightRift && !this.riftDetonated && owner != null) {
							this.riftDetonated = true;
							FireflyResonantCombat.detonateRemoteStarlightRift(serverLevel, owner, victim.position(), true, true);
						}
						continue;
					}
					boolean wasBurning = victim.isOnFire();
					victim.igniteForSeconds(3.0F);
					victim.invulnerableTime = 0;
					var source = owner != null
							? serverLevel.damageSources().indirectMagic(this, owner)
							: serverLevel.damageSources().magic();
					victim.hurt(source, this.damage);
					if (owner != null && this.triggerSe) {
						boolean remoteSnipe = victim.distanceToSqr(owner) >= 10.0 * 10.0;
						FireflyResonantCombat.onRangedSkillHit(serverLevel, owner, victim, wasBurning, isEmpowered() || remoteSnipe);
					}
					if (this.carryStarlightRift && !this.riftDetonated && owner != null) {
						this.riftDetonated = true;
						FireflyResonantCombat.detonateRemoteStarlightRift(serverLevel, owner, victim.position(), this.riftIsJust, isEmpowered());
					}
					serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME,
							victim.getX(), victim.getY() + victim.getBbHeight() * 0.5, victim.getZ(),
							7, 0.3, 0.35, 0.3, 0.04);
					serverLevel.playSound(null, victim.getX(), victim.getY(), victim.getZ(),
							SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.55F, 1.45F);
				}
			}

			if (this.tickCount >= getLifetime()) {
				if (this.carryStarlightRift && !this.riftDetonated && owner != null) {
					this.riftDetonated = true;
					FireflyResonantCombat.detonateRemoteStarlightRift(serverLevel, owner, to, this.riftIsJust, isEmpowered());
				}
				this.discard();
				return;
			}
		} else {
			// Client-side silky trailing firefly glow motes (throttled cleanly for 10s lifetime multi-wave FPS)
			double spread = 0.45 * getScale();
			if (this.tickCount % 2 == 0) {
				this.level().addParticle(
						ParticleTypes.GLOW,
						from.x + (this.random.nextDouble() - 0.5) * spread,
						from.y + (this.random.nextDouble() - 0.5) * spread,
						from.z + (this.random.nextDouble() - 0.5) * spread,
						-vel.x * 0.08, 0.015, -vel.z * 0.08
				);
			}
			if (this.tickCount % 4 == 0) {
				this.level().addParticle(
						ParticleTypes.SOUL_FIRE_FLAME,
						from.x + (this.random.nextDouble() - 0.5) * spread * 0.7,
						from.y + (this.random.nextDouble() - 0.5) * spread * 0.7,
						from.z + (this.random.nextDouble() - 0.5) * spread * 0.7,
						-vel.x * 0.05, 0.02, -vel.z * 0.05
				);
			}
		}

		this.setPos(to);
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		double r = Math.max(1.5, 2.2 * getScale());
		return this.getBoundingBox().inflate(r);
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 256.0 * 256.0;
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		if (tag.hasUUID("Owner")) {
			this.ownerUuid = tag.getUUID("Owner");
		}
		this.damage = tag.getFloat("Damage");
		this.triggerSe = !tag.contains("TriggerSe") || tag.getBoolean("TriggerSe");
		this.carryStarlightRift = tag.getBoolean("CarryRift");
		this.riftIsJust = tag.getBoolean("RiftJust");
		this.riftDetonated = tag.getBoolean("RiftDetonated");
		this.ultimateAnnihilate = tag.getBoolean("UltimateAnnihilate");
		setRoll(tag.getFloat("Roll"));
		setScale(tag.contains("Scale") ? tag.getFloat("Scale") : 1.35F);
		setLifetime(tag.contains("Lifetime") ? tag.getInt("Lifetime") : 200);
		setEmpowered(tag.getBoolean("Empowered"));
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		if (this.ownerUuid != null) {
			tag.putUUID("Owner", this.ownerUuid);
		}
		tag.putFloat("Damage", this.damage);
		tag.putBoolean("TriggerSe", this.triggerSe);
		tag.putBoolean("CarryRift", this.carryStarlightRift);
		tag.putBoolean("RiftJust", this.riftIsJust);
		tag.putBoolean("RiftDetonated", this.riftDetonated);
		tag.putBoolean("UltimateAnnihilate", this.ultimateAnnihilate);
		tag.putFloat("Roll", getRoll());
		tag.putFloat("Scale", getScale());
		tag.putInt("Lifetime", getLifetime());
		tag.putBoolean("Empowered", isEmpowered());
	}
}
