package com.mikutwinblades.network;

import com.mikutwinblades.MikuTwinBladesMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server -> Client sync of a player's Miku Twin-Tails visual state, floating head-origin weapon form (Tang-Dao vs Twin Leeks),
 * and whether each floating head-origin blade/leek is currently launched out hunting a monster!
 */
public record SyncAccessoryVisualPayload(
        int playerId,
        boolean twinTailsActive,
        int tier,
        int weaponForm,
        boolean rightFloatAirborne,
        boolean leftFloatAirborne
) implements CustomPacketPayload {
    public static final Type<SyncAccessoryVisualPayload> TYPE =
            new Type<>(MikuTwinBladesMod.id("sync_accessory_visual"));

    public static final StreamCodec<ByteBuf, SyncAccessoryVisualPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, SyncAccessoryVisualPayload::playerId,
            ByteBufCodecs.BOOL, SyncAccessoryVisualPayload::twinTailsActive,
            ByteBufCodecs.VAR_INT, SyncAccessoryVisualPayload::tier,
            ByteBufCodecs.VAR_INT, SyncAccessoryVisualPayload::weaponForm,
            ByteBufCodecs.BOOL, SyncAccessoryVisualPayload::rightFloatAirborne,
            ByteBufCodecs.BOOL, SyncAccessoryVisualPayload::leftFloatAirborne,
            SyncAccessoryVisualPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
