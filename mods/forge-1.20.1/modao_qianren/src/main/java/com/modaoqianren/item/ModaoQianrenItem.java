package com.modaoqianren.item;

import com.modaoqianren.core.ModaoCombatEngine;
import com.modaoqianren.util.ModaoTextGradient;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
    private static final int ULT_CHARGE_TICKS = 10; // 0.5s RMB charge after LMB prime -> Stage 3 Ultimate!
    private final int weaponTier;

    /**
     * Forge 1.20.1 {@link SwordItem} takes explicit base attack damage / attack speed (the 1.21
     * {@code Item.Properties.attributes(...)} API does not exist). The original
     * {@code SwordItem.createAttributes(tier, 4, -2.2F / -2.1F / -2.0F)} produced
     * ATTACK_DAMAGE = 4 + tier.getAttackDamageBonus() and the given ATTACK_SPEED, which is exactly
     * what {@code super(tier, 4, attackSpeed, properties)} builds.
     */
    public ModaoQianrenItem(int weaponTier, Tier tier, float attackSpeed, Properties properties) {
        super(tier, 4, attackSpeed, properties);
        this.weaponTier = weaponTier;
    }

    public int getWeaponTier() {
        return this.weaponTier;
    }

    /**
     * 1.20.1 replacement for the NeoForge 1.21 {@code DataComponents.UNBREAKABLE} component:
     * all three tiers are unbreakable and never consume durability.
     */
    @Override
    public boolean canBeDepleted() {
        return false;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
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

        if (this.weaponTier == 1) {
            // Do NOT call player.swing() here — Stage 1 drives its own entity-locked thrust & slash choreography!
            if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer sp) {
                ModaoCombatEngine.triggerStage1Slash(serverLevel, sp, 1);
            }
            return InteractionResultHolder.consume(stack);
        }

        // Tier 2 & Tier 3 normal RMB: start holdable channel (short tap -> Stage 1 slash, hold -> Stage 2 homing!)
        // (Tier 3 Ultimate is triggered exclusively via Mouse Side Button 5!)
        player.startUsingItem(hand);
        if (!level.isClientSide()) {
            applyChargeSpeedBuff(player);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void onUseTick(Level level, LivingEntity livingEntity, ItemStack stack, int remainingUseDuration) {
        if (this.weaponTier < 2 || level.isClientSide()) {
            return;
        }
        // Grant Speed II continuously while charging/channeling so Modao feels weightless and hyper-mobile!
        applyChargeSpeedBuff(livingEntity);
        // onUseTick runs *before* vanilla decrements the remaining duration.
        int heldTicks = getUseDuration(stack) - remainingUseDuration + 1;
        if (level instanceof ServerLevel serverLevel && livingEntity instanceof ServerPlayer sp) {
            if (heldTicks >= HOLD_THRESHOLD_TICKS) {
                ModaoCombatEngine.maintainStage2Homing(serverLevel, sp, this.weaponTier);
            }
        }
    }

    private static void applyChargeSpeedBuff(LivingEntity entity) {
        MobEffectInstance existing = entity.getEffect(MobEffects.MOVEMENT_SPEED);
        if (existing == null || existing.getAmplifier() < 1 || (existing.getAmplifier() == 1 && existing.getDuration() < 10)) {
            entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 12, 1, true, false, true));
        }
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity livingEntity, int timeCharged) {
        if (this.weaponTier < 2 || level.isClientSide()) {
            return;
        }
        int heldTicks = getUseDuration(stack) - timeCharged;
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
    public Component getName(ItemStack stack) {
        return ModaoTextGradient.amethystTranslated(this.getDescriptionId(stack), true, 0.0F, this.weaponTier);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(ModaoTextGradient.amethystTranslated("modao_qianren.tooltip.tagline", false, 1.0F, this.weaponTier));
        tooltip.add(ModaoTextGradient.amethystTranslated("modao_qianren.tooltip.controls", false, 2.0F, this.weaponTier));
        tooltip.add(ModaoTextGradient.amethystTranslated("modao_qianren.tooltip.tier1.skill", false, 3.0F, this.weaponTier));
        if (this.weaponTier >= 2) {
            tooltip.add(ModaoTextGradient.amethystTranslated("modao_qianren.tooltip.tier2.skill", false, 4.0F, this.weaponTier));
        }
        if (this.weaponTier >= 3) {
            tooltip.add(ModaoTextGradient.amethystTranslated("modao_qianren.tooltip.tier3.skill", false, 5.0F, this.weaponTier));
        }
    }
}
