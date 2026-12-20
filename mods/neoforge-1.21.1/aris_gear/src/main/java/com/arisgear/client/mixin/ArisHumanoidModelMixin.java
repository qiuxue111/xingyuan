package com.arisgear.client.mixin;

import com.arisgear.item.ArisRailgunItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Raises vanilla Steve/Humanoid arm cleanly into a proper firearm aiming stance
 * when holding `aris_gear:aris_railgun` so the fist grips the tan pistol grip naturally.
 */
@Mixin(HumanoidModel.class)
public abstract class ArisHumanoidModelMixin<T extends LivingEntity> {
    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void arisGear$applyRailgunAimPose(
            T entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch, CallbackInfo ci
    ) {
        if (entity.isFallFlying() || entity.isVisuallySwimming()) {
            return;
        }
        boolean mainGun = entity.getMainHandItem().getItem() instanceof ArisRailgunItem;
        boolean offGun = entity.getOffhandItem().getItem() instanceof ArisRailgunItem;
        if (!mainGun && !offGun) {
            return;
        }
        boolean rightMain = entity.getMainArm() == HumanoidArm.RIGHT;
        boolean rightGun = (rightMain && mainGun) || (!rightMain && offGun);
        boolean leftGun = (!rightMain && mainGun) || (rightMain && offGun);

        if (rightGun) {
            this.rightArm.yRot = -0.06F + this.head.yRot;
            this.rightArm.xRot = (-(float) Math.PI / 2.0F) + 0.10F + Mth.clamp(this.head.xRot, -1.1F, 1.1F);
            this.rightArm.zRot = 0.0F;
        }
        if (leftGun) {
            this.leftArm.yRot = 0.06F + this.head.yRot;
            this.leftArm.xRot = (-(float) Math.PI / 2.0F) + 0.10F + Mth.clamp(this.head.xRot, -1.1F, 1.1F);
            this.leftArm.zRot = 0.0F;
        }
    }
}
