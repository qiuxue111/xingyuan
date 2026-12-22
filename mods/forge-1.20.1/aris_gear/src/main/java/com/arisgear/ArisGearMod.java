package com.arisgear;

import com.arisgear.combat.ArisSupernovaCombat;
import com.arisgear.compat.ArisYsmBridge;
import com.arisgear.compat.ArisYsmMorphController;
import com.arisgear.flight.ArisFlightController;
import com.arisgear.network.ArisNetworking;
import com.arisgear.registry.ModEntities;
import com.arisgear.registry.ModItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(ArisGearMod.MOD_ID)
public class ArisGearMod {
    public static final String MOD_ID = "aris_gear";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public ArisGearMod() {
        // Forge 47.4.0 instantiates @Mod classes through their no-arg constructor; fetch the mod bus explicitly.
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModItems.ITEMS.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);

        modEventBus.addListener(this::addToVanillaTabs);
        modEventBus.addListener(ArisYsmBridge::onCommonSetup);
        ArisNetworking.register();

        MinecraftForge.EVENT_BUS.register(ArisFlightController.class);
        MinecraftForge.EVENT_BUS.register(ArisYsmMorphController.class);
        MinecraftForge.EVENT_BUS.register(ArisSupernovaCombat.class);
        MinecraftForge.EVENT_BUS.register(com.arisgear.combat.ArisUltimateBeamManager.class);

        LOGGER.info("Initialized Aris Armed Gear Forge port (MC 1.20.1 / Forge 47.4.0 | 1000m Refracting Sword of Light Ultimate + 60s Blue Flowing Ground + Invincible Blue Barrier | YSM bridge: {})",
                ArisYsmBridge.isYsmInstalled() ? "YSM installed but runtime morph bridge disabled on Forge 1.20.1" : "standalone Steve mode");
    }

    private void addToVanillaTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(ModItems.ARIS_HELMET);
            event.accept(ModItems.ARIS_CHESTPLATE);
            event.accept(ModItems.ARIS_LEGGINGS);
            event.accept(ModItems.ARIS_BOOTS);
            event.accept(ModItems.ARIS_RAILGUN);
            event.accept(ModItems.ARIS_SUPERNOVA_RAILGUN);
            event.accept(ModItems.ARIS_SUPERNOVA_RAILGUN_T2);
            event.accept(ModItems.ARIS_SUPERNOVA_RAILGUN_T3);
        }
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MOD_ID, path);
    }
}
