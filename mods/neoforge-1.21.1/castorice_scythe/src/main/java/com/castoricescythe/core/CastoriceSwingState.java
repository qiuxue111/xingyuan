package com.castoricescythe.core;

import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * High-FPS System.nanoTime() choreography state engine with Fast vs Slow detection for BOTH cuts AND recovery twirls,
 * plus separate live/from ExtraScytheSpin tracking so cancelling mid-twirl cross-fades cleanly without any wrist pop!
 */
public final class CastoriceSwingState {
    public static final int COMBO_HORIZONTAL_SWEEP = 0;
    public static final int COMBO_MOON_WHIRL = 1;
    public static final int COMBO_CHARGED_CLEAVE = 2;

    private static final double MIN_NORMAL_RETRIGGER_SEC = 0.21;
    private static final double FAST_THRESHOLD_SEC = 0.78;
    private static final double COMBO_CHAIN_WINDOW_SEC = 2.40;
    private static final double BLEND_DURATION_SEC = 0.085;
    private static final double RECENT_EQUIP_SUPPRESS_SEC = 0.45;

    public static final class SwingSnapshot {
        public final int combo;
        public final boolean fast;
        public final boolean offHand;
        public final float progress;
        public final float blendAlpha;
        public final float vfxTriggerProgress;
        public final float twirlTriggerProgress;
        public final Vector3f fromFpPos;
        public final Quaternionf fromFpRot;
        public final Quaternionf fromFpExtraSpin;

        SwingSnapshot(int combo, boolean fast, boolean offHand, float progress, float blendAlpha,
                      float vfxTriggerProgress, float twirlTriggerProgress,
                      Vector3f fromFpPos, Quaternionf fromFpRot, Quaternionf fromFpExtraSpin) {
            this.combo = combo;
            this.fast = fast;
            this.offHand = offHand;
            this.progress = progress;
            this.blendAlpha = blendAlpha;
            this.vfxTriggerProgress = vfxTriggerProgress;
            this.twirlTriggerProgress = twirlTriggerProgress;
            this.fromFpPos = fromFpPos;
            this.fromFpRot = fromFpRot;
            this.fromFpExtraSpin = fromFpExtraSpin;
        }
    }

    private static final class Entry {
        int combo = COMBO_HORIZONTAL_SWEEP;
        int normalStep = -1;
        boolean fast = false;
        boolean offHand = false;
        long startNanos = 0L;
        long lastChargedNanos = 0L;
        double durationSec = 1.96;
        boolean vfxPending = false;
        float vfxTriggerProgress = 0.087F;
        boolean twirlSfxPending = false;
        float twirlTriggerProgress = 0.276F;
        final Vector3f liveFpPos = new Vector3f();
        final Quaternionf liveFpRot = new Quaternionf();
        final Quaternionf liveFpExtraSpin = new Quaternionf();
        long lastLiveChargeNanos = 0L;
        final Vector3f fromFpPos = new Vector3f();
        final Quaternionf fromFpRot = new Quaternionf();
        final Quaternionf fromFpExtraSpin = new Quaternionf();
        boolean hasActiveBlend = false;
    }

    private static final Map<Integer, Entry> STATES = new ConcurrentHashMap<>();

    private CastoriceSwingState() {
    }

    public static boolean triggerNormalSwing(int entityId, boolean offHand) {
        long now = System.nanoTime();
        pruneOld(now);
        Entry e = STATES.computeIfAbsent(entityId, k -> new Entry());
        if (e.lastChargedNanos != 0L && (now - e.lastChargedNanos) < 280_000_000L) {
            return false;
        }
        double since = e.startNanos == 0L ? 999.0 : (now - e.startNanos) / 1.0E9;
        if (since < MIN_NORMAL_RETRIGGER_SEC) {
            return false;
        }
        snapshotBlend(e, now, since);
        e.offHand = offHand;
        boolean fast = since < FAST_THRESHOLD_SEC;
        if (since <= COMBO_CHAIN_WINDOW_SEC && e.normalStep >= 0) {
            e.normalStep = (e.normalStep + 1) % 2;
        } else {
            e.normalStep = 0;
        }
        e.combo = e.normalStep;
        e.fast = fast;
        e.vfxPending = true;
        e.twirlSfxPending = true;
        if (fast) {
            e.durationSec = 1.40;
            e.vfxTriggerProgress = 0.064F;
            e.twirlTriggerProgress = 0.286F;
        } else {
            e.durationSec = 1.96;
            e.vfxTriggerProgress = 0.087F;
            e.twirlTriggerProgress = 0.276F;
        }
        e.startNanos = now;
        return true;
    }

