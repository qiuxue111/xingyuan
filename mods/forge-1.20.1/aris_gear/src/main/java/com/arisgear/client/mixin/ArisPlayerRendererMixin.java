package com.arisgear.client.mixin;

import com.arisgear.client.ArisFlightPoseTracker;
import com.arisgear.client.ArisOfficialSkinCache;
import com.arisgear.client.ArisSupernovaClientState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Applies smooth 4-stage aerodynamic forward pitch (0 -> 78 deg), fighter-jet turn banking roll (-16..+16 deg),
 * and gentle Stage I hover float to Steve/Alex AND attached ArisFloatingGearLayer in lockstep!
 * Stands poised & upright whenever locked inside the invincible Blue Laser Barrier during beam release.
 *
 * MC 1.20.1 signature notes:
 * - `PlayerRenderer#setupRotations(AbstractClientPlayer, PoseStack, float bob, float yBodyRot, float partialTick)`
 *   has three floats in 1.20.1 (1.21.1 added a `scale` float).
 * - 1.20.1 has no PlayerSkin record / AbstractClientPlayer#getSkin(); the official Mojang skin override is applied
 *   to the texture location here instead (slim/wide model stays the client's local skin model).
 */
@Mixin(PlayerRenderer.class)
public abstract class ArisPlayerRendererMixin {
    @Inject(
            method = "setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;Lcom/mojang/blaze3d/vertex/PoseStack;FFF)V",
            at = @At("TAIL")
    )
    private void arisGear$applySpeedFlightBodyTilt(
            AbstractClientPlayer player,
            PoseStack poseStack,
            float bob,
            float yBodyRot,
            float partialTick,
            CallbackInfo ci
    ) {
        if (ArisSupernovaClientState.isBarrierActive(player.getId())) {
            return;
        }
        ArisFlightPoseTracker.PoseSample pose = ArisFlightPoseTracker.sample(player, partialTick);
        if (!pose.active()) {
            return;
        }
        // Pivot cleanly around torso center of mass (~0.92 blocks above feet) using vanilla Elytra/Swim negative-X forward pitch!
        poseStack.translate(0.0F, 0.92F + pose.hoverBob(), 0.0F);
        poseStack.mulPose(Axis.XP.rotationDegrees(-pose.leanDeg()));
        poseStack.mulPose(Axis.ZP.rotationDegrees(pose.bankDeg()));
        poseStack.translate(0.0F, -0.92F, 0.0F);
    }

    @Inject(
            method = "getTextureLocation(Lnet/minecraft/client/player/AbstractClientPlayer;)Lnet/minecraft/resources/ResourceLocation;",
            at = @At("RETURN"),
            cancellable = true
    )
    private void arisGear$applyOfficialMojangSkin(AbstractClientPlayer player, CallbackInfoReturnable<ResourceLocation> cir) {
        ResourceLocation base = cir.getReturnValue();
        ResourceLocation override = ArisOfficialSkinCache.resolveSkinOverride(player, base);
        if (override != null && override != base) {
            cir.setReturnValue(override);
        }
    }
}
