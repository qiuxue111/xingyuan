package com.castoricescythe.client;

import com.castoricescythe.client.renderer.CastoriceRenderTypes;
import com.castoricescythe.core.CastoriceSwingState;
import com.castoricescythe.item.CastoriceScytheItem;
import com.castoricescythe.item.CastoriceThanatosScytheItem;
import com.castoricescythe.network.ButterflyStepPayload;
import com.castoricescythe.network.CastoriceLockOnPayload;
import com.castoricescythe.network.CastoriceUltPrimePayload;
import com.castoricescythe.network.ModNetworking;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Client controls for Castorice's Scythe:
 * - C key (rebindable, separate from Firefly's V key): 「冥蝶瞬步」 Butterfly Step dodge with i-frames
 * - Shift Sneak Lock-On: smooth camera tracking + rotating 3D amethyst diamond reticle
 */
public final class CastoriceClientControls {
    public static final KeyMapping KEY_BUTTERFLY_STEP = new KeyMapping(
            "key.castorice_scythe.butterfly_step",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_C,
            "key.categories.castorice_scythe"
    );

    public static final KeyMapping KEY_ULTIMATE = new KeyMapping(
            "key.castorice_scythe.ultimate",
            InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_5,
            "key.categories.castorice_scythe"
    );

    private static final double LOCK_ACQUIRE_RANGE = 64.0;
    private static final double LOCK_KEEP_RANGE = 72.0;

    private static int lockedEntityId = -1;
    private static int lastSyncedEntityId = -1;
    private static long lastFrameNanos = 0L;

    private CastoriceClientControls() {
    }

    public static LivingEntity getLockedEntity(Minecraft mc, LocalPlayer player) {
        return resolveValidTarget(mc, player, lockedEntityId, LOCK_KEEP_RANGE);
    }

    public static void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            clearLock(false);
            return;
        }
        boolean holdingScythe = player.getMainHandItem().getItem() instanceof CastoriceScytheItem;
        boolean holdingTier3 = player.getMainHandItem().getItem() instanceof CastoriceThanatosScytheItem;

        // 0. Mouse Side Button 5 Ultimate Charge (Hold -> Release to unleash Tier 3 Lost Netherland!)
        boolean ultDown = holdingTier3 && isKeyHeld(mc, KEY_ULTIMATE);
        if (ultDown) {
            if (!CastoriceClientUltState.isUltCharging()) {
                CastoriceClientUltState.startCharging();
                ModNetworking.sendToServer(new CastoriceUltPrimePayload(CastoriceUltPrimePayload.ACTION_START));
            } else {
                int ticks = CastoriceClientUltState.tickCharging();
                if (ticks == 10) {
                    player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.75F, 1.30F);
                } else if (ticks == 14) {
                    player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.95F, 1.85F);
                }
            }
        } else if (CastoriceClientUltState.isUltCharging()) {
            int held = CastoriceClientUltState.finishCharging();
            if (holdingTier3 && held >= 10) {
                CastoriceSwingState.triggerChargedCleave(player.getId(), false);
                player.swing(InteractionHand.MAIN_HAND, true);
                ModNetworking.sendToServer(new CastoriceUltPrimePayload(CastoriceUltPrimePayload.ACTION_RELEASE));
            } else {
                ModNetworking.sendToServer(new CastoriceUltPrimePayload(CastoriceUltPrimePayload.ACTION_CANCEL));
            }
        }

        if (!holdingScythe) {
            clearLock(true);
            while (KEY_BUTTERFLY_STEP.consumeClick()) {
                // Drain clicks when not holding scythe
            }
            return;
        }

        boolean sneaking = mc.options.keyShift.isDown() && mc.screen == null;
        if (!sneaking) {
            clearLock(true);
        } else {
            LivingEntity current = resolveValidTarget(mc, player, lockedEntityId, LOCK_KEEP_RANGE);
            if (current == null) {
                LivingEntity acquired = findBestLockTarget(mc, player);
                lockedEntityId = acquired != null ? acquired.getId() : -1;
            }
            syncIfChanged();
        }

        if (mc.screen == null && KEY_BUTTERFLY_STEP.consumeClick()) {
            float forward = player.input != null ? player.input.forwardImpulse : 0.0F;
            float strafe = player.input != null ? player.input.leftImpulse : 0.0F;
            ModNetworking.sendToServer(new ButterflyStepPayload(forward, strafe, sneaking));
        }
    }

    private static boolean isKeyHeld(Minecraft mc, KeyMapping key) {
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

    public static void onRenderFramePre() {
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016F : Math.min(0.05F, (now - lastFrameNanos) * 1.0E-9F);
        lastFrameNanos = now;

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.screen != null || mc.isPaused()) {
            return;
        }
        // Frame-exact delayed cut-launch VFX trigger (works identically in 1P, 3P, Vanilla, YSM, and F1!)
        CastoriceSlashAnimator.checkAndSendDelayedSwingVfx(player);

        if (lockedEntityId < 0) {
            return;
        }
        if (!(player.getMainHandItem().getItem() instanceof CastoriceScytheItem) || !mc.options.keyShift.isDown()) {
            return;
        }
        LivingEntity target = resolveValidTarget(mc, player, lockedEntityId, LOCK_KEEP_RANGE);
        if (target == null) {
            return;
        }
        Vec3 delta = target.getBoundingBox().getCenter().subtract(player.getEyePosition());
        double horiz = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        if (horiz < 1.0E-4 && Math.abs(delta.y) < 1.0E-4) {
            return;
        }
        float desiredYaw = (float) (Mth.atan2(delta.z, delta.x) * (180.0 / Math.PI)) - 90.0F;
        float desiredPitch = (float) -(Mth.atan2(delta.y, horiz) * (180.0 / Math.PI));
        float smooth = 1.0F - (float) Math.exp(-13.0 * dt);

        float curYaw = player.getYRot();
        float curPitch = player.getXRot();
        float nextYaw = curYaw + Mth.wrapDegrees(desiredYaw - curYaw) * smooth;
        float nextPitch = Mth.clamp(curPitch + (desiredPitch - curPitch) * smooth, -89.0F, 89.0F);
        player.setYRot(nextYaw);
        player.setXRot(nextPitch);
        player.yHeadRot = nextYaw;
    }

    public static void renderLockReticle(LivingEntity entity, float partialTick, PoseStack poseStack, MultiBufferSource buffer) {
        if (lockedEntityId < 0 || entity.getId() != lockedEntityId) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.getMainHandItem().getItem() instanceof CastoriceScytheItem)) {
            return;
        }

        poseStack.pushPose();
        poseStack.translate(0.0, entity.getBbHeight() * 0.55, 0.0);
        poseStack.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        float spin = (entity.tickCount + partialTick) * 3.8F;
        poseStack.mulPose(Axis.ZP.rotationDegrees(spin));

        float r = Math.max(0.55F, entity.getBbWidth() * 0.72F);
        VertexConsumer vc = buffer.getBuffer(CastoriceRenderTypes.ADDITIVE_VOID);
        Matrix4f m = poseStack.last().pose();
        float thick = 0.09F;

        for (int i = 0; i < 4; i++) {
            float a0 = (float) (Math.PI * 0.5 * i);
            float a1 = (float) (Math.PI * 0.5 * (i + 1));
            float x0 = Mth.cos(a0) * r, y0 = Mth.sin(a0) * r;
            float x1 = Mth.cos(a1) * r, y1 = Mth.sin(a1) * r;
            float ix0 = Mth.cos(a0) * (r - thick), iy0 = Mth.sin(a0) * (r - thick);
            float ix1 = Mth.cos(a1) * (r - thick), iy1 = Mth.sin(a1) * (r - thick);
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0, y0, 0).color(238, 172, 255, 225).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), ix0, iy0, 0).color(255, 245, 255, 235).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), ix1, iy1, 0).color(255, 245, 255, 235).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1, y1, 0).color(238, 172, 255, 225).endVertex();
        }
        poseStack.popPose();
    }

    private static void clearLock(boolean sync) {
        lockedEntityId = -1;
        if (sync) {
            syncIfChanged();
        } else {
            lastSyncedEntityId = -1;
        }
    }

    private static void syncIfChanged() {
        if (lockedEntityId != lastSyncedEntityId && Minecraft.getInstance().getConnection() != null) {
            lastSyncedEntityId = lockedEntityId;
            ModNetworking.sendToServer(new CastoriceLockOnPayload(lockedEntityId));
        }
    }

    private static LivingEntity resolveValidTarget(Minecraft mc, LocalPlayer player, int id, double maxRange) {
        if (id < 0 || mc.level == null) {
            return null;
        }
        Entity e = mc.level.getEntity(id);
        if (e instanceof LivingEntity living && living.isAlive() && !living.isRemoved()
                && living != player && living.distanceToSqr(player) <= maxRange * maxRange) {
            return living;
        }
        return null;
    }

    private static LivingEntity findBestLockTarget(Minecraft mc, LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        AABB search = player.getBoundingBox().inflate(LOCK_ACQUIRE_RANGE);
        List<LivingEntity> candidates = mc.level.getEntitiesOfClass(
                LivingEntity.class, search,
                e -> e != player && e.isAlive() && !e.isInvisible() && !e.isAlliedTo(player)
                        && e.distanceToSqr(player) <= LOCK_ACQUIRE_RANGE * LOCK_ACQUIRE_RANGE
        );
        LivingEntity best = null;
        double bestScore = -1.0;
        for (LivingEntity e : candidates) {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            double dist = to.length();
            if (dist < 0.2) continue;
            double dot = to.scale(1.0 / dist).dot(look);
            if (dot < 0.72) continue;
            double score = dot * 2.0 - (dist / LOCK_ACQUIRE_RANGE) * 0.45;
            if (score > bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }
}
