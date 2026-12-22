package com.arisgear.client;

import com.arisgear.item.ArisSupernovaRailgunItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * First-person hand-carried heavy railgun stabilizer & laser-collinear bore aligner for Sword of Light: Supernova:
 * - Positions the 2.25m top-handle Sword of Light low & outward on the right/left hip-side (`±0.72, -0.36, -0.44`)
 *   so it unmistakably reads as hand-carried ("手提重炮") while keeping the center/upper screen completely open.
 * - Dynamically solves the exact convergence yaw (inward) & pitch (upward from low hip barrel) toward the live
 *   crosshair hit distance so the physical barrel axis stays 100% COLLINEAR with the outgoing laser beam!
 */
public final class ArisSupernovaFirstPersonAnimator {
    private static float smoothedInwardYawDeg = 1.4F;
    private static float smoothedUpPitchDeg = 0.95F;
    private static long lastAnimMs = 0L;

    private ArisSupernovaFirstPersonAnimator() {
    }

    public static boolean handleFirstPersonTransform(PoseStack poseStack, HumanoidArm arm, float equipProgress) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return false;
        }
        InteractionHand hand = (arm == player.getMainArm()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (!(player.getItemInHand(hand).getItem() instanceof ArisSupernovaRailgunItem)) {
            return false;
        }

        boolean charging = ArisSupernovaClientState.isLocalChargingAny();
        boolean barrier = ArisSupernovaClientState.isBarrierActive(player.getId());
        float recoil = ArisSupernovaClientState.getRecentFireRecoil();
        boolean suppressDip = charging || barrier || recoil > 0.001F
                || player.getCooldowns().isOnCooldown(player.getItemInHand(hand).getItem());

        float effEquip = suppressDip ? 0.0F : equipProgress;
        int side = (arm == HumanoidArm.RIGHT) ? 1 : -1;

        float t = (float) ((System.nanoTime() / 1.0E9) % 1000.0);
        float jitterX = 0.0F;
        float jitterY = 0.0F;
        float kickZ = recoil * 0.11F;
        float kickPitch = recoil * 2.8F;

        if (charging) {
            float prog = ArisSupernovaClientState.isUltCharging()
                    ? ArisSupernovaClientState.getUltChargeProgress(0.0F)
                    : ArisSupernovaClientState.getT2ChargeProgress(0.0F);
            float amp = (ArisSupernovaClientState.isUltCharging() ? 0.0085F : 0.0050F) * prog;
            jitterX = Mth.sin(t * 48.0F) * amp;
            jitterY = Mth.cos(t * 56.0F) * amp;
        } else if (barrier) {
            jitterX = Mth.sin(t * 42.0F) * 0.0065F;
            jitterY = Mth.cos(t * 46.0F) * 0.0065F;
            kickZ += 0.045F;
        }

        // Solve live crosshair distance so the physical barrel centerline points DEAD STRAIGHT down the laser beam!
        float aimDist = 36.0F;
        if (mc.level != null && mc.gameRenderer != null) {
            Camera cam = mc.gameRenderer.getMainCamera();
            Vec3 camPos = cam.getPosition();
            Vector3f lookF = cam.getLookVector();
            Vec3 camLook = new Vec3(lookF.x, lookF.y, lookF.z).normalize();
            Vec3 farEnd = camPos.add(camLook.scale(48.0));
            HitResult hit = mc.level.clip(new ClipContext(
                    camPos, farEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
            ));
            if (hit.getType() == HitResult.Type.BLOCK) {
                aimDist = (float) Mth.clamp(camPos.distanceTo(hit.getLocation()), 6.0, 48.0);
            }
        }

        // Low-side hand-carried translation in hand space (+X right, +Y up, -Z forward):
        // With OBJ MUZZLE=(0.500, 0.2706, 2.2061), scale=0.68, translation=(0,0,+0.125):
        // relative muzzle sits at (0, -0.156, -1.035) -> total muzzle sits at (±0.72, -0.516, -1.475)!
        float baseX = side * 0.72F;
        float baseY = -0.36F;
        float baseZ = -0.44F;

        float effDz = Math.max(4.5F, aimDist - 1.475F);
        // Positive Axis.YP turns right-side gun (-Z) INWARD toward -X (exact screen center crosshair!)
        float targetYawDeg = (float) Math.toDegrees(Math.atan2(0.72, effDz));
        // Positive Axis.XP tilts low hip-carried muzzle (-0.516) gently UPWARD toward Y=0 center crosshair!
        float targetUpPitchDeg = (float) Math.toDegrees(Math.atan2(0.516, effDz));

        long nowMs = Util.getMillis();
        float dt = (lastAnimMs == 0L) ? 0.016F : Mth.clamp((nowMs - lastAnimMs) / 1000.0F, 0.0F, 0.1F);
        lastAnimMs = nowMs;
        float smoothAlpha = 1.0F - (float) Math.exp(-22.0F * dt);
        smoothedInwardYawDeg = Mth.lerp(smoothAlpha, smoothedInwardYawDeg, targetYawDeg);
        smoothedUpPitchDeg = Mth.lerp(smoothAlpha, smoothedUpPitchDeg, targetUpPitchDeg);

        poseStack.translate(baseX + jitterX, baseY + effEquip * -0.42F + jitterY, baseZ + kickZ);
        // Exact collinear convergence onto screen-center crosshair -> ZERO kink between barrel and laser!
        poseStack.mulPose(Axis.YP.rotationDegrees(side * smoothedInwardYawDeg));
        poseStack.mulPose(Axis.XP.rotationDegrees(smoothedUpPitchDeg + kickPitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees(-side * 2.0F));
        return true;
    }

    public static boolean shouldSuppressAttackChop(HumanoidArm arm) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return false;
        }
        InteractionHand hand = (arm == player.getMainArm()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        return player.getItemInHand(hand).getItem() instanceof ArisSupernovaRailgunItem;
    }
}
