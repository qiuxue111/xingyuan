package com.mikutwinblades.client.renderer;

import com.mikutwinblades.client.music.MikuMusicEngine;
import com.mikutwinblades.item.MikuTwinBladesItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Renders dropped Miku Twin Blades (all 3 stages, Tang-Dao & Pure-Cuboid Blockbench Leek) as physical
 * full-scale 3D grounded objects embedded ~30% ("三分") cleanly into the ground right on the shadow center:
 * - Tang-Dao form: Crossed twin 3D short Tang-Daos plunged blade-tip-down 30% into the earth!
 * - Pure-Cuboid Leek form: Crossed twin 3D Blockbench Y-forked Leeks planted root-down 30% into the earth!
 */
public final class MikuGroundedDropRenderer {
    private static final class DropMotionState {
        float yawDeg;
        boolean yawLocked;
        boolean wasGrounded;
        float landAge;
    }

    private static final Map<Integer, DropMotionState> DROP_STATES = new LinkedHashMap<>(64, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, DropMotionState> eldest) {
            return size() > 128;
        }
    };

    private MikuGroundedDropRenderer() {
    }

    public static boolean tryRender(
            ItemRenderer itemRenderer, ItemEntity entity, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        ItemStack stack = entity.getItem();
        if (stack.isEmpty() || !(stack.getItem() instanceof MikuTwinBladesItem bladeItem)) {
            return false;
        }

        float age = entity.getAge() + partialTicks;
        DropMotionState st = DROP_STATES.computeIfAbsent(entity.getId(), id -> {
            DropMotionState s = new DropMotionState();
            s.yawDeg = (float) ((Math.abs(entity.getUUID().getLeastSignificantBits()) % 3600L) * 0.1);
            s.landAge = -100.0F;
            return s;
        });

        Vec3 vel = entity.getDeltaMovement();
        double hSpdSq = vel.x * vel.x + vel.z * vel.z;
        if ((!entity.onGround() || !st.yawLocked) && hSpdSq > 1.0E-4) {
            st.yawDeg = (float) Math.toDegrees(Math.atan2(vel.x, vel.z));
            st.yawLocked = true;
        }

        boolean grounded = entity.onGround();
        boolean inWater = entity.isInWater();
        if (grounded && !st.wasGrounded) {
            st.landAge = age;
        }
        st.wasGrounded = grounded;

        boolean isLeek = MikuTwinBladesItem.getWeaponForm(stack) == MikuTwinBladesItem.FORM_TWIN_LEEKS;
        int tier = bladeItem.getTier();
        float tierGain = (tier >= 3) ? 1.24F : ((tier >= 2) ? 1.12F : 1.0F);
        float glowBoost = tierGain + MikuMusicEngine.getLivePulse() * 0.40F;

        // 1.20.1's ItemEntityRenderer passes the ItemEntity id as the model seed (getSeedForItemStack was added in 1.20.2).
        int seed = entity.getId();
        BakedModel model = itemRenderer.getModel(stack, entity.level(), null, seed);

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(st.yawDeg));

        if (!grounded && !inWater) {
            poseStack.translate(0.0F, 0.36F, 0.0F);
            poseStack.mulPose(Axis.XP.rotationDegrees(age * 26.0F));
            renderSingle(itemRenderer, stack, model, poseStack, buffer, packedLight, isLeek, glowBoost,
                    -0.06F, 0.0F, 0.0F, 0.0F, 0.0F, -12.0F, 0.62F, 0.0F, 0.0F, 0.0F);
            renderSingle(itemRenderer, stack, model, poseStack, buffer, packedLight, isLeek, glowBoost,
                    +0.06F, 0.0F, 0.02F, 0.0F, 12.0F, +12.0F, 0.62F, 0.0F, 0.0F, 0.0F);
        } else {
            float settleT = Mth.clamp((age - st.landAge) / 3.5F, 0.0F, 1.0F);
            float settleWobble = (grounded && settleT < 1.0F)
                    ? Mth.sin(settleT * Mth.PI) * 5.0F * (1.0F - settleT)
                    : 0.0F;
            float waterBob = inWater ? Mth.sin(age * 0.14F) * 0.03F : 0.0F;
            float waterSway = inWater ? Mth.sin(age * 0.09F) * 5.0F : 0.0F;

            poseStack.translate(0.0F, waterBob, 0.0F);
            poseStack.mulPose(Axis.XP.rotationDegrees(settleWobble + waterSway));

            if (isLeek) {
                // Paired crossed 3D Blockbench pure-cuboid Miku Leeks stacked naturally on the ground!
                renderSingle(itemRenderer, stack, model, poseStack, buffer, packedLight, true, glowBoost,
                        -0.02F, 0.08F, -0.05F, 10.0F, -22.0F, 85.0F, 0.62F, 0.0F, 0.0F, 0.0F);
                renderSingle(itemRenderer, stack, model, poseStack, buffer, packedLight, true, glowBoost,
                        +0.03F, 0.19F, +0.05F, -14.0F, 26.0F, -82.0F, 0.62F, 0.0F, 0.0F, 0.0F);
            } else {
                // Crossed twin 3D short Tang-Daos plunged blade-tip-down 30% into the ground!
                // Y_centered in [-1.050..+1.012] -> Y_pierce = +0.393 -> localOffY = -0.393 (flipped 180 deg)
                renderSingle(itemRenderer, stack, model, poseStack, buffer, packedLight, false, glowBoost,
                        -0.06F, 0.0F, -0.015F, 7.0F, 12.0F, 180.0F - 18.0F, 0.65F, 0.0F, -0.393F, 0.0F);
                renderSingle(itemRenderer, stack, model, poseStack, buffer, packedLight, false, glowBoost,
                        +0.06F, 0.0F, +0.015F, -6.0F, -14.0F, 180.0F + 18.0F, 0.65F, 0.0F, -0.393F, 0.0F);
            }
        }

        poseStack.popPose();
        return true;
    }

    private static void renderSingle(
            ItemRenderer itemRenderer, ItemStack stack, BakedModel model,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            boolean isLeek, float glowBoost,
            float tx, float ty, float tz, float rx, float ry, float rz, float scale,
            float localOffX, float localOffY, float localOffZ
    ) {
        poseStack.pushPose();
        poseStack.translate(tx, ty, tz);
        if (ry != 0.0F) poseStack.mulPose(Axis.YP.rotationDegrees(ry));
        if (rx != 0.0F) poseStack.mulPose(Axis.XP.rotationDegrees(rx));
        if (rz != 0.0F) poseStack.mulPose(Axis.ZP.rotationDegrees(rz));
        poseStack.scale(scale, scale, scale);
        if (localOffX != 0.0F || localOffY != 0.0F || localOffZ != 0.0F) {
            poseStack.translate(localOffX, localOffY, localOffZ);
        }

        itemRenderer.render(
                stack, ItemDisplayContext.NONE, false,
                poseStack, buffer, packedLight, OverlayTexture.NO_OVERLAY, model
        );
        poseStack.pushPose();
        poseStack.translate(-0.5F, -0.5F, -0.5F);
        MikuBladeFlowRenderer.renderFlowOverlay(poseStack, buffer, glowBoost, isLeek);
        poseStack.popPose();

        poseStack.popPose();
    }
}
