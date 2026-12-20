package com.castoricescythe.network;

import com.castoricescythe.CastoriceScytheMod;
import com.castoricescythe.core.CastoriceCombatEngine;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record CastoriceLockOnPayload(int entityId) implements CustomPacketPayload {
    public static final Type<CastoriceLockOnPayload> TYPE =
            new Type<>(CastoriceScytheMod.id("lock_on"));

    public static final StreamCodec<ByteBuf, CastoriceLockOnPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, CastoriceLockOnPayload::entityId,
            CastoriceLockOnPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(CastoriceLockOnPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                CastoriceCombatEngine.setLockedTargetId(player.getUUID(), payload.entityId());
            }
        });
    }
}
