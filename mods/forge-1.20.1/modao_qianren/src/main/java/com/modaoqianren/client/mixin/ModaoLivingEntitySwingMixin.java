package com.modaoqianren.client.mixin;

import com.modaoqianren.core.ModaoClientState;
import com.modaoqianren.core.ModaoSwingState;
import com.modaoqianren.item.ModaoQianrenItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks LivingEntity#swing on client to trigger our 3-hit fast/slow Tang-dao slash combo cleanly!
 * Skips when blade is currently shattered so skill animations are never interrupted by a melee swing.
 */
@Mixin(LivingEntity.class)
public abstract class ModaoLivingEntitySwingMixin {
    @Inject(method = "swing(Lnet/minecraft/world/InteractionHand;Z)V", at = @At("HEAD"))
    private void modaoQianren$onSwing(InteractionHand hand, boolean updateSelf, CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!self.level().isClientSide()) {
            return;
        }
        if (!(self.getItemInHand(hand).getItem() instanceof ModaoQianrenItem)) {
            return;
        }
        if (ModaoClientState.isActivelyShattered(self.getId())
                || ModaoClientState.resolveActiveSwarm(self.level(), self.getId()) != null) {
            return;
        }
        ModaoSwingState.triggerNormalSwing(self.getId(), hand == InteractionHand.OFF_HAND);
    }
}
