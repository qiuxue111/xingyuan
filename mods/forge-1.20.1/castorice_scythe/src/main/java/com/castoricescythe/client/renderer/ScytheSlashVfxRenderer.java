package com.castoricescythe.client.renderer;

import com.castoricescythe.entity.ScytheSlashVfxEntity;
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
 * Volumetric 3D Geometric 2-Hit Normal Attack VFX Renderer (restored clean v2.2.0 shader style!):
 * - Beat 1 (STYLE_HORIZONTAL_SWEEP): Clean volumetric jagged pitch-black & neon-magenta horizontal space-tear arc
 *   + 6 fractured dark spatial slivers sweeping right-to-left directly in front of the player.
 * - Beat 2 (STYLE_MOON_VORTEX):      Single sleek 4-talon 3D Spectral Dragon Claw Slash (冥龙爪痕) carving diagonally
 *   upper-right to lower-left across space in front of the player (obsidian tear cores + blazing magenta-white & cyan claw edges!).
 */
public class ScytheSlashVfxRenderer extends EntityRenderer<ScytheSlashVfxEntity> {
    private static final int ARC_SEGS = 32;
    private static final int CLAW_SEGS = 24;

    public ScytheSlashVfxRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
    }

    @Override
    public void render(
            ScytheSlashVfxEntity entity, float yaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        float age = entity.tickCount + partialTicks;
        float life = Math.max(8.0F, entity.getLifetime());
        float progress = Mth.clamp(age / life, 0.0F, 1.0F);
        float openEnv = Mth.clamp(age / 1.4F, 0.0F, 1.0F);
        float fade = openEnv * (1.0F - progress * progress);
        if (fade <= 0.02F) {
            return;
        }

        int style = entity.getStyle();
        float scale = entity.getScale();

        poseStack.pushPose();
        // MC player yaw: 0=+Z, 90=-X -> Axis.YP.rotationDegrees(-yRot) aligns local +Z cleanly to player FORWARD!
        poseStack.mulPose(Axis.YP.rotationDegrees(-entity.getYRot()));
        poseStack.mulPose(Axis.XP.rotationDegrees(Mth.clamp(entity.getXRot() * 0.55F, -38.0F, 38.0F)));
        poseStack.scale(scale, scale, scale);

        VertexConsumer voidCore = buffer.getBuffer(CastoriceRenderTypes.VOID_TEAR_CORE);
        VertexConsumer add = buffer.getBuffer(CastoriceRenderTypes.ADDITIVE_VOID);

        if (style == ScytheSlashVfxEntity.STYLE_HORIZONTAL_SWEEP) {
            // Beat 1: Restored sleek volumetric horizontal jagged space-tear arc sweeping IN FRONT of player!
            float sweepHead = Mth.clamp(progress * 2.6F, 0.0F, 1.0F);
            float startDeg = -96.0F;
            float endDeg = Mth.lerp(sweepHead, -50.0F, 96.0F);

            // Exact -8° right-high -> left-low match to 1P Beat 1 (planeRoll = -82°) + gentle 10° pitch peek for rich 1P readability!
            poseStack.mulPose(Axis.ZP.rotationDegrees(-8.0F));
            poseStack.mulPose(Axis.XP.rotationDegrees(10.0F));
            poseStack.translate(0.0, 0.0, -1.65);
            Matrix4f m = poseStack.last().pose();

            // Layer 1: Jagged pitch-black obsidian spatial tear core
            drawJaggedHorizontalTear(m, voidCore, startDeg, endDeg, 3.65F, 2.05F, 0.0F,
                    5, 1, 14, Math.round(fade * 246.0F), 22, 4, 52, Math.round(fade * 225.0F), 0.24F);
            // Layer 2: Blazing neon magenta-white outer cutting edge + inner violet rim
            drawJaggedHorizontalTear(m, add, startDeg - 3.0F, endDeg + 3.0F, 3.92F, 3.22F, 0.03F,
                    255, 80, 255, Math.round(fade * 245.0F), 255, 242, 255, Math.round(fade * 255.0F), 0.14F);
            drawJaggedHorizontalTear(m, add, startDeg, endDeg, 2.35F, 1.85F, 0.02F,
                    155, 42, 255, Math.round(fade * 195.0F), 240, 102, 255, Math.round(fade * 210.0F), 0.18F);

            // Layer 3: 6 fractured space-shard slivers peeling off along the forward arc
            for (int i = 0; i < 6; i++) {
                float u = (i + 0.5F) / 6.0F;
                float a = (float) Math.toRadians(Mth.lerp(u, startDeg + 15.0F, endDeg - 15.0F));
                float r = 3.55F + progress * 0.85F + (i % 2) * 0.35F;
                float sx = Mth.sin(a) * r;
                float sz = Mth.cos(a) * r;
                float sy = ((i % 2 == 0) ? 0.28F : -0.22F) * (0.4F + progress);
                voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), sx, sy + 0.14F, sz).color(8, 2, 20, Math.round(fade * 240.0F)).endVertex();
                voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), sx + 0.36F, sy, sz + 0.12F).color(8, 2, 20, Math.round(fade * 220.0F)).endVertex();
                voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), sx, sy - 0.12F, sz - 0.18F).color(48, 12, 92, Math.round(fade * 210.0F)).endVertex();
                voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), sx - 0.32F, sy, sz + 0.16F).color(8, 2, 20, Math.round(fade * 220.0F)).endVertex();
            }
        } else {
            // Beat 2: Clean, fierce single 4-Talon 3D Spectral Dragon Claw Slash (冥龙爪痕) carving diagonally upper-right -> lower-left!
            float ripHead = Mth.clamp(age / 3.2F, 0.0F, 1.0F);
            ripHead = 1.0F - (1.0F - ripHead) * (1.0F - ripHead);
            float expand = 0.92F + 0.16F * progress;

            // In MC -yRot space (-X = screen right, +X = screen left), Rz(+32°) aligns TOP-RIGHT -> BOTTOM-LEFT (`/`)
            // matching 1P Beat 2 (planeRoll = -32°) 100% parallel!
            poseStack.pushPose();
            poseStack.translate(0.0, 0.15, 0.55);
            poseStack.mulPose(Axis.ZP.rotationDegrees(32.0F));
            poseStack.scale(expand, expand, expand);
            Matrix4f cm = poseStack.last().pose();

            // 4 curved dragon talons arranged in a natural predatory paw rake (center 2 longest, outer 2 tighter)
            float[] latOffsets = { -0.96F, -0.32F, +0.32F, +0.94F };
            float[] halfLens   = {  1.65F,  2.22F,  2.14F,  1.52F };
            float[] archBows   = {  0.34F,  0.44F,  0.42F,  0.30F };
            float[] maxWidths  = {  0.095F, 0.140F, 0.132F, 0.088F };
            float[] yShifts    = {  0.16F,  0.00F, -0.08F, -0.22F };
            float[] stagger    = {  0.00F,  0.06F,  0.12F,  0.18F };

            for (int c = 0; c < 4; c++) {
                float clawHead = Mth.clamp((ripHead - stagger[c]) / (1.0F - stagger[c]), 0.0F, 1.0F);
                if (clawHead <= 0.04F) {
                    continue;
                }
                drawDragonClawGash(
                        cm, voidCore, add,
                        latOffsets[c], halfLens[c], archBows[c], maxWidths[c], yShifts[c],
                        clawHead, fade
                );
            }
            poseStack.popPose();
        }

        poseStack.popPose();
    }

    /**
     * Renders one sleek 3D curved dragon-claw gash arching gently in Z with:
     * - Pitch-black obsidian inner tear core (VOID_TEAR_CORE)
     * - Blazing neon magenta-white glowing razor core + soft violet-cyan outer aura (ADDITIVE_VOID)
     */
    private static void drawDragonClawGash(
            Matrix4f m, VertexConsumer voidCore, VertexConsumer add,
            float offX, float halfLen, float archBow, float maxW, float yShift,
            float ripHead, float fade
    ) {
        int activeSegs = Math.max(2, Math.round(CLAW_SEGS * ripHead));
        int coreA = Math.round(fade * 246.0F);
        int hotA = Math.round(fade * 255.0F);
        int auraA = Math.round(fade * 195.0F);

        for (int i = 0; i < activeSegs; i++) {
            float u0 = i / (float) CLAW_SEGS;
            float u1 = Math.min(ripHead, (i + 1) / (float) CLAW_SEGS);
            if (u1 <= u0) {
                continue;
            }
            // Envelope: sharp needle points at top (u=0) & bottom (u=1), bold talon tear through the middle!
            float t0 = Mth.sin(u0 * Mth.PI);
            float t1 = Mth.sin(u1 * Mth.PI);
            float tipTaper1 = (i == activeSegs - 1 && ripHead < 0.99F) ? 0.15F : t1;

            float y0 = (1.0F - 2.0F * u0) * halfLen + yShift;
            float y1 = (1.0F - 2.0F * u1) * halfLen + yShift;
            float x0 = offX - archBow * t0 * t0;
            float x1 = offX - archBow * tipTaper1 * tipTaper1;
            // Subtle 3D arc bowing gently toward the viewer (negative Z) like a curved dragon claw swipe!
            float z0 = -0.52F * t0;
            float z1 = -0.52F * tipTaper1;

            float wCore0 = maxW * 0.56F * t0;
            float wCore1 = maxW * 0.56F * tipTaper1;
            float wHot0 = maxW * 1.15F * t0;
            float wHot1 = maxW * 1.15F * tipTaper1;
            float wAura0 = maxW * 2.35F * t0;
            float wAura1 = maxW * 2.35F * tipTaper1;

            // 1. Pitch-black dark-violet spatial claw tear core (VOID_TEAR_CORE)
            int cA0 = Math.round(coreA * t0);
            int cA1 = Math.round(coreA * tipTaper1);
            voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0 - wCore0, y0, z0).color(10, 2, 24, cA0).endVertex();
            voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0 + wCore0, y0, z0).color(10, 2, 24, cA0).endVertex();
            voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1 + wCore1, y1, z1).color(24, 5, 56, cA1).endVertex();
            voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1 - wCore1, y1, z1).color(24, 5, 56, cA1).endVertex();

            // 2. Razor-bright white-magenta twin glowing claw edges hugging left & right of the black core
            int hA0 = Math.round(hotA * t0);
            int hA1 = Math.round(hotA * tipTaper1);
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0 - wHot0, y0, z0 - 0.015F).color(255, 76, 255, 0).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0 - wCore0 * 0.85F, y0, z0 - 0.015F).color(255, 244, 255, hA0).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1 - wCore1 * 0.85F, y1, z1 - 0.015F).color(255, 244, 255, hA1).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1 - wHot1, y1, z1 - 0.015F).color(255, 76, 255, 0).endVertex();

            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0 + wCore0 * 0.85F, y0, z0 - 0.015F).color(255, 244, 255, hA0).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0 + wHot0, y0, z0 - 0.015F).color(255, 76, 255, 0).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1 + wHot1, y1, z1 - 0.015F).color(255, 76, 255, 0).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1 + wCore1 * 0.85F, y1, z1 - 0.015F).color(255, 244, 255, hA1).endVertex();

            // 3. Soft neon magenta -> electric cyan-violet outer volumetric claw aura
            int aA0 = Math.round(auraA * t0);
            int aA1 = Math.round(auraA * tipTaper1);
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0 - wAura0, y0, z0 + 0.015F).color(72, 190, 255, 0).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0, y0, z0 + 0.015F).color(235, 78, 255, aA0).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1, y1, z1 + 0.015F).color(235, 78, 255, aA1).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1 - wAura1, y1, z1 + 0.015F).color(72, 190, 255, 0).endVertex();

            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0, y0, z0 + 0.015F).color(235, 78, 255, aA0).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0 + wAura0, y0, z0 + 0.015F).color(156, 48, 255, 0).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1 + wAura1, y1, z1 + 0.015F).color(156, 48, 255, 0).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1, y1, z1 + 0.015F).color(235, 78, 255, aA1).endVertex();
        }
    }

    private static float jag(int i, float amp) {
        return (((i * 7) % 5) - 2) * 0.5F * amp;
    }

    private static void drawJaggedHorizontalTear(
            Matrix4f m, VertexConsumer vc, float startDeg, float endDeg,
            float rOut, float rIn, float yOff,
            int r0, int g0, int b0, int a0, int r1, int g1, int b1, int a1, float jagAmp
    ) {
        for (int i = 0; i < ARC_SEGS; i++) {
            float t0 = i / (float) ARC_SEGS;
            float t1 = (i + 1) / (float) ARC_SEGS;
            float aRad0 = (float) Math.toRadians(Mth.lerp(t0, startDeg, endDeg));
            float aRad1 = (float) Math.toRadians(Mth.lerp(t1, startDeg, endDeg));
            float env0 = Mth.sin(t0 * Mth.PI);
            float env1 = Mth.sin(t1 * Mth.PI);

            float ro0 = rOut + jag(i, jagAmp) * env0;
            float ro1 = rOut + jag(i + 1, jagAmp) * env1;
            float ri0 = Mth.lerp(env0, rOut, rIn) - jag(i + 2, jagAmp * 0.8F) * env0;
            float ri1 = Mth.lerp(env1, rOut, rIn) - jag(i + 3, jagAmp * 0.8F) * env1;

            float c0 = Mth.sin(aRad0), s0 = Mth.cos(aRad0);
            float c1 = Mth.sin(aRad1), s1 = Mth.cos(aRad1);

            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c0 * ro0, yOff, s0 * ro0).color(r1, g1, b1, Math.round(a1 * env0)).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c0 * ri0, yOff, s0 * ri0).color(r0, g0, b0, Math.round(a0 * env0)).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c1 * ri1, yOff, s1 * ri1).color(r0, g0, b0, Math.round(a0 * env1)).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c1 * ro1, yOff, s1 * ro1).color(r1, g1, b1, Math.round(a1 * env1)).endVertex();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(ScytheSlashVfxEntity entity) {
        return new ResourceLocation("minecraft", "textures/misc/white.png");
    }
}
