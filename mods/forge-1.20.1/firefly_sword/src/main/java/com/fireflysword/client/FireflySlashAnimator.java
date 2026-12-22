package com.fireflysword.client;

import com.fireflysword.core.FireflySwingState;
import com.fireflysword.core.FireflySwingState.SwingSnapshot;
import com.fireflysword.core.KeyframeTrack;
import com.fireflysword.core.KeyframeTrack.Ease;
import com.fireflysword.core.KeyframeTrack.Key;
import com.fireflysword.particle.FireflySlashParticleOptions;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * MC 1.21.1 NeoForge client animator wired to our version-independent core (KeyframeTrack + FireflySwingState):
 *  - 1st-person calibrated hand-on-grip + razor-edge fast/slow slash-plane rig
 *  - 3rd-person analytical two-handed IK grip + expressive 3-axis head whip + 6-bone full-body lunge/leap
 *  - Delayed cut-launch 3D crescent VFX synchronized to crosshair (1P) or torso yBodyRot (3P)
 */
public final class FireflySlashAnimator {
	/** Guard flag so PlayerRenderer#renderHand's internal setupAnim call never runs 3rd-person posing on the 1st-person arm! */
	public static boolean isRenderingFirstPersonHand = false;

	private FireflySlashAnimator() {
	}

	// =========================================================================
	// 1. FIRST-PERSON SPRING INERTIA + CALIBRATED HAND-ON-HILT GRIP
	// =========================================================================
	private static float prevYaw = 0.0F;
	private static float prevPitch = 0.0F;
	private static float springYaw = 0.0F;
	private static float springPitch = 0.0F;
	private static float velYaw = 0.0F;
	private static float velPitch = 0.0F;
	private static long lastFrameNanos = 0L;

	public static void applyFirstPersonIdleAndSway(PoseStack poseStack, LocalPlayer player, int armSign, boolean isSwinging) {
		long now = System.nanoTime();
		float dt = (lastFrameNanos == 0L) ? 0.016F : KeyframeTrack.clamp((now - lastFrameNanos) / 1.0E9F, 0.001F, 0.05F);
		lastFrameNanos = now;

		float curYaw = player.getYRot();
		float curPitch = player.getXRot();
		float dYaw = Mth.wrapDegrees(curYaw - prevYaw);
		float dPitch = curPitch - prevPitch;
		prevYaw = curYaw;
		prevPitch = curPitch;

		velYaw += (-dYaw * 0.50F) * 28.0F * dt;
		velPitch += (-dPitch * 0.42F) * 28.0F * dt;
		velYaw -= springYaw * 95.0F * dt;
		velPitch -= springPitch * 95.0F * dt;
		float damp = (float) Math.pow(0.08, dt);
		velYaw *= damp;
		velPitch *= damp;
		springYaw = KeyframeTrack.clamp(springYaw + velYaw * dt, -12.0F, 12.0F);
		springPitch = KeyframeTrack.clamp(springPitch + velPitch * dt, -9.0F, 9.0F);

		float s = (float) armSign;
		float timeSec = (float) ((now / 1.0E9) % 1000.0);
		float breathe = Mth.sin(timeSec * 2.1F) * 0.011F;
		float swayScale = isSwinging ? 0.18F : 1.0F;

		poseStack.translate(
				(springYaw * 0.0042F) * swayScale,
				(breathe + springPitch * 0.0032F) * swayScale,
				0.0F
		);
		poseStack.mulPose(Axis.YP.rotationDegrees((springYaw * 0.78F - 9.0F * s) * swayScale));
		poseStack.mulPose(Axis.XP.rotationDegrees((springPitch * 0.65F - 4.0F) * swayScale));
		poseStack.mulPose(Axis.ZP.rotationDegrees((-springYaw * 0.40F + 5.0F * s) * swayScale));
	}

	public static void applyFirstPersonHandGripTransform(PoseStack poseStack, int armSign) {
		float s = (float) armSign;
		poseStack.translate(0.160F * s, -0.098F, 0.043F);
		poseStack.mulPose(Axis.YP.rotationDegrees(24.0F * s));
		poseStack.mulPose(Axis.XP.rotationDegrees(116.0F));
		poseStack.mulPose(Axis.ZP.rotationDegrees(180.0F));
		poseStack.scale(0.62F, 0.62F, 0.62F);
		poseStack.translate(0.365F * s, -0.656F, 0.0F);
	}

	// =========================================================================
	// 2. FIRST-PERSON RAZOR-EDGE SLASH-PLANE RIG (FAST & SLOW)
	// =========================================================================
	private record FpSlashProfile(
			float planeRollDeg,
			float sweepStartDeg,
			float sweepEndDeg,
			float tx0, float tx1,
			float ty0, float ty1,
			float tz0, float tz1,
			float windupEnd,
			float cutEnd,
			float holdEnd,
			float arcForwardPush
	) {}

