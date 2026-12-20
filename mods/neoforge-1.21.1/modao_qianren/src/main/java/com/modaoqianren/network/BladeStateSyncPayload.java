package com.modaoqianren.network;

import com.modaoqianren.ModaoQianrenMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Syncs the owner's visual weapon state (0=full, 1=shattered, 2=sheathed), active mode/phase,
 * and active ThousandBladesEntity ID so 1P/3P hand poses lock frame-for-frame with the flying shards.
 */
public record BladeStateSyncPayload(int playerId, int bladeState, int activeMode, int phase, int swarmEntityId) implements CustomPacketPayload {
    public static final Type<BladeStateSyncPayload> TYPE = new Type<>(ModaoQianrenMod.id("blade_state_sync"));
    public static final StreamCodec<ByteBuf, BladeStateSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BladeStateSyncPayload::playerId,
            ByteBufCodecs.VAR_INT, BladeStateSyncPayload::bladeState,
            ByteBufCodecs.VAR_INT, BladeStateSyncPayload::activeMode,
            ByteBufCodecs.VAR_INT, BladeStateSyncPayload::phase,
            ByteBufCodecs.VAR_INT, BladeStateSyncPayload::swarmEntityId,
            BladeStateSyncPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
