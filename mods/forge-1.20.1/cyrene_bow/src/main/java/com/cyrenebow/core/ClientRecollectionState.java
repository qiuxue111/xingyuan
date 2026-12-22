package com.cyrenebow.core;

public final class ClientRecollectionState {
    private static int recollection = 0;
    private static int threshold = 24;
    private static int rippleTicksLeft = 0;
    private static int domainTicksLeft = 0;
    private static boolean domainEternal = false;
    private static int ultTicksLeft = 0;

    private ClientRecollectionState() {
    }

    public static void update(int rec, int thresh, int rippleTicks, int domainTicks, boolean eternal, int ultTicks) {
        recollection = Math.max(0, rec);
        threshold = Math.max(12, thresh);
        rippleTicksLeft = Math.max(0, rippleTicks);
        domainTicksLeft = Math.max(0, domainTicks);
        domainEternal = eternal;
        ultTicksLeft = Math.max(0, ultTicks);
    }

    public static void reset() {
        recollection = 0;
        threshold = 24;
        rippleTicksLeft = 0;
        domainTicksLeft = 0;
        domainEternal = false;
        ultTicksLeft = 0;
    }

    public static int getRecollection() {
        return recollection;
    }

    public static int getThreshold() {
        return threshold;
    }

    public static boolean isUltimateActive() {
        return ultTicksLeft > 0;
    }

    public static int getUltTicksLeft() {
        return ultTicksLeft;
    }

    public static boolean isUltimateReady() {
        return recollection >= threshold && ultTicksLeft <= 0;
    }

    public static int getRippleTicksLeft() {
        return rippleTicksLeft;
    }

    public static boolean isInRippleState() {
        return rippleTicksLeft > 0;
    }

    public static int getDomainTicksLeft() {
        return domainTicksLeft;
    }

    public static boolean isDomainEternal() {
        return domainEternal;
    }
}
