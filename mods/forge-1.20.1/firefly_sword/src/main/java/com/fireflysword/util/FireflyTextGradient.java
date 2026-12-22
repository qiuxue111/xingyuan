package com.fireflysword.util;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.Mth;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Pure side-safe animated Blue-White flowing gradient text generator (蓝白流光渐变).
 * On the client, computes per-character RGB sine-wave colors from System.currentTimeMillis()
 * every render frame so sword titles and tooltips shimmer smoothly at 60~240 FPS!
 * On dedicated servers, falls back cleanly to standard translatable components.
 */
public final class FireflyTextGradient {
	private FireflyTextGradient() {
	}

	/**
	 * Resolves a translation key (with optional plain format args) and applies a flowing
	 * Glacier-Blue <-> Pure-White shimmer gradient across every character.
	 */
	public static MutableComponent blueWhiteTranslated(
			String translationKey,
			boolean bold,
			float linePhaseOffset,
			Object... args
	) {
		if (!FMLEnvironment.dist.isClient()) {
			return Component.translatable(translationKey, args);
		}
		String raw = resolveClientString(translationKey, args);
		return blueWhiteText(raw, bold, linePhaseOffset);
	}

	/**
	 * Builds a per-codepoint flowing Blue-White gradient component from literal text.
	 */
	public static MutableComponent blueWhiteText(String text, boolean bold, float linePhaseOffset) {
		MutableComponent root = Component.empty();
		if (text == null || text.isEmpty()) {
			return root;
		}

		// Smooth time wave (wrapped safely every 100s to preserve double precision)
		double timeRad = (System.currentTimeMillis() % 100_000L) * (bold ? 0.0044 : 0.0034);
		double charStep = bold ? 0.34 : 0.22;

		int[] cps = text.codePoints().toArray();
		for (int i = 0; i < cps.length; i++) {
			String ch = new String(Character.toChars(cps[i]));
			double phase = timeRad - (i * charStep) + linePhaseOffset;
			// Smooth 0..1 wave flowing left-to-right across the text
			float t = 0.5F + 0.5F * (float) Math.sin(phase);
			int rgb = sampleBlueWhiteRgb(t, bold);
			Style style = Style.EMPTY.withColor(TextColor.fromRgb(rgb)).withBold(bold);
			root.append(Component.literal(ch).withStyle(style));
		}
		return root;
	}

	/**
	 * Resolves a localized string on the client cleanly using the active Language table.
	 */
	public static String resolveClientString(String key, Object... args) {
		String pattern = Language.getInstance().getOrDefault(key);
		if (args == null || args.length == 0) {
			return pattern;
		}
		Object[] resolved = new Object[args.length];
		for (int i = 0; i < args.length; i++) {
			if (args[i] instanceof Component comp) {
				resolved[i] = comp.getString();
			} else {
				resolved[i] = args[i];
			}
		}
		try {
			return String.format(pattern, resolved);
		} catch (Exception ignored) {
			return pattern;
		}
	}

	/**
	 * 3-stop luminous Glacier Blue -> Ice Sky Blue -> Pure Snow White gradient!
	 */
	private static int sampleBlueWhiteRgb(float t, boolean vibrantTitle) {
		// Stop 0 (Sky Blue) -> Stop 0.5 (Ice Cyan-Blue) -> Stop 1.0 (Pure Luminous White)
		int r0 = vibrantTitle ? 68 : 92;
		int g0 = vibrantTitle ? 182 : 196;
		int b0 = 255;

		int r1 = vibrantTitle ? 156 : 178;
		int g1 = vibrantTitle ? 228 : 234;
		int b1 = 255;

		int r2 = vibrantTitle ? 255 : 246;
		int g2 = vibrantTitle ? 255 : 252;
		int b2 = 255;

		int r, g, b;
		if (t < 0.5F) {
			float f = t * 2.0F;
			r = Math.round(Mth.lerp(f, r0, r1));
			g = Math.round(Mth.lerp(f, g0, g1));
			b = Math.round(Mth.lerp(f, b0, b1));
		} else {
			float f = (t - 0.5F) * 2.0F;
			r = Math.round(Mth.lerp(f, r1, r2));
			g = Math.round(Mth.lerp(f, g1, g2));
			b = Math.round(Mth.lerp(f, b1, b2));
		}
		return (Mth.clamp(r, 0, 255) << 16) | (Mth.clamp(g, 0, 255) << 8) | Mth.clamp(b, 0, 255);
	}
}
