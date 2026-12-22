package com.mikutwinblades.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Forge 1.20.1 SimpleChannel payload (converted from the NeoForge 1.21.1 CustomPacketPayload / StreamCodec version).
 * Wire format is byte-for-byte identical to the original StreamCodec layout.
 */
public record ThrowInputPayload(boolean held) {
    /** Sent from client -> server when the player taps Attack (held=false) or holds Attack continuously (held=true) while wielding the Miku Short Tang-Dao Twin Blades. */
    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(held);
    }

    public static ThrowInputPayload decode(FriendlyByteBuf buf) {
        return new ThrowInputPayload(buf.readBoolean());
    }

    public static void handle(ThrowInputPayload msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        net.minecraft.server.level.ServerPlayer player = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (player != null) {
                com.mikutwinblades.core.MikuTwinCombatEngine.onThrowInput(player, msg.held());
            }
        });
        ctx.setPacketHandled(true);
    }
}
