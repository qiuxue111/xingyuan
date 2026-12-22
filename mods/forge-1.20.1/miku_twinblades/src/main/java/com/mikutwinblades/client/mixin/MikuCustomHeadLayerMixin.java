package com.mikutwinblades.client.mixin;

import com.mikutwinblades.item.MikuTwinBladesItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses vanilla CustomHeadLayer's floating forehead item rendering when Miku Twin Blades
 * is equipped in the Helmet slot, since MikuTwinTailsLayer / MikuEntityRenderDispatcherMixin
 * already renders the glowing twin-tails and autonomous floating twin blades/leeks!
 */
@Mixin(CustomHeadLayer.class)
public abstract class MikuCustomHeadLayerMixin {
    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void mikuTwinBlades$hideRawHeadItem(
            PoseStack poseStack, MultiBufferSource buffer, int packedLight, LivingEntity livingEntity,
            float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks,
            float netHeadYaw, float headPitch, CallbackInfo ci
    ) {
        if (livingEntity != null && livingEntity.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof MikuTwinBladesItem) {
            ci.cancel();
        }
    }
}
