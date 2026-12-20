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
        int sw = gui.guiWidth();
        int sh = gui.guiHeight();
        Font font = mc.font;

        // Tier 2: only show compact Domain timer if active (NO Recollection / NO Ultimate!)
        if (tier == 2) {
            int domTicks = ClientRecollectionState.getDomainTicksLeft();
            if (domTicks > 0) {
                int sec = Math.max(1, (domTicks + 19) / 20);
                String domLabel = Component.translatable("cyrene_bow.hud.domain", sec).getString();
                gui.drawCenteredString(font, domLabel, sw / 2, sh - 54, 0xE2C4FF);
            }
            return;
        }

        // Strictly Tier 3 ONLY has the 【追忆】 Ultimate Recollection bar!
        if (tier < 3) {
            return;
        }

        int barW = 120;
        int barH = 5;
        int x0 = (sw - barW) / 2;
        int y0 = sh - 54;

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

        StringBuilder sb = new StringBuilder();
        sb.append(Component.translatable("cyrene_bow.hud.recollection", rec, thresh).getString());
        if (ultActive) {
            int sec = Math.max(1, (ClientRecollectionState.getUltTicksLeft() + 19) / 20);
            sb.append("  |  ").append(Component.translatable("cyrene_bow.hud.ult_active", sec).getString());
        } else if (ClientRecollectionState.isInRippleState()) {
            int sec = Math.max(1, (ClientRecollectionState.getRippleTicksLeft() + 19) / 20);
            sb.append("  |  ").append(Component.translatable("cyrene_bow.hud.ripple", sec).getString());
        }
        if (ClientRecollectionState.isDomainEternal()) {
            sb.append("  |  ").append(Component.translatable("cyrene_bow.hud.domain_eternal").getString());
        } else if (ClientRecollectionState.getDomainTicksLeft() > 0 && !ultActive) {
            int sec = Math.max(1, (ClientRecollectionState.getDomainTicksLeft() + 19) / 20);
            sb.append("  |  ").append(Component.translatable("cyrene_bow.hud.domain", sec).getString());
        }

        gui.drawCenteredString(font, sb.toString(), sw / 2, y0 - 12, ultActive ? 0x9EEFFF : (ready ? 0xFFE690 : 0xE6D8FF));
    }
}
