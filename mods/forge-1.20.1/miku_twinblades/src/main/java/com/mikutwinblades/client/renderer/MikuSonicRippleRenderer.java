package com.mikutwinblades.client.renderer;

import com.mikutwinblades.entity.MikuSonicRippleEntity;
import com.mikutwinblades.util.MikuTerrainSurface;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;

/**
 * Renders an expanding terrain-conforming Miku leek-teal & pearl-white ground sonic ripple shockwave
 * that hugs real Minecraft blocks, stairs, slabs, slopes, and water surfaces with crisp 90° block-step outlining!
 */
public class MikuSonicRippleRenderer extends EntityRenderer<MikuSonicRippleEntity> {
    private static final int MAX_SEGS = 160;
    private static final float STEP_THRESHOLD = 0.07F;

    private static final double[] RIM_WX = new double[MAX_SEGS];
    private static final double[] RIM_WZ = new double[MAX_SEGS];
    private static final float[] RIM_LX = new float[MAX_SEGS];
    private static final float[] RIM_LY = new float[MAX_SEGS];
    private static final float[] RIM_LZ = new float[MAX_SEGS];

    public MikuSonicRippleRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public boolean shouldRender(MikuSonicRippleEntity entity, Frustum camera, double camX, double camY, double camZ) {
        return true;
    }

