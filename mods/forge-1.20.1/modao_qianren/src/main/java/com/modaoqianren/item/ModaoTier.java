package com.modaoqianren.item;

import net.minecraft.world.item.Tier;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.function.Supplier;

/**
 * Forge 1.20.1 replacement for NeoForge 1.21's {@code SimpleTier} (which does not exist in Forge 1.20.1).
 * Keeps the exact original tier values for all three Modao Qianren tiers:
 * uses / mining speed / attack damage bonus / enchantment value / repair ingredient.
 * <p>
 * 1.20.1 tiers have no "incorrect blocks for drops" tag (that was added in 1.21); the original
 * {@code BlockTags.INCORRECT_FOR_NETHERITE_TOOL} argument is therefore dropped. A sword never calls
 * {@code isCorrectToolForDrops}, so this has no gameplay effect for these weapons.
 */
public final class ModaoTier implements Tier {
    private final int uses;
    private final float speed;
    private final float attackDamageBonus;
    private final int level;
    private final int enchantmentValue;
    private final Supplier<Ingredient> repairIngredient;

    public ModaoTier(int uses, float speed, float attackDamageBonus, int level, int enchantmentValue,
                     Supplier<Ingredient> repairIngredient) {
        this.uses = uses;
        this.speed = speed;
        this.attackDamageBonus = attackDamageBonus;
        this.level = level;
        this.enchantmentValue = enchantmentValue;
        this.repairIngredient = repairIngredient;
    }

    @Override
    public int getUses() {
        return this.uses;
    }

    @Override
    public float getSpeed() {
        return this.speed;
    }

    @Override
    public float getAttackDamageBonus() {
        return this.attackDamageBonus;
    }

    @Override
    public int getLevel() {
        return this.level;
    }

    @Override
    public int getEnchantmentValue() {
        return this.enchantmentValue;
    }

    @Override
    public Ingredient getRepairIngredient() {
        return this.repairIngredient.get();
    }
}
