package com.modaoqianren;

import com.modaoqianren.core.ModaoCombatEngine;
import com.modaoqianren.network.ModNetworking;
import com.modaoqianren.registry.ModCreativeTabs;
import com.modaoqianren.registry.ModEntities;
import com.modaoqianren.registry.ModItems;
import com.modaoqianren.registry.ModParticles;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(ModaoQianrenMod.MOD_ID)
public class ModaoQianrenMod {
    public static final String MOD_ID = "modao_qianren";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    /**
     * Forge 47.4.0 instantiates the @Mod class through its no-arg constructor (NeoForge 1.21's
     * IEventBus constructor injection is NOT supported), so fetch the mod event bus explicitly.
     */
    public ModaoQianrenMod() {
        IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();

        ModItems.ITEMS.register(modEventBus);
        ModEntities.ENTITIES.register(modEventBus);
        ModParticles.PARTICLES.register(modEventBus);
        ModCreativeTabs.CREATIVE_TABS.register(modEventBus);

        modEventBus.addListener(this::addCreativeTabItems);

        // Forge 1.20.1 networking: register SimpleChannel messages during mod loading.
        ModNetworking.register();

        MinecraftForge.EVENT_BUS.register(ModaoCombatEngine.class);
        LOGGER.info("Initialized Xingyuan / Thousand Demon Daggers (星愿·魔刀千刃) v1.5.0 Forge port (MC 1.20.1 Forge 47.x; upstream NeoForge v1.4.67)");
    }

    private void addCreativeTabItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.COMBAT) {
            event.accept(ModItems.MODAO_QIANREN_TIER1);
            event.accept(ModItems.MODAO_QIANREN_TIER2);
            event.accept(ModItems.MODAO_QIANREN_TIER3);
        }
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MOD_ID, path);
    }
}
