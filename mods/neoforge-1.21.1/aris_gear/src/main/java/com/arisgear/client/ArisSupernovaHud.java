package com.arisgear.client;

import com.arisgear.item.ArisSupernovaRailgunItem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * Clean, compact Millennium cyber-glass Ultimate energy HUD for Sword of Light: Supernova (Tier 2 & Tier 3):
 * - Displays live Ultimate 『光！啊！』 energy percentage climbing smoothly from 0% to 99999%
 *   (T2: 100s post-Ultimate recharge; T3: 10s post-Ultimate recharge).
 * - Intentionally omits countdown seconds and RMB/Mouse5 hold-charge progress bars for a clean screen.
 */
public final class ArisSupernovaHud {
    private ArisSupernovaHud() {
    }

    public static void render(GuiGraphics gui) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui || player.isSpectator()) {
            return;
        }

        ItemStack main = player.getMainHandItem();
        if (!(main.getItem() instanceof ArisSupernovaRailgunItem mainGun) || mainGun.getWeaponTier() < 2) {
            return;
        }

        float partial = mc.getTimer().getGameTimeDeltaPartialTick(true);
        int sw = gui.guiWidth();
        int sh = gui.guiHeight();
        Font font = mc.font;

        boolean survivalBars = !player.isCreative() && !player.isSpectator();
        int y = survivalBars ? (sh - 58) : (sh - 44);

        int tier = mainGun.getWeaponTier();
        ArisSupernovaClientState.UltChargeReading rd =
                ArisSupernovaClientState.sampleUltCharge(player.getId(), tier, partial);
        float denyFlash = ArisSupernovaClientState.getUltDenyFlash();

        int barW = 156;
        int barH = 5;
        int x = (sw - barW) / 2;

        float pulse = 0.5F + 0.5F * Mth.sin((Util.getMillis() % 100_000L) * 0.0055F);

        // Compact translucent Millennium dark-navy glass card (no countdown row, no hold-charge bars)
        gui.fill(x - 5, y - 13, x + barW + 5, y + barH + 4, 0xA8081424);
        int borderCol;
        if (denyFlash > 0.05F) {
            int r = Math.round(Mth.lerp(denyFlash, 88.0F, 255.0F));
            int g = Math.round(Mth.lerp(denyFlash, 210.0F, 128.0F));
            int b = Math.round(Mth.lerp(denyFlash, 255.0F, 64.0F));
            borderCol = (0xEE << 24) | (r << 16) | (g << 8) | b;
        } else if (rd.activeFiring()) {
            borderCol = 0xFFFFFFFF;
        } else if (rd.ready()) {
            int g = Math.round(Mth.lerp(pulse, 224.0F, 252.0F));
            borderCol = (0xF2 << 24) | (110 << 16) | (g << 8) | 255;
        } else {
            borderCol = 0xCC3B98D8;
        }
        gui.renderOutline(x - 5, y - 13, barW + 10, barH + 17, borderCol);

        // Top row: Left title + Right 0%..99999% counter
        String title = Component.translatable(
                tier >= 3 ? "hud.aris_gear.ult_title_t3" : "hud.aris_gear.ult_title_t2"
        ).getString();
        String pctText = rd.displayPercent() + "%";
        int pctCol;
        if (denyFlash > 0.05F) {
            pctCol = 0xFFFFAA55;
        } else if (rd.activeFiring()) {
            pctCol = 0xFFFFFFFF;
        } else if (rd.ready()) {
            pctCol = pulse > 0.5F ? 0xFFFFF39C : 0xFF8CF6FF;
        } else {
            pctCol = 0xFF7EE8FF;
        }

        gui.drawString(font, title, x, y - 10, 0xFFDFF8FF, true);
        int pctW = font.width(pctText);
        gui.drawString(font, pctText, x + barW - pctW, y - 10, pctCol, true);

        // Sleek energy bar track (reflects 0% -> 99999% recharge only)
        gui.fill(x, y, x + barW, y + barH, 0xD0060D18);
        float fillFrac = rd.activeFiring() ? (0.35F + 0.65F * pulse) : rd.fraction();
        int fillW = Math.round(barW * Mth.clamp(fillFrac, 0.0F, 1.0F));
        if (fillW > 0) {
            int cTop;
            int cBot;
            if (rd.activeFiring()) {
                cTop = 0xFFFFFFFF;
                cBot = 0xFF56DCFF;
            } else if (rd.ready()) {
                cTop = 0xFFEAFBFF;
                cBot = 0xFF1AA6FF;
            } else {
                cTop = 0xFF88ECFF;
                cBot = 0xFF1B6EC8;
            }
            gui.fillGradient(x, y, x + fillW, y + barH, cTop, cBot);
            gui.fill(x, y, x + fillW, y + 1, 0xDDFFFFFF);

            if (rd.ready()) {
                float sweep = ((Util.getMillis() % 1600L) / 1600.0F);
                int sx = x + Math.round(sweep * (barW - 18));
                gui.fill(sx, y, Math.min(x + barW, sx + 18), y + barH, 0x70FFFFFF);
            }
        }
    }
}
