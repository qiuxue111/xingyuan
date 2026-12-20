package com.fireflysword.registry;

import com.fireflysword.FireflySwordMod;
import com.fireflysword.entity.FireflyCataclysmEntity;
import com.fireflysword.entity.FireflyDriveEntity;
import com.fireflysword.entity.FireflyNovaEntity;
import com.fireflysword.entity.FireflyPhantomSwordEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers Firefly Sword's 100% standalone custom 3D VFX & projectile entities
 * (zero SlashBlade dependency required!):
 * - firefly_drive: Piercing curved crescent energy sword-wave
 * - firefly_phantom_sword: Hovering SAM crystal blade that homes onto targets
 * - firefly_nova: Scorched Starlight Judgement Rift + Super Break shockwave ring
 */
public final class ModEntities {
	public static final DeferredRegister<EntityType<?>> ENTITIES =
			DeferredRegister.create(Registries.ENTITY_TYPE, FireflySwordMod.MOD_ID);

	public static final DeferredHolder<EntityType<?>, EntityType<FireflyDriveEntity>> FIREFLY_DRIVE =
			ENTITIES.register(
					"firefly_drive",
					() -> EntityType.Builder.<FireflyDriveEntity>of(FireflyDriveEntity::new, MobCategory.MISC)
							.sized(1.6F, 1.6F)
							.clientTrackingRange(16)
							.updateInterval(1)
							.fireImmune()
							.build("firefly_drive")
			);

	public static final DeferredHolder<EntityType<?>, EntityType<FireflyPhantomSwordEntity>> FIREFLY_PHANTOM_SWORD =
			ENTITIES.register(
					"firefly_phantom_sword",
					() -> EntityType.Builder.<FireflyPhantomSwordEntity>of(FireflyPhantomSwordEntity::new, MobCategory.MISC)
							.sized(0.75F, 0.75F)
							.clientTrackingRange(16)
							.updateInterval(1)
							.fireImmune()
							.build("firefly_phantom_sword")
			);

	public static final DeferredHolder<EntityType<?>, EntityType<FireflyNovaEntity>> FIREFLY_NOVA =
			ENTITIES.register(
					"firefly_nova",
					() -> EntityType.Builder.<FireflyNovaEntity>of(FireflyNovaEntity::new, MobCategory.MISC)
							.sized(0.5F, 0.5F)
							.clientTrackingRange(16)
							.updateInterval(2)
							.fireImmune()
							.build("firefly_nova")
			);

	public static final DeferredHolder<EntityType<?>, EntityType<FireflyCataclysmEntity>> FIREFLY_CATACLYSM =
			ENTITIES.register(
					"firefly_cataclysm",
					() -> EntityType.Builder.<FireflyCataclysmEntity>of(FireflyCataclysmEntity::new, MobCategory.MISC)
							.sized(1.0F, 1.0F)
							.clientTrackingRange(32)
							.updateInterval(2)
							.fireImmune()
							.build("firefly_cataclysm")
			);

	private ModEntities() {
	}
}
