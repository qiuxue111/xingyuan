package com.modaoqianren.client;

import com.modaoqianren.core.ModaoClientState;
import com.modaoqianren.core.ModaoKeyframeTrack;
import com.modaoqianren.core.ModaoKeyframeTrack.Ease;
import com.modaoqianren.core.ModaoKeyframeTrack.Key;
import com.modaoqianren.core.ModaoSwingState;
import com.modaoqianren.core.ModaoSwingState.ActionSnapshot;
import com.modaoqianren.entity.ThousandBladesEntity;
import com.modaoqianren.particle.ModaoSlashParticleOptions;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dedicated 60–240 FPS 1st-person & 3rd-person choreography engine for Thousand Demon Daggers (魔刀千刃):
 * - Left-click melee uses Firefly Sword's EXACT 3-hit fast/slow choreography (Diagonal Down -> Reverse Up -> Overhead Cleave),
 *   full 6-bone two-handed IK + head whip + lunge/leap in 3P, razor-edge slash-plane rig in 1P,
 *   and delayed cut-launch translucent amethyst crescent slash-arc VFX (ModaoSlashParticle)!
 * - Preserves all Modao-exclusive skill poses: Stage 1 entity-locked thrust/whip-slash, Stage 2/3 telekinetic command stance,
 *   pre-shatter charge tremor, R-key sheathed Iai idle, Draw, Sheathe, Stage 3 Ult Cast, and YSM 2.6.5 compatibility.
 */
public final class ModaoSlashAnimator {
    public static boolean isRenderingFirstPersonHand = false;

    private static final long VANILLA_POSE_TTL_NANOS = 120_000_000L;
    private static final Map<Integer, Long> VANILLA_HUMANOID_POSED_NANOS = new ConcurrentHashMap<>();

    // First-person spring camera inertia
    private static float prevYaw = 0.0F;
    private static float prevPitch = 0.0F;
    private static float springYaw = 0.0F;
    private static float springPitch = 0.0F;
    private static float velYaw = 0.0F;
    private static float velPitch = 0.0F;
    private static float channelingBlend = 0.0F;
    private static long lastFrameNanos = 0L;

    private ModaoSlashAnimator() {
    }

    public static void markVanillaHumanoidPosed(int entityId) {
        long now = ModaoClientState.animationNanos();
        if (VANILLA_HUMANOID_POSED_NANOS.size() > 256) {
            VANILLA_HUMANOID_POSED_NANOS.entrySet().removeIf(e -> (now - e.getValue()) > 5_000_000_000L);
        }
        VANILLA_HUMANOID_POSED_NANOS.put(entityId, now);
    }

