package com.castoricescythe.network;

import com.castoricescythe.CastoriceScytheMod;
import com.castoricescythe.core.CastoriceCombatEngine;
import com.castoricescythe.item.CastoriceScytheItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Delayed cut-launch sync packet carrying exact client combo step (0 = horizontal sweep, 1 = dragon claw slash)
 * so world-space 3D slash VFX spawns at the exact cut moment and NEVER desyncs from the 1P/3P blade!
 */
public record ScytheSwingPayload(boolean offHand, int comboStep) implements CustomPacketPayload {
    public static final Type<ScytheSwingPayload> TYPE =
            new Type<>(CastoriceScytheMod.id("scythe_swing"));

    public static final StreamCodec<ByteBuf, ScytheSwingPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, ScytheSwingPayload::offHand,
            ByteBufCodecs.VAR_INT, ScytheSwingPayload::comboStep,
            ScytheSwingPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(ScytheSwingPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player
                    && player.level() instanceof ServerLevel level) {
                InteractionHand hand = payload.offHand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                if (player.getItemInHand(hand).getItem() instanceof CastoriceScytheItem scythe) {
                    CastoriceCombatEngine.onNormalSwing(level, player, scythe.getScytheTier(), payload.comboStep());
                }
            }
        });
    }
}
