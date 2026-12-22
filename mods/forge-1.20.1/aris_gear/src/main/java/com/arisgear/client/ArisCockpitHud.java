package com.arisgear.client;

import com.arisgear.client.renderer.ArisRenderTypes;
import com.arisgear.flight.ArisClientState;
import com.arisgear.flight.ArisFlightController;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Locale;

/**
 * Millennium First-Person Curved Frosted-Glass Cockpit HUD & Radial Velocity VFX:
 * - Pushed cleanly to LEFT & RIGHT screen edges and stretched nearly top-to-bottom (leaves center ~76% crystal clear!)
 * - Translucent tinted cockpit glass aesthetic: low-opacity ice-navy glass fill, parallax diagonal specular glass reflections,
 *   micro optical scan-grid, crisp outer glowing cyan rim + inner white glass refraction highlight!
 * - Radial cyan-white speed lines & optical Mach shockring scaling smoothly across Stages I -> IV
 * - Keeps speed/boost telemetry & subtle velocity FOV pull continuously active in BOTH First-Person and Third-Person!
 */
public final class ArisCockpitHud {
    private static long lastFrameMs = 0L;
    private static float cockpitAlpha = 0.0F;
    private static float flightFovAlpha = 0.0F;
    private static float smoothSpeedMs = 0.0F;
    private static float smoothVertMs = 0.0F;
    private static float smoothBoost = 0.0F;
    private static int prevStage = 0;
    private static float machPulse = 0.0F;
    private static int machPulseStage = 0;

    private ArisCockpitHud() {
    }

    public static void reset() {
        lastFrameMs = 0L;
        cockpitAlpha = 0.0F;
        flightFovAlpha = 0.0F;
        smoothSpeedMs = 0.0F;
        smoothVertMs = 0.0F;
        smoothBoost = 0.0F;
        prevStage = 0;
        machPulse = 0.0F;
        machPulseStage = 0;
    }

    /** True while the full-height 1P Frosted-Glass Cockpit HUD is visible (lets compact bottom-right bar step aside). */
    public static boolean isCockpitActive() {
        return cockpitAlpha > 0.35F;
    }

    /** Smooth FOV boost factor in BOTH First-Person (up to +13.5%) AND Third-Person (up to +9.0%) while flying! */
    public static float getFovBoost() {
        if (flightFovAlpha <= 0.02F) return 0.0F;
        Minecraft mc = Minecraft.getInstance();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        float speedFactor = speedLogNorm(smoothSpeedMs);
        float blend = Math.max(smoothBoost, speedFactor * 0.90F);
        return flightFovAlpha * blend * (firstPerson ? 0.135F : 0.090F);
    }

    /** Logarithmic speed normalization across 12 -> 200 m/s (12=0.00, 30=0.33, 100=0.75, 200=1.00). */
    private static float speedLogNorm(float speedMs) {
        if (speedMs <= 12.0F) return 0.0F;
        return Mth.clamp((float) (Math.log(speedMs / 12.0F) / Math.log(200.0F / 12.0F)), 0.0F, 1.0F);
    }

