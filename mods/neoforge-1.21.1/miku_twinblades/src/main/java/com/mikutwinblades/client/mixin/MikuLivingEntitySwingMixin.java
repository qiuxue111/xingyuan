package com.mikutwinblades.client.mixin;

import com.mikutwinblades.item.MikuTwinBladesItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Prevents vanilla sword-chop swing jitter when wielding Miku Twin Tang-Dao · 01
 * so our reverse-grip boomerang windup & catch choreography stays silky-clean.
 */
@Mixin(LivingEntity.class)
public abstract class MikuLivingEntitySwingMixin {
    @Inject(method = "swing(Lnet/minecraft/world/InteractionHand;Z)V", at = @At("HEAD"), cancellable = true)
    private void mikuTwinBlades$suppressVanillaSwing(InteractionHand hand, boolean updateSelf, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (self.level().isClientSide() && self.getMainHandItem().getItem() instanceof MikuTwinBladesItem) {
            ci.cancel();
        }
    }
}
