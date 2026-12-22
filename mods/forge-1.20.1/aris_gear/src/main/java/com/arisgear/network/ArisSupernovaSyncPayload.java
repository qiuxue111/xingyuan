package com.arisgear.network;

import com.arisgear.client.ArisClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C sync payload broadcasting Sword of Light: Supernova firing-lock invincible blue laser barrier
 * and remote Tier 2 / Tier 3 muzzle charging visuals to all tracking players & self.
 */
public record ArisSupernovaSyncPayload(
        int entityId,
        int barrierRemainingTicks,
        int barrierMaxTicks,
        byte barrierMode,
        byte chargeTier,
        int t2UltActiveRem,
        int t2UltRechargeRem,
        int t3UltActiveRem,
        int t3UltRechargeRem
) {
    public void encode(FriendlyByteBuf buf) {
        buf.writeInt(entityId);
        buf.writeInt(barrierRemainingTicks);
        buf.writeInt(barrierMaxTicks);
        buf.writeByte(barrierMode);
        buf.writeByte(chargeTier);
        buf.writeInt(t2UltActiveRem);
        buf.writeInt(t2UltRechargeRem);
        buf.writeInt(t3UltActiveRem);
        buf.writeInt(t3UltRechargeRem);
    }

    public static ArisSupernovaSyncPayload decode(FriendlyByteBuf buf) {
        int eid = buf.readInt();
        int rem = buf.readInt();
        int max = buf.readInt();
        byte mode = buf.readByte();
        byte charge = buf.readByte();
        int t2Act = buf.readInt();
        int t2Rec = buf.readInt();
        int t3Act = buf.readInt();
        int t3Rec = buf.readInt();
        return new ArisSupernovaSyncPayload(eid, rem, max, mode, charge, t2Act, t2Rec, t3Act, t3Rec);
    }

    public static void handle(ArisSupernovaSyncPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ctx.enqueueWork(() -> ArisClientPacketHandler.handleSupernovaSync(payload));
        }
        ctx.setPacketHandled(true);
    }
}
