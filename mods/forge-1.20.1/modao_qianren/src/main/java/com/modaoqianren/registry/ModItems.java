package com.modaoqianren.registry;

import com.modaoqianren.ModaoQianrenMod;
import com.modaoqianren.item.ModaoQianrenItem;
import com.modaoqianren.item.ModaoTier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;

/**
 * Forge 1.20.1 item registration.
 * <p>
 * Adaptations from the NeoForge 1.21.1 source:
 * <ul>
 *   <li>{@code SimpleTier} / {@code BlockTags.INCORRECT_FOR_NETHERITE_TOOL} do not exist in 1.20.1:
 *       replaced by {@link ModaoTier} with identical uses / speed / damage bonus / enchantment values.</li>
 *   <li>{@code DataComponents.UNBREAKABLE} / {@code Unbreakable} / {@code .component(...)} do not exist
 *       in 1.20.1: the items are made unbreakable by overriding {@code canBeDepleted()} in
 *       {@link ModaoQianrenItem} (equivalent to the 1.21 Unbreakable component for damage behaviour).</li>
 *   <li>{@code .attributes(SwordItem.createAttributes(...))} does not exist in 1.20.1: the same
 *       attack damage + tier bonus and per-tier attack speed are passed to the 1.20.1
 *       {@code SwordItem(Tier, int, float, Properties)} constructor instead.</li>
 * </ul>
 */
public final class ModItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(net.minecraft.core.registries.Registries.ITEM, ModaoQianrenMod.MOD_ID);

    /**
     * Original NeoForge SimpleTier values: (uses=3000/5000/9999, speed=10/12/14, attackDamageBonus=9/15/23,
     * enchantmentValue=22/26/30). The extra 1.20.1 "level" argument is set to 4 (netherite-equivalent mining
     * level) because 1.20.1 Tier requires getLevel(); swords never use it for harvesting.
     */
    public static final Tier MODAO_TIER_1 = new ModaoTier(
            3000, 10.0F, 9.0F, 4, 22, () -> Ingredient.of(Items.AMETHYST_SHARD)
    );
    public static final Tier MODAO_TIER_2 = new ModaoTier(
            5000, 12.0F, 15.0F, 4, 26, () -> Ingredient.of(Items.AMETHYST_BLOCK)
    );
    public static final Tier MODAO_TIER_3 = new ModaoTier(
            9999, 14.0F, 23.0F, 4, 30, () -> Ingredient.of(Items.NETHER_STAR)
    );

    public static final RegistryObject<ModaoQianrenItem> MODAO_QIANREN_TIER1 = ITEMS.register(
            "modao_qianren_tier1",
            () -> new ModaoQianrenItem(1, MODAO_TIER_1, -2.2F, new Item.Properties()
                    .stacksTo(1)
                    .fireResistant()
                    .rarity(Rarity.RARE))
    );

    public static final RegistryObject<ModaoQianrenItem> MODAO_QIANREN_TIER2 = ITEMS.register(
            "modao_qianren_tier2",
            () -> new ModaoQianrenItem(2, MODAO_TIER_2, -2.1F, new Item.Properties()
                    .stacksTo(1)
                    .fireResistant()
                    .rarity(Rarity.EPIC))
    );

    public static final RegistryObject<ModaoQianrenItem> MODAO_QIANREN_TIER3 = ITEMS.register(
            "modao_qianren_tier3",
            () -> new ModaoQianrenItem(3, MODAO_TIER_3, -2.0F, new Item.Properties()
                    .stacksTo(1)
                    .fireResistant()
                    .rarity(Rarity.EPIC))
    );

    private ModItems() {
    }
}
