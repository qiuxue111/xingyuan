package com.fireflysword.client;

/**
 * Client-side tracker for Firefly Tier 3 Mouse Side Button 5 Ultimate Charge state.
 */
public final class FireflyClientUltState {
	private static boolean ultCharging = false;
	private static int ultChargeTicks = 0;

	private FireflyClientUltState() {
	}

	public static void startCharging() {
		ultCharging = true;
		ultChargeTicks = 0;
	}

	public static int tickCharging() {
		if (!ultCharging) {
			return 0;
		}
		ultChargeTicks++;
		return ultChargeTicks;
	}

	public static boolean isUltCharging() {
		return ultCharging;
	}

	public static int getChargeTicks() {
		return ultChargeTicks;
	}

	public static float getChargeTicks(float partialTicks) {
		return ultCharging ? (ultChargeTicks + partialTicks) : 0.0F;
	}

	public static int finishCharging() {
		int t = ultChargeTicks;
		ultCharging = false;
		ultChargeTicks = 0;
		return t;
	}

	public static void clearCharging() {
		ultCharging = false;
		ultChargeTicks = 0;
	}

	public static void reset() {
		ultCharging = false;
		ultChargeTicks = 0;
	}
}
