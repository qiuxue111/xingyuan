package com.arisgear.client;

import com.arisgear.ArisGearMod;
import com.arisgear.client.renderer.ArisEclipseSkyEffect;
import com.arisgear.client.renderer.ArisFloatingGearLayer;
import com.arisgear.client.renderer.ArisGearRenderers;
import com.arisgear.client.renderer.ArisItemDecorator;
import com.arisgear.client.renderer.ArisLaserBarrierRenderer;
import com.arisgear.client.renderer.ArisLaserBeamRenderer;
import com.arisgear.client.renderer.ArisMeshLibrary;
import com.arisgear.client.renderer.ArisSupernovaMuzzleRenderer;
import com.arisgear.client.renderer.ArisUltimateTrailRenderer;
import com.arisgear.client.renderer.ArisWorldContrastPostEffect;
import com.arisgear.compat.ArisYsmBridge;
import com.arisgear.flight.ArisClientState;
import com.arisgear.flight.ArisFlightController;
import com.arisgear.item.ArisArmorItem;
import com.arisgear.item.ArisRailgunItem;
import com.arisgear.item.ArisSupernovaRailgunItem;
import com.arisgear.network.ArisToggleModePayload;
import com.arisgear.registry.ModEntities;
import com.arisgear.registry.ModItems;
import com.arisgear.util.ArisTextGradient;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.datafixers.util.Either;
import com.mojang.math.Axis;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.util.Mth;
import net.minecraft.commands.Commands;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = ArisGearMod.MOD_ID, value = Dist.CLIENT)
public final class ArisGearClient {
    public static final KeyMapping KEY_TOGGLE_YSM_MORPH = new KeyMapping(
            "key.aris_gear.toggle_ysm_morph",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_H,
            "key.categories.aris_gear"
    );

    public static final KeyMapping KEY_TOGGLE_STEVE_BOOTS = new KeyMapping(
            "key.aris_gear.toggle_steve_boots",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            "key.categories.aris_gear"
    );

    public static final KeyMapping KEY_SUPERNOVA_ULTIMATE = new KeyMapping(
            "key.aris_gear.supernova_ultimate",
            InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_5,
            "key.categories.aris_gear"
    );

    public static final KeyMapping KEY_TOGGLE_ULT_CINEMATIC = new KeyMapping(
            "key.aris_gear.toggle_ult_cinematic",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K,
            "key.categories.aris_gear"
    );

