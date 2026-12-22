package com.arisgear.item;

import com.arisgear.util.ArisTextGradient;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public class ArisArmorItem extends ArmorItem {
    private final int flightBonusSeconds;

    public ArisArmorItem(ArmorMaterial material, Type type, Properties properties, int flightBonusSeconds) {
        super(material, type, properties);
        this.flightBonusSeconds = flightBonusSeconds;
    }

    public int getFlightBonusSeconds() {
        return flightBonusSeconds;
    }

    public boolean isFlagshipPiece() {
        return this.getType() == Type.CHESTPLATE;
    }

    /**
     * Forge 1.20.1 armor-layer hook: always use the bundled 100% transparent `aris_empty` layer textures
     * (`textures/models/armor/aris_empty_layer_1.png` / `_layer_2.png`) so vanilla armor boxes never overlap
     * our custom floating OBJ gear. (In 1.21.1 this was selected through ArmorMaterial.Layer.)
     */
    @Override
    public String getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, String type) {
        int layer = (slot == EquipmentSlot.LEGS) ? 2 : 1;
        return "aris_gear:textures/models/armor/aris_empty_layer_" + layer + ".png";
    }

    private String slotKey() {
        return switch (this.getType()) {
            case HELMET -> "helmet";
            case CHESTPLATE -> "chestplate";
            case LEGGINGS -> "leggings";
            case BOOTS -> "boots";
        };
    }

    @Override
    public Component getName(ItemStack stack) {
        return ArisTextGradient.cyberTranslated(this.getDescriptionId(stack), true, 0.0F, isFlagshipPiece());
    }

    @Override
    public void appendHoverText(ItemStack stack, Level context, List<Component> tooltip, TooltipFlag flag) {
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
