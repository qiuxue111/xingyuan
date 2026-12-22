package com.cyrenebow.client.mixin;

import com.cyrenebow.client.renderer.CyreneBowDrawRenderer;
import com.cyrenebow.client.renderer.CyreneIrisCompat;
import com.cyrenebow.client.renderer.CyreneRenderTypes;
import com.cyrenebow.client.renderer.SoftEmissiveVertexConsumer;
import com.cyrenebow.item.CyreneBowOriginItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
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
 * Hooks ItemRenderer for Cyrene's Bow across 1st-person, 3rd-person Vanilla, 3rd-person YSM 2.6.5, ground & frames:
 * 1) 3rd-person-only smooth charge enlargement around hand grip (1st-person stays clean and unobstructed!).
 * 2) Pass-1 solid opaque base (HAND_CUTOUT / ENTITIES_CUTOUT, zero grass/sky bleed-through!) at FULL_BRIGHT.
 * 3) Pass-2 Iris HDR additive bloom overlay (gbuffers_spidereyes + SRC_ALPHA, ONE + POLYGON_OFFSET_LAYERING)
 *    when an Iris shaderpack is active, delivering true luminous glow + Complementary bloom halo day & night!
 * 4) Live animated bowstring pull & nocked crystal/golden arrow in [0..1] OBJ space.
 */
@Mixin(ItemRenderer.class)
public abstract class CyreneItemRendererMixin {
    @Shadow
    public abstract void renderModelLists(
            BakedModel model, ItemStack stack, int combinedLight, int combinedOverlay,
            PoseStack poseStack, VertexConsumer buffer
    );

    @Unique
    private static final ThreadLocal<List<LivingEntity>> CYRENE_ENTITY_STACK = ThreadLocal.withInitial(ArrayList::new);

    @Unique
    private static final ThreadLocal<Deque<Boolean>> CYRENE_SCALE_PUSH_STACK = ThreadLocal.withInitial(ArrayDeque::new);

    @Unique
    private static final ThreadLocal<SoftEmissiveVertexConsumer> CYRENE_SOFT_EMISSIVE_VC =
            ThreadLocal.withInitial(SoftEmissiveVertexConsumer::new);

    @Unique
    private static final ThreadLocal<Boolean> CYRENE_CAPTURE_BLOOM = ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Unique
    private static final ThreadLocal<List<BakedModel>> CYRENE_BLOOM_MODELS =
            ThreadLocal.withInitial(() -> new ArrayList<>(4));

    @Inject(
            method = "renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V",
            at = @At("HEAD")
    )
    private void cyreneBow$pushEntity(
            LivingEntity entity, ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, Level level, int combinedLight, int combinedOverlay, int seed,
            CallbackInfo ci
    ) {
        CYRENE_ENTITY_STACK.get().add(entity);
        boolean pushedScale = false;
        if (entity != null
                && stack != null
                && !stack.isEmpty()
                && stack.getItem() instanceof CyreneBowOriginItem bow
                && (displayContext == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                    || displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND)) {
            float chargeScale = CyreneBowDrawRenderer.sampleThirdPersonChargeScale(entity, stack, bow);
            if (chargeScale > 1.001F) {
                poseStack.pushPose();
                poseStack.scale(chargeScale, chargeScale, chargeScale);
                pushedScale = true;
            }
        }
        CYRENE_SCALE_PUSH_STACK.get().push(pushedScale);
    }

    @Inject(
            method = "renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V",
            at = @At("RETURN")
    )
    private void cyreneBow$popEntity(
            LivingEntity entity, ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, Level level, int combinedLight, int combinedOverlay, int seed,
            CallbackInfo ci
    ) {
        Deque<Boolean> scaleStack = CYRENE_SCALE_PUSH_STACK.get();
        if (!scaleStack.isEmpty() && Boolean.TRUE.equals(scaleStack.pop())) {
            poseStack.popPose();
        }
        List<LivingEntity> list = CYRENE_ENTITY_STACK.get();
        if (!list.isEmpty()) {
            list.remove(list.size() - 1);
        }
    }

    @Inject(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At("HEAD")
    )
    private void cyreneBow$beginBloomCapture(
            ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, int combinedLight, int combinedOverlay, BakedModel model,
            CallbackInfo ci
    ) {
        if (stack != null && !stack.isEmpty()
                && stack.getItem() instanceof CyreneBowOriginItem
                && displayContext != ItemDisplayContext.GUI
                && CyreneIrisCompat.shouldEmitShaderBloom()) {
            CYRENE_CAPTURE_BLOOM.set(Boolean.TRUE);
            CYRENE_BLOOM_MODELS.get().clear();
        }
    }

