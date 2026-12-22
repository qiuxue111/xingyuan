package com.fireflysword.compat;

import net.minecraftforge.fml.ModList;

/**
 * Central soft-dependency detection boundary.
 * NEVER imports any third-party mod classes so standalone runs with zero optional mods never trigger ClassNotFoundError.
 */
public final class CompatManager {
	public static final String SLASHBLADE_MOD_ID = "slashblade";
	public static final String YSM_MOD_ID = "yes_steve_model";

	private static Boolean slashBladeLoaded;
	private static Boolean ysmLoaded;

	private CompatManager() {
	}

	public static boolean isSlashBladeLoaded() {
		if (slashBladeLoaded == null) {
			slashBladeLoaded = ModList.get().isLoaded(SLASHBLADE_MOD_ID);
		}
		return slashBladeLoaded;
	}

	public static boolean isYsmLoaded() {
		if (ysmLoaded == null) {
			ysmLoaded = ModList.get().isLoaded(YSM_MOD_ID);
		}
		return ysmLoaded;
	}
}
