package com.cyrenebow.core;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Shared client/server target landing resolver for Cyrene's Bow Tier 3 Ultimate 《诗的「◦」誓约的「∞」》:
 * ALWAYS snaps strictly onto true ground / water surface (up to 256m drop, skipping leaves), never floating in mid-air!
 */
public final class CyreneTargetResolver {
    public static final double ULTIMATE_AIM_RANGE = 64.0;
    public static final double ULTIMATE_OPEN_SKY_DIST = 26.0;

    public record LandingPreview(Vec3 impactPos, Vec3 groundPos, boolean hitSurfaceOrEntity) {
    }

    private CyreneTargetResolver() {
    }

    public static LandingPreview resolveUltimateLanding(Level level, Player player, float partialTick) {
        Vec3 eye = partialTick >= 0.999F ? player.getEyePosition() : player.getEyePosition(partialTick);
        Vec3 look = (partialTick >= 0.999F ? player.getLookAngle() : player.getViewVector(partialTick)).normalize();
        Vec3 end = eye.add(look.scale(ULTIMATE_AIM_RANGE));

        HitResult blockHit = level.clip(new ClipContext(
                eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player
        ));
        double maxDistSq = blockHit.getType() == HitResult.Type.BLOCK
                ? eye.distanceToSqr(blockHit.getLocation())
                : ULTIMATE_AIM_RANGE * ULTIMATE_AIM_RANGE;

        AABB search = player.getBoundingBox().expandTowards(look.scale(ULTIMATE_AIM_RANGE)).inflate(2.5);
        LivingEntity bestEntity = null;
        double bestDistSq = maxDistSq;
        for (LivingEntity cand : level.getEntitiesOfClass(
                LivingEntity.class, search, e -> CyreneCombatEngine.isValidHostileTarget(player, e)
        )) {
            var clip = cand.getBoundingBox().inflate(1.25).clip(eye, end);
            if (clip.isPresent()) {
                double d2 = eye.distanceToSqr(clip.get());
                if (d2 < bestDistSq) {
                    bestDistSq = d2;
                    bestEntity = cand;
                }
            }
        }

        if (bestEntity != null) {
            Vec3 impact = partialTick >= 0.999F ? bestEntity.position() : bestEntity.getPosition(partialTick);
            Vec3 ground = findGroundBelow(level, impact.add(0.0, 0.5, 0.0), player, 256.0, impact);
            return new LandingPreview(ground, ground, true);
        }

        if (blockHit.getType() == HitResult.Type.BLOCK) {
            Vec3 hitLoc = blockHit.getLocation();
            Vec3 ground = findGroundBelow(level, hitLoc.add(0.0, 0.35, 0.0), player, 256.0, hitLoc);
            return new LandingPreview(ground, ground, true);
        }

        Vec3 skyFallback = eye.add(look.scale(ULTIMATE_OPEN_SKY_DIST));
        Vec3 ground = findGroundBelow(level, skyFallback, player, 256.0, skyFallback);
        return new LandingPreview(ground, ground, false);
    }

    public static Vec3 findGroundBelow(Level level, Vec3 start, Player context, double maxDrop, Vec3 fallback) {
        int bx = Mth.floor(start.x);
        int bz = Mth.floor(start.z);
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        int topY = Mth.clamp(Mth.floor(start.y + 0.5), minY, maxY);
        int botY = Math.max(minY, topY - Math.max(32, (int) Math.ceil(maxDrop)));

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(bx, topY, bz);
        if (!level.isLoaded(cursor)) {
            return fallback;
        }
        for (int y = topY; y >= botY; y--) {
            cursor.set(bx, y, bz);
            BlockState st = level.getBlockState(cursor);
            if (st.isAir()) continue;
            if (!st.getFluidState().isEmpty()) {
                return new Vec3(start.x, y + Mth.clamp(st.getFluidState().getHeight(level, cursor), 0.125F, 1.0F), start.z);
            }
            if (st.is(BlockTags.LEAVES)) continue;
            VoxelShape shape = st.getCollisionShape(level, cursor);
            if (!shape.isEmpty()) {
                return new Vec3(start.x, y + Math.min(1.0, shape.max(Direction.Axis.Y)), start.z);
            }
        }
        return fallback;
    }
}
