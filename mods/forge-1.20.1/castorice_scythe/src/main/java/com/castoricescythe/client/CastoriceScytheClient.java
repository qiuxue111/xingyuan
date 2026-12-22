package com.castoricescythe.client;

import com.castoricescythe.CastoriceScytheMod;
import com.castoricescythe.client.renderer.CastoriceChargeVfxRenderer;
import com.castoricescythe.client.renderer.CastoriceDomainSkyEffect;
import com.castoricescythe.core.CastoricePowerScanner;
import com.castoricescythe.core.ClientNewbudHudState;
import com.castoricescythe.item.CastoricePolluxScytheItem;
import com.castoricescythe.item.CastoriceScytheItem;
import com.castoricescythe.item.CastoriceThanatosScytheItem;
import com.castoricescythe.util.CastoriceTextGradient;
import com.mojang.datafixers.util.Either;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/**
 * FORGE-bus gameplay/render events for Castorice's Scythe.
 * MOD-bus registration events live in {@link CastoriceClientRegistrations}.
 */
@EventBusSubscriber(modid = CastoriceScytheMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CastoriceScytheClient {
    private CastoriceScytheClient() {
    }

    @SubscribeEvent
    public static void onClientTickPost(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        CastoriceClientControls.onClientTick();
    }

    @SubscribeEvent
    public static void onRenderFramePre(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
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
