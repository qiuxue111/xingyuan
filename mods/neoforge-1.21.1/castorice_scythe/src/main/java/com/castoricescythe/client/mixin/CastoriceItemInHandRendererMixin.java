package com.castoricescythe.client.mixin;

import com.castoricescythe.client.CastoriceSlashAnimator;
import com.castoricescythe.core.CastoriceSwingState;
import com.castoricescythe.core.CastoriceSwingState.SwingSnapshot;
import com.castoricescythe.item.CastoriceScytheItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * First-person high-FPS scythe pose, 60fps charge twirl, fast/slow slashes,
 * calibrated 1st-person player hand gripping the scythe shaft, and wrist-decoupled 360° scythe spins!
 */
@Mixin(ItemInHandRenderer.class)
public abstract class CastoriceItemInHandRendererMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Final
    private EntityRenderDispatcher entityRenderDispatcher;

    @Inject(method = "applyItemArmTransform", at = @At("HEAD"), cancellable = true)
    private void castoriceScythe$applyFirstPersonTransform(
            PoseStack poseStack, HumanoidArm arm, float equipProgress, CallbackInfo ci
    ) {
        LocalPlayer player = this.minecraft.player;
        if (player == null) {
            return;
        }
        InteractionHand hand = (arm == player.getMainArm()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (!(player.getItemInHand(hand).getItem() instanceof CastoriceScytheItem)) {
            return;
        }

        int armSign = (arm == HumanoidArm.RIGHT) ? 1 : -1;
        boolean isOff = (hand == InteractionHand.OFF_HAND);
        SwingSnapshot snap = CastoriceSwingState.sampleActive(player.getId());
        boolean activeOnThisHand = snap != null && snap.offHand == isOff;
        boolean suppressEquip = activeOnThisHand || CastoriceSwingState.isActiveOrRecentlySwinging(player.getId()) || player.isUsingItem();

        float effectiveEquip = suppressEquip ? 0.0F : equipProgress;
        poseStack.translate(armSign * 0.52F, -0.38F + effectiveEquip * -0.6F, -0.72F);
        CastoriceSlashAnimator.applyFirstPersonIdleAndCharge(poseStack, player, armSign, activeOnThisHand);
        if (activeOnThisHand) {
            CastoriceSlashAnimator.checkAndSendDelayedSwingVfx(player);
            CastoriceSlashAnimator.applyFirstPersonSlash(poseStack, player.getId(), armSign, snap);
        }
        ci.cancel();
    }

    @Inject(method = "applyItemArmAttackTransform", at = @At("HEAD"), cancellable = true)
    private void castoriceScythe$suppressVanillaChop(
            PoseStack poseStack, HumanoidArm arm, float swingProgress, CallbackInfo ci
    ) {
        LocalPlayer player = this.minecraft.player;
        if (player == null) {
            return;
        }
        InteractionHand hand = (arm == player.getMainArm()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (player.getItemInHand(hand).getItem() instanceof CastoriceScytheItem) {
            ci.cancel();
        }
    }

    /**
     * Renders the player's actual 1st-person arm/hand gripping Castorice's scythe shaft (Hold-My-Items / Firefly Sword style),
     * then applies the wrist-decoupled 360° scythe spin right around the palm grip pivot immediately before renderItem!
     */
    @Inject(
            method = "renderArmWithItem",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"
            )
    )
    private void castoriceScythe$renderFirstPersonHandAndSpin(
            AbstractClientPlayer player,
            float partialTicks,
            float pitch,
            InteractionHand hand,
            float swingProgress,
            ItemStack stack,
            float equipProgress,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int combinedLight,
            CallbackInfo ci
    ) {
        if (stack == null || !(stack.getItem() instanceof CastoriceScytheItem)) {
            return;
        }
        HumanoidArm arm = (hand == InteractionHand.MAIN_HAND)
                ? player.getMainArm()
                : player.getMainArm().getOpposite();
        int armSign = (arm == HumanoidArm.RIGHT) ? 1 : -1;

        if (!player.isInvisible()
                && this.entityRenderDispatcher.getRenderer(player) instanceof PlayerRenderer playerRenderer) {
            poseStack.pushPose();
            CastoriceSlashAnimator.applyFirstPersonHandGripTransform(poseStack, armSign);
            CastoriceSlashAnimator.isRenderingFirstPersonHand = true;
            try {
                if (arm == HumanoidArm.RIGHT) {
                    playerRenderer.renderRightHand(poseStack, buffer, combinedLight, player);
                } else {
                    playerRenderer.renderLeftHand(poseStack, buffer, combinedLight, player);
                }
            } finally {
                CastoriceSlashAnimator.isRenderingFirstPersonHand = false;
            }
            poseStack.popPose();
        }

        // Apply wrist-decoupled 360° scythe spin around the player's palm grip pivot before renderItem!
        // (ItemInHandRenderer#renderArmWithItem always pops poseStack immediately after renderItem.)
        CastoriceSlashAnimator.applyFirstPersonExtraScytheSpin(poseStack, armSign);
    }
}