    public static void render(GuiGraphics gui) {
        if (!ArisVfxSettings.flightHudPlumes()) {
            cockpitAlpha = 0.0F;
            flightFovAlpha = 0.0F;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.player.isSpectator()) {
            return;
        }

        long nowMs = Util.getMillis();
        float dt = lastFrameMs == 0L ? 0.016F : Mth.clamp((nowMs - lastFrameMs) * 0.001F, 0.001F, 0.05F);
        lastFrameMs = nowMs;

        int maxTicks = ArisFlightController.computeMaxFlightTicks(mc.player);
        ArisClientState.PlayerVisualState st = ArisClientState.get(mc.player.getId());
        boolean isFirstPerson = mc.options.getCameraType().isFirstPerson();
        boolean flying = maxTicks > 0 && (st.flying() || mc.player.getAbilities().flying);

        // Keep flight FOV & telemetry smooth in BOTH 1P and 3P!
        float targetFovA = flying ? 1.0F : 0.0F;
        flightFovAlpha = Mth.clamp(flightFovAlpha + (targetFovA - flightFovAlpha) * Math.min(1.0F, dt * 4.5F), 0.0F, 1.0F);

        float targetCockpitA = (isFirstPerson && flying) ? 1.0F : 0.0F;
        cockpitAlpha = Mth.clamp(cockpitAlpha + (targetCockpitA - cockpitAlpha) * Math.min(1.0F, dt * (targetCockpitA > 0.5F ? 4.2F : 5.2F)), 0.0F, 1.0F);

        double dx = mc.player.getX() - mc.player.xo;
        double dy = mc.player.getY() - mc.player.yo;
        double dz = mc.player.getZ() - mc.player.zo;
        float rawSpeedMs = (float) (Math.sqrt(dx * dx + dy * dy + dz * dz) * 20.0);
        float rawVertMs = (float) (dy * 20.0);
        int maxStage = Math.max(1, ArisFlightController.computeMaxSpeedStage(mc.player));
        int stage = flying ? Mth.clamp(st.speedStage() > 0 ? st.speedStage() : 1, 1, maxStage) : 0;
        float targetBoost = flying ? st.boostRatio() : 0.0F;

        float lerpK = Math.min(1.0F, dt * 10.0F);
        smoothSpeedMs = Mth.lerp(lerpK, smoothSpeedMs, rawSpeedMs);
        smoothVertMs = Mth.lerp(lerpK, smoothVertMs, rawVertMs);
        smoothBoost = Mth.lerp(Math.min(1.0F, dt * 7.0F), smoothBoost, targetBoost);

        if (flying && stage > prevStage && prevStage >= 1) {
            machPulse = 1.0F;
            machPulseStage = stage;
        }
        if (flying) {
            prevStage = stage;
        } else {
            prevStage = 0;
        }
        if (machPulse > 0.0F) {
            machPulse = Math.max(0.0F, machPulse - dt * 1.65F);
        }

        if (cockpitAlpha <= 0.01F) {
            return;
        }

        int sw = gui.guiWidth();
        int sh = gui.guiHeight();
        float timeSec = (nowMs % 120_000L) * 0.001F;
        boolean overdrive = stage >= 4;
        int energyTicks = mc.player.isCreative() ? maxTicks : Mth.clamp(st.energyTicks(), 0, maxTicks);
        float energyRatio = maxTicks > 0 ? (float) energyTicks / (float) maxTicks : 0.0F;
        boolean lowFuel = !mc.player.isCreative() && energyRatio < 0.16F;

        // 1. First-Person Radial Velocity Speed Lines, Peripheral Air-Flow & Stage-Up Mach Shockring
        renderSpeedLinesAndMachRing(gui, sw, sh, timeSec, overdrive);

        // 2. Full-Height Screen-Edge Translucent Frosted-Glass Cockpit Visor HUD
        renderEdgeGlassCockpit(gui, mc, sw, sh, timeSec, stage, maxStage, st.accelTicks(), overdrive, energyTicks, maxTicks, energyRatio, lowFuel);
    }

