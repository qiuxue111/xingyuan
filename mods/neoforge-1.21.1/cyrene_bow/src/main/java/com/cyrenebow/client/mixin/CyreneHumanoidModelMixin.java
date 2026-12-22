package com.cyrenebow.client.mixin;

import com.cyrenebow.item.CyreneBowOriginItem;
import net.minecraft.client.Minecraft;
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
 * Full 6-bone Vanilla 3rd-person archer animation mixin for Cyrene's Bow (昔涟之弓):
 * - Runs ONLY when Vanilla HumanoidModel / PlayerModel renders (when YSM 2.6.5 renders a player, YSM cancels
 *   RenderPlayerEvent.Pre so YSM naturally plays its own native bow hold/draw animations!).
 * - When Vanilla Steve/Alex renders (YSM absent, or player using Vanilla skin):
 *   1. Progressive 2-handed archer draw stance (sideways torso twist, draw arm pulling back to cheek,
 *      starlight tension micro-tremor at full/ultimate charge, grounded archer footwork).
 *   2. Fluid star-arc bow sweep on left-click quick cast (and celestial upward invocation on Shift+LMB Domain).
 *   3. Poised crystal-bow idle stance preventing bow-wing leg clipping.
 */
@Mixin(HumanoidModel.class)
public abstract class CyreneHumanoidModelMixin<T extends LivingEntity> {
    @Unique
    private static final Set<Integer> CYRENE_DIRTY_ENTITIES = ConcurrentHashMap.newKeySet();

    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart hat;
    @Shadow @Final public ModelPart body;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
    private void cyreneBow$resetPose(
            T entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch, CallbackInfo ci
    ) {
        if (CYRENE_DIRTY_ENTITIES.remove(entity.getId())) {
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
    private void cyreneBow$cancelVanillaChop(T entity, float ageInTicks, CallbackInfo ci) {
        if (entity.swingingArm == null) {
            return;
        }
        if (entity.getItemInHand(entity.swingingArm).getItem() instanceof CyreneBowOriginItem) {
            ci.cancel();
        }
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void cyreneBow$applyThirdPersonArcherPose(
            T entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch, CallbackInfo ci
    ) {
        if (entity.isFallFlying() || entity.isVisuallySwimming()) {
            return;
        }

        // 1. Active Bow Draw (main hand or offhand)
        if (entity.isUsingItem() && entity.getUseItem().getItem() instanceof CyreneBowOriginItem bow) {
            InteractionHand useHand = entity.getUsedItemHand();
            HumanoidArm bowArmSide = (useHand == InteractionHand.MAIN_HAND)
                    ? entity.getMainArm()
                    : entity.getMainArm().getOpposite();
            CYRENE_DIRTY_ENTITIES.add(entity.getId());
            cyreneBow$applyDrawPose(entity, bow, bowArmSide, limbSwingAmount, ageInTicks);
            cyreneBow$syncShouldersAndHat();
            return;
        }

        ItemStack mainStack = entity.getMainHandItem();
        ItemStack offStack = entity.getOffhandItem();
        boolean mainBow = mainStack.getItem() instanceof CyreneBowOriginItem;
        boolean offBow = offStack.getItem() instanceof CyreneBowOriginItem;
        if (!mainBow && !offBow) {
            return;
        }

        CyreneBowOriginItem bow = mainBow
                ? (CyreneBowOriginItem) mainStack.getItem()
                : (CyreneBowOriginItem) offStack.getItem();
        HumanoidArm bowArmSide = mainBow ? entity.getMainArm() : entity.getMainArm().getOpposite();

        CYRENE_DIRTY_ENTITIES.add(entity.getId());

        // 2. Left-click Quick Star-Arc / Shift+LMB Elysium Domain Invocation
        if (mainBow && entity.attackAnim > 0.001F) {
            cyreneBow$applyStarArcSwingPose(entity, bow, bowArmSide, limbSwingAmount);
            cyreneBow$syncShouldersAndHat();
            return;
        }

        // 3. Poised Crystal-Bow Idle Stance
        cyreneBow$applyIdlePose(entity, bowArmSide, mainBow ? offStack.isEmpty() : mainStack.isEmpty(), limbSwingAmount, ageInTicks);
        cyreneBow$syncShouldersAndHat();
    }

    @Unique
    private void cyreneBow$applyDrawPose(
            T entity, CyreneBowOriginItem bow, HumanoidArm bowArmSide,
            float limbSwingAmount, float ageInTicks
    ) {
        float s = (bowArmSide == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        ModelPart bowArm = (bowArmSide == HumanoidArm.RIGHT) ? this.rightArm : this.leftArm;
        ModelPart drawArm = (bowArmSide == HumanoidArm.RIGHT) ? this.leftArm : this.rightArm;
        ModelPart leadLeg = (bowArmSide == HumanoidArm.RIGHT) ? this.rightLeg : this.leftLeg;
        ModelPart trailLeg = (bowArmSide == HumanoidArm.RIGHT) ? this.leftLeg : this.rightLeg;

        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        float drawTicks = entity.getTicksUsingItem() + partial;
        float pull = Mth.clamp(drawTicks / (float) bow.getFullDrawTicks(), 0.0F, 1.0F);
        float smooth = pull * pull * (3.0F - 2.0F * pull);

        // Sideways archer torso twist: bow shoulder forward (-Z), draw shoulder back (+Z)
        this.body.yRot = -0.36F * s * smooth;
        this.body.xRot = (entity.isCrouching() ? 0.34F : 0.0F) - 0.045F * smooth;
        this.body.zRot = 0.03F * s * smooth;

        // Subtle starlight tension resonance tremor at full draw / Tier 3 overdrive
        float tremorAmp = pull >= 0.92F ? (bow.getTier() >= 3 ? 0.022F : 0.015F) : 0.0F;
        float tremor = tremorAmp > 0.0F ? Mth.sin(ageInTicks * 1.85F) * tremorAmp : 0.0F;

        float aimX = (-(float) Math.PI / 2.0F) + this.head.xRot;

        // Bow arm extends steadily along gaze with graceful crystalline cant
        bowArm.xRot = Mth.clamp(aimX - 0.04F + tremor * 0.6F, -2.95F, 0.45F);
        bowArm.yRot = (-0.12F * s) + this.head.yRot;
        bowArm.zRot = -0.09F * s * smooth;

        // Draw arm reaches across to nock and pulls smoothly back toward cheek/ear
        drawArm.xRot = Mth.clamp(aimX + Mth.lerp(smooth, 0.08F, 0.30F) - tremor, -2.85F, 0.55F);
        drawArm.yRot = (Mth.lerp(smooth, 0.58F, 0.32F) * s) + this.head.yRot;
        drawArm.zRot = Mth.lerp(smooth, -0.06F, -0.26F) * s;

        // Subtle head tilt sighting along arrow shaft
        this.head.zRot = -0.055F * s * smooth;

        // Grounded archer stance when stationary (fades cleanly while moving)
        float stand = Mth.clamp(1.0F - limbSwingAmount * 2.4F, 0.0F, 1.0F) * smooth;
        if (stand > 0.02F) {
            leadLeg.xRot = Mth.lerp(stand, leadLeg.xRot, -0.16F);
            leadLeg.yRot = -0.14F * s * stand;
            leadLeg.zRot = 0.045F * s * stand;

            trailLeg.xRot = Mth.lerp(stand, trailLeg.xRot, 0.18F);
            trailLeg.yRot = 0.20F * s * stand;
            trailLeg.zRot = -0.055F * s * stand;
        }
    }

    @Unique
    private void cyreneBow$applyStarArcSwingPose(
            T entity, CyreneBowOriginItem bow, HumanoidArm bowArmSide, float limbSwingAmount
    ) {
        float s = (bowArmSide == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        ModelPart bowArm = (bowArmSide == HumanoidArm.RIGHT) ? this.rightArm : this.leftArm;
        ModelPart offArm = (bowArmSide == HumanoidArm.RIGHT) ? this.leftArm : this.rightArm;

        float p = Mth.clamp(entity.attackAnim, 0.0F, 1.0F);
        float arc = Mth.sin(p * Mth.PI);

        if (entity.isCrouching() && bow.getTier() >= 2) {
            // Shift+LMB Elysium Domain: graceful celestial double-arm upward arc
            this.body.xRot = 0.28F - 0.18F * arc;
            this.body.yRot = -0.18F * s * arc;

            bowArm.xRot = Mth.lerp(arc, -0.55F, -2.55F);
            bowArm.yRot = (-0.18F * s) * (1.0F - arc * 0.5F);
            bowArm.zRot = (0.14F + 0.34F * arc) * s;

            offArm.xRot = Mth.lerp(arc, -0.25F, -2.18F);
            offArm.yRot = 0.16F * s * arc;
            offArm.zRot = (-0.12F - 0.30F * arc) * s;
            return;
        }

        // Quick Star-Arc Sweep: crisp diagonal bow flourish from outer-up to inner-front
        float sweep = p < 0.24F
                ? -(p / 0.24F) * 0.45F
                : Mth.lerp(Mth.clamp((p - 0.24F) / 0.52F, 0.0F, 1.0F), -0.45F, 1.0F);
        float recover = p > 0.76F ? (p - 0.76F) / 0.24F : 0.0F;
        float k = 1.0F - recover * recover * (3.0F - 2.0F * recover);

        this.body.yRot = Mth.lerp(k, 0.0F, (-0.34F + 0.68F * Math.max(0.0F, sweep)) * s);
        this.body.xRot += 0.06F * arc;

        bowArm.xRot = Mth.lerp(k, -0.56F, -1.65F + 0.78F * sweep);
        bowArm.yRot = Mth.lerp(k, -0.12F * s, (0.38F - 1.05F * sweep) * s);
        bowArm.zRot = Mth.lerp(k, 0.08F * s, (-0.16F + 0.44F * sweep) * s);

        offArm.xRot = Mth.lerp(arc, offArm.xRot, -0.62F);
        offArm.yRot = Mth.lerp(arc, offArm.yRot, -0.22F * s);
        offArm.zRot = Mth.lerp(arc, offArm.zRot, -0.24F * s);

        float stand = Mth.clamp(1.0F - limbSwingAmount * 2.2F, 0.0F, 1.0F) * arc;
        if (stand > 0.02F) {
            this.head.yRot = Mth.clamp(this.head.yRot - this.body.yRot * 0.35F, -1.25F, 1.25F);
        }
    }

    @Unique
    private void cyreneBow$applyIdlePose(
            T entity, HumanoidArm bowArmSide, boolean otherHandEmpty,
            float limbSwingAmount, float ageInTicks
    ) {
        float s = (bowArmSide == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        ModelPart bowArm = (bowArmSide == HumanoidArm.RIGHT) ? this.rightArm : this.leftArm;
        ModelPart offArm = (bowArmSide == HumanoidArm.RIGHT) ? this.leftArm : this.rightArm;

        float breathe = Mth.sin(ageInTicks * 0.10F);
        float stand = Mth.clamp(1.0F - limbSwingAmount * 2.0F, 0.0F, 1.0F);
        float crouchExtra = entity.isCrouching() ? 0.22F : 0.0F;

        // Subtle graceful bow-ready carry posture
        this.body.yRot = -0.10F * s * stand;
        bowArm.xRot = Mth.lerp(stand, bowArm.xRot * 0.45F - 0.38F, -0.56F + breathe * 0.035F) + crouchExtra;
        bowArm.yRot = -0.14F * s;
        bowArm.zRot = (0.10F + breathe * 0.02F) * s;

        if (otherHandEmpty && stand > 0.05F) {
            offArm.xRot = Mth.lerp(stand, offArm.xRot, -0.16F - breathe * 0.03F + crouchExtra);
            offArm.zRot = Mth.lerp(stand, offArm.zRot, (-0.11F - breathe * 0.02F) * s);
        }
    }

    @Unique
    private void cyreneBow$syncShouldersAndHat() {
        this.rightArm.z = Mth.sin(this.body.yRot) * 5.0F;
        this.rightArm.x = -Mth.cos(this.body.yRot) * 5.0F;
        this.leftArm.z = -Mth.sin(this.body.yRot) * 5.0F;
        this.leftArm.x = Mth.cos(this.body.yRot) * 5.0F;
        this.hat.copyFrom(this.head);
    }
}
