package com.mikutwinblades.network;

import com.mikutwinblades.MikuTwinBladesMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> Server synchronized lyric phrase dropped as a 3D glowing karaoke meteor inside active Sound Domain:
 * Reveals character-by-character over revealTicks while sung, then slams onto the target right as the next lyric starts!
 */
public record LyricStrikePayload(String lyricText, int revealTicks) implements CustomPacketPayload {
    public static final Type<LyricStrikePayload> TYPE = new Type<>(MikuTwinBladesMod.id("lyric_strike"));
    public static final StreamCodec<ByteBuf, LyricStrikePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(48), LyricStrikePayload::lyricText,
            ByteBufCodecs.VAR_INT, LyricStrikePayload::revealTicks,
            LyricStrikePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
