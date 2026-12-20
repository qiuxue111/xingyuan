package com.fireflysword.compat.slashblade;

import com.fireflysword.FireflySwordMod;
import mods.flammpfeil.slashblade.ability.StunManager;
import mods.flammpfeil.slashblade.init.DefaultResources;
import mods.flammpfeil.slashblade.registry.ComboStateRegistry;
import mods.flammpfeil.slashblade.registry.combo.ComboState;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers custom SlashBlade ComboStates for Firefly's signature SA:
 * "Dying Star Overload · Scorched Starlight" (死星过载 · 焦土星海).
 *
 * Uses verified frame slices from SlashBlade's own motion.vmd (DefaultResources.ExMotionLocation)
 * so 1st-person & 3rd-person blade poses animate with 100% native SlashBlade fluidity.
 */
public final class FireflyComboStates {
	public static final DeferredRegister<ComboState> COMBO_STATES =
			DeferredRegister.create(ComboState.REGISTRY_KEY, FireflySwordMod.MOD_ID);

	public static final DeferredHolder<ComboState, ComboState> DYING_STAR_OVERLOAD_FINISHER = COMBO_STATES.register(
			"dying_star_overload_finisher",
			ComboState.Builder.newInstance()
					.startAndEnd(1923, 1963)
					.priority(50)
					.motionLoc(DefaultResources.ExMotionLocation)
					.next(ComboState.TimeoutNext.buildFromFrame(18, entity -> ComboStateRegistry.NONE.getId()))
					.nextOfTimeout(entity -> ComboStateRegistry.NONE.getId())
					.addTickAction(ComboState.TimeLineTickAction.getBuilder()
							.put(2, entity -> DyingStarOverloadArt.performStarlightDetonation(entity, false, false))
							.build())
					.addHitEffect(StunManager::setStun)
					::build
	);

	public static final DeferredHolder<ComboState, ComboState> DYING_STAR_OVERLOAD_FINISHER_JUST = COMBO_STATES.register(
			"dying_star_overload_finisher_just",
			ComboState.Builder.newInstance()
					.startAndEnd(1923, 1963)
					.priority(45)
					.motionLoc(DefaultResources.ExMotionLocation)
					.next(ComboState.TimeoutNext.buildFromFrame(20, entity -> ComboStateRegistry.NONE.getId()))
					.nextOfTimeout(entity -> ComboStateRegistry.NONE.getId())
					.addTickAction(ComboState.TimeLineTickAction.getBuilder()
							.put(2, entity -> DyingStarOverloadArt.performStarlightDetonation(entity, true, false))
							.put(7, entity -> DyingStarOverloadArt.performStarlightDetonation(entity, true, true))
							.build())
					.addHitEffect(StunManager::setStun)
					::build
	);

	public static final DeferredHolder<ComboState, ComboState> DYING_STAR_OVERLOAD = COMBO_STATES.register(
			"dying_star_overload",
			ComboState.Builder.newInstance()
					.startAndEnd(1600, 1659)
					.priority(50)
					.motionLoc(DefaultResources.ExMotionLocation)
					.next(ComboState.TimeoutNext.buildFromFrame(14, entity -> DYING_STAR_OVERLOAD_FINISHER.getId()))
					.nextOfTimeout(entity -> DYING_STAR_OVERLOAD_FINISHER.getId())
					.addTickAction(ComboState.TimeLineTickAction.getBuilder()
							.put(1, entity -> DyingStarOverloadArt.performThrusterSurge(entity, false))
							.put(4, entity -> DyingStarOverloadArt.performCrossDrive(entity, -38.0F, false, false))
							.put(7, entity -> DyingStarOverloadArt.performCrossDrive(entity, +38.0F, false, true))
							.build())
					.addHitEffect(StunManager::setStun)
					::build
	);

	public static final DeferredHolder<ComboState, ComboState> DYING_STAR_OVERLOAD_JUST = COMBO_STATES.register(
			"dying_star_overload_just",
			ComboState.Builder.newInstance()
					.startAndEnd(1600, 1659)
					.priority(45)
					.motionLoc(DefaultResources.ExMotionLocation)
					.next(ComboState.TimeoutNext.buildFromFrame(14, entity -> DYING_STAR_OVERLOAD_FINISHER_JUST.getId()))
					.nextOfTimeout(entity -> DYING_STAR_OVERLOAD_FINISHER_JUST.getId())
					.addTickAction(ComboState.TimeLineTickAction.getBuilder()
							.put(1, entity -> DyingStarOverloadArt.performThrusterSurge(entity, true))
							.put(4, entity -> DyingStarOverloadArt.performCrossDrive(entity, -36.0F, true, false))
							.put(7, entity -> DyingStarOverloadArt.performCrossDrive(entity, +36.0F, true, true))
							.build())
					.addHitEffect(StunManager::setStun)
					::build
	);

	private FireflyComboStates() {
	}
}
