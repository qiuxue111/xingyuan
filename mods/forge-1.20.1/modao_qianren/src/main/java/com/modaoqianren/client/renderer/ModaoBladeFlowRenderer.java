package com.modaoqianren.client.renderer;

import com.modaoqianren.client.ModaoQianrenClient;
import com.modaoqianren.core.ModaoClientState;
import com.modaoqianren.item.ModaoQianrenItem;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Animated flowing amethyst light-stream ("紫色流光") coursing continuously from the guard up to the
 * 20° Tang-dao chisel tip across modao_blade.obj in 1st-person, 3rd-person Vanilla, and 3rd-person YSM!
 *
 * Uses ModaoRenderTypes.CRYSTAL_SHARD_GLOW (RENDERTYPE_EYES_SHADER + POLYGON_OFFSET_LAYERING ->
 * Iris gbuffers_spidereyes), so the crystal blade stays genuinely translucent while gleaming with
 * smooth traveling purple waves and native HDR bloom under ComplementaryReimagined & Vanilla alike!
 */
public final class ModaoBladeFlowRenderer {
    private static final int FLOW_BANDS = 26;

    private static final class FlowVert {
        final float x, y, z, u, v, nx, ny, nz;
        final float h;        // Normalized height [0=guard .. 1=tip]
        final float edgeBias; // [0=blunt +Z spine .. 1=sharp -Z cutting edge]

        FlowVert(float x, float y, float z, float u, float v, float nx, float ny, float nz, float h, float edgeBias) {
            this.x = x; this.y = y; this.z = z;
            this.u = u; this.v = v;
            this.nx = nx; this.ny = ny; this.nz = nz;
            this.h = h; this.edgeBias = edgeBias;
        }

        static FlowVert lerp(FlowVert a, FlowVert b, float t) {
            return new FlowVert(
                    Mth.lerp(t, a.x, b.x), Mth.lerp(t, a.y, b.y), Mth.lerp(t, a.z, b.z),
                    Mth.lerp(t, a.u, b.u), Mth.lerp(t, a.v, b.v),
                    Mth.lerp(t, a.nx, b.nx), Mth.lerp(t, a.ny, b.ny), Mth.lerp(t, a.nz, b.nz),
                    Mth.lerp(t, a.h, b.h), Mth.lerp(t, a.edgeBias, b.edgeBias)
            );
        }
    }

    private static BakedModel cachedModel = null;
    private static FlowVert[][] cachedQuads = null;

    private ModaoBladeFlowRenderer() {
    }

    private static FlowVert[][] getOrBuildFlowQuads() {
        BakedModel bladeModel = Minecraft.getInstance().getModelManager().getModel(ModaoQianrenClient.BLADE_ONLY_MODEL);
        if (bladeModel == null) {
            return null;
        }
        if (cachedQuads != null && cachedModel == bladeModel) {
            return cachedQuads;
        }

        List<BakedQuad> raw = new ArrayList<>();
        RandomSource rand = RandomSource.create(42L);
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
        float minZ = Float.POSITIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
        for (BakedQuad q : raw) {
            int[] data = q.getVertices();
            if (data.length < 32) continue;
            for (int k = 0; k < 4; k++) {
                float y = Float.intBitsToFloat(data[k * 8 + 1]);
                float z = Float.intBitsToFloat(data[k * 8 + 2]);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
            }
        }
        float invY = 1.0F / Math.max(1e-5F, maxY - minY);
        float invZ = 1.0F / Math.max(1e-5F, maxZ - minZ);

        // Slice quads along horizontal Y bands so vertex-interpolated purple light waves flow silky-smooth!
        List<FlowVert[]> out = new ArrayList<>(raw.size() * 2);
        for (BakedQuad q : raw) {
            int[] data = q.getVertices();
            if (data.length < 32) continue;
            FlowVert v0 = unpack(data, 0, minY, invY, minZ, invZ);
            FlowVert v1 = unpack(data, 8, minY, invY, minZ, invZ);
            FlowVert v2 = unpack(data, 16, minY, invY, minZ, invZ);
            FlowVert v3 = unpack(data, 24, minY, invY, minZ, invZ);
            sliceTriToBands(v0, v1, v2, minY, maxY, out);
            sliceTriToBands(v0, v2, v3, minY, maxY, out);
        }

        cachedModel = bladeModel;
        cachedQuads = out.toArray(FlowVert[][]::new);
        return cachedQuads;
    }

    private static FlowVert unpack(int[] data, int off, float minY, float invY, float minZ, float invZ) {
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
        float edgeBias = 1.0F - Mth.clamp((z - minZ) * invZ, 0.0F, 1.0F);
        return new FlowVert(x, y, z, u, v, nx, ny, nz, h, edgeBias);
    }

    private static void sliceTriToBands(FlowVert a, FlowVert b, FlowVert c, float minY, float maxY, List<FlowVert[]> out) {
        float tLo = Math.min(a.y, Math.min(b.y, c.y));
        float tHi = Math.max(a.y, Math.max(b.y, c.y));
        float step = (maxY - minY) / FLOW_BANDS;
        int bStart = Math.max(0, (int) Math.floor((tLo - minY) / step));
        int bEnd = Math.min(FLOW_BANDS - 1, (int) Math.floor((tHi - minY) / step));
        if (bStart == bEnd) {
            out.add(new FlowVert[] {a, b, c, c});
            return;
        }
        for (int band = bStart; band <= bEnd; band++) {
            float y0 = minY + band * step;
            float y1 = (band == FLOW_BANDS - 1) ? (maxY + 1e-4F) : (minY + (band + 1) * step);
            List<FlowVert> poly = new ArrayList<>(6);
            poly.add(a); poly.add(b); poly.add(c);
            poly = clipY(poly, y0, true);
            if (poly.size() < 3) continue;
            poly = clipY(poly, y1, false);
            if (poly.size() < 3) continue;
            FlowVert root = poly.get(0);
            int i = 1;
            while (i + 1 < poly.size()) {
                if (i + 2 < poly.size()) {
                    out.add(new FlowVert[] {root, poly.get(i), poly.get(i + 1), poly.get(i + 2)});
                    i += 2;
                } else {
                    out.add(new FlowVert[] {root, poly.get(i), poly.get(i + 1), poly.get(i + 1)});
                    i += 1;
                }
            }
        }
    }

