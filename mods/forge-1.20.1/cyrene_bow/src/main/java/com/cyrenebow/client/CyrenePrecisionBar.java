package com.cyrenebow.client;

import com.cyrenebow.client.renderer.CyreneBowDrawRenderer;
import com.cyrenebow.client.renderer.CyreneRenderTypes;
import com.cyrenebow.item.CyreneBowOriginItem;
import com.cyrenebow.network.ModNetworking;
import com.cyrenebow.network.TriggerStreamPayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * Right-Click Charge -> Left-Click Detached Iridescent Stream Controller for Cyrene's Bow:
 * - Tier 1 (往昔涟漪-1阶): Precision Timing Charge Bar (精准蓄力条) below crosshair — click LMB inside the golden sweet spot
 *   to unleash a Super Iridescent Stream (超级炫彩流光), or outside for a Normal Iridescent Stream (普通炫彩流光)!
 * - Tier 2 & Tier 3 (往昔涟漪-2阶/3阶): Upgraded Free-Flow Infinite Charge — single-click OR hold LMB continuously fires
 *   Super Iridescent Streams every 0.5 seconds (10 ticks)!
 * - Strictly blocked during Tier 3 LMB -> Hold RMB Ultimate Charge, and strictly requires LMB to be pressed AFTER RMB starts
 *   so rolling LMB -> RMB NEVER triggers an accidental ghost stream!
 */
public final class CyrenePrecisionBar {
    private static final long CLICK_LOCKOUT_MS = 360L;       // Tier 2/3 crisp single-click guard
    private static final long TIER1_LOCKOUT_MS = 460L;       // Tier 1 precision cadence lockout
    private static final int HOLD_INTERVAL_TICKS = 10;       // Tier 2/3 0.50s (10 ticks) continuous hold-fire cadence
    private static final float SWEET_MIN = 0.38F;
    private static final float SWEET_MAX = 0.62F;

    private static int lastUseSessionId = -1;
    private static long barStartMs = 0L;
    private static long lockoutUntilMs = 0L;
    private static long feedbackUntilMs = 0L;
    private static boolean lastFeedbackSuper = true;
    private static int holdCooldownTicks = 0;
    private static boolean attackPressedDuringUse = false;

    private CyrenePrecisionBar() {
    }

    public static void reset() {
        lastUseSessionId = -1;
        barStartMs = 0L;
        lockoutUntilMs = 0L;
        feedbackUntilMs = 0L;
        lastFeedbackSuper = true;
        holdCooldownTicks = 0;
        attackPressedDuringUse = false;
    }

    private static void syncUseSession() {
        int cur = CyreneClientUltState.getUseSessionId();
        if (cur != lastUseSessionId) {
            lastUseSessionId = cur;
            barStartMs = CyreneClientUltState.getUseStartMs();
            attackPressedDuringUse = false;
            holdCooldownTicks = 0;
        }
    }

    public static void onUseEnded() {
        attackPressedDuringUse = false;
        holdCooldownTicks = 0;
    }

    public static void onAttackReleased() {
        attackPressedDuringUse = false;
        holdCooldownTicks = 0;
    }

    private static int getHoldingStreamTier(Minecraft mc) {
        syncUseSession();
        LocalPlayer player = mc.player;
        if (player == null
                || mc.screen != null
                || !player.isUsingItem()
                || CyreneClientUltState.isUltCharging()) {
            return 0;
        }
        if (player.getUseItem().getItem() instanceof CyreneBowOriginItem bow) {
            return bow.getTier();
        }
        return 0;
    }

    private static float samplePrecisionCursor(long now) {
        if (barStartMs == 0L) {
            barStartMs = now;
        }
        float phase = (now - barStartMs) * 0.0056F;
        return 0.5F - 0.5F * Mth.cos(phase); // starts smoothly at 0.0 -> sweeps cleanly through [0.38..0.62] -> 1.0 -> back!
    }

    private static boolean isInSweetSpot(float cursor) {
        return cursor >= SWEET_MIN && cursor <= SWEET_MAX;
    }

