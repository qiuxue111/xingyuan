package com.mikutwinblades.client.renderer;

import com.mikutwinblades.client.MikuTwinBladesClient;
import com.mikutwinblades.entity.MikuBoomerangBladeEntity;
import com.mikutwinblades.item.MikuTwinBladesItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import com.mikutwinblades.registry.ModItems;

/**
 * High-framerate 3D OBJ renderer for the spinning curved-arc boomerang short Tang-Dao (② 旋转飞出 -> ③ 划弧回手).
 * Renders:
 * 1) Full 3-channel pearl-white & frosted-teal short Tang-Dao spinning rapidly on a tilted slash plane
 * 2) Iris HDR flowing cyan glow overlay on the spinning blade
 * 3) Frosted-teal + sakura-pink translucent spinning speed disc halo
 * 4) Smooth 16-segment curved boomerang ribbon trail tracing the exact outbound & left-return arc!
 */
public class MikuBoomerangRenderer extends EntityRenderer<MikuBoomerangBladeEntity> {
    private static final int TRAIL_SEGMENTS = 16;
    private static final float TRAIL_ARC_SPAN = 0.34F;

    private final ItemStack renderStack = new ItemStack(ModItems.MIKU_TWIN_TANGDAO.get());

    public MikuBoomerangRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(MikuBoomerangBladeEntity entity, Frustum camera, double camX, double camY, double camZ) {
        return true; // Curved trail extends behind the blade -> never pop out near screen edges!
    }

