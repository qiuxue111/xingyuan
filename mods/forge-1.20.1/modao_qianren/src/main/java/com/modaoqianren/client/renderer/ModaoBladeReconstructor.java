package com.modaoqianren.client.renderer;

import com.modaoqianren.client.ModaoQianrenClient;
import com.modaoqianren.core.ModaoClientState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Fine-shard sequential fly-in blade assembly with curved translucent violet comet tails:
 * - Tessellates the real baked modao_blade.obj into ~52 fine irregular Voronoi crystal flakes
 *   matching the fine fracture scale of modao_blade.png (~1/3 the size of the earlier 20-piece chunks).
 * - Starts ONLY after all Stage 1 / Stage 2 / Stage 3 motions and flying shards have completely ended.
 * - 1.5x faster overall return (1.72s total) with tightly staggered single-file flight (~2 flakes airborne at once)
 *   and a smooth two-layer curved amethyst light-ribbon tail that streams behind each returning flake and slips into the socket!
 */
public final class ModaoBladeReconstructor {
    private static final double PRE_DELAY_SEC = 0.36;     // Hold bare hilt steady in idle before Shard #1 darts in!
    private static final double ASSEMBLY_SEC = 1.72;      // 1.5x faster active assembly across all ~55 fine shards
    public static final double TOTAL_DURATION_SEC = PRE_DELAY_SEC + ASSEMBLY_SEC;
    private static final float PRE_DELAY_FRAC = (float) (PRE_DELAY_SEC / TOTAL_DURATION_SEC);
    private static final int LONGITUDINAL_ROWS = 29;      // 8 fine lower-edge slices + ~23 dual-column main blade rows -> ~55 fine flakes
    private static final float FLIGHT_SPAN = 0.048F;      // ~82ms silky arc flight per small shard (~5-12 frames at 60-144 FPS)
    private static final float TAIL_LAG_T = 0.62F;        // Tail extends 62% of the shard's flight arc behind it
    private static final float TAIL_CATCHUP_T = 1.24F;    // Tail cleanly slips into the blade socket right after shard lands
    private static final int TAIL_SEGMENTS = 6;
    private static final float POST_SNAP_GLINT_SPAN = 0.032F;
    private static final Matrix4f IDENTITY_MAT = new Matrix4f();

    private static final class Vert {
        final float x, y, z, u, v, nx, ny, nz;

        Vert(float x, float y, float z, float u, float v, float nx, float ny, float nz) {
            this.x = x; this.y = y; this.z = z;
            this.u = u; this.v = v;
            this.nx = nx; this.ny = ny; this.nz = nz;
        }

        static Vert lerp(Vert a, Vert b, float t) {
            return new Vert(
                    Mth.lerp(t, a.x, b.x), Mth.lerp(t, a.y, b.y), Mth.lerp(t, a.z, b.z),
                    Mth.lerp(t, a.u, b.u), Mth.lerp(t, a.v, b.v),
                    Mth.lerp(t, a.nx, b.nx), Mth.lerp(t, a.ny, b.ny), Mth.lerp(t, a.nz, b.nz)
            );
        }
    }

    private static final class ShardCell {
        final float seedY;
        final float seedZ;
        final List<Vert[]> quads = new ArrayList<>();

        // Exact cell geometric centroid & deterministic incoming flight curve (local OBJ space)
        float cx, cy, cz;
        float spawnOx, spawnOy, spawnOz;
        float arcX, arcY, arcZ;
        float axisX, axisY, axisZ;
        float initAngleRad;
        float startProgress;
        float endProgress;

        ShardCell(float seedY, float seedZ) {
            this.seedY = seedY;
            this.seedZ = seedZ;
        }

        /** Evaluates the shard centroid's exact curved flight position in local OBJ space for t in [0..1]. */
        void evalPos(float t, Vector3f out) {
            t = Mth.clamp(t, 0.0F, 1.0F);
            float inv = 1.0F - t;
            float easeOut = 1.0F - inv * inv * inv;
            float rem = 1.0F - easeOut;
            float arc = Mth.sin(t * Mth.PI);
            out.set(
                    this.cx + this.spawnOx * rem + this.arcX * arc,
                    this.cy + this.spawnOy * rem + this.arcY * arc,
                    this.cz + this.spawnOz * rem + this.arcZ * arc
            );
        }
    }

