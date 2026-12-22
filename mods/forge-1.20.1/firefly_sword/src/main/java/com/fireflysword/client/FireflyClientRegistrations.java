package com.fireflysword.client;

import com.fireflysword.FireflySwordMod;
import com.fireflysword.client.renderer.FireflyCataclysmRenderer;
import com.fireflysword.client.renderer.FireflyDriveRenderer;
import com.fireflysword.client.renderer.FireflyItemDecorator;
import com.fireflysword.client.renderer.FireflyNovaRenderer;
import com.fireflysword.client.renderer.FireflyPhantomSwordRenderer;
import com.fireflysword.client.renderer.FireflyRenderTypes;
import com.fireflysword.registry.ModEntities;
import com.fireflysword.registry.ModItems;
import com.fireflysword.registry.ModParticles;
import net.minecraft.client.renderer.RenderType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterItemDecorationsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterNamedRenderTypesEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Forge 1.20.1 requires mod-bus registration events to live on a MOD-bus subscriber,
 * separate from the FORGE-bus gameplay/render subscriber in {@link FireflySwordClient}.
 */
@Mod.EventBusSubscriber(modid = FireflySwordMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class FireflyClientRegistrations {
	private FireflyClientRegistrations() {
	}

	@SubscribeEvent
	public static void onRegisterParticleProviders(RegisterParticleProvidersEvent event) {
		event.registerSpriteSet(ModParticles.FIREFLY_SLASH.get(), FireflySlashParticle.Provider::new);
	}

	@SubscribeEvent
	public static void onRegisterEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
		event.registerEntityRenderer(ModEntities.FIREFLY_DRIVE.get(), FireflyDriveRenderer::new);
		event.registerEntityRenderer(ModEntities.FIREFLY_PHANTOM_SWORD.get(), FireflyPhantomSwordRenderer::new);
		event.registerEntityRenderer(ModEntities.FIREFLY_NOVA.get(), FireflyNovaRenderer::new);
		event.registerEntityRenderer(ModEntities.FIREFLY_CATACLYSM.get(), FireflyCataclysmRenderer::new);
	}

	@SubscribeEvent
	public static void onRegisterNamedRenderTypes(RegisterNamedRenderTypesEvent event) {
		// Forge 1.20.1 namespaces the name with the active mod id automatically.
		event.register("item_emissive_hilt", RenderType.cutout(), FireflyRenderTypes.ITEM_EMISSIVE_HILT);
		event.register("item_emissive_blade", RenderType.translucent(), FireflyRenderTypes.ITEM_EMISSIVE_BLADE);
	}

	@SubscribeEvent
	public static void onRegisterItemDecorations(RegisterItemDecorationsEvent event) {
		event.register(ModItems.FIREFLY_SWORD.get(), FireflyItemDecorator.INSTANCE);
		event.register(ModItems.FIREFLY_SWORD_RESONANT.get(), FireflyItemDecorator.INSTANCE);
		event.register(ModItems.FIREFLY_SWORD_ULTIMATE.get(), FireflyItemDecorator.INSTANCE);
	}

	@SubscribeEvent
	public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
		event.register(FireflyClientControls.KEY_SAM_DODGE);
		event.register(FireflyClientControls.KEY_ULTIMATE);
	}
}
