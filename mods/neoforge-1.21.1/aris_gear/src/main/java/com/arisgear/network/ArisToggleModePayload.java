package com.arisgear.network;

import com.arisgear.ArisGearMod;
import com.arisgear.compat.ArisYsmMorphController;
import com.arisgear.flight.ArisFlightController;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ArisToggleModePayload(int action) implements CustomPacketPayload {
    public static final int ACTION_TOGGLE_YSM_MORPH = 1;
    public static final int ACTION_TOGGLE_STEVE_BOOTS = 2;

    public static final Type<ArisToggleModePayload> TYPE =
            new Type<>(ArisGearMod.id("toggle_mode"));

    public static final StreamCodec<ByteBuf, ArisToggleModePayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, ArisToggleModePayload::action, ArisToggleModePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(ArisToggleModePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer serverPlayer) {
                if (payload.action() == ACTION_TOGGLE_YSM_MORPH) {
                    ArisYsmMorphController.toggleMorph(serverPlayer);
                } else if (payload.action() == ACTION_TOGGLE_STEVE_BOOTS) {
                    ArisFlightController.toggleSteveBootsVisible(serverPlayer);
                }
            }
        });
    }
}