    private static void renderSpeedLinesAndMachRing(
            GuiGraphics gui, int sw, int sh, float timeSec, boolean overdrive
    ) {
        float velNorm = speedLogNorm(smoothSpeedMs);
        float intensity = Math.max(smoothBoost, velNorm * 0.92F);
        if (intensity <= 0.05F && machPulse <= 0.01F) {
            return;
        }

        gui.pose().pushPose();
        Matrix4f mat = gui.pose().last().pose();
        VertexConsumer vc = gui.bufferSource().getBuffer(ArisRenderTypes.GUI_ADDITIVE);

        float cx = sw * 0.5F;
        float cy = sh * 0.5F;
        float halfDiag = Mth.sqrt(cx * cx + cy * cy);

        // Soft luminous peripheral air-rush glow hugging left & right screen edges
        if (intensity > 0.12F) {
            float edgeStr = Mth.clamp((intensity - 0.12F) / 0.88F, 0.0F, 1.0F) * cockpitAlpha;
            int edgeA = Math.round(edgeStr * (overdrive ? 74.0F : 46.0F));
            int er = overdrive ? 148 : 76;
            int eg = overdrive ? 244 : 222;
            int eb = 255;
            float bandW = sw * (0.11F + edgeStr * 0.06F);
            quad(mat, vc, 0, 0, er, eg, eb, edgeA, 0, sh, er, eg, eb, edgeA, bandW, sh, er, eg, eb, 0, bandW, 0, er, eg, eb, 0);
            quad(mat, vc, sw - bandW, 0, er, eg, eb, 0, sw - bandW, sh, er, eg, eb, 0, sw, sh, er, eg, eb, edgeA, sw, 0, er, eg, eb, edgeA);
        }

        // Radial fighter-jet slipstream streaks around outer screen edges (center 72% stays unobstructed!)
        if (intensity > 0.16F) {
            float sFactor = Mth.clamp((intensity - 0.16F) / 0.84F, 0.0F, 1.0F);
            int maxStreaks = 44;
            int activeStreaks = Mth.clamp(Math.round(8.0F + sFactor * (maxStreaks - 8.0F)), 0, maxStreaks);
            float streakSpeed = 1.7F + sFactor * 3.4F + (overdrive ? 1.1F : 0.0F);

            for (int i = 0; i < activeStreaks; i++) {
                float seed = (i * 0.61803399F) % 1.0F;
                float angle = (i / (float) maxStreaks) * Mth.TWO_PI + seed * 0.22F;
                float dirX = Mth.cos(angle);
                float dirY = Mth.sin(angle);
                float perpX = -dirY;
                float perpY = dirX;

                float phase = (timeSec * streakSpeed + seed * 3.7F + i * 0.19F) % 1.0F;
                float env = Mth.sin(phase * Mth.PI);

                float innerBase = halfDiag * (overdrive ? 0.44F : 0.52F);
                float rTail = Mth.lerp(phase, innerBase, halfDiag * 1.05F);
                float len = halfDiag * (0.13F + sFactor * 0.23F + (i % 3) * 0.035F);
                float rHead = rTail + len;

                float halfW = (0.75F + sFactor * 1.20F) * ((i & 1) == 0 ? 1.0F : 0.72F);
                int peakA = Math.round(env * sFactor * cockpitAlpha * (overdrive ? 138.0F : 92.0F));
                if (peakA <= 4) continue;

                boolean warmGold = overdrive && (i % 5 == 0);
                int r0 = warmGold ? 255 : 108;
                int g0 = warmGold ? 236 : 232;
                int b0 = warmGold ? 168 : 255;
                int r1 = 242, g1 = 252, b1 = 255;

                float tx = cx + dirX * rTail;
                float ty = cy + dirY * rTail;
                float hx = cx + dirX * rHead;
                float hy = cy + dirY * rHead;

                quad(mat, vc,
                        tx - perpX * (halfW * 0.3F), ty - perpY * (halfW * 0.3F), r0, g0, b0, 0,
                        tx + perpX * (halfW * 0.3F), ty + perpY * (halfW * 0.3F), r0, g0, b0, 0,
                        hx + perpX * halfW, hy + perpY * halfW, r1, g1, b1, peakA,
                        hx - perpX * halfW, hy - perpY * halfW, r1, g1, b1, peakA);
            }
        }

        // Expanding optical Mach shockring when stepping up flight speed stage!
        if (machPulse > 0.01F) {
            float p = 1.0F - machPulse;
            float radius = Mth.lerp(p, 32.0F, Math.min(sw, sh) * 0.66F);
            float thickness = (machPulseStage >= 4 ? 8.0F : 5.0F) * machPulse;
            int ringA = Math.round(machPulse * cockpitAlpha * (machPulseStage >= 4 ? 160.0F : 108.0F));
            int rr = machPulseStage >= 4 ? 225 : 120;
            int rg = machPulseStage >= 4 ? 248 : 240;
            int rb = 255;
            int segs = 36;
            for (int i = 0; i < segs; i++) {
                float a0 = (i / (float) segs) * Mth.TWO_PI;
                float a1 = ((i + 1) / (float) segs) * Mth.TWO_PI;
                float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
                float rIn = Math.max(4.0F, radius - thickness);
                float rOut = radius + thickness;
                quad(mat, vc,
                        cx + c0 * rIn, cy + s0 * rIn, rr, rg, rb, 0,
                        cx + c1 * rIn, cy + s1 * rIn, rr, rg, rb, 0,
                        cx + c1 * radius, cy + s1 * radius, 245, 254, 255, ringA,
                        cx + c0 * radius, cy + s0 * radius, 245, 254, 255, ringA);
                quad(mat, vc,
                        cx + c0 * radius, cy + s0 * radius, 245, 254, 255, ringA,
                        cx + c1 * radius, cy + s1 * radius, 245, 254, 255, ringA,
                        cx + c1 * rOut, cy + s1 * rOut, rr, rg, rb, 0,
                        cx + c0 * rOut, cy + s0 * rOut, rr, rg, rb, 0);
            }
        }

        gui.flush();
        gui.pose().popPose();
    }

