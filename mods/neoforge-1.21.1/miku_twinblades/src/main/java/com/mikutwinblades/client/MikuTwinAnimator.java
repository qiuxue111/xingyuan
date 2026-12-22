package com.mikutwinblades.client;

import com.mikutwinblades.core.MikuTwinClientState;
import com.mikutwinblades.core.MikuTwinClientState.HandAnimState;
import com.mikutwinblades.core.MikuTwinClientState.PlayerVisualState;
import com.mikutwinblades.core.MikuTwinPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 60-240 FPS Dual Reverse-Grip Choreography Engine for Miku Twin Tang-Dao · 01:
 * - Idle Stance: Both hands in crisp REVERSE GRIP (反握, blade extending backward/downward along outer forearm),
 *   RIGHT hand poised forward-ready (右手在前), LEFT hand poised back-lower (左手在后).
 * - ① Throw Windup & Whip: Pull right hand crisply right-back (蓄力), then whip violently forward-left in an arc
 *   to release the spinning boomerang blade (②); left hand chains with the matching arc whip!
 * - ③ Catch Recoil: Crisp wrist snap as each returning blade zips in from the left back into reverse grip!
 */
public final class MikuTwinAnimator {
    public static boolean isRenderingFirstPersonHand = false;

    private static final long VANILLA_POSE_TTL_NANOS = 120_000_000L;
    private static final Map<Integer, Long> VANILLA_POSED_NANOS = new ConcurrentHashMap<>();

    // First-person subtle camera inertia spring & smooth sprinting dual-reverse-grip state
    private static float prevYaw = 0.0F;
    private static float prevPitch = 0.0F;
    private static float springYaw = 0.0F;
    private static float springPitch = 0.0F;
    private static float sprintBlend = 0.0F;
    private static float sprintPhase = 0.0F;
    private static float rightHandSprintBlend = 0.0F;
    private static float leftHandSprintBlend = 0.0F;
    private static float rightHandBeamBlend = 0.0F;
    private static float smoothedMoveSpeed = 0.28F;
    private static long lastFrameNanos = 0L;

    private MikuTwinAnimator() {
    }

    public static void markVanillaHumanoidPosed(int entityId) {
        long now = MikuTwinClientState.animationNanos();
        if (VANILLA_POSED_NANOS.size() > 256) {
            VANILLA_POSED_NANOS.entrySet().removeIf(e -> (now - e.getValue()) > 5_000_000_000L);
        }
        VANILLA_POSED_NANOS.put(entityId, now);
    }

