package com.mikutwinblades.network;

import com.mikutwinblades.MikuTwinBladesMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> Server request to open the dynamic auto-expanding special accessory slots screen. */
public record OpenAccessoryScreenPayload() implements CustomPacketPayload {
    public static final Type<OpenAccessoryScreenPayload> TYPE =
            new Type<>(MikuTwinBladesMod.id("open_accessory_screen"));

    public static final StreamCodec<ByteBuf, OpenAccessoryScreenPayload> STREAM_CODEC =
            StreamCodec.unit(new OpenAccessoryScreenPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
