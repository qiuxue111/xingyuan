package com.cyrenebow.client.renderer;

import com.cyrenebow.entity.IridescentStreamEntity;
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
 * Renders the flowing Irregular Cylindrical Iridescent Stream (不规则圆柱形炫彩流光):
 * - Organic multi-harmonic undulating cylinder pouring smoothly forward from Cyrene's bow!
 * - Outer translucent flowing rainbow-prism shell (Cyan -> Sapphire -> Amethyst -> Sakura -> Gold -> Mint)
 * - Inner bright incandescent irregular core
 * - Super Stream (精准释放 · 超级炫彩流光) adds triple helical prism ribbons, surging chromatic rings & muzzle starburst!
 */
public class IridescentStreamRenderer extends EntityRenderer<IridescentStreamEntity> {
    private static final int RINGS = 44;
    private static final int SIDES = 14;

    public IridescentStreamRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public boolean shouldRender(IridescentStreamEntity entity, Frustum camera, double camX, double camY, double camZ) {
        // Never allow frustum/EntityCulling to drop an 84-block flowing stream when its origin is near/behind the camera!
        return true;
    }

    @Override
    public void render(
            IridescentStreamEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        float age = entity.tickCount + partialTick;
        int maxLife = entity.getMaxLifeTicks();
        float lifeFrac = Mth.clamp(age / (float) maxLife, 0.0F, 1.0F);
        if (lifeFrac >= 1.0F) return;

        boolean isSuper = entity.isSuperStream();
        float pourTicks = isSuper ? 12.0F : 10.0F;
        float pourFrac = Mth.clamp(age / pourTicks, 0.0F, 1.0F);
        float easePour = 1.0F - (1.0F - pourFrac) * (1.0F - pourFrac);
        float fadeOut = lifeFrac < 0.65F ? 1.0F : Mth.clamp((1.0F - lifeFrac) / 0.35F, 0.0F, 1.0F);
        float swell = 0.88F + 0.28F * Mth.sin(lifeFrac * Mth.PI);

        float fullLen = entity.getStreamLength();
        float headDist = fullLen * easePour;
        float detachFrac = Mth.clamp((age - 14.0F) / (float) Math.max(1, maxLife - 14), 0.0F, 1.0F);
        float tailDist = fullLen * 0.78F * (detachFrac * detachFrac);
        float segSpan = headDist - tailDist;
        if (segSpan < 0.35F) return;
        float baseR = entity.getBaseRadius() * swell * (0.62F + 0.38F * fadeOut);
        float seed = (entity.getShapeSeed() % 1000) * 0.017F;
        float flowT = age * (isSuper ? 0.56F : 0.45F);

        // Build stable orthonormal basis (forward = dir, right = u, up = v)
        Vec3 fwd = entity.getFlowDir();
        Vec3 refUp = Math.abs(fwd.y) < 0.92 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
        Vec3 right = fwd.cross(refUp).normalize();
        Vec3 up = right.cross(fwd).normalize();

        float fx = (float) fwd.x, fy = (float) fwd.y, fz = (float) fwd.z;
        float ux = (float) right.x, uy = (float) right.y, uz = (float) right.z;
        float vx = (float) up.x, vy = (float) up.y, vz = (float) up.z;

        poseStack.pushPose();
        Matrix4f mat = poseStack.last().pose();

        // Precompute flowing irregular cylinder mesh vertices for Outer Shell & Inner Core
        float[][] ox = new float[RINGS + 1][SIDES];
        float[][] oy = new float[RINGS + 1][SIDES];
        float[][] oz = new float[RINGS + 1][SIDES];

        float[][] ix = new float[RINGS + 1][SIDES];
        float[][] iy = new float[RINGS + 1][SIDES];
        float[][] iz = new float[RINGS + 1][SIDES];

        for (int i = 0; i <= RINGS; i++) {
            float s = i / (float) RINGS;
            float dist = tailDist + s * segSpan;

            // Smooth organic centerline meander scaled for dramatic 84-block flowing river silhouette!
            float meanderAmp = (isSuper ? 0.62F : 0.32F) * Mth.sin(s * Mth.PI);
            float mx = Mth.sin(s * 10.5F - flowT * 1.4F + seed) * meanderAmp;
            float my = Mth.cos(s * 8.8F - flowT * 1.2F + seed * 1.7F) * meanderAmp;

            float cx = fx * dist + ux * mx + vx * my;
            float cy = fy * dist + uy * mx + vy * my;
            float cz = fz * dist + uz * mx + vz * my;

            // Crisp focused nozzle right at bow arrow rest (s=0), billowing into full irregular rainbow cylinder!
            float tailMin = Mth.lerp(detachFrac, 0.06F, 0.025F);
            float envStart = Mth.clamp(s * 9.0F + tailMin, tailMin, 1.0F);
            float envEnd = Mth.sqrt(Mth.clamp((1.0F - s) * 9.0F, 0.0F, 1.0F));
            float axialWave = 1.0F + 0.24F * Mth.sin(s * 20.0F - flowT * 2.2F + seed);
            float ringBaseR = baseR * envStart * envEnd * axialWave;

            for (int j = 0; j < SIDES; j++) {
                float theta = (Mth.TWO_PI * j) / SIDES;
                // True multi-harmonic organic irregular cylinder modulation flowing forward along s - flowT!
                float irreg = 1.0F
                        + 0.28F * Mth.sin(3.0F * theta + s * 9.0F - flowT * 1.9F + seed)
                        + 0.19F * Mth.cos(5.0F * theta - s * 12.0F + flowT * 1.3F + seed * 2.1F)
                        + 0.13F * Mth.sin(2.0F * theta + s * 17.0F - flowT * 2.8F);
                float rOut = Math.max(0.02F, ringBaseR * irreg);
                float rIn = rOut * (isSuper ? 0.56F : 0.48F);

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

        // Pass 1: Outer Translucent Flowing Rainbow-Prism Shell (vivid all the way to the far horizon!)
        VertexConsumer trans = buffer.getBuffer(CyreneRenderTypes.TRANSLUCENT_DOMAIN);
        int outerAlpha = Math.round((isSuper ? 168.0F : 138.0F) * fadeOut);
        for (int i = 0; i < RINGS; i++) {
            float s0 = i / (float) RINGS;
            float s1 = (i + 1) / (float) RINGS;
            for (int j = 0; j < SIDES; j++) {
                int j1 = (j + 1) % SIDES;
                float th0 = j / (float) SIDES;
                float th1 = (j + 1) / (float) SIDES;

                int c00 = sampleIridescentRgb(s0 * 2.6F - flowT * 0.22F + th0 * 0.45F, isSuper);
                int c01 = sampleIridescentRgb(s0 * 2.6F - flowT * 0.22F + th1 * 0.45F, isSuper);
                int c11 = sampleIridescentRgb(s1 * 2.6F - flowT * 0.22F + th1 * 0.45F, isSuper);
                int c10 = sampleIridescentRgb(s1 * 2.6F - flowT * 0.22F + th0 * 0.45F, isSuper);

                int a0 = Math.round(outerAlpha * (1.0F - 0.16F * s0));
                int a1 = Math.round(outerAlpha * (1.0F - 0.16F * s1));

                trans.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), ox[i][j], oy[i][j], oz[i][j]).color((c00 >> 16) & 0xFF, (c00 >> 8) & 0xFF, c00 & 0xFF, a0).endVertex();
                trans.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), ox[i][j1], oy[i][j1], oz[i][j1]).color((c01 >> 16) & 0xFF, (c01 >> 8) & 0xFF, c01 & 0xFF, a0).endVertex();
                trans.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), ox[i + 1][j1], oy[i + 1][j1], oz[i + 1][j1]).color((c11 >> 16) & 0xFF, (c11 >> 8) & 0xFF, c11 & 0xFF, a1).endVertex();
                trans.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), ox[i + 1][j], oy[i + 1][j], oz[i + 1][j]).color((c10 >> 16) & 0xFF, (c10 >> 8) & 0xFF, c10 & 0xFF, a1).endVertex();
            }
        }

        // Pass 2: Inner Incandescent Flowing Core + Specular Crest Strips (Additive!)
        VertexConsumer add = buffer.getBuffer(CyreneRenderTypes.ADDITIVE_VFX);
        int coreAlpha = Math.round((isSuper ? 215.0F : 175.0F) * fadeOut);
        for (int i = 0; i < RINGS; i++) {
            float s0 = i / (float) RINGS;
            float s1 = (i + 1) / (float) RINGS;
            int c0 = sampleIridescentRgb(s0 * 1.4F - flowT * 0.28F + 0.15F, isSuper);
            int c1 = sampleIridescentRgb(s1 * 1.4F - flowT * 0.28F + 0.15F, isSuper);
            // Brighten core toward white-gold-cyan
            int r0 = Math.min(255, ((c0 >> 16) & 0xFF) / 2 + 128);
            int g0 = Math.min(255, ((c0 >> 8) & 0xFF) / 2 + 128);
            int b0 = Math.min(255, (c0 & 0xFF) / 2 + 128);
            int r1 = Math.min(255, ((c1 >> 16) & 0xFF) / 2 + 128);
            int g1 = Math.min(255, ((c1 >> 8) & 0xFF) / 2 + 128);
            int b1 = Math.min(255, (c1 & 0xFF) / 2 + 128);

            for (int j = 0; j < SIDES; j++) {
                int j1 = (j + 1) % SIDES;
                add.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), ix[i][j], iy[i][j], iz[i][j]).color(r0, g0, b0, coreAlpha).endVertex();
                add.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), ix[i][j1], iy[i][j1], iz[i][j1]).color(r0, g0, b0, coreAlpha).endVertex();
                add.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), ix[i + 1][j1], iy[i + 1][j1], iz[i + 1][j1]).color(r1, g1, b1, coreAlpha).endVertex();
                add.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), ix[i + 1][j], iy[i + 1][j], iz[i + 1][j]).color(r1, g1, b1, coreAlpha).endVertex();
            }
        }

        // Pass 3: Strictly Tier 3 Super Stream ONLY has outer helical ribbons & surging rings!
        // Tier 2 streams are 100% pure, clean, detached irregular cylindrical iridescent light (NO surrounding ribbons/rings!).
        if (entity.getTier() >= 3 && isSuper) {
            int ribbonCount = 3;
            for (int rb = 0; rb < ribbonCount; rb++) {
                float rbPhase = rb * (Mth.TWO_PI / ribbonCount) + seed;
                float dirSign = (rb % 2 == 0) ? 1.0F : -1.0F;
                int segs = 32;
                for (int i = 0; i < segs; i++) {
                    float s0 = i / (float) segs;
                    float s1 = (i + 1) / (float) segs;
                    float d0 = tailDist + s0 * segSpan, d1 = tailDist + s1 * segSpan;
                    float a0 = dirSign * (s0 * 14.0F - flowT * 1.8F) + rbPhase;
                    float a1 = dirSign * (s1 * 14.0F - flowT * 1.8F) + rbPhase;
                    float rr0 = baseR * (1.28F + 0.28F * Mth.sin(s0 * 10.0F)) * Mth.sqrt(Math.max(0.05F, 1.0F - s0));
                    float rr1 = baseR * (1.28F + 0.28F * Mth.sin(s1 * 10.0F)) * Mth.sqrt(Math.max(0.05F, 1.0F - s1));

                    float p0x = fx * d0 + (ux * Mth.cos(a0) + vx * Mth.sin(a0)) * rr0;
                    float p0y = fy * d0 + (uy * Mth.cos(a0) + vy * Mth.sin(a0)) * rr0;
                    float p0z = fz * d0 + (uz * Mth.cos(a0) + vz * Mth.sin(a0)) * rr0;

                    float p1x = fx * d1 + (ux * Mth.cos(a1) + vx * Mth.sin(a1)) * rr1;
                    float p1y = fy * d1 + (uy * Mth.cos(a1) + vy * Mth.sin(a1)) * rr1;
                    float p1z = fz * d1 + (uz * Mth.cos(a1) + vz * Mth.sin(a1)) * rr1;

                    int col = sampleIridescentRgb(s0 * 2.0F - flowT * 0.25F + rb * 0.33F, true);
                    CyreneBowDrawRenderer.drawBeam3D(mat, add, p0x, p0y, p0z, p1x, p1y, p1z,
                            0.14F * fadeOut,
                            (col >> 16) & 0xFF, (col >> 8) & 0xFF, col & 0xFF,
                            Math.round(195 * fadeOut * (1.0F - s0 * 0.5F)));
                }
            }

            for (int rIdx = 0; rIdx < 5; rIdx++) {
                float prog = (lifeFrac * 1.45F + rIdx * 0.22F) % 1.0F;
                float dist = tailDist + prog * segSpan;
                float ringR = baseR * (1.42F + 0.55F * Mth.sin(prog * Mth.PI));
                int col = sampleIridescentRgb(prog * 1.8F + rIdx * 0.2F, true);
                drawAxialRing(mat, add,
                        fx * dist, fy * dist, fz * dist,
                        ux, uy, uz, vx, vy, vz,
                        ringR, 0.14F * fadeOut,
                        (col >> 16) & 0xFF, (col >> 8) & 0xFF, col & 0xFF,
                        Math.round(185 * fadeOut * (1.0F - prog * 0.65F)));
            }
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
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx + d0x * rIn, cy + d0y * rIn, cz + d0z * rIn).color(r, g, b, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx + d0x * rOut, cy + d0y * rOut, cz + d0z * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx + d1x * rOut, cy + d1y * rOut, cz + d1z * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx + d1x * rIn, cy + d1y * rIn, cz + d1z * rIn).color(r, g, b, a).endVertex();
        }
    }

    /** Smooth HSR Cyrene prismatic rainbow spectrum (Cyan -> Sapphire -> Violet -> Sakura -> Champagne-Gold -> Mint). */
    private static int sampleIridescentRgb(float phase, boolean superBoost) {
        float t = phase - Mth.floor(phase);
        int[] pal = superBoost
                ? new int[]{0x76F4FF, 0x8AA8FF, 0xD28EFF, 0xFF9CE8, 0xFFE68A, 0x92FFE0, 0x76F4FF}
                : new int[]{0x7EE8FF, 0x90B4FF, 0xC696FF, 0xF8A8EA, 0xFFE0B4, 0x9AF2EA, 0x7EE8FF};
        float scaled = t * (pal.length - 1);
        int idx = Math.min(pal.length - 2, (int) scaled);
        float f = scaled - idx;
        int c0 = pal[idx], c1 = pal[idx + 1];
        int r = Math.round(Mth.lerp(f, (c0 >> 16) & 0xFF, (c1 >> 16) & 0xFF));
        int g = Math.round(Mth.lerp(f, (c0 >> 8) & 0xFF, (c1 >> 8) & 0xFF));
        int b = Math.round(Mth.lerp(f, c0 & 0xFF, c1 & 0xFF));
        return (r << 16) | (g << 8) | b;
    }

    @Override
    public ResourceLocation getTextureLocation(IridescentStreamEntity entity) {
        return new ResourceLocation("minecraft", "textures/misc/white.png");
    }
}
