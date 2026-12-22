package com.mikutwinblades.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Forge 1.20.1 SimpleChannel payload (converted from the NeoForge 1.21.1 CustomPacketPayload / StreamCodec version).
 * Wire format is byte-for-byte identical to the original StreamCodec layout.
 */
public record MeleeSlashPayload(boolean held) {
    /** Client -> Server Left-Click dual-blade melee slash request (both Stage 1 and Stage 2). */
    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(held);
    }

    public static MeleeSlashPayload decode(FriendlyByteBuf buf) {
        return new MeleeSlashPayload(buf.readBoolean());
    }

    public static void handle(MeleeSlashPayload msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        net.minecraft.server.level.ServerPlayer player = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (player != null) {
                com.mikutwinblades.core.MikuTwinCombatEngine.onMeleeSlashInput(player, msg.held());
            }
        });
        ctx.setPacketHandled(true);
    }
}
