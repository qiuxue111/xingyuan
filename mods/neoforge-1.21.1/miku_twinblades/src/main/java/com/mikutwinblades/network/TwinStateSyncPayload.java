package com.mikutwinblades.network;

import com.mikutwinblades.MikuTwinBladesMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Synchronizes both hands' blade states (IN_HAND / WINDUP_THROW / AIRBORNE / CATCHING),
 * monotonic action sequence counters, current weapon form, and live music tempo speed to all clients tracking the player.
 */
public record TwinStateSyncPayload(
        int playerId,
        int rightPhase,
        int leftPhase,
        int rightSeq,
        int leftSeq,
        int weaponForm,
        float tempoSpeed
) implements CustomPacketPayload {
    public static final Type<TwinStateSyncPayload> TYPE = new Type<>(MikuTwinBladesMod.id("twin_state_sync"));

    public static final StreamCodec<ByteBuf, TwinStateSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, msg) -> {
                ByteBufCodecs.VAR_INT.encode(buf, msg.playerId());
                ByteBufCodecs.VAR_INT.encode(buf, msg.rightPhase());
                ByteBufCodecs.VAR_INT.encode(buf, msg.leftPhase());
                ByteBufCodecs.VAR_INT.encode(buf, msg.rightSeq());
                ByteBufCodecs.VAR_INT.encode(buf, msg.leftSeq());
                ByteBufCodecs.VAR_INT.encode(buf, msg.weaponForm());
                buf.writeFloat(msg.tempoSpeed());
            },
            buf -> new TwinStateSyncPayload(
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    ByteBufCodecs.VAR_INT.decode(buf),
                    buf.readFloat()
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
