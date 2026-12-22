package com.modaoqianren.client.mixin;

import com.modaoqianren.client.ModaoSlashAnimator;
import com.modaoqianren.client.renderer.ModaoBladeFlowRenderer;
import com.modaoqianren.client.renderer.ModaoBladeReconstructor;
import com.modaoqianren.core.ModaoClientState;
import com.modaoqianren.core.ModaoSwingState;
import com.modaoqianren.core.ModaoSwingState.ActionSnapshot;
import com.modaoqianren.item.ModaoQianrenItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Unified ItemRenderer mixin for Thousand Demon Daggers (魔刀千刃):
 * 1. Third-person blade-edge alignment & YSM 2.6.5 slash/sheathe/Stage 1 transforms + delayed translucent slash-arc VFX.
 * 2. Model-space base-to-tip crystal blade reconstruction overlay inside ItemRenderer#render (1P, 3P Vanilla & 3P YSM!).
 */
@Mixin(ItemRenderer.class)
public abstract class ModaoItemRendererMixin {
    @Unique
    private static final ThreadLocal<Deque<Boolean>> MODAO_PUSH_STACK = ThreadLocal.withInitial(ArrayDeque::new);

    @Unique
    private static final ThreadLocal<List<LivingEntity>> MODAO_ENTITY_STACK = ThreadLocal.withInitial(ArrayList::new);

    @Inject(
            method = "renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V",
            at = @At("HEAD")
    )
    private void modaoQianren$preThirdPersonRender(
            LivingEntity entity, ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, Level level, int combinedLight, int combinedOverlay, int seed,
            CallbackInfo ci
    ) {
        MODAO_ENTITY_STACK.get().add(entity);

        boolean shouldTransform = entity != null
                && stack != null
                && !stack.isEmpty()
                && stack.getItem() instanceof ModaoQianrenItem
                && (displayContext == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                    || displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND);

        Deque<Boolean> flags = MODAO_PUSH_STACK.get();
        if (!shouldTransform) {
            flags.push(Boolean.FALSE);
            return;
        }

        HumanoidArm arm = (displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND) ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
        boolean vanillaPosed = ModaoSlashAnimator.wasVanillaHumanoidPosedRecently(entity.getId());
        ActionSnapshot snap = ModaoSwingState.sampleActive(entity.getId());
        if (snap != null && snap.isNormalSlash()) {
            ModaoSlashAnimator.checkAndSpawnDelayedVfx(entity, snap);
        }

        int bladeState = ModaoClientState.isActivelyShattered(entity.getId())
                ? ModaoClientState.STATE_SHATTERED
                : ModaoClientState.STATE_FULL;
        boolean charging = entity.isUsingItem() && entity.getUsedItemHand() == InteractionHand.MAIN_HAND;
        var liveSwarm = ModaoClientState.resolveActiveSwarm(entity.level(), entity.getId());

        if (!vanillaPosed && snap == null && liveSwarm == null && bladeState == ModaoClientState.STATE_FULL && !charging) {
            flags.push(Boolean.FALSE);
            return;
        }

        poseStack.pushPose();
        ModaoSlashAnimator.applyThirdPersonItemTransform(poseStack, arm, vanillaPosed, bladeState, charging, snap, liveSwarm);
        flags.push(Boolean.TRUE);
    }

    @Inject(
            method = "renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V",
            at = @At("RETURN")
    )
    private void modaoQianren$postThirdPersonRender(
            LivingEntity entity, ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, Level level, int combinedLight, int combinedOverlay, int seed,
            CallbackInfo ci
    ) {
        List<LivingEntity> entities = MODAO_ENTITY_STACK.get();
        if (!entities.isEmpty()) {
            entities.remove(entities.size() - 1);
        }
        Deque<Boolean> flags = MODAO_PUSH_STACK.get();
        if (!flags.isEmpty() && Boolean.TRUE.equals(flags.pop())) {
            poseStack.popPose();
        }
    }

    /**
     * Renders progressive base-to-tip crystal shard reassembly directly in [0..1] modao_blade.obj local space
     * right before ItemRenderer#render pops the transformed pose!
     */
    @Inject(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V",
                    shift = At.Shift.BEFORE
            )
    )
    private void modaoQianren$renderBaseToTipReconstruction(
            ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, int combinedLight, int combinedOverlay, BakedModel model,
            CallbackInfo ci
    ) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof ModaoQianrenItem)) {
            return;
        }
        if (displayContext != ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                && displayContext != ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                && displayContext != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                && displayContext != ItemDisplayContext.THIRD_PERSON_LEFT_HAND) {
            return;
        }
        List<LivingEntity> entities = MODAO_ENTITY_STACK.get();
        LivingEntity entity = entities.isEmpty() ? null : entities.get(entities.size() - 1);
        if (entity != null && ItemStack.isSameItemSameComponents(entity.getMainHandItem(), stack)) {
            ModaoBladeReconstructor.renderOverlay(entity, poseStack, buffer, combinedLight);
        }
        ModaoBladeFlowRenderer.renderFlowOverlay(entity, stack, poseStack, buffer);
    }
}
