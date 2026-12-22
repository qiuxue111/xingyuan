package com.cyrenebow.client;

import com.cyrenebow.core.CyreneCombatEngine;
import com.cyrenebow.core.CyreneTargetResolver;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Exact Screen-Center Crosshair (`NDC 0,0`) Target Resolver for Cyrene's Bow:
 * Traces directly along `mc.gameRenderer.getMainCamera()` (`camPos + camLook`), starting safely at or ahead
 * of the player's plane in 3rd-person so walls behind an over-the-shoulder camera (Vanilla 3P / ShoulderSurfing)
 * never hijack the crosshair ray!
 */
public final class CyreneClientAimHelper {
    private CyreneClientAimHelper() {
    }

    /**
     * Resolves the exact 3D world point underneath the screen-center crosshair `+` (blocks + hostile entities).
     */
    public static Vec3 resolveScreenCenterAimPoint(Minecraft mc, double maxRange) {
        if (mc == null || mc.player == null || mc.level == null || mc.gameRenderer == null) {
            return null;
        }
        LocalPlayer player = mc.player;
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 camPos = cam.getPosition();
        Vector3f lookF = cam.getLookVector();
        Vec3 camLook = new Vec3(lookF.x, lookF.y, lookF.z).normalize();

        // In 3rd-person / ShoulderSurfing, begin clipping just ahead of the player plane along camLook
        // so obstacles behind the player's back never intercept the center-screen crosshair ray!
        double startOffset = 0.0;
        if (!mc.options.getCameraType().isFirstPerson()) {
            Vec3 eye = player.getEyePosition();
            double proj = eye.subtract(camPos).dot(camLook);
            startOffset = Math.max(0.0, proj + 0.35);
        }

        Vec3 rayStart = camPos.add(camLook.scale(startOffset));
        Vec3 rayEnd = rayStart.add(camLook.scale(maxRange));

        HitResult blockHit = mc.level.clip(new ClipContext(
                rayStart, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
        ));
        double bestDistSq = blockHit.getType() == HitResult.Type.BLOCK
                ? rayStart.distanceToSqr(blockHit.getLocation())
                : maxRange * maxRange;
        Vec3 bestPoint = blockHit.getType() == HitResult.Type.BLOCK
                ? blockHit.getLocation()
                : rayEnd;

        AABB search = new AABB(rayStart, bestPoint).inflate(2.2);
        for (LivingEntity cand : mc.level.getEntitiesOfClass(
                LivingEntity.class, search, e -> CyreneCombatEngine.isValidHostileTarget(player, e)
        )) {
            var hit = cand.getBoundingBox().inflate(0.55).clip(rayStart, bestPoint);
            if (hit.isPresent()) {
                double d2 = rayStart.distanceToSqr(hit.get());
                if (d2 < bestDistSq) {
                    bestDistSq = d2;
                    bestPoint = hit.get();
                }
            }
        }
        return bestPoint;
    }

    /**
     * Resolves the exact screen-center ground-snapped Tier 3 Ultimate 《诗的「◦」誓约的「∞」》 landing point!
     */
    public static CyreneTargetResolver.LandingPreview resolveScreenCenterUltimateLanding(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null || mc.gameRenderer == null) {
            return null;
        }
        LocalPlayer player = mc.player;
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 camPos = cam.getPosition();
        Vector3f lookF = cam.getLookVector();
        Vec3 camLook = new Vec3(lookF.x, lookF.y, lookF.z).normalize();

        double startOffset = 0.0;
        if (!mc.options.getCameraType().isFirstPerson()) {
            double proj = player.getEyePosition().subtract(camPos).dot(camLook);
            startOffset = Math.max(0.0, proj + 0.35);
        }
        Vec3 rayStart = camPos.add(camLook.scale(startOffset));
        Vec3 rayEnd = rayStart.add(camLook.scale(CyreneTargetResolver.ULTIMATE_AIM_RANGE));

        HitResult blockHit = mc.level.clip(new ClipContext(
                rayStart, rayEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
        ));
        double maxDistSq = blockHit.getType() == HitResult.Type.BLOCK
                ? rayStart.distanceToSqr(blockHit.getLocation())
                : CyreneTargetResolver.ULTIMATE_AIM_RANGE * CyreneTargetResolver.ULTIMATE_AIM_RANGE;

        AABB search = new AABB(rayStart, rayEnd).inflate(2.5);
        LivingEntity bestEntity = null;
        double bestDistSq = maxDistSq;
        for (LivingEntity cand : mc.level.getEntitiesOfClass(
                LivingEntity.class, search, e -> CyreneCombatEngine.isValidHostileTarget(player, e)
        )) {
            var clip = cand.getBoundingBox().inflate(1.15).clip(rayStart, rayEnd);
            if (clip.isPresent()) {
                double d2 = rayStart.distanceToSqr(clip.get());
                if (d2 < bestDistSq) {
                    bestDistSq = d2;
                    bestEntity = cand;
                }
            }
        }

        if (bestEntity != null) {
            Vec3 impact = bestEntity.position();
            Vec3 ground = CyreneTargetResolver.findGroundBelow(mc.level, impact.add(0.0, 0.5, 0.0), player, 256.0, impact);
            return new CyreneTargetResolver.LandingPreview(ground, ground, true);
        }
        if (blockHit.getType() == HitResult.Type.BLOCK) {
            Vec3 hitLoc = blockHit.getLocation();
            Vec3 ground = CyreneTargetResolver.findGroundBelow(mc.level, hitLoc.add(0.0, 0.35, 0.0), player, 256.0, hitLoc);
            return new CyreneTargetResolver.LandingPreview(ground, ground, true);
        }

        Vec3 skyFallback = rayStart.add(camLook.scale(CyreneTargetResolver.ULTIMATE_OPEN_SKY_DIST));
        Vec3 ground = CyreneTargetResolver.findGroundBelow(mc.level, skyFallback, player, 256.0, skyFallback);
        return new CyreneTargetResolver.LandingPreview(ground, ground, false);
    }
}
