package com.arisgear.client.mixin;

import com.arisgear.client.ArisSupernovaFirstPersonAnimator;
import com.arisgear.client.ArisUltimateCameraController;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pure-delegation 1st-person stabilizer mixin (zero inner classes) for Sword of Light: Supernova:
 * - Keeps the hand-carried railgun rock-steady while charging and releasing lasers (no vanilla equip-dip or arm-chop).
 * - Cleanly hides 1st-person hands whenever the Aerial Cinematic Ultimate Camera is detached in the sky!
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ArisItemInHandRendererMixin {

    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void arisGear$hideHandsDuringAerialUltimateCamera(
            float partialTicks, PoseStack poseStack, MultiBufferSource.BufferSource buffer,
            LocalPlayer player, int packedLight, CallbackInfo ci
    ) {
        if (ArisUltimateCameraController.isCameraDetached()) {
            ci.cancel();
        }
    }

    @Inject(method = "applyItemArmTransform", at = @At("HEAD"), cancellable = true)
    private void arisGear$stabilizeSupernovaFirstPerson(
            PoseStack poseStack, HumanoidArm arm, float equipProgress, CallbackInfo ci
    ) {
        if (ArisSupernovaFirstPersonAnimator.handleFirstPersonTransform(poseStack, arm, equipProgress)) {
            ci.cancel();
        }
    }

    @Inject(method = "applyItemArmAttackTransform", at = @At("HEAD"), cancellable = true)
    private void arisGear$suppressSupernovaAttackChop(
            PoseStack poseStack, HumanoidArm arm, float swingProgress, CallbackInfo ci
    ) {
        if (ArisSupernovaFirstPersonAnimator.shouldSuppressAttackChop(arm)) {
            ci.cancel();
        }
    }
}
