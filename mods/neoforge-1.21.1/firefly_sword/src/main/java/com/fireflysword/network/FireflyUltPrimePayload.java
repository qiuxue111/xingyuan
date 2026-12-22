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
 * C2S payload for Firefly Tier 3 Ultimate (焦土灭星 · 天地倾覆) triggered by Mouse Side Button 5 (Hold -> Release).
 */
public record FireflyUltPrimePayload(byte action) implements CustomPacketPayload {
	public static final byte ACTION_START = 0;
	public static final byte ACTION_RELEASE = 1;
	public static final byte ACTION_CANCEL = 2;

	public static final Type<FireflyUltPrimePayload> TYPE = new Type<>(FireflySwordMod.id("ult_prime"));
	public static final StreamCodec<ByteBuf, FireflyUltPrimePayload> STREAM_CODEC =
			ByteBufCodecs.BYTE.map(FireflyUltPrimePayload::new, FireflyUltPrimePayload::action);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}

	public static void handleServer(FireflyUltPrimePayload payload, IPayloadContext ctx) {
		ctx.enqueueWork(() -> {
			if (!(ctx.player() instanceof ServerPlayer sp)) {
				return;
			}
			switch (payload.action) {
				case ACTION_START -> FireflyResonantCombat.startUltimateKeyCharge(sp);
				case ACTION_RELEASE -> FireflyResonantCombat.releaseUltimateKeyCharge(sp);
				case ACTION_CANCEL -> FireflyResonantCombat.cancelUltimateKeyCharge(sp);
				default -> {}
			}
		});
	}
}
