package com.cyrenebow.network;

import com.cyrenebow.CyreneBowMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Lightweight C2S crosshair aim-point sync while holding/drawing Cyrene's Bow so server-side arrows,
 * quick star-arcs, and streams converge cleanly onto the exact screen-center crosshair `+` in 1st-person,
 * Vanilla 3rd-person, and ShoulderSurfing!
 */
public record CyreneAimSyncPayload(double aimX, double aimY, double aimZ) implements CustomPacketPayload {
    public static final Type<CyreneAimSyncPayload> TYPE = new Type<>(CyreneBowMod.id("aim_sync"));

    public static final StreamCodec<ByteBuf, CyreneAimSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, CyreneAimSyncPayload::aimX,
            ByteBufCodecs.DOUBLE, CyreneAimSyncPayload::aimY,
            ByteBufCodecs.DOUBLE, CyreneAimSyncPayload::aimZ,
            CyreneAimSyncPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
