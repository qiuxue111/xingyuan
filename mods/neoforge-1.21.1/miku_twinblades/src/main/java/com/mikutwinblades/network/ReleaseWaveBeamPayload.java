package com.mikutwinblades.network;

import com.mikutwinblades.MikuTwinBladesMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> Server Stage 2 Right-Click Release -> converge both blades & unleash Miku Wave Beam! */
public record ReleaseWaveBeamPayload() implements CustomPacketPayload {
    public static final Type<ReleaseWaveBeamPayload> TYPE = new Type<>(MikuTwinBladesMod.id("release_wave_beam"));
    public static final StreamCodec<ByteBuf, ReleaseWaveBeamPayload> STREAM_CODEC =
            StreamCodec.unit(new ReleaseWaveBeamPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
