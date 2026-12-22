package com.castoricescythe.client.renderer;

import com.castoricescythe.entity.ScytheCrescentEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * Renders a sweeping 3D amethyst crystal crescent scythe wave with bright porcelain-white spine & violet aura.
 */
public class ScytheCrescentRenderer extends EntityRenderer<ScytheCrescentEntity> {
    private static final int ARC_SEGS = 18;

    public ScytheCrescentRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
    }

    @Override
    public void render(
            ScytheCrescentEntity entity, float yaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        float age = entity.tickCount + partialTicks;
        float life = Math.max(10.0F, entity.getLifetime());
        float fadeIn = Mth.clamp(age / 3.0F, 0.0F, 1.0F);
        float fadeOut = Mth.clamp((life - age) / 14.0F, 0.0F, 1.0F);
        float alpha = fadeIn * fadeOut;
        if (alpha <= 0.02F) {
            return;
        }

        float scale = entity.getScale();
        boolean ult = entity.isUltimate();
        boolean emp = entity.isEmpowered() || ult;

        poseStack.pushPose();
        float entityYaw = Mth.lerp(partialTicks, entity.yRotO, entity.getYRot());
        float entityPitch = Mth.lerp(partialTicks, entity.xRotO, entity.getXRot());
        poseStack.mulPose(Axis.YP.rotationDegrees(entityYaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(-entityPitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees(entity.getRoll()));
        poseStack.scale(scale, scale, scale);

        Matrix4f mat = poseStack.last().pose();

        // Pass 1: Translucent amethyst crescent body (outer sharp blade -> inner curved hollow)
        VertexConsumer glass = buffer.getBuffer(CastoriceRenderTypes.AMETHYST_GLASS);
        int bodyR = ult ? 210 : (emp ? 196 : 176);
        int bodyG = ult ? 128 : (emp ? 112 : 96);
        int bodyB = 255;
        int bodyA = Math.round(alpha * 195.0F);

        drawCrescentArc(mat, glass, 1.75F, 1.05F, 0.14F, bodyR, bodyG, bodyB, bodyA, 250, 232, 255, Math.round(alpha * 235.0F));

        // Pass 2: Volumetric additive violet-white energy veil
        VertexConsumer add = buffer.getBuffer(CastoriceRenderTypes.ADDITIVE_VOID);
        drawCrescentArc(mat, add, 2.02F, 0.85F, 0.06F, ult ? 245 : 215, 165, 255, Math.round(alpha * 125.0F), 255, 245, 255, Math.round(alpha * 190.0F));

        poseStack.popPose();
    }

    private static void drawCrescentArc(
            Matrix4f mat, VertexConsumer vc,
            float outerR, float innerR, float halfThick,
            int outR, int outG, int outB, int outA,
            int midR, int midG, int midB, int midA
    ) {
        float startDeg = -76.0F;
        float endDeg = 76.0F;
        for (int i = 0; i < ARC_SEGS; i++) {
            float t0 = i / (float) ARC_SEGS;
            float t1 = (i + 1) / (float) ARC_SEGS;
            float a0 = (float) Math.toRadians(Mth.lerp(t0, startDeg, endDeg));
            float a1 = (float) Math.toRadians(Mth.lerp(t1, startDeg, endDeg));

            float taper0 = Mth.sin(t0 * (float) Math.PI);
            float taper1 = Mth.sin(t1 * (float) Math.PI);

            float rOut0 = outerR;
            float rOut1 = outerR;
            float rIn0 = Mth.lerp(taper0, outerR, innerR);
            float rIn1 = Mth.lerp(taper1, outerR, innerR);
            float rMid0 = Mth.lerp(0.35F, rOut0, rIn0);
            float rMid1 = Mth.lerp(0.35F, rOut1, rIn1);

            float xOut0 = Mth.sin(a0) * rOut0, zOut0 = Mth.cos(a0) * rOut0 - outerR * 0.55F;
            float xOut1 = Mth.sin(a1) * rOut1, zOut1 = Mth.cos(a1) * rOut1 - outerR * 0.55F;
            float xMid0 = Mth.sin(a0) * rMid0, zMid0 = Mth.cos(a0) * rMid0 - outerR * 0.55F;
            float xMid1 = Mth.sin(a1) * rMid1, zMid1 = Mth.cos(a1) * rMid1 - outerR * 0.55F;
            float xIn0 = Mth.sin(a0) * rIn0,   zIn0 = Mth.cos(a0) * rIn0 - outerR * 0.55F;
            float xIn1 = Mth.sin(a1) * rIn1,   zIn1 = Mth.cos(a1) * rIn1 - outerR * 0.55F;

            float y0 = halfThick * taper0;
            float y1 = halfThick * taper1;

            int aMid0 = Math.round(midA * taper0);
            int aMid1 = Math.round(midA * taper1);
            int aOut0 = Math.round(outA * taper0);
            int aOut1 = Math.round(outA * taper1);

            // Upper & lower crystal bevels (front spine -> outer edge)
            emitQuad(mat, vc, xOut0, 0, zOut0, xMid0,  y0, zMid0, xMid1,  y1, zMid1, xOut1, 0, zOut1, outR, outG, outB, aOut0, midR, midG, midB, aMid0, midR, midG, midB, aMid1, outR, outG, outB, aOut1);
            emitQuad(mat, vc, xOut0, 0, zOut0, xMid0, -y0, zMid0, xMid1, -y1, zMid1, xOut1, 0, zOut1, outR, outG, outB, aOut0, midR, midG, midB, aMid0, midR, midG, midB, aMid1, outR, outG, outB, aOut1);

            // Spine -> trailing inner concave arc (fades smoothly to 0 alpha!)
            emitQuad(mat, vc, xMid0,  y0, zMid0, xIn0, 0, zIn0, xIn1, 0, zIn1, xMid1,  y1, zMid1, midR, midG, midB, aMid0, outR, outG, outB, 0, outR, outG, outB, 0, midR, midG, midB, aMid1);
            emitQuad(mat, vc, xMid0, -y0, zMid0, xIn0, 0, zIn0, xIn1, 0, zIn1, xMid1, -y1, zMid1, midR, midG, midB, aMid0, outR, outG, outB, 0, outR, outG, outB, 0, midR, midG, midB, aMid1);
        }
    }

    private static void emitQuad(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float x2, float y2, float z2, float x3, float y3, float z3,
            int r0, int g0, int b0, int a0, int r1, int g1, int b1, int a1,
            int r2, int g2, int b2, int a2, int r3, int g3, int b3, int a3
    ) {
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(mat), x0, y0, z0).color(r0, g0, b0, a0).endVertex();
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(mat), x1, y1, z1).color(r1, g1, b1, a1).endVertex();
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(mat), x2, y2, z2).color(r2, g2, b2, a2).endVertex();
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(mat), x3, y3, z3).color(r3, g3, b3, a3).endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(ScytheCrescentEntity entity) {
        return new ResourceLocation("minecraft", "textures/misc/white.png");
    }
}
