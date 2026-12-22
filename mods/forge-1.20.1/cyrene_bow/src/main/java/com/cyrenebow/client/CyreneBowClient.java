package com.cyrenebow.client;

import com.cyrenebow.CyreneBowMod;
import com.cyrenebow.client.renderer.CyreneBowDrawRenderer;
import com.cyrenebow.client.renderer.CyreneChargeLandingRenderer;
import com.cyrenebow.client.renderer.CyreneInfinitySkyMesh;
import com.cyrenebow.client.renderer.CyreneItemDecorator;
import com.cyrenebow.client.renderer.CyreneRenderTypes;
import com.cyrenebow.client.renderer.ElysiumDomainRenderer;
import com.cyrenebow.client.renderer.InfinityNovaRenderer;
import com.cyrenebow.client.renderer.IridescentStreamRenderer;
import com.cyrenebow.client.renderer.MemSpiritRenderer;
import com.cyrenebow.client.renderer.StarlightArrowRenderer;
import com.cyrenebow.core.ClientRecollectionState;
import com.cyrenebow.core.CyrenePowerScanner;
import com.cyrenebow.item.CyreneBowOriginItem;
import com.cyrenebow.network.CastDomainPayload;
import com.cyrenebow.network.CyreneAimSyncPayload;
import com.cyrenebow.network.CyreneUltPrimePayload;
import com.cyrenebow.network.ModNetworking;
import com.cyrenebow.registry.ModEntities;
import com.cyrenebow.registry.ModItems;
import com.cyrenebow.util.CyreneTextGradient;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.datafixers.util.Either;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ComputeFovModifierEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderTooltipEvent;
import org.lwjgl.glfw.GLFW;

/**
 * FORGE-bus gameplay/render subscriber for Cyrene's Bow.
 * Mod-bus registration events live in {@link CyreneBowClientRegistrations}.
 */
@EventBusSubscriber(modid = CyreneBowMod.MOD_ID, value = Dist.CLIENT)
public final class CyreneBowClient {
    public static final KeyMapping KEY_ELYSIUM_DOMAIN = new KeyMapping(
            "key.cyrene_bow.elysium_domain",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_X,
            "key.categories.cyrene_bow"
    );

    public static final KeyMapping KEY_ULTIMATE = new KeyMapping(
            "key.cyrene_bow.ultimate",
            InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_5,
            "key.categories.cyrene_bow"
    );

    private CyreneBowClient() {
    }

