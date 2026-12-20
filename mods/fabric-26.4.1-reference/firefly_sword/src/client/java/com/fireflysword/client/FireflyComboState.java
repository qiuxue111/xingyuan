package com.fireflysword.client;

import net.minecraft.world.InteractionHand;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * High-FPS real-time swing engine (v1.5.0):
 *  - Continuous System.nanoTime() monitor-FPS clock (60/120/240 FPS)
 *  - Fast Light Slashes (快挥) & Slow Heavy Cleaves (慢挥)
 *  - Full 16-channel 3rd-person pose cross-fading (arms, off-arm, torso 3-axis, 3D root shift, legs, blade)
 *  - Delayed cut-launch VFX trigger latch
 */
public final class FireflyComboState {
	public static final int COMBO_DIAGONAL_DOWN = 0;
	public static final int COMBO_REVERSE_UP = 1;
	public static final int COMBO_OVERHEAD_CLEAVE = 2;
	public static final int COMBO_SKILL_WAVE = 3;

	// [0..2] mainArm(x,y,z), [3..5] body(y,x,z), [6..7] offArmFallback(x,z),
	// [8..10] rootShift(x,y,z), [11..13] legs(leadX,trailX,splayZ), [14..15] item(rollY,pitchX),
	// [16..18] headOffset(y,x,z)
	public static final int TP_POSE_LEN = 19;

	private static final double MIN_NORMAL_RETRIGGER_SEC = 0.145;
	private static final double MIN_SKILL_DEDUP_SEC = 0.28;
	private static final double FAST_THRESHOLD_SEC = 0.48;
	private static final double COMBO_CHAIN_WINDOW_SEC = 1.95;
	private static final double BLEND_DURATION_SEC = 0.060;
	private static final double RECENT_EQUIP_SUPPRESS_SEC = 0.45;

	public static final class SwingSnapshot {
		public final int combo;
		public final boolean fast;
		public final InteractionHand hand;
		public final float progress;
		public final float blendAlpha;
		public final float vfxTriggerProgress;
		public final Vector3f fromFpPos;
		public final Quaternionf fromFpRot;
		public final float[] fromTpPose;

		SwingSnapshot(int combo, boolean fast, InteractionHand hand, float progress, float blendAlpha,
				float vfxTriggerProgress, Vector3f fromFpPos, Quaternionf fromFpRot, float[] fromTpPose) {
			this.combo = combo;
			this.fast = fast;
			this.hand = hand;
			this.progress = progress;
			this.blendAlpha = blendAlpha;
			this.vfxTriggerProgress = vfxTriggerProgress;
			this.fromFpPos = fromFpPos;
			this.fromFpRot = fromFpRot;
			this.fromTpPose = fromTpPose;
		}
	}

	public record TriggerResult(boolean accepted, int combo, boolean fast) {}

	private static final class Entry {
		int combo = COMBO_DIAGONAL_DOWN;
		int normalStep = -1;
		boolean fast = false;
		InteractionHand hand = InteractionHand.MAIN_HAND;
		long startNanos = 0L;
		double durationSec = 0.54;
		long lastSkillNanos = 0L;

		boolean vfxPending = false;
		float vfxTriggerProgress = 0.22F;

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

	private FireflyComboState() {
	}

