package com.arisgear.client;

import com.arisgear.flight.ArisClientState;
import com.arisgear.flight.ArisFlightController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.Locale;

/**
 * Clean blue-white sci-fi compact HUD bar showing remaining Aris Gear flight duration (5s / 10s / 30s / 60s),
 * progressive flight speed stage (in 3P), and full-set resonance badge.
 * Automatically steps aside while the full First-Person Fighter-Jet Cockpit HUD is active!
 */
public final class ArisFlightHud {
    private ArisFlightHud() {
    }

    public static void render(GuiGraphics gui) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.player.isSpectator()) {
            return;
        }
        if (!ArisFlightController.hasAnyArmor(mc.player)) {
            return;
        }
        if (ArisCockpitHud.isCockpitActive()) {
            return;
        }

        ArisClientState.PlayerVisualState st = ArisClientState.get(mc.player.getId());
        int maxTicks = Math.max(st.maxTicks(), ArisFlightController.computeMaxFlightTicks(mc.player));
        int energyTicks = maxTicks > 0 ? Mth.clamp(st.energyTicks(), 0, maxTicks) : 0;
        if (mc.player.isCreative() && maxTicks > 0) {
            energyTicks = maxTicks;
        }
        boolean fullSet = ArisFlightController.hasFullSet(mc.player);
        boolean flying = st.flying() || (mc.player.getAbilities().flying && maxTicks > 0);
        int stage = flying ? Mth.clamp(st.speedStage() > 0 ? st.speedStage() : 1, 1, 4) : 0;
        float ratio = maxTicks > 0 ? (float) energyTicks / (float) maxTicks : 0.0F;

        int sw = gui.guiWidth();
        int sh = gui.guiHeight();
        int barW = 120;
        int barH = 7;
        int x = sw / 2 + 100;
        int y = sh - 24;
        if (x + barW + 6 > sw) {
            x = sw - barW - 8;
        }

        Font font = mc.font;

        gui.fill(x - 4, y - 14, x + barW + 4, y + barH + 14, 0x99101826);
        int borderCol = stage >= 4 ? 0xFFFFE47A : (flying ? 0xFF66EEFF : (fullSet ? 0xFF3CB8FF : 0xFF336688));
        gui.renderOutline(x - 4, y - 14, barW + 8, barH + 28, borderCol);

        String title = Component.translatable("hud.aris_gear.flight_title").getString();
        String timeStr = maxTicks > 0
                ? String.format(Locale.ROOT, "%.1fs / %ds", energyTicks / 20.0F, maxTicks / 20)
                : Component.translatable("hud.aris_gear.helmet_only").getString();
        gui.drawString(font, title, x, y - 11, 0xFFE6FAFF, true);
        int tw = font.width(timeStr);
        gui.drawString(font, timeStr, x + barW - tw, y - 11, ratio < 0.2F && maxTicks > 0 ? 0xFFFF8866 : 0xFF7CEEFF, true);

        gui.fill(x, y, x + barW, y + barH, 0xCC0A101A);
        int fillW = Math.round(barW * ratio);
        if (fillW > 0) {
            int leftCol = stage >= 4 ? 0xFF32B8FF : (fullSet ? 0xFF1D8CFF : 0xFF2277CC);
            int rightCol = stage >= 4 ? 0xFFFFF2A8 : (flying ? 0xFFF4FEFF : 0xFF7BEBFF);
            gui.fillGradient(x, y, x + fillW, y + barH, rightCol, leftCol);
            gui.fill(x, y, x + fillW, y + 2, flying ? 0xEEFFFFFF : 0x88CCF8FF);
        }

        boolean ysmMorphed = ArisGearClient.isRenderingChibiAris(mc.player);
        String statusTag = flying
                ? Component.translatable("hud.aris_gear.stage_" + stage).getString()
                : Component.translatable(ysmMorphed ? "hud.aris_gear.status_morphed" : "hud.aris_gear.status_ready").getString();
        gui.drawString(font, statusTag, x, y + barH + 3,
                stage >= 4 ? 0xFFFFE680 : (flying ? 0xFF9DF7FF : (ysmMorphed ? 0xFF7CF4FF : 0xFFAAD8EE)), false);
        if (flying) {
            double dx = mc.player.getX() - mc.player.xo;
            double dy = mc.player.getY() - mc.player.yo;
            double dz = mc.player.getZ() - mc.player.zo;
            float spd = (float) (Math.sqrt(dx * dx + dy * dy + dz * dz) * 20.0);
            String spdTag = String.format(Locale.ROOT, "%.1fm/s", spd);
            int swt = font.width(spdTag);
            gui.drawString(font, spdTag, x + barW - swt, y + barH + 3, stage >= 4 ? 0xFFFFF09A : 0xFFC8F8FF, true);
        } else if (fullSet) {
            String badge = Component.translatable("hud.aris_gear.full_set_tag").getString();
            int bw = font.width(badge);
            gui.drawString(font, badge, x + barW - bw, y + barH + 3, 0xFFFFE066, true);
        }
    }
}
