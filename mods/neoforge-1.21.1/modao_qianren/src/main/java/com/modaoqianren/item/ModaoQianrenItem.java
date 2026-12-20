package com.modaoqianren.item;

import com.modaoqianren.core.ModaoCombatEngine;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Three-tier Thousand Demon Daggers (魔刀千刃) Tang-dao weapon:
 * - Tier 1: Right-click -> shatter into shards, linear forward extension, sweep slash & recall
 * - Tier 2: Hold Right-click -> sustained shattered form with continuous auto-homing (Tap RMB = Tier 1 slash)
 * - Tier 3: Left-click then Right-click -> Ultimate (Cone burst -> Self orbit -> 60m straight-line storm -> Return to scabbard),
 *           plus inherits Tier 1 & Tier 2 controls.
 */
public class ModaoQianrenItem extends SwordItem {
    private static final int HOLD_THRESHOLD_TICKS = 3;
    private final int weaponTier;

    public ModaoQianrenItem(int weaponTier, Tier tier, Properties properties) {
        super(tier, properties);
        this.weaponTier = weaponTier;
    }

    public int getWeaponTier() {
        return this.weaponTier;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return this.weaponTier >= 2 ? 72000 : 0;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResultHolder.pass(stack);
        }

        // Tier 3: check LMB -> RMB combo trigger first on BOTH client and server!
        if (this.weaponTier >= 3) {
            if (level.isClientSide()) {
                if (com.modaoqianren.core.ModaoClientState.consumeClientComboPrime()) {
                    return InteractionResultHolder.consume(stack);
                }
            } else if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer sp) {
                if (ModaoCombatEngine.consumeComboPrime(sp)) {
                    // Match the client even when the ultimate is still cooling down.
                    ModaoCombatEngine.triggerStage3Ultimate(serverLevel, sp);
                    return InteractionResultHolder.consume(stack);
                }
            }
        }

        if (this.weaponTier == 1) {
            // Do NOT call player.swing() here — Stage 1 drives its own entity-locked thrust & slash choreography!
            if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer sp) {
                ModaoCombatEngine.triggerStage1Slash(serverLevel, sp, 1);
            }
            return InteractionResultHolder.consume(stack);
        }

        // Tier 2 & Tier 3 normal RMB: start holdable channel (short tap -> Stage 1 slash, hold -> Stage 2 homing!)
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity livingEntity, ItemStack stack, int remainingUseDuration) {
        if (this.weaponTier < 2 || level.isClientSide()) {
            return;
        }
        // onUseTick runs *before* vanilla decrements the remaining duration.
        int heldTicks = getUseDuration(stack, livingEntity) - remainingUseDuration + 1;
        if (heldTicks >= HOLD_THRESHOLD_TICKS && level instanceof ServerLevel serverLevel && livingEntity instanceof ServerPlayer sp) {
            ModaoCombatEngine.maintainStage2Homing(serverLevel, sp, this.weaponTier);
        }
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity livingEntity, int timeCharged) {
        if (this.weaponTier < 2 || level.isClientSide()) {
            return;
        }
        int heldTicks = getUseDuration(stack, livingEntity) - timeCharged;
        if (level instanceof ServerLevel serverLevel && livingEntity instanceof ServerPlayer sp) {
            if (heldTicks < HOLD_THRESHOLD_TICKS) {
                // Quick tap RMB -> Stage 1 linear extension & sweep slash (no spurious melee swing!)
                ModaoCombatEngine.triggerStage1Slash(serverLevel, sp, this.weaponTier);
            } else {
                // Released sustained Stage 2 channel -> recall all homing shards
                ModaoCombatEngine.releaseStage2Homing(serverLevel, sp);
            }
        }
    }

    // Only an explicit attack input primes the ultimate. A scripted swing for YSM
    // also invokes Item#onEntitySwing and must never count as a left click.
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("modao_qianren.tooltip.tagline").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
        tooltip.add(Component.translatable("modao_qianren.tooltip.controls").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("modao_qianren.tooltip.tier1.skill").withStyle(ChatFormatting.LIGHT_PURPLE));
        if (this.weaponTier >= 2) {
            tooltip.add(Component.translatable("modao_qianren.tooltip.tier2.skill").withStyle(ChatFormatting.AQUA));
        }
        if (this.weaponTier >= 3) {
            tooltip.add(Component.translatable("modao_qianren.tooltip.tier3.skill").withStyle(ChatFormatting.GOLD));
        }
    }
}
