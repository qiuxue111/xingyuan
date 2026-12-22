package com.modaoqianren.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Universal Welded Inverted-Hull Flowing Silhouette Outline Renderer for the entire
 * Star Rail / Thousand Blades Arsenal bundle (星穹千刃武库):
 * - Modao Qianren (魔刀千刃): Amethyst Violet <-> Ice Orchid White
 * - Firefly Sword (流萤剑): SAM Emerald Plasma <-> Molten Gold-White
 * - Castorice Scythe (遐蝶镰刀): Nether Amethyst <-> Sakura Lilac White
 * - Cyrene Bow (昔涟弓): Starlight Rose-Lavender <-> Celestial Gold-White
 * - Aris Railgun (爱丽丝光之剑): Millennium Electric Cyan-Blue <-> Pure Arc White
 * (Miku Twin Blades renders its own synchronized silhouette outline natively inside miku_twinblades
 *  so standalone JAR, thrown boomerangs, and floating head-origin weapons stay 100% consistent!)
 *
 * Strictly sequential 2-pass CULL rendering (Iris + Sodium + ImmediatelyFast safe):
 *   Pass 1: Crisp saturated silhouette core contour (never washes out body details!)
 *   Pass 2: Traveling HDR additive flowing light waves & outer bloom rim!
 */
public final class ArsenalOutlineFlowRenderer {
    private static final int FLOW_BANDS = 18;
    private static final int MAX_CACHE_ENTRIES = 64;

    public record OutlineTheme(
            float rBase, float gBase, float bBase,
            float rHot, float gHot, float bHot,
            float thickness,
            float speedScale
    ) {}

    private static final OutlineTheme THEME_MODAO = new OutlineTheme(
            0.66F, 0.25F, 1.00F, 0.98F, 0.90F, 1.00F, 0.0110F, 1.12F);
    private static final OutlineTheme THEME_FIREFLY = new OutlineTheme(
            0.10F, 0.98F, 0.68F, 1.00F, 0.97F, 0.78F, 0.0115F, 1.20F);
    private static final OutlineTheme THEME_CASTORICE = new OutlineTheme(
            0.64F, 0.28F, 1.00F, 1.00F, 0.88F, 0.98F, 0.0115F, 1.05F);
    private static final OutlineTheme THEME_CYRENE = new OutlineTheme(
            1.00F, 0.46F, 0.90F, 1.00F, 0.97F, 0.86F, 0.0105F, 1.08F);
    private static final OutlineTheme THEME_ARIS = new OutlineTheme(
            0.18F, 0.74F, 1.00F, 0.92F, 0.99F, 1.00F, 0.0095F, 1.28F);

