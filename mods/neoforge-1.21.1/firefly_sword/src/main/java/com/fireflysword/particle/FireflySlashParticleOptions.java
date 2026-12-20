package com.fireflysword.particle;

import com.fireflysword.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * 3D-oriented animated Firefly crescent slash particle payload.
 */
public record FireflySlashParticleOptions(
		float scale,
		float yaw,
		float pitch,
		float roll,
		float durationTicks,
		boolean mirror
) implements ParticleOptions {

	public static final MapCodec<FireflySlashParticleOptions> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Codec.FLOAT.fieldOf("scale").forGetter(FireflySlashParticleOptions::scale),
			Codec.FLOAT.fieldOf("yaw").forGetter(FireflySlashParticleOptions::yaw),
			Codec.FLOAT.fieldOf("pitch").forGetter(FireflySlashParticleOptions::pitch),
			Codec.FLOAT.fieldOf("roll").forGetter(FireflySlashParticleOptions::roll),
			Codec.FLOAT.fieldOf("duration_ticks").forGetter(FireflySlashParticleOptions::durationTicks),
			Codec.BOOL.fieldOf("mirror").forGetter(FireflySlashParticleOptions::mirror)
	).apply(instance, FireflySlashParticleOptions::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, FireflySlashParticleOptions> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.FLOAT, FireflySlashParticleOptions::scale,
			ByteBufCodecs.FLOAT, FireflySlashParticleOptions::yaw,
			ByteBufCodecs.FLOAT, FireflySlashParticleOptions::pitch,
			ByteBufCodecs.FLOAT, FireflySlashParticleOptions::roll,
			ByteBufCodecs.FLOAT, FireflySlashParticleOptions::durationTicks,
			ByteBufCodecs.BOOL, FireflySlashParticleOptions::mirror,
			FireflySlashParticleOptions::new
	);

	@Override
	public ParticleType<?> getType() {
		return ModParticles.FIREFLY_SLASH.get();
	}
}
