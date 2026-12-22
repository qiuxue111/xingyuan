package com.mikutwinblades.item;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import com.mikutwinblades.util.MikuTextGradient;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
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
    /** NBT key replacing the 1.21 DataComponent "miku_twinblades:weapon_form" (persisted + synced with the ItemStack). */
    public static final String WEAPON_FORM_TAG = "MikuWeaponForm";

    public MikuTwinBladesItem(Properties properties) {
        super(properties);
    }

    public int getTier() {
        return 1;
    }

    public static double attackDamageForTier(int tier) {
        return (tier >= 3) ? 19.0 : ((tier >= 2) ? 14.0 : 8.0);
    }

    public static double attackSpeedForTier(int tier) {
        return (tier >= 3) ? -0.8 : ((tier >= 2) ? -1.0 : -1.2);
    }

    /**
     * 1.20.1 equivalent of the 1.21 Item.Properties#attributes(...) declaration: main-hand attack damage / speed
     * are attached through getDefaultAttributeModifiers instead of a DataComponent.
     */
    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        Multimap<Attribute, AttributeModifier> base = super.getDefaultAttributeModifiers(slot);
        if (slot != EquipmentSlot.MAINHAND) {
            return base;
        }
        ImmutableMultimap.Builder<Attribute, AttributeModifier> builder = ImmutableMultimap.builder();
        builder.putAll(base);
        builder.put(Attributes.ATTACK_DAMAGE,
                new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Weapon modifier", attackDamageForTier(getTier()), AttributeModifier.Operation.ADDITION));
        builder.put(Attributes.ATTACK_SPEED,
                new AttributeModifier(BASE_ATTACK_SPEED_UUID, "Weapon modifier", attackSpeedForTier(getTier()), AttributeModifier.Operation.ADDITION));
        return builder.build();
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
        CompoundTag tag = stack.getTag();
        return tag != null ? tag.getInt(WEAPON_FORM_TAG) : FORM_TANGDAO;
    }

    public static void setWeaponForm(ItemStack stack, int form) {
        if (stack != null && !stack.isEmpty()) {
            stack.getOrCreateTag().putInt(WEAPON_FORM_TAG, form);
        }
    }

    @Override
    public EquipmentSlot getEquipmentSlot() {
        return EquipmentSlot.HEAD;
    }

    /** Forge 1.20.1 equipment-slot hook (ItemStack#getEquipmentSlot) so shift-click / armor slot logic picks HEAD. */
    @Override
    public EquipmentSlot getEquipmentSlot(ItemStack stack) {
        return EquipmentSlot.HEAD;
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
    public void appendHoverText(ItemStack stack, Level context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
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
