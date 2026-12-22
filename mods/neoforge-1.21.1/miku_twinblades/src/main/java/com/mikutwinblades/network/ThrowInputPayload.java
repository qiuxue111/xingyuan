package com.mikutwinblades.network;

import com.mikutwinblades.MikuTwinBladesMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Sent from client -> server when the player taps Attack (held=false) or holds Attack continuously (held=true)
 * while wielding the Miku Short Tang-Dao Twin Blades.
 */
public record ThrowInputPayload(boolean held) implements CustomPacketPayload {
    public static final Type<ThrowInputPayload> TYPE = new Type<>(MikuTwinBladesMod.id("throw_input"));

    public static final StreamCodec<ByteBuf, ThrowInputPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, ThrowInputPayload::held,
            ThrowInputPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
