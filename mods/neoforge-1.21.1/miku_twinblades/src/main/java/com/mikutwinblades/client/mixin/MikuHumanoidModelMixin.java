package com.mikutwinblades.client.mixin;

import com.mikutwinblades.client.MikuTwinAnimator;
import com.mikutwinblades.item.MikuTwinBladesItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Third-person Vanilla HumanoidModel 6-bone dual reverse-grip & boomerang throw animation mixin.
 * Yields automatically to Yes Steve Model (YSM) whenever YSM replaces third-person player rendering!
 */
@Mixin(HumanoidModel.class)
public abstract class MikuHumanoidModelMixin<T extends LivingEntity> {
    @Unique
    private static final Set<Integer> MIKU_DIRTY_ENTITIES = ConcurrentHashMap.newKeySet();

    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart hat;
    @Shadow @Final public ModelPart body;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void mikuTwinBlades$resetPose(
            T entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch, CallbackInfo ci
    ) {
        if (MikuTwinAnimator.isRenderingFirstPersonHand) {
            return;
        }
        if (MIKU_DIRTY_ENTITIES.remove(entity.getId())) {
            this.head.resetPose();
            this.hat.resetPose();
            this.body.resetPose();
            this.rightArm.resetPose();
            this.leftArm.resetPose();
            this.rightLeg.resetPose();
            this.leftLeg.resetPose();
        }
    }

    @Inject(method = "setupAttackAnimation", at = @At("HEAD"), cancellable = true)
    private void mikuTwinBlades$cancelVanillaBob(T entity, float ageInTicks, CallbackInfo ci) {
        if (entity.getMainHandItem().getItem() instanceof MikuTwinBladesItem) {
            ci.cancel();
        }
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void mikuTwinBlades$applyThirdPersonDualPose(
            T entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch, CallbackInfo ci
    ) {
        if (MikuTwinAnimator.isRenderingFirstPersonHand || entity.isFallFlying() || entity.isVisuallySwimming()) {
            return;
        }
        if (!(entity.getMainHandItem().getItem() instanceof MikuTwinBladesItem)) {
            return;
        }

        MIKU_DIRTY_ENTITIES.add(entity.getId());
        MikuTwinAnimator.markVanillaHumanoidPosed(entity.getId());

        MikuTwinAnimator.applyThirdPersonPose(
                entity.getId(),
                this.head, this.body, this.rightArm, this.leftArm, this.rightLeg, this.leftLeg,
                entity.getMainArm(), limbSwing, limbSwingAmount, entity.isSprinting()
        );
        this.hat.copyFrom(this.head);
    }
}
