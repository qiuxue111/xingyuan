package com.fireflysword.compat.slashblade;

import com.fireflysword.FireflySwordMod;
import mods.flammpfeil.slashblade.registry.specialeffects.SpecialEffect;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers Firefly's two custom SlashBlade Special Effects (SE):
 * 1. firefly_sword:complete_combustion (完全燃烧, Lv.20, copiable & removable)
 * 2. firefly_sword:scorched_earth_resonance (焦土共鸣, Lv.30, copiable & removable)
 */
public final class FireflySpecialEffects {
	public static final DeferredRegister<SpecialEffect> SPECIAL_EFFECTS =
			DeferredRegister.create(SpecialEffect.REGISTRY_KEY, FireflySwordMod.MOD_ID);

	/**
	 * SE 1: Complete Combustion (完全燃烧) — Req. Lv.20.
	 * Grants fire resistance while held; entering combat momentum (Rank A+ or HP <= 65%)
	 * activates Complete Combustion: Swiftness, forced Powered blade aura (Rank B+ or HP <= 75%),
	 * boosted critical slash damage (+18% base / +35% crit in Combustion), and gentle life siphon
	 * when striking burning targets.
	 */
	public static final DeferredHolder<SpecialEffect, SpecialEffect> COMPLETE_COMBUSTION =
			SPECIAL_EFFECTS.register("complete_combustion", () -> new SpecialEffect(20, true, true));

	/**
	 * SE 2: Scorched Earth Resonance (焦土共鸣) — Req. Lv.30.
	 * Implants Firefly Weakness (emerald flame + Glowing) on hit; hitting an already-burning enemy
	 * detonates a Scorched Super Break AoE shockwave (with per-target cooldown), splashing emerald fire
	 * to nearby hostiles and infusing bonus ProudSoul & Concentration Rank!
	 */
	public static final DeferredHolder<SpecialEffect, SpecialEffect> SCORCHED_EARTH_RESONANCE =
			SPECIAL_EFFECTS.register("scorched_earth_resonance", () -> new SpecialEffect(30, true, true));

	private FireflySpecialEffects() {
	}
}
