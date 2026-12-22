package com.mikutwinblades.client.renderer;

import com.mikutwinblades.client.MikuTwinBladesClient;
import com.mikutwinblades.core.MikuTwinClientState;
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
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Crisp Welded Inverted-Hull Flowing Silhouette Outline & Frosted Blade Self-Glow Renderer
 * for Miku Twin Blades (both Sci-Fi Short Tang-Dao and Blockbench Pure-Cuboid Twin Leeks!):
 *
 * 1) Tang-Dao ONLY: Subtle self-luminous frosted tint on miku_tangdao_blade.obj so the translucent
 *    glass blade softly self-glows in pitch-black caves without muddying its frosted clarity.
 * 2) BOTH Tang-Dao & Pure-Cuboid Blockbench Leek (2 strictly sequential CULL passes, reversed winding):
 *    - Pass A (OUTLINE_CORE_TRANSLUCENT): Razor-crisp theme-colored silhouette contour (never washes out body!).
 *    - Pass B (OUTLINE_FLOW_ADDITIVE): Traveling luminous cyan/emerald -> pure pearl-white flow waves & Iris bloom rim!
 *
 * Uses angle-weighted welded vertex normals with 90-degree exact miter scaling + sharp-tip spike clamping,
 * ensuring watertight cube corners on the Blockbench Leek AND spike-free tips on the Short Tang-Dao!
 */
public final class MikuBladeFlowRenderer {
    private static final int FLOW_BANDS = 18;
    private static final float TANGDAO_OUTLINE_THICKNESS = 0.0105F;
    private static final float LEEK_OUTLINE_THICKNESS = 0.0115F;

    private record OutlineVert(
            float x, float y, float z,
            float ex, float ey, float ez, // Pre-scaled outward miter normal vector
            float h                       // Normalized length coordinate [0=base/root .. 1=tip]
    ) {
        static OutlineVert lerp(OutlineVert a, OutlineVert b, float t) {
            return new OutlineVert(
                    Mth.lerp(t, a.x, b.x), Mth.lerp(t, a.y, b.y), Mth.lerp(t, a.z, b.z),
                    Mth.lerp(t, a.ex, b.ex), Mth.lerp(t, a.ey, b.ey), Mth.lerp(t, a.ez, b.ez),
                    Mth.lerp(t, a.h, b.h)
            );
        }
    }

    private record BladeVert(
            float x, float y, float z, float u, float v,
            float nx, float ny, float nz, float h
    ) {
        static BladeVert lerp(BladeVert a, BladeVert b, float t) {
            return new BladeVert(
                    Mth.lerp(t, a.x, b.x), Mth.lerp(t, a.y, b.y), Mth.lerp(t, a.z, b.z),
                    Mth.lerp(t, a.u, b.u), Mth.lerp(t, a.v, b.v),
                    Mth.lerp(t, a.nx, b.nx), Mth.lerp(t, a.ny, b.ny), Mth.lerp(t, a.nz, b.nz),
                    Mth.lerp(t, a.h, b.h)
            );
        }
    }

    private record RawTri(
            float ax, float ay, float az,
            float bx, float by, float bz,
            float cx, float cy, float cz,
            float fnx, float fny, float fnz,
            long ka, long kb, long kc
    ) {}

    private static final class WeldAcc {
        float nx, ny, nz;
        final List<float[]> faceNorms = new ArrayList<>(4);
        float outX, outY, outZ;
        boolean valid;
    }

    private static BakedModel cachedTangdaoOutlineModel = null;
    private static OutlineVert[][] cachedTangdaoOutlineQuads = null;
    private static BakedModel cachedLeekOutlineModel = null;
    private static OutlineVert[][] cachedLeekOutlineQuads = null;

    private static BakedModel cachedBladeGlowModel = null;
    private static BladeVert[][] cachedBladeGlowQuads = null;

    private MikuBladeFlowRenderer() {
    }

