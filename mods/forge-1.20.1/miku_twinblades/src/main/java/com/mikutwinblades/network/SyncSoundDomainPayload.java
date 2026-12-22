package com.mikutwinblades.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Forge 1.20.1 SimpleChannel payload (converted from the NeoForge 1.21.1 CustomPacketPayload / StreamCodec version).
 * Wire format is byte-for-byte identical to the original StreamCodec layout.
 */
/**
 * Client -> Server Sound Domain lifecycle sync:
 * Updates the active domain's exact remaining song duration (after async audio load) OR closes it cleanly when the song ends!
 */
public record SyncSoundDomainPayload(int remainingTicks, boolean hasLrc, boolean endNow) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(remainingTicks);
        buf.writeBoolean(hasLrc);
        buf.writeBoolean(endNow);
    }

    public static SyncSoundDomainPayload decode(FriendlyByteBuf buf) {
        return new SyncSoundDomainPayload(buf.readVarInt(), buf.readBoolean(), buf.readBoolean());
    }

    public static void handle(SyncSoundDomainPayload msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        net.minecraft.server.level.ServerPlayer player = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (player != null) {
                com.mikutwinblades.core.MikuTwinCombatEngine.onSyncSoundDomain(player, msg.remainingTicks(), msg.hasLrc(), msg.endNow());
            }
        });
        ctx.setPacketHandled(true);
    }
}
