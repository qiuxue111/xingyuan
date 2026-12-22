package com.cyrenebow.client;

import com.cyrenebow.core.ClientRecollectionState;
import com.cyrenebow.item.CyreneBowOriginItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * Unified HUD for Cyrene's Bow:
 * 1. Tier 2 & Tier 3: Live Precision Charge Bar (精准条) below crosshair during infinite RMB charging!
 * 2. Tier 3 ONLY: 【追忆】 Recollection Ultimate Bar, 【往昔的涟漪】 timer, and 【来世的乐土】 Domain indicator!
 * 3. Tier 2: Compact 【来世的乐土】 Domain active indicator when deployed.
 */
public final class CyreneHudOverlay {
    private CyreneHudOverlay() {
    }

    public static void render(GuiGraphics gui) {
        // Always update & draw precision bar + fading Perfect JUST flank shimmer
        CyrenePrecisionBar.updateAndRender(gui);

        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.options.hideGui) return;

        CyreneBowOriginItem bow = null;
        if (player.getMainHandItem().getItem() instanceof CyreneBowOriginItem b) {
            bow = b;
        } else if (player.getOffhandItem().getItem() instanceof CyreneBowOriginItem b) {
            bow = b;
        }
        if (bow == null) return;

        int tier = bow.getTier();
        // Strictly Tier 3 ONLY shows the pure graphical Recollection bar (zero text subtitles!)
        if (tier < 3) {
            return;
        }

        int sw = gui.guiWidth();
        int sh = gui.guiHeight();
        int barW = 112;
        int barH = 4;
        int x0 = (sw - barW) / 2;
        int y0 = (player.isCreative() || player.isSpectator()) ? (sh - 38) : (sh - 54);

        int rec = ClientRecollectionState.getRecollection();
        int thresh = ClientRecollectionState.getThreshold();
        float frac = Mth.clamp(rec / (float) Math.max(1, thresh), 0.0F, 1.0F);
        boolean ultActive = ClientRecollectionState.isUltimateActive();
        boolean ready = ClientRecollectionState.isUltimateReady();

        gui.fill(x0 - 2, y0 - 2, x0 + barW + 2, y0 + barH + 2, 0xA8160E28);
        int borderCol = ultActive ? 0xFF9CE8FF : (ready ? 0xFFF7D57E : 0xCC9A84F0);
        gui.fill(x0 - 2, y0 - 2, x0 + barW + 2, y0 - 1, borderCol);
        gui.fill(x0 - 2, y0 + barH + 1, x0 + barW + 2, y0 + barH + 2, borderCol);

        int fillW = Math.round(barW * frac);
        if (fillW > 0) {
            int colStart = ultActive ? 0xFF9EEFFF : (ready ? 0xFFFFE588 : 0xFF7CE8FF);
            int colEnd = ultActive ? 0xFFE8A8FF : (ready ? 0xFFFFB8F2 : 0xFFD89EFF);
            gui.fillGradient(x0, y0, x0 + fillW, y0 + barH, colStart, colEnd);
        }
    }
}
