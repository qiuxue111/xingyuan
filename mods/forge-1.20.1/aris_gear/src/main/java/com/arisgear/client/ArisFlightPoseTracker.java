package com.arisgear.client;

import com.arisgear.flight.ArisClientState;
import com.arisgear.flight.ArisFlightController;
import net.minecraft.Util;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Smooth client-side per-player third-person flight pose interpolator:
 * Drives distinct, fluid aerodynamic body lean (0..78 deg), turn banking roll (-16..+16 deg),
 * hover bob, and continuous stage blend [0..1] across Stages I -> II -> III -> IV!
 */
public final class ArisFlightPoseTracker {
    public record PoseSample(
            boolean active,
            float blend,      // 0 = standing, 1 = actively flying
            float stageNorm,  // 0.0 (Stage I hover) .. 0.33 (Stage II) .. 0.67 (Stage III) .. 1.0 (Stage IV Overdrive)
            float leanDeg,    // forward aerodynamic body pitch in degrees (0..82)
            float bankDeg,    // banking roll into turns in degrees (-16..+16)
            float hoverBob,   // subtle Stage I/II vertical hover float in blocks
            int speedStage
    ) {
        public static final PoseSample IDLE = new PoseSample(false, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0);
    }

    private static final class TrackState {
        long lastMs = 0L;
        float blend = 0.0F;
        float stageNorm = 0.0F;
        float leanDeg = 0.0F;
        float bankDeg = 0.0F;
        float lastYaw = Float.NaN;
        float smoothYawRate = 0.0F;
    }

    private static final Map<Integer, TrackState> TRACKS = new ConcurrentHashMap<>();

    private ArisFlightPoseTracker() {
    }

    public static void clear() {
        TRACKS.clear();
    }