    public static void renderFlowOverlay(PoseStack poseStack, MultiBufferSource bufferSource, float boost) {
        renderFlowOverlay(poseStack, bufferSource, boost, false);
    }

    public static void renderFlowOverlay(PoseStack poseStack, MultiBufferSource bufferSource, float boost, boolean leekForm) {
        if (MikuIrisCompat.isRenderingShadowPass()) {
            return;
        }
        boolean shaders = MikuIrisCompat.isShaderPackInUse();
        float timeSec = (float) ((MikuTwinClientState.animationNanos() / 1.0E9) % 1000.0);
        float phase1 = timeSec * 1.15F;
        float phase2 = timeSec * 0.62F;
        float breathe = 0.88F + 0.12F * Mth.sin(timeSec * 3.4F);

        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();

        // Optional subtle self-luminous frosted base pass on Tang-Dao's translucent glass blade ONLY (keeps Leek 100% crisp pixel art!)
        if (!leekForm) {
            BladeVert[][] bladeQuads = getOrBuildBladeGlowQuads();
            if (bladeQuads != null && bladeQuads.length > 0) {
                Vector3f outNorm = new Vector3f();
                VertexConsumer baseVc = bufferSource.getBuffer(MikuRenderTypes.BLADE_EMISSIVE_BASE);
                for (BladeVert[] q : bladeQuads) {
                    for (int k = 0; k < 4; k++) {
                        BladeVert v = q[k];
                        float d1 = wrapDist(v.h * 1.05F - phase1);
                        float w1 = (float) Math.exp(-(d1 * d1) / 0.028F);
                        float alpha = Mth.clamp((0.26F + 0.12F * breathe + w1 * 0.18F) * Math.min(1.2F, boost), 0.16F, 0.56F);
                        float hot = Mth.clamp(w1 * 0.55F, 0.0F, 1.0F);
                        float r = Mth.lerp(hot, 0.22F, 0.88F);
                        float g = Mth.lerp(hot, 0.90F, 1.00F);
                        float b = Mth.lerp(hot, 0.86F, 0.99F);
                        // 1.20.1: PoseStack.Pose exposes Matrix3f#normal() instead of 1.21's transformNormal(...)
                        outNorm.set(v.nx, v.ny, v.nz).mul(pose.normal());
                        if (outNorm.lengthSquared() > 1.0E-8F) {
                            outNorm.normalize();
                        }
                        baseVc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), v.x + v.nx * 0.0008F, v.y + v.ny * 0.0008F, v.z + v.nz * 0.0008F)
                                .color(r, g, b, alpha)
                                .uv(v.u, v.v)
                                .overlayCoords(OverlayTexture.NO_OVERLAY)
                                .uv2(LightTexture.FULL_BRIGHT)
                                .normal(outNorm.x, outNorm.y, outNorm.z).endVertex();
                    }
                }
            }
        }

        OutlineVert[][] outlineQuads = getOrBuildOutlineQuads(leekForm);
        if (outlineQuads == null || outlineQuads.length == 0) {
            return;
        }

        float baseThick = leekForm ? LEEK_OUTLINE_THICKNESS : TANGDAO_OUTLINE_THICKNESS;
        float haloThick = baseThick * 1.46F;
        float gain = (shaders ? 1.08F : 0.96F) * Mth.clamp(boost, 0.85F, 1.55F);

        // Pass 1 (STRICTLY SEQUENTIAL): Crisp Theme-Colored Silhouette Core (CULL + reversed winding -> ONLY outer contour!)
        VertexConsumer coreVc = bufferSource.getBuffer(MikuRenderTypes.OUTLINE_CORE_TRANSLUCENT);
        for (OutlineVert[] q : outlineQuads) {
            // Reversed winding (0, 3, 2, 1) makes front faces CW (culled) and back faces CCW (drawn outside silhouette!)
            emitOutlineVert(coreVc, mat, q[0], baseThick, phase1, phase2, breathe, gain, leekForm, false);
            emitOutlineVert(coreVc, mat, q[3], baseThick, phase1, phase2, breathe, gain, leekForm, false);
            emitOutlineVert(coreVc, mat, q[2], baseThick, phase1, phase2, breathe, gain, leekForm, false);
            emitOutlineVert(coreVc, mat, q[1], baseThick, phase1, phase2, breathe, gain, leekForm, false);
        }

        // Pass 2 (STRICTLY SEQUENTIAL): HDR Additive Flowing Silhouette Halo (traveling highlight waves & Iris bloom!)
        VertexConsumer flowVc = bufferSource.getBuffer(MikuRenderTypes.OUTLINE_FLOW_ADDITIVE);
        for (OutlineVert[] q : outlineQuads) {
            emitOutlineVert(flowVc, mat, q[0], haloThick, phase1, phase2, breathe, gain, leekForm, true);
            emitOutlineVert(flowVc, mat, q[3], haloThick, phase1, phase2, breathe, gain, leekForm, true);
            emitOutlineVert(flowVc, mat, q[2], haloThick, phase1, phase2, breathe, gain, leekForm, true);
            emitOutlineVert(flowVc, mat, q[1], haloThick, phase1, phase2, breathe, gain, leekForm, true);
        }
    }

    private static void emitOutlineVert(
            VertexConsumer vc, Matrix4f mat, OutlineVert v, float thickness,
            float phase1, float phase2, float breathe, float gain,
            boolean leekForm, boolean additiveHalo
    ) {
        float d1 = wrapDist(v.h * 1.15F - phase1);
        float w1 = (float) Math.exp(-(d1 * d1) / 0.022F);
        float d2 = wrapDist(v.h * 2.05F + phase2 * 0.85F);
        float w2 = (float) Math.exp(-(d2 * d2) / 0.055F) * 0.52F;
        float tipBoost = v.h > 0.78F ? ((v.h - 0.78F) / 0.22F) * 0.28F : 0.0F;
        float flow = Mth.clamp(w1 + w2 * 0.65F + tipBoost, 0.0F, 1.35F);

        float rBase, gBase, bBase;
        float rHot, gHot, bHot;
        if (leekForm) {
            // Smooth height gradient matching Blockbench Pure-Cuboid Leek: pearl-mint stalk -> vivid spring-green Y-leaves!
            float leafMix = Mth.clamp((v.h - 0.36F) / 0.16F, 0.0F, 1.0F);
            rBase = Mth.lerp(leafMix, 0.66F, 0.28F);
            gBase = Mth.lerp(leafMix, 0.98F, 0.95F);
            bBase = Mth.lerp(leafMix, 0.82F, 0.34F);
            rHot = Mth.lerp(leafMix, 1.00F, 0.90F);
            gHot = 1.00F;
            bHot = Mth.lerp(leafMix, 0.96F, 0.86F);
        } else {
            // Miku Sci-Fi Short Tang-Dao: electric Miku-teal <-> incandescent ice pearl-white!
            rBase = 0.12F;
            gBase = 0.90F;
            bBase = 0.86F;
            rHot = 0.95F;
            gHot = 1.00F;
            bHot = 1.00F;
        }

        float hot = Mth.clamp(w1 * 0.92F + w2 * 0.35F + tipBoost * 0.55F, 0.0F, 1.0F);
        float r = Mth.lerp(hot, rBase, rHot);
        float g = Mth.lerp(hot, gBase, gHot);
        float b = Mth.lerp(hot, bBase, bHot);

        float alpha = additiveHalo
                ? Mth.clamp((0.16F * breathe + flow * 0.66F) * gain, 0.08F, 0.86F)
                : Mth.clamp((0.68F * breathe + flow * 0.26F), 0.52F, 0.95F);

        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), v.x + v.ex * thickness, v.y + v.ey * thickness, v.z + v.ez * thickness).color(r, g, b, alpha).endVertex();
    }

    private static OutlineVert[][] getOrBuildOutlineQuads(boolean leekForm) {
        BakedModel rootModel = Minecraft.getInstance().getModelManager().getModel(
                leekForm ? MikuTwinBladesClient.LEEK_3D_MODEL : MikuTwinBladesClient.TANGDAO_3D_MODEL);
        if (rootModel == null) {
            return null;
        }
        if (leekForm && cachedLeekOutlineQuads != null && cachedLeekOutlineModel == rootModel) {
            return cachedLeekOutlineQuads;
        }
        if (!leekForm && cachedTangdaoOutlineQuads != null && cachedTangdaoOutlineModel == rootModel) {
            return cachedTangdaoOutlineQuads;
        }

        List<BakedQuad> raw = collectAllQuads(rootModel);
        if (raw.isEmpty()) {
            return null;
        }

        OutlineVert[][] built = buildWeldedOutlineQuads(raw);
        if (leekForm) {
            cachedLeekOutlineModel = rootModel;
            cachedLeekOutlineQuads = built;
        } else {
            cachedTangdaoOutlineModel = rootModel;
            cachedTangdaoOutlineQuads = built;
        }
        return built;
    }

    private static List<BakedQuad> collectAllQuads(BakedModel rootModel) {
        List<BakedQuad> raw = new ArrayList<>();
        RandomSource rand = RandomSource.create(39L);
        List<BakedModel> passes = rootModel.getRenderPasses(ItemStack.EMPTY, true);
        if (passes == null || passes.isEmpty()) {
            passes = List.of(rootModel);
        }
        for (BakedModel sub : passes) {
            int before = raw.size();
            raw.addAll(sub.getQuads(null, null, rand, ModelData.EMPTY, null));
            for (Direction d : Direction.values()) {
                raw.addAll(sub.getQuads(null, d, rand, ModelData.EMPTY, null));
            }
            if (raw.size() == before) {
                for (RenderType rt : sub.getRenderTypes(ItemStack.EMPTY, true)) {
                    raw.addAll(sub.getQuads(null, null, rand, ModelData.EMPTY, rt));
                    for (Direction d : Direction.values()) {
                        raw.addAll(sub.getQuads(null, d, rand, ModelData.EMPTY, rt));
                    }
                }
            }
        }
        return raw;
    }

    private static OutlineVert[][] buildWeldedOutlineQuads(List<BakedQuad> raw) {
        List<RawTri> tris = new ArrayList<>(raw.size() * 2);
        Map<Long, WeldAcc> weldMap = new HashMap<>(raw.size() * 3);

        float minY = Float.POSITIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;

        for (BakedQuad q : raw) {
            int[] data = q.getVertices();
            if (data.length < 32) continue;
            float x0 = Float.intBitsToFloat(data[0]),  y0 = Float.intBitsToFloat(data[1]),  z0 = Float.intBitsToFloat(data[2]);
            float x1 = Float.intBitsToFloat(data[8]),  y1 = Float.intBitsToFloat(data[9]),  z1 = Float.intBitsToFloat(data[10]);
            float x2 = Float.intBitsToFloat(data[16]), y2 = Float.intBitsToFloat(data[17]), z2 = Float.intBitsToFloat(data[18]);
            float x3 = Float.intBitsToFloat(data[24]), y3 = Float.intBitsToFloat(data[25]), z3 = Float.intBitsToFloat(data[26]);

            minY = Math.min(minY, Math.min(Math.min(y0, y1), Math.min(y2, y3)));
            maxY = Math.max(maxY, Math.max(Math.max(y0, y1), Math.max(y2, y3)));

            addRawTri(x0, y0, z0, x1, y1, z1, x2, y2, z2, tris, weldMap);
            float dx23 = x3 - x2, dy23 = y3 - y2, dz23 = z3 - z2;
            float dx30 = x3 - x0, dy30 = y3 - y0, dz30 = z3 - z0;
            if ((dx23 * dx23 + dy23 * dy23 + dz23 * dz23) > 1e-10F
                    && (dx30 * dx30 + dy30 * dy30 + dz30 * dz30) > 1e-10F) {
                addRawTri(x0, y0, z0, x2, y2, z2, x3, y3, z3, tris, weldMap);
            }
        }
        if (tris.isEmpty()) {
            return new OutlineVert[0][];
        }

        // Finalize angle-weighted welded normals + exact 90-deg cube miter with sharp-tip spike clamping!
        for (WeldAcc acc : weldMap.values()) {
            float len = Mth.sqrt(acc.nx * acc.nx + acc.ny * acc.ny + acc.nz * acc.nz);
            if (len > 0.08F) {
                float wx = acc.nx / len;
                float wy = acc.ny / len;
                float wz = acc.nz / len;
                float dotSum = 0.0F;
                for (float[] fn : acc.faceNorms) {
                    dotSum += Math.max(0.0F, wx * fn[0] + wy * fn[1] + wz * fn[2]);
                }
                float avgDot = dotSum / Math.max(1, acc.faceNorms.size());
                float miter = (avgDot >= 0.50F)
                        ? Math.min(1.75F, 1.0F / avgDot)
                        : Mth.lerp(Mth.clamp(avgDot / 0.50F, 0.0F, 1.0F), 1.12F, 1.42F);
                acc.outX = wx * miter;
                acc.outY = wy * miter;
                acc.outZ = wz * miter;
                acc.valid = true;
            }
        }

        float invY = 1.0F / Math.max(1e-5F, maxY - minY);
        List<OutlineVert[]> out = new ArrayList<>(tris.size() * 2);

        for (RawTri t : tris) {
            OutlineVert va = makeOutlineVert(t.ax, t.ay, t.az, t.fnx, t.fny, t.fnz, weldMap.get(t.ka), minY, invY);
            OutlineVert vb = makeOutlineVert(t.bx, t.by, t.bz, t.fnx, t.fny, t.fnz, weldMap.get(t.kb), minY, invY);
            OutlineVert vc = makeOutlineVert(t.cx, t.cy, t.cz, t.fnx, t.fny, t.fnz, weldMap.get(t.kc), minY, invY);
            sliceOutlineTri(va, vb, vc, minY, maxY, out);
        }
        return out.toArray(OutlineVert[][]::new);
    }

    private static void addRawTri(
            float ax, float ay, float az,
            float bx, float by, float bz,
            float cx, float cy, float cz,
            List<RawTri> tris, Map<Long, WeldAcc> weldMap
    ) {
        float abx = bx - ax, aby = by - ay, abz = bz - az;
        float acx = cx - ax, acy = cy - ay, acz = cz - az;
        float bcx = cx - bx, bcy = cy - by, bcz = cz - bz;

        float nx = aby * acz - abz * acy;
        float ny = abz * acx - abx * acz;
        float nz = abx * acy - aby * acx;
        float area2 = Mth.sqrt(nx * nx + ny * ny + nz * nz);
        if (area2 < 1e-8F) {
            return;
        }
        float fnx = nx / area2, fny = ny / area2, fnz = nz / area2;

        float lenAB = Mth.sqrt(abx * abx + aby * aby + abz * abz);
        float lenAC = Mth.sqrt(acx * acx + acy * acy + acz * acz);
        float lenBC = Mth.sqrt(bcx * bcx + bcy * bcy + bcz * bcz);
        if (lenAB < 1e-6F || lenAC < 1e-6F || lenBC < 1e-6F) {
            return;
        }

        float angA = cornerAngle(abx, aby, abz, lenAB, acx, acy, acz, lenAC);
        float angB = cornerAngle(-abx, -aby, -abz, lenAB, bcx, bcy, bcz, lenBC);
        float angC = cornerAngle(-acx, -acy, -acz, lenAC, -bcx, -bcy, -bcz, lenBC);

        long ka = posKey(ax, ay, az);
        long kb = posKey(bx, by, bz);
        long kc = posKey(cx, cy, cz);

        accumulateWeld(weldMap, ka, fnx, fny, fnz, angA);
        accumulateWeld(weldMap, kb, fnx, fny, fnz, angB);
        accumulateWeld(weldMap, kc, fnx, fny, fnz, angC);

        tris.add(new RawTri(ax, ay, az, bx, by, bz, cx, cy, cz, fnx, fny, fnz, ka, kb, kc));
    }

    private static float cornerAngle(
            float u1x, float u1y, float u1z, float l1,
            float u2x, float u2y, float u2z, float l2
    ) {
        float cos = Mth.clamp((u1x * u2x + u1y * u2y + u1z * u2z) / (l1 * l2), -1.0F, 1.0F);
        return (float) Math.acos(cos);
    }

    private static void accumulateWeld(Map<Long, WeldAcc> map, long key, float fnx, float fny, float fnz, float weight) {
        WeldAcc acc = map.computeIfAbsent(key, k -> new WeldAcc());
        acc.nx += fnx * weight;
        acc.ny += fny * weight;
        acc.nz += fnz * weight;
        // Deduplicate coplanar face normals at the same corner so miter average reflects distinct faces!
        boolean seen = false;
        for (float[] prev : acc.faceNorms) {
            if (prev[0] * fnx + prev[1] * fny + prev[2] * fnz > 0.996F) {
                seen = true;
                break;
            }
        }
        if (!seen) {
            acc.faceNorms.add(new float[]{fnx, fny, fnz});
        }
    }

    private static OutlineVert makeOutlineVert(
            float x, float y, float z, float fnx, float fny, float fnz,
            WeldAcc acc, float minY, float invY
    ) {
        float ex = (acc != null && acc.valid) ? acc.outX : fnx;
        float ey = (acc != null && acc.valid) ? acc.outY : fny;
        float ez = (acc != null && acc.valid) ? acc.outZ : fnz;
        float h = Mth.clamp((y - minY) * invY, 0.0F, 1.0F);
        return new OutlineVert(x, y, z, ex, ey, ez, h);
    }

    private static long posKey(float x, float y, float z) {
        long qx = Math.round(x * 2000.0F) + 1_000_000L;
        long qy = Math.round(y * 2000.0F) + 1_000_000L;
        long qz = Math.round(z * 2000.0F) + 1_000_000L;
        return ((qx & 0x1FFFFFL) << 42) | ((qy & 0x1FFFFFL) << 21) | (qz & 0x1FFFFFL);
    }

    private static void sliceOutlineTri(
            OutlineVert a, OutlineVert b, OutlineVert c,
            float minY, float maxY, List<OutlineVert[]> out
    ) {
        float tLo = Math.min(a.y, Math.min(b.y, c.y));
        float tHi = Math.max(a.y, Math.max(b.y, c.y));
        float step = Math.max(1e-4F, (maxY - minY) / FLOW_BANDS);
        int bStart = Math.max(0, (int) Math.floor((tLo - minY) / step));
        int bEnd = Math.min(FLOW_BANDS - 1, (int) Math.floor((tHi - minY) / step));
        if (bStart == bEnd) {
            out.add(new OutlineVert[]{a, b, c, c});
            return;
        }
        for (int band = bStart; band <= bEnd; band++) {
            float y0 = minY + band * step;
            float y1 = (band == FLOW_BANDS - 1) ? (maxY + 1e-4F) : (minY + (band + 1) * step);
            List<OutlineVert> poly = new ArrayList<>(6);
            poly.add(a);
            poly.add(b);
            poly.add(c);
            poly = clipOutlineY(poly, y0, true);
            if (poly.size() < 3) continue;
            poly = clipOutlineY(poly, y1, false);
            if (poly.size() < 3) continue;
            OutlineVert root = poly.get(0);
            int i = 1;
            while (i + 1 < poly.size()) {
                if (i + 2 < poly.size()) {
                    out.add(new OutlineVert[]{root, poly.get(i), poly.get(i + 1), poly.get(i + 2)});
                    i += 2;
                } else {
                    out.add(new OutlineVert[]{root, poly.get(i), poly.get(i + 1), poly.get(i + 1)});
                    i += 1;
                }
            }
        }
    }

    private static List<OutlineVert> clipOutlineY(List<OutlineVert> poly, float yCut, boolean keepAbove) {
        List<OutlineVert> out = new ArrayList<>(poly.size() + 1);
        int n = poly.size();
        for (int i = 0; i < n; i++) {
            OutlineVert cur = poly.get(i);
            OutlineVert nxt = poly.get((i + 1) % n);
            float dc = keepAbove ? (cur.y - yCut) : (yCut - cur.y);
            float dn = keepAbove ? (nxt.y - yCut) : (yCut - nxt.y);
            boolean inC = dc >= -1e-6F;
            boolean inN = dn >= -1e-6F;
            if (inC) out.add(cur);
            if (inC != inN) {
                float t = Mth.clamp(dc / (dc - dn), 0.0F, 1.0F);
                out.add(OutlineVert.lerp(cur, nxt, t));
            }
        }
        return out;
    }

    private static BladeVert[][] getOrBuildBladeGlowQuads() {
        BakedModel bladeModel = Minecraft.getInstance().getModelManager().getModel(MikuTwinBladesClient.BLADE_ONLY_MODEL);
        if (bladeModel == null) {
            return null;
        }
        if (cachedBladeGlowQuads != null && cachedBladeGlowModel == bladeModel) {
            return cachedBladeGlowQuads;
        }
        List<BakedQuad> raw = new ArrayList<>();
        RandomSource rand = RandomSource.create(39L);
        raw.addAll(bladeModel.getQuads(null, null, rand, ModelData.EMPTY, RenderType.translucent()));
        for (Direction d : Direction.values()) {
            raw.addAll(bladeModel.getQuads(null, d, rand, ModelData.EMPTY, RenderType.translucent()));
        }
        if (raw.isEmpty()) {
            raw.addAll(bladeModel.getQuads(null, null, rand, ModelData.EMPTY, null));
        }
        if (raw.isEmpty()) {
            return null;
        }
        float minY = Float.POSITIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        for (BakedQuad q : raw) {
            int[] data = q.getVertices();
            if (data.length < 32) continue;
            for (int k = 0; k < 4; k++) {
                float y = Float.intBitsToFloat(data[k * 8 + 1]);
                minY = Math.min(minY, y);
                maxY = Math.max(maxY, y);
            }
        }
        float invY = 1.0F / Math.max(1e-5F, maxY - minY);
        List<BladeVert[]> out = new ArrayList<>(raw.size() * 2);
        for (BakedQuad q : raw) {
            int[] data = q.getVertices();
            if (data.length < 32) continue;
            BladeVert v0 = unpackBlade(data, 0, minY, invY);
            BladeVert v1 = unpackBlade(data, 8, minY, invY);
            BladeVert v2 = unpackBlade(data, 16, minY, invY);
            BladeVert v3 = unpackBlade(data, 24, minY, invY);
            out.add(new BladeVert[]{v0, v1, v2, v3});
        }
        cachedBladeGlowModel = bladeModel;
        cachedBladeGlowQuads = out.toArray(BladeVert[][]::new);
        return cachedBladeGlowQuads;
    }

    private static BladeVert unpackBlade(int[] data, int off, float minY, float invY) {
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
            nx = 1.0F; ny = 0.0F; nz = 0.0F;
        }
        float h = Mth.clamp((y - minY) * invY, 0.0F, 1.0F);
        return new BladeVert(x, y, z, u, v, nx, ny, nz, h);
    }

    private static float wrapDist(float x) {
        float f = x - Mth.floor(x);
        return f > 0.5F ? f - 1.0F : f;
    }
}
