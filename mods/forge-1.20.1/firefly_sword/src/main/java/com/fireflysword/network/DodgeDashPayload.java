package com.fireflysword.network;

import com.fireflysword.core.FireflyResonantCombat;
import com.fireflysword.item.FireflySwordItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Triggers SAM Thruster Dodge Dash / Locked Air-Trick Step on the server with invulnerability frames.
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record DodgeDashPayload(float forward, float strafe, boolean sneaking) {
	public void encode(FriendlyByteBuf buf) {
		buf.writeFloat(forward);
		buf.writeFloat(strafe);
		buf.writeBoolean(sneaking);
	}

	public static DodgeDashPayload decode(FriendlyByteBuf buf) {
		return new DodgeDashPayload(buf.readFloat(), buf.readFloat(), buf.readBoolean());
	}

	public static void handle(DodgeDashPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
		NetworkEvent.Context ctx = ctxSupplier.get();
		ServerPlayer player = ctx.getSender();
		ctx.enqueueWork(() -> {
			if (player != null
					&& player.level() instanceof ServerLevel level
					&& player.getMainHandItem().getItem() instanceof FireflySwordItem) {
				FireflyResonantCombat.performSamDodgeDash(level, player, payload.forward(), payload.strafe(), payload.sneaking());
			}
		});
		ctx.setPacketHandled(true);
	}
}
