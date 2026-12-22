package com.mikutwinblades.item;

import com.mikutwinblades.registry.ModDataComponents;
import com.mikutwinblades.util.MikuTextGradient;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Hatsune Miku Future Sci-Fi Short Tang-Dao Twin Blades (初音未来·苍律短唐刀双刃):
 * - Stage 1: LMB melee slash combo, RMB curved boomerang throw.
 * - Stage 2 / 3: LMB homing boomerang throw ONLY (no melee), RMB hold exclusively charges Miku Wave Beam!
 * - Equippable in Curios / Accessories mod slots OR vanilla Helmet slot (EquipmentSlot.HEAD)
 *   to activate glowing sonic twin-tails and autonomous auto-locking floating twin blades/leeks!
 */
public class MikuTwinBladesItem extends Item implements Equipable {
    public static final int FORM_TANGDAO = 0;
    public static final int FORM_TWIN_LEEKS = 1;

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
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    @Override
    public boolean canEquip(ItemStack stack, EquipmentSlot armorType, LivingEntity entity) {
        return armorType == EquipmentSlot.HEAD || super.canEquip(stack, armorType, entity);
    }

    /** Prevent right-clicking in-hand from accidentally swapping the weapon onto the helmet slot. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    /** Stage 2 / 3 have NO melee attack — left-click exclusively launches homing boomerang blades. */
    @Override
    public boolean onLeftClickEntity(ItemStack stack, Player player, Entity entity) {
        return getTier() >= 2;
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
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.stage2_left").withStyle(ChatFormatting.WHITE));
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.stage2_right").withStyle(ChatFormatting.AQUA));
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.stage3_domain").withStyle(ChatFormatting.LIGHT_PURPLE));
        } else if (tier == 2) {
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.stage2_subtitle").withStyle(ChatFormatting.AQUA));
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.stage2_left").withStyle(ChatFormatting.WHITE));
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.stage2_right").withStyle(ChatFormatting.AQUA));
        } else {
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.subtitle").withStyle(ChatFormatting.AQUA));
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.melee").withStyle(ChatFormatting.WHITE));
            tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.attack_primary").withStyle(ChatFormatting.AQUA));
        }
        tooltipComponents.add(Component.translatable(
                isLeek ? "tooltip.miku_twinblades.leek_form_active" : "tooltip.miku_twinblades.tangdao_form_active"
        ).withStyle(ChatFormatting.GREEN));
        tooltipComponents.add(Component.translatable("tooltip.miku_twinblades.form_note").withStyle(ChatFormatting.DARK_GRAY));
    }
}
