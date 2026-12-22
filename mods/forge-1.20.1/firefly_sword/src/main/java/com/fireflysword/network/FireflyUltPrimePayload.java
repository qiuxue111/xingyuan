package com.fireflysword.network;

import com.fireflysword.core.FireflyResonantCombat;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S message for Firefly Tier 3 Ultimate (焦土灭星 · 天地倾覆) triggered by Mouse Side Button 5 (Hold -> Release).
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record FireflyUltPrimePayload(byte action) {
	public static final byte ACTION_START = 0;
	public static final byte ACTION_RELEASE = 1;
	public static final byte ACTION_CANCEL = 2;

	public void encode(FriendlyByteBuf buf) {
		buf.writeByte(action);
	}

	public static FireflyUltPrimePayload decode(FriendlyByteBuf buf) {
		return new FireflyUltPrimePayload(buf.readByte());
	}

	public static void handle(FireflyUltPrimePayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
		NetworkEvent.Context ctx = ctxSupplier.get();
		ServerPlayer sp = ctx.getSender();
		ctx.enqueueWork(() -> {
			if (sp == null) {
				return;
			}
			switch (payload.action) {
				case ACTION_START -> FireflyResonantCombat.startUltimateKeyCharge(sp);
				case ACTION_RELEASE -> FireflyResonantCombat.releaseUltimateKeyCharge(sp);
				case ACTION_CANCEL -> FireflyResonantCombat.cancelUltimateKeyCharge(sp);
				default -> {
				}
			}
		});
		ctx.setPacketHandled(true);
	}
}
