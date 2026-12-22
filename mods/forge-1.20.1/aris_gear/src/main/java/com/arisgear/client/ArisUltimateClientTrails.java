package com.arisgear.client;

import com.arisgear.combat.ArisUltimateBeamManager;
import com.arisgear.network.ArisUltimateTrailPayload;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure common-bytecode-safe client state store for Aris's 1,000m Turret-Sweeping Tier 3 Ultimate 『光！啊！』
 * beams & 1-minute irregular blue flowing ground trails (including swept historical ground scars!).
 * Holds in-memory synced trails only (cleared immediately on server disconnect / world exit).
 */
public final class ArisUltimateClientTrails {
    public static final class ClientTrail {
        public final int beamId;
        public final int ownerEntityId;
        public final long createdTick;
        public final long turretEndTick;
        public volatile long lastActiveTick;
        public volatile long blastEndTick;
        public volatile boolean skyShot;
        public volatile boolean finished;
        public final Vec3 feetOrigin;
        public volatile List<ArisUltimateTrailPayload.Waypoint> waypoints;
        public volatile List<ArisUltimateTrailPayload.GroundScar> scars;
        public volatile int version;

        ClientTrail(ArisUltimateTrailPayload p) {
            this.beamId = p.beamId();
            this.ownerEntityId = p.ownerEntityId();
            this.createdTick = p.createdTick();
            this.turretEndTick = p.turretEndTick();
            this.lastActiveTick = p.lastActiveTick();
            this.blastEndTick = p.blastEndTick();
            this.skyShot = p.skyShot();
            this.finished = p.finished();
            this.feetOrigin = new Vec3(p.feetX(), p.feetY(), p.feetZ());
            this.waypoints = List.copyOf(p.waypoints());
            this.scars = List.copyOf(p.scars());
            this.version = 1;
        }

        void updateFrom(ArisUltimateTrailPayload p) {
            this.lastActiveTick = p.lastActiveTick();
            this.blastEndTick = p.blastEndTick();
            this.skyShot = p.skyShot();
            this.finished = p.finished();
            this.waypoints = List.copyOf(p.waypoints());
            this.scars = List.copyOf(p.scars());
            this.version++;
        }
    }

    public record EclipseReading(float age, float strength, float shake) {
    }

    private static final Map<Integer, ClientTrail> TRAILS = new ConcurrentHashMap<>();

    private ArisUltimateClientTrails() {
    }

    public static void applyPayload(ArisUltimateTrailPayload payload) {
        if (payload == null) {
            return;
        }
        if (payload.action() == ArisUltimateTrailPayload.ACTION_REMOVE) {
            TRAILS.remove(payload.beamId());
            return;
        }
        TRAILS.compute(payload.beamId(), (id, existing) -> {
            if (existing == null) {
                return new ClientTrail(payload);
            }
            existing.updateFrom(payload);
            return existing;
        });
    }

    public static Collection<ClientTrail> getAll() {
        return TRAILS.values();
    }

    public static boolean isEmpty() {
        return TRAILS.isEmpty();
    }

    public static void remove(int beamId) {
        TRAILS.remove(beamId);
    }

    public static void clear() {
        TRAILS.clear();
    }

