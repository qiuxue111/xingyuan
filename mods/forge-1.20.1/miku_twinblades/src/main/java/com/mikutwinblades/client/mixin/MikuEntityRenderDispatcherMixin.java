package com.mikutwinblades.client.mixin;

import com.mikutwinblades.client.accessory.MikuAccessoryClientState;
import com.mikutwinblades.client.renderer.MikuIrisCompat;
import com.mikutwinblades.client.renderer.MikuTwinTailsRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Guarantees Miku Twin-Tails render cleanly on BOTH Vanilla Steve AND YSM 2.6.5 custom player models!
 * - YSM intercepts EntityRenderDispatcher#render via @WrapWithCondition, completely bypassing Vanilla PlayerRenderer
 *   (and therefore skipping PlayerModel RenderLayers & RenderPlayerEvent!).
 * - Using a per-call stack in EntityRenderDispatcher#render:
 *   1) On Vanilla Steve: MikuTwinTailsLayer runs bone-locked to PlayerModel.head and marks this call as handled.
 *   2) On YSM 2.6.5: PlayerRenderer is skipped -> this RETURN hook renders the sculpted glowing twin-tails right behind the head!
 *   3) Works seamlessly even when the same player is rendered multiple times per frame (F5 world + HUD paperdoll + GUI preview!).
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class MikuEntityRenderDispatcherMixin {
    @Inject(
            method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD")
    )
    private <E extends Entity> void mikuTwinBlades$beginPlayerRenderCall(
            E entity, double x, double y, double z, float rotationYaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight, CallbackInfo ci
    ) {
        if (entity instanceof AbstractClientPlayer) {
            MikuAccessoryClientState.pushRenderCall();
        }
    }

    @Inject(
            method = "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("RETURN")
    )
    private <E extends Entity> void mikuTwinBlades$renderTwinTailsForYsm(
            E entity, double x, double y, double z, float rotationYaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight, CallbackInfo ci
    ) {
        if (!(entity instanceof AbstractClientPlayer player)) {
            return;
        }
        boolean handledByVanillaLayer = MikuAccessoryClientState.popRenderCall();
        if (handledByVanillaLayer || MikuIrisCompat.isRenderingShadowPass() || player.isInvisible()) {
            return;
        }
        if (!MikuAccessoryClientState.hasTwinTails(player)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        // Skip only in first-person world view (still render in F5 3P, HUD paperdoll, and Inventory/Accessory preview!)
        boolean isWorldSelfFirstPerson = (player == mc.player)
                && mc.options.getCameraType().isFirstPerson()
                && mc.screen == null
                && (x * x + y * y + z * z) < 0.04;
        if (isWorldSelfFirstPerson) {
            return;
        }

        boolean isGuiPreview = (mc.screen != null) || ((x * x + y * y + z * z) < 0.0001 && !mc.options.getCameraType().isFirstPerson());

        float headYaw = Mth.lerp(partialTicks, player.yHeadRotO, player.yHeadRot);
        float bodyYaw = Mth.lerp(partialTicks, player.yBodyRotO, player.yBodyRot);
        float headPitch = Mth.lerp(partialTicks, player.xRotO, player.getXRot());
        float eyeH = player.getEyeHeight(player.getPose());
        float headPivotY = Math.max(0.25F, eyeH - 0.21F);

        // Shift & tilt the head root smoothly forward when running, sprinting, crouching, or flying so roots stay glued onto the leaning head!
        MikuTwinTailsRenderer.HeadLeanOffset lean = MikuTwinTailsRenderer.computeHeadLean(player, partialTicks, isGuiPreview);
        double bodyYawRad = Math.toRadians(bodyYaw);
        double fwdX = -Math.sin(bodyYawRad);
        double fwdZ = Math.cos(bodyYawRad);

        poseStack.pushPose();
        poseStack.translate(
                x + fwdX * lean.forwardBlocks(),
                y + headPivotY - lean.dropBlocks(),
                z + fwdZ * lean.forwardBlocks()
        );
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - headYaw));

        // Lean forward naturally if swimming or elytra gliding
        if (player.getPose() == Pose.FALL_FLYING || player.getPose() == Pose.SWIMMING) {
            poseStack.mulPose(Axis.XP.rotationDegrees(-62.0F));
        }

        poseStack.scale(-0.9375F, -0.9375F, 0.9375F);
        poseStack.mulPose(Axis.XP.rotationDegrees(headPitch + lean.pitchDeg()));

        MikuTwinTailsRenderer.renderTwinTails(
                poseStack, buffer, player, partialTicks,
                MikuAccessoryClientState.getTwinTailsTier(player), isGuiPreview
        );
        poseStack.popPose();
    }
}
