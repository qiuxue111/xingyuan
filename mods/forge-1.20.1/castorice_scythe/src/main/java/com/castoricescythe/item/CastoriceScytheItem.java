package com.castoricescythe.item;

import com.castoricescythe.core.CastoriceCombatEngine;
import com.castoricescythe.core.CastoricePowerScanner;
import com.castoricescythe.util.CastoriceTextGradient;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Tier 1: 遐蝶镰刀 · 哀悼之镰 (max(10, 10% of strongest external weapon)).
 */
public class CastoriceScytheItem extends SwordItem {
    public CastoriceScytheItem(Tier tier, Properties properties) {
        // Forge 1.20.1 SwordItem requires explicit base attack damage / speed. The damage is replaced
        // dynamically by CastoricePowerScanner's ItemAttributeModifierEvent handler; the per-tier attack
        // speed is applied there as well.
        super(tier, 3, -2.4F, properties);
    }

    public int getScytheTier() {
        return 1;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        player.swing(hand, true);
        if (level instanceof ServerLevel serverLevel) {
            CastoriceCombatEngine.castQuickReap(serverLevel, player, getScytheTier());
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        super.inventoryTick(stack, level, entity, slotId, isSelected);
        if (isSelected && level instanceof ServerLevel serverLevel && entity instanceof Player player) {
            CastoriceCombatEngine.onHeldTick(serverLevel, player, getScytheTier());
        }
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        boolean result = super.hurtEnemy(stack, target, attacker);
        if (target.level() instanceof ServerLevel serverLevel && attacker instanceof Player player) {
            CastoriceCombatEngine.onMeleeHit(serverLevel, player, target, getScytheTier());
        }
        return result;
    }

    @Override
    public Component getName(ItemStack stack) {
        return CastoriceTextGradient.amethystTranslated(this.getDescriptionId(stack), true, 0.0F);
    }

    protected Component buildPowerSyncTooltipLine(String ratioLabel, float phaseOffset) {
        CastoricePowerScanner.ScanResult scan = CastoricePowerScanner.getOrScan();
        String refName = scan.strongestItem() != null
                ? CastoriceTextGradient.resolveClientString(scan.strongestItem().getDescriptionId())
                : scan.strongestItemId().toString();
        String refAtk = CastoricePowerScanner.formatDamage(scan.maxAttack());
        String myAtk = CastoricePowerScanner.formatDamage(CastoricePowerScanner.getTargetAttackForItem(this));
        String minAtk = CastoricePowerScanner.formatDamage(CastoricePowerScanner.getMinAttackForItem(this));
        return CastoriceTextGradient.amethystTranslated(
                "castorice_scythe.tooltip.power_sync",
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
        tooltipComponents.add(CastoriceTextGradient.amethystTranslated("item.castorice_scythe.castorice_scythe.tooltip", false, 1.0F));
        tooltipComponents.add(buildPowerSyncTooltipLine("10%", 1.9F));
        tooltipComponents.add(CastoriceTextGradient.amethystTranslated("castorice_scythe.tooltip.mooncocoon_line", false, 2.8F));
        tooltipComponents.add(CastoriceTextGradient.amethystTranslated("item.castorice_scythe.castorice_scythe.skill_tip", false, 3.7F));
    }
}
