package com.fireflysword.compat.ysm;

import com.fireflysword.compat.CompatManager;

/**
 * Soft-dependency integration for Yes Steve Model (YSM).
 * True per-player runtime switching: when YSM renders a player, YSM cancels RenderPlayerEvent.Pre so
 * Vanilla HumanoidModelMixin and ItemInHandLayerMixin naturally never run (YSM plays its own sword animations,
 * while FireflySwordClient still triggers 1P grips and 3D crescent slash VFX). Whenever Vanilla PlayerRenderer
 * renders a player (YSM not installed, or player using Vanilla Steve/Alex), our full 6-bone Vanilla animations run!
 */
public final class YsmCompat {
	private YsmCompat() {
	}

	public static boolean isYsmInstalled() {
		return CompatManager.isYsmLoaded();
	}

	public static boolean shouldYieldThirdPersonPlayerModel() {
		return false;
	}
}
