package com.castoricescythe.client;

import com.castoricescythe.CastoriceScytheMod;
import com.castoricescythe.client.renderer.CastoriceChargeVfxRenderer;
import com.castoricescythe.client.renderer.CastoriceDomainSkyEffect;
import com.castoricescythe.client.renderer.CastoriceItemDecorator;
import com.castoricescythe.client.renderer.CastoriceRenderTypes;
import com.castoricescythe.client.renderer.NetherButterflyRenderer;
import com.castoricescythe.client.renderer.NetherRiftRenderer;
import com.castoricescythe.client.renderer.PolluxDragonRenderer;
import com.castoricescythe.client.renderer.ScytheCrescentRenderer;
import com.castoricescythe.client.renderer.ScytheSlashVfxRenderer;
import com.castoricescythe.client.renderer.VoidCleftSlashRenderer;
import com.castoricescythe.core.CastoricePowerScanner;
import com.castoricescythe.core.ClientNewbudHudState;
import com.castoricescythe.item.CastoricePolluxScytheItem;
import com.castoricescythe.item.CastoriceScytheItem;
import com.castoricescythe.item.CastoriceThanatosScytheItem;
import com.castoricescythe.network.CastoriceUltPrimePayload;
import com.castoricescythe.registry.ModEntities;
import com.castoricescythe.registry.ModItems;
import com.castoricescythe.util.CastoriceTextGradient;
import com.mojang.datafixers.util.Either;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterNamedRenderTypesEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

@EventBusSubscriber(modid = CastoriceScytheMod.MOD_ID, value = Dist.CLIENT)
public final class CastoriceScytheClient {
    private CastoriceScytheClient() {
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
        event.register(
                CastoriceScytheMod.id("item_emissive_body"),
                RenderType.cutout(),
                CastoriceRenderTypes.ITEM_EMISSIVE_BODY
        );
        event.register(
                CastoriceScytheMod.id("item_emissive_blade"),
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

    @SubscribeEvent
    public static void onClientTickPost(ClientTickEvent.Post event) {
        CastoriceClientControls.onClientTick();
    }

    @SubscribeEvent
    public static void onRenderFramePre(RenderFrameEvent.Pre event) {
        CastoriceClientControls.onRenderFramePre();
    }

    @SubscribeEvent
    public static void onClientLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        CastoriceClientUltState.reset();
        ClientNewbudHudState.reset();
        CastoricePowerScanner.rescan();
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        CastoriceClientUltState.reset();
        ClientNewbudHudState.reset();
    }

    @SubscribeEvent
    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
        CastoriceClientControls.renderLockReticle(
                event.getEntity(),
                event.getPartialTick(),
                event.getPoseStack(),
                event.getMultiBufferSource()
        );
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        CastoriceChargeVfxRenderer.renderWorldChargeAuras(event);
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        CastoriceDomainSkyEffect.onRenderGuiPost(event);
        CastoriceChargeVfxRenderer.renderFirstPersonChargeOverlay(event);
    }

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        CastoriceDomainSkyEffect.onComputeCameraAngles(event);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGatherTooltipComponents(RenderTooltipEvent.GatherComponents event) {
        if (!(event.getItemStack().getItem() instanceof CastoriceScytheItem)) {
            return;
        }
        var elements = event.getTooltipElements();
        int visualRow = 0;
        for (int i = 0; i < elements.size(); i++) {
            var opt = elements.get(i).left();
            if (opt.isEmpty()) continue;
            String raw = opt.get().getString();
            if (raw.isEmpty()) continue;
            elements.set(i, Either.left(CastoriceTextGradient.amethystText(raw, i == 0, visualRow * 1.05F)));
            visualRow++;
        }
    }

    @SubscribeEvent
    public static void onRenderTooltipColor(RenderTooltipEvent.Color event) {
        if (!(event.getItemStack().getItem() instanceof CastoriceScytheItem)) {
            return;
        }
        boolean ult = event.getItemStack().getItem() instanceof CastoriceThanatosScytheItem;
        boolean upgraded = event.getItemStack().getItem() instanceof CastoricePolluxScytheItem;
        float wave = 0.5F + 0.5F * Mth.sin((System.currentTimeMillis() % 100_000L) * 0.0032F);
        int topR = Math.round(Mth.lerp(wave, ult ? 204.0F : (upgraded ? 182.0F : 152.0F), ult ? 255.0F : 246.0F));
        int topG = Math.round(Mth.lerp(wave, ult ? 118.0F : (upgraded ? 104.0F : 88.0F), ult ? 228.0F : 216.0F));
        int topB = ult ? Math.round(Mth.lerp(wave, 255.0F, 166.0F)) : 255;

        int botR = Math.round(Mth.lerp(1.0F - wave, ult ? 148.0F : 118.0F, ult ? 242.0F : 218.0F));
        int botG = Math.round(Mth.lerp(1.0F - wave, 58.0F, ult ? 186.0F : 142.0F));
        int botB = 255;

        event.setBackgroundStart(ult ? 0xEE18082B : (upgraded ? 0xEC130722 : 0xE80F061C));
        event.setBackgroundEnd(ult ? 0xEE0B0318 : 0xE8080312);
        event.setBorderStart((0xF6 << 24) | (topR << 16) | (topG << 8) | topB);
        event.setBorderEnd((0xEC << 24) | (botR << 16) | (botG << 8) | botB);
    }
}
