package com.mikutwinblades.entity;

import com.mikutwinblades.core.MikuTwinCombatEngine;
import com.mikutwinblades.registry.ModEntities;
import com.mikutwinblades.registry.ModParticles;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * 3D Glowing Karaoke-Reveal Lyric Meteor (逐字浮现 -> 完整后砸向敌对生物):
 * 1) Reveal Phase (0 .. revealTicks): Appears character-by-character high above target in sync with singing!
 * 2) Dive Phase (revealTicks .. +9): Once complete (right as next lyric begins!), rockets straight down onto target!
 * 3) Impact Phase (+9 .. +19): Smashes target with expanding cyan-white sonic shockwave rings & AoE damage!
 */
public class MikuLyricMeteorEntity extends Entity {
    private static final EntityDataAccessor<String> DATA_TEXT =
            SynchedEntityData.defineId(MikuLyricMeteorEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Float> DATA_START_X =
            SynchedEntityData.defineId(MikuLyricMeteorEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_START_Y =
            SynchedEntityData.defineId(MikuLyricMeteorEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_START_Z =
            SynchedEntityData.defineId(MikuLyricMeteorEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_TARGET_X =
            SynchedEntityData.defineId(MikuLyricMeteorEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_TARGET_Y =
            SynchedEntityData.defineId(MikuLyricMeteorEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_TARGET_Z =
            SynchedEntityData.defineId(MikuLyricMeteorEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_TARGET_ID =
            SynchedEntityData.defineId(MikuLyricMeteorEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_REVEAL_TICKS =
            SynchedEntityData.defineId(MikuLyricMeteorEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_SEED =
            SynchedEntityData.defineId(MikuLyricMeteorEntity.class, EntityDataSerializers.INT);

    public static final int FALL_TICKS = 9;
    public static final int IMPACT_TICKS = 10;

    private UUID ownerUuid;
    private boolean impacted = false;

    public MikuLyricMeteorEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
    }

    public static MikuLyricMeteorEntity create(
            ServerLevel level, ServerPlayer owner, String lyricText,
            Vec3 startPos, Vec3 targetPos, LivingEntity targetEntity, int revealTicks
    ) {
        MikuLyricMeteorEntity e = new MikuLyricMeteorEntity(ModEntities.LYRIC_METEOR.get(), level);
        e.ownerUuid = owner.getUUID();
        String safeText = (lyricText == null || lyricText.isBlank()) ? "♪ 01 · MIKU ♪" : lyricText.trim();
        if (safeText.length() > 24) {
            safeText = safeText.substring(0, 24);
        }
        int clampedReveal = Mth.clamp(revealTicks, 14, 110);
        e.entityData.set(DATA_TEXT, safeText);
        e.entityData.set(DATA_START_X, (float) startPos.x);
        e.entityData.set(DATA_START_Y, (float) startPos.y);
        e.entityData.set(DATA_START_Z, (float) startPos.z);
        e.entityData.set(DATA_TARGET_X, (float) targetPos.x);
        e.entityData.set(DATA_TARGET_Y, (float) targetPos.y);
        e.entityData.set(DATA_TARGET_Z, (float) targetPos.z);
        e.entityData.set(DATA_TARGET_ID, targetEntity != null ? targetEntity.getId() : -1);
        e.entityData.set(DATA_REVEAL_TICKS, clampedReveal);
        e.entityData.set(DATA_SEED, level.random.nextInt(10000));
        e.setPos(startPos);
        return e;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_TEXT, "♪ 01 · MIKU ♪");
        this.entityData.define(DATA_START_X, 0.0F);
        this.entityData.define(DATA_START_Y, 0.0F);
        this.entityData.define(DATA_START_Z, 0.0F);
        this.entityData.define(DATA_TARGET_X, 0.0F);
        this.entityData.define(DATA_TARGET_Y, 0.0F);
        this.entityData.define(DATA_TARGET_Z, 0.0F);
        this.entityData.define(DATA_TARGET_ID, -1);
        this.entityData.define(DATA_REVEAL_TICKS, 36);
        this.entityData.define(DATA_SEED, 39);
    }

    public String getLyricText() {
        return this.entityData.get(DATA_TEXT);
    }

    public int getRevealTicks() {
        return Math.max(14, this.entityData.get(DATA_REVEAL_TICKS));
    }

    public int getTotalTicks() {
        return getRevealTicks() + FALL_TICKS + IMPACT_TICKS;
    }

    public Vec3 getStartPos() {
        return new Vec3(this.entityData.get(DATA_START_X), this.entityData.get(DATA_START_Y), this.entityData.get(DATA_START_Z));
    }

    public Vec3 getTargetPos() {
        return new Vec3(this.entityData.get(DATA_TARGET_X), this.entityData.get(DATA_TARGET_Y), this.entityData.get(DATA_TARGET_Z));
    }

    public int getColorSeed() {
        return this.entityData.get(DATA_SEED);
    }

    public Vec3 sampleCurrentPos(float age) {
        Vec3 start = getStartPos();
        Vec3 target = getTargetPos();
        int rev = getRevealTicks();
        if (age <= rev) {
            float hoverBob = Mth.sin(age * 0.22F) * 0.22F;
            return start.add(0.0, hoverBob, 0.0);
        }
        if (age < rev + FALL_TICKS) {
            float u = Mth.clamp((age - rev) / (float) FALL_TICKS, 0.0F, 1.0F);
            float ease = u * u * u;
            return start.lerp(target, ease);
        }
        return target;
    }

    @Override
    public void tick() {
        super.tick();
        int rev = getRevealTicks();
        int fallEnd = rev + FALL_TICKS;
        if (this.tickCount >= getTotalTicks()) {
            this.discard();
            return;
        }

        // Smoothly follow target while lyrics reveal character-by-character, and keep homing until just before smash!
        if (!this.level().isClientSide && this.tickCount < fallEnd - 1) {
            int tid = this.entityData.get(DATA_TARGET_ID);
            if (tid >= 0) {
                Entity te = this.level().getEntity(tid);
                if (te instanceof LivingEntity le && le.isAlive()) {
                    float tx = (float) le.getX();
                    float ty = (float) (le.getY() + le.getBbHeight() * 0.35);
                    float tz = (float) le.getZ();
                    this.entityData.set(DATA_TARGET_X, tx);
                    this.entityData.set(DATA_TARGET_Y, ty);
                    this.entityData.set(DATA_TARGET_Z, tz);
                    if (this.tickCount <= rev) {
                        this.entityData.set(DATA_START_X, Mth.lerp(0.18F, this.entityData.get(DATA_START_X), tx));
                        this.entityData.set(DATA_START_Y, Mth.lerp(0.18F, this.entityData.get(DATA_START_Y), ty + 7.2F));
                        this.entityData.set(DATA_START_Z, Mth.lerp(0.18F, this.entityData.get(DATA_START_Z), tz));
                    }
                }
            }
        }

        Vec3 cur = sampleCurrentPos(this.tickCount);
        this.xo = this.getX();
        this.yo = this.getY();
        this.zo = this.getZ();
        this.setPos(cur);

        if (!this.level().isClientSide && !impacted && this.tickCount >= fallEnd) {
            impacted = true;
            performLyricSmashImpact();
        }
    }

    private void performLyricSmashImpact() {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        ServerPlayer owner = (ownerUuid == null) ? null : sl.getServer().getPlayerList().getPlayer(ownerUuid);
        Vec3 impact = getTargetPos();
        sl.sendParticles(ModParticles.MIKU_NOTE.get(), impact.x, impact.y + 0.4, impact.z, 10, 0.65, 0.35, 0.65, 0.12);

        if (owner == null) {
            return;
        }
        AABB box = new AABB(impact, impact).inflate(3.6, 2.8, 3.6);
        for (LivingEntity target : sl.getEntitiesOfClass(LivingEntity.class, box,
                e -> MikuTwinCombatEngine.isValidHostileTarget(owner, e))) {
            target.invulnerableTime = 0;
            if (target.hurt(owner.damageSources().playerAttack(owner), 16.5F)) {
                Vec3 away = target.position().subtract(impact);
                double len = Math.max(0.2, away.horizontalDistance());
                target.push((away.x / len) * 0.35, 0.24, (away.z / len) * 0.35);
            }
        }
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 160.0 * 160.0;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        Vec3 s = getStartPos();
        Vec3 t = getTargetPos();
        return new AABB(s, t).inflate(4.5);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
