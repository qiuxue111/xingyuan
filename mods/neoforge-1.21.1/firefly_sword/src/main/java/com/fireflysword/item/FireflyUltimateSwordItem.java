package com.fireflysword.item;

import com.fireflysword.core.FireflyResonantCombat;
import com.fireflysword.util.FireflyTextGradient;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Final Form Ultimate Firefly Sword: 流萤·终焉手信「焦土灭星」 (Firefly's Final Missive "Scorched Star Apocalypse").
 * - Zero terrain destruction (never breaks or ignites blocks!)
 * - Annihilates every monster & vanilla/regular boss (including Warden, Wither, Ender Dragon!) via LMB, RMB waves, or Charged Finale
 * - Charged Finale unleashes a 6.5-second Sky-Eclipse Cataclysm ("天地变色 · 焦土灭星") with overhead cosmic sky veil,
 *   fog shift, 90-block sky-splitting orbital beam, 8 orbital lances, 18 giant rifts, 48~64 block shockrings, and camera shake!
 */
public class FireflyUltimateSwordItem extends FireflyResonantSwordItem {
	private static final int CHARGE_READY_TICKS = 10;
	private static final int JUST_START_TICKS = 14;
	private static final int JUST_END_TICKS = 24;

	public FireflyUltimateSwordItem(Tier tier, Properties properties) {
		super(tier, properties);
	}

	@Override
	public void onUseTick(Level level, LivingEntity living, ItemStack stack, int remainingUseDuration) {
		if (!(level instanceof ServerLevel serverLevel) || !(living instanceof Player player)) {
			return;
		}
		int elapsed = getUseDuration(stack, living) - remainingUseDuration;

		if (elapsed >= 2 && elapsed % 3 == 0) {
			boolean inJust = elapsed >= JUST_START_TICKS && elapsed <= JUST_END_TICKS;
			double px = player.getX();
			double py = player.getY() + 1.05;
			double pz = player.getZ();
			serverLevel.sendParticles(
					inJust ? ParticleTypes.END_ROD : ParticleTypes.GLOW,
					px, py, pz,
					inJust ? 8 : 4,
					0.55, 0.55, 0.55,
					inJust ? 0.06 : 0.025
			);
			if (elapsed >= CHARGE_READY_TICKS) {
				serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, px, py, pz, 3, 0.45, 0.45, 0.45, 0.03);
			}
		}

		if (elapsed == CHARGE_READY_TICKS) {
			player.displayClientMessage(
					Component.translatable("firefly_sword.hud.ultimate_charged").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD),
					true
			);
			serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.70F, 1.45F);
		}

		if (elapsed == JUST_START_TICKS) {
			player.displayClientMessage(
					Component.translatable("firefly_sword.hud.ultimate_just_ready").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
					true
			);
			serverLevel.sendParticles(ParticleTypes.FLASH, player.getX(), player.getY() + 1.25, player.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
			serverLevel.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.15, player.getZ(), 14, 0.65, 0.55, 0.65, 0.08);
			serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.05F, 1.85F);
		}

		if (elapsed == JUST_END_TICKS + 1) {
			player.displayClientMessage(
					Component.translatable("firefly_sword.hud.ultimate_charged").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD),
					true
			);
		}
	}

	@Override
	public void releaseUsing(ItemStack stack, Level level, LivingEntity living, int timeLeft) {
		if (!(living instanceof Player player)) {
			return;
		}
		int elapsed = getUseDuration(stack, living) - timeLeft;
		InteractionHand hand = player.getUsedItemHand();
		triggerSkillSwing(level, player, hand);

		if (elapsed < CHARGE_READY_TICKS) {
			// Short tap: Zero-CD 3-way 10-second Ultimate Annihilation Waves!
			if (level instanceof ServerLevel serverLevel) {
				FireflyResonantCombat.castUltimateQuickWaves(serverLevel, player);
			}
			return;
		}

		// Charged release: 【焦土灭星 · 天地倾覆】 Sky-Eclipse Cataclysm!
		boolean isJust = elapsed >= JUST_START_TICKS && elapsed <= JUST_END_TICKS;
		if (level instanceof ServerLevel serverLevel) {
			FireflyResonantCombat.castScorchedStarApocalypse(serverLevel, player, isJust);
		}
	}

	@Override
	public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
		if (isSelected && level instanceof ServerLevel serverLevel && entity instanceof Player player) {
			FireflyResonantCombat.onUltimateHeldTick(serverLevel, player);
		}
	}

	@Override
	public boolean onLeftClickEntity(ItemStack stack, Player player, Entity entity) {
		// Handles BOTH LivingEntity AND multipart bosses (like EnderDragonPart!) cleanly on left-click!
		if (player.level() instanceof ServerLevel serverLevel) {
			FireflyResonantCombat.onUltimateMeleeHit(serverLevel, player, entity);
		}
		return false;
	}

	@Override
	public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
		if (target.level() instanceof ServerLevel serverLevel && attacker instanceof Player player) {
			FireflyResonantCombat.onUltimateMeleeHit(serverLevel, player, target);
		}
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("item.firefly_sword.firefly_sword_ultimate.tooltip", false, 1.0F));
		tooltipComponents.add(buildPowerSyncTooltipLine("100%", 1.8F));
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("firefly_sword.tooltip.ultimate_apocalypse_line", false, 2.6F));
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("firefly_sword.tooltip.ultimate_annihilate_line", false, 3.4F));
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("firefly_sword.tooltip.ultimate_passive_line", false, 4.2F));
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("item.firefly_sword.firefly_sword_ultimate.skill_tip", false, 5.0F));
	}
}
