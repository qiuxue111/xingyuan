package com.cyrenebow.entity;

import com.cyrenebow.core.CyreneCombatEngine;
import com.cyrenebow.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Tier 3 Ultimate 4-Phase Sky-Drop & 60m Iridescent Ground + Plant Transformation Entity: 《诗的「◦」誓约的「∞」》
 * - Phase 1 (ticks 0..200 = 10.0s): Sheer flowing-iridescent 3D 「∞」 hovers high in sky (Y+22).
 * - Phase 2 (ticks 200..222 = 1.1s): Crystalline toll rings out; 「∞」 plummets straight down to ground!
 * - Phase 3 (ticks 222..622 = 20.0s): Ground blocks AND plants/foliage within 60m radius transform into flowing iridescent light!
 * - Phase 4 (ticks 622..722 = 5.0s): Smoothly dissipates from OUTSIDE (60m) to INSIDE (0m), zero terrain damage!
 * Whole Ultimate lock duration ends at the exact tick this entity finishes dissipating.
 */
public class InfinityNovaEntity extends Entity {
    public static final int DROP_START_TICK = 200;        // Exact 10.0s sky hover
    public static final int IMPACT_TICK = 222;            // 1.1s accelerating drop -> impact
    public static final int DISSOLVE_START_TICK = 622;    // Exact 20.0s (400 ticks) after impact -> outside-in dissolve starts!
    public static final int TOTAL_DURATION_TICKS = 722;   // 5.0s (100 ticks) smooth 60m -> 0m outside-in dissipation
    public static final float GROUND_RADIUS = 60.0F;      // Exact 60m radius!

    private static final EntityDataAccessor<Integer> DATA_TIER =
            SynchedEntityData.defineId(InfinityNovaEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_MAX_RADIUS =
            SynchedEntityData.defineId(InfinityNovaEntity.class, EntityDataSerializers.FLOAT);

    private static final int LIGHT_GRID_STEP = 5; // Every block inside 60m gets real light level 11..15 with ~450 light blocks!

    private record LightNode(BlockPos pos, float dist) {
    }

    private UUID ownerUuid;
    private float baseDamage = 150.0F;
    private final List<LightNode> pendingLights = new ArrayList<>();
    private int nextPendingLightIdx = 0;
    private final List<LightNode> placedLights = new ArrayList<>();
    private boolean ultimateCleanupDone = false;

    public InfinityNovaEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
    }

