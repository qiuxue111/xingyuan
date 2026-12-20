package com.castoricescythe.client;

import com.castoricescythe.core.CastoriceSwingState;
import com.castoricescythe.core.CastoriceSwingState.SwingSnapshot;
import com.castoricescythe.item.CastoricePolluxScytheItem;
import com.castoricescythe.network.ScytheSwingPayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinematics-verified 1st-person & 3rd-person scythe animator featuring:
 * - Calibrated 1st-person player hand/arm gripping Castorice's scythe shaft (Hold-My-Items / Firefly Sword style!)
 * - Wrist-decoupled 360° Scythe Twirls: during 360° recovery twirls & charge spins, the player's hand stays naturally poised
 *   at the shaft grip pivot while the glowing amethyst scythe spins 360° right between their fingers (zero broken-elbow spin!)
 * - Fast vs Slow cadence for BOTH attacks AND independent 360° recovery twirls + 60+ FPS Charge Scythe-Twirl!
 */
public final class CastoriceSlashAnimator {
    public static boolean isRenderingFirstPersonHand = false;

    // Exact 3D-calibrated shaft grip pivot in 1P local hand PoseStack space (verified in Python against body.obj!)
    private static final float FP_GRIP_PIVOT_X = -0.0467F;
    private static final float FP_GRIP_PIVOT_Y =  0.0566F;
    private static final float FP_GRIP_PIVOT_Z = -0.0857F;

    private static final long VANILLA_POSE_TTL_NANOS = 120_000_000L;
    private static final Map<Integer, Long> VANILLA_HUMANOID_POSED_NANOS = new ConcurrentHashMap<>();
    private static final Map<Integer, Long> ENTITY_CHARGE_START_NANOS = new ConcurrentHashMap<>();

    // =========================================================================
    // 1. FIRST-PERSON SPRING CAMERA INERTIA + 60+ FPS CHARGE SCYTHE-TWIRL!
    // =========================================================================
    private static float prevYaw = 0.0F;
    private static float prevPitch = 0.0F;
    private static float springYaw = 0.0F;
    private static float springPitch = 0.0F;
    private static float velYaw = 0.0F;
    private static float velPitch = 0.0F;
    private static long lastFrameNanos = 0L;
    private static long fpChargeStartNanos = 0L;
    private static boolean fpChargeSfxPlayed = false;

    // Pending extra scythe-only spin around the palm pivot (applied AFTER rendering player's 1P hand and BEFORE renderItem!)
    private static final Quaternionf pendingFpExtraSpinRight = new Quaternionf();
    private static final Quaternionf pendingFpExtraSpinLeft = new Quaternionf();

    private CastoriceSlashAnimator() {
    }

    public static void markVanillaHumanoidPosed(int entityId) {
        long now = System.nanoTime();
        if (VANILLA_HUMANOID_POSED_NANOS.size() > 256) {
            VANILLA_HUMANOID_POSED_NANOS.entrySet().removeIf(e -> (now - e.getValue()) > 5_000_000_000L);
        }
        VANILLA_HUMANOID_POSED_NANOS.put(entityId, now);
    }

    public static boolean wasVanillaHumanoidPosedRecently(int entityId) {
        Long ts = VANILLA_HUMANOID_POSED_NANOS.get(entityId);
        return ts != null && (System.nanoTime() - ts) <= VANILLA_POSE_TTL_NANOS;
    }

