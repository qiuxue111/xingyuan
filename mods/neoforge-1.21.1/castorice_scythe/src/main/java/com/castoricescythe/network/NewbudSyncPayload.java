package com.castoricescythe.network;

import com.castoricescythe.CastoriceScytheMod;
import com.castoricescythe.core.ClientNewbudHudState;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Syncs Castorice's Newbud charge (0..100), active Nether Realm timer, and Mooncocoon passive cooldown to client HUD.
 */
public record NewbudSyncPayload(
        int newbud,
        int domainRemaining,
        int domainMax,
        int cocoonCooldownTicks,
        boolean ultimateDomain
) implements CustomPacketPayload {
    public static final Type<NewbudSyncPayload> TYPE =
            new Type<>(CastoriceScytheMod.id("newbud_sync"));

    public static final StreamCodec<ByteBuf, NewbudSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, NewbudSyncPayload::newbud,
            ByteBufCodecs.VAR_INT, NewbudSyncPayload::domainRemaining,
            ByteBufCodecs.VAR_INT, NewbudSyncPayload::domainMax,
            ByteBufCodecs.VAR_INT, NewbudSyncPayload::cocoonCooldownTicks,
            ByteBufCodecs.BOOL, NewbudSyncPayload::ultimateDomain,
            NewbudSyncPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(NewbudSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientNewbudHudState.update(
                payload.newbud(),
                payload.domainRemaining(),
                payload.domainMax(),
                payload.cocoonCooldownTicks(),
                payload.ultimateDomain()
        ));
    }
}
