package com.cyrenebow.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.util.Mth;

/**
 * Zero-allocation reusable VertexConsumer wrapper that scales RGB and alpha cleanly
 * for Pass-2 HDR additive bloom (gbuffers_spidereyes + SRC_ALPHA, ONE).
 */
public final class SoftEmissiveVertexConsumer implements VertexConsumer {
    private VertexConsumer delegate;
    private float rgbScale = 1.0F;
    private float alphaScale = 1.0F;

    public SoftEmissiveVertexConsumer reset(VertexConsumer delegate, float rgbScale) {
        return reset(delegate, rgbScale, 1.0F);
    }

    public SoftEmissiveVertexConsumer reset(VertexConsumer delegate, float rgbScale, float alphaScale) {
        this.delegate = delegate;
        this.rgbScale = Mth.clamp(rgbScale, 0.0F, 1.0F);
        this.alphaScale = Mth.clamp(alphaScale, 0.0F, 1.0F);
        return this;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        this.delegate.addVertex(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        int sr = Mth.clamp(Math.round(r * this.rgbScale), 0, 255);
        int sg = Mth.clamp(Math.round(g * this.rgbScale), 0, 255);
        int sb = Mth.clamp(Math.round(b * this.rgbScale), 0, 255);
        int sa = Mth.clamp(Math.round(a * this.alphaScale), 0, 255);
        this.delegate.setColor(sr, sg, sb, sa);
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        this.delegate.setUv(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        this.delegate.setUv1(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        this.delegate.setUv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        this.delegate.setNormal(x, y, z);
        return this;
    }

    @Override
    public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float r, float g, float b, float alpha, int light, int overlay) {
        this.delegate.putBulkData(pose, quad, r * this.rgbScale, g * this.rgbScale, b * this.rgbScale, alpha * this.alphaScale, light, overlay);
    }

    @Override
    public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float r, float g, float b, float alpha, int light, int overlay, boolean readExistingColor) {
        this.delegate.putBulkData(pose, quad, r * this.rgbScale, g * this.rgbScale, b * this.rgbScale, alpha * this.alphaScale, light, overlay, readExistingColor);
    }

    @Override
    public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness, float r, float g, float b, float alpha,
                            int[] lightmap, int overlay, boolean readExistingColor) {
        this.delegate.putBulkData(pose, quad, brightness, r * this.rgbScale, g * this.rgbScale, b * this.rgbScale, alpha * this.alphaScale, lightmap, overlay, readExistingColor);
    }
}
