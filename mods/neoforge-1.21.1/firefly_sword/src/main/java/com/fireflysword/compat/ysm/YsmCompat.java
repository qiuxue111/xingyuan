package com.fireflysword.compat.ysm;

import com.fireflysword.compat.CompatManager;

/**
 * Soft-dependency integration for Yes Steve Model (YSM).
 * When YSM is loaded, YSM owns 3rd-person anime player bone rendering; we automatically yield our
 * vanilla HumanoidModel 3rd-person bone overrides to prevent skeleton fighting/clipping while
 * keeping our 1st-person hand-grip animations and 3D glowing crescent slash VFX 100% active!
 */
public final class YsmCompat {
	private YsmCompat() {
	}

	public static boolean shouldYieldThirdPersonPlayerModel() {
		return CompatManager.isYsmLoaded();
	}
}
