package com.fireflysword.compat.slashblade;

import mods.flammpfeil.slashblade.RegistryEvents;
import mods.flammpfeil.slashblade.entity.EntityBlisteringSwords;
import mods.flammpfeil.slashblade.entity.EntityDrive;
import mods.flammpfeil.slashblade.entity.EntityJudgementCut;
import mods.flammpfeil.slashblade.entity.EntitySlashEffect;
import mods.flammpfeil.slashblade.slasharts.Drive;
import mods.flammpfeil.slashblade.slasharts.JudgementCut;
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
 * Soft-dependency bridge into SlashBlade: Resharped 2.2.x.
 * ONLY loaded/invoked when CompatManager.isSlashBladeLoaded() is true!
 *
 * Powers Firefly's standalone SlashBlade-adapted sword (FireflyResonantSwordItem) with genuine
 * SlashBlade skill entities (EntitySlashEffect, EntityDrive, EntityBlisteringSwords, EntityJudgementCut)
 * dyed in Firefly's cyan-mint-emerald palette while keeping our own Firefly Sword 3D model
 * (100% visible in 1st-person and YSM 3rd-person!) and high-FPS custom attack animations intact.
 */
public final class SlashBladeSkillBridge {
	public static final int FIREFLY_CYAN = 0x4AF6E8;
	public static final int FIREFLY_MINT = 0x8EF7D4;
	public static final int FIREFLY_EMERALD = 0x34E89E;

	private SlashBladeSkillBridge() {
	}

