package com.cyrenebow.network;

import com.cyrenebow.CyreneBowMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record CastDomainPayload(boolean triggered) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<CastDomainPayload> TYPE =
            new CustomPacketPayload.Type<>(CyreneBowMod.id("cast_domain"));

    public static final StreamCodec<ByteBuf, CastDomainPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, CastDomainPayload::triggered,
            CastDomainPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
