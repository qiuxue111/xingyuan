package com.fireflysword.compat.slashblade;

import mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank;
import mods.flammpfeil.slashblade.capability.concentrationrank.IConcentrationRank;
import mods.flammpfeil.slashblade.capability.concentrationrank.IConcentrationRank.ConcentrationRanks;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import mods.flammpfeil.slashblade.registry.specialeffects.SpecialEffect;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Event handler implementing Firefly's two custom SlashBlade Special Effects:
 * - Complete Combustion (完全燃烧)
 * - Scorched Earth Resonance (焦土共鸣)
 *
 * IMPORTANT: Intentionally NOT annotated with @EventBusSubscriber!
 * Registered dynamically by FireflySlashBladeCompat ONLY when SlashBlade is loaded,
 * keeping standalone runs 100% immune to ClassNotFoundException / NoClassDefFoundError.
 */
public final class FireflySpecialEffectsHandler {
	private static final long HEAL_COOLDOWN_TICKS = 30L;         // 1.5s siphon cooldown per user
	private static final long SUPER_BREAK_COOLDOWN_TICKS = 30L;  // 1.5s Super Break detonation cooldown per target

	private static final Map<UUID, Long> LAST_SIPHON_TICK = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_SUPER_BREAK_TICK = new ConcurrentHashMap<>();

	private FireflySpecialEffectsHandler() {
	}

