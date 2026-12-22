package com.fireflysword.client.renderer;

import com.fireflysword.item.FireflyResonantSwordItem;
import com.fireflysword.item.FireflyUltimateSwordItem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.IItemDecorator;
import org.joml.Matrix4f;

/**
 * Live animated slot VFX decorator for both Firefly Swords in every inventory, hotbar, chest,
 * and creative tab slot!
 * Renders purely with additive blending (SRC_ALPHA, ONE) so it illuminates and shimmers over
 * the high-clarity 64x64 sword icon without ever covering or muddying the blade silhouette:
 * 1. Soft breathing ice-blue / aqua additive slot glow halo
 * 2. Smooth diagonal blue-white crystal sheen sweeping from hilt to blade tip
 * 3. Twinkling 4-point optical starlight glints at the blade tip & crossguard core
 * 4. Subtle luminous animated corner accents (upgraded Starlight Overdrive sword)
 */
public final class FireflyItemDecorator implements IItemDecorator {
	public static final FireflyItemDecorator INSTANCE = new FireflyItemDecorator();

	private FireflyItemDecorator() {
	}

	@Override
	public boolean render(GuiGraphics gui, Font font, ItemStack stack, int xOffset, int yOffset) {
		if (!com.fireflysword.client.FireflyVfxSettings.itemGlow()) {
			return false;
		}
		boolean ultimate = stack.getItem() instanceof FireflyUltimateSwordItem;
		boolean upgraded = stack.getItem() instanceof FireflyResonantSwordItem;

		// Smooth time-based animation (slightly offset by slot position so multiple swords don't blink in lockstep)
		float t = (Util.getMillis() % 120_000L) * 0.001F;
		float phaseOffset = (xOffset * 0.07F + yOffset * 0.11F);
		float breathe = 0.5F + 0.5F * Mth.sin(t * (ultimate ? 3.4F : 2.6F) + phaseOffset);

		gui.pose().pushPose();
		gui.pose().translate(0.0F, 0.0F, 200.0F);
		Matrix4f mat = gui.pose().last().pose();
		MultiBufferSource.BufferSource buffer = gui.bufferSource();

		float x0 = xOffset;
		float y0 = yOffset;
		float cx = x0 + 8.0F;
		float cy = y0 + 8.0F;

		// 1. Soft breathing additive aura orb centered over the blade
		VertexConsumer orbVc = buffer.getBuffer(FireflyRenderTypes.guiAdditiveGlow(GlassVfxHelper.GLOW_ORB_TEX));
		int orbAlpha = Math.round((ultimate ? 105.0F : (upgraded ? 76.0F : 52.0F)) + breathe * (ultimate ? 48.0F : (upgraded ? 38.0F : 26.0F)));
		drawGlowSprite(mat, orbVc, cx + 0.5F, cy - 0.5F, ultimate ? 11.8F : (upgraded ? 10.5F : 9.2F), 0.0F,
				ultimate ? Math.round(Mth.lerp(breathe, 98.0F, 255.0F)) : (upgraded ? 108 : 82),
				ultimate ? Math.round(Mth.lerp(breathe, 224.0F, 236.0F)) : (upgraded ? 228 : 218),
				ultimate ? Math.round(Mth.lerp(breathe, 255.0F, 155.0F)) : 255,
				orbAlpha);
		gui.flush();

		// 2. Diagonal blue-white crystal sheen sweep + subtle luminous corner accents (upgraded/ultimate swords)
		VertexConsumer addVc = buffer.getBuffer(FireflyRenderTypes.GUI_ADDITIVE);
		renderDiagonalSheen(mat, addVc, x0, y0, t, phaseOffset, upgraded);
		if (upgraded) {
			renderCornerAccents(mat, addVc, x0, y0, breathe, ultimate);
		}
		gui.flush();

		// 3. Twinkling 4-point optical starlight sparkles on blade tip & SAM crossguard core
		VertexConsumer starVc = buffer.getBuffer(FireflyRenderTypes.guiAdditiveGlow(GlassVfxHelper.STAR_FLARE_TEX));
		float tipTwinkle = (float) Math.pow(0.5F + 0.5F * Mth.sin(t * 3.8F + phaseOffset), 2.2);
		float coreTwinkle = (float) Math.pow(0.5F + 0.5F * Mth.sin(t * 3.1F + phaseOffset + 2.1F), 2.2);

		// Tip ice-white starlight glint (top-right of diagonal sword)
		int tipA = Math.round((ultimate ? 110.0F : (upgraded ? 75.0F : 45.0F)) + tipTwinkle * (ultimate ? 145.0F : (upgraded ? 165.0F : 120.0F)));
		float tipR = (ultimate ? 4.5F : (upgraded ? 3.8F : 3.0F)) + tipTwinkle * 2.1F;
		drawGlowSprite(mat, starVc, x0 + 13.0F, y0 + 3.0F, tipR, t * 1.1F, 232, 250, 255, tipA);

		// Crossguard core starlight glint (blazing supernova gold on Ultimate; champagne gold on Overdrive; ice-cyan on Base)
		int coreA = Math.round((ultimate ? 120.0F : (upgraded ? 85.0F : 35.0F)) + coreTwinkle * (ultimate ? 135.0F : (upgraded ? 155.0F : 95.0F)));
		float coreR = (ultimate ? 4.6F : (upgraded ? 3.6F : 2.5F)) + coreTwinkle * 1.9F;
		drawGlowSprite(mat, starVc, x0 + 5.6F, y0 + 10.6F, coreR, -t * 1.3F,
				upgraded ? 255 : 155, upgraded ? 238 : 238, upgraded ? (ultimate ? 148 : 185) : 255, coreA);

		// Extra orbiting celestial wing glint for Final Form Ultimate Sword!
		if (ultimate) {
			float orbitAng = t * 2.2F + phaseOffset;
			float ox = cx + Mth.cos(orbitAng) * 5.8F;
			float oy = cy + Mth.sin(orbitAng) * 5.8F;
			drawGlowSprite(mat, starVc, ox, oy, 2.8F + breathe * 1.1F, t * 2.5F, 175, 240, 255, Math.round(135.0F + breathe * 95.0F));
		}
		gui.flush();

		gui.pose().popPose();
		return false;
	}

