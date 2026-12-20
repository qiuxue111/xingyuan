package com.fireflysword.client;

import com.fireflysword.FireflySlashParticleOptions;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * Fullbright 3D-oriented animated anime sword-slash crescent particle.
 * Smoothly interpolates angular sweep, scale expansion, and fade via tickDelta for silky 120/240 FPS motion!
 */
public class FireflySlashParticle extends SingleQuadParticle {
	private static final int FULLBRIGHT = 15728880;

	private final SpriteSet sprites;
	private final float yaw;
	private final float pitch;
	private final float roll;
	private final boolean mirror;

	public FireflySlashParticle(
			ClientLevel level,
			double x, double y, double z,
			float scale, float yaw, float pitch, float roll, float durationTicks, boolean mirror,
			SpriteSet sprites) {
		super(level, x, y, z, 0.0, 0.0, 0.0, sprites.first());
		this.sprites = sprites;
		this.yaw = yaw;
		this.pitch = pitch;
		this.roll = roll;
		this.mirror = mirror;

		this.rCol = 1.0F;
		this.gCol = 1.0F;
		this.bCol = 1.0F;
		this.alpha = 0.96F;
		this.lifetime = Math.clamp(Math.round(durationTicks), 4, 12);
		this.quadSize = scale;
		this.setSpriteFromAge(sprites);
	}

	@Override
	public void tick() {
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
		if (this.age++ >= this.lifetime) {
			this.remove();
		} else {
			this.setSpriteFromAge(this.sprites);
		}
	}

	@Override
	protected Layer getLayer() {
		return Layer.TRANSLUCENT;
	}

	@Override
	public void extract(QuadParticleRenderState submittable, Camera camera, float tickDelta) {
		Vec3 cameraPos = camera.position();
		float rx = (float) (this.xo - cameraPos.x());
		float ry = (float) (this.yo - cameraPos.y());
		float rz = (float) (this.zo - cameraPos.z());

		float lifeFrac = Math.clamp((this.age + tickDelta) / (float) this.lifetime, 0.0F, 1.0F);
		float easeOut = 1.0F - (1.0F - lifeFrac) * (1.0F - lifeFrac) * (1.0F - lifeFrac);

		// Smooth continuous sub-tick sweep rotation + expansion so crescent glides at full monitor FPS!
		float dir = this.mirror ? -1.0F : 1.0F;
		float sweepSpinDeg = dir * (-24.0F + 44.0F * easeOut);
		float size = this.quadSize * (0.86F + 0.22F * easeOut);

		Matrix4f mat = new Matrix4f();
		mat.identity();
		mat.rotateY((float) Math.toRadians(-this.yaw));
		mat.rotateX((float) Math.toRadians(this.pitch + 90.0F));
		mat.rotateY((float) Math.toRadians(this.roll));
		mat.rotateZ((float) Math.toRadians(sweepSpinDeg));

		Quaternionf frontRot = new Quaternionf().setFromNormalized(mat);

		float u0 = this.mirror ? this.getU1() : this.getU0();
		float u1 = this.mirror ? this.getU0() : this.getU1();
		float v0 = this.getV0();
		float v1 = this.getV1();

		float fadeIn = Math.min(1.0F, lifeFrac * 5.0F);
		float fadeOut = 1.0F - Math.max(0.0F, (lifeFrac - 0.55F) / 0.45F) * 0.72F;
		int color = ARGB.colorFromFloat(this.alpha * fadeIn * fadeOut, this.rCol, this.gCol, this.bCol);

		// Front face
		submittable.add(this.getLayer(), rx, ry, rz,
				frontRot.x, frontRot.y, frontRot.z, frontRot.w,
				size, u1, u0, v0, v1, color, FULLBRIGHT);

		// Back face (crisp from both 1st-person & 3rd-person angles)
		Quaternionf backRot = new Quaternionf(frontRot).mul(new Quaternionf().rotateY((float) Math.PI));
		submittable.add(this.getLayer(), rx, ry, rz,
				backRot.x, backRot.y, backRot.z, backRot.w,
				size, u0, u1, v0, v1, color, FULLBRIGHT);
	}

	public static class Provider implements ParticleProvider<FireflySlashParticleOptions> {
		private final SpriteSet sprites;

		public Provider(SpriteSet sprites) {
			this.sprites = sprites;
		}

		@Override
		public @Nullable Particle createParticle(
				FireflySlashParticleOptions options,
				ClientLevel level,
				double x, double y, double z,
				double vx, double vy, double vz,
				RandomSource random) {
			return new FireflySlashParticle(
					level, x, y, z,
					options.scale(), options.yaw(), options.pitch(), options.roll(), options.durationTicks(), options.mirror(),
					this.sprites
			);
		}
	}
}
