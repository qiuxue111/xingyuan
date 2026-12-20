package com.modaoqianren.network;

import com.modaoqianren.ModaoQianrenMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Sent from client to server when the player presses Left-Click while holding Tier III Modao Qianren,
 * priming the LMB -> RMB combo window for the Stage 3 Ultimate.
 */
public record LeftClickPrimePayload() implements CustomPacketPayload {
    public static final Type<LeftClickPrimePayload> TYPE = new Type<>(ModaoQianrenMod.id("left_click_prime"));
    public static final StreamCodec<ByteBuf, LeftClickPrimePayload> STREAM_CODEC =
            StreamCodec.unit(new LeftClickPrimePayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
