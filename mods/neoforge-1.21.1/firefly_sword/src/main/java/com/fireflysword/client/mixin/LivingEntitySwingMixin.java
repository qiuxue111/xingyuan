package com.fireflysword.client.mixin;

import com.fireflysword.core.FireflySwingState;
import com.fireflysword.item.FireflySwordItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks LivingEntity#swing(InteractionHand, boolean) at HEAD so rapid clicks NEVER lose animations
 * and automatically alternate between Fast Light Slashes (快挥) and Slow Heavy Cleaves (慢挥).
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntitySwingMixin {
	@Inject(method = "swing(Lnet/minecraft/world/InteractionHand;Z)V", at = @At("HEAD"))
	private void fireflySword$triggerHighFpsSwing(InteractionHand hand, boolean updateSelf, CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (!self.level().isClientSide()) {
			return;
		}
		if (!(self.getItemInHand(hand).getItem() instanceof FireflySwordItem)) {
			return;
		}
		FireflySwingState.onSwingTriggered(
				self.getId(),
				hand == InteractionHand.OFF_HAND,
				false,
				self.isShiftKeyDown()
		);
	}
}