    /**
     * Renders a sleek translucent frosted cockpit-glass panel with:
     * - Low-opacity vertical tinted ice-navy glass gradient (world shines clearly through!)
     * - Faint horizontal optical scan-lines
     * - Parallax diagonal glass specular reflections (moves subtly with head yaw/pitch!)
     * - Outer glowing cyber-cyan rim + inset bright white glass refraction bevel!
     */
    private static void renderFrostedGlassPanel(
            GuiGraphics gui, int x, int y, int w, int h,
            int accentRgb, float glassParallax, boolean leftSide
    ) {
        // 1. Translucent ice-navy glass base gradient (crystal clear ~22-30% opacity)
        int topTint = withAlpha(0x0A243B, Math.round(76.0F * cockpitAlpha));
        int midTint = withAlpha(0x061626, Math.round(54.0F * cockpitAlpha));
        int botTint = withAlpha(0x0B2842, Math.round(82.0F * cockpitAlpha));
        int midY = y + h / 2;
        gui.fillGradient(x, y, x + w, midY, topTint, midTint);
        gui.fillGradient(x, midY, x + w, y + h, midTint, botTint);

        // 2. Subtle optical glass micro scan-lines every 14px
        int scanCol = withAlpha(0x9EF4FF, Math.round(18.0F * cockpitAlpha));
        for (int sy = y + 10; sy < y + h - 8; sy += 14) {
            gui.fill(x + 2, sy, x + w - 2, sy + 1, scanCol);
        }

        // 3. Additive diagonal frosted-glass specular sheen reflections (clipped inside panel!)
        gui.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
        gui.pose().pushPose();
        Matrix4f mat = gui.pose().last().pose();
        VertexConsumer vc = gui.bufferSource().getBuffer(ArisRenderTypes.GUI_ADDITIVE);
        int sheenA = Math.round(32.0F * cockpitAlpha);
        int sheenSoft = Math.round(16.0F * cockpitAlpha);
        float shift = Mth.sin(glassParallax) * (h * 0.08F);

        // Primary diagonal glass reflection ribbon
        float ry0 = y + h * 0.14F + shift;
        float ry1 = ry0 + h * 0.11F;
        float skew = leftSide ? 28.0F : -28.0F;
        quad(mat, vc,
                x, ry0, 195, 246, 255, 0,
                x, ry1, 225, 252, 255, sheenA,
                x + w, ry1 + skew, 225, 252, 255, sheenA,
                x + w, ry0 + skew, 195, 246, 255, 0);
        quad(mat, vc,
                x, ry1, 225, 252, 255, sheenA,
                x, ry1 + h * 0.09F, 180, 240, 255, 0,
                x + w, ry1 + h * 0.09F + skew, 180, 240, 255, 0,
                x + w, ry1 + skew, 225, 252, 255, sheenA);

        // Secondary delicate lower-glass reflection shimmer
        float sy0 = y + h * 0.64F - shift * 0.7F;
        float sy1 = sy0 + h * 0.06F;
        quad(mat, vc,
                x, sy0, 185, 244, 255, 0,
                x, sy1, 215, 250, 255, sheenSoft,
                x + w, sy1 + skew, 215, 250, 255, sheenSoft,
                x + w, sy0 + skew, 185, 244, 255, 0);

        gui.flush();
        gui.pose().popPose();
        gui.disableScissor();

        // 4. Double-bevel optical glass border: glowing cyan outer rim + crisp translucent white inner glass highlight!
        int outerRim = withAlpha(accentRgb, Math.round(175.0F * cockpitAlpha));
        int innerGlassHi = withAlpha(0xF0FDFF, Math.round(62.0F * cockpitAlpha));
        int innerEdgeGlow = withAlpha(accentRgb, Math.round(220.0F * cockpitAlpha));

        gui.renderOutline(x, y, w, h, outerRim);
        // Inner top & inward-facing bright glass refraction line
        gui.fill(x + 1, y + 1, x + w - 1, y + 2, innerGlassHi);
        if (leftSide) {
            gui.fill(x + w - 2, y + 2, x + w - 1, y + h - 2, innerGlassHi);
            gui.fill(x + w - 1, y + 8, x + w, y + h - 8, innerEdgeGlow);
        } else {
            gui.fill(x + 1, y + 2, x + 2, y + h - 2, innerGlassHi);
            gui.fill(x, y + 8, x + 1, y + h - 8, innerEdgeGlow);
        }
        // Crisp luminous corner accent bars
        int cornerCol = withAlpha(0xE8FDFF, Math.round(215.0F * cockpitAlpha));
        gui.fill(x, y, x + 10, y + 1, cornerCol);
        gui.fill(x + w - 10, y, x + w, y + 1, cornerCol);
        gui.fill(x, y + h - 1, x + 10, y + h, cornerCol);
        gui.fill(x + w - 10, y + h - 1, x + w, y + h, cornerCol);
    }

