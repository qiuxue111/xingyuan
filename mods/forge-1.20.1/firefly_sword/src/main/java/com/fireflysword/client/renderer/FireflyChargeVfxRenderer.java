package com.fireflysword.client.renderer;

import com.fireflysword.client.FireflyClientControls;
import com.fireflysword.core.FireflyResonantCombat;
import com.fireflysword.item.FireflyResonantSwordItem;
import com.fireflysword.item.FireflyUltimateSwordItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * Firefly Sword v2.6.0 Charging VFX Renderer:
 * 1. World-space 3D Crystal-Glass & Additive Light Body Aura floating around any charging player
 *    (rendered in RenderLevelStageEvent.Stage.AFTER_ENTITIES so it works 100% cleanly with YSM 2.6.5!).
 * 2. 1st-person Screen-Flank Translucent Glass Wing-Arcs, Floating Diamond Shards, Peripheral Additive
 *    Glow Vignette, and Optical Starlight Flares on BOTH left & right sides of the screen!
 */
public final class FireflyChargeVfxRenderer {
	private static final float SA_CHARGE_TICKS = 10.0F;
	private static final float JUST_START_TICKS = 14.0F;
	private static final float JUST_END_TICKS = 24.0F;
	private static final int RING_SEGMENTS = 20;

	// Smooth dissipation state after releasing charge so 1st-person flank VFX dissolves gracefully
	private static float lastChargeTicks = 0.0F;
	private static float hudEnvelope = 0.0F;
	private static boolean lastWasJust = false;
	private static long lastFrameMillis = 0L;

	private FireflyChargeVfxRenderer() {
	}

	// =========================================================================
	// 1. World-Space 3D Body Charge Aura (Visible in 3rd-Person YSM & Multiplayer!)
	// =========================================================================

	public static void renderWorldChargeAuras(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
			return;
		}
		if (!com.fireflysword.client.FireflyVfxSettings.chargeAura()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}

		float partialTicks = event.getPartialTick();
		Vec3 camPos = event.getCamera().getPosition();
		Quaternionf camRot = mc.getEntityRenderDispatcher().cameraOrientation();
		PoseStack poseStack = event.getPoseStack();
		MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
		boolean firstPerson = mc.options.getCameraType().isFirstPerson();

