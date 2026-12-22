package com.modaoqianren.registry;

import com.modaoqianren.ModaoQianrenMod;
import com.modaoqianren.particle.ModaoSlashParticleOptions;
import com.mojang.serialization.Codec;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;

public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, ModaoQianrenMod.MOD_ID);

    public static final RegistryObject<ParticleType<ModaoSlashParticleOptions>> MODAO_SLASH =
            PARTICLES.register("modao_slash", () -> new ParticleType<ModaoSlashParticleOptions>(true, ModaoSlashParticleOptions.DESERIALIZER) {
                @Override
                public Codec<ModaoSlashParticleOptions> codec() {
                    return ModaoSlashParticleOptions.CODEC;
                }
            });

    private ModParticles() {
    }
}
