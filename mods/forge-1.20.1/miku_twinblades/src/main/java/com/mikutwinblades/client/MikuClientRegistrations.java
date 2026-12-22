package com.mikutwinblades.client;

import com.mikutwinblades.MikuTwinBladesMod;
import com.mikutwinblades.client.music.MikuKeyMappings;
import com.mikutwinblades.client.music.MikuMusicHudOverlay;
import com.mikutwinblades.client.renderer.MikuBoomerangRenderer;
import com.mikutwinblades.client.renderer.MikuItemDecorator;
import com.mikutwinblades.client.renderer.MikuLyricMeteorRenderer;
import com.mikutwinblades.client.renderer.MikuSonicRippleRenderer;
import com.mikutwinblades.client.renderer.MikuSoundDomainRenderer;
import com.mikutwinblades.client.renderer.MikuTwinTailsLayer;
import com.mikutwinblades.client.renderer.MikuWaveBeamRenderer;
import com.mikutwinblades.registry.ModEntities;
import com.mikutwinblades.registry.ModItems;
import com.mikutwinblades.registry.ModParticles;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterItemDecorationsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterParticleProvidersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Forge 1.20.1 requires mod-bus registration events to live on a MOD-bus subscriber,
 * separate from the FORGE-bus gameplay/render subscriber in {@link MikuTwinBladesClient}.
 */
@Mod.EventBusSubscriber(modid = MikuTwinBladesMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MikuClientRegistrations {
    private MikuClientRegistrations() {
    }

    @SubscribeEvent
    public static void onRegisterEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.BOOMERANG_BLADE.get(), MikuBoomerangRenderer::new);
        event.registerEntityRenderer(ModEntities.MIKU_WAVE_BEAM.get(), MikuWaveBeamRenderer::new);
        event.registerEntityRenderer(ModEntities.SOUND_DOMAIN.get(), MikuSoundDomainRenderer::new);
        event.registerEntityRenderer(ModEntities.LYRIC_METEOR.get(), MikuLyricMeteorRenderer::new);
        event.registerEntityRenderer(ModEntities.SONIC_RIPPLE.get(), MikuSonicRippleRenderer::new);
    }

    @SubscribeEvent
    public static void onAddPlayerLayers(EntityRenderersEvent.AddLayers event) {
        // Forge 1.20.1: getSkins() is a Set<String> ("default", "slim"); getSkin(String) returns the renderer.
        for (String skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer playerRenderer) {
                playerRenderer.addLayer(new MikuTwinTailsLayer(playerRenderer));
            }
        }
    }

    @SubscribeEvent
    public static void onRegisterParticleProviders(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.MIKU_NOTE.get(), MikuNoteParticle.Provider::new);
    }

    @SubscribeEvent
    public static void onRegisterAdditionalModels(ModelEvent.RegisterAdditional event) {
        event.register(MikuTwinBladesClient.TANGDAO_3D_MODEL);
        event.register(MikuTwinBladesClient.BLADE_ONLY_MODEL);
        event.register(MikuTwinBladesClient.LEEK_3D_MODEL);
        event.register(MikuTwinBladesClient.LEEK_ITEM_MODEL);
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        MikuKeyMappings.onRegisterKeyMappings(event);
    }

    @SubscribeEvent
    public static void onRegisterGuiOverlays(RegisterGuiOverlaysEvent event) {
        MikuMusicHudOverlay.onRegisterGuiOverlays(event);
    }

    @SubscribeEvent
    public static void onRegisterItemDecorations(RegisterItemDecorationsEvent event) {
        event.register(ModItems.MIKU_TWIN_TANGDAO.get(), MikuItemDecorator.INSTANCE);
        event.register(ModItems.MIKU_TWIN_TANGDAO_STAGE2.get(), MikuItemDecorator.INSTANCE);
        event.register(ModItems.MIKU_TWIN_TANGDAO_STAGE3.get(), MikuItemDecorator.INSTANCE);
    }
}