    /**
     * Exact 3D-calibrated 1st-person player arm transform wrapping the player's fist directly onto Castorice's scythe shaft!
     */
    public static void applyFirstPersonHandGripTransform(PoseStack poseStack, int armSign) {
        float s = (float) armSign;
        poseStack.translate(-0.012F * s, 0.027F, -0.066F);
        poseStack.mulPose(Axis.YP.rotationDegrees(26.0F * s));
        poseStack.mulPose(Axis.XP.rotationDegrees(116.0F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(176.0F * s));
        poseStack.scale(0.62F, 0.62F, 0.62F);
        poseStack.translate(0.375F * s, -0.6375F, 0.0F);
    }

    /**
     * Applies the wrist-decoupled 360° scythe-only spin RIGHT AROUND THE PLAYER'S FIST PIVOT (after rendering the hand,
     * immediately before renderItem), so the scythe spins 360° seamlessly through the player's steady palm!
     */
    public static void applyFirstPersonExtraScytheSpin(PoseStack poseStack, int armSign) {
        Quaternionf q = (armSign >= 0) ? pendingFpExtraSpinRight : pendingFpExtraSpinLeft;
        // Fast skip if identity (normal idle, windup, cut, hold, catch, settle)
        if (Math.abs(q.w) > 0.99999F && Math.abs(q.x) < 1.0E-4F && Math.abs(q.y) < 1.0E-4F && Math.abs(q.z) < 1.0E-4F) {
            return;
        }
        float s = (float) armSign;
        poseStack.translate(FP_GRIP_PIVOT_X * s, FP_GRIP_PIVOT_Y, FP_GRIP_PIVOT_Z);
        poseStack.mulPose(q);
        poseStack.translate(-FP_GRIP_PIVOT_X * s, -FP_GRIP_PIVOT_Y, -FP_GRIP_PIVOT_Z);
    }

    private static void setPendingExtraSpin(int armSign, Quaternionf spin) {
        if (armSign >= 0) {
            pendingFpExtraSpinRight.set(spin);
        } else {
            pendingFpExtraSpinLeft.set(spin);
        }
    }

    public static void checkAndSendDelayedSwingVfx(LocalPlayer player) {
        if (player == null || player.isUsingItem()) {
            return;
        }
        SwingSnapshot snap = CastoriceSwingState.sampleActive(player.getId());
        if (snap == null) {
            return;
        }
        if (snap.combo != CastoriceSwingState.COMBO_CHARGED_CLEAVE
                && CastoriceSwingState.consumeVfxIfReady(player.getId(), snap.progress)) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.getConnection() != null) {
                PacketDistributor.sendToServer(new ScytheSwingPayload(snap.offHand, snap.combo));
            }
        }
        if (CastoriceSwingState.consumeTwirlSfxIfReady(player.getId(), snap.progress)) {
            float baseSweep = snap.combo == CastoriceSwingState.COMBO_HORIZONTAL_SWEEP ? 1.48F : 1.66F;
            float baseChime = snap.combo == CastoriceSwingState.COMBO_HORIZONTAL_SWEEP ? 1.56F : 1.82F;
            float tempoMul = snap.fast ? 1.12F : 0.94F;
            player.level().playLocalSound(
                    player.getX(), player.getY(), player.getZ(),
                    SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.28F, baseSweep * tempoMul, false
            );
            player.level().playLocalSound(
                    player.getX(), player.getY(), player.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.26F, baseChime * tempoMul, false
            );
        }
    }

    public static void applyFirstPersonIdleAndCharge(PoseStack poseStack, LocalPlayer player, int armSign, boolean activeSwing) {
        long now = System.nanoTime();
        float dt = (lastFrameNanos == 0L) ? 0.016F : Mth.clamp((now - lastFrameNanos) / 1.0E9F, 0.001F, 0.05F);
        lastFrameNanos = now;

        float curYaw = player.getYRot();
        float curPitch = player.getXRot();
        float dYaw = Mth.wrapDegrees(curYaw - prevYaw);
        float dPitch = curPitch - prevPitch;
        prevYaw = curYaw;
        prevPitch = curPitch;

        velYaw += (-dYaw * 0.48F) * 28.0F * dt;
        velPitch += (-dPitch * 0.40F) * 28.0F * dt;
        velYaw -= springYaw * 95.0F * dt;
        velPitch -= springPitch * 95.0F * dt;
        float damp = (float) Math.pow(0.08, dt);
        velYaw *= damp;
        velPitch *= damp;
        springYaw = Mth.clamp(springYaw + velYaw * dt, -11.0F, 11.0F);
        springPitch = Mth.clamp(springPitch + velPitch * dt, -8.5F, 8.5F);

        float s = (float) armSign;
        float timeSec = (float) ((now / 1.0E9) % 1000.0);
        float breathe = Mth.sin(timeSec * 2.1F) * 0.011F;
        float swayScale = activeSwing ? 0.14F : 1.0F;

        // Default extra spin to identity unless overridden by Charge or Active Swing Twirl
        setPendingExtraSpin(armSign, new Quaternionf());

        boolean charging = !activeSwing
                && player.isUsingItem()
                && player.getUseItem().getItem() instanceof CastoricePolluxScytheItem;

        if (charging) {
            if (fpChargeStartNanos == 0L) {
                fpChargeStartNanos = now;
                fpChargeSfxPlayed = false;
            }
            float chgSec = (float) ((now - fpChargeStartNanos) / 1.0E9);
            if (!fpChargeSfxPlayed && chgSec >= 0.03F) {
                fpChargeSfxPlayed = true;
                player.level().playLocalSound(
                        player.getX(), player.getY(), player.getZ(),
                        SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.30F, 1.62F, false
                );
            }

            // Stage 1 (0.00s -> 0.56s): Hand smoothly lifts & coils into poised diagonal ready stance,
            // while the SCYTHE ITSELF spins a crisp 360° clockwise right in the player's palm!
            float u = easeInOutCubic(Mth.clamp(chgSec / 0.56F, 0.0F, 1.0F));
            float sinU = Mth.sin(u * Mth.PI);
            float tremor = chgSec > 0.48F ? Mth.sin(timeSec * 46.0F) * 0.007F * Mth.clamp((chgSec - 0.48F) / 0.30F, 0.0F, 1.0F) : 0.0F;

            // Natural hand pose: Identity -> Poised Diagonal Ready Stance (-52° roll, +18° sweep) + sleek mid-spin wrist tilt
            Quaternionf readyHandQ = buildScytheSlashPlaneQuat(-52.0F, 18.0F, s);
            Quaternionf handChargeQ = new Quaternionf().slerp(readyHandQ, u);
            if (sinU > 0.01F) {
                handChargeQ.premul(new Quaternionf().rotateY(rad(sinU * 26.0F * s)));
            }

            // Wrist-decoupled 360° Charge Spin around the player's fist!
            // At u=0 -> 0° (identity); at u=1 -> -360° (identity -> seamless lock into ready stance!)
            Quaternionf extraSpinQ = new Quaternionf();
            float holdArcZ = 0.0F;
            if (chgSec < 0.56F) {
                extraSpinQ.rotateZ(rad(-360.0F * u * s));
            } else if (chgSec > 0.72F) {
                // Stage 2: Periodic rhythmic 360° axial crescent twirl between fingers while holding RMB!
                float cycle = (chgSec - 0.72F) % 1.48F;
                if (cycle < 0.88F) {
                    float hc = easeInOutCubic(cycle / 0.88F);
                    extraSpinQ.rotateY(rad(-360.0F * hc * s));
                    holdArcZ = -Mth.sin(hc * Mth.PI) * 0.14F;
                }
            }

            float px = -0.02F * u - sinU * 0.20F + tremor + springYaw * 0.0018F;
            float py = +0.16F * u + sinU * 0.14F + breathe * 0.65F;
            float pz = -0.22F * u - sinU * 0.36F + holdArcZ;

            setPendingExtraSpin(armSign, extraSpinQ);
            CastoriceSwingState.recordLiveChargePose(player.getId(), new Vector3f(px, py, pz), handChargeQ, extraSpinQ);

            poseStack.translate(px * s, py, pz);
            poseStack.mulPose(handChargeQ);
            return;
        }

        fpChargeStartNanos = 0L;
        fpChargeSfxPlayed = false;

        poseStack.translate(
                (springYaw * 0.0040F) * swayScale,
                (breathe + springPitch * 0.0030F) * swayScale,
                0.0F
        );
        poseStack.mulPose(Axis.YP.rotationDegrees((springYaw * 0.72F) * swayScale));
        poseStack.mulPose(Axis.XP.rotationDegrees((springPitch * 0.60F) * swayScale));
        poseStack.mulPose(Axis.ZP.rotationDegrees((-springYaw * 0.36F) * swayScale));
    }

    // =========================================================================
    // 2. FIRST-PERSON 6-PHASE RAZOR-PLANE RIG WITH WRIST-DECOUPLED 360° TWIRLS!
    // =========================================================================
    private static final int TWIRL_B1_AXIAL_ORBIT = 0;
    private static final int TWIRL_B2_FRONT_PINWHEEL = 1;
    private static final int TWIRL_CHARGED_PINWHEEL = 2;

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
            float twirlEnd,
            float catchEnd,
            float arcForwardPush,
            int twirlStyle,
            float catchRollDeg,
            float catchSweepDeg,
            float cx, float cy, float cz
    ) {}

    private static final FpSlashProfile FP_SLOW_B1 = new FpSlashProfile(
            -82.0F, -12.0F, -128.0F,
            +0.12F, -0.88F, +0.22F, +0.08F, -0.04F, -0.22F,
            0.087F, 0.204F, 0.276F, 0.745F, 0.867F, -0.12F,
            TWIRL_B1_AXIAL_ORBIT,
            -32.0F, +18.0F, -0.04F, +0.20F, -0.16F
    );
    private static final FpSlashProfile FP_FAST_B1 = new FpSlashProfile(
            -82.0F, -16.0F, -124.0F,
            +0.10F, -0.82F, +0.20F, +0.08F, -0.05F, -0.20F,
            0.064F, 0.207F, 0.286F, 0.729F, 0.857F, -0.10F,
            TWIRL_B1_AXIAL_ORBIT,
            -32.0F, +18.0F, -0.04F, +0.20F, -0.16F
    );

    private static final FpSlashProfile FP_SLOW_B2 = new FpSlashProfile(
            -32.0F, +18.0F, -108.0F,
            -0.04F, -0.78F, +0.20F, -0.10F, -0.16F, -0.22F,
            0.087F, 0.204F, 0.276F, 0.745F, 0.867F, -0.14F,
            TWIRL_B2_FRONT_PINWHEEL,
            -82.0F, -12.0F, +0.12F, +0.22F, -0.04F
    );
    private static final FpSlashProfile FP_FAST_B2 = new FpSlashProfile(
            -32.0F, +14.0F, -104.0F,
            -0.04F, -0.72F, +0.18F, -0.09F, -0.15F, -0.20F,
            0.064F, 0.207F, 0.286F, 0.729F, 0.857F, -0.11F,
            TWIRL_B2_FRONT_PINWHEEL,
            -82.0F, -12.0F, +0.12F, +0.22F, -0.04F
    );

    private static final FpSlashProfile FP_CHARGED = new FpSlashProfile(
            -52.0F, +18.0F, -134.0F,
            -0.02F, -0.88F, +0.18F, -0.14F, -0.20F, -0.26F,
            0.088F, 0.220F, 0.307F, 0.756F, 0.878F, -0.16F,
            TWIRL_CHARGED_PINWHEEL,
            -52.0F, +14.0F, +0.02F, +0.18F, -0.16F
    );

    private static Quaternionf makeScytheAlign(float s) {
        return new Quaternionf(0.23831F, -0.24174F * s, -0.00936F * s, 0.94058F);
    }

    private static Quaternionf buildScytheSlashPlaneQuat(float planeRollDeg, float sweepDeg, float s) {
        return new Quaternionf()
                .rotateZ(rad(planeRollDeg * s))
                .rotateX(rad(sweepDeg))
                .mul(makeScytheAlign(s));
    }

    public static void applyFirstPersonSlash(PoseStack poseStack, int entityId, int armSign, SwingSnapshot snap) {
        float s = (float) armSign;
        float p = snap.progress;

        FpSlashProfile prof = switch (snap.combo) {
            case CastoriceSwingState.COMBO_MOON_WHIRL -> snap.fast ? FP_FAST_B2 : FP_SLOW_B2;
            case CastoriceSwingState.COMBO_CHARGED_CLEAVE -> FP_CHARGED;
            default -> snap.fast ? FP_FAST_B1 : FP_SLOW_B1;
        };

        Vector3f targetPos = new Vector3f();
        Quaternionf targetHandRot;
        Quaternionf targetExtraSpin = new Quaternionf();
        Quaternionf identity = new Quaternionf();
        float overshoot = snap.fast ? -6.0F : -8.5F;

        float endX = prof.tx1 + (prof.tx1 - prof.tx0) * 0.04F;
        float endY = prof.ty1 + (prof.ty1 - prof.ty0) * 0.04F;
        float endZ = prof.tz1 + 0.02F;

        if (p < prof.windupEnd) {
            float u = easeInOutCubic(p / prof.windupEnd);
            targetPos.set(prof.tx0 * u, prof.ty0 * u, prof.tz0 * u);
            Quaternionf startQ = buildScytheSlashPlaneQuat(prof.planeRollDeg, prof.sweepStartDeg, s);
            targetHandRot = new Quaternionf(identity).slerp(startQ, u);
        } else if (p < prof.cutEnd) {
            float u = easeInOutCubic((p - prof.windupEnd) / (prof.cutEnd - prof.windupEnd));
            float sweep = Mth.lerp(u, prof.sweepStartDeg, prof.sweepEndDeg);
            float arcPush = Mth.sin(u * Mth.PI) * prof.arcForwardPush;
            targetPos.set(
                    Mth.lerp(u, prof.tx0, prof.tx1),
                    Mth.lerp(u, prof.ty0, prof.ty1),
                    Mth.lerp(u, prof.tz0, prof.tz1) + arcPush
            );
            targetHandRot = buildScytheSlashPlaneQuat(prof.planeRollDeg, sweep, s);
        } else if (p < prof.holdEnd) {
            float u = easeOutQuad((p - prof.cutEnd) / (prof.holdEnd - prof.cutEnd));
            float sweep = prof.sweepEndDeg + overshoot * u;
            targetPos.set(
                    Mth.lerp(u, prof.tx1, endX),
                    Mth.lerp(u, prof.ty1, endY),
                    Mth.lerp(u, prof.tz1, endZ)
            );
            targetHandRot = buildScytheSlashPlaneQuat(prof.planeRollDeg, sweep, s);
        } else if (p < prof.twirlEnd) {
            // Phase 4: WRIST-DECOUPLED INDEPENDENT 360° SIGNATURE SCYTHE TWIRL!
            // Player's arm glides naturally from Follow-Through -> Next-Beat Catch (NO broken elbow!),
            // while targetExtraSpin spins the scythe a full 360° right around the player's palm!
            float rawU = Mth.clamp((p - prof.holdEnd) / (prof.twirlEnd - prof.holdEnd), 0.0F, 1.0F);
            float u = snap.fast
                    ? easeInOutCubic(rawU)
                    : Mth.clamp(easeInOutCubic(rawU) + 0.055F * Mth.sin(rawU * Mth.TWO_PI), 0.0F, 1.0F);
            float sinArc = Mth.sin(u * Mth.PI);

            Quaternionf endQ = buildScytheSlashPlaneQuat(prof.planeRollDeg, prof.sweepEndDeg + overshoot, s);
            Quaternionf catchQ = buildScytheSlashPlaneQuat(prof.catchRollDeg, prof.catchSweepDeg, s);
            // Smooth natural wrist transition from cut follow-through directly to next-beat catch!
            targetHandRot = new Quaternionf(endQ).slerp(catchQ, u);

            if (prof.twirlStyle == TWIRL_B1_AXIAL_ORBIT) {
                // BEAT 1 INDEPENDENT TWIRL: Over-the-Top Forward 360° Crescent Wheel + 360° Axial Spin right in the player's palm!
                targetPos.set(
                        Mth.lerp(u, endX, prof.cx) + sinArc * 0.12F,
                        Mth.lerp(u, endY, prof.cy) + sinArc * 0.14F,
                        Mth.lerp(u, endZ, prof.cz) - sinArc * 0.42F
                );
                // Natural subtle wrist-flick pitch accompanying the spin
                targetHandRot.premul(new Quaternionf().rotateX(rad(-18.0F * sinArc)));
                // Scythe spins full 360° over-the-top wheel + axial twirl in aligned blade-plane around palm pivot!
                Quaternionf align = makeScytheAlign(s);
                Quaternionf alignInv = new Quaternionf(align).conjugate();
                targetExtraSpin.set(alignInv)
                        .rotateX(rad(-360.0F * u))
                        .rotateY(rad(-360.0F * u * s))
                        .mul(align);
            } else if (prof.twirlStyle == TWIRL_B2_FRONT_PINWHEEL) {
                // BEAT 2 INDEPENDENT TWIRL: Center-Screen 360° Front-Facing Clockwise Anime Crescent Pinwheel in the player's palm!
                targetPos.set(
                        Mth.lerp(u, endX, prof.cx) + sinArc * 0.08F,
                        Mth.lerp(u, endY, prof.cy) + sinArc * 0.24F,
                        Mth.lerp(u, endZ, prof.cz) - sinArc * 0.46F
                );
                // Present palm gently toward camera so the spinning 360° pinwheel shines in full silhouette!
                targetHandRot.premul(new Quaternionf().rotateY(rad(sinArc * 42.0F * s)));
                // Pure 360° front-facing clockwise pinwheel around the palm! (0° at u=0, -360°=0° at u=1 -> 100% seamless!)
                Quaternionf align = makeScytheAlign(s);
                Quaternionf alignInv = new Quaternionf(align).conjugate();
                targetExtraSpin.set(alignInv)
                        .rotateZ(rad(-360.0F * u * s))
                        .mul(align);
            } else {
                // CHARGED CLEAVE TWIRL: Grand 360° Clockwise Crescent Pinwheel!
                targetPos.set(
                        Mth.lerp(u, endX, prof.cx) + sinArc * 0.10F,
                        Mth.lerp(u, endY, prof.cy) + sinArc * 0.25F,
                        Mth.lerp(u, endZ, prof.cz) - sinArc * 0.48F
                );
                targetHandRot.premul(new Quaternionf().rotateY(rad(sinArc * 38.0F * s)));
                Quaternionf align = makeScytheAlign(s);
                Quaternionf alignInv = new Quaternionf(align).conjugate();
                targetExtraSpin.set(alignInv)
                        .rotateZ(rad(-360.0F * u * s))
                        .mul(align);
            }
        } else if (p < prof.catchEnd) {
            // Phase 5: NEXT-BEAT POISED CATCH STANCE ("承接蓄势定格") — fist & scythe locked tightly together!
            float u = easeOutQuad((p - prof.twirlEnd) / (prof.catchEnd - prof.twirlEnd));
            float catchBounce = Mth.sin(u * Mth.PI);
            float sweepRecoil = (prof.twirlStyle == TWIRL_B1_AXIAL_ORBIT ? -5.0F : +5.0F) * catchBounce;
            targetPos.set(
                    prof.cx + (prof.twirlStyle == TWIRL_B2_FRONT_PINWHEEL ? 0.025F * catchBounce : 0.0F),
                    prof.cy + (prof.twirlStyle == TWIRL_B1_AXIAL_ORBIT ? 0.025F * catchBounce : 0.0F),
                    prof.cz
            );
            targetHandRot = buildScytheSlashPlaneQuat(prof.catchRollDeg, prof.catchSweepDeg + sweepRecoil, s);
        } else {
            // Phase 6: Final weighted settle into calm Idle
            float u = smootherstep((p - prof.catchEnd) / (1.0F - prof.catchEnd));
            float settleDip = -Mth.sin(u * Mth.PI) * (1.0F - u) * 0.032F;
            targetPos.set(
                    prof.cx * (1.0F - u),
                    prof.cy * (1.0F - u) + settleDip,
                    prof.cz * (1.0F - u)
            );
            Quaternionf catchQ = buildScytheSlashPlaneQuat(prof.catchRollDeg, prof.catchSweepDeg, s);
            targetHandRot = new Quaternionf(catchQ).slerp(identity, u);
        }

        Vector3f finalPos;
        Quaternionf finalHandRot;
        Quaternionf finalExtraSpin;
        if (snap.blendAlpha < 1.0F) {
            float b = smootherstep(snap.blendAlpha);
            finalPos = new Vector3f(snap.fromFpPos).lerp(targetPos, b);
            finalHandRot = new Quaternionf(snap.fromFpRot).slerp(targetHandRot, b);
            finalExtraSpin = new Quaternionf(snap.fromFpExtraSpin).slerp(targetExtraSpin, b);
        } else {
            finalPos = targetPos;
            finalHandRot = targetHandRot;
            finalExtraSpin = targetExtraSpin;
        }

        setPendingExtraSpin(armSign, finalExtraSpin);
        CastoriceSwingState.recordLiveFirstPersonPose(entityId, finalPos, finalHandRot, finalExtraSpin);

        poseStack.translate(finalPos.x * s, finalPos.y, finalPos.z);
        poseStack.mulPose(finalHandRot);
    }

    // =========================================================================
    // 3. THIRD-PERSON VANILLA STEVE 6-BONE CHOREOGRAPHY + 3P CHARGE TWIRL!
    // =========================================================================
    public static void applyThirdPersonIdleOrCharge(
            ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm, ModelPart rightLeg, ModelPart leftLeg,
            HumanoidArm mainArm, float limbSwingAmount, boolean crouching, boolean charging, float chargeFrac
    ) {
        ModelPart main = (mainArm == HumanoidArm.RIGHT) ? rightArm : leftArm;
        ModelPart off = (mainArm == HumanoidArm.RIGHT) ? leftArm : rightArm;
        ModelPart frontLeg = (mainArm == HumanoidArm.RIGHT) ? leftLeg : rightLeg;
        ModelPart backLeg = (mainArm == HumanoidArm.RIGHT) ? rightLeg : leftLeg;
        float side = (mainArm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        float still = 1.0F - Mth.clamp(limbSwingAmount * 1.4F, 0.0F, 0.85F);

        if (charging) {
            float e = easeOutQuad(chargeFrac);
            body.yRot = side * Mth.lerp(e, 0.16F, 0.42F);
            body.xRot = (crouching ? 0.45F : 0.16F) * e;
            head.yRot -= body.yRot * 0.45F;
            main.xRot = Mth.lerp(e, -2.05F, -1.48F);
            main.yRot = side * Mth.lerp(e, 0.16F, 0.48F);
            main.zRot = side * Mth.lerp(e, 0.24F, 0.36F);
            off.xRot = -0.95F * e;
            off.yRot = side * -0.42F * e;
            off.zRot = -side * 0.18F * e;
            if (still > 0.15F) {
                frontLeg.xRot = Mth.lerp(still, frontLeg.xRot, -0.32F * e);
                backLeg.xRot = Mth.lerp(still, backLeg.xRot, 0.36F * e);
            }
            return;
        }

        float breath = Mth.sin((System.currentTimeMillis() % 100_000L) * 0.0022F) * 0.035F;
        body.yRot = side * 0.16F * still;
        head.yRot -= body.yRot * 0.65F;
        main.xRot = -2.05F + breath;
        main.yRot = side * 0.16F;
        main.zRot = side * (0.24F + breath * 0.4F);
        off.xRot = Mth.lerp(still, off.xRot, 0.12F);
        off.zRot = -side * (0.16F + breath * 0.3F);
        if (still > 0.15F && !crouching) {
            frontLeg.xRot = Mth.lerp(still, frontLeg.xRot, -0.14F);
            backLeg.xRot = Mth.lerp(still, backLeg.xRot, 0.16F);
        }
    }

    public static void applyThirdPersonSlash(
            ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm, ModelPart rightLeg, ModelPart leftLeg,
            HumanoidArm swingArm, float limbSwingAmount, SwingSnapshot snap
    ) {
        ModelPart main = (swingArm == HumanoidArm.RIGHT) ? rightArm : leftArm;
        ModelPart off = (swingArm == HumanoidArm.RIGHT) ? leftArm : rightArm;
        ModelPart frontLeg = (swingArm == HumanoidArm.RIGHT) ? leftLeg : rightLeg;
        ModelPart backLeg = (swingArm == HumanoidArm.RIGHT) ? rightLeg : leftLeg;
        float side = (swingArm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        float still = 1.0F - Mth.clamp(limbSwingAmount * 0.85F, 0.0F, 0.60F);
        float p = snap.progress;
        float wEnd = snap.fast ? 0.064F : 0.087F;
        float cEnd = snap.fast ? 0.207F : 0.204F;
        float hEnd = snap.fast ? 0.34F : 0.32F;
        float recEnd = snap.fast ? 0.86F : 0.88F;

        if (snap.combo == CastoriceSwingState.COMBO_HORIZONTAL_SWEEP) {
            if (p < wEnd) {
                float u = easeInOutCubic(p / wEnd);
                body.xRot = 0.14F * u;
                body.yRot = side * Mth.lerp(u, 0.16F, 0.58F);
                head.yRot -= body.yRot * 0.50F;
                main.xRot = Mth.lerp(u, -2.05F, -1.52F);
                main.yRot = side * Mth.lerp(u, 0.16F, 0.92F);
                main.zRot = side * Mth.lerp(u, 0.24F, 0.32F);
                off.xRot = Mth.lerp(u, 0.12F, -0.75F);
                off.yRot = side * -0.35F * u;
                off.zRot = -side * 0.20F;
            } else if (p < hEnd) {
                float u = easeInOutCubic(Mth.clamp((p - wEnd) / (cEnd - wEnd), 0.0F, 1.0F));
                body.xRot = Mth.lerp(u, 0.14F, 0.26F);
                body.yRot = side * Mth.lerp(u, 0.58F, -0.72F);
                head.yRot -= body.yRot * 0.55F;
                main.xRot = Mth.lerp(u, -1.52F, -1.56F);
                main.yRot = side * Mth.lerp(u, 0.92F, -0.95F);
                main.zRot = side * Mth.lerp(u, 0.32F, -0.18F);
                off.xRot = Mth.lerp(u, -0.75F, 0.50F);
                off.yRot = side * Mth.lerp(u, -0.35F, 0.20F);
                off.zRot = -side * 0.40F;
            } else {
                float u = smootherstep(Mth.clamp((p - hEnd) / (recEnd - hEnd), 0.0F, 1.0F));
                body.xRot = Mth.lerp(u, 0.26F, 0.0F);
                body.yRot = side * Mth.lerp(u, -0.72F, 0.16F);
                head.yRot -= body.yRot * 0.55F;
                main.xRot = Mth.lerp(u, -1.56F, -2.05F);
                main.yRot = side * Mth.lerp(u, -0.95F, 0.16F);
                main.zRot = side * Mth.lerp(u, -0.18F, 0.24F);
                off.xRot = Mth.lerp(u, 0.50F, 0.12F);
                off.yRot = side * Mth.lerp(u, 0.20F, 0.0F);
                off.zRot = -side * Mth.lerp(u, 0.40F, 0.16F);
            }
            float stride = Mth.sin(Mth.clamp(p / 0.52F, 0.0F, 1.0F) * Mth.PI);
            frontLeg.xRot = Mth.lerp(still, frontLeg.xRot, -0.45F * stride);
            backLeg.xRot = Mth.lerp(still, backLeg.xRot, 0.48F * stride);
        } else if (snap.combo == CastoriceSwingState.COMBO_MOON_WHIRL) {
            if (p < wEnd) {
                float u = easeInOutCubic(p / wEnd);
                body.xRot = -0.16F * u;
                body.yRot = side * Mth.lerp(u, 0.16F, 0.36F);
                head.yRot -= body.yRot * 0.45F;
                main.xRot = Mth.lerp(u, -2.05F, -2.88F);
                main.yRot = side * Mth.lerp(u, 0.16F, 0.10F);
                main.zRot = side * Mth.lerp(u, 0.24F, 0.14F);
                off.xRot = Mth.lerp(u, 0.12F, -1.35F);
                off.zRot = -side * 0.22F;
            } else if (p < hEnd) {
                float u = easeInOutCubic(Mth.clamp((p - wEnd) / (cEnd - wEnd), 0.0F, 1.0F));
                body.xRot = Mth.lerp(u, -0.16F, 0.36F);
                body.yRot = side * Mth.lerp(u, 0.36F, -0.62F);
                head.yRot -= body.yRot * 0.45F;
                main.xRot = Mth.lerp(u, -2.88F, -0.58F);
                main.yRot = side * Mth.lerp(u, 0.10F, -0.32F);
                main.zRot = side * Mth.lerp(u, 0.14F, -0.12F);
                off.xRot = Mth.lerp(u, -1.35F, 0.65F);
                off.zRot = -side * 0.45F;
            } else {
                float u = smootherstep(Mth.clamp((p - hEnd) / (recEnd - hEnd), 0.0F, 1.0F));
                body.xRot = Mth.lerp(u, 0.36F, 0.0F);
                body.yRot = side * Mth.lerp(u, -0.62F, 0.16F);
                head.yRot -= body.yRot * 0.45F;
                main.xRot = Mth.lerp(u, -0.58F, -2.05F);
                main.yRot = side * Mth.lerp(u, -0.32F, 0.16F);
                main.zRot = side * Mth.lerp(u, -0.12F, 0.24F);
                off.xRot = Mth.lerp(u, 0.65F, 0.12F);
                off.zRot = -side * Mth.lerp(u, 0.45F, 0.16F);
            }
            float stride = Mth.sin(Mth.clamp(p / 0.52F, 0.0F, 1.0F) * Mth.PI);
            frontLeg.xRot = Mth.lerp(still, frontLeg.xRot, -0.55F * stride);
            backLeg.xRot = Mth.lerp(still, backLeg.xRot, 0.58F * stride);
        } else {
            if (p < 0.088F) {
                float u = easeInOutCubic(p / 0.088F);
                body.xRot = -0.20F * u;
                body.yRot = side * Mth.lerp(u, 0.16F, 0.68F);
                head.yRot -= body.yRot * 0.50F;
                main.xRot = Mth.lerp(u, -1.65F, -2.85F);
                main.yRot = side * Mth.lerp(u, 0.16F, 0.48F);
                main.zRot = side * Mth.lerp(u, 0.24F, 0.42F);
                off.xRot = -1.45F * u;
                off.zRot = -side * 0.24F;
            } else if (p < 0.34F) {
                float u = easeInOutCubic(Mth.clamp((p - 0.088F) / 0.132F, 0.0F, 1.0F));
                body.xRot = Mth.lerp(u, -0.20F, 0.46F);
                body.yRot = side * Mth.lerp(u, 0.68F, -0.88F);
                head.yRot -= body.yRot * 0.55F;
                main.xRot = Mth.lerp(u, -2.85F, -0.35F);
                main.yRot = side * Mth.lerp(u, 0.48F, -0.58F);
                main.zRot = side * Mth.lerp(u, 0.42F, -0.25F);
                off.xRot = Mth.lerp(u, -1.45F, -0.68F);
                off.zRot = -side * 0.35F;
                frontLeg.xRot = Mth.lerp(still, frontLeg.xRot, Mth.lerp(u, 0.0F, -0.76F));
                backLeg.xRot = Mth.lerp(still, backLeg.xRot, Mth.lerp(u, 0.0F, 0.82F));
            } else {
                float u = smootherstep(Mth.clamp((p - 0.34F) / 0.54F, 0.0F, 1.0F));
                body.xRot = Mth.lerp(u, 0.46F, 0.0F);
                body.yRot = side * Mth.lerp(u, -0.88F, 0.16F);
                head.yRot -= body.yRot * 0.55F;
                main.xRot = Mth.lerp(u, -0.35F, -2.05F);
                main.yRot = side * Mth.lerp(u, -0.58F, 0.16F);
                main.zRot = side * Mth.lerp(u, -0.25F, 0.24F);
                off.xRot = Mth.lerp(u, -0.68F, 0.12F);
                off.zRot = -side * Mth.lerp(u, 0.35F, 0.16F);
                frontLeg.xRot = Mth.lerp(still, frontLeg.xRot, Mth.lerp(u, -0.76F, 0.0F));
                backLeg.xRot = Mth.lerp(still, backLeg.xRot, Mth.lerp(u, 0.82F, 0.0F));
            }
        }
    }

    public static void applyThirdPersonItemTransform(
            PoseStack poseStack, int entityId, HumanoidArm arm, boolean vanillaPosed,
            boolean charging, float chargeFrac, SwingSnapshot activeSnap
    ) {
        float side = (arm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;

        float chargeSpinSec = 0.0F;
        if (charging && activeSnap == null) {
            long now = System.nanoTime();
            long start = ENTITY_CHARGE_START_NANOS.computeIfAbsent(entityId, k -> now);
            chargeSpinSec = (float) ((now - start) / 1.0E9);
        } else {
            ENTITY_CHARGE_START_NANOS.remove(entityId);
        }

        if (!vanillaPosed) {
            if (activeSnap != null) {
                float p = activeSnap.progress;
                float wEnd = activeSnap.fast ? 0.064F : 0.087F;
                float cEnd = activeSnap.fast ? 0.207F : 0.204F;
                float hEnd = activeSnap.fast ? 0.34F : 0.32F;
                float env = smoothEnvelope(p, wEnd, hEnd);
                if (activeSnap.combo == CastoriceSwingState.COMBO_HORIZONTAL_SWEEP) {
                    poseStack.mulPose(Axis.ZP.rotationDegrees(side * (-82.0F * env)));
                    poseStack.mulPose(Axis.XP.rotationDegrees(110.0F * env));
                    poseStack.mulPose(Axis.YP.rotationDegrees(180.0F * env));
                } else if (activeSnap.combo == CastoriceSwingState.COMBO_MOON_WHIRL) {
                    float chopX = Mth.lerp(easeInOutCubic(Mth.clamp((p - wEnd) / (cEnd - wEnd), 0.0F, 1.0F)), 102.0F, 142.0F);
                    poseStack.mulPose(Axis.XP.rotationDegrees(chopX * env));
                    poseStack.mulPose(Axis.YP.rotationDegrees(180.0F * env));
                } else {
                    float cleaveX = Mth.lerp(easeInOutCubic(Mth.clamp((p - 0.088F) / 0.132F, 0.0F, 1.0F)), 102.0F, 136.0F);
                    poseStack.mulPose(Axis.ZP.rotationDegrees(side * (-36.0F * env)));
                    poseStack.mulPose(Axis.XP.rotationDegrees(cleaveX * env));
                    poseStack.mulPose(Axis.YP.rotationDegrees(180.0F * env));
                }
                return;
            }
            if (charging) {
                float spinU = easeInOutCubic(Mth.clamp(chargeSpinSec / 0.52F, 0.0F, 1.0F));
                poseStack.mulPose(Axis.XP.rotationDegrees(112.0F * spinU + 360.0F * spinU));
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F * spinU));
            }
            return;
        }

        if (activeSnap != null) {
            float p = activeSnap.progress;
            float wEnd = activeSnap.fast ? 0.064F : 0.087F;
            float cEnd = activeSnap.fast ? 0.207F : 0.204F;
            float hEnd = activeSnap.fast ? 0.34F : 0.32F;
            float recEnd = activeSnap.fast ? 0.86F : 0.88F;
            if (activeSnap.combo == CastoriceSwingState.COMBO_HORIZONTAL_SWEEP) {
                if (p < wEnd) {
                    float u = easeInOutCubic(p / wEnd);
                    poseStack.translate(0.0F, Mth.lerp(u, -0.14F, 0.0F), Mth.lerp(u, 0.20F, 0.0F));
                    poseStack.mulPose(Axis.ZP.rotationDegrees(side * Mth.lerp(u, -10.0F, -82.0F)));
                    poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(u, -86.0F, 92.0F)));
                    poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(u, 0.0F, 180.0F)));
                } else if (p < hEnd) {
                    poseStack.mulPose(Axis.ZP.rotationDegrees(side * -82.0F));
                    poseStack.mulPose(Axis.XP.rotationDegrees(92.0F));
                    poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
                } else {
                    float u = smootherstep(Mth.clamp((p - hEnd) / (recEnd - hEnd), 0.0F, 1.0F));
                    poseStack.translate(0.0F, Mth.lerp(u, 0.0F, -0.14F), Mth.lerp(u, 0.0F, 0.20F));
                    poseStack.mulPose(Axis.ZP.rotationDegrees(side * Mth.lerp(u, -82.0F, -10.0F)));
                    poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(u, 92.0F, -86.0F - 360.0F)));
                    poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(u, 180.0F, 360.0F)));
                }
            } else if (activeSnap.combo == CastoriceSwingState.COMBO_MOON_WHIRL) {
                if (p < wEnd) {
                    float u = easeInOutCubic(p / wEnd);
                    poseStack.translate(0.0F, Mth.lerp(u, -0.14F, 0.0F), Mth.lerp(u, 0.20F, 0.0F));
                    poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(u, -86.0F, 74.0F)));
                    poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(u, 0.0F, 180.0F)));
                } else if (p < hEnd) {
                    float u = easeInOutCubic(Mth.clamp((p - wEnd) / (cEnd - wEnd), 0.0F, 1.0F));
                    poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(u, 74.0F, 118.0F)));
                    poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
                } else {
                    float u = smootherstep(Mth.clamp((p - hEnd) / (recEnd - hEnd), 0.0F, 1.0F));
                    poseStack.translate(0.0F, Mth.lerp(u, 0.0F, -0.14F), Mth.lerp(u, 0.0F, 0.20F));
                    poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(u, 118.0F, -86.0F - 360.0F)));
                    poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(u, 180.0F, 360.0F)));
                }
            } else {
                if (p < 0.088F) {
                    float u = easeInOutCubic(p / 0.088F);
                    poseStack.mulPose(Axis.ZP.rotationDegrees(side * Mth.lerp(u, 0.0F, -28.0F)));
                    poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(u, 92.0F, 74.0F)));
                    poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
                } else if (p < 0.34F) {
                    float u = easeInOutCubic(Mth.clamp((p - 0.088F) / 0.132F, 0.0F, 1.0F));
                    poseStack.mulPose(Axis.ZP.rotationDegrees(side * Mth.lerp(u, -28.0F, -45.0F)));
                    poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(u, 74.0F, 128.0F)));
                    poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
                } else {
                    float u = smootherstep(Mth.clamp((p - 0.34F) / 0.54F, 0.0F, 1.0F));
                    poseStack.translate(0.0F, Mth.lerp(u, 0.0F, -0.14F), Mth.lerp(u, 0.0F, 0.20F));
                    poseStack.mulPose(Axis.ZP.rotationDegrees(side * Mth.lerp(u, -45.0F, -10.0F)));
                    poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(u, 128.0F, -86.0F - 360.0F)));
                    poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(u, 180.0F, 360.0F)));
                }
            }
            return;
        }

        if (charging) {
            float spinU = easeInOutCubic(Mth.clamp(chargeSpinSec / 0.52F, 0.0F, 1.0F));
            poseStack.translate(0.0F, Mth.lerp(spinU, -0.14F, 0.0F), Mth.lerp(spinU, 0.20F, 0.0F));
            poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(spinU, -86.0F, 92.0F + 360.0F)));
            poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(spinU, 0.0F, 180.0F)));
            return;
        }

        poseStack.translate(0.0F, -0.14F, 0.20F);
        poseStack.mulPose(Axis.XP.rotationDegrees(-86.0F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(side * -10.0F));
    }

    private static float smoothEnvelope(float p, float rampInEnd, float rampOutStart) {
        if (p < rampInEnd) {
            return easeOutQuad(p / rampInEnd);
        }
        if (p > rampOutStart) {
            return 1.0F - smootherstep(Mth.clamp((p - rampOutStart) / (0.86F - rampOutStart), 0.0F, 1.0F));
        }
        return 1.0F;
    }

    private static float easeOutQuad(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return 1.0F - (1.0F - t) * (1.0F - t);
    }

    private static float easeInOutCubic(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t < 0.5F
                ? 4.0F * t * t * t
                : 1.0F - 4.0F * (1.0F - t) * (1.0F - t) * (1.0F - t);
    }

    private static float smootherstep(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F);
    }

    private static float rad(float deg) {
        return deg * (Mth.PI / 180.0F);
    }
}
