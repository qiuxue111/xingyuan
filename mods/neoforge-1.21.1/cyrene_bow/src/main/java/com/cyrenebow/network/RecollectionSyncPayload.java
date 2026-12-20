package com.cyrenebow.network;

import com.cyrenebow.CyreneBowMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record RecollectionSyncPayload(
        int recollection,
        int threshold,
        int rippleTicksLeft,
        int domainTicksLeft,
        boolean domainEternal,
        int ultTicksLeft
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<RecollectionSyncPayload> TYPE =
            new CustomPacketPayload.Type<>(CyreneBowMod.id("recollection_sync"));

    public static final StreamCodec<ByteBuf, RecollectionSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RecollectionSyncPayload::recollection,
            ByteBufCodecs.VAR_INT, RecollectionSyncPayload::threshold,
            ByteBufCodecs.VAR_INT, RecollectionSyncPayload::rippleTicksLeft,
            ByteBufCodecs.VAR_INT, RecollectionSyncPayload::domainTicksLeft,
            ByteBufCodecs.BOOL, RecollectionSyncPayload::domainEternal,
            ByteBufCodecs.VAR_INT, RecollectionSyncPayload::ultTicksLeft,
            RecollectionSyncPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
