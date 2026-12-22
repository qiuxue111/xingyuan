package com.castoricescythe.client.renderer;

import com.castoricescythe.entity.NetherButterflyEntity;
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
 * Renders a 3D animated flapping crystal Nether Butterfly (冥蝶) with upper & swallowtail wings.
 */
public class NetherButterflyRenderer extends EntityRenderer<NetherButterflyEntity> {
    public NetherButterflyRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
    }

    @Override
    public void render(
            NetherButterflyEntity entity, float yaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        float age = entity.tickCount + partialTicks;
        float flapDeg = Mth.sin(age * 0.92F + entity.getSlot() * 1.4F) * 44.0F;
        boolean ult = entity.isUltimate();
        float scale = ult ? 1.15F : 0.88F;

        poseStack.pushPose();
        float entityYaw = Mth.lerp(partialTicks, entity.yRotO, entity.getYRot());
        float entityPitch = Mth.lerp(partialTicks, entity.xRotO, entity.getXRot());
        poseStack.mulPose(Axis.YP.rotationDegrees(entityYaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(-entityPitch));
        poseStack.scale(scale, scale, scale);

        int wingR = ult ? 228 : 196;
        int wingG = ult ? 152 : 118;
        int wingB = 255;

        // Pass 1: Translucent amethyst-porcelain wings (left & right mirrored)
        VertexConsumer glass = buffer.getBuffer(CastoriceRenderTypes.AMETHYST_GLASS);
        drawWingPair(poseStack, glass, flapDeg, wingR, wingG, wingB, 210, 252, 240, 255, 235);

        // Pass 2: Additive luminous butterfly core & wing aura
        VertexConsumer add = buffer.getBuffer(CastoriceRenderTypes.ADDITIVE_VOID);
        drawWingPair(poseStack, add, flapDeg, 235, 175, 255, 110, 255, 246, 255, 175);

        // Glowing central body crystal
        Matrix4f m = poseStack.last().pose();
        add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), -0.05F, 0.04F, 0.34F).color(255, 248, 255, 220).endVertex();
        add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0.05F, 0.04F, 0.34F).color(255, 248, 255, 220).endVertex();
        add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0.04F, 0.00F, -0.34F).color(190, 110, 255, 170).endVertex();
        add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), -0.04F, 0.00F, -0.34F).color(190, 110, 255, 170).endVertex();

        poseStack.popPose();
    }

    private static void drawWingPair(
            PoseStack poseStack, VertexConsumer vc, float flapDeg,
            int tipR, int tipG, int tipB, int tipA,
            int rootR, int rootG, int rootB, int rootA
    ) {
        for (int side : new int[]{-1, 1}) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.ZP.rotationDegrees(side * flapDeg));
            Matrix4f m = poseStack.last().pose();
            float s = side;

            // Upper broad forewing
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0.0F, 0.0F, 0.14F).color(rootR, rootG, rootB, rootA).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), s * 0.62F, 0.06F, 0.36F).color(tipR, tipG, tipB, tipA).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), s * 0.72F, 0.02F, -0.02F).color(tipR, tipG, tipB, tipA).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0.0F, 0.0F, -0.06F).color(rootR, rootG, rootB, rootA).endVertex();

            // Lower elegant swallowtail hindwing
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0.0F, 0.0F, -0.04F).color(rootR, rootG, rootB, rootA).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), s * 0.50F, -0.02F, -0.06F).color(tipR, tipG, tipB, tipA).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), s * 0.36F, -0.04F, -0.52F).color(tipR, tipG, tipB, Math.round(tipA * 0.78F)).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0.0F, 0.0F, -0.28F).color(rootR, rootG, rootB, Math.round(rootA * 0.85F)).endVertex();

            poseStack.popPose();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(NetherButterflyEntity entity) {
        return new ResourceLocation("minecraft", "textures/misc/white.png");
    }
}
