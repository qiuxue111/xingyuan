package com.castoricescythe.network;

import com.castoricescythe.core.CastoriceCombatEngine;
import com.castoricescythe.item.CastoriceScytheItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Delayed cut-launch sync packet carrying exact client combo step (0 = horizontal sweep, 1 = dragon claw slash)
 * so world-space 3D slash VFX spawns at the exact cut moment and NEVER desyncs from the 1P/3P blade!
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record ScytheSwingPayload(boolean offHand, int comboStep) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(offHand);
        buf.writeVarInt(comboStep);
    }

    public static ScytheSwingPayload decode(FriendlyByteBuf buf) {
        return new ScytheSwingPayload(buf.readBoolean(), buf.readVarInt());
    }

    public static void handle(ScytheSwingPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ServerPlayer player = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (player != null && player.level() instanceof ServerLevel level) {
                InteractionHand hand = payload.offHand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                if (player.getItemInHand(hand).getItem() instanceof CastoriceScytheItem scythe) {
                    CastoriceCombatEngine.onNormalSwing(level, player, scythe.getScytheTier(), payload.comboStep());
                }
            }
        });
        ctx.setPacketHandled(true);
    }
}