    public static void triggerChargedCleave(int entityId, boolean offHand) {
        long now = System.nanoTime();
        pruneOld(now);
        Entry e = STATES.computeIfAbsent(entityId, k -> new Entry());
        double since = e.startNanos == 0L ? 999.0 : (now - e.startNanos) / 1.0E9;
        snapshotBlend(e, now, since);
        e.offHand = offHand;
        e.combo = COMBO_CHARGED_CLEAVE;
        e.fast = false;
        e.vfxPending = false;
        e.twirlSfxPending = true;
        e.durationSec = 2.05;
        e.twirlTriggerProgress = 0.307F;
        e.startNanos = now;
        e.lastChargedNanos = now;
    }

    public static boolean consumeVfxIfReady(int entityId, float progress) {
        Entry e = STATES.get(entityId);
        if (e == null) {
            return false;
        }
        synchronized (e) {
            if (e.vfxPending && progress >= e.vfxTriggerProgress) {
                e.vfxPending = false;
                return true;
            }
            return false;
        }
    }

    public static boolean consumeTwirlSfxIfReady(int entityId, float progress) {
        Entry e = STATES.get(entityId);
        if (e == null) {
            return false;
        }
        synchronized (e) {
            if (e.twirlSfxPending && progress >= e.twirlTriggerProgress) {
                e.twirlSfxPending = false;
                return true;
            }
            return false;
        }
    }

    private static void snapshotBlend(Entry e, long now, double since) {
        boolean fromActiveSwing = e.startNanos != 0L && since < e.durationSec;
        boolean fromRecentCharge = e.lastLiveChargeNanos != 0L && (now - e.lastLiveChargeNanos) < 160_000_000L;
        if (fromActiveSwing || fromRecentCharge) {
            e.fromFpPos.set(e.liveFpPos);
            e.fromFpRot.set(e.liveFpRot);
            e.fromFpExtraSpin.set(e.liveFpExtraSpin);
            e.hasActiveBlend = true;
        } else {
            e.fromFpPos.zero();
            e.fromFpRot.identity();
            e.fromFpExtraSpin.identity();
            e.hasActiveBlend = false;
        }
    }

    private static void pruneOld(long now) {
        if (STATES.size() > 256) {
            STATES.entrySet().removeIf(en -> (now - en.getValue().startNanos) > 20_000_000_000L);
        }
    }

    public static SwingSnapshot sampleActive(int entityId) {
        Entry e = STATES.get(entityId);
        if (e == null || e.startNanos == 0L) {
            return null;
        }
        double elapsed = (System.nanoTime() - e.startNanos) / 1.0E9;
        if (elapsed < 0.0 || elapsed >= e.durationSec) {
            return null;
        }
        float p = Mth.clamp((float) (elapsed / e.durationSec), 0.0F, 1.0F);
        float blend = e.hasActiveBlend ? Mth.clamp((float) (elapsed / BLEND_DURATION_SEC), 0.0F, 1.0F) : 1.0F;
        return new SwingSnapshot(
                e.combo, e.fast, e.offHand, p, blend,
                e.vfxTriggerProgress, e.twirlTriggerProgress,
                e.fromFpPos, e.fromFpRot, e.fromFpExtraSpin
        );
    }

    public static boolean isActiveOrRecentlySwinging(int entityId) {
        Entry e = STATES.get(entityId);
        if (e == null || e.startNanos == 0L) {
            return false;
        }
        double elapsed = (System.nanoTime() - e.startNanos) / 1.0E9;
        return elapsed >= 0.0 && elapsed <= (e.durationSec + RECENT_EQUIP_SUPPRESS_SEC);
    }

    public static void recordLiveFirstPersonPose(int entityId, Vector3f pos, Quaternionf handRot, Quaternionf extraSpin) {
        Entry e = STATES.get(entityId);
        if (e != null) {
            e.liveFpPos.set(pos);
            e.liveFpRot.set(handRot);
            e.liveFpExtraSpin.set(extraSpin);
        }
    }

    public static void recordLiveChargePose(int entityId, Vector3f pos, Quaternionf handRot, Quaternionf extraSpin) {
        Entry e = STATES.computeIfAbsent(entityId, k -> new Entry());
        e.liveFpPos.set(pos);
        e.liveFpRot.set(handRot);
        e.liveFpExtraSpin.set(extraSpin);
        e.lastLiveChargeNanos = System.nanoTime();
    }
}
