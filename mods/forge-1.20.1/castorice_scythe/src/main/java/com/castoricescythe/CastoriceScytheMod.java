package com.castoricescythe;

import com.castoricescythe.core.CastoriceCombatEngine;
import com.castoricescythe.core.CastoricePowerScanner;
import com.castoricescythe.network.ModNetworking;
import com.castoricescythe.registry.ModEntities;
import com.castoricescythe.registry.ModItems;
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

@Mod(CastoriceScytheMod.MOD_ID)
public class CastoriceScytheMod {
    public static final String MOD_ID = "castorice_scythe";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public CastoriceScytheMod() {
        // Forge 47.4.0 instantiates the @Mod class through its no-arg constructor
        // (constructor parameter injection is not supported).
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModItems.ITEMS.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);

        modEventBus.addListener(this::addCreativeTabItems);
        modEventBus.addListener(this::onLoadComplete);
        ModNetworking.register();

        MinecraftForge.EVENT_BUS.register(CastoricePowerScanner.class);
        MinecraftForge.EVENT_BUS.register(CastoriceCombatEngine.class);

        LOGGER.info("Initialized Castorice's Scythe v{} Forge 1.20.1 port (MC 1.20.1 Forge 47.4.0 | Emissive 3D Scythe + 3-Tier GUI Icons & Live Slot VFX + 165-Bone LBS Pollux Dragon)", "2.11.7");
    }

    private void onLoadComplete(FMLLoadCompleteEvent event) {
        event.enqueueWork(CastoricePowerScanner::rescan);
    }

    private void addCreativeTabItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(ModItems.CASTORICE_SCYTHE);
            event.accept(ModItems.CASTORICE_SCYTHE_POLLUX);
            event.accept(ModItems.CASTORICE_SCYTHE_THANATOS);
        }
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MOD_ID, path);
    }
}
