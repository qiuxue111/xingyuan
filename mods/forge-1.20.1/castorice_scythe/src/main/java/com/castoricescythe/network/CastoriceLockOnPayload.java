package com.castoricescythe.network;

import com.castoricescythe.core.CastoriceCombatEngine;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S message syncing the client's Sneak Lock-On target entity ID (-1 = cleared) to the server.
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record CastoriceLockOnPayload(int entityId) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
    }

    public static CastoriceLockOnPayload decode(FriendlyByteBuf buf) {
        return new CastoriceLockOnPayload(buf.readVarInt());
    }

    public static void handle(CastoriceLockOnPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ServerPlayer player = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (player != null) {
                CastoriceCombatEngine.setLockedTargetId(player.getUUID(), payload.entityId());
            }
        });
        ctx.setPacketHandled(true);
    }
}
