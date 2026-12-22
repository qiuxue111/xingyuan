package com.fireflysword.client.renderer;

import com.fireflysword.FireflySwordMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Real-time optical helper for Firefly Sword v2.5.0:
 * - View-angle Schlick Fresnel + Blinn-Phong specular translucent crystal glass shading
 * - Pure vertex-colored volumetric additive light quads & glowing specular prism edges
 * - Camera-billboarded additive optical bloom orbs & 4-point starlight diffraction flares
 */
public final class GlassVfxHelper {
	public static final ResourceLocation GLOW_ORB_TEX = FireflySwordMod.id("textures/entity/firefly_glow_orb.png");
	public static final ResourceLocation STAR_FLARE_TEX = FireflySwordMod.id("textures/entity/firefly_star_flare.png");

	// Key light direction (upper-sky sunlit highlight for icy glass bevel reflections)
	private static final Vector3f KEY_LIGHT = new Vector3f(0.28F, 0.88F, 0.38F).normalize();

	private GlassVfxHelper() {
	}

	/**
	 * Emits a translucent frosted crystal-glass quad shaded in real time using camera-relative
	 * Schlick Fresnel transparency (clear watery center when facing viewer, bright icy rim at grazing angles)
	 * + Blinn-Phong specular diamond highlight glint!
	 */
	public static void emitGlassQuad(
			PoseStack.Pose pose,
			VertexConsumer glassVc,
			float x0, float y0, float z0,
			float x1, float y1, float z1,
			float x2, float y2, float z2,
			float x3, float y3, float z3,
			int baseR, int baseG, int baseB,
			float baseAlpha,
			float fadeAlpha
	) {
		// Compute local facet normal via cross product
		float e1x = x1 - x0, e1y = y1 - y0, e1z = z1 - z0;
		float e2x = x2 - x0, e2y = y2 - y0, e2z = z2 - z0;
		float nx = e1y * e2z - e1z * e2y;
		float ny = e1z * e2x - e1x * e2z;
		float nz = e1x * e2y - e1y * e2x;
		float nLen = Mth.sqrt(nx * nx + ny * ny + nz * nz);
		if (nLen < 1.0E-6F) {
			return;
		}
		nx /= nLen;
		ny /= nLen;
		nz /= nLen;

		// Transform quad center into camera-relative view space (camera sits at origin 0,0,0)
		float cx = (x0 + x1 + x2 + x3) * 0.25F;
		float cy = (y0 + y1 + y2 + y3) * 0.25F;
		float cz = (z0 + z1 + z2 + z3) * 0.25F;
		Vector3f camPos = pose.pose().transformPosition(cx, cy, cz, new Vector3f());
		Vector3f viewDir = camPos.negate();
		if (viewDir.lengthSquared() < 1.0E-6F) {
			viewDir.set(0.0F, 0.0F, 1.0F);
		} else {
			viewDir.normalize();
		}

		// Transform normal into world/view orientation
		Vector3f worldN = new Vector3f(nx, ny, nz).mul(pose.normal());
		if (worldN.lengthSquared() < 1.0E-6F) {
			worldN.set(0.0F, 1.0F, 0.0F);
		} else {
			worldN.normalize();
		}

		// Schlick Fresnel (double-sided glass: grazing angles become bright icy reflection)
		float ndotv = Math.abs(worldN.dot(viewDir));
		float fresnel = (float) Math.pow(1.0F - Mth.clamp(ndotv, 0.0F, 1.0F), 2.25F);

		// Blinn-Phong glassy specular flash from upper sky key-light
		Vector3f halfVec = new Vector3f(KEY_LIGHT).add(viewDir);
		if (halfVec.lengthSquared() > 1.0E-6F) {
			halfVec.normalize();
		}
		float spec = (float) Math.pow(Math.abs(worldN.dot(halfVec)), 22.0F);

		// Blend base sea-glass tint -> frosted mint-white Fresnel rim -> pure white specular glint
		float frostMix = Mth.clamp(fresnel * 0.72F + spec * 0.92F, 0.0F, 1.0F);
		int r = Mth.clamp(Math.round(Mth.lerp(frostMix, baseR, 246.0F) + spec * 35.0F), 0, 255);
		int g = Mth.clamp(Math.round(Mth.lerp(frostMix, baseG, 255.0F) + spec * 25.0F), 0, 255);
		int b = Mth.clamp(Math.round(Mth.lerp(frostMix, baseB, 252.0F) + spec * 30.0F), 0, 255);

		// Crystal clear straight-on, frosted glossy along grazing edges & specular highlights
		float finalAlpha = Mth.clamp((baseAlpha + fresnel * 0.48F + spec * 0.36F) * fadeAlpha, 0.0F, 0.92F);
		int a = Math.round(finalAlpha * 255.0F);
		if (a <= 2) {
			return;
		}

		Matrix4f mat = pose.pose();
		glassVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x0, y0, z0).color(r, g, b, a).endVertex();
		glassVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x1, y1, z1).color(r, g, b, a).endVertex();
		glassVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x2, y2, z2).color(r, g, b, a).endVertex();
		glassVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x3, y3, z3).color(r, g, b, a).endVertex();
	}

	/**
	 * Emits a pure smooth vertex-colored additive light quad (zero texture pixels; outer alpha=0 fades invisibly).
	 */
	public static void emitAdditiveQuad(
			Matrix4f mat,
			VertexConsumer addVc,
			float x0, float y0, float z0, int r0, int g0, int b0, int a0,
			float x1, float y1, float z1, int r1, int g1, int b1, int a1,
			float x2, float y2, float z2, int r2, int g2, int b2, int a2,
			float x3, float y3, float z3, int r3, int g3, int b3, int a3
	) {
		addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x0, y0, z0).color(r0, g0, b0, a0).endVertex();
		addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x1, y1, z1).color(r1, g1, b1, a1).endVertex();
		addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x2, y2, z2).color(r2, g2, b2, a2).endVertex();
		addVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(mat), x3, y3, z3).color(r3, g3, b3, a3).endVertex();
	}

	/**
	 * Emits a crisp glowing glass specular bevel line along prism ridges.
	 */
	public static void emitGlassEdgeLine(
			PoseStack.Pose pose,
			VertexConsumer lineVc,
			float x0, float y0, float z0,
			float x1, float y1, float z1,
			int r, int g, int b, int a
	) {
		if (a <= 3) {
			return;
		}
		float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
		float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
		float nx = len > 1.0E-5F ? dx / len : 0.0F;
		float ny = len > 1.0E-5F ? dy / len : 1.0F;
		float nz = len > 1.0E-5F ? dz / len : 0.0F;
		lineVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(pose), x0, y0, z0).color(r, g, b, a).normal(com.fireflysword.client.renderer.VertexMatrices.normal(pose), nx, ny, nz).endVertex();
		lineVc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(pose), x1, y1, z1).color(r, g, b, a).normal(com.fireflysword.client.renderer.VertexMatrices.normal(pose), nx, ny, nz).endVertex();
	}

	/**
	 * Emits a camera-facing billboarded optical bloom orb or starlight diffraction flare
	 * using bilinear-smoothed additive blending (zero hard boundaries!).
	 */
	public static void renderBillboardGlow(
			PoseStack poseStack,
			MultiBufferSource buffer,
			Quaternionf cameraOrientation,
			ResourceLocation texture,
			float offsetX, float offsetY, float offsetZ,
			float radius,
			float spinDeg,
			int r, int g, int b, int alpha
	) {
		if (alpha <= 3 || radius <= 0.01F) {
			return;
		}
		poseStack.pushPose();
		poseStack.translate(offsetX, offsetY, offsetZ);
		poseStack.mulPose(cameraOrientation);
		if (spinDeg != 0.0F) {
			poseStack.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(spinDeg));
		}

		PoseStack.Pose pose = poseStack.last();
		VertexConsumer vc = buffer.getBuffer(FireflyRenderTypes.additiveGlow(texture));

		vc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(pose), -radius, -radius, 0.0F).color(r, g, b, alpha).uv(0.0F, 1.0F)
				.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(com.fireflysword.client.renderer.VertexMatrices.normal(pose), 0.0F, 0.0F, 1.0F).endVertex();
		vc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(pose), -radius, +radius, 0.0F).color(r, g, b, alpha).uv(0.0F, 0.0F)
				.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(com.fireflysword.client.renderer.VertexMatrices.normal(pose), 0.0F, 0.0F, 1.0F).endVertex();
		vc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(pose), +radius, +radius, 0.0F).color(r, g, b, alpha).uv(1.0F, 0.0F)
				.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(com.fireflysword.client.renderer.VertexMatrices.normal(pose), 0.0F, 0.0F, 1.0F).endVertex();
		vc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(pose), +radius, -radius, 0.0F).color(r, g, b, alpha).uv(1.0F, 1.0F)
				.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(com.fireflysword.client.renderer.VertexMatrices.normal(pose), 0.0F, 0.0F, 1.0F).endVertex();

		poseStack.popPose();
	}

	/**
	 * Renders the translucent Fresnel crystal-glass shell of a small 3D diamond shard (GLASS_CRYSTAL pass only).
	 */
	public static void renderCrystalShardGlass(
			PoseStack.Pose pose,
			VertexConsumer glassVc,
			float cx, float cy, float cz,
			float rx, float ry, float rz,
			int baseR, int baseG, int baseB,
			float fadeAlpha
	) {
		float tx = cx, ty = cy + ry, tz = cz;
		float bx = cx, by = cy - ry, bz = cz;

		float p0x = cx + rx, p0z = cz;
		float p1x = cx,      p1z = cz + rz;
		float p2x = cx - rx, p2z = cz;
		float p3x = cx,      p3z = cz - rz;

		emitGlassQuad(pose, glassVc, tx, ty, tz, tx, ty, tz, p0x, cy, p0z, p1x, cy, p1z, baseR, baseG, baseB, 0.30F, fadeAlpha);
		emitGlassQuad(pose, glassVc, tx, ty, tz, tx, ty, tz, p1x, cy, p1z, p2x, cy, p2z, baseR, baseG, baseB, 0.30F, fadeAlpha);
		emitGlassQuad(pose, glassVc, tx, ty, tz, tx, ty, tz, p2x, cy, p2z, p3x, cy, p3z, baseR, baseG, baseB, 0.30F, fadeAlpha);
		emitGlassQuad(pose, glassVc, tx, ty, tz, tx, ty, tz, p3x, cy, p3z, p0x, cy, p0z, baseR, baseG, baseB, 0.30F, fadeAlpha);

		emitGlassQuad(pose, glassVc, bx, by, bz, bx, by, bz, p1x, cy, p1z, p0x, cy, p0z, baseR, baseG, baseB, 0.28F, fadeAlpha);
		emitGlassQuad(pose, glassVc, bx, by, bz, bx, by, bz, p2x, cy, p2z, p1x, cy, p1z, baseR, baseG, baseB, 0.28F, fadeAlpha);
		emitGlassQuad(pose, glassVc, bx, by, bz, bx, by, bz, p3x, cy, p3z, p2x, cy, p2z, baseR, baseG, baseB, 0.28F, fadeAlpha);
		emitGlassQuad(pose, glassVc, bx, by, bz, bx, by, bz, p0x, cy, p0z, p3x, cy, p3z, baseR, baseG, baseB, 0.28F, fadeAlpha);
	}

	/**
	 * Renders the internal additive sparkle core of a 3D diamond glass shard (ADDITIVE_LIGHT pass only).
	 */
	public static void renderCrystalShardGlow(
			Matrix4f mat,
			VertexConsumer addVc,
			float cx, float cy, float cz,
			float rx, float ry, float rz,
			float fadeAlpha
	) {
		int coreA = Math.round(fadeAlpha * 165.0F);
		if (coreA <= 4) {
			return;
		}
		float sx = rx * 0.50F, sy = ry * 0.50F, sz = rz * 0.50F;
		emitAdditiveQuad(mat, addVc,
				cx - sx, cy, cz, 235, 255, 248, 0,
				cx, cy + sy, cz, 245, 255, 250, coreA,
				cx + sx, cy, cz, 235, 255, 248, 0,
				cx, cy - sy, cz, 245, 255, 250, coreA);
		emitAdditiveQuad(mat, addVc,
				cx, cy, cz - sz, 235, 255, 248, 0,
				cx, cy + sy, cz, 245, 255, 250, coreA,
				cx, cy, cz + sz, 235, 255, 248, 0,
				cx, cy - sy, cz, 245, 255, 250, coreA);
	}
}
