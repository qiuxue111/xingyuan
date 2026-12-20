package com.cyrenebow.util;

import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.Mth;

/**
 * Animated cyan -> iridescent lavender -> champagne-gold tooltip text gradient matching Cyrene's crystal bow palette!
 */
public final class CyreneTextGradient {
    private CyreneTextGradient() {
    }

    public static Component starlightText(String text, boolean title, float phaseShift, int tier) {
        if (text == null || text.isEmpty()) {
            return Component.empty();
        }
        float time = (Util.getMillis() % 120_000L) * 0.0022F;
        MutableComponent out = Component.empty();
        int len = text.length();
        for (int i = 0; i < len; i++) {
            char ch = text.charAt(i);
            float t = (len <= 1) ? 0.0F : (i / (float) (len - 1));
            float wave = 0.5F + 0.5F * Mth.sin((t * 3.8F - time + phaseShift));
            int rgb = sampleColor(wave, tier, title);
            Style style = Style.EMPTY.withColor(TextColor.fromRgb(rgb)).withBold(title);
            out.append(Component.literal(String.valueOf(ch)).withStyle(style));
        }
        return out;
    }

    private static int sampleColor(float t, int tier, boolean title) {
        if (tier >= 3 && title) {
            // Cyan -> Lavender -> Champagne-Gold
            if (t < 0.5F) {
                return lerpRgb(0x88EEFF, 0xE2B2FF, t * 2.0F);
            }
            return lerpRgb(0xE2B2FF, 0xFFE28A, (t - 0.5F) * 2.0F);
        }
        if (tier >= 2) {
            // Ice Cyan -> Orchid Violet -> Sakura Pink
            if (t < 0.5F) {
                return lerpRgb(0x7CEBFF, 0xD2A4FF, t * 2.0F);
            }
            return lerpRgb(0xD2A4FF, 0xFFB8EC, (t - 0.5F) * 2.0F);
        }
        // Tier 1: Soft Pearl White -> Lavender
        return lerpRgb(0xF6ECFF, 0xC69CFF, t);
    }

    private static int lerpRgb(int c0, int c1, float f) {
        f = Mth.clamp(f, 0.0F, 1.0F);
        int r0 = (c0 >> 16) & 0xFF, g0 = (c0 >> 8) & 0xFF, b0 = c0 & 0xFF;
        int r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        int r = Math.round(Mth.lerp(f, r0, r1));
        int g = Math.round(Mth.lerp(f, g0, g1));
        int b = Math.round(Mth.lerp(f, b0, b1));
        return (r << 16) | (g << 8) | b;
    }
}
