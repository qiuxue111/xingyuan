package com.castoricescythe.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetworking {
    private ModNetworking() {
    }

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(CastoriceLockOnPayload.TYPE, CastoriceLockOnPayload.STREAM_CODEC, CastoriceLockOnPayload::handleServer);
        registrar.playToServer(ButterflyStepPayload.TYPE, ButterflyStepPayload.STREAM_CODEC, ButterflyStepPayload::handleServer);
        registrar.playToServer(ScytheSwingPayload.TYPE, ScytheSwingPayload.STREAM_CODEC, ScytheSwingPayload::handleServer);
        registrar.playToServer(CastoriceUltPrimePayload.TYPE, CastoriceUltPrimePayload.STREAM_CODEC, CastoriceUltPrimePayload::handleServer);
        registrar.playToClient(NewbudSyncPayload.TYPE, NewbudSyncPayload.STREAM_CODEC, NewbudSyncPayload::handleClient);
    }
}
