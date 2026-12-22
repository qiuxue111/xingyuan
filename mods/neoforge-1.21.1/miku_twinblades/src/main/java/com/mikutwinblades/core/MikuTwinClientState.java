package com.mikutwinblades.core;

import com.mikutwinblades.item.MikuTwinBladesItem;
import net.minecraft.util.Mth;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * High-precision nanosecond client state tracker for both hands of every player holding Miku Twin Tang-Dao.
 * Drives silky 60-240 FPS interpolation of:
 * - ① Windup right-back -> forward whip-throw arc (0.25s)
 * - ② Empty-hand follow-through while spinning boomerang is airborne
 * - ③ Catch recoil snap when the returning blade snaps cleanly back into reverse grip (0.20s)
 */
public final class MikuTwinClientState {
    public static final double WINDUP_DURATION_SEC = MikuTwinPhase.WINDUP_TOTAL_TICKS / 20.0;
    public static final double CATCH_DURATION_SEC = MikuTwinPhase.CATCH_TICKS / 20.0;

    public static final class HandAnimState {
        public int phase = MikuTwinPhase.IN_HAND;
        public int seq = -1;
        public long phaseStartNanos = 0L;

        public float phaseProgress(long nowNanos, double durationSec) {
            if (durationSec <= 1e-4) {
                return 1.0F;
            }
            double elapsed = (nowNanos - phaseStartNanos) / 1.0E9;
            return Mth.clamp((float) (elapsed / durationSec), 0.0F, 1.0F);
        }
    }

    public static final class PlayerVisualState {
        public final HandAnimState right = new HandAnimState();
        public final HandAnimState left = new HandAnimState();
        public int weaponForm = MikuTwinBladesItem.FORM_TANGDAO;
        public float tempoSpeed = 1.0F;
    }

    public static double windupDurationSec(PlayerVisualState st) {
        float speed = (st == null) ? 1.0F : st.tempoSpeed;
        return MikuTwinPhase.windupTotalTicks(speed) / 20.0;
    }

    public static double catchDurationSec(PlayerVisualState st) {
        float speed = (st == null) ? 1.0F : st.tempoSpeed;
        return MikuTwinPhase.catchTicks(speed) / 20.0;
    }

    public static double meleeDurationSec(PlayerVisualState st) {
        float speed = (st == null) ? 1.0F : st.tempoSpeed;
        return MikuTwinPhase.meleeSlashTicks(speed) / 20.0;
    }

    public static double convergeBeamDurationSec() {
        return MikuTwinPhase.CONVERGE_BEAM_TICKS / 20.0;
    }

    public static double domainCastDurationSec() {
        return MikuTwinPhase.DOMAIN_CAST_TICKS / 20.0;
    }

    private static final Map<Integer, PlayerVisualState> STATES = new ConcurrentHashMap<>();
    private static volatile boolean paused = false;
    private static long pausedAtNanos = 0L;
    private static long pausedAccumNanos = 0L;

    private MikuTwinClientState() {
    }

    public static void setPaused(boolean isPaused) {
        if (isPaused && !paused) {
            pausedAtNanos = System.nanoTime();
            paused = true;
        } else if (!isPaused && paused) {
            pausedAccumNanos += (System.nanoTime() - pausedAtNanos);
            paused = false;
        }
    }

    public static long animationNanos() {
        long raw = paused ? pausedAtNanos : System.nanoTime();
        return raw - pausedAccumNanos;
    }

    public static PlayerVisualState getOrCreate(int playerId) {
        return STATES.computeIfAbsent(playerId, k -> new PlayerVisualState());
    }

    public static PlayerVisualState getIfPresent(int playerId) {
        return STATES.get(playerId);
    }

    public static int applySync(int playerId, int rightPhase, int leftPhase, int rightSeq, int leftSeq, int weaponForm, float tempoSpeed) {
        long now = animationNanos();
        PlayerVisualState st = getOrCreate(playerId);
        st.weaponForm = weaponForm;
        st.tempoSpeed = MikuTwinPhase.clampTempoSpeed(tempoSpeed);
        int newMeleeMask = 0;

        if (rightSeq != st.right.seq || rightPhase != st.right.phase) {
            st.right.phase = rightPhase;
            st.right.seq = rightSeq;
            st.right.phaseStartNanos = now;
            if (rightPhase == MikuTwinPhase.MELEE_SLASH) {
                newMeleeMask |= 1;
            }
        }
        if (leftSeq != st.left.seq || leftPhase != st.left.phase) {
            st.left.phase = leftPhase;
            st.left.seq = leftSeq;
            st.left.phaseStartNanos = now;
            if (leftPhase == MikuTwinPhase.MELEE_SLASH) {
                newMeleeMask |= 2;
            }
        }
        return newMeleeMask;
    }

    /**
     * Returns true while the blade model should be hidden from that hand (released into midair flight).
     * Note: During WINDUP_THROW, the blade remains visible until release progress (~0.60),
     * then vanishes the exact frame the spinning boomerang leaves the hand!
     */
    public static boolean isBladeHiddenInHand(int playerId, boolean isLeftHand) {
        PlayerVisualState st = STATES.get(playerId);
        if (st == null) {
            return false;
        }
        HandAnimState h = isLeftHand ? st.left : st.right;
        if (h.phase == MikuTwinPhase.AIRBORNE) {
            return true;
        }
        if (h.phase == MikuTwinPhase.WINDUP_THROW) {
            return h.phaseProgress(animationNanos(), windupDurationSec(st)) >= 0.60F;
        }
        return false;
    }

    public static void clearAll() {
        STATES.clear();
    }
}
