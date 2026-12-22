package com.arisgear.client;

import com.arisgear.ArisGearMod;
import com.arisgear.client.renderer.ArisFloatingGearLayer;
import com.arisgear.client.renderer.ArisItemDecorator;
import com.arisgear.client.renderer.ArisLaserBeamRenderer;
import com.arisgear.client.renderer.ArisMeshLibrary;
import com.arisgear.client.renderer.ArisWorldContrastPostEffect;
import com.arisgear.registry.ModEntities;
import com.arisgear.registry.ModItems;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterItemDecorationsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Forge 1.20.1 MOD-bus client registration events.
 *
 * In Forge 1.20.1 all of these events implement IModBusEvent and are fired on the mod event bus only;
 * keeping them in a dedicated MOD-bus subscriber (separate from the FORGE-bus gameplay subscriber in
 * {@link ArisGearClient}) is required for them to run at runtime. NeoForge 1.21.1 had registered the
 * same handlers from the single client subscriber class.
 */
@Mod.EventBusSubscriber(modid = ArisGearMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ArisClientRegistrations {
    private ArisClientRegistrations() {
    }

    @SubscribeEvent
    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(ArisMeshLibrary.INSTANCE);
    }

    @SubscribeEvent
    public static void onRegisterShaders(RegisterShadersEvent event) {
        ArisWorldContrastPostEffect.onRegisterShaders(event);
    }

    @SubscribeEvent
    public static void onRegisterEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.ARIS_LASER_BEAM.get(), ArisLaserBeamRenderer::new);
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(ArisGearClient.KEY_TOGGLE_YSM_MORPH);
        event.register(ArisGearClient.KEY_TOGGLE_STEVE_BOOTS);
        event.register(ArisGearClient.KEY_SUPERNOVA_ULTIMATE);
        event.register(ArisGearClient.KEY_TOGGLE_ULT_CINEMATIC);
    }

    @SubscribeEvent
    public static void onRegisterItemDecorations(RegisterItemDecorationsEvent event) {
        event.register(ModItems.ARIS_HELMET.get(), ArisItemDecorator.INSTANCE);
        event.register(ModItems.ARIS_CHESTPLATE.get(), ArisItemDecorator.INSTANCE);
        event.register(ModItems.ARIS_LEGGINGS.get(), ArisItemDecorator.INSTANCE);
        event.register(ModItems.ARIS_BOOTS.get(), ArisItemDecorator.INSTANCE);
        event.register(ModItems.ARIS_RAILGUN.get(), ArisItemDecorator.INSTANCE);
        event.register(ModItems.ARIS_SUPERNOVA_RAILGUN.get(), ArisItemDecorator.INSTANCE);
        event.register(ModItems.ARIS_SUPERNOVA_RAILGUN_T2.get(), ArisItemDecorator.INSTANCE);
        event.register(ModItems.ARIS_SUPERNOVA_RAILGUN_T3.get(), ArisItemDecorator.INSTANCE);
    }

    @SubscribeEvent
    public static void onAddPlayerLayers(EntityRenderersEvent.AddLayers event) {
        // Forge 1.20.1 exposes skin model names ("default"/"slim") as Strings instead of PlayerSkin.Model.
        for (String skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
                renderer.addLayer(new ArisFloatingGearLayer(renderer));
            }
        }
    }
}
