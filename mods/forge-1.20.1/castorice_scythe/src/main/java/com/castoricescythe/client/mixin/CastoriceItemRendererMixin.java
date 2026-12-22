package com.castoricescythe.client.mixin;

import com.castoricescythe.client.CastoriceSlashAnimator;
import com.castoricescythe.client.renderer.CastoriceBloomVertexConsumer;
import com.castoricescythe.client.renderer.CastoriceIrisCompat;
import com.castoricescythe.client.renderer.CastoriceRenderTypes;
import com.castoricescythe.core.CastoriceSwingState;
import com.castoricescythe.core.CastoriceSwingState.SwingSnapshot;
import com.castoricescythe.item.CastoricePolluxScytheItem;
import com.castoricescythe.item.CastoriceScytheItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Universal 3rd-person scythe grip & blade-first attack orientation hook on ItemRenderer#renderStatic,
 * PLUS Pass-2 Iris HDR additive bloom overlay on ItemRenderer#render so Castorice's Scythe stays 100% solid
 * opaque (zero grass bleed-through) while radiating vivid amethyst bloom under Complementary/Iris shaders!
 */
@Mixin(ItemRenderer.class)
public abstract class CastoriceItemRendererMixin {
    @Shadow
    public abstract void renderModelLists(
            BakedModel model, ItemStack stack, int combinedLight, int combinedOverlay,
            PoseStack poseStack, VertexConsumer buffer
    );

    @Unique
    private static final ThreadLocal<Deque<Boolean>> CASTORICE_PUSH_STACK = ThreadLocal.withInitial(ArrayDeque::new);

    @Unique
    private static final ThreadLocal<CastoriceBloomVertexConsumer> CASTORICE_BLOOM_VC =
            ThreadLocal.withInitial(CastoriceBloomVertexConsumer::new);

    @Unique
    private static final ThreadLocal<Boolean> CASTORICE_CAPTURE_BLOOM = ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Unique
    private static final ThreadLocal<List<BakedModel>> CASTORICE_BLOOM_MODELS =
            ThreadLocal.withInitial(() -> new ArrayList<>(4));

    @Inject(
            method = "renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V",
            at = @At("HEAD")
    )
    private void castoriceScythe$preThirdPersonRender(
            LivingEntity entity, ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, Level level, int combinedLight, int combinedOverlay, int seed,
            CallbackInfo ci
    ) {
        boolean shouldTransform = entity != null
                && stack != null
                && !stack.isEmpty()
                && stack.getItem() instanceof CastoriceScytheItem
                && (displayContext == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                    || displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND);

        Deque<Boolean> stackFlag = CASTORICE_PUSH_STACK.get();
        if (!shouldTransform) {
            stackFlag.push(Boolean.FALSE);
            return;
        }

        HumanoidArm arm = (displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND)
                ? HumanoidArm.LEFT
                : HumanoidArm.RIGHT;
        boolean vanillaPosed = CastoriceSlashAnimator.wasVanillaHumanoidPosedRecently(entity.getId());

        SwingSnapshot snap = CastoriceSwingState.sampleActive(entity.getId());
        SwingSnapshot activeForArm = null;
        if (snap != null) {
            HumanoidArm swingArm = snap.offHand ? entity.getMainArm().getOpposite() : entity.getMainArm();
            if (swingArm == arm) {
                activeForArm = snap;
            }
        }
        boolean charging = entity.isUsingItem()
                && entity.getUseItem().getItem() instanceof CastoricePolluxScytheItem
                && ((entity.getUsedItemHand() == net.minecraft.world.InteractionHand.MAIN_HAND)
                    ? (arm == entity.getMainArm())
                    : (arm == entity.getMainArm().getOpposite()));
        float chargeFrac = charging ? Mth.clamp(entity.getTicksUsingItem() / 12.0F, 0.0F, 1.0F) : 0.0F;

        // If YSM is rendering this player and they are purely idle, leave our Blockbench-calibrated display pose untouched!
        if (!vanillaPosed && activeForArm == null && !charging) {
            stackFlag.push(Boolean.FALSE);
            return;
        }

        poseStack.pushPose();
        CastoriceSlashAnimator.applyThirdPersonItemTransform(poseStack, entity.getId(), arm, vanillaPosed, charging, chargeFrac, activeForArm);
        stackFlag.push(Boolean.TRUE);
    }

