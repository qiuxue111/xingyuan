package com.cyrenebow.registry;

import com.cyrenebow.CyreneBowMod;
import com.cyrenebow.entity.ElysiumDomainEntity;
import com.cyrenebow.entity.InfinityNovaEntity;
import com.cyrenebow.entity.IridescentStreamEntity;
import com.cyrenebow.entity.MemSpiritEntity;
import com.cyrenebow.entity.StarlightArrowEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, CyreneBowMod.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<StarlightArrowEntity>> STARLIGHT_ARROW =
            ENTITIES.register("starlight_arrow", () -> EntityType.Builder.<StarlightArrowEntity>of(
                            StarlightArrowEntity::new, MobCategory.MISC)
                    .sized(0.65F, 0.65F)
                    .clientTrackingRange(128)
                    .updateInterval(1)
                    .fireImmune()
                    .build("starlight_arrow"));

    public static final DeferredHolder<EntityType<?>, EntityType<ElysiumDomainEntity>> ELYSIUM_DOMAIN =
            ENTITIES.register("elysium_domain", () -> EntityType.Builder.<ElysiumDomainEntity>of(
                            ElysiumDomainEntity::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F)
                    .clientTrackingRange(128)
                    .updateInterval(2)
                    .fireImmune()
                    .noSummon()
                    .build("elysium_domain"));

    public static final DeferredHolder<EntityType<?>, EntityType<InfinityNovaEntity>> INFINITY_NOVA =
            ENTITIES.register("infinity_nova", () -> EntityType.Builder.<InfinityNovaEntity>of(
                            InfinityNovaEntity::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F)
                    .clientTrackingRange(200)
                    .updateInterval(1)
                    .fireImmune()
                    .noSummon()
                    .build("infinity_nova"));

    public static final DeferredHolder<EntityType<?>, EntityType<MemSpiritEntity>> MEM_SPIRIT =
            ENTITIES.register("mem_spirit", () -> EntityType.Builder.<MemSpiritEntity>of(
                            MemSpiritEntity::new, MobCategory.MISC)
                    .sized(0.6F, 0.6F)
                    .clientTrackingRange(96)
                    .updateInterval(1)
                    .fireImmune()
                    .noSummon()
                    .build("mem_spirit"));

    public static final DeferredHolder<EntityType<?>, EntityType<IridescentStreamEntity>> IRIDESCENT_STREAM =
            ENTITIES.register("iridescent_stream", () -> EntityType.Builder.<IridescentStreamEntity>of(
                            IridescentStreamEntity::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F)
                    .clientTrackingRange(192)
                    .updateInterval(1)
                    .fireImmune()
                    .noSummon()
                    .build("iridescent_stream"));

    private ModEntities() {
    }
}
