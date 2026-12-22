package com.modaoqianren.core;

import com.modaoqianren.entity.ThousandBladesEntity;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side per-player visual state cache driving item model overrides (full / shattered),
 * live ThousandBladesEntity lookup, client combo priming, and high-FPS one-by-one fly-in blade reconstruction!
 */
public final class ModaoClientState {
    public static final int STATE_FULL = 0;
    public static final int STATE_SHATTERED = 1;

    public record PlayerBladeVisual(int bladeState, int activeMode, int phase, int swarmEntityId, long updatedAtNanos) {}

    private static final class ReconstructAnim {
        final long startNanos;
        final double durationSec;
        int lastLockedPiece = 0;

        ReconstructAnim(long startNanos, double durationSec) {
            this.startNanos = startNanos;
            this.durationSec = durationSec;
        }
    }

    private static final Map<Integer, PlayerBladeVisual> STATES = new ConcurrentHashMap<>();
    private static final Map<Integer, ReconstructAnim> RECONSTRUCTS = new ConcurrentHashMap<>();
    private static volatile long clientComboPrimeUntilNanos = 0L;

    // Minecraft pauses single-player even though nanos and render frames continue advancing.
    private static long pausedAtNanos;
    private static long pausedDurationNanos;

    public static void setPaused(boolean paused) {
        if (paused && pausedAtNanos == 0L) {
            pausedAtNanos = System.nanoTime();
        } else if (!paused && pausedAtNanos != 0L) {
            pausedDurationNanos += System.nanoTime() - pausedAtNanos;
            pausedAtNanos = 0L;
        }
    }

    public static long animationNanos() {
        return (pausedAtNanos != 0L ? pausedAtNanos : System.nanoTime()) - pausedDurationNanos;
    }

    private ModaoClientState() {
    }

    public static void markClientComboPrimed() {
        clientComboPrimeUntilNanos = animationNanos() + 1_200_000_000L;
    }

    public static boolean consumeClientComboPrime() {
        if (clientComboPrimeUntilNanos != 0L && animationNanos() <= clientComboPrimeUntilNanos) {
            clientComboPrimeUntilNanos = 0L;
            return true;
        }
        return false;
    }

    public static void updatePlayerState(int playerId, int bladeState, int activeMode, int phase, int swarmEntityId) {
        if (bladeState == STATE_FULL && activeMode == 0) {
            STATES.remove(playerId);
        } else {
            STATES.put(playerId, new PlayerBladeVisual(bladeState, activeMode, phase, swarmEntityId, animationNanos()));
        }
    }

    public static void startReconstruction(int playerId, double durationSec) {
        RECONSTRUCTS.put(playerId, new ReconstructAnim(animationNanos(), Math.max(0.20, durationSec)));
    }

    public static void cancelReconstruction(int playerId) {
        RECONSTRUCTS.remove(playerId);
    }

    public static boolean isReconstructing(int playerId) {
        return sampleReconstructProgress(playerId) >= 0.0F;
    }

    /**
     * Returns smooth 0.0 -> 1.0 progress while base-to-tip crystal blade reconstruction is running,
     * or -1.0F when inactive / finished.
     */
    public static float sampleReconstructProgress(int playerId) {
        ReconstructAnim anim = RECONSTRUCTS.get(playerId);
        if (anim == null) {
            return -1.0F;
        }
        double elapsed = (animationNanos() - anim.startNanos) / 1.0E9;
        if (elapsed < 0.0) {
            return 0.0F;
        }
        if (elapsed >= anim.durationSec) {
            RECONSTRUCTS.remove(playerId, anim);
            return -1.0F;
        }
        return (float) (elapsed / anim.durationSec);
    }

    /** Returns the newly locked 1-based piece index when a shard snaps flush onto the blade, or 0 otherwise. */
    public static int consumeReconstructPieceSnap(int playerId, int lockedCount) {
        ReconstructAnim anim = RECONSTRUCTS.get(playerId);
        if (anim == null || lockedCount <= anim.lastLockedPiece) {
            return 0;
        }
        anim.lastLockedPiece = lockedCount;
        return lockedCount;
    }

    /** True ONLY when an active skill swarm is currently holding the weapon shattered (allows melee during post-skill visual rebuild!). */
    public static boolean isActivelyShattered(int playerId) {
        PlayerBladeVisual v = STATES.get(playerId);
        return v != null && v.bladeState() == STATE_SHATTERED;
    }

    public static PlayerBladeVisual get(int playerId) {
        return STATES.get(playerId);
    }

    public static int getBladeState(int playerId) {
        PlayerBladeVisual v = STATES.get(playerId);
        if (v != null) {
            return v.bladeState();
        }
        // Keep held sword displaying black hilt + diagonal spine while progressive crystal segments finish locking in!
        if (isReconstructing(playerId)) {
            return STATE_SHATTERED;
        }
        return STATE_FULL;
    }

    public static ThousandBladesEntity resolveActiveSwarm(Level level, int playerId) {
        if (level == null) return null;
        PlayerBladeVisual v = STATES.get(playerId);
        if (v != null && v.swarmEntityId() >= 0 && level.getEntity(v.swarmEntityId()) instanceof ThousandBladesEntity swarm && swarm.isAlive()) {
            return swarm;
        }
        return null;
    }

    public static void clearAll() {
        pausedAtNanos = 0L;
        pausedDurationNanos = 0L;
        clientComboPrimeUntilNanos = 0L;
        STATES.clear();
        RECONSTRUCTS.clear();
    }
}
