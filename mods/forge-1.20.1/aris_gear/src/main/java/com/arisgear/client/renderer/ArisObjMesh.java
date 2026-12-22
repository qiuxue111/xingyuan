package com.arisgear.client.renderer;

import com.arisgear.ArisGearMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lightweight triangulated OBJ renderer for Aris floating mecha gear (Minecraft 1.21.1 Vanilla / Sodium / Iris)
 * with self-illuminated anime cel-shading (自发光卡渲) and emissive halo rendering.
 */
public final class ArisObjMesh {
    public static final ResourceLocation TEX_BODY = tex("aris_body.png");
    public static final ResourceLocation TEX_HALO = tex("aris_halo.png");

    // View-space studio key light (upper-front-left): keeps cel bands crisp at every camera angle
    private static final float KEY_LX = 0.32F;
    private static final float KEY_LY = 0.72F;
    private static final float KEY_LZ = 0.615F;

    private static ResourceLocation tex(String file) {
        return ArisGearMod.id("textures/entity/aris_gear/" + file);
    }

    private enum ShadeProfile {
        BODY,
        ARMOR,
        HALO
    }

    private record Batch(
            String material,
            ResourceLocation texture,
            ShadeProfile profile,
            float[] data // 3 corners * 8 floats (x,y,z,u,v,nx,ny,nz) = 24 floats/tri
    ) {
    }

    private final List<Batch> batches;
    private final Vector3f pivotMc;

    private ArisObjMesh(List<Batch> batches, Vector3f pivotMc) {
        this.batches = batches;
        this.pivotMc = pivotMc;
    }

    public Vector3f pivotMc() {
        return pivotMc;
    }

