package com.arisgear.client.renderer;

import com.arisgear.client.ArisSupernovaClientState;
import com.arisgear.entity.ArisLaserBeamEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.Map;

/**
 * Full-body Millennium Holographic Blue Laser Barrier renderer for Sword of Light: Supernova firing release.
 * Rendered in RenderLevelStageEvent.Stage.AFTER_ENTITIES using Iris + Sodium + YSM 2.6.5 safe RenderTypes:
 * - Translucent sapphire-cyan protective dome enveloping the entire player body (soft/subtle in 1st-person!).
 * - Glowing electric-cyan hexagonal/geodesic laser lattice lines with an animated vertical scan pulse.
 * - 3 counter-rotating high-energy additive laser rings, 6 vertical laser shield ribs & hexagonal ground emitter!
 */
public final class ArisLaserBarrierRenderer {
    private static final int SIDES = 12;

    private ArisLaserBarrierRenderer() {
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Map<Integer, ArisSupernovaClientState.BarrierVisual> barriers = ArisSupernovaClientState.getAllBarriers();
        if (barriers.isEmpty()) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }

        float partial = event.getPartialTick();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        float timeSec = (float) ((System.nanoTime() / 1.0E9) % 1000.0);
        boolean firstPersonCam = mc.options.getCameraType().isFirstPerson();

        boolean drewAny = false;
        for (Map.Entry<Integer, ArisSupernovaClientState.BarrierVisual> entry : barriers.entrySet()) {
            ArisSupernovaClientState.BarrierVisual bv = entry.getValue();
            if (bv == null || bv.remainingTicks <= 0) {
                continue;
            }
            Entity entity = mc.level.getEntity(entry.getKey());
            if (entity == null || !entity.isAlive()) {
                continue;
            }

            boolean isLocalFirstPerson = firstPersonCam && mc.player != null && entity.getId() == mc.player.getId();
            boolean isUlt = (bv.mode == ArisLaserBeamEntity.MODE_ULTIMATE);

            float elapsed = (bv.maxTicks - bv.remainingTicks) + partial;
            float remaining = Math.max(0.0F, bv.remainingTicks - partial);
            float spawnIn = Mth.clamp(elapsed / 4.0F, 0.0F, 1.0F);
            float fadeOut = Mth.clamp(remaining / 7.0F, 0.0F, 1.0F);
            float env = spawnIn * fadeOut;
            if (env <= 0.02F) {
                continue;
            }

            double ex = Mth.lerp(partial, entity.xo, entity.getX()) - cam.x;
            double ey = Mth.lerp(partial, entity.yo, entity.getY()) - cam.y;
            double ez = Mth.lerp(partial, entity.zo, entity.getZ()) - cam.z;

            float radius = (isUlt ? 1.38F : 1.18F) * (0.72F + 0.28F * spawnIn);
            float bodyH = Math.max(1.80F, entity.getBbHeight()) + (isUlt ? 0.55F : 0.42F);

            poseStack.pushPose();
            poseStack.translate(ex, ey, ez);
            renderBarrierDome(poseStack.last().pose(), buffer, radius, bodyH, timeSec, env, isUlt, isLocalFirstPerson);
            poseStack.popPose();
            drewAny = true;
        }