    @SubscribeEvent
    public static void onClientTickPost(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) {
            CyrenePrecisionBar.onAttackReleased();
            if (CyreneClientUltState.isUltCharging()) {
                CyreneClientUltState.clearCharging();
                if (mc.player != null) {
                    ModNetworking.sendToServer(new CyreneUltPrimePayload(CyreneUltPrimePayload.ACTION_CANCEL));
                }
            }
            if (mc.player == null || !mc.player.isUsingItem()) {
                CyrenePrecisionBar.onUseEnded();
            }
            return;
        }
        if (!mc.player.isUsingItem()) {
            CyrenePrecisionBar.onUseEnded();
        }
        while (KEY_ELYSIUM_DOMAIN.consumeClick()) {
            if (mc.player.getMainHandItem().getItem() instanceof CyreneBowOriginItem
                    || mc.player.getOffhandItem().getItem() instanceof CyreneBowOriginItem) {
                ModNetworking.sendToServer(new CastDomainPayload(true));
            }
        }
        // Mouse Side Button 5 Ultimate Charge (Hold -> Release to cast 《诗的「◦」誓约的「∞」》!)
        boolean holdingTier3Ult = mc.player.getMainHandItem().getItem() instanceof CyreneBowOriginItem heldBow
                && heldBow.getTier() >= 3
                && ClientRecollectionState.isUltimateReady();
        CyreneBowOriginItem tier3Bow = holdingTier3Ult ? (CyreneBowOriginItem) mc.player.getMainHandItem().getItem() : null;
        boolean ultDown = holdingTier3Ult && isKeyHeld(mc, KEY_ULTIMATE);
        if (ultDown) {
            if (!CyreneClientUltState.isUltCharging()) {
                CyreneClientUltState.startUltCharging();
                ModNetworking.sendToServer(new CyreneUltPrimePayload(CyreneUltPrimePayload.ACTION_START));
                mc.player.playSound(net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.80F);
            } else {
                int ticks = CyreneClientUltState.tickUltCharging();
                if (tier3Bow != null && ticks == tier3Bow.getUltimateDrawTicks()) {
                    mc.player.playSound(net.minecraft.sounds.SoundEvents.BEACON_ACTIVATE, 0.72F, 1.55F);
                }
            }
        } else if (CyreneClientUltState.isUltCharging()) {
            int held = CyreneClientUltState.finishUltCharging();
            if (tier3Bow != null && held >= tier3Bow.getUltimateDrawTicks()) {
                var landing = CyreneClientAimHelper.resolveScreenCenterUltimateLanding(mc);
                if (landing != null) {
                    var g = landing.groundPos();
                    ModNetworking.sendToServer(new CyreneUltPrimePayload(
                            CyreneUltPrimePayload.ACTION_RELEASE, true, g.x, g.y, g.z
                    ));
                } else {
                    ModNetworking.sendToServer(new CyreneUltPrimePayload(CyreneUltPrimePayload.ACTION_RELEASE));
                }
            } else {
                ModNetworking.sendToServer(new CyreneUltPrimePayload(CyreneUltPrimePayload.ACTION_CANCEL));
            }
        }
        // Keep exact screen-center crosshair point synced to server while holding/drawing Cyrene's Bow!
        boolean holdingAnyBow = mc.player.getMainHandItem().getItem() instanceof CyreneBowOriginItem
                || mc.player.getOffhandItem().getItem() instanceof CyreneBowOriginItem;
        if (holdingAnyBow && (mc.player.isUsingItem() || CyreneClientUltState.isUltCharging() || (mc.player.tickCount & 1) == 0)) {
            var aimPt = CyreneClientAimHelper.resolveScreenCenterAimPoint(mc, 72.0);
            if (aimPt != null) {
                ModNetworking.sendToServer(new CyreneAimSyncPayload(aimPt.x, aimPt.y, aimPt.z));
            }
        }
        CyrenePrecisionBar.tickHoldFire(mc);
    }

    private static boolean isKeyHeld(Minecraft mc, KeyMapping key) {
        if (mc.screen != null) {
            return false;
        }
        InputConstants.Key bound = key.getKey();
        if (bound.getValue() == InputConstants.UNKNOWN.getValue()) {
            return false;
        }
        long win = mc.getWindow().getWindow();
        if (bound.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(win, bound.getValue()) == GLFW.GLFW_PRESS;
        }
        return GLFW.glfwGetKey(win, bound.getValue()) == GLFW.GLFW_PRESS;
    }

    @SubscribeEvent
    public static void onComputeFov(ComputeFovModifierEvent event) {
        var player = event.getPlayer();
        if (player.isUsingItem() && player.getUseItem().getItem() instanceof CyreneBowOriginItem bow) {
            float pull = Mth.clamp(player.getTicksUsingItem() / (float) bow.getFullDrawTicks(), 0.0F, 1.0F);
            event.setNewFovModifier(event.getNewFovModifier() * (1.0F - pull * pull * 0.16F));
        }
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        CyreneHudOverlay.render(event.getGuiGraphics());
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        CyreneChargeLandingRenderer.renderWorldLandingPreview(event);
    }

    /**
     * Captures Left-Click press & release while holding Right-Click infinite charge on Tier 2 / Tier 3 Cyrene's Bow
     * WITHOUT interrupting Right-Click charging! Supports both single-click and continuous hold-fire (0.5s/shot).
     */
    @SubscribeEvent
    public static void onMouseButtonPre(InputEvent.MouseButton.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.keyAttack.matchesMouse(event.getButton())) return;
        if (event.getAction() == GLFW.GLFW_RELEASE) {
            CyrenePrecisionBar.onAttackReleased();
            return;
        }
        if (event.getAction() != GLFW.GLFW_PRESS || mc.screen != null) return;
        if (mc.player != null && mc.player.isUsingItem() && CyreneClientUltState.isUltCharging()) {
            event.setCanceled(true);
            return;
        }
        if (CyrenePrecisionBar.tryTriggerStreamOnLeftClick(mc)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onKeyInput(InputEvent.Key event) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.keyAttack.matches(event.getKey(), event.getScanCode())) return;
        if (event.getAction() == GLFW.GLFW_RELEASE) {
            CyrenePrecisionBar.onAttackReleased();
            return;
        }
        if (event.getAction() != GLFW.GLFW_PRESS || mc.screen != null) return;
        CyrenePrecisionBar.tryTriggerStreamOnLeftClick(mc);
    }

    @SubscribeEvent
    public static void onClientLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        ClientRecollectionState.reset();
        CyreneClientUltState.reset();
        CyrenePrecisionBar.reset();
        CyreneInfinitySkyMesh.invalidate();
        CyrenePowerScanner.rescan();
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientRecollectionState.reset();
        CyreneClientUltState.reset();
        CyrenePrecisionBar.reset();
        CyreneBowDrawRenderer.clearChargeScaleCache();
        InfinityNovaRenderer.clearCache();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGatherTooltipComponents(RenderTooltipEvent.GatherComponents event) {
        if (!(event.getItemStack().getItem() instanceof CyreneBowOriginItem bow)) {
            return;
        }
        int tier = bow.getTier();
        var elements = event.getTooltipElements();
        int row = 0;
        for (int i = 0; i < elements.size(); i++) {
            var opt = elements.get(i).left();
            if (opt.isEmpty()) continue;
            String raw = opt.get().getString();
            if (raw.isEmpty()) continue;
            elements.set(i, Either.left(CyreneTextGradient.starlightText(raw, i == 0, row * 0.9F, tier)));
            row++;
        }
    }

    @SubscribeEvent
    public static void onRenderTooltipColor(RenderTooltipEvent.Color event) {
        if (!(event.getItemStack().getItem() instanceof CyreneBowOriginItem bow)) {
            return;
        }
        int tier = bow.getTier();
        float wave = 0.5F + 0.5F * Mth.sin((System.currentTimeMillis() % 100_000L) * 0.0032F);
        int topR = Math.round(Mth.lerp(wave, tier >= 3 ? 132.0F : 148.0F, tier >= 3 ? 255.0F : 232.0F));
        int topG = Math.round(Mth.lerp(wave, tier >= 2 ? 220.0F : 148.0F, tier >= 3 ? 228.0F : 210.0F));
        int topB = tier >= 3 ? Math.round(Mth.lerp(wave, 255.0F, 154.0F)) : 255;

        int botR = Math.round(Mth.lerp(1.0F - wave, 146.0F, 246.0F));
        int botG = Math.round(Mth.lerp(1.0F - wave, 112.0F, 186.0F));
        int botB = 255;

        event.setBackgroundStart(tier >= 3 ? 0xEE120D28 : 0xEA100B22);
        event.setBackgroundEnd(0xEC090718);
        event.setBorderStart((0xF6 << 24) | (topR << 16) | (topG << 8) | topB);
        event.setBorderEnd((0xEC << 24) | (botR << 16) | (botG << 8) | botB);
    }
}
