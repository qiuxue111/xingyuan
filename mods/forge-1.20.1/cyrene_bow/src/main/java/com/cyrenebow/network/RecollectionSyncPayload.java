package com.cyrenebow.network;

import com.cyrenebow.core.ClientRecollectionState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C HUD state sync: Recollection, threshold, ripple / domain / ultimate timers.
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record RecollectionSyncPayload(
        int recollection,
        int threshold,
        int rippleTicksLeft,
        int domainTicksLeft,
        boolean domainEternal,
        int ultTicksLeft
) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(recollection);
        buf.writeVarInt(threshold);
        buf.writeVarInt(rippleTicksLeft);
        buf.writeVarInt(domainTicksLeft);
        buf.writeBoolean(domainEternal);
        buf.writeVarInt(ultTicksLeft);
    }

    public static RecollectionSyncPayload decode(FriendlyByteBuf buf) {
        return new RecollectionSyncPayload(
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readVarInt()
        );
    }

    public static void handle(RecollectionSyncPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> ClientRecollectionState.update(
                payload.recollection(),
                payload.threshold(),
                payload.rippleTicksLeft(),
                payload.domainTicksLeft(),
                payload.domainEternal(),
                payload.ultTicksLeft()
        ));
        ctx.setPacketHandled(true);
    }
}
