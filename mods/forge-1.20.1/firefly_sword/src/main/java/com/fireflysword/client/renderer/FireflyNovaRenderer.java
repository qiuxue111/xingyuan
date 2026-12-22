package com.fireflysword.client.renderer;

import com.fireflysword.entity.FireflyNovaEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * Firefly Sword v2.5.0 Volumetric Crystal Glass & Additive Bloom renderer for FireflyNovaEntity:
 * Strictly batched per RenderType pass (GLASS_CRYSTAL -> ADDITIVE_LIGHT -> ADDITIVE_GLASS_EDGE -> Billboard Glows)
 * so MC 1.21.1 MultiBufferSource non-fixed buffers never flush mid-pass!
 */
public class FireflyNovaRenderer extends EntityRenderer<FireflyNovaEntity> {
	private static final int RING_SEGMENTS = 24;
	private static final int PILLAR_SEGMENTS = 16;

	// Deterministic dramatic angles for the 7 crisscrossing 3D Judgement Cut rift slashes
	private static final float[][] RIFT_SLASH_PRESETS = {
			{  18.0F,  28.0F, -32.0F, 0.00F,  0.95F },
			{ 112.0F, -24.0F,  42.0F, 0.08F,  1.25F },
			{ 205.0F,  35.0F, -50.0F, 0.16F,  1.05F },
			{ 295.0F, -32.0F,  24.0F, 0.24F,  1.45F },
			{  64.0F,  16.0F,  62.0F, 0.32F,  0.80F },
			{ 158.0F, -40.0F, -28.0F, 0.40F,  1.55F },
			{ 252.0F,  22.0F, -65.0F, 0.48F,  1.15F },
	};

