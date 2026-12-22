package com.mikutwinblades.client.renderer;

import com.mikutwinblades.client.music.MikuMusicEngine;
import com.mikutwinblades.entity.MikuSoundDomainEntity;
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
 * Renders the Stage 3 Sound Domain (音之领域) Terrain-Conforming 360° Real-Time FFT Audio Visualizer Perimeter:
 * - Hugs real Minecraft terrain blocks & undulating topography around the entire 22m horizon (even when flying!)
 * - Outlines block tops AND climbs vertical block-step edges cleanly without diagonal clipping
 * - 72 live FFT spectrum bars standing directly on their local terrain blocks + floating pearl-white peak caps
 * - Continuous 360° glowing waveform crest ribbon weaving smoothly across all undulating spectrum peaks
 */
public class MikuSoundDomainRenderer extends EntityRenderer<MikuSoundDomainEntity> {
    private static final int BAR_COUNT = 72;
    private static final int CONTOUR_SEGS = BAR_COUNT * 2; // 144 samples -> ~0.96 block arc spacing at r=22m!
    private static final int MAX_CONTOUR_SEGS = 160;
    private static final float STEP_THRESHOLD = 0.07F;
    private static final float MAX_VERTICAL_STEP_CONNECT = 12.0F;

    // Zero-allocation render-thread scratch arrays for terrain-conforming contour rings
    private static final double[] SCRATCH_WX = new double[MAX_CONTOUR_SEGS];
    private static final double[] SCRATCH_WZ = new double[MAX_CONTOUR_SEGS];
    private static final float[] SCRATCH_LX = new float[MAX_CONTOUR_SEGS];
    private static final float[] SCRATCH_LY = new float[MAX_CONTOUR_SEGS];
    private static final float[] SCRATCH_LZ = new float[MAX_CONTOUR_SEGS];
    private static final float[] SCRATCH_RX = new float[MAX_CONTOUR_SEGS];
    private static final float[] SCRATCH_RZ = new float[MAX_CONTOUR_SEGS];

    private static final float[] OUTER_LOCAL_Y = new float[CONTOUR_SEGS];
    private static final float[] CREST_X = new float[BAR_COUNT];
    private static final float[] CREST_Y = new float[BAR_COUNT];
    private static final float[] CREST_Z = new float[BAR_COUNT];

    public MikuSoundDomainRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public boolean shouldRender(MikuSoundDomainEntity entity, Frustum camera, double camX, double camY, double camZ) {
        return true;
    }

