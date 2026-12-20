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
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Standalone SlashBlade-adapted Firefly Sword (流萤·春日手信「星火拔刀」).
 *
 * Crafted from the base Firefly Sword + SlashBlade ProudSoul materials:
 * - Keeps 100% OUR frosted luminous Firefly Sword 3D model (always visible in 1st-person & YSM 3rd-person!)
 * - Keeps 100% OUR custom high-FPS fast/slow attack animations & 3D glowing crescent VFX
 * - Integrates 1 Custom SA ("死星过载 · 焦土星海") via right-click charge (with Just-Frame golden window!)
 * - Integrates 2 Custom SEs ("完全燃烧" Lv.20 & "焦土共鸣" Lv.30) on held passive, melee hits, and SA bursts!
 */
public class FireflyResonantSwordItem extends FireflySwordItem {
	private static final int MAX_USE_TICKS = 72000;
	private static final int SA_CHARGE_TICKS = 10;     // 0.5s hold -> Standard SA
	private static final int JUST_WINDOW_START = 14;   // 0.7s hold -> Golden flash Just-Frame start
	private static final int JUST_WINDOW_END = 24;     // 1.2s hold -> Generous 0.5s Just-Frame window

	public FireflyResonantSwordItem(Tier tier, Properties properties) {
		super(tier, properties);
	}

	@Override
	public int getUseDuration(ItemStack stack, LivingEntity entity) {
		return MAX_USE_TICKS;
	}

	@Override
	public UseAnim getUseAnimation(ItemStack stack) {
		// Keep our custom 1st-person hand grip steady while charging SA
		return UseAnim.NONE;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		player.startUsingItem(hand);
		return InteractionResultHolder.consume(stack);
	}

	@Override
	public void onUseTick(Level level, LivingEntity living, ItemStack stack, int remainingUseDuration) {
		if (!(level instanceof ServerLevel serverLevel) || !(living instanceof Player player)) {
			return;
		}
		int elapsed = getUseDuration(stack, living) - remainingUseDuration;

		// Subtle gathering emerald-cyan sparks while charging
		if (elapsed >= 2 && elapsed % 4 == 0) {
			boolean inJust = elapsed >= JUST_WINDOW_START && elapsed <= JUST_WINDOW_END;
			double px = player.getX();
			double py = player.getY() + 1.0;
			double pz = player.getZ();
			serverLevel.sendParticles(
					inJust ? ParticleTypes.END_ROD : ParticleTypes.GLOW,
					px, py, pz,
					inJust ? 6 : 3,
					0.45, 0.45, 0.45,
					inJust ? 0.05 : 0.02
			);
			if (elapsed >= SA_CHARGE_TICKS) {
				serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, px, py, pz, 2, 0.35, 0.35, 0.35, 0.02);
			}
		}

		// Standard SA charge ready cue
		if (elapsed == SA_CHARGE_TICKS) {
			player.displayClientMessage(
					Component.translatable("firefly_sword.hud.sa_charged").withStyle(ChatFormatting.AQUA),
					true
			);
			serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.60F, 1.30F);
		}

		// Golden Just-Frame window cue (reminiscent of SlashBlade's Just-Judgement glint!)
		if (elapsed == JUST_WINDOW_START) {
			player.displayClientMessage(
					Component.translatable("firefly_sword.hud.sa_just_ready").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
					true
			);
			serverLevel.sendParticles(ParticleTypes.FLASH, player.getX(), player.getY() + 1.2, player.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
			serverLevel.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.1, player.getZ(), 10, 0.55, 0.45, 0.55, 0.06);
			serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.95F, 1.85F);
		}

		// Just window ended -> back to regular SA ready
		if (elapsed == JUST_WINDOW_END + 1) {
			player.displayClientMessage(
					Component.translatable("firefly_sword.hud.sa_charged").withStyle(ChatFormatting.AQUA),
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

		// Always perform our original Firefly Sword heroic skill swing & 3D glowing crescent VFX!
		triggerSkillSwing(level, player, hand);

		if (elapsed < SA_CHARGE_TICKS) {
			// Short tap: Zero-CD Quick Twin Cross-Drive!
			if (level instanceof ServerLevel serverLevel) {
				FireflyResonantCombat.castQuickDrive(serverLevel, player);
			}
			return;
		}

		// Charged release: Zero-CD Custom SA "死星过载 · 焦土星海" (Just-Frame enhanced in golden window!)
		boolean isJust = elapsed >= JUST_WINDOW_START && elapsed <= JUST_WINDOW_END;
		if (level instanceof ServerLevel serverLevel) {
			FireflyResonantCombat.castDyingStarOverload(serverLevel, player, isJust);
		}
	}

	@Override
	public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
		super.inventoryTick(stack, level, entity, slotId, isSelected);
		if (isSelected && level instanceof ServerLevel serverLevel && entity instanceof Player player) {
			FireflyResonantCombat.onHeldTick(serverLevel, player);
		}
	}

	@Override
	public void postHurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
		super.postHurtEnemy(stack, target, attacker);
		if (target.level() instanceof ServerLevel serverLevel && attacker instanceof Player player) {
			FireflyResonantCombat.onMeleeHit(serverLevel, player, target);
		}
	}

	@Override
	public boolean isFoil(ItemStack stack) {
		// Let our bespoke animated crystal slot decorator shine purely in blue-white/gold unless enchanted!
		return super.isFoil(stack);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
		String skillName = FireflyTextGradient.resolveClientString("slash_art.firefly_sword.dying_star_overload");
		String combustionName = FireflyTextGradient.resolveClientString("se.firefly_sword.complete_combustion");
		String scorchedName = FireflyTextGradient.resolveClientString("se.firefly_sword.scorched_earth_resonance");

		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("item.firefly_sword.firefly_sword_resonant.tooltip", false, 1.0F));
		tooltipComponents.add(buildPowerSyncTooltipLine("50%", 1.8F));
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("firefly_sword.tooltip.sa_line", false, 2.6F, skillName));
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("firefly_sword.tooltip.se_combustion_line", false, 3.4F, combustionName));
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("firefly_sword.tooltip.se_scorched_line", false, 4.2F, scorchedName));
		tooltipComponents.add(FireflyTextGradient.blueWhiteTranslated("item.firefly_sword.firefly_sword_resonant.skill_tip", false, 5.0F));
	}
}
