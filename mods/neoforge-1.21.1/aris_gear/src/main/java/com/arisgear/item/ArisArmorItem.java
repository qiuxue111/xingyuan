package com.arisgear.item;

import com.arisgear.util.ArisTextGradient;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

public class ArisArmorItem extends ArmorItem {
    private final int flightBonusSeconds;

    public ArisArmorItem(Holder<ArmorMaterial> material, Type type, Properties properties, int flightBonusSeconds) {
        super(material, type, properties);
        this.flightBonusSeconds = flightBonusSeconds;
    }

    public int getFlightBonusSeconds() {
        return flightBonusSeconds;
    }

    public boolean isFlagshipPiece() {
        return this.getType() == Type.CHESTPLATE;
    }

    private String slotKey() {
        return switch (this.getType()) {
            case HELMET -> "helmet";
            case CHESTPLATE -> "chestplate";
            case LEGGINGS -> "leggings";
            case BOOTS -> "boots";
            default -> "helmet";
        };
    }

    @Override
    public Component getName(ItemStack stack) {
        return ArisTextGradient.cyberTranslated(this.getDescriptionId(stack), true, 0.0F, isFlagshipPiece());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        String key = slotKey();
        boolean flagship = isFlagshipPiece();
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear." + key + ".tagline", false, 1.0F, flagship));
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear." + key + ".mount", false, 2.0F, flagship));
        if (flightBonusSeconds > 0) {
            tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.flight_bonus", false, 3.0F, flagship, flightBonusSeconds));
        } else {
            tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.flight_none", false, 3.0F, flagship));
        }
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear." + key + ".plume", false, 4.0F, flagship));
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.full_set", false, 5.0F, flagship));
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.ysm_morph", false, 6.0F, flagship));
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.flight_controls", false, 7.0F, flagship));
    }
}