    private static boolean isHardwareAttackDown(Minecraft mc) {
        if (!mc.isWindowActive() || mc.screen != null) {
            return false;
        }
        long window = mc.getWindow().getWindow();
        InputConstants.Key key = mc.options.keyAttack.getKey();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        }
        if (key.getType() == InputConstants.Type.KEYSYM) {
            return GLFW.glfwGetKey(window, key.getValue()) == GLFW.GLFW_PRESS;
        }
        return mc.options.keyAttack.isDown();
    }

    public static void updateAndRender(GuiGraphics gui) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui) {
            return;
        }

        long now = Util.getMillis();
        syncUseSession();
        int tier = 0;
        if (player.isUsingItem()
                && !CyreneClientUltState.isUltCharging()
                && player.getTicksUsingItem() >= 3
                && player.getUseItem().getItem() instanceof CyreneBowOriginItem bow) {
            tier = bow.getTier();
        }

        int sw = gui.guiWidth();
        int sh = gui.guiHeight();

        if (tier == 1) {
            renderTier1PrecisionBar(gui, player, sw, sh, now);
        }

        renderFlankFlash(gui, now);
    }

    private static void renderTier1PrecisionBar(GuiGraphics gui, LocalPlayer player, int sw, int sh, long now) {
        int barW = 104;
        int barH = 5;
        int x0 = (sw - barW) / 2;
        // Sit cleanly above the XP / status bar in Survival, or right above the hotbar in Creative (never blocks center view!)
        int y0 = (player.isCreative() || player.isSpectator()) ? (sh - 38) : (sh - 54);

        float cursor = samplePrecisionCursor(now);
        boolean inSweet = isInSweetSpot(cursor);
        boolean locked = now < lockoutUntilMs;
        boolean flashActive = now < feedbackUntilMs;

        // Twilight glass frame + track
        gui.fill(x0 - 2, y0 - 2, x0 + barW + 2, y0 + barH + 2, 0xB8140D26);
        int borderCol = flashActive
                ? (lastFeedbackSuper ? 0xFFFFF2A6 : 0xFFD8B8FF)
                : (inSweet ? 0xFFFFE588 : 0xCC9C84F2);
        gui.fill(x0 - 2, y0 - 2, x0 + barW + 2, y0 - 1, borderCol);
        gui.fill(x0 - 2, y0 + barH + 1, x0 + barW + 2, y0 + barH + 2, borderCol);
        gui.fillGradient(x0, y0, x0 + barW, y0 + barH, 0xAA2B204A, 0xAA4A2C6B);

        // Centered golden precision sweet-spot window [0.38 .. 0.62]
        int sx0 = x0 + Math.round(barW * SWEET_MIN);
        int sx1 = x0 + Math.round(barW * SWEET_MAX);
        int sweetTop = inSweet ? 0xFFFFF2A6 : 0xDDFFD670;
        int sweetBot = inSweet ? 0xFFFFB8F2 : 0xBBF49CE8;
        gui.fillGradient(sx0, y0, sx1, y0 + barH, sweetTop, sweetBot);

        // Moving luminous needle cursor (pure graphical bar — zero text clutter!)
        int cx = x0 + Mth.clamp(Math.round(cursor * (barW - 2)), 0, barW - 2);
        int needleCol = locked ? 0xFFA698C8 : (inSweet ? 0xFFFFFFFF : 0xFF9EEFFF);
        gui.fill(cx - 1, y0 - 2, cx + 3, y0 + barH + 2, inSweet ? 0x88FFE688 : 0x668CE8FF);
        gui.fill(cx, y0 - 2, cx + 2, y0 + barH + 2, needleCol);
    }

    /**
     * Triggered ONLY by a fresh Left-Click press while already holding Right-Click (and NOT in Ultimate Charge!).
     * - Tier 1: evaluates precision timing bar cursor (sweet spot = Super Stream, outside = Normal Stream; no hold auto-repeat).
     * - Tier 2 & 3: fires Super Stream immediately and enables 0.5s continuous hold-fire while LMB stays held.
     */
    public static boolean tryTriggerStreamOnLeftClick(Minecraft mc) {
        int tier = getHoldingStreamTier(mc);
        if (tier <= 0) {
            return false;
        }

        long now = Util.getMillis();
        if (now < lockoutUntilMs) {
            return true;
        }
        if (tier == 1) {
            boolean perfect = isInSweetSpot(samplePrecisionCursor(now));
            attackPressedDuringUse = false; // Tier 1 is single-click precision timing (no hold-fire auto-repeat)
            fireStreamNow(mc, now, tier, perfect);
        } else {
            attackPressedDuringUse = true;
            fireStreamNow(mc, now, tier, true);
        }
        return true;
    }

    /**
     * Called every client tick (20 TPS): ONLY while holding RMB charge on Tier 2+ (NOT Ultimate Charge)
     * AND LMB was freshly pressed during this RMB hold (`attackPressedDuringUse`), continuously unleashes
     * Super Iridescent Stream every 0.5 seconds (10 ticks)!
     */
    public static void tickHoldFire(Minecraft mc) {
        int tier = getHoldingStreamTier(mc);
        if (tier < 2 || !attackPressedDuringUse || !isHardwareAttackDown(mc)) {
            if (!isHardwareAttackDown(mc)) {
                attackPressedDuringUse = false;
            }
            holdCooldownTicks = 0;
            return;
        }
        if (holdCooldownTicks > 0) {
            holdCooldownTicks--;
            if (holdCooldownTicks > 0) {
                return;
            }
        }
        long now = Util.getMillis();
        if (now < lockoutUntilMs) {
            return;
        }
        fireStreamNow(mc, now, tier, true);
    }

    private static void fireStreamNow(Minecraft mc, long now, int tier, boolean perfect) {
        LocalPlayer player = mc.player;
        if (player == null) return;

        lastFeedbackSuper = perfect;
        feedbackUntilMs = now + 420L;
        lockoutUntilMs = now + (tier == 1 ? TIER1_LOCKOUT_MS : CLICK_LOCKOUT_MS);
        holdCooldownTicks = HOLD_INTERVAL_TICKS;

        if (perfect) {
            player.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.85F, 1.75F);
            player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.65F, 1.55F);
        } else {
            player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.70F, 1.35F);
        }

        Vec3 bowOrigin = CyreneBowDrawRenderer.computeBowLaunchOrigin(mc);
        Vec3 aimTarget = CyreneClientAimHelper.resolveScreenCenterAimPoint(mc, 84.0);
        boolean hasO = bowOrigin != null;
        boolean hasA = aimTarget != null;
        ModNetworking.sendToServer(new TriggerStreamPayload(
                perfect,
                hasO, hasO ? bowOrigin.x : 0.0, hasO ? bowOrigin.y : 0.0, hasO ? bowOrigin.z : 0.0,
                hasA, hasA ? aimTarget.x : 0.0, hasA ? aimTarget.y : 0.0, hasA ? aimTarget.z : 0.0
        ));
    }

    private static void renderFlankFlash(GuiGraphics gui, long now) {
        if (!lastFeedbackSuper || now >= feedbackUntilMs) return;
        float rem = Mth.clamp((feedbackUntilMs - now) / 420.0F, 0.0F, 1.0F);
        float env = rem * rem;
        if (env <= 0.02F) return;

        int sw = gui.guiWidth();
        int sh = gui.guiHeight();
        Matrix4f mat = gui.pose().last().pose();
        VertexConsumer vc = gui.bufferSource().getBuffer(CyreneRenderTypes.GUI_ADDITIVE);

        float glowW = sw * (0.11F * env);
        int edgeA = Math.round(82.0F * env);
        emitQuad(mat, vc, 0, 0, 128, 236, 255, edgeA, glowW, 0, 255, 230, 150, 0, glowW, sh, 255, 178, 248, 0, 0, sh, 206, 156, 255, edgeA);
        emitQuad(mat, vc, sw, 0, 255, 178, 248, edgeA, sw - glowW, 0, 255, 230, 150, 0, sw - glowW, sh, 128, 236, 255, 0, sw, sh, 128, 236, 255, edgeA);
        gui.flush();
    }

    private static void emitQuad(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, int r0, int g0, int b0, int a0,
            float x1, float y1, int r1, int g1, int b1, int a1,
            float x2, float y2, int r2, int g2, int b2, int a2,
            float x3, float y3, int r3, int g3, int b3, int a3
    ) {
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), x0, y0, 0.0F).color(r0, g0, b0, a0).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), x1, y1, 0.0F).color(r1, g1, b1, a1).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), x2, y2, 0.0F).color(r2, g2, b2, a2).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), x3, y3, 0.0F).color(r3, g3, b3, a3).endVertex();
    }
}
