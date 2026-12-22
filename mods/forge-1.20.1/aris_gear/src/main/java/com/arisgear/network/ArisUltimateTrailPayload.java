package com.arisgear.network;

import com.arisgear.client.ArisClientPacketHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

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
) {
    public static final byte ACTION_UPSERT = 0;
    public static final byte ACTION_REMOVE = 1;

    public record Waypoint(float x, float y, float z, long reachedTick, boolean nearGround) {
    }

    public record GroundScar(float x0, float y0, float z0, float x1, float y1, float z1, long bornTick) {
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(action);
        buf.writeInt(beamId);
        if (action == ACTION_REMOVE) {
            return;
        }
        buf.writeInt(ownerEntityId);
        buf.writeLong(createdTick);
        buf.writeLong(lastActiveTick);
        buf.writeLong(blastEndTick);
        buf.writeLong(turretEndTick);
        buf.writeBoolean(skyShot);
        buf.writeBoolean(finished);
        buf.writeFloat(feetX);
        buf.writeFloat(feetY);
        buf.writeFloat(feetZ);

        int count = Math.min(512, waypoints.size());
        buf.writeInt(count);
        for (int i = 0; i < count; i++) {
            Waypoint w = waypoints.get(i);
            buf.writeFloat(w.x);
            buf.writeFloat(w.y);
            buf.writeFloat(w.z);
            buf.writeLong(w.reachedTick);
            buf.writeBoolean(w.nearGround);
        }

        int scarCount = Math.min(128, scars.size());
        buf.writeInt(scarCount);
        for (int i = 0; i < scarCount; i++) {
            GroundScar s = scars.get(i);
            buf.writeFloat(s.x0);
            buf.writeFloat(s.y0);
            buf.writeFloat(s.z0);
            buf.writeFloat(s.x1);
            buf.writeFloat(s.y1);
            buf.writeFloat(s.z1);
            buf.writeLong(s.bornTick);
        }
    }

    public static ArisUltimateTrailPayload decode(FriendlyByteBuf buf) {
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

    public static ArisUltimateTrailPayload remove(int beamId) {
        return new ArisUltimateTrailPayload(
                ACTION_REMOVE, beamId, -1, 0L, 0L, 0L, 0L, false, true, 0, 0, 0, List.of(), List.of()
        );
    }

    public static void handle(ArisUltimateTrailPayload payload, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ctx.enqueueWork(() -> ArisClientPacketHandler.handleUltimateTrail(payload));
        }
        ctx.setPacketHandled(true);
    }
}
