package com.cyrenebow.network;

import com.cyrenebow.core.CyreneCombatEngine;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Sent when pressing Left-Click while holding Right-Click infinite charge on Cyrene's Bow.
 * Carries BOTH the live bow arrow-rest origin AND the exact screen-center crosshair world target point!
 * Forge 1.20.1 SimpleChannel port of the NeoForge 1.21.1 payload.
 */
public record TriggerStreamPayload(
        boolean perfect,
        boolean hasOrigin,
        double originX,
        double originY,
        double originZ,
        boolean hasAim,
        double aimX,
        double aimY,
        double aimZ
) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(perfect);
        buf.writeBoolean(hasOrigin);
        if (hasOrigin) {
            buf.writeDouble(originX);
            buf.writeDouble(originY);
            buf.writeDouble(originZ);
        }
        buf.writeBoolean(hasAim);
        if (hasAim) {
            buf.writeDouble(aimX);
            buf.writeDouble(aimY);
            buf.writeDouble(aimZ);
        }
    }

    public static TriggerStreamPayload decode(FriendlyByteBuf buf) {
        boolean perfect = buf.readBoolean();
        boolean hasOrigin = buf.readBoolean();
        double ox = hasOrigin ? buf.readDouble() : 0.0;
        double oy = hasOrigin ? buf.readDouble() : 0.0;
        double oz = hasOrigin ? buf.readDouble() : 0.0;
        boolean hasAim = buf.readBoolean();
        double ax = hasAim ? buf.readDouble() : 0.0;
        double ay = hasAim ? buf.readDouble() : 0.0;
        double az = hasAim ? buf.readDouble() : 0.0;
        return new TriggerStreamPayload(perfect, hasOrigin, ox, oy, oz, hasAim, ax, ay, az);
    }

    public static void handle(TriggerStreamPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ServerPlayer sp = ctx.getSender();
        ctx.enqueueWork(() -> {
            if (sp == null) {
                return;
            }
            Vec3 clientOrigin = payload.hasOrigin()
                    ? new Vec3(payload.originX(), payload.originY(), payload.originZ())
                    : null;
            Vec3 clientAim = payload.hasAim()
                    ? new Vec3(payload.aimX(), payload.aimY(), payload.aimZ())
                    : null;
            CyreneCombatEngine.fireIridescentStream(sp, payload.perfect(), clientOrigin, clientAim);
        });
        ctx.setPacketHandled(true);
    }
}
