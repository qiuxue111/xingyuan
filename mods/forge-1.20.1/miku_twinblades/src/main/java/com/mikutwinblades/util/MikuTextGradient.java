package com.mikutwinblades.util;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Side-safe animated Miku-teal (#39C5BB) -> pearl-white -> soft sakura-pink (#FF6CA8) gradient styling.
 */
public final class MikuTextGradient {
    private MikuTextGradient() {
    }

    public static Component mikuTranslated(String key, boolean bold, float rowPhase) {
        if (!FMLEnvironment.dist.isClient()) {
            return Component.translatable(key);
        }
        return mikuText(Language.getInstance().getOrDefault(key), bold, rowPhase);
    }

    public static Component mikuText(String raw, boolean bold, float rowPhase) {
        MutableComponent out = Component.empty();
        float time = (System.currentTimeMillis() % 100_000L) * 0.0028F;
        int len = raw.length();
        for (int i = 0; i < len; i++) {
            char c = raw.charAt(i);
            float t = 0.5F + 0.5F * Mth.sin(time - i * 0.24F - rowPhase * 0.55F);
            int r, g, b;
            if (bold) {
                // Title: crisp pearl-white <-> luminous Miku-teal <-> tiny sakura-pink sparkle
                if (t < 0.72F) {
                    float u = t / 0.72F;
                    r = Math.round(Mth.lerp(u, 82.0F, 240.0F));
                    g = Math.round(Mth.lerp(u, 242.0F, 255.0F));
                    b = Math.round(Mth.lerp(u, 232.0F, 252.0F));
                } else {
                    float u = (t - 0.72F) / 0.28F;
                    r = Math.round(Mth.lerp(u, 240.0F, 255.0F));
                    g = Math.round(Mth.lerp(u, 255.0F, 148.0F));
                    b = Math.round(Mth.lerp(u, 252.0F, 200.0F));
                }
            } else {
                r = Math.round(Mth.lerp(t, 128.0F, 234.0F));
                g = Math.round(Mth.lerp(t, 236.0F, 250.0F));
                b = Math.round(Mth.lerp(t, 228.0F, 252.0F));
            }
            int rgb = (r << 16) | (g << 8) | b;
            out.append(Component.literal(String.valueOf(c)).withStyle(Style.EMPTY.withColor(rgb).withBold(bold)));
        }
        return out;
    }
}
