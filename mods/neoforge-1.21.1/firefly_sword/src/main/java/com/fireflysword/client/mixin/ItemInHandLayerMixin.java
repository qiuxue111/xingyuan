package com.fireflysword.client.mixin;

import com.fireflysword.client.FireflySlashAnimator;
import com.fireflysword.core.FireflySwingState;
import com.fireflysword.core.FireflySwingState.SwingSnapshot;
import com.fireflysword.item.FireflySwordItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Aligns the 3rd-person held Firefly Sword's sharp edge into the cutting plane (yields cleanly if YSM is active).
 */
@Mixin(ItemInHandLayer.class)
public abstract class ItemInHandLayerMixin {
	@Inject(
			method = "renderArmWithItem",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"
			)
	)
	private void fireflySword$alignThirdPersonSharpEdge(
			LivingEntity entity,
			ItemStack stack,
			ItemDisplayContext displayContext,
			HumanoidArm arm,
			PoseStack poseStack,
			MultiBufferSource buffer,
			int packedLight,
			CallbackInfo ci) {
		if (stack == null || !(stack.getItem() instanceof FireflySwordItem)) {
			return;
		}
		// ItemInHandLayer executes ONLY when Vanilla HumanoidModel / PlayerRenderer renders the entity
		// (when YSM renders a player, YSM cancels RenderPlayerEvent.Pre so ItemInHandLayer is naturally skipped).
		SwingSnapshot snap = FireflySwingState.sampleActive(entity.getId());
		SwingSnapshot activeForThisArm = null;
		if (snap != null) {
			HumanoidArm swingArm = snap.offHand ? entity.getMainArm().getOpposite() : entity.getMainArm();
			if (swingArm == arm) {
				activeForThisArm = snap;
			}
		}
		FireflySlashAnimator.applyThirdPersonItemTransform(poseStack, arm, activeForThisArm);
	}
}
