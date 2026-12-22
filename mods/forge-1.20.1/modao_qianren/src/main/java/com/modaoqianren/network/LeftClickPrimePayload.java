package com.modaoqianren.network;

import com.modaoqianren.core.ModaoCombatEngine;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S payload for Tier III Modao Qianren Ultimate triggered via Mouse Side Button 5 (Hold -> Release).
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record LeftClickPrimePayload(byte action) {
    public static final byte ACTION_START = 0;
    public static final byte ACTION_RELEASE = 1;
    public static final byte ACTION_CANCEL = 2;

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(action);
    }

    public static LeftClickPrimePayload decode(FriendlyByteBuf buf) {
        return new LeftClickPrimePayload(buf.readByte());
    }

    public static void handle(LeftClickPrimePayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ServerPlayer serverPlayer = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (serverPlayer == null) {
                return;
            }
            switch (payload.action()) {
                case ACTION_START -> ModaoCombatEngine.startUltimateKeyCharge(serverPlayer);
                case ACTION_RELEASE -> ModaoCombatEngine.releaseUltimateKeyCharge(serverPlayer);
                case ACTION_CANCEL -> ModaoCombatEngine.cancelUltimateKeyCharge(serverPlayer);
                default -> {
                }
            }
        });
        ctx.setPacketHandled(true);
    }
}