    private record OutlineVert(
            float x, float y, float z,
            float ex, float ey, float ez,
            float h
    ) {
        static OutlineVert lerp(OutlineVert a, OutlineVert b, float t) {
            return new OutlineVert(
                    Mth.lerp(t, a.x, b.x), Mth.lerp(t, a.y, b.y), Mth.lerp(t, a.z, b.z),
                    Mth.lerp(t, a.ex, b.ex), Mth.lerp(t, a.ey, b.ey), Mth.lerp(t, a.ez, b.ez),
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

    private static final class ModelListKey {
        private final BakedModel[] models;
        private final int hash;

        ModelListKey(List<BakedModel> list) {
            this.models = list.toArray(BakedModel[]::new);
            int h = 1;
            for (BakedModel m : this.models) {
                h = 31 * h + System.identityHashCode(m);
            }
            this.hash = h;
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof ModelListKey other)) return false;
            if (models.length != other.models.length) return false;
            for (int i = 0; i < models.length; i++) {
                if (models[i] != other.models[i]) return false;
            }
            return true;
        }
    }

    private static final class CaptureFrame {
        final OutlineTheme theme;
        boolean capturing;
        final List<BakedModel> models = new ArrayList<>(4);

        CaptureFrame(OutlineTheme theme) {
            this.theme = theme;
            this.capturing = (theme != null);
        }
    }

    private static final ThreadLocal<Deque<CaptureFrame>> CAPTURE_STACK =
            ThreadLocal.withInitial(ArrayDeque::new);

    private static ModelManager cachedManager = null;
    private static final Map<ModelListKey, OutlineVert[][]> OUTLINE_CACHE = new HashMap<>();
    private static final ThreadLocal<Integer> FORCE_NONE_DEPTH = ThreadLocal.withInitial(() -> 0);

    private ArsenalOutlineFlowRenderer() {
    }

    public static void pushForceNoneContext() {
        FORCE_NONE_DEPTH.set(FORCE_NONE_DEPTH.get() + 1);
    }

    public static void popForceNoneContext() {
        int v = FORCE_NONE_DEPTH.get();
        FORCE_NONE_DEPTH.set(Math.max(0, v - 1));
    }

    public static boolean isForceNoneContextActive() {
        return FORCE_NONE_DEPTH.get() > 0;
    }

    private static boolean isSupported3DContext(ItemDisplayContext ctx) {
        if (ctx == ItemDisplayContext.NONE && isForceNoneContextActive()) {
            return true;
        }
        return ctx == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                || ctx == ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                || ctx == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || ctx == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || ctx == ItemDisplayContext.GROUND
                || ctx == ItemDisplayContext.FIXED
                || ctx == ItemDisplayContext.HEAD;
    }

    public static void beginCapture(ItemStack stack, ItemDisplayContext displayContext) {
        OutlineTheme theme = isSupported3DContext(displayContext) ? resolveTheme(stack) : null;
        CAPTURE_STACK.get().push(new CaptureFrame(theme));
    }

    public static void captureSubModel(BakedModel model) {
        Deque<CaptureFrame> stackFrames = CAPTURE_STACK.get();
        if (stackFrames.isEmpty()) {
            return;
        }
        CaptureFrame top = stackFrames.peek();
        if (top != null && top.capturing && model != null && !top.models.contains(model)) {
            top.models.add(model);
        }
    }

    public static void renderCapturedOutline(ItemStack stack, PoseStack poseStack, MultiBufferSource buffer) {
        Deque<CaptureFrame> stackFrames = CAPTURE_STACK.get();
        if (stackFrames.isEmpty()) {
            return;
        }
        CaptureFrame top = stackFrames.peek();
        if (top == null || !top.capturing) {
            return;
        }
        top.capturing = false;
        if (top.theme != null && !top.models.isEmpty()) {
            renderOutline(stack, top.theme, top.models, poseStack, buffer);
        }
    }

    public static void endCapture() {
        Deque<CaptureFrame> stackFrames = CAPTURE_STACK.get();
        if (!stackFrames.isEmpty()) {
            stackFrames.pop();
        }
    }

    /**
     * Resolves the bespoke outline theme for all arsenal weapons outside miku_twinblades
     * (miku_twinblades handles its own synchronized outline natively without double-rendering).
     * Returns null for non-arsenal items and Aris armor pieces.
     */
    public static OutlineTheme resolveTheme(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null) {
            return null;
        }
        String ns = id.getNamespace();
        return switch (ns) {
            case "modao_qianren" -> THEME_MODAO;
            case "firefly_sword" -> THEME_FIREFLY;
            case "castorice_scythe" -> THEME_CASTORICE;
            case "cyrene_bow" -> THEME_CYRENE;
            case "aris_gear" -> id.getPath().contains("railgun") ? THEME_ARIS : null;
            default -> null;
        };
    }

    public static void renderOutline(
            ItemStack stack, OutlineTheme theme, List<BakedModel> capturedModels,
            PoseStack poseStack, MultiBufferSource bufferSource
    ) {
        if (theme == null || capturedModels == null || capturedModels.isEmpty() || ModaoIrisCompat.isRenderingShadowPass()) {
            return;
        }
        OutlineVert[][] quads = getOrBuildQuads(stack, capturedModels);
        if (quads == null || quads.length == 0) {
            return;
        }

        boolean shaders = ModaoIrisCompat.isShaderPackInUse();
        float timeSec = (float) ((System.nanoTime() / 1.0E9) % 1000.0);
        float phase1 = timeSec * theme.speedScale();
        float phase2 = timeSec * (theme.speedScale() * 0.56F);
        float breathe = 0.88F + 0.12F * Mth.sin(timeSec * 3.3F);
        float gain = shaders ? 1.06F : 0.94F;

        float coreThick = theme.thickness();
        float haloThick = coreThick * 1.46F;
        Matrix4f mat = poseStack.last().pose();

        // Pass 1 (STRICTLY SEQUENTIAL): Crisp Theme-Colored Silhouette Core (CULL + reversed winding!)
        VertexConsumer coreVc = bufferSource.getBuffer(ModaoRenderTypes.ARSENAL_OUTLINE_CORE);
        for (OutlineVert[] q : quads) {
            emitVert(coreVc, mat, q[0], coreThick, theme, phase1, phase2, breathe, gain, false);
            emitVert(coreVc, mat, q[3], coreThick, theme, phase1, phase2, breathe, gain, false);
            emitVert(coreVc, mat, q[2], coreThick, theme, phase1, phase2, breathe, gain, false);
            emitVert(coreVc, mat, q[1], coreThick, theme, phase1, phase2, breathe, gain, false);
        }

        // Pass 2 (STRICTLY SEQUENTIAL): HDR Additive Flowing Silhouette Halo (traveling highlight waves & Iris bloom!)
        VertexConsumer flowVc = bufferSource.getBuffer(ModaoRenderTypes.ARSENAL_OUTLINE_FLOW);
        for (OutlineVert[] q : quads) {
            emitVert(flowVc, mat, q[0], haloThick, theme, phase1, phase2, breathe, gain, true);
            emitVert(flowVc, mat, q[3], haloThick, theme, phase1, phase2, breathe, gain, true);
            emitVert(flowVc, mat, q[2], haloThick, theme, phase1, phase2, breathe, gain, true);
            emitVert(flowVc, mat, q[1], haloThick, theme, phase1, phase2, breathe, gain, true);
        }
    }

