package com.mikutwinblades.network;

import com.mikutwinblades.MikuTwinBladesMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client -> Server Left-Click dual-blade melee slash request (both Stage 1 and Stage 2). */
public record MeleeSlashPayload(boolean held) implements CustomPacketPayload {
    public static final Type<MeleeSlashPayload> TYPE = new Type<>(MikuTwinBladesMod.id("melee_slash"));
    public static final StreamCodec<ByteBuf, MeleeSlashPayload> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.BOOL, MeleeSlashPayload::held, MeleeSlashPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
