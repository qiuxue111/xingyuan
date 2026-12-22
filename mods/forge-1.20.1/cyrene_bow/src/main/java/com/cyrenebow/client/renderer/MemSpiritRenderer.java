package com.cyrenebow.client.renderer;

import com.cyrenebow.entity.MemSpiritEntity;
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
 * Renders Cyrene's orbiting luminous crystalline Mem-Spirit Sentinel (忆灵 · 星晶织梦灵)
 * with gently flapping iridescent crystal-butterfly wings and a radiant 4-point star heart!
 */
public class MemSpiritRenderer extends EntityRenderer<MemSpiritEntity> {
    public MemSpiritRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(
            MemSpiritEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        float age = entity.tickCount + partialTick;
        float flap = Mth.sin(age * 0.42F) * 28.0F;
        boolean tier3 = entity.getTier() >= 3;

        poseStack.pushPose();
        poseStack.translate(0.0F, 0.25F, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(age * 4.2F));

        VertexConsumer vc = buffer.getBuffer(CyreneRenderTypes.ADDITIVE_VFX);
        Matrix4f coreMat = poseStack.last().pose();

        // Radiant 4-point starlight core
        CyreneBowDrawRenderer.drawStarCross(coreMat, vc, 0, 0, 0,
                tier3 ? 0.34F : 0.26F, 0.045F,
                255, tier3 ? 236 : 220, tier3 ? 176 : 255, 235);

        // Twin flapping iridescent cyan-violet-pink crystal wings!
        for (int side : new int[]{-1, 1}) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.ZP.rotationDegrees(side * (16.0F + flap)));
            Matrix4f wm = poseStack.last().pose();
            float s = side;
            // Upper cyan crystal wing blade
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(wm), 0.0F, 0.02F, 0.0F).color(255, 248, 255, 220).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(wm), s * 0.46F, 0.36F, 0.05F).color(126, 232, 255, 195).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(wm), s * 0.54F, 0.10F, 0.0F).color(196, 152, 255, 185).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(wm), s * 0.14F, -0.05F, -0.04F).color(248, 178, 255, 190).endVertex();
            // Lower sakura crystal wing blade
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(wm), 0.0F, -0.02F, 0.0F).color(255, 240, 255, 210).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(wm), s * 0.36F, -0.04F, 0.02F).color(224, 162, 255, 185).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(wm), s * 0.28F, -0.32F, 0.0F).color(255, 196, 238, 175).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(wm), s * 0.06F, -0.18F, -0.02F).color(186, 226, 255, 180).endVertex();
            poseStack.popPose();
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(MemSpiritEntity entity) {
        return new ResourceLocation("minecraft", "textures/misc/white.png");
    }
}
