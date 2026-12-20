package com.fireflysword.compat.slashblade;

import mods.flammpfeil.slashblade.RegistryEvents;
import mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.entity.EntityBlisteringSwords;
import mods.flammpfeil.slashblade.entity.EntityDrive;
import mods.flammpfeil.slashblade.entity.EntityJudgementCut;
import mods.flammpfeil.slashblade.entity.EntitySlashEffect;
import mods.flammpfeil.slashblade.slasharts.Drive;
import mods.flammpfeil.slashblade.slasharts.JudgementCut;
import mods.flammpfeil.slashblade.util.AttackManager;
import mods.flammpfeil.slashblade.util.KnockBacks;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Custom SlashBlade SA: "Dying Star Overload · Scorched Starlight" (死星过载 · 焦土星海).
 * Inspired by Firefly / SAM's Complete Combustion finisher ("I will set the seas ablaze!").
 *
 * Phase 1 (Dash & Twin Cross-Drives):
 *   - SAM thruster forward dash with emerald-cyan firefly spark wake & brief fire-resistance guard.
 *   - X-crossed twin Firefly SlashEffects + Drive waves (Just-Frame adds 3-way fan + 4 Blistering Phantom Blades + heal).
 * Phase 2 (Starlight Detonation):
 *   - Locks onto SlashBlade's target (or aim point) and triggers an emerald-cyan Judgement Cut + Scorched Starlight Nova
 *     that ignites and marks enemies with Firefly Weakness (Glowing), priming Scorched Earth Resonance SE chains!
 */
public final class DyingStarOverloadArt {
	public static final int FIREFLY_CYAN = 0x4AF6E8;
	public static final int FIREFLY_MINT = 0x8EF7D4;
	public static final int FIREFLY_EMERALD = 0x34E89E;

	private DyingStarOverloadArt() {
	}

