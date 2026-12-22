package com.mikutwinblades.client.renderer;

import com.mikutwinblades.entity.MikuWaveBeamEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Renders the Stage 2 Converged Twin-Blade Miku Wave Beam (葱绿 + 纯白渐变流动不规则圆柱光波):
 * Shares Cyrene's Iridescent Stream organic pouring irregular cylinder geometry,
 * styled exclusively in Hatsune Miku leek-teal (#1ED8C8 / #39C5BB / #68FFF0) <-> pure pearl-white (#FFFFFF) gradients!
 */
public class MikuWaveBeamRenderer extends EntityRenderer<MikuWaveBeamEntity> {
    private static final int RINGS = 44;
    private static final int SIDES = 14;

    public MikuWaveBeamRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public boolean shouldRender(MikuWaveBeamEntity entity, Frustum camera, double camX, double camY, double camZ) {
        return true;
    }

    @Override
    public void render(
            MikuWaveBeamEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        float age = entity.tickCount + partialTick;
        int maxLife = entity.getMaxLifeTicks();
        float lifeFrac = Mth.clamp(age / (float) maxLife, 0.0F, 1.0F);
        if (lifeFrac >= 1.0F) return;

        float pourFrac = Mth.clamp(age / 10.0F, 0.0F, 1.0F);
        float easePour = 1.0F - (1.0F - pourFrac) * (1.0F - pourFrac);
        float fadeOut = lifeFrac < 0.65F ? 1.0F : Mth.clamp((1.0F - lifeFrac) / 0.35F, 0.0F, 1.0F);
        float swell = 0.88F + 0.26F * Mth.sin(lifeFrac * Mth.PI);

        float fullLen = entity.getStreamLength();
        float headDist = fullLen * easePour;
        float detachFrac = Mth.clamp((age - 13.0F) / (float) Math.max(1, maxLife - 13), 0.0F, 1.0F);
        float tailDist = fullLen * 0.78F * (detachFrac * detachFrac);
        float segSpan = headDist - tailDist;
        if (segSpan < 0.35F) return;

        float baseR = entity.getBaseRadius() * swell * (0.62F + 0.38F * fadeOut);
        float seed = (entity.getShapeSeed() % 1000) * 0.017F;
        float flowT = age * 0.52F;

        Vec3 fwd = entity.getFlowDir();
        Vec3 refUp = Math.abs(fwd.y) < 0.92 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 right = fwd.cross(refUp).normalize();
        Vec3 up = right.cross(fwd).normalize();

        float fx = (float) fwd.x, fy = (float) fwd.y, fz = (float) fwd.z;
        float ux = (float) right.x, uy = (float) right.y, uz = (float) right.z;
        float vx = (float) up.x, vy = (float) up.y, vz = (float) up.z;

        poseStack.pushPose();
        Matrix4f mat = poseStack.last().pose();

        float[][] ox = new float[RINGS + 1][SIDES];
        float[][] oy = new float[RINGS + 1][SIDES];
        float[][] oz = new float[RINGS + 1][SIDES];

        float[][] ix = new float[RINGS + 1][SIDES];
        float[][] iy = new float[RINGS + 1][SIDES];
        float[][] iz = new float[RINGS + 1][SIDES];

        for (int i = 0; i <= RINGS; i++) {
            float s = i / (float) RINGS;
            float dist = tailDist + s * segSpan;

            float meanderAmp = 0.44F * Mth.sin(s * Mth.PI);
            float mx = Mth.sin(s * 10.5F - flowT * 1.4F + seed) * meanderAmp;
            float my = Mth.cos(s * 8.8F - flowT * 1.2F + seed * 1.7F) * meanderAmp;

            float cx = fx * dist + ux * mx + vx * my;
            float cy = fy * dist + uy * mx + vy * my;
            float cz = fz * dist + uz * mx + vz * my;

            float tailMin = Mth.lerp(detachFrac, 0.06F, 0.025F);
            float envStart = Mth.clamp(s * 9.0F + tailMin, tailMin, 1.0F);
            float envEnd = Mth.sqrt(Mth.clamp((1.0F - s) * 9.0F, 0.0F, 1.0F));
            float axialWave = 1.0F + 0.24F * Mth.sin(s * 20.0F - flowT * 2.2F + seed);
            float ringBaseR = baseR * envStart * envEnd * axialWave;

            for (int j = 0; j < SIDES; j++) {
                float theta = (Mth.TWO_PI * j) / SIDES;
                float irreg = 1.0F
                        + 0.26F * Mth.sin(3.0F * theta + s * 9.0F - flowT * 1.9F + seed)
                        + 0.18F * Mth.cos(5.0F * theta - s * 12.0F + flowT * 1.3F + seed * 2.1F)
                        + 0.12F * Mth.sin(2.0F * theta + s * 17.0F - flowT * 2.8F);
                float rOut = Math.max(0.02F, ringBaseR * irreg);
                float rIn = rOut * 0.54F;

                float ct = Mth.cos(theta);
                float st = Mth.sin(theta);
                float rx = ux * ct + vx * st;
                float ry = uy * ct + vy * st;
                float rz = uz * ct + vz * st;

                ox[i][j] = cx + rx * rOut;
                oy[i][j] = cy + ry * rOut;
                oz[i][j] = cz + rz * rOut;

                ix[i][j] = cx + rx * rIn;
                iy[i][j] = cy + ry * rIn;
                iz[i][j] = cz + rz * rIn;
            }
        }

        // Pass 1: Outer Translucent Flowing Miku Leek-Teal <-> Pure White Shell
        VertexConsumer trans = buffer.getBuffer(MikuRenderTypes.TRANSLUCENT_DOMAIN);
        int outerAlpha = Math.round(162.0F * fadeOut);
        for (int i = 0; i < RINGS; i++) {
            float s0 = i / (float) RINGS;
            float s1 = (i + 1) / (float) RINGS;
            for (int j = 0; j < SIDES; j++) {
                int j1 = (j + 1) % SIDES;
                float th0 = j / (float) SIDES;
                float th1 = (j + 1) / (float) SIDES;

                int c00 = sampleMikuTealWhiteRgb(s0 * 2.4F - flowT * 0.24F + th0 * 0.60F);
                int c01 = sampleMikuTealWhiteRgb(s0 * 2.4F - flowT * 0.24F + th1 * 0.60F);
                int c11 = sampleMikuTealWhiteRgb(s1 * 2.4F - flowT * 0.24F + th1 * 0.60F);
                int c10 = sampleMikuTealWhiteRgb(s1 * 2.4F - flowT * 0.24F + th0 * 0.60F);

                int a0 = Math.round(outerAlpha * (1.0F - 0.16F * s0));
                int a1 = Math.round(outerAlpha * (1.0F - 0.16F * s1));

                trans.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), ox[i][j], oy[i][j], oz[i][j]).color((c00 >> 16) & 0xFF, (c00 >> 8) & 0xFF, c00 & 0xFF, a0).endVertex();
                trans.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), ox[i][j1], oy[i][j1], oz[i][j1]).color((c01 >> 16) & 0xFF, (c01 >> 8) & 0xFF, c01 & 0xFF, a0).endVertex();
                trans.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), ox[i + 1][j1], oy[i + 1][j1], oz[i + 1][j1]).color((c11 >> 16) & 0xFF, (c11 >> 8) & 0xFF, c11 & 0xFF, a1).endVertex();
                trans.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), ox[i + 1][j], oy[i + 1][j], oz[i + 1][j]).color((c10 >> 16) & 0xFF, (c10 >> 8) & 0xFF, c10 & 0xFF, a1).endVertex();
            }
        }

        // Pass 2: Inner Incandescent Pure White & Ice-Teal Core (Additive!)
        VertexConsumer add = buffer.getBuffer(MikuRenderTypes.ADDITIVE_VFX);
        int coreAlpha = Math.round(210.0F * fadeOut);
        for (int i = 0; i < RINGS; i++) {
            float s0 = i / (float) RINGS;
            float s1 = (i + 1) / (float) RINGS;
            int c0 = sampleMikuCoreRgb(s0 * 1.6F - flowT * 0.30F);
            int c1 = sampleMikuCoreRgb(s1 * 1.6F - flowT * 0.30F);

            int r0 = (c0 >> 16) & 0xFF, g0 = (c0 >> 8) & 0xFF, b0 = c0 & 0xFF;
            int r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;

            for (int j = 0; j < SIDES; j++) {
                int j1 = (j + 1) % SIDES;
                add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), ix[i][j], iy[i][j], iz[i][j]).color(r0, g0, b0, coreAlpha).endVertex();
                add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), ix[i][j1], iy[i][j1], iz[i][j1]).color(r0, g0, b0, coreAlpha).endVertex();
                add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), ix[i + 1][j1], iy[i + 1][j1], iz[i + 1][j1]).color(r1, g1, b1, coreAlpha).endVertex();
                add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), ix[i + 1][j], iy[i + 1][j], iz[i + 1][j]).color(r1, g1, b1, coreAlpha).endVertex();
            }
        }

        // Pass 3: Twin surging cyan-white sonic shockrings traveling smoothly along the beam!
        for (int rIdx = 0; rIdx < 4; rIdx++) {
            float prog = (lifeFrac * 1.4F + rIdx * 0.25F) % 1.0F;
            float dist = tailDist + prog * segSpan;
            float ringR = baseR * (1.28F + 0.42F * Mth.sin(prog * Mth.PI));
            int col = sampleMikuTealWhiteRgb(prog * 1.5F + rIdx * 0.3F);
            drawAxialRing(mat, add,
                    fx * dist, fy * dist, fz * dist,
                    ux, uy, uz, vx, vy, vz,
                    ringR, 0.11F * fadeOut,
                    (col >> 16) & 0xFF, (col >> 8) & 0xFF, col & 0xFF,
                    Math.round(165 * fadeOut * (1.0F - prog * 0.65F)));
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    private static void drawAxialRing(
            Matrix4f mat, VertexConsumer vc,
            float cx, float cy, float cz,
            float ux, float uy, float uz, float vx, float vy, float vz,
            float radius, float halfW, int r, int g, int b, int a
    ) {
        int segs = 20;
        float rIn = Math.max(0.05F, radius - halfW);
        float rOut = radius + halfW;
        for (int i = 0; i < segs; i++) {
            float a0 = (Mth.TWO_PI * i) / segs;
            float a1 = (Mth.TWO_PI * (i + 1)) / segs;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            float d0x = ux * c0 + vx * s0, d0y = uy * c0 + vy * s0, d0z = uz * c0 + vz * s0;
            float d1x = ux * c1 + vx * s1, d1y = uy * c1 + vy * s1, d1z = uz * c1 + vz * s1;
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), cx + d0x * rIn, cy + d0y * rIn, cz + d0z * rIn).color(r, g, b, a).endVertex();
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), cx + d0x * rOut, cy + d0y * rOut, cz + d0z * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), cx + d1x * rOut, cy + d1y * rOut, cz + d1z * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), cx + d1x * rIn, cy + d1y * rIn, cz + d1z * rIn).color(r, g, b, a).endVertex();
        }
    }

    /** Pure Miku Leek-Teal <-> Frosted Pearl-White smooth gradient (zero rainbow hues!). */
    public static int sampleMikuTealWhiteRgb(float phase) {
        float t = phase - Mth.floor(phase);
        int[] pal = new int[]{0x22D6C8, 0x39C5BB, 0x70FFF2, 0xF2FFFF, 0xFFFFFF, 0x98FFF6, 0x39C5BB, 0x22D6C8};
        float scaled = t * (pal.length - 1);
        int idx = Math.min(pal.length - 2, (int) scaled);
        float f = scaled - idx;
        int c0 = pal[idx], c1 = pal[idx + 1];
        int r = Math.round(Mth.lerp(f, (c0 >> 16) & 0xFF, (c1 >> 16) & 0xFF));
        int g = Math.round(Mth.lerp(f, (c0 >> 8) & 0xFF, (c1 >> 8) & 0xFF));
        int b = Math.round(Mth.lerp(f, c0 & 0xFF, c1 & 0xFF));
        return (r << 16) | (g << 8) | b;
    }

    private static int sampleMikuCoreRgb(float phase) {
        float t = 0.5F + 0.5F * Mth.sin(phase * Mth.TWO_PI);
        int r = Math.round(Mth.lerp(t, 0xB8, 0xFF));
        int g = 0xFF;
        int b = Math.round(Mth.lerp(t, 0xF5, 0xFF));
        return (r << 16) | (g << 8) | b;
    }

    @Override
    public ResourceLocation getTextureLocation(MikuWaveBeamEntity entity) {
        return new ResourceLocation("minecraft", "textures/misc/white.png");
    }
}