    private static void emitVert(
            VertexConsumer vc, Matrix4f mat, OutlineVert v, float thickness,
            OutlineTheme theme, float phase1, float phase2, float breathe, float gain, boolean additiveHalo
    ) {
        float d1 = wrapDist(v.h * 1.15F - phase1);
        float w1 = (float) Math.exp(-(d1 * d1) / 0.022F);
        float d2 = wrapDist(v.h * 2.05F + phase2 * 0.85F);
        float w2 = (float) Math.exp(-(d2 * d2) / 0.055F) * 0.52F;
        float tipBoost = v.h > 0.78F ? ((v.h - 0.78F) / 0.22F) * 0.26F : 0.0F;
        float flow = Mth.clamp(w1 + w2 * 0.65F + tipBoost, 0.0F, 1.35F);

        float hot = Mth.clamp(w1 * 0.90F + w2 * 0.35F + tipBoost * 0.55F, 0.0F, 1.0F);
        float r = Mth.lerp(hot, theme.rBase(), theme.rHot());
        float g = Mth.lerp(hot, theme.gBase(), theme.gHot());
        float b = Mth.lerp(hot, theme.bBase(), theme.bHot());

        float alpha = additiveHalo
                ? Mth.clamp((0.15F * breathe + flow * 0.64F) * gain, 0.07F, 0.84F)
                : Mth.clamp((0.66F * breathe + flow * 0.26F), 0.50F, 0.94F);

        vc.addVertex(
                mat,
                v.x + v.ex * thickness,
                v.y + v.ey * thickness,
                v.z + v.ez * thickness
        ).setColor(r, g, b, alpha);
    }

    private static OutlineVert[][] getOrBuildQuads(ItemStack stack, List<BakedModel> capturedModels) {
        ModelManager mm = Minecraft.getInstance().getModelManager();
        if (cachedManager != mm) {
            cachedManager = mm;
            OUTLINE_CACHE.clear();
        }
        ModelListKey key = new ModelListKey(capturedModels);
        OutlineVert[][] cached = OUTLINE_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        if (OUTLINE_CACHE.size() >= MAX_CACHE_ENTRIES) {
            OUTLINE_CACHE.clear();
        }

        List<BakedQuad> raw = new ArrayList<>();
        RandomSource rand = RandomSource.create(77L);
        for (BakedModel sub : capturedModels) {
            if (sub == null) continue;
            int before = raw.size();
            raw.addAll(sub.getQuads(null, null, rand, ModelData.EMPTY, null));
            for (Direction d : Direction.values()) {
                raw.addAll(sub.getQuads(null, d, rand, ModelData.EMPTY, null));
            }
            if (raw.size() == before) {
                for (RenderType rt : sub.getRenderTypes(stack, true)) {
                    raw.addAll(sub.getQuads(null, null, rand, ModelData.EMPTY, rt));
                    for (Direction d : Direction.values()) {
                        raw.addAll(sub.getQuads(null, d, rand, ModelData.EMPTY, rt));
                    }
                }
            }
        }
        OutlineVert[][] built = buildWeldedOutlineQuads(raw);
        OUTLINE_CACHE.put(key, built);
        return built;
    }