    /**
     * Samples the strongest active eclipse sky-darkening & heavy cannon recoil tremor from any 1,000m Ultimate beam
     * currently blasting within the player's dynamic render distance.
     */
    public static EclipseReading sampleEclipse(Vec3 camPos, float activeRenderDist, long gameTime, float partialTick) {
        if (TRAILS.isEmpty()) {
            return null;
        }
        float nowF = gameTime + partialTick;
        float bestStrength = 0.0F;
        float bestShake = 0.0F;
        float bestAge = 0.0F;
        float maxDistSq = (activeRenderDist + 48.0F) * (activeRenderDist + 48.0F);

        for (ClientTrail trail : TRAILS.values()) {
            if (nowF > trail.blastEndTick + 2.0F) {
                continue;
            }
            List<ArisUltimateTrailPayload.Waypoint> pts = trail.waypoints;
            if (pts.size() < 2) {
                continue;
            }

            double minDistSq = Double.POSITIVE_INFINITY;
            float activeSegAge = Float.POSITIVE_INFINITY;
            float activeSegLife = ArisUltimateBeamManager.INITIAL_BLAST_TICKS;
            boolean inTurret = nowF <= trail.turretEndTick;

            for (int i = 0; i < pts.size() - 1; i++) {
                var a = pts.get(i);
                var b = pts.get(i + 1);
                float segLife = inTurret
                        ? Math.max(20.0F, trail.blastEndTick - trail.createdTick)
                        : ((b.reachedTick() <= trail.turretEndTick + 2L)
                                ? Math.max(24.0F, trail.blastEndTick - trail.createdTick)
                                : ArisUltimateBeamManager.RESUME_BLAST_TICKS);
                float segAge = inTurret ? Math.max(0.0F, nowF - trail.createdTick)
                        : ((b.reachedTick() <= trail.turretEndTick + 2L) ? Math.max(0.0F, nowF - trail.createdTick) : (nowF - b.reachedTick()));
                if (segAge < -1.0F || segAge > segLife) {
                    continue;
                }
                double dSq = distSqPointToSegment(camPos.x, camPos.y, camPos.z, a.x(), a.y(), a.z(), b.x(), b.y(), b.z());
                if (dSq < minDistSq) {
                    minDistSq = dSq;
                    activeSegAge = Math.max(0.0F, segAge);
                    activeSegLife = segLife;
                }
            }

            if (minDistSq > maxDistSq || !Float.isFinite(activeSegAge)) {
                continue;
            }

            float dist = (float) Math.sqrt(minDistSq);
            float falloffStart = Math.max(70.0F, activeRenderDist * 0.62F);
            float falloffSpan = Math.max(60.0F, activeRenderDist * 0.45F);
            float distFalloff = 1.0F - Mth.clamp((dist - falloffStart) / falloffSpan, 0.0F, 1.0F);
            if (distFalloff <= 0.02F) {
                continue;
            }

            float fadeIn = Mth.clamp(activeSegAge / 5.0F, 0.0F, 1.0F);
            float fadeTail = Math.min(20.0F, activeSegLife * 0.30F);
            float fadeOut = activeSegAge < (activeSegLife - fadeTail)
                    ? 1.0F
                    : Mth.clamp(1.0F - (activeSegAge - (activeSegLife - fadeTail)) / fadeTail, 0.0F, 1.0F);
            float strength = fadeIn * fadeOut * fadeOut * distFalloff;

            float shake = 0.0F;
            if (activeSegAge <= 20.0F) {
                float dt = activeSegAge / 20.0F;
                shake = (1.0F - dt) * (1.0F - dt) * distFalloff;
            }

            if (strength > bestStrength) {
                bestStrength = strength;
                bestAge = activeSegAge;
            }
            bestShake = Math.max(bestShake, shake);
        }

        return bestStrength > 0.015F ? new EclipseReading(bestAge, bestStrength, bestShake) : null;
    }

    public static double distSqPointToSegment(
            double px, double py, double pz,
            double ax, double ay, double az,
            double bx, double by, double bz
    ) {
        double abx = bx - ax, aby = by - ay, abz = bz - az;
        double apx = px - ax, apy = py - ay, apz = pz - az;
        double lenSq = abx * abx + aby * aby + abz * abz;
        double t = lenSq > 1.0E-6 ? Mth.clamp((apx * abx + apy * aby + apz * abz) / lenSq, 0.0, 1.0) : 0.0;
        double cx = ax + abx * t - px;
        double cy = ay + aby * t - py;
        double cz = az + abz * t - pz;
        return cx * cx + cy * cy + cz * cz;
    }
}
