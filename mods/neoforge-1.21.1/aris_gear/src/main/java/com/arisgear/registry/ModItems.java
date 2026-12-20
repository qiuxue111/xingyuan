package com.arisgear.registry;

import com.arisgear.ArisGearMod;
import com.arisgear.item.ArisArmorItem;
import com.arisgear.item.ArisRailgunItem;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ArisGearMod.MOD_ID);

    public static final DeferredItem<ArisArmorItem> ARIS_HELMET = ITEMS.register(
            "aris_helmet",
            () -> new ArisArmorItem(
                    ModArmorMaterials.ARIS_ALLOY,
                    ArmorItem.Type.HELMET,
                    new Item.Properties().durability(ArmorItem.Type.HELMET.getDurability(42)).rarity(Rarity.EPIC).fireResistant(),
                    0
            )
    );

    public static final DeferredItem<ArisArmorItem> ARIS_CHESTPLATE = ITEMS.register(
            "aris_chestplate",
            () -> new ArisArmorItem(
                    ModArmorMaterials.ARIS_ALLOY,
                    ArmorItem.Type.CHESTPLATE,
                    new Item.Properties().durability(ArmorItem.Type.CHESTPLATE.getDurability(42)).rarity(Rarity.EPIC).fireResistant(),
                    30
            )
    );

    public static final DeferredItem<ArisArmorItem> ARIS_LEGGINGS = ITEMS.register(
            "aris_leggings",
            () -> new ArisArmorItem(
                    ModArmorMaterials.ARIS_ALLOY,
                    ArmorItem.Type.LEGGINGS,
                    new Item.Properties().durability(ArmorItem.Type.LEGGINGS.getDurability(42)).rarity(Rarity.EPIC).fireResistant(),
                    10
            )
    );

    public static final DeferredItem<ArisArmorItem> ARIS_BOOTS = ITEMS.register(
            "aris_boots",
            () -> new ArisArmorItem(
                    ModArmorMaterials.ARIS_ALLOY,
                    ArmorItem.Type.BOOTS,
                    new Item.Properties().durability(ArmorItem.Type.BOOTS.getDurability(42)).rarity(Rarity.EPIC).fireResistant(),
                    5
            )
    );

    public static final DeferredItem<ArisRailgunItem> ARIS_RAILGUN = ITEMS.register(
            "aris_railgun",
            () -> new ArisRailgunItem(
                    new Item.Properties().stacksTo(1).durability(2400).rarity(Rarity.EPIC).fireResistant()
            )
    );

    private ModItems() {
    }
}
