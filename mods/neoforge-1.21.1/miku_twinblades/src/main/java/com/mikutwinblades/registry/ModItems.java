package com.mikutwinblades.registry;

import com.mikutwinblades.MikuTwinBladesMod;
import com.mikutwinblades.item.MikuTwinBladesItem;
import com.mikutwinblades.item.MikuTwinBladesStage2Item;
import com.mikutwinblades.item.MikuTwinBladesStage3Item;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MikuTwinBladesMod.MOD_ID);

    public static final DeferredItem<MikuTwinBladesItem> MIKU_TWIN_TANGDAO = ITEMS.register(
            "miku_twin_tangdao",
            () -> new MikuTwinBladesItem(new Item.Properties()
                    .stacksTo(1)
                    .fireResistant()
                    .rarity(Rarity.RARE)
                    .attributes(MikuTwinBladesItem.createAttributes(1)))
    );

    public static final DeferredItem<MikuTwinBladesStage2Item> MIKU_TWIN_TANGDAO_STAGE2 = ITEMS.register(
            "miku_twin_tangdao_stage2",
            () -> new MikuTwinBladesStage2Item(new Item.Properties()
                    .stacksTo(1)
                    .fireResistant()
                    .rarity(Rarity.EPIC)
                    .attributes(MikuTwinBladesItem.createAttributes(2)))
    );

    public static final DeferredItem<MikuTwinBladesStage3Item> MIKU_TWIN_TANGDAO_STAGE3 = ITEMS.register(
            "miku_twin_tangdao_stage3",
            () -> new MikuTwinBladesStage3Item(new Item.Properties()
                    .stacksTo(1)
                    .fireResistant()
                    .rarity(Rarity.EPIC)
                    .attributes(MikuTwinBladesItem.createAttributes(3)))
    );

    private ModItems() {
    }
}