    public static InfinityNovaEntity create(ServerLevel level, ServerPlayer owner, Vec3 center, int tier, float baseDamage) {
        InfinityNovaEntity nova = new InfinityNovaEntity(ModEntities.INFINITY_NOVA.get(), level);
        nova.setPos(center);
        nova.ownerUuid = owner.getUUID();
        nova.baseDamage = baseDamage;
        nova.entityData.set(DATA_TIER, tier);
        nova.entityData.set(DATA_MAX_RADIUS, GROUND_RADIUS);
        return nova;
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_TIER, 3);
        this.entityData.define(DATA_MAX_RADIUS, GROUND_RADIUS);
    }

    public int getTier() {
        return this.entityData.get(DATA_TIER);
    }

    public float getMaxRadius() {
        return this.entityData.get(DATA_MAX_RADIUS);
    }

    public net.minecraft.world.entity.player.Player getOwnerPlayer(ServerLevel sl) {
        return ownerUuid == null ? null : sl.getServer().getPlayerList().getPlayer(ownerUuid);
    }

    /** Current active ground iridescent radius (0 -> 60m expansion, holds 60m for 20s, then shrinks 60m -> 0m outside-in!). */
    public float computeActiveGroundRadius(float age) {
        if (age < IMPACT_TICK) return 0.0F;
        float maxR = getMaxRadius();
        if (age < IMPACT_TICK + 24.0F) {
            float t = Mth.clamp((age - IMPACT_TICK) / 24.0F, 0.0F, 1.0F);
            float ease = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
            return maxR * ease;
        }
        if (age < DISSOLVE_START_TICK) {
            return maxR;
        }
        float disT = Mth.clamp((age - DISSOLVE_START_TICK) / (float) (TOTAL_DURATION_TICKS - DISSOLVE_START_TICK), 0.0F, 1.0F);
        return maxR * (1.0F - disT);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 320.0 * 320.0;
    }

    /**
     * Forge 1.20.1 has no overridable {@code onRemovedFromLevel()}; {@code Entity.setRemoved} is final and
     * {@code discard()}/{@code kill()} route through {@code remove(RemovalReason)}, which is the closest
     * equivalent cleanup hook for early removal of the nova.
     */
    @Override
    public void remove(Entity.RemovalReason reason) {
        boolean wasRemoved = this.isRemoved();
        super.remove(reason);
        if (wasRemoved) {
            return;
        }
        finishUltimateCleanup();
    }

    /** Idempotent end-of-ultimate cleanup shared by the timeout path and early removal. */
    private void finishUltimateCleanup() {
        if (ultimateCleanupDone) {
            return;
        }
        ultimateCleanupDone = true;
        if (!this.level().isClientSide && this.level() instanceof ServerLevel sl) {
            clearAllPlacedLights(sl);
            if (ownerUuid != null) {
                CyreneCombatEngine.onUltimateEnded(sl, ownerUuid, this.getId());
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.tickCount > TOTAL_DURATION_TICKS) {
            finishUltimateCleanup();
            this.discard();
            return;
        }

        if (this.level().isClientSide) {
            spawnClientParticles();
            return;
        }

        ServerLevel sl = (ServerLevel) this.level();
        // Keep light expansion & outside-in light cleanup running even if owner temporarily disconnects!
        if (this.tickCount >= IMPACT_TICK) {
            tickGroundLightField(sl);
        }

        ServerPlayer owner = ownerUuid == null ? null : sl.getServer().getPlayerList().getPlayer(ownerUuid);
        if (owner == null) return;

        // Tick 8: initial 《花与箭的舞曲》 homing crystal-feather arrow ring against hostiles
        if (this.tickCount == 8) {
            int arrows = 12;
            for (int i = 0; i < arrows; i++) {
                double ang = (Math.PI * 2.0 * i) / arrows;
                Vec3 dir = new Vec3(Math.cos(ang), 0.25, Math.sin(ang)).normalize();
                Vec3 spawn = this.position().add(dir.x * 2.0, 2.8, dir.z * 2.0);
                StarlightArrowEntity petal = StarlightArrowEntity.create(
                        sl, owner, spawn, dir.scale(2.5), baseDamage * 0.35F,
                        StarlightArrowEntity.MODE_PETAL_HOMING, getTier()
                );
                sl.addFreshEntity(petal);
            }
        }

        // Phase 2 Start (exact 10.0s): crystalline warning toll as sky ∞ begins plummeting!
        if (this.tickCount == DROP_START_TICK) {
            sl.playSound(null, getX(), getY() + 12.0, getZ(),
                    SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.3F, 1.45F);
            sl.playSound(null, getX(), getY() + 6.0, getZ(),
                    SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.4F, 0.95F);
        }

        // Phase 3 Ground Impact (tick 222): 60m Iridescent Ground Transformation + Level-15 Light Field + Massive True Damage & Max Debuffs/Buffs!
        if (this.tickCount == IMPACT_TICK) {
            collectGroundLightCandidates(sl);
            triggerGroundImpact(sl, owner);
        }

        // Ongoing 60m Iridescent Ground aura (hostiles debuffed, friendlies buffed every 2s!)
        if (this.tickCount >= IMPACT_TICK && this.tickCount % 40 == 22) {
            float rad = computeActiveGroundRadius(this.tickCount);
            if (rad > 1.0F) {
                double radSq = (double) rad * rad;
                AABB box = new AABB(this.position(), this.position()).inflate(rad, 26.0, rad);
                for (LivingEntity entity : sl.getEntitiesOfClass(LivingEntity.class, box)) {
                    double dx = entity.getX() - this.getX();
                    double dz = entity.getZ() - this.getZ();
                    if (dx * dx + dz * dz > radSq) continue;
                    if (CyreneCombatEngine.isValidHostileTarget(owner, entity)) {
                        CyreneCombatEngine.applyHostileMaxDebuffs(sl, entity, false);
                    } else if (CyreneCombatEngine.isFriendlyEntity(entity)) {
                        CyreneCombatEngine.applyFriendlyMaxBuffs(sl, entity, false);
                    }
                }
            }
        }
    }

    private void triggerGroundImpact(ServerLevel sl, ServerPlayer owner) {
        Vec3 center = this.position();
        float rad = getMaxRadius();
        double radSq = (double) rad * rad;

        // Zero block destruction: Hostiles -> True Damage + MAXED DEBUFFS (Undead HEALED!); Friendlies -> MAXED BUFFS!
        AABB box = new AABB(center, center).inflate(rad, 28.0, rad);
        for (LivingEntity entity : sl.getEntitiesOfClass(LivingEntity.class, box)) {
            double dx = entity.getX() - center.x;
            double dz = entity.getZ() - center.z;
            if (dx * dx + dz * dz > radSq) continue;
            if (CyreneCombatEngine.isValidHostileTarget(owner, entity)) {
                CyreneCombatEngine.dealStarlightDamage(sl, owner, entity, baseDamage * 1.65F, true);
                CyreneCombatEngine.applyHostileMaxDebuffs(sl, entity, true);
            } else if (CyreneCombatEngine.isFriendlyEntity(entity)) {
                CyreneCombatEngine.applyFriendlyMaxBuffs(sl, entity, true);
            }
        }

        sl.sendParticles(ParticleTypes.FIREWORK, getX(), getY() + 1.4, getZ(), 80, 14.0, 2.5, 14.0, 0.30);
        sl.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 1.2, getZ(), 96, 18.0, 2.0, 18.0, 0.20);
        sl.sendParticles(ParticleTypes.CHERRY_LEAVES, getX(), getY() + 1.6, getZ(), 110, 22.0, 2.6, 22.0, 0.14);
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.45F, 1.15F);
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.6F, 1.35F);
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 1.2F, 1.45F);
    }

    private void spawnClientParticles() {
        if (this.tickCount < DROP_START_TICK) {
            for (int i = 0; i < 3; i++) {
                double a = random.nextDouble() * Math.PI * 2.0;
                double r = random.nextDouble() * 14.0;
                this.level().addParticle(i == 0 ? ParticleTypes.END_ROD : ParticleTypes.CHERRY_LEAVES,
                        getX() + Math.cos(a) * r,
                        getY() + 20.5 + (random.nextDouble() - 0.5) * 2.5,
                        getZ() + Math.sin(a) * r,
                        0.0, -0.06, 0.0);
            }
        } else if (this.tickCount < IMPACT_TICK) {
            float t = (this.tickCount - DROP_START_TICK) / (float) (IMPACT_TICK - DROP_START_TICK);
            double curY = getY() + 22.0 * (1.0 - t * t * t);
            for (int i = 0; i < 8; i++) {
                double a = random.nextDouble() * Math.PI * 2.0;
                double r = random.nextDouble() * 6.0;
                this.level().addParticle(i % 2 == 0 ? ParticleTypes.END_ROD : ParticleTypes.CHERRY_LEAVES,
                        getX() + Math.cos(a) * r, curY + random.nextDouble() * 3.0, getZ() + Math.sin(a) * r,
                        0.0, 0.12, 0.0);
            }
        } else if (this.tickCount >= DISSOLVE_START_TICK) {
            // Shimmering sparkles peeling upward right along the outside-to-inside dissolving perimeter!
            float curR = computeActiveGroundRadius(this.tickCount);
            if (curR > 0.5F) {
                for (int i = 0; i < 16; i++) {
                    double a = random.nextDouble() * Math.PI * 2.0;
                    double r = Math.max(0.0, curR + (random.nextDouble() - 0.5) * 2.5);
                    this.level().addParticle(i % 2 == 0 ? ParticleTypes.END_ROD : ParticleTypes.CHERRY_LEAVES,
                            getX() + Math.cos(a) * r, getY() + 0.5 + random.nextDouble() * 1.8, getZ() + Math.sin(a) * r,
                            0.0, 0.09, 0.0);
                }
            }
        } else {
            // Serene rising stardust & sakura petals across the 60m iridescent ground!
            for (int i = 0; i < 9; i++) {
                double a = random.nextDouble() * Math.PI * 2.0;
                double r = Math.sqrt(random.nextDouble()) * getMaxRadius();
                this.level().addParticle(i % 2 == 0 ? ParticleTypes.END_ROD : ParticleTypes.CHERRY_LEAVES,
                        getX() + Math.cos(a) * r, getY() + 0.4 + random.nextDouble() * 2.0, getZ() + Math.sin(a) * r,
                        0.0, 0.04, 0.0);
            }
        }
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        float r = getMaxRadius() + 12.0F;
        return new AABB(getX() - r, getY() - 24.0, getZ() - r, getX() + r, getY() + 52.0, getZ() + r);
    }

    // =========================================================================
    // Real World Light-Level-15 Field (Zero block destruction, outside-in dissolve, NBT-safe!)
    // =========================================================================
    private void collectGroundLightCandidates(ServerLevel sl) {
        pendingLights.clear();
        nextPendingLightIdx = 0;

        int cx = Mth.floor(this.getX());
        int cy = Mth.floor(this.getY());
        int cz = Mth.floor(this.getZ());
        float maxR = Math.max(8.0F, getMaxRadius() - 1.0F);
        float maxRSq = maxR * maxR;
        int scanR = Mth.ceil(maxR);
        int yHigh = Math.min(sl.getMaxBuildHeight() - 4, cy + 16);
        int yLow = Math.max(sl.getMinBuildHeight() + 1, cy - 20);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos checkAir = new BlockPos.MutableBlockPos();

        for (int dx = -scanR; dx <= scanR; dx += LIGHT_GRID_STEP) {
            for (int dz = -scanR; dz <= scanR; dz += LIGHT_GRID_STEP) {
                float dSq = dx * dx + dz * dz;
                if (dSq > maxRSq) continue;

                int bx = cx + dx;
                int bz = cz + dz;
                if (!sl.isLoaded(cursor.set(bx, cy, bz))) continue;

                for (int y = yHigh; y >= yLow; y--) {
                    cursor.set(bx, y, bz);
                    BlockState st = sl.getBlockState(cursor);
                    if (st.isAir() || !st.getFluidState().isEmpty() || st.is(BlockTags.LEAVES)) continue;
                    if (st.isSolidRender(sl, cursor) || st.isCollisionShapeFullBlock(sl, cursor)) {
                        // Search 1..3 blocks above ground for the first pure AIR block (never overwrites flowers/grass/crops!)
                        for (int lift = 1; lift <= 3; lift++) {
                            checkAir.set(bx, y + lift, bz);
                            BlockState airSt = sl.getBlockState(checkAir);
                            if (airSt.is(Blocks.AIR) || airSt.is(Blocks.CAVE_AIR)) {
                                pendingLights.add(new LightNode(checkAir.immutable(), Mth.sqrt(dSq)));
                                break;
                            }
                        }
                        break;
                    }
                }
            }
        }
        pendingLights.sort(Comparator.comparingDouble(LightNode::dist));
    }

    private void tickGroundLightField(ServerLevel sl) {
        float activeR = computeActiveGroundRadius(this.tickCount);
        if (this.tickCount < DISSOLVE_START_TICK) {
            // Progressively place invisible light-level-15 blocks right behind the expanding iridescent wave!
            int budget = 26;
            BlockState light15 = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15);
            while (nextPendingLightIdx < pendingLights.size() && budget > 0) {
                LightNode node = pendingLights.get(nextPendingLightIdx);
                if (node.dist > activeR) break;
                nextPendingLightIdx++;
                if (sl.isLoaded(node.pos)) {
                    BlockState cur = sl.getBlockState(node.pos);
                    if (cur.is(Blocks.AIR) || cur.is(Blocks.CAVE_AIR)) {
                        sl.setBlock(node.pos, light15, Block.UPDATE_CLIENTS);
                        placedLights.add(node);
                        budget--;
                    }
                }
            }
        } else {
            // Progressively remove level-15 lights from OUTSIDE (60m) to INSIDE (0m) synced to visual dissolve!
            int removeBudget = 24;
            while (!placedLights.isEmpty() && removeBudget > 0) {
                LightNode farthest = placedLights.get(placedLights.size() - 1);
                if (farthest.dist <= activeR) break;
                placedLights.remove(placedLights.size() - 1);
                if (sl.isLoaded(farthest.pos) && sl.getBlockState(farthest.pos).is(Blocks.LIGHT)) {
                    sl.setBlock(farthest.pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
                removeBudget--;
            }
        }
    }

    private void clearAllPlacedLights(ServerLevel sl) {
        for (int i = placedLights.size() - 1; i >= 0; i--) {
            BlockPos pos = placedLights.get(i).pos;
            if (sl.isLoaded(pos) && sl.getBlockState(pos).is(Blocks.LIGHT)) {
                sl.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        placedLights.clear();
        pendingLights.clear();
        nextPendingLightIdx = 0;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.hasUUID("Owner")) ownerUuid = tag.getUUID("Owner");
        baseDamage = tag.getFloat("Damage");
        this.entityData.set(DATA_TIER, Math.max(3, tag.getInt("Tier")));
        this.entityData.set(DATA_MAX_RADIUS, Math.max(12.0F, tag.getFloat("MaxRadius")));
        placedLights.clear();
        if (tag.contains("PlacedLights")) {
            long[] arr = tag.getLongArray("PlacedLights");
            double ex = this.getX(), ez = this.getZ();
            for (long encoded : arr) {
                BlockPos pos = BlockPos.of(encoded);
                float d = (float) Math.hypot(pos.getX() + 0.5 - ex, pos.getZ() + 0.5 - ez);
                placedLights.add(new LightNode(pos, d));
            }
            placedLights.sort(Comparator.comparingDouble(LightNode::dist));
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
        tag.putFloat("Damage", baseDamage);
        tag.putInt("Tier", getTier());
        tag.putFloat("MaxRadius", getMaxRadius());
        if (!placedLights.isEmpty()) {
            long[] arr = new long[placedLights.size()];
            for (int i = 0; i < placedLights.size(); i++) {
                arr[i] = placedLights.get(i).pos.asLong();
            }
            tag.putLongArray("PlacedLights", arr);
        }
    }
}
