package com.modaoqianren.registry;

import com.modaoqianren.ModaoQianrenMod;
import com.modaoqianren.item.ModaoQianrenItem;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.SimpleTier;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ModaoQianrenMod.MOD_ID);

    public static final Tier MODAO_TIER_1 = new SimpleTier(
            BlockTags.INCORRECT_FOR_NETHERITE_TOOL, 3000, 10.0F, 9.0F, 22, () -> Ingredient.of(Items.AMETHYST_SHARD)
    );
    public static final Tier MODAO_TIER_2 = new SimpleTier(
            BlockTags.INCORRECT_FOR_NETHERITE_TOOL, 5000, 12.0F, 15.0F, 26, () -> Ingredient.of(Items.AMETHYST_BLOCK)
    );
    public static final Tier MODAO_TIER_3 = new SimpleTier(
            BlockTags.INCORRECT_FOR_NETHERITE_TOOL, 9999, 14.0F, 23.0F, 30, () -> Ingredient.of(Items.NETHER_STAR)
    );

    public static final DeferredItem<ModaoQianrenItem> MODAO_QIANREN_TIER1 = ITEMS.register(
            "modao_qianren_tier1",
            () -> new ModaoQianrenItem(1, MODAO_TIER_1, new Item.Properties()
                    .stacksTo(1)
                    .fireResistant()
                    .rarity(Rarity.RARE)
                    .component(DataComponents.UNBREAKABLE, new Unbreakable(true))
                    .attributes(SwordItem.createAttributes(MODAO_TIER_1, 4, -2.2F)))
    );

    public static final DeferredItem<ModaoQianrenItem> MODAO_QIANREN_TIER2 = ITEMS.register(
            "modao_qianren_tier2",
            () -> new ModaoQianrenItem(2, MODAO_TIER_2, new Item.Properties()
                    .stacksTo(1)
                    .fireResistant()
                    .rarity(Rarity.EPIC)
                    .component(DataComponents.UNBREAKABLE, new Unbreakable(true))
                    .attributes(SwordItem.createAttributes(MODAO_TIER_2, 4, -2.1F)))
    );

    public static final DeferredItem<ModaoQianrenItem> MODAO_QIANREN_TIER3 = ITEMS.register(
            "modao_qianren_tier3",
            () -> new ModaoQianrenItem(3, MODAO_TIER_3, new Item.Properties()
                    .stacksTo(1)
                    .fireResistant()
                    .rarity(Rarity.EPIC)
                    .component(DataComponents.UNBREAKABLE, new Unbreakable(true))
                    .attributes(SwordItem.createAttributes(MODAO_TIER_3, 4, -2.0F)))
    );

    private ModItems() {
    }
}
