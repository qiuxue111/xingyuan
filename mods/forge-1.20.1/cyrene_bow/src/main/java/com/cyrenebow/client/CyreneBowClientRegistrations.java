package com.cyrenebow.client;

import com.cyrenebow.CyreneBowMod;
import com.cyrenebow.client.renderer.CyreneItemDecorator;
import com.cyrenebow.client.renderer.CyreneRenderTypes;
import com.cyrenebow.client.renderer.ElysiumDomainRenderer;
import com.cyrenebow.client.renderer.InfinityNovaRenderer;
import com.cyrenebow.client.renderer.IridescentStreamRenderer;
import com.cyrenebow.client.renderer.MemSpiritRenderer;
import com.cyrenebow.client.renderer.StarlightArrowRenderer;
import com.cyrenebow.registry.ModEntities;
import com.cyrenebow.registry.ModItems;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterItemDecorationsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RegisterNamedRenderTypesEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * Forge 1.20.1 requires mod-bus registration events (renderers, key mappings, render types,
 * item decorators, item properties) to live on a MOD-bus subscriber, separate from the
 * FORGE-bus gameplay/render subscriber in {@link CyreneBowClient}.
 */
@Mod.EventBusSubscriber(modid = CyreneBowMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CyreneBowClientRegistrations {
    private CyreneBowClientRegistrations() {
    }

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            registerPullingPredicate(ModItems.CYRENE_BOW_ORIGIN.get());
            registerPullingPredicate(ModItems.CYRENE_BOW_ELYSIUM.get());
            registerPullingPredicate(ModItems.CYRENE_BOW_INFINITY.get());
        });
    }

    private static void registerPullingPredicate(Item bowItem) {
        ItemProperties.register(bowItem, CyreneBowMod.id("pulling"),
                (stack, level, entity, seed) -> {
                    if (entity == null) return 0.0F;
                    if (entity.isUsingItem() && entity.getUseItem() == stack) return 1.0F;
                    if (entity == net.minecraft.client.Minecraft.getInstance().player
                            && CyreneClientUltState.isUltCharging()
                            && entity.getMainHandItem() == stack) {
                        return 1.0F;
                    }
                    return 0.0F;
                });
    }

    @SubscribeEvent
    public static void onRegisterEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.STARLIGHT_ARROW.get(), StarlightArrowRenderer::new);
        event.registerEntityRenderer(ModEntities.ELYSIUM_DOMAIN.get(), ElysiumDomainRenderer::new);
        event.registerEntityRenderer(ModEntities.INFINITY_NOVA.get(), InfinityNovaRenderer::new);
        event.registerEntityRenderer(ModEntities.MEM_SPIRIT.get(), MemSpiritRenderer::new);
        event.registerEntityRenderer(ModEntities.IRIDESCENT_STREAM.get(), IridescentStreamRenderer::new);
    }

    @SubscribeEvent
    public static void onRegisterNamedRenderTypes(RegisterNamedRenderTypesEvent event) {
        // Forge 1.20.1 namespaces the name with the active mod id automatically.
        event.register("item_emissive_body", RenderType.cutout(), CyreneRenderTypes.ITEM_EMISSIVE_BODY);
        event.register("item_emissive_wings", RenderType.translucent(), CyreneRenderTypes.ITEM_EMISSIVE_WINGS);
        event.register("item_soft_emissive_body", RenderType.cutout(), CyreneRenderTypes.ITEM_SOFT_EMISSIVE_BODY);
        event.register("item_soft_emissive_wings", RenderType.translucent(), CyreneRenderTypes.ITEM_SOFT_EMISSIVE_WINGS);
    }

    @SubscribeEvent
    public static void onRegisterItemDecorations(RegisterItemDecorationsEvent event) {
        event.register(ModItems.CYRENE_BOW_ORIGIN.get(), CyreneItemDecorator.INSTANCE);
        event.register(ModItems.CYRENE_BOW_ELYSIUM.get(), CyreneItemDecorator.INSTANCE);
        event.register(ModItems.CYRENE_BOW_INFINITY.get(), CyreneItemDecorator.INSTANCE);
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(CyreneBowClient.KEY_ELYSIUM_DOMAIN);
        event.register(CyreneBowClient.KEY_ULTIMATE);
    }
}
