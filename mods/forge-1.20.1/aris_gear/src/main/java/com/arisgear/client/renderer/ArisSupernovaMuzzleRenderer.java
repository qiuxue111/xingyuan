package com.arisgear.client.renderer;

import com.arisgear.client.ArisGearClient;
import com.arisgear.client.ArisSupernovaClientState;
import com.arisgear.client.ArisUltimateCameraController;
import com.arisgear.client.mixin.ArisGameRendererAccessor;
import com.arisgear.combat.ArisSupernovaCombat;
import com.arisgear.compat.ArisYsmBridge;
import com.arisgear.item.ArisSupernovaRailgunItem;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Weapon-Tip Muzzle Singularity, Crosshair-Convergent Laser Sight, Live 1P/3P Muzzle Capturer,
 * and Universal YSM 2.6.5 Third-Person Hand-Carried Renderer for 3-Tier Sword of Light: Supernova!
 *
 * - Vanilla Steve/Alex: ArisHumanoidModelMixin lowers the main arm (-20 deg + pitch) to grip the top carry handle cleanly.
 * - YSM `aris_chibi`: native `hold_mainhand$aris_gear:aris_supernova_railgun*` carries the railgun cleanly by its top handle.
 * - Any other YSM model (`default`, `wine_fox`, custom models): replaces YSM's unaligned hand render with a clean
 *   hip/waist-height hand-carried heavy railgun mount tracking head yaw & pitch!
 * - First-Person & Third-Person Charging Laser Sight: solves exact inverse-matrix projection onto the center
 *   crosshair target so the charging laser always emerges from the barrel tip and points dead-on screen center!
 */
public final class ArisSupernovaMuzzleRenderer {
    // Exact muzzle bore coordinate in aris_supernova_railgun.obj space (L=2.25m, top carry handle at 0.5, 0.5, 0.5)
    private static final float MUZZLE_X = 0.5000F;
    private static final float MUZZLE_Y = 0.2706F;
    private static final float MUZZLE_Z = 2.2061F;

    private static final ThreadLocal<Deque<LivingEntity>> ENTITY_STACK = ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<Boolean> RENDERING_YSM_SHOULDER_CANNON = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private ArisSupernovaMuzzleRenderer() {
    }

    public static void pushRenderEntity(LivingEntity entity) {
        ENTITY_STACK.get().push(entity);
    }

    public static void popRenderEntity() {
        Deque<LivingEntity> st = ENTITY_STACK.get();
        if (!st.isEmpty()) {
            st.pop();
        }
    }

    /**
     * Suppresses YSM's default hanging-hand 3rd-person render of Sword of Light on non-`aris_chibi` YSM models
     * (where YSM's hanging arm would otherwise point the 2.5m cannon straight down into the ground) so our
     * shoulder-mounted cannon renderer displays it cleanly resting atop the character's shoulder!
     */
    public static boolean shouldCancelYsmHangingHandRender(
            LivingEntity entity, ItemStack stack, ItemDisplayContext displayContext
    ) {
        if (Boolean.TRUE.equals(RENDERING_YSM_SHOULDER_CANNON.get())) {
            return false;
        }
        if (entity == null || stack == null || stack.isEmpty() || !(stack.getItem() instanceof ArisSupernovaRailgunItem)) {
            return false;
        }
        if (displayContext != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                && displayContext != ItemDisplayContext.THIRD_PERSON_LEFT_HAND) {
            return false;
        }
        if (!ArisYsmBridge.isYsmLoaded()) {
            return false;
        }
        if (ArisSupernovaClientState.wasVanillaHumanoidPosedRecently(entity.getId())) {
            return false;
        }
        if (entity instanceof AbstractClientPlayer player && ArisGearClient.isRenderingChibiAris(player)) {
            return false; // aris_chibi has its own native YSM shoulder-carry arm animation!
        }
        return entity instanceof AbstractClientPlayer;
    }

