package com.arisgear;

import com.arisgear.flight.ArisFlightController;
import com.arisgear.network.ArisNetworking;
import com.arisgear.registry.ModArmorMaterials;
import com.arisgear.registry.ModCreativeTabs;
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
        ModCreativeTabs.CREATIVE_TABS.register(modEventBus);

        modEventBus.addListener(this::addToVanillaTabs);
        modEventBus.addListener(ArisNetworking::onRegisterPayloads);

        NeoForge.EVENT_BUS.register(ArisFlightController.class);

        LOGGER.info("Initialized Aris Armed Gear v1.0.0 (MC 1.21.1 NeoForge | 4-Slot Floating/Fitted OBJ + Chibi Aris Avatar + 5/10/30/60s Flight & Blue-White Thruster Plumes)");
    }

    private void addToVanillaTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(ModItems.ARIS_HELMET);
            event.accept(ModItems.ARIS_CHESTPLATE);
            event.accept(ModItems.ARIS_LEGGINGS);
            event.accept(ModItems.ARIS_BOOTS);
            event.accept(ModItems.ARIS_RAILGUN);
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
