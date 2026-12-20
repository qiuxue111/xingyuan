package com.arisgear.client;

import com.arisgear.ArisGearMod;
import com.arisgear.client.renderer.ArisFloatingGearLayer;
import com.arisgear.client.renderer.ArisGearRenderers;
import com.arisgear.client.renderer.ArisMeshLibrary;
import com.arisgear.flight.ArisClientState;
import com.arisgear.flight.ArisFlightController;
import com.arisgear.network.ArisToggleModePayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = ArisGearMod.MOD_ID, value = Dist.CLIENT)
public final class ArisGearClient {
    public static final KeyMapping KEY_TOGGLE_AVATAR = new KeyMapping(
            "key.aris_gear.toggle_avatar",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.aris_gear"
    );

    public static final KeyMapping KEY_TOGGLE_STEVE_BOOTS = new KeyMapping(
            "key.aris_gear.toggle_steve_boots",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            "key.categories.aris_gear"
    );

    private ArisGearClient() {
    }

    @SubscribeEvent
    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(ArisMeshLibrary.INSTANCE);
    }

    @SubscribeEvent
    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(KEY_TOGGLE_AVATAR);
        event.register(KEY_TOGGLE_STEVE_BOOTS);
    }

    @SubscribeEvent
    public static void onAddPlayerLayers(EntityRenderersEvent.AddLayers event) {
        for (PlayerSkin.Model skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
                renderer.addLayer(new ArisFloatingGearLayer(renderer));
            }
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        while (KEY_TOGGLE_AVATAR.consumeClick()) {
            PacketDistributor.sendToServer(new ArisToggleModePayload(ArisToggleModePayload.ACTION_TOGGLE_AVATAR));
        }
        while (KEY_TOGGLE_STEVE_BOOTS.consumeClick()) {
            PacketDistributor.sendToServer(new ArisToggleModePayload(ArisToggleModePayload.ACTION_TOGGLE_STEVE_BOOTS));
        }
    }

    /**
     * HIGHEST priority: when Aris Fitted OBJ Avatar Mode is active, replace Vanilla/YSM player
     * rendering cleanly with our articulated Q-version Aris OBJ + zero-gap fitted gear + blue-white plumes.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderPlayerPreHighest(RenderPlayerEvent.Pre event) {
        if (!(event.getEntity() instanceof AbstractClientPlayer player) || player.isInvisible()) {
            return;
        }
        ArisClientState.PlayerVisualState st = ArisClientState.get(player.getId());
        if (!st.arisAvatarMode()) {
            return;
        }

        event.setCanceled(true);
        ArisGearRenderers.renderArisFittedAvatar(
                player,
                event.getPoseStack(),
                event.getMultiBufferSource(),
                event.getPackedLight(),
                event.getPartialTick()
        );
    }

    /**
     * LOWEST priority (receiveCanceled = true): YSM Compatibility Fallback!
     * If another player-model mod (like YSM 2.6.5) canceled RenderPlayerEvent.Pre while the player
     * is in Floating Gear Mode (not Aris OBJ Mode), Vanilla PlayerRenderer's RenderLayers were skipped,
     * so we render our floating 4-slot gear + blue-white plumes right here around the YSM model!
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onRenderPlayerPreYsmFallback(RenderPlayerEvent.Pre event) {
        if (!event.isCanceled()) {
            return; // Vanilla PlayerRenderer will run ArisFloatingGearLayer cleanly
        }
        if (!(event.getEntity() instanceof AbstractClientPlayer player) || player.isInvisible()) {
            return;
        }
        ArisClientState.PlayerVisualState st = ArisClientState.get(player.getId());
        if (st.arisAvatarMode()) {
            return; // Already rendered in onRenderPlayerPreHighest
        }
        if (!ArisFlightController.hasAnyArmor(player)) {
            return;
        }

        float partialTick = event.getPartialTick();
        float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, player.yHeadRotO, player.yHeadRot);
        float netHeadYaw = Mth.clamp(Mth.wrapDegrees(headYaw - bodyYaw), -65.0F, 65.0F);
        float headPitch = Mth.clamp(Mth.lerp(partialTick, player.xRotO, player.getXRot()), -55.0F, 55.0F);

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        ArisGearRenderers.renderSteveFloatingGear(
                player, poseStack, event.getMultiBufferSource(), event.getPackedLight(),
                partialTick, netHeadYaw, headPitch
        );
        poseStack.popPose();
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        ArisFlightHud.render(event.getGuiGraphics());
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ArisClientState.clear();
    }
}
