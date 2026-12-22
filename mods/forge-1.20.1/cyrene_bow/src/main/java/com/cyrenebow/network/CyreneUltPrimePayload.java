package com.cyrenebow.network;

import com.cyrenebow.core.CyreneCombatEngine;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S payload for Cyrene Bow Tier 3 Ultimate 《诗的「◦」誓约的「∞」》 triggered via Mouse Side Button 5 (Hold -> Release).
 * Carries the exact client screen-center ground landing coordinate on release so server & preview match 1:1!
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record CyreneUltPrimePayload(
        byte action,
        boolean hasTarget,
        double targetX,
        double targetY,
        double targetZ
) {
    public static final byte ACTION_START = 0;
    public static final byte ACTION_RELEASE = 1;
    public static final byte ACTION_CANCEL = 2;

    public CyreneUltPrimePayload(byte action) {
        this(action, false, 0.0, 0.0, 0.0);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(action);
        buf.writeBoolean(hasTarget);
        if (hasTarget) {
            buf.writeDouble(targetX);
            buf.writeDouble(targetY);
            buf.writeDouble(targetZ);
        }
    }

    public static CyreneUltPrimePayload decode(FriendlyByteBuf buf) {
        byte act = buf.readByte();
        boolean hasT = buf.readBoolean();
        double tx = hasT ? buf.readDouble() : 0.0;
        double ty = hasT ? buf.readDouble() : 0.0;
        double tz = hasT ? buf.readDouble() : 0.0;
        return new CyreneUltPrimePayload(act, hasT, tx, ty, tz);
    }

    public static void handle(CyreneUltPrimePayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ServerPlayer sp = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (sp == null) {
                return;
            }
            switch (payload.action()) {
                case ACTION_START -> CyreneCombatEngine.startUltimateKeyCharge(sp);
                case ACTION_RELEASE -> {
                    Vec3 clientLanding = payload.hasTarget()
                            ? new Vec3(payload.targetX(), payload.targetY(), payload.targetZ())
                            : null;
                    CyreneCombatEngine.releaseUltimateKeyCharge(sp, clientLanding);
                }
                case ACTION_CANCEL -> CyreneCombatEngine.cancelUltimateKeyCharge(sp);
                default -> {
                }
            }
        });
        ctx.setPacketHandled(true);
    }
}
