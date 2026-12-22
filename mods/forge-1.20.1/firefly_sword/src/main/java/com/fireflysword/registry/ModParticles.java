package com.fireflysword.registry;

import com.fireflysword.FireflySwordMod;
import com.fireflysword.particle.FireflySlashParticleOptions;
import com.mojang.serialization.Codec;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class ModParticles {
	public static final DeferredRegister<ParticleType<?>> PARTICLES =
			DeferredRegister.create(Registries.PARTICLE_TYPE, FireflySwordMod.MOD_ID);

	public static final RegistryObject<ParticleType<FireflySlashParticleOptions>> FIREFLY_SLASH =
			PARTICLES.register("firefly_slash", () -> new ParticleType<FireflySlashParticleOptions>(true, FireflySlashParticleOptions.DESERIALIZER) {
				@Override
				public Codec<FireflySlashParticleOptions> codec() {
					return FireflySlashParticleOptions.CODEC;
				}
			});

	private ModParticles() {
	}
}
