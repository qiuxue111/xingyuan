package com.arisgear.network;

import com.arisgear.compat.ArisYsmMorphController;
import com.arisgear.flight.ArisFlightController;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record ArisToggleModePayload(int action) {
    public static final int ACTION_TOGGLE_YSM_MORPH = 1;
    public static final int ACTION_TOGGLE_STEVE_BOOTS = 2;

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(action);
    }

    public static ArisToggleModePayload decode(FriendlyByteBuf buf) {
        return new ArisToggleModePayload(buf.readVarInt());
    }

    public static void handle(ArisToggleModePayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ServerPlayer serverPlayer = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (serverPlayer == null) {
                return;
            }
            if (payload.action() == ACTION_TOGGLE_YSM_MORPH) {
                ArisYsmMorphController.toggleMorph(serverPlayer);
            } else if (payload.action() == ACTION_TOGGLE_STEVE_BOOTS) {
                ArisFlightController.toggleSteveBootsVisible(serverPlayer);
            }
        });
        ctx.setPacketHandled(true);
    }
}
