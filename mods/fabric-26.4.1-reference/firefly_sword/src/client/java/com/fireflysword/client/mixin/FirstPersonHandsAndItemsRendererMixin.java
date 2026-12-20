package com.fireflysword.client.mixin;

import com.fireflysword.FireflySwordItem;
import com.fireflysword.client.FireflyComboState;
import com.fireflysword.client.FireflyComboState.SwingSnapshot;
import com.fireflysword.client.FireflySlashAnimator;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * First-person Firefly Sword renderer (v1.4.0):
 *  1) Drives high-FPS real-time fast/slow edge-aligned slashes inside applyItemArmTransform
 *  2) Renders the player's actual 1st-person skin arm gripping the sword hilt (Hold-My-Items style!)
 *  3) Triggers delayed 3D crescent VFX right at the cut-launch frame!
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonHandsAndItemsRendererMixin {
	@Shadow
	@Final
	private Minecraft minecraft;

	@Shadow
	private void submitPlayerHand(
			PoseStack poseStack,
			SubmitNodeCollector collector,
			int light,
			HumanoidArm arm,
			PlayerRenderState playerRenderState) {
		throw new AssertionError();
	}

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
		SwingSnapshot snap = FireflyComboState.sampleActive(player.getId());
		boolean activeOnThisHand = snap != null && snap.hand == hand;
		boolean suppressEquip = activeOnThisHand || FireflyComboState.isActiveOrRecentlySwinging(player.getId());

		float effectiveEquip = suppressEquip ? 0.0F : equipProgress;
		// Raised rest position (-0.34 vs vanilla -0.52) so hand gripping the true dark handle + sculpted crossguard stay cleanly framed!
		poseStack.translate((float) armSign * 0.50F, -0.34F + effectiveEquip * -0.6F, -0.70F);
		FireflySlashAnimator.applyFirstPersonIdleAndSway(poseStack, player, armSign, activeOnThisHand);
		if (activeOnThisHand) {
			FireflySlashAnimator.checkAndSpawnDelayedVfx(player, snap);
			FireflySlashAnimator.applyFirstPersonSlash(poseStack, player.getId(), armSign, snap);
		}
		ci.cancel();
	}

	@Inject(method = "applyItemSwingAnimation", at = @At("HEAD"), cancellable = true)
	private void fireflySword$suppressVanillaChop(
			InteractionHand hand,
			float swingProgress,
			PoseStack poseStack,
			LivingEntity.SwingDescription swingDescription,
			int armSign,
			HumanoidArm arm,
			CallbackInfo ci) {
		LocalPlayer player = this.minecraft.player;
		if (player == null) {
			return;
		}
		if (player.getItemInHand(hand).getItem() instanceof FireflySwordItem) {
			ci.cancel();
		}
	}

	/**
	 * Renders the player's actual 1st-person hand/forearm gripping the sword handle inside the
	 * exact same PoseStack as the Firefly Sword so the hand stays locked to the hilt during every swing!
	 */
	@Inject(
			method = "submitArmWithItem",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V",
					ordinal = 1
			)
	)
	private void fireflySword$renderFirstPersonHandOnHilt(
			PlayerRenderState playerRenderState,
			FirstPersonHandsAndItemsRenderState handsState,
			float tickDelta,
			float xRot,
			InteractionHand hand,
			float swingProgress,
			ItemStack stack,
			float equipProgress,
			PoseStack poseStack,
			SubmitNodeCollector collector,
			int light,
			CallbackInfo ci) {
		if (stack == null || !(stack.getItem() instanceof FireflySwordItem)) {
			return;
		}
		if (playerRenderState.avatarRenderState == null || playerRenderState.avatarRenderState.isInvisible) {
			return;
		}
		HumanoidArm arm = (hand == InteractionHand.MAIN_HAND)
				? playerRenderState.avatarRenderState.mainArm
				: playerRenderState.avatarRenderState.mainArm.getOpposite();
		int armSign = (arm == HumanoidArm.RIGHT) ? 1 : -1;

		poseStack.pushPose();
		FireflySlashAnimator.applyFirstPersonHandGripTransform(poseStack, armSign);
		this.submitPlayerHand(poseStack, collector, light, arm, playerRenderState);
		poseStack.popPose();
	}
}
