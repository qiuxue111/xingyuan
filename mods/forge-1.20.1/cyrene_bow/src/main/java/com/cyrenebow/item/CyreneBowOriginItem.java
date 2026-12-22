package com.cyrenebow.item;

import com.cyrenebow.core.CyreneCombatEngine;
import com.cyrenebow.core.CyrenePowerScanner;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Tier 1: Cyrene's Bow - Origin of Hope (昔涟之弓 · 往昔的起点)
 * Visuals: Normal Satin Lavender-Wing Form (Ref Image 1) + Rose-Pink Crystal Arrow.
 */
public class CyreneBowOriginItem extends BowItem {
    public CyreneBowOriginItem(Properties properties) {
        super(properties);
    }

    public int getTier() {
        return 1;
    }

    public boolean isSkinAppearance() {
        return false;
    }

    public int getFullDrawTicks() {
        return 12; // 0.6s crisp draw
    }

    public int getUltimateDrawTicks() {
        return 18; // 0.9s golden starburst ultimate charge
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.BOW;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 72000;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            com.cyrenebow.client.CyreneClientUltState.onUseStart(false);
        }
        player.startUsingItem(hand);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            CyreneCombatEngine.onChargeStarted(sp);
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55F, 1.45F + getTier() * 0.12F);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity living, ItemStack stack, int remainingUseDuration) {
        if (!(living instanceof Player player)) {
            return;
        }
        int usedTicks = getUseDuration(stack) - remainingUseDuration;
        if (!level.isClientSide && level instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
            if (usedTicks == getFullDrawTicks()) {
                sl.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.45F, 1.75F);
            }
            if (getTier() >= 3 && usedTicks == getUltimateDrawTicks()
                    && CyreneCombatEngine.isUltimateCharging(sp) && CyreneCombatEngine.canCastUltimate(sp)) {
                sl.playSound(null, sp.getX(), sp.getY(), sp.getZ(),
                        SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.70F, 1.55F);
            }
        }
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeCharged) {
        if (!(entity instanceof Player player)) {
            return;
        }
        int usedTicks = getUseDuration(stack) - timeCharged;
        if (level.isClientSide) {
            return;
        }
        float power = Mth.clamp(usedTicks / (float) getFullDrawTicks(), 0.25F, 1.0F);
        if (level instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
            CyreneCombatEngine.onBowRelease(sl, sp, this, usedTicks, power);
        }
    }

    @Override
    public boolean onEntitySwing(ItemStack stack, LivingEntity entity) {
        // Forge 1.20.1 only exposes the two-argument swing hook; it is invoked on the swung
        // hand's ItemStack (main hand for normal attacks), matching the original main-hand guard.
        if (entity instanceof ServerPlayer sp && sp.level() instanceof ServerLevel sl) {
            if (sp.isShiftKeyDown() && getTier() >= 2) {
                CyreneCombatEngine.tryCastElysiumDomain(sp);
            } else {
                CyreneCombatEngine.performQuickStarArc(sl, sp, this);
            }
        }
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        CyrenePowerScanner.ScanResult scan = CyrenePowerScanner.getOrScan();
        String keyPrefix = getDescriptionId();
        tooltip.add(Component.translatable(keyPrefix + ".tooltip").withStyle(ChatFormatting.LIGHT_PURPLE));
        tooltip.add(Component.translatable(keyPrefix + ".skill_tip").withStyle(ChatFormatting.AQUA));

        double tierDmg = CyrenePowerScanner.getTierDamage(getTier());
        String ratioStr = switch (getTier()) {
            case 3 -> "100%";
            case 2 -> "55%";
            default -> "15%";
        };
        double minFloor = switch (getTier()) {
            case 3 -> CyrenePowerScanner.TIER_3_MIN;
            case 2 -> CyrenePowerScanner.TIER_2_MIN;
            default -> CyrenePowerScanner.TIER_1_MIN;
        };
        tooltip.add(Component.translatable(
                "cyrene_bow.tooltip.power_sync",
                scan.strongestItem().getDescription(),
                CyrenePowerScanner.formatDamage(scan.maxAttack()),
                CyrenePowerScanner.formatDamage(tierDmg),
                ratioStr,
                CyrenePowerScanner.formatDamage(minFloor)
        ).withStyle(ChatFormatting.GOLD));
        if (getTier() >= 2) {
            tooltip.add(Component.translatable("cyrene_bow.tooltip.stream_line").withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.translatable("cyrene_bow.tooltip.domain_line").withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        if (getTier() >= 3) {
            tooltip.add(Component.translatable("cyrene_bow.tooltip.recollection_line").withStyle(ChatFormatting.WHITE));
            tooltip.add(Component.translatable("cyrene_bow.tooltip.ultimate_line").withStyle(ChatFormatting.GOLD));
            tooltip.add(Component.translatable("cyrene_bow.tooltip.infinity_passive_line").withStyle(ChatFormatting.AQUA));
        }
    }
}
