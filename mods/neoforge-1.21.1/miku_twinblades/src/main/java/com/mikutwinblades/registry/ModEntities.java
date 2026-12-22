package com.mikutwinblades.registry;

import com.mikutwinblades.MikuTwinBladesMod;
import com.mikutwinblades.entity.MikuBoomerangBladeEntity;
import com.mikutwinblades.entity.MikuLyricMeteorEntity;
import com.mikutwinblades.entity.MikuSonicRippleEntity;
import com.mikutwinblades.entity.MikuSoundDomainEntity;
import com.mikutwinblades.entity.MikuWaveBeamEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, MikuTwinBladesMod.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<MikuBoomerangBladeEntity>> BOOMERANG_BLADE =
            ENTITIES.register("boomerang_blade", () -> EntityType.Builder.<MikuBoomerangBladeEntity>of(
                            MikuBoomerangBladeEntity::new, MobCategory.MISC)
                    .sized(0.75F, 0.45F)
                    .clientTrackingRange(64)
                    .updateInterval(1)
                    .noSave()
                    .fireImmune()
                    .build(MikuTwinBladesMod.id("boomerang_blade").toString()));

    public static final DeferredHolder<EntityType<?>, EntityType<MikuWaveBeamEntity>> MIKU_WAVE_BEAM =
            ENTITIES.register("miku_wave_beam", () -> EntityType.Builder.<MikuWaveBeamEntity>of(
                            MikuWaveBeamEntity::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F)
                    .clientTrackingRange(128)
                    .updateInterval(1)
                    .noSave()
                    .fireImmune()
                    .build(MikuTwinBladesMod.id("miku_wave_beam").toString()));

    public static final DeferredHolder<EntityType<?>, EntityType<MikuSoundDomainEntity>> SOUND_DOMAIN =
            ENTITIES.register("sound_domain", () -> EntityType.Builder.<MikuSoundDomainEntity>of(
                            MikuSoundDomainEntity::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F)
                    .clientTrackingRange(128)
                    .updateInterval(2)
                    .noSave()
                    .fireImmune()
                    .build(MikuTwinBladesMod.id("sound_domain").toString()));

    public static final DeferredHolder<EntityType<?>, EntityType<MikuLyricMeteorEntity>> LYRIC_METEOR =
            ENTITIES.register("lyric_meteor", () -> EntityType.Builder.<MikuLyricMeteorEntity>of(
                            MikuLyricMeteorEntity::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F)
                    .clientTrackingRange(96)
                    .updateInterval(1)
                    .noSave()
                    .fireImmune()
                    .build(MikuTwinBladesMod.id("lyric_meteor").toString()));

    public static final DeferredHolder<EntityType<?>, EntityType<MikuSonicRippleEntity>> SONIC_RIPPLE =
            ENTITIES.register("sonic_ripple", () -> EntityType.Builder.<MikuSonicRippleEntity>of(
                            MikuSonicRippleEntity::new, MobCategory.MISC)
                    .sized(1.0F, 0.4F)
                    .clientTrackingRange(128)
                    .updateInterval(1)
                    .noSave()
                    .fireImmune()
                    .build(MikuTwinBladesMod.id("sonic_ripple").toString()));

    private ModEntities() {
    }
}