	/**
	 * Phase 1 Tick 1: SAM Thruster Ignition Dash.
	 */
	public static void performThrusterSurge(LivingEntity user, boolean isJust) {
		Vec3 look = user.getLookAngle();
		Vec3 horiz = new Vec3(look.x, 0.0, look.z);
		if (horiz.lengthSqr() < 1.0E-4) {
			horiz = Vec3.directionFromRotation(0.0F, user.getYRot());
		} else {
			horiz = horiz.normalize();
		}

		double dashSpeed = isJust ? 1.38 : 1.08;
		double liftY = user.onGround() ? 0.16 : Math.max(user.getDeltaMovement().y * 0.35, 0.08);
		user.setDeltaMovement(horiz.x * dashSpeed, liftY, horiz.z * dashSpeed);
		user.hurtMarked = true;

		if (!(user.level() instanceof ServerLevel level)) {
			return;
		}

		// Brief SAM armor protection while lunging into enemies
		user.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, isJust ? 120 : 80, 0, false, false, true));
		user.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, isJust ? 25 : 16, 1, false, false, false));

		// Just-Frame release restores 2.0 HP (1 heart), echoing Firefly's Enhanced Skill self-heal
		if (isJust && user.getHealth() < user.getMaxHealth()) {
			user.heal(2.0F);
		}

		// SAM emerald thruster ring burst behind player
		Vec3 origin = user.position().add(0.0, 0.9, 0.0);
		for (int i = 0; i < (isJust ? 18 : 12); i++) {
			double angle = (Math.PI * 2.0 * i) / (isJust ? 18 : 12);
			double rx = Math.cos(angle) * 0.85;
			double rz = Math.sin(angle) * 0.85;
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, origin.x + rx, origin.y, origin.z + rz, 1, 0.05, 0.08, 0.05, 0.04);
			if (i % 2 == 0) {
				level.sendParticles(ParticleTypes.GLOW, origin.x + rx * 0.7, origin.y + 0.15, origin.z + rz * 0.7, 1, 0.06, 0.12, 0.06, 0.03);
			}
		}
		level.sendParticles(ParticleTypes.END_ROD, origin.x, origin.y, origin.z, isJust ? 16 : 10, 0.55, 0.45, 0.55, 0.07);

		level.playSound(null, user.getX(), user.getY(), user.getZ(),
				SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.85F, isJust ? 1.35F : 1.15F);
		level.playSound(null, user.getX(), user.getY(), user.getZ(),
				SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.90F, isJust ? 1.55F : 1.30F);
	}

	/**
	 * Phase 1 Tick 4 / Tick 7: Crossed Luminous Firefly Slash + Drive Waves.
	 */
	public static void performCrossDrive(LivingEntity user, float rollDeg, boolean isJust, boolean secondStrike) {
		if (!(user.level() instanceof ServerLevel level)) {
			return;
		}

		int color = secondStrike ? FIREFLY_MINT : FIREFLY_CYAN;
		double slashRatio = isJust ? 1.35 : 1.05;
		double driveDamage = isJust ? 1.45 : 1.10;

		EntitySlashEffect slash = AttackManager.doSlash(
				user,
				rollDeg,
				color,
				Vec3.ZERO,
				false,
				isJust,
				slashRatio,
				KnockBacks.cancel
		);
		if (slash != null) {
			slash.setBaseSize(isJust ? 1.45F : 1.20F);
		}

		if (isJust && !secondStrike) {
			// Just-Frame opens with a 3-way fan of cyan-mint SAM energy drives!
			float[] fanRolls = new float[] {-36.0F, 0.0F, 36.0F};
			float[] fanYaws = new float[] {-14.0F, 0.0F, 14.0F};
			for (int i = 0; i < fanRolls.length; i++) {
				EntityDrive drive = Drive.doSlash(
						user,
						fanRolls[i],
						fanYaws[i],
						18,
						i == 1 ? FIREFLY_MINT : FIREFLY_CYAN,
						Vec3.ZERO,
						i > 0,
						driveDamage,
						KnockBacks.cancel,
						2.25F
				);
				if (drive != null) {
					drive.setColor(i == 1 ? FIREFLY_MINT : FIREFLY_CYAN);
				}
			}
		} else {
			EntityDrive drive = Drive.doSlash(
					user,
					rollDeg,
					0.0F,
					18,
					color,
					Vec3.ZERO,
					false,
					driveDamage,
					KnockBacks.cancel,
					2.10F
			);
			if (drive != null) {
				drive.setColor(color);
			}
		}

		// Just-Frame second strike summons 4 homing emerald phantom blades!
		if (isJust && secondStrike) {
			for (int i = 0; i < 4; i++) {
				EntityBlisteringSwords ss = new EntityBlisteringSwords(RegistryEvents.BlisteringSwords, level);
				ss.setPos(user.position());
				ss.setOwner(user);
				ss.setColor(i % 2 == 0 ? FIREFLY_CYAN : FIREFLY_EMERALD);
				ss.setRoll(0.0F);
				ss.setDamage(4.5);
				ss.startRiding(user, true);
				ss.setDelay(i + 1);
				level.addFreshEntity(ss);
			}
			level.playSound(null, user.getX(), user.getY(), user.getZ(),
					SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 0.55F, 1.55F);
		}

		Vec3 sparkPos = user.getEyePosition().add(user.getLookAngle().scale(2.2));
		level.sendParticles(ParticleTypes.GLOW, sparkPos.x, sparkPos.y, sparkPos.z, 16, 0.9, 0.55, 0.9, 0.04);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, sparkPos.x, sparkPos.y, sparkPos.z, 10, 0.7, 0.45, 0.7, 0.04);
	}

	/**
	 * Phase 2: Starlight Detonation — Scorched-Earth emerald Judgement Cut + radial firefly nova.
	 */
	public static void performStarlightDetonation(LivingEntity user, boolean isJust, boolean isAftershock) {
		if (!(user.level() instanceof ServerLevel level)) {
			return;
		}

		Vec3 targetPos = resolveTargetPos(level, user, isJust ? 11.0 : 8.5);

		// Unleash dyed emerald-cyan SlashBlade Judgement Cut at target point on primary blast
		if (!isAftershock) {
			EntityJudgementCut jc = JudgementCut.doJudgementCut(user);
			if (jc != null) {
				jc.setPos(targetPos.x, targetPos.y + 0.8, targetPos.z);
				jc.setColor(isJust ? FIREFLY_EMERALD : FIREFLY_CYAN);
				jc.setDamage(isJust ? 1.55 : 1.15);
				jc.setIsCritical(true);
			}
		}

		// Radial Scorched Starlight Detonation (ignites & applies Firefly Glowing weakness mark!)
		double radius = isJust ? (isAftershock ? 5.6 : 5.0) : 4.4;
		float rankBonus = getRankScale(user);
		float baseBladeAtk = BladeStateAccess.of(user.getMainHandItem())
				.map(ISlashBladeState::getBaseAttackModifier)
				.orElse(6.0F);
		float burstDamage = (float) Math.min(26.0, (baseBladeAtk * (isJust ? 1.15 : 0.85) + 4.0) * rankBonus * (isAftershock ? 0.65 : 1.0));

		AABB area = AABB.ofSize(targetPos.add(0.0, 0.9, 0.0), radius * 2.0, 4.2, radius * 2.0);
		List<LivingEntity> victims = level.getEntitiesOfClass(
				LivingEntity.class,
				area,
				e -> e != user && e.isAlive() && !e.isAlliedTo(user) && e.distanceToSqr(targetPos) <= radius * radius + 1.5
		);

		var damageSource = user instanceof Player player
				? level.damageSources().indirectMagic(user, player)
				: level.damageSources().magic();

		for (LivingEntity victim : victims) {
			victim.igniteForSeconds(isJust ? 6.0F : 4.5F);
			victim.addEffect(new MobEffectInstance(MobEffects.GLOWING, 80, 0, false, false, true));
			victim.invulnerableTime = 0;
			victim.hurt(damageSource, burstDamage);

			// Slight inward pull on primary hit, heroic upward pop on aftershock
			Vec3 delta = targetPos.subtract(victim.position());
			if (!isAftershock && delta.horizontalDistanceSqr() > 0.25) {
				Vec3 pull = new Vec3(delta.x, 0.0, delta.z).normalize().scale(0.32);
				victim.push(pull.x, 0.14, pull.z);
			} else if (isAftershock) {
				victim.push(0.0, 0.28, 0.0);
			}
		}

		// Spiral Firefly Starlight Pillar VFX
		int ringSteps = isJust ? 28 : 20;
		for (int i = 0; i < ringSteps; i++) {
			double angle = (Math.PI * 2.0 * i) / ringSteps;
			double r = radius * 0.68;
			double px = targetPos.x + Math.cos(angle) * r;
			double pz = targetPos.z + Math.sin(angle) * r;
			double py = targetPos.y + 0.35 + (i % 4) * 0.35;
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, px, py, pz, 1, 0.08, 0.12, 0.08, 0.04);
			if (i % 2 == 0) {
				level.sendParticles(ParticleTypes.END_ROD, px, py + 0.4, pz, 1, 0.06, 0.18, 0.06, 0.06);
			}
			if (i % 3 == 0) {
				level.sendParticles(ParticleTypes.GLOW, px, py + 0.2, pz, 2, 0.15, 0.25, 0.15, 0.03);
			}
		}
		level.sendParticles(ParticleTypes.FLASH, targetPos.x, targetPos.y + 1.0, targetPos.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ParticleTypes.FLAME, targetPos.x, targetPos.y + 0.6, targetPos.z, isJust ? 24 : 14, 1.3, 0.8, 1.3, 0.06);

		level.playSound(null, targetPos.x, targetPos.y, targetPos.z,
				SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.PLAYERS, 1.0F, isAftershock ? 1.30F : 0.95F);
		level.playSound(null, targetPos.x, targetPos.y, targetPos.z,
				SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.85F, isJust ? 1.45F : 1.20F);
	}

	private static Vec3 resolveTargetPos(ServerLevel level, LivingEntity user, double maxRange) {
		// 1. Prefer SlashBlade's own locked-on target if valid & nearby
		Entity locked = BladeStateAccess.of(user.getMainHandItem())
				.map(state -> state.getTargetEntity(level))
				.orElse(null);
		if (locked != null && locked.isAlive() && locked.distanceToSqr(user) <= (maxRange + 4.0) * (maxRange + 4.0)) {
			return locked.position();
		}

		// 2. Otherwise search along aim line for living hostile
		Vec3 eye = user.getEyePosition();
		Vec3 look = user.getLookAngle().normalize();
		Vec3 end = eye.add(look.scale(maxRange));

		AABB search = user.getBoundingBox().expandTowards(look.scale(maxRange)).inflate(1.8);
		Entity best = null;
		double bestDist = maxRange * maxRange;
		for (Entity e : level.getEntities(user, search, ent -> ent instanceof LivingEntity && ent.isAlive() && !ent.isAlliedTo(user))) {
			var hit = e.getBoundingBox().inflate(0.75).clip(eye, end);
			if (hit.isPresent()) {
				double d2 = eye.distanceToSqr(hit.get());
				if (d2 < bestDist) {
					bestDist = d2;
					best = e;
				}
			}
		}
		if (best != null) {
			return best.position();
		}

		// 3. Fallback: block hit or fixed forward distance
		HitResult blockHit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user));
		if (blockHit.getType() == HitResult.Type.BLOCK) {
			return blockHit.getLocation();
		}
		return user.position().add(new Vec3(look.x, 0.0, look.z).normalize().scale(Math.min(5.0, maxRange)));
	}

	private static float getRankScale(LivingEntity user) {
		var rankData = user.getData(CapabilityConcentrationRank.RANK_POINT.get());
		if (rankData == null) {
			return 1.0F;
		}
		float rankLevel = rankData.getRankLevel(user.level().getGameTime());
		// Smooth scaling from 1.0x (D) up to 1.45x (SSS)
		return 1.0F + Math.min(7.0F, Math.max(0.0F, rankLevel)) * 0.065F;
	}
}
