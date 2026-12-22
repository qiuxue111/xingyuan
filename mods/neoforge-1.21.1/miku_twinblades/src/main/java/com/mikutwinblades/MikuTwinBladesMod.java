package com.mikutwinblades;

import com.mikutwinblades.accessory.MikuAccessorySyncHandler;
import com.mikutwinblades.core.MikuTwinCombatEngine;
import com.mikutwinblades.network.ModNetworking;
import com.mikutwinblades.registry.ModAttachments;
import com.mikutwinblades.registry.ModCreativeTabs;
import com.mikutwinblades.registry.ModDataComponents;
import com.mikutwinblades.registry.ModEntities;
import com.mikutwinblades.registry.ModItems;
import com.mikutwinblades.registry.ModMenus;
import com.mikutwinblades.registry.ModParticles;
import com.mikutwinblades.registry.ModSounds;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(MikuTwinBladesMod.MOD_ID)
public class MikuTwinBladesMod {
    public static final String MOD_ID = "miku_twinblades";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public MikuTwinBladesMod(IEventBus modEventBus) {
        ModDataComponents.DATA_COMPONENTS.register(modEventBus);
        ModAttachments.ATTACHMENT_TYPES.register(modEventBus);
        ModMenus.MENUS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);
        ModParticles.PARTICLES.register(modEventBus);
        ModSounds.SOUNDS.register(modEventBus);
        // When bundled inside Star Rail / Thousand Blades Arsenal (modao_qianren), items live in the unified Arsenal tab!
        if (!ModList.get().isLoaded("modao_qianren")) {
            ModCreativeTabs.CREATIVE_TABS.register(modEventBus);
        }

        modEventBus.addListener(this::addCreativeTabItems);
        modEventBus.addListener(ModNetworking::onRegisterPayloads);

        NeoForge.EVENT_BUS.register(MikuTwinCombatEngine.class);
        NeoForge.EVENT_BUS.register(MikuAccessorySyncHandler.class);
        LOGGER.info("Initialized Miku Twin Tang-Dao · 01 (初音未来·苍律短唐刀双刃) v1.0.0 for MC 1.21.1 NeoForge");
    }

    private void addCreativeTabItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(ModItems.MIKU_TWIN_TANGDAO);
            event.accept(ModItems.MIKU_TWIN_TANGDAO_STAGE2);
            event.accept(ModItems.MIKU_TWIN_TANGDAO_STAGE3);
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
