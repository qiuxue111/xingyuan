package com.fireflysword;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.SwingAnimation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class FireflySwordMod implements ModInitializer {
	public static final String MOD_ID = "firefly_sword";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	// Weighty anime-sword cadence: 11-tick combo swing & 13-tick right-click skill cross-slash
	public static final SwingAnimation ATTACK_SWING = new SwingAnimation(SwingAnimationType.WHACK, 11);
	public static final SwingAnimation SKILL_SWING = new SwingAnimation(SwingAnimationType.WHACK, 13);

	public static final ParticleType<FireflySlashParticleOptions> FIREFLY_SLASH_PARTICLE = Registry.register(
			BuiltInRegistries.PARTICLE_TYPE,
			id("firefly_slash"),
			FabricParticleTypes.complex(true, FireflySlashParticleOptions.CODEC, FireflySlashParticleOptions.STREAM_CODEC)
	);

	public static final ResourceKey<Item> FIREFLY_SWORD_KEY =
			ResourceKey.create(Registries.ITEM, id("firefly_sword"));

	public static final Item FIREFLY_SWORD = Registry.register(
			BuiltInRegistries.ITEM,
			FIREFLY_SWORD_KEY,
			new FireflySwordItem(new Item.Properties()
					.setId(FIREFLY_SWORD_KEY)
					.sword(ToolMaterial.NETHERITE, 4.0F, -2.2F)
					.component(DataComponents.ATTACK_ANIMATION, ATTACK_SWING)
					.component(DataComponents.INTERACT_ANIMATION, SKILL_SWING)
					.rarity(Rarity.EPIC)
					.fireResistant())
	);

	@Override
	public void onInitialize() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT)
				.register(output -> output.insertAfter(Items.NETHERITE_SWORD, FIREFLY_SWORD));
		LOGGER.info("Registered Firefly Sword v1.6.0 (2-handed IK sword grip + expressive head whip & full-body)");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
