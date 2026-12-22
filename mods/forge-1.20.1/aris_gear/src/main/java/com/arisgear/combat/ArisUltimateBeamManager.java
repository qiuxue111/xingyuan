package com.arisgear.combat;

import com.arisgear.network.ArisUltimateTrailPayload;
import com.arisgear.network.ArisNetworking;
import com.arisgear.util.ArisTerrainSurface;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.event.TickEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Server-authoritative 1000-block Stationary-Turret Sweeping & Ground-Refracting Tier 3 Ultimate 『光！啊！』 Engine:
 * - Stationary Turret Aiming (`now <= turretEndTick`, 72 ticks = 3.6s):
 *   While rooted inside the invincible Blue Laser Barrier, the fired colossal laser rotates continuously to follow
 *   the player's live camera look direction, dynamically refracting over terrain, stopping at mountains/trees,
 *   sweeping piercing damage across all enemies in its path, and scorching persistent 60s irregular blue flowing
 *   ground scars across every terrain strip the laser drags over!
 * - Maximum range: 1,000 blocks!
 * - Rule ① (Downward / Level shot): Descends straight to ground -> refracts horizontally along terrain ->
 *   naturally elevates smoothly over 1–2 block height rises -> stops cleanly on mountains (>= 3 blocks cliff or slope)
 *   or tree trunks (`BlockTags.LOGS`)!
 * - Rule ② (Upward shot, look.y >= 0.04): Fires straight along the player's upward aim angle up to 1,000 blocks!
 * - Lazy Chunk Continuation: Never force-loads unloaded chunks! Once turret aim finishes, if the final beam paused
 *   at an unloaded chunk frontier, approaching it automatically resumes advancing up to 1,000 blocks!
 * - 1-Minute (1200 ticks) Timeout & World-Exit Cleanup: Automatically removes after 60s of inactivity and clears
 *   100% cleanly on world exit (never saved to disk!).
 */
public final class ArisUltimateBeamManager {
    public static final double MAX_RANGE = 1000.0;
    public static final int TRAIL_FADE_DELAY_TICKS = 20;  // Starts fading 1s after Ultimate finishes!
    public static final int TRAIL_POST_ULT_TICKS = 300;   // Completely dissipates 15s after Ultimate finishes!
    public static final int TRAIL_LIFETIME_TICKS = TRAIL_POST_ULT_TICKS;
    public static final int INITIAL_BLAST_TICKS = 88;
    public static final int RESUME_BLAST_TICKS = 48;

    private static final double BEAM_HOVER_ABOVE_GROUND = 1.65;
    private static final double NEAR_GROUND_MAX_HEIGHT = 18.0; // Any straight/level/upward beam skimming <=18m above terrain turns ground to flowing light!
    private static final double SMALL_STEP_CLIMB_MAX = 2.65;   // 1~2 blocks smoothly elevate beam!
    private static final double MOUNTAIN_CLIFF_STOP = 2.85;    // >= 3 blocks sharp cliff or sustained mountain slope stops beam!
    private static final double BEAM_DAMAGE_RADIUS = 8.5;      // Matches full 17m colossal beam width identically in mid-air & on ground!
    private static final int MAX_SWEPT_SCARS = 96;

    private static final AtomicInteger NEXT_BEAM_ID = new AtomicInteger(1);
    private static final Map<Integer, ActiveBeam> ACTIVE_BEAMS = new ConcurrentHashMap<>();

    private static final DustParticleOptions CYAN_SPARK = new DustParticleOptions(new Vector3f(0.22F, 0.92F, 1.00F), 1.45F);
    private static final DustParticleOptions WHITE_SPARK = new DustParticleOptions(new Vector3f(0.96F, 0.99F, 1.00F), 1.15F);

    private static final class ActiveBeam {
        final int beamId;
        final ResourceKey<Level> dimension;
        final UUID ownerUuid;
        final int ownerEntityId;
        final long createdTick;
        final long turretEndTick;
        long lastActiveTick;
        long blastEndTick;
        long lastPulseDamageTick;
        long lastTurretSyncTick;
        long lastScarCommitTick;
        long lastImpactSoundTick;

