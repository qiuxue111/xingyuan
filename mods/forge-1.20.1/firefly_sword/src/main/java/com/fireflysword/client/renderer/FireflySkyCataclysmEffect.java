package com.fireflysword.client.renderer;

import com.fireflysword.entity.FireflyCataclysmEntity;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Global "天地变色" (Heaven-and-Earth Cataclysm) client visual controller for FireflyCataclysmEntity:
 * 1. ViewportEvent.ComputeFogColor: shifts world fog & horizon from Abyssal Eclipse Indigo -> Supernova Emerald-Gold!
 * 2. ViewportEvent.RenderFog: pulls dramatic apocalyptic storm fog inward during peak cataclysm.
 * 3. RenderLevelStageEvent.Stage.AFTER_SKY: dyes the ENTIRE overhead sky dome into a cosmic star-eclipse
 *    with blazing emerald-gold horizon aurora bands & swirling celestial rays!
 * 4. ViewportEvent.ComputeCameraAngles: cinematic damped earth-shattering camera shake on impact & lance strikes.
 * 5. RenderGuiEvent.Post: crisp supernova white-gold screen flash + apocalyptic domain edge vignette.
 */
public final class FireflySkyCataclysmEffect {
	private FireflySkyCataclysmEffect() {
	}

	private record ActiveCataclysm(float age, float lifetime, float strength, float flash, float shake, boolean isJust) {
	}

