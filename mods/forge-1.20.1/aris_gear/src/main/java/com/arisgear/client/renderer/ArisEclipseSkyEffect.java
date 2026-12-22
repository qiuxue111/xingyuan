package com.arisgear.client.renderer;

import com.arisgear.client.ArisUltimateClientTrails;
import com.arisgear.client.ArisVfxSettings;
import com.arisgear.entity.ArisLaserBeamEntity;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.joml.Matrix4f;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Iris + Sodium + ImmediatelyFast safe World-Darkening Eclipse Controller for Tier 3 Ultimate 『光！啊！』:
 * 1. ViewportEvent.ComputeFogColor: plunges world fog & horizon into deep cosmic indigo-black.
 * 2. ViewportEvent.RenderFog: gently tightens eclipse atmosphere without clipping distant aerial vistas.
 * 3. Vanilla/Sodium Stage.AFTER_SKY: renders a 100% closed full-sphere (360°×180°, r=24m) zero-fog dark
 *    eclipse sky using PositionColor directly (never half-clipped, never fog-faded, never batch-deferred!).
 * 4. Iris Shaderpack Active (ComplementaryReimagined / BSL / Photon): skips Stage.AFTER_SKY so Iris's
 *    gbuffers_basic DoLighting cannot blow the dome out to milky white or slice half the sky; instead applies
 *    a seamless full-screen cosmic indigo eclipse wash in RenderGuiEvent.Pre (behind hotbar/crosshair/HUD!).
 * 5. ViewportEvent.ComputeCameraAngles: crisp damped heavy-cannon recoil tremor.
 * 6. RenderGuiEvent.Post: 0.35s anime release impact frame (48 radial speedlines + glitch bars + vignette).
 */
public final class ArisEclipseSkyEffect {
    private static boolean irisProbeDone = false;
    private static Object irisApiInstance = null;
    private static Method irisIsShaderPackInUse = null;

    private ArisEclipseSkyEffect() {
    }

    /** Zero-hard-dependency reflection probe for whether an Iris shaderpack (e.g. ComplementaryReimagined) is active. */
    private static boolean isIrisShaderPackActive() {
        if (!irisProbeDone) {
            irisProbeDone = true;
            try {
                Class<?> apiCls = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                Method getInst = apiCls.getMethod("getInstance");
                irisApiInstance = getInst.invoke(null);
                if (irisApiInstance != null) {
                    irisIsShaderPackInUse = apiCls.getMethod("isShaderPackInUse");
                }
            } catch (Throwable ignored) {
                irisApiInstance = null;
                irisIsShaderPackInUse = null;
            }
        }
        if (irisApiInstance == null || irisIsShaderPackInUse == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(irisIsShaderPackInUse.invoke(irisApiInstance));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private record EclipseSample(float age, float strength, float shake) {
    }

    private static EclipseSample sampleActive(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.gameRenderer == null) {
            return null;
        }
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        float bestStrength = 0.0F;
        float bestShake = 0.0F;
        float bestAge = 0.0F;

        // 1. Sample from active 1,000m Ultimate refracting beam trails (v1.5.0 primary path!)
        float dynamicDist = ArisUltimateTrailRenderer.getDynamicRenderDistance(mc);
        ArisUltimateClientTrails.EclipseReading trailReading = ArisUltimateClientTrails.sampleEclipse(
                cam, dynamicDist, mc.level.getGameTime(), partialTicks
        );
        if (trailReading != null) {
            bestStrength = trailReading.strength();
            bestShake = trailReading.shake();
            bestAge = trailReading.age();
        }

        // 2. Also support legacy entity-based MODE_ULTIMATE beams if any exist
        List<ArisLaserBeamEntity> beams = mc.level.getEntitiesOfClass(
                ArisLaserBeamEntity.class, AABB.ofSize(cam, 280.0, 220.0, 280.0));
        for (ArisLaserBeamEntity b : beams) {
            if (b.getMode() != ArisLaserBeamEntity.MODE_ULTIMATE) {
                continue;
            }
            float dist = (float) Math.sqrt(Math.min(b.getStartPos().distanceToSqr(cam), b.getEndPos().distanceToSqr(cam)));
            float distFalloff = 1.0F - Mth.clamp((dist - 75.0F) / 110.0F, 0.0F, 1.0F);
            if (distFalloff <= 0.02F) continue;

            float life = Math.max(20.0F, b.getLifetime());
            float age = b.tickCount + partialTicks;
            float fadeIn = Mth.clamp(age / 5.0F, 0.0F, 1.0F);
            float fadeOut = age < (life - 24.0F)
                    ? 1.0F
                    : Mth.clamp(1.0F - (age - (life - 24.0F)) / 24.0F, 0.0F, 1.0F);
            float strength = fadeIn * fadeOut * fadeOut * distFalloff;

            float shake = 0.0F;
            if (age <= 22.0F) {
                float dt = age / 22.0F;
                shake = (1.0F - dt) * (1.0F - dt) * distFalloff;
            }
            if (strength > bestStrength) {
                bestStrength = strength;
                bestAge = age;
            }
            bestShake = Math.max(bestShake, shake);
        }

        return bestStrength > 0.015F ? new EclipseSample(bestAge, bestStrength, bestShake) : null;
    }

    public static float getUltimateFovPulse() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return 0.0F;
        float partial = mc.getFrameTime();
        EclipseSample s = sampleActive(partial);
        if (s == null || s.age > 16.0F) return 0.0F;
        if (s.age < 1.6F) {
            // Snappy 0.08s inhale compression right at ignition!
            float u = s.age / 1.6F;
            return -0.07F * Mth.sin(u * Mth.PI) * s.strength;
        }
        float u = Mth.clamp((s.age - 1.6F) / 14.4F, 0.0F, 1.0F);
        float decay = (1.0F - u) * (1.0F - u);
        return 0.085F * decay * s.strength;
    }