    public static boolean wasVanillaHumanoidPosedRecently(int entityId) {
        Long ts = VANILLA_POSED_NANOS.get(entityId);
        return ts != null && (MikuTwinClientState.animationNanos() - ts) <= VANILLA_POSE_TTL_NANOS;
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

    // =========================================================================
    // 1. FIRST-PERSON ASYMMETRIC DUAL STANCE & THROW-CATCH ANIMATION
    //    Verified pixel-accurately via exact 70-deg FOV PoseStack simulation:
    //    - RIGHT HAND (在前 · 反握): thumb inward holding pommel, pinky outward launching blade ~+28° up-right,
    //      SPINE OUTWARD (刀背在外), CUTTING EDGE INWARD (刀刃在内)!
    //    - LEFT HAND (在后 · 正握): matches Photo 2 — pinky lower-left on pommel, thumb upper-right launching blade
    //      ~+26° up-right across left viewport, SPINE INWARD (刀背在内), CUTTING EDGE OUTWARD (刀刃在外)!
    //    - Both fist centers and handle grip centers are locked identically at local (0, 0, 0) -> ZERO detachment!
    // =========================================================================
    public static void applyFirstPersonPose(PoseStack poseStack, LocalPlayer player, HumanoidArm arm, float equipProgress) {
        long now = MikuTwinClientState.animationNanos();
        if (arm == player.getMainArm()) {
            updateSpring(player, now);
        }

        boolean isLeft = (arm == HumanoidArm.LEFT);
        float s = isLeft ? -1.0F : 1.0F;
        float timeSec = (float) ((now / 1.0E9) % 1000.0);

        PlayerVisualState st = MikuTwinClientState.getIfPresent(player.getId());
        HandAnimState hand = (st == null) ? null : (isLeft ? st.left : st.right);
        HandAnimState otherHand = (st == null) ? null : (isLeft ? st.right : st.left);
        int phase = (hand == null) ? MikuTwinPhase.IN_HAND : hand.phase;

        // Subtle airy breathing + camera sway
        float breathY = Mth.sin(timeSec * 2.5F + (isLeft ? 1.4F : 0.0F)) * 0.011F;
        float swayX = Mth.clamp(springYaw * 0.0022F, -0.055F, 0.055F);
        float swayY = Mth.clamp(springPitch * 0.0018F, -0.045F, 0.045F);
        float effectiveEquip = (phase == MikuTwinPhase.IN_HAND) ? equipProgress : 0.0F;

        // Exact calibrated Fist/Grip Origin in camera space (+X right, +Y up, -Z forward):
        // Idle:   v17-B Right (+0.28, -0.30, -0.62) + v16-A Left (-0.44, -0.34, -0.68)
        // Sprint: Symmetric Dual Reverse-Grip (+0.34, -0.32, -0.64) / (-0.34, -0.32, -0.64) + lively running arm stride!
        float handSprint = (phase == MikuTwinPhase.IN_HAND) ? smooth(sprintBlend) : 0.0F;
        if (isLeft) {
            leftHandSprintBlend = handSprint;
        } else {
            rightHandSprintBlend = handSprint;
            rightHandBeamBlend = 0.0F;
        }

        float idleTx = isLeft ? -0.44F : 0.28F;
        float idleTy = isLeft ? -0.34F : -0.30F;
        float idleTz = isLeft ? -0.68F : -0.62F;

        // Natural human running posture: hands tucked further back at flanks, thumbs UP, blade tips pointing DOWN!
        float sprintTx = isLeft ? -0.50F : 0.50F;
        float sprintTy = -0.24F;
        float sprintTz = -0.54F;

        float tx = Mth.lerp(handSprint, idleTx, sprintTx);
        float ty = Mth.lerp(handSprint, idleTy, sprintTy) + breathY * (1.0F - handSprint * 0.7F) - effectiveEquip * 0.48F + swayY;
        float tz = Mth.lerp(handSprint, idleTz, sprintTz);

        float rx = 0.0F;
        float ry = 0.0F;
        float rz = 0.0F;

        if (handSprint > 0.001F) {
            // Authentic opposite-phase human running arm swing scaling dynamically with actual movement speed!
            float speedAmp = Mth.clamp(smoothedMoveSpeed / 0.28F, 0.72F, 1.32F);
            float phaseAngle = sprintPhase + (isLeft ? Mth.PI : 0.0F);
            float stride = Mth.sin(phaseAngle);
            float bounce = Math.abs(Mth.cos(sprintPhase));
            tx += (-s * 0.062F * stride * speedAmp) * handSprint;
            ty += (0.105F * stride - 0.030F * bounce) * speedAmp * handSprint;
            tz += (-0.105F * stride * speedAmp) * handSprint;
            rx += (15.0F * stride * speedAmp) * handSprint;
            ry += (s * 8.0F * stride * speedAmp) * handSprint;
            rz += (-s * 4.5F * stride * speedAmp) * handSprint;
        }

        double windupSec = MikuTwinClientState.windupDurationSec(st);
        double catchSec = MikuTwinClientState.catchDurationSec(st);

        if (phase == MikuTwinPhase.WINDUP_THROW && hand != null) {
            float t = hand.phaseProgress(now, windupSec);
            if (!isLeft) {
                // ① RIGHT HAND: pull crisply RIGHT-BACK (0.00..0.44) -> explosive curved whip FORWARD-LEFT (0.44..0.78) -> follow-through!
                if (t < 0.44F) {
                    float w = easeInOutQuad(t / 0.44F);
                    tx += 0.34F * w;
                    ty += 0.10F * w;
                    tz += 0.22F * w;
                    rx += 12.0F * w;
                    ry += -52.0F * w;
                    rz += -24.0F * w;
                } else if (t < 0.78F) {
                    float w = easeOutCubic((t - 0.44F) / 0.34F);
                    tx += Mth.lerp(w, 0.34F, -0.52F);
                    ty += Mth.lerp(w, 0.10F, -0.02F) + Mth.sin(w * Mth.PI) * 0.07F;
                    tz += Mth.lerp(w, 0.22F, -0.34F);
                    rx += Mth.lerp(w, 12.0F, -22.0F);
                    ry += Mth.lerp(w, -52.0F, 66.0F);
                    rz += Mth.lerp(w, -24.0F, 28.0F);
                } else {
                    float w = smooth((t - 0.78F) / 0.22F);
                    tx += Mth.lerp(w, -0.52F, -0.08F);
                    ty += Mth.lerp(w, -0.02F, -0.09F);
                    tz += Mth.lerp(w, -0.34F, -0.06F);
                    rx += Mth.lerp(w, -22.0F, -10.0F);
                    ry += Mth.lerp(w, 66.0F, 18.0F);
                    rz += Mth.lerp(w, 28.0F, 8.0F);
                }
            } else {
                // LEFT HAND CHAIN THROW: matching brisk windup back-left -> curved whip forward-right!
                if (t < 0.44F) {
                    float w = easeInOutQuad(t / 0.44F);
                    tx += -0.30F * w;
                    ty += 0.12F * w;
                    tz += 0.20F * w;
                    rx += 12.0F * w;
                    ry += 50.0F * w;
                    rz += 24.0F * w;
                } else if (t < 0.78F) {
                    float w = easeOutCubic((t - 0.44F) / 0.34F);
                    tx += Mth.lerp(w, -0.30F, 0.54F);
                    ty += Mth.lerp(w, 0.12F, 0.02F) + Mth.sin(w * Mth.PI) * 0.07F;
                    tz += Mth.lerp(w, 0.20F, -0.36F);
                    rx += Mth.lerp(w, 12.0F, -20.0F);
                    ry += Mth.lerp(w, 50.0F, -64.0F);
                    rz += Mth.lerp(w, 24.0F, -28.0F);
                } else {
                    float w = smooth((t - 0.78F) / 0.22F);
                    tx += Mth.lerp(w, 0.54F, 0.08F);
                    ty += Mth.lerp(w, 0.02F, -0.08F);
                    tz += Mth.lerp(w, -0.36F, -0.06F);
                    rx += Mth.lerp(w, -20.0F, -8.0F);
                    ry += Mth.lerp(w, -64.0F, -16.0F);
                    rz += Mth.lerp(w, -28.0F, -8.0F);
                }
            }
        } else if (phase == MikuTwinPhase.AIRBORNE) {
            // Empty hand poised naturally open awaiting blade return from the left!
            tx += isLeft ? 0.05F : -0.06F;
            ty -= 0.08F;
            tz -= 0.05F;
            rx -= 12.0F;
            ry += isLeft ? -12.0F : 14.0F;
        } else if (phase == MikuTwinPhase.CATCHING && hand != null) {
            // ③ Crisp catch snap as returning blade arrives from the left back into grip!
            float t = hand.phaseProgress(now, catchSec);
            float kick = Mth.sin(t * Mth.PI);
            tx += (-0.12F * kick);
            ty += 0.05F * kick;
            tz += 0.10F * kick;
            rx += 10.0F * kick;
            ry += (18.0F * s) * kick;
        } else if (phase == MikuTwinPhase.MELEE_SLASH && hand != null) {
            // Left-Click Fluid 4-Hit Rhythmic Dual-Blade Combo (alternating high-diagonal & rising draw cuts!)
            float t = hand.phaseProgress(now, MikuTwinClientState.meleeDurationSec(st));
            int variant = Math.floorMod(hand.seq, 2);
            if (!isLeft) {
                if (variant == 0) {
                    // Hit 1: Right Reverse-Grip Diagonal Inward Draw-Cut (反握横撩斜斩)
                    if (t < 0.18F) {
                        float w = easeInOutQuad(t / 0.18F);
                        tx += 0.18F * w;
                        ty += -0.09F * w;
                        tz += 0.12F * w;
                        rx += -10.0F * w;
                        ry += -36.0F * w;
                        rz += -24.0F * w;
                    } else if (t < 0.56F) {
                        float w = easeOutCubic((t - 0.18F) / 0.38F);
                        tx += Mth.lerp(w, 0.18F, -0.54F);
                        ty += Mth.lerp(w, -0.09F, 0.15F) + Mth.sin(w * Mth.PI) * 0.06F;
                        tz += Mth.lerp(w, 0.12F, -0.30F) - Mth.sin(w * Mth.PI) * 0.08F;
                        rx += Mth.lerp(w, -10.0F, 20.0F);
                        ry += Mth.lerp(w, -36.0F, 74.0F);
                        rz += Mth.lerp(w, -24.0F, 42.0F);
                    } else {
                        float w = smooth((t - 0.56F) / 0.44F);
                        tx += Mth.lerp(w, -0.54F, 0.0F);
                        ty += Mth.lerp(w, 0.15F, 0.0F);
                        tz += Mth.lerp(w, -0.30F, 0.0F);
                        rx += Mth.lerp(w, 20.0F, 0.0F);
                        ry += Mth.lerp(w, 74.0F, 0.0F);
                        rz += Mth.lerp(w, 42.0F, 0.0F);
                    }
                } else {
                    // Hit 3: Right Reverse-Grip High Diagonal Cross-Cut (反握高位斜劈斩)
                    if (t < 0.18F) {
                        float w = easeInOutQuad(t / 0.18F);
                        tx += 0.22F * w;
                        ty += 0.19F * w;
                        tz += 0.09F * w;
                        rx += 22.0F * w;
                        ry += -30.0F * w;
                        rz += -18.0F * w;
                    } else if (t < 0.56F) {
                        float w = easeOutCubic((t - 0.18F) / 0.38F);
                        tx += Mth.lerp(w, 0.22F, -0.52F);
                        ty += Mth.lerp(w, 0.19F, -0.18F) + Mth.sin(w * Mth.PI) * 0.05F;
                        tz += Mth.lerp(w, 0.09F, -0.30F) - Mth.sin(w * Mth.PI) * 0.07F;
                        rx += Mth.lerp(w, 22.0F, -34.0F);
                        ry += Mth.lerp(w, -30.0F, 68.0F);
                        rz += Mth.lerp(w, -18.0F, 36.0F);
                    } else {
                        float w = smooth((t - 0.56F) / 0.44F);
                        tx += Mth.lerp(w, -0.52F, 0.0F);
                        ty += Mth.lerp(w, -0.18F, 0.0F);
                        tz += Mth.lerp(w, -0.30F, 0.0F);
                        rx += Mth.lerp(w, -34.0F, 0.0F);
                        ry += Mth.lerp(w, 68.0F, 0.0F);
                        rz += Mth.lerp(w, 36.0F, 0.0F);
                    }
                }
            } else {
                if (variant == 0) {
                    // Hit 2: Left Forward-Grip Diagonal袈裟 Cross-Slash (正握斜下劈斩)
                    if (t < 0.18F) {
                        float w = easeInOutQuad(t / 0.18F);
                        tx += -0.18F * w;
                        ty += 0.18F * w;
                        tz += 0.09F * w;
                        rx += 22.0F * w;
                        ry += 32.0F * w;
                        rz += 22.0F * w;
                    } else if (t < 0.56F) {
                        float w = easeOutCubic((t - 0.18F) / 0.38F);
                        tx += Mth.lerp(w, -0.18F, 0.56F);
                        ty += Mth.lerp(w, 0.18F, -0.16F) + Mth.sin(w * Mth.PI) * 0.05F;
                        tz += Mth.lerp(w, 0.09F, -0.32F) - Mth.sin(w * Mth.PI) * 0.08F;
                        rx += Mth.lerp(w, 22.0F, -32.0F);
                        ry += Mth.lerp(w, 32.0F, -68.0F);
                        rz += Mth.lerp(w, 22.0F, -40.0F);
                    } else {
                        float w = smooth((t - 0.56F) / 0.44F);
                        tx += Mth.lerp(w, 0.56F, 0.0F);
                        ty += Mth.lerp(w, -0.16F, 0.0F);
                        tz += Mth.lerp(w, -0.32F, 0.0F);
                        rx += Mth.lerp(w, -32.0F, 0.0F);
                        ry += Mth.lerp(w, -68.0F, 0.0F);
                        rz += Mth.lerp(w, -40.0F, 0.0F);
                    }
                } else {
                    // Hit 4: Left Forward-Grip Rising Sweep Finisher (正握反撩横扫)
                    if (t < 0.18F) {
                        float w = easeInOutQuad(t / 0.18F);
                        tx += -0.16F * w;
                        ty += -0.10F * w;
                        tz += 0.11F * w;
                        rx += -12.0F * w;
                        ry += 36.0F * w;
                        rz += 26.0F * w;
                    } else if (t < 0.56F) {
                        float w = easeOutCubic((t - 0.18F) / 0.38F);
                        tx += Mth.lerp(w, -0.16F, 0.58F);
                        ty += Mth.lerp(w, -0.10F, 0.16F) + Mth.sin(w * Mth.PI) * 0.06F;
                        tz += Mth.lerp(w, 0.11F, -0.30F) - Mth.sin(w * Mth.PI) * 0.08F;
                        rx += Mth.lerp(w, -12.0F, 20.0F);
                        ry += Mth.lerp(w, 36.0F, -72.0F);
                        rz += Mth.lerp(w, 26.0F, -36.0F);
                    } else {
                        float w = smooth((t - 0.56F) / 0.44F);
                        tx += Mth.lerp(w, 0.58F, 0.0F);
                        ty += Mth.lerp(w, 0.16F, 0.0F);
                        tz += Mth.lerp(w, -0.30F, 0.0F);
                        rx += Mth.lerp(w, 20.0F, 0.0F);
                        ry += Mth.lerp(w, -72.0F, 0.0F);
                        rz += Mth.lerp(w, -36.0F, 0.0F);
                    }
                }
            }
        } else if (phase == MikuTwinPhase.IN_HAND && otherHand != null && otherHand.phase == MikuTwinPhase.MELEE_SLASH) {
            // Subtle off-hand counter-balance pull-back while the opposite blade slashes for natural body rhythm!
            float ot = otherHand.phaseProgress(now, MikuTwinClientState.meleeDurationSec(st));
            float cb = Mth.sin(ot * Mth.PI);
            tx += (isLeft ? -0.075F : 0.075F) * cb;
            ty += -0.032F * cb;
            tz += 0.085F * cb;
            ry += (isLeft ? 14.0F : -14.0F) * cb;
            rz += (isLeft ? 8.0F : -8.0F) * cb;
        } else if (phase == MikuTwinPhase.CONVERGE_BEAM && hand != null) {
            // Stage 2 Right-Release: Right hand mirrors Left hand (正握!) so BOTH blades cross symmetrically in an X!
            float t = hand.phaseProgress(now, MikuTwinClientState.convergeBeamDurationSec());
            float env = (t < 0.16F) ? easeOutCubic(t / 0.16F)
                    : (t < 0.78F ? 1.0F : 1.0F - smooth((t - 0.78F) / 0.22F));
            if (!isLeft) {
                rightHandBeamBlend = env;
            }
            float vib = Mth.sin(timeSec * 52.0F + (isLeft ? 1.5F : 0.0F)) * 0.010F * env;
            tx = Mth.lerp(env, tx, (isLeft ? -0.34F : 0.34F)) + vib;
            ty = Mth.lerp(env, ty, -0.26F) + vib * 0.6F;
            tz = Mth.lerp(env, tz, -0.72F);
            rx += -4.0F * env;
        } else if (phase == MikuTwinPhase.DOMAIN_CAST && hand != null) {
            // Stage 2 Left+Right: Dramatic twin-blade spread unfolding Sound Domain!
            float t = hand.phaseProgress(now, MikuTwinClientState.domainCastDurationSec());
            float env = Mth.sin(t * Mth.PI);
            tx = Mth.lerp(env, tx, isLeft ? -0.58F : 0.58F);
            ty = Mth.lerp(env, ty, -0.14F);
            tz = Mth.lerp(env, tz, -0.56F);
            rx += 18.0F * env;
            ry += (isLeft ? 32.0F : -32.0F) * env;
            rz += (isLeft ? 24.0F : -24.0F) * env;
        } else if (phase == MikuTwinPhase.IN_HAND) {
            // Stage 2 / 3 dedicated RMB hold: smoothly gather & cross both blades into X-charge stance for Miku Wave Beam!
            float beamCharge = MikuTwinBladesClient.getStage2BeamChargeProgress();
            if (beamCharge > 0.001F) {
                float env = easeOutCubic(beamCharge);
                if (!isLeft) {
                    rightHandBeamBlend = env;
                }
                float vibAmp = (beamCharge >= 1.0F) ? 0.009F : (0.004F * env);
                float vib = Mth.sin(timeSec * 48.0F + (isLeft ? 1.5F : 0.0F)) * vibAmp;
                tx = Mth.lerp(env, tx, isLeft ? -0.34F : 0.34F) + vib;
                ty = Mth.lerp(env, ty, -0.27F) + vib * 0.5F;
                tz = Mth.lerp(env, tz, -0.70F);
                rx += -3.0F * env;
            }
        }

        poseStack.translate(tx + swayX, ty, tz);
        poseStack.mulPose(Axis.YP.rotationDegrees(ry));
        poseStack.mulPose(Axis.XP.rotationDegrees(rx));
        poseStack.mulPose(Axis.ZP.rotationDegrees(rz));
    }

    /**
     * Exact orthonormal arm orientation (YP -> XP -> ZP) shared identically by BOTH fist AND blade:
     * - Idle RIGHT  (v17-B 反握): (-136.88, 67.46, 20.25) | Sprint RIGHT (刀尖朝下): (-81.99, 16.41, 71.81) | Beam RIGHT (镜像正握): (-112.61, 60.96, 42.20)
     * - Idle LEFT   (v16-A 正握): ( 112.61, 60.96,-42.20) | Sprint LEFT  (刀尖朝下): ( 81.99, 16.41,-71.81)
     */
    private static void applyFirstPersonArmOrient(PoseStack poseStack, boolean isLeft) {
        if (!isLeft) {
            float sb = rightHandSprintBlend;
            float bb = rightHandBeamBlend;
            float yp = Mth.lerp(sb, -136.88F, -81.99F);
            float xp = Mth.lerp(sb, 67.46F, 16.41F);
            float zp = Mth.lerp(sb, 20.25F, 71.81F);
            if (bb > 0.001F) {
                yp = Mth.lerp(bb, yp, -112.61F);
                xp = Mth.lerp(bb, xp, 60.96F);
                zp = Mth.lerp(bb, zp, 42.20F);
            }
            poseStack.mulPose(Axis.YP.rotationDegrees(yp));
            poseStack.mulPose(Axis.XP.rotationDegrees(xp));
            poseStack.mulPose(Axis.ZP.rotationDegrees(zp));
        } else {
            float sb = leftHandSprintBlend;
            poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(sb, 112.61F, 81.99F)));
            poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(sb, 60.96F, 16.41F)));
            poseStack.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(sb, -42.20F, -71.81F)));
        }
    }

    /**
     * Locks each 1st-person fist dead-center onto local (0, 0, 0) using the exact shared inward-V arm orientation.
     */
    public static void applyFirstPersonHandGripTransform(PoseStack poseStack, int armSign) {
        boolean isLeft = (armSign < 0);
        float s = (float) armSign;
        applyFirstPersonArmOrient(poseStack, isLeft);
        poseStack.scale(0.62F, 0.62F, 0.62F);
        poseStack.translate(0.355F * s, -0.640F, 0.0F);
    }

    /**
     * Rigidly locks each blade directly into its fist via the exact orthogonal transform R_arm_to_blade = ZP(+90°) * YP(+90°):
     * - Idle RIGHT:   blade +Y -> -X_arm (Right Pinky, 反握)
     * - Beam RIGHT:   smoothly twirls 180° around +Y_arm so blade +Y -> +X_arm (Right Thumb, exact mirror 正握!)
     * - Idle LEFT:    blade +Y -> -X_arm (Left Thumb, 正握)
     * - Sprint LEFT:  smoothly twirls 180° around +Y_arm so blade +Y -> +X_arm (Left Pinky, exact mirror 反握!)
     * - Cutting edge (+Z_blade) stays 100% locked to fist direction (+Y_arm, dot == +1.000) at EVERY frame!
     */
    public static void applyFirstPersonBladeTransform(PoseStack poseStack, boolean isLeft) {
        applyFirstPersonArmOrient(poseStack, isLeft);
        if (isLeft && leftHandSprintBlend > 0.001F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F * leftHandSprintBlend));
        } else if (!isLeft && rightHandBeamBlend > 0.001F) {
            poseStack.mulPose(Axis.YP.rotationDegrees(180.0F * rightHandBeamBlend));
        }
        poseStack.mulPose(Axis.ZP.rotationDegrees(90.0F));
        poseStack.mulPose(Axis.YP.rotationDegrees(90.0F));
        // Seat guard cleanly flush on right pinky (+0.045) -> right thumb beam (-0.035), left thumb (-0.035) -> left pinky sprint (+0.045)
        float guardOffset = isLeft
                ? Mth.lerp(leftHandSprintBlend, -0.035F, 0.045F)
                : Mth.lerp(rightHandBeamBlend, 0.045F, -0.035F);
        poseStack.translate(0.0F, guardOffset, 0.0F);
    }

    private static void updateSpring(LocalPlayer player, long now) {
        float dt = (lastFrameNanos == 0L) ? 0.016F : Mth.clamp((now - lastFrameNanos) / 1.0E9F, 0.001F, 0.05F);
        lastFrameNanos = now;
        float dy = Mth.wrapDegrees(player.getYRot() - prevYaw);
        float dp = player.getXRot() - prevPitch;
        prevYaw = player.getYRot();
        prevPitch = player.getXRot();
        springYaw = Mth.lerp(Math.min(1.0F, dt * 11.0F), springYaw - dy * 0.45F, 0.0F);
        springPitch = Mth.lerp(Math.min(1.0F, dt * 11.0F), springPitch - dp * 0.45F, 0.0F);

        double velHoriz = player.getDeltaMovement().horizontalDistance();
        double posHoriz = Math.hypot(player.getX() - player.xo, player.getZ() - player.zo);
        double horizSpeed = Math.max(velHoriz, posHoriz);
        boolean isRunning = player.isSprinting() && horizSpeed > 0.03 && !player.isSwimming() && !player.isFallFlying();
        float targetSprint = isRunning ? 1.0F : 0.0F;
        sprintBlend = Mth.lerp(Math.min(1.0F, dt * 9.0F), sprintBlend, targetSprint);
        smoothedMoveSpeed = Mth.lerp(Math.min(1.0F, dt * 12.0F), smoothedMoveSpeed, (float) horizSpeed);
        if (sprintBlend > 0.01F) {
            // Swing frequency scales smoothly & noticeably with actual horizontal movement speed (walk/sprint/Speed II/ice)!
            float cadence = Mth.clamp(smoothedMoveSpeed * 44.0F, 4.5F, 28.0F);
            if (!player.onGround()) {
                cadence *= 0.55F;
            }
            sprintPhase = (sprintPhase + dt * cadence) % (Mth.TWO_PI * 100.0F);
        }
    }

    // =========================================================================
    // 2. THIRD-PERSON VANILLA 6-BONE REVERSE-GRIP, SPRINT & WHIP-THROW CHOREOGRAPHY
    // =========================================================================
    public static void applyThirdPersonPose(
            int entityId,
            ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm,
            ModelPart rightLeg, ModelPart leftLeg,
            HumanoidArm mainArm, float limbSwing, float limbSwingAmount, boolean sprinting
    ) {
        long now = MikuTwinClientState.animationNanos();
        float timeSec = (float) ((now / 1.0E9) % 1000.0);
        float breath = Mth.sin(timeSec * 2.4F) * 0.035F;

        PlayerVisualState st = MikuTwinClientState.getIfPresent(entityId);
        HandAnimState rHand = (st == null) ? null : st.right;
        HandAnimState lHand = (st == null) ? null : st.left;
        double windupSec = MikuTwinClientState.windupDurationSec(st);
        double catchSec = MikuTwinClientState.catchDurationSec(st);

        // Agile asymmetric dual-wield stance (idle) OR swept-back dual reverse-grip sprint!
        float bodyXRot = 0.0F;
        float bodyYRot = -0.18F;
        float rArmX = -1.04F + breath;
        float rArmY = 0.28F;
        float rArmZ = 0.20F;

        float lArmX = -0.62F - breath;
        float lArmY = 0.26F;
        float lArmZ = -0.20F;

        if (sprinting) {
            // Natural human running posture: tucked-back alternating arm swing + forward torso/head lean!
            float swing = Mth.cos(limbSwing * 0.6662F) * 0.72F * Mth.clamp(limbSwingAmount, 0.25F, 1.0F);
            bodyXRot = 0.22F;
            bodyYRot = 0.0F;
            head.z = -1.8F;
            head.y = 0.8F;
            rArmX = -0.58F - swing;
            rArmY = 0.12F;
            rArmZ = 0.12F;
            lArmX = -0.58F + swing;
            lArmY = -0.12F;
            lArmZ = -0.12F;
        } else {
            head.z = 0.0F;
        }

        // Apply Right Hand throw / airborne / catch animation
        if (rHand != null) {
            if (rHand.phase == MikuTwinPhase.WINDUP_THROW) {
                float t = rHand.phaseProgress(now, windupSec);
                if (t < 0.44F) {
                    // ① Windup right-back!
                    float w = easeInOutQuad(t / 0.44F);
                    bodyYRot = Mth.lerp(w, bodyYRot, -0.62F);
                    rArmX = Mth.lerp(w, rArmX, -0.35F);
                    rArmY = Mth.lerp(w, rArmY, -1.05F);
                    rArmZ = Mth.lerp(w, rArmZ, 0.72F);
                } else {
                    // Explosive curved forward-left whip!
                    float w = easeOutCubic((t - 0.44F) / 0.56F);
                    bodyYRot = Mth.lerp(w, -0.62F, 0.48F);
                    rArmX = Mth.lerp(w, -0.35F, -1.48F);
                    rArmY = Mth.lerp(w, -1.05F, 0.62F);
                    rArmZ = Mth.lerp(w, 0.72F, -0.12F);
                }
            } else if (rHand.phase == MikuTwinPhase.AIRBORNE) {
                bodyYRot = 0.12F;
                rArmX = -0.96F + breath;
                rArmY = 0.24F;
                rArmZ = 0.08F;
            } else if (rHand.phase == MikuTwinPhase.CATCHING) {
                float t = rHand.phaseProgress(now, catchSec);
                float kick = Mth.sin(t * Mth.PI);
                rArmX -= 0.34F * kick;
                rArmY += 0.32F * kick;
            } else if (rHand.phase == MikuTwinPhase.MELEE_SLASH) {
                float t = rHand.phaseProgress(now, MikuTwinClientState.meleeDurationSec(st));
                boolean highCut = (Math.floorMod(rHand.seq, 2) == 1);
                if (t < 0.20F) {
                    float w = easeInOutQuad(t / 0.20F);
                    bodyYRot = Mth.lerp(w, bodyYRot, -0.48F);
                    rArmX = Mth.lerp(w, rArmX, highCut ? -2.05F : -0.65F);
                    rArmY = Mth.lerp(w, rArmY, -0.78F);
                    rArmZ = Mth.lerp(w, rArmZ, 0.56F);
                } else if (t < 0.58F) {
                    float w = easeOutCubic((t - 0.20F) / 0.38F);
                    bodyXRot = Mth.lerp(w, bodyXRot, 0.14F);
                    bodyYRot = Mth.lerp(w, -0.48F, 0.54F);
                    rArmX = Mth.lerp(w, highCut ? -2.05F : -0.65F, highCut ? -0.95F : -1.82F);
                    rArmY = Mth.lerp(w, -0.78F, 0.86F);
                    rArmZ = Mth.lerp(w, 0.56F, -0.34F);
                } else {
                    float w = smooth((t - 0.58F) / 0.42F);
                    bodyXRot = Mth.lerp(w, 0.14F, bodyXRot);
                    bodyYRot = Mth.lerp(w, 0.54F, bodyYRot);
                    rArmX = Mth.lerp(w, highCut ? -0.95F : -1.82F, rArmX);
                    rArmY = Mth.lerp(w, 0.86F, rArmY);
                    rArmZ = Mth.lerp(w, -0.34F, rArmZ);
                }
            } else if (rHand.phase == MikuTwinPhase.CONVERGE_BEAM) {
                float t = rHand.phaseProgress(now, MikuTwinClientState.convergeBeamDurationSec());
                float env = Mth.sin(Mth.clamp(t, 0.0F, 1.0F) * Mth.PI);
                rArmX = Mth.lerp(env, rArmX, -1.52F);
                rArmY = Mth.lerp(env, rArmY, 0.42F);
                rArmZ = Mth.lerp(env, rArmZ, -0.18F);
            } else if (rHand.phase == MikuTwinPhase.DOMAIN_CAST) {
                float t = rHand.phaseProgress(now, MikuTwinClientState.domainCastDurationSec());
                float env = Mth.sin(t * Mth.PI);
                rArmX = Mth.lerp(env, rArmX, -1.25F);
                rArmY = Mth.lerp(env, rArmY, -0.78F);
                rArmZ = Mth.lerp(env, rArmZ, 0.92F);
            }
        }

        // Apply Left Hand chain throw / airborne / catch / melee / beam / domain animation
        if (lHand != null) {
            if (lHand.phase == MikuTwinPhase.WINDUP_THROW) {
                float t = lHand.phaseProgress(now, windupSec);
                if (t < 0.44F) {
                    float w = easeInOutQuad(t / 0.44F);
                    bodyYRot += 0.56F * w;
                    lArmX = Mth.lerp(w, lArmX, -0.32F);
                    lArmY = Mth.lerp(w, lArmY, 1.02F);
                    lArmZ = Mth.lerp(w, lArmZ, -0.74F);
                } else {
                    float w = easeOutCubic((t - 0.44F) / 0.56F);
                    bodyYRot += Mth.lerp(w, 0.56F, -0.44F);
                    lArmX = Mth.lerp(w, -0.32F, -1.46F);
                    lArmY = Mth.lerp(w, 1.02F, -0.58F);
                    lArmZ = Mth.lerp(w, -0.74F, 0.14F);
                }
            } else if (lHand.phase == MikuTwinPhase.AIRBORNE) {
                lArmX = -0.84F - breath;
                lArmY = -0.18F;
                lArmZ = -0.10F;
            } else if (lHand.phase == MikuTwinPhase.CATCHING) {
                float t = lHand.phaseProgress(now, catchSec);
                float kick = Mth.sin(t * Mth.PI);
                lArmX -= 0.36F * kick;
                lArmY -= 0.28F * kick;
            } else if (lHand.phase == MikuTwinPhase.MELEE_SLASH) {
                float t = lHand.phaseProgress(now, MikuTwinClientState.meleeDurationSec(st));
                boolean highCut = (Math.floorMod(lHand.seq, 2) == 0);
                if (t < 0.20F) {
                    float w = easeInOutQuad(t / 0.20F);
                    bodyYRot = Mth.lerp(w, bodyYRot, 0.48F);
                    lArmX = Mth.lerp(w, lArmX, highCut ? -2.02F : -0.62F);
                    lArmY = Mth.lerp(w, lArmY, 0.78F);
                    lArmZ = Mth.lerp(w, lArmZ, -0.56F);
                } else if (t < 0.58F) {
                    float w = easeOutCubic((t - 0.20F) / 0.38F);
                    bodyXRot = Mth.lerp(w, bodyXRot, 0.14F);
                    bodyYRot = Mth.lerp(w, 0.48F, -0.52F);
                    lArmX = Mth.lerp(w, highCut ? -2.02F : -0.62F, highCut ? -0.92F : -1.80F);
                    lArmY = Mth.lerp(w, 0.78F, -0.84F);
                    lArmZ = Mth.lerp(w, -0.56F, 0.34F);
                } else {
                    float w = smooth((t - 0.58F) / 0.42F);
                    bodyXRot = Mth.lerp(w, 0.14F, bodyXRot);
                    bodyYRot = Mth.lerp(w, -0.52F, bodyYRot);
                    lArmX = Mth.lerp(w, highCut ? -0.92F : -1.80F, lArmX);
                    lArmY = Mth.lerp(w, -0.84F, lArmY);
                    lArmZ = Mth.lerp(w, 0.34F, lArmZ);
                }
            } else if (lHand.phase == MikuTwinPhase.CONVERGE_BEAM) {
                float t = lHand.phaseProgress(now, MikuTwinClientState.convergeBeamDurationSec());
                float env = Mth.sin(Mth.clamp(t, 0.0F, 1.0F) * Mth.PI);
                lArmX = Mth.lerp(env, lArmX, -1.52F);
                lArmY = Mth.lerp(env, lArmY, -0.42F);
                lArmZ = Mth.lerp(env, lArmZ, 0.18F);
            } else if (lHand.phase == MikuTwinPhase.DOMAIN_CAST) {
                float t = lHand.phaseProgress(now, MikuTwinClientState.domainCastDurationSec());
                float env = Mth.sin(t * Mth.PI);
                lArmX = Mth.lerp(env, lArmX, -1.25F);
                lArmY = Mth.lerp(env, lArmY, 0.78F);
                lArmZ = Mth.lerp(env, lArmZ, -0.92F);
            }
        }

        // Preserve agile sprint/walk lean smoothly
        float runBlend = Mth.clamp(limbSwingAmount, 0.0F, 1.0F);
        body.xRot = bodyXRot;
        body.yRot = bodyYRot * (1.0F - 0.35F * runBlend);
        rightArm.xRot = rArmX;
        rightArm.yRot = rArmY + body.yRot * 0.45F;
        rightArm.zRot = rArmZ;
        leftArm.xRot = lArmX;
        leftArm.yRot = lArmY + body.yRot * 0.45F;
        leftArm.zRot = lArmZ;
    }

    /**
     * 3rd-person Vanilla & YSM grip alignment:
     * - RIGHT hand (idle 反握 -> CONVERGE_BEAM mirrors Left hand 正握!)
     * - LEFT hand (idle 正握 -> sprinting 反握!)
     */
    public static void applyThirdPersonItemTransform(PoseStack poseStack, HumanoidArm arm, boolean sprinting, int entityId) {
        PlayerVisualState st = MikuTwinClientState.getIfPresent(entityId);
        boolean rightBeam = (st != null && st.right.phase == MikuTwinPhase.CONVERGE_BEAM);
        if (arm == HumanoidArm.RIGHT) {
            if (rightBeam) {
                poseStack.translate(0.0F, 0.02F, -0.02F);
                poseStack.mulPose(Axis.ZP.rotationDegrees(8.0F));
            } else {
                poseStack.translate(0.0F, 0.04F, -0.06F);
                poseStack.mulPose(Axis.XP.rotationDegrees(176.0F));
                poseStack.mulPose(Axis.ZP.rotationDegrees(10.0F));
            }
        } else if (sprinting && !rightBeam) {
            poseStack.translate(0.0F, 0.04F, -0.06F);
            poseStack.mulPose(Axis.XP.rotationDegrees(176.0F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(-10.0F));
        } else {
            poseStack.translate(0.0F, 0.02F, -0.02F);
            poseStack.mulPose(Axis.ZP.rotationDegrees(-8.0F));
        }
    }
}
