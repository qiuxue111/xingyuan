package com.arisgear.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ArisNetworking {
    private ArisNetworking() {
    }

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(ArisStateSyncPayload.TYPE, ArisStateSyncPayload.STREAM_CODEC, ArisStateSyncPayload::handleClient);
        registrar.playToClient(ArisSupernovaSyncPayload.TYPE, ArisSupernovaSyncPayload.STREAM_CODEC, ArisSupernovaSyncPayload::handleClient);
        registrar.playToClient(ArisUltimateTrailPayload.TYPE, ArisUltimateTrailPayload.STREAM_CODEC, ArisUltimateTrailPayload::handleClient);
        registrar.playToServer(ArisToggleModePayload.TYPE, ArisToggleModePayload.STREAM_CODEC, ArisToggleModePayload::handleServer);
        registrar.playToServer(ArisSupernovaActionPayload.TYPE, ArisSupernovaActionPayload.STREAM_CODEC, ArisSupernovaActionPayload::handleServer);
    }
}
