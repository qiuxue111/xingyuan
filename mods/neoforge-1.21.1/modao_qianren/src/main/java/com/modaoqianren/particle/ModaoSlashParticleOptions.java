package com.modaoqianren.particle;

import com.modaoqianren.registry.ModParticles;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * 3D-oriented translucent amethyst crescent slash-arc particle payload for Modao Qianren.
 */
public record ModaoSlashParticleOptions(
        float scale,
        float yaw,
        float pitch,
        float roll,
        float durationTicks,
        boolean mirror
) implements ParticleOptions {

    public static final MapCodec<ModaoSlashParticleOptions> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Codec.FLOAT.fieldOf("scale").forGetter(ModaoSlashParticleOptions::scale),
            Codec.FLOAT.fieldOf("yaw").forGetter(ModaoSlashParticleOptions::yaw),
            Codec.FLOAT.fieldOf("pitch").forGetter(ModaoSlashParticleOptions::pitch),
            Codec.FLOAT.fieldOf("roll").forGetter(ModaoSlashParticleOptions::roll),
            Codec.FLOAT.fieldOf("duration_ticks").forGetter(ModaoSlashParticleOptions::durationTicks),
            Codec.BOOL.fieldOf("mirror").forGetter(ModaoSlashParticleOptions::mirror)
    ).apply(instance, ModaoSlashParticleOptions::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, ModaoSlashParticleOptions> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, ModaoSlashParticleOptions::scale,
            ByteBufCodecs.FLOAT, ModaoSlashParticleOptions::yaw,
            ByteBufCodecs.FLOAT, ModaoSlashParticleOptions::pitch,
            ByteBufCodecs.FLOAT, ModaoSlashParticleOptions::roll,
            ByteBufCodecs.FLOAT, ModaoSlashParticleOptions::durationTicks,
            ByteBufCodecs.BOOL, ModaoSlashParticleOptions::mirror,
            ModaoSlashParticleOptions::new
    );

    @Override
    public ParticleType<?> getType() {
        return ModParticles.MODAO_SLASH.get();
    }
}
