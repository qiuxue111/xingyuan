package com.modaoqianren.registry;

import com.modaoqianren.ModaoQianrenMod;
import com.modaoqianren.particle.ModaoSlashParticleOptions;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModParticles {
    public static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, ModaoQianrenMod.MOD_ID);

    public static final DeferredHolder<ParticleType<?>, ParticleType<ModaoSlashParticleOptions>> MODAO_SLASH =
            PARTICLES.register("modao_slash", () -> new ParticleType<ModaoSlashParticleOptions>(true) {
                @Override
                public MapCodec<ModaoSlashParticleOptions> codec() {
                    return ModaoSlashParticleOptions.CODEC;
                }

                @Override
                public StreamCodec<? super RegistryFriendlyByteBuf, ModaoSlashParticleOptions> streamCodec() {
                    return ModaoSlashParticleOptions.STREAM_CODEC;
                }
            });

    private ModParticles() {
    }
}
