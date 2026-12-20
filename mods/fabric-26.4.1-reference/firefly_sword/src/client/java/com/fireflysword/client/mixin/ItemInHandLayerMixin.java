package com.fireflysword.client.mixin;

import com.fireflysword.FireflySwordItem;
import com.fireflysword.client.FireflyComboState;
import com.fireflysword.client.FireflyComboState.SwingSnapshot;
import com.fireflysword.client.FireflySlashAnimator;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Turns the held Firefly Sword blade around its long axis (Axis.YP) during 3rd-person slashes
 * so the SHARP CUTTING EDGE leads the swing velocity instead of slapping with the flat broad side!
 */
@Mixin(ItemInHandLayer.class)
public abstract class ItemInHandLayerMixin<S extends ArmedEntityRenderState> {
	@Inject(
			method = "submitArmWithItem",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"
			)
	)
	private void fireflySword$alignThirdPersonSharpEdge(
			S state,
			ItemStackRenderState itemState,
			ItemStack stack,
			HumanoidArm arm,
			PoseStack poseStack,
			SubmitNodeCollector collector,
			int light,
			CallbackInfo ci) {
		if (stack == null || !(stack.getItem() instanceof FireflySwordItem)) {
			return;
		}
		SwingSnapshot activeForThisArm = null;
		if (state instanceof AvatarRenderState avatarState) {
			SwingSnapshot snap = FireflyComboState.sampleActive(avatarState.id);
			if (snap != null && snap.hand.asArm(state.mainArm) == arm) {
				activeForThisArm = snap;
			}
		}
		FireflySlashAnimator.applyThirdPersonItemTransform(poseStack, arm, activeForThisArm);
	}
}
