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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * High-speed triangulated OBJ renderer for Minecraft 1.21.1 (Vanilla / Sodium / Iris compatible)
 * with genuine self-illuminated anime cel-shading (自发光卡渲) + smooth welded inverted-hull ink outlines.
 */
public final class ArisObjMesh {
    public static final ResourceLocation TEX_BODY = tex("aris_body.png");
    public static final ResourceLocation TEX_FACE = tex("aris_face.png");
    public static final ResourceLocation TEX_EYEMOUTH = tex("aris_eyemouth.png");
    public static final ResourceLocation TEX_HAIR = tex("aris_hair.png");
    public static final ResourceLocation TEX_HALO = tex("aris_halo.png");
    public static final ResourceLocation TEX_WEAPON = tex("aris_weapon.png");
    public static final ResourceLocation TEX_OUTLINE = ArisGearMod.id("textures/vfx/aris_outline.png");

    // View-space anime studio key light (upper-front-left): keeps cel bands flattering at every camera angle
    private static final float KEY_LX = 0.32F;
    private static final float KEY_LY = 0.72F;
    private static final float KEY_LZ = 0.615F;

    private static ResourceLocation tex(String file) {
        return ArisGearMod.id("textures/entity/aris_gear/" + file);
    }

    private enum ShadeProfile {
        FACE,
        EYES,
        HAIR,
        BODY,
        ARMOR,
        HALO
    }