	/**
	 * Sweeps a delicate diagonal ice-white sheen strip smoothly across the 16x16 slot every ~2.6s.
	 */
	private static void renderDiagonalSheen(
			Matrix4f mat, VertexConsumer vc,
			float x0, float y0, float t, float phaseOffset, boolean upgraded
	) {
		float cycle = (t * 0.40F + phaseOffset * 0.15F) % 1.0F;
		if (cycle > 0.42F) {
			return;
		}
		float p = cycle / 0.42F; // 0..1 sweep across slot
		float env = Mth.sin(p * (float) Math.PI);
		int peakA = Math.round(env * (upgraded ? 98.0F : 68.0F));
		if (peakA <= 4) {
			return;
		}

		// Clip cleanly inside the 16x16 slot box [x0+0.5 .. x0+15.5, y0+0.5 .. y0+15.5]
		float s = Mth.lerp(p, 2.0F, 14.0F);
		float band = 2.4F;
		float lx0 = Mth.clamp(s - band, 0.5F, 15.5F);
		float lx1 = Mth.clamp(s,        0.5F, 15.5F);
		float lx2 = Mth.clamp(s + band, 0.5F, 15.5F);

		// Diagonal light ribbon sweeping bottom-left -> top-right along the sword axis
		float yMid = 16.0F - s;
		float ly0 = Mth.clamp(yMid + band, 0.5F, 15.5F);
		float ly1 = Mth.clamp(yMid,        0.5F, 15.5F);
		float ly2 = Mth.clamp(yMid - band, 0.5F, 15.5F);

		// Leading soft fade-in -> bright center -> trailing soft fade-out (strictly within slot bounds)
		emitQuad(mat, vc,
				x0 + lx0, y0 + ly0, 120, 225, 255, 0,
				x0 + lx1, y0 + ly1, 240, 252, 255, peakA,
				x0 + Mth.clamp(lx1 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly1 + 1.8F, 0.5F, 15.5F), 240, 252, 255, peakA,
				x0 + Mth.clamp(lx0 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly0 + 1.8F, 0.5F, 15.5F), 120, 225, 255, 0);
		emitQuad(mat, vc,
				x0 + lx1, y0 + ly1, 240, 252, 255, peakA,
				x0 + lx2, y0 + ly2, 120, 225, 255, 0,
				x0 + Mth.clamp(lx2 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly2 + 1.8F, 0.5F, 15.5F), 120, 225, 255, 0,
				x0 + Mth.clamp(lx1 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly1 + 1.8F, 0.5F, 15.5F), 240, 252, 255, peakA);
	}

