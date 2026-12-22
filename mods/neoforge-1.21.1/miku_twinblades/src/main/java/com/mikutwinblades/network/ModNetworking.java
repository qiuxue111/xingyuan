package com.mikutwinblades.network;

import com.mikutwinblades.accessory.MikuAccessorySyncHandler;
import com.mikutwinblades.client.MikuTwinBladesClient;
import com.mikutwinblades.client.accessory.MikuAccessoryClientState;
import com.mikutwinblades.client.renderer.MikuDomainNoteSwarm;
import com.mikutwinblades.core.MikuTwinCombatEngine;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetworking {
    private ModNetworking() {
    }

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");

        registrar.playToServer(
                ThrowInputPayload.TYPE,
                ThrowInputPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer serverPlayer) {
                        MikuTwinCombatEngine.onThrowInput(serverPlayer, payload.held());
                    }
                })
        );

        registrar.playToServer(
                MeleeSlashPayload.TYPE,
                MeleeSlashPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer serverPlayer) {
                        MikuTwinCombatEngine.onMeleeSlashInput(serverPlayer, payload.held());
                    }
                })
        );

        registrar.playToServer(
                ReleaseWaveBeamPayload.TYPE,
                ReleaseWaveBeamPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer serverPlayer) {
                        MikuTwinCombatEngine.onReleaseWaveBeam(serverPlayer);
                    }
                })
        );

        registrar.playToServer(
                CastSoundDomainPayload.TYPE,
                CastSoundDomainPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer serverPlayer) {
                        MikuTwinCombatEngine.onCastSoundDomain(serverPlayer, payload.hasLrc(), payload.songDurationTicks());
                    }
                })
        );

        registrar.playToServer(
                SyncSoundDomainPayload.TYPE,
                SyncSoundDomainPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer serverPlayer) {
                        MikuTwinCombatEngine.onSyncSoundDomain(serverPlayer, payload.remainingTicks(), payload.hasLrc(), payload.endNow());
                    }
                })
        );

        registrar.playToServer(
                LyricStrikePayload.TYPE,
                LyricStrikePayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer serverPlayer) {
                        MikuTwinCombatEngine.onLyricStrike(serverPlayer, payload.lyricText(), payload.revealTicks());
                    }
                })
        );

        registrar.playToServer(
                MusicTempoSyncPayload.TYPE,
                MusicTempoSyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer serverPlayer) {
                        MikuTwinCombatEngine.onMusicTempoSync(
                                serverPlayer,
                                payload.speedMultiplier(),
                                payload.effectiveBpm(),
                                payload.liveEnergy(),
                                payload.playing()
                        );
                    }
                })
        );

        registrar.playToServer(
                OpenAccessoryScreenPayload.TYPE,
                OpenAccessoryScreenPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer serverPlayer) {
                        MikuAccessorySyncHandler.openMenuFor(serverPlayer);
                    }
                })
        );

        registrar.playToServer(
                ToggleWeaponFormPayload.TYPE,
                ToggleWeaponFormPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer serverPlayer) {
                        MikuTwinCombatEngine.onToggleWeaponForm(serverPlayer, payload.preferAccessory());
                    }
                })
        );

        registrar.playToClient(
                TwinStateSyncPayload.TYPE,
                TwinStateSyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> MikuTwinBladesClient.onTwinStateSynced(
                        payload.playerId(),
                        payload.rightPhase(),
                        payload.leftPhase(),
                        payload.rightSeq(),
                        payload.leftSeq(),
                        payload.weaponForm(),
                        payload.tempoSpeed()
                ))
        );

        registrar.playToClient(
                SoundDomainCuePayload.TYPE,
                SoundDomainCuePayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() ->
                        MikuTwinBladesClient.onSoundDomainStarted(payload.domainEntityId(), payload.durationTicks()))
        );

        registrar.playToClient(
                DomainNoteSpawnPayload.TYPE,
                DomainNoteSpawnPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> MikuDomainNoteSwarm.spawn(
                        payload.domainId(),
                        payload.x(), payload.y(), payload.z(),
                        payload.targetEntityId(),
                        payload.variant(),
                        payload.colorIdx(),
                        payload.lifeTicks()
                ))
        );

        registrar.playToClient(
                SyncAccessoryVisualPayload.TYPE,
                SyncAccessoryVisualPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> MikuAccessoryClientState.applySync(
                        payload.playerId(),
                        payload.twinTailsActive(),
                        payload.tier(),
                        payload.weaponForm(),
                        payload.rightFloatAirborne(),
                        payload.leftFloatAirborne()
                ))
        );
    }
}
