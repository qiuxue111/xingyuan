package com.mikutwinblades.network;

import com.mikutwinblades.MikuTwinBladesMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Compact Server -> Client note spawn event emitted at 20 notes/sec inside an active Stage 3 Sound Domain:
 * - targetEntityId >= 0: note blooms then arcs gracefully to strike that enemy within lifeTicks (<= 3s).
 * - targetEntityId <  0: no enemies in domain -> note floats serenely for 3.0s (60 ticks) and dissolves naturally.
 */
public record DomainNoteSpawnPayload(
        int domainId,
        float x,
        float y,
        float z,
        int targetEntityId,
        byte variant,
        byte colorIdx,
        short lifeTicks
) implements CustomPacketPayload {
    public static final Type<DomainNoteSpawnPayload> TYPE = new Type<>(MikuTwinBladesMod.id("domain_note_spawn"));

    public static final StreamCodec<ByteBuf, DomainNoteSpawnPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeInt(p.domainId);
                buf.writeFloat(p.x);
                buf.writeFloat(p.y);
                buf.writeFloat(p.z);
                buf.writeInt(p.targetEntityId);
                buf.writeByte(p.variant);
                buf.writeByte(p.colorIdx);
                buf.writeShort(p.lifeTicks);
            },
            buf -> new DomainNoteSpawnPayload(
                    buf.readInt(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readFloat(),
                    buf.readInt(),
                    buf.readByte(),
                    buf.readByte(),
                    buf.readShort()
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
