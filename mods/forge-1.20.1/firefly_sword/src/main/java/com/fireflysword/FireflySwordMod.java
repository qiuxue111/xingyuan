package com.fireflysword;

import com.fireflysword.compat.CompatManager;
import com.fireflysword.core.FireflyResonantCombat;
import com.fireflysword.core.FireflyWeaponPowerScanner;
import com.fireflysword.network.ModNetworking;
import com.fireflysword.registry.ModEntities;
import com.fireflysword.registry.ModItems;
import com.fireflysword.registry.ModParticles;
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

@Mod(FireflySwordMod.MOD_ID)
public class FireflySwordMod {
	public static final String MOD_ID = "firefly_sword";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public FireflySwordMod() {
		// Forge 1.20.1 constructs @Mod classes through their no-arg constructor; it does not inject IEventBus.
		IEventBus modEventBus = FMLJavaModLoadingContext.get().getModEventBus();
		ModItems.ITEMS.register(modEventBus);
		ModEntities.ENTITIES.register(modEventBus);
		ModParticles.PARTICLES.register(modEventBus);
		modEventBus.addListener(this::addCreativeTabItems);
		modEventBus.addListener(this::onLoadComplete);
		ModNetworking.register();
		MinecraftForge.EVENT_BUS.register(FireflyResonantCombat.class);
		MinecraftForge.EVENT_BUS.register(FireflyWeaponPowerScanner.class);

		LOGGER.info("Initialized Firefly Sword v3.1.9 Forge port (MC 1.20.1 Forge, Cross-Mod Dynamic Power Scaling 10%/50%/100% with Min Floors 10/50/100) | SlashBlade compat: disabled in Forge port | YSM compat: {}",
				CompatManager.isYsmLoaded());
	}

	private void onLoadComplete(FMLLoadCompleteEvent event) {
		event.enqueueWork(FireflyWeaponPowerScanner::rescan);
	}

	private void addCreativeTabItems(BuildCreativeModeTabContentsEvent event) {
		if (event.getTabKey() == CreativeModeTabs.COMBAT) {
			event.accept(ModItems.FIREFLY_SWORD);
			event.accept(ModItems.FIREFLY_SWORD_RESONANT);
			event.accept(ModItems.FIREFLY_SWORD_ULTIMATE);
		} else if (event.getTabKey().location().equals(new ResourceLocation("slashblade", "slashblade"))) {
			event.accept(ModItems.FIREFLY_SWORD_RESONANT);
			event.accept(ModItems.FIREFLY_SWORD_ULTIMATE);
		}
	}

	public static ResourceLocation id(String path) {
		return new ResourceLocation(MOD_ID, path);
	}
}
