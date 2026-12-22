package com.mikutwinblades.client.mixin;

import com.mikutwinblades.client.MikuTwinAnimator;
import com.mikutwinblades.client.MikuTwinBladesClient;
import com.mikutwinblades.client.music.MikuMusicEngine;
import com.mikutwinblades.client.renderer.MikuBladeFlowRenderer;
import com.mikutwinblades.core.MikuTwinClientState;
import com.mikutwinblades.item.MikuTwinBladesItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Unified ItemRenderer mixin for Miku Twin Tang-Dao · 01:
 * 1) Preserves YSM 2.6.5 soft compatibility: when YSM renders a player's held item (outside Vanilla ItemInHandLayer),
 *    still applies reverse-grip orientation and cleanly hides airborne blades!
 * 2) Injects the frosted Miku-teal Iris HDR flowing glow pass in 1P, 3P Vanilla, and 3P YSM!
 */
@Mixin(ItemRenderer.class)
public abstract class MikuItemRendererMixin {
    @Unique
    private static final ThreadLocal<Deque<Boolean>> MIKU_YSM_PUSH_STACK = ThreadLocal.withInitial(ArrayDeque::new);

    @Inject(
            method = "renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void mikuTwinBlades$preThirdPersonYsmCompat(
            LivingEntity entity, ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, Level level, int combinedLight, int combinedOverlay, int seed,
            CallbackInfo ci
    ) {
        Deque<Boolean> flags = MIKU_YSM_PUSH_STACK.get();
        boolean is3p = (displayContext == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND);
        if (entity == null || stack == null || stack.isEmpty() || !(stack.getItem() instanceof MikuTwinBladesItem) || !is3p) {
            flags.push(Boolean.FALSE);
            return;
        }
        boolean isLeft = (displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND);
        // Hide airborne blade even when rendered by YSM 2.6.5!
        if (MikuTwinClientState.isBladeHiddenInHand(entity.getId(), isLeft)) {
            ci.cancel();
            return;
        }
        // Only push reverse-grip transform here if Vanilla HumanoidModel/ItemInHandLayer did NOT already apply it (e.g., YSM!)
        if (!MikuTwinAnimator.wasVanillaHumanoidPosedRecently(entity.getId())) {
            poseStack.pushPose();
            MikuTwinAnimator.applyThirdPersonItemTransform(poseStack, isLeft ? HumanoidArm.LEFT : HumanoidArm.RIGHT, entity.isSprinting(), entity.getId());
            flags.push(Boolean.TRUE);
        } else {
            flags.push(Boolean.FALSE);
        }
    }

    @Inject(
            method = "renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V",
            at = @At("RETURN")
    )
    private void mikuTwinBlades$postThirdPersonYsmCompat(
            LivingEntity entity, ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, Level level, int combinedLight, int combinedOverlay, int seed,
            CallbackInfo ci
    ) {
        Deque<Boolean> flags = MIKU_YSM_PUSH_STACK.get();
        if (!flags.isEmpty() && Boolean.TRUE.equals(flags.pop())) {
            poseStack.popPose();
        }
    }

    /** Resolves to the Twin Leeks separate-transforms model (3D Y-forked Leek in-world + 2D Leek icon in GUI!) when transmuted. */
    @Inject(method = "getModel", at = @At("HEAD"), cancellable = true)
    private void mikuTwinBlades$resolveLeekFormModel(
            ItemStack stack, Level level, LivingEntity entity, int seed,
            CallbackInfoReturnable<BakedModel> cir
    ) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof MikuTwinBladesItem)) {
            return;
        }
        if (MikuTwinBladesItem.getWeaponForm(stack) != MikuTwinBladesItem.FORM_TWIN_LEEKS) {
            return;
        }
        BakedModel leek = Minecraft.getInstance().getModelManager().getModel(MikuTwinBladesClient.LEEK_ITEM_MODEL);
        if (leek != null) {
            cir.setReturnValue(leek);
        }
    }

    @Inject(
            method = "render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V",
                    shift = At.Shift.BEFORE
            )
    )
    private void mikuTwinBlades$renderFrostedFlowOverlay(
            ItemStack stack, ItemDisplayContext displayContext, boolean leftHand,
            PoseStack poseStack, MultiBufferSource buffer, int combinedLight, int combinedOverlay, BakedModel model,
            CallbackInfo ci
    ) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof MikuTwinBladesItem bladeItem)) {
            return;
        }
        if (displayContext == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                || displayContext == ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                || displayContext == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || displayContext == ItemDisplayContext.GROUND
                || displayContext == ItemDisplayContext.FIXED
                || displayContext == ItemDisplayContext.HEAD) {
            int tier = bladeItem.getTier();
            float tierGain = (tier >= 3) ? 1.24F : ((tier >= 2) ? 1.12F : 1.0F);
            float musicGlow = tierGain + MikuMusicEngine.getLivePulse() * 0.45F;
            boolean isLeek = MikuTwinBladesItem.getWeaponForm(stack) == MikuTwinBladesItem.FORM_TWIN_LEEKS;
            MikuBladeFlowRenderer.renderFlowOverlay(poseStack, buffer, musicGlow, isLeek);
        }
    }
}
