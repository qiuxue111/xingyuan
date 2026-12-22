package com.arisgear.client.renderer;

import com.arisgear.ArisGearMod;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * 100% Iris + Sodium + ImmediatelyFast + Vanilla safe High-Contrast 4-Color World-Collapse Post Pass
 * for Tier 3 Ultimate 『光！啊！』 (ZERO Mixins, ZERO screen warping, ZERO HUD interference!).
 *
 * Runs strictly in RenderGuiEvent.Pre (AFTER Iris final.fsh & Vanilla level rendering, BEFORE HUD/hotbar):
 * 1. Blits the finished 3D world from mainRenderTarget into sceneCopyTarget.
 * 2. Runs aris_gear:aris_world_contrast across 100% of the 3D scene so EVERY terrain block (including the grass
 *    underneath our hex conduits!) and the daytime sky collapse cleanly into ONLY 4 stark anime impact colors
 *    (abyssal ink-black, deep midnight navy, electric cobalt, pure white) + crisp Sobel outlines — ZERO cutout holes!
 * 3. Composites full-color pure blue-white Hexagonal Circuit Conduits AND the full 6-Shell Colossal Volumetric
 *    Hyper-Beam + Plasma Mantle + Blast Curtains + Racing Rings + Twin Helixes directly on top of mainRenderTarget
 *    using the exact sub-pixel camera matrices captured in Stage.AFTER_PARTICLES (ZERO Iris fog washout!).
 */
public final class ArisWorldContrastPostEffect {
    private static ShaderInstance contrastShader = null;
    private static TextureTarget sceneCopyTarget = null;
    private static boolean loggedError = false;

    private ArisWorldContrastPostEffect() {
    }

