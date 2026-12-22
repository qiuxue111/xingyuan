package com.cyrenebow;

import com.cyrenebow.core.CyreneCombatEngine;
import com.cyrenebow.core.CyrenePowerScanner;
import com.cyrenebow.network.ModNetworking;
import com.cyrenebow.registry.ModEntities;
import com.cyrenebow.registry.ModItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(CyreneBowMod.MOD_ID)
public class CyreneBowMod {
    public static final String MOD_ID = "cyrene_bow";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    // Forge 47.4.0 instantiates @Mod classes through their no-arg constructor, so the
    // mod event bus is obtained from FMLJavaModLoadingContext instead of constructor injection.
    public CyreneBowMod() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModItems.ITEMS.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);

        modEventBus.addListener(this::addCreativeTabItems);
        modEventBus.addListener(this::onLoadComplete);
        ModNetworking.register();

        MinecraftForge.EVENT_BUS.register(CyrenePowerScanner.class);
        MinecraftForge.EVENT_BUS.register(CyreneCombatEngine.class);

        LOGGER.info("Initialized Cyrene's Bow - Oath of Infinity (昔涟之弓 · 『∞』的誓约) Forge 1.20.1 port");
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
        return new ResourceLocation(MOD_ID, path);
    }
}