    @Inject(
            method = "renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V",
            at = @At("RETURN")
    )
    private void castoriceScythe$postThirdPersonRender(
            LivingEntity entity, ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, Level level, int combinedLight, int combinedOverlay, int seed,
            CallbackInfo ci
    ) {
        Deque<Boolean> stackFlag = CASTORICE_PUSH_STACK.get();
        if (!stackFlag.isEmpty() && Boolean.TRUE.equals(stackFlag.pop())) {
            poseStack.popPose();
        }
    }

    @Inject(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At("HEAD")
    )
    private void castoriceScythe$beginBloomCapture(
            ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, int combinedLight, int combinedOverlay, BakedModel model,
            CallbackInfo ci
    ) {
        if (stack != null && !stack.isEmpty()
                && stack.getItem() instanceof CastoriceScytheItem
                && displayContext != ItemDisplayContext.GUI
                && CastoriceIrisCompat.shouldEmitShaderBloom()) {
            CASTORICE_CAPTURE_BLOOM.set(Boolean.TRUE);
            CASTORICE_BLOOM_MODELS.get().clear();
        }
    }

    @Redirect(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/ItemRenderer;renderModelLists(Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/item/ItemStack;IILcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"
            )
    )
    private void castoriceScythe$captureAndBrighten(
            ItemRenderer self, BakedModel subModel, ItemStack stack, int combinedLight, int combinedOverlay,
            PoseStack poseStack, VertexConsumer buffer
    ) {
        // Forge 1.20.1 ships Mixin 0.8.5, whose generated @ModifyArgs helper class fails to load
        // under ModLauncher (NoClassDefFoundError: org/spongepowered/asm/synthetic/args/Args$1).
        // An @Redirect on the same call site is a direct, runtime-safe equivalent.
        // NOTE: for an instance-method call site Mixin requires the target instance as the FIRST
        // handler parameter (ItemRenderer self), followed by the original call arguments.
        int light = combinedLight;
        if (stack != null && !stack.isEmpty() && stack.getItem() instanceof CastoriceScytheItem) {
            light = LightTexture.FULL_BRIGHT;
            if (Boolean.TRUE.equals(CASTORICE_CAPTURE_BLOOM.get())) {
                if (subModel != null) {
                    CASTORICE_BLOOM_MODELS.get().add(subModel);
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
    private void castoriceScythe$emitIrisBloom(
            ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, int combinedLight, int combinedOverlay, BakedModel model,
            CallbackInfo ci
    ) {
        if (!Boolean.TRUE.equals(CASTORICE_CAPTURE_BLOOM.get())) {
            return;
        }
        CASTORICE_CAPTURE_BLOOM.set(Boolean.FALSE);
        List<BakedModel> subModels = CASTORICE_BLOOM_MODELS.get();
        if (subModels.isEmpty() || stack == null || stack.isEmpty() || !(stack.getItem() instanceof CastoriceScytheItem)) {
            subModels.clear();
            return;
        }
        CastoriceBloomVertexConsumer bloomWrapper = CASTORICE_BLOOM_VC.get();
        for (int i = 0; i < subModels.size(); i++) {
            BakedModel subModel = subModels.get(i);
            boolean isBlade = false;
            for (RenderType rt : subModel.getRenderTypes(stack, true)) {
                if (rt == CastoriceRenderTypes.ITEM_EMISSIVE_BLADE) {
                    isBlade = true;
                    break;
                }
            }
            // Body: sculptural amethyst/ivory self-glow; Crescent Blade: blazing violet HDR bloom halo!
            float boost = isBlade ? 2.65F : 1.25F;
            VertexConsumer targetVc = buffer.getBuffer(
                    isBlade ? CastoriceRenderTypes.ITEM_BLOOM_NOCULL : CastoriceRenderTypes.ITEM_BLOOM_CULL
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
    private void castoriceScythe$cleanupBloomCapture(
            ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, int combinedLight, int combinedOverlay, BakedModel model,
            CallbackInfo ci
    ) {
        if (Boolean.TRUE.equals(CASTORICE_CAPTURE_BLOOM.get())) {
            CASTORICE_CAPTURE_BLOOM.set(Boolean.FALSE);
            CASTORICE_BLOOM_MODELS.get().clear();
        }
    }
}