	public static TriggerResult onSwingTriggered(
			int entityId,
			InteractionHand hand,
			int durationTicks,
			boolean forceHeavy) {
		long now = System.nanoTime();
		if (STATES.size() > 256) {
			STATES.entrySet().removeIf(e -> (now - e.getValue().startNanos) > 20_000_000_000L);
		}
		Entry entry = STATES.computeIfAbsent(entityId, id -> new Entry());

		boolean isSkill = durationTicks >= 13;
		double sinceStart = (entry.startNanos == 0L) ? 999.0 : (now - entry.startNanos) / 1.0E9;

		if (isSkill) {
			double sinceSkill = (entry.lastSkillNanos == 0L) ? 999.0 : (now - entry.lastSkillNanos) / 1.0E9;
			if (sinceSkill < MIN_SKILL_DEDUP_SEC) {
				return new TriggerResult(false, entry.combo, entry.fast);
			}
		} else {
			if (sinceStart < MIN_NORMAL_RETRIGGER_SEC) {
				return new TriggerResult(false, entry.combo, entry.fast);
			}
		}

		boolean wasMidSwing = entry.startNanos != 0L && sinceStart < entry.durationSec;
		if (wasMidSwing) {
			entry.fromFpPos.set(entry.liveFpPos);
			entry.fromFpRot.set(entry.liveFpRot);
			System.arraycopy(entry.liveTpPose, 0, entry.fromTpPose, 0, TP_POSE_LEN);
			entry.hasActiveBlend = true;
		} else {
			entry.fromFpPos.zero();
			entry.fromFpRot.identity();
			entry.hasActiveBlend = false;
		}

		entry.hand = hand;
		entry.vfxPending = true;

		if (isSkill) {
			entry.combo = COMBO_SKILL_WAVE;
			entry.fast = false;
			entry.durationSec = 0.62;
			entry.vfxTriggerProgress = 0.22F;
			entry.startNanos = now;
			entry.lastSkillNanos = now;
			return new TriggerResult(true, entry.combo, false);
		}

		boolean fast = !forceHeavy && sinceStart < FAST_THRESHOLD_SEC;
		if (sinceStart <= COMBO_CHAIN_WINDOW_SEC && entry.normalStep >= 0) {
			entry.normalStep = (entry.normalStep + 1) % 3;
		} else {
			entry.normalStep = 0;
		}
		entry.combo = entry.normalStep;
		entry.fast = fast;
		if (fast) {
			entry.durationSec = 0.29;
			entry.vfxTriggerProgress = 0.13F;
		} else {
			entry.durationSec = (entry.combo == COMBO_OVERHEAD_CLEAVE) ? 0.64 : 0.56;
			entry.vfxTriggerProgress = (entry.combo == COMBO_OVERHEAD_CLEAVE) ? 0.27F : 0.24F;
		}
		entry.startNanos = now;
		return new TriggerResult(true, entry.combo, fast);
	}

	public static boolean consumeVfxIfReady(int entityId, float progress) {
		Entry entry = STATES.get(entityId);
		if (entry != null && entry.vfxPending && progress >= entry.vfxTriggerProgress) {
			entry.vfxPending = false;
			return true;
		}
		return false;
	}

	public static SwingSnapshot sampleActive(int entityId) {
		Entry entry = STATES.get(entityId);
		if (entry == null || entry.startNanos == 0L) {
			return null;
		}
		double elapsed = (System.nanoTime() - entry.startNanos) / 1.0E9;
		if (elapsed < 0.0 || elapsed >= entry.durationSec) {
			return null;
		}
		float progress = (float) Math.clamp(elapsed / entry.durationSec, 0.0, 1.0);
		float blendAlpha = entry.hasActiveBlend
				? (float) Math.clamp(elapsed / BLEND_DURATION_SEC, 0.0, 1.0)
				: 1.0F;
		return new SwingSnapshot(
				entry.combo,
				entry.fast,
				entry.hand,
				progress,
				blendAlpha,
				entry.vfxTriggerProgress,
				entry.fromFpPos,
				entry.fromFpRot,
				entry.fromTpPose
		);
	}

	public static void recordLiveFirstPersonPose(int entityId, Vector3f pos, Quaternionf rot) {
		Entry entry = STATES.get(entityId);
		if (entry != null) {
			entry.liveFpPos.set(pos);
			entry.liveFpRot.set(rot);
		}
	}

	public static void recordLiveThirdPersonPose(int entityId, float[] pose16) {
		Entry entry = STATES.get(entityId);
		if (entry != null) {
			System.arraycopy(pose16, 0, entry.liveTpPose, 0, TP_POSE_LEN);
		}
	}

	public static boolean isActiveOrRecentlySwinging(int entityId) {
		Entry entry = STATES.get(entityId);
		if (entry == null || entry.startNanos == 0L) {
			return false;
		}
		double elapsed = (System.nanoTime() - entry.startNanos) / 1.0E9;
		return elapsed >= 0.0 && elapsed <= (entry.durationSec + RECENT_EQUIP_SUPPRESS_SEC);
	}
}
