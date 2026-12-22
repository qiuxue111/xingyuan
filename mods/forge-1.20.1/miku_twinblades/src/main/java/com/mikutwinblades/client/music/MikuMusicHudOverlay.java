package com.mikutwinblades.client.music;

import com.mikutwinblades.MikuTwinBladesMod;
import com.mikutwinblades.client.MikuTwinBladesClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;

/**
 * Compact, unobtrusive top-right glass rhythm card showing active custom song, BPM,
 * live weapon speed multiplier (0.75x..1.75x), and a 10-bar dancing Miku equalizer.
 * Stays completely away from center screen and only appears while holding the blades or playing music!
 */
public final class MikuMusicHudOverlay {
    public static final ResourceLocation LAYER_ID = MikuTwinBladesMod.id("music_rhythm_hud");

    private MikuMusicHudOverlay() {
    }

    /** Forge 1.20.1 equivalent of NeoForge's RegisterGuiLayersEvent + VanillaGuiLayers.HOTBAR. */
    public static void onRegisterGuiOverlays(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "music_rhythm_hud", MikuMusicHudOverlay::render);
    }

    private static void render(ForgeGui gui, GuiGraphics gfx, float partialTick, int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui) {
            return;
        }
        boolean playing = MikuMusicEngine.isActivelyPlaying();
        boolean loading = MikuMusicEngine.isLoading();
        // Only show the top-right mini music player while music is actively playing/loading — keeps screen 100% clean otherwise!
        if (!playing && !loading) {
            return;
        }

        Font font = mc.font;
        int sw = gfx.guiWidth();
        int cardW = 148;
        int cardH = 38;
        int x = sw - cardW - 8;
        int y = 8;

        float pulse = MikuMusicEngine.getLivePulse();
        float energy = MikuMusicEngine.getSmoothedEnergy();
        float speed = MikuMusicEngine.getLiveSpeedMult();

        // Frosted dark glass backing with live pulsing Miku-teal -> sakura-pink border
        int bgCol = 0xAA0A161D;
        int borderCol = blendRgb(0x39C5BB, 0xFF6FA8, Mth.clamp(pulse * 0.75F + energy * 0.25F, 0.0F, 1.0F)) | 0xE0000000;
        gfx.fill(x, y, x + cardW, y + cardH, bgCol);
        gfx.fill(x, y, x + cardW, y + 1, borderCol);
        gfx.fill(x, y + cardH - 1, x + cardW, y + cardH, borderCol);
        gfx.fill(x, y, x + 1, y + cardH, borderCol);
        gfx.fill(x + cardW - 1, y, x + cardW, y + cardH, borderCol);

        // Top row: track title + playing icon
        String icon = loading ? "◌ " : (playing ? "▶ " : "♪ ");
        String title = icon + MikuMusicEngine.getDisplayTitle();
        String trimmedTitle = font.plainSubstrByWidth(title, cardW - 10);
        gfx.drawString(font, trimmedTitle, x + 5, y + 4, playing ? 0xE6FFFC : 0xA8C8C8, false);

        // Bottom left: BPM + live speed multiplier
        String bpmPart = playing
                ? String.format("%.0f BPM %s", MikuMusicEngine.getEffectiveBpm(), MikuMusicEngine.getTuningBadge())
                : "[M]播放 [O]曲库";
        gfx.drawString(font, bpmPart, x + 5, y + 16, 0x99DDE0, false);

        String spdStr = String.format("x%.2f", speed);
        int spdCol = (speed >= 1.25F) ? 0xFF88C2 : ((speed >= 1.02F) ? 0x5CF2E6 : 0xB8D8D8);
        gfx.drawString(font, spdStr, x + cardW - font.width(spdStr) - 5, y + 16, spdCol, false);

        // 10-bar compact miniature equalizer synced to live 32-band FFT spectrum!
        int eqX = x + 5;
        int eqBaseY = y + cardH - 5;
        int bars = 10;
        int barW = 5;
        int barGap = 2;
        float[] spec32 = MikuMusicEngine.getLiveSpectrum32();
        for (int i = 0; i < bars; i++) {
            int band = Math.min(31, i * 3 + 1);
            float level = playing
                    ? Mth.clamp(0.10F + spec32[band] * 0.90F, 0.10F, 1.0F)
                    : Mth.clamp(0.12F + spec32[band] * 0.22F, 0.10F, 0.40F);
            int bh = Math.max(1, Math.round(level * 9.0F));
            int bx = eqX + i * (barW + barGap);
            int col = blendRgb(0x39C5BB, 0xFF7BB8, (float) i / (bars - 1)) | 0xEA000000;
            gfx.fill(bx, eqBaseY - bh, bx + barW, eqBaseY, col);
        }

        // Progress hairline across right half of bottom strip
        int progX = eqX + bars * (barW + barGap) + 4;
        int progW = (x + cardW - 5) - progX;
        if (progW > 10) {
            int py = eqBaseY - 2;
            gfx.fill(progX, py, progX + progW, py + 2, 0x55305058);
            int fillW = Math.round(progW * MikuMusicEngine.getProgress01());
            if (fillW > 0) {
                gfx.fill(progX, py, progX + fillW, py + 2, 0xEE5CF2E6);
            }
        }

        // Minimal Sound Domain timer strip beneath top-right music card ONLY when Sound Domain is active
        float domSec = MikuTwinBladesClient.getActiveDomainRemainingSec();
        if (domSec > 0.1F) {
            int totalS = Math.round(domSec);
            int mins = totalS / 60;
            int secs = totalS % 60;
            String statusLine = String.format("♪ %d:%02d", mins, secs);
            int sy = y + cardH + 3;
            gfx.fill(x, sy, x + cardW, sy + 13, 0x990A1E24);
            gfx.fill(x, sy, x + cardW, sy + 1, 0xCC5CF2E6);
            gfx.drawString(font, statusLine, x + 5, sy + 3, 0x72FFF2, false);
        }
    }

    private static int blendRgb(int c1, int c2, float t) {
        int r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        int r2 = (c2 >> 16) & 0xFF, g2 = (c2 >> 8) & 0xFF, b2 = c2 & 0xFF;
        int r = Math.round(Mth.lerp(t, r1, r2));
        int g = Math.round(Mth.lerp(t, g1, g2));
        int b = Math.round(Mth.lerp(t, b1, b2));
        return (r << 16) | (g << 8) | b;
    }
}
