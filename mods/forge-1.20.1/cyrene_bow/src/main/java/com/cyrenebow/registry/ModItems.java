package com.cyrenebow.registry;

import com.cyrenebow.CyreneBowMod;
import com.cyrenebow.item.CyreneBowElysiumItem;
import com.cyrenebow.item.CyreneBowInfinityItem;
import com.cyrenebow.item.CyreneBowOriginItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, CyreneBowMod.MOD_ID);

    public static final RegistryObject<CyreneBowOriginItem> CYRENE_BOW_ORIGIN = ITEMS.register(
            "cyrene_bow_origin",
            () -> new CyreneBowOriginItem(new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.RARE))
    );

    public static final RegistryObject<CyreneBowElysiumItem> CYRENE_BOW_ELYSIUM = ITEMS.register(
            "cyrene_bow_elysium",
            () -> new CyreneBowElysiumItem(new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC))
    );

    public static final RegistryObject<CyreneBowInfinityItem> CYRENE_BOW_INFINITY = ITEMS.register(
            "cyrene_bow_infinity",
            () -> new CyreneBowInfinityItem(new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC))
    );

    private ModItems() {
    }
}
