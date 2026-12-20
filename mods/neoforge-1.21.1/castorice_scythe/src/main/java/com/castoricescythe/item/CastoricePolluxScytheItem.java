package com.castoricescythe.item;

import com.castoricescythe.core.CastoriceCombatEngine;
import com.castoricescythe.core.CastoriceSwingState;
import com.castoricescythe.util.CastoriceTextGradient;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Tier 2: 遐蝶镰刀「死龙·玻吕刻斯」 (max(50, 50% of strongest external weapon)).
 * Adds charged RMB Nether Realm + 3D Spectral Dragon Pollux summon (at 100% Newbud) & early dive detonation!
 */
public class CastoricePolluxScytheItem extends CastoriceScytheItem {
    protected static final int MAX_USE_TICKS = 72000;
    protected static final int CHARGE_READY_TICKS = 10;
    protected static final int JUST_START_TICKS = 14;
    protected static final int JUST_END_TICKS = 24;

    public CastoricePolluxScytheItem(Tier tier, Properties properties) {
        super(tier, properties);
    }

    @Override
    public int getScytheTier() {
        return 2;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return MAX_USE_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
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

        if (elapsed >= 2 && elapsed % 3 == 0) {
            boolean inJust = elapsed >= JUST_START_TICKS && elapsed <= JUST_END_TICKS;
            serverLevel.sendParticles(
                    inJust ? ParticleTypes.END_ROD : ParticleTypes.WITCH,
                    player.getX(), player.getY() + 1.05, player.getZ(),
                    inJust ? 7 : 4,
                    0.50, 0.50, 0.50,
                    inJust ? 0.05 : 0.025
            );
        }

        if (elapsed == CHARGE_READY_TICKS) {
            boolean hasDragon = getScytheTier() >= 3 && CastoriceCombatEngine.getActiveDragon(serverLevel, player) != null;
            boolean fullNewbud = player.isCreative() || CastoriceCombatEngine.getNewbud(player.getUUID()) >= 100;
            String key;
            if (hasDragon) {
                key = "castorice_scythe.hud.dive_ready";
            } else if (getScytheTier() >= 3) {
                key = "castorice_scythe.hud.domain_ready";
            } else {
                key = fullNewbud ? "castorice_scythe.hud.tier2_overdrive_ready" : "castorice_scythe.hud.flower_ready";
            }
            player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD), true);
            serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.75F, 1.30F);
        }

        if (elapsed == JUST_START_TICKS) {
            player.displayClientMessage(
                    Component.translatable("castorice_scythe.hud.just_ready").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                    true
            );
            serverLevel.sendParticles(ParticleTypes.FLASH, player.getX(), player.getY() + 1.2, player.getZ(), 1, 0, 0, 0, 0);
            serverLevel.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.1, player.getZ(), 10, 0.55, 0.45, 0.55, 0.06);
            serverLevel.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.95F, 1.85F);
        }
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity living, int timeLeft) {
        if (!(living instanceof Player player)) {
            return;
        }
        int elapsed = getUseDuration(stack, living) - timeLeft;
        InteractionHand hand = player.getUsedItemHand();
        if (elapsed < CHARGE_READY_TICKS) {
            player.swing(hand, true);
            if (level instanceof ServerLevel serverLevel) {
                CastoriceCombatEngine.castQuickReap(serverLevel, player, getScytheTier());
            }
            return;
        }

        if (level.isClientSide()) {
            CastoriceSwingState.triggerChargedCleave(player.getId(), hand == InteractionHand.OFF_HAND);
        }
        player.swing(hand, true);

        boolean isJust = elapsed >= JUST_START_TICKS && elapsed <= JUST_END_TICKS;
        if (level instanceof ServerLevel serverLevel) {
            CastoriceCombatEngine.castChargedAbility(serverLevel, player, isJust, getScytheTier());
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(CastoriceTextGradient.amethystTranslated("item.castorice_scythe.castorice_scythe_pollux.tooltip", false, 1.0F));
        tooltipComponents.add(buildPowerSyncTooltipLine("50%", 1.8F));
        tooltipComponents.add(CastoriceTextGradient.amethystTranslated("castorice_scythe.tooltip.pollux_domain_line", false, 2.6F));
        tooltipComponents.add(CastoriceTextGradient.amethystTranslated("castorice_scythe.tooltip.mooncocoon_line", false, 3.4F));
        tooltipComponents.add(CastoriceTextGradient.amethystTranslated("item.castorice_scythe.castorice_scythe_pollux.skill_tip", false, 4.2F));
    }
}
