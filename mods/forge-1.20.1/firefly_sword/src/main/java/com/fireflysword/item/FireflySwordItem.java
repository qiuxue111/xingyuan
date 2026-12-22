package com.fireflysword.item;

import com.fireflysword.core.FireflyResonantCombat;
import com.fireflysword.core.FireflySwingState;
import com.fireflysword.core.FireflyWeaponPowerScanner;
import com.fireflysword.util.FireflyTextGradient;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Standalone Firefly's Spring Missive luminous energy sword (流萤·春日手信 光剑).
 * Works 100% independently with zero optional mod dependencies.
 */
public class FireflySwordItem extends SwordItem {
	public FireflySwordItem(Tier tier, Properties properties) {
		// Forge 1.20.1 SwordItem requires explicit base attack damage / speed. Damage is replaced dynamically
		// by FireflyWeaponPowerScanner's ItemAttributeModifierEvent; speed is also applied there per tier.
		super(tier, 3, -2.4F, properties);
	}

	@Override
	public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
		boolean result = super.hurtEnemy(stack, target, attacker);
		if (target.level() instanceof ServerLevel serverLevel) {
			target.setSecondsOnFire(2);
			double cx = target.getX();
			double cy = target.getY() + target.getBbHeight() * 0.55;
			double cz = target.getZ();
			serverLevel.sendParticles(ParticleTypes.GLOW, cx, cy, cz, 14, 0.35, 0.45, 0.35, 0.04);
			serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, cx, cy, cz, 7, 0.25, 0.30, 0.25, 0.03);
		}
		return result;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		triggerSkillSwing(level, player, hand);

		if (level instanceof ServerLevel serverLevel) {
			FireflyResonantCombat.castBaseSwordWave(serverLevel, player);
		}
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
	}

	protected void triggerSkillSwing(Level level, Player player, InteractionHand hand) {
		if (level.isClientSide()) {
			FireflySwingState.onSwingTriggered(player.getId(), hand == InteractionHand.OFF_HAND, true, true);
		}
		player.swing(hand, true);
	}

	@Override
	public Component getName(ItemStack stack) {
		return FireflyTextGradient.blueWhiteTranslated(this.getDescriptionId(stack), true, 0.0F);
	}

	protected Component buildPowerSyncTooltipLine(String ratioLabel, float phaseOffset) {
		FireflyWeaponPowerScanner.ScanResult scan = FireflyWeaponPowerScanner.getOrScan();
		String refName = scan.strongestItem() != null
				? FireflyTextGradient.resolveClientString(scan.strongestItem().getDescriptionId())
				: scan.strongestItemId().toString();
		String refAtk = FireflyWeaponPowerScanner.formatDamage(scan.maxAttack());
		String myAtk = FireflyWeaponPowerScanner.formatDamage(FireflyWeaponPowerScanner.getTargetAttackForItem(this));
		String minAtk = FireflyWeaponPowerScanner.formatDamage(FireflyWeaponPowerScanner.getMinAttackForItem(this));
		return FireflyTextGradient.blueWhiteTranslated(
				"firefly_sword.tooltip.power_sync",
				false,
				phaseOffset,
				refName,
				refAtk,
				myAtk,
				ratioLabel,
				minAtk
		);
	}

	@Override
	public void appendHoverText(ItemStack stack, Level context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("item.firefly_sword.firefly_sword.tooltip", false, 1.1F));
		tooltipComponents.add(buildPowerSyncTooltipLine("10%", 2.1F));
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("item.firefly_sword.firefly_sword.skill_tip", false, 3.2F));
	}
}
