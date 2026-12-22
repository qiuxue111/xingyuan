package com.mikutwinblades.client.renderer;

import com.mikutwinblades.core.MikuTwinClientState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Ultra-lightweight client-side 3D multi-symbol musical note swarm rendered inside active Sound Domains:
 * - Supports 20+ notes/sec (60+ concurrent notes) in a SINGLE batched draw call (zero entity bloat!)
 * - 6 distinct crisp musical note symbols (♪ ♫ ♬ ♩ 𝄞 ♯) tinted in Miku leek-teal, ice-cyan, pearl-white & soft sakura
 * - When enemies are present: rises gently then arcs smoothly along a curved Bezier path onto the enemy
 * - When no enemies are present: floats serenely with musical sway for 3.0 seconds and naturally dissolves!
 */
public final class MikuDomainNoteSwarm {
    private static final int MAX_NOTES = 192;
    private static final int ATLAS_TILES = 6;

    // Luminous Miku palette: Leek-Teal, Bright Ice-Mint, Pearl-White, Delicate Hatsune Pink
    private static final int[] PALETTE_RGB = {
            0x39E6D8,
            0x78FFF4,
            0xF4FFFF,
            0xFF8CC4
    };

    private static final class DomainNote {
        boolean active = false;
        int domainId;
        double startX, startY, startZ;
        double ctrlOffX, ctrlOffY, ctrlOffZ;
        double driftX, driftZ;
        int targetEntityId;
        int variant;
        int colorIdx;
        long spawnNanos;
        float lifeSec;
        float baseScale;
        float phase;
    }

    private static final DomainNote[] POOL = new DomainNote[MAX_NOTES];
    private static int nextSlot = 0;

    static {
        for (int i = 0; i < MAX_NOTES; i++) {
            POOL[i] = new DomainNote();
        }
    }

    private MikuDomainNoteSwarm() {
    }

    public static void clearAll() {
        for (DomainNote n : POOL) {
            n.active = false;
        }
    }

    public static void spawn(
            int domainId, float x, float y, float z,
            int targetEntityId, int variant, int colorIdx, int lifeTicks
    ) {
        DomainNote n = POOL[nextSlot];
        nextSlot = (nextSlot + 1) % MAX_NOTES;

        long now = MikuTwinClientState.animationNanos();
        // Deterministic lively seed per spawn slot
        float seed = ((now & 0xFFFFL) * 0.00137F) + nextSlot * 1.618F;

        n.active = true;
        n.domainId = domainId;
        n.startX = x;
        n.startY = y;
        n.startZ = z;
        n.ctrlOffX = Mth.cos(seed * 3.1F) * 2.2;
        n.ctrlOffY = 1.6 + (Math.abs(Mth.sin(seed * 2.3F)) * 1.9);
        n.ctrlOffZ = Mth.sin(seed * 3.1F) * 2.2;
        n.driftX = Mth.cos(seed * 5.7F) * 0.55;
        n.driftZ = Mth.sin(seed * 5.7F) * 0.55;
        n.targetEntityId = targetEntityId;
        n.variant = Math.floorMod(variant, ATLAS_TILES);
        n.colorIdx = Math.floorMod(colorIdx, PALETTE_RGB.length);
        n.spawnNanos = now;
        n.lifeSec = Mth.clamp(lifeTicks / 20.0F, 0.5F, 3.2F);
        n.baseScale = 0.28F + (Math.abs(Mth.sin(seed * 7.3F)) * 0.18F);
        n.phase = seed;
    }

