package com.fireflysword.particle;

import com.fireflysword.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.FriendlyByteBuf;

/**
 * 3D-oriented animated Firefly crescent slash particle payload.
 * Forge 1.20.1 port: ParticleOptions uses writeToNetwork(FriendlyByteBuf) and a Codec instead of
 * the 1.21 StreamCodec/CustomPacketPayload machinery.
 */
public record FireflySlashParticleOptions(
		float scale,
		float yaw,
		float pitch,
		float roll,
		float durationTicks,
		boolean mirror
) implements ParticleOptions {

	public static final Codec<FireflySlashParticleOptions> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.FLOAT.fieldOf("scale").forGetter(FireflySlashParticleOptions::scale),
			Codec.FLOAT.fieldOf("yaw").forGetter(FireflySlashParticleOptions::yaw),
			Codec.FLOAT.fieldOf("pitch").forGetter(FireflySlashParticleOptions::pitch),
			Codec.FLOAT.fieldOf("roll").forGetter(FireflySlashParticleOptions::roll),
			Codec.FLOAT.fieldOf("duration_ticks").forGetter(FireflySlashParticleOptions::durationTicks),
			Codec.BOOL.fieldOf("mirror").forGetter(FireflySlashParticleOptions::mirror)
	).apply(instance, FireflySlashParticleOptions::new));

	public FireflySlashParticleOptions {
	}

	@Override
	public ParticleType<?> getType() {
		return ModParticles.FIREFLY_SLASH.get();
	}

	@Override
	public void writeToNetwork(FriendlyByteBuf buf) {
		buf.writeFloat(scale);
		buf.writeFloat(yaw);
		buf.writeFloat(pitch);
		buf.writeFloat(roll);
		buf.writeFloat(durationTicks);
		buf.writeBoolean(mirror);
	}

	public static FireflySlashParticleOptions fromNetwork(FriendlyByteBuf buf) {
		return new FireflySlashParticleOptions(
				buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean());
	}

	/** 1.20.1 ParticleType requires a Deserializer with both command-string and network readers. */
	public static final ParticleOptions.Deserializer<FireflySlashParticleOptions> DESERIALIZER =
			new ParticleOptions.Deserializer<>() {
				@Override
				public FireflySlashParticleOptions fromCommand(ParticleType<FireflySlashParticleOptions> type, StringReader reader) throws CommandSyntaxException {
					return new FireflySlashParticleOptions(1.0F, 0.0F, 0.0F, 0.0F, 8.0F, false);
				}

				@Override
				public FireflySlashParticleOptions fromNetwork(ParticleType<FireflySlashParticleOptions> type, FriendlyByteBuf buf) {
					return FireflySlashParticleOptions.fromNetwork(buf);
				}
			};

	@Override
	public String writeToString() {
		return "firefly_sword:firefly_slash[" + scale + "," + yaw + "," + pitch + "," + roll + "," + durationTicks + "," + mirror + "]";
	}
}
