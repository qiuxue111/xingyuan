package com.modaoqianren.core;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * High-FPS System.nanoTime() choreography state engine for Thousand Demon Daggers (魔刀千刃):
 * - Left-click melee uses Firefly Sword's exact fast/slow 3-hit combo cadence (Diagonal Down -> Reverse Up -> Overhead Cleave),
 *   with 19-channel 3rd-person + 1st-person Quaternion cross-fading and delayed cut-launch translucent purple slash-arc VFX!
 * - Preserves dedicated Stage 3 Ultimate cast choreography.
 */
public final class ModaoSwingState {
    public static final int ACTION_SLASH_1 = 0;       // Firefly COMBO_DIAGONAL_DOWN
    public static final int ACTION_SLASH_2 = 1;       // Firefly COMBO_REVERSE_UP
    public static final int ACTION_SLASH_3 = 2;       // Firefly COMBO_OVERHEAD_CLEAVE
    public static final int ACTION_STAGE1_SLASH = 3;  // Legacy fallback (Stage 1 uses entity-locked liveSwarm)
    public static final int ACTION_ULT_CAST = 6;      // Stage 3 cone-burst release thrust

    public static final int TP_POSE_LEN = 19;

    // Firefly Sword's exact responsive combo cadence & cross-fade timings
    private static final double MIN_NORMAL_RETRIGGER_SEC = 0.145;
    private static final double FAST_THRESHOLD_SEC = 0.48;
    private static final double COMBO_CHAIN_WINDOW_SEC = 1.95;
    private static final double BLEND_DURATION_SEC = 0.060;
    private static final double RECENT_EQUIP_SUPPRESS_SEC = 0.45;

    public static final class ActionSnapshot {
        public final int action;
        public final boolean fast;
        public final boolean offHand;
        public final float progress;
        public final float blendAlpha;
        public final float vfxTriggerProgress;
        public final Vector3f fromFpPos;
        public final Quaternionf fromFpRot;
        public final float[] fromTpPose;

        ActionSnapshot(int action, boolean fast, boolean offHand, float progress, float blendAlpha,
                       float vfxTriggerProgress, Vector3f fromFpPos, Quaternionf fromFpRot, float[] fromTpPose) {
            this.action = action;
            this.fast = fast;
            this.offHand = offHand;
            this.progress = progress;
            this.blendAlpha = blendAlpha;
            this.vfxTriggerProgress = vfxTriggerProgress;
            this.fromFpPos = fromFpPos;
            this.fromFpRot = fromFpRot;
            this.fromTpPose = fromTpPose;
        }

        public boolean isNormalSlash() {
            return this.action == ACTION_SLASH_1
                    || this.action == ACTION_SLASH_2
                    || this.action == ACTION_SLASH_3;
        }
    }

    private static final class Entry {
        int action = ACTION_SLASH_1;
        int normalStep = -1;
        boolean fast = false;
        boolean offHand = false;
        long startNanos = 0L;
        long lockUntilNanos = 0L;
        double durationSec = 0.56;

        boolean vfxPending = false;
        float vfxTriggerProgress = 0.24F;

        final Vector3f liveFpPos = new Vector3f();
        final Quaternionf liveFpRot = new Quaternionf();
        final Vector3f fromFpPos = new Vector3f();
        final Quaternionf fromFpRot = new Quaternionf();

        final float[] liveTpPose = new float[] {
                -0.78F, -0.38F, +0.08F, +0.20F, 0.04F, 0.02F,
                -0.82F, -0.14F, 0.0F, 0.30F, 0.0F,
                -0.10F, +0.12F, 0.05F, +10.0F, -12.0F,
                0.0F, 0.0F, 0.0F
        };
        final float[] fromTpPose = new float[TP_POSE_LEN];
        boolean hasActiveBlend = false;
    }

    private static final Map<Integer, Entry> STATES = new ConcurrentHashMap<>();

    private ModaoSwingState() {
    }

