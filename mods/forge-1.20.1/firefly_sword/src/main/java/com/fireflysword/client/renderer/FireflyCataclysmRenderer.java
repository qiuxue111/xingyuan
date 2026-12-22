package com.fireflysword.client.renderer;

import com.fireflysword.entity.FireflyCataclysmEntity;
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
 * Colossal 3D World-Ending Cataclysm Renderer for FireflyCataclysmEntity (焦土灭星 · 天地倾覆):
 * Strictly batched per RenderType pass (GLASS_CRYSTAL -> ADDITIVE_LIGHT -> ADDITIVE_GLASS_EDGE -> Optical Flares):
 * 1. Overhead Celestial Solar Eclipse Halo (y=+54, diameter 64~84 blocks) + twin tilted orbital crystal rings
 * 2. 90-block-tall Sky-Splitting Orbital Starlight Beam (Fresnel crystal cylinder + plasma core + triple helical dragons)
 * 3. 3 Concentric Colossal Expanding Ground Shockwave Torus Rings sweeping out to 48~64 blocks!
 * 4. 8 Descending Satellite Orbital Starlight Lances raining from heaven around the battlefield
 * 5. 18 Giant Sky-Cleaving 3D Glass & Additive Light Dimension Rifts + 48 Ascending Crystal Shards + Supernova Flares!
 */
public class FireflyCataclysmRenderer extends EntityRenderer<FireflyCataclysmEntity> {
	private static final int RING_SEGMENTS = 32;
	private static final int BEAM_SEGMENTS = 20;

	// 8 orbital lance strike presets: { angleDeg, distRatio, startTick }
	private static final float[][] ORBITAL_LANCES = {
			{  15.0F, 0.30F, 18.0F },
			{ 108.0F, 0.42F, 22.0F },
			{ 198.0F, 0.34F, 27.0F },
			{ 286.0F, 0.48F, 32.0F },
			{  60.0F, 0.56F, 37.0F },
			{ 152.0F, 0.26F, 42.0F },
			{ 242.0F, 0.52F, 48.0F },
			{ 330.0F, 0.38F, 54.0F },
	};

