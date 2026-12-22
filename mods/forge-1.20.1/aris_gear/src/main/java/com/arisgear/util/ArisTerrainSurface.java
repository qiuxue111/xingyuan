package com.arisgear.util;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.BigDripleafBlock;
import net.minecraft.world.level.block.BigDripleafStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.SmallDripleafBlock;
import net.minecraft.world.level.block.SporeBlossomBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

/**
 * Miku/Cyrene-grade high-precision Minecraft terrain surface detector for Aris's 1000m Ultimate 『光！啊！』:
 * - Detects exact exposed top heights of solid terrain blocks (full blocks, slabs, stairs, snow layers, paths) & water surfaces.
 * - Skips non-colliding foliage (grass, flowers, crops, bushes, vines) and tree leaf canopies so the blue flowing ground
 *   carpets cleanly underneath trees instead of floating on leaves!
 * - Explicitly identifies tree trunks (`BlockTags.LOGS`) & steep terrain cliffs so ground-refracted lasers stop cleanly
 *   on trees and mountains while smoothly climbing 1–2 block hills!
 */
public final class ArisTerrainSurface {
    private ArisTerrainSurface() {
    }

    public static boolean isFoliageOrPlant(BlockState state) {
        if (state.is(BlockTags.LEAVES)
                || state.is(BlockTags.FLOWERS)
                || state.is(BlockTags.CROPS)
                || state.is(BlockTags.SAPLINGS)
                || state.is(BlockTags.REPLACEABLE_BY_TREES)) {
            return true;
        }
        Block b = state.getBlock();
        return b instanceof BushBlock
                || b instanceof VineBlock
                || b instanceof SugarCaneBlock
                || b instanceof BambooStalkBlock
                || b instanceof GrowingPlantBlock
                || b instanceof CactusBlock
                || b instanceof BigDripleafBlock
                || b instanceof BigDripleafStemBlock
                || b instanceof SmallDripleafBlock
                || b instanceof SporeBlossomBlock
                || state.is(Blocks.MOSS_CARPET)
                || state.is(Blocks.PINK_PETALS)
                || state.is(Blocks.LILY_PAD)
                || state.is(Blocks.GLOW_LICHEN);
    }

    public static boolean isTreeTrunk(BlockState state) {
        return state.is(BlockTags.LOGS);
    }

