package com.mikutwinblades.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Glowing translucent Miku-teal musical note & star spark particle emitted on throw, slice hit, and catch!
 * In 1st-person view, automatically steers near-eye particles smoothly outward to left/right screen margins
 * so they enhance peripheral rhythm atmosphere without ever obscuring the center crosshair.
 */
public class MikuNoteParticle extends TextureSheetParticle {
    private final float baseQuadSize;
    private final float spinSpeed;

    protected MikuNoteParticle(ClientLevel level, double x, double y, double z,
                               double vx, double vy, double vz, SpriteSet sprites) {
        super(level, x, y, z, vx, vy, vz);
        this.xd = vx * 0.45 + (level.random.nextDouble() - 0.5) * 0.05;
        this.yd = vy * 0.45 + 0.03 + level.random.nextDouble() * 0.03;
        this.zd = vz * 0.45 + (level.random.nextDouble() - 0.5) * 0.05;
        this.lifetime = 12 + level.random.nextInt(10);
        this.baseQuadSize = 0.13F + level.random.nextFloat() * 0.08F;
        this.quadSize = this.baseQuadSize;
        this.gravity = -0.02F;
        this.friction = 0.90F;
        this.spinSpeed = (level.random.nextFloat() - 0.5F) * 0.14F;
        this.roll = (level.random.nextFloat() - 0.5F) * 0.4F;
        this.oRoll = this.roll;
        this.pickSprite(sprites);
        applyFirstPersonSideMarginGuard(level);
    }

    private void applyFirstPersonSideMarginGuard(ClientLevel level) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 pos = new Vec3(this.x, this.y, this.z);
        Vec3 rel = pos.subtract(eye);
        double dist = rel.length();
        if (dist >= 2.6) {
            return;
        }
        Vec3 look = player.getViewVector(1.0F).normalize();
        double forwardDot = (dist > 1e-4) ? rel.normalize().dot(look) : 1.0;
        if (forwardDot < 0.62) {
            return;
        }
        Vec3 horiz = new Vec3(look.x, 0.0, look.z);
        Vec3 right = (horiz.lengthSqr() > 1e-5 ? horiz.normalize() : new Vec3(0.0, 0.0, 1.0))
                .cross(new Vec3(0.0, 1.0, 0.0)).normalize();
        double lat = rel.dot(right);
        double side = (Math.abs(lat) > 0.08) ? Math.signum(lat) : (level.random.nextBoolean() ? 1.0 : -1.0);
        double targetLat = side * (0.86 + level.random.nextDouble() * 0.34);
        double shift = targetLat - lat;

        Vec3 pushed = pos.add(right.scale(shift)).add(0.0, -0.14, 0.0);
        this.setPos(pushed.x, pushed.y, pushed.z);
        this.xo = pushed.x;
        this.yo = pushed.y;
        this.zo = pushed.z;

        // Drift smoothly outward along the left/right margins instead of crossing the center crosshair
        this.xd += right.x * side * 0.052;
        this.zd += right.z * side * 0.052;
        this.quadSize *= 0.86F;
    }

    @Override
    public void tick() {
        super.tick();
        this.oRoll = this.roll;
        this.roll += this.spinSpeed;
        float t = (float) this.age / (float) Math.max(1, this.lifetime);
        this.alpha = Mth.clamp(1.0F - t * t, 0.0F, 1.0F);
        this.quadSize = this.baseQuadSize * (0.75F + 0.40F * Mth.sin(t * Mth.PI));
    }

    @Override
    public int getLightColor(float partialTick) {
        return LightTexture.FULL_BRIGHT;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                       double x, double y, double z, double vx, double vy, double vz) {
            return new MikuNoteParticle(level, x, y, z, vx, vy, vz, sprites);
        }
    }
}
