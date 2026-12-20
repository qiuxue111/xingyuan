package com.fireflysword.compat.slashblade;

import com.fireflysword.FireflySwordMod;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Isolated soft-dependency entry point for native SlashBlade: Resharped integration.
 * ONLY loaded and invoked by FireflySwordMod when CompatManager.isSlashBladeLoaded() is true!
 *
 * Registers:
 * - Custom ComboStates (FireflyComboStates)
 * - 1 Custom SlashArt / SA: firefly_sword:dying_star_overload (死星过载 · 焦土星海)
 * - 2 Custom SpecialEffects / SE:
 *     1) firefly_sword:complete_combustion (完全燃烧)
 *     2) firefly_sword:scorched_earth_resonance (焦土共鸣)
 * - Runtime SE event handlers on NeoForge.EVENT_BUS
 */
public final class FireflySlashBladeCompat {
	private FireflySlashBladeCompat() {
	}

	public static void init(IEventBus modEventBus) {
		FireflyComboStates.COMBO_STATES.register(modEventBus);
		FireflySlashArts.SLASH_ARTS.register(modEventBus);
		FireflySpecialEffects.SPECIAL_EFFECTS.register(modEventBus);
		NeoForge.EVENT_BUS.register(FireflySpecialEffectsHandler.class);

		FireflySwordMod.LOGGER.info(
				"Registered Firefly Sword SlashBlade integration (Standalone Resonant Sword + SA: dying_star_overload + 2 SEs: complete_combustion & scorched_earth_resonance)"
		);
	}
}
