package com.mikutwinblades.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Forge 1.20.1 SimpleChannel payload (converted from the NeoForge 1.21.1 CustomPacketPayload / StreamCodec version).
 * Wire format is byte-for-byte identical to the original StreamCodec layout.
 */
/** Server -> Client cue confirming Sound Domain unfolded -> jump music to vocal start & stream lyrics! */
public record SoundDomainCuePayload(int domainEntityId, int durationTicks) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(domainEntityId);
        buf.writeVarInt(durationTicks);
    }

    public static SoundDomainCuePayload decode(FriendlyByteBuf buf) {
        return new SoundDomainCuePayload(buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(SoundDomainCuePayload msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> ClientPacketHandlers.onSoundDomainCue(msg));
        ctx.setPacketHandled(true);
    }
}
