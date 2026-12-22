package com.mikutwinblades.network;

import com.mikutwinblades.client.MikuTwinBladesClient;
import com.mikutwinblades.client.accessory.MikuAccessoryClientState;
import com.mikutwinblades.client.renderer.MikuDomainNoteSwarm;

/**
 * Client-only sink for S2C packets. Loaded lazily only when a client actually receives one of the packets,
 * so dedicated servers never touch client classes (same pattern as Forge's DistExecutor client runnables).
 */
public final class ClientPacketHandlers {
    private ClientPacketHandlers() {
    }

    public static void onTwinStateSync(TwinStateSyncPayload payload) {
        MikuTwinBladesClient.onTwinStateSynced(
                payload.playerId(),
                payload.rightPhase(),
                payload.leftPhase(),
                payload.rightSeq(),
                payload.leftSeq(),
                payload.weaponForm(),
                payload.tempoSpeed()
        );
    }

    public static void onSoundDomainCue(SoundDomainCuePayload payload) {
        MikuTwinBladesClient.onSoundDomainStarted(payload.domainEntityId(), payload.durationTicks());
    }

    public static void onDomainNoteSpawn(DomainNoteSpawnPayload payload) {
        MikuDomainNoteSwarm.spawn(
                payload.domainId(),
                payload.x(), payload.y(), payload.z(),
                payload.targetEntityId(),
                payload.variant(),
                payload.colorIdx(),
                payload.lifeTicks()
        );
    }

    public static void onSyncAccessoryVisual(SyncAccessoryVisualPayload payload) {
        MikuAccessoryClientState.applySync(
                payload.playerId(),
                payload.twinTailsActive(),
                payload.tier(),
                payload.weaponForm(),
                payload.rightFloatAirborne(),
                payload.leftFloatAirborne()
        );
    }
}
