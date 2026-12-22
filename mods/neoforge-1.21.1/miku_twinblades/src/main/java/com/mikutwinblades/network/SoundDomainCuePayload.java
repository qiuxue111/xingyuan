package com.mikutwinblades.network;

import com.mikutwinblades.MikuTwinBladesMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server -> Client cue confirming Sound Domain unfolded -> jump music to vocal start & stream lyrics! */
public record SoundDomainCuePayload(int domainEntityId, int durationTicks) implements CustomPacketPayload {
    public static final Type<SoundDomainCuePayload> TYPE = new Type<>(MikuTwinBladesMod.id("sound_domain_cue"));
    public static final StreamCodec<ByteBuf, SoundDomainCuePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SoundDomainCuePayload::domainEntityId,
            ByteBufCodecs.VAR_INT, SoundDomainCuePayload::durationTicks,
            SoundDomainCuePayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
