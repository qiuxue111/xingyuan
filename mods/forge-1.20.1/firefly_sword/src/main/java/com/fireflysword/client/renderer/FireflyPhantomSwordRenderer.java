package com.fireflysword.client.renderer;

import com.fireflysword.entity.FireflyPhantomSwordEntity;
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
 * Firefly Sword v2.5.0 Volumetric Crystal Glass & Additive Bloom renderer for FireflyPhantomSwordEntity
 * (萨姆琉璃幻影光刃).
 * Zero opaque painted texture blocks:
 * 1. Blazing white-emerald additive plasma energy core rod suspended INSIDE the translucent crystal blade
 * 2. Sculpted 3D Fresnel translucent crystal-glass blade, frosted pearl hilt, and golden glass SAM crossguard wings
 * 3. Glowing specular crystal bevel edge highlights
 * 4. Seamless additive volumetric sheath glow + hypersonic tapered light-lance trail cone when fired
 * 5. Optical Gaussian aura orb + 4-point starlight diffraction flare at crossguard emerald core!
 */
public class FireflyPhantomSwordRenderer extends EntityRenderer<FireflyPhantomSwordEntity> {
	public FireflyPhantomSwordRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.0F;
	}

	@Override
	public void render(
			FireflyPhantomSwordEntity entity,
			float entityYaw,
			float partialTicks,
			PoseStack poseStack,
			MultiBufferSource buffer,
			int packedLight
	) {
		float age = entity.tickCount + partialTicks;
		float spawnScale = Mth.clamp(age / 2.6F, 0.25F, 1.0F);
		boolean fired = entity.isFired();
		int slot = entity.getSlotIndex();

		float yaw = Mth.rotLerp(partialTicks, entity.yRotO, entity.getYRot());
		float pitch = Mth.rotLerp(partialTicks, entity.xRotO, entity.getXRot());
		float bob = fired ? 0.0F : Mth.sin(age * 0.38F + slot * 1.55F) * 0.075F;

		poseStack.pushPose();
		if (bob != 0.0F) {
			poseStack.translate(0.0, bob, 0.0);
		}

		// Align local +Z along aim / flight vector
		poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
		poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));

		if (fired) {
			poseStack.mulPose(Axis.ZP.rotationDegrees(age * 28.0F));
			poseStack.scale(1.06F * spawnScale, 1.06F * spawnScale, 1.36F * spawnScale);
		} else {
			float hoverTilt = (slot % 4 < 2) ? -22.0F : 22.0F;
			poseStack.mulPose(Axis.ZP.rotationDegrees(hoverTilt + Mth.sin(age * 0.26F + slot) * 5.0F));
			poseStack.scale(1.16F * spawnScale, 1.16F * spawnScale, 1.16F * spawnScale);
		}

		PoseStack.Pose pose = poseStack.last();
		Matrix4f mat = pose.pose();

		// Pass 1 (GLASS_CRYSTAL): Sculpted 3D Fresnel Translucent Crystal Blade + Frosted Glass SAM Crossguard & Hilt
		VertexConsumer glassVc = buffer.getBuffer(FireflyRenderTypes.GLASS_CRYSTAL);
		renderGlassBlade(pose, glassVc, spawnScale);
		renderGlassCrossguardAndHilt(pose, glassVc, spawnScale);

		// Pass 2 (ADDITIVE_LIGHT): Internal Plasma Core Rod + Volumetric Aura Sheath + Fired Light-Lance Trail
		VertexConsumer addVc = buffer.getBuffer(FireflyRenderTypes.ADDITIVE_LIGHT);
		renderInternalPlasmaCore(mat, addVc, spawnScale);
		renderVolumetricAuraSheath(mat, addVc, fired, spawnScale);
		if (fired) {
			renderHypersonicLightTrail(mat, addVc, spawnScale);
		}

		// Pass 3 (ADDITIVE_GLASS_EDGE): Glowing Specular Crystal Bevel Edge Lines
		VertexConsumer lineVc = buffer.getBuffer(FireflyRenderTypes.ADDITIVE_GLASS_EDGE);
		renderBladeEdgeHighlights(pose, lineVc, spawnScale);

		poseStack.popPose();

		// 5. Camera-billboarded Soft Optical Bloom Orb + 4-Point Diffraction Starlight Glint on core gem!
		Quaternionf camRot = this.entityRenderDispatcher.cameraOrientation();
		GlassVfxHelper.renderBillboardGlow(
				poseStack, buffer, camRot, GlassVfxHelper.GLOW_ORB_TEX,
				0.0F, bob, 0.0F,
				(fired ? 1.15F : 0.85F) * spawnScale, 0.0F,
				68, 248, 226, Math.round(spawnScale * (fired ? 155.0F : 120.0F))
		);
		GlassVfxHelper.renderBillboardGlow(
				poseStack, buffer, camRot, GlassVfxHelper.STAR_FLARE_TEX,
				0.0F, bob, 0.0F,
				(fired ? 0.92F : 0.68F) * spawnScale, age * (fired ? 18.0F : 5.0F),
				235, 255, 248, Math.round(spawnScale * (fired ? 190.0F : 155.0F))
		);
	}

	private static void renderInternalPlasmaCore(Matrix4f mat, VertexConsumer addVc, float fade) {
		float z0 = -0.16F, z1 = 0.56F, zTip = 0.92F;
		float w = 0.042F, h = 0.020F;
		int aCore = Math.round(fade * 215.0F);
		int aTip  = Math.round(fade * 245.0F);

		// Glowing diamond energy filament suspended inside the crystal shell
		GlassVfxHelper.emitAdditiveQuad(mat, addVc,
				0, +h, z0, 220, 255, 246, aCore,
				0, +h, z1, 245, 255, 250, aCore,
				+w, 0, z1, 140, 255, 232, aCore / 2,
				+w, 0, z0, 140, 255, 232, aCore / 2);
		GlassVfxHelper.emitAdditiveQuad(mat, addVc,
				-w, 0, z0, 140, 255, 232, aCore / 2,
				-w, 0, z1, 140, 255, 232, aCore / 2,
				0, +h, z1, 245, 255, 250, aCore,
				0, +h, z0, 220, 255, 246, aCore);
		GlassVfxHelper.emitAdditiveQuad(mat, addVc,
				+w, 0, z0, 140, 255, 232, aCore / 2,
				+w, 0, z1, 140, 255, 232, aCore / 2,
				0, -h, z1, 245, 255, 250, aCore,
				0, -h, z0, 220, 255, 246, aCore);
		GlassVfxHelper.emitAdditiveQuad(mat, addVc,
				0, -h, z0, 220, 255, 246, aCore,
				0, -h, z1, 245, 255, 250, aCore,
				-w, 0, z1, 140, 255, 232, aCore / 2,
				-w, 0, z0, 140, 255, 232, aCore / 2);

		// Razor glowing tip core
		GlassVfxHelper.emitAdditiveQuad(mat, addVc,
				0, +h, z1, 245, 255, 250, aCore,
				0, 0, zTip, 255, 255, 255, aTip,
				0, 0, zTip, 255, 255, 255, aTip,
				+w, 0, z1, 140, 255, 232, aCore / 2);
		GlassVfxHelper.emitAdditiveQuad(mat, addVc,
				-w, 0, z1, 140, 255, 232, aCore / 2,
				0, 0, zTip, 255, 255, 255, aTip,
				0, 0, zTip, 255, 255, 255, aTip,
				0, +h, z1, 245, 255, 250, aCore);
	}

	private static void renderGlassBlade(PoseStack.Pose pose, VertexConsumer glassVc, float fade) {
		float z0 = -0.18F, z1 = 0.60F, zTip = 1.02F;
		float w0 = 0.098F, h0 = 0.044F;
		float w1 = 0.084F, h1 = 0.038F;
		int r = 64, g = 236, b = 228;

		// 4 shaft crystal facets
		GlassVfxHelper.emitGlassQuad(pose, glassVc, 0, +h0, z0, 0, +h1, z1, +w1, 0, z1, +w0, 0, z0, r, g, b, 0.24F, fade);
		GlassVfxHelper.emitGlassQuad(pose, glassVc, -w0, 0, z0, -w1, 0, z1, 0, +h1, z1, 0, +h0, z0, r, g, b, 0.24F, fade);
		GlassVfxHelper.emitGlassQuad(pose, glassVc, +w0, 0, z0, +w1, 0, z1, 0, -h1, z1, 0, -h0, z0, r, g, b, 0.24F, fade);
		GlassVfxHelper.emitGlassQuad(pose, glassVc, 0, -h0, z0, 0, -h1, z1, -w1, 0, z1, -w0, 0, z0, r, g, b, 0.24F, fade);

		// 4 tapered needle tip crystal facets
		GlassVfxHelper.emitGlassQuad(pose, glassVc, 0, +h1, z1, 0, 0, zTip, 0, 0, zTip, +w1, 0, z1, r, g, b, 0.26F, fade);
		GlassVfxHelper.emitGlassQuad(pose, glassVc, -w1, 0, z1, 0, 0, zTip, 0, 0, zTip, 0, +h1, z1, r, g, b, 0.26F, fade);
		GlassVfxHelper.emitGlassQuad(pose, glassVc, +w1, 0, z1, 0, 0, zTip, 0, 0, zTip, 0, -h1, z1, r, g, b, 0.26F, fade);
		GlassVfxHelper.emitGlassQuad(pose, glassVc, 0, -h1, z1, 0, 0, zTip, 0, 0, zTip, -w1, 0, z1, r, g, b, 0.26F, fade);
	}

	private static void renderGlassCrossguardAndHilt(PoseStack.Pose pose, VertexConsumer glassVc, float fade) {
		// Translucent emerald core crystal octahedron at crossguard center
		renderGlassBox(pose, glassVc, -0.072F, -0.052F, -0.24F, +0.072F, +0.052F, -0.14F, 72, 248, 214, 0.36F, fade);

		// Swept translucent golden crystal SAM guard wings (left & right)
		renderGlassWing(pose, glassVc, +1.0F, fade);
		renderGlassWing(pose, glassVc, -1.0F, fade);

		// Frosted pearl-white crystal hilt & golden pommel
		renderGlassBox(pose, glassVc, -0.032F, -0.032F, -0.52F, +0.032F, +0.032F, -0.24F, 205, 242, 248, 0.32F, fade);
		renderGlassBox(pose, glassVc, -0.048F, -0.048F, -0.60F, +0.048F, +0.048F, -0.51F, 242, 212, 126, 0.36F, fade);
	}

	private static void renderGlassWing(PoseStack.Pose pose, VertexConsumer glassVc, float side, float fade) {
		float xIn = side * 0.068F, xOut = side * 0.275F;
		float zIB = -0.23F, zIF = -0.15F;
		float zOB = -0.11F, zOF = -0.04F;
		float hy = 0.028F;
		int r = 242, g = 216, b = 128;

		GlassVfxHelper.emitGlassQuad(pose, glassVc, xIn, hy, zIF, xIn, hy, zIB, xOut, hy * 0.45F, zOB, xOut, hy * 0.45F, zOF, r, g, b, 0.34F, fade);
		GlassVfxHelper.emitGlassQuad(pose, glassVc, xIn, -hy, zIF, xOut, -hy * 0.45F, zOF, xOut, -hy * 0.45F, zOB, xIn, -hy, zIB, r, g, b, 0.34F, fade);
		GlassVfxHelper.emitGlassQuad(pose, glassVc, xIn, hy, zIF, xOut, hy * 0.45F, zOF, xOut, -hy * 0.45F, zOF, xIn, -hy, zIF, r, g, b, 0.38F, fade);
		GlassVfxHelper.emitGlassQuad(pose, glassVc, xIn, hy, zIB, xIn, -hy, zIB, xOut, -hy * 0.45F, zOB, xOut, hy * 0.45F, zOB, r, g, b, 0.34F, fade);
	}

	private static void renderGlassBox(
			PoseStack.Pose pose, VertexConsumer glassVc,
			float x0, float y0, float z0, float x1, float y1, float z1,
			int r, int g, int b, float baseA, float fade
	) {
		GlassVfxHelper.emitGlassQuad(pose, glassVc, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, r, g, b, baseA, fade);
		GlassVfxHelper.emitGlassQuad(pose, glassVc, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b, baseA, fade);
		GlassVfxHelper.emitGlassQuad(pose, glassVc, x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1, r, g, b, baseA, fade);
		GlassVfxHelper.emitGlassQuad(pose, glassVc, x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0, r, g, b, baseA, fade);
		GlassVfxHelper.emitGlassQuad(pose, glassVc, x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0, r, g, b, baseA, fade);
		GlassVfxHelper.emitGlassQuad(pose, glassVc, x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1, r, g, b, baseA, fade);
	}

	private static void renderBladeEdgeHighlights(PoseStack.Pose pose, VertexConsumer lineVc, float fade) {
		float z0 = -0.18F, z1 = 0.60F, zTip = 1.02F;
		float w0 = 0.098F, h0 = 0.044F;
		float w1 = 0.084F, h1 = 0.038F;
		int a = Math.round(fade * 215.0F);

		// Razor outer bevels + central glossy ridges
		GlassVfxHelper.emitGlassEdgeLine(pose, lineVc, +w0, 0, z0, +w1, 0, z1, 225, 255, 248, a);
		GlassVfxHelper.emitGlassEdgeLine(pose, lineVc, +w1, 0, z1, 0, 0, zTip, 248, 255, 252, a);
		GlassVfxHelper.emitGlassEdgeLine(pose, lineVc, -w0, 0, z0, -w1, 0, z1, 225, 255, 248, a);
		GlassVfxHelper.emitGlassEdgeLine(pose, lineVc, -w1, 0, z1, 0, 0, zTip, 248, 255, 252, a);
		GlassVfxHelper.emitGlassEdgeLine(pose, lineVc, 0, +h0, z0, 0, +h1, z1, 180, 255, 242, Math.round(a * 0.78F));
		GlassVfxHelper.emitGlassEdgeLine(pose, lineVc, 0, +h1, z1, 0, 0, zTip, 240, 255, 250, Math.round(a * 0.85F));
		GlassVfxHelper.emitGlassEdgeLine(pose, lineVc, 0, -h0, z0, 0, -h1, z1, 180, 255, 242, Math.round(a * 0.78F));
		GlassVfxHelper.emitGlassEdgeLine(pose, lineVc, 0, -h1, z1, 0, 0, zTip, 240, 255, 250, Math.round(a * 0.85F));
	}

	private static void renderVolumetricAuraSheath(Matrix4f mat, VertexConsumer addVc, boolean fired, float fade) {
		// Smooth feathering volumetric aura ribbons around the blade spine (alpha = 0 at ALL outer edges!)
		float zStart = -0.22F, zTip = 1.12F;
		float span = fired ? 0.30F : 0.23F;
		int spineA = Math.round(fade * (fired ? 150.0F : 110.0F));

		// Horizontal wingspan glow (Center bright -> +X and -X fade to 0)
		GlassVfxHelper.emitAdditiveQuad(mat, addVc,
				0.0F, 0.0F, zStart, 185, 255, 244, spineA,
				0.0F, 0.0F, zTip,   240, 255, 250, 0,
				+span, 0.0F, zTip * 0.82F, 56, 236, 224, 0,
				+span, 0.0F, zStart, 56, 236, 224, 0);
		GlassVfxHelper.emitAdditiveQuad(mat, addVc,
				0.0F, 0.0F, zStart, 185, 255, 244, spineA,
				-span, 0.0F, zStart, 56, 236, 224, 0,
				-span, 0.0F, zTip * 0.82F, 56, 236, 224, 0,
				0.0F, 0.0F, zTip,   240, 255, 250, 0);

		// Vertical wingspan glow (Center bright -> +Y and -Y fade to 0)
		GlassVfxHelper.emitAdditiveQuad(mat, addVc,
				0.0F, 0.0F, zStart, 185, 255, 244, spineA,
				0.0F, 0.0F, zTip,   240, 255, 250, 0,
				0.0F, +span, zTip * 0.82F, 56, 236, 224, 0,
				0.0F, +span, zStart, 56, 236, 224, 0);
		GlassVfxHelper.emitAdditiveQuad(mat, addVc,
				0.0F, 0.0F, zStart, 185, 255, 244, spineA,
				0.0F, -span, zStart, 56, 236, 224, 0,
				0.0F, -span, zTip * 0.82F, 56, 236, 224, 0,
				0.0F, 0.0F, zTip,   240, 255, 250, 0);
	}

	private static void renderHypersonicLightTrail(Matrix4f mat, VertexConsumer addVc, float fade) {
		// Sleek 6-sided tapered additive rail-lance afterimage cone trailing behind a fired Phantom Sword!
		int sides = 6;
		float zFront = -0.18F;
		float zBack = -2.65F;
		float rFront = 0.14F;
		int aFront = Math.round(fade * 145.0F);

		for (int i = 0; i < sides; i++) {
			float a0 = (float) (Math.PI * 2.0 * i / sides);
			float a1 = (float) (Math.PI * 2.0 * (i + 1) / sides);
			float x0 = Mth.cos(a0) * rFront, y0 = Mth.sin(a0) * rFront;
			float x1 = Mth.cos(a1) * rFront, y1 = Mth.sin(a1) * rFront;

			GlassVfxHelper.emitAdditiveQuad(mat, addVc,
					x0, y0, zFront, 128, 252, 236, aFront,
					0.0F, 0.0F, zBack, 36, 185, 212, 0,
					0.0F, 0.0F, zBack, 36, 185, 212, 0,
					x1, y1, zFront, 128, 252, 236, aFront);
		}
	}

	@Override
	public ResourceLocation getTextureLocation(FireflyPhantomSwordEntity entity) {
		return GlassVfxHelper.GLOW_ORB_TEX;
	}
}