    public static PoseSample sample(Player player, float partialTick) {
        if (player == null || player.isSpectator() || player.isFallFlying() || player.isVisuallySwimming() || player.isPassenger()) {
            return PoseSample.IDLE;
        }
        int maxTicks = ArisFlightController.computeMaxFlightTicks(player);
        ArisClientState.PlayerVisualState st = ArisClientState.get(player.getId());
        boolean flying = maxTicks > 0 && (st.flying() || player.getAbilities().flying);

        TrackState tr = TRACKS.get(player.getId());
        if (!flying && (tr == null || tr.blend <= 0.005F)) {
            if (tr != null) TRACKS.remove(player.getId());
            return PoseSample.IDLE;
        }
        if (tr == null) {
            tr = new TrackState();
            TRACKS.put(player.getId(), tr);
        }

        long now = Util.getMillis();
        float dt = tr.lastMs == 0L ? 0.016F : Mth.clamp((now - tr.lastMs) * 0.001F, 0.001F, 0.05F);
        tr.lastMs = now;

        float targetBlend = flying ? 1.0F : 0.0F;
        tr.blend = Mth.clamp(tr.blend + (targetBlend - tr.blend) * Math.min(1.0F, dt * (flying ? 7.5F : 9.0F)), 0.0F, 1.0F);
        if (tr.blend <= 0.004F) {
            TRACKS.remove(player.getId());
            return PoseSample.IDLE;
        }

        int stage = flying ? Mth.clamp(st.speedStage() > 0 ? st.speedStage() : 1, 1, 4) : 1;
        double dx = player.getX() - player.xo;
        double dz = player.getZ() - player.zo;
        float horizSpeed = (float) Math.sqrt(dx * dx + dz * dz); // true blocks/tick (0.6..10.0 across 12..200 m/s)
        float speedMs = horizSpeed * 20.0F;
        float velNorm = speedMs <= 12.0F
                ? 0.0F
                : Mth.clamp((float) (Math.log(speedMs / 12.0F) / Math.log(200.0F / 12.0F)), 0.0F, 1.0F);

        // Combine synced 4-stage charge (0.25 per stage) and log-scaled live velocity across 12..200 m/s!
        float boostNorm = st.boostRatio();
        float movingGate = Mth.clamp(horizSpeed * 3.8F, 0.08F, 1.0F);
        float targetStageNorm = flying
                ? Mth.clamp(Math.max(boostNorm, velNorm * 0.85F) * movingGate, 0.0F, 1.0F)
                : 0.0F;

        float k = Math.min(1.0F, dt * 6.5F);
        tr.stageNorm = Mth.lerp(k, tr.stageNorm, targetStageNorm);

        // Target forward aerodynamic lean angle across the 4 stages:
        // Stage I hover (0.00): ~6 deg | Stage II cruise (0.33): ~32 deg | Stage III jet (0.67): ~58 deg | Stage IV Overdrive (1.00): ~77 deg!
        float baseLean;
        if (tr.stageNorm < 0.25F) {
            baseLean = Mth.lerp(tr.stageNorm / 0.25F, 6.0F, 24.0F);
        } else if (tr.stageNorm < 0.55F) {
            baseLean = Mth.lerp((tr.stageNorm - 0.25F) / 0.30F, 24.0F, 48.0F);
        } else if (tr.stageNorm < 0.80F) {
            baseLean = Mth.lerp((tr.stageNorm - 0.55F) / 0.25F, 48.0F, 67.0F);
        } else {
            baseLean = Mth.lerp((tr.stageNorm - 0.80F) / 0.20F, 67.0F, 78.0F);
        }

        // Subtle climb/dive coupling at Stage II-IV so climbing tilts nose up & diving tilts nose down!
        float lookPitch = Mth.clamp(player.getXRot(), -65.0F, 65.0F);
        float pitchCoupling = lookPitch * 0.26F * Mth.clamp((tr.stageNorm - 0.18F) / 0.65F, 0.0F, 1.0F);
        float targetLean = flying ? Mth.clamp(baseLean + pitchCoupling, 4.0F, 84.0F) : 0.0F;
        tr.leanDeg = Mth.lerp(Math.min(1.0F, dt * 7.0F), tr.leanDeg, targetLean);

        // Smooth fighter-jet turn banking roll when yawing at speed!
        float curYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        if (!Float.isNaN(tr.lastYaw)) {
            float dYaw = Mth.wrapDegrees(curYaw - tr.lastYaw) / Math.max(dt, 0.008F);
            tr.smoothYawRate = Mth.lerp(Math.min(1.0F, dt * 9.0F), tr.smoothYawRate, Mth.clamp(dYaw, -240.0F, 240.0F));
        }
        tr.lastYaw = curYaw;
        float bankAuthority = Mth.clamp(tr.stageNorm * 1.15F, 0.15F, 1.0F);
        float targetBank = flying ? Mth.clamp(tr.smoothYawRate * 0.085F * bankAuthority, -16.5F, 16.5F) : 0.0F;
        tr.bankDeg = Mth.lerp(Math.min(1.0F, dt * 8.0F), tr.bankDeg, targetBank);

        // Gentle breathing hover float strongest in Stage I, flattening into locked jet precision in Stage IV!
        float tSec = (player.tickCount + partialTick) * 0.05F;
        float bobAmp = (1.0F - tr.stageNorm * 0.72F) * 0.048F * tr.blend;
        float hoverBob = Mth.sin(tSec * 2.8F) * bobAmp;

        return new PoseSample(
                true,
                tr.blend,
                tr.stageNorm,
                tr.leanDeg * tr.blend,
                tr.bankDeg * tr.blend,
                hoverBob,
                stage
        );
    }

    /** Lightweight read-only getter for HumanoidModel#setupAnim (which runs right after setupRotations!). */
    public static PoseSample current(Player player) {
        if (player == null) return PoseSample.IDLE;
        TrackState tr = TRACKS.get(player.getId());
        if (tr == null || tr.blend <= 0.005F) {
            return sample(player, 0.0F);
        }
        ArisClientState.PlayerVisualState st = ArisClientState.get(player.getId());
        int stage = Mth.clamp(st.speedStage() > 0 ? st.speedStage() : 1, 1, 4);
        return new PoseSample(true, tr.blend, tr.stageNorm, tr.leanDeg * tr.blend, tr.bankDeg * tr.blend, 0.0F, stage);
    }
}