    private static void renderEdgeGlassCockpit(
            GuiGraphics gui, Minecraft mc, int sw, int sh, float timeSec,
            int stage, int maxStage, int accelTicks, boolean overdrive,
            int energyTicks, int maxTicks, float energyRatio, boolean lowFuel
    ) {
        Font font = mc.font;
        int cx = sw / 2;
        int cy = sh / 2;

        float warnBlink = lowFuel ? (0.45F + 0.55F * Mth.sin(timeSec * 12.0F)) : 0.0F;
        int mainRgb = lowFuel
                ? lerpRgb(0x66EEFF, 0xFF6B5A, warnBlink)
                : (overdrive ? lerpRgb(0x7CEEFF, 0xFFE88A, 0.38F + 0.24F * Mth.sin(timeSec * 6.0F)) : 0x6CEBFF);
        int softRgb = lowFuel ? 0xFFAA99 : 0xCCF8FF;

        int colLine = withAlpha(mainRgb, Math.round(180.0F * cockpitAlpha));
        int colFaint = withAlpha(mainRgb, Math.round(88.0F * cockpitAlpha));
        int colText = withAlpha(0xEEFDFF, Math.round(240.0F * cockpitAlpha));
        int colAccent = withAlpha(overdrive ? 0xFFE884 : mainRgb, Math.round(245.0F * cockpitAlpha));

        float glassParallax = (mc.player.getYRot() * 0.015F) + (mc.player.getXRot() * 0.025F) + timeSec * 0.25F;

        // Full-height edge panels stretching almost from top edge (y=8) to bottom edge (y=sh-8)!
        int marginX = 8;
        int marginY = 8;
        int panelW = Mth.clamp(Math.round(sw * 0.125F), 48, 66);
        int panelH = Math.max(120, sh - marginY * 2);
        int leftX = marginX;
        int rightX = sw - marginX - panelW;

        // ======================================================================
        // 1. LEFT FULL-HEIGHT FROSTED GLASS PANEL — AIRSPEED + 4-STAGE THRUST
        // ======================================================================
        renderFrostedGlassPanel(gui, leftX, marginY, panelW, panelH, mainRgb, glassParallax, true);

        // Header telemetry
        drawScaledText(gui, font, "SPD // ARIS", leftX + 5, marginY + 5, 0.62F, colAccent);
        gui.fill(leftX + 4, marginY + 13, leftX + panelW - 4, marginY + 14, colFaint);
        String spdBig = String.format(Locale.ROOT, "%.1f", smoothSpeedMs);
        float spdScale = smoothSpeedMs >= 99.95F ? 0.86F : 1.02F;
        drawScaledText(gui, font, spdBig, leftX + 6, marginY + (smoothSpeedMs >= 99.95F ? 18 : 17), spdScale, colText);
        drawScaledText(gui, font, "m/s", leftX + panelW - 15, marginY + 21, 0.58F, withAlpha(softRgb, Math.round(195.0F * cockpitAlpha)));
        float machEq = smoothSpeedMs / 100.0F;
        drawScaledText(gui, font, String.format(Locale.ROOT, "MACH %.2f", machEq), leftX + 6, marginY + 29, 0.62F, colAccent);
        gui.fill(leftX + 4, marginY + 37, leftX + panelW - 4, marginY + 38, colFaint);

        // Tall middle scissored Airspeed Tape (adaptive scale: crisp 2 m/s ticks under 48 m/s, supersonic 5/20 m/s ticks up to 200+ m/s!)
        int tapeTop = marginY + 42;
        int tapeBot = marginY + panelH - 68;
        int tapeMidY = (tapeTop + tapeBot) / 2;
        if (tapeBot - tapeTop > 28) {
            gui.enableScissor(leftX + 2, tapeTop, leftX + panelW - 2, tapeBot);
            boolean highSpeedTape = smoothSpeedMs >= 48.0F;
            int step = highSpeedTape ? 5 : 2;
            int majorStep = highSpeedTape ? 20 : 10;
            int midStep = highSpeedTape ? 10 : 5;
            float pxPerMs = highSpeedTape ? 1.40F : 3.20F;
            int range = highSpeedTape ? 110 : 40;
            int baseSpd = ((int) Math.floor(smoothSpeedMs / (float) step)) * step;
            for (int off = -range; off <= range; off += step) {
                int v = baseSpd + off;
                if (v < 0) continue;
                int ty = Math.round(tapeMidY - (v - smoothSpeedMs) * pxPerMs);
                if (ty < tapeTop - 6 || ty > tapeBot + 6) continue;
                boolean major = (v % majorStep == 0);
                boolean midTick = (v % midStep == 0);
                int tickLen = major ? 12 : (midTick ? 8 : 4);
                gui.fill(leftX + panelW - 3 - tickLen, ty, leftX + panelW - 3, ty + 1, major ? colAccent : colFaint);
                if (major) {
                    drawScaledText(gui, font, Integer.toString(v), leftX + 6, ty - 2, 0.66F, colText);
                }
            }
            gui.disableScissor();
            // Center speed caret pointer
            gui.fill(leftX + 3, tapeMidY - 1, leftX + panelW - 3, tapeMidY + 1, withAlpha(mainRgb, Math.round(45.0F * cockpitAlpha)));
            gui.fill(leftX + panelW - 9, tapeMidY - 2, leftX + panelW - 2, tapeMidY + 3, colAccent);
        }

        // Bottom Left: 4-Stage Progressive Thrust Cells + Active Stage Label
        int stgTop = marginY + panelH - 63;
        gui.fill(leftX + 4, stgTop, leftX + panelW - 4, stgTop + 1, colFaint);
        drawScaledText(gui, font, overdrive ? "OVERDRIVE" : ("STAGE " + stage + "/" + maxStage), leftX + 5, stgTop + 4, 0.65F, colAccent);
        int barAreaW = panelW - 10;
        int cellW = Math.max(6, (barAreaW - 9) / 4);
        int cellY = stgTop + 14;
        int cellH = 16;
        for (int sIdx = 1; sIdx <= 4; sIdx++) {
            int cx0 = leftX + 5 + (sIdx - 1) * (cellW + 3);
            boolean unlocked = sIdx <= maxStage;
            boolean active = sIdx <= stage;
            int fillCol;
            if (active) {
                fillCol = withAlpha(sIdx == 4 ? 0xFFE67A : (sIdx == 3 ? 0xC4FAFF : 0x5CEBFF), Math.round(220.0F * cockpitAlpha));
            } else if (unlocked) {
                fillCol = withAlpha(0x164466, Math.round(115.0F * cockpitAlpha));
            } else {
                fillCol = withAlpha(0x0D1B2A, Math.round(68.0F * cockpitAlpha));
            }
            gui.fill(cx0, cellY, cx0 + cellW, cellY + cellH, fillCol);
            gui.renderOutline(cx0, cellY, cellW, cellH, unlocked ? colLine : colFaint);
            drawScaledText(gui, font, Integer.toString(sIdx), cx0 + Math.max(1, (cellW - 4) / 2), cellY + 5, 0.62F,
                    active ? withAlpha(0x04121F, 240) : colText);
        }
        // Continuous smooth acceleration gauge beneath the 4 stage cells
        int bBarY = cellY + cellH + 5;
        gui.fill(leftX + 5, bBarY, leftX + panelW - 5, bBarY + 4, withAlpha(0x04101C, Math.round(165.0F * cockpitAlpha)));
        int boostW = Math.round(barAreaW * Mth.clamp(smoothBoost, 0.0F, 1.0F));
        if (boostW > 0) {
            gui.fill(leftX + 5, bBarY, leftX + 5 + boostW, bBarY + 4, colAccent);
        }
        String modeTxt;
        if (stage < maxStage) {
            int nextGoalTicks = switch (stage) {
                case 1 -> ArisFlightController.STAGE2_TICKS;
                case 2 -> ArisFlightController.STAGE3_TICKS;
                default -> ArisFlightController.STAGE4_TICKS;
            };
            float remSec = Math.max(0.0F, (nextGoalTicks - accelTicks) / 20.0F);
            modeTxt = String.format(Locale.ROOT, "S%d -%.1fs", stage + 1, remSec);
        } else if (stage >= 4) {
            modeTxt = "MAX 200";
        } else {
            modeTxt = "CAP S" + maxStage;
        }
        drawScaledText(gui, font, modeTxt, leftX + 5, bBarY + 8, 0.62F, withAlpha(softRgb, Math.round(220.0F * cockpitAlpha)));

        // ======================================================================
        // 2. RIGHT FULL-HEIGHT FROSTED GLASS PANEL — ALTITUDE + V/S + THRUST CORE
        // ======================================================================
        renderFrostedGlassPanel(gui, rightX, marginY, panelW, panelH, mainRgb, -glassParallax, false);

        float altY = (float) mc.player.getY();
        drawScaledText(gui, font, "ALT // ELEV", rightX + 5, marginY + 5, 0.62F, colAccent);
        gui.fill(rightX + 4, marginY + 13, rightX + panelW - 4, marginY + 14, colFaint);
        drawScaledText(gui, font, String.format(Locale.ROOT, "%d", Math.round(altY)), rightX + 6, marginY + 17, 1.05F, colText);
        drawScaledText(gui, font, "m", rightX + panelW - 10, marginY + 21, 0.60F, withAlpha(softRgb, Math.round(195.0F * cockpitAlpha)));
        drawScaledText(gui, font, String.format(Locale.ROOT, "V/S %+.1f", smoothVertMs), rightX + 6, marginY + 29, 0.62F, colAccent);
        gui.fill(rightX + 4, marginY + 37, rightX + panelW - 4, marginY + 38, colFaint);

        // Tall middle scissored Altitude Tape
        if (tapeBot - tapeTop > 28) {
            gui.enableScissor(rightX + 2, tapeTop, rightX + panelW - 2, tapeBot);
            float pxPerBlock = 2.6F;
            int baseAlt = ((int) Math.floor(altY / 5.0F)) * 5;
            for (int off = -45; off <= 45; off += 5) {
                int a = baseAlt + off;
                int ty = Math.round(tapeMidY - (a - altY) * pxPerBlock);
                if (ty < tapeTop - 6 || ty > tapeBot + 6) continue;
                boolean major = (a % 20 == 0);
                boolean midTick = (a % 10 == 0);
                int tickLen = major ? 12 : (midTick ? 8 : 4);
                gui.fill(rightX + 3, ty, rightX + 3 + tickLen, ty + 1, major ? colAccent : colFaint);
                if (major) {
                    String as = Integer.toString(a);
                    int aw = Math.round(font.width(as) * 0.68F);
                    drawScaledText(gui, font, as, rightX + panelW - 6 - aw, ty - 2, 0.68F, colText);
                }
            }
            gui.disableScissor();
            gui.fill(rightX + 3, tapeMidY - 1, rightX + panelW - 3, tapeMidY + 1, withAlpha(mainRgb, Math.round(45.0F * cockpitAlpha)));
            gui.fill(rightX + 2, tapeMidY - 2, rightX + 9, tapeMidY + 3, colAccent);
        }

        // Bottom Right: Thrust Energy Core Gauge + Pitch Angle + Low-Fuel Alert
        gui.fill(rightX + 4, stgTop, rightX + panelW - 4, stgTop + 1, colFaint);
        drawScaledText(gui, font, lowFuel ? "⚠ LOW FUEL" : "THRUST CORE", rightX + 5, stgTop + 4, 0.62F,
                lowFuel ? withAlpha(0xFF7060, 245) : colAccent);
        String timeStr = String.format(Locale.ROOT, "%.1fs/%ds", energyTicks / 20.0F, maxTicks / 20);
        drawScaledText(gui, font, timeStr, rightX + 5, stgTop + 14, 0.68F, colText);

        int fuelBarY = stgTop + 25;
        gui.fill(rightX + 5, fuelBarY, rightX + panelW - 5, fuelBarY + 7, withAlpha(0x04101C, Math.round(175.0F * cockpitAlpha)));
        int fillW = Math.round(barAreaW * energyRatio);
        if (fillW > 0) {
            int cLeft = withAlpha(lowFuel ? 0xFF4C4C : (overdrive ? 0x32B8FF : 0x1E82E6), Math.round(230.0F * cockpitAlpha));
            int cRight = withAlpha(lowFuel ? 0xFFAE70 : (overdrive ? 0xFFF3B0 : 0x9EFBFF), Math.round(245.0F * cockpitAlpha));
            gui.fillGradient(rightX + 5, fuelBarY, rightX + 5 + fillW, fuelBarY + 7, cRight, cLeft);
            gui.fill(rightX + 5, fuelBarY, rightX + 5 + fillW, fuelBarY + 1, withAlpha(0xFFFFFF, Math.round(190.0F * cockpitAlpha)));
        }
        gui.renderOutline(rightX + 5, fuelBarY, barAreaW, 7, colLine);

        float pitchDeg = -mc.player.getXRot();
        drawScaledText(gui, font, String.format(Locale.ROOT, "PITCH %+03d°", Math.round(pitchDeg)), rightX + 5, fuelBarY + 11, 0.62F,
                withAlpha(softRgb, Math.round(215.0F * cockpitAlpha)));
        drawScaledText(gui, font, "CH-0334", rightX + 5, fuelBarY + 21, 0.58F, withAlpha(mainRgb, Math.round(150.0F * cockpitAlpha)));

        // ======================================================================
        // 3. TOP SLIM FROSTED GLASS COMPASS BAR (cleanly spanning top edge)
        // ======================================================================
        int compW = Mth.clamp(sw - 2 * (panelW + marginX) - 36, 120, 224);
        int compX = cx - compW / 2;
        int compY = marginY;
        int compH = 16;
        renderFrostedGlassPanel(gui, compX, compY, compW, compH, mainRgb, glassParallax * 0.5F, true);

        float heading = ((mc.player.getYRot() + 180.0F) % 360.0F + 360.0F) % 360.0F;
        float pxPerDeg = 1.75F;
        gui.enableScissor(compX + 3, compY + 1, compX + compW - 3, compY + compH - 1);
        int baseDeg = ((int) Math.floor(heading / 15.0F)) * 15;
        for (int off = -75; off <= 75; off += 15) {
            int deg = ((baseDeg + off) % 360 + 360) % 360;
            float diff = Mth.wrapDegrees(deg - heading);
            int tx = Math.round(cx + diff * pxPerDeg);
            boolean cardinal = (deg % 90 == 0);
            boolean major = (deg % 30 == 0);
            int tickH = cardinal ? 6 : (major ? 4 : 2);
            gui.fill(tx, compY + compH - 1 - tickH, tx + 1, compY + compH - 1, cardinal ? colAccent : colLine);
            if (major) {
                String lbl = switch (deg) {
                    case 0 -> "N";
                    case 90 -> "E";
                    case 180 -> "S";
                    case 270 -> "W";
                    default -> String.format(Locale.ROOT, "%03d", deg);
                };
                int lw = Math.round(font.width(lbl) * 0.65F);
                drawScaledText(gui, font, lbl, tx - lw / 2, compY + 3, 0.65F, cardinal ? colAccent : colText);
            }
        }
        gui.disableScissor();
        // Compact heading pill tucked neatly under top glass strip
        String hdgStr = String.format(Locale.ROOT, "HDG %03d°", Math.round(heading) % 360);
        int hdw = Math.round(font.width(hdgStr) * 0.68F);
        int pillX = cx - hdw / 2 - 5;
        int pillY = compY + compH + 2;
        gui.fill(pillX, pillY, pillX + hdw + 10, pillY + 9, withAlpha(0x071C30, Math.round(135.0F * cockpitAlpha)));
        gui.renderOutline(pillX, pillY, hdw + 10, 9, colLine);
        drawScaledText(gui, font, hdgStr, cx - hdw / 2, pillY + 2, 0.68F, colText);

        // ======================================================================
        // 4. WIDE SUBTLE PERIPHERAL ARTIFICIAL HORIZON BRACKETS (zero center clutter!)
        // ======================================================================
        int horInner = Math.max(76, Math.min(118, (sw - 2 * (panelW + marginX)) / 4));
        int horOuter = horInner + 24;
        int horHalfH = Math.min(54, sh / 4);
        float pxPerPitch = 1.45F;
        gui.enableScissor(cx - horOuter - 2, cy - horHalfH, cx + horOuter + 2, cy + horHalfH);
        int basePitch = ((int) Math.floor(pitchDeg / 15.0F)) * 15;
        for (int off = -45; off <= 45; off += 15) {
            int pVal = basePitch + off;
            if (pVal < -90 || pVal > 90) continue;
            int py = Math.round(cy - (pVal - pitchDeg) * pxPerPitch);
            if (pVal == 0) {
                gui.fill(cx - horOuter, py, cx - horInner, py + 1, colAccent);
                gui.fill(cx + horInner, py, cx + horOuter, py + 1, colAccent);
                gui.fill(cx - horOuter, py, cx - horOuter + 1, py + 4, colAccent);
                gui.fill(cx + horOuter - 1, py, cx + horOuter, py + 4, colAccent);
            } else if (pVal > 0) {
                gui.fill(cx - horOuter + 8, py, cx - horInner, py + 1, colFaint);
                gui.fill(cx + horInner, py, cx + horOuter - 8, py + 1, colFaint);
            } else {
                gui.fill(cx - horOuter + 8, py, cx - horOuter + 14, py + 1, colFaint);
                gui.fill(cx - horInner - 6, py, cx - horInner, py + 1, colFaint);
                gui.fill(cx + horInner, py, cx + horInner + 6, py + 1, colFaint);
                gui.fill(cx + horOuter - 14, py, cx + horOuter - 8, py + 1, colFaint);
            }
        }
        gui.disableScissor();

        // Brief stage-up Mach notification banner cleanly near top below compass!
        if (machPulse > 0.14F && machPulseStage >= 2) {
            String flash = Component.translatable("hud.aris_gear.stage_" + Mth.clamp(machPulseStage, 1, 4)).getString();
            int fw = Math.round(font.width(flash) * 0.85F);
            int fa = Math.round(Mth.clamp(machPulse, 0.0F, 1.0F) * cockpitAlpha * 245.0F);
            drawScaledText(gui, font, "» " + flash + " «", cx - fw / 2 - 8, pillY + 14, 0.85F,
                    withAlpha(machPulseStage >= 4 ? 0xFFF099 : 0x9EFBFF, fa));
        }
    }

