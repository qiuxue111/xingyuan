package com.castoricescythe.core;

/**
 * Side-safe client HUD cache populated by NewbudSyncPayload.
 */
public final class ClientNewbudHudState {
    private static volatile int newbud = 0;
    private static volatile int domainRemaining = 0;
    private static volatile int domainMax = 0;
    private static volatile int cocoonCooldownTicks = 0;
    private static volatile boolean ultimateDomain = false;
    private static volatile long lastUpdateMs = 0L;

    private ClientNewbudHudState() {
    }

    public static void update(int nb, int domRem, int domMax, int cocoonCd, boolean ultDom) {
        newbud = Math.max(0, Math.min(100, nb));
        domainRemaining = Math.max(0, domRem);
        domainMax = Math.max(0, domMax);
        cocoonCooldownTicks = Math.max(0, cocoonCd);
        ultimateDomain = ultDom;
        lastUpdateMs = System.currentTimeMillis();
    }

    public static void reset() {
        newbud = 0;
        domainRemaining = 0;
        domainMax = 0;
        cocoonCooldownTicks = 0;
        ultimateDomain = false;
        lastUpdateMs = 0L;
    }

    public static int getNewbud() {
        return newbud;
    }

    public static int getDomainRemaining() {
        return domainRemaining;
    }

    public static int getDomainMax() {
        return domainMax;
    }

    public static int getCocoonCooldownTicks() {
        return cocoonCooldownTicks;
    }

    public static boolean isUltimateDomain() {
        return ultimateDomain;
    }

    public static long getLastUpdateMs() {
        return lastUpdateMs;
    }
}
