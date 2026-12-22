package com.mikutwinblades.client.renderer;

import com.mikutwinblades.core.MikuTwinClientState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Sleek client-side 3D translucent Miku-teal + pearl-white crescent slash arc rendered on every
 * Left-Click melee combo strike! Zero network overhead (auto-triggered from existing melee seq sync).
 */
public final class MikuMeleeSlashArcRenderer {
    private static final int MAX_ARCS = 24;
    private static final int ARC_SEGS = 22;
    private static final float ARC_LIFE_SEC = 0.21F;

    private static final class SlashArc {
        boolean active = false;
        double cx, cy, cz;
        Vec3 fwd, right, up;
        float rollRad;
        boolean reverseSweep;
        float radius;
        long spawnNanos;
    }

    private static final SlashArc[] ARCS = new SlashArc[MAX_ARCS];
    private static int nextSlot = 0;

    static {
        for (int i = 0; i < MAX_ARCS; i++) {
            ARCS[i] = new SlashArc();
        }
    }

    private MikuMeleeSlashArcRenderer() {
    }

    public static void clearAll() {
        for (SlashArc a : ARCS) {
            a.active = false;
        }
    }

    /**
     * Spawns a crisp 3D crescent slash wave in front of the attacking player matching their exact 4-hit combo plane!
     */
    public static void spawnForEntity(int entityId, boolean isLeft, int comboVariant) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Entity entity = mc.level.getEntity(entityId);
        if (entity == null) return;

        Vec3 look = entity.getLookAngle().normalize();
        Vec3 worldUp = new Vec3(0.0, 1.0, 0.0);
        Vec3 right = look.cross(worldUp);
        if (right.lengthSqr() < 1.0E-4) {
            right = new Vec3(1.0, 0.0, 0.0);
        } else {
            right = right.normalize();
        }
        Vec3 up = right.cross(look).normalize();

        Vec3 origin = entity.getEyePosition(1.0F).add(look.scale(0.55)).add(0.0, -0.22, 0.0);

        SlashArc arc = ARCS[nextSlot];
        nextSlot = (nextSlot + 1) % MAX_ARCS;
        arc.active = true;
        arc.cx = origin.x;
        arc.cy = origin.y;
        arc.cz = origin.z;
        arc.fwd = look;
        arc.right = right;
        arc.up = up;
        arc.radius = 2.15F;
        arc.spawnNanos = MikuTwinClientState.animationNanos();

