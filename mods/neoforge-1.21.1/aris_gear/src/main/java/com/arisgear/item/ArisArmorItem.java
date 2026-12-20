package com.arisgear.item;

import net.minecraft.ChatFormatting;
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

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (flightBonusSeconds > 0) {
            tooltip.add(Component.translatable("tooltip.aris_gear.flight_bonus", flightBonusSeconds)
                    .withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(Component.translatable("tooltip.aris_gear.flight_none")
                    .withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.translatable("tooltip.aris_gear.full_set").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tooltip.aris_gear.mode_hint", "V").withStyle(ChatFormatting.DARK_AQUA));
    }
}