    private static BakedModel cachedSourceModel = null;
    private static ShardCell[] cachedCells = null;

    private ModaoBladeReconstructor() {
    }

    private static ShardCell[] getOrBuildCells() {
        BakedModel bladeModel = Minecraft.getInstance().getModelManager().getModel(ModaoQianrenClient.BLADE_ONLY_MODEL);
        if (bladeModel == null) {
            return null;
        }
        if (cachedCells != null && cachedSourceModel == bladeModel) {
            return cachedCells;
        }

        List<Vert[]> baseTris = new ArrayList<>();
        RandomSource rand = RandomSource.create(42L);
        collectQuads(bladeModel.getQuads(null, null, rand, ModelData.EMPTY, RenderType.translucent()), baseTris);
        for (Direction dir : Direction.values()) {
            collectQuads(bladeModel.getQuads(null, dir, rand, ModelData.EMPTY, RenderType.translucent()), baseTris);
        }
        if (baseTris.isEmpty()) {
            collectQuads(bladeModel.getQuads(null, null, rand, ModelData.EMPTY, null), baseTris);
        }

        if (baseTris.isEmpty()) {
            return null;
        }

        float minY = Float.POSITIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        float minZ = Float.POSITIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
        float[] triMinY = new float[baseTris.size()];
        float[] triMaxY = new float[baseTris.size()];
        for (int t = 0; t < baseTris.size(); t++) {
            Vert[] tri = baseTris.get(t);
            float tLo = Float.POSITIVE_INFINITY, tHi = Float.NEGATIVE_INFINITY;
            for (Vert v : tri) {
                minY = Math.min(minY, v.y);
                maxY = Math.max(maxY, v.y);
                minZ = Math.min(minZ, v.z);
                maxZ = Math.max(maxZ, v.z);
                tLo = Math.min(tLo, v.y);
                tHi = Math.max(tHi, v.y);
            }
            triMinY[t] = tLo;
            triMaxY[t] = tHi;
        }
        float totalLen = maxY - minY;
        float band = totalLen / LONGITUDINAL_ROWS;
        float width = maxZ - minZ;
        if (width < 1e-6F || band < 1e-6F) {
            return null;
        }

        // Generate ~55 fine irregular crystal seeds strictly ordered from hilt guard up to 20° chisel tip:
        // - Lower narrow cutting-edge zone next to black demon ricasso (0 .. 0.18 of blade): 8 fine slices so the base builds cleanly from 0!
        // - Main purple crystal blade (0.18 .. 0.96): 2 staggered edge/spine seeds per row!
        // - Final tip row: 1 crisp tip seed on the +Z spine tip
        Random rng = new Random(907731L);
        List<ShardCell> seedList = new ArrayList<>(LONGITUDINAL_ROWS * 2 + 4);
        int lowerSlices = 8;
        float lowerTopY = minY + 0.18F * totalLen;
        float lowerStep = (lowerTopY - minY) / lowerSlices;
        for (int k = 0; k < lowerSlices; k++) {
            float lf = (k + 0.5F) / lowerSlices;
            float sy = minY + (k + 0.5F + (rng.nextFloat() - 0.5F) * 0.28F) * lowerStep;
            float across = Mth.lerp(lf, 0.16F, 0.34F);
            float sz = minZ + (across + (rng.nextFloat() - 0.5F) * 0.08F) * width;
            seedList.add(new ShardCell(sy, sz));
        }
        for (int r = 0; r < LONGITUDINAL_ROWS; r++) {
            float yFrac = (r + 0.5F) / LONGITUDINAL_ROWS;
            if (yFrac < 0.18F) {
                continue;
            }
            if (r == LONGITUDINAL_ROWS - 1) {
                float sy = minY + (r + 0.55F) * band;
                float sz = minZ + (0.82F + (rng.nextFloat() - 0.5F) * 0.10F) * width;
                seedList.add(new ShardCell(sy, sz));
            } else {
                // Two fine shards across the blade width with alternating order & organic stagger
                boolean edgeFirst = (r % 2 == 0);
                float a0 = edgeFirst ? 0.25F : 0.75F;
                float a1 = edgeFirst ? 0.75F : 0.25F;
                float sy0 = minY + (r + 0.34F + (rng.nextFloat() - 0.5F) * 0.26F) * band;
                float sz0 = minZ + (a0 + (rng.nextFloat() - 0.5F) * 0.14F) * width;
                seedList.add(new ShardCell(sy0, sz0));

                float sy1 = minY + (r + 0.68F + (rng.nextFloat() - 0.5F) * 0.26F) * band;
                float sz1 = minZ + (a1 + (rng.nextFloat() - 0.5F) * 0.14F) * width;
                seedList.add(new ShardCell(sy1, sz1));
            }
        }

        // Exact spatial-bounded Voronoi clipping (fast <2ms build once per resource reload!)
        ShardCell[] allCells = seedList.toArray(ShardCell[]::new);
        float zWeight = 1.35F * band / width;
        float zWeightSq = zWeight * zWeight;
        float neighborSpanY = 4.5F * band;
        float triSpanY = 2.8F * band;

        List<ShardCell> nonEmpty = new ArrayList<>(allCells.length);
        for (int i = 0; i < allCells.length; i++) {
            ShardCell ci = allCells[i];
            for (int t = 0; t < baseTris.size(); t++) {
                if (triMaxY[t] < ci.seedY - triSpanY || triMinY[t] > ci.seedY + triSpanY) {
                    continue;
                }
                Vert[] tri = baseTris.get(t);
                List<Vert> poly = new ArrayList<>(8);
                poly.add(tri[0]);
                poly.add(tri[1]);
                poly.add(tri[2]);

                for (int j = 0; j < allCells.length; j++) {
                    if (j == i) continue;
                    ShardCell cj = allCells[j];
                    if (Math.abs(ci.seedY - cj.seedY) > neighborSpanY) continue;
                    float dy = ci.seedY - cj.seedY;
                    float dz = (ci.seedZ - cj.seedZ) * zWeightSq;
                    float midY = 0.5F * (ci.seedY + cj.seedY);
                    float midZ = 0.5F * (ci.seedZ + cj.seedZ);
                    float d = -(dy * midY + dz * midZ);
                    poly = clipPlane(poly, 0.0F, dy, dz, d);
                    if (poly.size() < 3) {
                        break;
                    }
                }
                if (poly.size() >= 3) {
                    fanToQuads(poly, ci.quads);
                }
            }
            if (!ci.quads.isEmpty()) {
                nonEmpty.add(ci);
            }
        }

        if (nonEmpty.isEmpty()) {
            return null;
        }

        // Sort strictly base-to-tip by true cell centroid Y so fine shards assemble crisply upward!
        int total = nonEmpty.size();
        for (ShardCell c : nonEmpty) {
            double sx = 0.0, sy = 0.0, sz = 0.0;
            int cnt = 0;
            for (Vert[] q : c.quads) {
                for (int k = 0; k < 4; k++) {
                    sx += q[k].x;
                    sy += q[k].y;
                    sz += q[k].z;
                    cnt++;
                }
            }
            c.cx = (float) (sx / Math.max(1, cnt));
            c.cy = (float) (sy / Math.max(1, cnt));
            c.cz = (float) (sz / Math.max(1, cnt));
        }
        nonEmpty.sort((a, b) -> Float.compare(a.cy, b.cy));

        // Tightly staggered single-file flight slots across [0 .. 1] with slightly unhurried start at the guard
        // (18% wider launch spacing on the first base shards so Shard #1, #2, #3 read crisply from 0, then brisk rush to tip!)
        float startMax = Math.max(0.01F, 1.0F - FLIGHT_SPAN);
        for (int idx = 0; idx < total; idx++) {
            ShardCell c = nonEmpty.get(idx);
            float u = (total > 1) ? ((float) idx / (float) (total - 1)) : 0.0F;
            float paced = 1.18F * u - 0.18F * u * u;
            float start = startMax * paced;
            c.startProgress = start;
            c.endProgress = Math.min(1.0F, start + FLIGHT_SPAN);

            // Alternating left/right + forward-upper spawn offsets in local OBJ space (~0.24..0.46m in 1P view)
            float side = (idx % 2 == 0) ? 1.0F : -1.0F;
            c.spawnOx = side * (0.50F + rng.nextFloat() * 0.48F);
            c.spawnOy = 0.18F + rng.nextFloat() * 0.40F;
            c.spawnOz = -0.56F + rng.nextFloat() * 0.36F;

            // Graceful swooping curve so each tiny flake + its violet comet tail arcs cleanly into the blade!
            c.arcX = -side * (0.07F + rng.nextFloat() * 0.09F);
            c.arcY = 0.14F + rng.nextFloat() * 0.10F;
            c.arcZ = -0.10F + (rng.nextFloat() - 0.5F) * 0.10F;

            float ax = (rng.nextFloat() - 0.5F) * 2.0F;
            float ay = (rng.nextFloat() - 0.5F) * 2.0F;
            float az = (rng.nextFloat() - 0.5F) * 2.0F;
            float alen = Mth.sqrt(ax * ax + ay * ay + az * az);
            if (alen < 1e-4F) {
                ax = 0.0F; ay = 1.0F; az = 0.0F;
            } else {
                ax /= alen; ay /= alen; az /= alen;
            }
            c.axisX = ax;
            c.axisY = ay;
            c.axisZ = az;
            c.initAngleRad = (float) Math.toRadians((80.0F + rng.nextFloat() * 80.0F) * (rng.nextBoolean() ? 1.0F : -1.0F));
        }

        cachedSourceModel = bladeModel;
        cachedCells = nonEmpty.toArray(ShardCell[]::new);
        return cachedCells;
    }