    /**
     * Renders the 2.25-block Sword of Light cleanly hand-carried horizontally at a YSM character's hip/hand side
     * inside upright feet space (+X left, -X right, +Y up, +Z forward), tracking head yaw & pitch smoothly!
     */
    public static void renderYsmCarriedCannon(
            AbstractClientPlayer player, ItemStack stack, HumanoidArm arm,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            float netHeadYawDeg, float headPitchDeg, float partialTick
    ) {
        if (player == null || stack == null || stack.isEmpty() || !(stack.getItem() instanceof ArisSupernovaRailgunItem)) {
            return;
        }
        ArisSupernovaClientState.markYsmShoulderOverride(player.getId());

        float sideSign = (arm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        boolean leftHand = (arm == HumanoidArm.LEFT);
        ItemDisplayContext ctx = leftHand ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;

        // Place top carry handle cleanly at hip/hand height (-X = character right, +Y = ~48% character height, +Z = slightly forward!)
        float handY = Math.max(0.64F, player.getBbHeight() * 0.48F);
        boolean isLocal = (player == Minecraft.getInstance().player);
        boolean charging = ArisSupernovaClientState.isEntityChargingAny(player.getId(), isLocal);
        boolean barrier = ArisSupernovaClientState.isBarrierActive(player.getId());
        float recoil = isLocal ? ArisSupernovaClientState.getRecentFireRecoil() : 0.0F;
        float t = (player.tickCount + partialTick) * 0.25F;
        float tremor = (charging || barrier) ? Mth.sin(t * 9.0F) * 0.008F : 0.0F;

        poseStack.pushPose();
        poseStack.translate(-0.34F * sideSign, handY + tremor, 0.14F - recoil * 0.14F);
        poseStack.mulPose(Axis.YP.rotationDegrees(-netHeadYawDeg));
        poseStack.mulPose(Axis.XP.rotationDegrees(Mth.clamp(headPitchDeg, -65.0F, 65.0F) - recoil * 3.5F));
        // Exact inverse of thirdperson_righthand [70, 180, 0] -> Ry(180) * Rx(-70) * [Rx(70)*Ry(180)] = Identity (+Z forward, +Y up)!
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
        poseStack.mulPose(Axis.XP.rotationDegrees(-70.0F));

        RENDERING_YSM_SHOULDER_CANNON.set(Boolean.TRUE);
        try {
            Minecraft.getInstance().getItemRenderer().renderStatic(
                    player, stack, ctx, leftHand, poseStack, buffer,
                    player.level(), packedLight, OverlayTexture.NO_OVERLAY, player.getId()
            );
        } finally {
            RENDERING_YSM_SHOULDER_CANNON.set(Boolean.FALSE);
        }
        poseStack.popPose();
    }

    /**
     * Computes the exact world-space 1st-person barrel tip coordinate compensated for Minecraft's split
     * hand-FOV (70 deg) vs live world-FOV projection so world-space lasers lock pixel-perfectly onto the 1P muzzle!
     */
    public static Vec3 computeLiveFirstPersonMuzzleWorld(Minecraft mc, float partial) {
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 camPos = cam.getPosition();
        Vector3f lookF = cam.getLookVector();
        Vector3f upF = cam.getUpVector();
        Vector3f leftF = cam.getLeftVector();
        Vec3 camLook = new Vec3(lookF.x, lookF.y, lookF.z).normalize();
        Vec3 camUp = new Vec3(upF.x, upF.y, upF.z).normalize();
        Vec3 camRight = new Vec3(-leftF.x, -leftF.y, -leftF.z).normalize();

        float fovRatio = 1.0F;
        try {
            double handFov = ((ArisGameRendererAccessor) mc.gameRenderer).arisGear$invokeGetFov(cam, partial, false);
            double worldFov = ((ArisGameRendererAccessor) mc.gameRenderer).arisGear$invokeGetFov(cam, partial, true);
            double tanHand = Math.tan(Math.toRadians(Mth.clamp(handFov, 20.0, 150.0) * 0.5));
            double tanWorld = Math.tan(Math.toRadians(Mth.clamp(worldFov, 20.0, 165.0) * 0.5));
            if (tanHand > 1.0E-4) {
                fovRatio = (float) Mth.clamp(tanWorld / tanHand, 0.35, 3.5);
            }
        } catch (Throwable ignored) {
        }
        return ArisSupernovaClientState.computeLiveFirstPersonMuzzle(camPos, camRight, camUp, camLook, fovRatio);
    }

    public static void renderMuzzleEffects(
            ItemStack stack, ItemDisplayContext displayContext, PoseStack poseStack, MultiBufferSource buffer
    ) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof ArisSupernovaRailgunItem gun)) {
            return;
        }
        boolean is3p = displayContext == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        boolean is1p = displayContext == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                || displayContext == ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        if (!is3p && !is1p) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        Deque<LivingEntity> st = ENTITY_STACK.get();
        LivingEntity entity = st.isEmpty() ? (is1p ? mc.player : null) : st.peek();
        if (entity == null) {
            return;
        }
        boolean isLocal = (entity == mc.player);
        boolean isDetachedCine = ArisUltimateCameraController.isCameraDetached();
        boolean isPaperdollHud = isLocal && is3p && mc.options.getCameraType().isFirstPerson() && !isDetachedCine;
        float partial = mc.getFrameTime();

        // Universal GPU Eye-Space Transform: mv = RenderSystem.getModelViewMatrix() * poseStack.last().pose()
        // Works 100% identically in Vanilla, Sodium, AND Iris (with ANY shaderpack ON or OFF!) because OpenGL itself
        // computes gl_Position = Proj * ModelView * PoseStack * v_local -> tipEye is ALWAYS exact (+X right, +Y up, -Z fwd)!
        Matrix4f mv = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(poseStack.last().pose());
        Vector3f tipEye = mv.transformPosition(MUZZLE_X, MUZZLE_Y, MUZZLE_Z, new Vector3f());
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 camPos = cam.getPosition();
        Vector3f lookF = cam.getLookVector();
        Vector3f upF = cam.getUpVector();
        Vector3f leftF = cam.getLeftVector();
        Vec3 camLook = new Vec3(lookF.x, lookF.y, lookF.z).normalize();
        Vec3 camUp = new Vec3(upF.x, upF.y, upF.z).normalize();
        Vec3 camRight = new Vec3(-leftF.x, -leftF.y, -leftF.z).normalize();
        Vec3 worldCandidate = camPos
                .add(camRight.scale(tipEye.x))
                .add(camUp.scale(tipEye.y))
                .add(camLook.scale(-tipEye.z));

        if (is3p && !isPaperdollHud) {
            Vec3 torso = entity.position().add(0.0, entity.getBbHeight() * 0.65, 0.0);
            if (worldCandidate.distanceToSqr(torso) <= 4.5 * 4.5) {
                ArisSupernovaClientState.recordThirdPersonMuzzle(entity.getId(), worldCandidate);
            }
        } else if (is1p && isLocal && !isDetachedCine) {
            if (tipEye.lengthSquared() <= 4.0F * 4.0F && tipEye.z < -0.10F) {
                ArisSupernovaClientState.recordFirstPersonMuzzle(worldCandidate);
                ArisSupernovaClientState.recordFirstPersonCamLocalOffset(tipEye.x, tipEye.y, -tipEye.z);
            }
        }

        int tier = gun.getWeaponTier();
        if (tier < 1) {
            return;
        }

        // 1.20.1 equivalent of the 1.21 ItemStack.isSameItemSameComponents helper.
        boolean isMainStack = ItemStack.isSameItemSameTags(entity.getMainHandItem(), stack);
        boolean isOffStack = ItemStack.isSameItemSameTags(entity.getOffhandItem(), stack);

        int activeChargeTier = 0;
        float chargeTicks = 0.0F;

        if (isLocal) {
            if (tier >= 2 && ArisSupernovaClientState.isUltCharging() && isMainStack) {
                activeChargeTier = 3;
                chargeTicks = ArisSupernovaClientState.getUltChargeTicks() + partial;
            } else if (ArisSupernovaClientState.isT2Charging()) {
                boolean matchesHand = (ArisSupernovaClientState.getT2ChargeHand() == InteractionHand.MAIN_HAND)
                        ? isMainStack
                        : isOffStack;
                if (matchesHand) {
                    activeChargeTier = 2;
                    chargeTicks = ArisSupernovaClientState.getT2ChargeTicks() + partial;
                }
            }
        } else {
            ArisSupernovaClientState.RemoteChargeVisual rc = ArisSupernovaClientState.getRemoteCharge(entity.getId());
            if (rc != null && rc.tier >= 2 && isMainStack) {
                if (rc.tier >= 3 && tier >= 2) {
                    activeChargeTier = 3;
                } else if (rc.tier == 2 && tier >= 1) {
                    activeChargeTier = 2;
                }
                chargeTicks = rc.ticks + partial;
            }
        }

        if (activeChargeTier < 2) {
            return;
        }

        float timeSec = (float) ((System.nanoTime() / 1.0E9) % 1000.0);
        float fpScale = is1p ? 0.38F : 1.0F;

        VertexConsumer vc = buffer.getBuffer(ArisRenderTypes.ADDITIVE_BEAM);

        if (activeChargeTier == 2) {
            float frac = Mth.clamp(chargeTicks / (float) ArisSupernovaCombat.TIER2_CHARGE_TICKS, 0.0F, 1.0F);
            boolean ready = chargeTicks >= ArisSupernovaCombat.TIER2_CHARGE_TICKS;
            // Normal charge (Tier 2 RMB): 2x larger in BOTH 1st-person and 3rd-person (keep tiny HUD paperdoll compact)
            float t2Scale = fpScale * (isPaperdollHud ? 1.0F : 2.0F);
            renderTier2MuzzleSingularity(poseStack, vc, timeSec, frac, ready, t2Scale, is1p, isPaperdollHud, entity, partial);
        } else {
            float frac = Mth.clamp(chargeTicks / (float) ArisSupernovaCombat.TIER3_ULT_CHARGE_TICKS, 0.0F, 1.0F);
            boolean ready = chargeTicks >= ArisSupernovaCombat.TIER3_ULT_CHARGE_TICKS;
            renderTier3OverdriveSingularity(poseStack, vc, timeSec, frac, ready, fpScale, is1p, isPaperdollHud, entity, partial);
        }
    }

    /**
     * Solves the exact screen-center crosshair target point in the CURRENT muzzle-local PoseStack coordinates
     * using the universal GPU Eye-Space invariant `mv = RenderSystem.getModelViewMatrix() * poseStack.last().pose()`!
     *
     * Why this NEVER drifts in Vanilla, Sodium, OR Iris (shaders ON or OFF!):
     * - Under Vanilla, RenderSystem.modelView = M_view and PoseStack = M_view^-1 * M_item -> mv = M_item (exact Eye Space!).
     * - Under Iris HandRenderer, RenderSystem.modelView = Identity and PoseStack = M_item -> mv = M_item (exact Eye Space!).
     * - In BOTH cases, Eye Space (0, 0, -aimDist) projects to exact screen center NDC (0, 0) at ANY yaw, pitch, or FOV!
     */
    private static Vector3f resolveLocalCrosshairTarget(
            PoseStack poseStack, boolean is1p, LivingEntity entity, float partial, float fallbackLen
    ) {
        Minecraft mc = Minecraft.getInstance();
        float maxDist = Math.max(16.0F, fallbackLen);
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 camPos = cam.getPosition();
        Vector3f camLookF = cam.getLookVector();
        Vector3f camUpF = cam.getUpVector();
        Vector3f camLeftF = cam.getLeftVector();
        Vec3 camLook = new Vec3(camLookF.x, camLookF.y, camLookF.z).normalize();
        Vec3 camUp = new Vec3(camUpF.x, camUpF.y, camUpF.z).normalize();
        Vec3 camRight = new Vec3(-camLeftF.x, -camLeftF.y, -camLeftF.z).normalize();

        Matrix4f mv = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(poseStack.last().pose());
        if (Math.abs(mv.determinant()) < 1.0E-6F) {
            return new Vector3f(0.0F, 0.0F, fallbackLen);
        }
        Matrix4f invMv = new Matrix4f(mv).invert();

        boolean useScreenCenterRay = is1p
                || (entity == mc.player
                && !mc.options.getCameraType().isMirrored()
                && !ArisUltimateCameraController.isCameraDetached());

        if (useScreenCenterRay) {
            // Raycast directly along the live camera center ray -> Eye-Space (0, 0, -aimDist) = exact crosshair `+`!
            Vec3 farEnd = camPos.add(camLook.scale(maxDist));
            HitResult hit = entity.level().clip(new ClipContext(
                    camPos, farEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity
            ));
            double dist = (hit.getType() == HitResult.Type.MISS) ? maxDist : camPos.distanceTo(hit.getLocation());
            float aimDist = (float) Mth.clamp(dist, 4.0, maxDist);
            return invMv.transformPosition(0.0F, 0.0F, -aimDist, new Vector3f());
        }

        // Mirrored F5, Aerial Cinematic Camera, or remote multiplayer player: aim along entity's real eye view vector!
        Vec3 rayOrigin = entity.getEyePosition(partial);
        Vec3 rayDir = entity.getViewVector(partial).normalize();
        Vec3 farEnd = rayOrigin.add(rayDir.scale(maxDist));
        HitResult hit = entity.level().clip(new ClipContext(
                rayOrigin, farEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity
        ));
        double dist = (hit.getType() == HitResult.Type.MISS) ? maxDist : rayOrigin.distanceTo(hit.getLocation());
        float aimDist = (float) Mth.clamp(dist, 4.0, maxDist);
        Vec3 dW = rayOrigin.add(rayDir.scale(aimDist)).subtract(camPos);
        float ex = (float) dW.dot(camRight);
        float ey = (float) dW.dot(camUp);
        float ez = (float) (-dW.dot(camLook));
        return invMv.transformPosition(ex, ey, ez, new Vector3f());
    }

    /**
     * Tier 2 RMB Charge: 3-ring Millennium geometric singularity + 12 spiraling filaments + barrel surge lightning
     * + exact crosshair-convergent forward targeting laser sight!
     */
    private static void renderTier2MuzzleSingularity(
            PoseStack poseStack, VertexConsumer vc, float t, float frac, boolean ready,
            float fpScale, boolean is1p, boolean isPaperdollHud, LivingEntity entity, float partial
    ) {
        float smooth = frac * frac * (3.0F - 2.0F * frac);
        float pulse = ready ? (0.92F + 0.18F * Mth.sin(t * 28.0F)) : (0.82F + 0.10F * Mth.sin(t * 18.0F));
        float fwdOff = isPaperdollHud ? 0.08F : (is1p ? 0.20F : 0.36F);
        float zScale = isPaperdollHud ? fpScale : (is1p ? fpScale * 0.72F : fpScale * 0.85F);

        poseStack.pushPose();
        poseStack.translate(MUZZLE_X, MUZZLE_Y, MUZZLE_Z + fwdOff);

        float coreR = (0.07F + 0.15F * smooth) * pulse * fpScale;
        Matrix4f cm = poseStack.last().pose();
        if (!isPaperdollHud) {
            // Luminous plasma conduit anchoring the enlarged 2x singularity directly to the barrel bore!
            drawBeamSeg(cm, vc, 0.0F, 0.0F, -fwdOff, 0.0F, 0.0F, 0.0F, 0.045F * fpScale,
                    215, 248, 255, Math.round(215 * (0.4F + 0.6F * smooth)));
        }
        drawGlowOctahedron(cm, vc, coreR * 0.55F, 255, 255, 255, 245);
        drawGlowOctahedron(cm, vc, coreR * 0.95F, ready ? 190 : 95, 246, 255, Math.round(195 * (0.45F + 0.55F * smooth)));
        drawGlowOctahedron(cm, vc, coreR * 1.45F, 100, 165, 255, Math.round(130 * smooth));

        float r1 = Mth.lerp(smooth, 0.58F, 0.24F) * fpScale;
        float r2 = Mth.lerp(smooth, 0.88F, 0.46F) * fpScale;
        float r3 = Mth.lerp(smooth, 1.15F, 0.68F) * fpScale;

        poseStack.pushPose();
        poseStack.translate(0.0F, 0.0F, 0.04F * zScale);
        poseStack.mulPose(Axis.ZP.rotationDegrees(t * 280.0F));
        drawRingXY(poseStack.last().pose(), vc, r1, 0.022F * fpScale, 6, 245, 252, 255, Math.round(230 * (0.4F + 0.6F * smooth)));
        poseStack.popPose();

        poseStack.pushPose();
        poseStack.translate(0.0F, 0.0F, -0.05F * zScale);
        poseStack.mulPose(Axis.ZP.rotationDegrees(-t * 170.0F));
        Matrix4f m2 = poseStack.last().pose();
        drawRingXY(m2, vc, r2, 0.020F * fpScale, 8, ready ? 210 : 72, 235, 255, Math.round(205 * smooth));
        for (int k = 0; k < 4; k++) {
            float a = k * (float) (Math.PI * 0.5);
            float c = Mth.cos(a), s = Mth.sin(a);
            drawBeamSeg(m2, vc, c * (r2 - 0.06F * fpScale), s * (r2 - 0.06F * fpScale), 0,
                    c * (r2 + 0.11F * fpScale), s * (r2 + 0.11F * fpScale), 0, 0.015F * fpScale,
                    235, 248, 255, Math.round(215 * smooth));
        }
        poseStack.popPose();

        if (smooth > 0.22F) {
            float outerAlpha = Mth.clamp((smooth - 0.22F) / 0.78F, 0.0F, 1.0F);
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0F, -0.14F * zScale);
            poseStack.mulPose(Axis.ZP.rotationDegrees(t * 95.0F));
            Matrix4f m3 = poseStack.last().pose();
            drawRingXY(m3, vc, r3, 0.016F * fpScale, 12, ready ? 235 : 135, ready ? 245 : 210, 255, Math.round(180 * outerAlpha));
            for (int k = 0; k < 12; k += 2) {
                float a = (float) (k * Math.PI * 2.0 / 12.0);
                float c = Mth.cos(a), s = Mth.sin(a);
                drawBeamSeg(m3, vc, c * (r3 * 0.86F), s * (r3 * 0.86F), 0,
                        c * (r3 * 1.08F), s * (r3 * 1.08F), 0, 0.011F * fpScale,
                        185, 238, 255, Math.round(175 * outerAlpha));
            }
            poseStack.popPose();
        }

        for (int i = 0; i < 12; i++) {
            float phase = (t * 3.1F + i / 12.0F) % 1.0F;
            float inv = 1.0F - phase;
            float ang = (float) (i * Math.PI * 2.0 / 12.0) + phase * 3.8F + t * 2.2F;
            float rOut = (0.06F + 0.82F * inv) * fpScale;
            float rIn = (0.03F + 0.44F * inv) * fpScale;
            float zOut = (-0.52F * inv + 0.18F * Mth.sin(ang * 2.0F)) * zScale;
            float zIn = -0.16F * inv * zScale;
            int a = Math.round(215 * smooth * Mth.sin(phase * (float) Math.PI));
            drawBeamSeg(cm, vc,
                    Mth.cos(ang) * rOut, Mth.sin(ang) * rOut, zOut,
                    Mth.cos(ang + 0.35F) * rIn, Mth.sin(ang + 0.35F) * rIn, zIn,
                    0.013F * fpScale,
                    (i & 1) == 0 ? 235 : 95, (i & 1) == 0 ? 248 : 235, 255, a);
        }

        if (ready) {
            float flareLen = (0.42F + 0.14F * Mth.sin(t * 28.0F)) * fpScale;
            drawBeamSeg(cm, vc, -flareLen, 0, 0.02F, flareLen, 0, 0.02F, 0.016F * fpScale, 255, 255, 255, 235);
            drawBeamSeg(cm, vc, 0, -flareLen * 0.72F, 0.02F, 0, flareLen * 0.72F, 0.02F, 0.014F * fpScale, 175, 245, 255, 215);
        }

        // Exact crosshair-convergent targeting laser sight straight from muzzle tip -> screen center aim point!
        // (Suppressed inside GUI paperdoll previews so stray beams never slice across the HUD!)
        if (!isPaperdollHud) {
            Vector3f targetLocal = resolveLocalCrosshairTarget(poseStack, is1p, entity, partial, 48.0F);
            float sightCore = is1p ? (ready ? 0.010F : 0.0065F) : (ready ? 0.022F : 0.013F);
            float sightGlow = is1p ? (ready ? 0.024F : 0.015F) : (ready ? 0.048F : 0.028F);
            drawOrientedBeamSeg(cm, vc, 0.0F, 0.0F, 0.04F, targetLocal.x, targetLocal.y, targetLocal.z,
                    sightCore, ready ? 225 : 95, ready ? 248 : 236, 255, ready ? (is1p ? 155 : 190) : (is1p ? 98 : 125));
            drawOrientedBeamSeg(cm, vc, 0.0F, 0.0F, 0.04F, targetLocal.x, targetLocal.y, targetLocal.z,
                    sightGlow, 72, 224, 255, ready ? (is1p ? 58 : 85) : (is1p ? 36 : 52));
        }

        poseStack.popPose();

        Matrix4f bm = poseStack.last().pose();
        int railA = Math.round(205 * smooth);
        float railOff = isPaperdollHud ? 1.0F : 1.45F;
        drawBeamSeg(bm, vc, MUZZLE_X + 0.12F * railOff, MUZZLE_Y + 0.05F * railOff, 1.05F, MUZZLE_X, MUZZLE_Y + 0.04F, MUZZLE_Z + fwdOff, 0.016F * fpScale, 140, 236, 255, railA);
        drawBeamSeg(bm, vc, MUZZLE_X - 0.12F * railOff, MUZZLE_Y + 0.05F * railOff, 1.05F, MUZZLE_X, MUZZLE_Y + 0.04F, MUZZLE_Z + fwdOff, 0.016F * fpScale, 140, 236, 255, railA);
        drawBeamSeg(bm, vc, MUZZLE_X, MUZZLE_Y - 0.13F * railOff, 1.15F, MUZZLE_X, MUZZLE_Y - 0.04F, MUZZLE_Z + fwdOff, 0.016F * fpScale, 185, 238, 255, railA);
    }

    /**
     * Tier 3 Mouse5 Ultimate 『光！啊！』 Overdrive Singularity (4x enlarged in BOTH 1st-person and 3rd-person!):
     * 6-ring Dyson convergence array + 4 orbiting pylons + 24 filaments + full-barrel helical coils
     * + exact crosshair-convergent dual-core overdrive targeting laser sight!
     */
    private static void renderTier3OverdriveSingularity(
            PoseStack poseStack, VertexConsumer vc, float t, float frac, boolean ready,
            float fpScale, boolean is1p, boolean isPaperdollHud, LivingEntity entity, float partial
    ) {
        float smooth = frac * frac * (3.0F - 2.0F * frac);
        float scale3p = (is1p ? fpScale : 1.18F) * (isPaperdollHud ? 1.0F : 4.0F);
        float zScale = isPaperdollHud ? scale3p : (is1p ? scale3p * 0.52F : scale3p * 0.68F);
        float fwdOff = isPaperdollHud ? 0.12F : (is1p ? 0.42F : 0.90F);
        float pulse = ready ? (0.94F + 0.22F * Mth.sin(t * 36.0F)) : (0.84F + 0.12F * Mth.sin(t * 22.0F));

        poseStack.pushPose();
        poseStack.translate(MUZZLE_X, MUZZLE_Y, MUZZLE_Z + fwdOff);
        Matrix4f cm = poseStack.last().pose();

        if (!isPaperdollHud) {
            // Blazing incandescent plasma conduit anchoring the 4x Overdrive Dyson Singularity to the barrel tip!
            drawBeamSeg(cm, vc, 0.0F, 0.0F, -fwdOff, 0.0F, 0.0F, 0.0F, 0.045F * scale3p,
                    255, 255, 255, Math.round(240 * (0.45F + 0.55F * smooth)));
            drawBeamSeg(cm, vc, 0.0F, 0.0F, -fwdOff, 0.0F, 0.0F, 0.0F, 0.095F * scale3p,
                    115, 238, 255, Math.round(150 * smooth));
        }

        float coreR = (0.09F + 0.21F * smooth) * pulse * scale3p;
        drawGlowOctahedron(cm, vc, coreR * 0.48F, 255, 255, 255, 255);
        drawGlowOctahedron(cm, vc, coreR * 0.88F, ready ? 215 : 105, 248, 255, Math.round(220 * (0.45F + 0.55F * smooth)));
        drawGlowOctahedron(cm, vc, coreR * 1.38F, 168, 138, 255, Math.round(160 * smooth));
        drawGlowOctahedron(cm, vc, coreR * 1.95F, 92, 118, 255, Math.round(92 * smooth));

        float r1 = Mth.lerp(smooth, 0.62F, 0.28F) * scale3p;
        float r2 = Mth.lerp(smooth, 0.96F, 0.54F) * scale3p;
        float r3 = Mth.lerp(smooth, 1.32F, 0.86F) * scale3p;
        float r4 = Mth.lerp(smooth, 1.68F, 1.24F) * scale3p;

        poseStack.pushPose();
        poseStack.translate(0.0F, 0.0F, 0.07F * zScale);
        poseStack.mulPose(Axis.ZP.rotationDegrees(t * 360.0F));
        Matrix4f m1 = poseStack.last().pose();
        drawRingXY(m1, vc, r1, 0.026F * scale3p, 6, 250, 252, 255, Math.round(245 * (0.45F + 0.55F * smooth)));
        drawRingXY(m1, vc, r1 * 0.72F, 0.016F * scale3p, 3, 140, 245, 255, Math.round(210 * smooth));
        poseStack.popPose();

        poseStack.pushPose();
        poseStack.translate(0.0F, 0.0F, -0.02F * zScale);
        poseStack.mulPose(Axis.ZP.rotationDegrees(-t * 215.0F));
        Matrix4f m2 = poseStack.last().pose();
        drawRingXY(m2, vc, r2, 0.025F * scale3p, 8, ready ? 225 : 82, 240, 255, Math.round(225 * smooth));
        for (int k = 0; k < 8; k++) {
            float a = (float) (k * Math.PI * 2.0 / 8.0);
            float c = Mth.cos(a), s = Mth.sin(a);
            float lenIn = (k % 2 == 0) ? 0.12F : 0.06F;
            float lenOut = (k % 2 == 0) ? 0.16F : 0.09F;
            drawBeamSeg(m2, vc, c * (r2 - lenIn * scale3p), s * (r2 - lenIn * scale3p), 0,
                    c * (r2 + lenOut * scale3p), s * (r2 + lenOut * scale3p), 0, 0.016F * scale3p,
                    240, 248, 255, Math.round(225 * smooth));
        }
        poseStack.popPose();

        if (smooth > 0.15F) {
            float a3 = Mth.clamp((smooth - 0.15F) / 0.85F, 0.0F, 1.0F);
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0F, -0.14F * zScale);
            poseStack.mulPose(Axis.ZP.rotationDegrees(t * 125.0F));
            Matrix4f m3 = poseStack.last().pose();
            drawRingXY(m3, vc, r3, 0.022F * scale3p, 12, ready ? 240 : 178, ready ? 225 : 168, 255, Math.round(210 * a3));
            drawRingXY(m3, vc, r3 * 0.88F, 0.011F * scale3p, 24, 115, 232, 255, Math.round(165 * a3));
            for (int k = 0; k < 12; k++) {
                float a = (float) (k * Math.PI * 2.0 / 12.0);
                float c = Mth.cos(a), s = Mth.sin(a);
                drawBeamSeg(m3, vc, c * (r3 * 0.84F), s * (r3 * 0.84F), 0,
                        c * (r3 * 1.12F), s * (r3 * 1.12F), 0, 0.013F * scale3p,
                        (k % 2 == 0) ? 245 : 145, (k % 2 == 0) ? 236 : 235, 255, Math.round(195 * a3));
            }
            poseStack.popPose();
        }

        if (smooth > 0.30F) {
            float a4 = Mth.clamp((smooth - 0.30F) / 0.70F, 0.0F, 1.0F);
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0F, -0.26F * zScale);
            poseStack.mulPose(Axis.ZP.rotationDegrees(-t * 72.0F));
            Matrix4f m4 = poseStack.last().pose();
            drawRingXY(m4, vc, r4, 0.020F * scale3p, 16, 150, 155, 255, Math.round(175 * a4));
            for (int k = 0; k < 4; k++) {
                float a = (float) (k * Math.PI * 0.5) + 0.39F;
                float px = Mth.cos(a) * r4;
                float py = Mth.sin(a) * r4;
                poseStack.pushPose();
                poseStack.translate(px, py, 0.04F * zScale);
                poseStack.mulPose(Axis.ZP.rotationDegrees(t * 240.0F + k * 90.0F));
                drawGlowOctahedron(poseStack.last().pose(), vc, 0.095F * scale3p, 225, 246, 255, Math.round(230 * a4));
                drawGlowOctahedron(poseStack.last().pose(), vc, 0.145F * scale3p, 145, 160, 255, Math.round(135 * a4));
                poseStack.popPose();
            }
            poseStack.popPose();
        }

        if (smooth > 0.20F) {
            float ag = Mth.clamp((smooth - 0.20F) / 0.80F, 0.0F, 1.0F);
            float rg = Mth.lerp(smooth, 1.08F, 0.70F) * scale3p;

            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(38.0F));
            poseStack.mulPose(Axis.XP.rotationDegrees(t * 220.0F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(t * 140.0F));
            drawRingXY(poseStack.last().pose(), vc, rg, 0.020F * scale3p, 20, 125, 238, 255, Math.round(205 * ag));
            poseStack.popPose();

            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(-38.0F));
            poseStack.mulPose(Axis.XP.rotationDegrees(-t * 195.0F + 60.0F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(-t * 165.0F));
            drawRingXY(poseStack.last().pose(), vc, rg * 1.12F, 0.018F * scale3p, 20, 205, 175, 255, Math.round(190 * ag));
            poseStack.popPose();
        }

        for (int w = 0; w < 2; w++) {
            float cyc = (t * 2.2F + w * 0.5F) % 1.0F;
            float inv = 1.0F - cyc;
            float wr = (0.12F + 1.48F * inv * inv) * scale3p;
            int wa = Math.round(215 * smooth * Mth.sin(cyc * (float) Math.PI));
            poseStack.pushPose();
            poseStack.translate(0.0F, 0.0F, (0.14F - 0.28F * inv) * zScale);
            drawRingXY(poseStack.last().pose(), vc, wr, 0.024F * scale3p, 24,
                    w == 0 ? 235 : 135, w == 0 ? 245 : 230, 255, wa);
            poseStack.popPose();
        }

        for (int i = 0; i < 24; i++) {
            float phase = (t * 3.8F + i / 24.0F) % 1.0F;
            float inv = 1.0F - phase;
            float ang = (float) (i * Math.PI * 2.0 / 24.0) + phase * 4.4F + t * 2.8F;
            float rOut = (0.08F + 1.22F * inv) * scale3p;
            float rIn = (0.03F + 0.58F * inv) * scale3p;
            float zOut = (-0.72F * inv + 0.24F * Mth.sin(ang * 2.0F)) * zScale;
            float zIn = -0.18F * inv * zScale;
            int a = Math.round(230 * smooth * Mth.sin(phase * (float) Math.PI));
            int cr = (i % 3 == 0) ? 250 : ((i % 3 == 1) ? 105 : 190);
            int cg = (i % 3 == 0) ? 252 : ((i % 3 == 1) ? 240 : 155);
            drawBeamSeg(cm, vc,
                    Mth.cos(ang) * rOut, Mth.sin(ang) * rOut, zOut,
                    Mth.cos(ang + 0.38F) * rIn, Mth.sin(ang + 0.38F) * rIn, zIn,
                    0.016F * scale3p, cr, cg, 255, a);
        }

        if (ready) {
            float flareH = (0.72F + 0.22F * Mth.sin(t * 34.0F)) * scale3p;
            float flareV = flareH * 0.78F;
            float flareD = flareH * 0.56F;
            drawBeamSeg(cm, vc, -flareH, 0, 0.03F, flareH, 0, 0.03F, 0.022F * scale3p, 255, 255, 255, 245);
            drawBeamSeg(cm, vc, 0, -flareV, 0.03F, 0, flareV, 0.03F, 0.019F * scale3p, 195, 245, 255, 230);
            drawBeamSeg(cm, vc, -flareD, -flareD, 0.03F, flareD, flareD, 0.03F, 0.015F * scale3p, 185, 165, 255, 205);
            drawBeamSeg(cm, vc, -flareD, flareD, 0.03F, flareD, -flareD, 0.03F, 0.015F * scale3p, 185, 165, 255, 205);
        }

        // Exact crosshair-convergent dual-core targeting laser sight straight from singularity core -> screen center!
        if (!isPaperdollHud) {
            Vector3f targetLocal = resolveLocalCrosshairTarget(poseStack, is1p, entity, partial, 64.0F);
            float t3Core = is1p ? (ready ? 0.018F : 0.011F) : (ready ? 0.044F : 0.024F);
            float t3Glow = is1p ? (ready ? 0.042F : 0.026F) : (ready ? 0.100F : 0.056F);
            drawOrientedBeamSeg(cm, vc, 0.0F, 0.0F, 0.04F, targetLocal.x, targetLocal.y, targetLocal.z,
                    t3Core, 255, 255, 255, ready ? (is1p ? 165 : 215) : (is1p ? 110 : 145));
            drawOrientedBeamSeg(cm, vc, 0.0F, 0.0F, 0.04F, targetLocal.x, targetLocal.y, targetLocal.z,
                    t3Glow, ready ? 175 : 115, ready ? 210 : 230, 255, ready ? (is1p ? 72 : 120) : (is1p ? 44 : 72));
        }

        poseStack.popPose();

        // Full-Barrel Helical Twin Plasma Coils + 5 Accelerator Collars (scaled up dramatically to match 4x overdrive!)
        Matrix4f bm = poseStack.last().pose();
        int coilA = Math.round(220 * smooth);
        int helixSteps = 16;
        float coilRadMul = isPaperdollHud ? 1.0F : (is1p ? 2.2F : 3.2F);
        float coilThickScale = isPaperdollHud ? fpScale : (is1p ? fpScale * 2.2F : 3.0F);
        float barrelTipZ = MUZZLE_Z + fwdOff * 0.55F;
        for (int strand = 0; strand < 2; strand++) {
            float phaseOff = strand * (float) Math.PI;
            int cr = (strand == 0) ? 115 : 195;
            int cg = (strand == 0) ? 238 : 175;
            for (int i = 0; i < helixSteps; i++) {
                float u0 = i / (float) helixSteps;
                float u1 = (i + 1) / (float) helixSteps;
                float z0 = Mth.lerp(u0, 0.88F, barrelTipZ);
                float z1 = Mth.lerp(u1, 0.88F, barrelTipZ);
                float rad0 = Mth.lerp(u0, 0.28F, 0.17F) * (is1p ? 0.78F : 1.0F) * coilRadMul;
                float rad1 = Mth.lerp(u1, 0.28F, 0.17F) * (is1p ? 0.78F : 1.0F) * coilRadMul;
                float a0 = u0 * 11.0F - t * 14.0F + phaseOff;
                float a1 = u1 * 11.0F - t * 14.0F + phaseOff;
                drawBeamSeg(bm, vc,
                        MUZZLE_X + Mth.cos(a0) * rad0, MUZZLE_Y + Mth.sin(a0) * rad0, z0,
                        MUZZLE_X + Mth.cos(a1) * rad1, MUZZLE_Y + Mth.sin(a1) * rad1, z1,
                        0.015F * coilThickScale, cr, cg, 255, coilA);
            }
        }
        for (int c = 0; c < 5; c++) {
            float u = ((t * 1.9F + c * 0.20F) % 1.0F);
            float cz = Mth.lerp(u, 0.92F, barrelTipZ);
            float cr = Mth.lerp(u, 0.32F, 0.20F) * (is1p ? 0.78F : 1.0F) * coilRadMul;
            int ca = Math.round(195 * smooth * Mth.sin(u * (float) Math.PI));
            poseStack.pushPose();
            poseStack.translate(MUZZLE_X, MUZZLE_Y, cz);
            poseStack.mulPose(Axis.ZP.rotationDegrees(t * 210.0F + c * 72.0F));
            drawRingXY(poseStack.last().pose(), vc, cr, 0.015F * coilThickScale, 8, 170, 238, 255, ca);
            poseStack.popPose();
        }
    }

    private static void drawRingXY(Matrix4f mat, VertexConsumer vc, float radius, float halfThick, int segs, int r, int g, int b, int a) {
        if (a <= 4) return;
        float rIn = Math.max(0.005F, radius - halfThick);
        float rOut = radius + halfThick;
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / segs);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / segs);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), c0 * rIn, s0 * rIn, 0.0F).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), c0 * rOut, s0 * rOut, 0.0F).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), c1 * rOut, s1 * rOut, 0.0F).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), c1 * rIn, s1 * rIn, 0.0F).color(r, g, b, a).endVertex();
        }
    }

    private static void drawGlowOctahedron(Matrix4f mat, VertexConsumer vc, float r, int red, int green, int blue, int alpha) {
        if (alpha <= 4) return;
        float[][] eq = {{r, 0, 0}, {0, r, 0}, {-r, 0, 0}, {0, -r, 0}};
        for (int i = 0; i < 4; i++) {
            float[] a = eq[i];
            float[] b = eq[(i + 1) & 3];
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), 0, 0, r).color(red, green, blue, alpha).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), a[0], a[1], 0).color(red, green, blue, alpha).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), b[0], b[1], 0).color(red, green, blue, alpha).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), 0, 0, r).color(red, green, blue, alpha).endVertex();

            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), 0, 0, -r).color(red, green, blue, alpha).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), b[0], b[1], 0).color(red, green, blue, alpha).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), a[0], a[1], 0).color(red, green, blue, alpha).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), 0, 0, -r).color(red, green, blue, alpha).endVertex();
        }
    }

    private static void drawOrientedBeamSeg(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float hw, int r, int g, int b, int a
    ) {
        if (a <= 4) return;
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-4F) return;
        Vector3f dir = new Vector3f(dx / len, dy / len, dz / len);
        Vector3f ref = Math.abs(dir.y) > 0.90F ? new Vector3f(1.0F, 0.0F, 0.0F) : new Vector3f(0.0F, 1.0F, 0.0F);
        Vector3f u = new Vector3f(dir).cross(ref).normalize().mul(hw);
        Vector3f v = new Vector3f(u).cross(dir).normalize().mul(hw);

        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0 - u.x, y0 - u.y, z0 - u.z).color(r, g, b, a).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0 + u.x, y0 + u.y, z0 + u.z).color(r, g, b, a).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1 + u.x, y1 + u.y, z1 + u.z).color(r, g, b, a).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1 - u.x, y1 - u.y, z1 - u.z).color(r, g, b, a).endVertex();

        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0 - v.x, y0 - v.y, z0 - v.z).color(r, g, b, a).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0 + v.x, y0 + v.y, z0 + v.z).color(r, g, b, a).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1 + v.x, y1 + v.y, z1 + v.z).color(r, g, b, a).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1 - v.x, y1 - v.y, z1 - v.z).color(r, g, b, a).endVertex();
    }

    private static void drawBeamSeg(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float hw, int r, int g, int b, int a
    ) {
        if (a <= 4) return;
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0 - hw, y0, z0).color(r, g, b, a).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0 + hw, y0, z0).color(r, g, b, a).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1 + hw, y1, z1).color(r, g, b, a).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1 - hw, y1, z1).color(r, g, b, a).endVertex();

        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0, y0 - hw, z0).color(r, g, b, a).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0, y0 + hw, z0).color(r, g, b, a).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1, y1 + hw, z1).color(r, g, b, a).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1, y1 - hw, z1).color(r, g, b, a).endVertex();
    }
}