	private static final FpSlashProfile FP_SLOW_C1 = new FpSlashProfile(
			-60.0F, +18.0F, -142.0F,
			+0.12F, -0.88F, +0.16F, -0.26F, -0.02F, -0.18F,
			0.25F, 0.58F, 0.74F, -0.10F
	);
	private static final FpSlashProfile FP_SLOW_C2 = new FpSlashProfile(
			+118.0F, +18.0F, -140.0F,
			-0.82F, +0.12F, -0.24F, +0.16F, -0.06F, -0.18F,
			0.25F, 0.58F, 0.74F, -0.10F
	);
	private static final FpSlashProfile FP_SLOW_C3 = new FpSlashProfile(
			-6.0F, +30.0F, -124.0F,
			-0.38F, -0.44F, +0.24F, -0.38F, -0.04F, -0.26F,
			0.28F, 0.60F, 0.76F, -0.12F
	);
	private static final FpSlashProfile FP_SKILL_WAVE = new FpSlashProfile(
			-84.0F, +24.0F, -150.0F,
			+0.18F, -0.94F, +0.02F, -0.12F, -0.02F, -0.24F,
			0.24F, 0.56F, 0.74F, -0.14F
	);

	private static final FpSlashProfile FP_FAST_C1 = new FpSlashProfile(
			-64.0F, +6.0F, -126.0F,
			+0.06F, -0.78F, +0.08F, -0.22F, -0.04F, -0.16F,
			0.14F, 0.60F, 0.74F, -0.08F
	);
	private static final FpSlashProfile FP_FAST_C2 = new FpSlashProfile(
			+114.0F, +6.0F, -124.0F,
			-0.72F, +0.06F, -0.20F, +0.10F, -0.06F, -0.16F,
			0.14F, 0.60F, 0.74F, -0.08F
	);
	private static final FpSlashProfile FP_FAST_C3 = new FpSlashProfile(
			-36.0F, +14.0F, -126.0F,
			-0.14F, -0.64F, +0.16F, -0.30F, -0.04F, -0.18F,
			0.16F, 0.62F, 0.76F, -0.09F
	);

	private static Quaternionf buildSlashPlaneQuat(float planeRollDeg, float sweepDeg, float s) {
		return new Quaternionf()
				.rotateZ((float) Math.toRadians(planeRollDeg * s))
				.rotateX((float) Math.toRadians(sweepDeg))
				.rotateY((float) Math.toRadians(90.0F * s))
				.rotateZ((float) Math.toRadians(-10.0F * s))
				.rotateY((float) Math.toRadians(-70.0F * s))
				.rotateX((float) Math.toRadians(12.0F));
	}

	public static void applyFirstPersonSlash(PoseStack poseStack, int entityId, int armSign, SwingSnapshot snap) {
		float s = (float) armSign;
		float p = snap.progress;

		FpSlashProfile prof = switch (snap.combo) {
			case FireflySwingState.COMBO_REVERSE_UP -> snap.fast ? FP_FAST_C2 : FP_SLOW_C2;
			case FireflySwingState.COMBO_OVERHEAD_CLEAVE -> snap.fast ? FP_FAST_C3 : FP_SLOW_C3;
			case FireflySwingState.COMBO_SKILL_WAVE -> FP_SKILL_WAVE;
			default -> snap.fast ? FP_FAST_C1 : FP_SLOW_C1;
		};

		Vector3f targetPos = new Vector3f();
		Quaternionf targetRot;
		Quaternionf identity = new Quaternionf();

		if (p < prof.windupEnd) {
			float u = KeyframeTrack.ease(p / prof.windupEnd, Ease.IN_OUT_CUBIC);
			targetPos.set(prof.tx0 * u, prof.ty0 * u, prof.tz0 * u);
			Quaternionf startQ = buildSlashPlaneQuat(prof.planeRollDeg, prof.sweepStartDeg, s);
			targetRot = new Quaternionf(identity).slerp(startQ, u);
		} else if (p < prof.cutEnd) {
			float u = KeyframeTrack.ease((p - prof.windupEnd) / (prof.cutEnd - prof.windupEnd), Ease.IN_OUT_CUBIC);
			float sweep = Mth.lerp(u, prof.sweepStartDeg, prof.sweepEndDeg);
			float arcPush = Mth.sin(u * Mth.PI) * prof.arcForwardPush;
			targetPos.set(
					Mth.lerp(u, prof.tx0, prof.tx1),
					Mth.lerp(u, prof.ty0, prof.ty1),
					Mth.lerp(u, prof.tz0, prof.tz1) + arcPush
			);
			targetRot = buildSlashPlaneQuat(prof.planeRollDeg, sweep, s);
		} else if (p < prof.holdEnd) {
			float u = KeyframeTrack.ease((p - prof.cutEnd) / (prof.holdEnd - prof.cutEnd), Ease.OUT_QUAD);
			float overshoot = snap.fast ? -5.0F : -9.0F;
			float sweep = prof.sweepEndDeg + overshoot * u;
			targetPos.set(
					prof.tx1 + (prof.tx1 - prof.tx0) * 0.04F * u,
					prof.ty1 + (prof.ty1 - prof.ty0) * 0.04F * u,
					prof.tz1 + 0.02F * u
			);
			targetRot = buildSlashPlaneQuat(prof.planeRollDeg, sweep, s);
		} else {
			float u = KeyframeTrack.ease((p - prof.holdEnd) / (1.0F - prof.holdEnd), Ease.SMOOTHERSTEP);
			float overshoot = snap.fast ? -5.0F : -9.0F;
			float endX = prof.tx1 + (prof.tx1 - prof.tx0) * 0.04F;
			float endY = prof.ty1 + (prof.ty1 - prof.ty0) * 0.04F;
			float endZ = prof.tz1 + 0.02F;
			targetPos.set(endX * (1.0F - u), endY * (1.0F - u), endZ * (1.0F - u));
			Quaternionf endQ = buildSlashPlaneQuat(prof.planeRollDeg, prof.sweepEndDeg + overshoot, s);
			targetRot = new Quaternionf(endQ).slerp(identity, u);
		}

		Vector3f finalPos;
		Quaternionf finalRot;
		if (snap.blendAlpha < 1.0F) {
			float b = KeyframeTrack.ease(snap.blendAlpha, Ease.SMOOTHERSTEP);
			finalPos = new Vector3f(snap.fromFpPos).lerp(targetPos, b);
			finalRot = new Quaternionf(snap.fromFpRot).slerp(targetRot, b);
		} else {
			finalPos = targetPos;
			finalRot = targetRot;
		}

		FireflySwingState.recordLiveFirstPersonPose(entityId, finalPos, finalRot);

		poseStack.translate(finalPos.x * s, finalPos.y, finalPos.z);
		poseStack.mulPose(finalRot);
	}

