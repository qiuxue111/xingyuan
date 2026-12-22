package com.arisgear.client;

import com.arisgear.combat.ArisSupernovaCombat;
import com.arisgear.item.ArisSupernovaRailgunItem;
import com.arisgear.network.ArisSupernovaActionPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import com.arisgear.network.ArisNetworking;
import org.lwjgl.glfw.GLFW;

/**
 * Client-side input & weapon-tip coordinate controller for 3-Tier Sword of Light: Supernova:
 * - Drives Tier 1 instant RMB, Tier 2/3 RMB hold-charge (full movement, zero vanilla startUsingItem slowdown!),
 *   and Tier 3 Mouse Side Button 5 Ultimate 『光！啊！』 hold-charge (full movement!).
 * - Suppresses new shots/charges while the player is locked inside the invincible Blue Laser Barrier during firing.
 * - Computes the exact live 3D weapon barrel tip coordinate so every beam erupts strictly from the held cannon tip!
 */
public final class ArisSupernovaClientActions {
    private static boolean rmbWasDown = false;
    private static boolean ultWasDown = false;

    private ArisSupernovaClientActions() {
    }

    public static void resetInputEdges() {
        rmbWasDown = false;
        ultWasDown = false;
    }

    public static boolean isKeyHeld(Minecraft mc, KeyMapping key) {
        if (mc.screen != null) {
            return false;
        }
        InputConstants.Key bound = key.getKey();
        if (bound.getValue() == InputConstants.UNKNOWN.getValue()) {
            return false;
        }
        long win = mc.getWindow().getWindow();
        if (bound.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(win, bound.getValue()) == GLFW.GLFW_PRESS;
        }
        return GLFW.glfwGetKey(win, bound.getValue()) == GLFW.GLFW_PRESS;
    }

    public static InteractionHand findSupernovaHand(LocalPlayer player) {
        if (player == null) {
            return null;
        }
        if (player.getMainHandItem().getItem() instanceof ArisSupernovaRailgunItem) {
            return InteractionHand.MAIN_HAND;
        }
        if (player.getOffhandItem().getItem() instanceof ArisSupernovaRailgunItem) {
            return InteractionHand.OFF_HAND;
        }
        return null;
    }

