package com.castoricescythe.registry;

import com.castoricescythe.CastoriceScytheMod;
import com.castoricescythe.item.CastoricePolluxScytheItem;
import com.castoricescythe.item.CastoriceScytheItem;
import com.castoricescythe.item.CastoriceThanatosScytheItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.Tiers;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;

/**
 * Three-tier progression for Castorice's Scythe (遐蝶镰刀):
 * - Tier 1 (castorice_scythe):          基础阶 · 哀悼之镰       (max(10,  10% of strongest external weapon))
 * - Tier 2 (castorice_scythe_pollux):   进阶阶 · 死龙·玻吕刻斯  (max(50,  50% of strongest external weapon))
 * - Tier 3 (castorice_scythe_thanatos): 终焉阶 · 遗世冥域       (max(100, 100% of strongest external weapon) + annihilation)
 *
 * Forge 1.20.1 has no Item.Properties#attributes(...); the base SwordItem values below only exist so the
 * items have a sane fallback. The real per-tier attack damage (dynamic cross-mod scan) and attack speed
 * (-2.4 / -2.2 / -2.0) are applied by CastoricePowerScanner's ItemAttributeModifierEvent handler.
 */
public final class ModItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, CastoriceScytheMod.MOD_ID);

    public static final RegistryObject<CastoriceScytheItem> CASTORICE_SCYTHE = ITEMS.register(
            "castorice_scythe",
            () -> new CastoriceScytheItem(
                    Tiers.NETHERITE,
                    new Item.Properties()
                            .rarity(Rarity.EPIC)
                            .fireResistant()
            )
    );

    public static final RegistryObject<CastoricePolluxScytheItem> CASTORICE_SCYTHE_POLLUX = ITEMS.register(
            "castorice_scythe_pollux",
            () -> new CastoricePolluxScytheItem(
                    Tiers.NETHERITE,
                    new Item.Properties()
                            .durability(3200)
                            .rarity(Rarity.EPIC)
                            .fireResistant()
            )
    );

    public static final RegistryObject<CastoriceThanatosScytheItem> CASTORICE_SCYTHE_THANATOS = ITEMS.register(
            "castorice_scythe_thanatos",
            () -> new CastoriceThanatosScytheItem(
                    Tiers.NETHERITE,
                    new Item.Properties()
                            .durability(9999)
                            .rarity(Rarity.EPIC)
                            .fireResistant()
            )
    );

    private ModItems() {
    }
}
