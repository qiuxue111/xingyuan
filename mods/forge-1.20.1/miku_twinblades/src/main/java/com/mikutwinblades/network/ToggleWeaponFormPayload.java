package com.mikutwinblades.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Forge 1.20.1 SimpleChannel payload (converted from the NeoForge 1.21.1 CustomPacketPayload / StreamCodec version).
 * Wire format is byte-for-byte identical to the original StreamCodec layout.
 */
public record ToggleWeaponFormPayload(boolean preferAccessory) {
    /** Client -> Server request to toggle Miku weapon transmutation form (0 = Short Tang-Dao <-> 1 = Twin Leeks). preferAccessory=true when clicked inside the accessory screen; false when pressed via in-game hotkey. */
    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(preferAccessory);
    }

    public static ToggleWeaponFormPayload decode(FriendlyByteBuf buf) {
        return new ToggleWeaponFormPayload(buf.readBoolean());
    }

    public static void handle(ToggleWeaponFormPayload msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        net.minecraft.server.level.ServerPlayer player = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (player != null) {
                com.mikutwinblades.core.MikuTwinCombatEngine.onToggleWeaponForm(player, msg.preferAccessory());
            }
        });
        ctx.setPacketHandled(true);
    }
}
