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
 * Clean blue-white sci-fi HUD bar showing remaining Aris Gear flight duration (5s / 10s / 30s / 60s),
 * full-set resonance badge, and active Steve/Aris model toggle indicator.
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

        ArisClientState.PlayerVisualState st = ArisClientState.get(mc.player.getId());
        int maxTicks = Math.max(st.maxTicks(), ArisFlightController.computeMaxFlightTicks(mc.player));
        int energyTicks = maxTicks > 0 ? Mth.clamp(st.energyTicks(), 0, maxTicks) : 0;
        if (mc.player.isCreative() && maxTicks > 0) {
            energyTicks = maxTicks;
        }
        boolean fullSet = ArisFlightController.hasFullSet(mc.player);
        float ratio = maxTicks > 0 ? (float) energyTicks / (float) maxTicks : 0.0F;

        int sw = gui.guiWidth();
        int sh = gui.guiHeight();
        int barW = 112;
        int barH = 7;
        // Positioned cleanly to the right of the hotbar without overlapping vanilla health/armor/hunger
        int x = sw / 2 + 100;
        int y = sh - 24;
        if (x + barW + 6 > sw) {
            x = sw - barW - 8;
        }

        Font font = mc.font;

        // Outer translucent dark tech frame
        gui.fill(x - 4, y - 14, x + barW + 4, y + barH + 14, 0x99101826);
        int borderCol = st.flying() ? 0xFF66EEFF : (fullSet ? 0xFF3CB8FF : 0xFF336688);
        gui.renderOutline(x - 4, y - 14, barW + 8, barH + 28, borderCol);

        // Header line: title + remaining seconds
        String title = Component.translatable("hud.aris_gear.flight_title").getString();
        String timeStr = maxTicks > 0
                ? String.format(Locale.ROOT, "%.1fs / %ds", energyTicks / 20.0F, maxTicks / 20)
                : "0s (仅头盔)";
        gui.drawString(font, title, x, y - 11, 0xFFE6FAFF, true);
        int tw = font.width(timeStr);
        gui.drawString(font, timeStr, x + barW - tw, y - 11, ratio < 0.2F && maxTicks > 0 ? 0xFFFF8866 : 0xFF7CEEFF, true);

        // Bar track
        gui.fill(x, y, x + barW, y + barH, 0xCC0A101A);
        int fillW = Math.round(barW * ratio);
        if (fillW > 0) {
            // Blue-to-white energy gradient bar
            int leftCol = fullSet ? 0xFF1D8CFF : 0xFF2277CC;
            int rightCol = st.flying() ? 0xFFF4FEFF : 0xFF7BEBFF;
            gui.fillGradient(x, y, x + fillW, y + barH, rightCol, leftCol);
            // Bright white top specular highlight
            gui.fill(x, y, x + fillW, y + 2, st.flying() ? 0xEEFFFFFF : 0x88CCF8FF);
        }

        // Bottom line: mode indicator + full-set badge
        String modeTag = st.arisAvatarMode() ? "[V] 爱丽丝OBJ" : "[V] 史蒂夫浮游";
        gui.drawString(font, modeTag, x, y + barH + 3, 0xFFAAD8EE, false);
        if (fullSet) {
            String badge = "60s全套";
            int bw = font.width(badge);
            gui.drawString(font, badge, x + barW - bw, y + barH + 3, 0xFFFFE066, true);
        }
    }
}
