package com.fireflysword.client.mixin;

import com.fireflysword.client.FireflySlashAnimator;
import com.fireflysword.core.FireflySwingState;
import com.fireflysword.core.FireflySwingState.SwingSnapshot;
import com.fireflysword.item.FireflySwordItem;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MC 1.21.1 3rd-person full 6-bone two-handed IK + expressive head whip + full-body lunge/leap.
 * Resets custom part transforms cleanly on HEAD of setupAnim so MC 1.21.1 (which does not auto-reset
 * body.x / body.z / head.zRot / leg.yRot) NEVER accumulates offsets across frames!
 */
@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin<T extends LivingEntity> {
	@Unique
	private static final Set<Integer> FIREFLY_DIRTY_ENTITIES = ConcurrentHashMap.newKeySet();

	@Shadow
	@Final
	public ModelPart head;
	@Shadow
	@Final
	public ModelPart hat;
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

	@Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("HEAD"))
	private void fireflySword$resetCustomPartTransforms(
			T entity,
			float limbSwing,
			float limbSwingAmount,
			float ageInTicks,
			float netHeadYaw,
			float headPitch,
			CallbackInfo ci) {
		if (FireflySlashAnimator.isRenderingFirstPersonHand) {
			return;
		}
		if (FIREFLY_DIRTY_ENTITIES.remove(entity.getId())) {
			this.head.resetPose();
			this.hat.resetPose();
			this.body.resetPose();
			this.rightArm.resetPose();
			this.leftArm.resetPose();
			this.rightLeg.resetPose();
			this.leftLeg.resetPose();
		}
	}

	@Inject(method = "setupAttackAnimation", at = @At("HEAD"), cancellable = true)
	private void fireflySword$cancelVanillaThirdPersonBob(T entity, float ageInTicks, CallbackInfo ci) {
		if (entity.swingingArm == null) {
			return;
		}
		ItemStack held = entity.getItemInHand(entity.swingingArm);
		if (held.getItem() instanceof FireflySwordItem) {
			ci.cancel();
		}
	}

	@Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
	private void fireflySword$fullBodyThirdPersonPoseAndSlash(
			T entity,
			float limbSwing,
			float limbSwingAmount,
			float ageInTicks,
			float netHeadYaw,
			float headPitch,
			CallbackInfo ci) {
		if (FireflySlashAnimator.isRenderingFirstPersonHand || entity.isFallFlying() || entity.isVisuallySwimming()) {
			return;
		}

		// Runs ONLY when Vanilla HumanoidModel / PlayerModel renders (YSM cancels RenderPlayerEvent.Pre so YSM players
		// automatically use YSM's own sword animations, while Vanilla Steve/Alex always get our full 6-bone rig!).
		SwingSnapshot snap = FireflySwingState.sampleActive(entity.getId());
		if (snap != null) {
			InteractionHand hand = snap.offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
			ItemStack held = entity.getItemInHand(hand);
			if (held.getItem() instanceof FireflySwordItem) {
				FireflySlashAnimator.checkAndSpawnDelayedVfx(entity, snap);
				FIREFLY_DIRTY_ENTITIES.add(entity.getId());
				HumanoidArm mainArm = entity.getMainArm();
				HumanoidArm swingArm = snap.offHand ? mainArm.getOpposite() : mainArm;
				ItemStack other = entity.getItemInHand(snap.offHand ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
				boolean offHandEmpty = other.isEmpty();
				FireflySlashAnimator.applyThirdPersonSlash(
						entity.getId(),
						this.head, this.body, this.rightArm, this.leftArm, this.rightLeg, this.leftLeg,
						swingArm, offHandEmpty, limbSwingAmount, entity.isCrouching(), snap
				);
				this.hat.copyFrom(this.head);
				return;
			}
		}

		if (entity.isUsingItem()) {
			return;
		}
		ItemStack mainStack = entity.getMainHandItem();
		if (!(mainStack.getItem() instanceof FireflySwordItem)) {
			return;
		}
		FIREFLY_DIRTY_ENTITIES.add(entity.getId());
		boolean offHandEmpty = entity.getOffhandItem().isEmpty();
		FireflySlashAnimator.applyThirdPersonIdlePose(
				this.head, this.body, this.rightArm, this.leftArm, this.rightLeg, this.leftLeg,
				entity.getMainArm(), offHandEmpty, limbSwingAmount, entity.isCrouching()
		);
		this.hat.copyFrom(this.head);
	}
}
