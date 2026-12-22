package com.mikutwinblades.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Forge 1.20.1 SimpleChannel payload (converted from the NeoForge 1.21.1 CustomPacketPayload / StreamCodec version).
 * Wire format is byte-for-byte identical to the original StreamCodec layout.
 */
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
) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(playerId);
        buf.writeBoolean(twinTailsActive);
        buf.writeVarInt(tier);
        buf.writeVarInt(weaponForm);
        buf.writeBoolean(rightFloatAirborne);
        buf.writeBoolean(leftFloatAirborne);
    }

    public static SyncAccessoryVisualPayload decode(FriendlyByteBuf buf) {
        return new SyncAccessoryVisualPayload(
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readBoolean()
        );
    }

    public static void handle(SyncAccessoryVisualPayload msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> ClientPacketHandlers.onSyncAccessoryVisual(msg));
        ctx.setPacketHandled(true);
    }
}
