package com.arisgear.client.renderer;

import com.arisgear.ArisGearMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Pure 3D Blue-White Thruster Plume (蓝白尾炎) renderer — NO world dust particles.
 * Uses exact vector alignment `Quaternionf.rotationTo((0, -1, 0), exhaustDir)` so every thruster flame
 * fires strictly along its measured nozzle / wing-blade vector with zero Euler sign error.
 */
public final class ArisThrusterPlumeRenderer {
    private static final ResourceLocation TEX_PLUME = ArisGearMod.id("textures/vfx/blue_white_plume.png");
    private static final ResourceLocation TEX_CORE = ArisGearMod.id("textures/vfx/blue_white_core.png");
    private static final int CONE_SIDES = 10;

    private ArisThrusterPlumeRenderer() {
    }

    /**
     * Renders a crisp blue-white plasma thruster plume originating at `(ox, oy, oz)` in current local space
     * and shooting strictly along `(dirX, dirY, dirZ)`.
     */
    public static void renderPlumeAlongDir(
            PoseStack poseStack,
            MultiBufferSource buffers,
            float ox, float oy, float oz,
            float dirX, float dirY, float dirZ,
            float radius,
            float length,
            float time,
            float phase,
            float boost
    ) {
        if (!com.arisgear.client.ArisVfxSettings.flightHudPlumes()) {
            return;
        }
        Vector3f dir = new Vector3f(dirX, dirY, dirZ);
        if (dir.lengthSquared() < 1e-8F) {
            dir.set(0.0F, -1.0F, 0.0F);
        } else {
            dir.normalize();
        }

        // Exact shortest-arc quaternion rotating canonical plume axis (0, -1, 0) -> dir
        Quaternionf align = new Quaternionf().rotationTo(new Vector3f(0.0F, -1.0F, 0.0F), dir);

        float flicker = 0.89F
                + 0.07F * Mth.sin(time * 36.0F + phase)
                + 0.04F * Mth.cos(time * 58.0F + phase * 1.6F);
        float totalLen = length * (1.0F + 0.55F * boost) * flicker;
        float outerRad = radius * (0.96F + 0.10F * boost);

        poseStack.pushPose();
        poseStack.translate(ox, oy, oz);
        poseStack.mulPose(align);
        // Gentle axial plasma spin around the jet centerline
        poseStack.mulPose(Axis.YP.rotationDegrees(time * 85.0F + phase * 57.3F));

        // Pass 1: Outer ice-blue / cyan flame envelope
        VertexConsumer outerBuf = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEX_PLUME));
        drawTaperedCone(poseStack, outerBuf, outerRad, outerRad * 0.08F, totalLen, 0xDF48D8FF);
        drawCrossFins(poseStack, outerBuf, outerRad * 1.28F, totalLen * 1.05F, 0xC028B2FF);

        // Pass 2: Additive electric-blue outer glow halo
        VertexConsumer glowBuf = buffers.getBuffer(RenderType.eyes(TEX_PLUME));
        drawTaperedCone(poseStack, glowBuf, outerRad * 1.15F, outerRad * 0.05F, totalLen * 1.10F, 0x9C2094FF);

        // Pass 3: Blinding pure-white plasma core
        VertexConsumer coreBuf = buffers.getBuffer(RenderType.eyes(TEX_CORE));
        drawTaperedCone(poseStack, coreBuf, outerRad * 0.54F, outerRad * 0.03F, totalLen * 0.66F, 0xFFF5FEFF);
        drawCrossFins(poseStack, coreBuf, outerRad * 0.66F, totalLen * 0.60F, 0xFFEBFBFF);

        poseStack.popPose();
    }

    private static void drawTaperedCone(
            PoseStack poseStack, VertexConsumer out,
            float rTop, float rBot, float len, int argb
    ) {
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f nmat = pose.normal();
        Vector3f p0 = new Vector3f(), p1 = new Vector3f(), p2 = new Vector3f(), p3 = new Vector3f();
        Vector3f n = new Vector3f();

        float rMid = rTop * 1.12F;
        float yMid = -len * 0.22F;
        float yEnd = -len;

        for (int i = 0; i < CONE_SIDES; i++) {
            float a0 = (float) (i * Math.PI * 2.0 / CONE_SIDES);
            float a1 = (float) ((i + 1) * Math.PI * 2.0 / CONE_SIDES);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            float u0 = (float) i / CONE_SIDES;
            float u1 = (float) (i + 1) / CONE_SIDES;
            n.set((c0 + c1) * 0.5F, 0.2F, (s0 + s1) * 0.5F).mul(nmat).normalize();

            p0.set(c0 * rTop, 0.0F, s0 * rTop).mulPosition(mat);
            p1.set(c1 * rTop, 0.0F, s1 * rTop).mulPosition(mat);
            p2.set(c1 * rMid, yMid, s1 * rMid).mulPosition(mat);
            p3.set(c0 * rMid, yMid, s0 * rMid).mulPosition(mat);
            emitDoubleSidedQuad(out, p0, p1, p2, p3, u0, 0.0F, u1, 0.24F, n, argb);

            p0.set(c0 * rMid, yMid, s0 * rMid).mulPosition(mat);
            p1.set(c1 * rMid, yMid, s1 * rMid).mulPosition(mat);
            p2.set(c1 * rBot, yEnd, s1 * rBot).mulPosition(mat);
            p3.set(c0 * rBot, yEnd, s0 * rBot).mulPosition(mat);
            emitDoubleSidedQuad(out, p0, p1, p2, p3, u0, 0.24F, u1, 1.0F, n, argb);
        }
    }

    private static void drawCrossFins(
            PoseStack poseStack, VertexConsumer out,
            float halfW, float len, int argb
    ) {
        PoseStack.Pose pose = poseStack.last();
        Matrix4f mat = pose.pose();
        Matrix3f nmat = pose.normal();
        Vector3f p0 = new Vector3f(), p1 = new Vector3f(), p2 = new Vector3f(), p3 = new Vector3f();
        Vector3f n = new Vector3f();

        for (int fin = 0; fin < 2; fin++) {
            float ca = fin == 0 ? 1.0F : 0.0F;
            float sa = fin == 0 ? 0.0F : 1.0F;
            n.set(-sa, 0.0F, ca).mul(nmat).normalize();
            float tipW = halfW * 0.08F;
            p0.set(-ca * halfW, 0.0F, -sa * halfW).mulPosition(mat);
            p1.set(ca * halfW, 0.0F, sa * halfW).mulPosition(mat);
            p2.set(ca * tipW, -len, sa * tipW).mulPosition(mat);
            p3.set(-ca * tipW, -len, -sa * tipW).mulPosition(mat);
            emitDoubleSidedQuad(out, p0, p1, p2, p3, 0.0F, 0.0F, 1.0F, 1.0F, n, argb);
        }
    }

    private static void emitDoubleSidedQuad(
            VertexConsumer out,
            Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
            float u0, float v0, float u1, float v1,
            Vector3f n, int argb
    ) {
        int light = LightTexture.FULL_BRIGHT;
        out.vertex(p0.x, p0.y, p0.z).color(argb).uv(u0, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n.x, n.y, n.z).endVertex();
        out.vertex(p1.x, p1.y, p1.z).color(argb).uv(u1, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n.x, n.y, n.z).endVertex();
        out.vertex(p2.x, p2.y, p2.z).color(argb).uv(u1, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n.x, n.y, n.z).endVertex();
        out.vertex(p3.x, p3.y, p3.z).color(argb).uv(u0, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n.x, n.y, n.z).endVertex();

        out.vertex(p3.x, p3.y, p3.z).color(argb).uv(u0, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(-n.x, -n.y, -n.z).endVertex();
        out.vertex(p2.x, p2.y, p2.z).color(argb).uv(u1, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(-n.x, -n.y, -n.z).endVertex();
        out.vertex(p1.x, p1.y, p1.z).color(argb).uv(u1, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(-n.x, -n.y, -n.z).endVertex();
        out.vertex(p0.x, p0.y, p0.z).color(argb).uv(u0, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(-n.x, -n.y, -n.z).endVertex();
    }
}
