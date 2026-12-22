package com.fireflysword.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registers Firefly Sword client-to-server gameplay payloads (Lock-On sync & SAM Dodge Dash).
 */
public final class ModNetworking {
	private ModNetworking() {
	}

	public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
		PayloadRegistrar registrar = event.registrar("1");
		registrar.playToServer(LockOnSyncPayload.TYPE, LockOnSyncPayload.STREAM_CODEC, LockOnSyncPayload::handleServer);
		registrar.playToServer(DodgeDashPayload.TYPE, DodgeDashPayload.STREAM_CODEC, DodgeDashPayload::handleServer);
		registrar.playToServer(FireflyUltPrimePayload.TYPE, FireflyUltPrimePayload.STREAM_CODEC, FireflyUltPrimePayload::handleServer);
	}
}
