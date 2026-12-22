package com.mikutwinblades.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Forge 1.20.1 SimpleChannel payload (converted from the NeoForge 1.21.1 CustomPacketPayload / StreamCodec version).
 * Wire format is byte-for-byte identical to the original StreamCodec layout.
 */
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
) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(playerId);
        buf.writeVarInt(rightPhase);
        buf.writeVarInt(leftPhase);
        buf.writeVarInt(rightSeq);
        buf.writeVarInt(leftSeq);
        buf.writeVarInt(weaponForm);
        buf.writeFloat(tempoSpeed);
    }

    public static TwinStateSyncPayload decode(FriendlyByteBuf buf) {
        return new TwinStateSyncPayload(
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readFloat()
        );
    }

    public static void handle(TwinStateSyncPayload msg, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> ClientPacketHandlers.onTwinStateSync(msg));
        ctx.setPacketHandled(true);
    }
}