    private static void drawScaledText(GuiGraphics gui, Font font, String text, int x, int y, float scale, int argb) {
        if (((argb >>> 24) & 0xFF) <= 4) return;
        PoseStack pose = gui.pose();
        pose.pushPose();
        pose.translate(x, y, 0.0F);
        pose.scale(scale, scale, 1.0F);
        gui.drawString(font, text, 0, 0, argb, true);
        pose.popPose();
    }

    private static void quad(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, int r0, int g0, int b0, int a0,
            float x1, float y1, int r1, int g1, int b1, int a1,
            float x2, float y2, int r2, int g2, int b2, int a2,
            float x3, float y3, int r3, int g3, int b3, int a3
    ) {
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0, y0, 0.0F).color(r0, g0, b0, a0).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1, y1, 0.0F).color(r1, g1, b1, a1).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x2, y2, 0.0F).color(r2, g2, b2, a2).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x3, y3, 0.0F).color(r3, g3, b3, a3).endVertex();
    }

    private static int withAlpha(int rgb, int a) {
        return (Mth.clamp(a, 0, 255) << 24) | (rgb & 0x00FFFFFF);
    }

    private static int lerpRgb(int c0, int c1, float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        int r = Math.round(Mth.lerp(t, (c0 >> 16) & 0xFF, (c1 >> 16) & 0xFF));
        int g = Math.round(Mth.lerp(t, (c0 >> 8) & 0xFF, (c1 >> 8) & 0xFF));
        int b = Math.round(Mth.lerp(t, c0 & 0xFF, c1 & 0xFF));
        return (r << 16) | (g << 8) | b;
    }
}
