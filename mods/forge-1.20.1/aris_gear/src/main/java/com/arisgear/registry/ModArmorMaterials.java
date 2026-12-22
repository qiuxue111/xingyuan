package com.arisgear.registry;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;

/**
 * MC 1.20.1 armor material.
 *
 * 1.20.1's ArmorMaterial is an interface (not a record) and there is no ARMOR_MATERIAL registry
 * in Forge 1.20.1, so we provide a plain immutable implementation and pass it directly to ArmorItem.
 * The armor layer texture is overridden explicitly in ArisArmorItem#getArmorTexture to use the
 * bundled transparent `aris_empty` layers so vanilla armor boxes never overlap our custom OBJ gear.
 */
public final class ModArmorMaterials {
    /** Durability multipliers from vanilla 1.20.1 ArmorMaterials; original 1.21.1 code used Type#getDurability(42). */
    private static final int DURABILITY_BASE = 42;

    public static final ArmorMaterial ARIS_ALLOY = new ArisAlloyArmorMaterial();

    private ModArmorMaterials() {
    }

    public static final class ArisAlloyArmorMaterial implements ArmorMaterial {
        @Override
        public int getDurabilityForType(ArmorItem.Type type) {
            return switch (type) {
                case BOOTS -> 13 * DURABILITY_BASE;
                case LEGGINGS -> 15 * DURABILITY_BASE;
                case CHESTPLATE -> 16 * DURABILITY_BASE;
                case HELMET -> 11 * DURABILITY_BASE;
            };
        }

        @Override
        public int getDefenseForType(ArmorItem.Type type) {
            // Matches the original 1.21.1 defense map: boots 3, leggings 6, chestplate 8, helmet 3.
            return switch (type) {
                case BOOTS -> 3;
                case LEGGINGS -> 6;
                case CHESTPLATE -> 8;
                case HELMET -> 3;
            };
        }

        @Override
        public int getEnchantmentValue() {
            return 18;
        }

        @Override
        public SoundEvent getEquipSound() {
            return SoundEvents.ARMOR_EQUIP_NETHERITE;
        }

        @Override
        public Ingredient getRepairIngredient() {
            return Ingredient.of(Items.NETHERITE_INGOT);
        }

        @Override
        public String getName() {
            // Unused for rendering because ArisArmorItem#getArmorTexture returns explicit aris_gear paths.
            return "aris_empty";
        }

        @Override
        public float getToughness() {
            return 3.0F;
        }

        @Override
        public float getKnockbackResistance() {
            return 0.1F;
        }
    }
}
