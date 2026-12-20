package com.fireflysword.network;

import com.fireflysword.FireflySwordMod;
import com.fireflysword.core.FireflyResonantCombat;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Syncs client's Sneak Lock-On target entity ID (-1 = cleared) to the server so ranged Drives,
 * Phantom Blades, SA Judgement Cut, and SAM Air-Trick Dash lock onto the exact target!
 */
public record LockOnSyncPayload(int targetEntityId) implements CustomPacketPayload {
	public static final Type<LockOnSyncPayload> TYPE =
			new Type<>(FireflySwordMod.id("lock_on_sync"));

	public static final StreamCodec<ByteBuf, LockOnSyncPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT,
			LockOnSyncPayload::targetEntityId,
			LockOnSyncPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	public static void handleServer(LockOnSyncPayload payload, IPayloadContext context) {
		context.enqueueWork(() -> {
			if (context.player() instanceof ServerPlayer player) {
				FireflyResonantCombat.setLockedTargetId(player.getUUID(), payload.targetEntityId());
			}
		});
	}
}
