package com.mikutwinblades.item;

import com.mikutwinblades.registry.ModDataComponents;
import com.mikutwinblades.util.MikuTextGradient;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Stage 1: Hatsune Miku Future Sci-Fi Short Tang-Dao Twin Blades (一阶段 · 苍律双刃 · 01 短唐刀).
 * - Left-Click: Agile alternating dual-blade melee slash combo (scaled by live music tempo!)
 * - Right-Click: Curved boomerang spinning-blade throw-and-catch (tap or hold to chain left blade!)
 */
public class MikuTwinBladesItem extends Item {
    public static final int FORM_TANGDAO = 0;
    public static final int FORM_TWIN_LEEKS = 1; // Reserved for upcoming Twin Leeks model

    public MikuTwinBladesItem(Properties properties) {
        super(properties);
    }

    public int getTier() {
        return 1;
    }

    public static ItemAttributeModifiers createAttributes() {
        return createAttributes(1);
    }

    public static ItemAttributeModifiers createAttributes(int tier) {
        double damage = (tier >= 3) ? 19.0 : ((tier >= 2) ? 14.0 : 8.0);
        double speed = (tier >= 3) ? -0.8 : ((tier >= 2) ? -1.0 : -1.2);
        return ItemAttributeModifiers.builder()
                .add(
                        Attributes.ATTACK_DAMAGE,
                        new AttributeModifier(BASE_ATTACK_DAMAGE_ID, damage, AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND
                )
                .add(
                        Attributes.ATTACK_SPEED,
                        new AttributeModifier(BASE_ATTACK_SPEED_ID, speed, AttributeModifier.Operation.ADD_VALUE),
                        EquipmentSlotGroup.MAINHAND
                )
                .build();
    }

    public static int getTierOf(ItemStack stack) {
        if (stack != null && stack.getItem() instanceof MikuTwinBladesItem item) {
            return item.getTier();
        }
        return 0;
    }

    public static int getWeaponForm(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return FORM_TANGDAO;
        }
        return stack.getOrDefault(ModDataComponents.WEAPON_FORM.get(), FORM_TANGDAO);
    }

    public static void setWeaponForm(ItemStack stack, int form) {
        if (stack != null && !stack.isEmpty()) {
            stack.set(ModDataComponents.WEAPON_FORM.get(), form);
        }
    }

    @Override
    public Component getName(ItemStack stack) {
        return MikuTextGradient.mikuTranslated(this.getDescriptionId(stack), true, 0.0F);
    }

    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return !player.isCreative();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        int tier = getTier();
        boolean isLeek = getWeaponForm(stack) == FORM_TWIN_LEEKS;
        if (tier >= 3) {
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.stage3_subtitle").withStyle(ChatFormatting.AQUA));
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.melee").withStyle(ChatFormatting.WHITE));
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.stage2_right").withStyle(ChatFormatting.AQUA));
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.stage3_domain").withStyle(ChatFormatting.LIGHT_PURPLE));
        } else if (tier == 2) {
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.stage2_subtitle").withStyle(ChatFormatting.AQUA));
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.melee").withStyle(ChatFormatting.WHITE));
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.stage2_right").withStyle(ChatFormatting.AQUA));
        } else {
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.subtitle").withStyle(ChatFormatting.AQUA));
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.stance").withStyle(ChatFormatting.GRAY));
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.melee").withStyle(ChatFormatting.WHITE));
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.attack_primary").withStyle(ChatFormatting.AQUA));
        }
        tooltipComponents.add(Component.translatable(
                isLeek ? "tooltip.miku_twinblades.leek_form_active" : "tooltip.miku_twinblades.tangdao_form_active"
        ).withStyle(ChatFormatting.GREEN));
        tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.form_note").withStyle(ChatFormatting.DARK_GRAY));
    }
}
