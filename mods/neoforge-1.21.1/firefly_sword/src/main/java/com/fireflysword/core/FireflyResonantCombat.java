package com.fireflysword.core;

import com.fireflysword.entity.FireflyCataclysmEntity;
import com.fireflysword.entity.FireflyDriveEntity;
import com.fireflysword.entity.FireflyNovaEntity;
import com.fireflysword.entity.FireflyPhantomSwordEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Pure NeoForge server-side combat engine powering Firefly's sword abilities (v2.4.0):
 * - Zero-CD RMB ranged attacks & charged SA ("死星过载 · 焦土星海") with Just-Frame golden window
 * - 100% Native Custom 3D Firefly VFX Entities (FireflyDriveEntity crescent sword-waves,
 *   FireflyPhantomSwordEntity hovering/homing SAM crystal blades, and FireflyNovaEntity
 *   Scorched Starlight Judgement Rift + Super Break holographic shockwave rings!)
 * - 2 Custom SEs: "完全燃烧" (Lv.20) & "焦土共鸣" (Lv.30)
 * - Sneak Lock-On server target sync & SAM Thruster Dodge Dash / Locked Air-Trick Blink with Perfect Dodge i-frames!
 */
public final class FireflyResonantCombat {
	public static final int SE_COMBUSTION_REQ_LEVEL = 20;
	public static final int SE_SCORCHED_REQ_LEVEL = 30;

	private static final long HEAT_DECAY_DELAY_TICKS = 100L;     // 5s out of combat before heat decays
	private static final long SIPHON_COOLDOWN_TICKS = 30L;       // 1.5s heal siphon cooldown
	private static final long SUPER_BREAK_COOLDOWN_TICKS = 30L;  // 1.5s per-target Super Break cooldown
	private static final long QUICK_TAP_MIN_GAP_TICKS = 4L;      // 0.2s silent anti-spam guard (no gray CD bar!)
	private static final long DODGE_MIN_GAP_TICKS = 10L;         // 0.5s dodge rhythm guard
	private static final long DODGE_IFRAME_TICKS = 8L;           // 0.4s invulnerability frames on SAM dodge

	private static final Map<UUID, HeatState> PLAYER_HEAT = new ConcurrentHashMap<>();
	private static final Map<UUID, Integer> LOCKED_TARGET_IDS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_SIPHON_TICK = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_SUPER_BREAK_TICK = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_QUICK_DRIVE_TICK = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_DODGE_TICK = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> DODGE_IFRAME_UNTIL = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_PERFECT_DODGE_TICK = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> ULT_PRIME_UNTIL = new ConcurrentHashMap<>();
	private static final Map<UUID, Boolean> ULT_CHARGING = new ConcurrentHashMap<>();
	private static final long ULT_PRIME_WINDOW_TICKS = 24L;
	private static final Queue<ScheduledAction> SCHEDULED_ACTIONS = new ConcurrentLinkedQueue<>();

	private FireflyResonantCombat() {
	}

	private static final class HeatState {
		int heat;
		long lastCombatTick;
	}

	private record ScheduledAction(ServerLevel level, long runAtTick, Runnable action) {
	}

	// =========================================================================
	// Sneak Lock-On Target Tracking
	// =========================================================================

	public static void startUltimateKeyCharge(ServerPlayer player) {
		if (player == null || !(player.getMainHandItem().getItem() instanceof com.fireflysword.item.FireflyUltimateSwordItem)) {
			return;
		}
		long now = player.level().getGameTime();
		ULT_PRIME_UNTIL.put(player.getUUID(), now);
		ULT_CHARGING.put(player.getUUID(), Boolean.TRUE);
	}

	public static void cancelUltimateKeyCharge(ServerPlayer player) {
		if (player == null) return;
		ULT_PRIME_UNTIL.remove(player.getUUID());
		ULT_CHARGING.remove(player.getUUID());
	}

	public static void releaseUltimateKeyCharge(ServerPlayer player) {
		if (player == null) return;
		UUID id = player.getUUID();
		Long startTick = ULT_PRIME_UNTIL.remove(id);
		boolean wasCharging = Boolean.TRUE.equals(ULT_CHARGING.remove(id));
		if (!wasCharging || startTick == null) return;
		if (!(player.getMainHandItem().getItem() instanceof com.fireflysword.item.FireflyUltimateSwordItem)) {
			return;
		}
		long elapsed = player.level().getGameTime() - startTick;
		if (elapsed < 9L) {
			return;
		}
		boolean isJust = elapsed >= 14L && elapsed <= 24L;
		player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
		castScorchedStarApocalypse(player.serverLevel(), player, isJust);
	}

	public static boolean isUltimateCharging(Player player) {
		return player != null && Boolean.TRUE.equals(ULT_CHARGING.get(player.getUUID()));
	}

	public static boolean consumeUltimateCharge(Player player) {
		return player != null && Boolean.TRUE.equals(ULT_CHARGING.remove(player.getUUID()));
	}

	public static void setLockedTargetId(UUID playerId, int entityId) {
		if (entityId < 0) {
			LOCKED_TARGET_IDS.remove(playerId);
		} else {
			LOCKED_TARGET_IDS.put(playerId, entityId);
		}
	}

	public static LivingEntity getLockedTarget(ServerLevel level, Player player) {
		Integer id = LOCKED_TARGET_IDS.get(player.getUUID());
		if (id == null || id < 0) {
			return null;
		}
		Entity e = level.getEntity(id);
		if (e instanceof LivingEntity living && living.isAlive() && !living.isRemoved()
				&& living != player && living.distanceToSqr(player) <= 72.0 * 72.0) {
			return living;
		}
		LOCKED_TARGET_IDS.remove(player.getUUID());
		return null;
	}