    public static void renderForDomain(
            int domainId, Level level, double entX, double entY, double entZ,
            float partialTick, PoseStack poseStack, MultiBufferSource buffer
    ) {
        Minecraft mc = Minecraft.getInstance();
        Camera cam = mc.gameRenderer.getMainCamera();
        if (cam == null) return;

        long now = MikuTwinClientState.animationNanos();
        Quaternionf camRot = cam.rotation();
        Vector3f camRight = new Vector3f(1.0F, 0.0F, 0.0F).rotate(camRot);
        Vector3f camUp = new Vector3f(0.0F, 1.0F, 0.0F).rotate(camRot);
        Vector3f camBack = new Vector3f(0.0F, 0.0F, 1.0F).rotate(camRot);

        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = null;
        float invTiles = 1.0F / ATLAS_TILES;

        for (DomainNote n : POOL) {
            if (!n.active || n.domainId != domainId) {
                continue;
            }
            float ageSec = (float) ((now - n.spawnNanos) / 1.0E9);
            if (ageSec < 0.0F || ageSec >= n.lifeSec) {
                n.active = false;
                continue;
            }
            float u = ageSec / n.lifeSec;

            double wx, wy, wz;
            float alpha;
            float scale;
            float tilt;

            Entity target = (n.targetEntityId >= 0 && level != null) ? level.getEntity(n.targetEntityId) : null;
            if (target != null && target.isAlive()) {
                // Enemy in domain: brief bloom rise (0..0.22) -> graceful curved homing arc (0.22..1.0)!
                double tx = Mth.lerp(partialTick, target.xOld, target.getX());
                double ty = Mth.lerp(partialTick, target.yOld, target.getY()) + target.getBbHeight() * 0.52;
                double tz = Mth.lerp(partialTick, target.zOld, target.getZ());

                double p0x = n.startX, p0y = n.startY + 0.45, p0z = n.startZ;
                if (u < 0.22F) {
                    float rise = u / 0.22F;
                    float ease = 1.0F - (1.0F - rise) * (1.0F - rise);
                    wx = n.startX + n.driftX * 0.18 * ease;
                    wy = n.startY + 0.45 * ease;
                    wz = n.startZ + n.driftZ * 0.18 * ease;
                    alpha = Mth.clamp(rise * 1.45F, 0.0F, 1.0F);
                    scale = n.baseScale * (0.45F + 0.65F * ease);
                    tilt = Mth.sin(ageSec * 5.0F + n.phase) * 0.16F;
                } else {
                    float f = (u - 0.22F) / 0.78F;
                    // Smooth acceleration toward target
                    float t = f * f * (2.2F - 1.2F * f);
                    t = Mth.clamp(t, 0.0F, 1.0F);
                    double p1x = (p0x + tx) * 0.5 + n.ctrlOffX;
                    double p1y = Math.max(p0y, ty) + n.ctrlOffY;
                    double p1z = (p0z + tz) * 0.5 + n.ctrlOffZ;
                    double omt = 1.0 - t;
                    wx = omt * omt * p0x + 2.0 * omt * t * p1x + t * t * tx;
                    wy = omt * omt * p0y + 2.0 * omt * t * p1y + t * t * ty;
                    wz = omt * omt * p0z + 2.0 * omt * t * p1z + t * t * tz;

                    // Crisp impact pop in final 10%
                    alpha = (f < 0.88F) ? 0.96F : Mth.clamp((1.0F - f) / 0.12F, 0.0F, 1.0F);
                    scale = n.baseScale * ((f < 0.88F) ? (1.05F - 0.15F * f) : (0.90F + 0.65F * ((f - 0.88F) / 0.12F)));
                    tilt = Mth.sin(ageSec * 8.0F + n.phase) * 0.24F;
                }
            } else {
                // No enemies in domain (or target gone): serene 3-second floating rise + natural dissolve!
                float sway = Mth.sin(ageSec * 2.6F + n.phase);
                wx = n.startX + n.driftX * ageSec + sway * 0.26;
                wy = n.startY + ageSec * 0.46 + Mth.cos(ageSec * 2.1F + n.phase) * 0.10;
                wz = n.startZ + n.driftZ * ageSec + Mth.cos(ageSec * 2.4F + n.phase) * 0.26;

                float fadeIn = Mth.clamp(u / 0.12F, 0.0F, 1.0F);
                float fadeOut = (u < 0.65F) ? 1.0F : Mth.clamp((1.0F - u) / 0.35F, 0.0F, 1.0F);
                alpha = fadeIn * fadeOut * 0.92F;
                scale = n.baseScale * (0.65F + 0.40F * Mth.sin(Mth.clamp(u * 1.15F, 0.0F, 1.0F) * Mth.PI));
                tilt = sway * 0.22F;
            }

            if (alpha <= 0.02F || scale <= 0.02F) {
                continue;
            }
            if (vc == null) {
                vc = buffer.getBuffer(MikuRenderTypes.DOMAIN_NOTES);
            }

            float lx = (float) (wx - entX);
            float ly = (float) (wy - entY);
            float lz = (float) (wz - entZ);

            float ct = Mth.cos(tilt), st = Mth.sin(tilt);
            float rx = (camRight.x * ct - camUp.x * st) * scale;
            float ry = (camRight.y * ct - camUp.y * st) * scale;
            float rz = (camRight.z * ct - camUp.z * st) * scale;

            float ux = (camRight.x * st + camUp.x * ct) * scale;
            float uy = (camRight.y * st + camUp.y * ct) * scale;
            float uz = (camRight.z * st + camUp.z * ct) * scale;

            int rgb = PALETTE_RGB[n.colorIdx];
            int cr = (rgb >> 16) & 0xFF;
            int cg = (rgb >> 8) & 0xFF;
            int cb = rgb & 0xFF;
            int ca = Math.round(alpha * 255.0F);

            float u0 = n.variant * invTiles;
            float u1 = u0 + invTiles;

            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), lx - rx - ux, ly - ry - uy, lz - rz - uz)
                    .color(cr, cg, cb, ca).uv(u0, 1.0F)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                    .normal(camBack.x, camBack.y, camBack.z).endVertex();
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), lx + rx - ux, ly + ry - uy, lz + rz - uz)
                    .color(cr, cg, cb, ca).uv(u1, 1.0F)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                    .normal(camBack.x, camBack.y, camBack.z).endVertex();
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), lx + rx + ux, ly + ry + uy, lz + rz + uz)
                    .color(cr, cg, cb, ca).uv(u1, 0.0F)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                    .normal(camBack.x, camBack.y, camBack.z).endVertex();
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), lx - rx + ux, ly - ry + uy, lz - rz + uz)
                    .color(cr, cg, cb, ca).uv(u0, 0.0F)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                    .normal(camBack.x, camBack.y, camBack.z).endVertex();
        }
    }
}