	/**
	 * SE 1 (Complete Combustion): Passive fire resistance while held, plus Swiftness & firefly aura
	 * when in Complete Combustion state (Rank A+ or HP <= 65%).
	 */
	@SubscribeEvent
	public static void onBladeUpdate(SlashBladeEvent.UpdateEvent event) {
		if (!event.isSelected()) {
			return;
		}
		if (!(event.getLevel() instanceof ServerLevel level)) {
			return;
		}
		if (!(event.getEntity() instanceof Player player)) {
			return;
		}

		ISlashBladeState state = event.getSlashBladeState();
		if (!hasEffectiveSe(state, FireflySpecialEffects.COMPLETE_COMBUSTION.getId(), FireflySpecialEffects.COMPLETE_COMBUSTION.get(), player)) {
			return;
		}

		long gameTime = level.getGameTime();
		if (gameTime % 20L != 0L) {
			return;
		}

		// SAM thermal chassis grants fire immunity while wielding the blade
		player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 60, 0, false, false, true));

		ConcentrationRanks rank = getRank(player, gameTime);
		float hpRatio = player.getHealth() / Math.max(1.0F, player.getMaxHealth());
		boolean combusting = hpRatio <= 0.65F || rank.level >= ConcentrationRanks.A.level;
		if (!combusting) {
			return;
		}

		int speedAmp = (hpRatio <= 0.45F || rank.level >= ConcentrationRanks.S.level) ? 1 : 0;
		player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 55, speedAmp, false, false, true));

		// Subtle rising emerald-cyan firefly motes around the player
		double x = player.getX();
		double y = player.getY() + 0.9;
		double z = player.getZ();
		level.sendParticles(ParticleTypes.GLOW, x, y, z, 4, 0.45, 0.55, 0.45, 0.02);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y - 0.15, z, 2, 0.35, 0.35, 0.35, 0.015);
	}

	/**
	 * SE 1 (Complete Combustion): Keeps the blade in Powered (妖刀增幅) state at Rank B+ or HP <= 75%.
	 */
	@SubscribeEvent
	public static void onPowerBlade(SlashBladeEvent.PowerBladeEvent event) {
		LivingEntity user = event.getUser();
		if (user == null) {
			return;
		}
		ISlashBladeState state = event.getSlashBladeState();
		if (!hasEffectiveSe(state, FireflySpecialEffects.COMPLETE_COMBUSTION.getId(), FireflySpecialEffects.COMPLETE_COMBUSTION.get(), user)) {
			return;
		}

		ConcentrationRanks rank = getRank(user, user.level().getGameTime());
		float hpRatio = user.getHealth() / Math.max(1.0F, user.getMaxHealth());
		if (hpRatio <= 0.75F || rank.level >= ConcentrationRanks.B.level) {
			event.setPowered(true);
		}
	}

	/**
	 * SE 1 (Complete Combustion): Amplifies slash damage (+18% base; +35% & guaranteed crit during Combustion).
	 */
	@SubscribeEvent
	public static void onDoSlash(SlashBladeEvent.DoSlashEvent event) {
		LivingEntity user = event.getUser();
		if (user == null) {
			return;
		}
		ISlashBladeState state = event.getSlashBladeState();
		if (!hasEffectiveSe(state, FireflySpecialEffects.COMPLETE_COMBUSTION.getId(), FireflySpecialEffects.COMPLETE_COMBUSTION.get(), user)) {
			return;
		}

		ConcentrationRanks rank = getRank(user, user.level().getGameTime());
		float hpRatio = user.getHealth() / Math.max(1.0F, user.getMaxHealth());
		boolean fullCombustion = hpRatio <= 0.65F || rank.level >= ConcentrationRanks.S.level;

		if (fullCombustion) {
			event.setDamage(event.getDamage() * 1.35);
			event.setCritical(true);
		} else {
			event.setDamage(event.getDamage() * 1.18);
		}
	}

	/**
	 * Handles on-hit effects for BOTH SEs:
	 * - SE 1 (Complete Combustion): Life siphon when striking burning targets (1.5s cooldown).
	 * - SE 2 (Scorched Earth Resonance): Fire/Glowing Weakness Implant + Scorched Super Break AoE detonation
	 *   when hitting already-burning targets (1.5s per-target cooldown), infusing bonus ProudSoul & Rank!
	 */
	@SubscribeEvent
	public static void onBladeHit(SlashBladeEvent.HitEvent event) {
		LivingEntity user = event.getUser();
		LivingEntity target = event.getTarget();
		if (user == null || target == null || target == user || !target.isAlive()) {
			return;
		}
		if (!(user.level() instanceof ServerLevel level)) {
			return;
		}

		ISlashBladeState state = event.getSlashBladeState();
		long gameTime = level.getGameTime();
		boolean wasAlreadyBurning = target.isOnFire();

		// --- SE 1: Complete Combustion Combat Siphon ---
		if (wasAlreadyBurning
				&& user.getHealth() < user.getMaxHealth()
				&& hasEffectiveSe(state, FireflySpecialEffects.COMPLETE_COMBUSTION.getId(), FireflySpecialEffects.COMPLETE_COMBUSTION.get(), user)) {
			if (tryConsumeCooldown(LAST_SIPHON_TICK, user.getUUID(), gameTime, HEAL_COOLDOWN_TICKS)) {
				float hpRatio = user.getHealth() / Math.max(1.0F, user.getMaxHealth());
				float healAmount = hpRatio <= 0.50F ? 1.5F : 1.0F;
				user.heal(healAmount);
				level.sendParticles(ParticleTypes.GLOW, user.getX(), user.getY() + 1.0, user.getZ(), 6, 0.35, 0.45, 0.35, 0.03);
			}
		}

		// --- SE 2: Scorched Earth Resonance (Fire Implant + Super Break Detonation) ---
		if (!hasEffectiveSe(state, FireflySpecialEffects.SCORCHED_EARTH_RESONANCE.getId(), FireflySpecialEffects.SCORCHED_EARTH_RESONANCE.get(), user)) {
			return;
		}

		// 1. Always implant Firefly Weakness (4s emerald flame + 3s Glowing highlight)
		target.igniteForSeconds(4.0F);
		target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0, false, false, true));

		double tx = target.getX();
		double ty = target.getY() + target.getBbHeight() * 0.5;
		double tz = target.getZ();
		level.sendParticles(ParticleTypes.GLOW, tx, ty, tz, 6, 0.25, 0.35, 0.25, 0.03);

		// 2. If target was ALREADY burning, detonate Scorched Super Break!
		if (!wasAlreadyBurning) {
			return;
		}
		if (!tryConsumeCooldown(LAST_SUPER_BREAK_TICK, target.getUUID(), gameTime, SUPER_BREAK_COOLDOWN_TICKS)) {
			return;
		}

		ConcentrationRanks rank = getRank(user, gameTime);
		float breakDamage = Math.min(12.0F, 3.5F + state.getRefine() * 0.12F + rank.level * 0.75F);
		var damageSource = user instanceof Player player
				? level.damageSources().indirectMagic(user, player)
				: level.damageSources().magic();

		// Primary Super Break burst
		target.invulnerableTime = 0;
		target.hurt(damageSource, breakDamage);

		// Splash 50% scorched ember damage & fire implant to nearby enemies within 3.2 blocks
		float splashDamage = breakDamage * 0.5F;
		AABB splashBox = AABB.ofSize(target.position().add(0.0, 0.7, 0.0), 6.4, 3.4, 6.4);
		List<LivingEntity> nearby = level.getEntitiesOfClass(
				LivingEntity.class,
				splashBox,
				e -> e != user && e != target && e.isAlive() && !e.isAlliedTo(user) && e.distanceToSqr(target) <= 3.2 * 3.2
		);
		for (LivingEntity other : nearby) {
			other.igniteForSeconds(3.0F);
			other.addEffect(new MobEffectInstance(MobEffects.GLOWING, 45, 0, false, false, true));
			other.hurt(damageSource, splashDamage);
		}

		// Reward ProudSoul (+3) and Rank momentum for triggering Super Break!
		state.setProudSoulCount(state.getProudSoulCount() + 3);
		IConcentrationRank rankData = user.getData(CapabilityConcentrationRank.RANK_POINT.get());
		if (rankData != null) {
			rankData.addRankPoint(user, 15L);
		}

		// Emerald-Cyan Super Break ring shockwave VFX & sound
		for (int i = 0; i < 14; i++) {
			double angle = (Math.PI * 2.0 * i) / 14.0;
			double rx = Math.cos(angle) * 1.45;
			double rz = Math.sin(angle) * 1.45;
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, tx + rx, ty, tz + rz, 1, 0.05, 0.08, 0.05, 0.04);
			if (i % 2 == 0) {
				level.sendParticles(ParticleTypes.END_ROD, tx + rx * 0.8, ty + 0.15, tz + rz * 0.8, 1, 0.04, 0.10, 0.04, 0.05);
			}
		}
		level.playSound(null, tx, ty, tz,
				SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.65F, 1.35F);
		level.playSound(null, tx, ty, tz,
				SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55F, 1.55F);
	}

	private static boolean hasEffectiveSe(ISlashBladeState state, net.minecraft.resources.ResourceLocation seId, SpecialEffect se, LivingEntity user) {
		return state.hasSpecialEffect(seId) && SpecialEffect.isEffective(se, user);
	}

	private static ConcentrationRanks getRank(LivingEntity entity, long gameTime) {
		IConcentrationRank rankData = entity.getData(CapabilityConcentrationRank.RANK_POINT.get());
		if (rankData == null) {
			return ConcentrationRanks.NONE;
		}
		return rankData.getRank(gameTime);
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
