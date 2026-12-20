package com.cyrenebow.client;

import com.cyrenebow.client.renderer.CyreneBowDrawRenderer;
import com.cyrenebow.client.renderer.CyreneRenderTypes;
import com.cyrenebow.item.CyreneBowOriginItem;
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
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/**
 * Infinite Right-Click Charge -> Left-Click Click OR Hold Continuous Stream Controller for Tier 2 & Tier 3 Cyrene's Bow!
 * - Single Left-Click while holding Right-Click immediately unleashes a detached Super Iridescent Stream (never cancels charge!).
 * - Holding Left-Click while holding Right-Click continuously fires Super Iridescent Streams every 0.5 seconds (10 ticks)!
 */
public final class CyrenePrecisionBar {
    private static final long CLICK_LOCKOUT_MS = 360L;   // crisp single-click anti-double-trigger guard
    private static final int HOLD_INTERVAL_TICKS = 10;   // exact 0.50s (10 ticks @ 20 TPS) continuous hold-fire cadence

    private static long lockoutUntilMs = 0L;
    private static long feedbackUntilMs = 0L;
    private static int holdCooldownTicks = 0;

    private CyrenePrecisionBar() {
    }

    public static void reset() {
        lockoutUntilMs = 0L;
        feedbackUntilMs = 0L;
        holdCooldownTicks = 0;
    }

    public static void onAttackReleased() {
        holdCooldownTicks = 0;
    }

    private static boolean isHoldingStreamBow(Minecraft mc) {
        LocalPlayer player = mc.player;
        return player != null
                && mc.screen == null
                && player.isUsingItem()
                && player.getUseItem().getItem() instanceof CyreneBowOriginItem bow
                && bow.getTier() >= 2;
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
        boolean holdingStreamBow = player.isUsingItem()
                && player.getUseItem().getItem() instanceof CyreneBowOriginItem bow
                && bow.getTier() >= 2
                && player.getTicksUsingItem() >= 3;

        if (holdingStreamBow) {
            int sw = gui.guiWidth();
            int sh = gui.guiHeight();
            boolean locked = now < lockoutUntilMs;
            Component msg = (now < feedbackUntilMs)
                    ? Component.translatable("cyrene_bow.hud.stream_super")
                    : Component.translatable("cyrene_bow.hud.tier2_free_flow");
            gui.drawCenteredString(mc.font, msg, sw / 2, sh / 2 + 24, locked ? 0xB8A8D8 : 0xFFE886);
        }

        renderFlankFlash(gui, now);
    }

    /**
     * Triggered by Left-Click press while holding Right-Click (NEVER cancels Right-Click charging!).
     * Fires immediately and primes 0.5s (10-tick) continuous hold-fire while LMB remains held.
     */
    public static boolean tryTriggerStreamOnLeftClick(Minecraft mc) {
        if (!isHoldingStreamBow(mc)) {
            return false;
        }

        long now = Util.getMillis();
        if (now < lockoutUntilMs) {
            return true;
        }
        fireStreamNow(mc, now);
        return true;
    }

    /**
     * Called every client tick (20 TPS): while holding RMB charge on Tier 2+ AND holding LMB,
     * continuously unleashes Super Iridescent Stream every 0.5 seconds (exact 10 ticks)!
     */
    public static void tickHoldFire(Minecraft mc) {
        if (!isHardwareAttackDown(mc)) {
            holdCooldownTicks = 0;
            return;
        }
        if (!isHoldingStreamBow(mc)) {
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
        fireStreamNow(mc, now);
    }

    private static void fireStreamNow(Minecraft mc, long now) {
        LocalPlayer player = mc.player;
        if (player == null) return;

        feedbackUntilMs = now + 420L;
        lockoutUntilMs = now + CLICK_LOCKOUT_MS;
        holdCooldownTicks = HOLD_INTERVAL_TICKS;

        player.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.85F, 1.75F);
        player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.65F, 1.55F);

        Vec3 bowOrigin = CyreneBowDrawRenderer.computeBowLaunchOrigin(mc);
        if (bowOrigin != null) {
            PacketDistributor.sendToServer(new TriggerStreamPayload(true, true, bowOrigin.x, bowOrigin.y, bowOrigin.z));
        } else {
            PacketDistributor.sendToServer(new TriggerStreamPayload(true, false, 0.0, 0.0, 0.0));
        }
    }

    private static void renderFlankFlash(GuiGraphics gui, long now) {
        if (now >= feedbackUntilMs) return;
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
        vc.addVertex(mat, x0, y0, 0.0F).setColor(r0, g0, b0, a0);
        vc.addVertex(mat, x1, y1, 0.0F).setColor(r1, g1, b1, a1);
        vc.addVertex(mat, x2, y2, 0.0F).setColor(r2, g2, b2, a2);
        vc.addVertex(mat, x3, y3, 0.0F).setColor(r3, g3, b3, a3);
    }
}
