package com.cyrenebow;

import com.cyrenebow.core.CyreneCombatEngine;
import com.cyrenebow.core.CyrenePowerScanner;
import com.cyrenebow.network.ModNetworking;
import com.cyrenebow.registry.ModEntities;
import com.cyrenebow.registry.ModItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(CyreneBowMod.MOD_ID)
public class CyreneBowMod {
    public static final String MOD_ID = "cyrene_bow";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public CyreneBowMod(IEventBus modEventBus) {
        ModItems.ITEMS.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);

        modEventBus.addListener(this::addCreativeTabItems);
        modEventBus.addListener(this::onLoadComplete);
        modEventBus.addListener(ModNetworking::onRegisterPayloads);

        NeoForge.EVENT_BUS.register(CyrenePowerScanner.class);
        NeoForge.EVENT_BUS.register(CyreneCombatEngine.class);

        LOGGER.info("Initialized Cyrene's Bow - Oath of Infinity (昔涟之弓 · 『∞』的誓约) v1.0.0 for MC 1.21.1 NeoForge");
    }

    private void onLoadComplete(FMLLoadCompleteEvent event) {
        event.enqueueWork(CyrenePowerScanner::rescan);
    }

    private void addCreativeTabItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(ModItems.CYRENE_BOW_ORIGIN);
            event.accept(ModItems.CYRENE_BOW_ELYSIUM);
            event.accept(ModItems.CYRENE_BOW_INFINITY);
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
