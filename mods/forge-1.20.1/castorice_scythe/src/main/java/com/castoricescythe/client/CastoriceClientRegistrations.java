package com.castoricescythe.client;

import com.castoricescythe.CastoriceScytheMod;
import com.castoricescythe.client.renderer.CastoriceItemDecorator;
import com.castoricescythe.client.renderer.CastoriceRenderTypes;
import com.castoricescythe.client.renderer.NetherButterflyRenderer;
import com.castoricescythe.client.renderer.NetherRiftRenderer;
import com.castoricescythe.client.renderer.PolluxDragonRenderer;
import com.castoricescythe.client.renderer.ScytheCrescentRenderer;
import com.castoricescythe.client.renderer.ScytheSlashVfxRenderer;
import com.castoricescythe.client.renderer.VoidCleftSlashRenderer;
import com.castoricescythe.registry.ModEntities;
import com.castoricescythe.registry.ModItems;
import net.minecraft.client.renderer.RenderType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterItemDecorationsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterNamedRenderTypesEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Forge 1.20.1 requires mod-bus registration events to live on a MOD-bus subscriber, separate from the
 * FORGE-bus gameplay/render subscriber in {@link CastoriceScytheClient}.
 */
@Mod.EventBusSubscriber(modid = CastoriceScytheMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CastoriceClientRegistrations {
    private CastoriceClientRegistrations() {
    }

    @SubscribeEvent
    public static void onRegisterEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.SCYTHE_CRESCENT.get(), ScytheCrescentRenderer::new);
        event.registerEntityRenderer(ModEntities.NETHER_BUTTERFLY.get(), NetherButterflyRenderer::new);
        event.registerEntityRenderer(ModEntities.NETHER_RIFT.get(), NetherRiftRenderer::new);
        event.registerEntityRenderer(ModEntities.POLLUX_DRAGON.get(), PolluxDragonRenderer::new);
        event.registerEntityRenderer(ModEntities.SCYTHE_SLASH_VFX.get(), ScytheSlashVfxRenderer::new);
        event.registerEntityRenderer(ModEntities.VOID_CLEFT_SLASH.get(), VoidCleftSlashRenderer::new);
    }

    @SubscribeEvent
    public static void onRegisterNamedRenderTypes(RegisterNamedRenderTypesEvent event) {
        // Forge 1.20.1 namespaces the name with the active mod id automatically, so the resulting
        // keys are castorice_scythe:item_emissive_body / castorice_scythe:item_emissive_blade,
        // matching the "render_type" entries in the item model JSONs.
        event.register(
                "item_emissive_body",
                RenderType.cutout(),
                CastoriceRenderTypes.ITEM_EMISSIVE_BODY
        );
        event.register(
                "item_emissive_blade",
                RenderType.translucent(),
                CastoriceRenderTypes.ITEM_EMISSIVE_BLADE
        );
    }

    @SubscribeEvent
    public static void onRegisterItemDecorations(RegisterItemDecorationsEvent event) {
        event.register(ModItems.CASTORICE_SCYTHE.get(), CastoriceItemDecorator.INSTANCE);
        event.register(ModItems.CASTORICE_SCYTHE_POLLUX.get(), CastoriceItemDecorator.INSTANCE);
        event.register(ModItems.CASTORICE_SCYTHE_THANATOS.get(), CastoriceItemDecorator.INSTANCE);
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(CastoriceClientControls.KEY_BUTTERFLY_STEP);
        event.register(CastoriceClientControls.KEY_ULTIMATE);
    }
}
