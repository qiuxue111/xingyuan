package com.arisgear.network;

import com.arisgear.ArisGearMod;
import com.arisgear.client.ArisSupernovaClientState;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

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
) implements CustomPacketPayload {
    public static final Type<ArisSupernovaSyncPayload> TYPE =
            new Type<>(ArisGearMod.id("supernova_sync"));

    public static final StreamCodec<ByteBuf, ArisSupernovaSyncPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ArisSupernovaSyncPayload decode(ByteBuf buf) {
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

        @Override
        public void encode(ByteBuf buf, ArisSupernovaSyncPayload p) {
            buf.writeInt(p.entityId);
            buf.writeInt(p.barrierRemainingTicks);
            buf.writeInt(p.barrierMaxTicks);
            buf.writeByte(p.barrierMode);
            buf.writeByte(p.chargeTier);
            buf.writeInt(p.t2UltActiveRem);
            buf.writeInt(p.t2UltRechargeRem);
            buf.writeInt(p.t3UltActiveRem);
            buf.writeInt(p.t3UltRechargeRem);
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(ArisSupernovaSyncPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ArisSupernovaClientState.applyServerSync(
                payload.entityId,
                payload.barrierRemainingTicks,
                payload.barrierMaxTicks,
                payload.barrierMode,
                payload.chargeTier,
                payload.t2UltActiveRem,
                payload.t2UltRechargeRem,
                payload.t3UltActiveRem,
                payload.t3UltRechargeRem
        ));
    }
}
