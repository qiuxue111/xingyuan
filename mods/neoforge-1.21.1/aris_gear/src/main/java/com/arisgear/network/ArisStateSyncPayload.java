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
        boolean steveBootsVisible,
        boolean ysmMorphed,
        int speedStage,
        int boostPct,
        int targetSpeedDeci,
        int accelTicks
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
            int speedStage = buf.readByte() & 0xFF;
            int boostPct = buf.readByte() & 0xFF;
            int targetSpeedDeci = ByteBufCodecs.VAR_INT.decode(buf);
            int accelTicks = ByteBufCodecs.VAR_INT.decode(buf);
            return new ArisStateSyncPayload(
                    entityId,
                    energyTicks,
                    maxTicks,
                    (flags & 1) != 0,
                    (flags & 2) != 0,
                    (flags & 4) != 0,
                    (flags & 8) != 0,
                    speedStage,
                    boostPct,
                    targetSpeedDeci,
                    accelTicks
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
            if (val.steveBootsVisible) flags |= 4;
            if (val.ysmMorphed) flags |= 8;
            buf.writeByte(flags);
            buf.writeByte(val.speedStage & 0xFF);
            buf.writeByte(val.boostPct & 0xFF);
            ByteBufCodecs.VAR_INT.encode(buf, val.targetSpeedDeci);
            ByteBufCodecs.VAR_INT.encode(buf, val.accelTicks);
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
                        payload.steveBootsVisible(),
                        payload.ysmMorphed(),
                        payload.speedStage(),
                        payload.boostPct(),
                        payload.targetSpeedDeci(),
                        payload.accelTicks()
                )
        ));
    }
}