    /**
     * Crisp ON/OFF Rendering-Effect Flicker ("渲染效果处于开启和未开启的闪烁", NOT a white screen flash!):
     * Drives the 4-color outside-world collapse shader, fog darkening, & vignette in 100% lockstep so the
     * surrounding world visibly cuts in and out between collapsed 4-color mode (ON = 1.0) and normal reality (OFF = 0.0):
     * - Ignition (0..8.5t): crisp ON -> OFF -> ON -> OFF -> ON lock-in
     * - Sustained blast: stays ON with brief 1.5–1.8 tick electrical dropouts to OFF (single & double-beat cutouts!)
     * - Shutdown tail (baseStrength <= 0.72): crisp ON/OFF sputter before restoring normal world cleanly.
     */
    private static float computeRenderFlickerStrength(float ageTicks, float baseStrength) {
        if (!ArisVfxSettings.worldContrast() || baseStrength <= 0.02F) {
            return 0.0F;
        }
        if (!ArisVfxSettings.renderFlicker()) {
            return Mth.clamp(baseStrength, 0.0F, 1.0F);
        }
        float safeAge = Math.max(0.0F, ageTicks);

        // 1. Ignition electrical cut-in (ON -> OFF -> ON -> OFF -> solid ON)
        if (safeAge < 8.5F) {
            if ((safeAge >= 1.8F && safeAge < 3.1F) || (safeAge >= 5.2F && safeAge < 6.4F)) {
                return 0.0F; // Crisp OFF frame (raw real world!)
            }
            return 1.0F; // Crisp ON frame (full 4-color world collapse!)
        }

        // 2. Shutdown electrical sputter as laser ends
        if (baseStrength < 0.72F) {
            float duty = Mth.clamp(baseStrength / 0.72F, 0.0F, 1.0F);
            float phase = (safeAge * 0.42F) % 1.0F;
            return phase < duty ? Mth.clamp(baseStrength * 1.45F, 0.0F, 1.0F) : 0.0F;
        }

        // 3. Sustained blast intermittent rendering-effect ON/OFF dropouts (~every 0.85s, alternating single & double cutout!)
        float cycleLen = 17.0F;
        int cycIdx = Mth.floor((safeAge - 8.5F) / cycleLen);
        float pos = (safeAge - 8.5F) - cycIdx * cycleLen;
        if (pos < 1.8F) {
            return 0.0F; // Crisp OFF dropout (~0.09s showing untouched normal world!)
        }
        if ((cycIdx & 1) == 1 && pos >= 3.3F && pos < 4.7F) {
            return 0.0F; // Double-cutout electrical flicker (ON -> OFF -> ON -> OFF -> ON!)
        }
        return Mth.clamp(baseStrength, 0.0F, 1.0F);
    }

