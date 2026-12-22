package com.castoricescythe.client.renderer;

import com.castoricescythe.entity.NetherRiftEntity;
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
 * Renders 3D blooming amethyst spider-lily sigils, Mooncocoon protective crystal domes,
 * and Pollux breath / dive detonation shockrings.
 */
public class NetherRiftRenderer extends EntityRenderer<NetherRiftEntity> {
    private static final int RING_SEGS = 28;

    public NetherRiftRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
    }

    @Override
    public void render(
            NetherRiftEntity entity, float yaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        float age = entity.tickCount + partialTicks;
        float life = Math.max(10.0F, entity.getLifetime());
        float progress = Mth.clamp(age / life, 0.0F, 1.0F);
        float easeOut = 1.0F - (1.0F - progress) * (1.0F - progress);
        float alpha = Mth.clamp(age / 3.0F, 0.0F, 1.0F) * (1.0F - progress * progress);
        if (alpha <= 0.02F) {
            return;
        }

        int mode = entity.getMode();
        float maxR = entity.getRadius();
        boolean ult = entity.isUltimate();
        float curR = maxR * (0.28F + 0.72F * easeOut);

        poseStack.pushPose();
        poseStack.translate(0.0, 0.14, 0.0);

        VertexConsumer glass = buffer.getBuffer(CastoriceRenderTypes.AMETHYST_GLASS);
        VertexConsumer add = buffer.getBuffer(CastoriceRenderTypes.ADDITIVE_VOID);

        int rMain = ult ? 228 : 192;
        int gMain = ult ? 136 : 108;
        int bMain = 255;

        // 1. Expanding arcane ring on the ground
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(age * 3.2F));
        drawFlatRing(poseStack.last().pose(), glass, curR, curR * 0.78F, 0.05F, rMain, gMain, bMain, Math.round(alpha * 185.0F));
        drawFlatRing(poseStack.last().pose(), add, curR * 1.06F, curR * 0.90F, 0.08F, 250, 232, 255, Math.round(alpha * 210.0F));

        // 2. Blooming 6-petal crystal spider-lily flower
        int petals = mode == NetherRiftEntity.MODE_DIVE_FINALE ? 8 : 6;
        for (int i = 0; i < petals; i++) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees((360.0F / petals) * i));
            drawCrystalPetal(poseStack.last().pose(), glass, curR * 0.92F, curR * 0.24F, 0.45F + easeOut * 0.7F,
                    rMain, gMain, bMain, Math.round(alpha * 175.0F));
            drawCrystalPetal(poseStack.last().pose(), add, curR * 0.85F, curR * 0.14F, 0.55F + easeOut * 0.8F,
                    255, 240, 255, Math.round(alpha * 165.0F));
            poseStack.popPose();
        }
        poseStack.popPose();

        // 3. Mode-specific vertical centerpiece: Mooncocoon dome or Dive Finale pillar!
        if (mode == NetherRiftEntity.MODE_MOONCOCOON) {
            poseStack.pushPose();
            poseStack.translate(0.0, 1.0, 0.0);
            poseStack.mulPose(Axis.YP.rotationDegrees(-age * 4.5F));
            drawCocoonShell(poseStack.last().pose(), glass, 1.55F + easeOut * 0.65F, 238, 198, 255, Math.round(alpha * 145.0F));
            drawCocoonShell(poseStack.last().pose(), add, 1.40F + easeOut * 0.45F, 255, 242, 255, Math.round(alpha * 130.0F));
            poseStack.popPose();
        } else if (mode == NetherRiftEntity.MODE_DIVE_FINALE || mode == NetherRiftEntity.MODE_BREATH_IMPACT) {
            float pillarR = (mode == NetherRiftEntity.MODE_DIVE_FINALE ? 4.2F : 1.8F) * (1.15F - 0.5F * progress);
            float pillarH = mode == NetherRiftEntity.MODE_DIVE_FINALE ? 52.0F : 18.0F;
            drawEnergyPillar(poseStack.last().pose(), add, pillarR, pillarH, rMain, gMain, bMain, Math.round(alpha * 195.0F));
            drawEnergyPillar(poseStack.last().pose(), add, pillarR * 0.45F, pillarH * 1.05F, 255, 244, 255, Math.round(alpha * 225.0F));
        }

        poseStack.popPose();
    }

    private static void drawFlatRing(
            Matrix4f m, VertexConsumer vc, float rOut, float rIn, float y,
            int r, int g, int b, int a
    ) {
        for (int i = 0; i < RING_SEGS; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / RING_SEGS);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / RING_SEGS);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c0 * rIn, y, s0 * rIn).color(r, g, b, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c0 * rOut, y, s0 * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c1 * rOut, y, s1 * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c1 * rIn, y, s1 * rIn).color(r, g, b, 0).endVertex();
        }
    }

    private static void drawCrystalPetal(
            Matrix4f m, VertexConsumer vc, float len, float halfW, float liftY,
            int r, int g, int b, int a
    ) {
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0.0F, 0.08F, 0.0F).color(255, 245, 255, a).endVertex();
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), -halfW, liftY * 0.45F, len * 0.55F).color(r, g, b, a).endVertex();
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0.0F, liftY, len).color(r, g, b, 0).endVertex();
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), halfW, liftY * 0.45F, len * 0.55F).color(r, g, b, a).endVertex();
    }

    private static void drawCocoonShell(Matrix4f m, VertexConsumer vc, float radius, int r, int g, int b, int a) {
        int segs = 14;
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / segs);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / segs);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            float h = radius * 1.25F;
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c0 * radius, 0.0F, s0 * radius).color(r, g, b, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0.0F, h, 0.0F).color(255, 248, 255, Math.round(a * 0.65F)).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0.0F, h, 0.0F).color(255, 248, 255, Math.round(a * 0.65F)).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c1 * radius, 0.0F, s1 * radius).color(r, g, b, a).endVertex();

            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c0 * radius, 0.0F, s0 * radius).color(r, g, b, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0.0F, -h * 0.65F, 0.0F).color(r, g, b, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0.0F, -h * 0.65F, 0.0F).color(r, g, b, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c1 * radius, 0.0F, s1 * radius).color(r, g, b, a).endVertex();
        }
    }

    private static void drawEnergyPillar(Matrix4f m, VertexConsumer vc, float radius, float height, int r, int g, int b, int a) {
        int segs = 16;
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / segs);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / segs);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c0 * radius, 0.0F, s0 * radius).color(r, g, b, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c0 * radius * 0.72F, height, s0 * radius * 0.72F).color(r, g, b, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c1 * radius * 0.72F, height, s1 * radius * 0.72F).color(r, g, b, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c1 * radius, 0.0F, s1 * radius).color(r, g, b, a).endVertex();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(NetherRiftEntity entity) {
        return new ResourceLocation("minecraft", "textures/misc/white.png");
    }
}
