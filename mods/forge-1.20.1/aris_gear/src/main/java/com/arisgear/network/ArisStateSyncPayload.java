package com.arisgear.network;

import com.arisgear.client.ArisClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C per-player flight / visual state sync. Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 * The client handler is only invoked on the physical client so dedicated servers never load client classes.
 */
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
) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeVarInt(energyTicks);
        buf.writeVarInt(maxTicks);
        byte flags = 0;
        if (flying) flags |= 1;
        if (fullSet) flags |= 2;
        if (steveBootsVisible) flags |= 4;
        if (ysmMorphed) flags |= 8;
        buf.writeByte(flags);
        buf.writeByte(speedStage & 0xFF);
        buf.writeByte(boostPct & 0xFF);
        buf.writeVarInt(targetSpeedDeci);
        buf.writeVarInt(accelTicks);
    }

    public static ArisStateSyncPayload decode(FriendlyByteBuf buf) {
        int entityId = buf.readVarInt();
        int energyTicks = buf.readVarInt();
        int maxTicks = buf.readVarInt();
        byte flags = buf.readByte();
        int speedStage = buf.readByte() & 0xFF;
        int boostPct = buf.readByte() & 0xFF;
        int targetSpeedDeci = buf.readVarInt();
        int accelTicks = buf.readVarInt();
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

    public static void handle(ArisStateSyncPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ctx.enqueueWork(() -> ArisClientPacketHandler.handleStateSync(payload));
        }
        ctx.setPacketHandled(true);
    }
}
