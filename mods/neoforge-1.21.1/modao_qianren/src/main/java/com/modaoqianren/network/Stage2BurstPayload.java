package com.modaoqianren.network;

import com.modaoqianren.ModaoQianrenMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> Server payload triggered when pressing Left-Click while holding Right-Click in Stage 2:
 * detonates the straight-line shard formation radially outward before snapping all shards back into place!
 */
public record Stage2BurstPayload() implements CustomPacketPayload {
    public static final Type<Stage2BurstPayload> TYPE =
            new Type<>(ModaoQianrenMod.id("stage2_burst"));

    public static final StreamCodec<ByteBuf, Stage2BurstPayload> STREAM_CODEC =
            StreamCodec.unit(new Stage2BurstPayload());

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
