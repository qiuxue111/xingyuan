package com.castoricescythe.client.mixin;

import com.castoricescythe.core.CastoriceSwingState;
import com.castoricescythe.item.CastoriceScytheItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks LivingEntity#swing(InteractionHand, boolean) on the client to drive the 2-hit fast/slow scythe combo.
 * World-space 3D slash VFX is fired via CastoriceSlashAnimator.checkAndSendDelayedSwingVfx at exact cut onset
 * (p >= windupEnd) so the curved scythe blade and VFX ribbon carve together in lockstep!
 */
@Mixin(LivingEntity.class)
public abstract class CastoriceLivingEntitySwingMixin {
    @Inject(method = "swing(Lnet/minecraft/world/InteractionHand;Z)V", at = @At("HEAD"))
    private void castoriceScythe$onSwing(InteractionHand hand, boolean updateSelf, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide()) {
            return;
        }
        if (!(self.getItemInHand(hand).getItem() instanceof CastoriceScytheItem)) {
            return;
        }
        boolean offHand = (hand == InteractionHand.OFF_HAND);
        CastoriceSwingState.triggerNormalSwing(self.getId(), offHand);
    }
}
