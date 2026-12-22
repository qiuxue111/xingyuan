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
	public net.minecraft.world.InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		return super.use(level, player, hand);
	}

	@Override
	public void onUseTick(Level level, LivingEntity living, ItemStack stack, int remainingUseDuration) {
		super.onUseTick(level, living, stack, remainingUseDuration);
	}

	@Override
	public void releaseUsing(ItemStack stack, Level level, LivingEntity living, int timeLeft) {
		if (!(living instanceof Player player)) {
			return;
		}
		int elapsed = getUseDuration(stack) - timeLeft;
		InteractionHand hand = player.getUsedItemHand();
		triggerSkillSwing(level, player, hand);
		if (elapsed < CHARGE_READY_TICKS) {
			// Direct RMB short tap: Zero-CD 3-way quick waves!
			if (level instanceof ServerLevel serverLevel) {
				FireflyResonantCombat.castUltimateQuickWaves(serverLevel, player);
			}
			return;
		}
		// Direct RMB hold -> Tier 2 SA 【死星过载 · 焦土星海】! (Tier 3 Ultimate is triggered via Mouse Side Button 5!)
		boolean isJust = elapsed >= JUST_START_TICKS && elapsed <= JUST_END_TICKS;
		if (level instanceof ServerLevel serverLevel) {
			FireflyResonantCombat.castDyingStarOverload(serverLevel, player, isJust);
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
	public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
		boolean result = super.hurtEnemy(stack, target, attacker);
		if (target.level() instanceof ServerLevel serverLevel && attacker instanceof Player player) {
			FireflyResonantCombat.onUltimateMeleeHit(serverLevel, player, target);
		}
		return result;
	}

	@Override
	public void appendHoverText(ItemStack stack, Level context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("item.firefly_sword.firefly_sword_ultimate.tooltip", false, 1.0F));
		tooltipComponents.add(buildPowerSyncTooltipLine("100%", 1.8F));
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("firefly_sword.tooltip.ultimate_apocalypse_line", false, 2.6F));
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("firefly_sword.tooltip.ultimate_annihilate_line", false, 3.4F));
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("firefly_sword.tooltip.ultimate_passive_line", false, 4.2F));
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("item.firefly_sword.firefly_sword_ultimate.skill_tip", false, 5.0F));
	}
}
