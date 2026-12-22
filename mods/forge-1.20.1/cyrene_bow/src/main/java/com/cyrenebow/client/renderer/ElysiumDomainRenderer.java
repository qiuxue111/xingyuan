package com.cyrenebow.client.renderer;

import com.cyrenebow.entity.ElysiumDomainEntity;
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
 * Renders 《盛放吧！来世的乐土》 (Elysium of Beyond) 3D True-Damage Domain:
 * - Outer iridescent cyan-violet-sakura shimmering boundary wall & ground rune rings
 * - Rotating luminous golden-pink lemniscate 「∞」 infinity emblem at center
 * - Ascending crystal starlight boundary pillars
 */
public class ElysiumDomainRenderer extends EntityRenderer<ElysiumDomainEntity> {
    public ElysiumDomainRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(
            ElysiumDomainEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        // Player-following circle / ground ring curtain removed per user feedback.
        // Keep this renderer clean (drawHorizontalRing helper below is still used by InfinityNova impact shockwave).
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    public static void drawHorizontalRing(
            Matrix4f mat, VertexConsumer vc, float radius, float halfW, float y, float rot,
            int r, int g, int b, int a, int segs
    ) {
        float rIn = Math.max(0.05F, radius - halfW);
        float rOut = radius + halfW;
        for (int i = 0; i < segs; i++) {
            float a0 = rot + (Mth.TWO_PI * i) / segs;
            float a1 = rot + (Mth.TWO_PI * (i + 1)) / segs;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), c0 * rIn, y, s0 * rIn).color(r, g, b, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), c0 * rOut, y, s0 * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), c1 * rOut, y, s1 * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), c1 * rIn, y, s1 * rIn).color(r, g, b, a).endVertex();
        }
    }

    /** Bernoulli Lemniscate ∞ curve rendered as a glowing 3D horizontal ribbon! */
    public static void drawInfinityRibbon(
            Matrix4f mat, VertexConsumer vc, float scale, float halfW, float y, float rot,
            int r, int g, int b, int a
    ) {
        int segs = 64;
        float cosR = Mth.cos(rot), sinR = Mth.sin(rot);
        for (int i = 0; i < segs; i++) {
            float t0 = (Mth.TWO_PI * i) / segs;
            float t1 = (Mth.TWO_PI * (i + 1)) / segs;
            float[] p0 = lemniscate(t0, scale, cosR, sinR);
            float[] p1 = lemniscate(t1, scale, cosR, sinR);
            float dx = p1[0] - p0[0];
            float dz = p1[1] - p0[1];
            float len = Math.max(1e-4F, Mth.sqrt(dx * dx + dz * dz));
            float nx = (-dz / len) * halfW;
            float nz = (dx / len) * halfW;

            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), p0[0] - nx, y, p0[1] - nz).color(r, g, b, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), p0[0] + nx, y, p0[1] + nz).color(r, g, b, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), p1[0] + nx, y, p1[1] + nz).color(r, g, b, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), p1[0] - nx, y, p1[1] - nz).color(r, g, b, a).endVertex();
        }
    }

    private static float[] lemniscate(float t, float scale, float cosR, float sinR) {
        float st = Mth.sin(t);
        float ct = Mth.cos(t);
        float denom = 1.0F + st * st;
        float lx = (scale * ct) / denom;
        float lz = (scale * st * ct) / denom;
        return new float[]{lx * cosR - lz * sinR, lx * sinR + lz * cosR};
    }

    @Override
    public ResourceLocation getTextureLocation(ElysiumDomainEntity entity) {
        return new ResourceLocation("minecraft", "textures/misc/white.png");
    }
}
