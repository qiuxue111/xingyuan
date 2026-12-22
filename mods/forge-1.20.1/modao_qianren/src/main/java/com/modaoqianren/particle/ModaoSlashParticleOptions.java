package com.modaoqianren.particle;

import com.modaoqianren.registry.ModParticles;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.FriendlyByteBuf;

/**
 * 3D-oriented amethyst crescent slash-arc particle payload for Modao Qianren.
 * Forge 1.20.1 port: ParticleOptions uses writeToNetwork(FriendlyByteBuf) and a Codec, with a
 * ParticleOptions.Deserializer supplied to ParticleType, instead of the 1.21 StreamCodec machinery.
 */
public record ModaoSlashParticleOptions(
        float scale,
        float yaw,
        float pitch,
        float roll,
        float durationTicks,
        boolean mirror
) implements ParticleOptions {

    public static final Codec<ModaoSlashParticleOptions> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.FLOAT.fieldOf("scale").forGetter(ModaoSlashParticleOptions::scale),
            Codec.FLOAT.fieldOf("yaw").forGetter(ModaoSlashParticleOptions::yaw),
            Codec.FLOAT.fieldOf("pitch").forGetter(ModaoSlashParticleOptions::pitch),
            Codec.FLOAT.fieldOf("roll").forGetter(ModaoSlashParticleOptions::roll),
            Codec.FLOAT.fieldOf("duration_ticks").forGetter(ModaoSlashParticleOptions::durationTicks),
            Codec.BOOL.fieldOf("mirror").forGetter(ModaoSlashParticleOptions::mirror)
    ).apply(instance, ModaoSlashParticleOptions::new));

    public ModaoSlashParticleOptions {
    }

    @Override
    public ParticleType<?> getType() {
        return ModParticles.MODAO_SLASH.get();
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

    public static ModaoSlashParticleOptions fromNetwork(FriendlyByteBuf buf) {
        return new ModaoSlashParticleOptions(
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean());
    }

    /** 1.20.1 ParticleType requires a Deserializer with both command-string and network readers. */
    public static final ParticleOptions.Deserializer<ModaoSlashParticleOptions> DESERIALIZER =
            new ParticleOptions.Deserializer<>() {
                @Override
                public ModaoSlashParticleOptions fromCommand(ParticleType<ModaoSlashParticleOptions> type, StringReader reader) throws CommandSyntaxException {
                    return new ModaoSlashParticleOptions(1.0F, 0.0F, 0.0F, 0.0F, 8.0F, false);
                }

                @Override
                public ModaoSlashParticleOptions fromNetwork(ParticleType<ModaoSlashParticleOptions> type, FriendlyByteBuf buf) {
                    return ModaoSlashParticleOptions.fromNetwork(buf);
                }
            };

    @Override
    public String writeToString() {
        return "modao_qianren:modao_slash[" + scale + "," + yaw + "," + pitch + "," + roll + "," + durationTicks + "," + mirror + "]";
    }
}
