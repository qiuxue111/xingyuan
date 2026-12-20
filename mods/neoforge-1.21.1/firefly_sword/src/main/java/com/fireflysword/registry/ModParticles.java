package com.fireflysword.registry;

import com.fireflysword.FireflySwordMod;
import com.fireflysword.particle.FireflySlashParticleOptions;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModParticles {
	public static final DeferredRegister<ParticleType<?>> PARTICLES =
			DeferredRegister.create(Registries.PARTICLE_TYPE, FireflySwordMod.MOD_ID);

	public static final DeferredHolder<ParticleType<?>, ParticleType<FireflySlashParticleOptions>> FIREFLY_SLASH =
			PARTICLES.register("firefly_slash", () -> new ParticleType<FireflySlashParticleOptions>(true) {
				@Override
				public MapCodec<FireflySlashParticleOptions> codec() {
					return FireflySlashParticleOptions.CODEC;
				}

				@Override
				public StreamCodec<? super RegistryFriendlyByteBuf, FireflySlashParticleOptions> streamCodec() {
					return FireflySlashParticleOptions.STREAM_CODEC;
				}
			});

	private ModParticles() {
	}
}
