package com.arisgear;

import com.arisgear.combat.ArisSupernovaCombat;
import com.arisgear.compat.ArisYsmBridge;
import com.arisgear.compat.ArisYsmMorphController;
import com.arisgear.flight.ArisFlightController;
import com.arisgear.network.ArisNetworking;
import com.arisgear.registry.ModArmorMaterials;
import com.arisgear.registry.ModEntities;
import com.arisgear.registry.ModItems;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(ArisGearMod.MOD_ID)
public class ArisGearMod {
    public static final String MOD_ID = "aris_gear";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public ArisGearMod(IEventBus modEventBus) {
        ModArmorMaterials.ARMOR_MATERIALS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);

        modEventBus.addListener(this::addToVanillaTabs);
        modEventBus.addListener(ArisNetworking::onRegisterPayloads);
        modEventBus.addListener(ArisYsmBridge::onCommonSetup);

        NeoForge.EVENT_BUS.register(ArisFlightController.class);
        NeoForge.EVENT_BUS.register(ArisYsmMorphController.class);
        NeoForge.EVENT_BUS.register(ArisSupernovaCombat.class);
        NeoForge.EVENT_BUS.register(com.arisgear.combat.ArisUltimateBeamManager.class);

        LOGGER.info("Initialized Aris Armed Gear v1.5.0 (MC 1.21.1 NeoForge | 1000m Refracting Sword of Light Ultimate + Lazy Proximity Continuation + 60s Blue Flowing Ground + Invincible Blue Barrier + YSM: {})",
                ArisYsmBridge.isYsmLoaded() ? "YSM DETECTED" : "standalone Steve mode");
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
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
