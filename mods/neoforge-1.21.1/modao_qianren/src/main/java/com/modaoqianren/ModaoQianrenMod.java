package com.modaoqianren;

import com.modaoqianren.core.ModaoCombatEngine;
import com.modaoqianren.network.ModNetworking;
import com.modaoqianren.registry.ModCreativeTabs;
import com.modaoqianren.registry.ModEntities;
import com.modaoqianren.registry.ModItems;
import com.modaoqianren.registry.ModParticles;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(ModaoQianrenMod.MOD_ID)
public class ModaoQianrenMod {
    public static final String MOD_ID = "modao_qianren";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public ModaoQianrenMod(IEventBus modEventBus) {
        ModItems.ITEMS.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);
        ModParticles.PARTICLES.register(modEventBus);
        ModCreativeTabs.CREATIVE_TABS.register(modEventBus);

        modEventBus.addListener(this::addCreativeTabItems);
        modEventBus.addListener(ModNetworking::onRegisterPayloads);

        NeoForge.EVENT_BUS.register(ModaoCombatEngine.class);
        LOGGER.info("Initialized Thousand Demon Daggers (魔刀千刃) v1.4.22 All-in-One Arsenal for MC 1.21.1 NeoForge");
    }

    private void addCreativeTabItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(ModItems.MODAO_QIANREN_TIER1);
            event.accept(ModItems.MODAO_QIANREN_TIER2);
            event.accept(ModItems.MODAO_QIANREN_TIER3);
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