    public static boolean wasVanillaHumanoidPosedRecently(int entityId) {
        Long ts = VANILLA_HUMANOID_POSED_NANOS.get(entityId);
        return ts != null && (ModaoClientState.animationNanos() - ts) <= VANILLA_POSE_TTL_NANOS;
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float easeOutCubic(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        float u = 1.0F - t;
        return 1.0F - u * u * u;
    }

    private static float easeInOutQuad(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t < 0.5F ? 2.0F * t * t : 1.0F - (-2.0F * t + 2.0F) * (-2.0F * t + 2.0F) * 0.5F;
    }

    /**
     * Exact Firefly Sword 1st-person fist & forearm grip on Modao Qianren's black cord-wrapped handle
     * (paired with firstperson_righthand [-17.0, 35.2, 4.2], [2.22, 3.97, -0.75], scale 0.32).
     * Smoothly applies natural ulnar wrist flexion while channeling so the hilt points flat forward
     * without lifting the forearm into view.
     */
    public static void applyFirstPersonHandGripTransform(PoseStack poseStack, int armSign) {
        float s = (float) armSign;
        float w = smooth(channelingBlend);
        float wristRy = Mth.lerp(w, 24.0F, 12.0F);
        float wristRx = Mth.lerp(w, 116.0F, 162.0F);
        poseStack.translate(0.160F * s, -0.098F, 0.043F);
        poseStack.mulPose(Axis.YP.rotationDegrees(wristRy * s));
        poseStack.mulPose(Axis.XP.rotationDegrees(wristRx));
        poseStack.mulPose(Axis.ZP.rotationDegrees(180.0F));
        poseStack.scale(0.62F, 0.62F, 0.62F);
        poseStack.translate(0.365F * s, -0.656F, 0.0F);
    }

    // =========================================================================
    // 1. FIRST-PERSON FIREFLY SWORD RAZOR-EDGE SLASH-PLANE RIG (FAST & SLOW)
    // =========================================================================
    private record FpSlashProfile(
            float planeRollDeg,
            float sweepStartDeg,
            float sweepEndDeg,
            float tx0, float tx1,
            float ty0, float ty1,
            float tz0, float tz1,
            float windupEnd,
            float cutEnd,
            float holdEnd,
            float arcForwardPush
    ) {}

    private static final FpSlashProfile FP_SLOW_C1 = new FpSlashProfile(
            -60.0F, +18.0F, -142.0F,
            +0.12F, -0.88F, +0.16F, -0.26F, -0.02F, -0.18F,
            0.25F, 0.58F, 0.74F, -0.10F
    );
    private static final FpSlashProfile FP_SLOW_C2 = new FpSlashProfile(
            +118.0F, +18.0F, -140.0F,
            -0.82F, +0.12F, -0.24F, +0.16F, -0.06F, -0.18F,
            0.25F, 0.58F, 0.74F, -0.10F
    );
    private static final FpSlashProfile FP_SLOW_C3 = new FpSlashProfile(
            -6.0F, +30.0F, -124.0F,
            -0.38F, -0.44F, +0.24F, -0.38F, -0.04F, -0.26F,
            0.28F, 0.60F, 0.76F, -0.12F
    );

    private static final FpSlashProfile FP_FAST_C1 = new FpSlashProfile(
            -64.0F, +6.0F, -126.0F,
            +0.06F, -0.78F, +0.08F, -0.22F, -0.04F, -0.16F,
            0.14F, 0.60F, 0.74F, -0.08F
    );
    private static final FpSlashProfile FP_FAST_C2 = new FpSlashProfile(
            +114.0F, +6.0F, -124.0F,
            -0.72F, +0.06F, -0.20F, +0.10F, -0.06F, -0.16F,
            0.14F, 0.60F, 0.74F, -0.08F
    );
    private static final FpSlashProfile FP_FAST_C3 = new FpSlashProfile(
            -36.0F, +14.0F, -126.0F,
            -0.14F, -0.64F, +0.16F, -0.30F, -0.04F, -0.18F,
            0.16F, 0.62F, 0.76F, -0.09F
    );

    /**
     * Exact inverse of modao_qianren_full.json firstperson_righthand [-17.0, +35.2, +4.2] plus a subtle -4° Y-cant
     * so Modao's native -Z translucent purple cutting edge leads cleanly into every Firefly Sword cut plane!
     */
    private static Quaternionf buildSlashPlaneQuat(float planeRollDeg, float sweepDeg, float s) {
        return new Quaternionf()
                .rotateZ((float) Math.toRadians(planeRollDeg * s))
                .rotateX((float) Math.toRadians(sweepDeg))
                .rotateY((float) Math.toRadians(-4.0F * s))
                .rotateZ((float) Math.toRadians(-4.2F * s))
                .rotateY((float) Math.toRadians(-35.2F * s))
                .rotateX((float) Math.toRadians(17.0F));
    }

    /**
     * Master 1st-person pose driver: combines spring inertia, Firefly Sword's exact left-click combo,
     * Stage 1 entity-locked thrust/whip-slash, charge tremor, split command stance, and Iai draw/sheathing!
     */
    public static void applyFirstPersonPose(PoseStack poseStack, LocalPlayer player, int armSign,
                                            boolean activeOnThisHand, ActionSnapshot snap) {
        long now = ModaoClientState.animationNanos();
        float dt = (lastFrameNanos == 0L) ? 0.016F : Mth.clamp((now - lastFrameNanos) * 1.0E-9F, 0.0F, 0.05F);
        lastFrameNanos = now;

        float curYaw = player.getYRot();
        float curPitch = player.getXRot();
        float dYaw = Mth.wrapDegrees(curYaw - prevYaw);
        float dPitch = curPitch - prevPitch;
        prevYaw = curYaw;
        prevPitch = curPitch;

        velYaw += (-dYaw * 0.50F) * 28.0F * dt;
        velPitch += (-dPitch * 0.42F) * 28.0F * dt;
        velYaw -= springYaw * 95.0F * dt;
        velPitch -= springPitch * 95.0F * dt;
        float damp = (float) Math.pow(0.08, dt);
        velYaw *= damp;
        velPitch *= damp;
        springYaw = Mth.clamp(springYaw + velYaw * dt, -12.0F, 12.0F);
        springPitch = Mth.clamp(springPitch + velPitch * dt, -9.0F, 9.0F);

        ModaoClientState.PlayerBladeVisual visual = ModaoClientState.get(player.getId());
        int bladeState = visual != null ? visual.bladeState() : ModaoClientState.STATE_FULL;
        boolean charging = player.isUsingItem() && player.getUseItem() == player.getMainHandItem();
        ThousandBladesEntity liveSwarm = ModaoClientState.resolveActiveSwarm(player.level(), player.getId());
        boolean inStage1 = liveSwarm != null && liveSwarm.getMode() == ThousandBladesEntity.MODE_STAGE1_SLASH;

        float s = (float) armSign;
        float timeSec = (float) ((now / 1.0E9) % 1000.0);
        float breathe = Mth.sin(timeSec * 2.1F) * 0.011F;
        float swayScale = inStage1 ? 0.06F : (activeOnThisHand ? 0.18F : 1.0F);

        poseStack.translate(springYaw * 0.0042F * swayScale, (breathe + springPitch * 0.0032F) * swayScale, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees((springYaw * 0.78F - 9.0F * s) * swayScale));
        poseStack.mulPose(Axis.XP.rotationDegrees((springPitch * 0.65F - 4.0F) * swayScale));
        poseStack.mulPose(Axis.ZP.rotationDegrees((-springYaw * 0.40F + 5.0F * s) * swayScale));

        Vector3f pos = new Vector3f();
        Quaternionf rot = new Quaternionf();

        boolean flatChannelPose = !inStage1 && !(activeOnThisHand && snap != null)
                && (bladeState == ModaoClientState.STATE_SHATTERED || charging);
        float channelTarget = flatChannelPose
                ? (bladeState == ModaoClientState.STATE_SHATTERED
                        ? 1.0F
                        : easeOutCubic(Mth.clamp(player.getTicksUsingItem() / 4.0F, 0.0F, 1.0F)))
                : 0.0F;
        if (inStage1 || (activeOnThisHand && snap != null)) {
            channelingBlend = 0.0F;
        } else {
            float rate = flatChannelPose ? 18.0F : 16.0F;
            channelingBlend = Mth.clamp(
                    channelingBlend + (channelTarget - channelingBlend) * Math.min(1.0F, dt * rate),
                    0.0F, 1.0F
            );
        }

        if (inStage1) {
            int s1Beat = liveSwarm.getStage1Beat();
            boolean s1Chained = liveSwarm.isStage1Chained();
            float s1Age = liveSwarm.getSmoothClientAge();
            float engage = ThousandBladesEntity.sampleStage1EngageBlend(s1Beat, s1Age, s1Chained);
            float[] ang = new float[3];
            ThousandBladesEntity.sampleStage1Angles(s1Beat, s1Age, s1Chained, ang);
            float yawRad = ang[0] * Mth.DEG_TO_RAD;    // + RIGHT, - LEFT (up to ±108° off-screen!)
            float pitchRad = ang[1] * Mth.DEG_TO_RAD;  // + DOWN, - UP (up to ±50° off-screen!)
            float bankRad = ang[2] * Mth.DEG_TO_RAD;
            float forwardPop = Math.max(0.0F, Mth.cos(yawRad));
            pos.set(
                    (-0.22F * s + (ang[0] / 90.0F) * 0.62F) * engage,
                    (0.09F - (ang[1] / 50.0F) * 0.36F) * engage,
                    (-0.26F - forwardPop * 0.14F) * engage
            );
            Quaternionf targetQ = new Quaternionf()
                    .rotateY(-yawRad)
                    .rotateX(-pitchRad)
                    .rotateZ(bankRad + Mth.PI)
                    .rotateX(-90.0F * Mth.DEG_TO_RAD)
                    .rotateZ(-4.2F * s * Mth.DEG_TO_RAD)
                    .rotateY(-35.2F * s * Mth.DEG_TO_RAD)
                    .rotateX(17.0F * Mth.DEG_TO_RAD);
            rot.identity().slerp(targetQ, engage);
        } else if (activeOnThisHand && snap != null) {
            if (snap.isNormalSlash()) {
                checkAndSpawnDelayedVfx(player, snap);
                computeFireflyFirstPersonSlash(armSign, snap, pos, rot);
            } else {
                computeModaoSpecialFirstPersonAction(armSign, snap, pos, rot);
            }
            if (snap.blendAlpha < 0.999F) {
                float b = ModaoKeyframeTrack.ease(snap.blendAlpha, Ease.SMOOTHERSTEP);
                pos.set(
                        Mth.lerp(b, snap.fromFpPos.x, pos.x),
                        Mth.lerp(b, snap.fromFpPos.y, pos.y),
                        Mth.lerp(b, snap.fromFpPos.z, pos.z)
                );
                rot.set(new Quaternionf(snap.fromFpRot).slerp(rot, b));
            }
        } else if (channelingBlend > 0.001F) {
            float w = smooth(channelingBlend);
            float humX = (bladeState == ModaoClientState.STATE_SHATTERED)
                    ? Mth.sin(timeSec * 32.0F) * 0.005F
                    : (charging ? (0.004F + 0.010F * w) * Mth.sin(timeSec * 62.0F) : 0.0F);
            float humY = (bladeState == ModaoClientState.STATE_SHATTERED)
                    ? Mth.cos(timeSec * 27.0F) * 0.004F
                    : humX * 0.6F;
            pos.set(-0.06F * s * w + humX, -0.02F * w + humY, -0.23F * w);
            Quaternionf flatQ = new Quaternionf().rotationXYZ(
                    -68.0F * Mth.DEG_TO_RAD,
                    20.0F * s * Mth.DEG_TO_RAD,
                    5.0F * s * Mth.DEG_TO_RAD
            );
            rot.identity().slerp(flatQ, w);
        }

        ModaoSwingState.recordLiveFpPose(player.getId(), pos, rot);
        poseStack.translate(pos.x, pos.y, pos.z);
        poseStack.mulPose(rot);
    }

    /** Firefly Sword's EXACT 1st-person razor-edge slash choreography (fast & slow 3-hit combo). */
    private static void computeFireflyFirstPersonSlash(int armSign, ActionSnapshot snap,
                                                       Vector3f outPos, Quaternionf outRot) {
        float s = (float) armSign;
        float p = snap.progress;
        FpSlashProfile prof = switch (snap.action) {
            case ModaoSwingState.ACTION_SLASH_2 -> snap.fast ? FP_FAST_C2 : FP_SLOW_C2;
            case ModaoSwingState.ACTION_SLASH_3 -> snap.fast ? FP_FAST_C3 : FP_SLOW_C3;
            default -> snap.fast ? FP_FAST_C1 : FP_SLOW_C1;
        };

        Quaternionf identity = new Quaternionf();
        if (p < prof.windupEnd) {
            float u = ModaoKeyframeTrack.ease(p / prof.windupEnd, Ease.IN_OUT_CUBIC);
            outPos.set(prof.tx0 * u * s, prof.ty0 * u, prof.tz0 * u);
            Quaternionf startQ = buildSlashPlaneQuat(prof.planeRollDeg, prof.sweepStartDeg, s);
            outRot.set(identity).slerp(startQ, u);
        } else if (p < prof.cutEnd) {
            float u = ModaoKeyframeTrack.ease((p - prof.windupEnd) / (prof.cutEnd - prof.windupEnd), Ease.IN_OUT_CUBIC);
            float sweep = Mth.lerp(u, prof.sweepStartDeg, prof.sweepEndDeg);
            float arcPush = Mth.sin(u * Mth.PI) * prof.arcForwardPush;
            outPos.set(
                    Mth.lerp(u, prof.tx0, prof.tx1) * s,
                    Mth.lerp(u, prof.ty0, prof.ty1),
                    Mth.lerp(u, prof.tz0, prof.tz1) + arcPush
            );
            outRot.set(buildSlashPlaneQuat(prof.planeRollDeg, sweep, s));
        } else if (p < prof.holdEnd) {
            float u = ModaoKeyframeTrack.ease((p - prof.cutEnd) / (prof.holdEnd - prof.cutEnd), Ease.OUT_QUAD);
            float overshoot = snap.fast ? -5.0F : -9.0F;
            float sweep = prof.sweepEndDeg + overshoot * u;
            outPos.set(
                    (prof.tx1 + (prof.tx1 - prof.tx0) * 0.04F * u) * s,
                    prof.ty1 + (prof.ty1 - prof.ty0) * 0.04F * u,
                    prof.tz1 + 0.02F * u
            );
            outRot.set(buildSlashPlaneQuat(prof.planeRollDeg, sweep, s));
        } else {
            float u = ModaoKeyframeTrack.ease((p - prof.holdEnd) / (1.0F - prof.holdEnd), Ease.SMOOTHERSTEP);
            float overshoot = snap.fast ? -5.0F : -9.0F;
            float endX = prof.tx1 + (prof.tx1 - prof.tx0) * 0.04F;
            float endY = prof.ty1 + (prof.ty1 - prof.ty0) * 0.04F;
            float endZ = prof.tz1 + 0.02F;
            outPos.set(endX * (1.0F - u) * s, endY * (1.0F - u), endZ * (1.0F - u));
            Quaternionf endQ = buildSlashPlaneQuat(prof.planeRollDeg, prof.sweepEndDeg + overshoot, s);
            outRot.set(endQ).slerp(identity, u);
        }
    }

    private static void computeModaoSpecialFirstPersonAction(int armSign, ActionSnapshot snap,
                                                             Vector3f outPos, Quaternionf outRot) {
        float s = (float) armSign;
        float p = snap.progress;
        if (snap.action == ModaoSwingState.ACTION_ULT_CAST) {
            if (p < 0.28F) {
                float t = easeOutCubic(p / 0.28F);
                outPos.set(-0.22F * s * t, -0.14F * t, 0.14F * t);
                outRot.rotationXYZ(-18.0F * t * Mth.DEG_TO_RAD, -32.0F * s * t * Mth.DEG_TO_RAD, 52.0F * s * t * Mth.DEG_TO_RAD);
            } else {
                float t = easeOutCubic((p - 0.28F) / 0.72F);
                outPos.set(Mth.lerp(t, -0.22F * s, -0.08F * s), Mth.lerp(t, -0.14F, 0.06F), Mth.lerp(t, 0.14F, -0.26F));
                outRot.rotationXYZ(
                        Mth.lerp(t, -18.0F, -48.0F) * Mth.DEG_TO_RAD,
                        Mth.lerp(t, -32.0F * s, 14.0F * s) * Mth.DEG_TO_RAD,
                        Mth.lerp(t, 52.0F * s, -22.0F * s) * Mth.DEG_TO_RAD
                );
            }
        }
    }

    // =========================================================================
    // 2. THIRD-PERSON FIREFLY SWORD 6-BONE TWO-HANDED IK + HEAD WHIP + LUNGE
    // =========================================================================
    private static void solveConnectedJoints(
            ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm,
            ModelPart rightLeg, ModelPart leftLeg,
            float rootShiftX, float rootShiftY, float rootShiftZ,
            float hipYaw) {
        body.x = rootShiftX;
        body.y += rootShiftY;
        body.z = rootShiftZ;

        head.x = body.x;
        head.y = body.y;
        head.z = body.z;

        Quaternionf bodyQ = new Quaternionf().rotationZYX(body.zRot, body.yRot, body.xRot);

        Vector3f rShoulder = new Vector3f(-5.0F, 2.0F, 0.0F).rotate(bodyQ);
        Vector3f lShoulder = new Vector3f(+5.0F, 2.0F, 0.0F).rotate(bodyQ);
        rightArm.x = body.x + rShoulder.x;
        rightArm.y = body.y + rShoulder.y;
        rightArm.z = body.z + rShoulder.z;
        leftArm.x = body.x + lShoulder.x;
        leftArm.y = body.y + lShoulder.y;
        leftArm.z = body.z + lShoulder.z;

        Vector3f pelvis = new Vector3f(0.0F, 12.0F, 0.0F).rotate(bodyQ);
        float hipX = body.x + pelvis.x;
        float hipY = body.y + pelvis.y;
        float hipZ = body.z + pelvis.z;
        float legHalf = 1.9F;
        float cosH = Mth.cos(hipYaw);
        float sinH = Mth.sin(hipYaw);

        rightLeg.x = hipX - cosH * legHalf;
        rightLeg.y = hipY;
        rightLeg.z = hipZ + sinH * legHalf;
        leftLeg.x = hipX + cosH * legHalf;
        leftLeg.y = hipY;
        leftLeg.z = hipZ - sinH * legHalf;
    }

    /** Analytical two-handed IK gripping the lower section of Modao Qianren's elongated parallel-band black handle. */
    private static void solveOffHandGripIK(
            ModelPart mainPart, ModelPart offPart,
            float s, float itemPitchXDeg, float itemRollYDeg) {
        Vector3f p = new Vector3f(0.0F, (-13.44F - 8.0F) * 0.58F + 8.8F, 1.4F);
        Quaternionf itemExtra = new Quaternionf()
                .rotateX((float) Math.toRadians(itemPitchXDeg))
                .rotateY((float) Math.toRadians(itemRollYDeg * s));
        p.rotate(itemExtra);
        p.add(1.0F * s, 2.0F, -10.0F);
        Quaternionf handBase = new Quaternionf()
                .rotateX((float) Math.toRadians(-90.0F))
                .rotateY((float) Math.toRadians(180.0F));
        p.rotate(handBase);

        Quaternionf mainQ = new Quaternionf().rotationZYX(mainPart.zRot, mainPart.yRot, mainPart.xRot);
        p.rotate(mainQ);
        float targetX = mainPart.x + p.x;
        float targetY = mainPart.y + p.y;
        float targetZ = mainPart.z + p.z;

        float dx = targetX - offPart.x;
        float dy = targetY - offPart.y;
        float dz = targetZ - offPart.z;
        float dist = Mth.sqrt(dx * dx + dy * dy + dz * dz);
        if (dist < 1.0E-4F) {
            return;
        }
        float ux = dx / dist;
        float uy = dy / dist;
        float uz = dz / dist;

        offPart.xRot = -(float) Math.acos(ModaoKeyframeTrack.clamp(uy, -1.0F, 1.0F));
        offPart.yRot = (float) Mth.atan2(-ux, -uz);
        offPart.zRot = 0.0F;

        float protract = ModaoKeyframeTrack.clamp(dist - 9.6F, 0.0F, 2.6F);
        offPart.x += ux * protract;
        offPart.y += uy * protract;
        offPart.z += uz * protract;
    }

    private static final ModaoKeyframeTrack C1_SLOW_A = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.LINEAR),
            Key.posRot(0.25F, -2.04F, +0.42F, -0.18F, +0.78F, -0.22F, +0.26F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.56F, -0.82F, -1.48F, +0.22F, -0.98F, +0.42F, -0.28F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.74F, -0.78F, -1.52F, +0.24F, -1.04F, +0.38F, -0.26F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.SMOOTHERSTEP)
    );
    private static final ModaoKeyframeTrack C1_SLOW_B = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.LINEAR),
            Key.posRot(0.25F, -1.48F, -0.32F, -2.20F, +1.80F, +3.40F, 0.14F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.56F, +0.78F, +0.58F, +1.80F, +2.60F, -4.40F, 0.18F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.74F, +0.72F, +0.52F, +1.60F, +2.40F, -4.10F, 0.16F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.SMOOTHERSTEP)
    );
    private static final ModaoKeyframeTrack C1_SLOW_C = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.LINEAR),
            Key.posRot(0.25F, -0.32F, +0.62F, -0.18F, +0.34F, -0.20F, +0.22F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.56F, -0.84F, +0.88F, -0.26F, -0.36F, +0.34F, -0.26F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.74F, -0.80F, +0.84F, -0.24F, -0.38F, +0.30F, -0.24F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.SMOOTHERSTEP)
    );

    private static final ModaoKeyframeTrack C1_FAST_A = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.LINEAR),
            Key.posRot(0.14F, -1.88F, +0.32F, -0.14F, +0.58F, -0.14F, +0.18F, Ease.IN_OUT_QUAD),
            Key.posRot(0.60F, -0.88F, -1.32F, +0.18F, -0.82F, +0.30F, -0.22F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.75F, -0.84F, -1.36F, +0.20F, -0.86F, +0.26F, -0.20F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.SMOOTHERSTEP)
    );
    private static final ModaoKeyframeTrack C1_FAST_B = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.LINEAR),
            Key.posRot(0.14F, -1.25F, -0.25F, -1.40F, +1.20F, +2.00F, 0.10F, Ease.IN_OUT_QUAD),
            Key.posRot(0.60F, +0.55F, +0.44F, +1.20F, +1.85F, -3.10F, 0.14F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.75F, +0.50F, +0.40F, +1.05F, +1.70F, -2.85F, 0.12F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.SMOOTHERSTEP)
    );
    private static final ModaoKeyframeTrack C1_FAST_C = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.LINEAR),
            Key.posRot(0.14F, -0.26F, +0.46F, -0.14F, +0.24F, -0.14F, +0.16F, Ease.IN_OUT_QUAD),
            Key.posRot(0.60F, -0.66F, +0.68F, -0.20F, -0.28F, +0.24F, -0.20F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.75F, -0.62F, +0.64F, -0.18F, -0.28F, +0.22F, -0.18F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.SMOOTHERSTEP)
    );

    private static final ModaoKeyframeTrack C2_SLOW_A = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.LINEAR),
            Key.posRot(0.25F, -0.74F, -1.42F, +0.20F, -0.92F, +0.34F, -0.26F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.56F, -2.08F, +0.46F, -0.20F, +0.88F, -0.24F, +0.28F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.74F, -2.14F, +0.50F, -0.22F, +0.92F, -0.22F, +0.26F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.SMOOTHERSTEP)
    );
    private static final ModaoKeyframeTrack C2_SLOW_B = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.LINEAR),
            Key.posRot(0.25F, -0.55F, -0.45F, +2.80F, +3.00F, +1.50F, 0.14F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.56F, +0.68F, +0.64F, -2.20F, -1.80F, -3.80F, 0.18F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.74F, +0.62F, +0.58F, -2.00F, -1.40F, -3.50F, 0.16F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.SMOOTHERSTEP)
    );
    private static final ModaoKeyframeTrack C2_SLOW_C = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.LINEAR),
            Key.posRot(0.25F, -0.68F, +0.64F, -0.22F, -0.38F, +0.30F, -0.24F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.56F, +0.82F, -0.86F, +0.24F, +0.38F, -0.34F, +0.26F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.74F, +0.78F, -0.82F, +0.22F, +0.36F, -0.30F, +0.24F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.SMOOTHERSTEP)
    );

    private static final ModaoKeyframeTrack C2_FAST_A = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.LINEAR),
            Key.posRot(0.14F, -0.80F, -1.26F, +0.16F, -0.78F, +0.24F, -0.20F, Ease.IN_OUT_QUAD),
            Key.posRot(0.60F, -1.94F, +0.38F, -0.18F, +0.70F, -0.16F, +0.22F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.75F, -1.98F, +0.42F, -0.20F, +0.74F, -0.14F, +0.20F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.SMOOTHERSTEP)
    );
    private static final ModaoKeyframeTrack C2_FAST_B = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.LINEAR),
            Key.posRot(0.14F, -0.58F, -0.32F, +1.80F, +1.90F, +0.90F, 0.10F, Ease.IN_OUT_QUAD),
            Key.posRot(0.60F, +0.48F, +0.48F, -1.50F, -0.80F, -2.80F, 0.14F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.75F, +0.44F, +0.44F, -1.35F, -0.60F, -2.55F, 0.12F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.SMOOTHERSTEP)
    );
    private static final ModaoKeyframeTrack C2_FAST_C = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.LINEAR),
            Key.posRot(0.14F, -0.46F, +0.44F, -0.16F, -0.26F, +0.20F, -0.18F, Ease.IN_OUT_QUAD),
            Key.posRot(0.60F, +0.64F, -0.68F, +0.18F, +0.28F, -0.24F, +0.20F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.75F, +0.60F, -0.64F, +0.16F, +0.26F, -0.22F, +0.18F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.SMOOTHERSTEP)
    );

    private static final ModaoKeyframeTrack C3_SLOW_A = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.LINEAR),
            Key.posRot(0.28F, -2.85F, -0.22F, -0.05F, +0.12F, -0.34F, +0.04F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.60F, -0.52F, -0.55F, +0.08F, -0.18F, +0.54F, -0.06F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.76F, -0.48F, -0.58F, +0.10F, -0.22F, +0.50F, -0.06F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.SMOOTHERSTEP)
    );
    private static final ModaoKeyframeTrack C3_SLOW_B = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.LINEAR),
            Key.posRot(0.28F, -2.82F, +0.08F, -0.40F, -5.20F, +1.60F, 0.10F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.60F, -0.52F, -0.12F, +0.60F, +3.40F, -5.00F, 0.20F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.76F, -0.48F, -0.10F, +0.55F, +3.10F, -4.60F, 0.18F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.SMOOTHERSTEP)
    );
    private static final ModaoKeyframeTrack C3_SLOW_C = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.LINEAR),
            Key.posRot(0.28F, +0.38F, +0.74F, -0.12F, +0.10F, -0.46F, +0.08F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.60F, +0.90F, -0.92F, +0.22F, -0.12F, +0.48F, -0.10F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.76F, +0.86F, -0.88F, +0.20F, -0.10F, +0.44F, -0.08F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.SMOOTHERSTEP)
    );

    private static final ModaoKeyframeTrack C3_FAST_A = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.LINEAR),
            Key.posRot(0.16F, -2.35F, +0.08F, -0.12F, +0.34F, -0.18F, +0.10F, Ease.IN_OUT_QUAD),
            Key.posRot(0.62F, -0.62F, -1.08F, +0.16F, -0.62F, +0.34F, -0.16F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.76F, -0.58F, -1.12F, +0.18F, -0.66F, +0.30F, -0.14F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.SMOOTHERSTEP)
    );
    private static final ModaoKeyframeTrack C3_FAST_B = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.LINEAR),
            Key.posRot(0.16F, -1.90F, -0.10F, -0.80F, -1.80F, +1.00F, 0.09F, Ease.IN_OUT_QUAD),
            Key.posRot(0.62F, +0.45F, +0.38F, +1.00F, +2.10F, -3.40F, 0.14F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.76F, +0.40F, +0.34F, +0.90F, +1.90F, -3.10F, 0.12F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.SMOOTHERSTEP)
    );
    private static final ModaoKeyframeTrack C3_FAST_C = new ModaoKeyframeTrack(
            Key.posRot(0.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.LINEAR),
            Key.posRot(0.16F, +0.22F, +0.48F, -0.12F, +0.18F, -0.26F, +0.12F, Ease.IN_OUT_QUAD),
            Key.posRot(0.62F, -0.72F, +0.74F, -0.20F, -0.24F, +0.30F, -0.18F, Ease.IN_OUT_CUBIC),
            Key.posRot(0.76F, -0.68F, +0.70F, -0.18F, -0.22F, +0.26F, -0.16F, Ease.OUT_QUAD),
            Key.posRot(1.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.SMOOTHERSTEP)
    );

    private static float[] sampleThirdPersonItemAngles(ActionSnapshot snap) {
        float p = snap.progress;
        float targetRollY, targetPitchX, wEnd, hEnd;
        switch (snap.action) {
            case ModaoSwingState.ACTION_SLASH_2 -> {
                targetRollY = +75.0F;
                targetPitchX = -72.0F;
                wEnd = snap.fast ? 0.14F : 0.22F;
                hEnd = 0.74F;
            }
            case ModaoSwingState.ACTION_SLASH_3 -> {
                targetRollY = snap.fast ? +48.0F : 0.0F;
                targetPitchX = -70.0F;
                wEnd = snap.fast ? 0.14F : 0.24F;
                hEnd = 0.76F;
            }
            default -> {
                targetRollY = +75.0F;
                targetPitchX = -74.0F;
                wEnd = snap.fast ? 0.14F : 0.22F;
                hEnd = 0.74F;
            }
        }

        float envelope;
        if (p < wEnd) {
            envelope = ModaoKeyframeTrack.ease(p / wEnd, Ease.IN_OUT_CUBIC);
        } else if (p < hEnd) {
            envelope = 1.0F;
        } else {
            envelope = 1.0F - ModaoKeyframeTrack.ease((p - hEnd) / (1.0F - hEnd), Ease.SMOOTHERSTEP);
        }
        float rollY = Mth.lerp(envelope, +10.0F, targetRollY);
        float pitchX = Mth.lerp(envelope, -12.0F, targetPitchX);
        if (snap.blendAlpha < 1.0F) {
            float b = ModaoKeyframeTrack.ease(snap.blendAlpha, Ease.SMOOTHERSTEP);
            rollY = Mth.lerp(b, snap.fromTpPose[14], rollY);
            pitchX = Mth.lerp(b, snap.fromTpPose[15], pitchX);
        }
        return new float[] {rollY, pitchX};
    }

    private static void applySimpleShoulderSockets(ModelPart body, ModelPart rightArm, ModelPart leftArm) {
        float sinY = (float) Math.sin(body.yRot);
        float cosY = (float) Math.cos(body.yRot);
        rightArm.z = sinY * 5.0F;
        rightArm.x = -cosY * 5.0F;
        leftArm.z = -sinY * 5.0F;
        leftArm.x = cosY * 5.0F;
    }

    public static void applyThirdPersonPose(
            int entityId,
            ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm,
            ModelPart rightLeg, ModelPart leftLeg, HumanoidArm mainArm,
            boolean offHandEmpty, float walkSpeed, boolean isCrouching,
            int bladeState, boolean charging, ActionSnapshot snap,
            ThousandBladesEntity liveSwarm
    ) {
        boolean right = (mainArm == HumanoidArm.RIGHT);
        float s = right ? 1.0F : -1.0F;
        ModelPart domArm = right ? rightArm : leftArm;
        ModelPart offArm = right ? leftArm : rightArm;

        // 1. Stage 1 lockstep full-screen split diagonal 6-bone body + arm + head + leg sweep!
        if (liveSwarm != null && liveSwarm.getMode() == ThousandBladesEntity.MODE_STAGE1_SLASH) {
            int s1Beat = liveSwarm.getStage1Beat();
            boolean s1Chained = liveSwarm.isStage1Chained();
            float s1Age = liveSwarm.getSmoothClientAge();
            float engage = ThousandBladesEntity.sampleStage1EngageBlend(s1Beat, s1Age, s1Chained);
            float[] ang = new float[3];
            ThousandBladesEntity.sampleStage1Angles(s1Beat, s1Age, s1Chained, ang);
            float yawRad = ang[0] * Mth.DEG_TO_RAD;
            float pitchRad = ang[1] * Mth.DEG_TO_RAD;
            body.yRot = Mth.clamp(-yawRad * 0.48F, -0.88F, 0.88F) * engage;
            body.xRot += Mth.clamp(pitchRad * 0.26F, -0.28F, 0.32F) * engage;
            body.zRot = Mth.clamp(-yawRad * 0.14F, -0.24F, 0.24F) * engage;
            head.yRot = Mth.clamp(head.yRot - yawRad * 0.18F * engage, -1.25F, 1.25F);
            head.zRot += Mth.clamp(-yawRad * 0.08F, -0.16F, 0.16F) * engage;
            domArm.xRot = Mth.lerp(engage, -0.42F, Mth.clamp(-1.55F + pitchRad * 0.92F, -2.45F, -0.48F));
            domArm.yRot = Mth.clamp(-yawRad * 0.78F, -1.42F, 1.42F) * engage;
            domArm.zRot = (0.14F * s - Mth.clamp(yawRad * 0.24F, -0.42F, 0.42F)) * engage;
            offArm.xRot = (-0.92F + pitchRad * 0.25F) * engage;
            offArm.yRot = (0.44F * s - Mth.clamp(yawRad * 0.25F, -0.44F, 0.44F)) * engage;
            ModelPart leadLeg = right ? leftLeg : rightLeg;
            ModelPart trailLeg = right ? rightLeg : leftLeg;
            float standW = ModaoKeyframeTrack.clamp(1.0F - walkSpeed * 1.4F, 0.35F, 1.0F) * engage;
            leadLeg.xRot = Mth.lerp(standW, leadLeg.xRot, -0.42F);
            trailLeg.xRot = Mth.lerp(standW, trailLeg.xRot, +0.46F);
            applySimpleShoulderSockets(body, rightArm, leftArm);
            return;
        }

        // 2. Active actions: Firefly Sword's EXACT 3P slash combo for left-click, Modao Stage 3 ult cast!
        if (snap != null) {
            if (snap.isNormalSlash()) {
                HumanoidArm swingArm = snap.offHand ? mainArm.getOpposite() : mainArm;
                applyFireflyThirdPersonSlash(
                        entityId, head, body, rightArm, leftArm, rightLeg, leftLeg,
                        swingArm, offHandEmpty, walkSpeed, isCrouching, snap
                );
                return;
            }
            float p = snap.progress;
            if (snap.action == ModaoSwingState.ACTION_ULT_CAST) {
                float t = easeOutCubic(Math.min(1.0F, p / 0.45F));
                body.yRot = -0.28F * s * t;
                domArm.xRot = -1.58F * t - 0.3F * (1.0F - t);
                offArm.xRot = -1.25F * t;
                offArm.yRot = 0.25F * s * t;
            }
            applySimpleShoulderSockets(body, rightArm, leftArm);
            return;
        }

        // 3. Modao special sustained states (shattered / charging)
        if (bladeState == ModaoClientState.STATE_SHATTERED) {
            body.yRot = -0.22F * s;
            domArm.xRot = -1.48F;
            domArm.yRot = 0.08F * s;
            offArm.xRot = -1.32F;
            offArm.yRot = 0.32F * s;
            applySimpleShoulderSockets(body, rightArm, leftArm);
            return;
        }
        if (charging) {
            body.yRot = 0.32F * s;
            domArm.xRot = -0.78F;
            domArm.yRot = 0.45F * s;
            offArm.xRot = -0.95F;
            offArm.yRot = 0.38F * s;
            applySimpleShoulderSockets(body, rightArm, leftArm);
            return;
        }

        // 4. Default full-blade idle: Firefly Sword's poised two-handed combat stance!
        applyFireflyThirdPersonIdlePose(
                head, body, rightArm, leftArm, rightLeg, leftLeg,
                mainArm, offHandEmpty, walkSpeed, isCrouching
        );
    }

    private static void applyFireflyThirdPersonIdlePose(
            ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm,
            ModelPart rightLeg, ModelPart leftLeg,
            HumanoidArm mainArm, boolean offHandEmpty, float walkSpeed, boolean isCrouching) {
        float s = (mainArm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        ModelPart mainPart = (mainArm == HumanoidArm.RIGHT) ? rightArm : leftArm;
        ModelPart offPart = (mainArm == HumanoidArm.RIGHT) ? leftArm : rightArm;
        ModelPart leadLeg = (mainArm == HumanoidArm.RIGHT) ? leftLeg : rightLeg;
        ModelPart trailLeg = (mainArm == HumanoidArm.RIGHT) ? rightLeg : leftLeg;

        float timeSec = (float) ((ModaoClientState.animationNanos() / 1.0E9) % 1000.0);
        float breathe = Mth.sin(timeSec * 2.3F);
        float standFactor = ModaoKeyframeTrack.clamp(1.0F - walkSpeed * 2.2F, 0.0F, 1.0F);
        float crouchExtra = isCrouching ? 0.25F : 0.0F;

        body.yRot = (+0.20F + breathe * 0.03F) * s;
        body.xRot += (0.04F + breathe * 0.025F) * standFactor;
        body.zRot = (+0.025F + breathe * 0.018F) * s * standFactor;

        float sinkY = isCrouching ? 0.0F : (0.30F + breathe * 0.22F) * standFactor;
        solveConnectedJoints(head, body, rightArm, leftArm, rightLeg, leftLeg,
                0.0F, sinkY, 0.0F, body.yRot * 0.55F);

        head.xRot += breathe * 0.040F * standFactor;
        head.zRot += breathe * 0.028F * s * standFactor;

        mainPart.xRot = -0.78F + breathe * 0.045F + crouchExtra;
        mainPart.yRot = (offHandEmpty ? -0.38F : +0.18F) * s;
        mainPart.zRot = (+0.08F + breathe * 0.02F) * s;

        if (offHandEmpty) {
            solveOffHandGripIK(mainPart, offPart, s, -12.0F, +10.0F);
        } else {
            offPart.xRot = -0.82F - breathe * 0.04F + crouchExtra;
            offPart.yRot = -0.54F * s;
            offPart.zRot = (-0.14F - breathe * 0.02F) * s;
        }

        if (standFactor > 0.02F) {
            leadLeg.xRot += -0.10F * standFactor;
            leadLeg.yRot += -0.10F * s * standFactor;
            leadLeg.zRot += +0.05F * s * standFactor;

            trailLeg.xRot += +0.12F * standFactor;
            trailLeg.yRot += +0.14F * s * standFactor;
            trailLeg.zRot += -0.05F * s * standFactor;
        }
    }

    private static void applyFireflyThirdPersonSlash(
            int entityId,
            ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm,
            ModelPart rightLeg, ModelPart leftLeg,
            HumanoidArm swingArm, boolean offHandEmpty, float walkSpeed, boolean isCrouching,
            ActionSnapshot snap) {
        float s = (swingArm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        ModelPart mainPart = (swingArm == HumanoidArm.RIGHT) ? rightArm : leftArm;
        ModelPart offPart = (swingArm == HumanoidArm.RIGHT) ? leftArm : rightArm;
        ModelPart leadLeg = (swingArm == HumanoidArm.RIGHT) ? leftLeg : rightLeg;
        ModelPart trailLeg = (swingArm == HumanoidArm.RIGHT) ? rightLeg : leftLeg;

        ModaoKeyframeTrack trA, trB, trC;
        switch (snap.action) {
            case ModaoSwingState.ACTION_SLASH_2 -> {
                trA = snap.fast ? C2_FAST_A : C2_SLOW_A;
                trB = snap.fast ? C2_FAST_B : C2_SLOW_B;
                trC = snap.fast ? C2_FAST_C : C2_SLOW_C;
            }
            case ModaoSwingState.ACTION_SLASH_3 -> {
                trA = snap.fast ? C3_FAST_A : C3_SLOW_A;
                trB = snap.fast ? C3_FAST_B : C3_SLOW_B;
                trC = snap.fast ? C3_FAST_C : C3_SLOW_C;
            }
            default -> {
                trA = snap.fast ? C1_FAST_A : C1_SLOW_A;
                trB = snap.fast ? C1_FAST_B : C1_SLOW_B;
                trC = snap.fast ? C1_FAST_C : C1_SLOW_C;
            }
        }

        float[] a = trA.sample(snap.progress, new float[6]);
        float[] b = trB.sample(snap.progress, new float[6]);
        float[] c = trC.sample(snap.progress, new float[6]);
        float[] itemAngles = sampleThirdPersonItemAngles(snap);

        float[] cur = new float[] {
                a[0], a[1], a[2], a[3], a[4], a[5],
                b[0], b[1], b[2], b[3], b[4],
                c[0], c[1], b[5], itemAngles[0], itemAngles[1],
                c[3], c[4], c[5]
        };
        if (snap.blendAlpha < 1.0F) {
            float k = ModaoKeyframeTrack.ease(snap.blendAlpha, Ease.SMOOTHERSTEP);
            for (int i = 0; i < ModaoSwingState.TP_POSE_LEN; i++) {
                cur[i] = Mth.lerp(k, snap.fromTpPose[i], cur[i]);
            }
        }
        ModaoSwingState.recordLiveThirdPersonPose(entityId, cur);

        body.yRot = cur[3] * s;
        body.xRot += cur[4];
        body.zRot = cur[5] * s;

        float shiftX = cur[8] * s;
        float sinkY = isCrouching ? Math.min(0.0F, cur[9]) : cur[9];
        float shiftZ = cur[10];
        float hipYaw = body.yRot * 0.52F;

        solveConnectedJoints(head, body, rightArm, leftArm, rightLeg, leftLeg,
                shiftX, sinkY, shiftZ, hipYaw);

        head.yRot = ModaoKeyframeTrack.clamp(head.yRot + cur[16] * s, -1.35F, 1.35F);
        head.xRot = ModaoKeyframeTrack.clamp(head.xRot + cur[17], -1.15F, 1.15F);
        head.zRot += cur[18] * s;

        mainPart.xRot = cur[0];
        mainPart.yRot = cur[1] * s;
        mainPart.zRot = cur[2] * s;

        if (offHandEmpty) {
            solveOffHandGripIK(mainPart, offPart, s, cur[15], cur[14]);
        } else {
            offPart.xRot = cur[6];
            offPart.yRot = (snap.action == ModaoSwingState.ACTION_SLASH_3 && !snap.fast
                    ? -0.20F : -0.45F * Mth.cos(cur[3])) * s;
            offPart.zRot = cur[7] * s;
        }

        float moveMix = ModaoKeyframeTrack.clamp(walkSpeed * 1.1F, 0.0F, 1.0F);
        float combatWeight = Mth.lerp(moveMix, 1.0F, 0.55F);
        float vanillaKeep = moveMix * 0.55F;

        leadLeg.xRot = ModaoKeyframeTrack.clamp(leadLeg.xRot * vanillaKeep + cur[11] * combatWeight, -1.25F, 1.25F);
        leadLeg.yRot = c[2] * s * combatWeight + hipYaw * 0.35F;
        leadLeg.zRot = +cur[13] * s * combatWeight;

        trailLeg.xRot = ModaoKeyframeTrack.clamp(trailLeg.xRot * vanillaKeep + cur[12] * combatWeight, -1.25F, 1.25F);
        trailLeg.yRot = -c[2] * s * combatWeight + hipYaw * 0.35F;
        trailLeg.zRot = -cur[13] * s * combatWeight;
    }

    // =========================================================================
    // 3. THIRD-PERSON ITEM TRANSFORM (Vanilla Firefly Alignment + YSM 2.6.5 Fallback!)
    // =========================================================================
    public static void applyThirdPersonItemTransform(PoseStack poseStack, HumanoidArm arm,
                                                     boolean vanillaPosed, int bladeState,
                                                     boolean charging, ActionSnapshot snap,
                                                     ThousandBladesEntity liveSwarm) {
        float s = (arm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        if (liveSwarm != null && liveSwarm.getMode() == ThousandBladesEntity.MODE_STAGE1_SLASH) {
            int s1Beat = liveSwarm.getStage1Beat();
            boolean s1Chained = liveSwarm.isStage1Chained();
            float s1Age = liveSwarm.getSmoothClientAge();
            float engage = ThousandBladesEntity.sampleStage1EngageBlend(s1Beat, s1Age, s1Chained);
            float[] ang = new float[3];
            ThousandBladesEntity.sampleStage1Angles(s1Beat, s1Age, s1Chained, ang);
            if (vanillaPosed) {
                poseStack.mulPose(Axis.XP.rotationDegrees(-74.0F * engage));
                poseStack.mulPose(Axis.YP.rotationDegrees((ang[2] * 0.5F) * engage * s));
            } else {
                // YSM 2.6.5 fallback: drive full 3-beat diagonal yaw + pitch sweep on the sword!
                poseStack.mulPose(Axis.YP.rotationDegrees(-ang[0] * engage));
                poseStack.mulPose(Axis.XP.rotationDegrees((-74.0F - ang[1] * 0.85F) * engage));
                poseStack.mulPose(Axis.YP.rotationDegrees((ang[2] * 0.5F) * engage * s));
            }
            return;
        }
        if (snap != null) {
            if (snap.isNormalSlash()) {
                if (vanillaPosed) {
                    // Exact Firefly Sword 3P blade-edge alignment (native -Z purple sharp edge leads directly into cut!)
                    float[] angles = sampleThirdPersonItemAngles(snap);
                    poseStack.mulPose(Axis.XP.rotationDegrees(angles[1]));
                    poseStack.mulPose(Axis.YP.rotationDegrees(angles[0] * s));
                } else {
                    // YSM 2.6.5 item-level dramatic Firefly-style 3-hit sweep fallback
                    float p = snap.progress;
                    float wEnd = snap.fast ? 0.14F : 0.25F;
                    float cEnd = snap.fast ? 0.60F : 0.58F;
                    float hEnd = 0.75F;
                    float cutT = p < wEnd ? 0.0F : (p < cEnd ? ModaoKeyframeTrack.ease((p - wEnd) / (cEnd - wEnd), Ease.IN_OUT_CUBIC) : 1.0F);
                    float env = p < wEnd ? ModaoKeyframeTrack.ease(p / wEnd, Ease.IN_OUT_CUBIC)
                            : (p < hEnd ? 1.0F : 1.0F - ModaoKeyframeTrack.ease((p - hEnd) / (1.0F - hEnd), Ease.SMOOTHERSTEP));
                    switch (snap.action) {
                        case ModaoSwingState.ACTION_SLASH_2 -> {
                            poseStack.mulPose(Axis.ZP.rotationDegrees(+38.0F * s * env));
                            poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(cutT, +62.0F, -78.0F) * env));
                            poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(cutT, -45.0F, +55.0F) * s * env));
                        }
                        case ModaoSwingState.ACTION_SLASH_3 -> {
                            poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(cutT, -88.0F, +82.0F) * env));
                        }
                        default -> {
                            poseStack.mulPose(Axis.ZP.rotationDegrees(-38.0F * s * env));
                            poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(cutT, -78.0F, +64.0F) * env));
                            poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(cutT, +45.0F, -55.0F) * s * env));
                        }
                    }
                }
                return;
            }
            return;
        }
        if (bladeState == ModaoClientState.STATE_SHATTERED) {
            poseStack.mulPose(Axis.XP.rotationDegrees(52.0F));
        } else if (charging) {
            poseStack.mulPose(Axis.XP.rotationDegrees(26.0F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(22.0F * s));
        } else if (vanillaPosed) {
            // Firefly Sword idle item orientation matching solveOffHandGripIK
            poseStack.mulPose(Axis.XP.rotationDegrees(-12.0F));
            poseStack.mulPose(Axis.YP.rotationDegrees(+10.0F * s));
        }
    }

    // =========================================================================
    // 4. DELAYED CUT-LAUNCH TRANSLUCENT PURPLE CRESCENT SLASH-ARC VFX (1P & 3P!)
    // =========================================================================
    public static void checkAndSpawnDelayedVfx(LivingEntity entity, ActionSnapshot snap) {
        if (snap == null || !snap.isNormalSlash()) {
            return;
        }
        if (!ModaoSwingState.consumeVfxIfReady(entity.getId(), snap.progress)) {
            return;
        }
        spawnSyncedSlashVfx(entity, snap.offHand, snap.action, snap.fast);
    }

    /** Translucent amethyst crescent slash-arc emitted on each of Stage 1's 3 diagonal whip-slash beats! */
    public static void spawnStage1BeatArc(LivingEntity owner, int beat) {
        Level level = owner.level();
        if (!level.isClientSide()) {
            return;
        }
        float yaw = owner.getYRot();
        float pitch = ModaoKeyframeTrack.clamp(owner.getXRot() * 0.55F, -28.0F, 28.0F);
        Vec3 forward = Vec3.directionFromRotation(pitch, yaw).normalize();
        Vec3 pos = owner.getEyePosition().add(0.0, -0.22, 0.0).add(forward.scale(0.95));

        float scale, roll, duration;
        boolean mirror;
        switch (beat) {
            case 1 -> {
                // Beat 1: Bottom-Right -> Top-Left ascending diagonal sweep
                scale = 3.10F;
                roll = +28.0F;
                duration = 8.0F;
                mirror = false;
            }
            case 2 -> {
                // Beat 2: Mid-Lower-Left -> Mid-Upper-Right rising reverse diagonal slash
                scale = 3.25F;
                roll = -18.0F;
                duration = 8.0F;
                mirror = true;
            }
            default -> {
                // Beat 3: Upper-Mid-Right -> Lower-Mid-Left heavy finishing cleave
                scale = 3.55F;
                roll = -32.0F;
                duration = 9.0F;
                mirror = false;
            }
        }
        level.addParticle(
                new ModaoSlashParticleOptions(scale, yaw, pitch, roll, duration, mirror),
                pos.x, pos.y, pos.z, 0.0, 0.0, 0.0
        );
    }

    private static void spawnSyncedSlashVfx(LivingEntity entity, boolean offhand, int combo, boolean fast) {
        Level level = entity.level();
        if (!level.isClientSide()) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        boolean isFirstPerson = (entity == mc.player) && mc.options.getCameraType().isFirstPerson();

        float yaw, pitch;
        Vec3 slashPos, forward;
        if (isFirstPerson) {
            yaw = entity.getYRot();
            pitch = entity.getXRot();
            forward = entity.getLookAngle().normalize();
            slashPos = entity.getEyePosition().add(0.0, -0.20, 0.0).add(forward.scale(0.38));
        } else {
            yaw = entity.yBodyRot;
            pitch = ModaoKeyframeTrack.clamp(entity.getXRot() * 0.25F, -14.0F, 14.0F);
            forward = Vec3.directionFromRotation(pitch, yaw).normalize();
            double baseH = (combo == ModaoSwingState.ACTION_SLASH_3 && !fast) ? 1.44 : 1.28;
            double lungeFwd = fast ? 0.36 : 0.52;
            slashPos = new Vec3(entity.getX(), entity.getY() + baseH, entity.getZ()).add(forward.scale(lungeFwd));
        }

        float flip = offhand ? -1.0F : 1.0F;
        float scale, roll, durationTicks;
        boolean mirror;
        switch (combo) {
            case ModaoSwingState.ACTION_SLASH_2 -> {
                scale = fast ? 1.82F : 2.22F;
                roll = (fast ? -24.0F : -28.0F) * flip;
                durationTicks = fast ? 5.0F : 7.0F;
                mirror = !offhand;
            }
            case ModaoSwingState.ACTION_SLASH_3 -> {
                scale = fast ? 1.92F : 2.38F;
                roll = (fast ? -52.0F : -90.0F) * flip;
                durationTicks = fast ? 5.0F : 8.0F;
                mirror = offhand;
            }
            default -> {
                scale = fast ? 1.82F : 2.22F;
                roll = (fast ? -24.0F : -28.0F) * flip;
                durationTicks = fast ? 5.0F : 7.0F;
                mirror = offhand;
            }
        }

        level.addParticle(
                new ModaoSlashParticleOptions(scale, yaw, pitch, roll, durationTicks, mirror),
                slashPos.x, slashPos.y, slashPos.z, 0.0, 0.0, 0.0
        );

        float soundPitch;
        float volume;
        if (fast) {
            soundPitch = switch (combo) {
                case ModaoSwingState.ACTION_SLASH_2 -> 1.42F;
                case ModaoSwingState.ACTION_SLASH_3 -> 1.24F;
                default -> 1.32F;
            };
            volume = 0.50F;
        } else {
            soundPitch = switch (combo) {
                case ModaoSwingState.ACTION_SLASH_2 -> 1.05F;
                case ModaoSwingState.ACTION_SLASH_3 -> 0.76F;
                default -> 0.92F;
            };
            volume = 0.74F;
        }
        level.playLocalSound(entity.getX(), entity.getY(), entity.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, volume, soundPitch, false);
    }
}
