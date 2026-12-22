package com.arisgear.client;

import com.arisgear.combat.ArisSupernovaCombat;
import net.minecraft.Util;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Common-bytecode-safe client state tracker for 3-Tier Sword of Light: Supernova:
 * - Tracks local Tier 2 RMB hold-charge (zero vanilla startUsingItem slowdown/arm-drop!).
 * - Tracks local Tier 3 Mouse5 Ultimate 『光！啊！』 hold-charge.
 * - Tracks synced firing-lock invincible Blue Laser Barrier & remote player charging VFX per entityId.
 * - Caches live 3rd-person world-space weapon barrel tip coordinates per entityId (Vanilla & YSM 2.6.5 safe).
 * - Tracks Vanilla HumanoidModel pose recency so mixins cleanly distinguish Vanilla Steve vs YSM!
 */
public final class ArisSupernovaClientState {
    public static final class BarrierVisual {
        public int remainingTicks;
        public int maxTicks;
        public int mode; // 2 = MODE_CHARGED, 3 = MODE_ULTIMATE
        public long lastUpdateMs;

        public BarrierVisual(int remainingTicks, int maxTicks, int mode) {
            this.remainingTicks = remainingTicks;
            this.maxTicks = Math.max(1, maxTicks);
            this.mode = mode;
            this.lastUpdateMs = Util.getMillis();
        }
    }

    public static final class RemoteChargeVisual {
        public int tier; // 0 = none, 2 = RMB Charged Laser, 3 = Mouse5 Ultimate
        public int ticks;
        public long startMs;

        public RemoteChargeVisual(int tier) {
            this.tier = tier;
            this.ticks = 0;
            this.startMs = Util.getMillis();
        }
    }

    public static final class UltChargeVisual {
        public int t2ActiveRem;
        public int t2RechargeRem;
        public int t3ActiveRem;
        public int t3RechargeRem;
        public long lastSyncMs;

        public UltChargeVisual(int t2Act, int t2Rec, int t3Act, int t3Rec) {
            this.t2ActiveRem = Math.max(0, t2Act);
            this.t2RechargeRem = Math.max(0, t2Rec);
            this.t3ActiveRem = Math.max(0, t3Act);
            this.t3RechargeRem = Math.max(0, t3Rec);
            this.lastSyncMs = Util.getMillis();
        }
    }

    public record UltChargeReading(
            int displayPercent,
            float fraction,
            float remainingSec,
            int totalSec,
            boolean activeFiring,
            boolean ready
    ) {
    }

    private record MuzzleSample(Vec3 pos, long timeMs) {
    }

    private record CamLocalOffset(float right, float up, float fwd, long timeMs) {
    }

    private static boolean t2Charging = false;
    private static int t2ChargeTicks = 0;
    private static InteractionHand t2ChargeHand = InteractionHand.MAIN_HAND;

    private static boolean ultCharging = false;
    private static int ultChargeTicks = 0;

    private static long lastFireMs = 0L;
    private static int lastFireTier = 0;
    private static long lastUltDenyMs = 0L;

    private static final Map<Integer, BarrierVisual> BARRIERS = new ConcurrentHashMap<>();
    private static final Map<Integer, RemoteChargeVisual> REMOTE_CHARGES = new ConcurrentHashMap<>();
    private static final Map<Integer, UltChargeVisual> ULT_CHARGES = new ConcurrentHashMap<>();
    private static final Map<Integer, MuzzleSample> THIRD_PERSON_MUZZLES = new ConcurrentHashMap<>();
    private static volatile MuzzleSample firstPersonMuzzle = null;
    private static volatile CamLocalOffset firstPersonCamOffset = null;
    private static final Map<Integer, Long> VANILLA_HUMANOID_POSED_MS = new ConcurrentHashMap<>();
    private static final Map<Integer, Long> YSM_SHOULDER_OVERRIDE_MS = new ConcurrentHashMap<>();

    private ArisSupernovaClientState() {
    }

    // -------------------------------------------------------------------------
    // Local Tier 2 RMB Hold-Charge (Full Mobility, No Vanilla startUsingItem!)
    // -------------------------------------------------------------------------
    public static void startT2Charge(InteractionHand hand) {
        t2Charging = true;
        t2ChargeTicks = 0;
        t2ChargeHand = (hand == null) ? InteractionHand.MAIN_HAND : hand;
    }