    private static void collectQuads(List<BakedQuad> quads, List<Vert[]> outTris) {
        for (BakedQuad q : quads) {
            int[] data = q.getVertices();
            if (data.length < 32) continue;
            Vert v0 = unpackVert(data, 0);
            Vert v1 = unpackVert(data, 8);
            Vert v2 = unpackVert(data, 16);
            Vert v3 = unpackVert(data, 24);
            if (!isDegenerate(v0, v1, v2)) {
                outTris.add(new Vert[] {v0, v1, v2});
            }
            if (!isDegenerate(v0, v2, v3)) {
                outTris.add(new Vert[] {v0, v2, v3});
            }
        }
    }

    private static Vert unpackVert(int[] data, int off) {
        float x = Float.intBitsToFloat(data[off]);
        float y = Float.intBitsToFloat(data[off + 1]);
        float z = Float.intBitsToFloat(data[off + 2]);
        float u = Float.intBitsToFloat(data[off + 4]);
        float v = Float.intBitsToFloat(data[off + 5]);
        int packedNorm = data[off + 7];
        float nx = ((byte) (packedNorm & 0xFF)) / 127.0F;
        float ny = ((byte) ((packedNorm >> 8) & 0xFF)) / 127.0F;
        float nz = ((byte) ((packedNorm >> 16) & 0xFF)) / 127.0F;
        float len = Mth.sqrt(nx * nx + ny * ny + nz * nz);
        if (len > 1e-4F) {
            nx /= len; ny /= len; nz /= len;
        } else {
            nx = 0.0F; ny = 1.0F; nz = 0.0F;
        }
        return new Vert(x, y, z, u, v, nx, ny, nz);
    }

