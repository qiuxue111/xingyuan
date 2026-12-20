package com.arisgear.client.renderer;

import com.arisgear.flight.ArisClientState;
import com.arisgear.flight.ArisFlightController;
import com.arisgear.item.ArisRailgunItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Dual-mode 3D OBJ player & gear renderer:
 * 1. Steve/YSM Floating Mode: renders equipped 4-slot floating gear around Steve (head, back, waist, optional heel pods)
 *    with animated hover, wing flare, halo rotation, and exact vector-aligned blue-white thruster plumes while flying.
 * 2. Aris Fitted OBJ Mode: renders the high-poly subdivided articulated Q-version Aris character (8 joint OBJs)
 *    with self-illuminated anime cel-shading + ink outline, zero-gap fitted armor, handheld item, and blue-white plumes.
 */
public final class ArisGearRenderers {
    // Verified rest pivots & relative offsets from aris_gear_mounts.json (MC blocks, +X left, +Y up, +Z forward)
    private static final float[] TORSO_PIVOT = {0.0F, 0.612308F, 0.065375F};
    private static final float[] HEAD_OFF = {0.0F, 0.423741F, -0.057926F};
    private static final float[] TAIL_L_OFF = {0.294270F, 0.298552F, -0.140768F};
    private static final float[] TAIL_R_OFF = {-0.294275F, 0.298552F, -0.140768F};
    private static final float[] ARM_L_OFF = {0.119408F, 0.357194F, -0.048932F};
    private static final float[] ARM_R_OFF = {-0.119408F, 0.357194F, -0.048930F};
    private static final float[] LEG_L_PIVOT = {0.109287F, 0.612308F, 0.065375F};
    private static final float[] LEG_R_PIVOT = {-0.109287F, 0.612308F, 0.065375F};

    // Fitted gear relative offsets (exact match to aris_gear_mounts.json)
    private static final float[] HALO_HEAD_OFF = {0.0F, 0.735642F, -0.377301F};
    private static final float[] HEADSET_L_OFF = {0.230177F, 0.519177F, -0.178569F};
    private static final float[] HEADSET_R_OFF = {-0.230177F, 0.519176F, -0.178569F};
    private static final float[] BACKPACK_TORSO_OFF = {0.0F, 0.257004F, -0.093268F};
    private static final float[] WING_L_BACK_OFF = {0.089531F, 0.033456F, -0.139164F};
    private static final float[] WING_R_BACK_OFF = {-0.089526F, 0.033454F, -0.139164F};
    private static final float[] CANNON_L_BACK_OFF = {0.167762F, 0.136104F, -0.298922F};
    private static final float[] CANNON_R_BACK_OFF = {-0.167769F, 0.136104F, -0.298922F};
    private static final float[] MISSILE_L_BACK_OFF = {0.198055F, 0.185208F, -0.214995F};
    private static final float[] MISSILE_R_BACK_OFF = {-0.198058F, 0.185208F, -0.214995F};
    private static final float[] CHEST_PLATE_OFF = {0.0F, 0.249974F, -0.006936F};
    private static final float[] WAIST_WINGS_OFF = {0.0F, 0.139659F, -0.110620F};
    private static final float[] KNEE_L_LEG_OFF = {0.008655F, -0.231847F, 0.056717F};
    private static final float[] KNEE_R_LEG_OFF = {-0.008659F, -0.231847F, 0.056717F};
    private static final float[] BOOT_L_LEG_OFF = {0.018519F, -0.476051F, -0.034704F};
    private static final float[] BOOT_R_LEG_OFF = {-0.018518F, -0.476051F, -0.034706F};

    // Rest A-pose roll angle (52.18 deg outward from -Y) -> fold ~38 deg inward for relaxed standing arms
    private static final float ARM_RELAX_FOLD_DEG = 38.0F;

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
        if (!ArisFlightController.hasAnyArmor(player)) return;
        ArisClientState.PlayerVisualState st = ArisClientState.get(player.getId());
        boolean flying = st.flying() || (player.getAbilities().flying && ArisFlightController.computeMaxFlightTicks(player) > 0);
        float time = (player.tickCount + partialTick) * 0.05F;
        float speedBoost = computeSpeedBoost(player, flying);
        float crouchY = player.isCrouching() ? -0.14F : 0.0F;
        float crouchPitch = player.isCrouching() ? 18.0F : 0.0F;

