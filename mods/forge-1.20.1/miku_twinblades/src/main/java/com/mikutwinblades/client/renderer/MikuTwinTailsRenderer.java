package com.mikutwinblades.client.renderer;

import com.mikutwinblades.client.MikuTwinBladesClient;
import com.mikutwinblades.client.accessory.MikuAccessoryClientState;
import com.mikutwinblades.client.music.MikuMusicEngine;
import com.mikutwinblades.core.MikuTwinClientState;
import com.mikutwinblades.item.MikuTwinBladesItem;
import com.mikutwinblades.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Flowing Miku Wave-Beam Style Volumetric Twin-Tails Renderer:
 * - Same organic pouring irregular cyan (#22D6C8/#39C5BB/#70FFF2) <-> pure pearl-white (#FFFFFF) energy beam aesthetic
 *   as MikuWaveBeamRenderer, manifesting from BOTH back-sides of the player's head!
 * - Tapers THIN at the head root (r ~ 0.028) -> THICK wide billowing plume (r ~ 0.175) extending all the way down to the feet (~1.90 blocks)!
 * - Huge dramatic zero-wind undulating S-wave motion ("无风自动") + massive wind-whipped trailing billows during running, jumping & flying!
 * - Smooth spring-damped forward head-lean state exported to MikuEntityRenderDispatcherMixin so roots stay locked onto a running/sprinting head!
 */
public final class MikuTwinTailsRenderer {
    private static final int RINGS = 20;      // 20 smooth rings -> ~1.98 blocks reaching ankle/foot level!
    private static final int SIDES = 10;      // Organic irregular 10-sided wave-beam cross-section
    // Upper-back twin-tail & floating blade anchor coordinates in head space (-Y = UP, +Z = BACK!)
    private static final float ROOT_X_ABS = 0.275F;
    private static final float ROOT_Y = -0.455F;
    private static final float ROOT_Z = 0.320F;
    private static ItemStack cachedFloatingBladeStack = null;

    public record HeadLeanOffset(float forwardBlocks, float dropBlocks, float pitchDeg) {
    }

    private static final class PhysicsState {
        float smoothBackDrag = 0.0F;
        float smoothSideDrag = 0.0F;
        float smoothVertDrag = 0.0F;
        float smoothYawLag = 0.0F;
        float smoothSpeed = 0.0F;
        float smoothRunLean = 0.0F;
        float smoothFlyLean = 0.0F;
        float smoothCrouchLean = 0.0F;
        // Continuous integrated phases (C1-smooth during acceleration/deceleration — ZERO phase-jump twitching!)
        float wavePhase = 0.0F;
        float wavePhase2 = 0.0F;
        float sideWavePhase = 0.0F;
        float sideWavePhase2 = 0.0F;
        float flowPhase = 0.0F;
        float prevHeadYaw = 0.0F;
        boolean initialized = false;
        long lastNanos = 0L;
    }

    private static final Map<Integer, PhysicsState> PHYSICS = new ConcurrentHashMap<>();

    // Zero-GC render-thread scratch buffers (strictly sequential passes!)
    private static final float[] CX = new float[RINGS + 1];
    private static final float[] CY = new float[RINGS + 1];
    private static final float[] CZ = new float[RINGS + 1];

    private static final float[][] OX = new float[RINGS + 1][SIDES];
    private static final float[][] OY = new float[RINGS + 1][SIDES];
    private static final float[][] OZ = new float[RINGS + 1][SIDES];

    private static final float[][] IX = new float[RINGS + 1][SIDES];
    private static final float[][] IY = new float[RINGS + 1][SIDES];
    private static final float[][] IZ = new float[RINGS + 1][SIDES];

    private static final float[] THETA_COS = new float[SIDES];
    private static final float[] THETA_SIN = new float[SIDES];

    static {
        for (int j = 0; j < SIDES; j++) {
            float a = (Mth.TWO_PI * j) / SIDES;
            THETA_COS[j] = Mth.cos(a);
            THETA_SIN[j] = Mth.sin(a);
        }
    }

    private MikuTwinTailsRenderer() {
    }

    public static void clearAll() {
        PHYSICS.clear();
    }

    /**
     * Computes smooth forward head-pivot offset & pitch lean when walking, sprinting, crouching, or flying
     * so the twin-tail roots stay glued right onto the back of the character's forward-leaning head!
     */
    public static HeadLeanOffset computeHeadLean(AbstractClientPlayer player, float partialTick, boolean isGuiPreview) {
        long now = MikuTwinClientState.animationNanos();
        PhysicsState phys = updatePhysics(player, partialTick, now, isGuiPreview);
        if (isGuiPreview) {
            return new HeadLeanOffset(0.0F, 0.0F, 0.0F);
        }
        float run = phys.smoothRunLean;
        float fly = phys.smoothFlyLean;
        float crouch = phys.smoothCrouchLean;

        // Forward horizontal shift along body facing direction + subtle vertical drop + matching head tilt
        float fwd = Math.max(run * 0.28F, fly * 0.28F) + crouch * 0.16F;
        float drop = run * 0.10F + fly * 0.04F + crouch * 0.03F;
        float pitch = run * 14.0F + fly * 16.0F + crouch * 12.0F;
        return new HeadLeanOffset(fwd, drop, pitch);
    }

    /**
     * Renders both pouring Miku Wave-Beam style twin-tails in PlayerModel.head space
     * (+Y = down toward feet, -Y = up, -Z = face forward, +Z = behind head, +X = left, -X = right).
     */
    public static void renderTwinTails(
            PoseStack poseStack, MultiBufferSource buffer, AbstractClientPlayer player,
            float partialTick, int tier, boolean isGuiPreview
    ) {
        if (MikuIrisCompat.isRenderingShadowPass() || player.isInvisible()) {
            return;
        }
        long now = MikuTwinClientState.animationNanos();
        float timeSec = (float) ((now / 1.0E9) % 1000.0);

        PhysicsState phys = updatePhysics(player, partialTick, now, isGuiPreview);
        float headPitchRad = (float) Math.toRadians(Mth.lerp(partialTick, player.xRotO, player.getXRot()));
        float musicPulse = MikuMusicEngine.getLivePulse();
        float tierGlow = (tier >= 3) ? 1.18F : ((tier >= 2) ? 1.08F : 1.0F);

        Matrix4f mat = poseStack.last().pose();

        // STRICTLY SEQUENTIAL MULTI-PASS (Pass 1 translucent shell -> Pass 2 additive core & glowing root rings!)
        // Left & Right tails computed identically in both passes with zero VertexConsumer interleaving!
        VertexConsumer trans = buffer.getBuffer(MikuRenderTypes.TRANSLUCENT_DOMAIN);
        buildAndEmitWaveTail(mat, trans, false, -1.0F, phys, headPitchRad, timeSec, musicPulse, tierGlow, isGuiPreview);
        buildAndEmitWaveTail(mat, trans, false,  1.0F, phys, headPitchRad, timeSec, musicPulse, tierGlow, isGuiPreview);

        VertexConsumer add = buffer.getBuffer(MikuRenderTypes.ADDITIVE_VFX);
        buildAndEmitWaveTail(mat, add, true, -1.0F, phys, headPitchRad, timeSec, musicPulse, tierGlow, isGuiPreview);
        buildAndEmitWaveTail(mat, add, true,  1.0F, phys, headPitchRad, timeSec, musicPulse, tierGlow, isGuiPreview);

        // Pass 3 (STRICTLY SEQUENTIAL): Render the two luminous hovering Short Tang-Dao blades at left & right origins!
        // Whichever side has launched out to hunt a monster automatically hides until it zips back into hover!
        boolean rightHidden = !isGuiPreview && MikuAccessoryClientState.isFloatBladeAirborne(player, false);
        boolean leftHidden = !isGuiPreview && MikuAccessoryClientState.isFloatBladeAirborne(player, true);
        boolean leekForm = MikuAccessoryClientState.getAccessoryWeaponForm(player) == MikuTwinBladesItem.FORM_TWIN_LEEKS;
        if (!rightHidden || !leftHidden) {
            renderHoveringOriginBlades(poseStack, buffer, phys, timeSec, musicPulse, tierGlow, rightHidden, leftHidden, leekForm);
        }
    }

    private static void renderHoveringOriginBlades(
            PoseStack poseStack, MultiBufferSource buffer, PhysicsState phys,
            float timeSec, float musicPulse, float tierGlow, boolean rightHidden, boolean leftHidden, boolean leekForm
    ) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getModelManager().getModel(
                leekForm ? MikuTwinBladesClient.LEEK_3D_MODEL : MikuTwinBladesClient.TANGDAO_3D_MODEL);
        if (model == null) return;
        if (cachedFloatingBladeStack == null) {
            cachedFloatingBladeStack = new ItemStack(ModItems.MIKU_TWIN_TANGDAO.get());
        }
        float backTilt = Mth.clamp(phys.smoothBackDrag, 0.0F, 1.6F) * 28.0F;
        float glowBoost = tierGlow + musicPulse * 0.40F;

        for (int sIdx = 0; sIdx < 2; sIdx++) {
            boolean isLeft = (sIdx == 1);
            if ((isLeft && leftHidden) || (!isLeft && rightHidden)) {
                continue;
            }
            float side = isLeft ? 1.0F : -1.0F;
            float bob = Mth.sin(timeSec * 3.1F + (isLeft ? 1.6F : 0.0F)) * 0.036F;
            float swayRoll = Mth.cos(timeSec * 2.4F + (isLeft ? 1.1F : 0.0F)) * 5.0F;

            poseStack.pushPose();
            // Hover sleekly & symmetrically right alongside each upper-rear twin-tail glowing origin halo!
            poseStack.translate(side * (ROOT_X_ABS + 0.065F), ROOT_Y + 0.02F + bob, ROOT_Z + 0.035F);
            // Angle outward & sleekly backward along the flowing Miku Wave-Beam twin-tails (+Y in head space points DOWN!)
            poseStack.mulPose(Axis.XP.rotationDegrees(20.0F + backTilt));
            poseStack.mulPose(Axis.ZP.rotationDegrees(side * -22.0F + swayRoll));
            poseStack.mulPose(Axis.YP.rotationDegrees(side * 14.0F));
            poseStack.scale(0.46F, 0.46F, 0.46F);
            // ItemRenderer.render already applies translate(-0.5, -0.5, -0.5) internally -> X=0, Z=0 is already dead-center!
            // OBJ guard sits at Y_obj = 0.0 -> rendered at -0.50, so +0.50 seats the guard dead-center inside the glowing twin-tail origin!
            poseStack.translate(0.0F, 0.50F, 0.0F);

            mc.getItemRenderer().render(
                    cachedFloatingBladeStack, ItemDisplayContext.NONE, false,
                    poseStack, buffer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, model
            );
            // Match ItemRenderer's internal (-0.5, -0.5, -0.5) centering so flowing glow locks 100% flush onto the sword/leek!
            poseStack.pushPose();
            poseStack.translate(-0.5F, -0.5F, -0.5F);
            MikuBladeFlowRenderer.renderFlowOverlay(poseStack, buffer, glowBoost, leekForm);
            poseStack.popPose();
            poseStack.popPose();
        }
    }

    private static PhysicsState updatePhysics(AbstractClientPlayer player, float partialTick, long now, boolean isGuiPreview) {
        PhysicsState st = PHYSICS.computeIfAbsent(player.getId(), k -> new PhysicsState());
        float headYaw = Mth.lerp(partialTick, player.yHeadRotO, player.yHeadRot);
        if (!st.initialized) {
            st.initialized = true;
            st.prevHeadYaw = headYaw;
            st.lastNanos = now;
            return st;
        }

        float dt = Mth.clamp((now - st.lastNanos) / 1.0E9F, 0.0005F, 0.05F);
        if (dt < 0.002F) {
            return st; // Already updated this frame
        }
        st.lastNanos = now;

        if (isGuiPreview) {
            float decay = 1.0F - (float) Math.exp(-dt * 6.0);
            st.smoothBackDrag = Mth.lerp(decay, st.smoothBackDrag, 0.05F);
            st.smoothSideDrag = Mth.lerp(decay, st.smoothSideDrag, 0.0F);
            st.smoothVertDrag = Mth.lerp(decay, st.smoothVertDrag, 0.0F);
            st.smoothYawLag = Mth.lerp(decay, st.smoothYawLag, 0.0F);
            st.smoothSpeed = Mth.lerp(decay, st.smoothSpeed, 0.0F);
            st.smoothRunLean = Mth.lerp(decay, st.smoothRunLean, 0.0F);
            st.smoothFlyLean = Mth.lerp(decay, st.smoothFlyLean, 0.0F);
            st.smoothCrouchLean = Mth.lerp(decay, st.smoothCrouchLean, 0.0F);
            integratePhases(st, dt, 0.0F);
            return st;
        }

        // Read velocity from vehicle when riding/driving a mount/boat/minecart, otherwise from player!
        net.minecraft.world.entity.Entity mover = (player.isPassenger() && player.getVehicle() != null)
                ? player.getVehicle() : player;
        double vx = mover.getX() - mover.xo;
        double vy = mover.getY() - mover.yo;
        double vz = mover.getZ() - mover.zo;
        var dm = mover.getDeltaMovement();
        if (Math.hypot(dm.x, dm.z) > Math.hypot(vx, vz)) {
            vx = dm.x;
            vz = dm.z;
        }
        if (Math.abs(dm.y) > Math.abs(vy)) {
            vy = dm.y;
        }

        double yawRad = Math.toRadians(headYaw);
        double sinY = Math.sin(yawRad);
        double cosY = Math.cos(yawRad);

        float fwdSpeed = (float) (-vx * sinY + vz * cosY);
        float sideSpeed = (float) (vx * cosY + vz * sinY);
        float horizSpeed = (float) Math.hypot(vx, vz);

        boolean riding = player.isPassenger();
        boolean flying = !riding && (player.getAbilities().flying || player.isFallFlying());
        boolean sprinting = !riding && !flying && player.isSprinting() && horizSpeed > 0.035F;
        boolean walking = !riding && !flying && horizSpeed > 0.025F;

        // Forward lean factors for keeping roots glued to a leaning running/sprinting/flying head!
        float targetRunLean = sprinting
                ? Mth.clamp(0.75F + horizSpeed * 1.1F, 0.75F, 1.15F)
                : (walking ? Mth.clamp(horizSpeed * 2.2F, 0.0F, 0.45F) : 0.0F);
        float targetFlyLean = flying
                ? Mth.clamp(horizSpeed * 2.4F, 0.0F, 1.15F)
                : 0.0F;
        float targetCrouchLean = (!riding && player.isCrouching()) ? 1.0F : 0.0F;

        // Massive aerodynamic backward stream factor when running/flying/driving!
        float targetBack = Mth.clamp(fwdSpeed * 4.2F + horizSpeed * (flying ? 2.8F : (sprinting ? 2.2F : 1.35F)), -0.35F, 1.85F);
        if (player.isFallFlying()) {
            targetBack = Math.max(targetBack, 1.75F);
        } else if (flying && horizSpeed > 0.04F) {
            targetBack = Math.max(targetBack, 1.15F + Mth.clamp(horizSpeed * 1.8F, 0.0F, 0.70F));
        } else if (sprinting) {
            targetBack = Math.max(targetBack, 1.12F);
        }

        float targetSide = Mth.clamp(-sideSpeed * 3.6F, -1.15F, 1.15F);
        float targetVert = Mth.clamp((float) (-vy * 3.8), -0.95F, 1.45F);

        float dYaw = Mth.wrapDegrees(headYaw - st.prevHeadYaw);
        st.prevHeadYaw = headYaw;
        float yawImpulse = Mth.clamp(dYaw * 0.055F, -1.10F, 1.10F);

        // Frame-rate-independent exponential smoothing (silky at 30..240 FPS during rapid acceleration!)
        float resp = 1.0F - (float) Math.exp(-dt * 8.0);
        st.smoothBackDrag = Mth.lerp(resp, st.smoothBackDrag, targetBack);
        st.smoothSideDrag = Mth.lerp(resp, st.smoothSideDrag, targetSide);
        st.smoothVertDrag = Mth.lerp(resp, st.smoothVertDrag, targetVert);
        st.smoothSpeed = Mth.lerp(resp, st.smoothSpeed, horizSpeed);
        st.smoothRunLean = Mth.lerp(1.0F - (float) Math.exp(-dt * 11.0), st.smoothRunLean, targetRunLean);
        st.smoothFlyLean = Mth.lerp(1.0F - (float) Math.exp(-dt * 9.5), st.smoothFlyLean, targetFlyLean);
        st.smoothCrouchLean = Mth.lerp(1.0F - (float) Math.exp(-dt * 13.0), st.smoothCrouchLean, targetCrouchLean);
        st.smoothYawLag = Mth.lerp(1.0F - (float) Math.exp(-dt * 5.2), st.smoothYawLag + yawImpulse, 0.0F);

        float speedNorm = Mth.clamp(st.smoothSpeed * 3.8F, 0.0F, 1.8F);
        integratePhases(st, dt, speedNorm);
        return st;
    }

    /** Integrates all oscillation phases monotonically by dt -> ZERO phase-jump twitching when accelerating or decelerating! */
    private static void integratePhases(PhysicsState st, float dt, float speedNorm) {
        float waveFreq = 2.65F + speedNorm * 4.2F;
        st.wavePhase = wrapPhase(st.wavePhase + dt * waveFreq);
        st.wavePhase2 = wrapPhase(st.wavePhase2 + dt * (waveFreq * 1.62F));
        st.sideWavePhase = wrapPhase(st.sideWavePhase + dt * (2.15F + speedNorm * 2.9F));
        st.sideWavePhase2 = wrapPhase(st.sideWavePhase2 + dt * (3.65F + speedNorm * 4.0F));
        st.flowPhase = wrapPhase(st.flowPhase + dt * (3.60F + speedNorm * 2.2F));
    }

    private static float wrapPhase(float p) {
        float limit = Mth.TWO_PI * 100.0F;
        return (p >= limit) ? (p - limit) : p;
    }

    private static void buildAndEmitWaveTail(
            Matrix4f mat, VertexConsumer vc, boolean additivePass,
            float side, PhysicsState phys, float headPitchRad,
            float timeSec, float musicPulse, float tierGlow, boolean isGuiPreview
    ) {
        // Sleek upper-back attachment points behind the crown of the head (后脑勺偏上后方两侧)
        float rootX = side * ROOT_X_ABS;
        float rootY = ROOT_Y;
        float rootZ = ROOT_Z;

        float speedNorm = Mth.clamp(phys.smoothSpeed * 3.8F, 0.0F, 1.8F);
        float backDrag = Mth.clamp(phys.smoothBackDrag, -0.25F, 1.85F);
        float sidePhase = (side > 0.0F) ? 0.0F : 1.95F;
        float seed = (side > 0.0F) ? 1.3F : 4.7F;
        float flowT = phys.flowPhase;

        // Dramatic base backward angle: idle gently floats back (~18°), running sweeps ~64-86°, flying surges ~82-104°!
        float baseBackAngle = 0.28F + Mth.clamp(backDrag, 0.0F, 1.85F) * 0.78F;
        float pitchComp = -headPitchRad * 0.45F;

        // 1) Build dramatic 20-segment flowing serpentine spine reaching all the way down to the player's feet!
        float curX = rootX + side * 0.018F;
        float curY = rootY;
        float curZ = rootZ + 0.018F;
        CX[0] = curX;
        CY[0] = curY;
        CZ[0] = curZ;

        // 20 segments x 0.099 = 1.98 model units -> sweeps all the way from upper-rear crown down to the ankles/feet!
        float segLen = isGuiPreview ? 0.076F : 0.099F;

        for (int i = 1; i <= RINGS; i++) {
            float s = i / (float) RINGS;
            // Smooth flex curve so billowing starts visibly high up and grows HUGE toward the trailing tips!
            float flex = (float) Math.pow(s, 1.28);

            // BIG dramatic traveling waves using C1-continuous integrated phases (ZERO acceleration twitching!)
            float wPitch1 = Mth.sin(phys.wavePhase - s * 5.8F + sidePhase);
            float wPitch2 = Mth.sin(phys.wavePhase2 - s * 9.5F + sidePhase * 1.4F);
            float billowPitch = (0.44F + 0.34F * speedNorm) * (wPitch1 * 0.72F + wPitch2 * 0.28F) * flex;

            float wSide1 = Mth.cos(phys.sideWavePhase - s * 5.2F + sidePhase);
            float wSide2 = Mth.sin(phys.sideWavePhase2 - s * 8.4F + sidePhase * 0.7F);
            float billowSide = (0.48F + 0.36F * speedNorm) * (wSide1 * 0.68F + wSide2 * 0.32F) * flex;

            // Graceful Miku outward sweep framing shoulders, widening dramatically with whip & sway
            float outward = side * (0.42F * (1.0F - s * 0.58F) + 0.16F * Mth.sin(s * Mth.PI))
                    + (phys.smoothSideDrag + phys.smoothYawLag) * flex * 0.95F
                    + billowSide;

            float segPitch = Mth.clamp(
                    baseBackAngle * (0.48F + 0.72F * s)
                            + pitchComp * s
                            + phys.smoothVertDrag * 0.62F * flex
                            + billowPitch,
                    -0.20F,
                    1.78F // Up to ~102° dramatic soaring horizontal/upward billow when flying or falling!
            );

            float dirX = outward;
            float dirY = Mth.cos(segPitch) - Math.max(0.0F, phys.smoothVertDrag) * 0.42F * flex;
            float dirZ = Mth.sin(segPitch);

            float len = Mth.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
            if (len < 1.0E-4F) len = 1.0F;
            curX += (dirX / len) * segLen;
            curY += (dirY / len) * segLen;
            curZ += (dirZ / len) * segLen;

            // Keep hanging idle tips softly floating right above ankle/ground level instead of burying underground
            if (!isGuiPreview && curY > 1.46F) {
                float excess = curY - 1.46F;
                curY = 1.46F;
                curZ += excess * 0.85F;
                curX += side * excess * 0.25F;
            }

            CX[i] = curX;
            CY[i] = curY;
            CZ[i] = curZ;
        }

        // 2) Build Miku Wave-Beam irregular organic cross-section rings ("由细到粗"!)
        Vector3f tangent = new Vector3f();
        Vector3f axisA = new Vector3f();
        Vector3f axisB = new Vector3f();

        for (int i = 0; i <= RINGS; i++) {
            float s = i / (float) RINGS;
            int prev = Math.max(0, i - 1);
            int next = Math.min(RINGS, i + 1);
            tangent.set(CX[next] - CX[prev], CY[next] - CY[prev], CZ[next] - CZ[prev]);
            if (tangent.lengthSquared() < 1.0E-6F) {
                tangent.set(0.0F, 1.0F, 0.0F);
            } else {
                tangent.normalize();
            }

            if (Math.abs(tangent.x) < 0.85F) {
                axisA.set(1.0F, 0.0F, 0.0F);
            } else {
                axisA.set(0.0F, 0.0F, 1.0F);
            }
            axisB.set(tangent).cross(axisA).normalize();
            axisA.set(axisB).cross(tangent).normalize();

            // Exact "由细到粗" (THIN root -> WIDE billowing Miku Wave-Beam flare at bottom!)
            float thinToThick = 0.026F + 0.160F * (float) Math.pow(s, 0.86);
            // Soft slight round-off only at the final 8% while alpha dissolves smoothly
            float endSoft = (s < 0.92F) ? 1.0F : Mth.lerp((s - 0.92F) / 0.08F, 1.0F, 0.78F);
            // Organic pouring Miku Wave-Beam axial pulse along the stream!
            float axialWave = 1.0F + 0.20F * Mth.sin(s * 15.0F - flowT * 1.9F + seed);
            float baseR = thinToThick * endSoft * axialWave * (isGuiPreview ? 0.80F : 1.0F);

            for (int j = 0; j < SIDES; j++) {
                float theta = (Mth.TWO_PI * j) / SIDES;
                // Identical organic multi-harmonic surface irregularity as MikuWaveBeamRenderer!
                float irreg = 1.0F
                        + 0.26F * Mth.sin(3.0F * theta + s * 8.5F - flowT * 1.7F + seed)
                        + 0.18F * Mth.cos(5.0F * theta - s * 11.5F + flowT * 1.2F + seed * 2.1F)
                        + 0.12F * Mth.sin(2.0F * theta + s * 14.0F - flowT * 2.4F);

                float rOut = Math.max(0.014F, baseR * irreg);
                float rIn = rOut * 0.54F;

                float ct = THETA_COS[j];
                float st = THETA_SIN[j];
                float rx = axisA.x * ct + axisB.x * st;
                float ry = axisA.y * ct + axisB.y * st;
                float rz = axisA.z * ct + axisB.z * st;

                OX[i][j] = CX[i] + rx * rOut;
                OY[i][j] = CY[i] + ry * rOut;
                OZ[i][j] = CZ[i] + rz * rOut;

                IX[i][j] = CX[i] + rx * rIn;
                IY[i][j] = CY[i] + ry * rIn;
                IZ[i][j] = CZ[i] + rz * rIn;
            }
        }

        // 3) Emit exact Miku Wave-Beam dual-layer shaders!
        if (!additivePass) {
            // Pass 1: Outer Translucent Flowing Miku Leek-Teal <-> Pure Pearl-White Irregular Shell
            float baseAlpha = 164.0F * Mth.clamp(tierGlow, 0.95F, 1.18F);
            for (int i = 0; i < RINGS; i++) {
                float s0 = i / (float) RINGS;
                float s1 = (i + 1) / (float) RINGS;
                float tipFade0 = (s0 < 0.84F) ? 1.0F : Mth.clamp((1.0F - s0) / 0.16F, 0.0F, 1.0F);
                float tipFade1 = (s1 < 0.84F) ? 1.0F : Mth.clamp((1.0F - s1) / 0.16F, 0.0F, 1.0F);
                int a0 = Math.round(Mth.clamp(baseAlpha * tipFade0, 0.0F, 225.0F));
                int a1 = Math.round(Mth.clamp(baseAlpha * tipFade1, 0.0F, 225.0F));

                for (int j = 0; j < SIDES; j++) {
                    int j1 = (j + 1) % SIDES;
                    float th0 = j / (float) SIDES;
                    float th1 = (j + 1) / (float) SIDES;

                    int c00 = MikuWaveBeamRenderer.sampleMikuTealWhiteRgb(s0 * 2.1F - flowT * 0.22F + th0 * 0.55F);
                    int c01 = MikuWaveBeamRenderer.sampleMikuTealWhiteRgb(s0 * 2.1F - flowT * 0.22F + th1 * 0.55F);
                    int c11 = MikuWaveBeamRenderer.sampleMikuTealWhiteRgb(s1 * 2.1F - flowT * 0.22F + th1 * 0.55F);
                    int c10 = MikuWaveBeamRenderer.sampleMikuTealWhiteRgb(s1 * 2.1F - flowT * 0.22F + th0 * 0.55F);

                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), OX[i][j], OY[i][j], OZ[i][j]).color((c00 >> 16) & 0xFF, (c00 >> 8) & 0xFF, c00 & 0xFF, a0).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), OX[i][j1], OY[i][j1], OZ[i][j1]).color((c01 >> 16) & 0xFF, (c01 >> 8) & 0xFF, c01 & 0xFF, a0).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), OX[i + 1][j1], OY[i + 1][j1], OZ[i + 1][j1]).color((c11 >> 16) & 0xFF, (c11 >> 8) & 0xFF, c11 & 0xFF, a1).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), OX[i + 1][j], OY[i + 1][j], OZ[i + 1][j]).color((c10 >> 16) & 0xFF, (c10 >> 8) & 0xFF, c10 & 0xFF, a1).endVertex();
                }
            }
        } else {
            // Pass 2: Inner Incandescent Pure Pearl-White & Ice-Cyan Flowing Core + Glowing Root Energy Halo!
            float coreBase = (198.0F + musicPulse * 42.0F) * tierGlow;
            for (int i = 0; i < RINGS; i++) {
                float s0 = i / (float) RINGS;
                float s1 = (i + 1) / (float) RINGS;
                float tipFade0 = (s0 < 0.80F) ? 1.0F : Mth.clamp((1.0F - s0) / 0.20F, 0.0F, 1.0F);
                float tipFade1 = (s1 < 0.80F) ? 1.0F : Mth.clamp((1.0F - s1) / 0.20F, 0.0F, 1.0F);
                int a0 = Math.round(Mth.clamp(coreBase * tipFade0, 0.0F, 240.0F));
                int a1 = Math.round(Mth.clamp(coreBase * tipFade1, 0.0F, 240.0F));

                int c0 = sampleWaveCoreRgb(s0 * 1.7F - flowT * 0.28F);
                int c1 = sampleWaveCoreRgb(s1 * 1.7F - flowT * 0.28F);
                int r0 = (c0 >> 16) & 0xFF, g0 = (c0 >> 8) & 0xFF, b0 = c0 & 0xFF;
                int r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;

                for (int j = 0; j < SIDES; j++) {
                    int j1 = (j + 1) % SIDES;
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), IX[i][j], IY[i][j], IZ[i][j]).color(r0, g0, b0, a0).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), IX[i][j1], IY[i][j1], IZ[i][j1]).color(r0, g0, b0, a0).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), IX[i + 1][j1], IY[i + 1][j1], IZ[i + 1][j1]).color(r1, g1, b1, a1).endVertex();
                    vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), IX[i + 1][j], IY[i + 1][j], IZ[i + 1][j]).color(r1, g1, b1, a1).endVertex();
                }
            }

            // Luminous cyan-white glowing origin ring at the thin root on the back-side of the head
            drawGlowingRootRing(mat, vc, rootX, rootY, rootZ, side, timeSec, tierGlow);
        }
    }

    private static void drawGlowingRootRing(
            Matrix4f mat, VertexConsumer vc,
            float cx, float cy, float cz, float side, float timeSec, float tierGlow
    ) {
        int segs = 12;
        float rIn = 0.030F;
        float rOut = 0.056F;
        float pulse = 0.80F + 0.20F * Mth.sin(timeSec * 4.5F);
        int a = Math.round(Mth.clamp(215.0F * pulse * tierGlow, 140.0F, 245.0F));
        float ox = cx + side * 0.012F;
        float oz = cz + 0.012F;
        for (int i = 0; i < segs; i++) {
            float a0 = (Mth.TWO_PI * i) / segs;
            float a1 = (Mth.TWO_PI * (i + 1)) / segs;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            // Tilted luminous halo facing backward-outward around the narrow beam root
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), ox + c0 * rIn * 0.65F, cy + s0 * rIn, oz + c0 * rIn * 0.65F * side).color(0x68, 0xFF, 0xF2, a).endVertex();
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), ox + c0 * rOut * 0.65F, cy + s0 * rOut, oz + c0 * rOut * 0.65F * side).color(0xFF, 0xFF, 0xFF, a).endVertex();
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), ox + c1 * rOut * 0.65F, cy + s1 * rOut, oz + c1 * rOut * 0.65F * side).color(0xFF, 0xFF, 0xFF, a).endVertex();
            vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), ox + c1 * rIn * 0.65F, cy + s1 * rIn, oz + c1 * rIn * 0.65F * side).color(0x68, 0xFF, 0xF2, a).endVertex();
        }
    }

    private static int sampleWaveCoreRgb(float phase) {
        float t = 0.5F + 0.5F * Mth.sin(phase * Mth.TWO_PI);
        int r = Math.round(Mth.lerp(t, 0xA8, 0xFF));
        int g = 0xFF;
        int b = Math.round(Mth.lerp(t, 0xF5, 0xFF));
        return (r << 16) | (g << 8) | b;
    }
}
