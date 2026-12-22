package com.arisgear.registry;

import com.arisgear.ArisGearMod;
import com.arisgear.entity.ArisLaserBeamEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, ArisGearMod.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<ArisLaserBeamEntity>> ARIS_LASER_BEAM =
            ENTITIES.register("aris_laser_beam", () -> EntityType.Builder.<ArisLaserBeamEntity>of(
                            ArisLaserBeamEntity::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F)
                    .clientTrackingRange(16)
                    .updateInterval(1)
                    .noSummon()
                    .fireImmune()
                    .build("aris_laser_beam"));

    private ModEntities() {
    }
}
