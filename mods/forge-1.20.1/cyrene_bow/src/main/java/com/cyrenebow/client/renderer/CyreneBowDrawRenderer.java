package com.cyrenebow.client.renderer;

import com.cyrenebow.client.CyreneClientAimHelper;
import com.cyrenebow.core.ClientRecollectionState;
import com.cyrenebow.item.CyreneBowOriginItem;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.Camera;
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

import java.util.HashMap;
import java.util.Map;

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
    private static volatile Vec3 lastFirstPersonMuzzleWorldPos;
    private static volatile long lastFirstPersonMuzzleMs = 0L;

    private static final class ChargeScaleState {
        float scale = 1.0F;
        long lastMs = 0L;
    }

    private static final Map<Integer, ChargeScaleState> THIRD_PERSON_CHARGE_SCALE = new HashMap<>();

    private CyreneBowDrawRenderer() {
    }

    /**
     * Computes smooth 3rd-person-only bow enlargement while drawing/charging (Vanilla & YSM 2.6.5):
     * - Scales cleanly around the exact hand grip (0, 0, 0) in renderStatic space (1st-person untouched!).
     * - Smoothly expands to 1.38x (T1), 1.50x (T2), 1.62x (T3), or 1.72x (T3 Ult-ready) with a subtle
     *   luminous resonance breath at full draw, and eases gracefully back to 1.0x on release!
     */
    public static float sampleThirdPersonChargeScale(LivingEntity entity, ItemStack stack, CyreneBowOriginItem bow) {
        if (entity == null) return 1.0F;
        boolean isLocal = entity == Minecraft.getInstance().player;
        boolean ultKeyPull = isLocal && bow.getTier() >= 3 && ClientRecollectionState.isUltimateReady()
                && com.cyrenebow.client.CyreneClientUltState.isUltCharging()
    && ItemStack.isSameItemSameTags(entity.getMainHandItem(), stack);
    boolean pulling = ultKeyPull || (entity.isUsingItem() && ItemStack.isSameItemSameTags(entity.getUseItem(), stack));
        long nowMs = Util.getMillis();

        int entityId = entity.getId();
        ChargeScaleState state = THIRD_PERSON_CHARGE_SCALE.get(entityId);
        if (!pulling && state == null) {
            return 1.0F;
        }
        if (state == null) {
            state = new ChargeScaleState();
            state.lastMs = nowMs;
            THIRD_PERSON_CHARGE_SCALE.put(entityId, state);
        }

        float dt = Mth.clamp((nowMs - state.lastMs) / 1000.0F, 0.0F, 0.10F);
        state.lastMs = nowMs;

        float targetScale = 1.0F;
        if (pulling) {
            float partial = Minecraft.getInstance().getFrameTime();
            float drawTicks = ultKeyPull
                    ? com.cyrenebow.client.CyreneClientUltState.getUltChargeTicks(partial)
                    : (entity.getTicksUsingItem() + partial);
            float pull = Mth.clamp(drawTicks / (float) bow.getFullDrawTicks(), 0.0F, 1.0F);
            float smooth = pull * pull * (3.0F - 2.0F * pull);

            int tier = bow.getTier();
            float maxExpand = switch (tier) {
                case 3 -> 0.62F; // 1.00x -> 1.62x
                case 2 -> 0.50F; // 1.00x -> 1.50x
                default -> 0.38F; // 1.00x -> 1.38x
            };
            targetScale = 1.0F + maxExpand * smooth;

            // Extra ceremonial swell ONLY when Tier 3 Ultimate is actively charging via Mouse5!
            if (tier >= 3 && ultKeyPull) {
                float ultFrac = Mth.clamp(
                        (drawTicks - bow.getFullDrawTicks()) / Math.max(1.0F, (float) (bow.getUltimateDrawTicks() - bow.getFullDrawTicks())),
                        0.0F, 1.0F
                );
                float ultSmooth = ultFrac * ultFrac * (3.0F - 2.0F * ultFrac);
                targetScale += 0.10F * ultSmooth; // up to 1.72x!
            }
            if (pull >= 0.92F) {
                targetScale += Mth.sin((entity.tickCount + partial) * 0.28F) * 0.016F;
            }
        }

        // Smooth exponential follow (fast responsive bloom-up, crisp 0.2s settle-back on release;
        // identical value across Iris shadow pass & main pass within the same millisecond!)
        if (dt > 0.0001F) {
            float speed = pulling ? 18.0F : 14.0F;
            float alpha = 1.0F - (float) Math.exp(-speed * dt);
            state.scale = Mth.lerp(alpha, state.scale, targetScale);
        }

        if (!pulling && Math.abs(state.scale - 1.0F) < 0.002F) {
            THIRD_PERSON_CHARGE_SCALE.remove(entityId);
            return 1.0F;
        }
        return state.scale;
    }

    public static void clearChargeScaleCache() {
        THIRD_PERSON_CHARGE_SCALE.clear();
        lastThirdPersonMuzzleWorldPos = null;
        lastFirstPersonMuzzleWorldPos = null;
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
        if (firstPerson && lastFirstPersonMuzzleWorldPos != null && (Util.getMillis() - lastFirstPersonMuzzleMs) <= 160L) {
            return lastFirstPersonMuzzleWorldPos;
        }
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
        boolean isLocal = entity == Minecraft.getInstance().player;
        boolean ultReady = isLocal && bow.getTier() >= 3 && ClientRecollectionState.isUltimateReady()
                && com.cyrenebow.client.CyreneClientUltState.isUltCharging()
    && ItemStack.isSameItemSameTags(entity.getMainHandItem(), stack);
    boolean pulling = ultReady || (entity.isUsingItem() && ItemStack.isSameItemSameTags(entity.getUseItem(), stack));
        if (!pulling) {
            return;
        }

        int tier = bow.getTier();
        boolean isSkin = bow.isSkinAppearance();
        float partial = Minecraft.getInstance().getFrameTime();
        float drawTicks = ultReady
                ? com.cyrenebow.client.CyreneClientUltState.getUltChargeTicks(partial)
                : (entity.getTicksUsingItem() + partial);
        float pullFrac = Mth.clamp(drawTicks / (float) bow.getFullDrawTicks(), 0.0F, 1.0F);
        float ultCharge = ultReady
                ? Mth.clamp(drawTicks / (float) bow.getUltimateDrawTicks(), 0.0F, 1.0F)
                : 0.0F;
        boolean goldenTint = (ultCharge >= 0.72F);

        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = buffer.getBuffer(CyreneRenderTypes.ADDITIVE_VFX);

        Minecraft mc = Minecraft.getInstance();
        boolean is1p = displayContext == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND
                || displayContext == ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        boolean is3p = displayContext == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                || displayContext == ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        // Detect GUI paperdoll HUD preview (3rd-person render of local player while in 1st-person POV)
        // so stray sightlines NEVER slash diagonally from top-left HUD across the screen!
        boolean isPaperdollHud = isLocal && is3p && mc.options.getCameraType().isFirstPerson();

        // 1. Sleek pulled V-shaped starlight bowstring anchored to exact OBJ nocks (compact sleek pull in 1P!)
        float pullBack = is1p
                ? (pullFrac * 0.28F + ultCharge * 0.04F)
                : (pullFrac * 0.44F + ultCharge * 0.06F);
        float nockZ = STR_Z + pullBack;

        int sR = goldenTint ? 255 : (isSkin ? 196 : 244);
        int sG = goldenTint ? 240 : (isSkin ? 232 : 222);
        int sB = goldenTint ? 184 : 255;

        float strOuterW = is1p ? 0.0062F : 0.0115F;
        float strCoreW = is1p ? 0.0024F : 0.0045F;
        drawBeam3D(mat, vc, CX, TOP_Y, STR_Z, CX, MID_Y, nockZ, strOuterW, sR, sG, sB, is1p ? 115 : 130);
        drawBeam3D(mat, vc, CX, BOT_Y, STR_Z, CX, MID_Y, nockZ, strOuterW, sR, sG, sB, is1p ? 115 : 130);
        drawBeam3D(mat, vc, CX, TOP_Y, STR_Z, CX, MID_Y, nockZ, strCoreW, 255, 255, 252, is1p ? 210 : 230);
        drawBeam3D(mat, vc, CX, BOT_Y, STR_Z, CX, MID_Y, nockZ, strCoreW, 255, 255, 252, is1p ? 210 : 230);

        // 2. Clean sleek crystal / golden arrow converging directly onto the exact screen-center crosshair `+`!
        float arrowLen = goldenTint ? 1.12F : 1.00F;

        Vector3f localAimTarget = (isLocal && !isPaperdollHud && (is1p || is3p))
                ? resolveLocalCrosshairTarget(mat, is1p, 64.0F)
                : new Vector3f(CX, MID_Y, nockZ - 48.0F);
        float adx = localAimTarget.x - CX;
        float ady = localAimTarget.y - MID_Y;
        float adz = localAimTarget.z - nockZ;
        float aLen = Mth.sqrt(adx * adx + ady * ady + adz * adz);
        float dirX, dirY, dirZ;
        if (aLen > 1.0F && (adz / aLen) < -0.25F) {
            dirX = adx / aLen;
            dirY = ady / aLen;
            dirZ = adz / aLen;
        } else {
            dirX = 0.0F;
            dirY = 0.0F;
            dirZ = -1.0F;
        }

        float tipX = CX + dirX * arrowLen;
        float tipY = MID_Y + dirY * arrowLen;
        float tipZ = nockZ + dirZ * arrowLen;
        float shaftEndX = CX + dirX * (arrowLen - 0.14F);
        float shaftEndY = MID_Y + dirY * (arrowLen - 0.14F);
        float shaftEndZ = nockZ + dirZ * (arrowLen - 0.14F);
        float coreEndX = CX + dirX * (arrowLen - 0.04F);
        float coreEndY = MID_Y + dirY * (arrowLen - 0.04F);
        float coreEndZ = nockZ + dirZ * (arrowLen - 0.04F);

        int aR = goldenTint ? 255 : (isSkin ? 168 : 250);
        int aG = goldenTint ? 228 : (isSkin ? 228 : 148);
        int aB = goldenTint ? 148 : (isSkin ? 255 : 204);

        drawBeam3D(mat, vc, CX, MID_Y, nockZ, shaftEndX, shaftEndY, shaftEndZ,
                is1p ? (goldenTint ? 0.012F : 0.0085F) : (goldenTint ? 0.018F : 0.012F), aR, aG, aB, 175);
        drawBeam3D(mat, vc, CX, MID_Y, nockZ, coreEndX, coreEndY, coreEndZ,
                is1p ? (goldenTint ? 0.0055F : 0.0040F) : (goldenTint ? 0.008F : 0.006F), 255, 255, 250, 240);

        // Crisp faceted diamond arrowhead aligned cleanly along the converged screen-center arrow axis!
        drawOrientedDiamondHead(mat, vc,
                tipX, tipY, tipZ,
                CX + dirX * (arrowLen - 0.18F), MID_Y + dirY * (arrowLen - 0.18F), nockZ + dirZ * (arrowLen - 0.18F),
                dirX, dirY, dirZ,
                goldenTint ? 0.048F : 0.038F, aR, aG, aB, 225);

        // Ultra-clean hairline starlight sightline converging from arrowhead tip dead-on screen center crosshair `+`!
        // Strictly suppressed inside GUI paperdoll previews!
        if (isLocal && !isPaperdollHud && (is1p || is3p) && pullFrac > 0.15F && aLen > arrowLen + 0.5F) {
            float sightAlphaFrac = Mth.clamp((pullFrac - 0.15F) / 0.65F, 0.0F, 1.0F);
            int sAlpha = Math.round((goldenTint ? 132.0F : 90.0F) * sightAlphaFrac);
            if (sAlpha > 6) {
                float sightDist = Math.min(aLen, 54.0F);
                float sx = CX + dirX * sightDist;
                float sy = MID_Y + dirY * sightDist;
                float sz = nockZ + dirZ * sightDist;
                drawBeam3D(mat, vc, tipX, tipY, tipZ, sx, sy, sz,
                        is1p ? 0.0034F : 0.0060F, aR, aG, aB, sAlpha);
                drawBeam3D(mat, vc, tipX, tipY, tipZ, sx, sy, sz,
                        is1p ? 0.0014F : 0.0028F, 255, 252, 248, Math.min(255, sAlpha + 55));
            }
        }

        // Capture exact live 1st-person & 3rd-person world coordinate of the bow's arrow tip using universal GPU Eye Space!
        if (isLocal && !isPaperdollHud && (is1p || is3p)) {
            Matrix4f mv = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(mat);
            Vector3f tipEye = mv.transformPosition(tipX, tipY, tipZ, new Vector3f());
            Camera cam = mc.gameRenderer.getMainCamera();
            Vec3 camPos = cam.getPosition();
            Vector3f lookF = cam.getLookVector();
            Vector3f upF = cam.getUpVector();
            Vector3f leftF = cam.getLeftVector();
            Vec3 camLook = new Vec3(lookF.x, lookF.y, lookF.z).normalize();
            Vec3 camUp = new Vec3(upF.x, upF.y, upF.z).normalize();
            Vec3 camRight = new Vec3(-leftF.x, -leftF.y, -leftF.z).normalize();
            Vec3 candidate = camPos
                    .add(camRight.scale(tipEye.x))
                    .add(camUp.scale(tipEye.y))
                    .add(camLook.scale(-tipEye.z));
            if (is3p) {
                Vec3 torso = entity.position().add(0.0, entity.getBbHeight() * 0.68, 0.0);
                if (candidate.distanceToSqr(torso) <= 3.2 * 3.2) {
                    lastThirdPersonMuzzleWorldPos = candidate;
                    lastThirdPersonMuzzleMs = Util.getMillis();
                }
            } else if (tipEye.lengthSquared() <= 3.5F * 3.5F && tipEye.z < -0.10F) {
                lastFirstPersonMuzzleWorldPos = candidate;
                lastFirstPersonMuzzleMs = Util.getMillis();
            }
        }
    }

    /**
     * Universal GPU Eye-Space Inverse-Matrix Crosshair Target Solver (`mv = RenderSystem.modelView * curMat`):
     * - Works 100% identically in Vanilla, Sodium, AND Iris (with ANY shaderpack ON or OFF!) at ANY FOV / yaw / pitch!
     * - In 1st-person: GPU Eye Space `(0, 0, -aimDist)` projects to exact screen center NDC `(0, 0)` (crosshair `+`)!
     * - In 3rd-person (Vanilla / ShoulderSurfing / YSM): projects world `aimPoint` cleanly into GPU Eye Space!
     */
    private static Vector3f resolveLocalCrosshairTarget(Matrix4f curMat, boolean is1p, float maxRange) {
        Matrix4f mv = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(curMat);
        if (Math.abs(mv.determinant()) < 1.0E-6F) {
            return new Vector3f(CX, MID_Y, STR_Z - maxRange);
        }
        Matrix4f invMv = new Matrix4f(mv).invert();
        Minecraft mc = Minecraft.getInstance();
        Camera cam = mc.gameRenderer.getMainCamera();
        Vec3 camPos = cam.getPosition();
        Vec3 aimWorld = CyreneClientAimHelper.resolveScreenCenterAimPoint(mc, maxRange);

        if (is1p) {
            float aimDist = (aimWorld != null)
                    ? (float) Mth.clamp(camPos.distanceTo(aimWorld), 4.0, maxRange)
                    : maxRange;
            return invMv.transformPosition(0.0F, 0.0F, -aimDist, new Vector3f());
        }

        if (aimWorld == null) {
            return invMv.transformPosition(0.0F, 0.0F, -maxRange, new Vector3f());
        }
        Vector3f lookF = cam.getLookVector();
        Vector3f upF = cam.getUpVector();
        Vector3f leftF = cam.getLeftVector();
        Vec3 camLook = new Vec3(lookF.x, lookF.y, lookF.z).normalize();
        Vec3 camUp = new Vec3(upF.x, upF.y, upF.z).normalize();
        Vec3 camRight = new Vec3(-leftF.x, -leftF.y, -leftF.z).normalize();
        Vec3 dW = aimWorld.subtract(camPos);
        float ex = (float) dW.dot(camRight);
        float ey = (float) dW.dot(camUp);
        float ez = (float) (-dW.dot(camLook));
        return invMv.transformPosition(ex, ey, ez, new Vector3f());
    }

    private static void drawOrientedDiamondHead(
            Matrix4f mat, VertexConsumer vc,
            float tx, float ty, float tz,
            float bx, float by, float bz,
            float dx, float dy, float dz,
            float w, int r, int g, int b, int a
    ) {
        float mx = Mth.lerp(0.72F, tx, bx);
        float my = Mth.lerp(0.72F, ty, by);
        float mz = Mth.lerp(0.72F, tz, bz);

        // Build orthonormal pair (ux,uy,uz) and (vx,vy,vz) perpendicular to arrow direction (dx,dy,dz)
        float rx = Math.abs(dy) > 0.92F ? 1.0F : 0.0F;
        float ry = Math.abs(dy) > 0.92F ? 0.0F : 1.0F;
        float rz = 0.0F;
        float ux = dy * rz - dz * ry;
        float uy = dz * rx - dx * rz;
        float uz = dx * ry - dy * rx;
        float uLen = Math.max(1.0E-5F, Mth.sqrt(ux * ux + uy * uy + uz * uz));
        ux /= uLen; uy /= uLen; uz /= uLen;

        float vx = dy * uz - dz * uy;
        float vy = dz * ux - dx * uz;
        float vz = dx * uy - dy * ux;

        float w2 = w * 0.85F;
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), tx, ty, tz).color(255, 255, 252, a).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), mx + ux * w, my + uy * w, mz + uz * w).color(r, g, b, a).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), bx, by, bz).color(r, g, b, a / 2).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), mx - ux * w, my - uy * w, mz - uz * w).color(r, g, b, a).endVertex();

        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), tx, ty, tz).color(255, 255, 252, a).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), mx + vx * w2, my + vy * w2, mz + vz * w2).color(r, g, b, a).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), bx, by, bz).color(r, g, b, a / 2).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), mx - vx * w2, my - vy * w2, mz - vz * w2).color(r, g, b, a).endVertex();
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
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx, cy, zTip).color(255, 255, 252, a).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx + w, cy, zMid).color(r, g, b, a).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx, cy, zBase).color(r, g, b, a / 2).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx - w, cy, zMid).color(r, g, b, a).endVertex();

        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx, cy, zTip).color(255, 255, 252, a).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx, cy + w * 0.85F, zMid).color(r, g, b, a).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx, cy, zBase).color(r, g, b, a / 2).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx, cy - w * 0.85F, zMid).color(r, g, b, a).endVertex();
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
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx + ax, cy + ay, cz + az).color(r, g, b, tipA).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx + bx, cy + by, cz + bz).color(r, g, b, a).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx - ax, cy - ay, cz - az).color(r, g, b, tipA).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx - bx, cy - by, cz - bz).color(r, g, b, a).endVertex();
    }

    private static void quad(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float x2, float y2, float z2, float x3, float y3, float z3,
            int r, int g, int b, int a
    ) {
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), x0, y0, z0).color(r, g, b, a).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), x1, y1, z1).color(r, g, b, a).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), x2, y2, z2).color(r, g, b, a).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), x3, y3, z3).color(r, g, b, a).endVertex();
    }
}
