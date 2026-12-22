package com.cyrenebow.client.renderer;

import com.cyrenebow.CyreneBowMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.io.BufferedReader;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Runtime high-poly OBJ mesh loader & dual-pass Sodium/Iris/ImmediatelyFast-safe renderer
 * for the colossal sculpted 3D iridescent crystal Infinity (∞) sculpture hovering high in the sky!
 */
public final class CyreneInfinitySkyMesh {
    private static final ResourceLocation OBJ_LOC = CyreneBowMod.id("models/entity/cyrene_infinity_sky.obj");
    private static final ResourceLocation BASE_TEX = CyreneBowMod.id("textures/entity/cyrene_infinity_sky.png");
    private static final ResourceLocation GLOW_TEX = CyreneBowMod.id("textures/entity/cyrene_infinity_sky_glow.png");
    private static final Pattern SPACE = Pattern.compile("\\s+");

    private static volatile CyreneInfinitySkyMesh INSTANCE;

    private final float[] vx, vy, vz;
    private final float[] nx, ny, nz;
    private final float[] uu, vv;
    private final int triCount;

    private CyreneInfinitySkyMesh(float[] vx, float[] vy, float[] vz,
                                  float[] nx, float[] ny, float[] nz,
                                  float[] uu, float[] vv, int triCount) {
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        this.nx = nx;
        this.ny = ny;
        this.nz = nz;
        this.uu = uu;
        this.vv = vv;
        this.triCount = triCount;
    }

    public static void invalidate() {
        INSTANCE = null;
    }

    public static CyreneInfinitySkyMesh getOrLoad() {
        CyreneInfinitySkyMesh m = INSTANCE;
        if (m != null) return m;
        try {
            m = load(Minecraft.getInstance().getResourceManager());
            INSTANCE = m;
            return m;
        } catch (Exception e) {
            CyreneBowMod.LOGGER.error("Failed to load 3D sky infinity OBJ {}", OBJ_LOC, e);
            return null;
        }
    }

