package com.cyrenebow.client;

import com.cyrenebow.CyreneBowMod;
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
import com.cyrenebow.registry.ModEntities;
import com.cyrenebow.registry.ModItems;
import com.cyrenebow.util.CyreneTextGradient;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.datafixers.util.Either;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterNamedRenderTypesEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = CyreneBowMod.MOD_ID, value = Dist.CLIENT)
public final class CyreneBowClient {
    public static final KeyMapping KEY_ELYSIUM_DOMAIN = new KeyMapping(
            "key.cyrene_bow.elysium_domain",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_X,
            "key.categories.cyrene_bow"
    );

    private CyreneBowClient() {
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
                (stack, level, entity, seed) ->
                        (entity != null && entity.isUsingItem() && entity.getUseItem() == stack) ? 1.0F : 0.0F);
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
        event.register(
                CyreneBowMod.id("item_emissive_body"),
                RenderType.cutout(),
                CyreneRenderTypes.ITEM_EMISSIVE_BODY
        );
        event.register(
                CyreneBowMod.id("item_emissive_wings"),
                RenderType.translucent(),
                CyreneRenderTypes.ITEM_EMISSIVE_WINGS
        );
        event.register(
                CyreneBowMod.id("item_soft_emissive_body"),
                RenderType.cutout(),
                CyreneRenderTypes.ITEM_SOFT_EMISSIVE_BODY
        );
        event.register(
                CyreneBowMod.id("item_soft_emissive_wings"),
                RenderType.translucent(),
                CyreneRenderTypes.ITEM_SOFT_EMISSIVE_WINGS
        );
    }

    @SubscribeEvent
    public static void onRegisterItemDecorations(RegisterItemDecorationsEvent event) {
        event.register(ModItems.CYRENE_BOW_ORIGIN.get(), CyreneItemDecorator.INSTANCE);
        event.register(ModItems.CYRENE_BOW_ELYSIUM.get(), CyreneItemDecorator.INSTANCE);
        event.register(ModItems.CYRENE_BOW_INFINITY.get(), CyreneItemDecorator.INSTANCE);
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(KEY_ELYSIUM_DOMAIN);
    }

    @SubscribeEvent
    public static void onClientTickPost(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) {
            CyrenePrecisionBar.onAttackReleased();
            return;
        }
        while (KEY_ELYSIUM_DOMAIN.consumeClick()) {
            if (mc.player.getMainHandItem().getItem() instanceof CyreneBowOriginItem
                    || mc.player.getOffhandItem().getItem() instanceof CyreneBowOriginItem) {
                PacketDistributor.sendToServer(new CastDomainPayload(true));
            }
        }
        CyrenePrecisionBar.tickHoldFire(mc);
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
        CyrenePrecisionBar.reset();
        CyreneInfinitySkyMesh.invalidate();
        CyrenePowerScanner.rescan();
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientRecollectionState.reset();
        CyrenePrecisionBar.reset();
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
