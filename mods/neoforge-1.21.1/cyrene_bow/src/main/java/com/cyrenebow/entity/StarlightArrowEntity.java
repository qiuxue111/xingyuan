package com.cyrenebow.entity;

import com.cyrenebow.core.CyreneCombatEngine;
import com.cyrenebow.registry.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Custom Starlight Crystal Arrow projectile supporting 4 distinct modes:
 * - MODE_NORMAL (0):       《看，希望的起始！》 rose-pink / cyan crystal arrow
 * - MODE_ENHANCED (1):     《向着爱与明天♪》 piercing iridescent arrow + wide flower-starburst AOE explosion
 * - MODE_PETAL_HOMING (2): 《花与箭的舞曲》 agile homing crystal feather-dart (fired by Mem-Spirits & Nova)
 * - MODE_ULTIMATE (3):     《诗的「◦」誓约的「∞」》 colossal blazing golden-white starburst arrow piercing 64m -> Infinity Nova!
 */
public class StarlightArrowEntity extends Entity {
    public static final int MODE_NORMAL = 0;
    public static final int MODE_ENHANCED = 1;
    public static final int MODE_PETAL_HOMING = 2;
    public static final int MODE_ULTIMATE = 3;

    private static final EntityDataAccessor<Integer> DATA_MODE =
            SynchedEntityData.defineId(StarlightArrowEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_TIER =
            SynchedEntityData.defineId(StarlightArrowEntity.class, EntityDataSerializers.INT);

    private UUID ownerUuid;
    private float damage = 14.0F;
    private int maxLife = 60;
    private final Set<Integer> hitIds = new HashSet<>();
    private boolean triggeredNova = false;
    private Vec3 plannedNovaGroundPos = null;
    private int plannedDetonateTick = 4;

    public StarlightArrowEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static StarlightArrowEntity create(
            ServerLevel level, ServerPlayer owner, Vec3 pos, Vec3 vel, float damage, int mode, int tier
    ) {
        StarlightArrowEntity arrow = new StarlightArrowEntity(ModEntities.STARLIGHT_ARROW.get(), level);
        arrow.setPos(pos);
        arrow.setDeltaMovement(vel);
        arrow.ownerUuid = owner.getUUID();
        arrow.damage = damage;
        arrow.setMode(mode);
        arrow.setTier(tier);
        arrow.maxLife = switch (mode) {
            case MODE_ULTIMATE -> 22;     // ~96 blocks pierce span at 4.8 blocks/tick
            case MODE_PETAL_HOMING -> 55;
            case MODE_ENHANCED -> 45;
            default -> 48;
        };
        arrow.updateHeadingFromVelocity(vel);
        return arrow;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_MODE, MODE_NORMAL);
        builder.define(DATA_TIER, 1);
    }

    public int getMode() {
        return this.entityData.get(DATA_MODE);
    }

    public void setMode(int mode) {
        this.entityData.set(DATA_MODE, mode);
    }

    public int getTier() {
        return this.entityData.get(DATA_TIER);
    }

    public void setTier(int tier) {
        this.entityData.set(DATA_TIER, tier);
    }

    public void setPlannedNovaTarget(Vec3 groundPos, int detonateTick) {
        this.plannedNovaGroundPos = groundPos;
        this.plannedDetonateTick = Mth.clamp(detonateTick, 1, 18);
    }

