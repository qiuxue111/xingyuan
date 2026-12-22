package com.mikutwinblades.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Forge 1.20.1 SimpleChannel payload (converted from the NeoForge 1.21.1 CustomPacketPayload / StreamCodec version).
 * Wire format is byte-for-byte identical to the original StreamCodec layout.
 */
public record ReleaseWaveBeamPayload() {
    /** Client -> Server Stage 2 Right-Click Release -> converge both blades & unleash Miku Wave Beam! */
    public void encode(FriendlyByteBuf buf) {
    }

    public static ReleaseWaveBeamPayload decode(FriendlyByteBuf buf) {
        return new ReleaseWaveBeamPayload();
    }

    public static void handle(ReleaseWaveBeamPayload msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        net.minecraft.server.level.ServerPlayer player = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (player != null) {
                com.mikutwinblades.core.MikuTwinCombatEngine.onReleaseWaveBeam(player);
            }
        });
        ctx.setPacketHandled(true);
    }
}
