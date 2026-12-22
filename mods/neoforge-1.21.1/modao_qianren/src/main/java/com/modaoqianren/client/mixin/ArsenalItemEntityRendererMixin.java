package com.modaoqianren.client.mixin;

import com.modaoqianren.client.renderer.ArsenalGroundedDropRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Zero-inner-class ItemEntityRenderer mixin delegating grounded 3D drop rendering of all
 * Star Rail / Thousand Blades Arsenal weapons to ArsenalGroundedDropRenderer.
 */
@Mixin(ItemEntityRenderer.class)
public abstract class ArsenalItemEntityRendererMixin extends EntityRenderer<ItemEntity> {
    @Shadow
    @Final
    private ItemRenderer itemRenderer;

    protected ArsenalItemEntityRendererMixin(EntityRendererProvider.Context context) {
        super(context);
    }

    @Inject(
            method = "render(Lnet/minecraft/world/entity/item/ItemEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void arsenal$renderGrounded3DWeapon(
            ItemEntity entity, float entityYaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            CallbackInfo ci
    ) {
        if (ArsenalGroundedDropRenderer.tryRender(this.itemRenderer, entity, partialTicks, poseStack, buffer, packedLight)) {
            super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
            ci.cancel();
        }
    }
}
