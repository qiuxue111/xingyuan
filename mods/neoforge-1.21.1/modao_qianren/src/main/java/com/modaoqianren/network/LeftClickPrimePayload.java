package com.modaoqianren.network;

import com.modaoqianren.ModaoQianrenMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S payload for Tier III Modao Qianren Ultimate triggered via Mouse Side Button 5 (Hold -> Release).
 */
public record LeftClickPrimePayload(byte action) implements CustomPacketPayload {
    public static final byte ACTION_START = 0;
    public static final byte ACTION_RELEASE = 1;
    public static final byte ACTION_CANCEL = 2;

    public static final Type<LeftClickPrimePayload> TYPE = new Type<>(ModaoQianrenMod.id("left_click_prime"));
    public static final StreamCodec<ByteBuf, LeftClickPrimePayload> STREAM_CODEC =
            ByteBufCodecs.BYTE.map(LeftClickPrimePayload::new, LeftClickPrimePayload::action);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
