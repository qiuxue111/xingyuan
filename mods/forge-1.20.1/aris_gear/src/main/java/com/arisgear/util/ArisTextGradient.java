package com.arisgear.util;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.Mth;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Side-safe flowing Millennium Cyber-Cyan <-> Electric Ice-Blue <-> Snow-White (with subtle halo-aqua / starlight peak)
 * gradient text matching Firefly Sword, Castorice Scythe, Thousand Demon Daggers, and Cyrene Bow!
 */
public final class ArisTextGradient {
    private ArisTextGradient() {
    }

    public static MutableComponent cyberTranslated(
            String key, boolean bold, float linePhaseOffset, boolean flagship, Object... args
    ) {
        if (!FMLEnvironment.dist.isClient()) {
            return Component.translatable(key, args);
        }
        return cyberText(resolveClientString(key, args), bold, linePhaseOffset, flagship);
    }

    public static MutableComponent cyberText(String text, boolean bold, float linePhaseOffset) {
        return cyberText(text, bold, linePhaseOffset, false);
    }

    public static MutableComponent cyberText(String text, boolean bold, float linePhaseOffset, boolean flagship) {
        MutableComponent root = Component.empty();
        if (text == null || text.isEmpty()) {
            return root;
        }
        // Match ModaoTextGradient / FireflyTextGradient smooth wave cadence exactly
        double timeRad = (System.currentTimeMillis() % 100_000L) * (bold ? 0.0042 : 0.0032);
        double charStep = bold ? 0.34 : 0.22;
        int[] cps = text.codePoints().toArray();
        for (int i = 0; i < cps.length; i++) {
            String ch = new String(Character.toChars(cps[i]));
            float t = 0.5F + 0.5F * (float) Math.sin(timeRad - (i * charStep) + linePhaseOffset);
            int rgb = sampleRgb(t, bold, flagship);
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

    private static int sampleRgb(float t, boolean vibrant, boolean flagship) {
        // Millennium Armed Aris signature palette:
        // Standard armor: Electric Millennium Blue -> Luminous Halo Cyan -> Pure Snow White
        // Flagship (Railgun / Chest Core): Deep Cyber Cobalt -> Halo Aqua-Cyan -> Starlight Ice-Gold White
        float r0 = vibrant ? 58.0F : 84.0F;
        float g0 = vibrant ? 174.0F : 190.0F;
        float b0 = 255.0F;

        float r1 = flagship ? 132.0F : 144.0F;
        float g1 = flagship ? 242.0F : 236.0F;
        float b1 = 255.0F;

        float r2 = 252.0F;
        float g2 = flagship ? 250.0F : 254.0F;
        float b2 = flagship ? 226.0F : 255.0F;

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
        return (Mth.clamp(r, 0, 255) << 16) | (Mth.clamp(g, 0, 255) << 8) | Mth.clamp(b, 0, 255);
    }
}