	public FireflyNovaRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.0F;
	}

	@Override
	public void render(
			FireflyNovaEntity entity,
			float entityYaw,
			float partialTicks,
			PoseStack poseStack,
			MultiBufferSource buffer,
			int packedLight
	) {
		int lifetime = Math.max(1, entity.getLifetime());
		float age = entity.tickCount + partialTicks;
		float frac = Mth.clamp(age / (float) lifetime, 0.0F, 1.0F);
		float easeOut = 1.0F - (1.0F - frac) * (1.0F - frac) * (1.0F - frac);

		float fadeIn = Mth.clamp(frac * 7.0F, 0.0F, 1.0F);
		float fadeOut = frac < 0.32F
				? 1.0F
				: Mth.clamp(1.0F - ((frac - 0.32F) / 0.68F) * ((frac - 0.32F) / 0.68F), 0.0F, 1.0F);
		float fadeAlpha = fadeIn * fadeOut;
		if (fadeAlpha <= 0.02F) {
			return;
		}

		float maxR = Math.max(1.2F, entity.getMaxRadius());
		int mode = entity.getMode();
		Quaternionf camRot = this.entityRenderDispatcher.cameraOrientation();

		if (mode == FireflyNovaEntity.MODE_SUPER_BREAK) {
			renderSuperBreak(poseStack, buffer, camRot, maxR, age, frac, easeOut, fadeAlpha);
		} else {
			renderDyingStarCut(poseStack, buffer, camRot, maxR, age, frac, easeOut, fadeAlpha);
		}
	}

	private static void renderSuperBreak(
			PoseStack poseStack,
			MultiBufferSource buffer,
			Quaternionf camRot,
			float maxR,
			float age,
			float frac,
			float easeOut,
			float fadeAlpha
	) {
		float r = Mth.lerp(easeOut, 0.48F, maxR);
		float bandMain = 0.22F * (1.0F - 0.35F * frac);

		// Pass 1 (GLASS_CRYSTAL): Ground crystal torus + tilted inner crystal ring + 8 glass shards
		VertexConsumer glassVc = buffer.getBuffer(FireflyRenderTypes.GLASS_CRYSTAL);
		poseStack.pushPose();
		poseStack.translate(0.0, 0.16, 0.0);
		poseStack.mulPose(Axis.YP.rotationDegrees(frac * 120.0F));
		renderShockRingGlass(poseStack.last(), glassVc, r, bandMain, 0.10F, 64, 240, 226, fadeAlpha);
		poseStack.popPose();

		poseStack.pushPose();
		poseStack.translate(0.0, 0.58 + easeOut * 0.28, 0.0);
		poseStack.mulPose(Axis.XP.rotationDegrees(26.0F));
		poseStack.mulPose(Axis.YP.rotationDegrees(-frac * 200.0F));
		renderShockRingGlass(poseStack.last(), glassVc, r * 0.64F, 0.13F, 0.065F, 118, 250, 224, fadeAlpha * 0.80F);
		poseStack.popPose();

		renderBurstShardsGlass(poseStack.last(), glassVc, 8, r * 0.88F, 0.25F + easeOut * 0.85F, age, 0.11F, 72, 244, 226, fadeAlpha);

		// Pass 2 (ADDITIVE_LIGHT): Smooth radial additive bloom skirts + shard core glows
		VertexConsumer addVc = buffer.getBuffer(FireflyRenderTypes.ADDITIVE_LIGHT);
		poseStack.pushPose();
		poseStack.translate(0.0, 0.16, 0.0);
		poseStack.mulPose(Axis.YP.rotationDegrees(frac * 120.0F));
		renderShockRingAdditive(poseStack.last().pose(), addVc, r, bandMain, 64, 240, 226, fadeAlpha);
		poseStack.popPose();

		poseStack.pushPose();
		poseStack.translate(0.0, 0.58 + easeOut * 0.28, 0.0);
		poseStack.mulPose(Axis.XP.rotationDegrees(26.0F));
		poseStack.mulPose(Axis.YP.rotationDegrees(-frac * 200.0F));
		renderShockRingAdditive(poseStack.last().pose(), addVc, r * 0.64F, 0.13F, 118, 250, 224, fadeAlpha * 0.80F);
		poseStack.popPose();

		renderBurstShardsGlow(poseStack.last().pose(), addVc, 8, r * 0.88F, 0.25F + easeOut * 0.85F, age, 0.11F, fadeAlpha);

		// Pass 3 (ADDITIVE_GLASS_EDGE): Glowing specular crystal ring rims
		VertexConsumer lineVc = buffer.getBuffer(FireflyRenderTypes.ADDITIVE_GLASS_EDGE);
		poseStack.pushPose();
		poseStack.translate(0.0, 0.16, 0.0);
		poseStack.mulPose(Axis.YP.rotationDegrees(frac * 120.0F));
		renderShockRingEdges(poseStack.last(), lineVc, r, bandMain, 0.10F, fadeAlpha);
		poseStack.popPose();

		poseStack.pushPose();
		poseStack.translate(0.0, 0.58 + easeOut * 0.28, 0.0);
		poseStack.mulPose(Axis.XP.rotationDegrees(26.0F));
		poseStack.mulPose(Axis.YP.rotationDegrees(-frac * 200.0F));
		renderShockRingEdges(poseStack.last(), lineVc, r * 0.64F, 0.13F, 0.065F, fadeAlpha * 0.80F);
		poseStack.popPose();

		// Pass 4 & 5: Central Optical Gaussian Bloom Orb & 4-Point Starlight Flare
		float flashFade = Mth.clamp(1.0F - frac * 1.45F, 0.0F, 1.0F);
		GlassVfxHelper.renderBillboardGlow(
				poseStack, buffer, camRot, GlassVfxHelper.GLOW_ORB_TEX,
				0.0F, 0.55F, 0.0F, maxR * (0.45F + 0.35F * easeOut), 0.0F,
				72, 248, 228, Math.round(fadeAlpha * 165.0F)
		);
		GlassVfxHelper.renderBillboardGlow(
				poseStack, buffer, camRot, GlassVfxHelper.STAR_FLARE_TEX,
				0.0F, 0.60F, 0.0F, maxR * 0.72F * (0.55F + 0.45F * easeOut), frac * 55.0F,
				242, 255, 248, Math.round(flashFade * 235.0F)
		);
	}

	private static void renderDyingStarCut(
			PoseStack poseStack,
			MultiBufferSource buffer,
			Quaternionf camRot,
			float maxR,
			float age,
			float frac,
			float easeOut,
			float fadeAlpha
	) {
		float r = Mth.lerp(easeOut, 0.75F, maxR);
		float bandGround = 0.30F * (1.05F - 0.35F * frac);
		float pillarH = 6.2F * Mth.clamp(easeOut * 1.22F, 0.18F, 1.0F);
		float pillarR = maxR * 0.28F * (1.06F - 0.38F * frac);

		// =========================================================================
		// Pass 1 (GLASS_CRYSTAL): Ground Ring + Twin Orbital Rings + Hollow Glass Pillar + Rift Slash Bevels + 12 Shards
		// =========================================================================
		VertexConsumer glassVc = buffer.getBuffer(FireflyRenderTypes.GLASS_CRYSTAL);

		poseStack.pushPose();
		poseStack.translate(0.0, 0.16, 0.0);
		poseStack.mulPose(Axis.YP.rotationDegrees(frac * 95.0F));
		renderShockRingGlass(poseStack.last(), glassVc, r, bandGround, 0.13F, 64, 242, 224, fadeAlpha);
		poseStack.popPose();

		poseStack.pushPose();
		poseStack.translate(0.0, 1.25, 0.0);
		poseStack.pushPose();
		poseStack.mulPose(Axis.XP.rotationDegrees(52.0F));
		poseStack.mulPose(Axis.ZP.rotationDegrees(26.0F));
		poseStack.mulPose(Axis.YP.rotationDegrees(frac * 230.0F));
		renderShockRingGlass(poseStack.last(), glassVc, r * 0.78F, 0.17F, 0.085F, 82, 248, 226, fadeAlpha * 0.88F);
		poseStack.popPose();
		poseStack.pushPose();
		poseStack.mulPose(Axis.XP.rotationDegrees(-52.0F));
		poseStack.mulPose(Axis.ZP.rotationDegrees(-26.0F));
		poseStack.mulPose(Axis.YP.rotationDegrees(-frac * 250.0F));
		renderShockRingGlass(poseStack.last(), glassVc, r * 0.70F, 0.15F, 0.075F, 140, 255, 220, fadeAlpha * 0.84F);
		poseStack.popPose();
		poseStack.popPose();

		renderGlassPillarShell(poseStack.last(), glassVc, pillarR, pillarH, frac, fadeAlpha);

		for (float[] p : RIFT_SLASH_PRESETS) {
			float slashFrac = (frac - p[3]) / 0.42F;
			if (slashFrac <= 0.0F || slashFrac >= 1.0F) {
				continue;
			}
			float slashEase = 1.0F - (1.0F - slashFrac) * (1.0F - slashFrac);
			float slashFade = Mth.sin(slashFrac * (float) Math.PI);
			poseStack.pushPose();
			poseStack.translate(0.0, p[4], 0.0);
			poseStack.mulPose(Axis.YP.rotationDegrees(p[0] + slashEase * 48.0F));
			poseStack.mulPose(Axis.XP.rotationDegrees(p[1]));
			poseStack.mulPose(Axis.ZP.rotationDegrees(p[2]));
			renderRiftSlashGlass(poseStack.last(), glassVc, r * (0.68F + 0.24F * slashEase), slashFade * fadeAlpha);
			poseStack.popPose();
		}

		renderBurstShardsGlass(poseStack.last(), glassVc, 12, r * 0.82F, 0.40F + easeOut * 2.2F, age, 0.15F, 92, 248, 224, fadeAlpha);

		// =========================================================================
		// Pass 2 (ADDITIVE_LIGHT): Ring Bloom Skirts + Pillar Light Core & Helical Ribbons + Rift Light Arcs + Shard Glows
		// =========================================================================
		VertexConsumer addVc = buffer.getBuffer(FireflyRenderTypes.ADDITIVE_LIGHT);

		poseStack.pushPose();
		poseStack.translate(0.0, 0.16, 0.0);
		poseStack.mulPose(Axis.YP.rotationDegrees(frac * 95.0F));
		renderShockRingAdditive(poseStack.last().pose(), addVc, r, bandGround, 64, 242, 224, fadeAlpha);
		poseStack.popPose();

		poseStack.pushPose();
		poseStack.translate(0.0, 1.25, 0.0);
		poseStack.pushPose();
		poseStack.mulPose(Axis.XP.rotationDegrees(52.0F));
		poseStack.mulPose(Axis.ZP.rotationDegrees(26.0F));
		poseStack.mulPose(Axis.YP.rotationDegrees(frac * 230.0F));
		renderShockRingAdditive(poseStack.last().pose(), addVc, r * 0.78F, 0.17F, 82, 248, 226, fadeAlpha * 0.88F);
		poseStack.popPose();
		poseStack.pushPose();
		poseStack.mulPose(Axis.XP.rotationDegrees(-52.0F));
		poseStack.mulPose(Axis.ZP.rotationDegrees(-26.0F));
		poseStack.mulPose(Axis.YP.rotationDegrees(-frac * 250.0F));
		renderShockRingAdditive(poseStack.last().pose(), addVc, r * 0.70F, 0.15F, 140, 255, 220, fadeAlpha * 0.84F);
		poseStack.popPose();
		poseStack.popPose();

		renderPillarAdditiveCoreAndHelix(poseStack.last().pose(), addVc, pillarR, pillarH, frac, fadeAlpha);

		for (float[] p : RIFT_SLASH_PRESETS) {
			float slashFrac = (frac - p[3]) / 0.42F;
			if (slashFrac <= 0.0F || slashFrac >= 1.0F) {
				continue;
			}
			float slashEase = 1.0F - (1.0F - slashFrac) * (1.0F - slashFrac);
			float slashFade = Mth.sin(slashFrac * (float) Math.PI);
			poseStack.pushPose();
			poseStack.translate(0.0, p[4], 0.0);
			poseStack.mulPose(Axis.YP.rotationDegrees(p[0] + slashEase * 48.0F));
			poseStack.mulPose(Axis.XP.rotationDegrees(p[1]));
			poseStack.mulPose(Axis.ZP.rotationDegrees(p[2]));
			renderRiftSlashAdditive(poseStack.last().pose(), addVc, r * (0.68F + 0.24F * slashEase), slashFade * fadeAlpha);
			poseStack.popPose();
		}

		renderBurstShardsGlow(poseStack.last().pose(), addVc, 12, r * 0.82F, 0.40F + easeOut * 2.2F, age, 0.15F, fadeAlpha);

		// =========================================================================
		// Pass 3 (ADDITIVE_GLASS_EDGE): Glowing Specular Crystal Rim Highlights on all 3 Torus Rings
		// =========================================================================
		VertexConsumer lineVc = buffer.getBuffer(FireflyRenderTypes.ADDITIVE_GLASS_EDGE);

		poseStack.pushPose();
		poseStack.translate(0.0, 0.16, 0.0);
		poseStack.mulPose(Axis.YP.rotationDegrees(frac * 95.0F));
		renderShockRingEdges(poseStack.last(), lineVc, r, bandGround, 0.13F, fadeAlpha);
		poseStack.popPose();

		poseStack.pushPose();
		poseStack.translate(0.0, 1.25, 0.0);
		poseStack.pushPose();
		poseStack.mulPose(Axis.XP.rotationDegrees(52.0F));
		poseStack.mulPose(Axis.ZP.rotationDegrees(26.0F));
		poseStack.mulPose(Axis.YP.rotationDegrees(frac * 230.0F));
		renderShockRingEdges(poseStack.last(), lineVc, r * 0.78F, 0.17F, 0.085F, fadeAlpha * 0.88F);
		poseStack.popPose();
		poseStack.pushPose();
		poseStack.mulPose(Axis.XP.rotationDegrees(-52.0F));
		poseStack.mulPose(Axis.ZP.rotationDegrees(-26.0F));
		poseStack.mulPose(Axis.YP.rotationDegrees(-frac * 250.0F));
		renderShockRingEdges(poseStack.last(), lineVc, r * 0.70F, 0.15F, 0.075F, fadeAlpha * 0.84F);
		poseStack.popPose();
		poseStack.popPose();

		// =========================================================================
		// Pass 4 & 5: Central Volumetric Starlight Nova Bloom Orb & Twin Diffraction Star Flares
		// =========================================================================
		float coreBurst = Mth.clamp(1.0F - frac * 1.15F, 0.0F, 1.0F);
		GlassVfxHelper.renderBillboardGlow(
				poseStack, buffer, camRot, GlassVfxHelper.GLOW_ORB_TEX,
				0.0F, 1.25F, 0.0F, maxR * (0.65F + 0.45F * easeOut), 0.0F,
				78, 250, 224, Math.round(fadeAlpha * 185.0F)
		);
		GlassVfxHelper.renderBillboardGlow(
				poseStack, buffer, camRot, GlassVfxHelper.STAR_FLARE_TEX,
				0.0F, 1.25F, 0.0F, maxR * (0.85F + 0.45F * easeOut), frac * 70.0F,
				244, 255, 246, Math.round(coreBurst * 245.0F)
		);
		GlassVfxHelper.renderBillboardGlow(
				poseStack, buffer, camRot, GlassVfxHelper.STAR_FLARE_TEX,
				0.0F, 1.25F, 0.0F, maxR * 0.58F * (0.80F + 0.35F * easeOut), -frac * 95.0F + 45.0F,
				155, 255, 232, Math.round(fadeAlpha * 185.0F)
		);
	}

	private static void renderShockRingGlass(
			PoseStack.Pose pose, VertexConsumer glassVc,
			float radius, float halfBand, float halfHeight,
			int gR, int gG, int gB, float fadeAlpha
	) {
		float rOuter = radius + halfBand;
		float rInner = Math.max(0.08F, radius - halfBand);
		for (int i = 0; i < RING_SEGMENTS; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / RING_SEGMENTS);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / RING_SEGMENTS);
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
			float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c0 * rOuter, 0.0F, s0 * rOuter, c0 * radius, +halfHeight, s0 * radius,
					c1 * radius, +halfHeight, s1 * radius, c1 * rOuter, 0.0F, s1 * rOuter,
					gR, gG, gB, 0.22F, fadeAlpha);
			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c0 * radius, +halfHeight, s0 * radius, c0 * rInner, 0.0F, s0 * rInner,
					c1 * rInner, 0.0F, s1 * rInner, c1 * radius, +halfHeight, s1 * radius,
					gR, gG, gB, 0.18F, fadeAlpha);
			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c1 * rOuter, 0.0F, s1 * rOuter, c1 * radius, -halfHeight, s1 * radius,
					c0 * radius, -halfHeight, s0 * radius, c0 * rOuter, 0.0F, s0 * rOuter,
					gR, gG, gB, 0.20F, fadeAlpha);
			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c1 * radius, -halfHeight, s1 * radius, c1 * rInner, 0.0F, s1 * rInner,
					c0 * rInner, 0.0F, s0 * rInner, c0 * radius, -halfHeight, s0 * radius,
					gR, gG, gB, 0.16F, fadeAlpha);
		}
	}

	private static void renderShockRingAdditive(
			Matrix4f mat, VertexConsumer addVc,
			float radius, float halfBand,
			int gR, int gG, int gB, float fadeAlpha
	) {
		float rGlowOuter = radius + halfBand * 2.45F;
		float rGlowInner = Math.max(0.04F, radius - halfBand * 2.25F);
		int crestA = Math.round(fadeAlpha * 185.0F);
		for (int i = 0; i < RING_SEGMENTS; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / RING_SEGMENTS);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / RING_SEGMENTS);
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
			float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c0 * radius,     0.0F, s0 * radius,     230, 255, 246, crestA,
					c0 * rGlowOuter, 0.0F, s0 * rGlowOuter, gR,  gG,  gB,  0,
					c1 * rGlowOuter, 0.0F, s1 * rGlowOuter, gR,  gG,  gB,  0,
					c1 * radius,     0.0F, s1 * radius,     230, 255, 246, crestA);
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c0 * rGlowInner, 0.0F, s0 * rGlowInner, gR,  gG,  gB,  0,
					c0 * radius,     0.0F, s0 * radius,     230, 255, 246, crestA,
					c1 * radius,     0.0F, s1 * radius,     230, 255, 246, crestA,
					c1 * rGlowInner, 0.0F, s1 * rGlowInner, gR,  gG,  gB,  0);
		}
	}

	private static void renderShockRingEdges(
			PoseStack.Pose pose, VertexConsumer lineVc,
			float radius, float halfBand, float halfHeight, float fadeAlpha
	) {
		float rOuter = radius + halfBand;
		int lineA = Math.round(fadeAlpha * 210.0F);
		for (int i = 0; i < RING_SEGMENTS; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / RING_SEGMENTS);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / RING_SEGMENTS);
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
			float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

			GlassVfxHelper.emitGlassEdgeLine(pose, lineVc, c0 * rOuter, 0.0F, s0 * rOuter, c1 * rOuter, 0.0F, s1 * rOuter, 235, 255, 248, lineA);
			GlassVfxHelper.emitGlassEdgeLine(pose, lineVc, c0 * radius, +halfHeight, s0 * radius, c1 * radius, +halfHeight, s1 * radius, 175, 255, 244, Math.round(lineA * 0.65F));
		}
	}

	private static void renderGlassPillarShell(
			PoseStack.Pose pose, VertexConsumer glassVc,
			float outerR, float height, float frac, float fadeAlpha
	) {
		float yMid = height * 0.42F;
		for (int i = 0; i < PILLAR_SEGMENTS; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / PILLAR_SEGMENTS) + frac * 1.4F;
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / PILLAR_SEGMENTS) + frac * 1.4F;
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
			float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c0 * outerR, 0.05F, s0 * outerR,
					c0 * outerR, yMid,  s0 * outerR,
					c1 * outerR, yMid,  s1 * outerR,
					c1 * outerR, 0.05F, s1 * outerR,
					56, 232, 224, 0.14F, fadeAlpha * 0.85F);
			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c0 * outerR, yMid,   s0 * outerR,
					c0 * outerR * 0.72F, height, s0 * outerR * 0.72F,
					c1 * outerR * 0.72F, height, s1 * outerR * 0.72F,
					c1 * outerR, yMid,   s1 * outerR,
					72, 240, 230, 0.08F, fadeAlpha * 0.55F);
		}
	}

	private static void renderPillarAdditiveCoreAndHelix(
			Matrix4f mat, VertexConsumer addVc,
			float outerR, float height, float frac, float fadeAlpha
	) {
		float innerR = outerR * 0.46F;
		float haloR = outerR * 1.48F;
		float yMid = height * 0.42F;

		int coreBaseA = Math.round(fadeAlpha * 165.0F);
		int coreMidA  = Math.round(fadeAlpha * 115.0F);
		int haloA     = Math.round(fadeAlpha * 68.0F);

		for (int i = 0; i < PILLAR_SEGMENTS; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / PILLAR_SEGMENTS) + frac * 1.4F;
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / PILLAR_SEGMENTS) + frac * 1.4F;
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
			float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c0 * innerR, 0.05F, s0 * innerR, 238, 255, 248, coreBaseA,
					c0 * innerR, yMid,  s0 * innerR, 145, 255, 236, coreMidA,
					c1 * innerR, yMid,  s1 * innerR, 145, 255, 236, coreMidA,
					c1 * innerR, 0.05F, s1 * innerR, 238, 255, 248, coreBaseA);
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c0 * innerR, yMid,   s0 * innerR, 145, 255, 236, coreMidA,
					c0 * innerR * 0.45F, height, s0 * innerR * 0.45F, 56, 228, 224, 0,
					c1 * innerR * 0.45F, height, s1 * innerR * 0.45F, 56, 228, 224, 0,
					c1 * innerR, yMid,   s1 * innerR, 145, 255, 236, coreMidA);

			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c0 * haloR, 0.05F, s0 * haloR, 56, 236, 224, haloA,
					c0 * haloR * 1.12F, height * 0.85F, s0 * haloR * 1.12F, 36, 185, 212, 0,
					c1 * haloR * 1.12F, height * 0.85F, s1 * haloR * 1.12F, 36, 185, 212, 0,
					c1 * haloR, 0.05F, s1 * haloR, 56, 236, 224, haloA);
		}

		int helixSteps = 18;
		float ribbonHalfH = 0.16F;
		for (int h = 0; h < 2; h++) {
			float phase = h * (float) Math.PI + frac * 5.5F;
			for (int i = 0; i < helixSteps; i++) {
				float u0 = i / (float) helixSteps;
				float u1 = (i + 1) / (float) helixSteps;
				float ang0 = phase + u0 * (float) Math.PI * 2.8F;
				float ang1 = phase + u1 * (float) Math.PI * 2.8F;
				float rad0 = outerR * (1.12F - 0.18F * u0);
				float rad1 = outerR * (1.12F - 0.18F * u1);
				float y0 = u0 * height * 0.92F;
				float y1 = u1 * height * 0.92F;

				int a0 = Math.round(fadeAlpha * Mth.sin(u0 * (float) Math.PI) * 195.0F);
				int a1 = Math.round(fadeAlpha * Mth.sin(u1 * (float) Math.PI) * 195.0F);

				GlassVfxHelper.emitAdditiveQuad(mat, addVc,
						Mth.cos(ang0) * rad0, y0 - ribbonHalfH, Mth.sin(ang0) * rad0, 225, 255, 246, a0,
						Mth.cos(ang0) * rad0, y0 + ribbonHalfH, Mth.sin(ang0) * rad0, 128, 252, 232, a0,
						Mth.cos(ang1) * rad1, y1 + ribbonHalfH, Mth.sin(ang1) * rad1, 128, 252, 232, a1,
						Mth.cos(ang1) * rad1, y1 - ribbonHalfH, Mth.sin(ang1) * rad1, 225, 255, 246, a1);
			}
		}
	}

	private static void renderRiftSlashGlass(PoseStack.Pose pose, VertexConsumer glassVc, float radius, float fadeAlpha) {
		int segs = 12;
		float arcSpan = (float) Math.toRadians(195.0);
		float halfArc = arcSpan * 0.5F;

		for (int i = 0; i < segs; i++) {
			float u0 = i / (float) segs;
			float u1 = (i + 1) / (float) segs;
			float w0 = Mth.sin(u0 * (float) Math.PI);
			float w1 = Mth.sin(u1 * (float) Math.PI);

			float ang0 = -halfArc + u0 * arcSpan;
			float ang1 = -halfArc + u1 * arcSpan;
			float c0 = Mth.cos(ang0), s0 = Mth.sin(ang0);
			float c1 = Mth.cos(ang1), s1 = Mth.sin(ang1);

			float rOut0 = radius * (1.0F + 0.04F * w0);
			float rOut1 = radius * (1.0F + 0.04F * w1);
			float rMid0 = radius * (1.0F - 0.16F * w0);
			float rMid1 = radius * (1.0F - 0.16F * w1);
			float th0 = 0.055F * w0;
			float th1 = 0.055F * w1;

			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c0 * rOut0, 0.0F, s0 * rOut0,
					c0 * rMid0, +th0, s0 * rMid0,
					c1 * rMid1, +th1, s1 * rMid1,
					c1 * rOut1, 0.0F, s1 * rOut1,
					85, 245, 224, 0.24F, fadeAlpha * Math.max(w0, w1));
		}
	}

	private static void renderRiftSlashAdditive(Matrix4f mat, VertexConsumer addVc, float radius, float fadeAlpha) {
		int segs = 12;
		float arcSpan = (float) Math.toRadians(195.0);
		float halfArc = arcSpan * 0.5F;

		for (int i = 0; i < segs; i++) {
			float u0 = i / (float) segs;
			float u1 = (i + 1) / (float) segs;
			float w0 = Mth.sin(u0 * (float) Math.PI);
			float w1 = Mth.sin(u1 * (float) Math.PI);

			float ang0 = -halfArc + u0 * arcSpan;
			float ang1 = -halfArc + u1 * arcSpan;
			float c0 = Mth.cos(ang0), s0 = Mth.sin(ang0);
			float c1 = Mth.cos(ang1), s1 = Mth.sin(ang1);

			float rOut0 = radius * (1.0F + 0.04F * w0);
			float rOut1 = radius * (1.0F + 0.04F * w1);
			float rIn0  = radius * (1.0F - 0.38F * w0);
			float rIn1  = radius * (1.0F - 0.38F * w1);

			int a0 = Math.round(fadeAlpha * w0 * 235.0F);
			int a1 = Math.round(fadeAlpha * w1 * 235.0F);
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c0 * rOut0, 0.0F, s0 * rOut0, 248, 255, 250, a0,
					c0 * rIn0,  0.0F, s0 * rIn0,  58,  238, 224, 0,
					c1 * rIn1,  0.0F, s1 * rIn1,  58,  238, 224, 0,
					c1 * rOut1, 0.0F, s1 * rOut1, 248, 255, 250, a1);
		}
	}

	private static void renderBurstShardsGlass(
			PoseStack.Pose pose, VertexConsumer glassVc,
			int count, float radius, float baseY, float age, float shardSize,
			int gR, int gG, int gB, float fadeAlpha
	) {
		for (int i = 0; i < count; i++) {
			float ang = (float) (Math.PI * 2.0 * i / count) + age * 0.08F;
			float rVar = radius * (0.72F + 0.35F * ((i * 37) % 10) / 10.0F);
			float sx = Mth.cos(ang) * rVar;
			float sz = Mth.sin(ang) * rVar;
			float sy = baseY + ((i % 3) * 0.42F) + Mth.sin(age * 0.35F + i) * 0.14F;
			float s = shardSize * (0.75F + (i % 3) * 0.22F);
			GlassVfxHelper.renderCrystalShardGlass(pose, glassVc, sx, sy, sz, s * 0.65F, s * 1.45F, s * 0.65F, gR, gG, gB, fadeAlpha);
		}
	}

	private static void renderBurstShardsGlow(
			Matrix4f mat, VertexConsumer addVc,
			int count, float radius, float baseY, float age, float shardSize, float fadeAlpha
	) {
		for (int i = 0; i < count; i++) {
			float ang = (float) (Math.PI * 2.0 * i / count) + age * 0.08F;
			float rVar = radius * (0.72F + 0.35F * ((i * 37) % 10) / 10.0F);
			float sx = Mth.cos(ang) * rVar;
			float sz = Mth.sin(ang) * rVar;
			float sy = baseY + ((i % 3) * 0.42F) + Mth.sin(age * 0.35F + i) * 0.14F;
			float s = shardSize * (0.75F + (i % 3) * 0.22F);
			GlassVfxHelper.renderCrystalShardGlow(mat, addVc, sx, sy, sz, s * 0.65F, s * 1.45F, s * 0.65F, fadeAlpha);
		}
	}

	@Override
	public ResourceLocation getTextureLocation(FireflyNovaEntity entity) {
		return GlassVfxHelper.GLOW_ORB_TEX;
	}
}
