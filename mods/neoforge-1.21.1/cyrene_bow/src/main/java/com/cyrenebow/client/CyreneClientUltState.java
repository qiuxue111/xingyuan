package com.cyrenebow.client;

import net.minecraft.Util;

/**
 * Common-bytecode-safe client tracker for Cyrene Bow Mouse Side Button 5 Ultimate Charge state
 * and RMB use-session tracking (zero client-only imports so Item#use stays dedicated-server safe).
 */
public final class CyreneClientUltState {
    private static boolean ultCharging = false;
    private static int ultChargeTicks = 0;
    private static int useSessionId = 0;
    private static long useStartMs = 0L;

    private CyreneClientUltState() {
    }

    public static void onUseStart(boolean ignored) {
        useSessionId++;
        useStartMs = Util.getMillis();
    }

    public static void startUltCharging() {
        ultCharging = true;
        ultChargeTicks = 0;
    }

    public static int tickUltCharging() {
        if (!ultCharging) {
            return 0;
        }
        ultChargeTicks++;
        return ultChargeTicks;
    }

    public static int finishUltCharging() {
        int t = ultChargeTicks;
        ultCharging = false;
        ultChargeTicks = 0;
        return t;
    }

    public static float getUltChargeTicks(float partialTicks) {
        return ultCharging ? (ultChargeTicks + partialTicks) : 0.0F;
    }

    public static int getUseSessionId() {
        return useSessionId;
    }

    public static long getUseStartMs() {
        return useStartMs;
    }

    public static boolean isUltCharging() {
        return ultCharging;
    }

    public static void clearCharging() {
        ultCharging = false;
        ultChargeTicks = 0;
    }

    public static void reset() {
        ultCharging = false;
        ultChargeTicks = 0;
        useSessionId++;
        useStartMs = 0L;
    }
}