    private static boolean isDegenerate(Vert a, Vert b, Vert c) {
        float abx = b.x - a.x, aby = b.y - a.y, abz = b.z - a.z;
        float acx = c.x - a.x, acy = c.y - a.y, acz = c.z - a.z;
        float cx = aby * acz - abz * acy;
        float cy = abz * acx - abx * acz;
        float cz = abx * acy - aby * acx;
        return (cx * cx + cy * cy + cz * cz) < 1.0E-22F;
    }

    /** Sutherland-Hodgman half-space clip keeping points where ax*x + ay*y + az*z + d >= 0. */
    private static List<Vert> clipPlane(List<Vert> poly, float ax, float ay, float az, float d) {
        List<Vert> out = new ArrayList<>(poly.size() + 1);
        int count = poly.size();
        for (int i = 0; i < count; i++) {
            Vert cur = poly.get(i);
            Vert nxt = poly.get((i + 1) % count);
            float dc = ax * cur.x + ay * cur.y + az * cur.z + d;
            float dn = ax * nxt.x + ay * nxt.y + az * nxt.z + d;
            boolean inC = dc >= 0.0F;
            boolean inN = dn >= 0.0F;
            if (inC) {
                out.add(cur);
            }
            if (inC != inN) {
                float denom = dc - dn;
                float t = Mth.clamp(dc / denom, 0.0F, 1.0F);
                out.add(Vert.lerp(cur, nxt, t));
            }
        }
        return out;
    }

