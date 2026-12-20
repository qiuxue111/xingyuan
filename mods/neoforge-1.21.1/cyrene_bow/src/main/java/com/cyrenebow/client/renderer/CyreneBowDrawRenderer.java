package com.cyrenebow.client.renderer;

import com.cyrenebow.core.ClientRecollectionState;
import com.cyrenebow.item.CyreneBowOriginItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Clean, uncluttered local-space bowstring & nocked arrow renderer in Cyrene's Bow [0..1] OBJ space.
 * Also captures the exact live 3D bow arrow-launch muzzle world position (1st-person, 3rd-person Vanilla & YSM 2.6.5)
 * so left-click iridescent streams pour straight out of the bow's arrow rest rather than the player's head!
 */
public final class CyreneBowDrawRenderer {
    private static final float CX = 0.5000F;
    private static final float TOP_Y = 1.0000F;
    private static final float MID_Y = 0.4889F;
    private static final float BOT_Y = -0.1167F;
    private static final float STR_Z = 0.6833F;

    private static volatile Vec3 lastThirdPersonMuzzleWorldPos;
    private static volatile long lastThirdPersonMuzzleMs = 0L;

    private CyreneBowDrawRenderer() {
    }

    /**
     * Computes the exact world-space bow arrow-launch muzzle coordinate for the local player:
     * - 3rd-person (Vanilla & YSM 2.6.5): uses the exact live 3D transformed arrow tip on the rendered bow!
     * - 1st-person: aligns directly to the drawn bow's arrow launch point on the active hand side (below eye line).
     */
    public static Vec3 computeBowLaunchOrigin(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null) return null;

        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        if (!firstPerson && lastThirdPersonMuzzleWorldPos != null && (Util.getMillis() - lastThirdPersonMuzzleMs) <= 150L) {
            return lastThirdPersonMuzzleWorldPos;
        }

        InteractionHand hand = player.isUsingItem() ? player.getUsedItemHand() : InteractionHand.MAIN_HAND;
        HumanoidArm arm = (hand == InteractionHand.MAIN_HAND) ? player.getMainArm() : player.getMainArm().getOpposite();
        float armSign = (arm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;

        Vec3 look = player.getLookAngle().normalize();
        Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
        if (right.lengthSqr() < 1e-4) right = new Vec3(1.0, 0.0, 0.0);
        right = right.normalize();
        Vec3 camUp = right.cross(look).normalize();

        if (firstPerson) {
            return player.getEyePosition()
                    .add(look.scale(0.95))
                    .add(right.scale(armSign * 0.36))
                    .add(camUp.scale(-0.28));
        }
        // Fallback 3rd-person chest/bow-hand height if frame-0 hasn't captured matrix yet
        return player.position()
                .add(0.0, player.getBbHeight() * 0.70, 0.0)
                .add(look.scale(0.95))
                .add(right.scale(armSign * 0.34))
                .add(camUp.scale(-0.04));
    }

    public static void renderInBowSpace(
            LivingEntity entity, ItemStack stack, ItemDisplayContext displayContext, PoseStack poseStack, MultiBufferSource buffer
    ) {
        if (!(stack.getItem() instanceof CyreneBowOriginItem bow)) {
            return;
        }
        boolean pulling = entity.isUsingItem() && ItemStack.isSameItemSameComponents(entity.getUseItem(), stack);
        if (!pulling) {
            return;
        }

        int tier = bow.getTier();
        boolean isSkin = bow.isSkinAppearance();
        int usedTicks = entity.getTicksUsingItem();
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        float drawTicks = usedTicks + partial;
        float pullFrac = Mth.clamp(drawTicks / (float) bow.getFullDrawTicks(), 0.0F, 1.0F);

        boolean isLocal = entity == Minecraft.getInstance().player;
        boolean ultReady = isLocal && tier >= 3 && ClientRecollectionState.isUltimateReady();
        float ultCharge = ultReady
                ? Mth.clamp(drawTicks / (float) bow.getUltimateDrawTicks(), 0.0F, 1.0F)
                : 0.0F;
        boolean goldenTint = (ultCharge >= 0.72F) || (tier >= 2 && pullFrac >= 0.90F);

        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = buffer.getBuffer(CyreneRenderTypes.ADDITIVE_VFX);

        // 1. Sleek pulled V-shaped starlight bowstring anchored to exact OBJ nocks
        float pullBack = pullFrac * 0.44F + ultCharge * 0.06F;
        float nockZ = STR_Z + pullBack;

        int sR = goldenTint ? 255 : (isSkin ? 196 : 244);
        int sG = goldenTint ? 240 : (isSkin ? 232 : 222);
        int sB = goldenTint ? 184 : 255;

        drawBeam3D(mat, vc, CX, TOP_Y, STR_Z, CX, MID_Y, nockZ, 0.012F, sR, sG, sB, 130);
        drawBeam3D(mat, vc, CX, BOT_Y, STR_Z, CX, MID_Y, nockZ, 0.012F, sR, sG, sB, 130);
        drawBeam3D(mat, vc, CX, TOP_Y, STR_Z, CX, MID_Y, nockZ, 0.0045F, 255, 255, 252, 230);
        drawBeam3D(mat, vc, CX, BOT_Y, STR_Z, CX, MID_Y, nockZ, 0.0045F, 255, 255, 252, 230);

        // 2. Clean sleek crystal / golden arrow resting along -Z (ZERO redundant cross-flare!)
        float arrowLen = goldenTint ? 1.18F : 1.04F;
        float tipZ = nockZ - arrowLen;

        int aR = goldenTint ? 255 : (isSkin ? 168 : 250);
        int aG = goldenTint ? 228 : (isSkin ? 228 : 148);
        int aB = goldenTint ? 148 : (isSkin ? 255 : 204);

        drawBeam3D(mat, vc, CX, MID_Y, nockZ, CX, MID_Y, tipZ + 0.14F,
                goldenTint ? 0.018F : 0.012F, aR, aG, aB, 175);
        drawBeam3D(mat, vc, CX, MID_Y, nockZ, CX, MID_Y, tipZ + 0.04F,
                goldenTint ? 0.008F : 0.006F, 255, 255, 250, 240);

        // Crisp faceted diamond arrowhead (no noisy cross!)
        drawDiamondHead(mat, vc, CX, MID_Y, tipZ, tipZ + 0.19F,
                goldenTint ? 0.056F : 0.044F, aR, aG, aB, 225);

        // Capture exact 3rd-person world coordinate of the bow's arrow launch point (works with Vanilla AND YSM 2.6.5!)
        // Validate distance against player torso to ignore any Iris shadow-pass / mirror render matrices!
        if (isLocal && (displayContext == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND)) {
            Vector3f muzzleCamRel = mat.transformPosition(CX, MID_Y, tipZ + 0.06F, new Vector3f());
            Vec3 camPos = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            Vec3 candidate = new Vec3(
                    camPos.x + muzzleCamRel.x,
                    camPos.y + muzzleCamRel.y,
                    camPos.z + muzzleCamRel.z
            );
            Vec3 torso = entity.position().add(0.0, entity.getBbHeight() * 0.68, 0.0);
            if (candidate.distanceToSqr(torso) <= 2.1 * 2.1) {
                lastThirdPersonMuzzleWorldPos = candidate;
                lastThirdPersonMuzzleMs = Util.getMillis();
            }
        }
    }

