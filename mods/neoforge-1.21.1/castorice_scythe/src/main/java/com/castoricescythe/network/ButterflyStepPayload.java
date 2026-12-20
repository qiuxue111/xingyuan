package com.castoricescythe.network;

import com.castoricescythe.CastoriceScytheMod;
import com.castoricescythe.core.CastoriceCombatEngine;
import com.castoricescythe.item.CastoriceScytheItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ButterflyStepPayload(float forward, float strafe, boolean sneaking) implements CustomPacketPayload {
    public static final Type<ButterflyStepPayload> TYPE =
            new Type<>(CastoriceScytheMod.id("butterfly_step"));

    public static final StreamCodec<ByteBuf, ButterflyStepPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, ButterflyStepPayload::forward,
            ByteBufCodecs.FLOAT, ButterflyStepPayload::strafe,
            ByteBufCodecs.BOOL, ButterflyStepPayload::sneaking,
            ButterflyStepPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(ButterflyStepPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player
                    && player.level() instanceof ServerLevel level
                    && player.getMainHandItem().getItem() instanceof CastoriceScytheItem) {
                CastoriceCombatEngine.performButterflyStep(level, player, payload.forward(), payload.strafe(), payload.sneaking());
            }
        });
    }
}