    public static int tickT2Charge() {
        if (!t2Charging) {
            return 0;
        }
        t2ChargeTicks++;
        return t2ChargeTicks;
    }

    public static boolean isT2Charging() {
        return t2Charging;
    }

    public static int getT2ChargeTicks() {
        return t2ChargeTicks;
    }

    public static InteractionHand getT2ChargeHand() {
        return t2ChargeHand;
    }

    public static float getT2ChargeProgress(float partialTicks) {
        if (!t2Charging) {
            return 0.0F;
        }
        return Math.min(1.0F, (t2ChargeTicks + partialTicks) / (float) ArisSupernovaCombat.TIER2_CHARGE_TICKS);
    }

    public static int finishT2Charge() {
        int ticks = t2ChargeTicks;
        t2Charging = false;
        t2ChargeTicks = 0;
        return ticks;
    }

    public static void clearT2Charge() {
        t2Charging = false;
        t2ChargeTicks = 0;
    }

    // -------------------------------------------------------------------------
    // Local Tier 3 Mouse5 Ultimate 『光！啊！』 Hold-Charge
    // -------------------------------------------------------------------------
    public static void startUltCharge() {
        ultCharging = true;
        ultChargeTicks = 0;
    }

    public static int tickUltCharge() {
        if (!ultCharging) {
            return 0;
        }
        ultChargeTicks++;
        return ultChargeTicks;
    }

    public static boolean isUltCharging() {
        return ultCharging;
    }

    public static int getUltChargeTicks() {
        return ultChargeTicks;
    }

    public static float getUltChargeProgress(float partialTicks) {
        if (!ultCharging) {
            return 0.0F;
        }
        return Math.min(1.0F, (ultChargeTicks + partialTicks) / (float) ArisSupernovaCombat.TIER3_ULT_CHARGE_TICKS);
    }

    public static int finishUltCharge() {
        int ticks = ultChargeTicks;
        ultCharging = false;
        ultChargeTicks = 0;
        return ticks;
    }

    public static void clearUltCharge() {
        ultCharging = false;
        ultChargeTicks = 0;
    }

    public static boolean isLocalChargingAny() {
        return t2Charging || ultCharging;
    }

    public static void markLocalFired(int tier) {
        lastFireMs = Util.getMillis();
        lastFireTier = tier;
    }

    public static float getRecentFireRecoil() {
        long elapsed = Util.getMillis() - lastFireMs;
        long dur = (lastFireTier >= 3) ? 480L : (lastFireTier == 2 ? 320L : 170L);
        if (elapsed < 0L || elapsed >= dur) {
            return 0.0F;
        }
        float f = 1.0F - (elapsed / (float) dur);
        return f * f;
    }

    public static void markUltDenied() {
        lastUltDenyMs = Util.getMillis();
    }

    public static float getUltDenyFlash() {
        long dt = Util.getMillis() - lastUltDenyMs;
        if (dt < 0L || dt >= 550L) {
            return 0.0F;
        }
        float f = 1.0F - (dt / 550.0F);
        return f * f;
    }

    // -------------------------------------------------------------------------
    // Synced Blue Laser Barrier + Remote Charging + 999999% Ultimate Recharge
    // -------------------------------------------------------------------------
    public static void applyServerSync(
            int entityId, int barrierRem, int barrierMax, int barrierMode, int chargeTier,
            int t2Act, int t2Rec, int t3Act, int t3Rec
    ) {
        if (barrierRem > 0 && barrierMax > 0) {
            BARRIERS.put(entityId, new BarrierVisual(barrierRem, barrierMax, barrierMode));
        } else {
            BARRIERS.remove(entityId);
        }

        if (chargeTier >= 2) {
            RemoteChargeVisual existing = REMOTE_CHARGES.get(entityId);
            if (existing == null || existing.tier != chargeTier) {
                REMOTE_CHARGES.put(entityId, new RemoteChargeVisual(chargeTier));
            }
        } else {
            REMOTE_CHARGES.remove(entityId);
        }

        if (t2Act > 0 || t2Rec > 0 || t3Act > 0 || t3Rec > 0) {
            ULT_CHARGES.put(entityId, new UltChargeVisual(t2Act, t2Rec, t3Act, t3Rec));
        } else {
            ULT_CHARGES.remove(entityId);
        }
    }

