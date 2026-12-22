package com.modaoqianren.network;

import com.modaoqianren.client.renderer.ModaoBladeReconstructor;
import com.modaoqianren.core.ModaoClientState;
import com.modaoqianren.core.ModaoCombatEngine;
import com.modaoqianren.core.ModaoSwingState;
import com.modaoqianren.entity.ThousandBladesEntity;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetworking {
    private ModNetworking() {
    }

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");

        registrar.playToServer(
                LeftClickPrimePayload.TYPE,
                LeftClickPrimePayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer serverPlayer) {
                        switch (payload.action()) {
                            case LeftClickPrimePayload.ACTION_START -> ModaoCombatEngine.startUltimateKeyCharge(serverPlayer);
                            case LeftClickPrimePayload.ACTION_RELEASE -> ModaoCombatEngine.releaseUltimateKeyCharge(serverPlayer);
                            case LeftClickPrimePayload.ACTION_CANCEL -> ModaoCombatEngine.cancelUltimateKeyCharge(serverPlayer);
                            default -> {}
                        }
                    }
                })
        );

        registrar.playToServer(
                Stage2BurstPayload.TYPE,
                Stage2BurstPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer serverPlayer) {
                        ModaoCombatEngine.triggerStage2Burst(serverPlayer);
                    }
                })
        );

        registrar.playToClient(
                BladeStateSyncPayload.TYPE,
                BladeStateSyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    boolean wasActivelyShattered = ModaoClientState.isActivelyShattered(payload.playerId());
                    ModaoClientState.updatePlayerState(
                            payload.playerId(),
                            payload.bladeState(),
                            payload.activeMode(),
                            payload.phase(),
                            payload.swarmEntityId()
                    );
                    if (payload.bladeState() == ModaoClientState.STATE_SHATTERED) {
                        // Never start blade reassembly while any skill motion or flying shards are still active!
                        ModaoClientState.cancelReconstruction(payload.playerId());
                        if (payload.activeMode() == ThousandBladesEntity.MODE_STAGE3_ULTIMATE && payload.phase() == 0) {
                            ModaoSwingState.triggerSpecialAction(payload.playerId(), ModaoSwingState.ACTION_ULT_CAST, 0.65, 0.45);
                        }
                    } else if (payload.bladeState() == ModaoClientState.STATE_FULL && wasActivelyShattered) {
                        // All Stage 1 / Stage 2 / Stage 3 motions and flying shards have completely ended:
                        // now fly crystal shards back onto the held blade strictly ONE BY ONE!
                        ModaoClientState.startReconstruction(payload.playerId(), ModaoBladeReconstructor.TOTAL_DURATION_SEC);
                    }
                })
        );
    }
}
