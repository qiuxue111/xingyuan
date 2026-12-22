package com.castoricescythe.client.renderer;

import com.castoricescythe.entity.PolluxDragonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * Full 165-Bone Hierarchical LBS Articulated Spectral Dragon Pollux (死龙·玻吕刻斯) + Nether Realm Domain Renderer.
 * Drives dynamic banking orbit flight, multi-segment aerodynamic wings, active foreclaws & hind legs,
 * 9-segment traveling S-wave tail, real-time 3D neck+head look-at tracking during breath and dive plunge,
 * and exact posed-jaw quantum breath origin.
 */
public class PolluxDragonRenderer extends EntityRenderer<PolluxDragonEntity> {
    private static final int RING_SEGS = 36;
    private final PolluxDragonMesh mesh;
    private final Map<Integer, AnimState> animStates = new HashMap<>();

    private static final class AnimState {
        float lastAge = -1.0F;
        float headYaw = -22.0F;
        float headPitch = 20.0F;
        float breathBlend = 0.0F;
        float jawDeg = 3.0F;
    }

    public PolluxDragonRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
        this.mesh = new PolluxDragonMesh(ctx.getResourceManager());
    }

    @Override
    public boolean shouldRender(PolluxDragonEntity entity, Frustum frustum, double x, double y, double z) {
        // The grounded controller is only 2.5 blocks wide. Include its orbit, 31-block wingspan and domain ring.
        return entity.shouldRender(x, y, z) && (entity.noCulling
                || frustum.isVisible(entity.getBoundingBoxForCulling().inflate(46.0)));
    }

    @Override
    public void render(
            PolluxDragonEntity entity, float yaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        float age = entity.tickCount + partialTicks;
        float life = Math.max(40.0F, entity.getLifetime());
        float fadeIn = Mth.clamp(age / 10.0F, 0.0F, 1.0F);
        float fadeOut = age < (life - 18.0F) ? 1.0F : Mth.clamp((life - age) / 18.0F, 0.0F, 1.0F);
        float masterAlpha = fadeIn * fadeOut;
        if (masterAlpha <= 0.02F) {
            animStates.remove(entity.getId());
            return;
        }

        boolean ult = entity.isUltimate();
        boolean just = entity.isJust();
        float domainR = entity.getRadius();
        int diveStart = entity.getDiveStartTick();
        float diveProgress = age < diveStart
                ? 0.0F
                : Mth.clamp((age - diveStart) / (float) PolluxDragonEntity.DIVE_IMPACT_OFFSET, 0.0F, 1.0F);
        float diveSmooth = diveProgress * diveProgress * (3.0F - 2.0F * diveProgress);
        boolean postImpact = age >= (diveStart + PolluxDragonEntity.DIVE_IMPACT_OFFSET);

        // Compute spectral dragon's dynamic flight kinematics relative to domain center
        float wingPhase = age * 0.21F;
        float orbitRadius = Math.min(domainR * 0.34F, ult ? 16.0F : 9.5F) * (1.0F - diveProgress * diveProgress);
        float orbitAngle = age * (ult ? 0.052F : 0.044F);
        float wingLiftBob = (1.0F - diveSmooth) * (-Mth.sin(wingPhase - 0.75F) * 0.65F);
        float hoverY = (ult ? 21.2F : 14.2F) + Mth.sin(age * 0.095F) * 1.15F + wingLiftBob;
        float dragonY = Mth.lerp(diveProgress * diveProgress, hoverY, 1.2F);
        float dragonX = Mth.cos(orbitAngle) * orbitRadius;
        float dragonZ = Mth.sin(orbitAngle) * orbitRadius;

        // Smoothly steer heading from circular orbit tangent inward toward impact center during dive!
        float tanX = -Mth.sin(orbitAngle);
        float tanZ = Mth.cos(orbitAngle);
        float inX = -Mth.cos(orbitAngle);
        float inZ = -Mth.sin(orbitAngle);
        float diveTurn = Mth.clamp(diveProgress / 0.55F, 0.0F, 1.0F);
        diveTurn = diveTurn * diveTurn * (3.0F - 2.0F * diveTurn);
        float dirX = Mth.lerp(diveTurn, tanX, inX * 0.88F + tanX * 0.12F);
        float dirZ = Mth.lerp(diveTurn, tanZ, inZ * 0.88F + tanZ * 0.12F);
        float headingYawDeg = (float) Math.toDegrees(Math.atan2(dirX, dirZ));

        float dragonScale = ult ? 2.15F : (just ? 1.55F : 1.32F);
        int breathTicks = entity.getBreathTicks();
        boolean breathing = breathTicks > 0 && !postImpact && diveProgress < 0.2F;
        float breathTicksSmooth = Math.max(0.0F, breathTicks - partialTicks);

        // Per-entity smooth animation state (Iris-safe: dt==0 on shadow pass keeps identical pose!)
        if (animStates.size() > 16) {
            animStates.clear();
        }
        AnimState state = animStates.computeIfAbsent(entity.getId(), id -> new AnimState());
        float dt;
        if (state.lastAge < 0.0F || age < state.lastAge - 1.0F) {
            dt = 0.05F;
            state.lastAge = age;
        } else {
            dt = Mth.clamp((age - state.lastAge) / 20.0F, 0.0F, 0.12F);
            if (age > state.lastAge) {
                state.lastAge = age;
            }
        }

        // Smooth breath blend
        float targetBreathBlend = breathing
                ? Mth.clamp(Math.min((16.0F - breathTicksSmooth) / 2.2F, breathTicksSmooth / 3.5F), 0.0F, 1.0F)
                : 0.0F;
        state.breathBlend = damp(state.breathBlend, targetBreathBlend, breathing ? 14.0F : 5.5F, dt);

        // Body pitch (wingbeat bob + rear slightly on breath -> steep nose-down plunge on dive)
        float soarPitch = 4.5F + Mth.cos(wingPhase) * 3.2F - state.breathBlend * 6.5F;
        float bodyPitchDeg = Mth.lerp(diveSmooth, soarPitch, 64.0F);
        // Inward banking roll into the right-hand orbit (+Z roll dips right wing toward center)
        float bankRollDeg = (1.0F - diveSmooth)
                * (18.0F * (1.0F - 0.45F * state.breathBlend) + 3.0F * Mth.sin(wingPhase))
                + diveSmooth * 8.0F;

        // Real-time 3D Head & Neck Look-At Solver!
        float desiredHeadYaw;
        float desiredHeadPitch;
        float trackSpeed;
        Vec3 localBreathTarget = entity.getBreathTarget().subtract(entity.position());

        if (diveProgress > 0.01F) {
            // Lock head & neck straight onto ground impact epicenter (0, 1.0, 0) + aerodynamic dive arch
            Vector3f toCenter = toDragonLocal(
                    0.0F, 1.0F, 0.0F,
                    dragonX, dragonY, dragonZ,
                    headingYawDeg, bodyPitchDeg, bankRollDeg, dragonScale
            );
            float rawYaw = (float) Math.toDegrees(Math.atan2(toCenter.x, toCenter.z));
            float horiz = Mth.sqrt(toCenter.x * toCenter.x + toCenter.z * toCenter.z);
            float rawPitch = (float) Math.toDegrees(Math.atan2(-toCenter.y, Math.max(0.05F, horiz)));
            desiredHeadYaw = Mth.clamp(rawYaw, -62.0F, 62.0F);
            desiredHeadPitch = Mth.clamp(Mth.lerp(diveSmooth, rawPitch + 18.0F, 44.0F), -10.0F, 56.0F);
            trackSpeed = 12.0F;
        } else if (breathing) {
            // Lock 4-segment neck + head directly onto the active breath target!
            Vector3f toTarget = toDragonLocal(
                    (float) localBreathTarget.x, (float) localBreathTarget.y + 0.8F, (float) localBreathTarget.z,
                    dragonX, dragonY, dragonZ,
                    headingYawDeg, bodyPitchDeg, bankRollDeg, dragonScale
            );
            float rawYaw = (float) Math.toDegrees(Math.atan2(toTarget.x, toTarget.z));
            float horiz = Mth.sqrt(toTarget.x * toTarget.x + toTarget.z * toTarget.z);
            float rawPitch = (float) Math.toDegrees(Math.atan2(-toTarget.y, Math.max(0.05F, horiz)));
            desiredHeadYaw = Mth.clamp(rawYaw, -78.0F, 78.0F);
            desiredHeadPitch = Mth.clamp(rawPitch, -24.0F, 64.0F);
            trackSpeed = 12.5F;
        } else {
            // Predatory circling patrol gaze: looks inward toward domain center (-X) & scans battlefield below
            desiredHeadYaw = -24.0F + 18.0F * Mth.sin(age * 0.068F);
            desiredHeadPitch = 20.0F + 7.5F * Mth.sin(age * 0.115F + 0.7F);
            trackSpeed = 4.8F;
        }

        state.headYaw = damp(state.headYaw, desiredHeadYaw, trackSpeed, dt);
        state.headPitch = damp(state.headPitch, desiredHeadPitch, trackSpeed, dt);

        float targetJaw;
        if (breathing) {
            targetJaw = PolluxDragonMesh.breathJawDegrees(breathTicksSmooth);
        } else if (diveProgress > 0.15F) {
            targetJaw = 20.0F * Mth.clamp((diveProgress - 0.15F) / 0.45F, 0.0F, 1.0F);
        } else {
            targetJaw = 3.5F + 2.5F * Mth.sin(age * 0.16F);
        }
        state.jawDeg = damp(state.jawDeg, targetJaw, 15.0F, dt);

        int gR = just ? 236 : (ult ? 216 : 186);
        int gG = just ? 168 : (ult ? 124 : 104);
        int gB = 255;

        // =========================================================================
        // 1. Ground Nether Realm Arcane Ring + Outer Crystal Spires
        // =========================================================================
        float visualRingR = Math.min(domainR, ult ? 44.0F : 26.0F);
        poseStack.pushPose();
        poseStack.translate(0.0, 0.18, 0.0);
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(age * 0.65F));
        // Acquire one dynamic buffer at a time. A switch may close the previous builder.
        for (int pass = 0; pass < 2; pass++) {
            boolean glow = pass == 1;
            VertexConsumer vc = buffer.getBuffer(glow
                    ? CastoriceRenderTypes.ADDITIVE_VOID : CastoriceRenderTypes.AMETHYST_GLASS);
            Matrix4f ring = poseStack.last().pose();
            if (glow) {
                drawDomainRing(ring, vc, visualRingR + 0.3F, visualRingR - 0.5F, 250, 232, 255, Math.round(masterAlpha * 190.0F));
                drawDomainRing(ring, vc, visualRingR * 0.52F, visualRingR * 0.48F, gR, gG, gB, Math.round(masterAlpha * 135.0F));
            } else {
                drawDomainRing(ring, vc, visualRingR, visualRingR - 1.6F, gR, gG, gB, Math.round(masterAlpha * 165.0F));
            }
            // 12 outer crystal spider-lily spires around perimeter
            for (int i = 0; i < 12; i++) {
                float a = (float) (Math.PI * 2.0 * i / 12.0);
                float sx = Mth.cos(a) * visualRingR;
                float sz = Mth.sin(a) * visualRingR;
                float sh = (ult ? 7.5F : 4.2F) + Mth.sin(age * 0.15F + i) * 0.6F;
                if (glow) {
                    drawCrystalSpire(ring, vc, sx, sz, 0.28F, sh * 1.08F, 252, 236, 255, Math.round(masterAlpha * 155.0F));
                } else {
                    drawCrystalSpire(ring, vc, sx, sz, 0.55F, sh, gR, gG, gB, Math.round(masterAlpha * 155.0F));
                }
            }
        }
        poseStack.popPose();
        poseStack.popPose();

        // =========================================================================
        // 2. 165-Bone Articulated Spectral Dragon Pollux (hidden after dive detonation)
        // =========================================================================
        if (!postImpact) {
            float dragonAlpha = masterAlpha * (1.0F - 0.35F * diveProgress);

            mesh.evaluatePose(
                    age, wingPhase, state.breathBlend, diveSmooth,
                    state.headYaw, state.headPitch, state.jawDeg
            );

            poseStack.pushPose();
            poseStack.translate(dragonX, dragonY, dragonZ);
            poseStack.mulPose(Axis.YP.rotationDegrees(headingYawDeg));
            poseStack.mulPose(Axis.XP.rotationDegrees(bodyPitchDeg));
            poseStack.mulPose(Axis.ZP.rotationDegrees(bankRollDeg));
            poseStack.scale(dragonScale, dragonScale, dragonScale);

            mesh.draw(poseStack, buffer, packedLight, dragonAlpha);
            poseStack.popPose();

            // 3. Quantum Amethyst Dragon Breath Beam (exact posed lip midpoint -> breathTarget)
            if (breathing) {
                Vec3 jawPos = mesh.getPosedBreathOrigin(
                        dragonX, dragonY, dragonZ,
                        headingYawDeg, bodyPitchDeg, bankRollDeg, dragonScale
                );
                float breathEnv = Mth.clamp(breathTicksSmooth / 5.0F, 0.0F, 1.0F);
                renderQuantumBreathBeam(
                        poseStack.last().pose(), buffer, jawPos, localBreathTarget, age,
                        ult ? 1.55F : 0.95F, breathEnv * masterAlpha, gR, gG, gB
                );
            }
        }
    }

    /** Transforms a domain-space target position into the dragon's un-scaled head-local frame. */
    private static Vector3f toDragonLocal(
            float tx, float ty, float tz,
            float dx, float dy, float dz,
            float yawDeg, float pitchDeg, float rollDeg, float scale
    ) {
        // Head pivot offset in un-scaled bind space: (0, 1.35, 0.80)
        Vector3f headAnchor = new Vector3f(0.0F, 1.35F * scale, 0.80F * scale);
        headAnchor.rotate(Axis.ZP.rotationDegrees(rollDeg));
        headAnchor.rotate(Axis.XP.rotationDegrees(pitchDeg));
        headAnchor.rotate(Axis.YP.rotationDegrees(yawDeg));
        headAnchor.add(dx, dy, dz);

        Vector3f local = new Vector3f(tx - headAnchor.x, ty - headAnchor.y, tz - headAnchor.z);
        // Exact inverse of Ry(yaw) * Rx(pitch) * Rz(roll)
        local.rotate(Axis.YP.rotationDegrees(-yawDeg));
        local.rotate(Axis.XP.rotationDegrees(-pitchDeg));
        local.rotate(Axis.ZP.rotationDegrees(-rollDeg));
        return local;
    }

    private static float damp(float current, float target, float lambda, float dt) {
        if (dt <= 0.0F) {
            return current;
        }
        float alpha = 1.0F - (float) Math.exp(-lambda * dt);
        return Mth.lerp(alpha, current, target);
    }

    private static void renderQuantumBreathBeam(
            Matrix4f m, MultiBufferSource buffer,
            Vec3 from, Vec3 to, float age, float beamRadius, float alpha,
            int r, int g, int b
    ) {
        Vec3 delta = to.subtract(from);
        double len = delta.length();
        if (len < 0.5) {
            return;
        }
        Vector3f dir = new Vector3f((float) (delta.x / len), (float) (delta.y / len), (float) (delta.z / len));
        Vector3f ref = Math.abs(dir.y) > 0.9F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0);
        Vector3f right = new Vector3f(dir).cross(ref).normalize();
        Vector3f up = new Vector3f(right).cross(dir).normalize();

        int segs = 12;
        for (int pass = 0; pass < 2; pass++) {
            VertexConsumer vc = buffer.getBuffer(pass == 0
                    ? CastoriceRenderTypes.AMETHYST_GLASS : CastoriceRenderTypes.ADDITIVE_VOID);
            float rad = pass == 0 ? beamRadius : beamRadius * 0.48F;
            int cr = pass == 0 ? r : 255;
            int cg = pass == 0 ? g : 244;
            int cb = pass == 0 ? b : 255;
            int ca = Math.round(alpha * (pass == 0 ? 175.0F : 235.0F));

            for (int i = 0; i < segs; i++) {
                float a0 = (float) (Math.PI * 2.0 * i / segs) + age * 0.25F;
                float a1 = (float) (Math.PI * 2.0 * (i + 1) / segs) + age * 0.25F;
                float c0 = Mth.cos(a0) * rad, s0 = Mth.sin(a0) * rad;
                float c1 = Mth.cos(a1) * rad, s1 = Mth.sin(a1) * rad;

                float ox0 = right.x * c0 + up.x * s0, oy0 = right.y * c0 + up.y * s0, oz0 = right.z * c0 + up.z * s0;
                float ox1 = right.x * c1 + up.x * s1, oy1 = right.y * c1 + up.y * s1, oz1 = right.z * c1 + up.z * s1;

                vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), (float) from.x + ox0 * 0.115F, (float) from.y + oy0 * 0.115F, (float) from.z + oz0 * 0.115F).color(cr, cg, cb, ca).endVertex();
                vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), (float) to.x + ox0 * 1.45F, (float) to.y + oy0 * 1.45F, (float) to.z + oz0 * 1.45F).color(cr, cg, cb, Math.round(ca * 0.85F)).endVertex();
                vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), (float) to.x + ox1 * 1.45F, (float) to.y + oy1 * 1.45F, (float) to.z + oz1 * 1.45F).color(cr, cg, cb, Math.round(ca * 0.85F)).endVertex();
                vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), (float) from.x + ox1 * 0.115F, (float) from.y + oy1 * 0.115F, (float) from.z + oz1 * 0.115F).color(cr, cg, cb, ca).endVertex();
            }
        }
    }

    private static void drawDomainRing(Matrix4f m, VertexConsumer vc, float rOut, float rIn, int r, int g, int b, int a) {
        for (int i = 0; i < RING_SEGS; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / RING_SEGS);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / RING_SEGS);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c0 * rIn, 0.0F, s0 * rIn).color(r, g, b, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c0 * rOut, 0.0F, s0 * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c1 * rOut, 0.0F, s1 * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c1 * rIn, 0.0F, s1 * rIn).color(r, g, b, 0).endVertex();
        }
    }

    private static void drawCrystalSpire(Matrix4f m, VertexConsumer vc, float cx, float cz, float halfW, float h, int r, int g, int b, int a) {
        float[][] pts = { {cx + halfW, cz}, {cx, cz + halfW}, {cx - halfW, cz}, {cx, cz - halfW} };
        for (int i = 0; i < 4; i++) {
            float[] p = pts[i];
            float[] q = pts[(i + 1) % 4];
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), p[0], 0.0F, p[1]).color(r, g, b, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cx, h, cz).color(255, 244, 255, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cx, h, cz).color(255, 244, 255, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), q[0], 0.0F, q[1]).color(r, g, b, a).endVertex();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(PolluxDragonEntity entity) {
        return PolluxDragonMesh.BODY;
    }
}