    private static CyreneInfinitySkyMesh load(ResourceManager rm) throws Exception {
        List<float[]> pos = new ArrayList<>(1200);
        List<float[]> uvs = new ArrayList<>(1200);
        List<float[]> nrm = new ArrayList<>(1200);
        List<int[]> faces = new ArrayList<>(2200);

        try (BufferedReader br = rm.openAsReader(OBJ_LOC)) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] tok = SPACE.split(line);
                switch (tok[0]) {
                    case "v" -> pos.add(new float[]{Float.parseFloat(tok[1]), Float.parseFloat(tok[2]), Float.parseFloat(tok[3])});
                    case "vt" -> uvs.add(new float[]{Float.parseFloat(tok[1]), 1.0F - Float.parseFloat(tok[2])});
                    case "vn" -> nrm.add(new float[]{Float.parseFloat(tok[1]), Float.parseFloat(tok[2]), Float.parseFloat(tok[3])});
                    case "f" -> {
                        int[] tri = new int[9];
                        for (int k = 0; k < 3; k++) {
                            String[] p = tok[k + 1].split("/");
                            tri[k * 3]     = Integer.parseInt(p[0]) - 1;
                            tri[k * 3 + 1] = Integer.parseInt(p[1]) - 1;
                            tri[k * 3 + 2] = p.length > 2 && !p[2].isEmpty() ? Integer.parseInt(p[2]) - 1 : -1;
                        }
                        faces.add(tri);
                    }
                }
            }
        }

        int nTris = faces.size();
        int nVerts = nTris * 3;
        float[] vx = new float[nVerts], vy = new float[nVerts], vz = new float[nVerts];
        float[] nx = new float[nVerts], ny = new float[nVerts], nz = new float[nVerts];
        float[] uu = new float[nVerts], vv = new float[nVerts];

        for (int i = 0; i < nTris; i++) {
            int[] f = faces.get(i);
            for (int k = 0; k < 3; k++) {
                int out = i * 3 + k;
                float[] p = pos.get(f[k * 3]);
                float[] t = uvs.get(f[k * 3 + 1]);
                float[] n = f[k * 3 + 2] >= 0 ? nrm.get(f[k * 3 + 2]) : new float[]{0, 1, 0};
                vx[out] = p[0]; vy[out] = p[1]; vz[out] = p[2];
                uu[out] = t[0]; vv[out] = t[1];
                nx[out] = n[0]; ny[out] = n[1]; nz[out] = n[2];
            }
        }
        return new CyreneInfinitySkyMesh(vx, vy, vz, nx, ny, nz, uu, vv, nTris);
    }

    /**
     * Renders the 3D sculpted iridescent ∞ sculpture with high ethereal transparency AND
     * unmistakable vivid colorful flowing rainbow self-emissive radiance (Vanilla, Sodium & Iris safe)!
     * - Pass 1 (entityTranslucentEmissive): 100% self-luminous translucent rainbow crystal body
     * - Pass 2 (eyes additive): vibrant counter-scrolling colorful rainbow energy ribbons & facet rims
     */
    public void render(PoseStack stack, MultiBufferSource buffers, float alpha, float ageSec) {
        if (alpha <= 0.01F || triCount <= 0) return;

        PoseStack.Pose pose = stack.last();
        Matrix4f pm = pose.pose();
        Matrix3f nm = pose.normal();

        float breathe = 0.90F + 0.10F * Mth.sin(ageSec * 2.6F);
        // Ethereal translucent self-emissive crystal body (~56% alpha so sky/stars still shine through!)
        int baseA = Math.round(Mth.clamp(alpha * 144.0F, 0.0F, 255.0F));
        int baseColor = (baseA << 24) | 0xFFFFFF;

        // Luminous colorful flowing rainbow additive emissive ribbons (high-luminance chromatic shimmer!)
        float shimmer = 0.5F + 0.5F * Mth.sin(ageSec * 2.3F);
        int gR = Math.round(Mth.clamp(Mth.lerp(shimmer, 224.0F, 255.0F) * alpha * breathe, 0.0F, 255.0F));
        int gG = Math.round(Mth.clamp(Mth.lerp(shimmer, 236.0F, 244.0F) * alpha * breathe, 0.0F, 255.0F));
        int gB = Math.round(Mth.clamp(Mth.lerp(shimmer, 255.0F, 236.0F) * alpha * breathe, 0.0F, 255.0F));
        int gA = Math.round(Mth.clamp(alpha * 232.0F * breathe, 0.0F, 255.0F));
        int glowColor = (gA << 24) | (gR << 16) | (gG << 8) | gB;

        // Dual-speed seamless flowing rainbow UV scrolling around the closed ∞ curve!
        float uvScrollBase = (ageSec * 0.28F) % 1.0F;
        float uvScrollGlow = (ageSec * 0.52F) % 1.0F;

        emit(buffers.getBuffer(RenderType.entityTranslucentEmissive(BASE_TEX)), pm, nm, baseColor, LightTexture.FULL_BRIGHT, false, uvScrollBase);
        emit(buffers.getBuffer(RenderType.eyes(GLOW_TEX)), pm, nm, glowColor, LightTexture.FULL_BRIGHT, true, uvScrollGlow);
    }

    private void emit(VertexConsumer out, Matrix4f pm, Matrix3f nm, int color, int light, boolean doubleSided, float uvScroll) {
        float m00 = pm.m00(), m01 = pm.m10(), m02 = pm.m20(), m03 = pm.m30();
        float m10 = pm.m01(), m11 = pm.m11(), m12 = pm.m21(), m13 = pm.m31();
        float m20 = pm.m02(), m21 = pm.m12(), m22 = pm.m22(), m23 = pm.m32();

        float n00 = nm.m00(), n01 = nm.m10(), n02 = nm.m20();
        float n10 = nm.m01(), n11 = nm.m11(), n12 = nm.m21();
        float n20 = nm.m02(), n21 = nm.m12(), n22 = nm.m22();

        for (int i = 0; i < triCount; i++) {
            int a = i * 3;
            int b = a + 1;
            int c = a + 2;

            float ax = m00 * vx[a] + m01 * vy[a] + m02 * vz[a] + m03;
            float ay = m10 * vx[a] + m11 * vy[a] + m12 * vz[a] + m13;
            float az = m20 * vx[a] + m21 * vy[a] + m22 * vz[a] + m23;
            float anx = n00 * nx[a] + n01 * ny[a] + n02 * nz[a];
            float any = n10 * nx[a] + n11 * ny[a] + n12 * nz[a];
            float anz = n20 * nx[a] + n21 * ny[a] + n22 * nz[a];

            float bx = m00 * vx[b] + m01 * vy[b] + m02 * vz[b] + m03;
            float by = m10 * vx[b] + m11 * vy[b] + m12 * vz[b] + m13;
            float bz = m20 * vx[b] + m21 * vy[b] + m22 * vz[b] + m23;
            float bnx = n00 * nx[b] + n01 * ny[b] + n02 * nz[b];
            float bny = n10 * nx[b] + n11 * ny[b] + n12 * nz[b];
            float bnz = n20 * nx[b] + n21 * ny[b] + n22 * nz[b];

            float cx = m00 * vx[c] + m01 * vy[c] + m02 * vz[c] + m03;
            float cy = m10 * vx[c] + m11 * vy[c] + m12 * vz[c] + m13;
            float cz = m20 * vx[c] + m21 * vy[c] + m22 * vz[c] + m23;
            float cnx = n00 * nx[c] + n01 * ny[c] + n02 * nz[c];
            float cny = n10 * nx[c] + n11 * ny[c] + n12 * nz[c];
            float cnz = n20 * nx[c] + n21 * ny[c] + n22 * nz[c];

            float ua = uu[a] + uvScroll;
            float ub = uu[b] + uvScroll;
            float uc = uu[c] + uvScroll;
            // NEW_ENTITY uses QUADS (emit triangle as A, B, C, C)
            out.vertex(ax, ay, az).color(color).uv(ua, vv[a]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(anx, any, anz).endVertex();
            out.vertex(bx, by, bz).color(color).uv(ub, vv[b]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(bnx, bny, bnz).endVertex();
            out.vertex(cx, cy, cz).color(color).uv(uc, vv[c]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(cnx, cny, cnz).endVertex();
            out.vertex(cx, cy, cz).color(color).uv(uc, vv[c]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(cnx, cny, cnz).endVertex();

            if (doubleSided) {
                out.vertex(ax, ay, az).color(color).uv(ua, vv[a]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(-anx, -any, -anz).endVertex();
                out.vertex(cx, cy, cz).color(color).uv(uc, vv[c]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(-cnx, -cny, -cnz).endVertex();
                out.vertex(bx, by, bz).color(color).uv(ub, vv[b]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(-bnx, -bny, -bnz).endVertex();
                out.vertex(bx, by, bz).color(color).uv(ub, vv[b]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(-bnx, -bny, -bnz).endVertex();
            }
        }
    }
}
