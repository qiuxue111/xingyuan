package com.modaoqianren.client.renderer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;

/**
 * Zero-allocation reusable VertexConsumer wrapper that cleanly multiplies vertex alpha by alphaScale [0..1],
 * enabling true smooth hardware alpha fade-out on baked 3D OBJ crystal shards during skill recall!
 * <p>
 * Forge 1.20.1 port: implements the 1.20.1 pull-style VertexConsumer API (vertex/color/uv/overlayCoords/
 * uv2/normal/endVertex/defaultColor/unsetDefaultColor). The default {@code putBulkData} implementations
 * (including Forge's alpha-aware {@code IForgeVertexConsumer#putBulkData}) funnel every baked-quad
 * vertex through {@link #color(int, int, int, int)} on this wrapper, so the alpha scaling applies to
 * baked OBJ quads as well.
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
    public VertexConsumer vertex(double x, double y, double z) {
        this.delegate.vertex(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer color(int r, int g, int b, int a) {
        int scaledA = Mth.clamp(Math.round(a * this.alphaScale), 0, 255);
        this.delegate.color(r, g, b, scaledA);
        return this;
    }

    @Override
    public VertexConsumer uv(float u, float v) {
        this.delegate.uv(u, v);
        return this;
    }

    @Override
    public VertexConsumer overlayCoords(int u, int v) {
        this.delegate.overlayCoords(u, v);
        return this;
    }

    @Override
    public VertexConsumer uv2(int u, int v) {
        this.delegate.uv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer normal(float x, float y, float z) {
        this.delegate.normal(x, y, z);
        return this;
    }

    @Override
    public void endVertex() {
        this.delegate.endVertex();
    }

    @Override
    public void defaultColor(int r, int g, int b, int a) {
        this.delegate.defaultColor(r, g, b, a);
    }

    @Override
    public void unsetDefaultColor() {
        this.delegate.unsetDefaultColor();
    }
}