    private static void fanToQuads(List<Vert> poly, List<Vert[]> outQuads) {
        Vert root = poly.get(0);
        int i = 1;
        while (i + 1 < poly.size()) {
            if (i + 2 < poly.size()) {
                outQuads.add(new Vert[] {root, poly.get(i), poly.get(i + 1), poly.get(i + 2)});
                i += 2;
            } else {
                outQuads.add(new Vert[] {root, poly.get(i), poly.get(i + 1), poly.get(i + 1)});
                i += 1;
            }
        }
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    public static void renderOverlay(LivingEntity entity, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        float rawProgress = ModaoClientState.sampleReconstructProgress(entity.getId());
        if (rawProgress < 0.0F) {
            return;
        }
        // Hold the bare shattered hilt steady for 0.36s after all actions end so the player ALWAYS watches Shard #1 start from 0!
        if (rawProgress < PRE_DELAY_FRAC) {
            return;
        }
        float progress = Mth.clamp((rawProgress - PRE_DELAY_FRAC) / (1.0F - PRE_DELAY_FRAC), 0.0F, 1.0F);

        ShardCell[] cells = getOrBuildCells();
        if (cells == null || cells.length == 0) {
            return;
        }

        // Count fully locked pieces and trigger crisp ascending crystal chimes!
        int lockedCount = 0;
        for (ShardCell c : cells) {
            if (progress >= c.endProgress) {
                lockedCount++;
            } else {
                break;
            }
        }
        int newlyLocked = ModaoClientState.consumeReconstructPieceSnap(entity.getId(), lockedCount);
        if (newlyLocked > 0) {
            boolean isFinal = newlyLocked >= cells.length;
            if (isFinal) {
                entity.level().playLocalSound(
                        entity.getX(), entity.getY(), entity.getZ(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
                        0.78F, 1.90F, false
                );
                entity.level().playLocalSound(
                        entity.getX(), entity.getY(), entity.getZ(),
                        SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.PLAYERS,
                        0.45F, 1.58F, false
                );
            } else if (newlyLocked == 1 || (newlyLocked % 4 == 0)) {
                float pitch = 1.22F + 0.68F * ((float) newlyLocked / (float) cells.length);
                entity.level().playLocalSound(
                        entity.getX(), entity.getY(), entity.getZ(),
                        SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
                        0.24F, pitch, false
                );
            }
        }

        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        VertexConsumer vc = bufferSource.getBuffer(ModaoRenderTypes.CRYSTAL_SHARD);
        Vector3f tmpPos = new Vector3f();
        Vector3f tmpNorm = new Vector3f();
        Vector3f outNorm = new Vector3f();
        Quaternionf spin = new Quaternionf();

        List<ShardCell> activeTrailCells = new ArrayList<>(6);

        // 1. Render locked fine shards flush on the blade + the 1-2 active small flakes flying in!
        for (int c = 0; c < cells.length; c++) {
            ShardCell cell = cells[c];
            if (progress <= cell.startProgress) {
                break;
            }

            float span = Math.max(1e-4F, cell.endProgress - cell.startProgress);
            float rawT = (progress - cell.startProgress) / span;
            if (rawT > 0.04F && rawT < TAIL_CATCHUP_T) {
                activeTrailCells.add(cell);
            }

            int light = LightTexture.FULL_BRIGHT;

            if (progress >= cell.endProgress) {
                float post = (progress - cell.endProgress) / POST_SNAP_GLINT_SPAN;
                float glint = (post >= 0.0F && post < 1.0F) ? (1.0F - post) * (1.0F - post) : 0.0F;
                float r = 1.0F;
                float g = Mth.lerp(glint, 1.0F, 0.86F);
                float b = 1.0F;

                for (Vert[] q : cell.quads) {
                    for (int k = 0; k < 4; k++) {
                        Vert v = q[k];
                        VertexMatrices.normal(pose).transform(v.nx, v.ny, v.nz, outNorm);
                        vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(mat), v.x, v.y, v.z)
                                .color(r, g, b, 1.0F)
                                .uv(v.u, v.v)
                                .overlayCoords(OverlayTexture.NO_OVERLAY)
                                .uv2(light)
                                .normal(outNorm.x, outNorm.y, outNorm.z).endVertex();
                    }
                }
            } else {
                float localT = Mth.clamp(rawT, 0.0F, 1.0F);
                float inv = 1.0F - localT;
                float easeOut = 1.0F - inv * inv * inv;
                float rem = 1.0F - easeOut;
                float arc = Mth.sin(localT * Mth.PI);

                float ox = cell.spawnOx * rem + cell.arcX * arc;
                float oy = cell.spawnOy * rem + cell.arcY * arc;
                float oz = cell.spawnOz * rem + cell.arcZ * arc;
                // Keep flying crystal shard delicate and crisp as it zips into its slot
                float scale = 0.68F + 0.32F * easeOut;
                float alpha = smooth(localT / 0.18F);
                if (alpha <= 0.015F) {
                    continue;
                }

                spin.fromAxisAngleRad(cell.axisX, cell.axisY, cell.axisZ, cell.initAngleRad * rem);

                float airFlash = 0.20F * (1.0F - easeOut);
                float r = Math.min(1.0F, 0.94F + airFlash);
                float g = Math.min(1.0F, 0.85F + airFlash * 0.85F);
                float b = 1.0F;

                for (Vert[] q : cell.quads) {
                    for (int k = 0; k < 4; k++) {
                        Vert v = q[k];
                        tmpPos.set((v.x - cell.cx) * scale, (v.y - cell.cy) * scale, (v.z - cell.cz) * scale).rotate(spin);
                        tmpNorm.set(v.nx, v.ny, v.nz).rotate(spin);
                        VertexMatrices.normal(pose).transform(tmpNorm.x, tmpNorm.y, tmpNorm.z, outNorm);
                        vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(mat), cell.cx + tmpPos.x + ox, cell.cy + tmpPos.y + oy, cell.cz + tmpPos.z + oz)
                                .color(r, g, b, alpha)
                                .uv(v.u, v.v)
                                .overlayCoords(OverlayTexture.NO_OVERLAY)
                                .uv2(light)
                                .normal(outNorm.x, outNorm.y, outNorm.z).endVertex();
                    }
                }
            }
        }

        // 2. Render silky two-layer curved amethyst comet-tail ribbons behind each returning small shard!
        // Uses ModaoRenderTypes.ADDITIVE_RIBBON (RENDERTYPE_EYES_SHADER -> gbuffers_spidereyes under Iris!)
        if (!activeTrailCells.isEmpty() && !ModaoIrisCompat.isRenderingShadowPass()) {
            renderFlyInTrails(activeTrailCells, progress, mat, bufferSource);
        }
    }

