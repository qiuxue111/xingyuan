package com.cyrenebow.network;

import com.cyrenebow.core.CyreneCombatEngine;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S: the player pressed the Elysium Domain key while holding Cyrene's Bow.
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record CastDomainPayload(boolean triggered) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(triggered);
    }

    public static CastDomainPayload decode(FriendlyByteBuf buf) {
        return new CastDomainPayload(buf.readBoolean());
    }

    public static void handle(CastDomainPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ServerPlayer sp = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (sp != null && payload.triggered()) {
                CyreneCombatEngine.tryCastElysiumDomain(sp);
            }
        });
        ctx.setPacketHandled(true);
    }
}
