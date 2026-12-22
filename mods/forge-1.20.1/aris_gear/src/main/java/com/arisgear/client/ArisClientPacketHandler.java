package com.arisgear.client;

import com.arisgear.flight.ArisClientState;
import com.arisgear.network.ArisStateSyncPayload;
import com.arisgear.network.ArisSupernovaSyncPayload;
import com.arisgear.network.ArisUltimateTrailPayload;

/**
 * Client-only packet dispatch target. Keeping all client-class references here (instead of inside the
 * common payload classes) guarantees a dedicated Forge 1.20.1 server never tries to load Minecraft
 * client-only classes while inspecting network messages.
 */
public final class ArisClientPacketHandler {
    private ArisClientPacketHandler() {
    }

    public static void handleStateSync(ArisStateSyncPayload payload) {
        ArisClientState.update(
                payload.entityId(),
                new ArisClientState.PlayerVisualState(
                        payload.energyTicks(),
                        payload.maxTicks(),
                        payload.flying(),
                        payload.fullSet(),
                        payload.steveBootsVisible(),
                        payload.ysmMorphed(),
                        payload.speedStage(),
                        payload.boostPct(),
                        payload.targetSpeedDeci(),
                        payload.accelTicks()
                )
        );
    }

    public static void handleSupernovaSync(ArisSupernovaSyncPayload payload) {
        ArisSupernovaClientState.applyServerSync(
                payload.entityId(),
                payload.barrierRemainingTicks(),
                payload.barrierMaxTicks(),
                payload.barrierMode(),
                payload.chargeTier(),
                payload.t2UltActiveRem(),
                payload.t2UltRechargeRem(),
                payload.t3UltActiveRem(),
                payload.t3UltRechargeRem()
        );
    }

    public static void handleUltimateTrail(ArisUltimateTrailPayload payload) {
        ArisUltimateClientTrails.applyPayload(payload);
    }
}