    private static void renderFlyInTrails(List<ShardCell> cells, float progress, Matrix4f mat, MultiBufferSource bufferSource) {
        VertexConsumer ribbonVc = bufferSource.getBuffer(ModaoRenderTypes.ADDITIVE_RIBBON);
        boolean shadersActive = ModaoIrisCompat.isShaderPackInUse();
        float auraGain = shadersActive ? 0.72F : 0.54F;
        float coreGain = shadersActive ? 0.95F : 0.82F;
        Vector3f localPt = new Vector3f();
        Vector3f[] viewPts = new Vector3f[TAIL_SEGMENTS + 1];
        for (int i = 0; i <= TAIL_SEGMENTS; i++) {
            viewPts[i] = new Vector3f();
        }
        Vector3f tangent = new Vector3f();
        Vector3f toCam = new Vector3f();
        Vector3f side = new Vector3f();
        Vector3f[] sides = new Vector3f[TAIL_SEGMENTS + 1];
        for (int i = 0; i <= TAIL_SEGMENTS; i++) {
            sides[i] = new Vector3f();
        }

        for (ShardCell cell : cells) {
            float span = Math.max(1e-4F, cell.endProgress - cell.startProgress);
            float rawT = (progress - cell.startProgress) / span;
            float tHead = Math.min(1.0F, rawT);
            float tTail = Math.max(0.0F, rawT - TAIL_LAG_T);
            if (tHead - tTail < 0.02F) {
                continue;
            }

            // Smooth entrance fade & clean snap-in tail dissipation as the tail slips into the blade socket
            float headAlpha = smooth(tHead / 0.18F);
            if (rawT > 1.0F) {
                headAlpha *= Mth.clamp(1.0F - (rawT - 1.0F) / (TAIL_CATCHUP_T - 1.0F), 0.0F, 1.0F);
            }
            if (headAlpha <= 0.02F) {
                continue;
            }

            // Evaluate exact curved trajectory points and transform into camera-relative view space (camera at origin 0,0,0)
            for (int i = 0; i <= TAIL_SEGMENTS; i++) {
                float u = (float) i / (float) TAIL_SEGMENTS; // 0 = shard head, 1 = tail tip
                float tSample = Mth.lerp(u, tHead, tTail);
                cell.evalPos(tSample, localPt);
                mat.transformPosition(localPt, viewPts[i]);
            }

            // Compute smooth billboard side vector at every sample point
            for (int i = 0; i <= TAIL_SEGMENTS; i++) {
                if (i == 0) {
                    tangent.set(viewPts[0]).sub(viewPts[1]);
                } else if (i == TAIL_SEGMENTS) {
                    tangent.set(viewPts[i - 1]).sub(viewPts[i]);
                } else {
                    tangent.set(viewPts[i - 1]).sub(viewPts[i + 1]);
                }
                toCam.set(-viewPts[i].x, -viewPts[i].y, -viewPts[i].z);
                side.set(tangent).cross(toCam);
                float lenSq = side.lengthSquared();
                if (lenSq < 1.0e-8F) {
                    side.set(0.0F, 1.0F, 0.0F).cross(tangent);
                    lenSq = side.lengthSquared();
                }
                if (lenSq > 1.0e-8F) {
                    side.mul(1.0F / Mth.sqrt(lenSq));
                } else {
                    side.set(1.0F, 0.0F, 0.0F);
                }
                sides[i].set(side);
            }

            // Pass A: Soft outer amethyst aura wake (proportionate to each small crystal flake)
            emitTaperedRibbon(ribbonVc, viewPts, sides, 0.022F, 0.78F, 0.34F, 1.00F, auraGain * headAlpha, 0.48F, 0.12F, 0.92F);
            // Pass B: Crisp bright lavender-white inner comet filament
            emitTaperedRibbon(ribbonVc, viewPts, sides, 0.0085F, 0.98F, 0.82F, 1.00F, coreGain * headAlpha, 0.80F, 0.40F, 1.00F);
        }
    }

