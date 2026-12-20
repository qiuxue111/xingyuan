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

import java.util.List;
import java.util.UUID;

/**
 * Native 3D hovering & homing SAM Phantom Firefly Blade (流萤青焰幻影光刃).
 * Summoned in an arc behind the player during Just-Frame SA, aims at the locked/crosshair enemy,
 * then rockets forward with homing guidance and detonates with a luminous cyan impact burst!
 */
public class FireflyPhantomSwordEntity extends Entity {
	private static final EntityDataAccessor<Boolean> FIRED = SynchedEntityData.defineId(FireflyPhantomSwordEntity.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Integer> SLOT_INDEX = SynchedEntityData.defineId(FireflyPhantomSwordEntity.class, EntityDataSerializers.INT);

	private UUID ownerUuid;
	private int targetEntityId = -1;
	private int delayTicks = 6;
	private float damage = 5.8F;
	private int flightTicks = 0;

	public FireflyPhantomSwordEntity(EntityType<? extends FireflyPhantomSwordEntity> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	public static FireflyPhantomSwordEntity create(
			ServerLevel level,
			Player owner,
			LivingEntity initialTarget,
			int slotIndex,
			int delayTicks,
			float damage
	) {
		FireflyPhantomSwordEntity e = new FireflyPhantomSwordEntity(ModEntities.FIREFLY_PHANTOM_SWORD.get(), level);
		e.ownerUuid = owner.getUUID();
		e.targetEntityId = initialTarget != null ? initialTarget.getId() : -1;
		e.delayTicks = delayTicks;
		e.damage = damage;
		e.setSlotIndex(slotIndex);
		e.setFired(false);
		Vec3 hover = computeHoverPos(owner, slotIndex);
		e.setPos(hover);
		Vec3 aim = computeAimDir(level, owner, initialTarget, hover);
		e.alignToVector(aim);
		return e;
	}

	private static Vec3 computeHoverPos(Player owner, int slot) {
		// 4-blade symmetrical SAM halo arc hovering above/behind shoulders
		float yawRad = (float) Math.toRadians(owner.getYRot());
		Vec3 fwd = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad));
		Vec3 right = new Vec3(-Mth.cos(yawRad), 0.0, -Mth.sin(yawRad));

		double[] sideOffsets = new double[] {-1.35, -0.68, +0.68, +1.35};
		double[] heightOffsets = new double[] {1.55, 2.05, 2.05, 1.55};
		int idx = Math.floorMod(slot, 4);
		return owner.position()
				.add(right.scale(sideOffsets[idx]))
				.add(fwd.scale(-0.55))
				.add(0.0, heightOffsets[idx], 0.0);
	}

