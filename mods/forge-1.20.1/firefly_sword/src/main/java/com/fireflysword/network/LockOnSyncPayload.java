package com.fireflysword.network;

import com.fireflysword.core.FireflyResonantCombat;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Syncs client's Sneak Lock-On target entity ID (-1 = cleared) to the server so ranged Drives,
 * Phantom Blades, SA Judgement Cut, and SAM Air-Trick Dash lock onto the exact target.
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record LockOnSyncPayload(int targetEntityId) {
	public void encode(FriendlyByteBuf buf) {
		buf.writeVarInt(targetEntityId);
	}

	public static LockOnSyncPayload decode(FriendlyByteBuf buf) {
		return new LockOnSyncPayload(buf.readVarInt());
	}

	public static void handle(LockOnSyncPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
		NetworkEvent.Context ctx = ctxSupplier.get();
		ServerPlayer player = ctx.getSender();
		ctx.enqueueWork(() -> {
			if (player != null) {
				FireflyResonantCombat.setLockedTargetId(player.getUUID(), payload.targetEntityId());
			}
		});
		ctx.setPacketHandled(true);
	}
}