    private static void emitTaperedRibbon(
            VertexConsumer vc, Vector3f[] pts, Vector3f[] sides,
            float headHalfW,
            float r0, float g0, float b0, float a0Max,
            float r1, float g1, float b1
    ) {
        for (int i = 0; i < TAIL_SEGMENTS; i++) {
            float u0 = (float) i / (float) TAIL_SEGMENTS;
            float u1 = (float) (i + 1) / (float) TAIL_SEGMENTS;
            float f0 = (1.0F - u0) * (1.0F - u0);
            float f1 = (1.0F - u1) * (1.0F - u1);

            float w0 = headHalfW * (0.10F + 0.90F * (1.0F - u0));
            float w1 = headHalfW * (0.10F + 0.90F * (1.0F - u1));

            float cr0 = Mth.lerp(u0, r0, r1);
            float cg0 = Mth.lerp(u0, g0, g1);
            float cb0 = Mth.lerp(u0, b0, b1);
            float ca0 = a0Max * f0;

            float cr1 = Mth.lerp(u1, r0, r1);
            float cg1 = Mth.lerp(u1, g0, g1);
            float cb1 = Mth.lerp(u1, b0, b1);
            float ca1 = a0Max * f1;

            Vector3f p0 = pts[i];
            Vector3f p1 = pts[i + 1];
            Vector3f s0 = sides[i];
            Vector3f s1 = sides[i + 1];

            vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(IDENTITY_MAT), p0.x + s0.x * w0, p0.y + s0.y * w0, p0.z + s0.z * w0)
                    .color(cr0, cg0, cb0, ca0).uv(u0, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(0.0F, 1.0F, 0.0F).endVertex();
            vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(IDENTITY_MAT), p0.x - s0.x * w0, p0.y - s0.y * w0, p0.z - s0.z * w0)
                    .color(cr0, cg0, cb0, ca0).uv(u0, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(0.0F, 1.0F, 0.0F).endVertex();
            vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(IDENTITY_MAT), p1.x - s1.x * w1, p1.y - s1.y * w1, p1.z - s1.z * w1)
                    .color(cr1, cg1, cb1, ca1).uv(u1, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(0.0F, 1.0F, 0.0F).endVertex();
            vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(IDENTITY_MAT), p1.x + s1.x * w1, p1.y + s1.y * w1, p1.z + s1.z * w1)
                    .color(cr1, cg1, cb1, ca1).uv(u1, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(LightTexture.FULL_BRIGHT).normal(0.0F, 1.0F, 0.0F).endVertex();
        }
    }
}