		for (Player player : mc.level.players()) {
			if (!player.isAlive()) {
				continue;
			}
			boolean localUltCharge = (player == mc.player)
					&& player.getMainHandItem().getItem() instanceof FireflyUltimateSwordItem
					&& com.fireflysword.client.FireflyClientUltState.isUltCharging();
			boolean rmbCharge = player.isUsingItem()
					&& player.getUseItem().getItem() instanceof FireflyResonantSwordItem;
			if (!localUltCharge && !rmbCharge) {
				continue;
			}
			float chargeTicks = localUltCharge
					? com.fireflysword.client.FireflyClientUltState.getChargeTicks(partialTicks)
					: (player.getTicksUsingItem() + partialTicks);
			if (chargeTicks < 0.8F) {
				continue;
			}
			boolean isLocalFirstPerson = firstPerson && player == mc.player;
			renderPlayerBodyAura(poseStack, buffer, camPos, camRot, player, chargeTicks, partialTicks, isLocalFirstPerson);
			if (localUltCharge) {
				renderLocalLandingBeacon(poseStack, buffer, camPos, mc, mc.player, chargeTicks, partialTicks);
			}
		}
	}

	/**
	 * Renders a SAM Orbital Bombardment / Scorched Starlight Rift 3D landing indicator for the local player
	 * at the exact `FireflyResonantCombat.resolveTargetPos(...)` detonation point (up to 120m on Tier 3 Ultimate,
	 * 80~105m on Tier 2 Charged SA), shifting from icy cyan -> vivid SAM emerald -> radiant champagne gold on Just!
	 */
	private static void renderLocalLandingBeacon(
			PoseStack poseStack,
			MultiBufferSource.BufferSource buffer,
			Vec3 camPos,
			Minecraft mc,
			LocalPlayer player,
			float chargeTicks,
			float partialTicks
	) {
		boolean isUltimate = com.fireflysword.client.FireflyClientUltState.isUltCharging()
				|| player.getUseItem().getItem() instanceof FireflyUltimateSwordItem;
		float ramp = Mth.clamp(chargeTicks / SA_CHARGE_TICKS, 0.0F, 1.0F);
		float smooth = ramp * ramp * (3.0F - 2.0F * ramp);
		boolean charged = chargeTicks >= SA_CHARGE_TICKS;
		boolean inJust = chargeTicks >= JUST_START_TICKS && chargeTicks <= JUST_END_TICKS;
		float justPulse = inJust ? (0.86F + 0.14F * Mth.sin((chargeTicks - JUST_START_TICKS) * 1.25F)) : 1.0F;

		double range = isUltimate ? 120.0 : (inJust ? 105.0 : 80.0);
		LivingEntity locked = FireflyClientControls.getLockedEntity(mc, player);
		Vec3 epicenter = FireflyResonantCombat.resolveTargetPos(mc.level, player, locked, range);
		Vec3 groundPos = FireflyResonantCombat.findGroundBelow(mc.level, epicenter, player, 256.0);

		double dist = player.getEyePosition(partialTicks).distanceTo(groundPos);
		float distScale = 1.0F + Mth.clamp(((float) dist - 18.0F) / 55.0F, 0.0F, 1.45F);
		float alpha = Mth.clamp(chargeTicks / 2.8F, 0.0F, 1.0F) * (inJust ? 0.98F : (charged ? 0.88F : 0.68F));

		int cR = inJust ? 255 : (charged ? 106 : 68);
		int cG = inJust ? 232 : 252;
		int cB = inJust ? 136 : (charged ? 208 : 236);

		double gx = groundPos.x - camPos.x;
		double gy = groundPos.y + 0.08 - camPos.y;
		double gz = groundPos.z - camPos.z;

		float innerR = (isUltimate ? Mth.lerp(smooth, 3.6F, 2.35F) : Mth.lerp(smooth, 2.6F, 1.75F)) * justPulse * distScale;
		float outerR = (isUltimate ? Mth.lerp(smooth, 6.8F, 5.8F) : (inJust ? 5.1F : 4.5F)) * (isUltimate ? distScale : Math.min(1.35F, distScale));

		// Pass 1: Frosted SAM crystal-glass ground target disc
		VertexConsumer glassVc = buffer.getBuffer(FireflyRenderTypes.GLASS_CRYSTAL);
		poseStack.pushPose();
		poseStack.translate(gx, gy, gz);
		poseStack.mulPose(Axis.YP.rotationDegrees(chargeTicks * (inJust ? 6.5F : 3.8F)));
		renderChargeGlassRing(poseStack.last(), glassVc, innerR, 0.16F * distScale, 0.05F * distScale, cR, cG, cB, alpha * 0.85F);
		poseStack.popPose();
		buffer.endLastBatch();

		// Pass 2: Volumetric additive SAM orbital reticle, inward chevrons & sky-splitting guide pillar!
		VertexConsumer addVc = buffer.getBuffer(FireflyRenderTypes.ADDITIVE_LIGHT);
		poseStack.pushPose();
		poseStack.translate(gx, gy, gz);

		// Inner contracting lock ring + 4 SAM tactical corner chevrons
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(chargeTicks * (inJust ? 6.5F : 3.8F)));
		renderChargeRingAdditive(poseStack.last().pose(), addVc, innerR, 0.18F * distScale, cR, cG, cB, alpha);
		renderLandingChevrons(poseStack.last().pose(), addVc, innerR * 1.06F, innerR * 1.52F, 0.16F * distScale, 4, cR, cG, cB, alpha);
		poseStack.popPose();

		// Outer domain / AOE calibration ring (+ 8 radial cataclysm markers on Tier 3 Ultimate!)
		poseStack.pushPose();
		poseStack.mulPose(Axis.YP.rotationDegrees(-chargeTicks * 2.4F));
		renderChargeRingAdditive(poseStack.last().pose(), addVc, outerR, 0.15F * distScale, cR, cG, cB, alpha * 0.82F);
		if (isUltimate) {
			renderLandingChevrons(poseStack.last().pose(), addVc, outerR * 1.04F, outerR * 1.32F, 0.13F * distScale, 8, cR, cG, cB, alpha * 0.85F);
		}
		poseStack.popPose();

		// Tall orbital laser guide pillar (+36m on Tier 3 Ultimate, +18m on Tier 2 SA) so 80~120m shots read effortlessly!
		float pillarH = (isUltimate ? (28.0F + 10.0F * smooth) : (14.0F + 5.0F * smooth)) * Math.min(1.55F, distScale);
		float pillarR = (isUltimate ? 0.34F : 0.22F) * (inJust ? 1.25F : 1.0F) * distScale;
		renderLandingPillar(poseStack.last().pose(), addVc, pillarR, pillarH, cR, cG, cB, Math.round(alpha * (isUltimate ? 185.0F : 145.0F)));
		renderLandingPillar(poseStack.last().pose(), addVc, pillarR * 0.40F, pillarH * 0.85F, 248, 255, 250, Math.round(alpha * 220.0F));

		// Descending orbital calibration rings sliding down the sky pillar toward ground impact
		int pulses = isUltimate ? 2 : 1;
		for (int k = 0; k < pulses; k++) {
			float drop = ((chargeTicks * 0.052F) + k * 0.5F) % 1.0F;
			float ry = (1.0F - drop) * (pillarH * 0.52F) + 0.20F;
			float rr = Mth.lerp(drop, innerR * 0.48F, innerR * 1.02F);
			float rAlpha = alpha * Mth.sin(drop * (float) Math.PI) * 0.85F;
			if (rAlpha > 0.04F) {
				poseStack.pushPose();
				poseStack.translate(0.0F, ry, 0.0F);
				renderChargeRingAdditive(poseStack.last().pose(), addVc, rr, 0.12F * distScale, cR, cG, cB, rAlpha);
				poseStack.popPose();
			}
		}

		poseStack.popPose();
		buffer.endLastBatch();
	}

	private static void renderLandingChevrons(
			Matrix4f mat, VertexConsumer addVc,
			float r0, float r1, float halfW, int count,
			int r, int g, int b, float alpha
	) {
		int a = Math.round(alpha * 215.0F);
		float rMid = Mth.lerp(0.36F, r0, r1);
		for (int i = 0; i < count; i++) {
			float ang = (float) (Math.PI * 2.0 * i / count);
			float dx = Mth.cos(ang), dz = Mth.sin(ang);
			float px = -dz * halfW, pz = dx * halfW;
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					dx * r0, 0.015F, dz * r0, 248, 255, 250, a,
					dx * rMid + px, 0.015F, dz * rMid + pz, r, g, b, a,
					dx * r1, 0.015F, dz * r1, r, g, b, 0,
					dx * rMid - px, 0.015F, dz * rMid - pz, r, g, b, a);
		}
	}

	private static void renderLandingPillar(
			Matrix4f mat, VertexConsumer addVc,
			float radius, float height,
			int r, int g, int b, int a
	) {
		int sides = 10;
		for (int i = 0; i < sides; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / sides);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / sides);
			float x0 = Mth.cos(a0) * radius, z0 = Mth.sin(a0) * radius;
			float x1 = Mth.cos(a1) * radius, z1 = Mth.sin(a1) * radius;
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					x0, 0.0F, z0, r, g, b, a,
					x0 * 0.45F, height, z0 * 0.45F, r, g, b, 0,
					x1 * 0.45F, height, z1 * 0.45F, r, g, b, 0,
					x1, 0.0F, z1, r, g, b, a);
		}
	}

	private static void renderPlayerBodyAura(
			PoseStack poseStack,
			MultiBufferSource.BufferSource buffer,
			Vec3 camPos,
			Quaternionf camRot,
			Player player,
			float chargeTicks,
			float partialTicks,
			boolean isLocalFirstPerson
	) {
		double px = Mth.lerp(partialTicks, player.xo, player.getX()) - camPos.x;
		double py = Mth.lerp(partialTicks, player.yo, player.getY()) - camPos.y;
		double pz = Mth.lerp(partialTicks, player.zo, player.getZ()) - camPos.z;

		float ramp = Mth.clamp(chargeTicks / SA_CHARGE_TICKS, 0.0F, 1.0F);
		float easeRamp = 1.0F - (1.0F - ramp) * (1.0F - ramp);
		boolean charged = chargeTicks >= SA_CHARGE_TICKS;
		boolean inJust = chargeTicks >= JUST_START_TICKS && chargeTicks <= JUST_END_TICKS;
		float justPulse = inJust ? (0.85F + 0.15F * Mth.sin((chargeTicks - JUST_START_TICKS) * 1.35F)) : 0.0F;

		// Smoothly shift color palette from icy aquamarine -> vivid emerald-mint -> radiant champagne gold on Just!
		int gR = inJust ? 248 : (charged ? 98 : 60);
		int gG = inJust ? 228 : (charged ? 248 : 234);
		int gB = inJust ? 132 : (charged ? 216 : 228);

		int bR = inJust ? 255 : (charged ? 124 : 68);
		int bG = inJust ? 236 : 252;
		int bB = inJust ? 148 : (charged ? 214 : 232);

		// Contract rings inward as energy concentrates, then pulse slightly outward when Just triggers
		float lowerR = Mth.lerp(easeRamp, 1.48F, 0.96F) + (inJust ? 0.12F * justPulse : 0.0F);
		float upperR = Mth.lerp(easeRamp, 1.15F, 0.78F) + (inJust ? 0.10F * justPulse : 0.0F);
		float alpha = Mth.clamp(chargeTicks / 3.0F, 0.0F, 1.0F) * (inJust ? 1.0F : (charged ? 0.92F : 0.78F));
		float spin = chargeTicks * (inJust ? 11.5F : (charged ? 7.8F : 5.2F));

		poseStack.pushPose();
		poseStack.translate(px, py, pz);

		// =====================================================================
		// Pass 1 (GLASS_CRYSTAL): Ground crystal halo ring + Upper tilted halo + 6 Orbiting Diamond Shards
		// =====================================================================
		VertexConsumer glassVc = buffer.getBuffer(FireflyRenderTypes.GLASS_CRYSTAL);

		// Lower gathering crystal glass ring around feet/ankles
		poseStack.pushPose();
		poseStack.translate(0.0, 0.16, 0.0);
		poseStack.mulPose(Axis.YP.rotationDegrees(spin));
		renderChargeGlassRing(poseStack.last(), glassVc, lowerR, 0.13F, 0.055F, gR, gG, gB, alpha);
		poseStack.popPose();

		// Upper counter-rotating tilted crystal glass ring around torso (skip directly around head in 1st-person)
		if (!isLocalFirstPerson) {
			poseStack.pushPose();
			poseStack.translate(0.0, 1.02 + Mth.sin(chargeTicks * 0.22F) * 0.06F, 0.0);
			poseStack.mulPose(Axis.XP.rotationDegrees(22.0F));
			poseStack.mulPose(Axis.ZP.rotationDegrees(-14.0F));
			poseStack.mulPose(Axis.YP.rotationDegrees(-spin * 1.35F));
			renderChargeGlassRing(poseStack.last(), glassVc, upperR, 0.10F, 0.045F, gR, gG, gB, alpha * 0.92F);
			poseStack.popPose();
		}

		// 6 Spiraling 3D translucent diamond crystal shards orbiting the body
		renderOrbitingShardsGlass(poseStack.last(), glassVc, lowerR * 0.96F, chargeTicks, spin, gR, gG, gB, alpha, isLocalFirstPerson);
		buffer.endLastBatch();

		// =====================================================================
		// Pass 2 (ADDITIVE_LIGHT): Radial ring glow skirts + 6 Ascending Energy Streams + Shard Core Glows
		// =====================================================================
		VertexConsumer addVc = buffer.getBuffer(FireflyRenderTypes.ADDITIVE_LIGHT);

		poseStack.pushPose();
		poseStack.translate(0.0, 0.16, 0.0);
		poseStack.mulPose(Axis.YP.rotationDegrees(spin));
		renderChargeRingAdditive(poseStack.last().pose(), addVc, lowerR, 0.14F, bR, bG, bB, alpha);
		poseStack.popPose();

		if (!isLocalFirstPerson) {
			poseStack.pushPose();
			poseStack.translate(0.0, 1.02 + Mth.sin(chargeTicks * 0.22F) * 0.06F, 0.0);
			poseStack.mulPose(Axis.XP.rotationDegrees(22.0F));
			poseStack.mulPose(Axis.ZP.rotationDegrees(-14.0F));
			poseStack.mulPose(Axis.YP.rotationDegrees(-spin * 1.35F));
			renderChargeRingAdditive(poseStack.last().pose(), addVc, upperR, 0.11F, bR, bG, bB, alpha * 0.90F);
			poseStack.popPose();
		}

		renderAscendingLightStreams(poseStack.last().pose(), addVc, lowerR * 0.85F, chargeTicks, bR, bG, bB, alpha, isLocalFirstPerson);
		renderOrbitingShardsGlow(poseStack.last().pose(), addVc, lowerR * 0.96F, chargeTicks, spin, alpha, isLocalFirstPerson);
		buffer.endLastBatch();

		// =====================================================================
		// Pass 3 (ADDITIVE_GLASS_EDGE): Glowing specular crystal bevel rims on the halo rings
		// =====================================================================
		VertexConsumer lineVc = buffer.getBuffer(FireflyRenderTypes.ADDITIVE_GLASS_EDGE);
		poseStack.pushPose();
		poseStack.translate(0.0, 0.16, 0.0);
		poseStack.mulPose(Axis.YP.rotationDegrees(spin));
		renderChargeRingEdges(poseStack.last(), lineVc, lowerR, 0.13F, inJust ? 255 : 225, 255, inJust ? 210 : 248, alpha);
		poseStack.popPose();

		if (!isLocalFirstPerson) {
			poseStack.pushPose();
			poseStack.translate(0.0, 1.02 + Mth.sin(chargeTicks * 0.22F) * 0.06F, 0.0);
			poseStack.mulPose(Axis.XP.rotationDegrees(22.0F));
			poseStack.mulPose(Axis.ZP.rotationDegrees(-14.0F));
			poseStack.mulPose(Axis.YP.rotationDegrees(-spin * 1.35F));
			renderChargeRingEdges(poseStack.last(), lineVc, upperR, 0.10F, inJust ? 255 : 225, 255, inJust ? 210 : 248, alpha * 0.92F);
			poseStack.popPose();
		}
		buffer.endLastBatch();

		// =====================================================================
		// Pass 4 & 5: Optical Bloom Orb & Just-Frame 4-Point Diffraction Starlight Glint (3rd-person / others)
		// =====================================================================
		if (!isLocalFirstPerson) {
			float orbR = (0.95F + 0.50F * easeRamp) * (inJust ? 1.28F : 1.0F);
			GlassVfxHelper.renderBillboardGlow(
					poseStack, buffer, camRot, GlassVfxHelper.GLOW_ORB_TEX,
					0.0F, 1.05F, 0.0F, orbR, 0.0F,
					bR, bG, bB, Math.round(alpha * (inJust ? 165.0F : 115.0F))
			);
			buffer.endLastBatch();

			if (charged) {
				float starR = inJust ? (1.55F * (0.90F + 0.25F * justPulse)) : (0.85F + 0.15F * Mth.sin(chargeTicks * 0.5F));
				GlassVfxHelper.renderBillboardGlow(
						poseStack, buffer, camRot, GlassVfxHelper.STAR_FLARE_TEX,
						0.0F, 1.10F, 0.0F, starR, spin * 0.65F,
						inJust ? 255 : 230, 255, inJust ? 210 : 248,
						Math.round(alpha * (inJust ? 235.0F : 150.0F))
				);
				buffer.endLastBatch();
			}
		}

		poseStack.popPose();
	}

	private static void renderChargeGlassRing(
			PoseStack.Pose pose, VertexConsumer glassVc,
			float radius, float halfBand, float halfH,
			int r, int g, int b, float alpha
	) {
		float rOut = radius + halfBand;
		float rIn = Math.max(0.10F, radius - halfBand);
		for (int i = 0; i < RING_SEGMENTS; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / RING_SEGMENTS);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / RING_SEGMENTS);
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
			float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c0 * rOut, 0.0F, s0 * rOut, c0 * radius, +halfH, s0 * radius,
					c1 * radius, +halfH, s1 * radius, c1 * rOut, 0.0F, s1 * rOut,
					r, g, b, 0.22F, alpha);
			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c0 * radius, +halfH, s0 * radius, c0 * rIn, 0.0F, s0 * rIn,
					c1 * rIn, 0.0F, s1 * rIn, c1 * radius, +halfH, s1 * radius,
					r, g, b, 0.16F, alpha);
			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					c1 * rOut, 0.0F, s1 * rOut, c1 * radius, -halfH, s1 * radius,
					c0 * radius, -halfH, s0 * radius, c0 * rOut, 0.0F, s0 * rOut,
					r, g, b, 0.18F, alpha);
		}
	}

	private static void renderChargeRingAdditive(
			Matrix4f mat, VertexConsumer addVc,
			float radius, float halfBand,
			int r, int g, int b, float alpha
	) {
		float rOut = radius + halfBand * 2.4F;
		float rIn = Math.max(0.06F, radius - halfBand * 2.1F);
		int crestA = Math.round(alpha * 155.0F);
		for (int i = 0; i < RING_SEGMENTS; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / RING_SEGMENTS);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / RING_SEGMENTS);
			float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
			float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c0 * radius, 0.0F, s0 * radius, 240, 255, 248, crestA,
					c0 * rOut,   0.0F, s0 * rOut,   r,   g,   b,   0,
					c1 * rOut,   0.0F, s1 * rOut,   r,   g,   b,   0,
					c1 * radius, 0.0F, s1 * radius, 240, 255, 248, crestA);
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c0 * rIn,    0.0F, s0 * rIn,    r,   g,   b,   0,
					c0 * radius, 0.0F, s0 * radius, 240, 255, 248, crestA,
					c1 * radius, 0.0F, s1 * radius, 240, 255, 248, crestA,
					c1 * rIn,    0.0F, s1 * rIn,    r,   g,   b,   0);
		}
	}

	private static void renderChargeRingEdges(
			PoseStack.Pose pose, VertexConsumer lineVc,
			float radius, float halfBand,
			int r, int g, int b, float alpha
	) {
		float rOut = radius + halfBand;
		int a = Math.round(alpha * 205.0F);
		for (int i = 0; i < RING_SEGMENTS; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / RING_SEGMENTS);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / RING_SEGMENTS);
			GlassVfxHelper.emitGlassEdgeLine(pose, lineVc,
					Mth.cos(a0) * rOut, 0.0F, Mth.sin(a0) * rOut,
					Mth.cos(a1) * rOut, 0.0F, Mth.sin(a1) * rOut,
					r, g, b, a);
		}
	}

	private static void renderOrbitingShardsGlass(
			PoseStack.Pose pose, VertexConsumer glassVc,
			float orbitR, float chargeTicks, float spinDeg,
			int gR, int gG, int gB, float alpha, boolean firstPerson
	) {
		int count = 6;
		float baseAngle = (float) Math.toRadians(spinDeg * 1.15F);
		for (int i = 0; i < count; i++) {
			float phase = (chargeTicks * 0.055F + i / (float) count) % 1.0F;
			float y = firstPerson ? (0.18F + phase * 0.72F) : (0.20F + phase * 1.65F);
			float ang = baseAngle + (float) (Math.PI * 2.0 * i / count) + phase * 1.8F;
			float r = orbitR * (1.08F - 0.25F * phase);
			float shardFade = alpha * Mth.sin(phase * (float) Math.PI);
			GlassVfxHelper.renderCrystalShardGlass(pose, glassVc,
					Mth.cos(ang) * r, y, Mth.sin(ang) * r,
					0.068F, 0.145F, 0.068F, gR, gG, gB, shardFade);
		}
	}

	private static void renderOrbitingShardsGlow(
			Matrix4f mat, VertexConsumer addVc,
			float orbitR, float chargeTicks, float spinDeg,
			float alpha, boolean firstPerson
	) {
		int count = 6;
		float baseAngle = (float) Math.toRadians(spinDeg * 1.15F);
		for (int i = 0; i < count; i++) {
			float phase = (chargeTicks * 0.055F + i / (float) count) % 1.0F;
			float y = firstPerson ? (0.18F + phase * 0.72F) : (0.20F + phase * 1.65F);
			float ang = baseAngle + (float) (Math.PI * 2.0 * i / count) + phase * 1.8F;
			float r = orbitR * (1.08F - 0.25F * phase);
			float shardFade = alpha * Mth.sin(phase * (float) Math.PI);
			GlassVfxHelper.renderCrystalShardGlow(mat, addVc,
					Mth.cos(ang) * r, y, Mth.sin(ang) * r,
					0.072F, 0.155F, 0.072F, shardFade);
		}
	}

	private static void renderAscendingLightStreams(
			Matrix4f mat, VertexConsumer addVc,
			float radius, float chargeTicks,
			int bR, int bG, int bB, float alpha, boolean firstPerson
	) {
		int streams = 6;
		float maxH = firstPerson ? 0.95F : 2.15F;
		for (int i = 0; i < streams; i++) {
			float phase = (chargeTicks * 0.065F + i / (float) streams) % 1.0F;
			float ang = (float) (Math.PI * 2.0 * i / streams) + chargeTicks * 0.08F + phase * 1.1F;
			float c = Mth.cos(ang), s = Mth.sin(ang);
			float tx = -s * 0.095F, tz = c * 0.095F;

			float rBot = radius * (1.12F - 0.20F * phase);
			float rTop = radius * (0.98F - 0.22F * phase);
			float yBot = phase * maxH * 0.65F;
			float yMid = yBot + maxH * 0.22F;
			float yTop = yBot + maxH * 0.44F;

			int midA = Math.round(alpha * Mth.sin(phase * (float) Math.PI) * 145.0F);
			if (midA <= 4) {
				continue;
			}

			// Lower fade-in half (0 -> midA)
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c * rBot - tx, yBot, s * rBot - tz, bR, bG, bB, 0,
					c * rBot + tx, yBot, s * rBot + tz, bR, bG, bB, 0,
					c * rTop + tx, yMid, s * rTop + tz, 235, 255, 248, midA,
					c * rTop - tx, yMid, s * rTop - tz, 235, 255, 248, midA);

			// Upper fade-out half (midA -> 0)
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					c * rTop - tx, yMid, s * rTop - tz, 235, 255, 248, midA,
					c * rTop + tx, yMid, s * rTop + tz, 235, 255, 248, midA,
					c * rTop + tx * 0.4F, yTop, s * rTop + tz * 0.4F, bR, bG, bB, 0,
					c * rTop - tx * 0.4F, yTop, s * rTop - tz * 0.4F, bR, bG, bB, 0);
		}
	}

	// =========================================================================
	// 2. First-Person Screen-Flank Translucent Glass & Additive Light Charge VFX!
	// =========================================================================

	public static void renderFirstPersonScreenFlanks(RenderGuiEvent.Post event) {
		if (!com.fireflysword.client.FireflyVfxSettings.chargeAura()) {
			hudEnvelope = 0.0F;
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson()) {
			hudEnvelope = 0.0F;
			return;
		}

		long nowMs = Util.getMillis();
		float dt = lastFrameMillis == 0L ? 0.016F : Mth.clamp((nowMs - lastFrameMillis) / 1000.0F, 0.001F, 0.08F);
		lastFrameMillis = nowMs;

		boolean ultCharge = player.isAlive()
				&& player.getMainHandItem().getItem() instanceof FireflyUltimateSwordItem
				&& com.fireflysword.client.FireflyClientUltState.isUltCharging();
		boolean charging = ultCharge
				|| (player.isAlive()
				&& player.isUsingItem()
				&& player.getUseItem().getItem() instanceof FireflyResonantSwordItem);

		if (charging) {
		float partialTicks = event.getPartialTick();
			lastChargeTicks = ultCharge
					? com.fireflysword.client.FireflyClientUltState.getChargeTicks(partialTicks)
					: (player.getTicksUsingItem() + partialTicks);
			lastWasJust = lastChargeTicks >= JUST_START_TICKS && lastChargeTicks <= JUST_END_TICKS;
			hudEnvelope = Math.min(1.0F, hudEnvelope + dt * 7.5F);
		} else {
			hudEnvelope = Math.max(0.0F, hudEnvelope - dt * 3.8F);
		}

		if (hudEnvelope <= 0.015F) {
			return;
		}

		GuiGraphics gui = event.getGuiGraphics();
		int sw = gui.guiWidth();
		int sh = gui.guiHeight();
		Matrix4f mat = gui.pose().last().pose();
		MultiBufferSource.BufferSource buffer = gui.bufferSource();

		float chargeTicks = lastChargeTicks;
		float chargeProgress = Mth.clamp(chargeTicks / SA_CHARGE_TICKS, 0.0F, 1.0F);
		float easeProg = 1.0F - (1.0F - chargeProgress) * (1.0F - chargeProgress);
		boolean charged = chargeTicks >= SA_CHARGE_TICKS;
		boolean inJust = charging ? (chargeTicks >= JUST_START_TICKS && chargeTicks <= JUST_END_TICKS) : lastWasJust;

		float timeSec = nowMs * 0.001F;
		float breathe = 0.5F + 0.5F * Mth.sin(timeSec * (inJust ? 16.0F : 7.5F));
		float env = hudEnvelope * (0.35F + 0.65F * easeProg);

		// Color scheme: cool aquamarine -> emerald-mint when charged -> blazing champagne-gold on Just-Frame!
		int rMain = inJust ? 255 : (charged ? 102 : 58);
		int gMain = inJust ? 228 : (charged ? 248 : 235);
		int bMain = inJust ? 128 : (charged ? 218 : 230);

		int rRim = inJust ? 255 : 225;
		int gRim = 255;
		int bRim = inJust ? 205 : 248;

		// =====================================================================
		// Pass 1 (GUI_GLASS): Symmetrical Left & Right Frosted Crystal Glass Wing-Arcs + 10 Rising Glass Shards
		// =====================================================================
		VertexConsumer glassVc = buffer.getBuffer(FireflyRenderTypes.GUI_GLASS);
		for (int side : new int[] {-1, 1}) {
			drawFlankGlassWing(mat, glassVc, sw, sh, side, easeProg, inJust, breathe, env, rMain, gMain, bMain, rRim, gRim, bRim);
			drawFlankGlassShards(mat, glassVc, sw, sh, side, timeSec, env, rMain, gMain, bMain);
		}
		gui.flush();

		// =====================================================================
		// Pass 2 (GUI_ADDITIVE): Soft Peripheral Light Vignette + Additive Inner Charge Ribbons + Shard Sparkles
		// =====================================================================
		VertexConsumer addVc = buffer.getBuffer(FireflyRenderTypes.GUI_ADDITIVE);
		for (int side : new int[] {-1, 1}) {
			drawFlankPeripheralGlow(mat, addVc, sw, sh, side, easeProg, inJust, breathe, env, rMain, gMain, bMain);
			drawFlankEnergyFilament(mat, addVc, sw, sh, side, chargeProgress, inJust, breathe, env, rMain, gMain, bMain, rRim, gRim, bRim);
			drawFlankShardGlows(mat, addVc, sw, sh, side, timeSec, env, rRim, gRim, bRim);
		}
		gui.flush();

		// =====================================================================
		// Pass 3 & 4 (GUI Additive Optical Bloom Orbs & Spinning 4-Point Starlight Flares on Both Flanks!)
		// =====================================================================
		float flankInset = sw * (0.068F - 0.012F * easeProg);
		float leftX = flankInset;
		float rightX = sw - flankInset;
		float midY = sh * 0.50F;
		float orbSize = Math.min(sw, sh) * (inJust ? 0.24F : 0.18F) * (0.85F + 0.20F * breathe);
		float starSize = Math.min(sw, sh) * (inJust ? 0.16F : 0.105F) * (0.88F + 0.18F * breathe);

		VertexConsumer orbVc = buffer.getBuffer(FireflyRenderTypes.guiAdditiveGlow(GlassVfxHelper.GLOW_ORB_TEX));
		int orbA = Math.round(env * (inJust ? 155.0F : 110.0F));
		drawGuiGlowQuad(mat, orbVc, leftX,  midY, orbSize, 0.0F, rMain, gMain, bMain, orbA);
		drawGuiGlowQuad(mat, orbVc, rightX, midY, orbSize, 0.0F, rMain, gMain, bMain, orbA);
		gui.flush();

		VertexConsumer starVc = buffer.getBuffer(FireflyRenderTypes.guiAdditiveGlow(GlassVfxHelper.STAR_FLARE_TEX));
		int starA = Math.round(env * (inJust ? 225.0F : (charged ? 170.0F : 115.0F)));
		float spinRad = timeSec * (inJust ? 2.4F : 1.1F);
		drawGuiGlowQuad(mat, starVc, leftX,  midY, starSize, +spinRad, rRim, gRim, bRim, starA);
		drawGuiGlowQuad(mat, starVc, rightX, midY, starSize, -spinRad, rRim, gRim, bRim, starA);
		// Smaller upper/lower tip starlight glints along each wingtip when charged!
		if (charged) {
			float tipYTop = sh * 0.24F;
			float tipYBot = sh * 0.76F;
			float tipXInset = sw * 0.032F;
			float smallStar = starSize * 0.52F;
			int tipA = Math.round(starA * 0.72F);
			drawGuiGlowQuad(mat, starVc, tipXInset,      tipYTop, smallStar, -spinRad * 1.4F, rRim, gRim, bRim, tipA);
			drawGuiGlowQuad(mat, starVc, sw - tipXInset, tipYTop, smallStar, +spinRad * 1.4F, rRim, gRim, bRim, tipA);
			drawGuiGlowQuad(mat, starVc, tipXInset,      tipYBot, smallStar, +spinRad * 1.4F, rRim, gRim, bRim, tipA);
			drawGuiGlowQuad(mat, starVc, sw - tipXInset, tipYBot, smallStar, -spinRad * 1.4F, rRim, gRim, bRim, tipA);
		}
		gui.flush();
	}

	/**
	 * Draws a sweeping translucent frosted crystal-glass SAM energy wing-arc hugging one side of the 1st-person screen.
	 * side = -1 (left flank) or +1 (right flank).
	 */
	private static void drawFlankGlassWing(
			Matrix4f mat, VertexConsumer vc,
			int sw, int sh, int side,
			float easeProg, boolean inJust, float breathe, float env,
			int rMain, int gMain, int bMain, int rRim, int gRim, int bRim
	) {
		int segs = 14;
		float edgeX = side < 0 ? 0.0F : (float) sw;
		float dir = side < 0 ? 1.0F : -1.0F; // points inward from screen edge

		float yTop = sh * 0.16F;
		float yBot = sh * 0.84F;
		float maxInward = sw * (0.082F + 0.014F * easeProg + (inJust ? 0.012F * breathe : 0.0F));
		float glassThick = sw * 0.022F;

		for (int i = 0; i < segs; i++) {
			float u0 = i / (float) segs;
			float u1 = (i + 1) / (float) segs;
			float y0 = Mth.lerp(u0, yTop, yBot);
			float y1 = Mth.lerp(u1, yTop, yBot);

			// Smooth sweeping crescent curve peaking cleanly at vertical center (u = 0.5)
			float arch0 = Mth.sin(u0 * (float) Math.PI);
			float arch1 = Mth.sin(u1 * (float) Math.PI);
			float curve0 = (float) Math.pow(arch0, 0.80);
			float curve1 = (float) Math.pow(arch1, 0.80);

			float xOuter0 = edgeX + dir * (maxInward * curve0);
			float xOuter1 = edgeX + dir * (maxInward * curve1);
			float xInner0 = xOuter0 - dir * (glassThick * (0.25F + 0.75F * curve0));
			float xInner1 = xOuter1 - dir * (glassThick * (0.25F + 0.75F * curve1));

			// Frosted glass bevel: brighter glossy rim on the inner curve facing center crosshair, clear sea-glass toward edge!
			int aRim0  = Math.round(env * curve0 * (inJust ? 135.0F : 108.0F));
			int aRim1  = Math.round(env * curve1 * (inJust ? 135.0F : 108.0F));
			int aBody0 = Math.round(env * curve0 * 46.0F);
			int aBody1 = Math.round(env * curve1 * 46.0F);

			emit2dQuad(mat, vc,
					xInner0, y0, rMain, gMain, bMain, aBody0,
					xOuter0, y0, rRim,  gRim,  bRim,  aRim0,
					xOuter1, y1, rRim,  gRim,  bRim,  aRim1,
					xInner1, y1, rMain, gMain, bMain, aBody1);

			// Secondary slim floating glass accent fin slightly closer to edge
			float xFinA0 = xInner0 - dir * (sw * 0.008F);
			float xFinA1 = xInner1 - dir * (sw * 0.008F);
			float xFinB0 = xFinA0 - dir * (glassThick * 0.55F * curve0);
			float xFinB1 = xFinA1 - dir * (glassThick * 0.55F * curve1);
			emit2dQuad(mat, vc,
					xFinB0, y0, rMain, gMain, bMain, 0,
					xFinA0, y0, rMain, gMain, bMain, Math.round(aRim0 * 0.52F),
					xFinA1, y1, rMain, gMain, bMain, Math.round(aRim1 * 0.52F),
					xFinB1, y1, rMain, gMain, bMain, 0);
		}
	}

	/**
	 * Soft additive atmospheric light glow hugging the left/right screen borders (zero harsh edge!).
	 */
	private static void drawFlankPeripheralGlow(
			Matrix4f mat, VertexConsumer vc,
			int sw, int sh, int side,
			float easeProg, boolean inJust, float breathe, float env,
			int rMain, int gMain, int bMain
	) {
		float edgeX = side < 0 ? 0.0F : (float) sw;
		float dir = side < 0 ? 1.0F : -1.0F;
		float glowW = sw * (0.16F + 0.04F * easeProg + (inJust ? 0.03F * breathe : 0.0F));
		int edgeA = Math.round(env * (inJust ? 105.0F : 76.0F));

		// Smooth 3-band vertical gradient (top fade -> bright middle -> bottom fade), horizontal edgeA -> 0!
		float y0 = 0.0F, y1 = sh * 0.25F, y2 = sh * 0.75F, y3 = (float) sh;
		int softA = Math.round(edgeA * 0.35F);

		emit2dQuad(mat, vc,
				edgeX, y0, rMain, gMain, bMain, softA,
				edgeX + dir * glowW, y0, rMain, gMain, bMain, 0,
				edgeX + dir * glowW, y1, rMain, gMain, bMain, 0,
				edgeX, y1, rMain, gMain, bMain, edgeA);
		emit2dQuad(mat, vc,
				edgeX, y1, rMain, gMain, bMain, edgeA,
				edgeX + dir * glowW, y1, rMain, gMain, bMain, 0,
				edgeX + dir * glowW, y2, rMain, gMain, bMain, 0,
				edgeX, y2, rMain, gMain, bMain, edgeA);
		emit2dQuad(mat, vc,
				edgeX, y2, rMain, gMain, bMain, edgeA,
				edgeX + dir * glowW, y2, rMain, gMain, bMain, 0,
				edgeX + dir * glowW, y3, rMain, gMain, bMain, 0,
				edgeX, y3, rMain, gMain, bMain, softA);
	}

	/**
	 * Glowing additive charge filament & optical aura riding along the crystal wing-arc curve.
	 * Visually fills symmetrically from center outward as charge climbs to SA ready -> golden Just!
	 */
	private static void drawFlankEnergyFilament(
			Matrix4f mat, VertexConsumer vc,
			int sw, int sh, int side,
			float chargeProg, boolean inJust, float breathe, float env,
			int rMain, int gMain, int bMain, int rRim, int gRim, int bRim
	) {
		int segs = 14;
		float edgeX = side < 0 ? 0.0F : (float) sw;
		float dir = side < 0 ? 1.0F : -1.0F;
		float yTop = sh * 0.16F, yBot = sh * 0.84F;
		float easeProg = 1.0F - (1.0F - chargeProg) * (1.0F - chargeProg);
		float maxInward = sw * (0.082F + 0.014F * easeProg + (inJust ? 0.012F * breathe : 0.0F));
		float glowHalf = sw * (inJust ? 0.022F : 0.016F);

		for (int i = 0; i < segs; i++) {
			float u0 = i / (float) segs;
			float u1 = (i + 1) / (float) segs;
			// Active charge fill spreads cleanly outward from middle (u=0.5) toward both tips!
			float distMid0 = Math.abs(u0 - 0.5F) * 2.0F;
			float distMid1 = Math.abs(u1 - 0.5F) * 2.0F;
			float fill0 = Mth.clamp((chargeProg * 1.15F - distMid0) * 3.5F, 0.20F, 1.0F);
			float fill1 = Mth.clamp((chargeProg * 1.15F - distMid1) * 3.5F, 0.20F, 1.0F);

			float y0 = Mth.lerp(u0, yTop, yBot);
			float y1 = Mth.lerp(u1, yTop, yBot);
			float curve0 = (float) Math.pow(Mth.sin(u0 * (float) Math.PI), 0.80);
			float curve1 = (float) Math.pow(Mth.sin(u1 * (float) Math.PI), 0.80);

			float cx0 = edgeX + dir * (maxInward * curve0);
			float cx1 = edgeX + dir * (maxInward * curve1);

			int a0 = Math.round(env * curve0 * fill0 * (inJust ? 220.0F : 168.0F));
			int a1 = Math.round(env * curve1 * fill1 * (inJust ? 220.0F : 168.0F));

			// Outward-fading additive halo on both sides of the crystal wing's leading crest!
			emit2dQuad(mat, vc,
					cx0, y0, rRim, gRim, bRim, a0,
					cx0 + dir * glowHalf, y0, rMain, gMain, bMain, 0,
					cx1 + dir * glowHalf, y1, rMain, gMain, bMain, 0,
					cx1, y1, rRim, gRim, bRim, a1);
			emit2dQuad(mat, vc,
					cx0 - dir * glowHalf * 1.4F, y0, rMain, gMain, bMain, 0,
					cx0, y0, rRim, gRim, bRim, a0,
					cx1, y1, rRim, gRim, bRim, a1,
					cx1 - dir * glowHalf * 1.4F, y1, rMain, gMain, bMain, 0);
		}
	}

	private static void drawFlankGlassShards(
			Matrix4f mat, VertexConsumer vc,
			int sw, int sh, int side, float timeSec, float env,
			int rMain, int gMain, int bMain
	) {
		float edgeX = side < 0 ? 0.0F : (float) sw;
		float dir = side < 0 ? 1.0F : -1.0F;
		for (int i = 0; i < 5; i++) {
			float phase = (timeSec * (0.42F + (i % 3) * 0.14F) + i * 0.21F + (side > 0 ? 0.11F : 0.0F)) % 1.0F;
			float y = Mth.lerp(phase, sh * 0.86F, sh * 0.14F);
			float arch = Mth.sin(phase * (float) Math.PI);
			float x = edgeX + dir * sw * (0.025F + 0.072F * ((i * 37) % 10) / 10.0F + 0.022F * arch);
			float rx = sw * (0.0045F + (i % 2) * 0.0018F);
			float ry = rx * 2.15F;
			int a = Math.round(env * arch * 125.0F);
			if (a <= 3) {
				continue;
			}
			// Faceted 2D diamond glass shard (bright frosty top highlight -> icy translucent lower facets)
			emit2dQuad(mat, vc,
					x,      y - ry, 248,   255,   252,   Math.min(220, Math.round(a * 1.45F)),
					x - rx, y,      rMain, gMain, bMain, a,
					x,      y + ry, rMain, gMain, bMain, Math.round(a * 0.65F),
					x + rx, y,      235,   255,   248,   Math.round(a * 1.15F));
		}
	}

	private static void drawFlankShardGlows(
			Matrix4f mat, VertexConsumer vc,
			int sw, int sh, int side, float timeSec, float env,
			int rRim, int gRim, int bRim
	) {
		float edgeX = side < 0 ? 0.0F : (float) sw;
		float dir = side < 0 ? 1.0F : -1.0F;
		for (int i = 0; i < 5; i++) {
			float phase = (timeSec * (0.42F + (i % 3) * 0.14F) + i * 0.21F + (side > 0 ? 0.11F : 0.0F)) % 1.0F;
			float y = Mth.lerp(phase, sh * 0.86F, sh * 0.14F);
			float arch = Mth.sin(phase * (float) Math.PI);
			float x = edgeX + dir * sw * (0.025F + 0.072F * ((i * 37) % 10) / 10.0F + 0.022F * arch);
			float rx = sw * (0.0075F + (i % 2) * 0.0025F);
			float ry = rx * 2.3F;
			int a = Math.round(env * arch * 155.0F);
			if (a <= 3) {
				continue;
			}
			emit2dQuad(mat, vc,
					x,      y - ry, rRim, gRim, bRim, 0,
					x - rx, y,      rRim, gRim, bRim, 0,
					x,      y + ry, rRim, gRim, bRim, 0,
					x,      y,      255,  255,  255,  a);
			emit2dQuad(mat, vc,
					x,      y - ry, rRim, gRim, bRim, 0,
					x,      y,      255,  255,  255,  a,
					x,      y + ry, rRim, gRim, bRim, 0,
					x + rx, y,      rRim, gRim, bRim, 0);
		}
	}

	private static void drawGuiGlowQuad(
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

	private static void emit2dQuad(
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
