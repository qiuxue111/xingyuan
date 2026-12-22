package com.arisgear.entity;

import com.arisgear.combat.ArisSupernovaCombat;
import com.arisgear.registry.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/**
 * 3D Volumetric Electromagnetic Laser Beam & Corridor-Following Terrain-Scanning Hyper-Beam Entity:
 * - MODE_NORMAL (1): Crisp Tier 1/2/3 rapid electromagnetic railgun laser.
 * - MODE_CHARGED (2): Colossal 4x+ Tier 2/3 charged Supernova piercing laser with sustained core damage.
 * - MODE_ULTIMATE (3): Tier 3 『光！啊！』 world-darkening hyper-beam + corridor-following terrain laser scan!
 * All beam origins lock strictly to the held 3D weapon barrel muzzle (never the player's head).
 */
public class ArisLaserBeamEntity extends Entity {
    public static final int MODE_NORMAL = 1;
    public static final int MODE_CHARGED = 2;
    public static final int MODE_ULTIMATE = 3;

    private static final EntityDataAccessor<Integer> DATA_MODE =
            SynchedEntityData.defineId(ArisLaserBeamEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_LIFETIME =
            SynchedEntityData.defineId(ArisLaserBeamEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_OWNER_ID =
            SynchedEntityData.defineId(ArisLaserBeamEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_START_X =
            SynchedEntityData.defineId(ArisLaserBeamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_START_Y =
            SynchedEntityData.defineId(ArisLaserBeamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_START_Z =
            SynchedEntityData.defineId(ArisLaserBeamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_END_X =
            SynchedEntityData.defineId(ArisLaserBeamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_END_Y =
            SynchedEntityData.defineId(ArisLaserBeamEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_END_Z =
            SynchedEntityData.defineId(ArisLaserBeamEntity.class, EntityDataSerializers.FLOAT);

    private UUID ownerUuid;
    private float tickDamage = 0.0F;
    private double beamRadius = 1.0;
    private double maxRange = 88.0;
    private boolean offhand = false;

    public ArisLaserBeamEntity(EntityType<? extends ArisLaserBeamEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static ArisLaserBeamEntity create(
            ServerLevel level, Player owner, Vec3 muzzleStart, Vec3 targetEnd,
            int mode, int lifetimeTicks, float tickDamage, double radius
    ) {
        return create(level, owner, InteractionHand.MAIN_HAND, muzzleStart, targetEnd, mode, lifetimeTicks, tickDamage, radius, 88.0);
    }

    public static ArisLaserBeamEntity create(
            ServerLevel level, Player owner, InteractionHand hand, Vec3 muzzleStart, Vec3 targetEnd,
            int mode, int lifetimeTicks, float tickDamage, double radius, double maxRange
    ) {
        ArisLaserBeamEntity e = new ArisLaserBeamEntity(ModEntities.ARIS_LASER_BEAM.get(), level);
        Vec3 mid = muzzleStart.lerp(targetEnd, 0.35);
        e.setPos(mid.x, mid.y, mid.z);
        e.ownerUuid = owner.getUUID();
        e.tickDamage = tickDamage;
        e.beamRadius = radius;
        e.maxRange = maxRange;
        e.offhand = (hand == InteractionHand.OFF_HAND);
        e.entityData.set(DATA_MODE, mode);
        e.entityData.set(DATA_LIFETIME, lifetimeTicks);
        e.entityData.set(DATA_OWNER_ID, owner.getId());
        e.entityData.set(DATA_START_X, (float) muzzleStart.x);
        e.entityData.set(DATA_START_Y, (float) muzzleStart.y);
        e.entityData.set(DATA_START_Z, (float) muzzleStart.z);
        e.entityData.set(DATA_END_X, (float) targetEnd.x);
        e.entityData.set(DATA_END_Y, (float) targetEnd.y);
        e.entityData.set(DATA_END_Z, (float) targetEnd.z);
        return e;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_MODE, MODE_NORMAL);
        this.entityData.define(DATA_LIFETIME, 12);
        this.entityData.define(DATA_OWNER_ID, -1);
        this.entityData.define(DATA_START_X, 0.0F);
        this.entityData.define(DATA_START_Y, 0.0F);
        this.entityData.define(DATA_START_Z, 0.0F);
        this.entityData.define(DATA_END_X, 0.0F);
        this.entityData.define(DATA_END_Y, 0.0F);
        this.entityData.define(DATA_END_Z, 0.0F);
    }

    public int getMode() {
        return this.entityData.get(DATA_MODE);
    }

    public int getLifetime() {
        return Math.max(4, this.entityData.get(DATA_LIFETIME));
    }

    public int getOwnerEntityId() {
        return this.entityData.get(DATA_OWNER_ID);
    }

    public Vec3 getStartPos() {
        return new Vec3(
                this.entityData.get(DATA_START_X),
                this.entityData.get(DATA_START_Y),
                this.entityData.get(DATA_START_Z)
        );
    }

    public Vec3 getEndPos() {
        return new Vec3(
                this.entityData.get(DATA_END_X),
                this.entityData.get(DATA_END_Y),
                this.entityData.get(DATA_END_Z)
        );
    }

    @Override
    public void tick() {
        super.tick();
        int life = getLifetime();
        if (!this.level().isClientSide() && this.level() instanceof ServerLevel sl) {
            int mode = getMode();
            Player owner = (this.ownerUuid != null) ? sl.getPlayerByUUID(this.ownerUuid) : null;

            // Tier 2 Colossal Charged Laser: turret-tracks player's live camera aim while rooted in barrier!
            if (mode == MODE_CHARGED && owner instanceof ServerPlayer sp && sp.isAlive() && this.tickCount <= life - 3) {
                InteractionHand hand = this.offhand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                Vec3 liveStart = ArisSupernovaCombat.resolveSafeWeaponMuzzle(sp, hand, null);
                Vec3 liveEnd = ArisSupernovaCombat.resolveAimTarget(sl, sp, this.maxRange);
                this.entityData.set(DATA_START_X, (float) liveStart.x);
                this.entityData.set(DATA_START_Y, (float) liveStart.y);
                this.entityData.set(DATA_START_Z, (float) liveStart.z);
                this.entityData.set(DATA_END_X, (float) liveEnd.x);
                this.entityData.set(DATA_END_Y, (float) liveEnd.y);
                this.entityData.set(DATA_END_Z, (float) liveEnd.z);
                Vec3 mid = liveStart.lerp(liveEnd, 0.35);
                this.setPos(mid.x, mid.y, mid.z);

                if (this.tickCount % 3 == 0) {
                    sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, liveEnd.x, liveEnd.y, liveEnd.z, 8, 0.55, 0.55, 0.55, 0.16);
                }
            }

            // Sustained Tier 2 Colossal Charged Laser sweeping pulses (every 4 ticks along live aim line!)
            if (mode == MODE_CHARGED && owner != null && this.tickDamage > 0.0F
                    && this.tickCount >= 4 && this.tickCount <= life - 4 && this.tickCount % 4 == 0) {
                Vec3 s = getStartPos();
                Vec3 e = getEndPos();
                Vec3 dir = e.subtract(s);
                double len = dir.length();
                Vec3 unit = len > 1e-4 ? dir.scale(1.0 / len) : new Vec3(0, 0, 1);

                AABB corridor = new AABB(s, e).inflate(this.beamRadius + 1.5);
                List<Entity> hits = sl.getEntities(owner, corridor,
                        ent -> !ent.isSpectator() && ent.isPickable() && ent instanceof LivingEntity && ent != owner);
                for (Entity ent : hits) {
                    if (!(ent instanceof LivingEntity living)) continue;
                    AABB box = living.getBoundingBox().inflate(this.beamRadius);
                    if (box.clip(s, e).isPresent() || box.contains(s) || box.contains(e)) {
                        living.invulnerableTime = 0;
                        living.hurt(owner.damageSources().playerAttack(owner), this.tickDamage);
                        living.push(unit.x * 0.40, 0.10, unit.z * 0.40);
                    }
                }
            }

            // Sustained Tier 3 『光！啊！』 core beam + corridor-following laser scan sweep damage (zero block breaking!)
            if (mode == MODE_ULTIMATE && owner != null && this.tickDamage > 0.0F
                    && this.tickCount >= 4 && this.tickCount <= life - 16 && this.tickCount % 6 == 0) {
                Vec3 s = getStartPos();
                Vec3 e = getEndPos();
                Vec3 dir = e.subtract(s);
                double len = dir.length();
                Vec3 unit = len > 1e-4 ? dir.scale(1.0 / len) : new Vec3(0, 0, 1);

                // Horizontal trajectory vector for corridor-following scan coverage along the entire path!
                double hx = e.x - s.x;
                double hz = e.z - s.z;
                double hLen = Math.sqrt(hx * hx + hz * hz);
                double fux = hLen > 1e-3 ? hx / hLen : 0.0;
                double fuz = hLen > 1e-3 ? hz / hLen : 1.0;
                double scanHalfWidth = 15.0;
                double scanReach = Math.min(hLen + 14.0, Math.max(12.0, (this.tickCount / 20.0) * (hLen + 14.0)));

                AABB corridorBox = new AABB(s, e).inflate(scanHalfWidth + 4.0, 20.0, scanHalfWidth + 4.0);
                List<Entity> hits = sl.getEntities(owner, corridorBox,
                        ent -> !ent.isSpectator() && ent.isPickable() && ent instanceof LivingEntity && ent != owner);
                for (Entity ent : hits) {
                    if (!(ent instanceof LivingEntity living)) continue;
                    AABB box = living.getBoundingBox().inflate(this.beamRadius);
                    boolean coreHit = box.clip(s, e).isPresent() || box.contains(s) || box.contains(e);
                    if (coreHit) {
                        living.invulnerableTime = 0;
                        living.hurt(owner.damageSources().playerAttack(owner), this.tickDamage);
                        living.push(unit.x * 0.65, 0.16, unit.z * 0.65);
                        continue;
                    }
                    // Check if within the swept laser-scan corridor along the beam's traversed path
                    double rx = living.getX() - s.x;
                    double rz = living.getZ() - s.z;
                    double alongU = rx * fux + rz * fuz;
                    double perpV = Math.abs(-rx * fuz + rz * fux);
                    if (alongU >= 1.5 && alongU <= scanReach && perpV <= scanHalfWidth) {
                        living.invulnerableTime = 0;
                        living.hurt(owner.damageSources().playerAttack(owner), this.tickDamage * 0.65F);
                    }
                }
            }

            if (this.tickCount >= life) {
                this.discard();
            }
        }
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        Vec3 s = getStartPos();
        Vec3 e = getEndPos();
        double pad = getMode() == MODE_ULTIMATE ? 36.0 : 12.0;
        return new AABB(s, e).inflate(pad);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 260.0 * 260.0;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        this.entityData.set(DATA_MODE, tag.getInt("Mode"));
        this.entityData.set(DATA_LIFETIME, tag.getInt("Life"));
        this.entityData.set(DATA_START_X, tag.getFloat("SX"));
        this.entityData.set(DATA_START_Y, tag.getFloat("SY"));
        this.entityData.set(DATA_START_Z, tag.getFloat("SZ"));
        this.entityData.set(DATA_END_X, tag.getFloat("EX"));
        this.entityData.set(DATA_END_Y, tag.getFloat("EY"));
        this.entityData.set(DATA_END_Z, tag.getFloat("EZ"));
        if (tag.hasUUID("Owner")) {
            this.ownerUuid = tag.getUUID("Owner");
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("Mode", getMode());
        tag.putInt("Life", getLifetime());
        tag.putFloat("SX", this.entityData.get(DATA_START_X));
        tag.putFloat("SY", this.entityData.get(DATA_START_Y));
        tag.putFloat("SZ", this.entityData.get(DATA_START_Z));
        tag.putFloat("EX", this.entityData.get(DATA_END_X));
        tag.putFloat("EY", this.entityData.get(DATA_END_Y));
        tag.putFloat("EZ", this.entityData.get(DATA_END_Z));
        if (this.ownerUuid != null) {
            tag.putUUID("Owner", this.ownerUuid);
        }
    }
}
