package com.mikutwinblades.entity;

import com.mikutwinblades.core.MikuTwinCombatEngine;
import com.mikutwinblades.network.DomainNoteSpawnPayload;
import com.mikutwinblades.registry.ModEntities;
import com.mikutwinblades.util.MikuTerrainSurface;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Stage 3 Exclusive Ultimate: Sound Domain (音之领域 — triggered by Left + Right Click simultaneously).
 * Lasts for ONE FULL SONG, smoothly moving its 360° real-time 22m FFT audio visualizer perimeter with the player
 * while pulsing damaging leek-teal & pearl-white sonic ripples from under the player's feet in rhythm with the music!
 */
public class MikuSoundDomainEntity extends Entity {
    private static final EntityDataAccessor<Integer> DATA_OWNER_ID =
            SynchedEntityData.defineId(MikuSoundDomainEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_RADIUS =
            SynchedEntityData.defineId(MikuSoundDomainEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_MAX_LIFE =
            SynchedEntityData.defineId(MikuSoundDomainEntity.class, EntityDataSerializers.INT);

    public static final int DEFAULT_DURATION_TICKS = 2400; // 120s fallback when no song is loaded
    public static final int MIN_DURATION_TICKS = 200;      // 10s
    public static final int MAX_DURATION_TICKS = 14400;    // 12 min
    public static final float DEFAULT_RADIUS = 22.0F;

    private record PendingNoteHit(int impactTick, UUID targetUuid, float damage) {
    }

    private UUID ownerUuid;
    private float beatTimerTicks = 12.0F; // Opening ripple already spawns on cast!
    private final List<LivingEntity> cachedEnemies = new ArrayList<>();
    private final List<PendingNoteHit> pendingNoteHits = new ArrayList<>();
    private int noteTargetCursor = 0;

    public MikuSoundDomainEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
    }

    public static MikuSoundDomainEntity create(ServerLevel level, ServerPlayer owner, boolean lrcDriven, int durationTicks) {
        MikuSoundDomainEntity e = new MikuSoundDomainEntity(ModEntities.SOUND_DOMAIN.get(), level);
        double groundY = MikuTerrainSurface.findGroundBelow(
                level, owner.getX(), owner.getY(), owner.getZ(), MikuTerrainSurface.MAX_FLY_GROUND_DROP);
        e.setPos(owner.getX(), groundY, owner.getZ());
        e.ownerUuid = owner.getUUID();
        e.beatTimerTicks = 12.0F;
        e.entityData.set(DATA_OWNER_ID, owner.getId());
        e.entityData.set(DATA_RADIUS, DEFAULT_RADIUS);
        e.entityData.set(DATA_MAX_LIFE, Mth.clamp(durationTicks, MIN_DURATION_TICKS, MAX_DURATION_TICKS));
        return e;
    }

    public void updateLifetimeAndLrc(int remainingTicks, boolean lrcDriven) {
        int nextMax = Mth.clamp(this.tickCount + Math.max(40, remainingTicks), MIN_DURATION_TICKS, MAX_DURATION_TICKS);
        this.entityData.set(DATA_MAX_LIFE, nextMax);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_OWNER_ID, -1);
        builder.define(DATA_RADIUS, DEFAULT_RADIUS);
        builder.define(DATA_MAX_LIFE, DEFAULT_DURATION_TICKS);
    }

    public int getOwnerId() {
        return this.entityData.get(DATA_OWNER_ID);
    }

    public float getDomainRadius() {
        return this.entityData.get(DATA_RADIUS);
    }

    public int getMaxLifeTicks() {
        return Math.max(20, this.entityData.get(DATA_MAX_LIFE));
    }

    public void markLyricSpawned() {
        // Retained for compatibility while lyric meteors are paused
    }