        boolean skyShot;
        boolean refractedOnGround;
        boolean finished;
        boolean finalScarCommitted;
        double traveledDist;
        double currentGroundY;
        double climbAccum;
        int flatStepsSinceClimb;
        Vec3 horizDir;
        Vec3 currentDir;
        Vec3 frontierPos;
        Vec3 lastTurretDir;
        Vec3 lastScarDir;
        final Vec3 playerFeetOrigin;

        final List<ArisUltimateTrailPayload.Waypoint> waypoints = new ArrayList<>(32);
        final List<ArisUltimateTrailPayload.GroundScar> scars = new ArrayList<>(32);

        ActiveBeam(
                int beamId, ResourceKey<Level> dimension, ServerPlayer owner,
                long now, Vec3 muzzle, Vec3 aimDir, Vec3 playerFeetOrigin
        ) {
            this.beamId = beamId;
            this.dimension = dimension;
            this.ownerUuid = owner.getUUID();
            this.ownerEntityId = owner.getId();
            this.createdTick = now;
            this.turretEndTick = now + ArisSupernovaCombat.BARRIER_TICKS_ULTIMATE;
            this.lastActiveTick = now;
            this.blastEndTick = this.turretEndTick + 16L;
            this.lastPulseDamageTick = now;
            this.lastTurretSyncTick = now;
            this.lastScarCommitTick = now;
            this.lastImpactSoundTick = now - 20L;
            this.playerFeetOrigin = playerFeetOrigin;
            resetRayFrom(owner, muzzle, aimDir, now);
            this.lastScarDir = this.lastTurretDir;
        }

        void resetRayFrom(ServerPlayer owner, Vec3 muzzle, Vec3 aimDir, long now) {
            Vec3 norm = aimDir.lengthSqr() > 1.0E-6 ? aimDir.normalize() : Vec3.directionFromRotation(owner.getXRot(), owner.getYRot()).normalize();
            this.skyShot = norm.y >= 0.04;
            this.refractedOnGround = false;
            this.finished = false;
            this.traveledDist = 0.0;
            this.climbAccum = 0.0;
            this.flatStepsSinceClimb = 0;
            this.currentDir = norm;
            this.lastTurretDir = norm;
            Vec3 hd = new Vec3(norm.x, 0.0, norm.z);
            this.horizDir = hd.lengthSqr() > 1.0E-5 ? hd.normalize() : Vec3.directionFromRotation(0.0F, owner.getYRot()).normalize();
            this.frontierPos = muzzle;
            this.currentGroundY = this.playerFeetOrigin.y;
            this.waypoints.clear();

            boolean startNearGround = (muzzle.y - this.playerFeetOrigin.y <= NEAR_GROUND_MAX_HEIGHT);
            this.waypoints.add(new ArisUltimateTrailPayload.Waypoint(
                    (float) muzzle.x, (float) muzzle.y, (float) muzzle.z, now, startNearGround
            ));
        }

        void commitGroundScarsFromCurrentWaypoints(long now) {
            if (this.waypoints.size() < 2) {
                return;
            }
            // Coalesce consecutive near-ground waypoints (INCLUDING straight airborne/level/slight-upward beams skimming near terrain!)
            ArisUltimateTrailPayload.Waypoint runStart = null;
            ArisUltimateTrailPayload.Waypoint runEnd = null;
            for (int i = 0; i < this.waypoints.size() - 1; i++) {
                var a = this.waypoints.get(i);
                var b = this.waypoints.get(i + 1);
                if (!a.nearGround() || !b.nearGround()) {
                    if (runStart != null && runEnd != null) {
                        addScarSegment(runStart, runEnd, now);
                        runStart = null;
                        runEnd = null;
                    }
                    continue;
                }
                if (runStart == null) {
                    runStart = a;
                    runEnd = b;
                } else {
                    double dx = b.x() - runStart.x();
                    double dz = b.z() - runStart.z();
                    if (dx * dx + dz * dz <= 26.0 * 26.0 && Math.abs(b.y() - runStart.y()) <= 6.5) {
                        runEnd = b;
                    } else {
                        addScarSegment(runStart, runEnd, now);
                        runStart = a;
                        runEnd = b;
                    }
                }
            }
            if (runStart != null && runEnd != null) {
                addScarSegment(runStart, runEnd, now);
            }
        }

