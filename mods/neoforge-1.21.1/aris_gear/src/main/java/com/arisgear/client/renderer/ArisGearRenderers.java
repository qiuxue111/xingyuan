package com.arisgear.client.renderer;

import com.arisgear.flight.ArisClientState;
import com.arisgear.flight.ArisFlightController;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Steve / YSM Floating 4-Slot Gear 3D OBJ Renderer:
 * Renders equipped Aris Armed Gear hovering cleanly behind head, back, waist, and heels
 * with animated hover, wing flare, halo rotation, and vector-aligned blue-white thruster plumes.
 */
public final class ArisGearRenderers {
    private static final float[] WING_L_BACK_OFF = {0.089531F, 0.033456F, -0.139164F};
    private static final float[] WING_R_BACK_OFF = {-0.089526F, 0.033454F, -0.139164F};
    private static final float[] CANNON_L_BACK_OFF = {0.167762F, 0.136104F, -0.298922F};
    private static final float[] CANNON_R_BACK_OFF = {-0.167769F, 0.136104F, -0.298922F};
    private static final float[] MISSILE_L_BACK_OFF = {0.198055F, 0.185208F, -0.214995F};
    private static final float[] MISSILE_R_BACK_OFF = {-0.198058F, 0.185208F, -0.214995F};

    private ArisGearRenderers() {
    }

    /**
     * Renders Steve Floating Mode in clean upright MC feet space (+X left, +Y up, +Z forward, feet y=0).
     */
    public static void renderSteveFloatingGear(
            AbstractClientPlayer player,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int packedLight,
            float partialTick,
            float headYawDeg,
            float headPitchDeg
    ) {
        renderFloatingGear(player, poseStack, buffers, packedLight, partialTick, headYawDeg, headPitchDeg, false);
    }

