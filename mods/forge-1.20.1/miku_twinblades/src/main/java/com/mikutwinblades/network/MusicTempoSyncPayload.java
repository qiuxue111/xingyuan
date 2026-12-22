package com.mikutwinblades.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Forge 1.20.1 SimpleChannel payload (converted from the NeoForge 1.21.1 CustomPacketPayload / StreamCodec version).
 * Wire format is byte-for-byte identical to the original StreamCodec layout.
 */
/**
 * Client -> Server lightweight music rhythm sync packet carrying the local DSP-computed
 * attack speed multiplier (clamped strictly on server to [0.75, 1.75]), effective BPM, and live song energy [0..1].
 */
public record MusicTempoSyncPayload(
        float speedMultiplier,
        float effectiveBpm,
        float liveEnergy,
        boolean playing
) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeFloat(speedMultiplier);
        buf.writeFloat(effectiveBpm);
        buf.writeFloat(liveEnergy);
        buf.writeBoolean(playing);
    }

    public static MusicTempoSyncPayload decode(FriendlyByteBuf buf) {
        return new MusicTempoSyncPayload(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean());
    }

    public static void handle(MusicTempoSyncPayload msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        net.minecraft.server.level.ServerPlayer player = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (player != null) {
                com.mikutwinblades.core.MikuTwinCombatEngine.onMusicTempoSync(
                        player, msg.speedMultiplier(), msg.effectiveBpm(), msg.liveEnergy(), msg.playing());
            }
        });
        ctx.setPacketHandled(true);
    }
}
