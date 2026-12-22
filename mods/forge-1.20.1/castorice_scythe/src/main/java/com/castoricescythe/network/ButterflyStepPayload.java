package com.castoricescythe.network;

import com.castoricescythe.core.CastoriceCombatEngine;
import com.castoricescythe.item.CastoriceScytheItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S message: Nezha-style Butterfly Step dash triggered by the client-side controls.
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record ButterflyStepPayload(float forward, float strafe, boolean sneaking) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeFloat(forward);
        buf.writeFloat(strafe);
        buf.writeBoolean(sneaking);
    }

    public static ButterflyStepPayload decode(FriendlyByteBuf buf) {
        return new ButterflyStepPayload(buf.readFloat(), buf.readFloat(), buf.readBoolean());
    }

    public static void handle(ButterflyStepPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ServerPlayer player = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (player != null
                    && player.level() instanceof ServerLevel level
                    && player.getMainHandItem().getItem() instanceof CastoriceScytheItem) {
                CastoriceCombatEngine.performButterflyStep(level, player, payload.forward(), payload.strafe(), payload.sneaking());
            }
        });
        ctx.setPacketHandled(true);
    }
}