    /**
     * Returns top surface offset in [0.12..1.0] for solid terrain blocks or water surfaces (skipping leaves & plants),
     * or -1.0F if not a ground surface block.
     */
    public static float getGroundTopOffset(Level level, BlockPos pos, BlockState state, BlockPos.MutableBlockPos above) {
        if (state.isAir()) {
            return -1.0F;
        }
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) {
            above.set(pos.getX(), pos.getY() + 1, pos.getZ());
            if (!level.getBlockState(above).getFluidState().isEmpty()) {
                return -1.0F; // Underwater interior
            }
            return Mth.clamp(fluid.getHeight(level, pos), 0.125F, 1.0F);
        }
        if (isFoliageOrPlant(state)) {
            return -1.0F;
        }
        if (state.isCollisionShapeFullBlock(level, pos) || state.isSolidRender(level, pos)) {
            return 1.0F;
        }
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) {
            return -1.0F;
        }
        float maxY = (float) Math.min(1.0, shape.max(Direction.Axis.Y));
        return maxY >= 0.12F ? maxY : -1.0F;
    }

    /**
     * Scans straight down from (worldX, startY, worldZ) up to `maxDrop` blocks to find the exact ground/water surface.
     */
    public static double findGroundBelow(Level level, double worldX, double startY, double worldZ, int maxDrop) {
        if (level == null) {
            return startY;
        }
        int bx = Mth.floor(worldX);
        int bz = Mth.floor(worldZ);
        if (!level.hasChunk(bx >> 4, bz >> 4)) {
            return startY;
        }
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        int topY = Mth.clamp(Mth.floor(startY + 0.5), minY, maxY);
        int botY = Math.max(minY, topY - Math.max(16, maxDrop));

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
        for (int y = topY; y >= botY; y--) {
            pos.set(bx, y, bz);
            BlockState st = level.getBlockState(pos);
            float off = getGroundTopOffset(level, pos, st, above);
            if (off > 0.0F) {
                return y + off;
            }
        }
        return startY;
    }

    /**
     * Exact local surface height sampler around `refY` (Miku/Cyrene-style):
     * - Climbs upward if terrain is above `refY` (up to `climbUp`)
     * - Drops downward if terrain is below `refY` (up to `dropDown`)
     * - Returns Float.NaN if the chunk is unloaded or no solid surface/water exists within the vertical window!
     */
    public static float sampleSurfaceAround(
            Level level, int bx, int bz, int refY, int climbUp, int dropDown,
            BlockPos.MutableBlockPos pos, BlockPos.MutableBlockPos above
    ) {
        if (level == null || !level.hasChunk(bx >> 4, bz >> 4)) {
            return Float.NaN;
        }
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        int baseY = Mth.clamp(refY, minY, maxY);

        pos.set(bx, baseY, bz);
        BlockState baseState = level.getBlockState(pos);
        float baseOff = getGroundTopOffset(level, pos, baseState, above);
        if (baseOff > 0.0F) {
            // Inside or directly on ground -> climb up to exposed top surface!
            int topLimit = Math.min(maxY - 1, baseY + climbUp);
            int curY = baseY;
            float curOff = baseOff;
            while (curY < topLimit) {
                above.set(bx, curY + 1, bz);
                BlockState next = level.getBlockState(above);
                // Ignore tree trunks when finding floor top so trunk obstacles are handled explicitly
                if (isTreeTrunk(next)) {
                    break;
                }
                float nextOff = getGroundTopOffset(level, above, next, pos);
                if (nextOff > 0.0F) {
                    curY++;
                    curOff = nextOff;
                } else {
                    break;
                }
            }
            return curY + curOff;
        } else {
            // Above ground -> scan downward to first ground/water surface
            int botLimit = Math.max(minY, baseY - dropDown);
            for (int y = baseY - 1; y >= botLimit; y--) {
                pos.set(bx, y, bz);
                BlockState st = level.getBlockState(pos);
                if (isTreeTrunk(st)) {
                    continue;
                }
                float off = getGroundTopOffset(level, pos, st, above);
                if (off > 0.0F) {
                    return y + off;
                }
            }
            return Float.NaN;
        }
    }

    /**
     * Checks if there is a tree trunk (`BlockTags.LOGS`) standing in the beam's vertical cross-section at (bx, bz).
     */
    public static boolean hasTreeTrunkInColumn(
            Level level, int bx, int bz, int minBlockY, int maxBlockY, BlockPos.MutableBlockPos pos
    ) {
        if (level == null || !level.hasChunk(bx >> 4, bz >> 4)) {
            return false;
        }
        int lo = Math.max(level.getMinBuildHeight(), minBlockY);
        int hi = Math.min(level.getMaxBuildHeight() - 1, maxBlockY);
        for (int y = lo; y <= hi; y++) {
            pos.set(bx, y, bz);
            if (isTreeTrunk(level.getBlockState(pos))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Lightweight client/shared real-time polyline tracer mirroring ArisUltimateBeamManager's exact Rules ① & ②
     * (used for 60-240 FPS zero-stutter turret laser prediction during the 3.6s firing barrier!).
     */
    public record TracePoint(double x, double y, double z, boolean nearGround) {
    }

    public record TraceResult(List<TracePoint> points, boolean hitSolidEnd) {
    }

    public static TraceResult traceLiveBeamPreview(Level level, Vec3 muzzle, Vec3 aimDir, double maxRange) {
        List<TracePoint> out = new ArrayList<>(16);
        Vec3 dir = aimDir.normalize();
        boolean skyShot = dir.y >= 0.04;
        Vec3 hd = new Vec3(dir.x, 0.0, dir.z);
        Vec3 horizDir = hd.lengthSqr() > 1.0E-5 ? hd.normalize() : new Vec3(0.0, 0.0, 1.0);

        double beamHover = 1.65;
        double nearGroundMax = 18.0;
        double smallStepMax = 2.65;
        double mountainStop = 2.85;

        Vec3 frontier = muzzle;
        Vec3 curDir = dir;
        boolean refracted = false;
        boolean hitEnd = false;
        double curGroundY = muzzle.y - beamHover;
        double climbAccum = 0.0;
        int flatSteps = 0;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();

        float startSurf = sampleSurfaceAround(level, Mth.floor(muzzle.x), Mth.floor(muzzle.z), Mth.floor(muzzle.y), 6, 22, cursor, above);
        boolean startNear = !Float.isNaN(startSurf) && (muzzle.y - startSurf <= nearGroundMax);
        out.add(new TracePoint(muzzle.x, muzzle.y, muzzle.z, startNear));
        int maxSteps = Mth.clamp((int) Math.ceil(maxRange), 8, 1000);

        for (int step = 0; step < maxSteps; step++) {
            Vec3 next = frontier.add(curDir);
            int bx = Mth.floor(next.x);
            int bz = Mth.floor(next.z);
            if (!level.hasChunk(bx >> 4, bz >> 4)) {
                break;
            }

            if (skyShot) {
                int by = Mth.floor(next.y);
                if (by >= level.getMinBuildHeight() && by < level.getMaxBuildHeight()) {
                    cursor.set(bx, by, bz);
                    BlockState st = level.getBlockState(cursor);
                    if (!st.isAir() && st.getFluidState().isEmpty() && !isFoliageOrPlant(st)
                            && !st.getCollisionShape(level, cursor).isEmpty()) {
                        frontier = next;
                        hitEnd = true;
                        break;
                    }
                }
                frontier = next;
                continue;
            }

            if (!refracted) {
                int by = Mth.floor(next.y);
                if (hasTreeTrunkInColumn(level, bx, bz, by - 1, by + 1, cursor)) {
                    frontier = next;
                    hitEnd = true;
                    break;
                }
                float surfY = sampleSurfaceAround(level, bx, bz, by, 12, 22, cursor, above);
                if (!Float.isNaN(surfY) && next.y <= surfY + beamHover) {
                    int ax = Mth.floor(next.x + horizDir.x * 1.5);
                    int az = Mth.floor(next.z + horizDir.z * 1.5);
                    float aheadSurf = sampleSurfaceAround(level, ax, az, Mth.floor(surfY), 10, 6, cursor, above);
                    double hoverY = (curDir.y > -0.025 && step < 5)
                            ? Math.max(next.y, surfY + 1.05)
                            : (surfY + beamHover);
                    Vec3 contact = new Vec3(next.x, hoverY, next.z);
                    frontier = contact;
                    curGroundY = surfY;
                    out.add(new TracePoint(contact.x, contact.y, contact.z, true));
                    if (!Float.isNaN(aheadSurf) && (aheadSurf - surfY) >= mountainStop) {
                        hitEnd = true;
                        break;
                    }
                    refracted = true;
                    curDir = horizDir;
                    continue;
                }
                frontier = next;
                continue;
            }

            int refG = Mth.floor(curGroundY);
            if (hasTreeTrunkInColumn(level, bx, bz, refG, refG + 4, cursor)) {
                frontier = new Vec3(next.x, frontier.y, next.z);
                hitEnd = true;
                break;
            }
            float nextSurf = sampleSurfaceAround(level, bx, bz, refG, 10, 14, cursor, above);
            if (Float.isNaN(nextSurf)) {
                frontier = new Vec3(next.x, frontier.y, next.z);
                refracted = false;
                continue;
            }
            double rise = nextSurf - curGroundY;
            if (rise >= mountainStop) {
                frontier = new Vec3(next.x, frontier.y, next.z);
                hitEnd = true;
                break;
            }
            double targetY;
            if (rise > 0.10 && rise <= smallStepMax) {
                climbAccum += rise;
                flatSteps = 0;
                if (climbAccum >= mountainStop) {
                    frontier = new Vec3(next.x, frontier.y, next.z);
                    hitEnd = true;
                    break;
                }
                curGroundY = nextSurf;
                targetY = nextSurf + beamHover;
            } else if (rise < -2.8) {
                climbAccum = 0.0;
                flatSteps = 0;
                targetY = frontier.y;
                if (targetY - nextSurf > nearGroundMax) {
                    refracted = false;
                }
            } else {
                if (rise <= -0.35) {
                    climbAccum = Math.max(0.0, climbAccum + rise);
                    flatSteps = 0;
                } else if (++flatSteps >= 5) {
                    climbAccum = Math.max(0.0, climbAccum - 1.0);
                    flatSteps = 0;
                }
                curGroundY = nextSurf;
                targetY = nextSurf + beamHover;
            }
            Vec3 stepped = new Vec3(next.x, targetY, next.z);
            if (Math.abs(targetY - frontier.y) >= 0.40 && out.size() < 64) {
                out.add(new TracePoint(stepped.x, stepped.y, stepped.z, true));
            }
            frontier = stepped;
        }

        TracePoint last = out.get(out.size() - 1);
        if (Math.abs(last.x - frontier.x) + Math.abs(last.y - frontier.y) + Math.abs(last.z - frontier.z) > 0.1) {
            float endSurf = sampleSurfaceAround(level, Mth.floor(frontier.x), Mth.floor(frontier.z), Mth.floor(frontier.y), 6, 22, cursor, above);
            boolean endNear = !Float.isNaN(endSurf) && (frontier.y - endSurf <= nearGroundMax);
            out.add(new TracePoint(frontier.x, frontier.y, frontier.z, endNear));
        }
        return new TraceResult(out, hitEnd);
    }
}
