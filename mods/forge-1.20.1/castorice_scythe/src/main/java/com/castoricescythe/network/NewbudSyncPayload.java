package com.castoricescythe.network;

import com.castoricescythe.core.ClientNewbudHudState;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C message: syncs Castorice's Newbud charge (0..100), active Nether Realm timer, and Mooncocoon
 * passive cooldown to the client HUD. Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record NewbudSyncPayload(
        int newbud,
        int domainRemaining,
        int domainMax,
        int cocoonCooldownTicks,
        boolean ultimateDomain
) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(newbud);
        buf.writeVarInt(domainRemaining);
        buf.writeVarInt(domainMax);
        buf.writeVarInt(cocoonCooldownTicks);
        buf.writeBoolean(ultimateDomain);
    }

    public static NewbudSyncPayload decode(FriendlyByteBuf buf) {
        return new NewbudSyncPayload(
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readBoolean()
        );
    }

    public static void handle(NewbudSyncPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> ClientNewbudHudState.update(
                payload.newbud(),
                payload.domainRemaining(),
                payload.domainMax(),
                payload.cocoonCooldownTicks(),
                payload.ultimateDomain()
        ));
        ctx.setPacketHandled(true);
    }
}
