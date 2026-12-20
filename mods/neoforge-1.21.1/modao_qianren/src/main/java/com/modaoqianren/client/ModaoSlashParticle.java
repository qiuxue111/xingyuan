package com.modaoqianren.client;

import com.modaoqianren.core.ModaoClientState;
import com.modaoqianren.particle.ModaoSlashParticleOptions;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Fullbright 3D-oriented translucent amethyst crescent slash-arc particle (Firefly Sword VFX style).
 */
public class ModaoSlashParticle extends TextureSheetParticle {
    private static final int FULLBRIGHT = 15728880;

    private final long started = ModaoClientState.animationNanos();
    private final SpriteSet sprites;
    private final float yaw;
    private final float pitch;
    private final float roll;
    private final boolean mirror;

    public ModaoSlashParticle(
            ClientLevel level,
            double x, double y, double z,
            float scale, float yaw, float pitch, float roll, float durationTicks, boolean mirror,
            SpriteSet sprites) {
        super(level, x, y, z, 0.0, 0.0, 0.0);
        this.sprites = sprites;
        this.yaw = yaw;
        this.pitch = pitch;
        this.roll = roll;
        this.mirror = mirror;

        this.rCol = 1.0F;
        this.gCol = 1.0F;
        this.bCol = 1.0F;
        this.alpha = 0.88F;
        this.lifetime = Math.max(4, Math.min(12, Math.round(durationTicks)));
        this.quadSize = scale;
        this.setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        this.xo = this.x;
        this.yo = this.y;
        this.zo = this.z;
        if (ModaoClientState.animationNanos() - started >= lifetime * 50_000_000L) {
            this.remove();
        }
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    public void render(VertexConsumer buffer, Camera camera, float partialTicks) {
        Vec3 cameraPos = camera.getPosition();
        float rx = (float) (this.xo - cameraPos.x());
        float ry = (float) (this.yo - cameraPos.y());
        float rz = (float) (this.zo - cameraPos.z());

        float lifeFrac = Math.max(0.0F, Math.min(1.0F, (ModaoClientState.animationNanos() - started) / (lifetime * 50_000_000.0F)));
        this.setSprite(sprites.get(Math.min(5, (int) (lifeFrac * 6)), 5));
        float easeOut = 1.0F - (1.0F - lifeFrac) * (1.0F - lifeFrac) * (1.0F - lifeFrac);

        float dir = this.mirror ? -1.0F : 1.0F;
        float sweepSpinDeg = dir * (-24.0F + 44.0F * easeOut);
        float size = this.quadSize * (0.88F + 0.24F * easeOut);

        Matrix4f mat = new Matrix4f();
        mat.identity();
        mat.rotateY((float) Math.toRadians(-this.yaw));
        mat.rotateX((float) Math.toRadians(this.pitch + 90.0F));
        mat.rotateY((float) Math.toRadians(this.roll));
        mat.rotateZ((float) Math.toRadians(sweepSpinDeg));

        Quaternionf frontRot = new Quaternionf().setFromNormalized(mat);
        Quaternionf backRot = new Quaternionf(frontRot).mul(new Quaternionf().rotateY((float) Math.PI));

        float u0 = this.mirror ? this.getU1() : this.getU0();
        float u1 = this.mirror ? this.getU0() : this.getU1();
        float v0 = this.getV0();
        float v1 = this.getV1();

        float fadeIn = Math.min(1.0F, lifeFrac * 5.5F);
        float fadeOut = 1.0F - Math.max(0.0F, (lifeFrac - 0.52F) / 0.48F);
        float a = this.alpha * fadeIn * fadeOut;

        emitQuad(buffer, frontRot, rx, ry, rz, size, u1, u0, v0, v1, a);
        emitQuad(buffer, backRot, rx, ry, rz, size, u0, u1, v0, v1, a);
    }

    private void emitQuad(VertexConsumer buffer, Quaternionf rot,
                          float cx, float cy, float cz, float size,
                          float uStart, float uEnd, float vTop, float vBot, float alpha) {
        emitVertex(buffer, rot, cx, cy, cz, +1.0F, -1.0F, size, uEnd, vBot, alpha);
        emitVertex(buffer, rot, cx, cy, cz, +1.0F, +1.0F, size, uEnd, vTop, alpha);
        emitVertex(buffer, rot, cx, cy, cz, -1.0F, +1.0F, size, uStart, vTop, alpha);
        emitVertex(buffer, rot, cx, cy, cz, -1.0F, -1.0F, size, uStart, vBot, alpha);
    }

    private void emitVertex(VertexConsumer buffer, Quaternionf rot,
                            float cx, float cy, float cz, float qx, float qy, float size,
                            float u, float v, float alpha) {
        Vector3f pos = new Vector3f(qx, qy, 0.0F).rotate(rot).mul(size).add(cx, cy, cz);
        buffer.addVertex(pos.x(), pos.y(), pos.z())
                .setUv(u, v)
                .setColor(this.rCol, this.gCol, this.bCol, alpha)
                .setLight(FULLBRIGHT);
    }

    public static class Provider implements ParticleProvider<ModaoSlashParticleOptions> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public @Nullable Particle createParticle(ModaoSlashParticleOptions opts, ClientLevel level,
                                                 double x, double y, double z,
                                                 double vx, double vy, double vz) {
            return new ModaoSlashParticle(
                    level, x, y, z,
                    opts.scale(), opts.yaw(), opts.pitch(), opts.roll(), opts.durationTicks(), opts.mirror(),
                    this.sprites
            );
        }
    }
}