	private static Vec3 computeAimDir(ServerLevel level, Player owner, LivingEntity locked, Vec3 from) {
		if (locked != null && locked.isAlive() && !locked.isRemoved() && locked.distanceToSqr(owner) <= 72.0 * 72.0) {
			Vec3 d = locked.getBoundingBox().getCenter().subtract(from);
			if (d.lengthSqr() > 1.0E-4) {
				return d.normalize();
			}
		}
		// Fallback: find nearest living enemy along player's aim ray up to 96 blocks
		Vec3 eye = owner.getEyePosition();
		Vec3 look = owner.getLookAngle().normalize();
		Vec3 end = eye.add(look.scale(96.0));
		AABB search = owner.getBoundingBox().expandTowards(look.scale(96.0)).inflate(3.0);
		LivingEntity best = null;
		double bestDist = 96.0 * 96.0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, search,
				ent -> ent != owner && ent.isAlive() && !ent.isAlliedTo(owner))) {
			var hit = e.getBoundingBox().inflate(0.9).clip(eye, end);
			if (hit.isPresent()) {
				double d2 = eye.distanceToSqr(hit.get());
				if (d2 < bestDist) {
					bestDist = d2;
					best = e;
				}
			}
		}
		if (best != null) {
			return best.getBoundingBox().getCenter().subtract(from).normalize();
		}
		return end.subtract(from).normalize();
	}

	private void alignToVector(Vec3 v) {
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
		builder.define(FIRED, false);
		builder.define(SLOT_INDEX, 0);
	}

	public boolean isFired() {
		return this.entityData.get(FIRED);
	}

	public void setFired(boolean fired) {
		this.entityData.set(FIRED, fired);
	}

	public int getSlotIndex() {
		return this.entityData.get(SLOT_INDEX);
	}

	public void setSlotIndex(int slot) {
		this.entityData.set(SLOT_INDEX, slot);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level() instanceof ServerLevel serverLevel) {
			Player owner = this.ownerUuid != null ? serverLevel.getPlayerByUUID(this.ownerUuid) : null;
			LivingEntity target = resolveTarget(serverLevel, owner);

			if (!isFired()) {
				if (owner == null || !owner.isAlive()) {
					this.discard();
					return;
				}
				Vec3 hover = computeHoverPos(owner, getSlotIndex());
				this.setPos(hover);
				Vec3 aim = computeAimDir(serverLevel, owner, target, hover);
				alignToVector(aim);

				if (this.tickCount >= this.delayTicks) {
					setFired(true);
					this.setDeltaMovement(aim.scale(2.45));
					this.hasImpulse = true;
					this.hurtMarked = true;
					serverLevel.playSound(null, hover.x, hover.y, hover.z,
							SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.55F, 1.55F + getSlotIndex() * 0.08F);
					serverLevel.sendParticles(ParticleTypes.END_ROD, hover.x, hover.y, hover.z, 5, 0.15, 0.15, 0.15, 0.05);
				}
				return;
			}

			// Fired state: smooth homing guidance toward live target up to long range + collision detection
			this.flightTicks++;
			Vec3 vel = this.getDeltaMovement();
			if (target != null && target.isAlive() && this.flightTicks <= 45) {
				Vec3 toTarget = target.getBoundingBox().getCenter().subtract(this.position());
				if (toTarget.lengthSqr() > 0.25) {
					Vec3 desired = toTarget.normalize().scale(2.55);
					vel = vel.scale(0.68).add(desired.scale(0.32));
					this.setDeltaMovement(vel);
				}
			}
			if (vel.lengthSqr() > 1.0E-5) {
				alignToVector(vel);
			}

			Vec3 from = this.position();
			Vec3 to = from.add(vel);

			// Hit enemy check
			AABB sweep = new AABB(from, to).inflate(0.70);
			List<LivingEntity> hits = serverLevel.getEntitiesOfClass(
					LivingEntity.class,
					sweep,
					e -> e.isAlive() && (owner == null || (e != owner && !e.isAlliedTo(owner)))
			);
			if (!hits.isEmpty()) {
				LivingEntity victim = hits.getFirst();
				if (this.damage >= 50000.0F && owner != null) {
					FireflyResonantCombat.annihilateEntity(serverLevel, owner, victim, true);
					detonateImpact(serverLevel, victim.getBoundingBox().getCenter());
					this.discard();
					return;
				}
				boolean wasBurning = victim.isOnFire();
				victim.igniteForSeconds(3.5F);
				victim.invulnerableTime = 0;
				var source = owner != null
						? serverLevel.damageSources().indirectMagic(this, owner)
						: serverLevel.damageSources().magic();
				victim.hurt(source, this.damage);
				if (owner != null) {
					FireflyResonantCombat.onRangedSkillHit(serverLevel, owner, victim, wasBurning, true);
				}
				detonateImpact(serverLevel, victim.getBoundingBox().getCenter());
				this.discard();
				return;
			}

			// Solid block impact check
			HitResult blockHit = serverLevel.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
			if (blockHit.getType() == HitResult.Type.BLOCK) {
				detonateImpact(serverLevel, blockHit.getLocation());
				this.discard();
				return;
			}

			this.setPos(to);
			if (this.flightTicks >= 65) {
				this.discard();
			}
		} else {
			// Client movement & glowing trail
			Vec3 vel = this.getDeltaMovement();
			if (isFired()) {
				if (vel.lengthSqr() > 1.0E-5) {
					alignToVector(vel);
				}
				this.setPos(this.position().add(vel));
				this.level().addParticle(ParticleTypes.END_ROD, this.getX(), this.getY(), this.getZ(), 0.0, 0.0, 0.0);
				this.level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY(), this.getZ(), -vel.x * 0.05, 0.01, -vel.z * 0.05);
			} else if (this.tickCount % 3 == 0) {
				this.level().addParticle(ParticleTypes.GLOW, this.getX(), this.getY(), this.getZ(), 0.0, 0.02, 0.0);
			}
		}
	}

	private void detonateImpact(ServerLevel level, Vec3 pos) {
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.x, pos.y, pos.z, 10, 0.30, 0.30, 0.30, 0.06);
		level.sendParticles(ParticleTypes.END_ROD, pos.x, pos.y, pos.z, 6, 0.25, 0.25, 0.25, 0.07);
		level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.65F, 1.65F);
	}

	private LivingEntity resolveTarget(ServerLevel level, Player owner) {
		if (owner != null) {
			LivingEntity liveLock = FireflyResonantCombat.getLockedTarget(level, owner);
			if (liveLock != null) {
				this.targetEntityId = liveLock.getId();
				return liveLock;
			}
		}
		if (this.targetEntityId >= 0) {
			Entity e = level.getEntity(this.targetEntityId);
			if (e instanceof LivingEntity living && living.isAlive() && !living.isRemoved()) {
				return living;
			}
		}
		return null;
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		return this.getBoundingBox().inflate(1.5);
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
		this.targetEntityId = tag.getInt("TargetId");
		this.delayTicks = tag.getInt("Delay");
		this.damage = tag.getFloat("Damage");
		setFired(tag.getBoolean("Fired"));
		setSlotIndex(tag.getInt("Slot"));
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		if (this.ownerUuid != null) {
			tag.putUUID("Owner", this.ownerUuid);
		}
		tag.putInt("TargetId", this.targetEntityId);
		tag.putInt("Delay", this.delayTicks);
		tag.putFloat("Damage", this.damage);
		tag.putBoolean("Fired", isFired());
		tag.putInt("Slot", getSlotIndex());
	}
}
