package com.cyrenebow.network;

import com.cyrenebow.core.CyreneCombatEngine;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Lightweight C2S crosshair aim-point sync while holding/drawing Cyrene's Bow so server-side arrows,
 * quick star-arcs, and streams converge cleanly onto the exact screen-center crosshair `+` in 1st-person,
 * Vanilla 3rd-person, and ShoulderSurfing!
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record CyreneAimSyncPayload(double aimX, double aimY, double aimZ) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeDouble(aimX);
        buf.writeDouble(aimY);
        buf.writeDouble(aimZ);
    }

    public static CyreneAimSyncPayload decode(FriendlyByteBuf buf) {
        return new CyreneAimSyncPayload(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(CyreneAimSyncPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ServerPlayer sp = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (sp != null) {
                CyreneCombatEngine.updateClientAimTarget(sp, new Vec3(payload.aimX(), payload.aimY(), payload.aimZ()));
            }
        });
        ctx.setPacketHandled(true);
    }
}
