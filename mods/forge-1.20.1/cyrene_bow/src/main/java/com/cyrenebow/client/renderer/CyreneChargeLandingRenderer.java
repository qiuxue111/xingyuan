package com.cyrenebow.client.renderer;

import com.cyrenebow.core.ClientRecollectionState;
import com.cyrenebow.core.CyreneTargetResolver;
import com.cyrenebow.item.CyreneBowOriginItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Live 3D World-Space Ultimate & Charged Landing Indicator for Cyrene's Bow:
 * - Tier 3 Ultimate Ready (【追忆】满值): Renders the celestial rose-gold / iridescent cyan
 *   《诗的「◦」誓约的「∞」》 ground landing sigil, hovering 3D 「∞」 emblem, 8 directional 60m domain markers,
 *   and tall sky-drop starlight guide pillar — shifting to blazing champagne gold once Ultimate draw completes!
 * - Tier 2 / Tier 3 Normal/Enhanced Charge: Renders a crisp, compact crystal-petal impact reticle at the
 *   arrow landing spot so ranged AOE placement is effortless at any distance.
 */
public final class CyreneChargeLandingRenderer {
    private static final int RING_SEGS = 36;
    private static final int INF_SEGS = 40;

    private CyreneChargeLandingRenderer() {
    }

    public static void renderWorldLandingPreview(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        if (!com.cyrenebow.client.CyreneVfxSettings.chargeLanding()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || !player.isAlive()) {
            return;
        }
        if (!com.cyrenebow.client.CyreneClientUltState.isUltCharging() || !ClientRecollectionState.isUltimateReady()) {
            return;
        }
        ItemStack heldStack = player.getMainHandItem();
        if (!(heldStack.getItem() instanceof CyreneBowOriginItem bow) || bow.getTier() < 3) {
            return;
        }

        float partialTicks = event.getPartialTick();
        float drawTicks = com.cyrenebow.client.CyreneClientUltState.getUltChargeTicks(partialTicks);
        if (drawTicks < 1.2F) {
            return;
        }

        CyreneTargetResolver.LandingPreview preview = com.cyrenebow.client.CyreneClientAimHelper.resolveScreenCenterUltimateLanding(mc);
        if (preview == null) {
            preview = CyreneTargetResolver.resolveUltimateLanding(mc.level, player, partialTicks);
        }
        Vec3 camPos = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();

        double dist = player.getEyePosition(partialTicks).distanceTo(preview.groundPos());
        float distScale = 1.0F + Mth.clamp(((float) dist - 16.0F) / 52.0F, 0.0F, 1.35F);

        renderUltimateInfinityBeacon(poseStack, buffer, camPos, preview, bow, drawTicks, distScale);
    }