        if (drewAny) {
            buffer.endBatch(ArisRenderTypes.TRANSLUCENT_VEIL);
            buffer.endBatch(ArisRenderTypes.SCAN_LINES);
            buffer.endBatch(ArisRenderTypes.ADDITIVE_BEAM);
        }
    }

    private static void renderBarrierDome(
            Matrix4f mat, MultiBufferSource buffer,
            float radius, float height, float t, float env, boolean isUlt, boolean localFirstPerson
    ) {
        // Horizontal elevation rings forming a sleek cyber-capsule dome: base -> lower -> mid -> shoulder -> crown -> apex
        float[] ringY = {0.03F, height * 0.24F, height * 0.52F, height * 0.78F, height * 0.93F, height};
        float[] ringR = {radius * 0.94F, radius * 1.02F, radius * 1.04F, radius * 0.96F, radius * 0.66F, 0.08F};
        float rotBase = t * (isUlt ? 0.45F : 0.32F);
        float scanBandY = ((t * 1.65F) % 1.0F) * height;

        // ---------------------------------------------------------------------
        // Pass 1 (TRANSLUCENT_VEIL): Soft sapphire-cyan holographic energy shell
        // ---------------------------------------------------------------------
        float shellAlphaScale = localFirstPerson ? 0.16F : 1.0F;
        VertexConsumer veilVc = buffer.getBuffer(ArisRenderTypes.TRANSLUCENT_VEIL);
        for (int lv = 0; lv < ringY.length - 1; lv++) {
            float y0 = ringY[lv], y1 = ringY[lv + 1];
            float r0 = ringR[lv], r1 = ringR[lv + 1];
            float midY = 0.5F * (y0 + y1);
            float scanGlow = Mth.clamp(1.0F - Math.abs(midY - scanBandY) / 0.55F, 0.0F, 1.0F);
            int baseA = Math.round((isUlt ? 64.0F : 54.0F) * env * shellAlphaScale * (0.78F + 0.45F * scanGlow));
            if (baseA <= 3) continue;

            int cr = Math.round(Mth.lerp(scanGlow, 28.0F, 140.0F));
            int cg = Math.round(Mth.lerp(scanGlow, 152.0F, 240.0F));
            int cb = 255;

            for (int i = 0; i < SIDES; i++) {
                float a0 = (float) (Math.PI * 2.0 * i / SIDES) + rotBase;
                float a1 = (float) (Math.PI * 2.0 * (i + 1) / SIDES) + rotBase;
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

                veilVc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), c0 * r0, y0, s0 * r0).color(cr, cg, cb, baseA).endVertex();
                veilVc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), c1 * r0, y0, s1 * r0).color(cr, cg, cb, baseA).endVertex();
                veilVc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), c1 * r1, y1, s1 * r1).color(cr, cg, cb, Math.round(baseA * 0.85F)).endVertex();
                veilVc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), c0 * r1, y1, s0 * r1).color(cr, cg, cb, Math.round(baseA * 0.85F)).endVertex();
            }
        }

        // ---------------------------------------------------------------------
        // Pass 2 (SCAN_LINES): Crisp electric blue-white geodesic laser lattice
        // ---------------------------------------------------------------------
        float lineAlphaScale = localFirstPerson ? 0.36F : 1.0F;
        VertexConsumer lineVc = buffer.getBuffer(ArisRenderTypes.SCAN_LINES);
        for (int lv = 0; lv < ringY.length - 1; lv++) {
            float y0 = ringY[lv], y1 = ringY[lv + 1];
            float r0 = ringR[lv], r1 = ringR[lv + 1];
            float twist0 = rotBase + (lv % 2 == 0 ? 0.0F : (float) (Math.PI / SIDES));
            float twist1 = rotBase + ((lv + 1) % 2 == 0 ? 0.0F : (float) (Math.PI / SIDES));
            float scanGlow = Mth.clamp(1.0F - Math.abs(0.5F * (y0 + y1) - scanBandY) / 0.50F, 0.0F, 1.0F);
            int lineA = Math.round((175.0F + 75.0F * scanGlow) * env * lineAlphaScale);
            int lr = Math.round(Mth.lerp(scanGlow, 75.0F, 245.0F));
            int lg = Math.round(Mth.lerp(scanGlow, 215.0F, 252.0F));
            int lb = 255;

            for (int i = 0; i < SIDES; i++) {
                float a0 = (float) (Math.PI * 2.0 * i / SIDES) + twist0;
                float a1 = (float) (Math.PI * 2.0 * (i + 1) / SIDES) + twist0;
                float b0 = (float) (Math.PI * 2.0 * i / SIDES) + twist1;
                float b1 = (float) (Math.PI * 2.0 * (i + 1) / SIDES) + twist1;

                float x00 = Mth.cos(a0) * r0, z00 = Mth.sin(a0) * r0;
                float x10 = Mth.cos(a1) * r0, z10 = Mth.sin(a1) * r0;
                float x01 = Mth.cos(b0) * r1, z01 = Mth.sin(b0) * r1;
                float x11 = Mth.cos(b1) * r1, z11 = Mth.sin(b1) * r1;

                // Horizontal ring edge + geodesic diamond struts!
                emitLine(mat, lineVc, x00, y0, z00, x10, y0, z10, lr, lg, lb, lineA);
                emitLine(mat, lineVc, x00, y0, z00, x01, y1, z01, lr, lg, lb, Math.round(lineA * 0.90F));
                emitLine(mat, lineVc, x10, y0, z10, x01, y1, z01, lr, lg, lb, Math.round(lineA * 0.65F));
            }
        }

        // ---------------------------------------------------------------------
        // Pass 3 (ADDITIVE_BEAM): High-energy rotating laser hoops, vertical shield ribs & ground projector!
        // ---------------------------------------------------------------------
        float addScale = localFirstPerson ? 0.34F : 1.0F;
        VertexConsumer addVc = buffer.getBuffer(ArisRenderTypes.ADDITIVE_BEAM);

        // Ground hexagonal emitter ring + inner core ring
        drawHorizontalRing(mat, addVc, 0.05F, radius * 1.06F, 0.055F, 6, rotBase * 1.4F,
                145, 240, 255, Math.round(220 * env * addScale));
        drawHorizontalRing(mat, addVc, 0.05F, radius * 0.82F, 0.030F, 12, -rotBase * 1.8F,
                220, 248, 255, Math.round(185 * env * addScale));

        // 3 counter-rotating glowing energy shield hoops (waist, chest, crown)
        drawHorizontalRing(mat, addVc, height * 0.28F, radius * 1.05F, 0.032F, 18, t * 2.1F,
                80, 224, 255, Math.round(195 * env * addScale));
        drawHorizontalRing(mat, addVc, height * 0.58F, radius * 1.07F, 0.036F, 18, -t * 1.7F,
                175, 244, 255, Math.round(210 * env * addScale));
        drawHorizontalRing(mat, addVc, height * 0.86F, radius * 0.84F, 0.028F, 16, t * 2.6F,
                120, 232, 255, Math.round(190 * env * addScale));

        // Bright sweeping scan hoop racing up the shield!
        float scanR = radius * (scanBandY > height * 0.78F
                ? Mth.lerp((scanBandY - height * 0.78F) / (height * 0.22F), 0.98F, 0.16F)
                : 1.05F);
        drawHorizontalRing(mat, addVc, scanBandY, scanR, 0.042F, 24, 0.0F,
                235, 250, 255, Math.round(215 * env * addScale));

        // 6 glowing vertical laser shield ribs anchoring dome from ground ring up to crown
        int pillarCount = 6;
        int pillarA = Math.round(170 * env * addScale);
        for (int k = 0; k < pillarCount; k++) {
            float a = (float) (Math.PI * 2.0 * k / pillarCount) - rotBase * 0.9F;
            float c = Mth.cos(a), s = Mth.sin(a);
            float tx = -s * 0.028F, tz = c * 0.028F;
            float xb = c * radius * 1.01F, zb = s * radius * 1.01F;
            float xt = c * radius * 0.72F, zt = s * radius * 0.72F;

            addVc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), xb - tx, 0.04F, zb - tz).color(85, 228, 255, pillarA).endVertex();
            addVc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), xb + tx, 0.04F, zb + tz).color(85, 228, 255, pillarA).endVertex();
            addVc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), xt + tx, height * 0.90F, zt + tz).color(225, 248, 255, Math.round(pillarA * 0.85F)).endVertex();
            addVc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), xt - tx, height * 0.90F, zt - tz).color(225, 248, 255, Math.round(pillarA * 0.85F)).endVertex();
        }
    }

    private static void drawHorizontalRing(
            Matrix4f mat, VertexConsumer vc, float y, float radius, float halfThick, int segs, float rot,
            int r, int g, int b, int a
    ) {
        if (a <= 4 || radius < 0.08F) return;
        float rIn = Math.max(0.03F, radius - halfThick);
        float rOut = radius + halfThick;
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / segs) + rot;
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / segs) + rot;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), c0 * rIn, y, s0 * rIn).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), c0 * rOut, y, s0 * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), c1 * rOut, y, s1 * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), c1 * rIn, y, s1 * rIn).color(r, g, b, a).endVertex();
        }
    }

    private static void emitLine(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, float z0, float x1, float y1, float z1,
            int r, int g, int b, int a
    ) {
        if (a <= 4) return;
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float inv = 1.0F / Math.max(1e-4F, Mth.sqrt(dx * dx + dy * dy + dz * dz));
        float nx = dx * inv, ny = dy * inv, nz = dz * inv;
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0, y0, z0).color(r, g, b, a).normal(nx, ny, nz).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1, y1, z1).color(r, g, b, a).normal(nx, ny, nz).endVertex();
    }
}
