package com.castoricescythe.client.renderer;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;

/**
 * Zero-allocation reusable VertexConsumer wrapper scaling alpha/RGB cleanly for Pass-2 HDR additive bloom.
 * Forge 1.20.1 port: implements the 1.20.1 pull-style VertexConsumer API. Forge's default putBulkData
 * implementation funnels through vertex/color/uv/overlayCoords/uv2/normal/endVertex on this wrapper,
 * so baked-quad emissive geometry is automatically colour/alpha scaled as well.
 */
public final class CastoriceBloomVertexConsumer implements VertexConsumer {
    private VertexConsumer delegate;
    private float rgbScale = 1.0F;
    private float alphaScale = 1.0F;

    public CastoriceBloomVertexConsumer reset(VertexConsumer delegate, float rgbScale, float alphaScale) {
        this.delegate = delegate;
        this.rgbScale = Mth.clamp(rgbScale, 0.0F, 1.0F);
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
        this.delegate.color(
                Mth.clamp(Math.round(r * this.rgbScale), 0, 255),
                Mth.clamp(Math.round(g * this.rgbScale), 0, 255),
                Mth.clamp(Math.round(b * this.rgbScale), 0, 255),
                Mth.clamp(Math.round(a * this.alphaScale), 0, 255)
        );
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