        // 4 distinct diagonal slash planes matching MikuTwinAnimator's 4-hit combo!
        if (!isLeft) {
            arc.reverseSweep = false; // Right -> Left sweep
            arc.rollRad = (comboVariant == 0) ? (float) Math.toRadians(-18.0) : (float) Math.toRadians(28.0);
        } else {
            arc.reverseSweep = true;  // Left -> Right sweep
            arc.rollRad = (comboVariant == 0) ? (float) Math.toRadians(-26.0) : (float) Math.toRadians(16.0);
        }
    }

    public static void renderAll(PoseStack poseStack, Camera camera) {
        if (MikuIrisCompat.isRenderingShadowPass()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || camera == null) {
            return;
        }
        long now = MikuTwinClientState.animationNanos();
        Vec3 camPos = camera.getPosition();

        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        renderPass(poseStack, camPos, now, buffer, false);
        renderPass(poseStack, camPos, now, buffer, true);
    }

    private static void renderPass(
            PoseStack poseStack, Vec3 camPos, long now,
            MultiBufferSource.BufferSource buffer, boolean additivePass
    ) {
        VertexConsumer vc = null;
        for (SlashArc a : ARCS) {
            if (!a.active) continue;
            float age = (float) ((now - a.spawnNanos) / 1.0E9);
            if (age < 0.0F || age >= ARC_LIFE_SEC) {
                a.active = false;
                continue;
            }
            float u = age / ARC_LIFE_SEC;
            float fade = (u < 0.22F) ? (u / 0.22F) : Mth.clamp((1.0F - u) / 0.78F, 0.0F, 1.0F);
            fade = fade * fade;
            if (fade <= 0.02F) continue;

            float cr = Mth.cos(a.rollRad), sr = Mth.sin(a.rollRad);
            Vec3 slashRight = a.right.scale(cr).add(a.up.scale(sr));

            float sweepSpan = (float) Math.toRadians(136.0);
            float headFrac = Mth.clamp(u * 2.35F, 0.0F, 1.0F);
            headFrac = 1.0F - (1.0F - headFrac) * (1.0F - headFrac) * (1.0F - headFrac);
            float tailFrac = Mth.clamp((u - 0.14F) * 1.18F, 0.0F, headFrac);
            if (headFrac - tailFrac < 0.02F) continue;

            if (vc == null) {
                vc = buffer.getBuffer(additivePass ? MikuRenderTypes.ADDITIVE_VFX : MikuRenderTypes.TRANSLUCENT_DOMAIN);
            }

            poseStack.pushPose();
            poseStack.translate(a.cx - camPos.x, a.cy - camPos.y, a.cz - camPos.z);
            Matrix4f mat = poseStack.last().pose();
            float rOuter = a.radius + u * 0.42F;

            for (int i = 0; i < ARC_SEGS; i++) {
                float s0 = i / (float) ARC_SEGS;
                float s1 = (i + 1) / (float) ARC_SEGS;
                float f0 = Mth.lerp(s0, tailFrac, headFrac);
                float f1 = Mth.lerp(s1, tailFrac, headFrac);

                float ang0 = (a.reverseSweep ? (f0 - 0.5F) : (0.5F - f0)) * sweepSpan;
                float ang1 = (a.reverseSweep ? (f1 - 0.5F) : (0.5F - f1)) * sweepSpan;

                float prof0 = Mth.sin(s0 * Mth.PI);
                float prof1 = Mth.sin(s1 * Mth.PI);
                float w0 = 0.04F + 0.44F * prof0 * (0.55F + 0.45F * s0);
                float w1 = 0.04F + 0.44F * prof1 * (0.55F + 0.45F * s1);

                Vec3 dir0 = a.fwd.scale(Mth.cos(ang0)).add(slashRight.scale(Mth.sin(ang0)));
                Vec3 dir1 = a.fwd.scale(Mth.cos(ang1)).add(slashRight.scale(Mth.sin(ang1)));

                if (!additivePass) {
                    float rIn0 = Math.max(0.25F, rOuter - w0);
                    float rIn1 = Math.max(0.25F, rOuter - w1);
                    int aOut0 = Math.round(185.0F * fade * prof0);
                    int aOut1 = Math.round(185.0F * fade * prof1);
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), (float) (dir0.x * rIn0), (float) (dir0.y * rIn0), (float) (dir0.z * rIn0)).color(0x28, 0xD8, 0xCC, 0).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), (float) (dir0.x * rOuter), (float) (dir0.y * rOuter), (float) (dir0.z * rOuter)).color(0x4C, 0xF5, 0xE8, aOut0).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), (float) (dir1.x * rOuter), (float) (dir1.y * rOuter), (float) (dir1.z * rOuter)).color(0x4C, 0xF5, 0xE8, aOut1).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), (float) (dir1.x * rIn1), (float) (dir1.y * rIn1), (float) (dir1.z * rIn1)).color(0x28, 0xD8, 0xCC, 0).endVertex();
                } else {
                    float rCore0 = Math.max(0.25F, rOuter - w0 * 0.34F);
                    float rCore1 = Math.max(0.25F, rOuter - w1 * 0.34F);
                    int aCore0 = Math.round(235.0F * fade * prof0);
                    int aCore1 = Math.round(235.0F * fade * prof1);
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), (float) (dir0.x * rCore0), (float) (dir0.y * rCore0), (float) (dir0.z * rCore0)).color(0x70, 0xFF, 0xF4, Math.round(aCore0 * 0.35F)).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), (float) (dir0.x * rOuter), (float) (dir0.y * rOuter), (float) (dir0.z * rOuter)).color(0xFF, 0xFF, 0xFF, aCore0).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), (float) (dir1.x * rOuter), (float) (dir1.y * rOuter), (float) (dir1.z * rOuter)).color(0xFF, 0xFF, 0xFF, aCore1).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), (float) (dir1.x * rCore1), (float) (dir1.y * rCore1), (float) (dir1.z * rCore1)).color(0x70, 0xFF, 0xF4, Math.round(aCore1 * 0.35F)).endVertex();
                }
            }
            poseStack.popPose();
        }
    }
}
