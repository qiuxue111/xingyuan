package com.mikutwinblades.client.renderer;

import com.mikutwinblades.client.accessory.MikuAccessoryClientState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/**
 * Vanilla PlayerRenderer RenderLayer locking the glowing Miku Twin-Tails directly onto PlayerModel.head
 * (100% accurate head yaw/pitch/crouch/swim/elytra tracking on Steve & Alex, including Inventory & Accessory Screen preview!).
 */
public class MikuTwinTailsLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public MikuTwinTailsLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    @Override
    public void render(
            PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
            float partialTick, float ageInTicks, float netHeadYaw, float headPitch
    ) {
        if (!MikuAccessoryClientState.hasTwinTails(player)) {
            return;
        }
        MikuAccessoryClientState.markCurrentCallRenderedByLayer();
        boolean isGuiPreview = Minecraft.getInstance().screen != null;
        int tier = MikuAccessoryClientState.getTwinTailsTier(player);

        poseStack.pushPose();
        this.getParentModel().head.translateAndRotate(poseStack);
        MikuTwinTailsRenderer.renderTwinTails(poseStack, buffer, player, partialTick, tier, isGuiPreview);
        poseStack.popPose();
    }
}