    /**
     * Forces LightTexture.FULL_BRIGHT on Pass-1 solid opaque parts and records each resolved child BakedModel
     * (post-SeparateTransforms & CompositeModel) for Pass-2 Iris HDR additive bloom.
     *
     * Forge 1.20.1 ships Mixin 0.8.5, whose generated @ModifyArgs helper class fails to load under
     * ModLauncher (NoClassDefFoundError: org/spongepowered/asm/synthetic/args/Args$1). An @Redirect on the
     * same call site is a direct, runtime-safe equivalent (mirrors the fixed Firefly reference mixin).
     */
    @Redirect(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/entity/ItemRenderer;renderModelLists(Lnet/minecraft/client/resources/model/BakedModel;Lnet/minecraft/world/item/ItemStack;IILcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"
            )
    )
    private void cyreneBow$applyFullEmissive100(
            ItemRenderer self, BakedModel subModel, ItemStack stack, int combinedLight, int combinedOverlay,
            PoseStack poseStack, VertexConsumer buffer
    ) {
        int light = combinedLight;
        if (stack != null && !stack.isEmpty() && stack.getItem() instanceof CyreneBowOriginItem) {
            light = LightTexture.FULL_BRIGHT;
            if (Boolean.TRUE.equals(CYRENE_CAPTURE_BLOOM.get())) {
                if (subModel != null) {
                    CYRENE_BLOOM_MODELS.get().add(subModel);
                }
            }
        }
        // @Redirect on an instance method call requires the target instance as the first handler argument.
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
    private void cyreneBow$renderBowOverlay(
            ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, int combinedLight, int combinedOverlay, BakedModel model,
            CallbackInfo ci
    ) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof CyreneBowOriginItem bow)) {
            return;
        }

        // Pass-2 Iris HDR additive self-emissive bloom overlay (solid opaque depth/mask already locked by Pass 1!)
        if (Boolean.TRUE.equals(CYRENE_CAPTURE_BLOOM.get())) {
            CYRENE_CAPTURE_BLOOM.set(Boolean.FALSE);
            List<BakedModel> subModels = CYRENE_BLOOM_MODELS.get();
            if (!subModels.isEmpty()) {
                boolean isSkin = bow.isSkinAppearance();
                SoftEmissiveVertexConsumer bloomWrapper = CYRENE_SOFT_EMISSIVE_VC.get();
                for (int i = 0; i < subModels.size(); i++) {
                    BakedModel subModel = subModels.get(i);
                    boolean isSoftPart = false;
                    boolean useCull = false;
                    for (RenderType rt : subModel.getRenderTypes(stack, true)) {
                        if (rt == CyreneRenderTypes.ITEM_SOFT_EMISSIVE_WINGS) {
                            isSoftPart = true;
                        } else if (rt == CyreneRenderTypes.ITEM_SOFT_EMISSIVE_BODY) {
                            isSoftPart = true;
                            useCull = true;
                        } else if (rt == CyreneRenderTypes.ITEM_EMISSIVE_BODY) {
                            useCull = true;
                        }
                    }
                    // Body/wings: rich luminous 100% self-glow preserving pastel lavender/white contrast
                    // Prism/string: intense HDR iridescent radiance triggering Complementary bloom halo!
                    float boost = isSoftPart ? 1.45F : (isSkin ? 2.70F : 2.45F);
                    VertexConsumer targetVc = buffer.getBuffer(
                            useCull ? CyreneRenderTypes.ITEM_BLOOM_CULL : CyreneRenderTypes.ITEM_BLOOM_NOCULL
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
        }

        if (displayContext != ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                && displayContext != ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                && displayContext != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                && displayContext != ItemDisplayContext.THIRD_PERSON_LEFT_HAND) {
            return;
        }
        List<LivingEntity> list = CYRENE_ENTITY_STACK.get();
        if (list.isEmpty()) {
            return;
        }
        LivingEntity entity = list.get(list.size() - 1);
        if (entity == null) {
            return;
        }
        CyreneBowDrawRenderer.renderInBowSpace(entity, stack, displayContext, poseStack, buffer);
    }

    @Inject(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At("RETURN")
    )
    private void cyreneBow$cleanupBloomCapture(
            ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, int combinedLight, int combinedOverlay, BakedModel model,
            CallbackInfo ci
    ) {
        if (Boolean.TRUE.equals(CYRENE_CAPTURE_BLOOM.get())) {
            CYRENE_CAPTURE_BLOOM.set(Boolean.FALSE);
            CYRENE_BLOOM_MODELS.get().clear();
        }
    }
}
