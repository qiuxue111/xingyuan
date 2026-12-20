package com.modaoqianren.registry;

import com.modaoqianren.ModaoQianrenMod;
import com.modaoqianren.entity.ThousandBladesEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, ModaoQianrenMod.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<ThousandBladesEntity>> THOUSAND_BLADES =
            ENTITIES.register("thousand_blades", () -> EntityType.Builder
                    .<ThousandBladesEntity>of(ThousandBladesEntity::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F)
                    .clientTrackingRange(12)
                    .updateInterval(1)
                    .fireImmune()
                    .build(ModaoQianrenMod.id("thousand_blades").toString()));

    private ModEntities() {
    }
}
