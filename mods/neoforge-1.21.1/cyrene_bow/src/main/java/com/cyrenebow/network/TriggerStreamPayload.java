package com.cyrenebow.network;

import com.cyrenebow.CyreneBowMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Sent when pressing Left-Click while holding Right-Click infinite charge on Tier 2 / Tier 3 Cyrene's Bow.
 * Does NOT interrupt Right-Click charging!
 * - perfect == true  -> Super Iridescent Cylindrical Stream (超级炫彩流光)
 * - perfect == false -> Normal Iridescent Cylindrical Stream (普通炫彩流光)
 */
public record TriggerStreamPayload(
        boolean perfect,
        boolean hasOrigin,
        double originX,
        double originY,
        double originZ
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<TriggerStreamPayload> TYPE =
            new CustomPacketPayload.Type<>(CyreneBowMod.id("trigger_stream"));

    public static final StreamCodec<ByteBuf, TriggerStreamPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, TriggerStreamPayload::perfect,
            ByteBufCodecs.BOOL, TriggerStreamPayload::hasOrigin,
            ByteBufCodecs.DOUBLE, TriggerStreamPayload::originX,
            ByteBufCodecs.DOUBLE, TriggerStreamPayload::originY,
            ByteBufCodecs.DOUBLE, TriggerStreamPayload::originZ,
            TriggerStreamPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
