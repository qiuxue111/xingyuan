package com.fireflysword.client.mixin;

import com.fireflysword.client.renderer.FireflyBloomVertexConsumer;
import com.fireflysword.client.renderer.FireflyIrisCompat;
import com.fireflysword.client.renderer.FireflyRenderTypes;
import com.fireflysword.item.FireflySwordItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Pass-2 Iris HDR additive bloom overlay on ItemRenderer#render for Firefly's Sword (all 3 tiers):
 * keeps Pass-1 100% solid opaque (zero grass/sky bleed-through) while radiating blazing emerald plasma
 * bloom under ComplementaryReimagined / Iris shaders day & night!
 */
@Mixin(ItemRenderer.class)
public abstract class FireflyItemRendererMixin {
	@Shadow
	public abstract void renderModelLists(
			BakedModel model, ItemStack stack, int combinedLight, int combinedOverlay,
			PoseStack poseStack, VertexConsumer buffer
	);

	@Unique
	private static final ThreadLocal<FireflyBloomVertexConsumer> FIREFLY_BLOOM_VC =
			ThreadLocal.withInitial(FireflyBloomVertexConsumer::new);

	@Unique
	private static final ThreadLocal<Boolean> FIREFLY_CAPTURE_BLOOM = ThreadLocal.withInitial(() -> Boolean.FALSE);

	@Unique
	private static final ThreadLocal<List<BakedModel>> FIREFLY_BLOOM_MODELS =
			ThreadLocal.withInitial(() -> new ArrayList<>(4));

	@Inject(
			method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
			at = @At("HEAD")
	)
	private void fireflySword$beginBloomCapture(
			ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
			PoseStack poseStack, MultiBufferSource buffer, int combinedLight, int combinedOverlay, BakedModel model,
			CallbackInfo ci
	) {
		if (stack != null && !stack.isEmpty()
				&& stack.getItem() instanceof FireflySwordItem
				&& displayContext != ItemDisplayContext.GUI
				&& FireflyIrisCompat.shouldEmitShaderBloom()) {
			FIREFLY_CAPTURE_BLOOM.set(Boolean.TRUE);
			FIREFLY_BLOOM_MODELS.get().clear();
		}
	}

	@Redirect(
			method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/renderer/entity/ItemRenderer;renderModelLists(Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/item/ItemStack;IILcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"
			)
	)
	private void fireflySword$captureAndBrighten(
			ItemRenderer self, BakedModel subModel, ItemStack stack, int combinedLight, int combinedOverlay,
			PoseStack poseStack, VertexConsumer buffer
	) {
		// Forge 1.20.1 ships Mixin 0.8.5, whose generated @ModifyArgs helper class fails to load
		// under ModLauncher (NoClassDefFoundError: org/spongepowered/asm/synthetic/args/Args$1).
		// An @Redirect on the same call site is a direct, runtime-safe equivalent.
		int light = combinedLight;
		if (stack != null && !stack.isEmpty() && stack.getItem() instanceof FireflySwordItem) {
			light = LightTexture.FULL_BRIGHT;
			if (Boolean.TRUE.equals(FIREFLY_CAPTURE_BLOOM.get())) {
				if (subModel != null) {
					FIREFLY_BLOOM_MODELS.get().add(subModel);
				}
			}
		}
		self.renderModelLists(subModel, stack, light, combinedOverlay, poseStack, buffer);
	}

	@Inject(
			method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
			at = @At(
					value = "INVOKE",
					target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V",
					shift = At.Shift.BEFORE
			)
	)
	private void fireflySword$emitIrisBloom(
			ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
			PoseStack poseStack, MultiBufferSource buffer, int combinedLight, int combinedOverlay, BakedModel model,
			CallbackInfo ci
	) {
		if (!Boolean.TRUE.equals(FIREFLY_CAPTURE_BLOOM.get())) {
			return;
		}
		FIREFLY_CAPTURE_BLOOM.set(Boolean.FALSE);
		List<BakedModel> subModels = FIREFLY_BLOOM_MODELS.get();
		if (subModels.isEmpty() || stack == null || stack.isEmpty() || !(stack.getItem() instanceof FireflySwordItem)) {
			subModels.clear();
			return;
		}
		FireflyBloomVertexConsumer bloomWrapper = FIREFLY_BLOOM_VC.get();
		for (int i = 0; i < subModels.size(); i++) {
			BakedModel subModel = subModels.get(i);
			boolean isBlade = false;
			for (RenderType rt : subModel.getRenderTypes(stack, true)) {
				if (rt == FireflyRenderTypes.ITEM_EMISSIVE_BLADE) {
					isBlade = true;
					break;
				}
			}
			// Hilt: crisp SAM ivory/teal self-glow; Plasma Blade: blazing emerald HDR bloom halo!
			float boost = isBlade ? 2.80F : 1.15F;
			VertexConsumer targetVc = buffer.getBuffer(
					isBlade ? FireflyRenderTypes.ITEM_BLOOM_NOCULL : FireflyRenderTypes.ITEM_BLOOM_CULL
			);
			float rem = boost;
			while (rem > 0.001F) {
				float stepAlpha = Math.min(1.0F, rem);
				rem -= stepAlpha;
				this.renderModelLists(
						subModel, stack, LightTexture.FULL_BRIGHT, combinedOverlay, poseStack,
						bloomWrapper.reset(targetVc, 1.0F, stepAlpha)
				);
			}
		}
		subModels.clear();
	}

	@Inject(
			method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
			at = @At("RETURN")
	)
	private void fireflySword$cleanupBloomCapture(
			ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
			PoseStack poseStack, MultiBufferSource buffer, int combinedLight, int combinedOverlay, BakedModel model,
			CallbackInfo ci
	) {
		if (Boolean.TRUE.equals(FIREFLY_CAPTURE_BLOOM.get())) {
			FIREFLY_CAPTURE_BLOOM.set(Boolean.FALSE);
			FIREFLY_BLOOM_MODELS.get().clear();
		}
	}
}