    public static void onRegisterShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(
                    new ShaderInstance(
                            event.getResourceProvider(),
                            ArisGearMod.id("aris_world_contrast"),
                            DefaultVertexFormat.POSITION
                    ),
                    shader -> {
                        contrastShader = shader;
                        loggedError = false;
                    }
            );
        } catch (Throwable t) {
            contrastShader = null;
            ArisGearMod.LOGGER.error("Failed to register aris_world_contrast core shader; falling back to basic eclipse wash.", t);
        }
    }

    public static boolean isReady() {
        return contrastShader != null;
    }

    public static void clearBuffers() {
        if (sceneCopyTarget != null) {
            sceneCopyTarget.destroyBuffers();
            sceneCopyTarget = null;
        }
    }

    private static boolean ensureTargets(int width, int height) {
        if (width <= 0 || height <= 0) {
            return false;
        }
        if (sceneCopyTarget == null) {
            sceneCopyTarget = new TextureTarget(width, height, false, Minecraft.ON_OSX);
            sceneCopyTarget.setFilterMode(GL11.GL_NEAREST);
        } else if (sceneCopyTarget.width != width || sceneCopyTarget.height != height) {
            sceneCopyTarget.resize(width, height, Minecraft.ON_OSX);
            sceneCopyTarget.setFilterMode(GL11.GL_NEAREST);
        }
        return true;
    }

    /**
     * Executes the 4-color full-world collapse pass + full-color hex-conduit & colossal laser overlay directly
     * before HUD rendering.
     * @return true if rendered successfully via GLSL shader; false if caller should fall back to simple wash.
     */
    public static boolean renderIfActive(Minecraft mc, GuiGraphics guiGraphics, float strength, float ageTicks) {
        ShaderInstance shader = contrastShader;
        if (shader == null || mc == null || strength <= 0.015F) {
            return false;
        }
        RenderTarget mainTarget = mc.getMainRenderTarget();
        if (mainTarget == null) {
            return false;
        }
        int w = mainTarget.width;
        int h = mainTarget.height;
        if (!ensureTargets(w, h)) {
            return false;
        }

        // Flush any queued ImmediatelyFast / GuiGraphics draws before touching framebuffer bindings!
        if (guiGraphics != null) {
            guiGraphics.flush();
        }

        Matrix4f prevProj = new Matrix4f(RenderSystem.getProjectionMatrix());
        VertexSorting prevSorting = RenderSystem.getVertexSorting();
        float prevFogStart = RenderSystem.getShaderFogStart();
        float prevFogEnd = RenderSystem.getShaderFogEnd();

        try {
            // 1. Snapshot the finished 3D world (Iris final.fsh OR Vanilla/Sodium) into sceneCopyTarget
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainTarget.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, sceneCopyTarget.frameBufferId);
            GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, 0);

            // 2. Collapse 100% of the 3D scene into stark 4-color high contrast + blue-white contours (ZERO cutout holes!)
            mainTarget.bindWrite(true);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

            float intensity = Mth.clamp(strength, 0.0F, 1.0F);
            shader.setSampler("DiffuseSampler", sceneCopyTarget);
            var uIntensity = shader.getUniform("Intensity");
            if (uIntensity != null) uIntensity.set(intensity);
            var uTexel = shader.getUniform("TexelSize");
            if (uTexel != null) uTexel.set(1.0F / w, 1.0F / h);

            RenderSystem.setShader(() -> shader);
            Tesselator tess = Tesselator.getInstance();
            BufferBuilder quadBb = tess.getBuilder();
            quadBb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            quadBb.vertex(0.0F, 0.0F, 0.0F).endVertex();
            quadBb.vertex(1.0F, 0.0F, 0.0F).endVertex();
            quadBb.vertex(1.0F, 1.0F, 0.0F).endVertex();
            quadBb.vertex(0.0F, 1.0F, 0.0F).endVertex();
            BufferUploader.drawWithShader(quadBb.end());

            // 3. Composite crisp full-color Hexagonal Circuit Conduits & full 6-Shell Colossal Hyper-Beam directly
            //    on top of the collapsed dark world (zero fog washout, transparent hex centers reveal dark collapsed ground!)
            if (ArisUltimateTrailRenderer.hasFreshPostOverlaySnapshot()) {
                Matrix4f snapProj = ArisUltimateTrailRenderer.getSnapshotProjMatrix();
                Matrix4f snapMv = ArisUltimateTrailRenderer.getSnapshotModelViewMatrix();

                RenderSystem.setProjectionMatrix(snapProj, VertexSorting.DISTANCE_TO_ORIGIN);
                // Forge/MC 1.20.1: RenderSystem.getModelViewStack() returns a PoseStack (not 1.21's Matrix4fStack).
                PoseStack mvStack = RenderSystem.getModelViewStack();
                mvStack.pushPose();
                try {
                    mvStack.last().pose().identity();
                    mvStack.mulPoseMatrix(snapMv);
                    RenderSystem.applyModelViewMatrix();

                    FogRenderer.setupNoFog();
                    RenderSystem.disableDepthTest();
                    RenderSystem.depthMask(false);
                    RenderSystem.disableCull();
                    RenderSystem.enableBlend();
                    RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

                    ArisUltimateTrailRenderer.renderPostCollapseOverlays(mc);
                } finally {
                    mvStack.popPose();
                    RenderSystem.applyModelViewMatrix();
                    RenderSystem.setProjectionMatrix(prevProj, prevSorting);
                }
            }

            return true;
        } catch (Throwable t) {
            if (!loggedError) {
                loggedError = true;
                ArisGearMod.LOGGER.error("Error executing aris_world_contrast pass; reverting safely for this frame.", t);
            }
            return false;
        } finally {
            // Strictly restore ALL GL / Blaze3D state so HUD, hotbar, crosshair & text render 100% cleanly!
            RenderSystem.setProjectionMatrix(prevProj, prevSorting);
            RenderSystem.setShaderFogStart(prevFogStart);
            RenderSystem.setShaderFogEnd(prevFogEnd);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            mainTarget.bindWrite(true);
        }
    }
}
