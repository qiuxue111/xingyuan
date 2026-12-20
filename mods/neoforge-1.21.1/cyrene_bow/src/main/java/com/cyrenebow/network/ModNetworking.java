package com.cyrenebow.network;

import com.cyrenebow.core.ClientRecollectionState;
import com.cyrenebow.core.CyreneCombatEngine;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetworking {
    private ModNetworking() {
    }

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");

        registrar.playToServer(
                CastDomainPayload.TYPE,
                CastDomainPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp && payload.triggered()) {
                        CyreneCombatEngine.tryCastElysiumDomain(sp);
                    }
                })
        );

        registrar.playToServer(
                TriggerStreamPayload.TYPE,
                TriggerStreamPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        net.minecraft.world.phys.Vec3 clientOrigin = payload.hasOrigin()
                                ? new net.minecraft.world.phys.Vec3(payload.originX(), payload.originY(), payload.originZ())
                                : null;
                        CyreneCombatEngine.fireIridescentStream(sp, payload.perfect(), clientOrigin);
                    }
                })
        );

        registrar.playToClient(
                RecollectionSyncPayload.TYPE,
                RecollectionSyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientRecollectionState.update(
                        payload.recollection(),
                        payload.threshold(),
                        payload.rippleTicksLeft(),
                        payload.domainTicksLeft(),
                        payload.domainEternal(),
                        payload.ultTicksLeft()
                ))
        );
    }
}
