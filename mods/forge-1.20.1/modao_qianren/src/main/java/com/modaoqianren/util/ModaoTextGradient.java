package com.modaoqianren.util;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.Mth;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Side-safe flowing Amethyst Violet <-> Pale Lavender <-> Moon-White / Celestial-Gold gradient text
 * for Thousand Demon Daggers (魔刀千刃), matching Firefly Sword, Castorice Scythe, and Cyrene Bow!
 */
public final class ModaoTextGradient {
    private ModaoTextGradient() {
    }

    public static MutableComponent amethystTranslated(String key, boolean bold, float linePhaseOffset, int tier, Object... args) {
        if (!FMLEnvironment.dist.isClient()) {
            return Component.translatable(key, args);
        }
        return amethystText(resolveClientString(key, args), bold, linePhaseOffset, tier);
    }

    public static MutableComponent amethystText(String text, boolean bold, float linePhaseOffset, int tier) {
        MutableComponent root = Component.empty();
        if (text == null || text.isEmpty()) {
            return root;
        }
        double timeRad = (System.currentTimeMillis() % 100_000L) * (bold ? 0.0042 : 0.0032);
        double charStep = bold ? 0.34 : 0.22;
        int[] cps = text.codePoints().toArray();
        boolean ultimate = tier >= 3;
        for (int i = 0; i < cps.length; i++) {
            String ch = new String(Character.toChars(cps[i]));
            float t = 0.5F + 0.5F * (float) Math.sin(timeRad - (i * charStep) + linePhaseOffset);
            int rgb = sampleRgb(t, bold, ultimate);
            root.append(Component.literal(ch).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(rgb)).withBold(bold)));
        }
        return root;
    }

    public static String resolveClientString(String key, Object... args) {
        String pattern = Language.getInstance().getOrDefault(key);
        if (args == null || args.length == 0) {
            return pattern;
        }
        Object[] resolved = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            resolved[i] = args[i] instanceof Component c ? c.getString() : args[i];
        }
        try {
            return String.format(pattern, resolved);
        } catch (Exception ignored) {
            return pattern;
        }
    }

    private static int sampleRgb(float t, boolean vibrant, boolean ultimate) {
        // Tier 1/2: Deep Amethyst -> Pale Lavender -> Crystal Moon White
        // Tier 3:   Royal Amethyst -> Orchid Lavender -> Warm Celestial Gold-White
        float r0 = vibrant ? 172.0F : 156.0F;
        float g0 = vibrant ? 82.0F  : 94.0F;
        float b0 = 252.0F;

        float r1 = ultimate ? 236.0F : 228.0F;
        float g1 = ultimate ? 172.0F : 174.0F;
        float b1 = 255.0F;

        float r2 = 255.0F;
        float g2 = ultimate ? 236.0F : 244.0F;
        float b2 = ultimate ? 196.0F : 255.0F;

        int r, g, b;
        if (t < 0.5F) {
            float u = t * 2.0F;
            r = Math.round(Mth.lerp(u, r0, r1));
            g = Math.round(Mth.lerp(u, g0, g1));
            b = Math.round(Mth.lerp(u, b0, b1));
        } else {
            float u = (t - 0.5F) * 2.0F;
            r = Math.round(Mth.lerp(u, r1, r2));
            g = Math.round(Mth.lerp(u, g1, g2));
            b = Math.round(Mth.lerp(u, b1, b2));
        }
        return (r << 16) | (g << 8) | b;
    }
}
