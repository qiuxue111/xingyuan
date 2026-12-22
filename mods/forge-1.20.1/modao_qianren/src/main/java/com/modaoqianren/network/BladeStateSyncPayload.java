package com.modaoqianren.network;

import com.modaoqianren.client.renderer.ModaoBladeReconstructor;
import com.modaoqianren.core.ModaoClientState;
import com.modaoqianren.core.ModaoSwingState;
import com.modaoqianren.entity.ThousandBladesEntity;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Syncs the owner's visual weapon state (0=full, 1=shattered, 2=sheathed), active mode/phase,
 * and active ThousandBladesEntity ID so 1P/3P hand poses lock frame-for-frame with the flying shards.
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record BladeStateSyncPayload(int playerId, int bladeState, int activeMode, int phase, int swarmEntityId) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(playerId);
        buf.writeVarInt(bladeState);
        buf.writeVarInt(activeMode);
        buf.writeVarInt(phase);
        buf.writeVarInt(swarmEntityId);
    }

    public static BladeStateSyncPayload decode(FriendlyByteBuf buf) {
        return new BladeStateSyncPayload(
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt()
        );
    }

    /** Runs on the CLIENT main thread only (this payload is registered as S2C). */
    public static void handle(BladeStateSyncPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            boolean wasActivelyShattered = ModaoClientState.isActivelyShattered(payload.playerId());
            ModaoClientState.updatePlayerState(
                    payload.playerId(),
                    payload.bladeState(),
                    payload.activeMode(),
                    payload.phase(),
                    payload.swarmEntityId()
            );
            if (payload.bladeState() == ModaoClientState.STATE_SHATTERED) {
                // Never start blade reassembly while any skill motion or flying shards are still active!
                ModaoClientState.cancelReconstruction(payload.playerId());
                if (payload.activeMode() == ThousandBladesEntity.MODE_STAGE3_ULTIMATE && payload.phase() == 0) {
                    ModaoSwingState.triggerSpecialAction(payload.playerId(), ModaoSwingState.ACTION_ULT_CAST, 0.65, 0.45);
                }
            } else if (payload.bladeState() == ModaoClientState.STATE_FULL && wasActivelyShattered) {
                // All Stage 1 / Stage 2 / Stage 3 motions and flying shards have completely ended:
                // now fly crystal shards back onto the held blade strictly ONE BY ONE!
                ModaoClientState.startReconstruction(payload.playerId(), ModaoBladeReconstructor.TOTAL_DURATION_SEC);
            }
        });
        ctx.setPacketHandled(true);
    }
}
