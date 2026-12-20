package com.castoricescythe.registry;

import com.castoricescythe.CastoriceScytheMod;
import com.castoricescythe.entity.NetherButterflyEntity;
import com.castoricescythe.entity.NetherRiftEntity;
import com.castoricescythe.entity.PolluxDragonEntity;
import com.castoricescythe.entity.ScytheCrescentEntity;
import com.castoricescythe.entity.ScytheSlashVfxEntity;
import com.castoricescythe.entity.VoidCleftSlashEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Pure NeoForge custom 3D VFX & combat entities for Castorice's Scythe:
 * - scythe_crescent:   Amethyst crystal crescent reaping wave
 * - nether_butterfly:  Homing animated 3D spectral butterfly projectile
 * - nether_rift:       Blooming 3D amethyst spider-lily sigil / Mooncocoon shockwave
 * - pollux_dragon:     Procedural 3D Spectral Dragon Pollux + Nether Realm controller
 */
public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, CastoriceScytheMod.MOD_ID);

    public static final DeferredHolder<EntityType<?>, EntityType<ScytheCrescentEntity>> SCYTHE_CRESCENT =
            ENTITIES.register(
                    "scythe_crescent",
                    () -> EntityType.Builder.<ScytheCrescentEntity>of(ScytheCrescentEntity::new, MobCategory.MISC)
                            .sized(1.75F, 1.75F)
                            .clientTrackingRange(16)
                            .updateInterval(1)
                            .fireImmune()
                            .build("scythe_crescent")
            );

    public static final DeferredHolder<EntityType<?>, EntityType<NetherButterflyEntity>> NETHER_BUTTERFLY =
            ENTITIES.register(
                    "nether_butterfly",
                    () -> EntityType.Builder.<NetherButterflyEntity>of(NetherButterflyEntity::new, MobCategory.MISC)
                            .sized(0.75F, 0.75F)
                            .clientTrackingRange(16)
                            .updateInterval(1)
                            .fireImmune()
                            .build("nether_butterfly")
            );

    public static final DeferredHolder<EntityType<?>, EntityType<NetherRiftEntity>> NETHER_RIFT =
            ENTITIES.register(
                    "nether_rift",
                    () -> EntityType.Builder.<NetherRiftEntity>of(NetherRiftEntity::new, MobCategory.MISC)
                            .sized(0.6F, 0.6F)
                            .clientTrackingRange(20)
                            .updateInterval(2)
                            .fireImmune()
                            .build("nether_rift")
            );

    public static final DeferredHolder<EntityType<?>, EntityType<PolluxDragonEntity>> POLLUX_DRAGON =
            ENTITIES.register(
                    "pollux_dragon",
                    () -> EntityType.Builder.<PolluxDragonEntity>of(PolluxDragonEntity::new, MobCategory.MISC)
                            .sized(2.5F, 2.5F)
                            .clientTrackingRange(32)
                            .updateInterval(1)
                            .fireImmune()
                            .build("pollux_dragon")
            );

    public static final DeferredHolder<EntityType<?>, EntityType<ScytheSlashVfxEntity>> SCYTHE_SLASH_VFX =
            ENTITIES.register(
                    "scythe_slash_vfx",
                    () -> EntityType.Builder.<ScytheSlashVfxEntity>of(ScytheSlashVfxEntity::new, MobCategory.MISC)
                            .sized(0.6F, 0.6F)
                            .clientTrackingRange(16)
                            .updateInterval(1)
                            .fireImmune()
                            .build("scythe_slash_vfx")
            );

    public static final DeferredHolder<EntityType<?>, EntityType<VoidCleftSlashEntity>> VOID_CLEFT_SLASH =
            ENTITIES.register(
                    "void_cleft_slash",
                    () -> EntityType.Builder.<VoidCleftSlashEntity>of(VoidCleftSlashEntity::new, MobCategory.MISC)
                            .sized(2.0F, 2.0F)
                            .clientTrackingRange(28)
                            .updateInterval(1)
                            .fireImmune()
                            .build("void_cleft_slash")
            );

    private ModEntities() {
    }
}