        private void addScarSegment(ArisUltimateTrailPayload.Waypoint a, ArisUltimateTrailPayload.Waypoint b, long now) {
            double dx = b.x() - a.x();
            double dz = b.z() - a.z();
            if (dx * dx + dz * dz < 1.5) {
                return;
            }
            if (this.scars.size() >= MAX_SWEPT_SCARS) {
                this.scars.remove(0);
            }
            this.scars.add(new ArisUltimateTrailPayload.GroundScar(
                    a.x(), a.y(), a.z(), b.x(), b.y(), b.z(), now
            ));
        }

        void pushWaypoint(Vec3 pos, long now, boolean nearGround, boolean force) {
            if (!force && waypoints.size() >= 2) {
                ArisUltimateTrailPayload.Waypoint last = waypoints.get(waypoints.size() - 1);
                ArisUltimateTrailPayload.Waypoint prev = waypoints.get(waypoints.size() - 2);
                Vec3 p0 = new Vec3(prev.x(), prev.y(), prev.z());
                Vec3 p1 = new Vec3(last.x(), last.y(), last.z());
                Vec3 segOld = p1.subtract(p0);
                Vec3 segNew = pos.subtract(p1);
                double l0 = segOld.length();
                double l1 = segNew.length();
                if (l0 > 1.0E-4 && l1 > 1.0E-4 && last.nearGround() == nearGround && last.reachedTick() == now) {
                    double dot = segOld.scale(1.0 / l0).dot(segNew.scale(1.0 / l1));
                    if (dot > 0.9985 && Math.abs(pos.y - last.y()) < 0.20) {
                        waypoints.set(waypoints.size() - 1, new ArisUltimateTrailPayload.Waypoint(
                                (float) pos.x, (float) pos.y, (float) pos.z, now, nearGround
                        ));
                        return;
                    }
                }
            }
            if (waypoints.size() < 480) {
                waypoints.add(new ArisUltimateTrailPayload.Waypoint(
                        (float) pos.x, (float) pos.y, (float) pos.z, now, nearGround
                ));
            } else {
                waypoints.set(waypoints.size() - 1, new ArisUltimateTrailPayload.Waypoint(
                        (float) pos.x, (float) pos.y, (float) pos.z, now, nearGround
                ));
            }
        }

        ArisUltimateTrailPayload toPayload() {
            return new ArisUltimateTrailPayload(
                    ArisUltimateTrailPayload.ACTION_UPSERT,
                    beamId, ownerEntityId, createdTick, lastActiveTick, blastEndTick, turretEndTick,
                    skyShot, finished,
                    (float) playerFeetOrigin.x, (float) playerFeetOrigin.y, (float) playerFeetOrigin.z,
                    new ArrayList<>(waypoints),
                    new ArrayList<>(scars)
            );
        }
    }

    private ArisUltimateBeamManager() {
    }

    /**
     * Launches a 1000m Stationary-Turret Sweeping Tier 3 Ultimate 『光！啊！』 laser from the exact held weapon muzzle tip!
     */
    public static void launchUltimate(ServerLevel level, ServerPlayer owner, Vec3 muzzle, Vec3 aimDir) {
        long now = level.getGameTime();
        double feetGroundY = ArisTerrainSurface.findGroundBelow(level, owner.getX(), owner.getY() + 0.5, owner.getZ(), 192);
        Vec3 feetOrigin = new Vec3(owner.getX(), feetGroundY, owner.getZ());

        ActiveBeam beam = new ActiveBeam(
                NEXT_BEAM_ID.getAndIncrement(), level.dimension(), owner, now, muzzle, aimDir, feetOrigin
        );

        int prevCount = beam.waypoints.size();
        advanceBeam(level, beam, MAX_RANGE, now, true, true);
        if (beam.waypoints.size() == prevCount) {
            Vec3 fallback = muzzle.add(aimDir.scale(8.0));
            BlockPos.MutableBlockPos fbCur = new BlockPos.MutableBlockPos();
            BlockPos.MutableBlockPos fbAbv = new BlockPos.MutableBlockPos();
            beam.pushWaypoint(fallback, now, isNearGround(level, fallback, fbCur, fbAbv), true);
        }

        ACTIVE_BEAMS.put(beam.beamId, beam);
        broadcastToDimension(level, beam.toPayload());
    }

