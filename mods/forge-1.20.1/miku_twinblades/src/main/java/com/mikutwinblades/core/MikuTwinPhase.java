package com.mikutwinblades.core;

import net.minecraft.util.Mth;

/**
 * Shared per-hand action phase constants & tempo-scaled timing contract between server combat engine and client animator.
 */
public final class MikuTwinPhase {
    public static final int IN_HAND = 0;
    public static final int WINDUP_THROW = 1;
    public static final int AIRBORNE = 2;
    public static final int CATCHING = 3;
    public static final int MELEE_SLASH = 4;
    public static final int CONVERGE_BEAM = 5;
    public static final int DOMAIN_CAST = 6;

    /** Safe server-enforced music tempo attack speed bounds (0.75x slow ballad .. 1.75x chorus overdrive!). */
    public static final float MIN_TEMPO_SPEED = 0.75F;
    public static final float MAX_TEMPO_SPEED = 1.75F;

    /** Base timings at 1.0x speed. */
    public static final int WINDUP_TOTAL_TICKS = 5;
    public static final int RELEASE_TICK = 3;
    public static final int CHAIN_STAGGER_TICKS = 5;
    public static final int BOOMERANG_FLIGHT_TICKS = 17;
    public static final int CATCH_TICKS = 4;
    public static final int MELEE_SLASH_TICKS = 7;
    public static final int CONVERGE_BEAM_TICKS = 16;
    public static final int DOMAIN_CAST_TICKS = 14;

    private MikuTwinPhase() {
    }

    public static float clampTempoSpeed(float speed) {
        if (!Float.isFinite(speed)) {
            return 1.0F;
        }
        return Mth.clamp(speed, MIN_TEMPO_SPEED, MAX_TEMPO_SPEED);
    }

    public static int windupTotalTicks(float speed) {
        float s = clampTempoSpeed(speed);
        return Mth.clamp(Math.round(WINDUP_TOTAL_TICKS / s), 3, 7);
    }

    public static int releaseTick(float speed) {
        int total = windupTotalTicks(speed);
        return Mth.clamp(Math.round(total * 0.60F), 2, Math.max(2, total - 1));
    }

    public static int chainStaggerTicks(float speed) {
        float s = clampTempoSpeed(speed);
        return Mth.clamp(Math.round(CHAIN_STAGGER_TICKS / s), 3, 7);
    }

    public static int boomerangFlightTicks(float speed) {
        float s = clampTempoSpeed(speed);
        return Mth.clamp(Math.round(BOOMERANG_FLIGHT_TICKS / s), 10, 22);
    }

    public static int catchTicks(float speed) {
        float s = clampTempoSpeed(speed);
        return Mth.clamp(Math.round(CATCH_TICKS / s), 2, 6);
    }

    public static int meleeSlashTicks(float speed) {
        float s = clampTempoSpeed(speed);
        return Mth.clamp(Math.round(MELEE_SLASH_TICKS / s), 3, 8);
    }
}
