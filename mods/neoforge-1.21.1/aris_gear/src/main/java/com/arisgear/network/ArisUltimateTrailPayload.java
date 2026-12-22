package com.arisgear.network;

import com.arisgear.ArisGearMod;
import com.arisgear.client.ArisUltimateClientTrails;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/**
 * S2C sync payload for Aris's 1000m Turret-Sweeping Ground-Refracting Tier 3 Ultimate 『光！啊！』:
 * Streams live piecewise-linear beam waypoints, turret-aim window (`turretEndTick`),
 * swept historical ground-scar segments (`scars`) for persistent 60s irregular blue flowing ground,
 * sky-shot flag, player origin feet coordinates, and clean removal notices (never saved to world disk!).
 */
public record ArisUltimateTrailPayload(
        byte action,
        int beamId,
        int ownerEntityId,
        long createdTick,
        long lastActiveTick,
        long blastEndTick,
        long turretEndTick,
        boolean skyShot,
        boolean finished,
        float feetX,
        float feetY,
        float feetZ,
        List<Waypoint> waypoints,
        List<GroundScar> scars
) implements CustomPacketPayload {
    public static final byte ACTION_UPSERT = 0;
    public static final byte ACTION_REMOVE = 1;

    public record Waypoint(float x, float y, float z, long reachedTick, boolean nearGround) {
    }

    public record GroundScar(float x0, float y0, float z0, float x1, float y1, float z1, long bornTick) {
    }

    public static final Type<ArisUltimateTrailPayload> TYPE =
            new Type<>(ArisGearMod.id("ultimate_trail_sync"));

    public static final StreamCodec<ByteBuf, ArisUltimateTrailPayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public ArisUltimateTrailPayload decode(ByteBuf buf) {
            byte act = buf.readByte();
            int id = buf.readInt();
            if (act == ACTION_REMOVE) {
                return remove(id);
            }
            int ownerId = buf.readInt();
            long created = buf.readLong();
            long lastAct = buf.readLong();
            long blastEnd = buf.readLong();
            long turretEnd = buf.readLong();
            boolean sky = buf.readBoolean();
            boolean fin = buf.readBoolean();
            float fx = buf.readFloat();
            float fy = buf.readFloat();
            float fz = buf.readFloat();

            int count = Math.max(0, Math.min(512, buf.readInt()));
            List<Waypoint> pts = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                pts.add(new Waypoint(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readLong(), buf.readBoolean()));
            }

            int scarCount = Math.max(0, Math.min(128, buf.readInt()));
            List<GroundScar> scs = new ArrayList<>(scarCount);
            for (int i = 0; i < scarCount; i++) {
                scs.add(new GroundScar(
                        buf.readFloat(), buf.readFloat(), buf.readFloat(),
                        buf.readFloat(), buf.readFloat(), buf.readFloat(),
                        buf.readLong()
                ));
            }
            return new ArisUltimateTrailPayload(
                    act, id, ownerId, created, lastAct, blastEnd, turretEnd, sky, fin, fx, fy, fz, pts, scs
            );
        }

        @Override
        public void encode(ByteBuf buf, ArisUltimateTrailPayload p) {
            buf.writeByte(p.action);
            buf.writeInt(p.beamId);
            if (p.action == ACTION_REMOVE) {
                return;
            }
            buf.writeInt(p.ownerEntityId);
            buf.writeLong(p.createdTick);
            buf.writeLong(p.lastActiveTick);
            buf.writeLong(p.blastEndTick);
            buf.writeLong(p.turretEndTick);
            buf.writeBoolean(p.skyShot);
            buf.writeBoolean(p.finished);
            buf.writeFloat(p.feetX);
            buf.writeFloat(p.feetY);
            buf.writeFloat(p.feetZ);

            int count = Math.min(512, p.waypoints.size());
            buf.writeInt(count);
            for (int i = 0; i < count; i++) {
                Waypoint w = p.waypoints.get(i);
                buf.writeFloat(w.x);
                buf.writeFloat(w.y);
                buf.writeFloat(w.z);
                buf.writeLong(w.reachedTick);
                buf.writeBoolean(w.nearGround);
            }

            int scarCount = Math.min(128, p.scars.size());
            buf.writeInt(scarCount);
            for (int i = 0; i < scarCount; i++) {
                GroundScar s = p.scars.get(i);
                buf.writeFloat(s.x0);
                buf.writeFloat(s.y0);
                buf.writeFloat(s.z0);
                buf.writeFloat(s.x1);
                buf.writeFloat(s.y1);
                buf.writeFloat(s.z1);
                buf.writeLong(s.bornTick);
            }
        }
    };

    public static ArisUltimateTrailPayload remove(int beamId) {
        return new ArisUltimateTrailPayload(
                ACTION_REMOVE, beamId, -1, 0L, 0L, 0L, 0L, false, true, 0, 0, 0, List.of(), List.of()
        );
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handleClient(ArisUltimateTrailPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> ArisUltimateClientTrails.applyPayload(payload));
    }
}
