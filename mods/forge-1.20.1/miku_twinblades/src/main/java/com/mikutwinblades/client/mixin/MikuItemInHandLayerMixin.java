package com.mikutwinblades.client.mixin;

import com.mikutwinblades.client.MikuTwinAnimator;
import com.mikutwinblades.core.MikuTwinClientState;
import com.mikutwinblades.item.MikuTwinBladesItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Third-person ItemInHandLayer mixin for Miku Twin Tang-Dao · 01:
 * 1) Automatically renders the mirrored off-hand blade when off-hand is empty (single-slot dual-wield!).
 * 2) Hides whichever hand's blade is currently airborne in curved boomerang flight.
 * 3) Flips both held blades cleanly into genuine REVERSE GRIP (反握)!
 */
@Mixin(ItemInHandLayer.class)
public abstract class MikuItemInHandLayerMixin {
    @Shadow
    protected abstract void renderArmWithItem(
            LivingEntity livingEntity, ItemStack itemStack, ItemDisplayContext displayContext,
            HumanoidArm arm, PoseStack poseStack, MultiBufferSource buffer, int packedLight
    );

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("TAIL")
    )
    private void mikuTwinBlades$renderAutoOffHandThirdPerson(
            PoseStack poseStack, MultiBufferSource buffer, int packedLight, LivingEntity entity,
            float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks,
            float netHeadYaw, float headPitch, CallbackInfo ci
    ) {
        if (entity == null) {
            return;
        }
        ItemStack main = entity.getMainHandItem();
        if (!(main.getItem() instanceof MikuTwinBladesItem) || !entity.getOffhandItem().isEmpty()) {
            return;
        }
        HumanoidArm offArm = entity.getMainArm().getOpposite();
        ItemDisplayContext ctx = (offArm == HumanoidArm.LEFT)
                ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        poseStack.pushPose();
        this.renderArmWithItem(entity, main, ctx, offArm, poseStack, buffer, packedLight);
        poseStack.popPose();
    }

    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void mikuTwinBlades$skipAirborneBladeThirdPerson(
            LivingEntity entity, ItemStack stack, ItemDisplayContext displayContext,
            HumanoidArm arm, PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            CallbackInfo ci
    ) {
        if (entity == null || stack == null || !(stack.getItem() instanceof MikuTwinBladesItem)) {
            return;
        }
        boolean isLeft = (arm == HumanoidArm.LEFT);
        if (MikuTwinClientState.isBladeHiddenInHand(entity.getId(), isLeft)) {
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
    private void mikuTwinBlades$applyReverseGripThirdPerson(
            LivingEntity entity, ItemStack stack, ItemDisplayContext displayContext,
            HumanoidArm arm, PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            CallbackInfo ci
    ) {
        if (stack == null || !(stack.getItem() instanceof MikuTwinBladesItem)) {
            return;
        }
        MikuTwinAnimator.applyThirdPersonItemTransform(poseStack, arm, entity != null && entity.isSprinting(), entity != null ? entity.getId() : -1);
    }
}
