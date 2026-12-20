package com.modaoqianren.entity;

import com.modaoqianren.core.ModaoClientState;
import com.modaoqianren.core.ModaoCombatEngine;
import com.modaoqianren.item.ModaoQianrenItem;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** A single server-side skill controller owns the cast, targeting and damage for all its client-side shards. */
public class ThousandBladesEntity extends Entity {
    public static final int MODE_STAGE1_SLASH = 1;
    public static final int MODE_STAGE2_HOMING = 2;
    public static final int MODE_STAGE3_ULTIMATE = 3;

    // Stage 1 split 3-beat FULL OFF-SCREEN -> OFF-SCREEN diagonal whip-slash timeline:
    // Each RMB press executes ONE independent beat so the player can cleanly stop after Beat 1, 2, or 3,
    // or chain Beat 1 -> Beat 2 -> Beat 3 seamlessly within the combo window!
    //   Beat 1 (0..2 prep, 2..10 cut, 10..14 coast/fade, 14..17 recover): Off-Screen Bottom-Right (+104°,+48°) -> Off-Screen Top-Left (-104°,-44°) while tip-first extending straight to 18.5m
    //   Beat 2 (0..2 prep, 2..9  cut, 9..13  coast/fade, 13..16 recover): Off-Screen Mid-Lower-Left (-106°,+22°) -> Off-Screen Mid-Upper-Right (+108°,-24°) rising full-screen slash
    //   Beat 3 (0..2 prep, 2..9  cut, 9..14  coast/fade, 14..17 recover): Off-Screen Upper-Mid-Right (+92°,-50°) -> Off-Screen Lower-Mid-Left (-104°,+46°) heavy finishing cleave
    public static final int S1_PREP_END = 2;
    public static final int S1_BEAT1_CUT_END = 10;
    public static final int S1_BEAT1_RECALL_END = 14;
    public static final int S1_BEAT1_TOTAL_END = 17;
    public static final int S1_BEAT2_CUT_END = 9;
    public static final int S1_BEAT2_RECALL_END = 13;
    public static final int S1_BEAT2_TOTAL_END = 16;
    public static final int S1_BEAT3_CUT_END = 9;
    public static final int S1_BEAT3_RECALL_END = 14;
    public static final int S1_BEAT3_TOTAL_END = 17;

    public static int getStage1CutEnd(int beat) {
        return switch (beat) {
            case 2 -> S1_BEAT2_CUT_END;
            case 3 -> S1_BEAT3_CUT_END;
            default -> S1_BEAT1_CUT_END;
        };
    }

    public static int getStage1RecallEnd(int beat) {
        return switch (beat) {
            case 2 -> S1_BEAT2_RECALL_END;
            case 3 -> S1_BEAT3_RECALL_END;
            default -> S1_BEAT1_RECALL_END;
        };
    }

    public static int getStage1TotalEnd(int beat) {
        return switch (beat) {
            case 2 -> S1_BEAT2_TOTAL_END;
            case 3 -> S1_BEAT3_TOTAL_END;
            default -> S1_BEAT1_TOTAL_END;
        };
    }