    private ArisGearClient() {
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
        event.register(KEY_TOGGLE_YSM_MORPH);
        event.register(KEY_TOGGLE_STEVE_BOOTS);
        event.register(KEY_SUPERNOVA_ULTIMATE);
        event.register(KEY_TOGGLE_ULT_CINEMATIC);
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ariscam")
                .executes(ctx -> {
                    ArisUltimateCameraController.toggleEnabled(Minecraft.getInstance().player);
                    return 1;
                })
                .then(Commands.literal("on").executes(ctx -> {
                    ArisUltimateCameraController.setEnabled(true, Minecraft.getInstance().player);
                    return 1;
                }))
                .then(Commands.literal("off").executes(ctx -> {
                    ArisUltimateCameraController.setEnabled(false, Minecraft.getInstance().player);
                    return 1;
                }))
                .then(Commands.literal("toggle").executes(ctx -> {
                    ArisUltimateCameraController.toggleEnabled(Minecraft.getInstance().player);
                    return 1;
                }))
        );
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
        for (PlayerSkin.Model skin : event.getSkins()) {
            if (event.getSkin(skin) instanceof PlayerRenderer renderer) {
                renderer.addLayer(new ArisFloatingGearLayer(renderer));
            }
        }
    }

    /**
     * Prevents vanilla RMB swing / block-interaction / startUsingItem when holding Sword of Light: Supernova,
     * keeping the giant shoulder cannon locked smoothly on the shoulder with zero movement slowdown while charging!
     */
    @SubscribeEvent
    public static void onInteractionTriggered(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.screen != null) {
            return;
        }
        boolean holdingSupernova = player.getMainHandItem().getItem() instanceof ArisSupernovaRailgunItem
                || player.getOffhandItem().getItem() instanceof ArisSupernovaRailgunItem;
        if (!holdingSupernova) {
            return;
        }
        if (event.isUseItem()) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    /**
     * Roots the local player cleanly on client prediction while firing a charged/ultimate beam inside the
     * invincible Blue Laser Barrier (eliminates any client/server rubber-banding!).
     */
    @SubscribeEvent
    public static void onMovementInputUpdate(MovementInputUpdateEvent event) {
        if (event.getEntity() == null) {
            return;
        }
        if (ArisSupernovaClientState.isBarrierActive(event.getEntity().getId())) {
            var input = event.getInput();
            input.forwardImpulse = 0.0F;
            input.leftImpulse = 0.0F;
            input.up = false;
            input.down = false;
            input.left = false;
            input.right = false;
            input.jumping = false;
            input.shiftKeyDown = false;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGatherTooltipComponents(RenderTooltipEvent.GatherComponents event) {
        Item item = event.getItemStack().getItem();
        boolean isRailgun = item instanceof ArisRailgunItem;
        boolean isArmor = item instanceof ArisArmorItem;
        if (!isRailgun && !isArmor) {
            return;
        }
        boolean flagship = isRailgun || (item instanceof ArisArmorItem armor && armor.isFlagshipPiece());
        var elements = event.getTooltipElements();
        int visualRow = 0;
        for (int i = 0; i < elements.size(); i++) {
            var opt = elements.get(i).left();
            if (opt.isEmpty()) continue;
            String raw = opt.get().getString();
            if (raw.isEmpty()) continue;
            elements.set(i, Either.left(ArisTextGradient.cyberText(raw, i == 0, visualRow * 1.05F, flagship)));
            visualRow++;
        }
    }

    @SubscribeEvent
    public static void onRenderTooltipColor(RenderTooltipEvent.Color event) {
        Item item = event.getItemStack().getItem();
        boolean isRailgun = item instanceof ArisRailgunItem;
        boolean isArmor = item instanceof ArisArmorItem;
        if (!isRailgun && !isArmor) {
            return;
        }
        boolean flagship = isRailgun || (item instanceof ArisArmorItem armor && armor.isFlagshipPiece());
        float wave = 0.5F + 0.5F * Mth.sin((System.currentTimeMillis() % 100_000L) * 0.0032F);

        int topR = Math.round(Mth.lerp(wave, flagship ? 72.0F : 64.0F, flagship ? 244.0F : 226.0F));
        int topG = Math.round(Mth.lerp(wave, flagship ? 216.0F : 198.0F, 252.0F));
        int topB = 255;

        int botR = Math.round(Mth.lerp(1.0F - wave, 42.0F, flagship ? 156.0F : 134.0F));
        int botG = Math.round(Mth.lerp(1.0F - wave, 148.0F, flagship ? 236.0F : 224.0F));
        int botB = 255;

        event.setBackgroundStart(flagship ? 0xEE081729 : 0xEC071322);
        event.setBackgroundEnd(0xEC030914);
        event.setBorderStart((0xF6 << 24) | (topR << 16) | (topG << 8) | topB);
        event.setBorderEnd((0xEC << 24) | (botR << 16) | (botG << 8) | botB);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        while (KEY_TOGGLE_YSM_MORPH.consumeClick()) {
            PacketDistributor.sendToServer(new ArisToggleModePayload(ArisToggleModePayload.ACTION_TOGGLE_YSM_MORPH));
        }
        while (KEY_TOGGLE_STEVE_BOOTS.consumeClick()) {
            PacketDistributor.sendToServer(new ArisToggleModePayload(ArisToggleModePayload.ACTION_TOGGLE_STEVE_BOOTS));
        }
        while (KEY_TOGGLE_ULT_CINEMATIC.consumeClick()) {
            ArisUltimateCameraController.toggleEnabled(mc.player);
        }
        ArisSupernovaClientActions.tickWeaponControls(mc, KEY_SUPERNOVA_ULTIMATE);
        ArisUltimateCameraController.tick(mc);

        // Stationary-turret body swivel: while rooted in the invincible Blue Laser Barrier, smoothly swivel torso/cannon with camera yaw!
        if (ArisSupernovaClientState.isBarrierActive(mc.player.getId())) {
            mc.player.yBodyRot = Mth.rotLerp(0.55F, mc.player.yBodyRot, mc.player.yHeadRot);
        }
    }

    public static boolean isRenderingChibiAris(AbstractClientPlayer player) {
        if (player == null) {
            return false;
        }
        if (ArisClientState.get(player.getId()).ysmMorphed()) {
            return true;
        }
        return ArisYsmBridge.isPlayerShowingArisChibi(player);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onRenderPlayerPreYsmFallback(RenderPlayerEvent.Pre event) {
        if (!event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof AbstractClientPlayer player) || player.isInvisible()) {
            return;
        }
        boolean hasArmor = ArisFlightController.hasAnyArmor(player);
        ItemStack mainStack = player.getMainHandItem();
        ItemStack offStack = player.getOffhandItem();
        boolean mainSupernova = mainStack.getItem() instanceof ArisSupernovaRailgunItem;
        boolean offSupernova = offStack.getItem() instanceof ArisSupernovaRailgunItem;
        if (!hasArmor && !mainSupernova && !offSupernova) {
            return;
        }

        float partialTick = event.getPartialTick();
        float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, player.yHeadRotO, player.yHeadRot);
        float netHeadYaw = Mth.clamp(Mth.wrapDegrees(headYaw - bodyYaw), -65.0F, 65.0F);
        float headPitch = Mth.clamp(Mth.lerp(partialTick, player.xRotO, player.getXRot()), -55.0F, 55.0F);
        boolean chibiAris = isRenderingChibiAris(player);

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
        ArisFlightPoseTracker.PoseSample flightPose = ArisFlightPoseTracker.sample(player, partialTick);
        if (flightPose.active() && !ArisSupernovaClientState.isBarrierActive(player.getId())) {
            if (chibiAris) {
                float chibiLean = Mth.lerp(flightPose.blend(), 0.0F, 16.0F + flightPose.stageNorm() * 8.0F);
                float chibiBank = Mth.clamp(flightPose.bankDeg() * 0.45F, -7.5F, 7.5F);
                poseStack.translate(0.0F, 0.65F + flightPose.hoverBob() * 0.55F, 0.0F);
                poseStack.mulPose(Axis.XP.rotationDegrees(chibiLean));
                poseStack.mulPose(Axis.ZP.rotationDegrees(-chibiBank));
                poseStack.translate(0.0F, -0.65F, 0.0F);
            } else {
                float ysmLean = Mth.clamp(flightPose.leanDeg() * 0.22F, 0.0F, 16.0F);
                float ysmBank = Mth.clamp(flightPose.bankDeg() * 0.45F, -7.5F, 7.5F);
                poseStack.translate(0.0F, 0.92F + flightPose.hoverBob() * 0.55F, 0.0F);
                poseStack.mulPose(Axis.XP.rotationDegrees(ysmLean));
                poseStack.mulPose(Axis.ZP.rotationDegrees(-ysmBank));
                poseStack.translate(0.0F, -0.92F, 0.0F);
            }
        }
        if (hasArmor) {
            ArisGearRenderers.renderFloatingGear(
                    player, poseStack, event.getMultiBufferSource(), event.getPackedLight(),
                    partialTick, netHeadYaw, headPitch, chibiAris
            );
        }
        // Universal YSM Hand-Carried Cannon for non-aris_chibi YSM models (aris_chibi uses its own native arm animation!)
        if (!chibiAris) {
            HumanoidArm mainArm = player.getMainArm();
            if (mainSupernova) {
                ArisSupernovaMuzzleRenderer.renderYsmCarriedCannon(
                        player, mainStack, mainArm, poseStack, event.getMultiBufferSource(),
                        event.getPackedLight(), netHeadYaw, headPitch, partialTick
                );
            }
            if (offSupernova) {
                ArisSupernovaMuzzleRenderer.renderYsmCarriedCannon(
                        player, offStack, mainArm.getOpposite(), poseStack, event.getMultiBufferSource(),
                        event.getPackedLight(), netHeadYaw, headPitch, partialTick
                );
            }
        }
        poseStack.popPose();
    }

    @SubscribeEvent
    public static void onComputeFov(ComputeFovModifierEvent event) {
        float boost = ArisCockpitHud.getFovBoost() + ArisEclipseSkyEffect.getUltimateFovPulse();
        if (Math.abs(boost) > 0.001F) {
            event.setNewFovModifier(Mth.clamp(event.getNewFovModifier() * (1.0F + boost), 0.55F, 1.55F));
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        ArisEclipseSkyEffect.onRenderSkyDome(event);
        ArisUltimateTrailRenderer.onRenderLevelStage(event);
        ArisLaserBarrierRenderer.onRenderLevelStage(event);
    }

    @SubscribeEvent
    public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
        ArisEclipseSkyEffect.onComputeFogColor(event);
    }

    @SubscribeEvent
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        ArisEclipseSkyEffect.onRenderFog(event);
    }

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        ArisEclipseSkyEffect.onComputeCameraAngles(event);
    }

    @SubscribeEvent
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        ArisEclipseSkyEffect.onRenderGuiPre(event);
    }

    @SubscribeEvent
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        ArisEclipseSkyEffect.onRenderGuiPost(event);
        ArisCockpitHud.render(event.getGuiGraphics());
        ArisFlightHud.render(event.getGuiGraphics());
        ArisSupernovaHud.render(event.getGuiGraphics());
    }

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ArisClientState.clear();
        ArisCockpitHud.reset();
        ArisFlightPoseTracker.clear();
        ArisSupernovaClientState.reset();
        ArisSupernovaClientActions.resetInputEdges();
        ArisLaserBeamRenderer.clearCache();
        ArisUltimateClientTrails.clear();
        ArisUltimateTrailRenderer.clearCache();
        ArisWorldContrastPostEffect.clearBuffers();
        ArisUltimateCameraController.reset();
    }
}
