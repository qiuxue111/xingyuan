package com.fireflysword.network;

import com.fireflysword.FireflySwordMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * Forge 1.20.1 SimpleChannel networking (replaces NeoForge 1.21.1 CustomPacketPayload registration).
 * Only client-to-server gameplay messages are used; server -> client state is synced by vanilla packets.
 */
public final class ModNetworking {
	public static final String PROTOCOL_VERSION = "1";
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
			new ResourceLocation(FireflySwordMod.MOD_ID, "main"),
			() -> PROTOCOL_VERSION,
			PROTOCOL_VERSION::equals,
			PROTOCOL_VERSION::equals
	);

	private static boolean registered;

	private ModNetworking() {
	}

	public static void register() {
		if (registered) {
			return;
		}
		registered = true;
		int id = 0;
		CHANNEL.registerMessage(id++, LockOnSyncPayload.class, LockOnSyncPayload::encode, LockOnSyncPayload::decode, LockOnSyncPayload::handle);
		CHANNEL.registerMessage(id++, DodgeDashPayload.class, DodgeDashPayload::encode, DodgeDashPayload::decode, DodgeDashPayload::handle);
		CHANNEL.registerMessage(id++, FireflyUltPrimePayload.class, FireflyUltPrimePayload::encode, FireflyUltPrimePayload::decode, FireflyUltPrimePayload::handle);
	}

	public static void sendToServer(Object message) {
		CHANNEL.sendToServer(message);
	}
}