	// =========================================================================
	// 3. THIRD-PERSON CONNECTED JOINTS + TWO-HANDED IK + HEAD WHIP + FULL-BODY
	// =========================================================================
	private static void solveConnectedJoints(
			ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm,
			ModelPart rightLeg, ModelPart leftLeg,
			float rootShiftX, float rootShiftY, float rootShiftZ,
			float hipYaw) {
		body.x = rootShiftX;
		body.y += rootShiftY;
		body.z = rootShiftZ;

		head.x = body.x;
		head.y = body.y;
		head.z = body.z;

		Quaternionf bodyQ = new Quaternionf().rotationZYX(body.zRot, body.yRot, body.xRot);

		Vector3f rShoulder = new Vector3f(-5.0F, 2.0F, 0.0F).rotate(bodyQ);
		Vector3f lShoulder = new Vector3f(+5.0F, 2.0F, 0.0F).rotate(bodyQ);
		rightArm.x = body.x + rShoulder.x;
		rightArm.y = body.y + rShoulder.y;
		rightArm.z = body.z + rShoulder.z;
		leftArm.x = body.x + lShoulder.x;
		leftArm.y = body.y + lShoulder.y;
		leftArm.z = body.z + lShoulder.z;

		Vector3f pelvis = new Vector3f(0.0F, 12.0F, 0.0F).rotate(bodyQ);
		float hipX = body.x + pelvis.x;
		float hipY = body.y + pelvis.y;
		float hipZ = body.z + pelvis.z;
		float legHalf = 1.9F;
		float cosH = Mth.cos(hipYaw);
		float sinH = Mth.sin(hipYaw);

		rightLeg.x = hipX - cosH * legHalf;
		rightLeg.y = hipY;
		rightLeg.z = hipZ + sinH * legHalf;
		leftLeg.x = hipX + cosH * legHalf;
		leftLeg.y = hipY;
		leftLeg.z = hipZ - sinH * legHalf;
	}

	private static void solveOffHandGripIK(
			ModelPart mainPart, ModelPart offPart,
			float s, float itemPitchXDeg, float itemRollYDeg) {
		Vector3f p = new Vector3f(0.0F, (-8.5F - 8.0F) * 0.76F, 0.0F);
		p.rotateY((float) Math.toRadians(90.0F * s));
		p.add(0.0F, 10.8F, 1.8F);
		Quaternionf itemExtra = new Quaternionf()
				.rotateX((float) Math.toRadians(itemPitchXDeg))
				.rotateY((float) Math.toRadians(itemRollYDeg * s));
		p.rotate(itemExtra);
		p.add(1.0F * s, 2.0F, -10.0F);
		Quaternionf handBase = new Quaternionf()
				.rotateX((float) Math.toRadians(-90.0F))
				.rotateY((float) Math.toRadians(180.0F));
		p.rotate(handBase);

		Quaternionf mainQ = new Quaternionf().rotationZYX(mainPart.zRot, mainPart.yRot, mainPart.xRot);
		p.rotate(mainQ);
		float targetX = mainPart.x + p.x;
		float targetY = mainPart.y + p.y;
		float targetZ = mainPart.z + p.z;

		float dx = targetX - offPart.x;
		float dy = targetY - offPart.y;
		float dz = targetZ - offPart.z;
		float dist = Mth.sqrt(dx * dx + dy * dy + dz * dz);
		if (dist < 1.0E-4F) {
			return;
		}
		float ux = dx / dist;
		float uy = dy / dist;
		float uz = dz / dist;

		offPart.xRot = -(float) Math.acos(KeyframeTrack.clamp(uy, -1.0F, 1.0F));
		offPart.yRot = (float) Mth.atan2(-ux, -uz);
		offPart.zRot = 0.0F;

		float protract = KeyframeTrack.clamp(dist - 9.6F, 0.0F, 2.6F);
		offPart.x += ux * protract;
		offPart.y += uy * protract;
		offPart.z += uz * protract;
	}

