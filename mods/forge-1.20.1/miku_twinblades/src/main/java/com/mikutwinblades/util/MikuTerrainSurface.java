package com.mikutwinblades.util;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * High-precision terrain surface sampler for Miku Sound Domain & Ground Sonic Ripples:
 * - Detects true block top surfaces (full blocks, slabs, stairs, paths, snow layers, and water surfaces)
 * - Skips non-colliding foliage (grass, flowers, torches) and tree leaf canopies so rings hug the ground cleanly
 * - Automatically ray-drops downward up to 192 blocks when the player is flying high in the sky
 * - Provides a zero-allocation 2048-slot client render cache (refreshed every 4 ticks) for silky 60-240 FPS rendering
 */
public final class MikuTerrainSurface {
    public static final int MAX_FLY_GROUND_DROP = 192;
    private static final int LOCAL_CLIMB_UP = 28;
    private static final int LOCAL_DROP_DOWN = 32;

    private static final int CACHE_SIZE = 2048;
    private static final int CACHE_MASK = CACHE_SIZE - 1;
    private static final long[] CACHE_KEYS = new long[CACHE_SIZE];
    private static final double[] CACHE_VALS = new double[CACHE_SIZE];
    private static final long[] CACHE_TICKS = new long[CACHE_SIZE];
    private static final BlockPos.MutableBlockPos CLIENT_POS = new BlockPos.MutableBlockPos();
    private static final BlockPos.MutableBlockPos CLIENT_ABOVE = new BlockPos.MutableBlockPos();
    private static Level lastCacheLevel = null;

    private MikuTerrainSurface() {
    }

    /**
     * Scans straight down from (worldX, startY, worldZ) to find the exact top of the ground block (or water surface)
     * directly underneath the player — works whether walking, jumping, or flying high in the sky!
     * Falls back cleanly to startY if hovering over the Void.
     */
    public static double findGroundBelow(Level level, double worldX, double startY, double worldZ, int maxDrop) {
        if (level == null) {
            return startY;
        }
        int bx = Mth.floor(worldX);
        int bz = Mth.floor(worldZ);
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        int topY = Mth.clamp(Mth.floor(startY + 0.5), minY, maxY);
        int botY = Math.max(minY, topY - Math.max(16, maxDrop));

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(bx, topY, bz);
        if (!level.isLoaded(pos)) {
            return startY;
        }
        BlockPos.MutableBlockPos abovePos = new BlockPos.MutableBlockPos();
        int playerStandY = Mth.floor(startY - 0.05);

        for (int y = topY; y >= botY; y--) {
            pos.set(bx, y, bz);
            BlockState state = level.getBlockState(pos);
            // Allow standing directly on leaves, otherwise pass through tree canopies when flying overhead
            boolean allowLeaves = (y >= playerStandY - 1 && y <= playerStandY + 1);
            double off = sampleBlockTopOffset(level, pos, state, abovePos, allowLeaves);
            if (off >= 0.0) {
                return y + off;
            }
        }
        return startY;
    }

