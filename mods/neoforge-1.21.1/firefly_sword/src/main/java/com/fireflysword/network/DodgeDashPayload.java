package com.fireflysword.network;

import com.fireflysword.FireflySwordMod;
import com.fireflysword.core.FireflyResonantCombat;
import com.fireflysword.item.FireflySwordItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Triggers SAM Thruster Dodge Dash / Locked Air-Trick Step on the server with invulnerability frames.
 */
public record DodgeDashPayload(float forward, float strafe, boolean sneaking) implements CustomPacketPayload {
	public static final Type<DodgeDashPayload> TYPE =
			new Type<>(FireflySwordMod.id("dodge_dash"));

	public static final StreamCodec<ByteBuf, DodgeDashPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.FLOAT, DodgeDashPayload::forward,
			ByteBufCodecs.FLOAT, DodgeDashPayload::strafe,
			ByteBufCodecs.BOOL, DodgeDashPayload::sneaking,
			DodgeDashPayload::new
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	public static void handleServer(DodgeDashPayload payload, IPayloadContext context) {
		context.enqueueWork(() -> {
			if (context.player() instanceof ServerPlayer player
					&& player.level() instanceof ServerLevel level
					&& player.getMainHandItem().getItem() instanceof FireflySwordItem) {
				FireflyResonantCombat.performSamDodgeDash(level, player, payload.forward(), payload.strafe(), payload.sneaking());
			}
		});
	}
}
