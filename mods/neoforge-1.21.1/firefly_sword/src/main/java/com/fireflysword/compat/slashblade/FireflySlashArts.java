package com.fireflysword.compat.slashblade;

import com.fireflysword.FireflySwordMod;
import mods.flammpfeil.slashblade.slasharts.SlashArts;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers Firefly's custom SlashBlade SA (SlashArts):
 * - firefly_sword:dying_star_overload ("死星过载 · 焦土星海")
 * Supports Normal Release, Just-Frame Release (精准蓄力), and Super SA!
 */
public final class FireflySlashArts {
	public static final DeferredRegister<SlashArts> SLASH_ARTS =
			DeferredRegister.create(SlashArts.REGISTRY_KEY, FireflySwordMod.MOD_ID);

	public static final DeferredHolder<SlashArts, SlashArts> DYING_STAR_OVERLOAD = SLASH_ARTS.register(
			"dying_star_overload",
			() -> new SlashArts(entity -> FireflyComboStates.DYING_STAR_OVERLOAD.getId())
					.setComboStateJust(entity -> FireflyComboStates.DYING_STAR_OVERLOAD_JUST.getId())
					.setComboStateSuper(entity -> FireflyComboStates.DYING_STAR_OVERLOAD_JUST.getId())
					.setProudSoulCost(20)
	);

	private FireflySlashArts() {
	}
}