    public static boolean triggerNormalSwing(int entityId, boolean offHand) {
        long now = ModaoClientState.animationNanos();
        pruneOld(now);
        Entry e = STATES.computeIfAbsent(entityId, k -> new Entry());
        if (now < e.lockUntilNanos) {
            return false;
        }
        double since = e.startNanos == 0L ? 999.0 : (now - e.startNanos) / 1.0E9;
        if (since < MIN_NORMAL_RETRIGGER_SEC) {
            return false;
        }

        snapshotBlend(e, since);
        e.offHand = offHand;
        e.vfxPending = true;

        boolean fast = since < FAST_THRESHOLD_SEC;
        if (since <= COMBO_CHAIN_WINDOW_SEC && e.normalStep >= 0) {
            e.normalStep = (e.normalStep + 1) % 3;
        } else {
            e.normalStep = 0;
        }
        e.action = e.normalStep;
        e.fast = fast;
        if (fast) {
            e.durationSec = 0.29;
            e.vfxTriggerProgress = 0.13F;
        } else {
            e.durationSec = (e.action == ACTION_SLASH_3) ? 0.64 : 0.56;
            e.vfxTriggerProgress = (e.action == ACTION_SLASH_3) ? 0.27F : 0.24F;
        }
        e.startNanos = now;
        return true;
    }

    public static void triggerSpecialAction(int entityId, int action, double durationSec, double lockSec) {
        long now = ModaoClientState.animationNanos();
        pruneOld(now);
        Entry e = STATES.computeIfAbsent(entityId, k -> new Entry());
        double since = e.startNanos == 0L ? 999.0 : (now - e.startNanos) / 1.0E9;
        snapshotBlend(e, since);
        e.offHand = false;
        e.action = action;
        e.fast = false;
        e.vfxPending = false;
        e.vfxTriggerProgress = 1.0F;
        e.durationSec = durationSec;
        e.startNanos = now;
        e.lockUntilNanos = now + (long) (lockSec * 1.0E9);
    }

    private static void snapshotBlend(Entry e, double since) {
        if (e.startNanos != 0L && since < e.durationSec) {
            e.fromFpPos.set(e.liveFpPos);
            e.fromFpRot.set(e.liveFpRot);
            System.arraycopy(e.liveTpPose, 0, e.fromTpPose, 0, TP_POSE_LEN);
            e.hasActiveBlend = true;
        } else {
            e.fromFpPos.zero();
            e.fromFpRot.identity();
            e.hasActiveBlend = false;
        }
    }

    public static boolean consumeVfxIfReady(int entityId, float progress) {
        Entry e = STATES.get(entityId);
        if (e != null && e.vfxPending && progress >= e.vfxTriggerProgress) {
            e.vfxPending = false;
            return true;
        }
        return false;
    }

    public static void recordLiveFpPose(int entityId, Vector3f pos, Quaternionf rot) {
        Entry e = STATES.computeIfAbsent(entityId, k -> new Entry());
        e.liveFpPos.set(pos);
        e.liveFpRot.set(rot);
    }

    public static void recordLiveThirdPersonPose(int entityId, float[] pose19) {
        Entry e = STATES.computeIfAbsent(entityId, k -> new Entry());
        System.arraycopy(pose19, 0, e.liveTpPose, 0, TP_POSE_LEN);
    }

    public static ActionSnapshot sampleActive(int entityId) {
        Entry e = STATES.get(entityId);
        if (e == null || e.startNanos == 0L) {
            return null;
        }
        double elapsed = (ModaoClientState.animationNanos() - e.startNanos) / 1.0E9;
        if (elapsed < 0.0 || elapsed >= e.durationSec) {
            return null;
        }
        float progress = ModaoKeyframeTrack.clamp((float) (elapsed / e.durationSec), 0.0F, 1.0F);
        float blendAlpha = e.hasActiveBlend
                ? ModaoKeyframeTrack.clamp((float) (elapsed / BLEND_DURATION_SEC), 0.0F, 1.0F)
                : 1.0F;
        return new ActionSnapshot(
                e.action, e.fast, e.offHand, progress, blendAlpha,
                e.vfxTriggerProgress, e.fromFpPos, e.fromFpRot, e.fromTpPose
        );
    }

    public static boolean isActiveOrRecent(int entityId) {
        Entry e = STATES.get(entityId);
        if (e == null || e.startNanos == 0L) {
            return false;
        }
        double elapsed = (ModaoClientState.animationNanos() - e.startNanos) / 1.0E9;
        return elapsed >= 0.0 && elapsed <= (e.durationSec + RECENT_EQUIP_SUPPRESS_SEC);
    }

    public static void clearAll() {
        STATES.clear();
    }

    private static void pruneOld(long now) {
        if (STATES.size() > 256) {
            STATES.entrySet().removeIf(en -> (now - en.getValue().startNanos) > 20_000_000_000L);
        }
    }
}