    private record Batch(
            String material,
            ResourceLocation texture,
            ShadeProfile profile,
            float[] data,       // 3 corners * 8 floats (x,y,z,u,v,nx,ny,nz) = 24 floats/tri
            float[] smoothNrms  // 3 corners * 3 floats (position-welded smooth normal for crisp ink outline)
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

        // Accumulate position-welded smooth normals across the whole mesh so inverted-hull outlines never crack at UV seams!
        Map<Long, float[]> weldedNrm = new HashMap<>();
        for (List<int[]> tris : matTris.values()) {
            for (int[] t : tris) {
                for (int c = 0; c < 3; c++) {
                    float[] v = pos.get(t[c * 3]);
                    float[] vn = nrms.get(t[c * 3 + 2]);
                    long key = posHash(v[0], v[1], v[2]);
                    float[] acc = weldedNrm.computeIfAbsent(key, k -> new float[3]);
                    acc[0] += vn[0];
                    acc[1] += vn[1];
                    acc[2] += vn[2];
                }
            }
        }
        for (float[] acc : weldedNrm.values()) {
            float len = Mth.sqrt(acc[0] * acc[0] + acc[1] * acc[1] + acc[2] * acc[2]);
            if (len > 1e-6F) {
                acc[0] /= len;
                acc[1] /= len;
                acc[2] /= len;
            } else {
                acc[0] = 0.0F;
                acc[1] = 1.0F;
                acc[2] = 0.0F;
            }
        }

        List<Batch> built = new ArrayList<>(matTris.size());
        for (Map.Entry<String, List<int[]>> entry : matTris.entrySet()) {
            String mat = entry.getKey();
            List<int[]> tris = entry.getValue();
            float[] data = new float[tris.size() * 24];
            float[] smooth = new float[tris.size() * 9];
            int idx = 0;
            int sidx = 0;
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
                    float[] sn = weldedNrm.get(posHash(v[0], v[1], v[2]));
                    smooth[sidx++] = sn[0];
                    smooth[sidx++] = sn[1];
                    smooth[sidx++] = sn[2];
                }
            }
            built.add(new Batch(mat, textureForMaterial(mat), profileForMaterial(mat), data, smooth));
        }
        return new ArisObjMesh(built, pivot);
    }

    private static long posHash(float x, float y, float z) {
        long ix = Math.round(x * 10000.0) & 0x1FFFFFL;
        long iy = Math.round(y * 10000.0) & 0x1FFFFFL;
        long iz = Math.round(z * 10000.0) & 0x1FFFFFL;
        return (ix << 42) | (iy << 21) | iz;
    }

    private static int[] parseCorner(String tok) {
        String[] parts = tok.split("/");
        int vi = Integer.parseInt(parts[0]) - 1;
        int ti = parts.length > 1 && !parts[1].isEmpty() ? Integer.parseInt(parts[1]) - 1 : vi;
        int ni = parts.length > 2 && !parts[2].isEmpty() ? Integer.parseInt(parts[2]) - 1 : vi;
        return new int[]{vi, ti, ni};
    }

    private static ResourceLocation textureForMaterial(String mat) {
        return switch (mat) {
            case "aris_face" -> TEX_FACE;
            case "aris_eyemouth" -> TEX_EYEMOUTH;
            case "aris_hair" -> TEX_HAIR;
            case "aris_halo" -> TEX_HALO;
            case "aris_weapon" -> TEX_WEAPON;
            default -> TEX_BODY;
        };
    }

    private static ShadeProfile profileForMaterial(String mat) {
        return switch (mat) {
            case "aris_face" -> ShadeProfile.FACE;
            case "aris_eyemouth" -> ShadeProfile.EYES;
            case "aris_hair" -> ShadeProfile.HAIR;
            case "aris_halo" -> ShadeProfile.HALO;
            case "aris_armor" -> ShadeProfile.ARMOR;
            default -> ShadeProfile.BODY;
        };
    }

    /** Renders with self-illuminated anime cel-shading, without ink outline (used for floating gear). */
    public void render(PoseStack poseStack, MultiBufferSource buffers, int packedLight) {
        render(poseStack, buffers, packedLight, false);
    }

    /**
     * Renders with self-illuminated anime cel-shading (自发光卡渲).
     *
     * @param withInkOutline true on character body/head/hair to add a subtle inverted-hull anime outline.
     */
    public void render(PoseStack poseStack, MultiBufferSource buffers, int packedLight, boolean withInkOutline) {
        if (batches.isEmpty()) return;
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f nmat = pose.normal();

        for (Batch batch : batches) {
            // Self-illuminated cel-shading: always Full Bright + crisp 2-band toon ramp + cool shadow tint + rim light!
            if (batch.profile == ShadeProfile.HALO) {
                VertexConsumer base = buffers.getBuffer(RenderType.entityTranslucentEmissive(batch.texture));
                emitFlat(base, mat, batch.data, 0xFFFFFFFF, LightTexture.FULL_BRIGHT);
                VertexConsumer glow = buffers.getBuffer(RenderType.eyes(batch.texture));
                emitFlat(glow, mat, batch.data, 0xB8CCFFFF, LightTexture.FULL_BRIGHT);
                continue;
            }

            VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(batch.texture));
            emitCelShaded(out, mat, nmat, batch.data, batch.profile);

            // Soft cyan eye sparkle self-emission on Aris's eyes
            if (batch.profile == ShadeProfile.EYES) {
                VertexConsumer eyeGlow = buffers.getBuffer(RenderType.eyes(batch.texture));
                emitFlat(eyeGlow, mat, batch.data, 0x2670E8FF, LightTexture.FULL_BRIGHT);
            }

            // Subtle crisp dark-indigo anime ink outline (inverted-hull with GPU backface culling via entitySolid)
            if (withInkOutline && (batch.profile == ShadeProfile.HAIR
                    || batch.profile == ShadeProfile.BODY
                    || batch.profile == ShadeProfile.FACE)) {
                float thickness = switch (batch.profile) {
                    case FACE -> 0.0020F;
                    case HAIR -> 0.0036F;
                    default -> 0.0032F;
                };
                VertexConsumer outlineBuf = buffers.getBuffer(RenderType.entitySolid(TEX_OUTLINE));
                emitInvertedHullOutline(outlineBuf, mat, batch.data, batch.smoothNrms, thickness, 0xFF282D42);
            }
        }
    }

    /**
     * Self-illuminated 2-band anime cel-shader:
     * Uses the TRUE transformed vertex normal for crisp 2-band toon ramp + cool blue-violet shadow tint
     * + cyan-white rim highlight, then submits neutral upward normal `(0, 1, 0)` with `FULL_BRIGHT`
     * so vanilla Minecraft directional diffuse never muddies the anime palette!
     */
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
        // Submit constant neutral normal (0, 1, 0) + FULL_BRIGHT so Minecraft diffuse multiplier stays 1.0 (pure self-lit cel shading!)
        out.addVertex(p.x, p.y, p.z, argb, d[o + 3], d[o + 4], OverlayTexture.NO_OVERLAY, LightTexture.FULL_BRIGHT, 0.0F, 1.0F, 0.0F);
    }

    private static int evaluateToonColor(float nx, float ny, float nz, ShadeProfile profile) {
        if (profile == ShadeProfile.EYES) {
            return 0xFFFFFFFF; // Radiant pure anime eyes
        }

        float ndotl = nx * KEY_LX + ny * KEY_LY + nz * KEY_LZ;
        // View-space Fresnel rim (camera looks along -Z, so grazing edge has |nz| near 0)
        float fresnel = 1.0F - Math.abs(nz);

        float r, g, b;
        if (profile == ShadeProfile.FACE) {
            // Flat radiant anime face: ONLY ultra-soft peach shadow under extreme chin (ndotl < -0.25)
            float lit = smoothstep(-0.34F, -0.18F, ndotl);
            r = Mth.lerp(lit, 0.95F, 1.00F);
            g = Mth.lerp(lit, 0.90F, 1.00F);
            b = Mth.lerp(lit, 0.92F, 1.00F);
        } else if (profile == ShadeProfile.HAIR) {
            // Crisp 2-band anime hair with cool lavender-indigo shadow + crisp rim highlight
            float lit = smoothstep(0.02F, 0.14F, ndotl);
            r = Mth.lerp(lit, 0.78F, 1.00F);
            g = Mth.lerp(lit, 0.80F, 1.00F);
            b = Mth.lerp(lit, 0.91F, 1.00F);
            // Subtle anime angel-ring sheen along upper crown
            float sheen = smoothstep(0.76F, 0.94F, ndotl) * 0.08F;
            float rim = smoothstep(0.66F, 0.90F, fresnel) * 0.14F;
            r = Math.min(1.0F, r + sheen + rim * 0.85F);
            g = Math.min(1.0F, g + sheen + rim * 0.96F);
            b = Math.min(1.0F, b + sheen + rim);
        } else if (profile == ShadeProfile.ARMOR) {
            // Sharp mecha cel-shading with crisp cyan-white edge rim
            float lit = smoothstep(-0.02F, 0.10F, ndotl);
            r = Mth.lerp(lit, 0.74F, 1.00F);
            g = Mth.lerp(lit, 0.79F, 1.00F);
            b = Mth.lerp(lit, 0.91F, 1.00F);
            float rim = smoothstep(0.64F, 0.90F, fresnel) * 0.18F;
            r = Math.min(1.0F, r + rim * 0.72F);
            g = Math.min(1.0F, g + rim * 0.95F);
            b = Math.min(1.0F, b + rim);
        } else {
            // BODY (skin + bodysuit + skirt + stockings): soft anime cel shadow + clean rim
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
        out.addVertex(p.x, p.y, p.z, argb, d[o + 3], d[o + 4], OverlayTexture.NO_OVERLAY, light, 0.0F, 1.0F, 0.0F);
    }

    /**
     * Inverted-hull anime ink outline: extrudes vertices outward along position-welded smooth normals
     * and emits reversed winding (c0, c2, c1, c1) with GPU backface culling so only crisp silhouette rims show.
     */
    private static void emitInvertedHullOutline(
            VertexConsumer out, Matrix4f mat, float[] d, float[] sn, float thickness, int argb
    ) {
        Vector3f p0 = new Vector3f(), p1 = new Vector3f(), p2 = new Vector3f();
        int nTris = d.length / 24;
        for (int t = 0; t < nTris; t++) {
            int o = t * 24;
            int s = t * 9;
            p0.set(d[o] + sn[s] * thickness, d[o + 1] + sn[s + 1] * thickness, d[o + 2] + sn[s + 2] * thickness).mulPosition(mat);
            p1.set(d[o + 8] + sn[s + 3] * thickness, d[o + 9] + sn[s + 4] * thickness, d[o + 10] + sn[s + 5] * thickness).mulPosition(mat);
            p2.set(d[o + 16] + sn[s + 6] * thickness, d[o + 17] + sn[s + 7] * thickness, d[o + 18] + sn[s + 8] * thickness).mulPosition(mat);

            // Reversed winding (p0, p2, p1, p1) so front faces cull away and only back-facing outline rim renders!
            out.addVertex(p0.x, p0.y, p0.z, argb, 0.5F, 0.5F, OverlayTexture.NO_OVERLAY, LightTexture.FULL_BRIGHT, 0.0F, 1.0F, 0.0F);
            out.addVertex(p2.x, p2.y, p2.z, argb, 0.5F, 0.5F, OverlayTexture.NO_OVERLAY, LightTexture.FULL_BRIGHT, 0.0F, 1.0F, 0.0F);
            out.addVertex(p1.x, p1.y, p1.z, argb, 0.5F, 0.5F, OverlayTexture.NO_OVERLAY, LightTexture.FULL_BRIGHT, 0.0F, 1.0F, 0.0F);
            out.addVertex(p1.x, p1.y, p1.z, argb, 0.5F, 0.5F, OverlayTexture.NO_OVERLAY, LightTexture.FULL_BRIGHT, 0.0F, 1.0F, 0.0F);
        }
    }
}
