package com.fireflysword.client.mixin;

import com.fireflysword.client.FireflySlashAnimator;
import com.fireflysword.core.FireflySwingState;
import com.fireflysword.core.FireflySwingState.SwingSnapshot;
import com.fireflysword.item.FireflySwordItem;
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
 * MC 1.21.1 1st-person renderer mixin:
 *  - High-FPS real-time fast/slow edge-aligned slashes + Hold-My-Items spring sway
 *  - Renders the player's actual 1st-person skin arm gripping grip_shaft_main
 *  - Triggers delayed cut-launch 3D crescent VFX
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {
	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	@Final
	private EntityRenderDispatcher entityRenderDispatcher;

	@Inject(method = "applyItemArmTransform", at = @At("HEAD"), cancellable = true)
	private void fireflySword$highFpsTransformAndSlash(
			PoseStack poseStack,
			HumanoidArm arm,
			float equipProgress,
			CallbackInfo ci) {
		LocalPlayer player = this.minecraft.player;
		if (player == null) {
			return;
		}
		InteractionHand hand = (arm == player.getMainArm()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
		if (!(player.getItemInHand(hand).getItem() instanceof FireflySwordItem)) {
			return;
		}

		int armSign = (arm == HumanoidArm.RIGHT) ? 1 : -1;
		boolean isOff = (hand == InteractionHand.OFF_HAND);
		SwingSnapshot snap = FireflySwingState.sampleActive(player.getId());
		boolean activeOnThisHand = snap != null && snap.offHand == isOff;
		boolean suppressEquip = activeOnThisHand || FireflySwingState.isActiveOrRecentlySwinging(player.getId());

		float effectiveEquip = suppressEquip ? 0.0F : equipProgress;
		poseStack.translate((float) armSign * 0.50F, -0.34F + effectiveEquip * -0.6F, -0.70F);
		FireflySlashAnimator.applyFirstPersonIdleAndSway(poseStack, player, armSign, activeOnThisHand);
		if (activeOnThisHand) {
			FireflySlashAnimator.checkAndSpawnDelayedVfx(player, snap);
			FireflySlashAnimator.applyFirstPersonSlash(poseStack, player.getId(), armSign, snap);
		}
		ci.cancel();
	}

	@Inject(method = "applyItemArmAttackTransform", at = @At("HEAD"), cancellable = true)
	private void fireflySword$suppressVanillaChop(
			PoseStack poseStack,
			HumanoidArm arm,
			float swingProgress,
			CallbackInfo ci) {
		LocalPlayer player = this.minecraft.player;
		if (player == null) {
			return;
		}
		InteractionHand hand = (arm == player.getMainArm()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
		if (player.getItemInHand(hand).getItem() instanceof FireflySwordItem) {
			ci.cancel();
		}
	}

	@Inject(
			method = "renderArmWithItem",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"
			)
	)
	private void fireflySword$renderFirstPersonHandOnHilt(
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
			CallbackInfo ci) {
		if (stack == null || !(stack.getItem() instanceof FireflySwordItem) || player.isInvisible()) {
			return;
		}
		HumanoidArm arm = (hand == InteractionHand.MAIN_HAND)
				? player.getMainArm()
				: player.getMainArm().getOpposite();
		int armSign = (arm == HumanoidArm.RIGHT) ? 1 : -1;

		if (this.entityRenderDispatcher.getRenderer(player) instanceof PlayerRenderer playerRenderer) {
			poseStack.pushPose();
			FireflySlashAnimator.applyFirstPersonHandGripTransform(poseStack, armSign);
			FireflySlashAnimator.isRenderingFirstPersonHand = true;
			try {
				if (arm == HumanoidArm.RIGHT) {
					playerRenderer.renderRightHand(poseStack, buffer, combinedLight, player);
				} else {
					playerRenderer.renderLeftHand(poseStack, buffer, combinedLight, player);
				}
			} finally {
				FireflySlashAnimator.isRenderingFirstPersonHand = false;
			}
			poseStack.popPose();
		}
	}
}