	/**
	 * Draws crisp 1px glowing ice-blue/white corner ticks framing the upgraded Starlight Overdrive slot.
	 */
	private static void renderCornerAccents(Matrix4f mat, VertexConsumer vc, float x0, float y0, float breathe, boolean ultimate) {
		int a = Math.round((ultimate ? 110.0F : 78.0F) + breathe * (ultimate ? 95.0F : 72.0F));
		int r = ultimate ? Math.round(Mth.lerp(breathe, 118.0F, 255.0F)) : Math.round(Mth.lerp(breathe, 92.0F, 215.0F));
		int g = ultimate ? Math.round(Mth.lerp(breathe, 224.0F, 242.0F)) : Math.round(Mth.lerp(breathe, 212.0F, 248.0F));
		int b = ultimate ? Math.round(Mth.lerp(breathe, 255.0F, 168.0F)) : 255;
		float len = ultimate ? 4.5F : 3.5F;
		float th = ultimate ? 1.0F : 0.85F;

		// Top-left corner
		rect(mat, vc, x0, y0, x0 + len, y0 + th, r, g, b, a);
		rect(mat, vc, x0, y0, x0 + th, y0 + len, r, g, b, a);
		// Top-right corner
		rect(mat, vc, x0 + 16.0F - len, y0, x0 + 16.0F, y0 + th, r, g, b, a);
		rect(mat, vc, x0 + 16.0F - th, y0, x0 + 16.0F, y0 + len, r, g, b, a);
		// Bottom-left corner
		rect(mat, vc, x0, y0 + 16.0F - th, x0 + len, y0 + 16.0F, r, g, b, a);
		rect(mat, vc, x0, y0 + 16.0F - len, x0 + th, y0 + 16.0F, r, g, b, a);
		// Bottom-right corner
		rect(mat, vc, x0 + 16.0F - len, y0 + 16.0F - th, x0 + 16.0F, y0 + 16.0F, r, g, b, a);
		rect(mat, vc, x0 + 16.0F - th, y0 + 16.0F - len, x0 + 16.0F, y0 + 16.0F, r, g, b, a);
	}

	private static void rect(Matrix4f mat, VertexConsumer vc, float x0, float y0, float x1, float y1, int r, int g, int b, int a) {
		emitQuad(mat, vc, x0, y0, r, g, b, a, x0, y1, r, g, b, a, x1, y1, r, g, b, a, x1, y0, r, g, b, a);
	}

	private static void emitQuad(
			Matrix4f mat, VertexConsumer vc,
			float x0, float y0, int r0, int g0, int b0, int a0,
			float x1, float y1, int r1, int g1, int b1, int a1,
			float x2, float y2, int r2, int g2, int b2, int a2,
			float x3, float y3, int r3, int g3, int b3, int a3
	) {
		vc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x0, y0, 0.0F).color(r0, g0, b0, a0).endVertex();
		vc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x1, y1, 0.0F).color(r1, g1, b1, a1).endVertex();
		vc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x2, y2, 0.0F).color(r2, g2, b2, a2).endVertex();
		vc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x3, y3, 0.0F).color(r3, g3, b3, a3).endVertex();
	}

	private static void drawGlowSprite(
			Matrix4f mat, VertexConsumer vc,
			float cx, float cy, float r, float rotRad,
			int red, int green, int blue, int alpha
	) {
		if (alpha <= 3) {
			return;
		}
		float c = Mth.cos(rotRad), s = Mth.sin(rotRad);
		float x0 = cx + (-r * c - -r * s), y0 = cy + (-r * s + -r * c);
		float x1 = cx + (-r * c - +r * s), y1 = cy + (-r * s + +r * c);
		float x2 = cx + (+r * c - +r * s), y2 = cy + (+r * s + +r * c);
		float x3 = cx + (+r * c - -r * s), y3 = cy + (+r * s + -r * c);

		vc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x0, y0, 0.0F).color(red, green, blue, alpha).uv(0.0F, 0.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
		vc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x1, y1, 0.0F).color(red, green, blue, alpha).uv(0.0F, 1.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
		vc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x2, y2, 0.0F).color(red, green, blue, alpha).uv(1.0F, 1.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
		vc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x3, y3, 0.0F).color(red, green, blue, alpha).uv(1.0F, 0.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
	}
}
