package com.fireflysword.client.renderer;

import com.fireflysword.entity.FireflyDriveEntity;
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
 * Firefly Sword v2.5.0 Volumetric Glass & Additive Bloom renderer for FireflyDriveEntity (流萤琉璃月牙剑气波).
 * Zero flat sticker/texture look:
 * 1. Sculpted 12-segment 3D beveled translucent crystal-glass crescent prism with live camera Fresnel + specular glint
 * 2. Crisp additive glowing crystal bevel rim lines
 * 3. Multi-shell pure vertex-colored additive volumetric energy wake (fades seamlessly to 0 alpha at all edges!)
 * 4. Trailing 3D translucent diamond crystal shards + optical Gaussian bloom orb & starlight flare on blade apex!
 */
public class FireflyDriveRenderer extends EntityRenderer<FireflyDriveEntity> {
	private static final int ARC_SEGMENTS = 12;

	public FireflyDriveRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.0F;
	}

	@Override
	public void render(
			FireflyDriveEntity entity,
			float entityYaw,
			float partialTicks,
			PoseStack poseStack,
			MultiBufferSource buffer,
			int packedLight
	) {
		int lifetime = Math.max(1, entity.getLifetime());
		float age = entity.tickCount + partialTicks;
		float lifeFrac = Mth.clamp(age / (float) lifetime, 0.0F, 1.0F);

		// Crisp unfurl on launch + subtle living breath shimmer + gentle expansion over 10s cruise
		float spawnScale = Mth.clamp(age / 2.0F, 0.35F, 1.0F);
		float grow = 1.0F + 0.22F * lifeFrac + 0.032F * Mth.sin(age * 0.26F);
		float scale = entity.getScale() * spawnScale * grow;

		// Stay vivid for 82% of 10-second lifetime (~8.2s), then smoothly dissolve over final 1.8s
		float fadeAlpha = lifeFrac < 0.82F
				? 1.0F
				: Mth.clamp(1.0F - ((lifeFrac - 0.82F) / 0.18F) * ((lifeFrac - 0.82F) / 0.18F), 0.0F, 1.0F);
		if (fadeAlpha <= 0.02F) {
			return;
		}

		boolean empowered = entity.isEmpowered();
		// Sea-glass base tint (cooler icy cyan normally; warmer luminous emerald-lime when empowered!)
		int glassR = empowered ? 96 : 58;
		int glassG = empowered ? 245 : 230;
		int glassB = empowered ? 215 : 226;

		// Volumetric bloom RGB
		int bloomR = empowered ? 128 : 68;
		int bloomG = 250;
		int bloomB = empowered ? 212 : 232;

		float yaw = Mth.rotLerp(partialTicks, entity.yRotO, entity.getYRot());
		float pitch = Mth.rotLerp(partialTicks, entity.xRotO, entity.getXRot());
		float roll = entity.getRoll();

		poseStack.pushPose();
		// Align local +Z directly along flight velocity vector, then apply blade slash roll
		poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
		poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));
		poseStack.mulPose(Axis.ZP.rotationDegrees(roll));

		PoseStack.Pose pose = poseStack.last();
		Matrix4f mat = pose.pose();

		float halfW = 1.65F * scale;
		float chord = 1.40F * scale;
		float maxThick = 0.085F * scale;

		// Pass 1 (GLASS_CRYSTAL): 3D Translucent Crystal Glass Crescent + Trailing Glass Shard Shells
		VertexConsumer glassVc = buffer.getBuffer(FireflyRenderTypes.GLASS_CRYSTAL);
		renderGlassCrescentPrism(pose, glassVc, halfW, chord, maxThick, glassR, glassG, glassB, fadeAlpha);
		for (int i = 0; i < 4; i++) {
			float side = (i % 2 == 0) ? -1.0F : 1.0F;
			float tier = (i / 2 == 0) ? 0.45F : 0.82F;
			float sx = side * halfW * tier;
			float sz = -chord * (0.45F + 0.55F * tier) - ((age * 0.14F + i * 0.35F) % 0.85F) * scale;
			float sy = Mth.sin(age * 0.55F + i * 1.9F) * 0.16F * scale;
			float rShard = (0.055F + (i % 2) * 0.02F) * scale;
			GlassVfxHelper.renderCrystalShardGlass(pose, glassVc, sx, sy, sz, rShard, rShard * 0.65F, rShard * 1.85F, glassR, glassG, glassB, fadeAlpha * 0.85F);
		}

		// Pass 2 (ADDITIVE_LIGHT): Volumetric Additive Energy Wake + Shard Core Sparkles
		VertexConsumer addVc = buffer.getBuffer(FireflyRenderTypes.ADDITIVE_LIGHT);
		renderVolumetricLightWake(mat, addVc, halfW, chord, maxThick, bloomR, bloomG, bloomB, fadeAlpha);
		for (int i = 0; i < 4; i++) {
			float side = (i % 2 == 0) ? -1.0F : 1.0F;
			float tier = (i / 2 == 0) ? 0.45F : 0.82F;
			float sx = side * halfW * tier;
			float sz = -chord * (0.45F + 0.55F * tier) - ((age * 0.14F + i * 0.35F) % 0.85F) * scale;
			float sy = Mth.sin(age * 0.55F + i * 1.9F) * 0.16F * scale;
			float rShard = (0.055F + (i % 2) * 0.02F) * scale;
			GlassVfxHelper.renderCrystalShardGlow(mat, addVc, sx, sy, sz, rShard, rShard * 0.65F, rShard * 1.85F, fadeAlpha * 0.85F);
		}

		// Pass 3 (ADDITIVE_GLASS_EDGE): Crisp Specular Glowing Crystal Bevel Edge Lines
		VertexConsumer lineVc = buffer.getBuffer(FireflyRenderTypes.ADDITIVE_GLASS_EDGE);
		renderCrystalEdgeLines(pose, lineVc, halfW, chord, maxThick, fadeAlpha);

		poseStack.popPose();

		// 5. Camera-billboarded Optical Gaussian Bloom Orb & 4-Point Diffraction Starlight Glint on blade nose!
		Quaternionf camRot = this.entityRenderDispatcher.cameraOrientation();
		float yawRad = (float) Math.toRadians(yaw);
		float pitchRad = (float) Math.toRadians(pitch);
		float noseDist = 0.48F * chord;
		float fwdX = Mth.cos(pitchRad) * Mth.sin(yawRad) * noseDist;
		float fwdY = Mth.sin(pitchRad) * noseDist;
		float fwdZ = Mth.cos(pitchRad) * Mth.cos(yawRad) * noseDist;

		GlassVfxHelper.renderBillboardGlow(
				poseStack, buffer, camRot, GlassVfxHelper.GLOW_ORB_TEX,
				fwdX, fwdY, fwdZ,
				1.35F * scale, 0.0F,
				bloomR, bloomG, bloomB, Math.round(fadeAlpha * 140.0F)
		);
		GlassVfxHelper.renderBillboardGlow(
				poseStack, buffer, camRot, GlassVfxHelper.STAR_FLARE_TEX,
				fwdX, fwdY, fwdZ,
				0.95F * scale, age * 9.0F + roll * 0.5F,
				235, 255, 248, Math.round(fadeAlpha * 175.0F)
		);
	}

	private static void renderGlassCrescentPrism(
			PoseStack.Pose pose,
			VertexConsumer glassVc,
			float halfW,
			float chord,
			float maxThick,
			int baseR, int baseG, int baseB,
			float fadeAlpha
	) {
		for (int i = 0; i < ARC_SEGMENTS; i++) {
			float t0 = (i / (float) ARC_SEGMENTS) * 2.0F - 1.0F;
			float t1 = ((i + 1) / (float) ARC_SEGMENTS) * 2.0F - 1.0F;

			float w0 = Math.max(0.0F, 1.0F - t0 * t0);
			float w1 = Math.max(0.0F, 1.0F - t1 * t1);

			float x0 = t0 * halfW;
			float x1 = t1 * halfW;

			// Swept crescent curve along Z (center juts forward, wingtips sweep cleanly back)
			float zSweep0 = -0.62F * chord * t0 * t0;
			float zSweep1 = -0.62F * chord * t1 * t1;

			float zLead0 = zSweep0 + 0.48F * chord * (0.28F + 0.72F * w0);
			float zLead1 = zSweep1 + 0.48F * chord * (0.28F + 0.72F * w1);

			float zRidge0 = zLead0 - 0.28F * chord * (0.30F + 0.70F * w0);
			float zRidge1 = zLead1 - 0.28F * chord * (0.30F + 0.70F * w1);

			float zTail0 = zLead0 - 0.88F * chord * (0.22F + 0.78F * w0);
			float zTail1 = zLead1 - 0.88F * chord * (0.22F + 0.78F * w1);

			float yTh0 = maxThick * (float) Math.pow(w0, 0.75);
			float yTh1 = maxThick * (float) Math.pow(w1, 0.75);

			float segFade = fadeAlpha * (0.40F + 0.60F * Math.max(w0, w1));

			// Front upper bevel facet (Leading razor edge -> Upper crystal ridge)
			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					x0, 0.0F, zLead0,
					x0, +yTh0, zRidge0,
					x1, +yTh1, zRidge1,
					x1, 0.0F, zLead1,
					baseR, baseG, baseB, 0.24F, segFade);

			// Front lower bevel facet (Leading razor edge -> Lower crystal ridge)
			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					x1, 0.0F, zLead1,
					x1, -yTh1, zRidge1,
					x0, -yTh0, zRidge0,
					x0, 0.0F, zLead0,
					baseR, baseG, baseB, 0.24F, segFade);

			// Rear upper tapered glass facet (Upper ridge -> feathered tail edge)
			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					x0, +yTh0, zRidge0,
					x0, 0.0F, zTail0,
					x1, 0.0F, zTail1,
					x1, +yTh1, zRidge1,
					baseR, baseG, baseB, 0.16F, segFade * 0.82F);

			// Rear lower tapered glass facet (Lower ridge -> feathered tail edge)
			GlassVfxHelper.emitGlassQuad(pose, glassVc,
					x1, -yTh1, zRidge1,
					x1, 0.0F, zTail1,
					x0, 0.0F, zTail0,
					x0, -yTh0, zRidge0,
					baseR, baseG, baseB, 0.16F, segFade * 0.82F);
		}
	}

	private static void renderCrystalEdgeLines(
			PoseStack.Pose pose,
			VertexConsumer lineVc,
			float halfW,
			float chord,
			float maxThick,
			float fadeAlpha
	) {
		for (int i = 0; i < ARC_SEGMENTS; i++) {
			float t0 = (i / (float) ARC_SEGMENTS) * 2.0F - 1.0F;
			float t1 = ((i + 1) / (float) ARC_SEGMENTS) * 2.0F - 1.0F;
			float w0 = Math.max(0.0F, 1.0F - t0 * t0);
			float w1 = Math.max(0.0F, 1.0F - t1 * t1);

			float x0 = t0 * halfW, x1 = t1 * halfW;
			float zSweep0 = -0.62F * chord * t0 * t0;
			float zSweep1 = -0.62F * chord * t1 * t1;
			float zLead0 = zSweep0 + 0.48F * chord * (0.28F + 0.72F * w0);
			float zLead1 = zSweep1 + 0.48F * chord * (0.28F + 0.72F * w1);
			float zRidge0 = zLead0 - 0.28F * chord * (0.30F + 0.70F * w0);
			float zRidge1 = zLead1 - 0.28F * chord * (0.30F + 0.70F * w1);
			float yTh0 = maxThick * (float) Math.pow(w0, 0.75);
			float yTh1 = maxThick * (float) Math.pow(w1, 0.75);

			int edgeA = Math.round(fadeAlpha * (0.30F + 0.70F * Math.max(w0, w1)) * 225.0F);
			int ridgeA = Math.round(edgeA * 0.72F);

			// Blazing razor leading edge highlight
			GlassVfxHelper.emitGlassEdgeLine(pose, lineVc, x0, 0.0F, zLead0, x1, 0.0F, zLead1, 240, 255, 248, edgeA);
			// Upper & lower crystal facet specular ridges
			GlassVfxHelper.emitGlassEdgeLine(pose, lineVc, x0, +yTh0, zRidge0, x1, +yTh1, zRidge1, 185, 255, 244, ridgeA);
			GlassVfxHelper.emitGlassEdgeLine(pose, lineVc, x0, -yTh0, zRidge0, x1, -yTh1, zRidge1, 185, 255, 244, ridgeA);
		}
	}

	private static void renderVolumetricLightWake(
			Matrix4f mat,
			VertexConsumer addVc,
			float halfW,
			float chord,
			float maxThick,
			int bR, int bG, int bB,
			float fadeAlpha
	) {
		// Smooth hardware-interpolated additive light ribbons: outer edges ALWAYS hit alpha = 0!
		for (int i = 0; i < ARC_SEGMENTS; i++) {
			float t0 = (i / (float) ARC_SEGMENTS) * 2.0F - 1.0F;
			float t1 = ((i + 1) / (float) ARC_SEGMENTS) * 2.0F - 1.0F;
			float w0 = Math.max(0.0F, 1.0F - t0 * t0);
			float w1 = Math.max(0.0F, 1.0F - t1 * t1);

			float x0 = t0 * halfW * 1.12F;
			float x1 = t1 * halfW * 1.12F;

			float zSweep0 = -0.62F * chord * t0 * t0;
			float zSweep1 = -0.62F * chord * t1 * t1;

			float zCore0 = zSweep0 + 0.46F * chord * (0.28F + 0.72F * w0);
			float zCore1 = zSweep1 + 0.46F * chord * (0.28F + 0.72F * w1);

			// Soft forward optical halo feather ahead of cutting nose (alpha -> 0)
			float zAhead0 = zCore0 + 0.34F * chord * (0.25F + 0.75F * w0);
			float zAhead1 = zCore1 + 0.34F * chord * (0.25F + 0.75F * w1);

			// Long silky trailing energy light wake behind blade (alpha -> 0)
			float zWakeMid0 = zCore0 - 0.55F * chord * (0.30F + 0.70F * w0);
			float zWakeMid1 = zCore1 - 0.55F * chord * (0.30F + 0.70F * w1);
			float zWakeEnd0 = zCore0 - 1.65F * chord * (0.25F + 0.75F * w0);
			float zWakeEnd1 = zCore1 - 1.65F * chord * (0.25F + 0.75F * w1);

			int coreA0 = Math.round(fadeAlpha * w0 * 215.0F);
			int coreA1 = Math.round(fadeAlpha * w1 * 215.0F);
			int midA0  = Math.round(fadeAlpha * w0 * 115.0F);
			int midA1  = Math.round(fadeAlpha * w1 * 115.0F);

			// A. Forward optical bloom lip (Core white-mint -> 0 ahead)
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					x0, 0.0F, zCore0,  245, 255, 248, coreA0,
					x0, 0.0F, zAhead0, bR,  bG,  bB,  0,
					x1, 0.0F, zAhead1, bR,  bG,  bB,  0,
					x1, 0.0F, zCore1,  245, 255, 248, coreA1);

			// B. Inner blazing trailing energy band (Core white-mint -> Mid cyan)
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					x0, 0.0F, zCore0,    245, 255, 248, coreA0,
					x0, 0.0F, zWakeMid0, bR,  bG,  bB,  midA0,
					x1, 0.0F, zWakeMid1, bR,  bG,  bB,  midA1,
					x1, 0.0F, zCore1,    245, 255, 248, coreA1);

			// C. Long silky outer atmospheric light trail (Mid cyan -> 0 invisible fade)
			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					x0, 0.0F, zWakeMid0, bR, bG, bB, midA0,
					x0, 0.0F, zWakeEnd0, 24, 178, 200, 0,
					x1, 0.0F, zWakeEnd1, 24, 178, 200, 0,
					x1, 0.0F, zWakeMid1, bR, bG, bB, midA1);

			// D. Vertical volumetric light aura fins (+Y and -Y fading smoothly to 0 so edge-on views glow softly!)
			float haloH0 = (maxThick * 4.8F) * (0.25F + 0.75F * w0);
			float haloH1 = (maxThick * 4.8F) * (0.25F + 0.75F * w1);
			int finA0 = Math.round(fadeAlpha * w0 * 125.0F);
			int finA1 = Math.round(fadeAlpha * w1 * 125.0F);

			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					x0, 0.0F,    zCore0, 220, 255, 248, finA0,
					x0, +haloH0, zCore0 - 0.18F * chord, bR, bG, bB, 0,
					x1, +haloH1, zCore1 - 0.18F * chord, bR, bG, bB, 0,
					x1, 0.0F,    zCore1, 220, 255, 248, finA1);

			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					x0, 0.0F,    zCore0, 220, 255, 248, finA0,
					x0, -haloH0, zCore0 - 0.18F * chord, bR, bG, bB, 0,
					x1, -haloH1, zCore1 - 0.18F * chord, bR, bG, bB, 0,
					x1, 0.0F,    zCore1, 220, 255, 248, finA1);
		}
	}

	@Override
	public ResourceLocation getTextureLocation(FireflyDriveEntity entity) {
		return GlassVfxHelper.GLOW_ORB_TEX;
	}
}
