package com.modaoqianren.network;

import com.modaoqianren.core.ModaoCombatEngine;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Client -> Server payload triggered when pressing Left-Click while holding Right-Click in Stage 2:
 * detonates the straight-line shard formation radially outward before snapping all shards back into place!
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record Stage2BurstPayload() {
    public void encode(FriendlyByteBuf buf) {
        // No payload data.
    }

    public static Stage2BurstPayload decode(FriendlyByteBuf buf) {
        return new Stage2BurstPayload();
    }

    public static void handle(Stage2BurstPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ServerPlayer serverPlayer = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (serverPlayer == null) {
                return;
            }
            ModaoCombatEngine.triggerStage2Burst(serverPlayer);
        });
        ctx.setPacketHandled(true);
    }
}
