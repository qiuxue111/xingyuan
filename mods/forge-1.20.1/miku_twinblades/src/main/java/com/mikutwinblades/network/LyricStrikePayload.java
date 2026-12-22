package com.mikutwinblades.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Forge 1.20.1 SimpleChannel payload (converted from the NeoForge 1.21.1 CustomPacketPayload / StreamCodec version).
 * Wire format is byte-for-byte identical to the original StreamCodec layout.
 */
/**
 * Client -> Server synchronized lyric phrase dropped as a 3D glowing karaoke meteor inside active Sound Domain:
 * Reveals character-by-character over revealTicks while sung, then slams onto the target right as the next lyric starts!
 */
public record LyricStrikePayload(String lyricText, int revealTicks) {
    private static final int MAX_LYRIC_LENGTH = 48;

    public void encode(FriendlyByteBuf buf) {
        buf.writeUtf(lyricText == null ? "" : lyricText, MAX_LYRIC_LENGTH);
        buf.writeVarInt(revealTicks);
    }

    public static LyricStrikePayload decode(FriendlyByteBuf buf) {
        return new LyricStrikePayload(buf.readUtf(MAX_LYRIC_LENGTH), buf.readVarInt());
    }

    public static void handle(LyricStrikePayload msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        net.minecraft.server.level.ServerPlayer player = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (player != null) {
                com.mikutwinblades.core.MikuTwinCombatEngine.onLyricStrike(player, msg.lyricText(), msg.revealTicks());
            }
        });
        ctx.setPacketHandled(true);
    }
}
