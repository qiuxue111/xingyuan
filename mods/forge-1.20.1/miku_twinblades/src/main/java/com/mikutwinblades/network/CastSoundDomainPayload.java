package com.mikutwinblades.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Forge 1.20.1 SimpleChannel payload (converted from the NeoForge 1.21.1 CustomPacketPayload / StreamCodec version).
 * Wire format is byte-for-byte identical to the original StreamCodec layout.
 */
/** Client -> Server Stage 3 Left+Right Click -> unfold Sound Domain (音之领域) lasting one full song! */
public record CastSoundDomainPayload(boolean hasLrc, int songDurationTicks) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(hasLrc);
        buf.writeVarInt(songDurationTicks);
    }

    public static CastSoundDomainPayload decode(FriendlyByteBuf buf) {
        return new CastSoundDomainPayload(buf.readBoolean(), buf.readVarInt());
    }

    public static void handle(CastSoundDomainPayload msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        net.minecraft.server.level.ServerPlayer player = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (player != null) {
                com.mikutwinblades.core.MikuTwinCombatEngine.onCastSoundDomain(player, msg.hasLrc(), msg.songDurationTicks());
            }
        });
        ctx.setPacketHandled(true);
    }
}
