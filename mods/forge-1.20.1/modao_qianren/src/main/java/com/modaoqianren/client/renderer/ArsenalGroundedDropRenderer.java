package com.modaoqianren.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Renders dropped Star Rail / Thousand Blades Arsenal weapons (Modao Qianren, Firefly Sword,
 * Castorice Scythe, Cyrene Bow, Aris Railgun) as physical full-scale 3D grounded objects
 * embedded cleanly ~30% ("三分") into the ground right at the shadow center:
 * - Modao / Firefly: blade tip plunged 30% into the earth, hilt towering above!
 * - Castorice Scythe: scythe blade & head plunged DOWNWARD 30% into the earth, long shaft rising up!
 * - Cyrene Bow: standing upright with lower bow limb plunged 30% into the earth!
 * - Aris Railgun: muzzle plunged diagonally 30% into the earth!
 */
public final class ArsenalGroundedDropRenderer {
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

    private ArsenalGroundedDropRenderer() {
    }

    public static boolean tryRender(
            ItemRenderer itemRenderer, ItemEntity entity, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        ItemStack stack = entity.getItem();
        if (stack.isEmpty() || ArsenalOutlineFlowRenderer.resolveTheme(stack) == null) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null) {
            return false;
        }
        String ns = id.getNamespace();

        float age = entity.getAge() + partialTicks;
        DropMotionState st = DROP_STATES.computeIfAbsent(entity.getId(), eid -> {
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

        // 1.20.1 does not expose ItemEntityRenderer#getSeedForItemStack; derive a stable per-drop
        // seed for model overrides from the item entity id and stack count instead.
        int seed = entity.getId() * 31 + stack.getCount();
        BakedModel model = itemRenderer.getModel(stack, entity.level(), null, seed);

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(st.yawDeg));

        if (!grounded && !inWater) {
            float airScale = switch (ns) {
                case "modao_qianren" -> 0.56F;
                case "firefly_sword" -> 0.72F;
                case "castorice_scythe" -> 0.70F;
                case "cyrene_bow" -> 0.78F;
                case "aris_gear" -> 0.96F;
                default -> 0.70F;
            };
            poseStack.translate(0.0F, 0.42F, 0.0F);
            poseStack.mulPose(Axis.XP.rotationDegrees(age * 24.0F));
            poseStack.scale(airScale, airScale, airScale);
        } else {
            float settleT = Mth.clamp((age - st.landAge) / 3.5F, 0.0F, 1.0F);
            float settleWobble = (grounded && settleT < 1.0F)
                    ? Mth.sin(settleT * Mth.PI) * 5.0F * (1.0F - settleT)
                    : 0.0F;
            float waterBob = inWater ? Mth.sin(age * 0.14F) * 0.03F : 0.0F;
            float waterSway = inWater ? Mth.sin(age * 0.09F) * 5.0F : 0.0F;

            poseStack.translate(0.0F, waterBob, 0.0F);
            poseStack.mulPose(Axis.XP.rotationDegrees(settleWobble + waterSway));

            // Pivot right at the exact 30% ground-piercing point so every weapon embeds dead-center on its shadow!
            switch (ns) {
                case "modao_qianren" -> {
                    // Y_centered in [-1.635..+2.180] (L=3.815) -> 30% from tip: Y_pierce = +1.035
                    poseStack.mulPose(Axis.XP.rotationDegrees(12.0F));
                    poseStack.mulPose(Axis.ZP.rotationDegrees(187.0F));
                    poseStack.scale(0.58F, 0.58F, 0.58F);
                    poseStack.translate(0.0F, -1.035F, 0.0F);
                }
                case "firefly_sword" -> {
                    // Y_centered in [-1.254..+1.376] (L=2.630) -> 30% from tip: Y_pierce = +0.587
                    poseStack.mulPose(Axis.XP.rotationDegrees(12.0F));
                    poseStack.mulPose(Axis.ZP.rotationDegrees(174.0F));
                    poseStack.scale(0.74F, 0.74F, 0.74F);
                    poseStack.translate(0.0F, -0.587F, 0.0F);
                }
                case "castorice_scythe" -> {
                    // Blade-down! Scythe head & crescent blade plunged 30% into the earth, shaft rising upward!
                    // Y_centered in [-1.351..+1.374] (L=2.725) -> 30% from scythe head: Y_pierce = +0.554, X_shaft ~ +0.45
                    poseStack.mulPose(Axis.XP.rotationDegrees(10.0F));
                    poseStack.mulPose(Axis.ZP.rotationDegrees(192.0F));
                    poseStack.scale(0.72F, 0.72F, 0.72F);
                    poseStack.translate(-0.45F, -0.554F, 0.0F);
                }
                case "cyrene_bow" -> {
                    // Standing upright with lower bow limb embedded 30% into the ground!
                    // Y_centered in [-0.894..+1.072] (L=1.966) -> 30% from bottom: Y_pierce = -0.304
                    poseStack.mulPose(Axis.XP.rotationDegrees(10.0F));
                    poseStack.mulPose(Axis.ZP.rotationDegrees(8.0F));
                    poseStack.scale(0.84F, 0.84F, 0.84F);
                    poseStack.translate(0.0F, +0.304F, 0.0F);
                }
                case "aris_gear" -> {
                    // Railgun muzzle plunged diagonally 30% into the ground!
                    // Z_centered in [-0.272..+0.799] (L=1.071) -> 30% from muzzle: Z_pierce = +0.478
                    poseStack.mulPose(Axis.XP.rotationDegrees(70.0F));
                    poseStack.mulPose(Axis.ZP.rotationDegrees(6.0F));
                    poseStack.scale(1.05F, 1.05F, 1.05F);
                    poseStack.translate(0.0F, -0.145F, -0.478F);
                }
                default -> {
                    poseStack.translate(0.0F, 0.35F, 0.0F);
                    poseStack.scale(0.70F, 0.70F, 0.70F);
                }
            }
        }

        ArsenalOutlineFlowRenderer.pushForceNoneContext();
        try {
            itemRenderer.render(
                    stack, ItemDisplayContext.NONE, false,
                    poseStack, buffer, packedLight, OverlayTexture.NO_OVERLAY, model
            );
        } finally {
            ArsenalOutlineFlowRenderer.popForceNoneContext();
        }

        poseStack.popPose();
        return true;
    }
}
