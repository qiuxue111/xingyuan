package com.castoricescythe.network;

import com.castoricescythe.core.CastoriceCombatEngine;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S payload for Castorice Tier 3 Ultimate (遗世冥域) triggered by Mouse Side Button 5 (Hold -> Release).
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record CastoriceUltPrimePayload(byte action) {
    public static final byte ACTION_START = 0;
    public static final byte ACTION_RELEASE = 1;
    public static final byte ACTION_CANCEL = 2;

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(action);
    }

    public static CastoriceUltPrimePayload decode(FriendlyByteBuf buf) {
        return new CastoriceUltPrimePayload(buf.readByte());
    }

    public static void handle(CastoriceUltPrimePayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ServerPlayer sp = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (sp == null) {
                return;
            }
            switch (payload.action) {
                case ACTION_START -> CastoriceCombatEngine.startUltimateKeyCharge(sp);
                case ACTION_RELEASE -> CastoriceCombatEngine.releaseUltimateKeyCharge(sp);
                case ACTION_CANCEL -> CastoriceCombatEngine.cancelUltimateKeyCharge(sp);
                default -> {
                }
            }
        });
        ctx.setPacketHandled(true);
    }
}