    public static void drawBeam3D(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float halfW, int r, int g, int b, int a
    ) {
        quad(mat, vc,
                x0 - halfW, y0, z0, x0 + halfW, y0, z0,
                x1 + halfW, y1, z1, x1 - halfW, y1, z1, r, g, b, a);
        float dy = Math.abs(y1 - y0);
        float dz = Math.abs(z1 - z0);
        if (dy >= dz) {
            quad(mat, vc,
                    x0, y0, z0 - halfW, x0, y0, z0 + halfW,
                    x1, y1, z1 + halfW, x1, y1, z1 - halfW, r, g, b, a);
        } else {
            quad(mat, vc,
                    x0, y0 - halfW, z0, x0, y0 + halfW, z0,
                    x1, y1 + halfW, z1, x1, y1 - halfW, z1, r, g, b, a);
        }
    }

    public static void drawDiamondHead(
            Matrix4f mat, VertexConsumer vc,
            float cx, float cy, float zTip, float zBase, float w,
            int r, int g, int b, int a
    ) {
        float zMid = Mth.lerp(0.72F, zTip, zBase);
        vc.addVertex(mat, cx, cy, zTip).setColor(255, 255, 252, a);
        vc.addVertex(mat, cx + w, cy, zMid).setColor(r, g, b, a);
        vc.addVertex(mat, cx, cy, zBase).setColor(r, g, b, a / 2);
        vc.addVertex(mat, cx - w, cy, zMid).setColor(r, g, b, a);

        vc.addVertex(mat, cx, cy, zTip).setColor(255, 255, 252, a);
        vc.addVertex(mat, cx, cy + w * 0.85F, zMid).setColor(r, g, b, a);
        vc.addVertex(mat, cx, cy, zBase).setColor(r, g, b, a / 2);
        vc.addVertex(mat, cx, cy - w * 0.85F, zMid).setColor(r, g, b, a);
    }

    public static void drawStarCross(
            Matrix4f mat, VertexConsumer vc,
            float cx, float cy, float cz, float radius, float halfW,
            int r, int g, int b, int a
    ) {
        diamondRay(mat, vc, cx, cy, cz, 0, radius, 0, halfW, 0, 0, r, g, b, a);
        diamondRay(mat, vc, cx, cy, cz, 0, radius, 0, 0, 0, halfW, r, g, b, a);
        diamondRay(mat, vc, cx, cy, cz, radius, 0, 0, 0, halfW, 0, r, g, b, a);
        diamondRay(mat, vc, cx, cy, cz, radius, 0, 0, 0, 0, halfW, r, g, b, a);
        diamondRay(mat, vc, cx, cy, cz, 0, 0, radius * 0.72F, 0, halfW, 0, r, g, b, a);
        diamondRay(mat, vc, cx, cy, cz, 0, 0, radius * 0.72F, halfW, 0, 0, r, g, b, a);
    }

    private static void diamondRay(
            Matrix4f mat, VertexConsumer vc,
            float cx, float cy, float cz,
            float ax, float ay, float az,
            float bx, float by, float bz,
            int r, int g, int b, int a
    ) {
        int tipA = Math.max(8, a / 6);
        vc.addVertex(mat, cx + ax, cy + ay, cz + az).setColor(r, g, b, tipA);
        vc.addVertex(mat, cx + bx, cy + by, cz + bz).setColor(r, g, b, a);
        vc.addVertex(mat, cx - ax, cy - ay, cz - az).setColor(r, g, b, tipA);
        vc.addVertex(mat, cx - bx, cy - by, cz - bz).setColor(r, g, b, a);
    }

    private static void quad(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float x2, float y2, float z2, float x3, float y3, float z3,
            int r, int g, int b, int a
    ) {
        vc.addVertex(mat, x0, y0, z0).setColor(r, g, b, a);
        vc.addVertex(mat, x1, y1, z1).setColor(r, g, b, a);
        vc.addVertex(mat, x2, y2, z2).setColor(r, g, b, a);
        vc.addVertex(mat, x3, y3, z3).setColor(r, g, b, a);
    }
}
