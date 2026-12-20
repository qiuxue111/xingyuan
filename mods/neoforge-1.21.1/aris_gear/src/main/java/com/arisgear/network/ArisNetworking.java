package com.arisgear.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ArisNetworking {
    private ArisNetworking() {
    }

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(ArisStateSyncPayload.TYPE, ArisStateSyncPayload.STREAM_CODEC, ArisStateSyncPayload::handleClient);
        registrar.playToServer(ArisToggleModePayload.TYPE, ArisToggleModePayload.STREAM_CODEC, ArisToggleModePayload::handleServer);
    }
}
