package com.fireflysword;

import com.fireflysword.compat.CompatManager;
import com.fireflysword.compat.slashblade.FireflySlashBladeCompat;
import com.fireflysword.core.FireflyResonantCombat;
import com.fireflysword.core.FireflyWeaponPowerScanner;
import com.fireflysword.network.ModNetworking;
import com.fireflysword.registry.ModEntities;
import com.fireflysword.registry.ModItems;
import com.fireflysword.registry.ModParticles;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(FireflySwordMod.MOD_ID)
public class FireflySwordMod {
	public static final String MOD_ID = "firefly_sword";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public FireflySwordMod(IEventBus modEventBus) {
		ModItems.ITEMS.register(modEventBus);
		ModEntities.ENTITIES.register(modEventBus);
		ModParticles.PARTICLES.register(modEventBus);
		modEventBus.addListener(this::addCreativeTabItems);
		modEventBus.addListener(this::onLoadComplete);
		modEventBus.addListener(ModNetworking::onRegisterPayloads);
		NeoForge.EVENT_BUS.register(FireflyResonantCombat.class);
		NeoForge.EVENT_BUS.register(FireflyWeaponPowerScanner.class);

		if (CompatManager.isSlashBladeLoaded()) {
			FireflySlashBladeCompat.init(modEventBus);
		}

		LOGGER.info("Initialized Firefly Sword v3.1.2 (MC 1.21.1 NeoForge, Cross-Mod Dynamic Power Scaling 10%/50%/100% with Min Floors 10/50/100) | SlashBlade compat: {} | YSM compat: {}",
				CompatManager.isSlashBladeLoaded(),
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
		} else if (event.getTabKey().location().equals(ResourceLocation.fromNamespaceAndPath("slashblade", "slashblade"))) {
			event.accept(ModItems.FIREFLY_SWORD_RESONANT);
			event.accept(ModItems.FIREFLY_SWORD_ULTIMATE);
		}
	}

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
	}
}