    @Override
    public void render(
            MikuBoomerangBladeEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource bufferSource, int packedLight
    ) {
        int dur = entity.getFlightDuration();
        float smoothAge = entity.getFlightTicks() + partialTick;
        float uNow = Mth.clamp(smoothAge / (float) dur, 0.0F, 1.0F);

        // Compute exact sub-tick smooth position vs EntityRenderer's interpolated entity anchor
        Vec3 interpEntityPos = new Vec3(
                Mth.lerp(partialTick, entity.xo, entity.getX()),
                Mth.lerp(partialTick, entity.yo, entity.getY()),
                Mth.lerp(partialTick, entity.zo, entity.getZ())
        );
        Vec3 exactPos = entity.sampleWorldPosition(uNow, partialTick);
        Vec3 delta = exactPos.subtract(interpEntityPos);

        // 1) Render curved translucent + glowing boomerang arc ribbon trail in world space!
        if (!MikuIrisCompat.isRenderingShadowPass() && uNow > 0.02F) {
            renderCurvedArcTrail(entity, interpEntityPos, uNow, partialTick, poseStack, bufferSource);
        }

        // 2) Render rapidly spinning 3-channel OBJ Tang-Dao blade + spinning disc halo!
        poseStack.pushPose();
        poseStack.translate(delta.x, delta.y, delta.z);

        // Align throwing plane cleanly with throw aim yaw + sleek 14° aerodynamic slash cant
        Vec3 dir = entity.getThrowDir();
        float yawDeg = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        boolean isLeft = entity.isLeftHandBlade();
        poseStack.mulPose(Axis.YP.rotationDegrees(-yawDeg));
        poseStack.mulPose(Axis.ZP.rotationDegrees(isLeft ? -14.0F : 14.0F));
        poseStack.mulPose(Axis.XP.rotationDegrees(8.0F));

        // High-speed continuous horizontal spin (~68°/tick = ~3.8 rotations/sec!)
        float spinDeg = smoothAge * 68.0F * (isLeft ? 1.05F : 1.0F);

        // 2a) Translucent frosted-teal spinning disc halo
        if (!MikuIrisCompat.isRenderingShadowPass()) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.YP.rotationDegrees(-spinDeg * 1.35F));
            renderSpinDisc(poseStack, bufferSource, 0.92F, uNow);
            poseStack.popPose();
        }

        // 2b) Actual 3-channel OBJ Short Tang-Dao centered around its balance point (Y ~ 7.5u -> 0.47m)
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-spinDeg));
        // Lay vertical (+Y) Tang-Dao flat in XZ spin plane
        poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
        poseStack.scale(0.86F, 0.86F, 0.86F);
        // Center blade around mid-shaft so it spins cleanly around its center of mass!
        poseStack.translate(-0.5F, -0.46F, -0.5F);

        boolean isLeek = (entity.getWeaponForm() == MikuTwinBladesItem.FORM_TWIN_LEEKS);
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(
                isLeek ? MikuTwinBladesClient.LEEK_3D_MODEL : MikuTwinBladesClient.TANGDAO_3D_MODEL);
        if (model != null) {
            Minecraft.getInstance().getItemRenderer().render(
                    renderStack, ItemDisplayContext.NONE, false,
                    poseStack, bufferSource, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, model
            );
            poseStack.pushPose();
            poseStack.translate(-0.5F, -0.5F, -0.5F);
            MikuBladeFlowRenderer.renderFlowOverlay(poseStack, bufferSource, 1.35F, isLeek);
            poseStack.popPose();
        }
        poseStack.popPose();
        poseStack.popPose();
    }

    private void renderSpinDisc(PoseStack poseStack, MultiBufferSource bufferSource, float radius, float uNow) {
        float fade = Mth.clamp(Math.min(uNow / 0.08F, (1.0F - uNow) / 0.08F), 0.15F, 1.0F);
        float alpha = 0.72F * fade;
        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = bufferSource.getBuffer(MikuRenderTypes.SPIN_DISC);

        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), -radius, 0.01F, -radius).color(0.86F, 1.0F, 0.98F, alpha).uv(0.0F, 0.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0.0F, 1.0F, 0.0F).endVertex();
        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), -radius, 0.01F, radius).color(0.86F, 1.0F, 0.98F, alpha).uv(0.0F, 1.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0.0F, 1.0F, 0.0F).endVertex();
        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), radius, 0.01F, radius).color(0.86F, 1.0F, 0.98F, alpha).uv(1.0F, 1.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0.0F, 1.0F, 0.0F).endVertex();
        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), radius, 0.01F, -radius).color(0.86F, 1.0F, 0.98F, alpha).uv(1.0F, 0.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0.0F, 1.0F, 0.0F).endVertex();
    }

    private void renderCurvedArcTrail(
            MikuBoomerangBladeEntity entity, Vec3 originOffset, float uNow, float partialTick,
            PoseStack poseStack, MultiBufferSource bufferSource
    ) {
        float uStart = Math.max(0.0F, uNow - TRAIL_ARC_SPAN);
        if (uNow - uStart < 0.015F) {
            return;
        }
        Vec3[] pts = new Vec3[TRAIL_SEGMENTS + 1];
        for (int i = 0; i <= TRAIL_SEGMENTS; i++) {
            float t = i / (float) TRAIL_SEGMENTS;
            float u = Mth.lerp(t, uStart, uNow);
            pts[i] = entity.sampleWorldPosition(u, partialTick).subtract(originOffset);
        }

        // Compute smooth horizontal-plane perpendicular ribbon half-vectors (lies nicely in slash arc plane!)
        Vec3 upTilt = new Vec3(entity.isLeftHandBlade() ? -0.22 : 0.22, 0.96, 0.0).normalize();
        Matrix4f mat = poseStack.last().pose();

        Vec3[] sides = new Vec3[TRAIL_SEGMENTS + 1];
        for (int i = 0; i <= TRAIL_SEGMENTS; i++) {
            Vec3 tan = pts[Math.min(i + 1, TRAIL_SEGMENTS)].subtract(pts[Math.max(i - 1, 0)]);
            Vec3 s = tan.cross(upTilt);
            sides[i] = s.lengthSqr() > 1e-6 ? s.normalize() : new Vec3(1.0, 0.0, 0.0);
        }

        // Pass 1 (STRICTLY SEQUENTIAL): Frosted Miku-teal translucent ribbon body
        VertexConsumer bodyVc = bufferSource.getBuffer(MikuRenderTypes.TRANSLUCENT_RIBBON);
        for (int i = 0; i < TRAIL_SEGMENTS; i++) {
            float t0 = i / (float) TRAIL_SEGMENTS;
            float t1 = (i + 1) / (float) TRAIL_SEGMENTS;
            float w0 = 0.05F + 0.42F * (t0 * t0) * (1.0F - 0.25F * t0 * t0);
            float w1 = 0.05F + 0.42F * (t1 * t1) * (1.0F - 0.25F * t1 * t1);
            emitRibbonQuad(bodyVc, mat, pts[i], pts[i + 1], sides[i], sides[i + 1], w0, w1, t0, t1,
                    0.22F, 0.88F, 0.84F, 0.56F * (t0 * t0), 0.56F * (t1 * t1));
        }

        // Pass 2 (STRICTLY SEQUENTIAL): Bright glowing cyan-white + sakura-pink outer edge additive core
        VertexConsumer glowVc = bufferSource.getBuffer(MikuRenderTypes.ADDITIVE_RIBBON);
        for (int i = 0; i < TRAIL_SEGMENTS; i++) {
            float t0 = i / (float) TRAIL_SEGMENTS;
            float t1 = (i + 1) / (float) TRAIL_SEGMENTS;
            float w0 = 0.05F + 0.42F * (t0 * t0) * (1.0F - 0.25F * t0 * t0);
            float w1 = 0.05F + 0.42F * (t1 * t1) * (1.0F - 0.25F * t1 * t1);
            float aGlow0 = 0.78F * (t0 * t0);
            float aGlow1 = 0.78F * (t1 * t1);
            emitRibbonQuad(glowVc, mat, pts[i], pts[i + 1], sides[i], sides[i + 1], w0 * 0.62F, w1 * 0.62F, t0, t1,
                    0.74F, 1.00F, 0.98F, aGlow0, aGlow1);
            Vec3 p0Outer = pts[i].add(sides[i].scale(w0 * 0.82F));
            Vec3 p1Outer = pts[i + 1].add(sides[i + 1].scale(w1 * 0.82F));
            emitRibbonQuad(glowVc, mat, p0Outer, p1Outer, sides[i], sides[i + 1], w0 * 0.14F, w1 * 0.14F, t0, t1,
                    1.00F, 0.42F, 0.70F, aGlow0 * 0.62F, aGlow1 * 0.62F);
        }
    }

    private static void emitRibbonQuad(
            VertexConsumer vc, Matrix4f mat,
            Vec3 p0, Vec3 p1, Vec3 s0, Vec3 s1,
            float w0, float w1, float u0, float u1,
            float r, float g, float b, float a0, float a1
    ) {
        Vec3 p0a = p0.add(s0.scale(-w0));
        Vec3 p0b = p0.add(s0.scale(w0));
        Vec3 p1b = p1.add(s1.scale(w1));
        Vec3 p1a = p1.add(s1.scale(-w1));

        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), (float) p0a.x, (float) p0a.y, (float) p0a.z).color(r, g, b, a0).uv(u0, 0.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0.0F, 1.0F, 0.0F).endVertex();
        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), (float) p0b.x, (float) p0b.y, (float) p0b.z).color(r, g, b, a0).uv(u0, 1.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0.0F, 1.0F, 0.0F).endVertex();
        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), (float) p1b.x, (float) p1b.y, (float) p1b.z).color(r, g, b, a1).uv(u1, 1.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0.0F, 1.0F, 0.0F).endVertex();
        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), (float) p1a.x, (float) p1a.y, (float) p1a.z).color(r, g, b, a1).uv(u1, 0.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0.0F, 1.0F, 0.0F).endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(MikuBoomerangBladeEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
