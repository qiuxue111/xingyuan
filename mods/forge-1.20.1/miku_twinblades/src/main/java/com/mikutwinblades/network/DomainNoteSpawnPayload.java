package com.mikutwinblades.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Forge 1.20.1 SimpleChannel payload (converted from the NeoForge 1.21.1 CustomPacketPayload / StreamCodec version).
 * Wire format is byte-for-byte identical to the original StreamCodec layout.
 */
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
) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeInt(domainId);
        buf.writeFloat(x);
        buf.writeFloat(y);
        buf.writeFloat(z);
        buf.writeInt(targetEntityId);
        buf.writeByte(variant);
        buf.writeByte(colorIdx);
        buf.writeShort(lifeTicks);
    }

    public static DomainNoteSpawnPayload decode(FriendlyByteBuf buf) {
        return new DomainNoteSpawnPayload(
                buf.readInt(),
                buf.readFloat(),
                buf.readFloat(),
                buf.readFloat(),
                buf.readInt(),
                buf.readByte(),
                buf.readByte(),
                buf.readShort()
        );
    }

    public static void handle(DomainNoteSpawnPayload msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> ClientPacketHandlers.onDomainNoteSpawn(msg));
        ctx.setPacketHandled(true);
    }
}
