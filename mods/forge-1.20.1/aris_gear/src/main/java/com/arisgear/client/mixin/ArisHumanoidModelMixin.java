package com.arisgear.client.mixin;

import com.arisgear.client.ArisFlightPoseTracker;
import com.arisgear.client.ArisSupernovaClientState;
import com.arisgear.item.ArisRailgunItem;
import com.arisgear.item.ArisSupernovaRailgunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.UseAnim;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla Steve/Alex 3rd-person animation mixin (runs ONLY when Vanilla HumanoidModel renders;
 * automatically yields to YSM 2.6.5 whenever YSM owns the player's 3rd-person skeleton!):
 * 1. Dynamic 4-Stage Flight Limb Poses (yielding cleanly when firing inside Blue Laser Barrier).
 * 2. Rock-solid Shoulder-Mounted Giant Sword of Light pose across idle, walking, flying,
 *    Tier 2 RMB charging, Tier 3 Mouse5 charging, and invincible Blue Laser Barrier release!
 */
@Mixin(value = HumanoidModel.class, priority = 1200)
public abstract class ArisHumanoidModelMixin<T extends LivingEntity> {
    @Shadow @Final public ModelPart head;
    @Shadow @Final public ModelPart hat;
    @Shadow @Final public ModelPart rightArm;
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightLeg;
    @Shadow @Final public ModelPart leftLeg;

    @Unique
    private static boolean arisGear$hasActiveWeaponOrUse(LivingEntity entity, ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (stack.getItem() instanceof ArisRailgunItem) return false; // handled directly below
        if (stack.getItem() instanceof SwordItem
                || stack.getItem() instanceof BowItem
                || stack.getItem() instanceof CrossbowItem
                || stack.getItem() instanceof TridentItem) {
            return true;
        }
        UseAnim anim = stack.getUseAnimation();
        return anim == UseAnim.BOW || anim == UseAnim.CROSSBOW || anim == UseAnim.SPEAR || anim == UseAnim.BLOCK;
    }

    @Inject(method = "setupAttackAnimation", at = @At("HEAD"), cancellable = true)
    private void arisGear$cancelSupernovaArmSwingBob(T entity, float ageInTicks, CallbackInfo ci) {
        if (entity == null) return;
        if (entity.getMainHandItem().getItem() instanceof ArisSupernovaRailgunItem
                || entity.getOffhandItem().getItem() instanceof ArisSupernovaRailgunItem) {
            ci.cancel();
        }
    }

    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void arisGear$applyFlightAndRailgunPose(
            T entity, float limbSwing, float limbSwingAmount, float ageInTicks,
            float netHeadYaw, float headPitch, CallbackInfo ci
    ) {
        if (entity == null || entity.isFallFlying() || entity.isVisuallySwimming()) {
            return;
        }
        ArisSupernovaClientState.markVanillaHumanoidPosed(entity.getId());

        ItemStack mainStack = entity.getMainHandItem();
        ItemStack offStack = entity.getOffhandItem();
        boolean mainGun = mainStack.getItem() instanceof ArisRailgunItem;
        boolean offGun = offStack.getItem() instanceof ArisRailgunItem;
        boolean rightMain = entity.getMainArm() == HumanoidArm.RIGHT;
        boolean rightGun = (rightMain && mainGun) || (!rightMain && offGun);
        boolean leftGun = (!rightMain && mainGun) || (rightMain && offGun);

        boolean barrierActive = ArisSupernovaClientState.isBarrierActive(entity.getId());

        boolean mainWeapon = arisGear$hasActiveWeaponOrUse(entity, mainStack) || entity.swinging || entity.isUsingItem();
        boolean offWeapon = arisGear$hasActiveWeaponOrUse(entity, offStack);
        boolean twoHandedBowUse = entity.isUsingItem()
                && (entity.getUseItem().getUseAnimation() == UseAnim.BOW
                || entity.getUseItem().getUseAnimation() == UseAnim.CROSSBOW);
        boolean twoHandedMainWeapon = (mainWeapon && offStack.isEmpty()) || twoHandedBowUse;
        boolean yieldRightArm = rightGun || twoHandedMainWeapon || (rightMain ? mainWeapon : offWeapon);
        boolean yieldLeftArm = leftGun || twoHandedMainWeapon || (!rightMain ? mainWeapon : offWeapon);

        float leanRad = 0.0F;

        // 1. Dynamic 4-Stage Third-Person Flight Limb Poses (paused cleanly while rooted inside Blue Laser Barrier!)
        if (!barrierActive && entity instanceof Player player) {
            ArisFlightPoseTracker.PoseSample pose = ArisFlightPoseTracker.current(player);
            if (pose.active()) {
                float b = pose.blend();
                float s = pose.stageNorm();
                leanRad = pose.leanDeg() * Mth.DEG_TO_RAD;
                float sway = Mth.sin(ageInTicks * (0.14F + s * 0.24F));
                float tremor = Mth.sin(ageInTicks * 0.85F) * (0.015F * s);

                float targetHeadX = Mth.clamp(this.head.xRot - leanRad * 0.76F, -1.25F, 0.95F);
                this.head.xRot = Mth.lerp(b, this.head.xRot, targetHeadX);
                this.hat.copyFrom(this.head);

                float armBackX;
                float armOutZ;
                if (s < 0.30F) {
                    float u = s / 0.30F;
                    armBackX = Mth.lerp(u, 0.18F + sway * 0.05F, 0.56F);
                    armOutZ = Mth.lerp(u, 0.28F + sway * 0.03F, 0.32F);
                } else if (s < 0.68F) {
                    float u = (s - 0.30F) / 0.38F;
                    armBackX = Mth.lerp(u, 0.56F, 0.96F) + tremor;
                    armOutZ = Mth.lerp(u, 0.32F, 0.24F);
                } else {
                    float u = (s - 0.68F) / 0.32F;
                    armBackX = Mth.lerp(u, 0.96F, 1.24F) + tremor * 1.4F;
                    armOutZ = Mth.lerp(u, 0.24F, 0.14F);
                }

                if (!yieldRightArm) {
                    this.rightArm.xRot = Mth.lerp(b, this.rightArm.xRot, armBackX);
                    this.rightArm.zRot = Mth.lerp(b, this.rightArm.zRot, armOutZ);
                    this.rightArm.yRot = Mth.lerp(b, this.rightArm.yRot, 0.08F * (1.0F - s));
                }
                if (!yieldLeftArm) {
                    this.leftArm.xRot = Mth.lerp(b, this.leftArm.xRot, armBackX);
                    this.leftArm.zRot = Mth.lerp(b, this.leftArm.zRot, -armOutZ);
                    this.leftArm.yRot = Mth.lerp(b, this.leftArm.yRot, -0.08F * (1.0F - s));
                }

                float leftLegX, rightLegX, legSpreadZ;
                if (s < 0.28F) {
                    float u = s / 0.28F;
                    leftLegX = Mth.lerp(u, -0.26F + sway * 0.04F, 0.16F);
                    rightLegX = Mth.lerp(u, 0.30F - sway * 0.04F, 0.40F);
                    legSpreadZ = Mth.lerp(u, 0.08F, 0.06F);
                } else if (s < 0.68F) {
                    float u = (s - 0.28F) / 0.40F;
                    leftLegX = Mth.lerp(u, 0.16F, 0.15F) + tremor;
                    rightLegX = Mth.lerp(u, 0.40F, 0.26F) - tremor;
                    legSpreadZ = Mth.lerp(u, 0.06F, 0.035F);
                } else {
                    float u = (s - 0.68F) / 0.32F;
                    leftLegX = Mth.lerp(u, 0.15F, 0.04F) + tremor;
                    rightLegX = Mth.lerp(u, 0.26F, 0.10F) - tremor;
                    legSpreadZ = Mth.lerp(u, 0.035F, 0.015F);
                }

                this.leftLeg.xRot = Mth.lerp(b, this.leftLeg.xRot, leftLegX);
                this.rightLeg.xRot = Mth.lerp(b, this.rightLeg.xRot, rightLegX);
                this.leftLeg.zRot = Mth.lerp(b, this.leftLeg.zRot, -legSpreadZ);
                this.rightLeg.zRot = Mth.lerp(b, this.rightLeg.zRot, legSpreadZ);
                this.leftLeg.yRot = Mth.lerp(b, this.leftLeg.yRot, 0.0F);
                this.rightLeg.yRot = Mth.lerp(b, this.rightLeg.yRot, 0.0F);
            }
        }

        // 2. Heavy Railgun / Hand-Carried Supernova stance (top carry handle held firmly at hip/side height!)
        if (!rightGun && !leftGun) {
            return;
        }
        boolean rightSupernova = (rightMain && mainStack.getItem() instanceof ArisSupernovaRailgunItem)
                || (!rightMain && offStack.getItem() instanceof ArisSupernovaRailgunItem);
        boolean leftSupernova = (!rightMain && mainStack.getItem() instanceof ArisSupernovaRailgunItem)
                || (rightMain && offStack.getItem() instanceof ArisSupernovaRailgunItem);

        boolean isLocal = (entity == Minecraft.getInstance().player);
        boolean chargingSupernova = ArisSupernovaClientState.isEntityChargingAny(entity.getId(), isLocal);

        float pitchRad = Mth.clamp(headPitch * Mth.DEG_TO_RAD, -1.1F, 1.1F);
        float aimX = Mth.clamp((-(float) Math.PI / 2.0F) + 0.10F + pitchRad - leanRad * 0.85F, -2.95F, 0.45F);
        // Hand-carried Sword of Light: arm hangs at -20 deg (-0.349 rad) + full 1:1 pitch tracking so thirdperson [70, 180, 0]
        // keeps the massive railgun DEAD LEVEL HORIZONTAL at pitch=0 and tracks aim elevation cleanly!
        float energyTremor = (chargingSupernova || barrierActive) ? Mth.sin(ageInTicks * 2.4F) * 0.012F : 0.0F;
        float handCarryX = Mth.clamp(-0.349F + pitchRad - leanRad * 0.65F + energyTremor, -1.85F, 0.78F);
        boolean twoHandedSupport = (rightGun ^ leftGun) && offStack.isEmpty();

        if (rightGun) {
            if (rightSupernova) {
                this.rightArm.yRot = -0.04F + this.head.yRot * 0.85F;
                this.rightArm.xRot = handCarryX;
                this.rightArm.zRot = 0.14F; // Angled slightly outward from hip so heavy gun clears body cleanly!
                if (twoHandedSupport) {
                    if (chargingSupernova || barrierActive) {
                        // Brace off-hand forward/across onto the inward side foregrip handle while charging/blasting!
                        this.leftArm.yRot = 0.62F + this.head.yRot * 0.75F;
                        this.leftArm.xRot = Mth.clamp(-0.68F + pitchRad * 0.75F, -1.75F, 0.45F);
                        this.leftArm.zRot = -0.18F;
                    } else {
                        // Relaxed natural counterbalance while carrying one-handed by the top carry handle!
                        this.leftArm.yRot = 0.04F;
                        this.leftArm.xRot = 0.14F - leanRad * 0.25F;
                        this.leftArm.zRot = -0.12F;
                    }
                }
            } else {
                this.rightArm.yRot = -0.10F + this.head.yRot;
                this.rightArm.xRot = aimX;
                this.rightArm.zRot = 0.0F;
                if (twoHandedSupport) {
                    this.leftArm.yRot = 0.56F + this.head.yRot;
                    this.leftArm.xRot = Mth.clamp(aimX + 0.14F, -2.85F, 0.45F);
                    this.leftArm.zRot = -0.06F;
                }
            }
        }
        if (leftGun) {
            if (leftSupernova) {
                this.leftArm.yRot = 0.04F + this.head.yRot * 0.85F;
                this.leftArm.xRot = handCarryX;
                this.leftArm.zRot = -0.14F;
                if (twoHandedSupport) {
                    if (chargingSupernova || barrierActive) {
                        this.rightArm.yRot = -0.62F + this.head.yRot * 0.75F;
                        this.rightArm.xRot = Mth.clamp(-0.68F + pitchRad * 0.75F, -1.75F, 0.45F);
                        this.rightArm.zRot = 0.18F;
                    } else {
                        this.rightArm.yRot = -0.04F;
                        this.rightArm.xRot = 0.14F - leanRad * 0.25F;
                        this.rightArm.zRot = 0.12F;
                    }
                }
            } else {
                this.leftArm.yRot = 0.10F + this.head.yRot;
                this.leftArm.xRot = aimX;
                this.leftArm.zRot = 0.0F;
                if (twoHandedSupport) {
                    this.rightArm.yRot = -0.56F + this.head.yRot;
                    this.rightArm.xRot = Mth.clamp(aimX + 0.14F, -2.85F, 0.45F);
                    this.rightArm.zRot = 0.06F;
                }
            }
        }

        // Grounded wide firing stance when rooted inside the invincible Blue Laser Barrier!
        if (barrierActive && (rightSupernova || leftSupernova)) {
            this.leftLeg.xRot = -0.18F;
            this.rightLeg.xRot = 0.20F;
            this.leftLeg.zRot = -0.10F;
            this.rightLeg.zRot = 0.10F;
        }
    }
}