	public static void applyThirdPersonIdlePose(
			ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm,
			ModelPart rightLeg, ModelPart leftLeg,
			HumanoidArm mainArm, boolean offHandEmpty, float walkSpeed, boolean isCrouching) {
		float s = (mainArm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
		ModelPart mainPart = (mainArm == HumanoidArm.RIGHT) ? rightArm : leftArm;
		ModelPart offPart = (mainArm == HumanoidArm.RIGHT) ? leftArm : rightArm;
		ModelPart leadLeg = (mainArm == HumanoidArm.RIGHT) ? leftLeg : rightLeg;
		ModelPart trailLeg = (mainArm == HumanoidArm.RIGHT) ? rightLeg : leftLeg;

		float timeSec = (float) ((System.nanoTime() / 1.0E9) % 1000.0);
		float breathe = Mth.sin(timeSec * 2.3F);
		float standFactor = KeyframeTrack.clamp(1.0F - walkSpeed * 2.2F, 0.0F, 1.0F);
		float crouchExtra = isCrouching ? 0.25F : 0.0F;

		body.yRot = (+0.20F + breathe * 0.03F) * s;
		body.xRot += (0.04F + breathe * 0.025F) * standFactor;
		body.zRot = (+0.025F + breathe * 0.018F) * s * standFactor;

		float sinkY = isCrouching ? 0.0F : (0.30F + breathe * 0.22F) * standFactor;
		solveConnectedJoints(head, body, rightArm, leftArm, rightLeg, leftLeg,
				0.0F, sinkY, 0.0F, body.yRot * 0.55F);

		head.xRot += breathe * 0.040F * standFactor;
		head.zRot += breathe * 0.028F * s * standFactor;

		mainPart.xRot = -0.78F + breathe * 0.045F + crouchExtra;
		mainPart.yRot = (offHandEmpty ? -0.38F : +0.18F) * s;
		mainPart.zRot = (+0.08F + breathe * 0.02F) * s;

		if (offHandEmpty) {
			solveOffHandGripIK(mainPart, offPart, s, -12.0F, +10.0F);
		} else {
			offPart.xRot = -0.82F - breathe * 0.04F + crouchExtra;
			offPart.yRot = -0.54F * s;
			offPart.zRot = (-0.14F - breathe * 0.02F) * s;
		}

		if (standFactor > 0.02F) {
			leadLeg.xRot += -0.10F * standFactor;
			leadLeg.yRot += -0.10F * s * standFactor;
			leadLeg.zRot += +0.05F * s * standFactor;

			trailLeg.xRot += +0.12F * standFactor;
			trailLeg.yRot += +0.14F * s * standFactor;
			trailLeg.zRot += -0.05F * s * standFactor;
		}
	}

	private static final KeyframeTrack C1_SLOW_A = new KeyframeTrack(
			Key.posRot(0.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.LINEAR),
			Key.posRot(0.25F, -2.04F, +0.42F, -0.18F, +0.78F, -0.22F, +0.26F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.56F, -0.82F, -1.48F, +0.22F, -0.98F, +0.42F, -0.28F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.74F, -0.78F, -1.52F, +0.24F, -1.04F, +0.38F, -0.26F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.SMOOTHERSTEP)
	);
	private static final KeyframeTrack C1_SLOW_B = new KeyframeTrack(
			Key.posRot(0.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.LINEAR),
			Key.posRot(0.25F, -1.48F, -0.32F, -2.20F, +1.80F, +3.40F, 0.14F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.56F, +0.78F, +0.58F, +1.80F, +2.60F, -4.40F, 0.18F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.74F, +0.72F, +0.52F, +1.60F, +2.40F, -4.10F, 0.16F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.SMOOTHERSTEP)
	);
	private static final KeyframeTrack C1_SLOW_C = new KeyframeTrack(
			Key.posRot(0.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.LINEAR),
			Key.posRot(0.25F, -0.32F, +0.62F, -0.18F, +0.34F, -0.20F, +0.22F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.56F, -0.84F, +0.88F, -0.26F, -0.36F, +0.34F, -0.26F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.74F, -0.80F, +0.84F, -0.24F, -0.38F, +0.30F, -0.24F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.SMOOTHERSTEP)
	);

	private static final KeyframeTrack C1_FAST_A = new KeyframeTrack(
			Key.posRot(0.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.LINEAR),
			Key.posRot(0.14F, -1.88F, +0.32F, -0.14F, +0.58F, -0.14F, +0.18F, Ease.IN_OUT_QUAD),
			Key.posRot(0.60F, -0.88F, -1.32F, +0.18F, -0.82F, +0.30F, -0.22F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.75F, -0.84F, -1.36F, +0.20F, -0.86F, +0.26F, -0.20F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.SMOOTHERSTEP)
	);
	private static final KeyframeTrack C1_FAST_B = new KeyframeTrack(
			Key.posRot(0.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.LINEAR),
			Key.posRot(0.14F, -1.25F, -0.25F, -1.40F, +1.20F, +2.00F, 0.10F, Ease.IN_OUT_QUAD),
			Key.posRot(0.60F, +0.55F, +0.44F, +1.20F, +1.85F, -3.10F, 0.14F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.75F, +0.50F, +0.40F, +1.05F, +1.70F, -2.85F, 0.12F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.SMOOTHERSTEP)
	);
	private static final KeyframeTrack C1_FAST_C = new KeyframeTrack(
			Key.posRot(0.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.LINEAR),
			Key.posRot(0.14F, -0.26F, +0.46F, -0.14F, +0.24F, -0.14F, +0.16F, Ease.IN_OUT_QUAD),
			Key.posRot(0.60F, -0.66F, +0.68F, -0.20F, -0.28F, +0.24F, -0.20F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.75F, -0.62F, +0.64F, -0.18F, -0.28F, +0.22F, -0.18F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.SMOOTHERSTEP)
	);

	private static final KeyframeTrack C2_SLOW_A = new KeyframeTrack(
			Key.posRot(0.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.LINEAR),
			Key.posRot(0.25F, -0.74F, -1.42F, +0.20F, -0.92F, +0.34F, -0.26F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.56F, -2.08F, +0.46F, -0.20F, +0.88F, -0.24F, +0.28F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.74F, -2.14F, +0.50F, -0.22F, +0.92F, -0.22F, +0.26F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.SMOOTHERSTEP)
	);
	private static final KeyframeTrack C2_SLOW_B = new KeyframeTrack(
			Key.posRot(0.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.LINEAR),
			Key.posRot(0.25F, -0.55F, -0.45F, +2.80F, +3.00F, +1.50F, 0.14F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.56F, +0.68F, +0.64F, -2.20F, -1.80F, -3.80F, 0.18F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.74F, +0.62F, +0.58F, -2.00F, -1.40F, -3.50F, 0.16F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.SMOOTHERSTEP)
	);
	private static final KeyframeTrack C2_SLOW_C = new KeyframeTrack(
			Key.posRot(0.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.LINEAR),
			Key.posRot(0.25F, -0.68F, +0.64F, -0.22F, -0.38F, +0.30F, -0.24F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.56F, +0.82F, -0.86F, +0.24F, +0.38F, -0.34F, +0.26F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.74F, +0.78F, -0.82F, +0.22F, +0.36F, -0.30F, +0.24F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.SMOOTHERSTEP)
	);

	private static final KeyframeTrack C2_FAST_A = new KeyframeTrack(
			Key.posRot(0.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.LINEAR),
			Key.posRot(0.14F, -0.80F, -1.26F, +0.16F, -0.78F, +0.24F, -0.20F, Ease.IN_OUT_QUAD),
			Key.posRot(0.60F, -1.94F, +0.38F, -0.18F, +0.70F, -0.16F, +0.22F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.75F, -1.98F, +0.42F, -0.20F, +0.74F, -0.14F, +0.20F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.SMOOTHERSTEP)
	);
	private static final KeyframeTrack C2_FAST_B = new KeyframeTrack(
			Key.posRot(0.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.LINEAR),
			Key.posRot(0.14F, -0.58F, -0.32F, +1.80F, +1.90F, +0.90F, 0.10F, Ease.IN_OUT_QUAD),
			Key.posRot(0.60F, +0.48F, +0.48F, -1.50F, -0.80F, -2.80F, 0.14F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.75F, +0.44F, +0.44F, -1.35F, -0.60F, -2.55F, 0.12F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.SMOOTHERSTEP)
	);
	private static final KeyframeTrack C2_FAST_C = new KeyframeTrack(
			Key.posRot(0.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.LINEAR),
			Key.posRot(0.14F, -0.46F, +0.44F, -0.16F, -0.26F, +0.20F, -0.18F, Ease.IN_OUT_QUAD),
			Key.posRot(0.60F, +0.64F, -0.68F, +0.18F, +0.28F, -0.24F, +0.20F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.75F, +0.60F, -0.64F, +0.16F, +0.26F, -0.22F, +0.18F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.SMOOTHERSTEP)
	);

	private static final KeyframeTrack C3_SLOW_A = new KeyframeTrack(
			Key.posRot(0.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.LINEAR),
			Key.posRot(0.28F, -2.85F, -0.22F, -0.05F, +0.12F, -0.34F, +0.04F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.60F, -0.52F, -0.55F, +0.08F, -0.18F, +0.54F, -0.06F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.76F, -0.48F, -0.58F, +0.10F, -0.22F, +0.50F, -0.06F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.SMOOTHERSTEP)
	);
	private static final KeyframeTrack C3_SLOW_B = new KeyframeTrack(
			Key.posRot(0.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.LINEAR),
			Key.posRot(0.28F, -2.82F, +0.08F, -0.40F, -5.20F, +1.60F, 0.10F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.60F, -0.52F, -0.12F, +0.60F, +3.40F, -5.00F, 0.20F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.76F, -0.48F, -0.10F, +0.55F, +3.10F, -4.60F, 0.18F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.SMOOTHERSTEP)
	);
	private static final KeyframeTrack C3_SLOW_C = new KeyframeTrack(
			Key.posRot(0.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.LINEAR),
			Key.posRot(0.28F, +0.38F, +0.74F, -0.12F, +0.10F, -0.46F, +0.08F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.60F, +0.90F, -0.92F, +0.22F, -0.12F, +0.48F, -0.10F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.76F, +0.86F, -0.88F, +0.20F, -0.10F, +0.44F, -0.08F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.SMOOTHERSTEP)
	);

	private static final KeyframeTrack C3_FAST_A = new KeyframeTrack(
			Key.posRot(0.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.LINEAR),
			Key.posRot(0.16F, -2.35F, +0.08F, -0.12F, +0.34F, -0.18F, +0.10F, Ease.IN_OUT_QUAD),
			Key.posRot(0.62F, -0.62F, -1.08F, +0.16F, -0.62F, +0.34F, -0.16F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.76F, -0.58F, -1.12F, +0.18F, -0.66F, +0.30F, -0.14F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.SMOOTHERSTEP)
	);
	private static final KeyframeTrack C3_FAST_B = new KeyframeTrack(
			Key.posRot(0.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.LINEAR),
			Key.posRot(0.16F, -1.90F, -0.10F, -0.80F, -1.80F, +1.00F, 0.09F, Ease.IN_OUT_QUAD),
			Key.posRot(0.62F, +0.45F, +0.38F, +1.00F, +2.10F, -3.40F, 0.14F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.76F, +0.40F, +0.34F, +0.90F, +1.90F, -3.10F, 0.12F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.SMOOTHERSTEP)
	);
	private static final KeyframeTrack C3_FAST_C = new KeyframeTrack(
			Key.posRot(0.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.LINEAR),
			Key.posRot(0.16F, +0.22F, +0.48F, -0.12F, +0.18F, -0.26F, +0.12F, Ease.IN_OUT_QUAD),
			Key.posRot(0.62F, -0.72F, +0.74F, -0.20F, -0.24F, +0.30F, -0.18F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.76F, -0.68F, +0.70F, -0.18F, -0.22F, +0.26F, -0.16F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.SMOOTHERSTEP)
	);

	private static final KeyframeTrack SKILL_A = new KeyframeTrack(
			Key.posRot(0.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.LINEAR),
			Key.posRot(0.24F, -1.52F, +0.52F, -0.15F, +0.92F, -0.18F, +0.28F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.56F, -1.32F, -1.62F, +0.18F, -1.15F, +0.40F, -0.32F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.75F, -1.28F, -1.66F, +0.20F, -1.20F, +0.36F, -0.30F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.78F, -0.38F, +0.08F, +0.20F, +0.04F, +0.02F, Ease.SMOOTHERSTEP)
	);
	private static final KeyframeTrack SKILL_B = new KeyframeTrack(
			Key.posRot(0.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.LINEAR),
			Key.posRot(0.24F, -1.55F, -0.42F, -2.50F, +2.40F, +4.20F, 0.16F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.56F, +0.88F, +0.72F, +2.20F, +3.00F, -5.60F, 0.22F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.75F, +0.82F, +0.66F, +2.00F, +2.80F, -5.20F, 0.20F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.82F, -0.14F,  0.00F, +0.30F,  0.00F, 0.05F, Ease.SMOOTHERSTEP)
	);
	private static final KeyframeTrack SKILL_C = new KeyframeTrack(
			Key.posRot(0.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.LINEAR),
			Key.posRot(0.24F, -0.40F, +0.72F, -0.22F, +0.44F, -0.18F, +0.26F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.56F, -0.94F, +0.94F, -0.30F, -0.48F, +0.30F, -0.30F, Ease.IN_OUT_CUBIC),
			Key.posRot(0.75F, -0.90F, +0.90F, -0.28F, -0.46F, +0.26F, -0.28F, Ease.OUT_QUAD),
			Key.posRot(1.00F, -0.10F, +0.12F, -0.10F,  0.00F,  0.00F,  0.00F, Ease.SMOOTHERSTEP)
	);

	private static float[] sampleThirdPersonItemAngles(SwingSnapshot snap) {
		float p = snap.progress;
		float targetRollY, targetPitchX, wEnd, hEnd;
		switch (snap.combo) {
			case FireflySwingState.COMBO_REVERSE_UP -> {
				targetRollY = +75.0F;
				targetPitchX = -72.0F;
				wEnd = snap.fast ? 0.14F : 0.22F;
				hEnd = 0.74F;
			}
			case FireflySwingState.COMBO_OVERHEAD_CLEAVE -> {
				targetRollY = snap.fast ? +48.0F : 0.0F;
				targetPitchX = -70.0F;
				wEnd = snap.fast ? 0.14F : 0.24F;
				hEnd = 0.76F;
			}
			case FireflySwingState.COMBO_SKILL_WAVE -> {
				targetRollY = +88.0F;
				targetPitchX = -74.0F;
				wEnd = 0.20F;
				hEnd = 0.75F;
			}
			default -> {
				targetRollY = +75.0F;
				targetPitchX = -74.0F;
				wEnd = snap.fast ? 0.14F : 0.22F;
				hEnd = 0.74F;
			}
		}

		float envelope;
		if (p < wEnd) {
			envelope = KeyframeTrack.ease(p / wEnd, Ease.IN_OUT_CUBIC);
		} else if (p < hEnd) {
			envelope = 1.0F;
		} else {
			envelope = 1.0F - KeyframeTrack.ease((p - hEnd) / (1.0F - hEnd), Ease.SMOOTHERSTEP);
		}
		float rollY = Mth.lerp(envelope, +10.0F, targetRollY);
		float pitchX = Mth.lerp(envelope, -12.0F, targetPitchX);
		if (snap.blendAlpha < 1.0F) {
			float b = KeyframeTrack.ease(snap.blendAlpha, Ease.SMOOTHERSTEP);
			rollY = Mth.lerp(b, snap.fromTpPose[14], rollY);
			pitchX = Mth.lerp(b, snap.fromTpPose[15], pitchX);
		}
		return new float[] {rollY, pitchX};
	}

	public static void applyThirdPersonSlash(
			int entityId,
			ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm,
			ModelPart rightLeg, ModelPart leftLeg,
			HumanoidArm swingArm, boolean offHandEmpty, float walkSpeed, boolean isCrouching,
			SwingSnapshot snap) {
		float s = (swingArm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
		ModelPart mainPart = (swingArm == HumanoidArm.RIGHT) ? rightArm : leftArm;
		ModelPart offPart = (swingArm == HumanoidArm.RIGHT) ? leftArm : rightArm;
		ModelPart leadLeg = (swingArm == HumanoidArm.RIGHT) ? leftLeg : rightLeg;
		ModelPart trailLeg = (swingArm == HumanoidArm.RIGHT) ? rightLeg : leftLeg;

		KeyframeTrack trA, trB, trC;
		switch (snap.combo) {
			case FireflySwingState.COMBO_REVERSE_UP -> {
				trA = snap.fast ? C2_FAST_A : C2_SLOW_A;
				trB = snap.fast ? C2_FAST_B : C2_SLOW_B;
				trC = snap.fast ? C2_FAST_C : C2_SLOW_C;
			}
			case FireflySwingState.COMBO_OVERHEAD_CLEAVE -> {
				trA = snap.fast ? C3_FAST_A : C3_SLOW_A;
				trB = snap.fast ? C3_FAST_B : C3_SLOW_B;
				trC = snap.fast ? C3_FAST_C : C3_SLOW_C;
			}
			case FireflySwingState.COMBO_SKILL_WAVE -> {
				trA = SKILL_A;
				trB = SKILL_B;
				trC = SKILL_C;
			}
			default -> {
				trA = snap.fast ? C1_FAST_A : C1_SLOW_A;
				trB = snap.fast ? C1_FAST_B : C1_SLOW_B;
				trC = snap.fast ? C1_FAST_C : C1_SLOW_C;
			}
		}

		float[] a = trA.sample(snap.progress, new float[6]);
		float[] b = trB.sample(snap.progress, new float[6]);
		float[] c = trC.sample(snap.progress, new float[6]);
		float[] itemAngles = sampleThirdPersonItemAngles(snap);

		float[] cur = new float[] {
				a[0], a[1], a[2], a[3], a[4], a[5],
				b[0], b[1], b[2], b[3], b[4],
				c[0], c[1], b[5], itemAngles[0], itemAngles[1],
				c[3], c[4], c[5]
		};
		if (snap.blendAlpha < 1.0F) {
			float k = KeyframeTrack.ease(snap.blendAlpha, Ease.SMOOTHERSTEP);
			for (int i = 0; i < FireflySwingState.TP_POSE_LEN; i++) {
				cur[i] = Mth.lerp(k, snap.fromTpPose[i], cur[i]);
			}
		}
		FireflySwingState.recordLiveThirdPersonPose(entityId, cur);

		body.yRot = cur[3] * s;
		body.xRot += cur[4];
		body.zRot = cur[5] * s;

		float shiftX = cur[8] * s;
		float sinkY = isCrouching ? Math.min(0.0F, cur[9]) : cur[9];
		float shiftZ = cur[10];
		float hipYaw = body.yRot * 0.52F;

		solveConnectedJoints(head, body, rightArm, leftArm, rightLeg, leftLeg,
				shiftX, sinkY, shiftZ, hipYaw);

		head.yRot = KeyframeTrack.clamp(head.yRot + cur[16] * s, -1.35F, 1.35F);
		head.xRot = KeyframeTrack.clamp(head.xRot + cur[17], -1.15F, 1.15F);
		head.zRot += cur[18] * s;

		mainPart.xRot = cur[0];
		mainPart.yRot = cur[1] * s;
		mainPart.zRot = cur[2] * s;

		if (offHandEmpty) {
			solveOffHandGripIK(mainPart, offPart, s, cur[15], cur[14]);
		} else {
			offPart.xRot = cur[6];
			offPart.yRot = (snap.combo == FireflySwingState.COMBO_OVERHEAD_CLEAVE && !snap.fast
					? -0.20F : -0.45F * Mth.cos(cur[3])) * s;
			offPart.zRot = cur[7] * s;
		}

		float moveMix = KeyframeTrack.clamp(walkSpeed * 1.1F, 0.0F, 1.0F);
		float combatWeight = Mth.lerp(moveMix, 1.0F, 0.55F);
		float vanillaKeep = moveMix * 0.55F;

		leadLeg.xRot = KeyframeTrack.clamp(leadLeg.xRot * vanillaKeep + cur[11] * combatWeight, -1.25F, 1.25F);
		leadLeg.yRot = c[2] * s * combatWeight + hipYaw * 0.35F;
		leadLeg.zRot = +cur[13] * s * combatWeight;

		trailLeg.xRot = KeyframeTrack.clamp(trailLeg.xRot * vanillaKeep + cur[12] * combatWeight, -1.25F, 1.25F);
		trailLeg.yRot = -c[2] * s * combatWeight + hipYaw * 0.35F;
		trailLeg.zRot = -cur[13] * s * combatWeight;
	}

	public static void applyThirdPersonItemTransform(PoseStack poseStack, HumanoidArm arm, SwingSnapshot snap) {
		float s = (arm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
		if (snap == null) {
			poseStack.mulPose(Axis.XP.rotationDegrees(-12.0F));
			poseStack.mulPose(Axis.YP.rotationDegrees(+10.0F * s));
			return;
		}
		float[] angles = sampleThirdPersonItemAngles(snap);
		poseStack.mulPose(Axis.XP.rotationDegrees(angles[1]));
		poseStack.mulPose(Axis.YP.rotationDegrees(angles[0] * s));
	}

	// =========================================================================
	// 4. DELAYED CUT-LAUNCH 3D CRESCENT SLASH VFX (1P CROSSHAIR & 3P BODY SYNC)
	// =========================================================================
	public static void checkAndSpawnDelayedVfx(LivingEntity entity, SwingSnapshot snap) {
		if (!FireflySwingState.consumeVfxIfReady(entity.getId(), snap.progress)) {
			return;
		}
		spawnSyncedSlashVfx(entity, snap.offHand, snap.combo, snap.fast);
	}

	private static void spawnSyncedSlashVfx(LivingEntity entity, boolean offhand, int combo, boolean fast) {
		Level level = entity.level();
		if (!level.isClientSide()) {
			return;
		}

		Minecraft mc = Minecraft.getInstance();
		boolean isFirstPerson = (entity == mc.player) && mc.options.getCameraType().isFirstPerson();

		float yaw, pitch;
		Vec3 slashPos, forward;
		if (isFirstPerson) {
			yaw = entity.getYRot();
			pitch = entity.getXRot();
			forward = entity.getLookAngle().normalize();
			slashPos = entity.getEyePosition().add(0.0, -0.20, 0.0).add(forward.scale(0.35));
		} else {
			yaw = entity.yBodyRot;
			pitch = KeyframeTrack.clamp(entity.getXRot() * 0.25F, -14.0F, 14.0F);
			forward = Vec3.directionFromRotation(pitch, yaw).normalize();
			double baseH = (combo == FireflySwingState.COMBO_OVERHEAD_CLEAVE && !fast) ? 1.44 : 1.28;
			double lungeFwd = fast ? 0.36 : 0.50;
			slashPos = new Vec3(entity.getX(), entity.getY() + baseH, entity.getZ()).add(forward.scale(lungeFwd));
		}

		float flip = offhand ? -1.0F : 1.0F;

		if (combo == FireflySwingState.COMBO_SKILL_WAVE) {
			level.addParticle(
					new FireflySlashParticleOptions(2.35F, yaw, pitch, -28.0F * flip, 8.0F, offhand),
					slashPos.x, slashPos.y, slashPos.z, 0.0, 0.0, 0.0
			);
			level.addParticle(
					new FireflySlashParticleOptions(2.35F, yaw, pitch, +28.0F * flip, 8.0F, !offhand),
					slashPos.x, slashPos.y, slashPos.z, 0.0, 0.0, 0.0
			);
			return;
		}

		float scale, roll, durationTicks;
		boolean mirror;
		switch (combo) {
			case FireflySwingState.COMBO_REVERSE_UP -> {
				scale = fast ? 1.72F : 2.08F;
				roll = (fast ? -24.0F : -28.0F) * flip;
				durationTicks = fast ? 5.0F : 7.0F;
				mirror = !offhand;
			}
			case FireflySwingState.COMBO_OVERHEAD_CLEAVE -> {
				scale = fast ? 1.80F : 2.24F;
				roll = (fast ? -52.0F : -90.0F) * flip;
				durationTicks = fast ? 5.0F : 8.0F;
				mirror = offhand;
			}
			default -> {
				scale = fast ? 1.72F : 2.08F;
				roll = (fast ? -24.0F : -28.0F) * flip;
				durationTicks = fast ? 5.0F : 7.0F;
				mirror = offhand;
			}
		}

		level.addParticle(
				new FireflySlashParticleOptions(scale, yaw, pitch, roll, durationTicks, mirror),
				slashPos.x, slashPos.y, slashPos.z, 0.0, 0.0, 0.0
		);

		int sparkCount = fast ? 4 : 8;
		Vec3 sparkCenter = slashPos.add(forward.scale(1.55));
		for (int i = 0; i < sparkCount; i++) {
			double ox = (entity.getRandom().nextDouble() - 0.5) * 1.25;
			double oy = (entity.getRandom().nextDouble() - 0.5) * 0.65;
			double oz = (entity.getRandom().nextDouble() - 0.5) * 1.25;
			level.addParticle(
					(!fast && combo == FireflySwingState.COMBO_OVERHEAD_CLEAVE)
							? ParticleTypes.SOUL_FIRE_FLAME
							: ParticleTypes.GLOW,
					sparkCenter.x + ox, sparkCenter.y + oy, sparkCenter.z + oz,
					forward.x * 0.05, 0.02, forward.z * 0.05
			);
		}

		float soundPitch;
		float volume;
		if (fast) {
			soundPitch = switch (combo) {
				case FireflySwingState.COMBO_REVERSE_UP -> 1.42F;
				case FireflySwingState.COMBO_OVERHEAD_CLEAVE -> 1.24F;
				default -> 1.32F;
			};
			volume = 0.48F;
		} else {
			soundPitch = switch (combo) {
				case FireflySwingState.COMBO_REVERSE_UP -> 1.05F;
				case FireflySwingState.COMBO_OVERHEAD_CLEAVE -> 0.76F;
				default -> 0.92F;
			};
			volume = 0.72F;
		}
		level.playLocalSound(entity.getX(), entity.getY(), entity.getZ(),
				SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, volume, soundPitch, false);
	}
}