    public static ArisObjMesh load(ResourceManager resources, String relObjPath) {
        ResourceLocation loc = ArisGearMod.id("models/entity/aris_gear/" + relObjPath);
        List<float[]> pos = new ArrayList<>();
        List<float[]> uvs = new ArrayList<>();
        List<float[]> nrms = new ArrayList<>();
        Map<String, List<int[]>> matTris = new LinkedHashMap<>();
        String curMat = "aris_body";
        Vector3f pivot = new Vector3f();

        try (BufferedReader reader = resources.openAsReader(loc)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) continue;
                if (line.startsWith("# pivot_mc ")) {
                    String[] p = line.trim().split("\\s+");
                    if (p.length >= 5) {
                        pivot.set(Float.parseFloat(p[2]), Float.parseFloat(p[3]), Float.parseFloat(p[4]));
                    }
                } else if (line.startsWith("v ")) {
                    String[] p = line.split("\\s+");
                    pos.add(new float[]{Float.parseFloat(p[1]), Float.parseFloat(p[2]), Float.parseFloat(p[3])});
                } else if (line.startsWith("vt ")) {
                    String[] p = line.split("\\s+");
                    uvs.add(new float[]{Float.parseFloat(p[1]), 1.0F - Float.parseFloat(p[2])});
                } else if (line.startsWith("vn ")) {
                    String[] p = line.split("\\s+");
                    nrms.add(new float[]{Float.parseFloat(p[1]), Float.parseFloat(p[2]), Float.parseFloat(p[3])});
                } else if (line.startsWith("usemtl ")) {
                    curMat = line.substring(7).trim();
                } else if (line.startsWith("f ")) {
                    String[] p = line.split("\\s+");
                    if (p.length >= 4) {
                        int[] c0 = parseCorner(p[1]);
                        for (int k = 2; k < p.length - 1; k++) {
                            int[] c1 = parseCorner(p[k]);
                            int[] c2 = parseCorner(p[k + 1]);
                            matTris.computeIfAbsent(curMat, m -> new ArrayList<>()).add(new int[]{
                                    c0[0], c0[1], c0[2],
                                    c1[0], c1[1], c1[2],
                                    c2[0], c2[1], c2[2]
                            });
                        }
                    }
                }
            }
        } catch (IOException e) {
            ArisGearMod.LOGGER.error("Failed to load Aris OBJ mesh: {}", loc, e);
            return new ArisObjMesh(List.of(), pivot);
        }

        List<Batch> built = new ArrayList<>(matTris.size());
        for (Map.Entry<String, List<int[]>> entry : matTris.entrySet()) {
            String mat = entry.getKey();
            List<int[]> tris = entry.getValue();
            float[] data = new float[tris.size() * 24];
            int idx = 0;
            for (int[] t : tris) {
                for (int c = 0; c < 3; c++) {
                    float[] v = pos.get(t[c * 3]);
                    float[] vt = uvs.get(t[c * 3 + 1]);
                    float[] vn = nrms.get(t[c * 3 + 2]);
                    data[idx++] = v[0];
                    data[idx++] = v[1];
                    data[idx++] = v[2];
                    data[idx++] = vt[0];
                    data[idx++] = vt[1];
                    data[idx++] = vn[0];
                    data[idx++] = vn[1];
                    data[idx++] = vn[2];
                }
            }
            built.add(new Batch(mat, textureForMaterial(mat), profileForMaterial(mat), data));
        }
        return new ArisObjMesh(built, pivot);
    }

    private static int[] parseCorner(String tok) {
        String[] parts = tok.split("/");
        int vi = Integer.parseInt(parts[0]) - 1;
        int ti = parts.length > 1 && !parts[1].isEmpty() ? Integer.parseInt(parts[1]) - 1 : vi;
        int ni = parts.length > 2 && !parts[2].isEmpty() ? Integer.parseInt(parts[2]) - 1 : vi;
        return new int[]{vi, ti, ni};
    }

    private static ResourceLocation textureForMaterial(String mat) {
        return "aris_halo".equals(mat) ? TEX_HALO : TEX_BODY;
    }

    private static ShadeProfile profileForMaterial(String mat) {
        return switch (mat) {
            case "aris_halo" -> ShadeProfile.HALO;
            case "aris_armor" -> ShadeProfile.ARMOR;
            default -> ShadeProfile.BODY;
        };
    }

    public void render(PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        render(poseStack, buffers, packedLight, false);
    }

    public void render(PoseStack poseStack, MultiBufferSource buffers, int packedLight, boolean ignoredOutline) {
        if (batches.isEmpty()) return;
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f nmat = pose.normal();

        for (Batch batch : batches) {
            if (batch.profile == ShadeProfile.HALO) {
                VertexConsumer base = buffers.getBuffer(RenderType.entityTranslucentEmissive(batch.texture));
                emitFlat(base, mat, batch.data, 0xFFFFFFFF, LightTexture.FULL_BRIGHT);
                VertexConsumer glow = buffers.getBuffer(RenderType.eyes(batch.texture));
                emitFlat(glow, mat, batch.data, 0xB8CCFFFF, LightTexture.FULL_BRIGHT);
                continue;
            }

            VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(batch.texture));
            emitCelShaded(out, mat, nmat, batch.data, batch.profile);
        }
    }

    private static void emitCelShaded(
            VertexConsumer out, Matrix4f mat, Matrix3f nmat, float[] d, ShadeProfile profile
    ) {
        Vector3f p = new Vector3f();
        Vector3f n = new Vector3f();
        for (int i = 0; i < d.length; i += 24) {
            emitCelCorner(out, mat, nmat, p, n, d, i, profile);
            emitCelCorner(out, mat, nmat, p, n, d, i + 8, profile);
            emitCelCorner(out, mat, nmat, p, n, d, i + 16, profile);
            emitCelCorner(out, mat, nmat, p, n, d, i + 16, profile);
        }
    }

    private static void emitCelCorner(
            VertexConsumer out, Matrix4f mat, Matrix3f nmat,
            Vector3f p, Vector3f n, float[] d, int o, ShadeProfile profile
    ) {
        p.set(d[o], d[o + 1], d[o + 2]).mulPosition(mat);
        n.set(d[o + 5], d[o + 6], d[o + 7]).mul(nmat);
        float len = n.length();
        if (len > 1e-6F) {
            n.div(len);
        } else {
            n.set(0.0F, 1.0F, 0.0F);
        }

        int argb = evaluateToonColor(n.x, n.y, n.z, profile);
        out.vertex(p.x, p.y, p.z).color(argb).uv(d[o + 3], d[o + 4]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0.0F, 1.0F, 0.0F).endVertex();
    }

    private static int evaluateToonColor(float nx, float ny, float nz, ShadeProfile profile) {
        float ndotl = nx * KEY_LX + ny * KEY_LY + nz * KEY_LZ;
        float fresnel = 1.0F - Math.abs(nz);

        float r, g, b;
        if (profile == ShadeProfile.ARMOR) {
            float lit = smoothstep(-0.02F, 0.10F, ndotl);
            r = Mth.lerp(lit, 0.74F, 1.00F);
            g = Mth.lerp(lit, 0.79F, 1.00F);
            b = Mth.lerp(lit, 0.91F, 1.00F);
            float rim = smoothstep(0.64F, 0.90F, fresnel) * 0.18F;
            r = Math.min(1.0F, r + rim * 0.72F);
            g = Math.min(1.0F, g + rim * 0.95F);
            b = Math.min(1.0F, b + rim);
        } else {
            float lit = smoothstep(-0.04F, 0.10F, ndotl);
            r = Mth.lerp(lit, 0.80F, 1.00F);
            g = Mth.lerp(lit, 0.81F, 1.00F);
            b = Mth.lerp(lit, 0.90F, 1.00F);
            float rim = smoothstep(0.68F, 0.92F, fresnel) * 0.12F;
            r = Math.min(1.0F, r + rim * 0.85F);
            g = Math.min(1.0F, g + rim * 0.95F);
            b = Math.min(1.0F, b + rim);
        }

        int ri = Mth.clamp(Math.round(r * 255.0F), 0, 255);
        int gi = Mth.clamp(Math.round(g * 255.0F), 0, 255);
        int bi = Mth.clamp(Math.round(b * 255.0F), 0, 255);
        return 0xFF000000 | (ri << 16) | (gi << 8) | bi;
    }

    private static float smoothstep(float e0, float e1, float x) {
        float t = Mth.clamp((x - e0) / (e1 - e0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static void emitFlat(VertexConsumer out, Matrix4f mat, float[] d, int argb, int light) {
        Vector3f p = new Vector3f();
        for (int i = 0; i < d.length; i += 24) {
            emitFlatCorner(out, mat, p, d, i, argb, light);
            emitFlatCorner(out, mat, p, d, i + 8, argb, light);
            emitFlatCorner(out, mat, p, d, i + 16, argb, light);
            emitFlatCorner(out, mat, p, d, i + 16, argb, light);
        }
    }

    private static void emitFlatCorner(VertexConsumer out, Matrix4f mat, Vector3f p, float[] d, int o, int argb, int light) {
        p.set(d[o], d[o + 1], d[o + 2]).mulPosition(mat);
        out.vertex(p.x, p.y, p.z).color(argb).uv(d[o + 3], d[o + 4]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(0.0F, 1.0F, 0.0F).endVertex();
    }
}
