package com.cyrenebow.client.renderer;

import com.cyrenebow.entity.StarlightArrowEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * High-impact luminous 3D projectile renderer for all 4 Starlight Arrow modes:
 * Normal rose/cyan arrow, Enhanced iridescent bloom arrow, Homing petal dart, and Colossal Golden Ultimate Arrow!
 */
public class StarlightArrowRenderer extends EntityRenderer<StarlightArrowEntity> {
    public StarlightArrowRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public void render(
            StarlightArrowEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        int mode = entity.getMode();
        int tier = entity.getTier();
        Vec3 vel = entity.getDeltaMovement();
        float yaw = Mth.lerp(partialTick, entity.yRotO, entity.getYRot());
        float pitch = Mth.lerp(partialTick, entity.xRotO, entity.getXRot());

        poseStack.pushPose();
        // Align +Z with forward velocity direction
        poseStack.mulPose(Axis.YP.rotationDegrees(yaw));
        poseStack.mulPose(Axis.XP.rotationDegrees(-pitch));

        float scale = switch (mode) {
            case StarlightArrowEntity.MODE_ULTIMATE -> 2.85F;
            case StarlightArrowEntity.MODE_ENHANCED -> 1.45F;
            case StarlightArrowEntity.MODE_PETAL_HOMING -> 0.85F;
            default -> 1.05F;
        };
        poseStack.scale(scale, scale, scale);

        Matrix4f mat = poseStack.last().pose();
        VertexConsumer vc = buffer.getBuffer(CyreneRenderTypes.ADDITIVE_VFX);

        int r, g, b;
        if (mode == StarlightArrowEntity.MODE_ULTIMATE) {
            r = 255; g = 224; b = 128; // Blazing champagne-gold starburst (Image 3!)
        } else if (mode == StarlightArrowEntity.MODE_ENHANCED) {
            r = 152; g = 232; b = 255; // Iridescent ice-cyan
        } else if (mode == StarlightArrowEntity.MODE_PETAL_HOMING) {
            r = 248; g = 178; b = 255; // Sakura-orchid petal
        } else if (tier >= 2) {
            r = 188; g = 222; b = 255;
        } else {
            r = 250; g = 148; b = 198; // Rose-pink arrow (Image 1!)
        }

        float len = (mode == StarlightArrowEntity.MODE_ULTIMATE) ? 2.6F : 1.35F;
        float trailLen = (mode == StarlightArrowEntity.MODE_ULTIMATE) ? 7.5F : 2.2F;
        float coreW = (mode == StarlightArrowEntity.MODE_ULTIMATE) ? 0.08F : 0.030F;
        float auraW = (mode == StarlightArrowEntity.MODE_ULTIMATE) ? 0.24F : 0.075F;

        // Luminous arrow shaft & trailing starlight wake (extending along -Z behind the arrow!)
        CyreneBowDrawRenderer.drawBeam3D(mat, vc, 0, 0, len * 0.55F, 0, 0, -trailLen, auraW, r, g, b, 155);
        CyreneBowDrawRenderer.drawBeam3D(mat, vc, 0, 0, len * 0.65F, 0, 0, -trailLen * 0.55F, coreW, 255, 255, 250, 245);

        // Sleek faceted diamond crystal arrowhead at +Z tip (no excess cross-flare!)
        float headZ = len * 0.72F;
        CyreneBowDrawRenderer.drawDiamondHead(mat, vc, 0, 0, headZ + 0.12F, headZ - 0.28F,
                mode == StarlightArrowEntity.MODE_ULTIMATE ? 0.28F : 0.12F,
                r, g, b, 240);

        // Extra violet-cyan outer helical energy ribbons for Ultimate celestial arrow!
        if (mode == StarlightArrowEntity.MODE_ULTIMATE) {
            float spin = (entity.tickCount + partialTick) * 0.55F;
            int steps = 16;
            for (int i = 0; i < steps; i++) {
                float t0 = i / (float) steps;
                float t1 = (i + 1) / (float) steps;
                float z0 = Mth.lerp(t0, headZ - 0.1F, -trailLen * 0.9F);
                float z1 = Mth.lerp(t1, headZ - 0.1F, -trailLen * 0.9F);
                float rad0 = 0.22F + t0 * 0.36F;
                float rad1 = 0.22F + t1 * 0.36F;
                float a0 = spin + t0 * 9.5F;
                float a1 = spin + t1 * 9.5F;
                CyreneBowDrawRenderer.drawBeam3D(
                        mat, vc,
                        Mth.cos(a0) * rad0, Mth.sin(a0) * rad0, z0,
                        Mth.cos(a1) * rad1, Mth.sin(a1) * rad1, z1,
                        0.055F, 198, 152, 255, Math.round(180 * (1.0F - t0))
                );
            }
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(StarlightArrowEntity entity) {
        return ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    }
}