	public FireflyCataclysmRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.0F;
	}

	@Override
	public void render(
			FireflyCataclysmEntity entity,
			float entityYaw,
			float partialTicks,
			PoseStack poseStack,
			MultiBufferSource buffer,
			int packedLight
	) {
		float lifetime = Math.max(20.0F, entity.getLifetime());
		float age = entity.tickCount + partialTicks;
		float frac = Mth.clamp(age / lifetime, 0.0F, 1.0F);
		float impact = FireflyCataclysmEntity.IMPACT_TICK;

		float fadeIn = Mth.clamp(age / 6.0F, 0.0F, 1.0F);
		float fadeOut = age < (lifetime - 32.0F)
				? 1.0F
				: Mth.clamp(1.0F - ((age - (lifetime - 32.0F)) / 32.0F) * ((age - (lifetime - 32.0F)) / 32.0F), 0.0F, 1.0F);
		float masterAlpha = fadeIn * fadeOut;
		if (masterAlpha <= 0.02F) {
			return;
		}

		float domainR = Math.max(24.0F, entity.getRadius());
		boolean isJust = entity.isJust();
		Quaternionf camRot = this.entityRenderDispatcher.cameraOrientation();

		// Palette: Supernova Champagne-Gold + Luminous Emerald-Cyan!
		int gR = isJust ? 250 : 92;
		int gG = isJust ? 228 : 246;
		int gB = isJust ? 138 : 226;

		int bR = isJust ? 255 : 115;
		int bG = isJust ? 236 : 252;
		int bB = isJust ? 156 : 228;

		float postImpactAge = Math.max(0.0F, age - impact);
		float beamEnv = age < impact
				? 0.0F
				: Mth.clamp(postImpactAge / 4.0F, 0.0F, 1.0F) * Mth.clamp(1.0F - Math.max(0.0F, age - 72.0F) / 42.0F, 0.0F, 1.0F);

		float skyY = 54.0F;
		float haloR = Mth.lerp(Mth.clamp(age / 24.0F, 0.0F, 1.0F), 10.0F, isJust ? 38.0F : 30.0F);

		// =========================================================================
		// PASS 1: GLASS_CRYSTAL — Celestial Eclipse Halo + Orbital Beam Cylinder + 3 Giant Shockrings + 18 Rifts + 48 Shards
		// =========================================================================
		VertexConsumer glassVc = buffer.getBuffer(FireflyRenderTypes.GLASS_CRYSTAL);

		// 1A. Overhead Celestial Solar Eclipse Rings high in the sky (y = +54)
		poseStack.pushPose();
		poseStack.translate(0.0, skyY, 0.0);
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(age * 1.4F));
		renderColossalRingGlass(poseStack.last(), glassVc, haloR, 2.2F, 0.85F, gR, gG, gB, masterAlpha * 0.92F);
		poseStack.popPose();
		poseStack.pushPose();
		poseStack.mulPose(Axis.XP.rotationDegrees(28.0F));
		poseStack.mulPose(Axis.YP.rotationDegrees(-age * 2.2F));
		renderColossalRingGlass(poseStack.last(), glassVc, haloR * 0.72F, 1.4F, 0.55F, 82, 245, 232, masterAlpha * 0.84F);
		poseStack.popPose();
		// Dark abyssal void eclipse core disc right inside the sky halo!
		renderEclipseCoreDisc(poseStack.last().pose(), glassVc, haloR * 0.42F, masterAlpha * 0.88F);
		poseStack.popPose();

		// 1B. 90-Block Sky-Splitting Orbital Beam Fresnel Crystal Glass Cylinder
		if (beamEnv > 0.02F) {
			float beamR = (isJust ? 6.6F : 5.4F) * (1.12F - 0.35F * Mth.clamp(postImpactAge / 65.0F, 0.0F, 1.0F));
			renderBeamGlassCylinder(poseStack.last(), glassVc, beamR, 88.0F, age, gR, gG, gB, beamEnv * masterAlpha);
		}

		// 1C. 3 Concentric Colossal Expanding Ground Shockwave Glass Torus Rings (sweeping out to 48~64 blocks!)
		float[] waveStarts = {impact, impact + 10.0F, impact + 22.0F};
		for (int w = 0; w < waveStarts.length; w++) {
			float wt = (age - waveStarts[w]) / 52.0F;
			if (wt <= 0.0F || wt >= 1.0F) {
				continue;
			}
			float wease = 1.0F - (1.0F - wt) * (1.0F - wt) * (1.0F - wt);
			float wf = (1.0F - wt * wt) * masterAlpha;
			float wr = Mth.lerp(wease, 2.4F, domainR * (1.0F - w * 0.14F));
			poseStack.pushPose();
			poseStack.translate(0.0, 0.35 + w * 0.65, 0.0);
			poseStack.mulPose(Axis.YP.rotationDegrees(wt * (w % 2 == 0 ? 75.0F : -95.0F)));
			renderColossalRingGlass(poseStack.last(), glassVc, wr, 1.35F * (1.1F - 0.4F * wt), 0.52F,
					w == 1 ? 82 : gR, w == 1 ? 248 : gG, w == 1 ? 232 : gB, wf);
			poseStack.popPose();
		}

		// 1D. 18 Giant Sky-Cleaving 3D Glass Dimension Rifts tearing around the battlefield
		if (age >= impact) {
			for (int i = 0; i < 18; i++) {
				float startT = impact + i * 3.2F;
				float rt = (age - startT) / 22.0F;
				if (rt <= 0.0F || rt >= 1.0F) {
					continue;
				}
				float rease = 1.0F - (1.0F - rt) * (1.0F - rt);
				float rfade = Mth.sin(rt * (float) Math.PI) * masterAlpha;
				float angY = (i * 137.5F) % 360.0F;
				float tiltX = -48.0F + ((i * 29) % 96);
				float rollZ = -65.0F + ((i * 43) % 130);
				float yPos = 2.0F + (i % 6) * 4.2F;
				float riftR = (10.5F + (i % 4) * 4.5F) * (0.72F + 0.35F * rease);
				poseStack.pushPose();
				poseStack.translate(0.0, yPos, 0.0);
				poseStack.mulPose(Axis.YP.rotationDegrees(angY + rease * 38.0F));
				poseStack.mulPose(Axis.XP.rotationDegrees(tiltX));
				poseStack.mulPose(Axis.ZP.rotationDegrees(rollZ));
				renderGiantRiftGlass(poseStack.last(), glassVc, riftR, (i % 2 == 0) ? gR : 84, (i % 2 == 0) ? gG : 246, (i % 2 == 0) ? gB : 234, rfade);
				poseStack.popPose();
			}
		}

		// 1E. 48 Ascending 3D Translucent Crystal Shards spiraling around the cataclysm!
		renderCataclysmShardsGlass(poseStack.last(), glassVc, domainR * 0.55F, age, gR, gG, gB, masterAlpha);

		// =========================================================================
		// PASS 2: ADDITIVE_LIGHT — Sky Corona + 90-Block Plasma Core + Triple Helix + 8 Lances + Shockring Blooms + 18 Rifts
		// =========================================================================
		VertexConsumer addVc = buffer.getBuffer(FireflyRenderTypes.ADDITIVE_LIGHT);

		// 2A. Overhead Celestial Solar Eclipse Corona & Downward Heavenly Light Rays
		poseStack.pushPose();
		poseStack.translate(0.0, skyY, 0.0);
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(age * 1.4F));
		renderColossalRingAdditive(poseStack.last().pose(), addVc, haloR, 3.6F, bR, bG, bB, masterAlpha * 0.95F);
		poseStack.popPose();
		poseStack.pushPose();
		poseStack.mulPose(Axis.XP.rotationDegrees(28.0F));
		poseStack.mulPose(Axis.YP.rotationDegrees(-age * 2.2F));
		renderColossalRingAdditive(poseStack.last().pose(), addVc, haloR * 0.72F, 2.5F, 82, 248, 232, masterAlpha * 0.85F);
		poseStack.popPose();
		// Pre-impact targeting laser funnel charging down from the heavens (ticks 0..14)
		if (age < impact + 3.0F) {
			float chargeF = Mth.clamp(age / impact, 0.0F, 1.0F);
			float funnelR = Mth.lerp(chargeF, 4.5F, 0.85F);
			renderSimpleBeamAdditive(poseStack.last().pose(), addVc, 0.0F, -skyY, 0.0F, funnelR, skyY, bR, bG, bB, chargeF * 165.0F);
		}
		poseStack.popPose();

		// 2B. 90-Block Sky-Splitting Plasma Core Column + Outer Atmospheric Light + Triple Helical Starlight Dragons!
		if (beamEnv > 0.02F) {
			float beamR = (isJust ? 6.6F : 5.4F) * (1.12F - 0.35F * Mth.clamp(postImpactAge / 65.0F, 0.0F, 1.0F));
			renderBeamAdditiveAndHelix(poseStack.last().pose(), addVc, beamR, 92.0F, age, bR, bG, bB, beamEnv * masterAlpha);
		}

		// 2C. 3 Concentric Ground Shockwave Additive Bloom Skirts
		for (int w = 0; w < waveStarts.length; w++) {
			float wt = (age - waveStarts[w]) / 52.0F;
			if (wt <= 0.0F || wt >= 1.0F) {
				continue;
			}
			float wease = 1.0F - (1.0F - wt) * (1.0F - wt) * (1.0F - wt);
			float wf = (1.0F - wt * wt) * masterAlpha;
			float wr = Mth.lerp(wease, 2.4F, domainR * (1.0F - w * 0.14F));
			poseStack.pushPose();
			poseStack.translate(0.0, 0.35 + w * 0.65, 0.0);
			poseStack.mulPose(Axis.YP.rotationDegrees(wt * (w % 2 == 0 ? 75.0F : -95.0F)));
			renderColossalRingAdditive(poseStack.last().pose(), addVc, wr, 2.4F, w == 1 ? 82 : bR, w == 1 ? 250 : bG, w == 1 ? 236 : bB, wf);
			poseStack.popPose();
		}

		// 2D. 8 Descending Satellite Orbital Starlight Lances plunging from the heavens!
		for (float[] lance : ORBITAL_LANCES) {
			float lt = (age - lance[2]) / 26.0F;
			if (lt <= 0.0F || lt >= 1.0F) {
				continue;
			}
			float ang = (float) Math.toRadians(lance[0]);
			float dist = domainR * lance[1];
			float lx = Mth.cos(ang) * dist;
			float lz = Mth.sin(ang) * dist;
			float dropProg = Mth.clamp(lt / 0.24F, 0.0F, 1.0F);
			float yFoot = Mth.lerp(dropProg, 68.0F, 0.0F);
			float lFade = (1.0F - lt * lt) * masterAlpha;
			renderSimpleBeamAdditive(poseStack.last().pose(), addVc, lx, yFoot, lz, 1.35F * (1.1F - 0.5F * lt), 72.0F - yFoot, bR, bG, bB, lFade * 215.0F);
			if (dropProg >= 0.95F) {
				float ir = Mth.lerp((lt - 0.24F) / 0.76F, 1.2F, 11.5F);
				poseStack.pushPose();
				poseStack.translate(lx, 0.25, lz);
				renderColossalRingAdditive(poseStack.last().pose(), addVc, ir, 1.4F, bR, bG, bB, lFade * 0.95F);
				poseStack.popPose();
			}
		}

		// 2E. 18 Giant Sky-Cleaving Additive Light Rift Arcs
		if (age >= impact) {
			for (int i = 0; i < 18; i++) {
				float startT = impact + i * 3.2F;
				float rt = (age - startT) / 22.0F;
				if (rt <= 0.0F || rt >= 1.0F) {
					continue;
				}
				float rease = 1.0F - (1.0F - rt) * (1.0F - rt);
				float rfade = Mth.sin(rt * (float) Math.PI) * masterAlpha;
				float angY = (i * 137.5F) % 360.0F;
				float tiltX = -48.0F + ((i * 29) % 96);
				float rollZ = -65.0F + ((i * 43) % 130);
				float yPos = 2.0F + (i % 6) * 4.2F;
				float riftR = (10.5F + (i % 4) * 4.5F) * (0.72F + 0.35F * rease);
				poseStack.pushPose();
				poseStack.translate(0.0, yPos, 0.0);
				poseStack.mulPose(Axis.YP.rotationDegrees(angY + rease * 38.0F));
				poseStack.mulPose(Axis.XP.rotationDegrees(tiltX));
				poseStack.mulPose(Axis.ZP.rotationDegrees(rollZ));
				renderGiantRiftAdditive(poseStack.last().pose(), addVc, riftR, (i % 2 == 0) ? bR : 84, (i % 2 == 0) ? bG : 250, (i % 2 == 0) ? bB : 238, rfade);
				poseStack.popPose();
			}
		}

		// 2F. 48 Ascending Shard Core Sparkles
		renderCataclysmShardsGlow(poseStack.last().pose(), addVc, domainR * 0.55F, age, masterAlpha);

		// =========================================================================
		// PASS 3: ADDITIVE_GLASS_EDGE — Specular Glowing Rim Lines on Sky Halo & Ground Shockrings
		// =========================================================================
		VertexConsumer lineVc = buffer.getBuffer(FireflyRenderTypes.ADDITIVE_GLASS_EDGE);
		poseStack.pushPose();
		poseStack.translate(0.0, skyY, 0.0);
		poseStack.mulPose(Axis.YP.rotationDegrees(age * 1.4F));
		renderColossalRingEdges(poseStack.last(), lineVc, haloR, 2.2F, 255, 252, 220, masterAlpha);
		poseStack.popPose();

		for (int w = 0; w < waveStarts.length; w++) {
			float wt = (age - waveStarts[w]) / 52.0F;
			if (wt <= 0.0F || wt >= 1.0F) {
				continue;
			}
			float wease = 1.0F - (1.0F - wt) * (1.0F - wt) * (1.0F - wt);
			float wf = (1.0F - wt * wt) * masterAlpha;
			float wr = Mth.lerp(wease, 2.4F, domainR * (1.0F - w * 0.14F));
			poseStack.pushPose();
			poseStack.translate(0.0, 0.35 + w * 0.65, 0.0);
			renderColossalRingEdges(poseStack.last(), lineVc, wr, 1.35F, 245, 255, 240, wf);
			poseStack.popPose();
		}

		// =========================================================================
		// PASS 4 & 5: Colossal Optical Supernova Bloom Orbs & Giant Twin Diffraction Star Flares (Ground + Sky!)
		// =========================================================================
		GlassVfxHelper.renderBillboardGlow(
				poseStack, buffer, camRot, GlassVfxHelper.GLOW_ORB_TEX,
				0.0F, skyY, 0.0F, haloR * 1.35F, 0.0F,
				bR, bG, bB, Math.round(masterAlpha * 185.0F)
		);
		if (beamEnv > 0.02F) {
			GlassVfxHelper.renderBillboardGlow(
					poseStack, buffer, camRot, GlassVfxHelper.GLOW_ORB_TEX,
					0.0F, 4.0F, 0.0F, 22.0F * (0.85F + 0.25F * Mth.sin(age * 0.35F)), 0.0F,
					bR, bG, bB, Math.round(beamEnv * masterAlpha * 210.0F)
			);
		}
		GlassVfxHelper.renderBillboardGlow(
				poseStack, buffer, camRot, GlassVfxHelper.STAR_FLARE_TEX,
				0.0F, skyY, 0.0F, haloR * 1.45F, age * 1.8F,
				255, 250, 225, Math.round(masterAlpha * 225.0F)
		);
		if (beamEnv > 0.02F) {
			GlassVfxHelper.renderBillboardGlow(
					poseStack, buffer, camRot, GlassVfxHelper.STAR_FLARE_TEX,
					0.0F, 4.5F, 0.0F, 26.0F * (0.75F + 0.35F * beamEnv), -age * 3.5F,
					255, 255, 242, Math.round(beamEnv * masterAlpha * 245.0F)
			);
		}
	}

	private static void renderEclipseCoreDisc(Matrix4f mat, VertexConsumer glassVc, float radius, float alpha) {
		int aCore = Math.round(alpha * 220.0F);
		int aRim  = Math.round(alpha * 115.0F);
		for (int i = 0; i < RING_SEGMENTS; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / RING_SEGMENTS);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / RING_SEGMENTS);
			glassVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), 0.0F, 0.0F, 0.0F).color(4, 10, 22, aCore).endVertex();
			glassVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), 0.0F, 0.0F, 0.0F).color(4, 10, 22, aCore).endVertex();
			glassVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), Mth.cos(a0) * radius, 0.0F, Mth.sin(a0) * radius).color(18, 48, 72, aRim).endVertex();
			glassVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), Mth.cos(a1) * radius, 0.0F, Mth.sin(a1) * radius).color(18, 48, 72, aRim).endVertex();
		}
	}

	private static void renderColossalRingGlass(
			PoseStack.Pose pose, VertexConsumer glassVc,
			float radius, float halfBand, float halfH,
			int gR, int gG, int gB, float fadeAlpha
	) {
		float rOut = radius + halfBand;
		float rIn = Math.max(0.5F, radius - halfBand);
		for (int i = 0; i < RING_SEGMENTS; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / RING_SEGMENTS);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / RING_SEGMENTS);
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
			float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c0 * rOut, 0.0F, s0 * rOut, c0 * radius, +halfH, s0 * radius,
					c1 * radius, +halfH, s1 * radius, c1 * rOut, 0.0F, s1 * rOut,
					gR, gG, gB, 0.24F, fadeAlpha);
			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c0 * radius, +halfH, s0 * radius, c0 * rIn, 0.0F, s0 * rIn,
					c1 * rIn, 0.0F, s1 * rIn, c1 * radius, +halfH, s1 * radius,
					gR, gG, gB, 0.18F, fadeAlpha);
			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c1 * rOut, 0.0F, s1 * rOut, c1 * radius, -halfH, s1 * radius,
					c0 * radius, -halfH, s0 * radius, c0 * rOut, 0.0F, s0 * rOut,
					gR, gG, gB, 0.20F, fadeAlpha);
		}
	}

	private static void renderColossalRingAdditive(
			Matrix4f mat, VertexConsumer addVc,
			float radius, float halfBand,
			int bR, int bG, int bB, float fadeAlpha
	) {
		float rOut = radius + halfBand * 2.8F;
		float rIn = Math.max(0.2F, radius - halfBand * 2.4F);
		int crestA = Math.round(fadeAlpha * 195.0F);
		for (int i = 0; i < RING_SEGMENTS; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / RING_SEGMENTS);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / RING_SEGMENTS);
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
			float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c0 * radius, 0.0F, s0 * radius, 250, 255, 240, crestA,
					c0 * rOut,   0.0F, s0 * rOut,   bR,  bG,  bB,  0,
					c1 * rOut,   0.0F, s1 * rOut,   bR,  bG,  bB,  0,
					c1 * radius, 0.0F, s1 * radius, 250, 255, 240, crestA);
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c0 * rIn,    0.0F, s0 * rIn,    bR,  bG,  bB,  0,
					c0 * radius, 0.0F, s0 * radius, 250, 255, 240, crestA,
					c1 * radius, 0.0F, s1 * radius, 250, 255, 240, crestA,
					c1 * rIn,    0.0F, s1 * rIn,    bR,  bG,  bB,  0);
		}
	}

	private static void renderColossalRingEdges(
			PoseStack.Pose pose, VertexConsumer lineVc,
			float radius, float halfBand, int r, int g, int b, float fadeAlpha
	) {
		float rOut = radius + halfBand;
		int a = Math.round(fadeAlpha * 215.0F);
		for (int i = 0; i < RING_SEGMENTS; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / RING_SEGMENTS);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / RING_SEGMENTS);
			GlassVfxHelper.emitGlassEdgeLine(pose, lineVc,
					Mth.cos(a0) * rOut, 0.0F, Mth.sin(a0) * rOut,
					Mth.cos(a1) * rOut, 0.0F, Mth.sin(a1) * rOut,
					r, g, b, a);
		}
	}

	private static void renderBeamGlassCylinder(
			PoseStack.Pose pose, VertexConsumer glassVc,
			float radius, float height, float age,
			int gR, int gG, int gB, float fadeAlpha
	) {
		float yMid = height * 0.55F;
		for (int i = 0; i < BEAM_SEGMENTS; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / BEAM_SEGMENTS) + age * 0.045F;
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / BEAM_SEGMENTS) + age * 0.045F;
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
			float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c0 * radius, 0.0F, s0 * radius,
					c0 * radius, yMid, s0 * radius,
					c1 * radius, yMid, s1 * radius,
					c1 * radius, 0.0F, s1 * radius,
					gR, gG, gB, 0.16F, fadeAlpha * 0.90F);
			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c0 * radius, yMid, s0 * radius,
					c0 * radius * 0.80F, height, s0 * radius * 0.80F,
					c1 * radius * 0.80F, height, s1 * radius * 0.80F,
					c1 * radius, yMid, s1 * radius,
					gR, gG, gB, 0.10F, fadeAlpha * 0.65F);
		}
	}

	private static void renderBeamAdditiveAndHelix(
			Matrix4f mat, VertexConsumer addVc,
			float outerR, float height, float age,
			int bR, int bG, int bB, float fadeAlpha
	) {
		float coreR = outerR * 0.48F;
		float auraR = outerR * 1.75F;
		int coreA = Math.round(fadeAlpha * 235.0F);
		int auraA = Math.round(fadeAlpha * 95.0F);

		for (int i = 0; i < BEAM_SEGMENTS; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / BEAM_SEGMENTS) - age * 0.06F;
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / BEAM_SEGMENTS) - age * 0.06F;
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
			float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

			// Blazing white-gold inner plasma column reaching straight into the heavens!
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c0 * coreR, 0.0F,   s0 * coreR, 255, 255, 245, coreA,
					c0 * coreR, height, s0 * coreR, bR,  bG,  bB,  Math.round(coreA * 0.55F),
					c1 * coreR, height, s1 * coreR, bR,  bG,  bB,  Math.round(coreA * 0.55F),
					c1 * coreR, 0.0F,   s1 * coreR, 255, 255, 245, coreA);

			// Wide outer volumetric glow veil
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c0 * auraR, 0.0F,   s0 * auraR, bR, bG, bB, auraA,
					c0 * auraR * 1.25F, height, s0 * auraR * 1.25F, 56, 228, 224, 0,
					c1 * auraR * 1.25F, height, s1 * auraR * 1.25F, 56, 228, 224, 0,
					c1 * auraR, 0.0F,   s1 * auraR, bR, bG, bB, auraA);
		}

		// Triple ascending helical starlight energy storms coiling up the 64-block pillar!
		int steps = 28;
		float ribbonHalfH = 0.85F;
		for (int h = 0; h < 3; h++) {
			float phase = h * (float) (Math.PI * 2.0 / 3.0) + age * 0.24F;
			for (int i = 0; i < steps; i++) {
				float u0 = i / (float) steps;
				float u1 = (i + 1) / (float) steps;
				float ang0 = phase + u0 * (float) Math.PI * 5.2F;
				float ang1 = phase + u1 * (float) Math.PI * 5.2F;
				float rad0 = outerR * (1.28F + 0.35F * Mth.sin(u0 * (float) Math.PI));
				float rad1 = outerR * (1.28F + 0.35F * Mth.sin(u1 * (float) Math.PI));
				float y0 = u0 * 64.0F;
				float y1 = u1 * 64.0F;
				int a0 = Math.round(fadeAlpha * Mth.sin(u0 * (float) Math.PI) * 215.0F);
				int a1 = Math.round(fadeAlpha * Mth.sin(u1 * (float) Math.PI) * 215.0F);
				int rr = (h == 1) ? 84 : bR;
				int gg = (h == 1) ? 250 : bG;
				int bb = (h == 1) ? 236 : bB;

				GlassVfxHelper.emitAdditiveQuad(mat, addVc,
						Mth.cos(ang0) * rad0, y0 - ribbonHalfH, Mth.sin(ang0) * rad0, 250, 255, 245, a0,
						Mth.cos(ang0) * rad0, y0 + ribbonHalfH, Mth.sin(ang0) * rad0, rr,  gg,  bb,  a0,
						Mth.cos(ang1) * rad1, y1 + ribbonHalfH, Mth.sin(ang1) * rad1, rr,  gg,  bb,  a1,
						Mth.cos(ang1) * rad1, y1 - ribbonHalfH, Mth.sin(ang1) * rad1, 250, 255, 245, a1);
			}
		}
	}

	private static void renderSimpleBeamAdditive(
			Matrix4f mat, VertexConsumer addVc,
			float cx, float yBot, float cz, float radius, float height,
			int bR, int bG, int bB, float alphaVal
	) {
		int aBot = Mth.clamp(Math.round(alphaVal), 0, 245);
		if (aBot <= 4 || height <= 0.5F) {
			return;
		}
		int sides = 10;
		float yTop = yBot + height;
		for (int i = 0; i < sides; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / sides);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / sides);
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
			float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					cx + c0 * radius, yBot, cz + s0 * radius, 252, 255, 244, aBot,
					cx + c0 * radius * 0.55F, yTop, cz + s0 * radius * 0.55F, bR, bG, bB, 0,
					cx + c1 * radius * 0.55F, yTop, cz + s1 * radius * 0.55F, bR, bG, bB, 0,
					cx + c1 * radius, yBot, cz + s1 * radius, 252, 255, 244, aBot);
		}
	}

	private static void renderGiantRiftGlass(PoseStack.Pose pose, VertexConsumer glassVc, float radius, int gR, int gG, int gB, float fadeAlpha) {
		int segs = 12;
		float arcSpan = (float) Math.toRadians(205.0);
		float halfArc = arcSpan * 0.5F;
		for (int i = 0; i < segs; i++) {
			float u0 = i / (float) segs, u1 = (i + 1) / (float) segs;
			float w0 = Mth.sin(u0 * (float) Math.PI), w1 = Mth.sin(u1 * (float) Math.PI);
			float ang0 = -halfArc + u0 * arcSpan, ang1 = -halfArc + u1 * arcSpan;
			float c0 = Mth.cos(ang0), s0 = Mth.sin(ang0);
			float c1 = Mth.cos(ang1), s1 = Mth.sin(ang1);
			float rOut0 = radius * (1.0F + 0.04F * w0), rOut1 = radius * (1.0F + 0.04F * w1);
			float rMid0 = radius * (1.0F - 0.14F * w0), rMid1 = radius * (1.0F - 0.14F * w1);
			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c0 * rOut0, 0.0F, s0 * rOut0,
					c0 * rMid0, 0.22F * w0, s0 * rMid0,
					c1 * rMid1, 0.22F * w1, s1 * rMid1,
					c1 * rOut1, 0.0F, s1 * rOut1,
					gR, gG, gB, 0.22F, fadeAlpha * Math.max(w0, w1));
		}
	}

	private static void renderGiantRiftAdditive(Matrix4f mat, VertexConsumer addVc, float radius, int bR, int bG, int bB, float fadeAlpha) {
		int segs = 12;
		float arcSpan = (float) Math.toRadians(205.0);
		float halfArc = arcSpan * 0.5F;
		for (int i = 0; i < segs; i++) {
			float u0 = i / (float) segs, u1 = (i + 1) / (float) segs;
			float w0 = Mth.sin(u0 * (float) Math.PI), w1 = Mth.sin(u1 * (float) Math.PI);
			float ang0 = -halfArc + u0 * arcSpan, ang1 = -halfArc + u1 * arcSpan;
			float c0 = Mth.cos(ang0), s0 = Mth.sin(ang0);
			float c1 = Mth.cos(ang1), s1 = Mth.sin(ang1);
			float rOut0 = radius * (1.0F + 0.04F * w0), rOut1 = radius * (1.0F + 0.04F * w1);
			float rIn0 = radius * (1.0F - 0.34F * w0), rIn1 = radius * (1.0F - 0.34F * w1);
			int a0 = Math.round(fadeAlpha * w0 * 240.0F);
			int a1 = Math.round(fadeAlpha * w1 * 240.0F);
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c0 * rOut0, 0.0F, s0 * rOut0, 255, 255, 248, a0,
					c0 * rIn0,  0.0F, s0 * rIn0,  bR,  bG,  bB,  0,
					c1 * rIn1,  0.0F, s1 * rIn1,  bR,  bG,  bB,  0,
					c1 * rOut1, 0.0F, s1 * rOut1, 255, 255, 248, a1);
		}
	}

	private static void renderCataclysmShardsGlass(
			PoseStack.Pose pose, VertexConsumer glassVc,
			float spreadR, float age, int gR, int gG, int gB, float fadeAlpha
	) {
		for (int i = 0; i < 48; i++) {
			float phase = (age * 0.016F + (i * 0.073F)) % 1.0F;
			float ang = (float) (Math.PI * 2.0 * i / 48.0) + age * 0.03F + phase * 1.4F;
			float rad = spreadR * (0.22F + 0.78F * ((i * 37) % 17) / 17.0F);
			float sy = 1.0F + phase * 42.0F;
			float sz = 0.28F + (i % 4) * 0.14F;
			float sFade = fadeAlpha * Mth.sin(phase * (float) Math.PI);
			GlassVfxHelper.renderCrystalShardGlass(pose, glassVc,
					Mth.cos(ang) * rad, sy, Mth.sin(ang) * rad,
					sz * 0.55F, sz * 1.55F, sz * 0.55F,
					(i % 3 == 0) ? 92 : gR, (i % 3 == 0) ? 246 : gG, (i % 3 == 0) ? 236 : gB, sFade);
		}
	}

	private static void renderCataclysmShardsGlow(Matrix4f mat, VertexConsumer addVc, float spreadR, float age, float fadeAlpha) {
		for (int i = 0; i < 48; i++) {
			float phase = (age * 0.016F + (i * 0.073F)) % 1.0F;
			float ang = (float) (Math.PI * 2.0 * i / 48.0) + age * 0.03F + phase * 1.4F;
			float rad = spreadR * (0.22F + 0.78F * ((i * 37) % 17) / 17.0F);
			float sy = 1.0F + phase * 42.0F;
			float sz = 0.28F + (i % 4) * 0.14F;
			float sFade = fadeAlpha * Mth.sin(phase * (float) Math.PI);
			GlassVfxHelper.renderCrystalShardGlow(mat, addVc,
					Mth.cos(ang) * rad, sy, Mth.sin(ang) * rad,
					sz * 0.55F, sz * 1.55F, sz * 0.55F, sFade);
		}
	}

	@Override
	public ResourceLocation getTextureLocation(FireflyCataclysmEntity entity) {
		return GlassVfxHelper.GLOW_ORB_TEX;
	}
}