	// =========================================================================
	// SAM Thruster Dodge Dash / Locked Air-Trick Blink + Perfect Dodge i-frames
	// =========================================================================

	public static void performSamDodgeDash(ServerLevel level, ServerPlayer player, float forward, float strafe, boolean sneaking) {
		long now = level.getGameTime();
		if (!tryConsumeCooldown(LAST_DODGE_TICK, player.getUUID(), now, DODGE_MIN_GAP_TICKS)) {
			return;
		}

		// Grant 8 ticks (0.4s) of invulnerability frames + cancel accumulated fall damage
		DODGE_IFRAME_UNTIL.put(player.getUUID(), now + DODGE_IFRAME_TICKS);
		player.fallDistance = 0.0F;

		Vec3 startPos = player.position();
		LivingEntity locked = sneaking ? getLockedTarget(level, player) : null;

		// 1. Shift + W + V while locked onto enemy: SAM Air-Trick Blink right into melee range!
		if (sneaking && forward > 0.2F && locked != null && locked.distanceToSqr(player) <= 42.0 * 42.0) {
			Vec3 toTarget = locked.position().subtract(startPos);
			Vec3 horizDir = new Vec3(toTarget.x, 0.0, toTarget.z);
			double dist = horizDir.length();
			if (dist > 2.2) {
				Vec3 norm = horizDir.scale(1.0 / dist);
				Vec3 dest = locked.position().subtract(norm.scale(1.65));
				// Keep destination safe against solid blocks by clipping along line from player eye
				HitResult blockClip = level.clip(new ClipContext(
						player.getEyePosition(),
						dest.add(0.0, 1.0, 0.0),
						ClipContext.Block.COLLIDER,
						ClipContext.Fluid.NONE,
						player
				));
				if (blockClip.getType() == HitResult.Type.BLOCK) {
					dest = blockClip.getLocation().subtract(norm.scale(0.8));
				}

				spawnDashTrail(level, startPos.add(0.0, 0.9, 0.0), dest.add(0.0, 0.9, 0.0), 18);
				player.teleportTo(dest.x, dest.y + 0.12, dest.z);
				player.setDeltaMovement(norm.x * 0.35, 0.12, norm.z * 0.35);
				player.hurtMarked = true;
				player.fallDistance = 0.0F;

				level.playSound(null, dest.x, dest.y, dest.z,
						SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 0.70F, 1.45F);
				level.playSound(null, dest.x, dest.y, dest.z,
						SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.55F, 1.55F);
				return;
			}
		}

		// 2. Directional SAM Thruster Dash (WASD relative to yaw; Shift+S = crisp backstep)
		float yawRad = (float) Math.toRadians(player.getYRot());
		Vec3 fwdVec = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad));
		Vec3 leftVec = new Vec3(Mth.cos(yawRad), 0.0, Mth.sin(yawRad));

		Vec3 dir;
		boolean isBackstep = sneaking && forward < -0.2F;
		if (Math.abs(forward) < 0.05F && Math.abs(strafe) < 0.05F) {
			dir = fwdVec;
		} else {
			dir = fwdVec.scale(forward).add(leftVec.scale(strafe));
			if (dir.lengthSqr() < 1.0E-4) {
				dir = fwdVec;
			} else {
				dir = dir.normalize();
			}
		}

		double dashSpeed = isBackstep ? 1.25 : 1.38;
		double liftY = player.onGround() ? (isBackstep ? 0.24 : 0.16) : Math.max(player.getDeltaMovement().y * 0.25, 0.10);
		player.setDeltaMovement(dir.x * dashSpeed, liftY, dir.z * dashSpeed);
		player.hurtMarked = true;

		spawnDashTrail(level, startPos.add(0.0, 0.85, 0.0), startPos.add(dir.scale(2.6)).add(0.0, 0.85, 0.0), 12);
		level.playSound(null, startPos.x, startPos.y, startPos.z,
				SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 0.70F, 1.45F);
		level.playSound(null, startPos.x, startPos.y, startPos.z,
				SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.65F, 1.60F);
	}

	/**
	 * Intercepts incoming damage during SAM Dodge i-frames to trigger Perfect Dodge!
	 */
	@SubscribeEvent
	public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer player)) {
			return;
		}
		if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return;
		}
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		Long until = DODGE_IFRAME_UNTIL.get(player.getUUID());
		long now = level.getGameTime();
		if (until == null || now > until) {
			return;
		}

		event.setCanceled(true);
		// Trigger Perfect Dodge celebration & instant +30 Combustion Heat (once per dodge window)
		if (tryConsumeCooldown(LAST_PERFECT_DODGE_TICK, player.getUUID(), now, DODGE_IFRAME_TICKS)) {
			addCombatHeat(player, now, 30);
			level.sendParticles(ParticleTypes.FLASH, player.getX(), player.getY() + 1.0, player.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
			level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.0, player.getZ(), 14, 0.65, 0.55, 0.65, 0.08);
			level.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.90F, 1.85F);
		}
	}

	// =========================================================================
	// SE 1 (Complete Combustion) & SE 2 (Scorched Earth Resonance)
	// =========================================================================

	public static boolean isSeEffective(Player player, int reqLevel) {
		return player.isCreative() || player.experienceLevel >= reqLevel;
	}

	public static boolean isInCompleteCombustion(Player player, long gameTime) {
		if (!isSeEffective(player, SE_COMBUSTION_REQ_LEVEL)) {
			return false;
		}
		float hpRatio = player.getHealth() / Math.max(1.0F, player.getMaxHealth());
		if (hpRatio <= 0.65F) {
			return true;
		}
		return getCurrentHeat(player.getUUID(), gameTime) >= 50;
	}

	public static int getCurrentHeat(UUID playerId, long gameTime) {
		HeatState hs = PLAYER_HEAT.get(playerId);
		if (hs == null) {
			return 0;
		}
		long idle = gameTime - hs.lastCombatTick;
		if (idle <= HEAT_DECAY_DELAY_TICKS) {
			return hs.heat;
		}
		int decayed = hs.heat - (int) ((idle - HEAT_DECAY_DELAY_TICKS) / 4L);
		return Math.max(0, decayed);
	}

	public static int addCombatHeat(Player player, long gameTime, int amount) {
		HeatState hs = PLAYER_HEAT.computeIfAbsent(player.getUUID(), k -> new HeatState());
		int current = getCurrentHeat(player.getUUID(), gameTime);
		boolean wasCombusting = current >= 50;
		hs.heat = Math.min(100, current + amount);
		hs.lastCombatTick = gameTime;

		if (!wasCombusting && hs.heat >= 50 && isSeEffective(player, SE_COMBUSTION_REQ_LEVEL)) {
			if (player.level() instanceof ServerLevel level) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(),
						SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.45F, 1.55F);
			}
		}
		return hs.heat;
	}

	public static void onHeldTick(ServerLevel level, Player player) {
		long gameTime = level.getGameTime();
		if (gameTime % 20L != 0L) {
			return;
		}
		if (!isSeEffective(player, SE_COMBUSTION_REQ_LEVEL)) {
			return;
		}

		player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 60, 0, false, false, true));

		int heat = getCurrentHeat(player.getUUID(), gameTime);
		float hpRatio = player.getHealth() / Math.max(1.0F, player.getMaxHealth());
		boolean combusting = hpRatio <= 0.65F || heat >= 50;
		if (!combusting) {
			return;
		}

		int speedAmp = (hpRatio <= 0.45F || heat >= 85) ? 1 : 0;
		player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 55, speedAmp, false, false, true));

		double x = player.getX();
		double y = player.getY() + 0.9;
		double z = player.getZ();
		level.sendParticles(ParticleTypes.GLOW, x, y, z, 4, 0.45, 0.55, 0.45, 0.02);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y - 0.15, z, 2, 0.35, 0.35, 0.35, 0.015);
	}

	public static void onMeleeHit(ServerLevel level, Player player, LivingEntity target) {
		if (target == null || target == player || !target.isAlive()) {
			return;
		}
		long gameTime = level.getGameTime();
		boolean wasAlreadyBurning = target.isOnFire();
		int heat = addCombatHeat(player, gameTime, 22);

		// --- SE 1: Complete Combustion (Lv.20) ---
		if (isSeEffective(player, SE_COMBUSTION_REQ_LEVEL)) {
			float hpRatio = player.getHealth() / Math.max(1.0F, player.getMaxHealth());
			boolean fullCombustion = hpRatio <= 0.65F || heat >= 50;

			float bonusDmg = (float) Math.max(1.0, FireflyWeaponPowerScanner.getTier2Attack() * (fullCombustion ? 0.50 : 0.25));
			target.invulnerableTime = 0;
			target.hurt(level.damageSources().indirectMagic(player, player), bonusDmg);

			if (fullCombustion) {
				level.sendParticles(ParticleTypes.CRIT,
						target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(),
						8, 0.35, 0.35, 0.35, 0.12);
				level.playSound(null, target.getX(), target.getY(), target.getZ(),
						SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.70F, 1.25F);
			}

			if (wasAlreadyBurning && player.getHealth() < player.getMaxHealth()) {
				if (tryConsumeCooldown(LAST_SIPHON_TICK, player.getUUID(), gameTime, SIPHON_COOLDOWN_TICKS)) {
					player.heal(hpRatio <= 0.50F ? 1.5F : 1.0F);
					level.sendParticles(ParticleTypes.GLOW, player.getX(), player.getY() + 1.0, player.getZ(), 6, 0.35, 0.45, 0.35, 0.03);
				}
			}
		}

		// --- SE 2: Scorched Earth Resonance (Lv.30) ---
		if (isSeEffective(player, SE_SCORCHED_REQ_LEVEL)) {
			applyScorchedEarthHit(level, player, target, wasAlreadyBurning, heat, gameTime);
		}
	}

	// =========================================================================
	// Final Form Ultimate Sword ("流萤·终焉手信「焦土灭星」") — Zero-Block-Break Annihilation & Sky Cataclysm!
	// =========================================================================

	public static void onUltimateHeldTick(ServerLevel level, Player player) {
		long gameTime = level.getGameTime();
		if (gameTime % 20L != 0L) {
			return;
		}
		player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 80, 0, false, false, true));
		player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 80, 1, false, false, true));
		player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 80, 1, false, false, true));

		double x = player.getX();
		double y = player.getY() + 0.95;
		double z = player.getZ();
		level.sendParticles(ParticleTypes.GLOW, x, y, z, 4, 0.50, 0.55, 0.50, 0.02);
		level.sendParticles(ParticleTypes.END_ROD, x, y + 0.15, z, 2, 0.40, 0.45, 0.40, 0.015);
	}

	public static void onUltimateMeleeHit(ServerLevel level, Player player, Entity rawTarget) {
		annihilateEntity(level, player, rawTarget, true);
		addCombatHeat(player, level.getGameTime(), 35);
	}

	/**
	 * Checks whether an entity caught in the 48~64 block Cataclysm Domain should be annihilated:
	 * Targets ALL hostile monsters & bosses (Enemy, Wither, Warden, EnderDragon, Slimes, Phantoms,
	 * hostile modded mobs, anything aggroed on a player, or the player's Shift-locked target),
	 * while sparing players, villagers, and tamed pets!
	 */
	public static boolean isCataclysmTarget(ServerLevel level, Player owner, LivingEntity candidate) {
		if (candidate == null || !candidate.isAlive() || candidate == owner) {
			return false;
		}
		if (candidate instanceof Player) {
			return false;
		}
		if (owner != null && candidate.isAlliedTo(owner)) {
			return false;
		}
		if (candidate instanceof TamableAnimal pet && pet.isTame()) {
			return false;
		}
		if (owner != null) {
			LivingEntity locked = getLockedTarget(level, owner);
			if (locked == candidate) {
				return true;
			}
		}
		if (candidate instanceof Enemy || candidate instanceof EnderDragon) {
			return true;
		}
		return candidate instanceof Mob mob && mob.getTarget() instanceof Player;
	}

	/**
	 * Executes true zero-block-break monster annihilation with proper player kill credit,
	 * loot drops, XP orbs, Boss death choreography (including EnderDragon!), and a compact starlight burst!
	 */
	public static void annihilateEntity(ServerLevel level, Player owner, Entity rawTarget, boolean directStrike) {
		if (rawTarget == null || !rawTarget.isAlive()) {
			return;
		}
		Entity unwrapped = rawTarget;
		if (rawTarget instanceof PartEntity<?> part && part.getParent() != null) {
			unwrapped = part.getParent();
		}
		if (!(unwrapped instanceof LivingEntity target) || target == owner || !target.isAlive()) {
			return;
		}
		if (target instanceof Player || (owner != null && target.isAlliedTo(owner))) {
			return;
		}
		if (!directStrike && !isCataclysmTarget(level, owner, target)) {
			return;
		}

		if (owner != null) {
			target.setLastHurtByPlayer(owner);
		}

		Vec3 pos = target.position();
		double ty = target.getY() + target.getBbHeight() * 0.5;
		level.sendParticles(ParticleTypes.FLASH, pos.x, ty, pos.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ParticleTypes.END_ROD, pos.x, ty, pos.z, 14, 0.45, 0.55, 0.45, 0.09);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, pos.x, ty, pos.z, 10, 0.35, 0.45, 0.35, 0.06);

		if (directStrike) {
			FireflyNovaEntity.spawnSuperBreak(level, pos.add(0.0, 0.14, 0.0), 3.8F);
			level.playSound(null, pos.x, ty, pos.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.90F, 1.45F);
			level.playSound(null, pos.x, ty, pos.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.45F, 1.65F);
		}

		var killSource = level.damageSources().genericKill();
		var playerSource = owner != null ? level.damageSources().playerAttack(owner) : killSource;
		float lethalDamage = Math.max(1_000_000.0F, target.getMaxHealth() * 100.0F);
		target.invulnerableTime = 0;

		if (target instanceof EnderDragon dragon) {
			dragon.hurt(dragon.head, killSource, lethalDamage);
			if (dragon.isAlive() && dragon.getHealth() > 0.0F) {
				dragon.setHealth(0.0F);
				dragon.die(playerSource);
			}
			return;
		}

		target.hurt(killSource, lethalDamage);
		if (target.isAlive()) {
			target.invulnerableTime = 0;
			target.setHealth(0.0F);
			target.die(playerSource);
		}
	}

	/**
	 * Ultimate Sword zero-CD RMB tap: launches a 3-way fan of 10-second Ultimate Annihilation crescent waves!
	 */
	public static void castUltimateQuickWaves(ServerLevel level, Player player) {
		long gameTime = level.getGameTime();
		if (!tryConsumeCooldown(LAST_QUICK_DRIVE_TICK, player.getUUID(), gameTime, QUICK_TAP_MIN_GAP_TICKS)) {
			return;
		}
		addCombatHeat(player, gameTime, 24);
		LivingEntity locked = getLockedTarget(level, player);

		Vec3 dir = resolveAimDir(player, locked);
		Vec3 origin = player.getEyePosition().add(0.0, -0.18, 0.0).add(dir.scale(0.95));
		float fanRad = (float) Math.toRadians(13.0);

		level.addFreshEntity(FireflyDriveEntity.create(level, player, origin, dir.yRot(-fanRad), 1.48F, -36.0F, 1.65F, 99999.0F, 200, true, true).withUltimateAnnihilation());
		level.addFreshEntity(FireflyDriveEntity.create(level, player, origin, dir,               1.56F,   0.0F, 1.85F, 99999.0F, 200, true, true).withUltimateAnnihilation().withRemoteStarlightRift(true));
		level.addFreshEntity(FireflyDriveEntity.create(level, player, origin, dir.yRot(+fanRad), 1.48F, +36.0F, 1.65F, 99999.0F, 200, true, true).withUltimateAnnihilation());

		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.05F, 1.15F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.95F, 1.60F);
	}

	/**
	 * Ultimate Sword Charged Finale: 【焦土灭星 · 天地倾覆】
	 * Triggers a 6.5-second Sky-Eclipse Cataclysm Domain with 90-block orbital beam, 8 orbital lances,
	 * 18 sky-cleaving dimension rifts, 48~64 block annihilation sweeps, and ZERO terrain destruction!
	 */
	public static void castScorchedStarApocalypse(ServerLevel level, Player player, boolean isJust) {
		long gameTime = level.getGameTime();
		addCombatHeat(player, gameTime, 100);
		LivingEntity locked = getLockedTarget(level, player);

		// Resolve remote cataclysm epicenter up to 120 blocks along crosshair/lock-on & ALWAYS snap strictly onto ground (never floating in mid-air!)
		Vec3 rawTarget = resolveTargetPos(level, player, locked, 120.0);
		Vec3 targetPos = findGroundBelow(level, rawTarget, player, 256.0);
		float domainRadius = isJust ? 64.0F : 48.0F;

		// Spawn the synced Apocalyptic Sky-Eclipse Cataclysm Entity ONLY (never fires normal RMB quick waves!)
		FireflyCataclysmEntity.spawn(level, player, targetPos, domainRadius, isJust);

		player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 80, 4, false, false, false));
		if (player.getHealth() < player.getMaxHealth()) {
			player.heal(player.getMaxHealth());
		}
	}

	public static void onRangedSkillHit(ServerLevel level, Player player, LivingEntity target, boolean wasAlreadyBurning) {
		onRangedSkillHit(level, player, target, wasAlreadyBurning, false);
	}

	/**
	 * Called when a Resonant Firefly ranged projectile (FireflyDriveEntity / FireflyPhantomSwordEntity)
	 * strikes a living target at ANY range: feeds Combustion Heat, triggers SE 1 burning-target life siphon,
	 * and detonates SE 2 Scorched Earth Resonance Super Break shockwave ring right at the distant target!
	 */
	public static void onRangedSkillHit(
			ServerLevel level,
			Player player,
			LivingEntity target,
			boolean wasAlreadyBurning,
			boolean allowImmediateSuperBreak
	) {
		if (target == null || target == player || !target.isAlive()) {
			return;
		}
		long gameTime = level.getGameTime();
		int heat = addCombatHeat(player, gameTime, 6);

		if (isSeEffective(player, SE_COMBUSTION_REQ_LEVEL) && wasAlreadyBurning && player.getHealth() < player.getMaxHealth()) {
			if (tryConsumeCooldown(LAST_SIPHON_TICK, player.getUUID(), gameTime, SIPHON_COOLDOWN_TICKS)) {
				float hpRatio = player.getHealth() / Math.max(1.0F, player.getMaxHealth());
				player.heal(hpRatio <= 0.50F ? 1.5F : 1.0F);
				level.sendParticles(ParticleTypes.GLOW, player.getX(), player.getY() + 1.0, player.getZ(), 6, 0.35, 0.45, 0.35, 0.03);
			}
		}

		if (isSeEffective(player, SE_SCORCHED_REQ_LEVEL)) {
			applyScorchedEarthHit(level, player, target, wasAlreadyBurning || allowImmediateSuperBreak, heat, gameTime);
		}
	}

	/**
	 * Triggered when a long-range SA sword-wave impacts a distant enemy or hillside:
	 * detonates a full 3D Scorched Starlight Judgement Rift right at that remote impact coordinate!
	 */
	public static void detonateRemoteStarlightRift(
			ServerLevel level,
			Player player,
			Vec3 impactPos,
			boolean isJust,
			boolean combusting
	) {
		if (player == null || !player.isAlive()) {
			return;
		}
		long now = level.getGameTime();
		int heat = getCurrentHeat(player.getUUID(), now);
		boolean scorchedReady = isSeEffective(player, SE_SCORCHED_REQ_LEVEL);
		List<LivingEntity> caught = detonateRiftAtPos(level, player, impactPos, isJust, false, combusting);
		if (scorchedReady) {
			for (LivingEntity victim : caught) {
				if (victim.isAlive()) {
					applyScorchedEarthHit(level, player, victim, true, heat, now);
				}
			}
		}
	}

	/**
	 * Zero-CD ranged single crescent wave for the base Firefly Sword (does not trigger Resonant SEs).
	 */
	public static void castBaseSwordWave(ServerLevel level, Player player) {
		long gameTime = level.getGameTime();
		if (!tryConsumeCooldown(LAST_QUICK_DRIVE_TICK, player.getUUID(), gameTime, 6L)) {
			return;
		}
		LivingEntity locked = getLockedTarget(level, player);
		Vec3 origin = player.getEyePosition().add(0.0, -0.22, 0.0);
		Vec3 dir = resolveAimDir(player, locked);
		origin = origin.add(dir.scale(0.85));

		float roll = (gameTime % 2L == 0L) ? -22.0F : 22.0F;
		float waveDmg = (float) Math.max(1.0, FireflyWeaponPowerScanner.getTier1Attack() * 0.90);
		FireflyDriveEntity wave = FireflyDriveEntity.create(
				level, player, origin, dir,
				1.25F, roll, 1.15F, waveDmg, 200, false, false
		);
		level.addFreshEntity(wave);

		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.95F, 1.12F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.78F, 1.38F);
	}

	// =========================================================================
	// Zero-CD RMB Ranged Quick Drive & Custom SA (100% Native Custom 3D Firefly VFX!)
	// =========================================================================

	public static void castQuickDrive(ServerLevel level, Player player) {
		long gameTime = level.getGameTime();
		if (!tryConsumeCooldown(LAST_QUICK_DRIVE_TICK, player.getUUID(), gameTime, QUICK_TAP_MIN_GAP_TICKS)) {
			return;
		}
		addCombatHeat(player, gameTime, 16);
		boolean combusting = isInCompleteCombustion(player, gameTime);
		LivingEntity locked = getLockedTarget(level, player);

		Vec3 dir = resolveAimDir(player, locked);
		Vec3 origin = player.getEyePosition().add(0.0, -0.20, 0.0).add(dir.scale(0.90));
		float scale = combusting ? 1.42F : 1.25F;
		float dmg = (float) Math.max(1.5, FireflyWeaponPowerScanner.getTier2Attack() * (combusting ? 0.95 : 0.75));

		// Twin crossed glowing 3D crystal-glass crescent sword-waves (10-second cruise lifetime!)
		level.addFreshEntity(FireflyDriveEntity.create(level, player, origin, dir, 1.35F, -34.0F, scale, dmg, 200, combusting, true));
		level.addFreshEntity(FireflyDriveEntity.create(level, player, origin, dir, 1.35F, +34.0F, scale, dmg, 200, combusting, true));

		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.95F, 1.24F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.82F, 1.50F);
	}

	public static void castDyingStarOverload(ServerLevel level, Player player, boolean isJust) {
		long gameTime = level.getGameTime();
		int heat = addCombatHeat(player, gameTime, isJust ? 45 : 30);
		boolean combusting = isInCompleteCombustion(player, gameTime);
		boolean scorchedReady = isSeEffective(player, SE_SCORCHED_REQ_LEVEL);
		LivingEntity locked = getLockedTarget(level, player);

		// Phase 1 (immediate): SAM Thruster Surge + Native 3D Crossed/3-Way Drives (+4 SAM Phantom Swords on Just!)
		castNativeDyingStarPhase1(level, player, locked, isJust, combusting);

		// Phase 2 (+6 ticks): Native Scorched Starlight Judgement Rift Detonation on locked/aimed target
		UUID playerId = player.getUUID();
		schedule(level, gameTime + 6L, () -> {
			Player p = level.getPlayerByUUID(playerId);
			if (p == null || !p.isAlive()) {
				return;
			}
			LivingEntity curLock = getLockedTarget(level, p);
			List<LivingEntity> caught = castNativeDetonation(level, p, curLock, isJust, false, combusting);
			if (scorchedReady) {
				long now = level.getGameTime();
				for (LivingEntity victim : caught) {
					if (victim.isAlive()) {
						applyScorchedEarthHit(level, p, victim, true, heat, now);
					}
				}
			}
		});

		// Phase 3 (+12 ticks, Just-Frame only): Delayed Scorched Starlight Aftershock Rift
		if (isJust) {
			schedule(level, gameTime + 12L, () -> {
				Player p = level.getPlayerByUUID(playerId);
				if (p == null || !p.isAlive()) {
					return;
				}
				LivingEntity curLock = getLockedTarget(level, p);
				castNativeDetonation(level, p, curLock, true, true, combusting);
			});
		}
	}

	private static void castNativeDyingStarPhase1(
			ServerLevel level,
			Player player,
			LivingEntity lockedTarget,
			boolean isJust,
			boolean combusting
	) {
		Vec3 aimDir = resolveAimDir(player, lockedTarget);
		Vec3 horiz = new Vec3(aimDir.x, 0.0, aimDir.z);
		horiz = horiz.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : horiz.normalize();

		double dashSpeed = isJust ? 1.38 : 1.08;
		double liftY = player.onGround() ? 0.16 : Math.max(player.getDeltaMovement().y * 0.35, 0.08);
		player.setDeltaMovement(horiz.x * dashSpeed, liftY, horiz.z * dashSpeed);
		player.hurtMarked = true;

		player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, isJust ? 140 : 100, 0, false, false, true));
		player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, isJust ? 28 : 18, 1, false, false, false));
		if (isJust && player.getHealth() < player.getMaxHealth()) {
			player.heal(2.0F);
		}

		Vec3 origin = player.getEyePosition().add(0.0, -0.18, 0.0).add(aimDir.scale(0.95));
		boolean empowered = isJust || combusting;
		double t2Atk = FireflyWeaponPowerScanner.getTier2Attack();
		float waveDmg = (float) Math.max(2.0, t2Atk * (isJust ? 1.15 : 0.92) * (combusting ? 1.25 : 1.0));

		if (isJust) {
			// Just-Frame Overdrive: 3-way wide fan of giant empowered 3D crescent waves (10s lifetime!) + 4 SAM Phantom Swords!
			// Center flagship wave also carries a remote Scorched Starlight Rift on distant impact!
			float fanRad = (float) Math.toRadians(14.0);
			level.addFreshEntity(FireflyDriveEntity.create(level, player, origin, aimDir.yRot(-fanRad), 1.48F, -36.0F, 1.68F, waveDmg, 200, true, true));
			level.addFreshEntity(FireflyDriveEntity.create(level, player, origin, aimDir,               1.54F,   0.0F, 1.82F, waveDmg, 200, true, true).withRemoteStarlightRift(true));
			level.addFreshEntity(FireflyDriveEntity.create(level, player, origin, aimDir.yRot(+fanRad), 1.48F, +36.0F, 1.68F, waveDmg, 200, true, true));

			float phantomDmg = (float) Math.max(1.5, t2Atk * 0.72 * (combusting ? 1.22 : 1.0));
			for (int slot = 0; slot < 4; slot++) {
				int delay = 4 + slot * 2;
				level.addFreshEntity(FireflyPhantomSwordEntity.create(level, player, lockedTarget, slot, delay, phantomDmg));
			}
		} else {
			// Standard SA: Twin massive crossed 3D crescent sword-waves (10s lifetime!)
			// Lead wave carries a remote Scorched Starlight Rift that erupts on distant enemy or terrain impact!
			level.addFreshEntity(FireflyDriveEntity.create(level, player, origin, aimDir, 1.42F, -32.0F, 1.55F, waveDmg, 200, empowered, true).withRemoteStarlightRift(false));
			level.addFreshEntity(FireflyDriveEntity.create(level, player, origin, aimDir, 1.42F, +32.0F, 1.55F, waveDmg, 200, empowered, true));
		}

		spawnDashTrail(level, player.position().add(0.0, 0.9, 0.0), player.position().add(horiz.scale(3.0)).add(0.0, 0.9, 0.0), 10);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.90F, isJust ? 1.38F : 1.15F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, isJust ? 1.30F : 1.08F);
	}

	private static List<LivingEntity> castNativeDetonation(
			ServerLevel level,
			Player player,
			LivingEntity lockedTarget,
			boolean isJust,
			boolean isAftershock,
			boolean combusting
	) {
		Vec3 targetPos = resolveTargetPos(level, player, lockedTarget, isJust ? 105.0 : 80.0);
		return detonateRiftAtPos(level, player, targetPos, isJust, isAftershock, combusting);
	}

	private static List<LivingEntity> detonateRiftAtPos(
			ServerLevel level,
			Player player,
			Vec3 targetPos,
			boolean isJust,
			boolean isAftershock,
			boolean combusting
	) {
		double radius = isJust ? (isAftershock ? 5.6 : 5.1) : 4.5;
		float burstDamage = (float) Math.max(2.5, FireflyWeaponPowerScanner.getTier2Attack() * (isJust ? 1.50 : 1.12) * (combusting ? 1.32 : 1.0) * (isAftershock ? 0.65 : 1.0));

		// Spawn our bespoke 3D Scorched Starlight Judgement Rift entity (ground ring + twin orbital rings + starlight pillar + giant 3D slash flurry!)
		FireflyNovaEntity.spawnDyingStarCut(level, targetPos, (float) radius, isJust);

		AABB area = AABB.ofSize(targetPos.add(0.0, 0.9, 0.0), radius * 2.0, 4.4, radius * 2.0);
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
		}

		int ringSteps = isJust ? 24 : 18;
		for (int i = 0; i < ringSteps; i++) {
			double angle = (Math.PI * 2.0 * i) / ringSteps;
			double r = radius * 0.72;
			double px = targetPos.x + Math.cos(angle) * r;
			double pz = targetPos.z + Math.sin(angle) * r;
			double py = targetPos.y + 0.35 + (i % 4) * 0.35;
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, px, py, pz, 1, 0.08, 0.12, 0.08, 0.04);
			if (i % 2 == 0) {
				level.sendParticles(ParticleTypes.END_ROD, px, py + 0.4, pz, 1, 0.06, 0.18, 0.06, 0.06);
			}
		}
		level.sendParticles(ParticleTypes.FLASH, targetPos.x, targetPos.y + 1.0, targetPos.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, targetPos.x, targetPos.y, targetPos.z,
				SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.PLAYERS, 1.0F, isAftershock ? 1.32F : 0.96F);
		level.playSound(null, targetPos.x, targetPos.y, targetPos.z,
				SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.85F, isAftershock ? 1.55F : 1.25F);
		return victims;
	}

	private static void applyScorchedEarthHit(
			ServerLevel level,
			Player player,
			LivingEntity target,
			boolean wasAlreadyBurning,
			int heat,
			long gameTime
	) {
		target.igniteForSeconds(4.0F);
		target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0, false, false, true));

		double tx = target.getX();
		double ty = target.getY() + target.getBbHeight() * 0.5;
		double tz = target.getZ();
		level.sendParticles(ParticleTypes.GLOW, tx, ty, tz, 6, 0.25, 0.35, 0.25, 0.03);

		if (!wasAlreadyBurning) {
			return;
		}
		if (!tryConsumeCooldown(LAST_SUPER_BREAK_TICK, target.getUUID(), gameTime, SUPER_BREAK_COOLDOWN_TICKS)) {
			return;
		}

		float breakDamage = (float) Math.max(1.5, FireflyWeaponPowerScanner.getTier2Attack() * (0.55 + Math.min(100, heat) * 0.0085));
		var damageSource = level.damageSources().indirectMagic(player, player);

		target.invulnerableTime = 0;
		target.hurt(damageSource, breakDamage);

		float splashDamage = breakDamage * 0.5F;
		AABB splashBox = AABB.ofSize(target.position().add(0.0, 0.7, 0.0), 6.4, 3.4, 6.4);
		List<LivingEntity> nearby = level.getEntitiesOfClass(
				LivingEntity.class,
				splashBox,
				e -> e != player && e != target && e.isAlive() && !e.isAlliedTo(player) && e.distanceToSqr(target) <= 3.2 * 3.2
		);
		for (LivingEntity other : nearby) {
			other.igniteForSeconds(3.0F);
			other.addEffect(new MobEffectInstance(MobEffects.GLOWING, 45, 0, false, false, true));
			other.hurt(damageSource, splashDamage);
		}

		// Spawn our bespoke 3D SAM Super Break holographic shockwave ring!
		FireflyNovaEntity.spawnSuperBreak(level, target.position().add(0.0, 0.12, 0.0), 3.3F);

		for (int i = 0; i < 14; i++) {
			double angle = (Math.PI * 2.0 * i) / 14.0;
			double rx = Math.cos(angle) * 1.45;
			double rz = Math.sin(angle) * 1.45;
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, tx + rx, ty, tz + rz, 1, 0.05, 0.08, 0.05, 0.04);
			if (i % 2 == 0) {
				level.sendParticles(ParticleTypes.END_ROD, tx + rx * 0.8, ty + 0.15, tz + rz * 0.8, 1, 0.04, 0.10, 0.04, 0.05);
			}
		}
		level.playSound(null, tx, ty, tz, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.65F, 1.35F);
		level.playSound(null, tx, ty, tz, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55F, 1.55F);
	}

	private static void spawnDashTrail(ServerLevel level, Vec3 from, Vec3 to, int steps) {
		for (int i = 0; i <= steps; i++) {
			double t = i / (double) steps;
			double px = Mth.lerp(t, from.x, to.x);
			double py = Mth.lerp(t, from.y, to.y);
			double pz = Mth.lerp(t, from.z, to.z);
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, px, py, pz, 1, 0.12, 0.18, 0.12, 0.02);
			if (i % 2 == 0) {
				level.sendParticles(ParticleTypes.GLOW, px, py + 0.1, pz, 1, 0.15, 0.20, 0.15, 0.02);
			}
			if (i % 3 == 0) {
				level.sendParticles(ParticleTypes.END_ROD, px, py, pz, 1, 0.08, 0.12, 0.08, 0.03);
			}
		}
	}

	private static Vec3 resolveAimDir(Player player, LivingEntity lockedTarget) {
		if (lockedTarget != null && lockedTarget.isAlive() && lockedTarget.distanceToSqr(player) <= 72.0 * 72.0) {
			Vec3 delta = lockedTarget.getBoundingBox().getCenter().subtract(player.getEyePosition());
			if (delta.lengthSqr() > 1.0E-4) {
				return delta.normalize();
			}
		}
		return player.getLookAngle().normalize();
	}

	public static Vec3 resolveTargetPos(Level level, Player player, LivingEntity lockedTarget, double range) {
		if (lockedTarget != null && lockedTarget.isAlive() && lockedTarget.distanceToSqr(player) <= 72.0 * 72.0) {
			return lockedTarget.position();
		}
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle().normalize();
		Vec3 end = eye.add(look.scale(range));

		// Check living enemy along long-range aim ray first so un-locked SA detonates directly on distant aimed enemies!
		AABB search = player.getBoundingBox().expandTowards(look.scale(range)).inflate(3.0);
		LivingEntity best = null;
		double bestDist = range * range;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, search,
				ent -> ent != player && ent.isAlive() && !ent.isAlliedTo(player))) {
			var hit = e.getBoundingBox().inflate(1.2).clip(eye, end);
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

		// Raycast distant terrain/buildings up to full range (80~120 blocks!)
		HitResult blockHit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (blockHit.getType() == HitResult.Type.BLOCK) {
			return blockHit.getLocation();
		}

		// Open-sky fallback: detonate far along player's aim vector (32~42 blocks ahead instead of 7 blocks!)
		double openDist = Math.min(range * 0.40, 42.0);
		return eye.add(look.scale(openDist)).add(0.0, -0.8, 0.0);
	}

	public static Vec3 findGroundBelow(Level level, Vec3 pos, Player context, double maxDrop) {
		int bx = Mth.floor(pos.x);
		int bz = Mth.floor(pos.z);
		int minY = level.getMinBuildHeight();
		int maxY = level.getMaxBuildHeight() - 1;
		int startY = Mth.clamp(Mth.floor(pos.y + 0.5), minY, maxY);
		int botY = Math.max(minY, startY - Math.max(32, (int) Math.ceil(maxDrop)));

		net.minecraft.core.BlockPos.MutableBlockPos cursor = new net.minecraft.core.BlockPos.MutableBlockPos(bx, startY, bz);
		if (!level.isLoaded(cursor)) {
			return pos;
		}
		for (int y = startY; y >= botY; y--) {
			cursor.set(bx, y, bz);
			var st = level.getBlockState(cursor);
			if (st.isAir()) continue;
			if (!st.getFluidState().isEmpty()) {
				return new Vec3(pos.x, y + Mth.clamp(st.getFluidState().getHeight(level, cursor), 0.125F, 1.0F), pos.z);
			}
			if (st.is(net.minecraft.tags.BlockTags.LEAVES)) continue;
			var shape = st.getCollisionShape(level, cursor);
			if (!shape.isEmpty()) {
				return new Vec3(pos.x, y + Math.min(1.0, shape.max(net.minecraft.core.Direction.Axis.Y)), pos.z);
			}
		}
		// Fallback: scan up slightly if aimed inside solid ground
		int topY = Math.min(maxY, startY + 24);
		for (int y = startY + 1; y <= topY; y++) {
			cursor.set(bx, y, bz);
			var st = level.getBlockState(cursor);
			if (st.isAir() || st.getCollisionShape(level, cursor).isEmpty()) {
				return new Vec3(pos.x, y, pos.z);
			}
		}
		return pos;
	}

	private static void schedule(ServerLevel level, long runAtTick, Runnable action) {
		SCHEDULED_ACTIONS.add(new ScheduledAction(level, runAtTick, action));
	}

	@SubscribeEvent
	public static void onServerTick(ServerTickEvent.Post event) {
		if (SCHEDULED_ACTIONS.isEmpty()) {
			return;
		}
		Iterator<ScheduledAction> it = SCHEDULED_ACTIONS.iterator();
		while (it.hasNext()) {
			ScheduledAction task = it.next();
			if (task.level().getServer() == null || !task.level().getServer().isRunning()) {
				it.remove();
				continue;
			}
			if (task.level().getGameTime() >= task.runAtTick()) {
				it.remove();
				task.action().run();
			}
		}
	}

	@SubscribeEvent
	public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
		UUID id = event.getEntity().getUUID();
		PLAYER_HEAT.remove(id);
		LOCKED_TARGET_IDS.remove(id);
		LAST_SIPHON_TICK.remove(id);
		LAST_SUPER_BREAK_TICK.remove(id);
		LAST_QUICK_DRIVE_TICK.remove(id);
		LAST_DODGE_TICK.remove(id);
		DODGE_IFRAME_UNTIL.remove(id);
		LAST_PERFECT_DODGE_TICK.remove(id);
		ULT_PRIME_UNTIL.remove(id);
		ULT_CHARGING.remove(id);
	}

	@SubscribeEvent
	public static void onServerStopping(ServerStoppingEvent event) {
		PLAYER_HEAT.clear();
		LOCKED_TARGET_IDS.clear();
		LAST_SIPHON_TICK.clear();
		LAST_SUPER_BREAK_TICK.clear();
		LAST_QUICK_DRIVE_TICK.clear();
		LAST_DODGE_TICK.clear();
		DODGE_IFRAME_UNTIL.clear();
		LAST_PERFECT_DODGE_TICK.clear();
		ULT_PRIME_UNTIL.clear();
		ULT_CHARGING.clear();
		SCHEDULED_ACTIONS.clear();
	}

	private static boolean tryConsumeCooldown(Map<UUID, Long> map, UUID id, long now, long cooldownTicks) {
		Long last = map.get(id);
		if (last != null && now >= last && (now - last) < cooldownTicks) {
			return false;
		}
		map.put(id, now);
		if (map.size() > 256) {
			map.entrySet().removeIf(entry -> now < entry.getValue() || (now - entry.getValue()) > 1200L);
		}
		return true;
	}
}
