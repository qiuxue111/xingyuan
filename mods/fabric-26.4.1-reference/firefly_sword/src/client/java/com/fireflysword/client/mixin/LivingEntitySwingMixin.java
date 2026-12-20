package com.fireflysword.client.mixin;

import com.fireflysword.FireflySwordItem;
import com.fireflysword.client.FireflyComboState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hooks LivingEntity#swing at HEAD (before vanilla's SwingState.startIfAble rejects rapid clicks!)
 * and arms our high-FPS swing engine + delayed cut-launch VFX latch.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntitySwingMixin {
	@Inject(
			method = "swing(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/component/SwingAnimation;Z)Z",
			at = @At("HEAD")
	)
	private void fireflySword$triggerHighFpsSwing(
			InteractionHand hand,
			SwingAnimation animation,
			boolean sendToSelf,
			CallbackInfoReturnable<Boolean> cir) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (!self.level().isClientSide()) {
			return;
		}
		if (!(self.getItemInHand(hand).getItem() instanceof FireflySwordItem)) {
			return;
		}
		int duration = animation != null ? animation.duration() : 11;
		boolean forceHeavy = self.isShiftKeyDown();
		FireflyComboState.onSwingTriggered(self.getId(), hand, duration, forceHeavy);
	}
}
