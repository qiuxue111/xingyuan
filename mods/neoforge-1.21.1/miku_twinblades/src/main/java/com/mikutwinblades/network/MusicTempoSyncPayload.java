package com.mikutwinblades.network;

import com.mikutwinblades.MikuTwinBladesMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> Server lightweight music rhythm sync packet carrying the local DSP-computed
 * attack speed multiplier (clamped strictly on server to [0.75, 1.75]), effective BPM, and live song energy [0..1].
 */
public record MusicTempoSyncPayload(
        float speedMultiplier,
        float effectiveBpm,
        float liveEnergy,
        boolean playing
) implements CustomPacketPayload {
    public static final Type<MusicTempoSyncPayload> TYPE = new Type<>(MikuTwinBladesMod.id("music_tempo_sync"));

    public static final StreamCodec<ByteBuf, MusicTempoSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, MusicTempoSyncPayload::speedMultiplier,
            ByteBufCodecs.FLOAT, MusicTempoSyncPayload::effectiveBpm,
            ByteBufCodecs.FLOAT, MusicTempoSyncPayload::liveEnergy,
            ByteBufCodecs.BOOL, MusicTempoSyncPayload::playing,
            MusicTempoSyncPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