    @Override
    public void render(
            MikuSoundDomainEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        if (!com.mikutwinblades.client.MikuVfxSettings.soundDomain()) {
            super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
            return;
        }
        float age = entity.tickCount + partialTick;
        int maxLife = entity.getMaxLifeTicks();
        float lifeFrac = Mth.clamp(age / (float) maxLife, 0.0F, 1.0F);
        if (lifeFrac >= 1.0F) return;

        float expand = Mth.clamp(age / 14.0F, 0.0F, 1.0F);
        float easeExpand = 1.0F - (1.0F - expand) * (1.0F - expand) * (1.0F - expand);
        float fadeOut = (lifeFrac < 0.92F) ? 1.0F : Mth.clamp((1.0F - lifeFrac) / 0.08F, 0.0F, 1.0F);

        float radius = entity.getDomainRadius() * easeExpand;
        if (radius <= 0.25F) return;

        Level level = entity.level();
        double entX = Mth.lerp(partialTick, entity.xOld, entity.getX());
        double entY = Mth.lerp(partialTick, entity.yOld, entity.getY());
        double entZ = Mth.lerp(partialTick, entity.zOld, entity.getZ());

        float[] spec32 = MikuMusicEngine.getLiveSpectrum32();
        float[] peak32 = MikuMusicEngine.getLiveSpectrumPeaks32();
        float pulse = MikuMusicEngine.getLivePulse();

        poseStack.pushPose();
        Matrix4f mat = poseStack.last().pose();

        // STRICTLY SEQUENTIAL PASSES (never hold two MultiBufferSource VertexConsumers simultaneously!)
        float barRot = age * 0.005F;
        int ringAlpha = Math.round((170.0F + 65.0F * pulse) * fadeOut);
        float arcStep = Mth.TWO_PI / BAR_COUNT;
        float barHalfW = Math.max(0.18F, (radius * arcStep) * 0.34F);

        // Pass 1 (ADDITIVE): 360° block-hugging perimeter double outline rings (populates OUTER_LOCAL_Y!)
        VertexConsumer add = buffer.getBuffer(MikuRenderTypes.ADDITIVE_VFX);
        drawTerrainContourRing(
                mat, add, level, entX, entY, entZ,
                radius, 0.22F, 0.055F, barRot,
                0x39, 0xE6, 0xD8, ringAlpha, CONTOUR_SEGS, OUTER_LOCAL_Y
        );
        drawTerrainContourRing(
                mat, add, level, entX, entY, entZ,
                Math.max(0.4F, radius - 0.54F), 0.10F, 0.075F, barRot,
                0xF2, 0xFF, 0xFF, Math.round(ringAlpha * 0.80F), CONTOUR_SEGS, null
        );

        // Still on Pass 1 (ADDITIVE): 72 core stripes + floating peak caps + 360° glowing waveform crest ribbon
        for (int i = 0; i < BAR_COUNT; i++) {
            float ang = barRot + i * arcStep;
            float ca = Mth.cos(ang), sa = Mth.sin(ang);

            int half = BAR_COUNT / 2;
            int local = i % half;
            int mirror = (local < half / 2) ? local : (half - 1 - local);
            int bandIdx = Mth.clamp((mirror * 31) / Math.max(1, (half / 2) - 1), 0, 31);

            float amp = spec32[bandIdx];
            float peak = peak32[bandIdx];
            float barH = (0.75F + amp * 9.5F) * easeExpand;
            float peakH = (0.95F + peak * 9.5F) * easeExpand;
            float baseY = OUTER_LOCAL_Y[i * 2] + 0.03F;

            float px = ca * radius;
            float pz = sa * radius;
            float tx = -sa * barHalfW;
            float tz = ca * barHalfW;

            CREST_X[i] = px;
            CREST_Y[i] = baseY + barH;
            CREST_Z[i] = pz;

            float hot = Mth.clamp(amp * 1.15F, 0.0F, 1.0F);
            float innerW = barHalfW * 0.42F;
            float coreR = Math.max(0.5F, radius - 0.06F);
            float cpx = ca * coreR;
            float cpz = sa * coreR;
            float itx = -sa * innerW;
            float itz = ca * innerW;
            int coreA = Math.round((90.0F + 100.0F * hot) * fadeOut);
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), cpx - itx, baseY + 0.04F, cpz - itz).color(0x5C, 0xFF, 0xF2, coreA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), cpx + itx, baseY + 0.04F, cpz + itz).color(0x5C, 0xFF, 0xF2, coreA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), cpx + itx, baseY + 0.04F + barH, cpz + itz).color(0xFF, 0xFF, 0xFF, coreA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), cpx - itx, baseY + 0.04F + barH, cpz - itz).color(0xFF, 0xFF, 0xFF, coreA).endVertex();

            float capY = baseY + 0.12F + peakH;
            float capH = 0.22F;
            int capA = Math.round(215.0F * fadeOut);
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), px - tx, capY, pz - tz).color(0xF0, 0xFF, 0xFF, capA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), px + tx, capY, pz + tz).color(0xF0, 0xFF, 0xFF, capA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), px + tx, capY + capH, pz + tz).color(0xFF, 0xFF, 0xFF, capA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), px - tx, capY + capH, pz - tz).color(0xFF, 0xFF, 0xFF, capA).endVertex();
        }

        int ribA = Math.round(195.0F * fadeOut);
        float ribHalfH = 0.14F;
        for (int i = 0; i < BAR_COUNT; i++) {
            int nxt = (i + 1) % BAR_COUNT;
            if (Math.abs(CREST_Y[nxt] - CREST_Y[i]) > 14.0F) {
                continue;
            }
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), CREST_X[i], CREST_Y[i]   - ribHalfH, CREST_Z[i]).color(0x5C, 0xFF, 0xF2, ribA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), CREST_X[nxt], CREST_Y[nxt] - ribHalfH, CREST_Z[nxt]).color(0x5C, 0xFF, 0xF2, ribA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), CREST_X[nxt], CREST_Y[nxt] + ribHalfH, CREST_Z[nxt]).color(0xFF, 0xFF, 0xFF, ribA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), CREST_X[i], CREST_Y[i]   + ribHalfH, CREST_Z[i]).color(0xFF, 0xFF, 0xFF, ribA).endVertex();
        }

        // Pass 2 (TRANSLUCENT): 72 frosted Miku-teal spectrum bar bodies
        VertexConsumer trans = buffer.getBuffer(MikuRenderTypes.TRANSLUCENT_DOMAIN);
        for (int i = 0; i < BAR_COUNT; i++) {
            float ang = barRot + i * arcStep;
            float ca = Mth.cos(ang), sa = Mth.sin(ang);

            int half = BAR_COUNT / 2;
            int local = i % half;
            int mirror = (local < half / 2) ? local : (half - 1 - local);
            int bandIdx = Mth.clamp((mirror * 31) / Math.max(1, (half / 2) - 1), 0, 31);

            float amp = spec32[bandIdx];
            float barH = (0.75F + amp * 9.5F) * easeExpand;
            float baseY = OUTER_LOCAL_Y[i * 2] + 0.03F;
            float px = ca * radius;
            float pz = sa * radius;
            float tx = -sa * barHalfW;
            float tz = ca * barHalfW;

            int colBot = MikuWaveBeamRenderer.sampleMikuTealWhiteRgb(bandIdx * 0.025F + age * 0.008F);
            int br = (colBot >> 16) & 0xFF, bg = (colBot >> 8) & 0xFF, bb = colBot & 0xFF;
            float hot = Mth.clamp(amp * 1.15F, 0.0F, 1.0F);
            int tr = Math.round(Mth.lerp(hot, 0x70, 0xFF));
            int tg = Math.round(Mth.lerp(hot, 0xF5, 0xFF));
            int tb = Math.round(Mth.lerp(hot, 0xEC, 0xFF));
            int botA = Math.round(165.0F * fadeOut);
            int topA = Math.round((135.0F + 95.0F * hot) * fadeOut);

            trans.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), px - tx, baseY, pz - tz).color(br, bg, bb, botA).endVertex();
            trans.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), px + tx, baseY, pz + tz).color(br, bg, bb, botA).endVertex();
            trans.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), px + tx, baseY + barH, pz + tz).color(tr, tg, tb, topA).endVertex();
            trans.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), px - tx, baseY + barH, pz - tz).color(tr, tg, tb, topA).endVertex();
        }

        // Pass 3 (DOMAIN_NOTES): All active multi-symbol glowing 3D domain notes (20/sec, 3s lifetime)
        MikuDomainNoteSwarm.renderForDomain(entity.getId(), level, entX, entY, entZ, partialTick, poseStack, buffer);

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    /**
     * Draws a terrain-conforming, block-hugging glowing contour outline ring around (entX, entY, entZ).
     * Automatically samples exact local block/slab/stair/water heights around the ring and inserts crisp 90°
     * vertical edge-climbing strokes right along integer block walls whenever terrain steps up or down!
     */
    public static void drawTerrainContourRing(
            Matrix4f mat, VertexConsumer vc, Level level,
            double entX, double entY, double entZ,
            float radius, float halfW, float yLift, float rot,
            int r, int g, int b, int a, int segs, float[] outLocalYs
    ) {
        if (radius <= 0.08F || a <= 2) return;
        int n = Mth.clamp(segs, 16, MAX_CONTOUR_SEGS);

        for (int i = 0; i < n; i++) {
            float ang = rot + (Mth.TWO_PI * i) / n;
            float ca = Mth.cos(ang), sa = Mth.sin(ang);
            double wx = entX + ca * radius;
            double wz = entZ + sa * radius;
            double wy = MikuTerrainSurface.sampleClientSurfaceY(level, wx, wz, entY);
            float ly = (float) (wy - entY) + yLift;

            SCRATCH_WX[i] = wx;
            SCRATCH_WZ[i] = wz;
            SCRATCH_LX[i] = ca * radius;
            SCRATCH_LY[i] = ly;
            SCRATCH_LZ[i] = sa * radius;
            SCRATCH_RX[i] = ca;
            SCRATCH_RZ[i] = sa;
            if (outLocalYs != null && i < outLocalYs.length) {
                outLocalYs[i] = ly;
            }
        }

        int edgeA = Math.min(255, a + 22);
        for (int i = 0; i < n; i++) {
            int nxt = (i + 1) % n;
            float lx0 = SCRATCH_LX[i],   ly0 = SCRATCH_LY[i],   lz0 = SCRATCH_LZ[i];
            float lx1 = SCRATCH_LX[nxt], ly1 = SCRATCH_LY[nxt], lz1 = SCRATCH_LZ[nxt];
            float rx0 = SCRATCH_RX[i] * halfW,   rz0 = SCRATCH_RZ[i] * halfW;
            float rx1 = SCRATCH_RX[nxt] * halfW, rz1 = SCRATCH_RZ[nxt] * halfW;

            float dy = ly1 - ly0;
            if (Math.abs(dy) <= STEP_THRESHOLD) {
                // Flat or tiny smooth transition -> single clean block-hugging horizontal quad
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), lx0 - rx0, ly0, lz0 - rz0).color(r, g, b, a).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), lx0 + rx0, ly0, lz0 + rz0).color(r, g, b, a).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), lx1 + rx1, ly1, lz1 + rz1).color(r, g, b, a).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), lx1 - rx1, ly1, lz1 - rz1).color(r, g, b, a).endVertex();
            } else {
                // Block height step -> split right on the integer block wall and outline the vertical step face!
                float tEdge = MikuTerrainSurface.computeBlockWallEdgeT(
                        SCRATCH_WX[i], SCRATCH_WZ[i], SCRATCH_WX[nxt], SCRATCH_WZ[nxt], dy > 0.0F);
                float mx = Mth.lerp(tEdge, lx0, lx1);
                float mz = Mth.lerp(tEdge, lz0, lz1);
                float mrx = Mth.lerp(tEdge, rx0, rx1);
                float mrz = Mth.lerp(tEdge, rz0, rz1);

                // Piece 1: Horizontal strip along block i up to the block edge
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), lx0 - rx0, ly0, lz0 - rz0).color(r, g, b, a).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), lx0 + rx0, ly0, lz0 + rz0).color(r, g, b, a).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), mx + mrx, ly0, mz + mrz).color(r, g, b, a).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), mx - mrx, ly0, mz - mrz).color(r, g, b, a).endVertex();

                // Piece 2: Watertight vertical step-wall outline hugging the block side face!
                if (Math.abs(dy) <= MAX_VERTICAL_STEP_CONNECT) {
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), mx - mrx, ly0, mz - mrz).color(r, g, b, edgeA).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), mx + mrx, ly0, mz + mrz).color(r, g, b, edgeA).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), mx + mrx, ly1, mz + mrz).color(r, g, b, edgeA).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), mx - mrx, ly1, mz - mrz).color(r, g, b, edgeA).endVertex();
                }

                // Piece 3: Horizontal strip continuing along block nxt from the block edge
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), mx - mrx, ly1, mz - mrz).color(r, g, b, a).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), mx + mrx, ly1, mz + mrz).color(r, g, b, a).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), lx1 + rx1, ly1, lz1 + rz1).color(r, g, b, a).endVertex();
                vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), lx1 - rx1, ly1, lz1 - rz1).color(r, g, b, a).endVertex();
            }
        }
    }

    public static void drawHorizontalRing(
            Matrix4f mat, VertexConsumer vc, float radius, float halfW, float y, float rot,
            int r, int g, int b, int a, int segs
    ) {
        if (radius <= 0.05F || a <= 2) return;
        float rIn = Math.max(0.05F, radius - halfW);
        float rOut = radius + halfW;
        for (int i = 0; i < segs; i++) {
            float a0 = rot + (Mth.TWO_PI * i) / segs;
            float a1 = rot + (Mth.TWO_PI * (i + 1)) / segs;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), c0 * rIn, y, s0 * rIn).color(r, g, b, a).endVertex();
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), c0 * rOut, y, s0 * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), c1 * rOut, y, s1 * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), c1 * rIn, y, s1 * rIn).color(r, g, b, a).endVertex();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(MikuSoundDomainEntity entity) {
        return new ResourceLocation("minecraft", "textures/misc/white.png");
    }
}
