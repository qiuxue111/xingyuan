package com.castoricescythe;

import com.castoricescythe.core.CastoriceCombatEngine;
import com.castoricescythe.core.CastoricePowerScanner;
import com.castoricescythe.network.ModNetworking;
import com.castoricescythe.registry.ModEntities;
import com.castoricescythe.registry.ModItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(CastoriceScytheMod.MOD_ID)
public class CastoriceScytheMod {
    public static final String MOD_ID = "castorice_scythe";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public CastoriceScytheMod(IEventBus modEventBus) {
        ModItems.ITEMS.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);

        modEventBus.addListener(this::addCreativeTabItems);
        modEventBus.addListener(this::onLoadComplete);
        modEventBus.addListener(ModNetworking::onRegisterPayloads);

        NeoForge.EVENT_BUS.register(CastoricePowerScanner.class);
        NeoForge.EVENT_BUS.register(CastoriceCombatEngine.class);

        LOGGER.info("Initialized Castorice's Scythe v2.11.0 (MC 1.21.1 NeoForge | Emissive 3D Scythe + 3-Tier GUI Icons & Live Slot VFX + 165-Bone LBS Pollux Dragon)");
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
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