    private static OutlineVert[][] buildWeldedOutlineQuads(List<BakedQuad> raw) {
        if (raw.isEmpty()) {
            return new OutlineVert[0][];
        }
        List<RawTri> tris = new ArrayList<>(raw.size() * 2);
        Map<Long, WeldAcc> weldMap = new HashMap<>(raw.size() * 3);

        float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        float minZ = Float.POSITIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;

        for (BakedQuad q : raw) {
            int[] data = q.getVertices();
            if (data.length < 32) continue;
            float x0 = Float.intBitsToFloat(data[0]),  y0 = Float.intBitsToFloat(data[1]),  z0 = Float.intBitsToFloat(data[2]);
            float x1 = Float.intBitsToFloat(data[8]),  y1 = Float.intBitsToFloat(data[9]),  z1 = Float.intBitsToFloat(data[10]);
            float x2 = Float.intBitsToFloat(data[16]), y2 = Float.intBitsToFloat(data[17]), z2 = Float.intBitsToFloat(data[18]);
            float x3 = Float.intBitsToFloat(data[24]), y3 = Float.intBitsToFloat(data[25]), z3 = Float.intBitsToFloat(data[26]);

            minX = Math.min(minX, Math.min(Math.min(x0, x1), Math.min(x2, x3)));
            maxX = Math.max(maxX, Math.max(Math.max(x0, x1), Math.max(x2, x3)));
            minY = Math.min(minY, Math.min(Math.min(y0, y1), Math.min(y2, y3)));
            maxY = Math.max(maxY, Math.max(Math.max(y0, y1), Math.max(y2, y3)));
            minZ = Math.min(minZ, Math.min(Math.min(z0, z1), Math.min(z2, z3)));
            maxZ = Math.max(maxZ, Math.max(Math.max(z0, z1), Math.max(z2, z3)));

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

        // Auto-detect principal length axis: Y for swords/scythes/bows, Z for Aris Railgun!
        float spanX = maxX - minX, spanY = maxY - minY, spanZ = maxZ - minZ;
        int axis = (spanY >= spanX && spanY >= spanZ) ? 1 : (spanZ >= spanX ? 2 : 0);
        float minA = (axis == 0) ? minX : (axis == 1 ? minY : minZ);
        float maxA = (axis == 0) ? maxX : (axis == 1 ? maxY : maxZ);
        float invA = 1.0F / Math.max(1e-5F, maxA - minA);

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

        List<OutlineVert[]> out = new ArrayList<>(tris.size() + 64);
        for (RawTri t : tris) {
            OutlineVert va = makeVert(t.ax, t.ay, t.az, t.fnx, t.fny, t.fnz, weldMap.get(t.ka), axis, minA, invA);
            OutlineVert vb = makeVert(t.bx, t.by, t.bz, t.fnx, t.fny, t.fnz, weldMap.get(t.kb), axis, minA, invA);
            OutlineVert vc = makeVert(t.cx, t.cy, t.cz, t.fnx, t.fny, t.fnz, weldMap.get(t.kc), axis, minA, invA);
            sliceTriAlongH(va, vb, vc, out);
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

    private static OutlineVert makeVert(
            float x, float y, float z, float fnx, float fny, float fnz,
            WeldAcc acc, int axis, float minA, float invA
    ) {
        float ex = (acc != null && acc.valid) ? acc.outX : fnx;
        float ey = (acc != null && acc.valid) ? acc.outY : fny;
        float ez = (acc != null && acc.valid) ? acc.outZ : fnz;
        float coord = (axis == 0) ? x : (axis == 1 ? y : z);
        float h = Mth.clamp((coord - minA) * invA, 0.0F, 1.0F);
        return new OutlineVert(x, y, z, ex, ey, ez, h);
    }

    private static long posKey(float x, float y, float z) {
        long qx = Math.round(x * 2000.0F) + 1_000_000L;
        long qy = Math.round(y * 2000.0F) + 1_000_000L;
        long qz = Math.round(z * 2000.0F) + 1_000_000L;
        return ((qx & 0x1FFFFFL) << 42) | ((qy & 0x1FFFFFL) << 21) | (qz & 0x1FFFFFL);
    }

    private static void sliceTriAlongH(OutlineVert a, OutlineVert b, OutlineVert c, List<OutlineVert[]> out) {
        float hLo = Math.min(a.h, Math.min(b.h, c.h));
        float hHi = Math.max(a.h, Math.max(b.h, c.h));
        float step = 1.0F / FLOW_BANDS;
        int bStart = Math.max(0, (int) Math.floor(hLo / step));
        int bEnd = Math.min(FLOW_BANDS - 1, (int) Math.floor(hHi / step));
        if (bStart == bEnd) {
            out.add(new OutlineVert[]{a, b, c, c});
            return;
        }
        for (int band = bStart; band <= bEnd; band++) {
            float h0 = band * step;
            float h1 = (band == FLOW_BANDS - 1) ? 1.0001F : (band + 1) * step;
            List<OutlineVert> poly = new ArrayList<>(6);
            poly.add(a);
            poly.add(b);
            poly.add(c);
            poly = clipH(poly, h0, true);
            if (poly.size() < 3) continue;
            poly = clipH(poly, h1, false);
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

    private static List<OutlineVert> clipH(List<OutlineVert> poly, float hCut, boolean keepAbove) {
        List<OutlineVert> out = new ArrayList<>(poly.size() + 1);
        int n = poly.size();
        for (int i = 0; i < n; i++) {
            OutlineVert cur = poly.get(i);
            OutlineVert nxt = poly.get((i + 1) % n);
            float dc = keepAbove ? (cur.h - hCut) : (hCut - cur.h);
            float dn = keepAbove ? (nxt.h - hCut) : (hCut - nxt.h);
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

    private static float wrapDist(float x) {
        float f = x - Mth.floor(x);
        return f > 0.5F ? f - 1.0F : f;
    }
}
