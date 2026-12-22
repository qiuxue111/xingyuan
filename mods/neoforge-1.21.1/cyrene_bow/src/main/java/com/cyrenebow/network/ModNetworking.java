package com.cyrenebow.network;

import com.cyrenebow.core.ClientRecollectionState;
import com.cyrenebow.core.CyreneCombatEngine;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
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
                CyreneAimSyncPayload.TYPE,
                CyreneAimSyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        CyreneCombatEngine.updateClientAimTarget(sp, new Vec3(payload.aimX(), payload.aimY(), payload.aimZ()));
                    }
                })
        );

        registrar.playToServer(
                TriggerStreamPayload.TYPE,
                TriggerStreamPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        Vec3 clientOrigin = payload.hasOrigin()
                                ? new Vec3(payload.originX(), payload.originY(), payload.originZ())
                                : null;
                        Vec3 clientAim = payload.hasAim()
                                ? new Vec3(payload.aimX(), payload.aimY(), payload.aimZ())
                                : null;
                        CyreneCombatEngine.fireIridescentStream(sp, payload.perfect(), clientOrigin, clientAim);
                    }
                })
        );

        registrar.playToServer(
                CyreneUltPrimePayload.TYPE,
                CyreneUltPrimePayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        switch (payload.action()) {
                            case CyreneUltPrimePayload.ACTION_START -> CyreneCombatEngine.startUltimateKeyCharge(sp);
                            case CyreneUltPrimePayload.ACTION_RELEASE -> {
                                Vec3 clientLanding = payload.hasTarget()
                                        ? new Vec3(payload.targetX(), payload.targetY(), payload.targetZ())
                                        : null;
                                CyreneCombatEngine.releaseUltimateKeyCharge(sp, clientLanding);
                            }
                            case CyreneUltPrimePayload.ACTION_CANCEL -> CyreneCombatEngine.cancelUltimateKeyCharge(sp);
                            default -> {}
                        }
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
