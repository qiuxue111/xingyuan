package com.castoricescythe.client.mixin;

import com.castoricescythe.client.CastoriceSlashAnimator;
import com.castoricescythe.core.CastoriceSwingState;
import com.castoricescythe.core.CastoriceSwingState.SwingSnapshot;
import com.castoricescythe.item.CastoricePolluxScytheItem;
import com.castoricescythe.item.CastoriceScytheItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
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
 * Full 6-bone 3rd-person character animation mixin for Vanilla Steve / Alex (HumanoidModel / PlayerModel):
 * - Runs cleanly whenever Vanilla PlayerModel / HumanoidModel renders!
 * - Properly sockets shoulder pivots (rightArm.x/z, leftArm.x/z) to twisted body.yRot and syncs hat layer to head.
 * - Marks CastoriceSlashAnimator.markVanillaHumanoidPosed(entityId) so CastoriceItemRendererMixin knows
 *   whether to apply Vanilla Steve's raised-arm grip compensation or YSM's standalone blade-first fallback.
 */
@Mixin(HumanoidModel.class)
public abstract class CastoriceHumanoidModelMixin<T extends LivingEntity> {
    @Unique
    private static final Set<Integer> CASTORICE_DIRTY_ENTITIES = ConcurrentHashMap.newKeySet();

    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart hat;
    @Shadow @Final public ModelPart body;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void castoriceScythe$resetPose(
            T entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch, CallbackInfo ci
    ) {
        if (CastoriceSlashAnimator.isRenderingFirstPersonHand) {
            return;
        }
        if (CASTORICE_DIRTY_ENTITIES.remove(entity.getId())) {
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
    private void castoriceScythe$cancelVanillaBob(T entity, float ageInTicks, CallbackInfo ci) {
        if (entity.swingingArm == null) {
            return;
        }
        if (entity.getItemInHand(entity.swingingArm).getItem() instanceof CastoriceScytheItem) {
            ci.cancel();
        }
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void castoriceScythe$applyThirdPersonPose(
            T entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch, CallbackInfo ci
    ) {
        if (CastoriceSlashAnimator.isRenderingFirstPersonHand || entity.isFallFlying() || entity.isVisuallySwimming()) {
            return;
        }

        SwingSnapshot snap = CastoriceSwingState.sampleActive(entity.getId());
        if (snap != null) {
            InteractionHand hand = snap.offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            if (entity.getItemInHand(hand).getItem() instanceof CastoriceScytheItem) {
                CASTORICE_DIRTY_ENTITIES.add(entity.getId());
                CastoriceSlashAnimator.markVanillaHumanoidPosed(entity.getId());
                HumanoidArm arm = snap.offHand ? entity.getMainArm().getOpposite() : entity.getMainArm();
                CastoriceSlashAnimator.applyThirdPersonSlash(
                        this.head, this.body, this.rightArm, this.leftArm, this.rightLeg, this.leftLeg,
                        arm, limbSwingAmount, snap
                );
                syncShouldersAndHat();
                return;
            }
        }

        ItemStack main = entity.getMainHandItem();
        if (!(main.getItem() instanceof CastoriceScytheItem)) {
            return;
        }
        CASTORICE_DIRTY_ENTITIES.add(entity.getId());
        CastoriceSlashAnimator.markVanillaHumanoidPosed(entity.getId());
        boolean charging = entity.isUsingItem() && entity.getUseItem().getItem() instanceof CastoricePolluxScytheItem;
        float chargeFrac = charging ? Mth.clamp(entity.getTicksUsingItem() / 12.0F, 0.0F, 1.0F) : 0.0F;
        CastoriceSlashAnimator.applyThirdPersonIdleOrCharge(
                this.head, this.body, this.rightArm, this.leftArm, this.rightLeg, this.leftLeg,
                entity.getMainArm(), limbSwingAmount, entity.isCrouching(), charging, chargeFrac
        );
        syncShouldersAndHat();
    }

    @Unique
    private void syncShouldersAndHat() {
        // Keep shoulders socketed cleanly to the twisted torso (exact vanilla Minecraft shoulder math!)
        this.rightArm.z = Mth.sin(this.body.yRot) * 5.0F;
        this.rightArm.x = -Mth.cos(this.body.yRot) * 5.0F;
        this.leftArm.z = -Mth.sin(this.body.yRot) * 5.0F;
        this.leftArm.x = Mth.cos(this.body.yRot) * 5.0F;
        this.hat.copyFrom(this.head);
    }
}
