package com.cyrenebow.network;

import com.cyrenebow.CyreneBowMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Sent when pressing Left-Click while holding Right-Click infinite charge on Cyrene's Bow.
 * Carries BOTH the live bow arrow-rest origin AND the exact screen-center crosshair world target point!
 */
public record TriggerStreamPayload(
        boolean perfect,
        boolean hasOrigin,
        double originX,
        double originY,
        double originZ,
        boolean hasAim,
        double aimX,
        double aimY,
        double aimZ
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<TriggerStreamPayload> TYPE =
            new CustomPacketPayload.Type<>(CyreneBowMod.id("trigger_stream"));

    public static final StreamCodec<ByteBuf, TriggerStreamPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public TriggerStreamPayload decode(ByteBuf buf) {
            boolean perfect = buf.readBoolean();
            boolean hasOrigin = buf.readBoolean();
            double ox = hasOrigin ? buf.readDouble() : 0.0;
            double oy = hasOrigin ? buf.readDouble() : 0.0;
            double oz = hasOrigin ? buf.readDouble() : 0.0;
            boolean hasAim = buf.readBoolean();
            double ax = hasAim ? buf.readDouble() : 0.0;
            double ay = hasAim ? buf.readDouble() : 0.0;
            double az = hasAim ? buf.readDouble() : 0.0;
            return new TriggerStreamPayload(perfect, hasOrigin, ox, oy, oz, hasAim, ax, ay, az);
        }

        @Override
        public void encode(ByteBuf buf, TriggerStreamPayload p) {
            buf.writeBoolean(p.perfect);
            buf.writeBoolean(p.hasOrigin);
            if (p.hasOrigin) {
                buf.writeDouble(p.originX);
                buf.writeDouble(p.originY);
                buf.writeDouble(p.originZ);
            }
            buf.writeBoolean(p.hasAim);
            if (p.hasAim) {
                buf.writeDouble(p.aimX);
                buf.writeDouble(p.aimY);
                buf.writeDouble(p.aimZ);
            }
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