    private static void renderUltimateInfinityBeacon(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffer,
            Vec3 camPos,
            CyreneTargetResolver.LandingPreview preview,
            CyreneBowOriginItem bow,
            float drawTicks,
            float distScale
    ) {
        float ultTicks = Math.max(1.0F, (float) bow.getUltimateDrawTicks());
        float ramp = Mth.clamp(drawTicks / ultTicks, 0.0F, 1.0F);
        float smooth = ramp * ramp * (3.0F - 2.0F * ramp);
        boolean primed = drawTicks >= ultTicks;
        float pulse = primed ? (0.86F + 0.14F * Mth.sin((drawTicks - ultTicks) * 0.65F)) : 1.0F;
        float alpha = Mth.clamp(drawTicks / 3.0F, 0.0F, 1.0F) * (primed ? 0.96F : 0.80F);

        // Palette transitions from iridescent lavender-cyan -> radiant golden-rose starburst when Ultimate draw is primed!
        int coreR = primed ? 255 : 228;
        int coreG = primed ? 236 : 186;
        int coreB = primed ? 162 : 255;

        int accR = primed ? 255 : 148;
        int accG = primed ? 196 : 236;
        int accB = primed ? 238 : 255;

        Vec3 g = preview.groundPos();
        double gx = g.x - camPos.x;
        double gy = g.y + 0.08 - camPos.y;
        double gz = g.z - camPos.z;

        float innerR = (Mth.lerp(smooth, 3.6F, 2.35F) * pulse) * distScale;
        float outerR = (Mth.lerp(smooth, 6.2F, 5.4F)) * distScale;

        // Pass 1: Soft translucent pastel domain disc on ground
        VertexConsumer trans = buffer.getBuffer(CyreneRenderTypes.TRANSLUCENT_DOMAIN);
        poseStack.pushPose();
        poseStack.translate(gx, gy, gz);
        drawFilledDiscXZ(poseStack.last().pose(), trans, innerR * 0.96F, coreR, coreG, coreB,
                Math.round(alpha * 58.0F), accR, accG, accB, 0);
        poseStack.popPose();
        buffer.endLastBatch();

        // Pass 2: Crisp additive rings, 8-point starburst chevrons, floating 3D ∞ emblem & sky-drop light pillar!
        VertexConsumer add = buffer.getBuffer(CyreneRenderTypes.ADDITIVE_VFX);
        poseStack.pushPose();
        poseStack.translate(gx, gy, gz);

        // 1. Inner contracting target lock ring + Outer domain compass ring
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(drawTicks * (primed ? 5.2F : 3.2F)));
        drawRingXZ(poseStack.last().pose(), add, innerR, 0.22F * distScale, 255, 250, 240, Math.round(alpha * 225.0F));
        drawStarburstTicksXZ(poseStack.last().pose(), add, innerR * 1.05F, innerR * 1.48F, 0.14F * distScale, 4,
                coreR, coreG, coreB, Math.round(alpha * 215.0F));
        poseStack.popPose();

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-drawTicks * 2.1F));
        drawRingXZ(poseStack.last().pose(), add, outerR, 0.18F * distScale, accR, accG, accB, Math.round(alpha * 175.0F));
        // 8 outward compass chevrons hinting at the expansive 60m InfinityNova iridescent domain!
        drawStarburstTicksXZ(poseStack.last().pose(), add, outerR * 1.04F, outerR * 1.30F, 0.12F * distScale, 8,
                coreR, coreG, coreB, Math.round(alpha * 185.0F));
        poseStack.popPose();

        // 2. Floating 3D 「∞」 Oath-of-Infinity emblem hovering over the landing center!
        float infY = (1.65F + 0.18F * Mth.sin(drawTicks * 0.24F)) * distScale;
        poseStack.pushPose();
        poseStack.translate(0.0F, infY, 0.0F);
        poseStack.mulPose(Axis.YP.rotationDegrees(drawTicks * 2.6F));
        drawInfinityRibbon3D(poseStack.last().pose(), add, 1.45F * distScale, 0.14F * distScale,
                coreR, coreG, coreB, accR, accG, accB, Math.round(alpha * 235.0F));
        poseStack.popPose();

        // 3. Tall Sky-Drop Celestial Guide Pillar (+32m high so distant 50~64m landing points are clearly visible over hills!)
        float pillarH = (26.0F + 8.0F * smooth) * Math.min(1.5F, distScale);
        float pillarR = (0.30F + (primed ? 0.12F * pulse : 0.0F)) * distScale;
        drawVerticalPillar(poseStack.last().pose(), add, pillarR, pillarH, coreR, coreG, coreB, Math.round(alpha * (primed ? 185.0F : 130.0F)));
        drawVerticalPillar(poseStack.last().pose(), add, pillarR * 0.42F, pillarH * 0.85F, 255, 255, 250, Math.round(alpha * 220.0F));

        // 4. Descending sky-drop pulse ring sliding down the pillar (previewing the plummeting sky ∞!)
        for (int k = 0; k < 2; k++) {
            float dropPhase = ((drawTicks * 0.045F) + k * 0.5F) % 1.0F;
            float ringY = (1.0F - dropPhase) * (pillarH * 0.55F) + 0.25F;
            float ringR = Mth.lerp(dropPhase, innerR * 0.55F, innerR * 1.02F);
            int ringA = Math.round(alpha * Mth.sin(dropPhase * Mth.PI) * 195.0F);
            if (ringA > 6) {
                poseStack.pushPose();
                poseStack.translate(0.0F, ringY, 0.0F);
                drawRingXZ(poseStack.last().pose(), add, ringR, 0.14F * distScale, coreR, coreG, coreB, ringA);
                poseStack.popPose();
            }
        }

        poseStack.popPose();
        buffer.endLastBatch();
    }

    private static void renderEnhancedStarlightReticle(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffer,
            Vec3 camPos,
            CyreneTargetResolver.LandingPreview preview,
            CyreneBowOriginItem bow,
            float drawTicks,
            float distScale,
            int tier
    ) {
        float pull = Mth.clamp(drawTicks / Math.max(1.0F, (float) bow.getFullDrawTicks()), 0.0F, 1.0F);
        boolean full = pull >= 0.99F;
        float alpha = Mth.clamp(drawTicks / 3.5F, 0.0F, 1.0F) * (full ? 0.72F : 0.48F);

        int r = tier >= 3 ? 196 : 238;
        int g = tier >= 3 ? 236 : 176;
        int b = 255;

        Vec3 gp = preview.groundPos();
        VertexConsumer add = buffer.getBuffer(CyreneRenderTypes.ADDITIVE_VFX);
        poseStack.pushPose();
        poseStack.translate(gp.x - camPos.x, gp.y + 0.07 - camPos.y, gp.z - camPos.z);

        float rad = Mth.lerp(pull, 2.4F, 1.65F) * distScale;
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(drawTicks * 3.0F));
        drawRingXZ(poseStack.last().pose(), add, rad, 0.14F * distScale, r, g, b, Math.round(alpha * 190.0F));
        drawStarburstTicksXZ(poseStack.last().pose(), add, rad * 1.06F, rad * 1.38F, 0.09F * distScale, 4,
                255, 245, 255, Math.round(alpha * 180.0F));
        poseStack.popPose();

        drawVerticalPillar(poseStack.last().pose(), add, 0.14F * distScale, 9.5F * Math.min(1.4F, distScale),
                r, g, b, Math.round(alpha * 120.0F));

        poseStack.popPose();
        buffer.endLastBatch();
    }

    private static void drawFilledDiscXZ(
            Matrix4f m, VertexConsumer vc, float radius,
            int cR, int cG, int cB, int cA,
            int eR, int eG, int eB, int eA
    ) {
        for (int i = 0; i < RING_SEGS; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / RING_SEGS);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / RING_SEGS);
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), 0.0F, 0.0F, 0.0F).color(cR, cG, cB, cA).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), Mth.cos(a0) * radius, 0.0F, Mth.sin(a0) * radius).color(eR, eG, eB, eA).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), Mth.cos(a1) * radius, 0.0F, Mth.sin(a1) * radius).color(eR, eG, eB, eA).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), 0.0F, 0.0F, 0.0F).color(cR, cG, cB, cA).endVertex();
        }
    }

    private static void drawRingXZ(Matrix4f m, VertexConsumer vc, float radius, float halfW, int r, int g, int b, int a) {
        float rIn = Math.max(0.05F, radius - halfW);
        float rOut = radius + halfW;
        for (int i = 0; i < RING_SEGS; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / RING_SEGS);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / RING_SEGS);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);

            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), c0 * radius, 0.0F, s0 * radius).color(255, 255, 252, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), c0 * rOut, 0.0F, s0 * rOut).color(r, g, b, 0).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), c1 * rOut, 0.0F, s1 * rOut).color(r, g, b, 0).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), c1 * radius, 0.0F, s1 * radius).color(255, 255, 252, a).endVertex();

            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), c0 * rIn, 0.0F, s0 * rIn).color(r, g, b, 0).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), c0 * radius, 0.0F, s0 * radius).color(255, 255, 252, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), c1 * radius, 0.0F, s1 * radius).color(255, 255, 252, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), c1 * rIn, 0.0F, s1 * rIn).color(r, g, b, 0).endVertex();
        }
    }

    private static void drawStarburstTicksXZ(
            Matrix4f m, VertexConsumer vc, float r0, float r1, float halfW, int count,
            int r, int g, int b, int a
    ) {
        float rMid = Mth.lerp(0.35F, r0, r1);
        for (int i = 0; i < count; i++) {
            float ang = (float) (Math.PI * 2.0 * i / count);
            float dx = Mth.cos(ang), dz = Mth.sin(ang);
            float px = -dz * halfW, pz = dx * halfW;

            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), dx * r0, 0.01F, dz * r0).color(255, 255, 252, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), dx * rMid + px, 0.01F, dz * rMid + pz).color(r, g, b, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), dx * r1, 0.01F, dz * r1).color(r, g, b, 0).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), dx * rMid - px, 0.01F, dz * rMid - pz).color(r, g, b, a).endVertex();
        }
    }

    private static void drawInfinityRibbon3D(
            Matrix4f m, VertexConsumer vc, float scale, float halfH,
            int r1, int g1, int b1, int r2, int g2, int b2, int a
    ) {
        for (int i = 0; i < INF_SEGS; i++) {
            float t0 = (float) (Math.PI * 2.0 * i / INF_SEGS);
            float t1 = (float) (Math.PI * 2.0 * (i + 1) / INF_SEGS);

            float d0 = 1.0F + Mth.sin(t0) * Mth.sin(t0);
            float x0 = (scale * Mth.cos(t0)) / d0;
            float y0 = (scale * 0.72F * Mth.sin(t0) * Mth.cos(t0)) / d0;
            float z0 = 0.22F * scale * Mth.sin(t0);

            float d1 = 1.0F + Mth.sin(t1) * Mth.sin(t1);
            float x1 = (scale * Mth.cos(t1)) / d1;
            float y1 = (scale * 0.72F * Mth.sin(t1) * Mth.cos(t1)) / d1;
            float z1 = 0.22F * scale * Mth.sin(t1);

            float blend = 0.5F + 0.5F * Mth.sin(t0);
            int cr = Math.round(Mth.lerp(blend, r1, r2));
            int cg = Math.round(Mth.lerp(blend, g1, g2));
            int cb = Math.round(Mth.lerp(blend, b1, b2));

            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), x0, y0 - halfH, z0).color(cr, cg, cb, a / 3).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), x0, y0 + halfH, z0).color(255, 252, 246, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), x1, y1 + halfH, z1).color(255, 252, 246, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), x1, y1 - halfH, z1).color(cr, cg, cb, a / 3).endVertex();
        }
    }

    private static void drawVerticalPillar(Matrix4f m, VertexConsumer vc, float radius, float height, int r, int g, int b, int a) {
        int sides = 10;
        for (int i = 0; i < sides; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / sides);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / sides);
            float x0 = Mth.cos(a0) * radius, z0 = Mth.sin(a0) * radius;
            float x1 = Mth.cos(a1) * radius, z1 = Mth.sin(a1) * radius;

            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), x0, 0.0F, z0).color(r, g, b, a).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), x0 * 0.45F, height, z0 * 0.45F).color(r, g, b, 0).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), x1 * 0.45F, height, z1 * 0.45F).color(r, g, b, 0).endVertex();
            vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(m), x1, 0.0F, z1).color(r, g, b, a).endVertex();
        }
    }
}