    @Override
    public void render(
            MikuSonicRippleEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        if (!com.mikutwinblades.client.MikuVfxSettings.groundRipples()) {
            super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
            return;
        }
        float age = entity.tickCount + partialTick;
        int dur = entity.getDurationTicks();
        float lifeU = Mth.clamp(age / (float) dur, 0.0F, 1.0F);
        if (lifeU >= 1.0F) return;

        float r = entity.sampleRadius(age);
        float intensity = entity.getIntensity();
        float fadeIn = Mth.clamp(age / 2.0F, 0.0F, 1.0F);
        float fadeOut = (lifeU < 0.72F) ? 1.0F : Mth.clamp((1.0F - lifeU) / 0.28F, 0.0F, 1.0F);
        float alpha = fadeIn * fadeOut;
        if (alpha <= 0.02F) return;

        Level level = entity.level();
        double entX = Mth.lerp(partialTick, entity.xOld, entity.getX());
        double entY = Mth.lerp(partialTick, entity.yOld, entity.getY());
        double entZ = Mth.lerp(partialTick, entity.zOld, entity.getZ());

        // Adaptive arc resolution: always <= 0.87 blocks between samples even at full 22m radius!
        int segs = Mth.clamp((int) Math.ceil(r * 7.5F), 48, MAX_SEGS);

        poseStack.pushPose();
        Matrix4f mat = poseStack.last().pose();

        // Pass 1 (STRICTLY SEQUENTIAL): Translucent leek-teal terrain-conforming trailing wake band
        VertexConsumer trans = buffer.getBuffer(MikuRenderTypes.TRANSLUCENT_DOMAIN);
        float wakeR = Math.max(0.25F, r - (0.42F + 0.14F * intensity));
        float wakeHalfW = (0.38F + 0.20F * intensity) * (0.78F + 0.22F * fadeOut);
        MikuSoundDomainRenderer.drawTerrainContourRing(
                mat, trans, level, entX, entY, entZ,
                wakeR, wakeHalfW, 0.045F, 0.0F,
                0x36, 0xE6, 0xD8, Math.round((115.0F + 50.0F * intensity) * alpha),
                segs, null
        );

        // Pass 2 (STRICTLY SEQUENTIAL): All additive glow rings & vertical wavefront rim
        VertexConsumer add = buffer.getBuffer(MikuRenderTypes.ADDITIVE_VFX);
        float crestHalfW = 0.14F + 0.10F * intensity;
        MikuSoundDomainRenderer.drawTerrainContourRing(
                mat, add, level, entX, entY, entZ,
                r, crestHalfW, 0.075F, 0.0F,
                0xE8, 0xFF, 0xFF, Math.round((195.0F + 55.0F * intensity) * alpha),
                segs, RIM_LY
        );

        // 3) Step-conforming vertical energy crest rising cleanly above every terrain block along the wavefront
        float rimH = (0.26F + 0.34F * intensity) * (0.55F + 0.45F * fadeOut);
        drawTerrainVerticalWaveRim(
                mat, add, entX, entZ, r, rimH, segs,
                Math.round((150.0F + 60.0F * intensity) * alpha)
        );

        // 4) Delicate inner harmonic echo outline on high-energy beats (chorus!)
        if (intensity > 0.55F && r > 1.8F) {
            int echoSegs = Mth.clamp((int) Math.ceil((r - 1.05F) * 7.0F), 40, MAX_SEGS);
            MikuSoundDomainRenderer.drawTerrainContourRing(
                    mat, add, level, entX, entY, entZ,
                    r - 1.05F, 0.09F, 0.06F, 0.0F,
                    0x5C, 0xF2, 0xE6, Math.round(115.0F * alpha),
                    echoSegs, null
            );
        }

        // 5) Brief luminous ground-origin pulse right on the ground block directly beneath the player
        if (age < 6.0F) {
            float bootFade = 1.0F - (age / 6.0F);
            MikuSoundDomainRenderer.drawTerrainContourRing(
                    mat, add, level, entX, entY, entZ,
                    0.45F + age * 0.14F, 0.14F, 0.065F, 0.0F,
                    0xDC, 0xFF, 0xFA, Math.round(175.0F * bootFade * bootFade),
                    36, null
            );
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    private static void drawTerrainVerticalWaveRim(
            Matrix4f mat, VertexConsumer vc, double entX, double entZ,
            float r, float height, int segs, int botAlpha
    ) {
        if (botAlpha <= 2 || height <= 0.02F) return;
        for (int i = 0; i < segs; i++) {
            float ang = (Mth.TWO_PI * i) / segs;
            float lx = Mth.cos(ang) * r;
            float lz = Mth.sin(ang) * r;
            RIM_LX[i] = lx;
            RIM_LZ[i] = lz;
            RIM_WX[i] = entX + lx;
            RIM_WZ[i] = entZ + lz;
        }

        for (int i = 0; i < segs; i++) {
            int nxt = (i + 1) % segs;
            float x0 = RIM_LX[i],   y0 = RIM_LY[i],   z0 = RIM_LZ[i];
            float x1 = RIM_LX[nxt], y1 = RIM_LY[nxt], z1 = RIM_LZ[nxt];
            float dy = y1 - y0;

            if (Math.abs(dy) <= STEP_THRESHOLD) {
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x0, y0, z0).color(0x96, 0xFF, 0xF6, botAlpha).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x1, y1, z1).color(0x96, 0xFF, 0xF6, botAlpha).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x1, y1 + height, z1).color(0xFF, 0xFF, 0xFF, 0).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x0, y0 + height, z0).color(0xFF, 0xFF, 0xFF, 0).endVertex();
            } else {
                // Split cleanly at the integer block wall so the vertical glow fin steps over blocks instead of cutting corners!
                float tEdge = MikuTerrainSurface.computeBlockWallEdgeT(
                        RIM_WX[i], RIM_WZ[i], RIM_WX[nxt], RIM_WZ[nxt], dy > 0.0F);
                float mx = Mth.lerp(tEdge, x0, x1);
                float mz = Mth.lerp(tEdge, z0, z1);

                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x0, y0, z0).color(0x96, 0xFF, 0xF6, botAlpha).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), mx, y0, mz).color(0x96, 0xFF, 0xF6, botAlpha).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), mx, y0 + height, mz).color(0xFF, 0xFF, 0xFF, 0).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x0, y0 + height, z0).color(0xFF, 0xFF, 0xFF, 0).endVertex();

                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), mx, y1, mz).color(0x96, 0xFF, 0xF6, botAlpha).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x1, y1, z1).color(0x96, 0xFF, 0xF6, botAlpha).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x1, y1 + height, z1).color(0xFF, 0xFF, 0xFF, 0).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), mx, y1 + height, mz).color(0xFF, 0xFF, 0xFF, 0).endVertex();
            }
        }
    }

    @Override
    public ResourceLocation getTextureLocation(MikuSonicRippleEntity entity) {
        return new ResourceLocation("minecraft", "textures/misc/white.png");
    }
}
