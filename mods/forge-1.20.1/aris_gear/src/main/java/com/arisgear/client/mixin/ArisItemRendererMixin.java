package com.arisgear.client.mixin;

import com.arisgear.client.renderer.ArisSupernovaMuzzleRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pure delegation ItemRenderer mixin (zero inner classes, zero static fields) that:
 * 1. Suppresses YSM's hanging-hand duplicate render when our YSM Shoulder-Mount Cannon override is active.
 * 2. Tracks the currently rendered LivingEntity during renderStatic.
 * 3. Renders Sword of Light: Supernova weapon-tip charging singularities, crosshair-convergent laser sights,
 *    and captures exact live 1st/3rd-person 3D barrel muzzle coordinates!
 */
@Mixin(ItemRenderer.class)
public abstract class ArisItemRendererMixin {

    @Inject(
            method = "renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void arisGear$pushRenderEntity(
            LivingEntity entity, ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, Level level, int combinedLight, int combinedOverlay, int seed,
            CallbackInfo ci
    ) {
        if (ArisSupernovaMuzzleRenderer.shouldCancelYsmHangingHandRender(entity, stack, displayContext)) {
            ci.cancel();
            return;
        }
        ArisSupernovaMuzzleRenderer.pushRenderEntity(entity);
    }

    @Inject(
            method = "renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V",
            at = @At("RETURN")
    )
    private void arisGear$popRenderEntity(
            LivingEntity entity, ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, Level level, int combinedLight, int combinedOverlay, int seed,
            CallbackInfo ci
    ) {
        ArisSupernovaMuzzleRenderer.popRenderEntity();
    }

    @Inject(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V",
                    // 1.20.1 ItemRenderer#render has an extra nested popPose (foil/animated-texture branch)
                    // before the final outer popPose; inject only before the last one so the muzzle VFX is
                    // rendered exactly once, with the item transform still active.
                    ordinal = 1,
                    shift = At.Shift.BEFORE
            )
    )
    private void arisGear$renderSupernovaMuzzleVfx(
            ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, int combinedLight, int combinedOverlay, BakedModel model,
            CallbackInfo ci
    ) {
        ArisSupernovaMuzzleRenderer.renderMuzzleEffects(stack, displayContext, poseStack, buffer);
    }
}