    /**
     * Advances the laser beam step-by-step through loaded chunks:
     * - Sky shot (`aimDir.y >= 0.04`): straight line along aim angle up to 1000m.
     * - Downward/level shot: straight to ground -> refracts horizontally along terrain -> climbs 1-2 block steps naturally ->
     *   stops cleanly on mountain cliffs/slopes (>= 3 blocks) or tree trunks (`BlockTags.LOGS`) -> pauses cleanly at unloaded chunks!
     */
    private static boolean advanceBeam(
            ServerLevel level, ActiveBeam beam, double stepBudget, long now, boolean initialBurst, boolean dealImmediateDamage
    ) {
        if (beam.finished) {
            return false;
        }
        double startTraveled = beam.traveledDist;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
        int maxSteps = Math.max(1, (int) Math.ceil(stepBudget));
        boolean advancedAny = false;

        for (int step = 0; step < maxSteps; step++) {
            if (beam.traveledDist >= MAX_RANGE) {
                beam.pushWaypoint(beam.frontierPos, now, isNearGround(level, beam.frontierPos, cursor, above), true);
                beam.finished = true;
                break;
            }

            Vec3 next = beam.frontierPos.add(beam.currentDir);
            int bx = Mth.floor(next.x);
            int bz = Mth.floor(next.z);

            // Check loaded chunk frontier (NEVER force-load unloaded chunks!):
            // Exceeding currently loaded chunks immediately terminates ("kills") the beam at the frontier;
            // if the player's loaded/render distance covers 1,000m at once, it still shoots the full 1,000m!
            boolean chunkLoaded = level.hasChunk(bx >> 4, bz >> 4);
            if (!chunkLoaded) {
                beam.pushWaypoint(beam.frontierPos, now, isNearGround(level, beam.frontierPos, cursor, above), true);
                beam.finished = true;
                advancedAny = true;
                break;
            }

            // Case ②: Upward / Straight Sky Shot — fires straight along player's aim angle!
            // Even without touching ground, any portion passing within NEAR_GROUND_MAX_HEIGHT (18m) of terrain marks nearGround=true
            // so the ground directly underneath turns into irregular blue flowing tech-scan light!
            if (beam.skyShot) {
                int by = Mth.floor(next.y);
                boolean nearG = isNearGround(level, next, cursor, above);
                if (by >= level.getMinBuildHeight() && by < level.getMaxBuildHeight()) {
                    cursor.set(bx, by, bz);
                    BlockState st = level.getBlockState(cursor);
                    boolean solidHit = !st.isAir()
                            && st.getFluidState().isEmpty()
                            && !ArisTerrainSurface.isFoliageOrPlant(st)
                            && !st.getCollisionShape(level, cursor).isEmpty();
                    if (solidHit) {
                        beam.frontierPos = next;
                        beam.traveledDist += 1.0;
                        beam.pushWaypoint(next, now, nearG, true);
                        beam.finished = true;
                        advancedAny = true;
                        spawnImpactBurst(level, beam, next, now);
                        break;
                    }
                }
                boolean stateFlip = !beam.waypoints.isEmpty()
                        && beam.waypoints.get(beam.waypoints.size() - 1).nearGround() != nearG;
                if (stateFlip) {
                    // Close previous ground-skimming / sky span cleanly at boundary before flipping state!
                    beam.pushWaypoint(beam.frontierPos, now, beam.waypoints.get(beam.waypoints.size() - 1).nearGround(), true);
                }
                beam.frontierPos = next;
                beam.traveledDist += 1.0;
                beam.pushWaypoint(next, now, nearG, stateFlip);
                advancedAny = true;
                continue;
            }

            // Case ① Phase 1: Air descent / straight level segment prior to ground refraction
            if (!beam.refractedOnGround) {
                int by = Mth.floor(next.y);
                if (ArisTerrainSurface.hasTreeTrunkInColumn(level, bx, bz, by - 1, by + 1, cursor)) {
                    beam.frontierPos = next;
                    beam.traveledDist += 1.0;
                    beam.pushWaypoint(next, now, isNearGround(level, next, cursor, above), true);
                    beam.finished = true;
                    advancedAny = true;
                    spawnImpactBurst(level, beam, next, now);
                    break;
                }

                float surfY = ArisTerrainSurface.sampleSurfaceAround(level, bx, bz, by, 12, 22, cursor, above);
                boolean touchedGround = !Float.isNaN(surfY) && next.y <= surfY + BEAM_HOVER_ABOVE_GROUND;

                if (touchedGround) {
                    int ax = Mth.floor(next.x + beam.horizDir.x * 1.5);
                    int az = Mth.floor(next.z + beam.horizDir.z * 1.5);
                    float aheadSurf = ArisTerrainSurface.sampleSurfaceAround(level, ax, az, Mth.floor(surfY), 10, 6, cursor, above);
                    boolean hitMountainFace = !Float.isNaN(aheadSurf) && (aheadSurf - surfY) >= MOUNTAIN_CLIFF_STOP;

                    // Keep smooth height when firing level from hand-carried hip height (no sudden jump at step 1!)
                    double hoverY = (beam.currentDir.y > -0.025 && beam.traveledDist < 5.0)
                            ? Math.max(next.y, surfY + 1.05)
                            : (surfY + BEAM_HOVER_ABOVE_GROUND);
                    Vec3 contactPt = new Vec3(next.x, hoverY, next.z);
                    beam.frontierPos = contactPt;
                    beam.traveledDist += 1.0;
                    beam.currentGroundY = surfY;
                    beam.pushWaypoint(contactPt, now, true, true);
                    advancedAny = true;

                    if (hitMountainFace) {
                        beam.finished = true;
                        spawnImpactBurst(level, beam, contactPt, now);
                        break;
                    }

                    beam.refractedOnGround = true;
                    beam.currentDir = beam.horizDir;
                    continue;
                }

                boolean nearG = !Float.isNaN(surfY) && (next.y - surfY <= NEAR_GROUND_MAX_HEIGHT) && (next.y - surfY >= -4.0);
                boolean stateFlip = !beam.waypoints.isEmpty()
                        && beam.waypoints.get(beam.waypoints.size() - 1).nearGround() != nearG;
                if (stateFlip) {
                    beam.pushWaypoint(beam.frontierPos, now, beam.waypoints.get(beam.waypoints.size() - 1).nearGround(), true);
                }
                beam.frontierPos = next;
                beam.traveledDist += 1.0;
                beam.pushWaypoint(next, now, nearG, stateFlip);
                advancedAny = true;
                continue;
            }

            // Case ① Phase 2: Ground-Refracted Straight Forward Propagation!
            int refGroundInt = Mth.floor(beam.currentGroundY);
            if (ArisTerrainSurface.hasTreeTrunkInColumn(level, bx, bz, refGroundInt, refGroundInt + 4, cursor)) {
                Vec3 treeHit = new Vec3(next.x, beam.frontierPos.y, next.z);
                beam.frontierPos = treeHit;
                beam.traveledDist += 1.0;
                beam.pushWaypoint(treeHit, now, true, true);
                beam.finished = true;
                advancedAny = true;
                spawnImpactBurst(level, beam, treeHit, now);
                break;
            }

            float nextSurf = ArisTerrainSurface.sampleSurfaceAround(level, bx, bz, refGroundInt, 10, 12, cursor, above);
            if (Float.isNaN(nextSurf)) {
                beam.frontierPos = new Vec3(next.x, beam.frontierPos.y, next.z);
                beam.traveledDist += 1.0;
                beam.refractedOnGround = false;
                beam.pushWaypoint(beam.frontierPos, now, false, false);
                advancedAny = true;
                continue;
            }

            double rise = nextSurf - beam.currentGroundY;
            if (rise >= MOUNTAIN_CLIFF_STOP) {
                Vec3 mtnHit = new Vec3(next.x, beam.frontierPos.y, next.z);
                beam.frontierPos = mtnHit;
                beam.traveledDist += 1.0;
                beam.pushWaypoint(mtnHit, now, true, true);
                beam.finished = true;
                advancedAny = true;
                spawnImpactBurst(level, beam, mtnHit, now);
                break;
            }

            double targetY;
            boolean nearG = true;
            if (rise > 0.10 && rise <= SMALL_STEP_CLIMB_MAX) {
                beam.climbAccum += rise;
                beam.flatStepsSinceClimb = 0;
                if (beam.climbAccum >= MOUNTAIN_CLIFF_STOP) {
                    Vec3 slopeHit = new Vec3(next.x, beam.frontierPos.y, next.z);
                    beam.frontierPos = slopeHit;
                    beam.traveledDist += 1.0;
                    beam.pushWaypoint(slopeHit, now, true, true);
                    beam.finished = true;
                    advancedAny = true;
                    spawnImpactBurst(level, beam, slopeHit, now);
                    break;
                }
                beam.currentGroundY = nextSurf;
                targetY = nextSurf + BEAM_HOVER_ABOVE_GROUND;
            } else if (rise < -2.8) {
                beam.climbAccum = 0.0;
                beam.flatStepsSinceClimb = 0;
                targetY = beam.frontierPos.y;
                nearG = (targetY - nextSurf <= NEAR_GROUND_MAX_HEIGHT);
                if (!nearG) {
                    beam.refractedOnGround = false;
                }
            } else {
                if (rise <= -0.35) {
                    beam.climbAccum = Math.max(0.0, beam.climbAccum + rise);
                    beam.flatStepsSinceClimb = 0;
                } else {
                    beam.flatStepsSinceClimb++;
                    if (beam.flatStepsSinceClimb >= 5) {
                        beam.climbAccum = Math.max(0.0, beam.climbAccum - 1.0);
                        beam.flatStepsSinceClimb = 0;
                    }
                }
                beam.currentGroundY = nextSurf;
                targetY = nextSurf + BEAM_HOVER_ABOVE_GROUND;
            }

            Vec3 stepped = new Vec3(next.x, targetY, next.z);
            boolean forceBend = Math.abs(targetY - beam.frontierPos.y) >= 0.40;
            beam.frontierPos = stepped;
            beam.traveledDist += 1.0;
            beam.pushWaypoint(stepped, now, nearG, forceBend);
            advancedAny = true;
        }

        if (advancedAny && beam.traveledDist > startTraveled) {
            beam.pushWaypoint(beam.frontierPos, now, isNearGround(level, beam.frontierPos, cursor, above), true);
            if (dealImmediateDamage) {
                Player owner = level.getPlayerByUUID(beam.ownerUuid);
                damagePathRange(level, owner, beam, initialBurst ? 92.0F : 48.0F, initialBurst ? 2.1 : 1.2);
            }
        }
        return advancedAny;
    }