    private void updateHeadingFromVelocity(Vec3 vel) {
        double horiz = vel.horizontalDistance();
        if (vel.lengthSqr() > 1e-6) {
            this.setYRot((float) (Mth.atan2(vel.x, vel.z) * Mth.RAD_TO_DEG));
            this.setXRot((float) (Mth.atan2(vel.y, horiz) * Mth.RAD_TO_DEG));
            this.yRotO = this.getYRot();
            this.xRotO = this.getXRot();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.tickCount > this.maxLife) {
            if (!this.level().isClientSide && getMode() == MODE_ULTIMATE && !triggeredNova) {
                detonateUltimate(this.position());
            }
            this.discard();
            return;
        }

        Vec3 pos = this.position();
        Vec3 vel = this.getDeltaMovement();
        int mode = getMode();

        // Homing guidance for MODE_PETAL_HOMING (and subtle lock assist on MODE_ENHANCED)
        if (!this.level().isClientSide && this.level() instanceof ServerLevel sl) {
            ServerPlayer owner = getOwnerPlayer(sl);
            if (mode == MODE_PETAL_HOMING && owner != null) {
                LivingEntity target = findNearestHostile(sl, owner, pos, 24.0);
                if (target != null) {
                    Vec3 aim = target.position().add(0.0, target.getBbHeight() * 0.55, 0.0).subtract(pos);
                    if (aim.lengthSqr() > 1e-4) {
                        double spd = Math.max(1.8, vel.length());
                        vel = vel.normalize().lerp(aim.normalize(), 0.34).normalize().scale(spd);
                    }
                }
            } else if (mode == MODE_NORMAL) {
                // Ultra-gentle arrow arc (almost flat starlight flight)
                vel = vel.add(0.0, -0.012, 0.0);
            }
        }

        Vec3 next = pos.add(vel);
        updateHeadingFromVelocity(vel);

        if (this.level().isClientSide) {
            spawnClientTrail(pos, vel, mode);
            this.setPos(next);
            this.setDeltaMovement(vel);
            return;
        }

        ServerLevel sl = (ServerLevel) this.level();
        ServerPlayer owner = getOwnerPlayer(sl);

        // Swept entity hit detection along [pos -> next]
        double hitRadius = switch (mode) {
            case MODE_ULTIMATE -> 2.6;
            case MODE_ENHANCED -> 1.15;
            case MODE_PETAL_HOMING -> 0.85;
            default -> 0.65;
        };
        AABB sweep = new AABB(pos, next).inflate(hitRadius);
        List<LivingEntity> candidates = sl.getEntitiesOfClass(
                LivingEntity.class, sweep, e -> owner != null && CyreneCombatEngine.isValidHostileTarget(owner, e) && !hitIds.contains(e.getId())
        );

        boolean stopOnEntity = false;
        for (LivingEntity target : candidates) {
            AABB targetBox = target.getBoundingBox().inflate(hitRadius * 0.72);
            if (targetBox.clip(pos, next).isEmpty() && !targetBox.contains(pos) && !targetBox.contains(next)) {
                continue;
            }
            hitIds.add(target.getId());
            if (owner != null) {
                boolean trueStrike = (mode == MODE_ULTIMATE || (mode == MODE_ENHANCED && getTier() >= 3));
                CyreneCombatEngine.dealStarlightDamage(sl, owner, target, this.damage, trueStrike);
                if (mode == MODE_NORMAL || mode == MODE_ENHANCED) {
                    CyreneCombatEngine.addRecollection(owner, 1);
                }
            }

            if (mode == MODE_ENHANCED && owner != null) {
                // 《向着爱与明天♪》 wide flower-starburst AOE explosion on impact!
                triggerEnhancedBloomAoe(sl, owner, target.position().add(0.0, target.getBbHeight() * 0.5, 0.0));
                if (hitIds.size() >= 3) {
                    stopOnEntity = true;
                    break;
                }
            } else if (mode == MODE_ULTIMATE) {
                // Pierces ALL enemies cleanly and bursts golden stardust on each!
                sl.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                        16, 0.6, 0.7, 0.6, 0.14);
                sl.sendParticles(ParticleTypes.CHERRY_LEAVES, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                        10, 0.8, 0.8, 0.8, 0.08);
            } else {
                // Normal / Homing stops on hit with crystal petal burst
                sl.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(),
                        7, 0.35, 0.35, 0.35, 0.05);
                sl.playSound(null, target.getX(), target.getY(), target.getZ(),
                        SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.65F, 1.55F);
                stopOnEntity = true;
                break;
            }
        }

        if (stopOnEntity) {
            this.discard();
            return;
        }

        // Ultimate arrow spawns the colossal sky 3D ∞ right at the aimed landing coordinate (matched 1:1 to client landing indicator!)
        if (mode == MODE_ULTIMATE && !triggeredNova && this.tickCount >= this.plannedDetonateTick) {
            detonateUltimate(this.plannedNovaGroundPos != null ? this.plannedNovaGroundPos : findGroundBelow(sl, next));
        }

        // Terrain clip check (zero terrain destruction!)
        HitResult blockHit = sl.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (blockHit.getType() == HitResult.Type.BLOCK) {
            Vec3 hitPos = blockHit.getLocation();
            if (mode == MODE_ULTIMATE) {
                detonateUltimate(findGroundBelow(sl, hitPos.add(0.0, 0.35, 0.0)));
            } else if (mode == MODE_ENHANCED && owner != null) {
                triggerEnhancedBloomAoe(sl, owner, hitPos);
            } else {
                sl.sendParticles(ParticleTypes.END_ROD, hitPos.x, hitPos.y, hitPos.z, 8, 0.25, 0.25, 0.25, 0.05);
                sl.playSound(null, hitPos.x, hitPos.y, hitPos.z,
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55F, 1.7F);
            }
            this.discard();
            return;
        }

        this.setPos(next);
        this.setDeltaMovement(vel);
    }

    private void triggerEnhancedBloomAoe(ServerLevel sl, ServerPlayer owner, Vec3 center) {
        double radius = getTier() >= 3 ? 8.5 : 6.0;
        AABB box = new AABB(center, center).inflate(radius);
        float aoeDmg = this.damage * 0.72F;
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, t -> CyreneCombatEngine.isValidHostileTarget(owner, t))) {
            if (e.position().distanceToSqr(center) <= radius * radius) {
                CyreneCombatEngine.dealStarlightDamage(sl, owner, e, aoeDmg, getTier() >= 3);
            }
        }
        sl.sendParticles(ParticleTypes.END_ROD, center.x, center.y, center.z, 26, 1.8, 1.2, 1.8, 0.14);
        sl.sendParticles(ParticleTypes.CHERRY_LEAVES, center.x, center.y, center.z, 22, 2.2, 1.4, 2.2, 0.08);
        sl.sendParticles(ParticleTypes.FIREWORK, center.x, center.y, center.z, 14, 1.2, 1.0, 1.2, 0.16);
        sl.playSound(null, center.x, center.y, center.z,
                SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 1.35F);
    }

    private Vec3 findGroundBelow(ServerLevel sl, Vec3 ref) {
        Vec3 down = new Vec3(ref.x, Math.max(sl.getMinBuildHeight() + 1.0, ref.y - 32.0), ref.z);
        HitResult hit = sl.clip(new ClipContext(ref, down, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : ref;
    }

    private void detonateUltimate(Vec3 center) {
        if (triggeredNova || !(this.level() instanceof ServerLevel sl)) return;
        triggeredNova = true;
        ServerPlayer owner = getOwnerPlayer(sl);
        if (owner != null) {
            CyreneCombatEngine.triggerInfinityNova(sl, owner, center, getTier(), this.damage);
        }
    }

    private void spawnClientTrail(Vec3 pos, Vec3 vel, int mode) {
        if (mode == MODE_ULTIMATE) {
            for (int i = 0; i < 6; i++) {
                double f = i / 6.0;
                double px = pos.x - vel.x * f + (random.nextDouble() - 0.5) * 0.55;
                double py = pos.y - vel.y * f + (random.nextDouble() - 0.5) * 0.55;
                double pz = pos.z - vel.z * f + (random.nextDouble() - 0.5) * 0.55;
                this.level().addParticle(i % 2 == 0 ? ParticleTypes.END_ROD : ParticleTypes.CHERRY_LEAVES,
                        px, py, pz, 0.0, 0.02, 0.0);
            }
        } else if (mode == MODE_ENHANCED) {
            this.level().addParticle(ParticleTypes.END_ROD, pos.x, pos.y, pos.z, 0.0, 0.01, 0.0);
            this.level().addParticle(ParticleTypes.CHERRY_LEAVES,
                    pos.x + (random.nextDouble() - 0.5) * 0.3,
                    pos.y + (random.nextDouble() - 0.5) * 0.3,
                    pos.z + (random.nextDouble() - 0.5) * 0.3, 0.0, 0.01, 0.0);
        } else {
            this.level().addParticle(getTier() >= 2 ? ParticleTypes.END_ROD : ParticleTypes.CHERRY_LEAVES,
                    pos.x, pos.y, pos.z, 0.0, 0.0, 0.0);
        }
    }

    private ServerPlayer getOwnerPlayer(ServerLevel sl) {
        return ownerUuid == null ? null : sl.getServer().getPlayerList().getPlayer(ownerUuid);
    }

    private LivingEntity findNearestHostile(ServerLevel sl, ServerPlayer owner, Vec3 pos, double range) {
        AABB box = new AABB(pos, pos).inflate(range);
        LivingEntity best = null;
        double bestDist = range * range;
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box, t -> CyreneCombatEngine.isValidHostileTarget(owner, t))) {
            double d = e.position().distanceToSqr(pos);
            if (d < bestDist) {
                bestDist = d;
                best = e;
            }
        }
        return best;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) ownerUuid = tag.getUUID("Owner");
        damage = tag.getFloat("Damage");
        setMode(tag.getInt("Mode"));
        setTier(tag.getInt("Tier"));
        maxLife = Math.max(10, tag.getInt("MaxLife"));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
        tag.putFloat("Damage", damage);
        tag.putInt("Mode", getMode());
        tag.putInt("Tier", getTier());
        tag.putInt("MaxLife", maxLife);
    }
}
