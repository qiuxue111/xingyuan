package com.castoricescythe.item;

import com.castoricescythe.core.CastoriceCombatEngine;
import com.castoricescythe.util.CastoriceTextGradient;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Tier 3: 遐蝶·终焉镰刀「遗世冥域」 (max(100, 100% of strongest external weapon)).
 * Zero-block-break true annihilation melee/waves + instant 48~64 block Nether Realm with colossal Pollux spectral dragon!
 */
public class CastoriceThanatosScytheItem extends CastoricePolluxScytheItem {
    public CastoriceThanatosScytheItem(Tier tier, Properties properties) {
        super(tier, properties);
    }

    @Override
    public int getScytheTier() {
        return 3;
    }

    @Override
    public boolean onLeftClickEntity(ItemStack stack, Player player, Entity entity) {
        if (player.level() instanceof ServerLevel serverLevel) {
            CastoriceCombatEngine.onMeleeHit(serverLevel, player, entity, 3);
        }
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(CastoriceTextGradient.amethystTranslated("item.castorice_scythe.castorice_scythe_thanatos.tooltip", false, 1.0F));
        tooltipComponents.add(buildPowerSyncTooltipLine("100%", 1.8F));
        tooltipComponents.add(CastoriceTextGradient.amethystTranslated("castorice_scythe.tooltip.ultimate_domain_line", false, 2.6F));
        tooltipComponents.add(CastoriceTextGradient.amethystTranslated("castorice_scythe.tooltip.ultimate_annihilate_line", false, 3.4F));
        tooltipComponents.add(CastoriceTextGradient.amethystTranslated("castorice_scythe.tooltip.ultimate_passive_line", false, 4.2F));
        tooltipComponents.add(CastoriceTextGradient.amethystTranslated("item.castorice_scythe.castorice_scythe_thanatos.skill_tip", false, 5.0F));
    }
}
