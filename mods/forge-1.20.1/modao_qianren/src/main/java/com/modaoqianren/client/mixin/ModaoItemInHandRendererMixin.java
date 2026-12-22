package com.modaoqianren.client.mixin;

import com.modaoqianren.client.ModaoSlashAnimator;
import com.modaoqianren.core.ModaoClientState;
import com.modaoqianren.core.ModaoSwingState;
import com.modaoqianren.core.ModaoSwingState.ActionSnapshot;
import com.modaoqianren.item.ModaoQianrenItem;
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
 * Full 1st-person Tang-dao pose, spring sway, 3-hit slash combo, charge/channel stance,
 * Iai draw/sheathing animation, and calibrated player hand-on-hilt rendering!
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ModaoItemInHandRendererMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Final
    private EntityRenderDispatcher entityRenderDispatcher;

    @Inject(method = "applyItemArmTransform", at = @At("HEAD"), cancellable = true)
    private void modaoQianren$applyFirstPersonTransform(
            PoseStack poseStack, HumanoidArm arm, float equipProgress, CallbackInfo ci
    ) {
        LocalPlayer player = this.minecraft.player;
        if (player == null) {
            return;
        }
        InteractionHand hand = (arm == player.getMainArm()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (!(player.getItemInHand(hand).getItem() instanceof ModaoQianrenItem)) {
            return;
        }

        int armSign = (arm == HumanoidArm.RIGHT) ? 1 : -1;
        boolean isOff = (hand == InteractionHand.OFF_HAND);
        ActionSnapshot snap = ModaoSwingState.sampleActive(player.getId());
        boolean activeOnThisHand = snap != null && snap.offHand == isOff;
        boolean suppressEquip = activeOnThisHand
                || ModaoSwingState.isActiveOrRecent(player.getId())
                || player.isUsingItem()
                || ModaoClientState.getBladeState(player.getId()) != ModaoClientState.STATE_FULL;

        float effectiveEquip = suppressEquip ? 0.0F : equipProgress;
        poseStack.translate(armSign * 0.50F, -0.34F + effectiveEquip * -0.60F, -0.70F);
        ModaoSlashAnimator.applyFirstPersonPose(poseStack, player, armSign, activeOnThisHand, snap);
        ci.cancel();
    }

    @Inject(method = "applyItemArmAttackTransform", at = @At("HEAD"), cancellable = true)
    private void modaoQianren$suppressVanillaChop(
            PoseStack poseStack, HumanoidArm arm, float swingProgress, CallbackInfo ci
    ) {
        LocalPlayer player = this.minecraft.player;
        if (player == null) {
            return;
        }
        InteractionHand hand = (arm == player.getMainArm()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (player.getItemInHand(hand).getItem() instanceof ModaoQianrenItem) {
            ci.cancel();
        }
    }

    /** Render the player's actual 1st-person hand gripping the parallel-band black Tang-dao handle. */
    @Inject(
            method = "renderArmWithItem",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"
            )
    )
    private void modaoQianren$renderHandOnHilt(
            AbstractClientPlayer player, float partialTicks, float pitch, InteractionHand hand,
            float swingProgress, ItemStack stack, float equippedProgress, PoseStack poseStack,
            MultiBufferSource buffer, int combinedLight, CallbackInfo ci
    ) {
        if (player.isInvisible() || !(stack.getItem() instanceof ModaoQianrenItem)) {
            return;
        }
        HumanoidArm arm = (hand == InteractionHand.MAIN_HAND) ? player.getMainArm() : player.getMainArm().getOpposite();
        int armSign = (arm == HumanoidArm.RIGHT) ? 1 : -1;

        PlayerRenderer playerRenderer = (PlayerRenderer) this.entityRenderDispatcher.getRenderer(player);
        ModaoSlashAnimator.isRenderingFirstPersonHand = true;
        try {
            poseStack.pushPose();
            ModaoSlashAnimator.applyFirstPersonHandGripTransform(poseStack, armSign);
            if (arm == HumanoidArm.RIGHT) {
                playerRenderer.renderRightHand(poseStack, buffer, combinedLight, player);
            } else {
                playerRenderer.renderLeftHand(poseStack, buffer, combinedLight, player);
            }
            poseStack.popPose();
        } finally {
            ModaoSlashAnimator.isRenderingFirstPersonHand = false;
        }
    }
}
