package com.cyrenebow.network;

import com.cyrenebow.CyreneBowMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * C2S payload for Cyrene Bow Tier 3 Ultimate 《诗的「◦」誓约的「∞」》 triggered via Mouse Side Button 5 (Hold -> Release).
 * Carries the exact client screen-center ground landing coordinate on release so server & preview match 1:1!
 */
public record CyreneUltPrimePayload(
        byte action,
        boolean hasTarget,
        double targetX,
        double targetY,
        double targetZ
) implements CustomPacketPayload {
    public static final byte ACTION_START = 0;
    public static final byte ACTION_RELEASE = 1;
    public static final byte ACTION_CANCEL = 2;

    public CyreneUltPrimePayload(byte action) {
        this(action, false, 0.0, 0.0, 0.0);
    }

    public static final Type<CyreneUltPrimePayload> TYPE = new Type<>(CyreneBowMod.id("ult_prime"));
    public static final StreamCodec<ByteBuf, CyreneUltPrimePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public CyreneUltPrimePayload decode(ByteBuf buf) {
            byte act = buf.readByte();
            boolean hasT = buf.readBoolean();
            double tx = hasT ? buf.readDouble() : 0.0;
            double ty = hasT ? buf.readDouble() : 0.0;
            double tz = hasT ? buf.readDouble() : 0.0;
            return new CyreneUltPrimePayload(act, hasT, tx, ty, tz);
        }

        @Override
        public void encode(ByteBuf buf, CyreneUltPrimePayload p) {
            buf.writeByte(p.action);
            buf.writeBoolean(p.hasTarget);
            if (p.hasTarget) {
                buf.writeDouble(p.targetX);
                buf.writeDouble(p.targetY);
                buf.writeDouble(p.targetZ);
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