	private static ActiveCataclysm sampleActive(float partialTicks) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.gameRenderer == null) {
			return null;
		}
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		AABB box = AABB.ofSize(cam, 440.0, 320.0, 440.0);
		List<FireflyCataclysmEntity> list = mc.level.getEntitiesOfClass(FireflyCataclysmEntity.class, box);
		if (list.isEmpty()) {
			return null;
		}

		FireflyCataclysmEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (FireflyCataclysmEntity e : list) {
			double d2 = e.distanceToSqr(cam);
			if (d2 < bestDist) {
				bestDist = d2;
				best = e;
			}
		}
		if (best == null) {
			return null;
		}

		float distFalloff = 1.0F - Mth.clamp((float) (Math.sqrt(bestDist) - 90.0) / 140.0F, 0.0F, 1.0F);
		if (distFalloff <= 0.02F) {
			return null;
		}

		float life = Math.max(20.0F, best.getLifetime());
		float age = best.tickCount + partialTicks;
		float impact = FireflyCataclysmEntity.IMPACT_TICK;

		// Smooth eclipse envelope: rapid plunge 0..10, sustained apocalyptic reign 10..90, smooth restore 90..130
		float fadeIn = Mth.clamp(age / 10.0F, 0.0F, 1.0F);
		float fadeOut = age < (life - 38.0F)
				? 1.0F
				: Mth.clamp(1.0F - (age - (life - 38.0F)) / 38.0F, 0.0F, 1.0F);
		float strength = fadeIn * fadeOut * fadeOut * distFalloff;

		// Supernova flash spike right when the 90-block orbital beam slams down at tick 12!
		float flash = 0.0F;
		if (age >= impact && age <= impact + 22.0F) {
			float dt = (age - impact) / 22.0F;
			flash = (1.0F - dt) * (1.0F - dt) * distFalloff;
		}

		// Cinematic impact shake on main drop + smaller tremors on orbital lance impacts (24, 38, 54)
		float shake = 0.0F;
		if (age >= impact && age <= impact + 30.0F) {
			float dt = (age - impact) / 30.0F;
			shake = Math.max(shake, (1.0F - dt) * (1.0F - dt) * 1.0F);
		}
		for (float lanceTick : new float[] {24.0F, 38.0F, 54.0F}) {
			if (age >= lanceTick && age <= lanceTick + 10.0F) {
				float dt = (age - lanceTick) / 10.0F;
				shake = Math.max(shake, (1.0F - dt) * (1.0F - dt) * 0.42F);
			}
		}
		shake *= distFalloff * (best.isJust() ? 1.25F : 1.0F);

		return new ActiveCataclysm(age, life, strength, flash, shake, best.isJust());
	}

	/**
	 * 1. Shifts the world fog & horizon color into Abyssal Eclipse Indigo -> Blazing Supernova Emerald-Gold!
	 */
	public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
		if (!com.fireflysword.client.FireflyVfxSettings.skyCataclysm()) {
			return;
		}
		ActiveCataclysm cat = sampleActive((float) event.getPartialTick());
		if (cat == null || cat.strength <= 0.01F) {
			return;
		}

		// Deep cosmic abyssal teal-indigo during eclipse, igniting to radiant emerald-gold on supernova burst!
		float targetR = Mth.lerp(cat.flash, 0.04F, 0.86F);
		float targetG = Mth.lerp(cat.flash, 0.16F, 0.94F);
		float targetB = Mth.lerp(cat.flash, 0.24F, 0.72F);

		// Subtle golden-emerald horizon burn pulse during the active beam (ticks 14..75)
		float burnPulse = (cat.age > 14.0F && cat.age < 82.0F)
				? (0.22F + 0.12F * Mth.sin(cat.age * 0.25F)) * Mth.clamp(1.0F - (cat.age - 55.0F) / 27.0F, 0.0F, 1.0F)
				: 0.0F;
		targetR = Mth.clamp(targetR + burnPulse * 0.45F, 0.0F, 1.0F);
		targetG = Mth.clamp(targetG + burnPulse * 0.55F, 0.0F, 1.0F);
		targetB = Mth.clamp(targetB + burnPulse * 0.25F, 0.0F, 1.0F);

		float blend = Mth.clamp(cat.strength * 0.92F + cat.flash * 0.35F, 0.0F, 0.98F);
		event.setRed(Mth.lerp(blend, event.getRed(), targetR));
		event.setGreen(Mth.lerp(blend, event.getGreen(), targetG));
		event.setBlue(Mth.lerp(blend, event.getBlue(), targetB));
	}

	/**
	 * 2. Pulls dramatic apocalyptic storm fog closer to heighten the world-ending atmosphere.
	 */
	public static void onRenderFog(ViewportEvent.RenderFog event) {
		if (!com.fireflysword.client.FireflyVfxSettings.skyCataclysm()) {
			return;
		}
		ActiveCataclysm cat = sampleActive((float) event.getPartialTick());
		if (cat == null || cat.strength <= 0.02F) {
			return;
		}
		float farScale = Mth.lerp(cat.strength, 1.0F, 0.54F);
		float nearScale = Mth.lerp(cat.strength, 1.0F, 0.28F);
		event.scaleFarPlaneDistance(farScale);
		event.scaleNearPlaneDistance(nearScale);
		event.setCanceled(true);
	}

	/**
	 * 3. Dyes the ENTIRE overhead sky dome (zenith to horizon) at Stage.AFTER_SKY into an Abyssal Star-Eclipse
	 *    with burning emerald-gold horizon aurora and sweeping celestial light rays!
	 */
	public static void onRenderSkyDome(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) {
			return;
		}
		if (!com.fireflysword.client.FireflyVfxSettings.skyCataclysm()) {
			return;
		}
		float partialTicks = event.getPartialTick();
		ActiveCataclysm cat = sampleActive(partialTicks);
		if (cat == null || cat.strength <= 0.015F) {
			return;
		}

		Minecraft mc = Minecraft.getInstance();
		MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
		// Forge 1.20.1 exposes the stage PoseStack instead of NeoForge 1.21's getModelViewMatrix().
		// At AFTER_SKY the top pose carries the camera rotation used for the dome vertices.
		Matrix4f mat = event.getPoseStack() != null
				? new Matrix4f(event.getPoseStack().last().pose())
				: new Matrix4f();

		float rDome = 110.0F;
		int segs = 24;

		// Pass 1 (SKY_VEIL): Full-hemisphere dark cosmic abyssal dome (zenith pitch-indigo -> glowing teal horizon!)
		VertexConsumer veilVc = buffer.getBuffer(FireflyRenderTypes.SKY_VEIL);
		int zenA = Math.round(cat.strength * 226.0F);
		int midA = Math.round(cat.strength * 200.0F);
		int horA = Math.round(cat.strength * 165.0F);

		int zenR = Math.round(Mth.lerp(cat.flash, 4.0F, 85.0F));
		int zenG = Math.round(Mth.lerp(cat.flash, 12.0F, 175.0F));
		int zenB = Math.round(Mth.lerp(cat.flash, 28.0F, 165.0F));

		int horR = Math.round(Mth.lerp(cat.flash, 18.0F, 245.0F));
		int horG = Math.round(Mth.lerp(cat.flash, 86.0F, 248.0F));
		int horB = Math.round(Mth.lerp(cat.flash, 108.0F, 185.0F));

		float yBot = -22.0F;
		float yMid = 34.0F;
		float yTop = 95.0F;
		float rMid = rDome * 0.78F;

		for (int i = 0; i < segs; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / segs);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / segs);
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
			float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

			// Lower horizon -> mid sky band
			veilVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), c0 * rDome, yBot, s0 * rDome).color(horR, horG, horB, horA).endVertex();
			veilVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), c0 * rMid, yMid, s0 * rMid).color(zenR + 6, zenG + 20, zenB + 26, midA).endVertex();
			veilVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), c1 * rMid, yMid, s1 * rMid).color(zenR + 6, zenG + 20, zenB + 26, midA).endVertex();
			veilVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), c1 * rDome, yBot, s1 * rDome).color(horR, horG, horB, horA).endVertex();

			// Mid sky -> zenith cosmic cap
			veilVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), c0 * rMid, yMid, s0 * rMid).color(zenR + 6, zenG + 20, zenB + 26, midA).endVertex();
			veilVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), 0.0F, yTop, 0.0F).color(zenR, zenG, zenB, zenA).endVertex();
			veilVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), 0.0F, yTop, 0.0F).color(zenR, zenG, zenB, zenA).endVertex();
			veilVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), c1 * rMid, yMid, s1 * rMid).color(zenR + 6, zenG + 20, zenB + 26, midA).endVertex();
		}
		buffer.endLastBatch();

		// Pass 2 (SKY_ADDITIVE): Burning Emerald-Gold Supernova Horizon Aurora Curtain + Sweeping Sky Rays!
		VertexConsumer addVc = buffer.getBuffer(FireflyRenderTypes.SKY_ADDITIVE);
		float auroraIntensity = cat.strength * (0.68F + 0.32F * Mth.sin(cat.age * 0.16F)) + cat.flash * 0.65F;
		int aurPeakA = Mth.clamp(Math.round(auroraIntensity * 145.0F), 0, 235);
		int aurR = cat.isJust ? 248 : 88;
		int aurG = cat.isJust ? 228 : 246;
		int aurB = cat.isJust ? 132 : 224;

		for (int i = 0; i < segs; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / segs);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / segs);
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
			float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

			float wave0 = 0.65F + 0.35F * Mth.sin(a0 * 5.0F + cat.age * 0.12F);
			float wave1 = 0.65F + 0.35F * Mth.sin(a1 * 5.0F + cat.age * 0.12F);
			float topH0 = 28.0F + 24.0F * wave0;
			float topH1 = 28.0F + 24.0F * wave1;

			// Glowing horizon aurora band rising smoothly from horizon -> 0 at upper sky
			addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), c0 * rDome, -8.0F, s0 * rDome).color(aurR, aurG, aurB, 0).endVertex();
			addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), c0 * rDome, 6.0F, s0 * rDome).color(aurR, aurG, aurB, Math.round(aurPeakA * wave0)).endVertex();
			addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), c1 * rDome, 6.0F, s1 * rDome).color(aurR, aurG, aurB, Math.round(aurPeakA * wave1)).endVertex();
			addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), c1 * rDome, -8.0F, s1 * rDome).color(aurR, aurG, aurB, 0).endVertex();

			addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), c0 * rDome, 6.0F, s0 * rDome).color(aurR, aurG, aurB, Math.round(aurPeakA * wave0)).endVertex();
			addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), c0 * rDome, topH0, s0 * rDome).color(48, 224, 236, 0).endVertex();
			addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), c1 * rDome, topH1, s1 * rDome).color(48, 224, 236, 0).endVertex();
			addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), c1 * rDome, 6.0F, s1 * rDome).color(aurR, aurG, aurB, Math.round(aurPeakA * wave1)).endVertex();
		}
		buffer.endLastBatch();
	}

	/**
	 * 4. Applies cinematic damped impact tremor to the camera when the sky splits & orbital lances hit!
	 */
	public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
		if (!com.fireflysword.client.FireflyVfxSettings.cameraShake()) {
			return;
		}
		ActiveCataclysm cat = sampleActive((float) event.getPartialTick());
		if (cat == null || cat.shake <= 0.01F) {
			return;
		}
		float t = cat.age * 2.9F;
		float amp = cat.shake * 2.45F;
		float yawShake = Mth.sin(t * 1.7F) * amp;
		float pitchShake = Mth.cos(t * 2.3F) * amp * 0.85F;
		float rollShake = Mth.sin(t * 1.3F + 1.1F) * amp * 1.15F;

		event.setYaw(event.getYaw() + yawShake);
		event.setPitch(event.getPitch() + pitchShake);
		event.setRoll(event.getRoll() + rollShake);
	}

	/**
	 * 5. Brief blinding supernova screen flash + subtle cosmic-eclipse border vignette during the cataclysm!
	 */
	public static void onRenderScreenOverlay(RenderGuiEvent.Post event) {
		if (!com.fireflysword.client.FireflyVfxSettings.skyCataclysm()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.hideGui) {
			return;
		}
		float partialTicks = event.getPartialTick();
		ActiveCataclysm cat = sampleActive(partialTicks);
		if (cat == null) {
			return;
		}

		GuiGraphics gui = event.getGuiGraphics();
		int sw = gui.guiWidth();
		int sh = gui.guiHeight();
		Matrix4f mat = gui.pose().last().pose();
		MultiBufferSource.BufferSource buffer = gui.bufferSource();

		// A. Full-screen supernova flash right on impact (fades swiftly so combat stays readable!)
		if (cat.flash > 0.02F) {
			VertexConsumer addVc = buffer.getBuffer(FireflyRenderTypes.GUI_ADDITIVE);
			int flashA = Math.round(cat.flash * cat.flash * 175.0F);
			int r = cat.isJust ? 255 : 210;
			int g = 255;
			int b = cat.isJust ? 220 : 246;
			addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), 0.0F, 0.0F, 0.0F).color(r, g, b, flashA).endVertex();
			addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), 0.0F, (float) sh, 0.0F).color(r, g, b, flashA).endVertex();
			addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), (float) sw, (float) sh, 0.0F).color(r, g, b, flashA).endVertex();
			addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), (float) sw, 0.0F, 0.0F).color(r, g, b, flashA).endVertex();
			gui.flush();
		}

		// B. Dramatic cosmic-eclipse perimeter border glow around all 4 screen edges
		if (cat.strength > 0.05F) {
			VertexConsumer addVc = buffer.getBuffer(FireflyRenderTypes.GUI_ADDITIVE);
			int edgeA = Math.round(cat.strength * 72.0F);
			int er = cat.isJust ? 255 : 64;
			int eg = cat.isJust ? 218 : 235;
			int eb = cat.isJust ? 118 : 228;
			float bandX = sw * 0.14F;
			float bandY = sh * 0.14F;

			// Top edge
			quad(mat, addVc, 0, 0, er, eg, eb, edgeA, 0, bandY, er, eg, eb, 0, sw, bandY, er, eg, eb, 0, sw, 0, er, eg, eb, edgeA);
			// Bottom edge
			quad(mat, addVc, 0, sh - bandY, er, eg, eb, 0, 0, sh, er, eg, eb, edgeA, sw, sh, er, eg, eb, edgeA, sw, sh - bandY, er, eg, eb, 0);
			// Left edge
			quad(mat, addVc, 0, 0, er, eg, eb, edgeA, 0, sh, er, eg, eb, edgeA, bandX, sh, er, eg, eb, 0, bandX, 0, er, eg, eb, 0);
			// Right edge
			quad(mat, addVc, sw - bandX, 0, er, eg, eb, 0, sw - bandX, sh, er, eg, eb, 0, sw, sh, er, eg, eb, edgeA, sw, 0, er, eg, eb, edgeA);
			gui.flush();
		}
	}

	private static void quad(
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
}
