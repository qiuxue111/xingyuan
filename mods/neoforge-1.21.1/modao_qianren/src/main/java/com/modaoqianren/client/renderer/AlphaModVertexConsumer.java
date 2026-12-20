package com.modaoqianren.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.util.Mth;

/**
 * Zero-allocation reusable VertexConsumer wrapper that cleanly multiplies vertex alpha by alphaScale [0..1],
 * enabling true smooth hardware alpha fade-out on baked 3D OBJ crystal shards during skill recall!
 */
public final class AlphaModVertexConsumer implements VertexConsumer {
    private VertexConsumer delegate;
    private float alphaScale = 1.0F;

    public AlphaModVertexConsumer reset(VertexConsumer delegate, float alphaScale) {
        this.delegate = delegate;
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
        int scaledA = Mth.clamp(Math.round(a * this.alphaScale), 0, 255);
        this.delegate.setColor(r, g, b, scaledA);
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
        this.delegate.putBulkData(pose, quad, r, g, b, alpha * this.alphaScale, light, overlay);
    }

    @Override
    public void putBulkData(PoseStack.Pose pose, BakedQuad quad, float[] brightness, float r, float g, float b, float alpha,
                            int[] lightmap, int overlay, boolean readExistingColor) {
        this.delegate.putBulkData(pose, quad, brightness, r, g, b, alpha * this.alphaScale, lightmap, overlay, readExistingColor);
    }
}
