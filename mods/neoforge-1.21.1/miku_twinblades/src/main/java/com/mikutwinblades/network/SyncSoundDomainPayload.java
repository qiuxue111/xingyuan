package com.mikutwinblades.network;

import com.mikutwinblades.MikuTwinBladesMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> Server Sound Domain lifecycle sync:
 * Updates the active domain's exact remaining song duration (after async audio load) OR closes it cleanly when the song ends!
 */
public record SyncSoundDomainPayload(int remainingTicks, boolean hasLrc, boolean endNow) implements CustomPacketPayload {
    public static final Type<SyncSoundDomainPayload> TYPE = new Type<>(MikuTwinBladesMod.id("sync_sound_domain"));
    public static final StreamCodec<ByteBuf, SyncSoundDomainPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SyncSoundDomainPayload::remainingTicks,
            ByteBufCodecs.BOOL, SyncSoundDomainPayload::hasLrc,
            ByteBufCodecs.BOOL, SyncSoundDomainPayload::endNow,
            SyncSoundDomainPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
