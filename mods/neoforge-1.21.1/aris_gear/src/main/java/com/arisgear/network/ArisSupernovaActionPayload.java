package com.arisgear.network;

import com.arisgear.ArisGearMod;
import com.arisgear.combat.ArisSupernovaCombat;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * C2S action payload for 3-Tier Sword of Light: Supernova firing, Tier 2 RMB charge, and Tier 3 Mouse5 Ultimate.
 * Carries the exact client-rendered 3D weapon-tip muzzle coordinate so every beam erupts strictly from the barrel tip.
 */
public record ArisSupernovaActionPayload(
        byte action,
        byte handFlag,
        float muzzleX,
        float muzzleY,
        float muzzleZ,
        boolean hasMuzzle
) implements CustomPacketPayload {
    public static final byte ACTION_NORMAL_SHOT = 0;
    public static final byte ACTION_CHARGED_SHOT = 1;
    public static final byte ACTION_ULT_START = 2;
    public static final byte ACTION_ULT_RELEASE = 3;
    public static final byte ACTION_ULT_CANCEL = 4;
    public static final byte ACTION_T2_START = 5;
    public static final byte ACTION_T2_CANCEL = 6;

    public static final Type<ArisSupernovaActionPayload> TYPE =
            new Type<>(ArisGearMod.id("supernova_action"));

    public static final StreamCodec<ByteBuf, ArisSupernovaActionPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ArisSupernovaActionPayload decode(ByteBuf buf) {
            byte act = buf.readByte();
            byte hand = buf.readByte();
            boolean hasM = buf.readBoolean();
            float x = hasM ? buf.readFloat() : 0.0F;
            float y = hasM ? buf.readFloat() : 0.0F;
            float z = hasM ? buf.readFloat() : 0.0F;
            return new ArisSupernovaActionPayload(act, hand, x, y, z, hasM);
        }

        @Override
        public void encode(ByteBuf buf, ArisSupernovaActionPayload p) {
            buf.writeByte(p.action);
            buf.writeByte(p.handFlag);
            buf.writeBoolean(p.hasMuzzle);
            if (p.hasMuzzle) {
                buf.writeFloat(p.muzzleX);
                buf.writeFloat(p.muzzleY);
                buf.writeFloat(p.muzzleZ);
            }
        }
    };

    public static ArisSupernovaActionPayload of(byte action, InteractionHand hand, Vec3 muzzle) {
        byte hf = (byte) (hand == InteractionHand.OFF_HAND ? 1 : 0);
        if (muzzle == null) {
            return new ArisSupernovaActionPayload(action, hf, 0, 0, 0, false);
        }
        return new ArisSupernovaActionPayload(action, hf, (float) muzzle.x, (float) muzzle.y, (float) muzzle.z, true);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleServer(ArisSupernovaActionPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer sp)) {
                return;
            }
            InteractionHand hand = payload.handFlag == 1 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            Vec3 muzzle = payload.hasMuzzle ? new Vec3(payload.muzzleX, payload.muzzleY, payload.muzzleZ) : null;
            switch (payload.action) {
                case ACTION_NORMAL_SHOT -> ArisSupernovaCombat.fireNormalLaser(sp, hand, muzzle);
                case ACTION_CHARGED_SHOT -> ArisSupernovaCombat.fireChargedLaser(sp, hand, muzzle);
                case ACTION_ULT_START -> ArisSupernovaCombat.startUltimateCharge(sp);
                case ACTION_ULT_RELEASE -> ArisSupernovaCombat.releaseUltimate(sp, muzzle);
                case ACTION_ULT_CANCEL -> ArisSupernovaCombat.cancelUltimateCharge(sp);
                case ACTION_T2_START -> ArisSupernovaCombat.startTier2Charge(sp, hand);
                case ACTION_T2_CANCEL -> ArisSupernovaCombat.cancelTier2Charge(sp);
                default -> {}
            }
        });
    }
}