	/**
	 * Quick right-click tap: Firefly Twin Cross-Drive (萤火交叉驱波).
	 * Automatically locks onto Sneak-locked target when present!
	 */
	public static void castQuickCrossDrive(ServerLevel level, Player player, LivingEntity lockedTarget, boolean combusting) {
		double dmgMult = combusting ? 1.30 : 1.0;
		Vec3 aimDir = resolveAimDir(player, lockedTarget);
		float[] rolls = new float[] {-34.0F, +34.0F};
		for (int i = 0; i < rolls.length; i++) {
			int color = i == 0 ? FIREFLY_CYAN : FIREFLY_MINT;
			spawnSlashRibbon(level, player, rolls[i], color, combusting, 4.5 * dmgMult, 1.30F);
			EntityDrive drive = Drive.doSlash(
					player,
					rolls[i],
					0.0F,
					18,
					color,
					Vec3.ZERO,
					i > 0,
					5.5 * dmgMult,
					KnockBacks.cancel,
					2.20F
			);
			if (drive != null) {
				drive.setColor(color);
				if (lockedTarget != null) {
					drive.shoot(aimDir.x, aimDir.y, aimDir.z, 2.20F, 0.0F);
				}
			}
		}

		Vec3 sparkPos = player.getEyePosition().add(aimDir.scale(2.1));
		level.sendParticles(ParticleTypes.GLOW, sparkPos.x, sparkPos.y, sparkPos.z, 18, 0.95, 0.55, 0.95, 0.04);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, sparkPos.x, sparkPos.y, sparkPos.z, 10, 0.75, 0.40, 0.75, 0.03);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.90F, 1.18F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.75F, 1.40F);
	}

	/**
	 * Custom SA Phase 1 ("死星过载 · 焦土星海"):
	 * SAM horizontal thruster dash + crossed SlashBlade ribbons & Drives (+4 Blistering Phantom Blades & heal on Just!).
	 */
	public static void castDyingStarPhase1(ServerLevel level, Player player, LivingEntity lockedTarget, boolean isJust, boolean combusting) {
		Vec3 aimDir = resolveAimDir(player, lockedTarget);
		Vec3 horiz = new Vec3(aimDir.x, 0.0, aimDir.z);
		if (horiz.lengthSqr() < 1.0E-4) {
			horiz = Vec3.directionFromRotation(0.0F, player.getYRot());
		} else {
			horiz = horiz.normalize();
		}

		double dashSpeed = isJust ? 1.38 : 1.08;
		double liftY = player.onGround() ? 0.16 : Math.max(player.getDeltaMovement().y * 0.35, 0.08);
		player.setDeltaMovement(horiz.x * dashSpeed, liftY, horiz.z * dashSpeed);
		player.hurtMarked = true;

		// SAM thermal armor shield during dash
		player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, isJust ? 140 : 100, 0, false, false, true));
		player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, isJust ? 28 : 18, 1, false, false, false));

		if (isJust && player.getHealth() < player.getMaxHealth()) {
			player.heal(2.0F);
		}

		double dmgMult = (combusting ? 1.35 : 1.0) * (isJust ? 1.25 : 1.0);
		spawnSlashRibbon(level, player, -38.0F, FIREFLY_CYAN, isJust || combusting, 6.0 * dmgMult, isJust ? 1.70F : 1.45F);
		spawnSlashRibbon(level, player, +38.0F, FIREFLY_MINT, isJust || combusting, 6.0 * dmgMult, isJust ? 1.70F : 1.45F);

		if (isJust) {
			float[] fanRolls = new float[] {-36.0F, 0.0F, +36.0F};
			// Drive.doSlash passes yawOffset directly into Vec3#yRot(float) which takes RADIANS!
			float spreadRad = (float) Math.toRadians(14.0);
			float[] fanYaws = new float[] {-spreadRad, 0.0F, +spreadRad};
			for (int i = 0; i < fanRolls.length; i++) {
				int col = i == 1 ? FIREFLY_MINT : FIREFLY_CYAN;
				EntityDrive drive = Drive.doSlash(
						player,
						fanRolls[i],
						fanYaws[i],
						20,
						col,
						Vec3.ZERO,
						i > 0,
						6.5 * dmgMult,
						KnockBacks.cancel,
						2.30F
				);
				if (drive != null) {
					drive.setColor(col);
					if (lockedTarget != null) {
						Vec3 fanDir = aimDir.yRot(fanYaws[i]);
						drive.shoot(fanDir.x, fanDir.y, fanDir.z, 2.30F, 0.0F);
					}
				}
			}
			// Summon 4 emerald Blistering Phantom Blades that auto-fire at enemies!
			for (int i = 0; i < 4; i++) {
				EntityBlisteringSwords ss = new EntityBlisteringSwords(RegistryEvents.BlisteringSwords, level);
				ss.setPos(player.position());
				ss.setOwner(player);
				ss.setColor(i % 2 == 0 ? FIREFLY_CYAN : FIREFLY_EMERALD);
				ss.setRoll(0.0F);
				ss.setDamage(4.8 * (combusting ? 1.25 : 1.0));
				ss.startRiding(player, true);
				ss.setDelay(i + 1);
				level.addFreshEntity(ss);
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 0.55F, 1.55F);
		} else {
			for (int i = 0; i < 2; i++) {
				float roll = i == 0 ? -36.0F : +36.0F;
				int col = i == 0 ? FIREFLY_CYAN : FIREFLY_MINT;
				EntityDrive drive = Drive.doSlash(
						player,
						roll,
						0.0F,
						18,
						col,
						Vec3.ZERO,
						i > 0,
						6.0 * dmgMult,
						KnockBacks.cancel,
						2.15F
				);
				if (drive != null) {
					drive.setColor(col);
					if (lockedTarget != null) {
						drive.shoot(aimDir.x, aimDir.y, aimDir.z, 2.15F, 0.0F);
					}
				}
			}
		}

		// SAM emerald thruster ring burst behind player
		Vec3 origin = player.position().add(0.0, 0.9, 0.0);
		int count = isJust ? 18 : 12;
		for (int i = 0; i < count; i++) {
			double angle = (Math.PI * 2.0 * i) / count;
			double rx = Math.cos(angle) * 0.90;
			double rz = Math.sin(angle) * 0.90;
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, origin.x + rx, origin.y, origin.z + rz, 1, 0.05, 0.08, 0.05, 0.04);
			if (i % 2 == 0) {
				level.sendParticles(ParticleTypes.GLOW, origin.x + rx * 0.7, origin.y + 0.15, origin.z + rz * 0.7, 1, 0.06, 0.12, 0.06, 0.03);
			}
		}
		level.sendParticles(ParticleTypes.END_ROD, origin.x, origin.y, origin.z, isJust ? 18 : 10, 0.55, 0.45, 0.55, 0.07);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.90F, isJust ? 1.35F : 1.15F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.90F, isJust ? 1.55F : 1.30F);
	}

	/**
	 * Custom SA Phase 2 ("死星过载 · 焦土爆裂"):
	 * Unleashes an emerald-cyan SlashBlade Judgement Cut + radial Scorched Starlight Nova
	 * centered on the Sneak-locked enemy (or aimed point up to 16 blocks away)!
	 */
	public static List<LivingEntity> castDyingStarDetonation(
			ServerLevel level,
			Player player,
			LivingEntity lockedTarget,
			boolean isJust,
			boolean isAftershock,
			boolean combusting
	) {
		Vec3 targetPos = resolveTargetPos(level, player, lockedTarget, isJust ? 16.0 : 12.0);

		if (!isAftershock) {
			EntityJudgementCut jc = JudgementCut.doJudgementCut(player);
			if (jc != null) {
				jc.setPos(targetPos.x, targetPos.y + 0.85, targetPos.z);
				jc.setColor(isJust ? FIREFLY_EMERALD : FIREFLY_CYAN);
				jc.setDamage((isJust ? 7.5 : 5.5) * (combusting ? 1.30 : 1.0));
				jc.setIsCritical(true);
			}
		}

		double radius = isJust ? (isAftershock ? 5.6 : 5.1) : 4.5;
		float burstDamage = (float) ((isJust ? 11.5 : 8.5) * (combusting ? 1.32 : 1.0) * (isAftershock ? 0.65 : 1.0));

		AABB area = AABB.ofSize(targetPos.add(0.0, 0.9, 0.0), radius * 2.0, 4.2, radius * 2.0);
		List<LivingEntity> victims = level.getEntitiesOfClass(
				LivingEntity.class,
				area,
				e -> e != player && e.isAlive() && !e.isAlliedTo(player) && e.distanceToSqr(targetPos) <= radius * radius + 1.5
		);

		var damageSource = level.damageSources().indirectMagic(player, player);
		for (LivingEntity victim : victims) {
			victim.igniteForSeconds(isJust ? 6.0F : 4.5F);
			victim.addEffect(new MobEffectInstance(MobEffects.GLOWING, 80, 0, false, false, true));
			victim.invulnerableTime = 0;
			victim.hurt(damageSource, burstDamage);

			Vec3 delta = targetPos.subtract(victim.position());
			if (!isAftershock && delta.horizontalDistanceSqr() > 0.25) {
				Vec3 pull = new Vec3(delta.x, 0.0, delta.z).normalize().scale(0.32);
				victim.push(pull.x, 0.14, pull.z);
			} else if (isAftershock) {
				victim.push(0.0, 0.28, 0.0);
			}
		}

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
		return victims;
	}

	private static void spawnSlashRibbon(
			ServerLevel level,
			Player player,
			float rollDeg,
			int color,
			boolean isCrit,
			double damage,
			float baseSize
	) {
		EntitySlashEffect slash = new EntitySlashEffect(RegistryEvents.SlashEffect, level);
		Vec3 pos = player.position().add(0.0, player.getEyeHeight() * 0.72, 0.0)
				.add(player.getLookAngle().scale(0.85));
		slash.setPos(pos);
		slash.setOwner(player);
		slash.setRotationRoll(rollDeg);
		slash.setYRot(player.getYRot());
		slash.setXRot(0.0F);
		slash.setColor(color);
		slash.setMute(false);
		slash.setIsCritical(isCrit);
		slash.setDamage(damage);
		slash.setKnockBack(KnockBacks.cancel);
		slash.setBaseSize(baseSize);
		slash.setRank(isCrit ? 6.0F : 3.5F);
		level.addFreshEntity(slash);
	}

	private static Vec3 resolveAimDir(Player player, LivingEntity lockedTarget) {
		if (lockedTarget != null && lockedTarget.isAlive() && lockedTarget.distanceToSqr(player) <= 28.0 * 28.0) {
			Vec3 delta = lockedTarget.getBoundingBox().getCenter().subtract(player.getEyePosition());
			if (delta.lengthSqr() > 1.0E-4) {
				return delta.normalize();
			}
		}
		return player.getLookAngle().normalize();
	}

	private static Vec3 resolveTargetPos(ServerLevel level, Player player, LivingEntity lockedTarget, double range) {
		if (lockedTarget != null && lockedTarget.isAlive() && lockedTarget.distanceToSqr(player) <= 28.0 * 28.0) {
			return lockedTarget.position();
		}

		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle().normalize();
		Vec3 end = eye.add(look.scale(range));

		AABB search = player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.8);
		Entity best = null;
		double bestDist = range * range;
		for (Entity e : level.getEntities(player, search, ent -> ent instanceof LivingEntity && ent.isAlive() && !ent.isAlliedTo(player))) {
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

		HitResult blockHit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (blockHit.getType() == HitResult.Type.BLOCK) {
			return blockHit.getLocation();
		}
		return player.position().add(new Vec3(look.x, 0.0, look.z).normalize().scale(Math.min(5.5, range)));
	}
}
