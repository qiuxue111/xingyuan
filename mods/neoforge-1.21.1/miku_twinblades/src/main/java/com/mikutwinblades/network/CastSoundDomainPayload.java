package com.mikutwinblades.network;

import com.mikutwinblades.MikuTwinBladesMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> Server Stage 3 Left+Right Click -> unfold Sound Domain (音之领域) lasting one full song! */
public record CastSoundDomainPayload(boolean hasLrc, int songDurationTicks) implements CustomPacketPayload {
    public static final Type<CastSoundDomainPayload> TYPE = new Type<>(MikuTwinBladesMod.id("cast_sound_domain"));
    public static final StreamCodec<ByteBuf, CastSoundDomainPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, CastSoundDomainPayload::hasLrc,
            ByteBufCodecs.VAR_INT, CastSoundDomainPayload::songDurationTicks,
            CastSoundDomainPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
