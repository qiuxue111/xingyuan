package com.fireflysword.client.mixin;

import com.fireflysword.FireflySwordItem;
import com.fireflysword.client.FireflyComboState;
import com.fireflysword.client.FireflyComboState.SwingSnapshot;
import com.fireflysword.client.FireflySlashAnimator;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Full 6-bone 3rd-person two-handed IK sword grip, expressive head whip, and full-body lunge/leap choreography.
 */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin<T extends HumanoidRenderState> {
	@Shadow
	@Final
	public ModelPart head;
	@Shadow
	@Final
	public ModelPart body;
	@Shadow
	@Final
	public ModelPart rightArm;
	@Shadow
	@Final
	public ModelPart leftArm;
	@Shadow
	@Final
	public ModelPart rightLeg;
	@Shadow
	@Final
	public ModelPart leftLeg;

	@Inject(method = "setupAttackAnimation", at = @At("HEAD"), cancellable = true)
	private void fireflySword$cancelVanillaThirdPersonBob(T state, CallbackInfo ci) {
		if (state.swingAnimation <= 0.0F || state.currentSwing == null) {
			return;
		}
		HumanoidArm swingArm = state.currentSwing.hand().asArm(state.mainArm);
		ItemStack held = (swingArm == HumanoidArm.RIGHT) ? state.rightHandItemStack : state.leftHandItemStack;
		if (held != null && held.getItem() instanceof FireflySwordItem) {
			ci.cancel();
		}
	}

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at = @At("TAIL"))
	private void fireflySword$fullBodyThirdPersonPoseAndSlash(T state, CallbackInfo ci) {
		if (state.isFallFlying || state.isVisuallySwimming) {
			return;
		}
		if (state instanceof AvatarRenderState avatarState) {
			SwingSnapshot snap = FireflyComboState.sampleActive(avatarState.id);
			if (snap != null) {
				HumanoidArm swingArm = snap.hand.asArm(state.mainArm);
				ItemStack held = (swingArm == HumanoidArm.RIGHT) ? state.rightHandItemStack : state.leftHandItemStack;
				ItemStack other = (swingArm == HumanoidArm.RIGHT) ? state.leftHandItemStack : state.rightHandItemStack;
				boolean offHandEmpty = (other == null || other.isEmpty());
				if (held != null && held.getItem() instanceof FireflySwordItem) {
					FireflySlashAnimator.checkAndSpawnDelayedVfxById(avatarState.id, snap);
					FireflySlashAnimator.applyThirdPersonSlash(
							avatarState.id,
							this.head, this.body, this.rightArm, this.leftArm, this.rightLeg, this.leftLeg,
							swingArm, offHandEmpty, state.ageScale, state.walkAnimationSpeed, state.isCrouching, snap
					);
					return;
				}
			}
		}

		if (state.isUsingItem) {
			return;
		}
		ItemStack mainStack = state.getMainHandItemStack();
		if (mainStack == null || !(mainStack.getItem() instanceof FireflySwordItem)) {
			return;
		}
		ItemStack offStack = (state.mainArm == HumanoidArm.RIGHT) ? state.leftHandItemStack : state.rightHandItemStack;
		boolean offHandEmpty = (offStack == null || offStack.isEmpty());
		FireflySlashAnimator.applyThirdPersonIdlePose(
				this.head, this.body, this.rightArm, this.leftArm, this.rightLeg, this.leftLeg,
				state.mainArm, offHandEmpty, state.ageScale, state.walkAnimationSpeed, state.isCrouching
		);
	}
}