    public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
        EclipseSample s = sampleActive((float) event.getPartialTick());
        if (s == null) return;
        float eff = computeRenderFlickerStrength(s.age, s.strength);
        if (eff <= 0.015F) return;
        float blend = Mth.clamp(eff * 0.95F, 0.0F, 0.96F);
        // Deep cosmic obsidian-indigo horizon fog in lockstep with 4-color collapse ON/OFF state!
        event.setRed(Mth.lerp(blend, event.getRed(), 0.016F));
        event.setGreen(Mth.lerp(blend, event.getGreen(), 0.038F));
        event.setBlue(Mth.lerp(blend, event.getBlue(), 0.120F));
    }

    public static void onRenderFog(ViewportEvent.RenderFog event) {
        EclipseSample s = sampleActive((float) event.getPartialTick());
        if (s == null) return;
        float eff = computeRenderFlickerStrength(s.age, s.strength);
        if (eff <= 0.015F) return;
        event.scaleFarPlaneDistance(Mth.lerp(eff, 1.0F, 0.78F));
        event.scaleNearPlaneDistance(Mth.lerp(eff, 1.0F, 0.48F));
        event.setCanceled(true);
    }

    public static void onRenderSkyDome(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) {
            return;
        }
        if (!ArisVfxSettings.worldContrast()) {
            return;
        }
        // When our 4-color high-contrast world collapse shader is active (both Iris AND Vanilla/Sodium!),
        // skip the flat opaque 3D sky sphere so real clouds & sky remain intact for stark anime silhouette crushing!
        if (isIrisShaderPackActive() || ArisWorldContrastPostEffect.isReady()) {
            return;
        }
        float partial = event.getPartialTick();
        EclipseSample s = sampleActive(partial);
        if (s == null || s.strength <= 0.015F) {
            return;
        }

        // 100% CLOSED FULL SPHERE (360° × 180°, compact r = 24m with NO_DEPTH_TEST & ZERO FOG!)
        // - Cannot be clipped by far-plane or FogEnd at ANY render distance (even 2 chunks!)
        // - Cannot show an open bottom seam when looking steeply downward from the aerial cinematic camera!
        // - Drawn directly with GameRenderer::getPositionColorShader (zero fog fade, zero BatchableBufferSource deferral!)
        float prevFogStart = RenderSystem.getShaderFogStart();
        float prevFogEnd = RenderSystem.getShaderFogEnd();
        // Forge 1.20.1: at AFTER_SKY the stage PoseStack top already carries the camera view rotation
        // (there is no RenderLevelStageEvent#getModelViewMatrix in 1.20.1), and RenderSystem's modelview
        // stack is a PoseStack rather than 1.21's Matrix4fStack.
        Matrix4f stageMv = event.getPoseStack() != null
                ? new Matrix4f(event.getPoseStack().last().pose())
                : new Matrix4f();
        PoseStack mvStack = RenderSystem.getModelViewStack();
        mvStack.pushPose();
        mvStack.last().pose().identity();
        mvStack.mulPoseMatrix(stageMv);
        RenderSystem.applyModelViewMatrix();

        FogRenderer.setupNoFog();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        // 6 elevation latitudes covering the ENTIRE closed sphere from nadir (-90°) to zenith (+90°):
        //   latDeg: -90 (nadir), -32 (lower skirt), -6 (low horizon), +12 (upper horizon), +46 (mid sky), +90 (zenith)
        float rSphere = 24.0F;
        float[] latDeg = {-90.0F, -32.0F, -6.0F, 12.0F, 46.0F, 90.0F};
        int[] rCol = {14, 24, 30, 22, 12, 4};
        int[] gCol = {22, 42, 58, 40, 10, 3};
        int[] bCol = {62, 108, 138, 104, 48, 18};
        float[] aMul = {215.0F, 210.0F, 206.0F, 218.0F, 232.0F, 246.0F};

        int segs = 32;
        Tesselator tess = Tesselator.getInstance();
        BufferBuilder bb = tess.getBuilder();
        bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int band = 0; band < latDeg.length - 1; band++) {
            float p0 = latDeg[band] * Mth.DEG_TO_RAD;
            float p1 = latDeg[band + 1] * Mth.DEG_TO_RAD;
            float y0 = Mth.sin(p0) * rSphere;
            float r0 = Mth.cos(p0) * rSphere;
            float y1 = Mth.sin(p1) * rSphere;
            float r1 = Mth.cos(p1) * rSphere;

            int a0Byte = Mth.clamp(Math.round(s.strength * aMul[band]), 0, 255);
            int a1Byte = Mth.clamp(Math.round(s.strength * aMul[band + 1]), 0, 255);
            int cr0 = rCol[band], cg0 = gCol[band], cb0 = bCol[band];
            int cr1 = rCol[band + 1], cg1 = gCol[band + 1], cb1 = bCol[band + 1];

            for (int i = 0; i < segs; i++) {
                float th0 = (float) (Math.PI * 2.0 * i / segs);
                float th1 = (float) (Math.PI * 2.0 * (i + 1) / segs);
                float c0 = Mth.cos(th0), s0 = Mth.sin(th0);
                float c1 = Mth.cos(th1), s1 = Mth.sin(th1);

                bb.vertex(c0 * r0, y0, s0 * r0).color(cr0, cg0, cb0, a0Byte).endVertex();
                bb.vertex(c0 * r1, y1, s0 * r1).color(cr1, cg1, cb1, a1Byte).endVertex();
                bb.vertex(c1 * r1, y1, s1 * r1).color(cr1, cg1, cb1, a1Byte).endVertex();
                bb.vertex(c1 * r0, y0, s1 * r0).color(cr0, cg0, cb0, a0Byte).endVertex();
            }
        }
        BufferUploader.drawWithShader(bb.end());

        RenderSystem.enableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.setShaderFogStart(prevFogStart);
        RenderSystem.setShaderFogEnd(prevFogEnd);

        mvStack.popPose();
        RenderSystem.applyModelViewMatrix();
    }

    /**
     * Runs strictly AFTER 3D world + Iris final.fsh and BEFORE HUD/hotbar:
     * Applies our stark 4-color high-contrast anime world collapse OUTSIDE the laser & locked blue-white flowing path
     * (works identically under Iris ComplementaryReimagined AND Vanilla/Sodium!). Falls back to a simple twilight
     * wash only if the GPU failed to compile aris_world_contrast.
     */
    public static void onRenderGuiPre(RenderGuiEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        EclipseSample s = sampleActive(event.getPartialTick());
        if (s == null) {
            return;
        }
        float eff = computeRenderFlickerStrength(s.age, s.strength);
        if (eff <= 0.015F) {
            return; // Rendering effect toggled OFF on this flicker frame -> 100% normal world!
        }
        if (ArisWorldContrastPostEffect.renderIfActive(mc, event.getGuiGraphics(), eff, s.age)) {
            return;
        }
        if (!isIrisShaderPackActive()) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int midY = (int) (sh * 0.56F);

        int topA = Mth.clamp(Math.round(eff * 136.0F), 0, 165);
        int midA = Mth.clamp(Math.round(eff * 44.0F), 0, 76);
        int botA = Mth.clamp(Math.round(eff * 58.0F), 0, 92);

        int topCol = (topA << 24) | 0x05041B;
        int midCol = (midA << 24) | 0x070B26;
        int botCol = (botA << 24) | 0x05041A;

        g.fillGradient(0, 0, sw, midY, topCol, midCol);
        g.fillGradient(0, midY, sw, sh, midCol, botCol);
    }

    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!ArisVfxSettings.cameraShake()) return;
        EclipseSample s = sampleActive((float) event.getPartialTick());
        if (s == null || s.shake <= 0.01F) return;
        float t = s.age * 3.1F;
        float amp = s.shake * 1.95F;
        event.setYaw(event.getYaw() + Mth.sin(t * 1.7F) * amp);
        event.setPitch(event.getPitch() + Mth.cos(t * 2.2F) * amp * 0.85F);
        event.setRoll(event.getRoll() + Mth.sin(t * 1.3F + 0.8F) * amp * 0.95F);
    }

    /**
     * 100% Iris/Sodium-safe Cinematic Release Impact Frame + Radial Speedlines + Chromatic Glitch Scan Bars:
     * - Ticks 0..1.8 (0.09s): Anime high-contrast impact strobe border + cyan/violet horizontal glitch bars (Video 1 1.9s!).
     * - Ticks 0..7.0 (0.35s): 48 blazing radial speedlines snapping around the screen perimeter (Video 2 3.6s!),
     *   leaving the center 26% completely open so 1st-person aiming stays crystal clear!
     * - Ticks 0..28.0 (1.4s): Sleek thin Millennium cinema-scope vignette & corner telemetry readout.
     */
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        EclipseSample s = sampleActive(event.getPartialTick());
        if (s == null || s.strength <= 0.02F) return;

        GuiGraphics g = event.getGuiGraphics();
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();

        // 1. Subtle outer eclipse perimeter vignette synced with ON/OFF rendering flicker
        float eff = computeRenderFlickerStrength(s.age, s.strength);
        if (eff > 0.015F) {
            int edgeA = Math.round(eff * 108.0F);
            int topCol = (edgeA << 24) | 0x060418;
            int clearCol = 0x00060418;
            int band = Math.max(26, sh / 5);
            g.fillGradient(0, 0, sw, band, topCol, clearCol);
            g.fillGradient(0, sh - band, sw, sh, clearCol, topCol);
        }

        // 2. Keep player viewport 100% clean (no screen glitching or screen distortion — all world collapse happens on 3D blocks!)
        //    Only render a sleek Millennium telemetry banner at top-left during ignition.
        if (s.age <= 30.0F && mc.font != null) {
            float txtFade = s.age < 6.0F ? (s.age / 6.0F) : Mth.clamp(1.0F - (s.age - 6.0F) / 24.0F, 0.0F, 1.0F);
            int ta = Math.round(210.0F * txtFade * s.strength);
            if (ta > 12) {
                g.drawString(mc.font, "UPLINK // SUPERNOVA · HIKARI YO!", 12, 10, (ta << 24) | 0x9EF5FF, false);
            }
        }
    }
}