    @Override
    public void tick() {
        super.tick();
        if (this.tickCount >= getMaxLifeTicks()) {
            this.discard();
            return;
        }
        if (this.level().isClientSide) {
            return;
        }
        ServerLevel sl = (ServerLevel) this.level();
        ServerPlayer owner = (ownerUuid == null) ? null : sl.getServer().getPlayerList().getPlayer(ownerUuid);
        if (owner == null || !owner.isAlive() || owner.level() != sl) {
            this.discard();
            return;
        }

        // Smoothly follow owner horizontally while staying locked onto the TRUE GROUND directly beneath the player (even when flying!)
        double targetGroundY = MikuTerrainSurface.findGroundBelow(
                sl, owner.getX(), owner.getY(), owner.getZ(), MikuTerrainSurface.MAX_FLY_GROUND_DROP);
        double nx = Mth.lerp(0.22, this.getX(), owner.getX());
        double ny = Mth.lerp(0.32, this.getY(), targetGroundY);
        double nz = Mth.lerp(0.22, this.getZ(), owner.getZ());
        this.xo = this.getX();
        this.yo = this.getY();
        this.zo = this.getZ();
        this.setPos(nx, ny, nz);

        if (this.tickCount % 20 == 0) {
            owner.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 35, 0, true, false, false));
        }

        // Release expanding ground sonic ripples directly under the player's feet synchronized to live music BPM & energy!
        beatTimerTicks -= 1.0F;
        if (beatTimerTicks <= 0.0F) {
            boolean musicPlaying = MikuTwinCombatEngine.isPlayerMusicPlaying(ownerUuid);
            float bpm = MikuTwinCombatEngine.getPlayerEffectiveBpm(ownerUuid);
            float energy = MikuTwinCombatEngine.getPlayerLiveEnergy(ownerUuid);

            float interval;
            float rippleIntensity;
            int rippleDur;
            if (!musicPlaying) {
                interval = 18.0F; // Steady 0.90s pulse when playing offline without a custom track
                rippleIntensity = 0.58F;
                rippleDur = 26;
            } else {
                float ticksPerBeat = (60.0F / Mth.clamp(bpm, 60.0F, 240.0F)) * 20.0F;
                if (energy >= 0.60F) {
                    // Chorus / high-energy surge: every beat!
                    interval = Mth.clamp(ticksPerBeat, 8.0F, 16.0F);
                } else if (energy >= 0.36F) {
                    // Mid-energy build
                    interval = Mth.clamp(bpm >= 138.0F ? ticksPerBeat * 1.5F : ticksPerBeat, 10.0F, 20.0F);
                } else {
                    // Calm intro / verse: graceful 2-beat cadence
                    interval = Mth.clamp(ticksPerBeat * 2.0F, 13.0F, 28.0F);
                }
                rippleIntensity = Mth.clamp(0.32F + energy * 0.68F, 0.32F, 1.0F);
                rippleDur = Mth.clamp(Math.round(30.0F - energy * 7.0F), 22, 30);
            }
            beatTimerTicks = interval;

            MikuSonicRippleEntity ripple = MikuSonicRippleEntity.create(
                    sl, owner, getDomainRadius(), rippleIntensity, rippleDur);
            sl.addFreshEntity(ripple);
        }

        // Spawn 20 multi-symbol glowing notes per second (1 per tick, 3s lifetime; homes onto enemies or dissolves naturally!)
        tickDomainNoteSwarm(sl, owner);
    }

    private void tickDomainNoteSwarm(ServerLevel sl, ServerPlayer owner) {
        float radius = getDomainRadius();
        if (this.tickCount % 4 == 0) {
            cachedEnemies.clear();
            AABB box = new AABB(getX() - radius, getY() - 28.0, getZ() - radius,
                    getX() + radius, getY() + 28.0, getZ() + radius);
            double rSq = radius * radius;
            for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box,
                    cand -> MikuTwinCombatEngine.isValidHostileTarget(owner, cand))) {
                double dx = e.getX() - getX();
                double dz = e.getZ() - getZ();
                if ((dx * dx + dz * dz) <= rSq) {
                    cachedEnemies.add(e);
                }
            }
        } else {
            cachedEnemies.removeIf(e -> !e.isAlive() || e.level() != sl);
        }

        // Resolve scheduled homing note impacts cleanly
        if (!pendingNoteHits.isEmpty()) {
            Iterator<PendingNoteHit> it = pendingNoteHits.iterator();
            while (it.hasNext()) {
                PendingNoteHit hit = it.next();
                if (this.tickCount >= hit.impactTick()) {
                    it.remove();
                    Entity ent = sl.getEntity(hit.targetUuid());
                    if (ent instanceof LivingEntity target && MikuTwinCombatEngine.isValidHostileTarget(owner, target)) {
                        target.invulnerableTime = 0;
                        target.hurt(owner.damageSources().playerAttack(owner), hit.damage());
                    }
                }
            }
        }

        // Emit 1 note every server tick = 20 notes/sec!
        double ang = sl.random.nextDouble() * Mth.TWO_PI;
        double dist = Math.sqrt(sl.random.nextDouble()) * Math.max(2.0, radius - 1.2);
        double nx = this.getX() + Math.cos(ang) * dist;
        double nz = this.getZ() + Math.sin(ang) * dist;
        double groundY = MikuTerrainSurface.sampleTerrainSurfaceY(sl, nx, nz, this.getY());
        double ny = groundY + 0.85 + sl.random.nextDouble() * 4.2;

        byte variant = (byte) sl.random.nextInt(6);
        byte colorIdx = (byte) (sl.random.nextFloat() < 0.14F ? 3 : sl.random.nextInt(3));

        int targetId = -1;
        short lifeTicks = 60; // Exact 3.0s lifetime when no enemies -> floats and dissolves naturally!
        if (!cachedEnemies.isEmpty()) {
            LivingEntity target = cachedEnemies.get(noteTargetCursor % cachedEnemies.size());
            noteTargetCursor++;
            if (target.isAlive()) {
                targetId = target.getId();
                int flight = 24 + sl.random.nextInt(20); // 1.2s .. 2.2s smooth homing arc (< 3s!)
                lifeTicks = (short) flight;
                if (pendingNoteHits.size() < 96) {
                    pendingNoteHits.add(new PendingNoteHit(this.tickCount + flight, target.getUUID(), 2.0F));
                }
            }
        }

        DomainNoteSpawnPayload payload = new DomainNoteSpawnPayload(
                this.getId(), (float) nx, (float) ny, (float) nz,
                targetId, variant, colorIdx, lifeTicks
        );
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(owner, payload);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 256.0 * 256.0;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        float r = getDomainRadius() + 4.0F;
        return new AABB(getX() - r, getY() - 36.0, getZ() - r, getX() + r, getY() + 48.0, getZ() + r);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
