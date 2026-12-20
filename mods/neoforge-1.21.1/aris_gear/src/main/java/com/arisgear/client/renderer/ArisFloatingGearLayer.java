package com.arisgear.client.renderer;

import com.arisgear.flight.ArisClientState;
import com.arisgear.flight.ArisFlightController;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/**
 * Vanilla PlayerRenderer RenderLayer for Steve Floating Mode.
 * Converts Minecraft's inverted PlayerModel PoseStack cleanly back into our upright MC block space
 * (+X left, +Y up, +Z forward, feet y=0) via exact proper rotation (det=+1, zero negative scale).
 */
public final class ArisFloatingGearLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public ArisFloatingGearLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    @Override
    public void render(
            PoseStack poseStack,
            MultiBufferSource buffers,
            int packedLight,
            AbstractClientPlayer player,
            float limbSwing,
            float limbSwingAmount,
            float partialTick,
            float ageInTicks,
            float netHeadYaw,
            float headPitch
    ) {
        if (player.isInvisible()) return;
        if (!ArisFlightController.hasAnyArmor(player)) return;
        // Aris Avatar Mode renders full character + fitted gear in RenderPlayerEvent.Pre instead
        if (ArisClientState.get(player.getId()).arisAvatarMode()) return;

        poseStack.pushPose();
        // Exact inverse of LivingEntityRenderer's PlayerModel transform:
        // 1. Shift from head-24px origin down to player feet
        poseStack.translate(0.0F, 1.501F, 0.0F);
        // 2. Undo vanilla 0.9375 (15/16) PlayerRenderer scale back to true 1.0 block units
        float invScale = 1.0F / 0.9375F;
        poseStack.scale(invScale, invScale, invScale);
        // 3. Rotate +180 deg around X -> restores +Y up, +Z forward, +X left with determinant +1!
        poseStack.mulPose(Axis.XP.rotationDegrees(180.0F));

        ArisGearRenderers.renderSteveFloatingGear(
                player, poseStack, buffers, packedLight, partialTick, netHeadYaw, headPitch
        );
        poseStack.popPose();
    }
}