    private static float s1Smooth(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    /**
     * Anime martial-arts variable-speed whip curve (quartic in-out):
     * coiled slow gather at off-screen start -> 2.0x explosive razor snap crossing screen center -> crisp magnetic settle!
     */
    private static float s1WhipCurve(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        if (t < 0.5F) {
            return 8.0F * t * t * t * t;
        }
        float u = 1.0F - t;
        return 1.0F - 8.0F * u * u * u * u;
    }

    /**
     * Unified single-source-of-truth Stage 1 OFF-SCREEN -> OFF-SCREEN trajectory for a single split beat (1, 2, or 3),
     * sampled at 120–240 FPS via getSmoothClientAge() — zero 20Hz stepping, zero network stutter!
     * When {@code chainedFromPrev} is true (Beat 2/3 chained immediately during the previous beat's follow-through),
     * the prep interpolates seamlessly off-screen from the previous beat's exit angles instead of returning to idle.
     */
    public static void sampleStage1Angles(int beat, float age, boolean chainedFromPrev, float[] out) {
        int cutEnd = getStage1CutEnd(beat);
        int recallEnd = getStage1RecallEnd(beat);
        int totalEnd = getStage1TotalEnd(beat);

        switch (beat) {
            case 2 -> {
                float p0Yaw = chainedFromPrev ? -104.0F : 0.0F;
                float p0Pitch = chainedFromPrev ? -44.0F : 0.0F;
                float p0Bank = chainedFromPrev ? +62.0F : 0.0F;
                if (age <= S1_PREP_END) {
                    float e = s1Smooth(age / (float) S1_PREP_END);
                    out[0] = Mth.lerp(e, p0Yaw, -106.0F);
                    out[1] = Mth.lerp(e, p0Pitch, +22.0F);
                    out[2] = Mth.lerp(e, p0Bank, -74.0F);
                } else if (age <= cutEnd) {
                    float e = s1WhipCurve((age - S1_PREP_END) / (float) (cutEnd - S1_PREP_END));
                    out[0] = Mth.lerp(e, -106.0F, +108.0F);
                    out[1] = Mth.lerp(e, +22.0F, -24.0F);
                    out[2] = -74.0F;
                } else if (age <= recallEnd) {
                    float e = s1Smooth((age - cutEnd) / (float) (recallEnd - cutEnd));
                    out[0] = Mth.lerp(e, +108.0F, +86.0F);
                    out[1] = Mth.lerp(e, -24.0F, -16.0F);
                    out[2] = Mth.lerp(e, -74.0F, -56.0F);
                } else {
                    float e = s1Smooth((age - recallEnd) / (float) (totalEnd - recallEnd));
                    out[0] = Mth.lerp(e, +86.0F, 0.0F);
                    out[1] = Mth.lerp(e, -16.0F, 0.0F);
                    out[2] = Mth.lerp(e, -56.0F, 0.0F);
                }
            }
            case 3 -> {
                // Chained Beat 3 rotates shortest-way from Beat 2 (-74° -> -236° -> -360°);
                // Unchained Beat 3 (after pause) rotates shortest-way from idle (0° -> +124° -> 0°).
                float p0Yaw = chainedFromPrev ? +108.0F : 0.0F;
                float p0Pitch = chainedFromPrev ? -24.0F : 0.0F;
                float p0Bank = chainedFromPrev ? -74.0F : 0.0F;
                float cutBank = chainedFromPrev ? -236.0F : +124.0F;
                float recBank = chainedFromPrev ? -236.0F : +96.0F;
                float endBank = chainedFromPrev ? -360.0F : 0.0F;
                if (age <= S1_PREP_END) {
                    float e = s1Smooth(age / (float) S1_PREP_END);
                    out[0] = Mth.lerp(e, p0Yaw, +92.0F);
                    out[1] = Mth.lerp(e, p0Pitch, -50.0F);
                    out[2] = Mth.lerp(e, p0Bank, cutBank);
                } else if (age <= cutEnd) {
                    float e = s1WhipCurve((age - S1_PREP_END) / (float) (cutEnd - S1_PREP_END));
                    out[0] = Mth.lerp(e, +92.0F, -104.0F);
                    out[1] = Mth.lerp(e, -50.0F, +46.0F);
                    out[2] = cutBank;
                } else if (age <= recallEnd) {
                    float e = s1Smooth((age - cutEnd) / (float) (recallEnd - cutEnd));
                    out[0] = Mth.lerp(e, -104.0F, -82.0F);
                    out[1] = Mth.lerp(e, +46.0F, +28.0F);
                    out[2] = Mth.lerp(e, cutBank, recBank);
                } else {
                    float e = s1Smooth((age - recallEnd) / (float) (totalEnd - recallEnd));
                    out[0] = Mth.lerp(e, -82.0F, 0.0F);
                    out[1] = Mth.lerp(e, +28.0F, 0.0F);
                    out[2] = Mth.lerp(e, recBank, endBank);
                }
            }
            default -> {
                if (age <= S1_PREP_END) {
                    float e = s1Smooth(age / (float) S1_PREP_END);
                    out[0] = Mth.lerp(e, 0.0F, +104.0F);
                    out[1] = Mth.lerp(e, 0.0F, +48.0F);
                    out[2] = Mth.lerp(e, 0.0F, +62.0F);
                } else if (age <= cutEnd) {
                    float e = s1WhipCurve((age - S1_PREP_END) / (float) (cutEnd - S1_PREP_END));
                    out[0] = Mth.lerp(e, +104.0F, -104.0F);
                    out[1] = Mth.lerp(e, +48.0F, -44.0F);
                    out[2] = +62.0F;
                } else if (age <= recallEnd) {
                    float e = s1Smooth((age - cutEnd) / (float) (recallEnd - cutEnd));
                    out[0] = Mth.lerp(e, -104.0F, -84.0F);
                    out[1] = Mth.lerp(e, -44.0F, -30.0F);
                    out[2] = Mth.lerp(e, +62.0F, +50.0F);
                } else {
                    float e = s1Smooth((age - recallEnd) / (float) (totalEnd - recallEnd));
                    out[0] = Mth.lerp(e, -84.0F, 0.0F);
                    out[1] = Mth.lerp(e, -30.0F, 0.0F);
                    out[2] = Mth.lerp(e, +50.0F, 0.0F);
                }
            }
        }
    }

    /** Shared exact Stage 1 arm-extension engagement blend (0 = idle, 1 = locked single-beat whip-slash). */
    public static float sampleStage1EngageBlend(int beat, float age, boolean chainedFromPrev) {
        int recallEnd = getStage1RecallEnd(beat);
        int totalEnd = getStage1TotalEnd(beat);
        if (!chainedFromPrev && age <= 1.8F) {
            float t = Mth.clamp(age / 1.8F, 0.0F, 1.0F);
            return 1.0F - (1.0F - t) * (1.0F - t);
        }
        if (age <= recallEnd) {
            return 1.0F;
        }
        float t = Mth.clamp((age - recallEnd) / (float) (totalEnd - recallEnd), 0.0F, 1.0F);
        return 1.0F - s1Smooth(t);
    }

    // Stage 3 Ultimate timeline (ticks)
    public static final int S3_CONE_END = 18;
    public static final int S3_ORBIT_END = 48;
    public static final int S3_STORM_END = 112;
    public static final int S3_FINALE_END = 130;

    private static final EntityDataAccessor<Integer> DATA_OWNER_ID =
            SynchedEntityData.defineId(ThousandBladesEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_MODE =
            SynchedEntityData.defineId(ThousandBladesEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_PHASE =
            SynchedEntityData.defineId(ThousandBladesEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_AGE =
            SynchedEntityData.defineId(ThousandBladesEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_RECALLING =
            SynchedEntityData.defineId(ThousandBladesEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DATA_CAST_YAW =
            SynchedEntityData.defineId(ThousandBladesEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_CAST_PITCH =
            SynchedEntityData.defineId(ThousandBladesEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<String> DATA_TARGET_IDS =
            SynchedEntityData.defineId(ThousandBladesEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Float> DATA_SPEED_MULT =
            SynchedEntityData.defineId(ThousandBladesEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_BURST_SEQ =
            SynchedEntityData.defineId(ThousandBladesEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_STAGE1_BEAT =
            SynchedEntityData.defineId(ThousandBladesEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_STAGE1_CHAINED =
            SynchedEntityData.defineId(ThousandBladesEntity.class, EntityDataSerializers.BOOLEAN);

    private UUID ownerUuid;
    private int weaponTier = 1;
    private int stage2HoldKeepAlive = 0;
    private int stage2BurstCooldownTicks = 0;
    private int recallTicks = 0;
    private int interruptedFadeTicks = 0;
    private float stage1FloatAge = 0.0F;
    private int stage1SoundBeat = 0;
    private boolean recallSynced = false;
    private final Set<Integer> stage1HitSet = new HashSet<>();
    private final List<Integer> lockedTargetIds = new ArrayList<>();

    // Client-side renderer attachment & monotonic System.nanoTime() clock (eliminates 20Hz DATA_AGE + pt stutter!)
    public Object clientSim;
    private long clientStartNanos = 0L;

    public ThousandBladesEntity(EntityType<?> entityType, Level level) {
        super(entityType, level);
        this.noPhysics = true;
        this.noCulling = true;
    }

    public void initSwarm(Player owner, int mode, int tier) {
        initSwarm(owner, mode, tier, 1.0F);
    }

    public void initSwarm(Player owner, int mode, int tier, float speedMult) {
        initSwarm(owner, mode, tier, speedMult, 1, false);
    }

    public void initStage1Beat(Player owner, int tier, float speedMult, int beat, boolean chainedFromPrev) {
        initSwarm(owner, MODE_STAGE1_SLASH, tier, speedMult, Mth.clamp(beat, 1, 3), chainedFromPrev);
    }

    private void initSwarm(Player owner, int mode, int tier, float speedMult, int stage1Beat, boolean stage1Chained) {
        this.ownerUuid = owner.getUUID();
        this.weaponTier = tier;
        this.entityData.set(DATA_OWNER_ID, owner.getId());
        this.entityData.set(DATA_MODE, mode);
        this.entityData.set(DATA_PHASE, 0);
        this.entityData.set(DATA_AGE, 0);
        this.entityData.set(DATA_RECALLING, false);
        this.entityData.set(DATA_CAST_YAW, owner.getYRot());
        this.entityData.set(DATA_CAST_PITCH, owner.getXRot());
        this.entityData.set(DATA_TARGET_IDS, "");
        this.entityData.set(DATA_SPEED_MULT, Math.max(0.5F, speedMult));
        this.entityData.set(DATA_BURST_SEQ, 0);
        this.entityData.set(DATA_STAGE1_BEAT, stage1Beat);
        this.entityData.set(DATA_STAGE1_CHAINED, stage1Chained);
        this.stage1FloatAge = 0.0F;
        this.stage1SoundBeat = 0;
        this.stage2BurstCooldownTicks = 0;
        this.recallSynced = false;
        this.stage2HoldKeepAlive = 10;
        this.setPos(owner.getX(), owner.getY() + owner.getBbHeight() * 0.6, owner.getZ());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_OWNER_ID, -1);
        builder.define(DATA_MODE, MODE_STAGE1_SLASH);
        builder.define(DATA_PHASE, 0);
        builder.define(DATA_AGE, 0);
        builder.define(DATA_RECALLING, false);
        builder.define(DATA_CAST_YAW, 0.0F);
        builder.define(DATA_CAST_PITCH, 0.0F);
        builder.define(DATA_TARGET_IDS, "");
        builder.define(DATA_SPEED_MULT, 1.0F);
        builder.define(DATA_BURST_SEQ, 0);
        builder.define(DATA_STAGE1_BEAT, 1);
        builder.define(DATA_STAGE1_CHAINED, false);
    }

    public int getOwnerEntityId() { return this.entityData.get(DATA_OWNER_ID); }
    public int getMode() { return this.entityData.get(DATA_MODE); }
    public int getPhase() { return this.entityData.get(DATA_PHASE); }
    public int getSwarmAge() { return this.entityData.get(DATA_AGE); }
    public boolean isRecalling() { return this.entityData.get(DATA_RECALLING); }
    public float getCastYaw() { return this.entityData.get(DATA_CAST_YAW); }
    public float getCastPitch() { return this.entityData.get(DATA_CAST_PITCH); }
    public String getTargetIdsCsv() { return this.entityData.get(DATA_TARGET_IDS); }
    public float getSpeedMult() { return this.entityData.get(DATA_SPEED_MULT); }
    public int getBurstSeq() { return this.entityData.get(DATA_BURST_SEQ); }
    public int getStage1Beat() { return this.entityData.get(DATA_STAGE1_BEAT); }
    public boolean isStage1Chained() { return this.entityData.get(DATA_STAGE1_CHAINED); }
    public float getStage1FloatAge() { return this.stage1FloatAge; }

    /**
     * True once the current split beat has swept across the screen (98.3%–99% through its quartic whip arc),
     * permitting crisp chaining into the next beat while preventing mid-slash cancellation or twitching.
     * Beat 3 requires 100% cut completion before looping back into a brand-new Beat 1.
     */
    public boolean isStage1ReadyToChain() {
        int beat = getStage1Beat();
        float cutEnd = getStage1CutEnd(beat);
        float allowEarly = (beat < 3) ? 1.5F : 0.0F;
        return this.stage1FloatAge >= (cutEnd - allowEarly);
    }

    /**
     * Seed once from server ticks. The server counts real ticks even for a 1.38x
     * combo, so scale elapsed time exactly once. Only an explicit interruption
     * may jump the clock ahead to the start of a fade.
     */
    public float getSmoothClientAge() {
        long now = ModaoClientState.animationNanos();
        int mode = getMode();
        float rate = mode == MODE_STAGE1_SLASH ? getSpeedMult() : 1.0F;
        if (this.clientStartNanos == 0L) {
            this.clientStartNanos = now - Math.max(0, getSwarmAge()) * 50_000_000L;
        }
        float age = (float) ((now - this.clientStartNanos) / 50_000_000.0 * rate);
        if (isRecalling()) {
            int end = mode == MODE_STAGE1_SLASH ? getStage1CutEnd(getStage1Beat()) : mode == MODE_STAGE3_ULTIMATE ? S3_STORM_END : 0;
            if (age < end) {
                this.clientStartNanos = now - Math.round(end * 50_000_000.0 / rate);
                return end;
            }
        }
        return age;
    }

    public int getShardCount() {
        return switch (getMode()) {
            case MODE_STAGE1_SLASH -> 136;    // Multi-scale 3-tier crystal swarm (Hero + Medium + Micro) -> lush "千刃", ZERO mush!
            case MODE_STAGE2_HOMING -> 180;   // 48 self-orbiting double-ring shards + 132 staggered straight-line homing shards!
            case MODE_STAGE3_ULTIMATE -> 220; // Full 60m storm
            default -> 136;
        };
    }

    public void cancelRecall() {
        boolean wasRecalling = isRecalling();
        if (wasRecalling) {
            this.entityData.set(DATA_RECALLING, false);
        }
        this.recallTicks = 0;
        this.recallSynced = false;
        this.stage2HoldKeepAlive = 10;
        if (wasRecalling && !level().isClientSide() && level() instanceof ServerLevel sl) {
            Player owner = resolveOwner();
            if (owner != null) {
                ModaoCombatEngine.syncBladeState(sl, owner, ModaoClientState.STATE_SHATTERED, getMode(), 0, this.getId());
            }
        }
    }

    public void refreshStage2Hold() {
        cancelRecall();
    }

    private static final double HOMING_RANGE = 24.0;
    private static final int HOMING_LOCKS = 4;
    private static final double BURST_RADIUS = 7.0;

    /** Shared polyline for the displayed shards and the server's radial burst. */
    public static List<Vec3> stage2Path(Vec3 eye, Vec3 hilt, Vec3 look, List<Vec3> targets) {
        Vec3 start = hilt.add(look.scale(0.55));
        List<Vec3> path = new ArrayList<>(HOMING_LOCKS + 2);
        path.add(start);
        if (targets.isEmpty()) {
            // Keep the tip just off the crosshair, including while aiming vertically.
            Vec3 side = hilt.subtract(eye);
            side = side.subtract(look.scale(side.dot(look)));
            if (side.lengthSqr() < 1.0e-6) {
                side = look.cross(new Vec3(0.0, 1.0, 0.0));
            }
            path.add(eye.add(look.scale(HOMING_RANGE)).add(side.normalize().scale(0.78)));
        } else if (targets.size() == 1) {
            Vec3 delta = targets.get(0).subtract(start);
            double distance = delta.length();
            Vec3 direction = distance > 0.1 ? delta.scale(1.0 / distance) : look;
            // A nearby target still needs a long enough path to separate 132 shards.
            double length = Math.max(distance, Mth.clamp(distance + 4.5, 14.0, HOMING_RANGE));
            path.add(start.add(direction.scale(length)));
        } else {
            path.addAll(targets.subList(0, Math.min(HOMING_LOCKS, targets.size())));
            Vec3 last = path.getLast();
            Vec3 through = last.subtract(path.get(path.size() - 2));
            if (through.lengthSqr() > 0.01) {
                path.add(last.add(through.normalize().scale(3.0)));
            }
        }
        return path;
    }

    private static Vec3 nearestBurstPoint(Vec3 point, List<Vec3> path) {
        Vec3 nearest = path.getFirst();
        double best = nearest.distanceToSqr(point);
        for (int k = 1; k < path.size(); k++) {
            Vec3 a = path.get(k - 1);
            Vec3 span = path.get(k).subtract(a);
            double t = Mth.clamp(point.subtract(a).dot(span) / Math.max(1.0e-8, span.lengthSqr()), 0.0, 1.0);
            Vec3 candidate = a.add(span.scale(t));
            double d = candidate.distanceToSqr(point);
            if (d < best) {
                best = d;
                nearest = candidate;
            }
        }
        return nearest;
    }

    /** Stage 2 LMB-while-holding-RMB radial crystal detonation + magnetic snap-back! */
    public void triggerStage2Burst(ServerLevel sl, Player owner) {
        if (this.stage2BurstCooldownTicks > 0 || isRecalling()) {
            return;
        }
        this.stage2BurstCooldownTicks = 13; // 0.65s cleanly matches the 0.62s blast + snap-back animation!
        this.entityData.set(DATA_BURST_SEQ, getBurstSeq() + 1);

        sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.45F, 1.15F);
        sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.55F, 1.65F);
        sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.25F, 1.35F);
        owner.swing(InteractionHand.MAIN_HAND, true);

        Vec3 eye = owner.position().add(0.0, owner.getEyeHeight() * 0.88, 0.0);
        Vec3 look = owner.getLookAngle().normalize();
        Vec3 right = Vec3.directionFromRotation(0.0F, owner.getYRot() + 90.0F);
        Vec3 hilt = eye.add(right.scale(0.68)).add(0.0, -0.04, 0.0).add(look.scale(0.92));
        List<Vec3> targets = new ArrayList<>(HOMING_LOCKS);
        for (int id : lockedTargetIds) {
            if (sl.getEntity(id) instanceof LivingEntity mob && ModaoCombatEngine.isEnemyTarget(owner, mob)
                    && mob.distanceToSqr(owner) <= HOMING_RANGE * HOMING_RANGE) {
                targets.add(mob.position().add(0.0, mob.getBbHeight() * 0.55, 0.0));
            }
        }
        List<Vec3> path = stage2Path(eye, hilt, look, targets);
        AABB search = owner.getBoundingBox().inflate(HOMING_RANGE + BURST_RADIUS + 3.0);
        for (LivingEntity mob : sl.getEntitiesOfClass(LivingEntity.class, search, e -> ModaoCombatEngine.isEnemyTarget(owner, e))) {
            Vec3 center = mob.position().add(0.0, mob.getBbHeight() * 0.55, 0.0);
            Vec3 offset = center.subtract(nearestBurstPoint(center, path));
            double distance = offset.length();
            if (distance <= BURST_RADIUS) {
                Vec3 push = distance > 0.2 ? offset : center.subtract(owner.position());
                float strength = (float) Mth.clamp(1.5 - distance / BURST_RADIUS, 0.5, 1.0);
                strikeTarget(sl, owner, mob, baseSkillDamage() * 1.20F * strength, 0.72F * strength, push);
            }
        }
    }

    /** Cancels damage immediately while keeping the visual controller alive long enough to coast and fade. */
    public void interruptForFadeOut() {
        beginRecall();
        switch (getMode()) {
            case MODE_STAGE1_SLASH -> {
                this.entityData.set(DATA_PHASE, 4);
                interruptedFadeTicks = 9;
            }
            case MODE_STAGE3_ULTIMATE -> {
                this.entityData.set(DATA_PHASE, 3);
                interruptedFadeTicks = 18;
            }
            default -> {
                this.entityData.set(DATA_PHASE, 1);
                interruptedFadeTicks = 11;
            }
        }
    }

    public void beginRecall() {
        if (!isRecalling()) {
            this.entityData.set(DATA_RECALLING, true);
            this.recallTicks = 0;
            if (!level().isClientSide()) {
                level().playSound(null, getX(), getY(), getZ(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.4F);
            }
        }
    }

    public Player resolveOwner() {
        int id = getOwnerEntityId();
        if (id >= 0 && level().getEntity(id) instanceof Player p) {
            return p;
        }
        if (ownerUuid != null && level() instanceof ServerLevel sl) {
            return sl.getPlayerByUUID(ownerUuid);
        }
        return null;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        // Inflate to 72 blocks in every direction so 60m storm shards are NEVER frustum-culled!
        return super.getBoundingBoxForCulling().inflate(72.0);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 160.0 * 160.0;
    }

    @Override
    public void tick() {
        super.tick();
        Player owner = resolveOwner();
        if (owner == null || !owner.isAlive()) {
            if (!level().isClientSide()) {
                discard();
            }
            return;
        }

        // Anchor smoothly to owner's upper torso so tracking & distance checks stay exact
        this.setPos(owner.getX(), owner.getY() + owner.getBbHeight() * 0.6, owner.getZ());

        if (level().isClientSide()) {
            return;
        }

        if (interruptedFadeTicks > 0) {
            if (--interruptedFadeTicks == 0) {
                discard();
            }
            return;
        }

        ServerLevel sl = (ServerLevel) level();
        int age = getSwarmAge() + 1;
        this.entityData.set(DATA_AGE, age);

        switch (getMode()) {
            case MODE_STAGE1_SLASH -> tickStage1(sl, owner);
            case MODE_STAGE2_HOMING -> tickStage2(sl, owner, age);
            case MODE_STAGE3_ULTIMATE -> tickStage3(sl, owner, age);
            default -> discard();
        }
    }

    private float baseSkillDamage() {
        return switch (this.weaponTier) {
            case 1 -> 14.0F;
            case 2 -> 20.0F;
            default -> 28.0F;
        };
    }

    private void strikeTarget(ServerLevel sl, Player owner, LivingEntity target, float damage, float knockback, Vec3 pushDir) {
        if (!ModaoCombatEngine.isValidTarget(owner, target)) {
            return;
        }
        target.invulnerableTime = 0;
        target.hurt(sl.damageSources().playerAttack(owner), damage);
        if (knockback > 0.0F && pushDir.lengthSqr() > 1e-4) {
            Vec3 n = pushDir.normalize();
            target.push(n.x * knockback, 0.14, n.z * knockback);
        }
        sl.sendParticles(ParticleTypes.WITCH, target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                4, 0.25, 0.3, 0.25, 0.04);
        sl.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() * 0.55, target.getZ(),
                3, 0.2, 0.25, 0.2, 0.12);
    }

    /**
     * When chained directly from the previous beat, all shards are already extended to 18.5m.
     * On Beat 1 (or any beat started fresh after a pause), the tip detaches first and extends smoothly to 18.5m!
     */
    public static double stage1TipReach(int beat, float age, boolean chainedFromPrev) {
        if (chainedFromPrev && beat > 1) {
            return 18.5;
        }
        int cutEnd = getStage1CutEnd(beat);
        float extFrac = (beat == 1) ? 0.38F : 0.28F;
        float t = Mth.clamp((age - S1_PREP_END) / (extFrac * (cutEnd - S1_PREP_END)), 0.0F, 1.0F);
        return Mth.lerp(1.0 - (1.0 - t) * (1.0 - t), 2.55, 18.5);
    }

    private void sweepStage1Line(ServerLevel sl, Player owner, int beat, boolean chained, float age, int start, int end,
                                 double perpSqLimit, float dmgMult, float knockback) {
        Vec3 eye = owner.getEyePosition().add(0.0, -0.22, 0.0);
        float from = Math.max(start, age - getSpeedMult());
        float to = Math.min(age, end);
        AABB search = owner.getBoundingBox().inflate(stage1TipReach(beat, to, chained) + 2.5);
        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class, search,
                e -> !stage1HitSet.contains(e.getId()) && ModaoCombatEngine.isValidTarget(owner, e));
        if (candidates.isEmpty()) {
            return;
        }

        // A 1.38x quartic swing can cover over 100 degrees in one server tick.
        // Each beat is a straight line in yaw/pitch space, so sample by angle,
        // not by fixed time. Adjacent rays are at most 1.62 m apart at 18.5 m.
        float[] a = new float[3], b = new float[3];
        sampleStage1Angles(beat, from, chained, a);
        sampleStage1Angles(beat, to, chained, b);
        int steps = Math.max(1, (int) Math.ceil(Math.hypot(b[0] - a[0], b[1] - a[1]) / 5.0));
        for (int i = 0; i <= steps; i++) {
            float t = (float) i / steps;
            double reach = stage1TipReach(beat, Mth.lerp(t, from, to), chained);
            float bladeYaw = owner.getYRot() + Mth.lerp(t, a[0], b[0]);
            float bladePitch = Mth.clamp(owner.getXRot() * 0.72F + Mth.lerp(t, a[1], b[1]), -84.0F, 84.0F);
            Vec3 bladeDir = Vec3.directionFromRotation(bladePitch, bladeYaw).normalize();
            for (LivingEntity mob : candidates) {
                if (stage1HitSet.contains(mob.getId())) continue;
                Vec3 rel = mob.getEyePosition().subtract(eye);
                double proj = rel.dot(bladeDir);
                if (proj >= 0.8 && proj <= reach && rel.lengthSqr() - proj * proj <= perpSqLimit) {
                    stage1HitSet.add(mob.getId());
                    strikeTarget(sl, owner, mob, baseSkillDamage() * dmgMult, knockback, bladeDir);
                }
            }
        }
    }

    private void tickStage1(ServerLevel sl, Player owner) {
        int beat = getStage1Beat();
        boolean chained = isStage1Chained();
        int cutEnd = getStage1CutEnd(beat);
        int totalEnd = getStage1TotalEnd(beat);

        float speed = getSpeedMult();
        float previous = this.stage1FloatAge;
        this.stage1FloatAge += speed;
        float age = this.stage1FloatAge;
        float pitchBoost = speed > 1.15F ? 1.16F : 1.0F;

        if (age <= S1_PREP_END) {
            this.entityData.set(DATA_PHASE, 0);
        } else if (previous < cutEnd) {
            this.entityData.set(DATA_PHASE, beat);
            if (this.stage1SoundBeat < beat) {
                this.stage1SoundBeat = beat;
                stage1HitSet.clear();
                owner.swing(InteractionHand.MAIN_HAND, true);
                switch (beat) {
                    case 2 -> {
                        sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.32F, 1.42F * pitchBoost);
                        sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.85F, 1.55F * pitchBoost);
                    }
                    case 3 -> {
                        sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.48F, 0.90F * pitchBoost);
                        sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                                SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.95F, 1.28F * pitchBoost);
                    }
                    default -> sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                            SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.25F, 1.25F * pitchBoost);
                }
            }
            double perpSqLimit = switch (beat) {
                case 2 -> 5.6;
                case 3 -> 6.4;
                default -> 4.8;
            };
            float dmgMult = switch (beat) {
                case 2 -> 1.15F;
                case 3 -> 1.50F;
                default -> 0.90F;
            };
            float knockback = switch (beat) {
                case 2 -> 0.42F;
                case 3 -> 0.68F;
                default -> 0.30F;
            };
            sweepStage1Line(sl, owner, beat, chained, age, S1_PREP_END, cutEnd, perpSqLimit, dmgMult, knockback);
        }

        if (age > cutEnd && age < totalEnd) {
            this.entityData.set(DATA_PHASE, 4);
            if (!isRecalling()) {
                beginRecall();
            }
            if (!this.recallSynced) {
                this.recallSynced = true;
                ModaoCombatEngine.syncBladeState(sl, owner, ModaoClientState.STATE_SHATTERED, MODE_STAGE1_SLASH, 4, this.getId());
            }
        } else if (age >= totalEnd) {
            discard();
        }
    }

    // -----------------------------------------------------------------------
    // STAGE 2: Sustained hold Right-click -> continuous 24m auto-homing swarm
    // -----------------------------------------------------------------------
    private void tickStage2(ServerLevel sl, Player owner, int age) {
        if (this.stage2BurstCooldownTicks > 0) {
            this.stage2BurstCooldownTicks--;
        }
        boolean holdingModao = owner.getMainHandItem().getItem() instanceof ModaoQianrenItem item && item.getWeaponTier() >= 2;
        if (!holdingModao) {
            beginRecall();
        } else if (!isRecalling()) {
            if (owner.isUsingItem()) {
                // Keep Stage 2 alive indefinitely while player holds RMB with Tier 2/3 Modao!
                this.stage2HoldKeepAlive = Math.max(this.stage2HoldKeepAlive, 6);
            } else {
                this.stage2HoldKeepAlive--;
                if (this.stage2HoldKeepAlive < 0) {
                    beginRecall();
                }
            }
        }

        if (isRecalling()) {
            this.entityData.set(DATA_PHASE, 1);
            if (!this.recallSynced) {
                this.recallSynced = true;
                ModaoCombatEngine.syncBladeState(sl, owner, ModaoClientState.STATE_SHATTERED, MODE_STAGE2_HOMING, 1, this.getId());
            }
            this.recallTicks++;
            // Wait 11 ticks (0.55s) so all 180 coasting shards finish fading out completely before in-hand reassembly begins!
            if (this.recallTicks >= 11) {
                discard();
            }
            return;
        }

        this.entityData.set(DATA_PHASE, 0);
        // Continuously update 24m homing targets every 2 ticks
        if (age % 2 == 0) {
            List<LivingEntity> targets = ModaoCombatEngine.findTargets(sl, owner, HOMING_RANGE, HOMING_LOCKS);
            syncTargetList(targets);
            // Multi-target continuous shard slicing every 4 ticks
            if (age % 4 == 0 && !targets.isEmpty()) {
                for (LivingEntity target : targets) {
                    Vec3 dir = target.position().subtract(owner.position());
                    strikeTarget(sl, owner, target, baseSkillDamage() * 0.55F, 0.12F, dir);
                }
                sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                        SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.65F, 1.45F + sl.random.nextFloat() * 0.35F);
            }
        }
    }

    // -----------------------------------------------------------------------
    // STAGE 3 ULTIMATE (LMB -> RMB):
    //   Phase 0 (0..18)    : Forward 55° random cone burst
    //   Phase 1 (18..48)   : Pull back into 3-layer self-orbit + lock all mobs in 60m radius
    //   Phase 2 (48..112)  : High-speed straight-line chaos flight across 60m piercing all locked mobs
    //   Phase 3 (112..144) : Fly back into scabbard & sheathe!
    // -----------------------------------------------------------------------
    private void tickStage3(ServerLevel sl, Player owner, int age) {
        if (age <= S3_CONE_END) {
            // PHASE 0: Forward conical spray burst (12..26m, ~55° full cone)
            this.entityData.set(DATA_PHASE, 0);
            if (age % 4 == 1) {
                Vec3 eye = owner.getEyePosition();
                Vec3 fwd = Vec3.directionFromRotation(getCastPitch(), getCastYaw()).normalize();
                double maxRange = 26.0 * Math.min(1.0, (age + 3) / (double) S3_CONE_END);
                double cosHalf = Math.cos(Math.toRadians(31.0));
                AABB box = owner.getBoundingBox().inflate(maxRange + 2.0);
                for (LivingEntity mob : sl.getEntitiesOfClass(LivingEntity.class, box, e -> ModaoCombatEngine.isEnemyTarget(owner, e))) {
                    Vec3 rel = mob.getEyePosition().subtract(eye);
                    double dist = rel.length();
                    if (dist >= 1.0 && dist <= maxRange && rel.normalize().dot(fwd) >= cosHalf) {
                        strikeTarget(sl, owner, mob, baseSkillDamage() * 0.75F, 0.35F, rel);
                    }
                }
                sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                        SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 1.4F);
            }
        } else if (age <= S3_ORBIT_END) {
            // PHASE 1: Pull back into self-orbit & scan 60m radius!
            if (getPhase() != 1) {
                this.entityData.set(DATA_PHASE, 1);
                sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                        SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.1F, 1.55F);
            }
            if (age % 4 == 0) {
                List<LivingEntity> targets60 = ModaoCombatEngine.findTargets(sl, owner, 60.0, 28);
                syncTargetList(targets60);
                if (owner instanceof ServerPlayer sp && (age == S3_CONE_END + 2 || age == S3_ORBIT_END - 4)) {
                    sp.displayClientMessage(Component.translatable("modao_qianren.hud.ult_phase_orbit", targets60.size()), true);
                }
                // Protective orbit ring damages any mob within 5.5m of player
                for (LivingEntity mob : targets60) {
                    if (mob.distanceToSqr(owner) <= 5.5 * 5.5) {
                        strikeTarget(sl, owner, mob, baseSkillDamage() * 0.60F, 0.35F, mob.position().subtract(owner.position()));
                    }
                }
            }
        } else if (age <= S3_STORM_END) {
            // PHASE 2: 60m Straight-Line High-Speed Chaos Storm!
            if (getPhase() != 2) {
                this.entityData.set(DATA_PHASE, 2);
                sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                        SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 1.25F, 1.65F);
                sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                        SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.4F, 1.1F);
                if (owner instanceof ServerPlayer sp) {
                    sp.displayClientMessage(Component.translatable("modao_qianren.hud.ult_phase_storm"), true);
                }
            }
            // Refresh 60m target list every 4 ticks & deal rapid multi-target straight-line piercing strikes!
            if (age % 4 == 0) {
                List<LivingEntity> targets60 = ModaoCombatEngine.findTargets(sl, owner, 60.0, 28);
                syncTargetList(targets60);
                int hitCount = Math.min(targets60.size(), 12);
                for (int i = 0; i < hitCount; i++) {
                    LivingEntity mob = targets60.get((age / 4 * 3 + i) % targets60.size());
                    Vec3 randSlashDir = new Vec3(sl.random.nextGaussian(), 0.05, sl.random.nextGaussian());
                    strikeTarget(sl, owner, mob, baseSkillDamage() * 0.85F, 0.16F, randSlashDir);
                }
                if (age % 8 == 0) {
                    sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                            SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.15F, 1.35F + sl.random.nextFloat() * 0.3F);
                }
            }
        } else if (age <= S3_FINALE_END) {
            // PHASE 3: Storm shards coast along their flight lines and dissolve; once fully ended, in-hand piece-by-piece assembly begins!
            if (getPhase() != 3) {
                this.entityData.set(DATA_PHASE, 3);
                this.entityData.set(DATA_RECALLING, true);
                sl.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.35F, 1.25F);
                if (owner instanceof ServerPlayer sp) {
                    sp.displayClientMessage(Component.translatable("modao_qianren.hud.ult_phase_reform"), true);
                }
                // Crisp finale judgment strike on remaining targets within 60m as the storm breaks!
                List<LivingEntity> remaining = ModaoCombatEngine.findTargets(sl, owner, 60.0, 20);
                for (LivingEntity mob : remaining) {
                    strikeTarget(sl, owner, mob, baseSkillDamage() * 1.35F, 0.25F, Vec3.ZERO);
                }
            }
        } else {
            // Discard notifies clearActiveSwarm -> STATE_FULL -> triggers one-by-one crystal fly-in assembly on the held sword!
            discard();
        }
    }

    private void syncTargetList(List<LivingEntity> targets) {
        lockedTargetIds.clear();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < targets.size(); i++) {
            int id = targets.get(i).getId();
            lockedTargetIds.add(id);
            if (i > 0) sb.append(',');
            sb.append(id);
        }
        this.entityData.set(DATA_TARGET_IDS, sb.toString());
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (ownerUuid != null && level() instanceof ServerLevel sl) {
            ModaoCombatEngine.clearActiveSwarm(sl, ownerUuid, getId());
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        // Ephemeral skill entity: discard on world reload so no orphaned swarms linger
        if (!level().isClientSide()) {
            discard();
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
