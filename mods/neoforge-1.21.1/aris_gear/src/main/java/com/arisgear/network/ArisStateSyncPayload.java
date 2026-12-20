package com.arisgear.network;

import com.arisgear.ArisGearMod;
import com.arisgear.flight.ArisClientState;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record ArisStateSyncPayload(
        int entityId,
        int energyTicks,
        int maxTicks,
        boolean flying,
        boolean fullSet,
        boolean arisAvatarMode,
        boolean steveBootsVisible
) implements CustomPacketPayload {

    public static final Type<ArisStateSyncPayload> TYPE =
            new Type<>(ArisGearMod.id("state_sync"));

    public static final StreamCodec<ByteBuf, ArisStateSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ArisStateSyncPayload decode(ByteBuf buf) {
            int entityId = ByteBufCodecs.VAR_INT.decode(buf);
            int energyTicks = ByteBufCodecs.VAR_INT.decode(buf);
            int maxTicks = ByteBufCodecs.VAR_INT.decode(buf);
            byte flags = buf.readByte();
            return new ArisStateSyncPayload(
                    entityId,
                    energyTicks,
                    maxTicks,
                    (flags & 1) != 0,
                    (flags & 2) != 0,
                    (flags & 4) != 0,
                    (flags & 8) != 0
            );
        }

        @Override
        public void encode(ByteBuf buf, ArisStateSyncPayload val) {
            ByteBufCodecs.VAR_INT.encode(buf, val.entityId);
            ByteBufCodecs.VAR_INT.encode(buf, val.energyTicks);
            ByteBufCodecs.VAR_INT.encode(buf, val.maxTicks);
            byte flags = 0;
            if (val.flying) flags |= 1;
            if (val.fullSet) flags |= 2;
            if (val.arisAvatarMode) flags |= 4;
            if (val.steveBootsVisible) flags |= 8;
            buf.writeByte(flags);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(ArisStateSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ArisClientState.update(
                payload.entityId(),
                new ArisClientState.PlayerVisualState(
                        payload.energyTicks(),
                        payload.maxTicks(),
                        payload.flying(),
                        payload.fullSet(),
                        payload.arisAvatarMode(),
                        payload.steveBootsVisible()
                )
        ));
    }
}