    /**
     * Renders 4-Slot Floating Gear in clean upright MC feet space (+X left, +Y up, +Z forward, feet y=0).
     * When {@code chibiAris} is true, uses exact measured anchors & scales calibrated for the 0.88-scale
     * Chibi Armed Aris YSM model (`aris_chibi`: crown y=1.76m, neck y=1.21m, open-back torso y=0.79..1.20m,
     * skirt/waist y=0.59..0.80m, twintails x=±0.35..0.63m z=-0.12..-0.215m) so every part clears hair & skirt cleanly.
     */
    public static void renderFloatingGear(
            AbstractClientPlayer player,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int packedLight,
            float partialTick,
            float headYawDeg,
            float headPitchDeg,
            boolean chibiAris
    ) {
        if (!ArisFlightController.hasAnyArmor(player)) return;
        ArisClientState.PlayerVisualState st = ArisClientState.get(player.getId());
        boolean flying = st.flying() || (player.getAbilities().flying && ArisFlightController.computeMaxFlightTicks(player) > 0);
        float time = (player.tickCount + partialTick) * 0.05F;
        float speedBoost = computeSpeedBoost(player, flying, st);
        float crouchY = player.isCrouching() ? (chibiAris ? -0.09F : -0.14F) : 0.0F;
        float crouchPitch = player.isCrouching() ? (chibiAris ? 20.0F : 18.0F) : 0.0F;

        ArisMeshLibrary lib = ArisMeshLibrary.INSTANCE;

        // 1. HELMET SLOT: Halo + Twin Cyber Ears floating above & behind head (tracks head look!)
        if (ArisFlightController.hasHead(player)) {
            poseStack.pushPose();
            poseStack.translate(0.0F, (chibiAris ? 1.21F : 1.40625F) + crouchY, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(-headYawDeg));
            poseStack.mulPose(Axis.XP.rotationDegrees(headPitchDeg));

            // Halo
            poseStack.pushPose();
            float haloBob = 0.025F * Mth.sin(time * 3.4F);
            poseStack.translate(0.0F, (chibiAris ? 0.62F : 0.71F) + haloBob, chibiAris ? -0.30F : -0.34F);
            poseStack.mulPose(Axis.XP.rotationDegrees(-12.0F));
            poseStack.mulPose(Axis.YP.rotationDegrees((time * 18.0F) % 360.0F));
            float haloScale = chibiAris ? 0.92F : 1.05F;
            poseStack.scale(haloScale, haloScale, haloScale);
            lib.get("gear_parts/gear_halo").render(poseStack, buffers, packedLight);
            poseStack.popPose();

            // Left & Right cyber ears
            float earBob = 0.018F * Mth.sin(time * 4.2F + 0.6F);
            float earX = chibiAris ? 0.39F : 0.36F;
            float earY = chibiAris ? 0.44F : 0.42F;
            float earZ = chibiAris ? -0.28F : -0.32F;
            float earScale = chibiAris ? 0.90F : 1.00F;

            poseStack.pushPose();
            poseStack.translate(earX, earY + earBob, earZ);
            poseStack.mulPose(Axis.YP.rotationDegrees(10.0F));
            poseStack.mulPose(Axis.XP.rotationDegrees(-12.0F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(-8.0F));
            if (earScale != 1.0F) poseStack.scale(earScale, earScale, earScale);
            lib.get("gear_parts/gear_headset_l").render(poseStack, buffers, packedLight);
            poseStack.popPose();

            poseStack.pushPose();
            poseStack.translate(-earX, earY + earBob, earZ);
            poseStack.mulPose(Axis.YP.rotationDegrees(-10.0F));
            poseStack.mulPose(Axis.XP.rotationDegrees(-12.0F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(8.0F));
            if (earScale != 1.0F) poseStack.scale(earScale, earScale, earScale);
            lib.get("gear_parts/gear_headset_r").render(poseStack, buffers, packedLight);
            poseStack.popPose();

            poseStack.popPose();
        }

        // 2. CHESTPLATE SLOT: Backpack Core + Dual Wings + Dual Rail-Cannons + Missile Pods
        if (ArisFlightController.hasChest(player)) {
            poseStack.pushPose();
            float backBob = 0.020F * Mth.sin(time * 2.8F);
            poseStack.translate(0.0F, (chibiAris ? 0.98F : 1.24F) + crouchY + backBob, chibiAris ? -0.28F : -0.24F);
            if (crouchPitch > 0.0F) {
                poseStack.mulPose(Axis.XP.rotationDegrees(crouchPitch));
            }
            if (chibiAris) {
                poseStack.scale(0.86F, 0.86F, 0.86F);
            }
            renderBackpackAssembly(lib, poseStack, buffers, packedLight, time, flying, speedBoost);
            poseStack.popPose();
        }

        // 3. LEGGINGS SLOT: Pure Waist Wing Stabilizers + EXACTLY TWO blue-white flames fanning outward
        if (ArisFlightController.hasLegs(player)) {
            poseStack.pushPose();
            float waistBob = 0.016F * Mth.sin(time * 3.6F + 1.2F);
            poseStack.translate(0.0F, (chibiAris ? 0.66F : 0.78F) + crouchY + waistBob, chibiAris ? -0.38F : -0.43F);
            poseStack.mulPose(Axis.XP.rotationDegrees(6.0F + crouchPitch * 0.5F));
            float waistScale = chibiAris ? 0.90F : 1.08F;
            poseStack.scale(waistScale, waistScale, waistScale);
            lib.get("gear_parts/gear_waist_wings").render(poseStack, buffers, packedLight);

            if (flying) {
                renderWaistWingPlumes(poseStack, buffers, time, speedBoost);
            }
            poseStack.popPose();
        }

        // 4. BOOTS SLOT: Optional pure vernier jet thruster pods behind heels
        if (ArisFlightController.hasFeet(player) && st.steveBootsVisible()) {
            float bootBob = 0.022F * Mth.sin(time * 5.0F + 3.1F);
            float bootX = chibiAris ? 0.22F : 0.24F;
            float bootY = chibiAris ? 0.24F : 0.28F;
            float bootZ = chibiAris ? -0.30F : -0.34F;
            float bootScale = chibiAris ? 0.92F : 1.15F;
            for (int side : new int[]{1, -1}) {
                poseStack.pushPose();
                poseStack.translate(bootX * side, bootY + bootBob, bootZ);
                poseStack.mulPose(Axis.YP.rotationDegrees(10.0F * side));
                poseStack.mulPose(Axis.XP.rotationDegrees(flying ? 20.0F : 10.0F));
                poseStack.mulPose(Axis.ZP.rotationDegrees(6.0F * side));
                poseStack.scale(bootScale, bootScale, bootScale);
                lib.get(side > 0 ? "gear_parts/gear_thruster_pod_l" : "gear_parts/gear_thruster_pod_r")
                        .render(poseStack, buffers, packedLight);

                if (flying) {
                    ArisThrusterPlumeRenderer.renderPlumeAlongDir(
                            poseStack, buffers,
                            0.016F * side, -0.144F, -0.057F,
                            0.14F * side, -0.84F, -0.52F,
                            0.044F, 0.48F, time, side > 0 ? 4.2F : 5.1F, speedBoost
                    );
                }
                poseStack.popPose();
            }
        }
    }

    private static void renderWaistWingPlumes(
            PoseStack poseStack, MultiBufferSource buffers, float time, float speedBoost
    ) {
        for (int side : new int[]{1, -1}) {
            ArisThrusterPlumeRenderer.renderPlumeAlongDir(
                    poseStack, buffers,
                    0.26F * side, -0.14F, -0.20F,
                    0.48F * side, -0.44F, -0.76F,
                    0.046F, 0.58F, time, side > 0 ? 2.1F : 2.9F, speedBoost
            );
        }
    }

    private static void renderBackpackAssembly(
            ArisMeshLibrary lib,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int packedLight,
            float time,
            boolean flying,
            float speedBoost
    ) {
        lib.get("gear_parts/gear_backpack_core").render(poseStack, buffers, packedLight, false);

        float wingFlap = flying
                ? (12.0F + 8.0F * speedBoost + 4.5F * Mth.sin(time * 5.2F))
                : (3.0F * Mth.sin(time * 2.2F));
        float wingLift = flying ? 8.0F : 0.0F;
        float cannonSway = flying ? (-10.0F + 2.5F * Mth.sin(time * 3.8F)) : (1.5F * Mth.sin(time * 2.0F));

        for (int side : new int[]{1, -1}) {
            float[] wo = side > 0 ? WING_L_BACK_OFF : WING_R_BACK_OFF;
            poseStack.pushPose();
            poseStack.translate(wo[0], wo[1], wo[2]);
            poseStack.mulPose(Axis.YP.rotationDegrees(-side * wingFlap));
            poseStack.mulPose(Axis.ZP.rotationDegrees(side * wingLift));
            lib.get(side > 0 ? "gear_parts/gear_wing_l" : "gear_parts/gear_wing_r")
                    .render(poseStack, buffers, packedLight, false);

            if (flying) {
                ArisThrusterPlumeRenderer.renderPlumeAlongDir(
                        poseStack, buffers,
                        0.34F * side, -0.09F, -0.32F,
                        0.58F * side, -0.44F, -0.68F,
                        0.062F, 0.86F, time, side > 0 ? 0.9F : 1.7F, speedBoost
                );
                ArisThrusterPlumeRenderer.renderPlumeAlongDir(
                        poseStack, buffers,
                        0.56F * side, -0.19F, -0.44F,
                        0.70F * side, -0.42F, -0.58F,
                        0.042F, 0.62F, time, side > 0 ? 2.4F : 3.1F, speedBoost
                );
            }
            poseStack.popPose();
        }

        for (int side : new int[]{1, -1}) {
            float[] co = side > 0 ? CANNON_L_BACK_OFF : CANNON_R_BACK_OFF;
            poseStack.pushPose();
            poseStack.translate(co[0], co[1], co[2]);
            poseStack.mulPose(Axis.XP.rotationDegrees(cannonSway));
            lib.get(side > 0 ? "gear_parts/gear_cannon_l" : "gear_parts/gear_cannon_r")
                    .render(poseStack, buffers, packedLight, false);
            poseStack.popPose();
        }

        for (int side : new int[]{1, -1}) {
            float[] mo = side > 0 ? MISSILE_L_BACK_OFF : MISSILE_R_BACK_OFF;
            poseStack.pushPose();
            poseStack.translate(mo[0], mo[1], mo[2]);
            lib.get(side > 0 ? "gear_parts/gear_missilepod_l" : "gear_parts/gear_missilepod_r")
                    .render(poseStack, buffers, packedLight, false);
            poseStack.popPose();
        }
    }

    private static float computeSpeedBoost(AbstractClientPlayer player, boolean flying, ArisClientState.PlayerVisualState st) {
        if (!flying) return 0.0F;
        double dx = player.getX() - player.xo;
        double dy = player.getY() - player.yo;
        double dz = player.getZ() - player.zo;
        float speedMs = (float) (Math.sqrt(dx * dx + dy * dy + dz * dz) * 20.0);
        float velBoost = speedMs <= 12.0F
                ? 0.0F
                : Mth.clamp((float) (Math.log(speedMs / 12.0F) / Math.log(200.0F / 12.0F)), 0.0F, 1.0F);
        float stageBoost = st.boostRatio();
        return Mth.clamp(Math.max(velBoost, stageBoost * 1.15F), 0.0F, 1.35F);
    }
}