    public static void tickSyncedStates() {
        BARRIERS.entrySet().removeIf(e -> {
            BarrierVisual bv = e.getValue();
            bv.remainingTicks--;
            return bv.remainingTicks <= 0;
        });
        for (RemoteChargeVisual rc : REMOTE_CHARGES.values()) {
            rc.ticks++;
        }
        ULT_CHARGES.entrySet().removeIf(e -> {
            UltChargeVisual u = e.getValue();
            if (u.t2ActiveRem > 0) {
                u.t2ActiveRem--;
            } else if (u.t2RechargeRem > 0) {
                u.t2RechargeRem--;
            }
            if (u.t3ActiveRem > 0) {
                u.t3ActiveRem--;
            } else if (u.t3RechargeRem > 0) {
                u.t3RechargeRem--;
            }
            return u.t2ActiveRem <= 0 && u.t2RechargeRem <= 0 && u.t3ActiveRem <= 0 && u.t3RechargeRem <= 0;
        });
    }

    public static boolean isUltimateReady(int entityId, int weaponTier) {
        if (weaponTier < 2) {
            return false;
        }
        UltChargeVisual u = ULT_CHARGES.get(entityId);
        if (u == null) {
            return true;
        }
        return weaponTier >= 3
                ? (u.t3ActiveRem <= 0 && u.t3RechargeRem <= 0)
                : (u.t2ActiveRem <= 0 && u.t2RechargeRem <= 0);
    }

    public static UltChargeReading sampleUltCharge(int entityId, int weaponTier, float partialTicks) {
        int totalTicks = ArisSupernovaCombat.getUltRechargeTicksForTier(weaponTier);
        int totalSec = totalTicks / 20;
        if (weaponTier < 2) {
            return new UltChargeReading(0, 0.0F, 0.0F, totalSec, false, false);
        }
        UltChargeVisual u = ULT_CHARGES.get(entityId);
        if (u == null) {
            return new UltChargeReading(ArisSupernovaCombat.MAX_ULT_CHARGE_PERCENT, 1.0F, 0.0F, totalSec, false, true);
        }
        int actRem = (weaponTier >= 3) ? u.t3ActiveRem : u.t2ActiveRem;
        int recRem = (weaponTier >= 3) ? u.t3RechargeRem : u.t2RechargeRem;
        if (actRem > 0) {
            return new UltChargeReading(0, 0.0F, totalSec, totalSec, true, false);
        }
        if (recRem <= 0) {
            return new UltChargeReading(ArisSupernovaCombat.MAX_ULT_CHARGE_PERCENT, 1.0F, 0.0F, totalSec, false, true);
        }
        float smoothRem = Math.max(0.0F, recRem - Math.max(0.0F, Math.min(1.0F, partialTicks)));
        float frac = Math.max(0.0F, Math.min(1.0F, 1.0F - (smoothRem / (float) totalTicks)));
        int pct = Math.min(ArisSupernovaCombat.MAX_ULT_CHARGE_PERCENT - 1,
                (int) Math.floor(frac * (double) ArisSupernovaCombat.MAX_ULT_CHARGE_PERCENT));
        return new UltChargeReading(pct, frac, smoothRem / 20.0F, totalSec, false, false);
    }

    public static boolean isBarrierActive(int entityId) {
        BarrierVisual bv = BARRIERS.get(entityId);
        return bv != null && bv.remainingTicks > 0;
    }

    public static BarrierVisual getBarrier(int entityId) {
        BarrierVisual bv = BARRIERS.get(entityId);
        return (bv != null && bv.remainingTicks > 0) ? bv : null;
    }

    public static Map<Integer, BarrierVisual> getAllBarriers() {
        return BARRIERS;
    }

    public static RemoteChargeVisual getRemoteCharge(int entityId) {
        return REMOTE_CHARGES.get(entityId);
    }

    public static boolean isEntityChargingAny(int entityId, boolean isLocal) {
        if (isLocal && (t2Charging || ultCharging)) {
            return true;
        }
        RemoteChargeVisual rc = REMOTE_CHARGES.get(entityId);
        return rc != null && rc.tier >= 2;
    }

