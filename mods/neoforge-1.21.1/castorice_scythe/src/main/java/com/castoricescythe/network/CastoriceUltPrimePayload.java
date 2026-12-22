package com.castoricescythe.network;

import com.castoricescythe.CastoriceScytheMod;
import com.castoricescythe.core.CastoriceCombatEngine;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S payload for Castorice Tier 3 Ultimate (遗世冥域) triggered by Mouse Side Button 5 (Hold -> Release).
 */
public record CastoriceUltPrimePayload(byte action) implements CustomPacketPayload {
    public static final byte ACTION_START = 0;
    public static final byte ACTION_RELEASE = 1;
    public static final byte ACTION_CANCEL = 2;

    public static final Type<CastoriceUltPrimePayload> TYPE = new Type<>(CastoriceScytheMod.id("ult_prime"));
    public static final StreamCodec<ByteBuf, CastoriceUltPrimePayload> STREAM_CODEC =
            ByteBufCodecs.BYTE.map(CastoriceUltPrimePayload::new, CastoriceUltPrimePayload::action);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(CastoriceUltPrimePayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) {
                return;
            }
            switch (payload.action) {
                case ACTION_START -> CastoriceCombatEngine.startUltimateKeyCharge(sp);
                case ACTION_RELEASE -> CastoriceCombatEngine.releaseUltimateKeyCharge(sp);
                case ACTION_CANCEL -> CastoriceCombatEngine.cancelUltimateKeyCharge(sp);
                default -> {}
            }
        });
    }
}