    private static boolean isNearGround(
            ServerLevel level, Vec3 pos, BlockPos.MutableBlockPos cursor, BlockPos.MutableBlockPos above
    ) {
        float surf = ArisTerrainSurface.sampleSurfaceAround(
                level, Mth.floor(pos.x), Mth.floor(pos.z), Mth.floor(pos.y), 6, 22, cursor, above
        );
        return !Float.isNaN(surf) && (pos.y - surf <= NEAR_GROUND_MAX_HEIGHT) && (pos.y - surf >= -4.0);
    }

    private static void damagePathRange(
            ServerLevel level, Player owner, ActiveBeam beam, float damage, double knockback
    ) {
        if (owner == null || beam.waypoints.size() < 2) {
            return;
        }
        for (int i = 0; i < beam.waypoints.size() - 1; i++) {
            var a = beam.waypoints.get(i);
            var b = beam.waypoints.get(i + 1);
            if (b.reachedTick() < beam.lastActiveTick - 2) {
                continue;
            }
            damageSingleSegment(level, owner,
                    new Vec3(a.x(), a.y(), a.z()), new Vec3(b.x(), b.y(), b.z()),
                    BEAM_DAMAGE_RADIUS, damage, knockback);
        }
    }

    private static void damageSingleSegment(
            ServerLevel level, Player owner, Vec3 s, Vec3 e, double radius, float damage, double knockback
    ) {
        Vec3 dir = e.subtract(s);
        double len = dir.length();
        if (len < 0.25) return;
        Vec3 unit = dir.scale(1.0 / len);
        AABB box = new AABB(s, e).inflate(radius + 2.0);
        List<Entity> candidates = level.getEntities(owner, box,
                ent -> !ent.isSpectator() && ent.isPickable() && ent instanceof LivingEntity && ent != owner);
        for (Entity ent : candidates) {
            if (!(ent instanceof LivingEntity living)) continue;
            AABB hitBox = living.getBoundingBox().inflate(radius);
            if (hitBox.clip(s, e).isPresent() || hitBox.contains(s) || hitBox.contains(e)) {
                living.invulnerableTime = 0;
                living.hurt(owner.damageSources().playerAttack(owner), damage);
                living.push(unit.x * knockback, 0.24 + knockback * 0.10, unit.z * knockback);
            }
        }
    }

