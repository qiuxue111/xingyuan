package com.castoricescythe.entity;

import com.castoricescythe.core.CastoriceCombatEngine;
import com.castoricescythe.core.CastoricePowerScanner;
import com.castoricescythe.registry.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Synced Spectral Dragon Pollux & Nether Realm Domain Controller (死龙·玻吕刻斯 / 遗世冥域).
 * - Drives global Nether Realm purple-night sky dome, giant eclipsed moon halo, violet twilight mist & camera tremors
 * - Renders a huge procedural 3D translucent amethyst-crystal spectral dragon circling overhead
 * - Fires quantum amethyst dragon breath beams automatically AND on player RMB synergy
 * - Concludes with a dramatic dive detonation 【灼掠晦暗的死翼】 (auto at end or triggered early by charged RMB),
 *   dealing huge AoE harvest (or 48~64 block annihilation on Tier 3) with ZERO block destruction!
 */
public class PolluxDragonEntity extends Entity {
    public static final int DIVE_DURATION_TICKS = 28;
    public static final int DIVE_IMPACT_OFFSET = 12;

    private static final EntityDataAccessor<Float> RADIUS = SynchedEntityData.defineId(PolluxDragonEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> LIFETIME = SynchedEntityData.defineId(PolluxDragonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> IS_JUST = SynchedEntityData.defineId(PolluxDragonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> IS_ULTIMATE = SynchedEntityData.defineId(PolluxDragonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> DIVE_START_TICK = SynchedEntityData.defineId(PolluxDragonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BREATH_TICKS = SynchedEntityData.defineId(PolluxDragonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> BREATH_TX = SynchedEntityData.defineId(PolluxDragonEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> BREATH_TY = SynchedEntityData.defineId(PolluxDragonEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> BREATH_TZ = SynchedEntityData.defineId(PolluxDragonEntity.class, EntityDataSerializers.FLOAT);

    private UUID ownerUuid;
    private boolean diveDetonated = false;

    public PolluxDragonEntity(EntityType<? extends PolluxDragonEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static PolluxDragonEntity spawn(
            ServerLevel level,
            Player owner,
            Vec3 center,
            float radius,
            boolean isJust,
            boolean isUltimate
    ) {
        PolluxDragonEntity dragon = new PolluxDragonEntity(ModEntities.POLLUX_DRAGON.get(), level);
        dragon.setPos(center);
        dragon.ownerUuid = owner != null ? owner.getUUID() : null;
        int life = isUltimate ? 170 : 220; // 8.5s ultimate / 11s resonant domain
        dragon.entityData.set(RADIUS, radius);
        dragon.entityData.set(LIFETIME, life);
        dragon.entityData.set(IS_JUST, isJust);
        dragon.entityData.set(IS_ULTIMATE, isUltimate);
        dragon.entityData.set(DIVE_START_TICK, life - DIVE_DURATION_TICKS);
        dragon.entityData.set(BREATH_TX, (float) center.x);
        dragon.entityData.set(BREATH_TY, (float) center.y);
        dragon.entityData.set(BREATH_TZ, (float) center.z);
        level.addFreshEntity(dragon);
        return dragon;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(RADIUS, 22.0F);
        this.entityData.define(LIFETIME, 220);
        this.entityData.define(IS_JUST, false);
        this.entityData.define(IS_ULTIMATE, false);
        this.entityData.define(DIVE_START_TICK, 192);
        this.entityData.define(BREATH_TICKS, 0);
        this.entityData.define(BREATH_TX, 0.0F);
        this.entityData.define(BREATH_TY, 0.0F);
        this.entityData.define(BREATH_TZ, 0.0F);
    }

    public float getRadius() { return this.entityData.get(RADIUS); }
    public int getLifetime() { return this.entityData.get(LIFETIME); }
    public boolean isJust() { return this.entityData.get(IS_JUST); }
    public boolean isUltimate() { return this.entityData.get(IS_ULTIMATE); }
    public int getDiveStartTick() { return this.entityData.get(DIVE_START_TICK); }
    public int getBreathTicks() { return this.entityData.get(BREATH_TICKS); }
    public Vec3 getBreathTarget() { return new Vec3(this.entityData.get(BREATH_TX), this.entityData.get(BREATH_TY), this.entityData.get(BREATH_TZ)); }

    public boolean isDiving() {
        return this.tickCount >= getDiveStartTick();
    }

    public void triggerEarlyDetonation() {
        if (isDiving()) {
            return;
        }
        int newDiveStart = this.tickCount + 2;
        this.entityData.set(DIVE_START_TICK, newDiveStart);
        this.entityData.set(LIFETIME, newDiveStart + DIVE_DURATION_TICKS);
    }

    public void commandBreathSweep(Vec3 targetPos) {
        if (!(this.level() instanceof ServerLevel serverLevel) || isDiving()) {
            return;
        }
        this.entityData.set(BREATH_TX, (float) targetPos.x);
        this.entityData.set(BREATH_TY, (float) targetPos.y);
        this.entityData.set(BREATH_TZ, (float) targetPos.z);
        this.entityData.set(BREATH_TICKS, 16);

        Player owner = this.ownerUuid != null ? serverLevel.getPlayerByUUID(this.ownerUuid) : null;
        float impactR = isUltimate() ? 10.0F : 6.2F;
        double t2 = CastoricePowerScanner.getTier2Attack();
        float dmg = (float) Math.max(24.0, t2 * (isJust() ? 1.45 : 1.15));

        NetherRiftEntity.spawnBreathImpact(serverLevel, targetPos, impactR, isUltimate());
        AABB area = AABB.ofSize(targetPos.add(0.0, 1.0, 0.0), impactR * 2.0, 6.0, impactR * 2.0);
        var magicSrc = owner != null ? serverLevel.damageSources().indirectMagic(this, owner) : serverLevel.damageSources().magic();
        for (LivingEntity e : serverLevel.getEntitiesOfClass(LivingEntity.class, area,
                ent -> ent != owner && ent.isAlive() && !(ent instanceof Player) && (owner == null || !ent.isAlliedTo(owner))
                        && ent.distanceToSqr(targetPos) <= impactR * impactR + 2.0)) {
            if (isUltimate()) {
                CastoriceCombatEngine.annihilateEntity(serverLevel, owner, e, false);
            } else {
                CastoriceCombatEngine.applyButterflyMark(serverLevel, e);
                e.invulnerableTime = 0;
                e.hurt(magicSrc, dmg);
            }
        }
        serverLevel.playSound(null, targetPos.x, targetPos.y, targetPos.z,
                SoundEvents.ENDER_DRAGON_SHOOT, SoundSource.PLAYERS, 1.15F, 0.78F);
        serverLevel.playSound(null, targetPos.x, targetPos.y, targetPos.z,
                SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.95F, 1.08F);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level() instanceof ServerLevel serverLevel) {
            Player owner = this.ownerUuid != null ? serverLevel.getPlayerByUUID(this.ownerUuid) : null;
            float radius = getRadius();

            int bt = getBreathTicks();
            if (bt > 0) {
                this.entityData.set(BREATH_TICKS, bt - 1);
            }

            // Phase 1: Nether Realm opening roar & bell
            if (this.tickCount == 1) {
                playDomainSound(serverLevel, SoundEvents.ENDER_DRAGON_GROWL, 1.45F, 0.65F);
                playDomainSound(serverLevel, SoundEvents.BELL_RESONATE, 1.40F, 0.70F);
                playDomainSound(serverLevel, SoundEvents.AMETHYST_BLOCK_CHIME, 1.35F, 0.85F);
                if (isUltimate()) {
                    sweepDomain(serverLevel, owner, radius, true, 1.0F);
                }
            }

            int diveStart = getDiveStartTick();
            // Hovering phase: periodic breath sweeps + Nether erosion aura
            if (this.tickCount < diveStart) {
                if (this.tickCount >= 18 && this.tickCount % 26 == 0) {
                    Vec3 breathTarget = pickAutoBreathTarget(serverLevel, owner, radius);
                    commandBreathSweep(breathTarget);
                }
                if (this.tickCount % 20 == 0) {
                    sweepDomain(serverLevel, owner, radius, isUltimate(), isUltimate() ? 1.0F : 0.42F);
                }
            }

            // Dive start shriek
            if (this.tickCount == diveStart) {
                playDomainSound(serverLevel, SoundEvents.ENDER_DRAGON_GROWL, 1.75F, 0.52F);
                playDomainSound(serverLevel, SoundEvents.BEACON_ACTIVATE, 1.30F, 0.62F);
            }

            // Dive Impact: 【灼掠晦暗的死翼】 Final Detonation!
            if (!this.diveDetonated && this.tickCount >= diveStart + DIVE_IMPACT_OFFSET) {
                this.diveDetonated = true;
                executeDiveFinale(serverLevel, owner, radius);
            }

            if (this.tickCount >= getLifetime()) {
                if (this.ownerUuid != null) {
                    CastoriceCombatEngine.clearActiveDragon(this.ownerUuid, this.getId());
                }
                if (owner != null) {
                    CastoriceCombatEngine.syncHud(serverLevel, owner);
                }
                this.discard();
            }
        } else {
            // Client-side drifting nether butterfly petals & amethyst stardust across domain
            float radius = Math.min(getRadius(), 30.0F);
            int count = isDiving() ? 8 : 4;
            for (int i = 0; i < count; i++) {
                double ang = this.random.nextDouble() * Math.PI * 2.0;
                double d = Math.sqrt(this.random.nextDouble()) * radius * 0.75;
                double px = this.getX() + Math.cos(ang) * d;
                double pz = this.getZ() + Math.sin(ang) * d;
                double py = this.getY() + 0.5 + this.random.nextDouble() * 14.0;
                this.level().addParticle(
                        i % 3 == 0 ? ParticleTypes.END_ROD : ParticleTypes.WITCH,
                        px, py, pz,
                        (this.random.nextDouble() - 0.5) * 0.06,
                        0.09 + this.random.nextDouble() * 0.12,
                        (this.random.nextDouble() - 0.5) * 0.06
                );
            }
        }
    }

    private Vec3 pickAutoBreathTarget(ServerLevel level, Player owner, float radius) {
        if (owner != null) {
            LivingEntity locked = CastoriceCombatEngine.getLockedTarget(level, owner);
            if (locked != null && locked.distanceToSqr(this) <= (radius + 12.0) * (radius + 12.0)) {
                return locked.position();
            }
        }
        AABB box = new AABB(
                this.getX() - radius, this.getY() - 24.0, this.getZ() - radius,
                this.getX() + radius, this.getY() + 36.0, this.getZ() + radius
        );
        return level.getEntitiesOfClass(LivingEntity.class, box,
                        e -> CastoriceCombatEngine.isHostileOrValidTarget(level, owner, e))
                .stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(this)))
                .map(Entity::position)
                .orElseGet(() -> {
                    double ang = this.tickCount * 0.18;
                    double r = Math.min(radius * 0.42, 10.0);
                    return this.position().add(Math.cos(ang) * r, 0.0, Math.sin(ang) * r);
                });
    }

    private void sweepDomain(ServerLevel level, Player owner, float radius, boolean annihilate, float dmgScale) {
        double r = Math.max(10.0, radius);
        AABB box = new AABB(
                this.getX() - r, this.getY() - 32.0, this.getZ() - r,
                this.getX() + r, this.getY() + 56.0, this.getZ() + r
        );
        double r2 = r * r;
        float dmg = (float) Math.max(10.0, CastoricePowerScanner.getTier2Attack() * dmgScale * (isJust() ? 1.30 : 1.0));
        var magicSrc = owner != null ? level.damageSources().indirectMagic(this, owner) : level.damageSources().magic();

        for (Entity e : level.getEntities(this, box, ent -> ent.isAlive() && ent != owner)) {
            double dx = e.getX() - this.getX();
            double dz = e.getZ() - this.getZ();
            if (dx * dx + dz * dz > r2) {
                continue;
            }
            if (annihilate) {
                CastoriceCombatEngine.annihilateEntity(level, owner, e, false);
            } else if (e instanceof LivingEntity living && CastoriceCombatEngine.isHostileOrValidTarget(level, owner, living)) {
                CastoriceCombatEngine.applyButterflyMark(level, living);
                living.hurt(magicSrc, dmg);
            }
        }
    }

    private void executeDiveFinale(ServerLevel level, Player owner, float radius) {
        playDomainSound(level, SoundEvents.LIGHTNING_BOLT_THUNDER, 2.0F, 0.62F);
        playDomainSound(level, SoundEvents.WARDEN_SONIC_BOOM, 1.55F, 0.72F);
        playDomainSound(level, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1.85F, 0.60F);
        playDomainSound(level, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.65F, 0.80F);

        level.sendParticles(ParticleTypes.FLASH, this.getX(), this.getY() + 2.5, this.getZ(), 2, 0.6, 0.6, 0.6, 0.0);
        NetherRiftEntity.spawnDiveFinale(level, this.position(), Math.min(radius, 36.0F), isUltimate());

        // High-multiplier finisher (Tier 2) or full 48~64 block annihilation (Tier 3) — zero terrain damage!
        sweepDomain(level, owner, radius, isUltimate(), isJust() ? 3.20F : 2.40F);

        if (owner != null && owner.isAlive() && owner.getHealth() < owner.getMaxHealth()) {
            owner.heal(isUltimate() ? owner.getMaxHealth() : (isJust() ? 8.0F : 6.0F));
        }
    }

    private void playDomainSound(ServerLevel level, net.minecraft.sounds.SoundEvent sound, float vol, float pitch) {
        level.playSound(null, this.getX(), this.getY() + 3.0, this.getZ(), sound, SoundSource.PLAYERS, vol, pitch);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) this.ownerUuid = tag.getUUID("Owner");
        this.entityData.set(RADIUS, tag.getFloat("Radius"));
        this.entityData.set(LIFETIME, tag.getInt("Lifetime"));
        this.entityData.set(IS_JUST, tag.getBoolean("IsJust"));
        this.entityData.set(IS_ULTIMATE, tag.getBoolean("IsUltimate"));
        this.entityData.set(DIVE_START_TICK, tag.getInt("DiveStart"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (this.ownerUuid != null) tag.putUUID("Owner", this.ownerUuid);
        tag.putFloat("Radius", getRadius());
        tag.putInt("Lifetime", getLifetime());
        tag.putBoolean("IsJust", isJust());
        tag.putBoolean("IsUltimate", isUltimate());
        tag.putInt("DiveStart", getDiveStartTick());
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 320.0 * 320.0;
    }
}
