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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/**
 * Synced 6.5-second Apocalyptic Cataclysm Domain Entity (焦土灭星 · 天地倾覆).
 * Drives both:
 * - Client-side sky-eclipse color shift, atmospheric storm fog, overhead 90-block celestial halo,
 *   90-block sky-splitting orbital beam, 8 orbital lances, 18 dimension rifts, 48-block shockrings,
 *   and cinematic camera shake (ZERO custom shaderpacks required, ZERO blocks broken!).
 * - Server-side phased annihilation sweeps that one-shot every monster & boss within 48~64 blocks
 *   while preserving all terrain, loot drops, XP orbs, and non-hostile villagers/pets!
 */
public class FireflyCataclysmEntity extends Entity {
	public static final int DEFAULT_LIFETIME = 130; // 6.5 seconds
	public static final int IMPACT_TICK = 12;       // 0.6s dramatic eclipse windup -> orbital beam impact!

	private static final EntityDataAccessor<Float> RADIUS = SynchedEntityData.defineId(FireflyCataclysmEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Integer> LIFETIME = SynchedEntityData.defineId(FireflyCataclysmEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> IS_JUST = SynchedEntityData.defineId(FireflyCataclysmEntity.class, EntityDataSerializers.BOOLEAN);

	private UUID ownerUuid;

	public FireflyCataclysmEntity(EntityType<? extends FireflyCataclysmEntity> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	public static FireflyCataclysmEntity spawn(ServerLevel level, Player owner, Vec3 pos, float radius, boolean isJust) {
		FireflyCataclysmEntity cataclysm = new FireflyCataclysmEntity(ModEntities.FIREFLY_CATACLYSM.get(), level);
		cataclysm.setPos(pos);
		cataclysm.ownerUuid = owner != null ? owner.getUUID() : null;
		cataclysm.setRadius(radius);
		cataclysm.setLifetime(DEFAULT_LIFETIME);
		cataclysm.setJust(isJust);
		level.addFreshEntity(cataclysm);
		return cataclysm;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(RADIUS, 48.0F);
		builder.define(LIFETIME, DEFAULT_LIFETIME);
		builder.define(IS_JUST, false);
	}

	public float getRadius() {
		return this.entityData.get(RADIUS);
	}

	public void setRadius(float radius) {
		this.entityData.set(RADIUS, radius);
	}

	public int getLifetime() {
		return this.entityData.get(LIFETIME);
	}

	public void setLifetime(int lifetime) {
		this.entityData.set(LIFETIME, lifetime);
	}

	public boolean isJust() {
		return this.entityData.get(IS_JUST);
	}

	public void setJust(boolean just) {
		this.entityData.set(IS_JUST, just);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level() instanceof ServerLevel serverLevel) {
			Player owner = this.ownerUuid != null ? serverLevel.getPlayerByUUID(this.ownerUuid) : null;
			float radius = getRadius();

			// Phase 1 (Tick 1): Heavens Eclipse opens — ominous deep cosmic charge sound
			if (this.tickCount == 1) {
				playDomainSound(serverLevel, SoundEvents.WITHER_SPAWN, 1.35F, 0.72F);
				playDomainSound(serverLevel, SoundEvents.BEACON_ACTIVATE, 1.50F, 0.65F);
			}

			// Phase 2 (Tick 12): Sky-Splitting Orbital Beam Drop + Primary Monster Annihilation!
			if (this.tickCount == IMPACT_TICK) {
				playDomainSound(serverLevel, SoundEvents.LIGHTNING_BOLT_THUNDER, 2.20F, 0.68F);
				playDomainSound(serverLevel, SoundEvents.ENDER_DRAGON_GROWL, 1.40F, 0.58F);
				playDomainSound(serverLevel, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 2.00F, 0.62F);
				playDomainSound(serverLevel, SoundEvents.WARDEN_SONIC_BOOM, 1.60F, 0.78F);

				serverLevel.sendParticles(ParticleTypes.FLASH, this.getX(), this.getY() + 2.0, this.getZ(), 2, 0.5, 0.5, 0.5, 0.0);
				annihilateDomainMonsters(serverLevel, owner, radius);
			}

			// Follow-up Orbital Lance Barrage Sweeps (clears any newly spawned / phased / flying mobs!)
			if (this.tickCount == 24 || this.tickCount == 38 || this.tickCount == 54 || this.tickCount == 72) {
				playDomainSound(serverLevel, SoundEvents.LIGHTNING_BOLT_IMPACT, 1.45F, 0.85F + (this.tickCount * 0.005F));
				playDomainSound(serverLevel, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.35F, 0.75F);
				annihilateDomainMonsters(serverLevel, owner, radius);
			}

			if (this.tickCount >= getLifetime()) {
				this.discard();
			}
		} else {
			// Client-side ambient ascending starlight ash & ember motes across the cataclysm horizon
			float radius = getRadius();
			if (this.tickCount >= IMPACT_TICK && this.tickCount <= getLifetime() - 15) {
				int count = this.tickCount < 65 ? 5 : 2;
				for (int i = 0; i < count; i++) {
					double ang = this.random.nextDouble() * Math.PI * 2.0;
					double dist = Math.sqrt(this.random.nextDouble()) * Math.min(radius * 0.65, 28.0);
					double px = this.getX() + Math.cos(ang) * dist;
					double pz = this.getZ() + Math.sin(ang) * dist;
					double py = this.getY() + 0.4 + this.random.nextDouble() * 14.0;
					this.level().addParticle(
							(i % 2 == 0) ? ParticleTypes.END_ROD : ParticleTypes.SOUL_FIRE_FLAME,
							px, py, pz,
							(this.random.nextDouble() - 0.5) * 0.08,
							0.14 + this.random.nextDouble() * 0.16,
							(this.random.nextDouble() - 0.5) * 0.08
					);
				}
			}
		}
	}

	private void annihilateDomainMonsters(ServerLevel level, Player owner, float radius) {
		double r = Math.max(12.0, radius);
		AABB box = new AABB(
				this.getX() - r, this.getY() - 36.0, this.getZ() - r,
				this.getX() + r, this.getY() + 64.0, this.getZ() + r
		);
		List<Entity> candidates = level.getEntities(this, box, e -> e.isAlive() && e != owner);
		double r2 = r * r;
		for (Entity e : candidates) {
			double dx = e.getX() - this.getX();
			double dz = e.getZ() - this.getZ();
			if (dx * dx + dz * dz > r2) {
				continue;
			}
			if (e instanceof LivingEntity living && FireflyResonantCombat.isCataclysmTarget(level, owner, living)) {
				FireflyResonantCombat.annihilateEntity(level, owner, living, false);
			}
		}
	}

	private void playDomainSound(ServerLevel level, net.minecraft.sounds.SoundEvent sound, float vol, float pitch) {
		// Play audibly at both epicenter AND owner location so even 100-block remote cataclysms sound earth-shattering!
		level.playSound(null, this.getX(), this.getY(), this.getZ(), sound, SoundSource.PLAYERS, vol, pitch);
		if (this.ownerUuid != null) {
			Player owner = level.getPlayerByUUID(this.ownerUuid);
			if (owner != null && owner.distanceToSqr(this) > 20.0 * 20.0) {
				level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), sound, SoundSource.PLAYERS, vol * 0.65F, pitch);
			}
		}
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		double r = Math.max(24.0, getRadius() + 18.0);
		return new AABB(
				this.getX() - r, this.getY() - 16.0, this.getZ() - r,
				this.getX() + r, this.getY() + 120.0, this.getZ() + r
		);
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 512.0 * 512.0;
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		if (tag.hasUUID("Owner")) {
			this.ownerUuid = tag.getUUID("Owner");
		}
		setRadius(tag.contains("Radius") ? tag.getFloat("Radius") : 48.0F);
		setLifetime(tag.contains("Lifetime") ? tag.getInt("Lifetime") : DEFAULT_LIFETIME);
		setJust(tag.getBoolean("IsJust"));
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		if (this.ownerUuid != null) {
			tag.putUUID("Owner", this.ownerUuid);
		}
		tag.putFloat("Radius", getRadius());
		tag.putInt("Lifetime", getLifetime());
		tag.putBoolean("IsJust", isJust());
	}
}