    private static void spawnImpactBurst(ServerLevel level, ActiveBeam beam, Vec3 pos, long now) {
        boolean fullBurst = (now - beam.lastImpactSoundTick) >= 10L;
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.x, pos.y, pos.z, fullBurst ? 28 : 10, 0.85, 0.85, 0.85, 0.20);
        level.sendParticles(CYAN_SPARK, pos.x, pos.y, pos.z, fullBurst ? 18 : 6, 0.70, 0.70, 0.70, 0.03);
        if (fullBurst) {
            beam.lastImpactSoundTick = now;
            level.sendParticles(ParticleTypes.SONIC_BOOM, pos.x, pos.y, pos.z, 1, 0.8, 0.6, 0.8, 0.0);
            level.sendParticles(WHITE_SPARK, pos.x, pos.y, pos.z, 12, 0.40, 0.40, 0.40, 0.02);
            level.playSound(null, pos.x, pos.y, pos.z,
                    SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.05F, 0.85F);
        }
    }

    private static void broadcastToDimension(ServerLevel level, ArisUltimateTrailPayload payload) {
        for (ServerPlayer sp : level.players()) {
            ArisNetworking.sendToPlayer(sp, payload);
        }
    }

    // =========================================================================
    // Server Tick: Stationary-Turret Live Sweeping, Sustained Damage, Lazy Continuation & 1-Minute Removal!
    // =========================================================================
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (ACTIVE_BEAMS.isEmpty()) {
            return;
        }
        var server = event.getServer();

        Iterator<Map.Entry<Integer, ActiveBeam>> it = ACTIVE_BEAMS.entrySet().iterator();
        while (it.hasNext()) {
            ActiveBeam beam = it.next().getValue();
            ServerLevel level = server.getLevel(beam.dimension);
            if (level == null) {
                it.remove();
                continue;
            }
            long now = level.getGameTime();
            Player ownerEntity = level.getPlayerByUUID(beam.ownerUuid);

            // 1. Stationary Turret Sweeping Phase (during full 72-tick Blue Laser Barrier!)
            boolean inTurretPhase = now <= beam.turretEndTick
                    && ownerEntity instanceof ServerPlayer sp
                    && sp.isAlive()
                    && ArisSupernovaCombat.isFiringBarrierActive(sp);

            if (inTurretPhase) {
                ServerPlayer sp = (ServerPlayer) ownerEntity;
                Vec3 liveLook = sp.getLookAngle().normalize();
                double dot = liveLook.dot(beam.lastTurretDir);
                boolean turnedEnough = dot < 0.9996; // ~1.6 degrees
                boolean periodic = (now - beam.lastTurretSyncTick) >= 2L;

                if (turnedEnough && periodic) {
                    // Snapshot previous ground-touching beam path into persistent 60s blue ground scars!
                    boolean scarTurn = liveLook.dot(beam.lastScarDir) < 0.9981; // ~3.5 degrees for seamless swept coverage!
                    if (scarTurn && (now - beam.lastScarCommitTick) >= 2L) {
                        beam.commitGroundScarsFromCurrentWaypoints(now);
                        beam.lastScarCommitTick = now;
                        beam.lastScarDir = beam.lastTurretDir;
                    }

                    Vec3 liveMuzzle = ArisSupernovaCombat.resolveSafeWeaponMuzzle(sp, InteractionHand.MAIN_HAND, null);
                    beam.resetRayFrom(sp, liveMuzzle, liveLook, now);
                    advanceBeam(level, beam, MAX_RANGE, now, false, false);
                    if (beam.waypoints.size() < 2) {
                        Vec3 fb = liveMuzzle.add(liveLook.scale(8.0));
                        BlockPos.MutableBlockPos fbCur = new BlockPos.MutableBlockPos();
                        BlockPos.MutableBlockPos fbAbv = new BlockPos.MutableBlockPos();
                        beam.pushWaypoint(fb, now, isNearGround(level, fb, fbCur, fbAbv), true);
                    }
                    beam.lastActiveTick = now;
                    beam.lastTurretSyncTick = now;
                    broadcastToDimension(level, beam.toPayload());
                }
            } else if (!beam.finalScarCommitted) {
                beam.finalScarCommitted = true;
                beam.commitGroundScarsFromCurrentWaypoints(now);
                broadcastToDimension(level, beam.toPayload());
            }

            // 2. Sustained sweeping/piercing damage along active live beam (every 4t during turret, every 6t after)
            long dmgInterval = inTurretPhase ? 4L : 6L;
            if (now <= beam.blastEndTick - 10L && (now - beam.lastPulseDamageTick) >= dmgInterval) {
                beam.lastPulseDamageTick = now;
                if (ownerEntity != null && beam.waypoints.size() >= 2) {
                    for (int i = 0; i < beam.waypoints.size() - 1; i++) {
                        var a = beam.waypoints.get(i);
                        var b = beam.waypoints.get(i + 1);
                        if (inTurretPhase || (now - b.reachedTick() <= INITIAL_BLAST_TICKS)) {
                            damageSingleSegment(level, ownerEntity,
                                    new Vec3(a.x(), a.y(), a.z()), new Vec3(b.x(), b.y(), b.z()),
                                    BEAM_DAMAGE_RADIUS, inTurretPhase ? 26.0F : 20.0F, inTurretPhase ? 0.72 : 0.55);
                        }
                    }
                }
            }

            // 3. No lazy continuation beyond loaded chunks: beams exceeding loaded range terminate immediately
            //    at the chunk frontier (while still shooting up to 1,000m whenever 1,000m of chunks are loaded!).

            // 4. Exact 15-Second (300 ticks) Post-Ultimate Dissipation Removal Rule!
            if (now >= beam.blastEndTick + TRAIL_POST_ULT_TICKS) {
                it.remove();
                broadcastToDimension(level, ArisUltimateTrailPayload.remove(beam.beamId));
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) {
            return;
        }
        ResourceKey<Level> dim = sp.serverLevel().dimension();
        for (ActiveBeam beam : ACTIVE_BEAMS.values()) {
            if (beam.dimension.equals(dim)) {
                ArisNetworking.sendToPlayer(sp, beam.toPayload());
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ACTIVE_BEAMS.clear();
    }
}