    /**
     * Server-safe local surface height tracker around refY:
     * - Climbs up hills, stairs, and blocks if terrain rises above refY (up to +16 blocks)
     * - Drops down into valleys, slopes, and water surfaces if terrain falls below refY (up to -28 blocks)
     * - Stays on the floor underneath roofs/caves/tree canopies instead of jumping onto ceilings!
     */
    public static double sampleTerrainSurfaceY(Level level, double worldX, double worldZ, double refY) {
        if (level == null) {
            return refY;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos abovePos = new BlockPos.MutableBlockPos();
        return sampleInternal(level, Mth.floor(worldX), Mth.floor(worldZ), refY, pos, abovePos);
    }

    /**
     * Ultra-fast zero-allocation client-render-thread cached surface sampler (refreshes every 4 game ticks = 0.2s).
     */
    public static double sampleClientSurfaceY(Level level, double worldX, double worldZ, double refY) {
        if (level == null) {
            return refY;
        }
        if (lastCacheLevel != level) {
            lastCacheLevel = level;
            for (int i = 0; i < CACHE_SIZE; i++) {
                CACHE_TICKS[i] = Long.MIN_VALUE;
            }
        }

        int bx = Mth.floor(worldX);
        int bz = Mth.floor(worldZ);
        int refBucket = Mth.floor(refY) >> 2;
        long key = (((long) bx & 0x3FFFFFFL) << 38)
                | (((long) bz & 0x3FFFFFFL) << 12)
                | ((long) refBucket & 0xFFFL);
        int slot = (int) (((key ^ (key >>> 30)) * 0xBF58476D1CE4E5B9L) >>> 53) & CACHE_MASK;

        long now = level.getGameTime();
        long stamp = CACHE_TICKS[slot];
        if (CACHE_KEYS[slot] == key && stamp != Long.MIN_VALUE && now >= stamp && (now - stamp) <= 4L) {
            return CACHE_VALS[slot];
        }

        double surfaceY = sampleInternal(level, bx, bz, refY, CLIENT_POS, CLIENT_ABOVE);
        CACHE_KEYS[slot] = key;
        CACHE_VALS[slot] = surfaceY;
        CACHE_TICKS[slot] = now;
        return surfaceY;
    }

    private static double sampleInternal(
            Level level, int bx, int bz, double refY,
            BlockPos.MutableBlockPos pos, BlockPos.MutableBlockPos abovePos
    ) {
        int minY = level.getMinBuildHeight();
        int maxY = level.getMaxBuildHeight() - 1;
        int baseY = Mth.clamp(Mth.floor(refY - 0.05), minY, maxY);

        pos.set(bx, baseY, bz);
        if (!level.isLoaded(pos)) {
            return refY;
        }

        BlockState baseState = level.getBlockState(pos);
        if (isGroundOrFluid(level, pos, baseState, false)) {
            // Terrain is at or ABOVE refY -> climb upward to the exposed top surface!
            int topLimit = Math.min(maxY, baseY + LOCAL_CLIMB_UP);
            int curY = baseY;
            BlockState curState = baseState;
            while (curY < topLimit) {
                abovePos.set(bx, curY + 1, bz);
                BlockState nextState = level.getBlockState(abovePos);
                if (isGroundOrFluid(level, abovePos, nextState, false)) {
                    curY++;
                    curState = nextState;
                } else {
                    break;
                }
            }
            pos.set(bx, curY, bz);
            double off = computeTopOffset(level, pos, curState);
            return curY + off;
        } else {
            // Terrain is BELOW refY -> scan downward to the first ground block or water surface!
            int botLimit = Math.max(minY, baseY - LOCAL_DROP_DOWN);
            for (int y = baseY - 1; y >= botLimit; y--) {
                pos.set(bx, y, bz);
                BlockState st = level.getBlockState(pos);
                double off = sampleBlockTopOffset(level, pos, st, abovePos, false);
                if (off >= 0.0) {
                    return y + off;
                }
            }
            return refY;
        }
    }

    private static boolean isGroundOrFluid(Level level, BlockPos pos, BlockState state, boolean allowLeaves) {
        if (state.isAir()) {
            return false;
        }
        if (!state.getFluidState().isEmpty()) {
            return true;
        }
        if (!allowLeaves && state.is(BlockTags.LEAVES)) {
            return false;
        }
        return !state.getCollisionShape(level, pos).isEmpty();
    }

    private static double sampleBlockTopOffset(
            Level level, BlockPos pos, BlockState state,
            BlockPos.MutableBlockPos abovePos, boolean allowLeaves
    ) {
        if (state.isAir()) {
            return -1.0;
        }
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) {
            abovePos.set(pos.getX(), pos.getY() + 1, pos.getZ());
            if (!level.getBlockState(abovePos).getFluidState().isEmpty()) {
                return -1.0; // Underwater interior, wait for surface
            }
            return Mth.clamp(fluid.getHeight(level, pos), 0.125F, 1.0F);
        }
        if (!allowLeaves && state.is(BlockTags.LEAVES)) {
            return -1.0;
        }
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) {
            return -1.0;
        }
        // Clamp to 1.0 so fences/walls (whose collision height is 1.5) don't float half a block in mid-air!
        return Math.min(1.0, shape.max(Direction.Axis.Y));
    }

    private static double computeTopOffset(Level level, BlockPos pos, BlockState state) {
        FluidState fluid = state.getFluidState();
        if (!fluid.isEmpty()) {
            return Mth.clamp(fluid.getHeight(level, pos), 0.125F, 1.0F);
        }
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) {
            return 1.0;
        }
        return Math.min(1.0, shape.max(Direction.Axis.Y));
    }

    /**
     * Computes exact interpolation fraction t in [0.12, 0.88] where horizontal segment (x0,z0)->(x1,z1)
     * crosses the integer block wall between (floor(x0),floor(z0)) and (floor(x1),floor(z1)),
     * nudged 3.5cm toward the LOWER block side so vertical step-outlines hug block walls without z-fighting!
     */
    public static float computeBlockWallEdgeT(double x0, double z0, double x1, double z1, boolean rising) {
        int bx0 = Mth.floor(x0), bz0 = Mth.floor(z0);
        int bx1 = Mth.floor(x1), bz1 = Mth.floor(z1);
        double dx = x1 - x0;
        double dz = z1 - z0;
        double segLen = Math.sqrt(dx * dx + dz * dz);
        if (segLen < 1.0E-4) {
            return 0.5F;
        }

        double bestT = -1.0;
        if (bx0 != bx1 && Math.abs(dx) > 1.0E-5) {
            double xPlane = (bx1 > bx0) ? bx1 : bx0;
            double tx = (xPlane - x0) / dx;
            if (tx > 0.04 && tx < 0.96) {
                bestT = tx;
            }
        }
        if (bz0 != bz1 && Math.abs(dz) > 1.0E-5) {
            double zPlane = (bz1 > bz0) ? bz1 : bz0;
            double tz = (zPlane - z0) / dz;
            if (tz > 0.04 && tz < 0.96) {
                if (bestT < 0.0) {
                    bestT = tz;
                } else {
                    // When crossing diagonally across a corner, pick the wall closer to the taller block entry
                    bestT = rising ? Math.max(bestT, tz) : Math.min(bestT, tz);
                }
            }
        }

        double t = (bestT >= 0.0) ? bestT : 0.5;
        double nudge = 0.038 / segLen;
        t = rising ? (t - nudge) : (t + nudge);
        return Mth.clamp((float) t, 0.08F, 0.92F);
    }
}
