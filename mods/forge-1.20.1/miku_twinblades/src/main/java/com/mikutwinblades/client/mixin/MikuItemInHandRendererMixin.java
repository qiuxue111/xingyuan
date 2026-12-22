package com.mikutwinblades.client.mixin;

import com.mikutwinblades.client.MikuTwinAnimator;
import com.mikutwinblades.core.MikuTwinClientState;
import com.mikutwinblades.item.MikuTwinBladesItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * First-person dual reverse-grip choreography mixin for Miku Twin Tang-Dao · 01:
 * 1) Automatically mirrors the second short Tang-Dao into the empty off-hand so single-slot wielding feels genuinely dual-wielded!
 * 2) Applies reverse-grip right-forward / left-rear pose + ① windup-whip -> ② empty-hand airborne -> ③ catch recoil.
 * 3) Hides ONLY the thrown blade model while airborne (player's animated hand remains visible throwing & catching!).
 */
@Mixin(ItemInHandRenderer.class)
public abstract class MikuItemInHandRendererMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private EntityRenderDispatcher entityRenderDispatcher;

    @Shadow
    protected abstract void renderArmWithItem(
            AbstractClientPlayer player, float partialTicks, float pitch, InteractionHand hand,
            float swingProgress, ItemStack stack, float equippedProgress,
            PoseStack poseStack, MultiBufferSource buffer, int combinedLight
    );

    private boolean mikuTwinBlades$isDualWieldingHand(LocalPlayer player, InteractionHand hand) {
        if (player == null) {
            return false;
        }
        ItemStack main = player.getMainHandItem();
        if (!(main.getItem() instanceof MikuTwinBladesItem)) {
            return false;
        }
        return hand == InteractionHand.MAIN_HAND || player.getOffhandItem().isEmpty();
    }

    @Inject(method = "applyItemArmTransform", at = @At("HEAD"), cancellable = true)
    private void mikuTwinBlades$applyReverseGripTransform(
            PoseStack poseStack, HumanoidArm arm, float equipProgress, CallbackInfo ci
    ) {
        LocalPlayer player = this.minecraft.player;
        if (player == null) {
            return;
        }
        InteractionHand hand = (arm == player.getMainArm()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (!mikuTwinBlades$isDualWieldingHand(player, hand)) {
            return;
        }
        MikuTwinAnimator.applyFirstPersonPose(poseStack, player, arm, equipProgress);
        ci.cancel();
    }

    @Inject(method = "applyItemArmAttackTransform", at = @At("HEAD"), cancellable = true)
    private void mikuTwinBlades$suppressVanillaChop(
            PoseStack poseStack, HumanoidArm arm, float swingProgress, CallbackInfo ci
    ) {
        LocalPlayer player = this.minecraft.player;
        if (player == null) {
            return;
        }
        InteractionHand hand = (arm == player.getMainArm()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (mikuTwinBlades$isDualWieldingHand(player, hand)) {
            ci.cancel();
        }
    }

    /** Automatically render the mirrored left short Tang-Dao in 1st-person right before BufferSource#endBatch()! */
    @Inject(
            method = "renderHandsWithItems",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;endBatch()V"
            )
    )
    private void mikuTwinBlades$renderAutoOffHandBlade(
            float partialTicks, PoseStack poseStack, MultiBufferSource.BufferSource buffer,
            LocalPlayer player, int combinedLight, CallbackInfo ci
    ) {
        if (player == null || player.isScoping()) {
            return;
        }
        ItemStack main = player.getMainHandItem();
        if (!(main.getItem() instanceof MikuTwinBladesItem) || !player.getOffhandItem().isEmpty()) {
            return;
        }
        float pitch = Mth.lerp(partialTicks, player.xRotO, player.getXRot());
        poseStack.pushPose();
        this.renderArmWithItem(
                player, partialTicks, pitch, InteractionHand.OFF_HAND,
                0.0F, main, 0.0F, poseStack, buffer, combinedLight
        );
        poseStack.popPose();
    }

    /**
     * Unified 1st-person hand + airborne-blade-hide gate (guaranteed zero Mixin ordering ambiguity!):
     * Always renders the player's animated reverse-grip hand (or open throwing/catching hand while airborne),
     * and suppresses ONLY the thrown blade model while it is spinning through midair!
     */
    @Redirect(
            method = "renderArmWithItem",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"
            )
    )
    private void mikuTwinBlades$renderHandAndGateBlade(
            ItemInHandRenderer instance, LivingEntity entity, ItemStack stack,
            ItemDisplayContext displayContext, boolean leftHand, PoseStack poseStack,
            MultiBufferSource buffer, int combinedLight
    ) {
        // Standard-Mixin replacement for MixinExtras @WrapWithCondition (not bundled with Forge 1.20.1).
        if (entity == null || stack == null || !(stack.getItem() instanceof MikuTwinBladesItem)) {
            instance.renderItem(entity, stack, displayContext, leftHand, poseStack, buffer, combinedLight);
            return;
        }
        boolean isLeftArm = (displayContext == ItemDisplayContext.FIRST_PERSON_LEFT_HAND);
        int armSign = isLeftArm ? -1 : 1;
        if (!entity.isInvisible() && entity instanceof AbstractClientPlayer player) {
            PlayerRenderer playerRenderer = (PlayerRenderer) this.entityRenderDispatcher.getRenderer(player);
            MikuTwinAnimator.isRenderingFirstPersonHand = true;
            try {
                poseStack.pushPose();
                MikuTwinAnimator.applyFirstPersonHandGripTransform(poseStack, armSign);
                if (isLeftArm) {
                    playerRenderer.renderLeftHand(poseStack, buffer, combinedLight, player);
                } else {
                    playerRenderer.renderRightHand(poseStack, buffer, combinedLight, player);
                }
                poseStack.popPose();
            } finally {
                MikuTwinAnimator.isRenderingFirstPersonHand = false;
            }
        }
        if (MikuTwinClientState.isBladeHiddenInHand(entity.getId(), isLeftArm)) {
            return;
        }
        // Orient ONLY the blade relative to fist (Right=Reverse Edge-In/Spine-Out, Left=Forward Edge-Out/Spine-In!)
        MikuTwinAnimator.applyFirstPersonBladeTransform(poseStack, isLeftArm);
        instance.renderItem(entity, stack, displayContext, leftHand, poseStack, buffer, combinedLight);
    }
}
