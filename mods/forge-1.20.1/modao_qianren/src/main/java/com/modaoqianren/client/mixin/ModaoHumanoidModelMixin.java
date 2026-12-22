package com.modaoqianren.client.mixin;

import com.modaoqianren.client.ModaoSlashAnimator;
import com.modaoqianren.core.ModaoClientState;
import com.modaoqianren.core.ModaoSwingState;
import com.modaoqianren.core.ModaoSwingState.ActionSnapshot;
import com.modaoqianren.item.ModaoQianrenItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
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
 * Third-person 6-bone HumanoidModel animation mixin for Thousand Demon Daggers (魔刀千刃):
 * uses Firefly Sword's full 6-bone two-handed IK + head whip + lunge/leap on left-click melee,
 * while preserving Stage 1 lockstep sweep, telekinetic command stance, charge crouch, and Iai sheathed idle.
 */
@Mixin(HumanoidModel.class)
public abstract class ModaoHumanoidModelMixin<T extends LivingEntity> {
    @Unique
    private static final Set<Integer> MODAO_DIRTY_ENTITIES = ConcurrentHashMap.newKeySet();

    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart hat;
    @Shadow @Final public ModelPart body;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void modaoQianren$resetPose(
            T entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch, CallbackInfo ci
    ) {
        if (ModaoSlashAnimator.isRenderingFirstPersonHand) {
            return;
        }
        if (MODAO_DIRTY_ENTITIES.remove(entity.getId())) {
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
    private void modaoQianren$cancelVanillaBob(T entity, float ageInTicks, CallbackInfo ci) {
        if (entity.swingingArm == null) {
            return;
        }
        if (entity.getItemInHand(entity.swingingArm).getItem() instanceof ModaoQianrenItem) {
            ci.cancel();
        }
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void modaoQianren$applyThirdPersonPose(
            T entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch, CallbackInfo ci
    ) {
        if (ModaoSlashAnimator.isRenderingFirstPersonHand || entity.isFallFlying() || entity.isVisuallySwimming()) {
            return;
        }
        ItemStack main = entity.getMainHandItem();
        if (!(main.getItem() instanceof ModaoQianrenItem)) {
            return;
        }

        MODAO_DIRTY_ENTITIES.add(entity.getId());
        ModaoSlashAnimator.markVanillaHumanoidPosed(entity.getId());

        ActionSnapshot snap = ModaoSwingState.sampleActive(entity.getId());
        if (snap != null && snap.isNormalSlash()) {
            ModaoSlashAnimator.checkAndSpawnDelayedVfx(entity, snap);
        }

        // Only hold the shattered telekinetic stance while a skill is actively running;
        // once all actions end, return smoothly to idle stance while shards fly into the blade one by one!
        int bladeState = ModaoClientState.isActivelyShattered(entity.getId())
                ? ModaoClientState.STATE_SHATTERED
                : ModaoClientState.STATE_FULL;
        boolean charging = entity.isUsingItem() && entity.getUsedItemHand() == InteractionHand.MAIN_HAND;
        HumanoidArm mainArm = entity.getMainArm();
        boolean offHandEmpty = entity.getOffhandItem().isEmpty();
        var liveSwarm = ModaoClientState.resolveActiveSwarm(entity.level(), entity.getId());

        ModaoSlashAnimator.applyThirdPersonPose(
                entity.getId(),
                this.head, this.body, this.rightArm, this.leftArm, this.rightLeg, this.leftLeg,
                mainArm, offHandEmpty, limbSwingAmount, entity.isCrouching(),
                bladeState, charging, snap, liveSwarm
        );
        this.hat.copyFrom(this.head);
    }
}
