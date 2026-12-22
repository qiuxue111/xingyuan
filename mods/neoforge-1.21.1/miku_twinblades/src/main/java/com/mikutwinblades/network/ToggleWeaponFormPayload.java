package com.mikutwinblades.network;

import com.mikutwinblades.MikuTwinBladesMod;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client -> Server request to toggle Miku weapon transmutation form (0 = Short Tang-Dao <-> 1 = Twin Leeks).
 * preferAccessory=true when clicked inside MikuAccessoryScreen; false when pressed via in-game hotkey [N].
 */
public record ToggleWeaponFormPayload(boolean preferAccessory) implements CustomPacketPayload {
    public static final Type<ToggleWeaponFormPayload> TYPE =
            new Type<>(MikuTwinBladesMod.id("toggle_weapon_form"));

    public static final StreamCodec<ByteBuf, ToggleWeaponFormPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, ToggleWeaponFormPayload::preferAccessory,
            ToggleWeaponFormPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