        ArisMeshLibrary lib = ArisMeshLibrary.INSTANCE;

        // 1. HELMET SLOT: Halo + Twin Cyber Ears floating above & behind Steve's head (tracks head look!)
        if (ArisFlightController.hasHead(player)) {
            poseStack.pushPose();
            poseStack.translate(0.0F, 1.40625F + crouchY, 0.0F);
            poseStack.mulPose(Axis.YP.rotationDegrees(-headYawDeg));
            poseStack.mulPose(Axis.XP.rotationDegrees(headPitchDeg));

            // Halo
            poseStack.pushPose();
            float haloBob = 0.025F * Mth.sin(time * 3.4F);
            poseStack.translate(0.0F, 0.71F + haloBob, -0.34F);
            poseStack.mulPose(Axis.XP.rotationDegrees(-12.0F));
            poseStack.mulPose(Axis.YP.rotationDegrees((time * 18.0F) % 360.0F));
            poseStack.scale(1.05F, 1.05F, 1.05F);
            lib.get("gear_parts/gear_halo").render(poseStack, buffers, packedLight);
            poseStack.popPose();

            // Left & Right cyber ears
            float earBob = 0.018F * Mth.sin(time * 4.2F + 0.6F);
            poseStack.pushPose();
            poseStack.translate(0.36F, 0.42F + earBob, -0.32F);
            poseStack.mulPose(Axis.YP.rotationDegrees(10.0F));
            poseStack.mulPose(Axis.XP.rotationDegrees(-12.0F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(-8.0F));
            lib.get("gear_parts/gear_headset_l").render(poseStack, buffers, packedLight);
            poseStack.popPose();

            poseStack.pushPose();
            poseStack.translate(-0.36F, 0.42F + earBob, -0.32F);
            poseStack.mulPose(Axis.YP.rotationDegrees(-10.0F));
            poseStack.mulPose(Axis.XP.rotationDegrees(-12.0F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(8.0F));
            lib.get("gear_parts/gear_headset_r").render(poseStack, buffers, packedLight);
            poseStack.popPose();

            poseStack.popPose();
        }

        // 2. CHESTPLATE SLOT: Backpack Core + Dual Wings + Dual Rail-Cannons + Missile Pods
        //    Blue-white plumes shoot outward & backward strictly along the left & right wing axes!
        if (ArisFlightController.hasChest(player)) {
            poseStack.pushPose();
            float backBob = 0.020F * Mth.sin(time * 2.8F);
            poseStack.translate(0.0F, 1.24F + crouchY + backBob, -0.24F);
            if (crouchPitch > 0.0F) {
                poseStack.mulPose(Axis.XP.rotationDegrees(crouchPitch));
            }
            renderBackpackAssembly(lib, poseStack, buffers, packedLight, time, flying, speedBoost);
            poseStack.popPose();
        }

        // 3. LEGGINGS SLOT: Pure Waist Wing Stabilizers + EXACTLY TWO blue-white flames fanning outward along both waist wings!
        if (ArisFlightController.hasLegs(player)) {
            poseStack.pushPose();
            float waistBob = 0.016F * Mth.sin(time * 3.6F + 1.2F);
            poseStack.translate(0.0F, 0.78F + crouchY + waistBob, -0.43F);
            poseStack.mulPose(Axis.XP.rotationDegrees(6.0F + crouchPitch * 0.5F));
            poseStack.scale(1.08F, 1.08F, 1.08F);
            lib.get("gear_parts/gear_waist_wings").render(poseStack, buffers, packedLight);

            if (flying) {
                renderWaistWingPlumes(poseStack, buffers, time, speedBoost);
            }
            poseStack.popPose();
        }

        // 4. BOOTS SLOT: Optional pure vernier jet thruster pods behind Steve's heels.
        //    POSITIVE X-pitch (+12 idle / +20 flying) tilts cyan exhaust nozzle cleanly BACK & DOWN away from Steve's feet!
        if (ArisFlightController.hasFeet(player) && st.steveBootsVisible()) {
            float bootBob = 0.022F * Mth.sin(time * 5.0F + 3.1F);
            for (int side : new int[]{1, -1}) {
                poseStack.pushPose();
                poseStack.translate(0.24F * side, 0.28F + bootBob, -0.34F);
                poseStack.mulPose(Axis.YP.rotationDegrees(10.0F * side));
                // Positive XP rotates local (0, -1, 0) nozzle BACKWARD (-Z) away from Steve's heels!
                poseStack.mulPose(Axis.XP.rotationDegrees(flying ? 20.0F : 10.0F));
                poseStack.mulPose(Axis.ZP.rotationDegrees(6.0F * side));
                poseStack.scale(1.15F, 1.15F, 1.15F);
                lib.get(side > 0 ? "gear_parts/gear_thruster_pod_l" : "gear_parts/gear_thruster_pod_r")
                        .render(poseStack, buffers, packedLight);

                if (flying) {
                    // Exact measured cyan nozzle at (0.016*side, -0.144, -0.057), shooting strictly along pod exhaust axis (-Y, -Z, slightly outward ±X)!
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

    /**
     * Renders full high-poly Q-version Aris articulated OBJ character with self-illuminated anime cel-shading + ink outline,
     * zero-gap fitted armor, handheld item, and exact vector-aligned blue-white thruster plumes.
     */
    public static void renderArisFittedAvatar(
            AbstractClientPlayer player,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int packedLight,
            float partialTick
    ) {
        ArisMeshLibrary lib = ArisMeshLibrary.INSTANCE;
        ArisClientState.PlayerVisualState st = ArisClientState.get(player.getId());
        boolean flying = st.flying() || (player.getAbilities().flying && ArisFlightController.computeMaxFlightTicks(player) > 0);
        boolean hasHead = ArisFlightController.hasHead(player);
        boolean hasChest = ArisFlightController.hasChest(player);
        boolean hasLegs = ArisFlightController.hasLegs(player);
        boolean hasFeet = ArisFlightController.hasFeet(player);

        float time = (player.tickCount + partialTick) * 0.05F;
        float speedBoost = computeSpeedBoost(player, flying);

        float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, player.yHeadRotO, player.yHeadRot);
        float netHeadYaw = Mth.clamp(Mth.wrapDegrees(headYaw - bodyYaw), -65.0F, 65.0F);
        float headPitch = Mth.clamp(Mth.lerp(partialTick, player.xRotO, player.getXRot()), -55.0F, 55.0F);

        float walkSpeed = player.walkAnimation.speed(partialTick);
        float walkPos = player.walkAnimation.position(partialTick);
        float legSwing = flying ? 0.0F : Mth.cos(walkPos * 0.6662F) * 34.0F * walkSpeed;
        float armSwing = flying ? 0.0F : Mth.cos(walkPos * 0.6662F + (float) Math.PI) * 28.0F * walkSpeed;
        float attackProgress = player.getAttackAnim(partialTick);
        float attackSwing = attackProgress > 0.0F ? Mth.sin(attackProgress * (float) Math.PI) * 65.0F : 0.0F;

        boolean holdingRailgunMain = player.getMainHandItem().getItem() instanceof ArisRailgunItem;
        boolean holdingRailgunOff = player.getOffhandItem().getItem() instanceof ArisRailgunItem;
        boolean rightMain = player.getMainArm() == HumanoidArm.RIGHT;
        boolean aimRight = (rightMain && holdingRailgunMain) || (!rightMain && holdingRailgunOff);
        boolean aimLeft = (!rightMain && holdingRailgunMain) || (rightMain && holdingRailgunOff);

        poseStack.pushPose();
        // Align +Z forward, +Y up, +X left to player's bodyYaw
        poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));

        // Gentle hover bob & sleek forward lean while flying
        if (flying) {
            float hoverY = 0.06F + 0.035F * Mth.sin(time * 3.4F);
            poseStack.translate(0.0F, hoverY, 0.0F);
            poseStack.mulPose(Axis.XP.rotationDegrees(10.0F + 14.0F * speedBoost));
        } else if (player.isCrouching()) {
            poseStack.translate(0.0F, -0.08F, 0.0F);
        }

        // ---------------- LEGS (Left & Right) ----------------
        for (int side : new int[]{1, -1}) {
            boolean isLeft = side > 0;
            float[] lp = isLeft ? LEG_L_PIVOT : LEG_R_PIVOT;
            poseStack.pushPose();
            poseStack.translate(lp[0], lp[1], lp[2]);
            float pitchDeg = flying
                    ? (isLeft ? 10.0F : 22.0F)
                    : (isLeft ? legSwing : -legSwing);
            poseStack.mulPose(Axis.XP.rotationDegrees(pitchDeg));

            lib.get(isLeft ? "character/aris_leg_l" : "character/aris_leg_r").render(poseStack, buffers, packedLight, true);

            if (hasLegs) {
                float[] ko = isLeft ? KNEE_L_LEG_OFF : KNEE_R_LEG_OFF;
                poseStack.pushPose();
                poseStack.translate(ko[0], ko[1], ko[2]);
                lib.get(isLeft ? "gear_parts/gear_knee_thruster_l" : "gear_parts/gear_knee_thruster_r")
                        .render(poseStack, buffers, packedLight, false);
                poseStack.popPose();
            }

            if (hasFeet) {
                float[] bo = isLeft ? BOOT_L_LEG_OFF : BOOT_R_LEG_OFF;
                poseStack.pushPose();
                poseStack.translate(bo[0], bo[1], bo[2]);
                lib.get(isLeft ? "gear_parts/gear_boot_l" : "gear_parts/gear_boot_r")
                        .render(poseStack, buffers, packedLight, false);
                if (flying) {
                    // Boot heel thruster port shooting cleanly BACKWARD & DOWNWARD + slightly outward!
                    ArisThrusterPlumeRenderer.renderPlumeAlongDir(
                            poseStack, buffers,
                            0.018F * side, -0.082F, -0.135F,
                            0.18F * side, -0.78F, -0.60F,
                            0.042F, 0.46F, time, isLeft ? 5.0F : 5.9F, speedBoost
                    );
                }
                poseStack.popPose();
            }
            poseStack.popPose();
        }

        // ---------------- TORSO + FITTED BACKPACK/WAIST + HEAD + ARMS ----------------
        poseStack.pushPose();
        poseStack.translate(TORSO_PIVOT[0], TORSO_PIVOT[1], TORSO_PIVOT[2]);
        if (player.isCrouching() && !flying) {
            poseStack.mulPose(Axis.XP.rotationDegrees(16.0F));
        }
        lib.get("character/aris_torso").render(poseStack, buffers, packedLight, true);

        // Fitted Chestplate: chest plates + backpack core + wings + cannons + missile pods
        if (hasChest) {
            poseStack.pushPose();
            poseStack.translate(CHEST_PLATE_OFF[0], CHEST_PLATE_OFF[1], CHEST_PLATE_OFF[2]);
            lib.get("gear_parts/gear_chest_plate").render(poseStack, buffers, packedLight, false);
            poseStack.popPose();

            poseStack.pushPose();
            poseStack.translate(BACKPACK_TORSO_OFF[0], BACKPACK_TORSO_OFF[1], BACKPACK_TORSO_OFF[2]);
            renderBackpackAssembly(lib, poseStack, buffers, packedLight, time, flying, speedBoost);
            poseStack.popPose();
        }

        // Fitted Leggings waist wing stabilizers + EXACTLY TWO waist-wing flames fanning outward to both sides!
        if (hasLegs) {
            poseStack.pushPose();
            poseStack.translate(WAIST_WINGS_OFF[0], WAIST_WINGS_OFF[1], WAIST_WINGS_OFF[2]);
            lib.get("gear_parts/gear_waist_wings").render(poseStack, buffers, packedLight, false);
            if (flying) {
                renderWaistWingPlumes(poseStack, buffers, time, speedBoost);
            }
            poseStack.popPose();
        }

        // ---------------- HEAD + TWIN TAILS + FITTED HELMET ----------------
        poseStack.pushPose();
        poseStack.translate(HEAD_OFF[0], HEAD_OFF[1], HEAD_OFF[2]);
        poseStack.mulPose(Axis.YP.rotationDegrees(-netHeadYaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(headPitch));
        lib.get("character/aris_head").render(poseStack, buffers, packedLight, true);

        // Twin tails with wind / flight sway
        float tailPitch = (flying ? 20.0F + 22.0F * speedBoost : 6.0F * walkSpeed) + 3.5F * Mth.sin(time * 3.1F);
        float tailSway = 3.0F * Mth.cos(time * 2.5F);

        poseStack.pushPose();
        poseStack.translate(TAIL_L_OFF[0], TAIL_L_OFF[1], TAIL_L_OFF[2]);
        poseStack.mulPose(Axis.XP.rotationDegrees(tailPitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees(tailSway));
        lib.get("character/aris_hair_tail_l").render(poseStack, buffers, packedLight, true);
        poseStack.popPose();

        poseStack.pushPose();
        poseStack.translate(TAIL_R_OFF[0], TAIL_R_OFF[1], TAIL_R_OFF[2]);
        poseStack.mulPose(Axis.XP.rotationDegrees(tailPitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees(-tailSway));
        lib.get("character/aris_hair_tail_r").render(poseStack, buffers, packedLight, true);
        poseStack.popPose();

        // Fitted Helmet (Halo + Cyber Ears)
        if (hasHead) {
            poseStack.pushPose();
            poseStack.translate(HALO_HEAD_OFF[0], HALO_HEAD_OFF[1] + 0.015F * Mth.sin(time * 3.5F), HALO_HEAD_OFF[2]);
            poseStack.mulPose(Axis.YP.rotationDegrees(6.0F * Mth.sin(time * 1.4F)));
            lib.get("gear_parts/gear_halo").render(poseStack, buffers, packedLight, false);
            poseStack.popPose();

            poseStack.pushPose();
            poseStack.translate(HEADSET_L_OFF[0], HEADSET_L_OFF[1], HEADSET_L_OFF[2]);
            lib.get("gear_parts/gear_headset_l").render(poseStack, buffers, packedLight, false);
            poseStack.popPose();

            poseStack.pushPose();
            poseStack.translate(HEADSET_R_OFF[0], HEADSET_R_OFF[1], HEADSET_R_OFF[2]);
            lib.get("gear_parts/gear_headset_r").render(poseStack, buffers, packedLight, false);
            poseStack.popPose();
        }
        poseStack.popPose(); // end head

        // ---------------- ARMS (Left & Right) + FITTED ARM BRACERS + HELD ITEMS ----------------
        renderArisArm(lib, player, poseStack, buffers, packedLight, true, hasChest, aimLeft,
                flying, armSwing, rightMain ? 0.0F : attackSwing, netHeadYaw, headPitch,
                rightMain ? player.getOffhandItem() : player.getMainHandItem());

        renderArisArm(lib, player, poseStack, buffers, packedLight, false, hasChest, aimRight,
                flying, -armSwing, rightMain ? attackSwing : 0.0F, netHeadYaw, headPitch,
                rightMain ? player.getMainHandItem() : player.getOffhandItem());

        poseStack.popPose(); // end torso
        poseStack.popPose(); // end root
    }

    private static void renderArisArm(
            ArisMeshLibrary lib,
            AbstractClientPlayer player,
            PoseStack poseStack,
            MultiBufferSource buffers,
            int packedLight,
            boolean isLeft,
            boolean hasChest,
            boolean aimingRailgun,
            boolean flying,
            float walkSwingDeg,
            float attackSwingDeg,
            float netHeadYaw,
            float headPitch,
            ItemStack heldStack
    ) {
        float[] off = isLeft ? ARM_L_OFF : ARM_R_OFF;
        float sign = isLeft ? 1.0F : -1.0F;

        poseStack.pushPose();
        poseStack.translate(off[0], off[1], off[2]);

        float foldRoll = aimingRailgun ? 48.0F : (flying ? 26.0F : ARM_RELAX_FOLD_DEG);
        float pitchDeg;
        float yawDeg = 0.0F;
        if (aimingRailgun) {
            pitchDeg = -84.0F + headPitch * 0.75F;
            yawDeg = -netHeadYaw * 0.45F;
        } else {
            pitchDeg = (flying ? 12.0F : walkSwingDeg) - attackSwingDeg;
        }

        poseStack.mulPose(Axis.YP.rotationDegrees(yawDeg));
        poseStack.mulPose(Axis.XP.rotationDegrees(pitchDeg));
        poseStack.mulPose(Axis.ZP.rotationDegrees(-sign * foldRoll));

        lib.get(isLeft ? "character/aris_arm_l" : "character/aris_arm_r").render(poseStack, buffers, packedLight, true);
        if (hasChest) {
            lib.get(isLeft ? "gear_parts/gear_arm_bracer_l" : "gear_parts/gear_arm_bracer_r")
                    .render(poseStack, buffers, packedLight, false);
        }

        if (!heldStack.isEmpty()) {
            poseStack.pushPose();
            poseStack.translate(0.31F * sign, -0.24F, 0.015F);
            poseStack.mulPose(Axis.ZP.rotationDegrees(sign * 50.0F));
            poseStack.mulPose(Axis.XP.rotationDegrees(84.0F));
            if (heldStack.getItem() instanceof ArisRailgunItem) {
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
                poseStack.scale(0.88F, 0.88F, 0.88F);
            } else {
                poseStack.mulPose(Axis.XP.rotationDegrees(-90.0F));
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
                poseStack.scale(0.75F, 0.75F, 0.75F);
            }
            Minecraft.getInstance().getItemRenderer().renderStatic(
                    player,
                    heldStack,
                    isLeft ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                    isLeft,
                    poseStack,
                    buffers,
                    player.level(),
                    packedLight,
                    OverlayTexture.NO_OVERLAY,
                    player.getId()
            );
            poseStack.popPose();
        }

        poseStack.popPose();
    }

    /**
     * Leggings slot flames: STRICTLY TWO plumes following the left & right waist wing blades outward to both sides!
     * Exact measured left waist-wing axis: (+0.42, -0.50, -0.76).
     */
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

    /**
     * Backpack assembly: flames ONLY on Left & Right Wings (no awkward center backpack jet),
     * sweeping outward to both sides, downward, and backward strictly along the measured wing blade axes!
     * Exact measured left wing blade axis: (+0.73, -0.44, -0.52).
     */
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

        // Left & Right Wings + outward-sweeping wing thruster plumes!
        for (int side : new int[]{1, -1}) {
            float[] wo = side > 0 ? WING_L_BACK_OFF : WING_R_BACK_OFF;
            poseStack.pushPose();
            poseStack.translate(wo[0], wo[1], wo[2]);
            poseStack.mulPose(Axis.YP.rotationDegrees(-side * wingFlap));
            poseStack.mulPose(Axis.ZP.rotationDegrees(side * wingLift));
            lib.get(side > 0 ? "gear_parts/gear_wing_l" : "gear_parts/gear_wing_r")
                    .render(poseStack, buffers, packedLight, false);

            if (flying) {
                // Primary wing turbine nozzle -> sweeps outward to side, backward & downward!
                ArisThrusterPlumeRenderer.renderPlumeAlongDir(
                        poseStack, buffers,
                        0.34F * side, -0.09F, -0.32F,
                        0.58F * side, -0.44F, -0.68F,
                        0.062F, 0.86F, time, side > 0 ? 0.9F : 1.7F, speedBoost
                );
                // Secondary outer wing blade thruster -> parallel outward sweep along wing tips!
                ArisThrusterPlumeRenderer.renderPlumeAlongDir(
                        poseStack, buffers,
                        0.56F * side, -0.19F, -0.44F,
                        0.70F * side, -0.42F, -0.58F,
                        0.042F, 0.62F, time, side > 0 ? 2.4F : 3.1F, speedBoost
                );
            }
            poseStack.popPose();
        }

        // Left & Right Rail-Cannons
        for (int side : new int[]{1, -1}) {
            float[] co = side > 0 ? CANNON_L_BACK_OFF : CANNON_R_BACK_OFF;
            poseStack.pushPose();
            poseStack.translate(co[0], co[1], co[2]);
            poseStack.mulPose(Axis.XP.rotationDegrees(cannonSway));
            lib.get(side > 0 ? "gear_parts/gear_cannon_l" : "gear_parts/gear_cannon_r")
                    .render(poseStack, buffers, packedLight, false);
            poseStack.popPose();
        }

        // Left & Right Missile Pods
        for (int side : new int[]{1, -1}) {
            float[] mo = side > 0 ? MISSILE_L_BACK_OFF : MISSILE_R_BACK_OFF;
            poseStack.pushPose();
            poseStack.translate(mo[0], mo[1], mo[2]);
            lib.get(side > 0 ? "gear_parts/gear_missilepod_l" : "gear_parts/gear_missilepod_r")
                    .render(poseStack, buffers, packedLight, false);
            poseStack.popPose();
        }
    }

    private static float computeSpeedBoost(AbstractClientPlayer player, boolean flying) {
        if (!flying) return 0.0F;
        Vec3 v = player.getDeltaMovement();
        float speed = (float) Math.sqrt(v.x * v.x + v.y * v.y + v.z * v.z);
        return Mth.clamp(speed * 1.4F, 0.0F, 1.0F);
    }
}
