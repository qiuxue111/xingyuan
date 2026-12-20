package com.castoricescythe.registry;

import com.castoricescythe.CastoriceScytheMod;
import com.castoricescythe.item.CastoricePolluxScytheItem;
import com.castoricescythe.item.CastoriceScytheItem;
import com.castoricescythe.item.CastoriceThanatosScytheItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Three-tier progression for Castorice's Scythe (遐蝶镰刀):
 * - Tier 1 (castorice_scythe):          基础阶 · 哀悼之镰       (max(10,  10% of strongest external weapon))
 * - Tier 2 (castorice_scythe_pollux):   进阶阶 · 死龙·玻吕刻斯  (max(50,  50% of strongest external weapon))
 * - Tier 3 (castorice_scythe_thanatos): 终焉阶 · 遗世冥域       (max(100, 100% of strongest external weapon) + annihilation)
 */
public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CastoriceScytheMod.MOD_ID);

    public static final DeferredItem<CastoriceScytheItem> CASTORICE_SCYTHE = ITEMS.register(
            "castorice_scythe",
            () -> new CastoriceScytheItem(
                    Tiers.NETHERITE,
                    new Item.Properties()
                            .attributes(SwordItem.createAttributes(Tiers.NETHERITE, 5, -2.4F))
                            .rarity(Rarity.EPIC)
                            .fireResistant()
            )
    );

    public static final DeferredItem<CastoricePolluxScytheItem> CASTORICE_SCYTHE_POLLUX = ITEMS.register(
            "castorice_scythe_pollux",
            () -> new CastoricePolluxScytheItem(
                    Tiers.NETHERITE,
                    new Item.Properties()
                            .durability(3200)
                            .attributes(SwordItem.createAttributes(Tiers.NETHERITE, 45, -2.2F))
                            .rarity(Rarity.EPIC)
                            .fireResistant()
            )
    );

    public static final DeferredItem<CastoriceThanatosScytheItem> CASTORICE_SCYTHE_THANATOS = ITEMS.register(
            "castorice_scythe_thanatos",
            () -> new CastoriceThanatosScytheItem(
                    Tiers.NETHERITE,
                    new Item.Properties()
                            .durability(9999)
                            .attributes(SwordItem.createAttributes(Tiers.NETHERITE, 95, -2.0F))
                            .rarity(Rarity.EPIC)
                            .fireResistant()
            )
    );

    private ModItems() {
    }
}