    /**
     * Returns the exact live 3D weapon barrel tip world coordinate:
     * - 3rd-person (Vanilla & YSM): exact captured matrix-transformed barrel tip!
     * - 1st-person: cleanly placed at the right-shoulder barrel tip well clear of center crosshair!
     */
    public static Vec3 computeExactWeaponMuzzle(InteractionHand hand) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return null;
        }
        boolean firstPerson = mc.options.getCameraType().isFirstPerson()
                && !ArisUltimateCameraController.isCameraDetached();
        if (firstPerson) {
            return com.arisgear.client.renderer.ArisSupernovaMuzzleRenderer.computeLiveFirstPersonMuzzleWorld(
                    mc, mc.getFrameTime()
            );
        } else {
            Vec3 captured = ArisSupernovaClientState.getRecentThirdPersonMuzzle(player.getId());
            if (captured != null) {
                return captured;
            }
        }

        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
        if (right.lengthSqr() < 1e-4) {
            right = new Vec3(1.0, 0.0, 0.0);
        } else {
            right = right.normalize();
        }
        Vec3 up = right.cross(look).normalize();

        HumanoidArm arm = (hand == InteractionHand.MAIN_HAND) ? player.getMainArm() : player.getMainArm().getOpposite();
        double sideSign = (arm == HumanoidArm.RIGHT) ? 1.0 : -1.0;

        if (firstPerson) {
            // Aligned with firstperson_righthand hand-carried 3D barrel tip: low right-side & forward!
            return eye.add(look.scale(1.48)).add(right.scale(0.72 * sideSign)).add(up.scale(-0.52));
        }
        return eye.add(look.scale(1.85)).add(right.scale(0.48 * sideSign)).add(up.scale(-0.58));
    }

    public static void sendShot(byte action, InteractionHand hand) {
        Vec3 muzzle = computeExactWeaponMuzzle(hand);
        ArisNetworking.sendToServer(ArisSupernovaActionPayload.of(action, hand, muzzle));
        int tier = (action == ArisSupernovaActionPayload.ACTION_ULT_RELEASE) ? 3
                : (action == ArisSupernovaActionPayload.ACTION_CHARGED_SHOT ? 2 : 1);
        ArisSupernovaClientState.markLocalFired(tier);
    }

    public static void tickWeaponControls(Minecraft mc, KeyMapping ultKey) {
        ArisSupernovaClientState.tickSyncedStates();

        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            ArisSupernovaClientState.clearT2Charge();
            ArisSupernovaClientState.clearUltCharge();
            resetInputEdges();
            return;
        }

        // While locked in firing release + invincible blue barrier: pin velocity client-side without clearing onGround()!
        boolean barrierLocked = ArisSupernovaClientState.isBarrierActive(player.getId());
        if (barrierLocked) {
            if (player.getAbilities().flying) {
                player.setDeltaMovement(Vec3.ZERO);
            } else {
                Vec3 vel = player.getDeltaMovement();
                player.setDeltaMovement(0.0, Math.min(0.0, vel.y), 0.0);
            }
            player.setSprinting(false);
            if (ArisSupernovaClientState.isT2Charging()) {
                ArisSupernovaClientState.clearT2Charge();
                ArisNetworking.sendToServer(ArisSupernovaActionPayload.of(
                        ArisSupernovaActionPayload.ACTION_T2_CANCEL, InteractionHand.MAIN_HAND, null));
            }
            if (ArisSupernovaClientState.isUltCharging()) {
                ArisSupernovaClientState.clearUltCharge();
                ArisNetworking.sendToServer(ArisSupernovaActionPayload.of(
                        ArisSupernovaActionPayload.ACTION_ULT_CANCEL, InteractionHand.MAIN_HAND, null));
            }
            rmbWasDown = isKeyHeld(mc, mc.options.keyUse);
            ultWasDown = isKeyHeld(mc, ultKey);
            return;
        }

        InteractionHand gunHand = findSupernovaHand(player);
        ItemStack gunStack = (gunHand != null) ? player.getItemInHand(gunHand) : ItemStack.EMPTY;
        ArisSupernovaRailgunItem gunItem = (gunStack.getItem() instanceof ArisSupernovaRailgunItem item) ? item : null;
        int tier = (gunItem != null) ? gunItem.getWeaponTier() : 0;

        boolean rmbDown = (gunItem != null) && isKeyHeld(mc, mc.options.keyUse);
        int mainTier = (player.getMainHandItem().getItem() instanceof ArisSupernovaRailgunItem mItem)
                ? mItem.getWeaponTier() : 0;
        boolean holdingUltTierMain = mainTier >= 2;
        boolean ultDown = holdingUltTierMain && isKeyHeld(mc, ultKey);

        // ---------------------------------------------------------------------
        // 1. Tier 2 / Tier 3 Mouse Side Button 5 Ultimate 『光！啊！』 Hold-Charge (999999% Charge Gated!)
        // ---------------------------------------------------------------------
        if (ultDown) {
            boolean ultReady = ArisSupernovaClientState.isUltimateReady(player.getId(), mainTier);
            if (!ultReady && !ArisSupernovaClientState.isUltCharging()) {
                if (!ultWasDown) {
                    ArisSupernovaClientState.markUltDenied();
                    // 1.20.1: note-block sound events are registry Holders rather than raw SoundEvent constants.
                    player.playSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.65F, 0.72F);
                    ArisSupernovaClientState.UltChargeReading rd =
                            ArisSupernovaClientState.sampleUltCharge(player.getId(), mainTier, 0.0F);
                    if (rd.activeFiring()) {
                        player.displayClientMessage(
                                net.minecraft.network.chat.Component.translatable("message.aris_gear.ult_firing"), true);
                    } else {
                        player.displayClientMessage(
                                net.minecraft.network.chat.Component.translatable(
                                        "message.aris_gear.ult_recharging",
                                        rd.displayPercent()
                                ), true);
                    }
                }
            } else {
                // Cancel any in-progress RMB charge cleanly when player initiates Ultimate!
                if (ArisSupernovaClientState.isT2Charging()) {
                    ArisSupernovaClientState.clearT2Charge();
                    ArisNetworking.sendToServer(ArisSupernovaActionPayload.of(
                            ArisSupernovaActionPayload.ACTION_T2_CANCEL, InteractionHand.MAIN_HAND, null));
                }
                if (!ArisSupernovaClientState.isUltCharging()) {
                    if (!ultWasDown) {
                        ArisSupernovaClientState.startUltCharge();
                        ArisNetworking.sendToServer(ArisSupernovaActionPayload.of(
                                ArisSupernovaActionPayload.ACTION_ULT_START, InteractionHand.MAIN_HAND, null));
                        player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.72F, 1.45F);
                    }
                } else {
                    int ticks = ArisSupernovaClientState.tickUltCharge();
                    if (ticks == ArisSupernovaCombat.TIER3_ULT_CHARGE_TICKS) {
                        player.playSound(SoundEvents.BEACON_ACTIVATE, 0.98F, 1.85F);
                        player.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.90F, 1.95F);
                    } else if (ticks < ArisSupernovaCombat.TIER3_ULT_CHARGE_TICKS && ticks % 4 == 0) {
                        float pitch = 1.15F + (ticks / (float) ArisSupernovaCombat.TIER3_ULT_CHARGE_TICKS) * 0.80F;
                        player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.42F, pitch);
                    }
                }
            }
        } else if (ArisSupernovaClientState.isUltCharging()) {
            int held = ArisSupernovaClientState.finishUltCharge();
            if (holdingUltTierMain
                    && ArisSupernovaClientState.isUltimateReady(player.getId(), mainTier)
                    && held >= ArisSupernovaCombat.TIER3_ULT_CHARGE_TICKS) {
                sendShot(ArisSupernovaActionPayload.ACTION_ULT_RELEASE, InteractionHand.MAIN_HAND);
            } else {
                ArisNetworking.sendToServer(ArisSupernovaActionPayload.of(
                        ArisSupernovaActionPayload.ACTION_ULT_CANCEL, InteractionHand.MAIN_HAND, null));
            }
        }

        // ---------------------------------------------------------------------
        // 2. Tier 1/2/3 RMB Tap & Hold-Charge (All 3 tiers support Normal + Charged Super Laser!)
        // ---------------------------------------------------------------------
        if (!ArisSupernovaClientState.isUltCharging()) {
            if (rmbDown && gunItem != null && gunHand != null) {
                // Tier 1, Tier 2 & Tier 3: Hold RMB to charge Super Laser; quick release fires rapid laser!
                if (!ArisSupernovaClientState.isT2Charging()) {
                    if (!rmbWasDown && !player.getCooldowns().isOnCooldown(gunItem)) {
                        ArisSupernovaClientState.startT2Charge(gunHand);
                        ArisNetworking.sendToServer(ArisSupernovaActionPayload.of(
                                ArisSupernovaActionPayload.ACTION_T2_START, gunHand, null));
                        player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.55F, 1.38F);
                    }
                } else {
                    int ticks = ArisSupernovaClientState.tickT2Charge();
                    if (ticks == ArisSupernovaCombat.TIER2_CHARGE_TICKS) {
                        player.playSound(SoundEvents.BEACON_ACTIVATE, 0.80F, 1.70F);
                        player.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.65F, 1.75F);
                    } else if (ticks < ArisSupernovaCombat.TIER2_CHARGE_TICKS && ticks % 4 == 0) {
                        float pitch = 1.25F + (ticks / (float) ArisSupernovaCombat.TIER2_CHARGE_TICKS) * 0.55F;
                        player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.34F, pitch);
                    }
                }
            } else if (ArisSupernovaClientState.isT2Charging()) {
                InteractionHand chargeHand = ArisSupernovaClientState.getT2ChargeHand();
                int held = ArisSupernovaClientState.finishT2Charge();
                boolean stillHolding = player.getItemInHand(chargeHand).getItem() instanceof ArisSupernovaRailgunItem item
                        && item.getWeaponTier() >= 1;
                if (stillHolding && !rmbDown && mc.screen == null) {
                    byte act = (held >= ArisSupernovaCombat.TIER2_CHARGE_TICKS)
                            ? ArisSupernovaActionPayload.ACTION_CHARGED_SHOT
                            : ArisSupernovaActionPayload.ACTION_NORMAL_SHOT;
                    sendShot(act, chargeHand);
                } else {
                    ArisNetworking.sendToServer(ArisSupernovaActionPayload.of(
                            ArisSupernovaActionPayload.ACTION_T2_CANCEL, chargeHand, null));
                }
            }
        }

        rmbWasDown = rmbDown;
        ultWasDown = ultDown;
    }
}