    private static List<FlowVert> clipY(List<FlowVert> poly, float yCut, boolean keepAbove) {
        List<FlowVert> out = new ArrayList<>(poly.size() + 1);
        int n = poly.size();
        for (int i = 0; i < n; i++) {
            FlowVert cur = poly.get(i);
            FlowVert nxt = poly.get((i + 1) % n);
            float dc = keepAbove ? (cur.y - yCut) : (yCut - cur.y);
            float dn = keepAbove ? (nxt.y - yCut) : (yCut - nxt.y);
            boolean inC = dc >= -1e-6F;
            boolean inN = dn >= -1e-6F;
            if (inC) out.add(cur);
            if (inC != inN) {
                float t = Mth.clamp(dc / (dc - dn), 0.0F, 1.0F);
                out.add(FlowVert.lerp(cur, nxt, t));
            }
        }
        return out;
    }

    /**
     * Renders the traveling purple light-flow ("紫色流光") directly over the intact crystal blade.
     * Automatically skips Iris shadow passes, shattered state, and active reconstruction.
     */
    public static void renderFlowOverlay(
            LivingEntity entity, ItemStack stack, PoseStack poseStack, MultiBufferSource bufferSource
    ) {
        if (ModaoIrisCompat.isRenderingShadowPass()) {
            return;
        }
        if (entity != null) {
            if (ModaoClientState.getBladeState(entity.getId()) != ModaoClientState.STATE_FULL) {
                return;
            }
            if (ModaoClientState.sampleReconstructProgress(entity.getId()) >= 0.0F) {
                return;
            }
        }

        FlowVert[][] quads = getOrBuildFlowQuads();
        if (quads == null || quads.length == 0) {
            return;
        }

        int tier = (stack.getItem() instanceof ModaoQianrenItem item) ? item.getWeaponTier() : 1;
        boolean charging = entity != null && entity.isUsingItem()
                && ItemStack.isSameItemSameTags(entity.getUseItem(), stack);
        boolean shaders = ModaoIrisCompat.isShaderPackInUse();

        float timeSec = (float) ((ModaoClientState.animationNanos() / 1.0E9) % 1000.0);
        float speedMult = charging ? 2.35F : 1.0F;
        float tierGain = switch (tier) {
            case 3 -> 1.24F;
            case 2 -> 1.08F;
            default -> 0.92F;
        };
        float shaderGain = shaders ? 1.18F : 0.88F;
        float overallGain = tierGain * shaderGain * (charging ? 1.35F : 1.0F);

        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        VertexConsumer vc = bufferSource.getBuffer(ModaoRenderTypes.CRYSTAL_SHARD_GLOW);
        Vector3f outNorm = new Vector3f();

        float phase1Offset = timeSec * 0.86F * speedMult;
        float phase2Offset = timeSec * 0.48F * speedMult;
        float breathe = 0.88F + 0.12F * Mth.sin(timeSec * 3.1F);

        for (FlowVert[] q : quads) {
            for (int k = 0; k < 4; k++) {
                FlowVert v = q[k];
                // Primary traveling purple shimmer wave sweeping cleanly guard -> 20° Tang-dao tip
                float d1 = wrapDist(v.h * 1.15F - phase1Offset + v.edgeBias * 0.14F);
                float wave1 = (float) Math.exp(-(d1 * d1) / 0.022F);

                // Secondary counter-harmonic amethyst spirit pulse
                float d2 = wrapDist(v.h * 2.10F - phase2Offset - v.edgeBias * 0.22F);
                float wave2 = (float) Math.exp(-(d2 * d2) / 0.048F) * 0.45F;

                // Subtle continuous cutting-edge & tip amethyst rim sheen
                float edgeRim = v.edgeBias * v.edgeBias * 0.20F * breathe;
                float tipShimmer = (v.h > 0.82F)
                        ? ((v.h - 0.82F) / 0.18F) * (0.14F + 0.14F * Mth.sin(timeSec * 4.5F))
                        : 0.0F;

                float intensity = Mth.clamp((wave1 * 0.78F + wave2 + edgeRim + tipShimmer) * overallGain, 0.0F, 0.95F);
                float coreHot = Mth.clamp(wave1 * 0.72F + tipShimmer, 0.0F, 1.0F);

                // Royal violet aura shifting to bright lavender-white along the crest of each flowing wave!
                float r = Mth.lerp(coreHot, 0.74F, 1.00F);
                float g = Mth.lerp(coreHot, 0.26F, 0.76F);
                float b = 1.00F;

                VertexMatrices.normal(pose).transform(v.nx, v.ny, v.nz, outNorm);
                vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(mat), v.x, v.y, v.z)
                        .color(r, g, b, intensity)
                        .uv(v.u, v.v)
                        .overlayCoords(OverlayTexture.NO_OVERLAY)
                        .uv2(LightTexture.FULL_BRIGHT)
                        .normal(outNorm.x, outNorm.y, outNorm.z).endVertex();
            }
        }
    }

    /** Signed wrap distance to nearest integer in [-0.5, +0.5]. */
    private static float wrapDist(float x) {
        float f = x - Mth.floor(x);
        return f > 0.5F ? f - 1.0F : f;
    }
}