    // -------------------------------------------------------------------------
    // Live 3D Muzzle Capture + Vanilla HumanoidModel Detection
    // -------------------------------------------------------------------------
    public static void recordThirdPersonMuzzle(int entityId, Vec3 worldPos) {
        THIRD_PERSON_MUZZLES.put(entityId, new MuzzleSample(worldPos, Util.getMillis()));
    }

    public static Vec3 getRecentThirdPersonMuzzle(int entityId) {
        MuzzleSample s = THIRD_PERSON_MUZZLES.get(entityId);
        if (s != null && (Util.getMillis() - s.timeMs) <= 180L) {
            return s.pos;
        }
        return null;
    }

    public static void recordFirstPersonMuzzle(Vec3 worldPos) {
        firstPersonMuzzle = new MuzzleSample(worldPos, Util.getMillis());
    }

    public static Vec3 getRecentFirstPersonMuzzle() {
        MuzzleSample s = firstPersonMuzzle;
        if (s != null && (Util.getMillis() - s.timeMs) <= 180L) {
            return s.pos;
        }
        return null;
    }

    public static void recordFirstPersonCamLocalOffset(float rightOff, float upOff, float fwdOff) {
        firstPersonCamOffset = new CamLocalOffset(rightOff, upOff, fwdOff, Util.getMillis());
    }

    /**
     * Reconstructs exact zero-lag 1st-person barrel tip in world space using the CURRENT frame's camera vectors
     * AND exact `fovRatio = tan(worldFov/2) / tan(handFov/2)` projection scaling so the world-space laser exits
     * the EXACT screen pixel of the 1st-person gun barrel at ANY FOV (30° Zoom -> 110° Quake Pro -> Sprint/Flight)!
     */
    public static Vec3 computeLiveFirstPersonMuzzle(Vec3 camPos, Vec3 camRight, Vec3 camUp, Vec3 camLook, float fovRatio) {
        CamLocalOffset off = firstPersonCamOffset;
        float r = 0.72F, u = -0.52F, f = 1.48F;
        if (off != null && (Util.getMillis() - off.timeMs) <= 350L) {
            r = off.right;
            u = off.up;
            f = off.fwd;
        }
        return camPos.add(camRight.scale(r * fovRatio)).add(camUp.scale(u * fovRatio)).add(camLook.scale(f));
    }

    public static Vec3 computeLiveFirstPersonMuzzle(Vec3 camPos, Vec3 camRight, Vec3 camUp, Vec3 camLook) {
        return computeLiveFirstPersonMuzzle(camPos, camRight, camUp, camLook, 1.0F);
    }

    public static void markVanillaHumanoidPosed(int entityId) {
        VANILLA_HUMANOID_POSED_MS.put(entityId, Util.getMillis());
    }

    public static boolean wasVanillaHumanoidPosedRecently(int entityId) {
        Long ts = VANILLA_HUMANOID_POSED_MS.get(entityId);
        return ts != null && (Util.getMillis() - ts) <= 220L;
    }

    public static void markYsmShoulderOverride(int entityId) {
        YSM_SHOULDER_OVERRIDE_MS.put(entityId, Util.getMillis());
    }

    public static boolean isYsmShoulderOverrideActive(int entityId) {
        Long ts = YSM_SHOULDER_OVERRIDE_MS.get(entityId);
        return ts != null && (Util.getMillis() - ts) <= 220L;
    }

    public static void reset() {
        t2Charging = false;
        t2ChargeTicks = 0;
        t2ChargeHand = InteractionHand.MAIN_HAND;
        ultCharging = false;
        ultChargeTicks = 0;
        lastFireMs = 0L;
        lastFireTier = 0;
        lastUltDenyMs = 0L;
        BARRIERS.clear();
        REMOTE_CHARGES.clear();
        ULT_CHARGES.clear();
        THIRD_PERSON_MUZZLES.clear();
        firstPersonMuzzle = null;
        firstPersonCamOffset = null;
        VANILLA_HUMANOID_POSED_MS.clear();
        YSM_SHOULDER_OVERRIDE_MS.clear();
    }
}
