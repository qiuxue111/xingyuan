package com.fireflysword.client;

import com.fireflysword.item.FireflySwordItem;
import com.fireflysword.item.FireflyUltimateSwordItem;
import com.fireflysword.network.DodgeDashPayload;
import com.fireflysword.network.FireflyUltPrimePayload;
import com.fireflysword.network.LockOnSyncPayload;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import com.fireflysword.network.ModNetworking;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Client-side SlashBlade-style Sneak Lock-On, smooth camera tracking, 3D cyan reticle,
 * and SAM Thruster Dodge Dash keybind (default V, rebindable).
 * Works 100% standalone (zero SlashBlade dependency) and cleanly with Sodium / Iris / YSM.
 */
public final class FireflyClientControls {
	public static final KeyMapping KEY_SAM_DODGE = new KeyMapping(
			"key.firefly_sword.dodge",
			InputConstants.Type.KEYSYM,
			GLFW.GLFW_KEY_V,
			"key.categories.firefly_sword"
	);

	public static final KeyMapping KEY_ULTIMATE = new KeyMapping(
			"key.firefly_sword.ultimate",
			InputConstants.Type.MOUSE,
			GLFW.GLFW_MOUSE_BUTTON_5,
			"key.categories.firefly_sword"
	);

	private static final double LOCK_ACQUIRE_RANGE = 64.0;
	private static final double LOCK_KEEP_RANGE = 72.0;

	private static int lockedEntityId = -1;
	private static int lastSyncedEntityId = -1;
	private static long lastFrameNanos = 0L;

	private FireflyClientControls() {
	}

	public static int getLockedEntityId() {
		return lockedEntityId;
	}

	public static LivingEntity getLockedEntity(Minecraft mc, LocalPlayer player) {
		return resolveValidTarget(mc, player, lockedEntityId, LOCK_KEEP_RANGE);
	}

	public static void onClientTick() {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null) {
			clearLock(false);
			return;
		}

		boolean holdingSword = player.getMainHandItem().getItem() instanceof FireflySwordItem;
		boolean holdingTier3 = player.getMainHandItem().getItem() instanceof FireflyUltimateSwordItem;

		// 0. Mouse Side Button 5 Ultimate Charge (Hold -> Release to cast Tier 3 Scorched Star Apocalypse!)
		boolean ultDown = holdingTier3 && isKeyHeld(mc, KEY_ULTIMATE);
		if (ultDown) {
			if (!FireflyClientUltState.isUltCharging()) {
				FireflyClientUltState.startCharging();
			ModNetworking.sendToServer(new FireflyUltPrimePayload(FireflyUltPrimePayload.ACTION_START));
			} else {
				int ticks = FireflyClientUltState.tickCharging();
				if (ticks == 10) {
					player.playSound(SoundEvents.BEACON_ACTIVATE, 0.70F, 1.45F);
				} else if (ticks == 14) {
					player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.05F, 1.85F);
				}
			}
		} else if (FireflyClientUltState.isUltCharging()) {
			int held = FireflyClientUltState.finishCharging();
			if (holdingTier3 && held >= 10) {
				player.swing(InteractionHand.MAIN_HAND, true);
			ModNetworking.sendToServer(new FireflyUltPrimePayload(FireflyUltPrimePayload.ACTION_RELEASE));
			} else {
			ModNetworking.sendToServer(new FireflyUltPrimePayload(FireflyUltPrimePayload.ACTION_CANCEL));
			}
		}

		if (!holdingSword) {
			clearLock(true);
			while (KEY_SAM_DODGE.consumeClick()) {
				// Drain stray clicks when not holding sword
			}
			return;
		}

		// 1. Sneak Lock-On management
		boolean sneaking = mc.options.keyShift.isDown() && mc.screen == null;
		if (!sneaking) {
			clearLock(true);
		} else {
			LivingEntity current = resolveValidTarget(mc, player, lockedEntityId, LOCK_KEEP_RANGE);
			if (current == null) {
				LivingEntity acquired = findBestLockTarget(mc, player);
				lockedEntityId = (acquired != null) ? acquired.getId() : -1;
			}
			syncIfChanged();
		}

		// 2. SAM Thruster Dodge Dash (V key + WASD / Shift+W locked air-trick!)
		if (mc.screen == null && KEY_SAM_DODGE.consumeClick()) {
			float forward = player.input != null ? player.input.forwardImpulse : 0.0F;
			float strafe = player.input != null ? player.input.leftImpulse : 0.0F;
		ModNetworking.sendToServer(new DodgeDashPayload(forward, strafe, sneaking));
		}
	}

	private static boolean isKeyHeld(Minecraft mc, KeyMapping key) {
		if (mc.screen != null) {
			return false;
		}
		InputConstants.Key bound = key.getKey();
		if (bound.getValue() == InputConstants.UNKNOWN.getValue()) {
			return false;
		}
		long win = mc.getWindow().getWindow();
		if (bound.getType() == InputConstants.Type.MOUSE) {
			return GLFW.glfwGetMouseButton(win, bound.getValue()) == GLFW.GLFW_PRESS;
		}
		return GLFW.glfwGetKey(win, bound.getValue()) == GLFW.GLFW_PRESS;
	}

	/**
	 * Framerate-independent smooth camera tracking toward the Sneak-locked enemy.
	 */
	public static void onRenderFramePre() {
		long now = System.nanoTime();
		float dt = (lastFrameNanos == 0L) ? 0.016F : Math.min(0.05F, (now - lastFrameNanos) * 1.0E-9F);
		lastFrameNanos = now;

		if (lockedEntityId < 0) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.screen != null || mc.isPaused()) {
			return;
		}
		if (!(player.getMainHandItem().getItem() instanceof FireflySwordItem) || !mc.options.keyShift.isDown()) {
			return;
		}

		LivingEntity target = resolveValidTarget(mc, player, lockedEntityId, LOCK_KEEP_RANGE);
		if (target == null) {
			return;
		}

		Vec3 eye = player.getEyePosition();
		Vec3 aim = target.getBoundingBox().getCenter();
		double dx = aim.x - eye.x;
		double dy = aim.y - eye.y;
		double dz = aim.z - eye.z;
		double horiz = Math.sqrt(dx * dx + dz * dz);
		if (horiz < 1.0E-4 && Math.abs(dy) < 1.0E-4) {
			return;
		}

		float desiredYaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
		float desiredPitch = (float) (-(Mth.atan2(dy, horiz) * (180.0 / Math.PI)));
		desiredPitch = Mth.clamp(desiredPitch, -75.0F, 75.0F);

		float alpha = 1.0F - (float) Math.exp(-15.0 * dt);
		float yawDelta = Mth.wrapDegrees(desiredYaw - player.getYRot());
		float pitchDelta = desiredPitch - player.getXRot();

		player.setYRot(player.getYRot() + yawDelta * alpha);
		player.setXRot(Mth.clamp(player.getXRot() + pitchDelta * alpha, -89.0F, 89.0F));
		player.yRotO = player.getYRot();
		player.xRotO = player.getXRot();
	}

	/**
	 * Renders a rotating Firefly cyan-mint holographic lock-on diamond reticle on the locked enemy.
	 * Uses standard RenderType.lines() so it stays 100% compatible with Sodium, Iris shaders, and YSM.
	 */
	public static void renderLockReticle(LivingEntity entity, float partialTick, PoseStack poseStack, MultiBufferSource buffer) {
		if (lockedEntityId < 0 || entity.getId() != lockedEntityId) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || !(mc.player.getMainHandItem().getItem() instanceof FireflySwordItem)) {
			return;
		}

		float time = (entity.tickCount + partialTick);
		float radius = Math.max(0.45F, Math.min(1.15F, entity.getBbWidth() * 0.65F + 0.15F));
		float pulse = 1.0F + 0.08F * Mth.sin(time * 0.35F);
		float rOuter = radius * pulse;
		float rInner = radius * 0.58F;

		poseStack.pushPose();
		poseStack.translate(0.0, entity.getBbHeight() * 0.52, 0.0);
		poseStack.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
		// Offset slightly toward the viewer so reticle sits crisply in front of the mob
		poseStack.translate(0.0, 0.0, entity.getBbWidth() * 0.55 + 0.18);

		VertexConsumer vc = buffer.getBuffer(RenderType.lines());

		// Outer counter-rotating SAM cyan diamond
		poseStack.pushPose();
		poseStack.mulPose(Axis.ZP.rotationDegrees(time * 4.5F));
		drawDiamond(poseStack, vc, rOuter, 74, 246, 232, 240);
		drawCornerTicks(poseStack, vc, rOuter * 1.18F, rOuter * 0.88F, 142, 247, 212, 220);
		poseStack.popPose();

		// Inner fast-spinning emerald diamond
		poseStack.pushPose();
		poseStack.mulPose(Axis.ZP.rotationDegrees(-time * 7.5F + 45.0F));
		drawDiamond(poseStack, vc, rInner, 142, 247, 212, 235);
		poseStack.popPose();

		poseStack.popPose();
	}

	private static void drawDiamond(PoseStack poseStack, VertexConsumer vc, float r, int red, int green, int blue, int alpha) {
		PoseStack.Pose pose = poseStack.last();
		line(pose, vc, 0, r, 0, r, 0, 0, red, green, blue, alpha);
		line(pose, vc, r, 0, 0, 0, -r, 0, red, green, blue, alpha);
		line(pose, vc, 0, -r, 0, -r, 0, 0, red, green, blue, alpha);
		line(pose, vc, -r, 0, 0, 0, r, 0, red, green, blue, alpha);
	}

	private static void drawCornerTicks(PoseStack poseStack, VertexConsumer vc, float outer, float inner, int red, int green, int blue, int alpha) {
		PoseStack.Pose pose = poseStack.last();
		line(pose, vc, 0, outer, 0, 0, inner, 0, red, green, blue, alpha);
		line(pose, vc, 0, -outer, 0, 0, -inner, 0, red, green, blue, alpha);
		line(pose, vc, outer, 0, 0, inner, 0, 0, red, green, blue, alpha);
		line(pose, vc, -outer, 0, 0, -inner, 0, 0, red, green, blue, alpha);
	}

	private static void line(PoseStack.Pose pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int r, int g, int b, int a) {
		float dx = x1 - x0;
		float dy = y1 - y0;
		float dz = z1 - z0;
		float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
		float nx = len > 1.0E-5F ? dx / len : 0.0F;
		float ny = len > 1.0E-5F ? dy / len : 1.0F;
		float nz = len > 1.0E-5F ? dz / len : 0.0F;
		vc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(pose), x0, y0, z0).color(r, g, b, a).normal(com.fireflysword.client.renderer.VertexMatrices.normal(pose), nx, ny, nz).endVertex();
		vc.vertex(com.fireflysword.client.renderer.VertexMatrices.of(pose), x1, y1, z1).color(r, g, b, a).normal(com.fireflysword.client.renderer.VertexMatrices.normal(pose), nx, ny, nz).endVertex();
	}

	private static LivingEntity resolveValidTarget(Minecraft mc, LocalPlayer player, int id, double maxRange) {
		if (id < 0 || mc.level == null) {
			return null;
		}
		Entity e = mc.level.getEntity(id);
		if (!(e instanceof LivingEntity living) || !living.isAlive() || living.isRemoved() || living == player) {
			return null;
		}
		if (living.distanceToSqr(player) > maxRange * maxRange) {
			return null;
		}
		return living;
	}

	private static LivingEntity findBestLockTarget(Minecraft mc, LocalPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle().normalize();
		AABB box = player.getBoundingBox().inflate(LOCK_ACQUIRE_RANGE);
		List<LivingEntity> candidates = mc.level.getEntitiesOfClass(
				LivingEntity.class,
				box,
				e -> e != player && e.isAlive() && !e.isInvisible() && !e.isAlliedTo(player) && player.hasLineOfSight(e)
		);

		LivingEntity best = null;
		double bestScore = -1.0;
		for (LivingEntity cand : candidates) {
			Vec3 toTarget = cand.getBoundingBox().getCenter().subtract(eye);
			double dist = toTarget.length();
			if (dist < 0.3 || dist > LOCK_ACQUIRE_RANGE) {
				continue;
			}
			double dot = toTarget.scale(1.0 / dist).dot(look);
			if (dot < 0.55) {
				continue;
			}
			// Favor entities tightly aligned with crosshair while slightly preferring nearer threats
			double score = dot - (dist / LOCK_ACQUIRE_RANGE) * 0.22;
			if (score > bestScore) {
				bestScore = score;
				best = cand;
			}
		}
		return best;
	}

	private static void clearLock(boolean syncToServer) {
		lockedEntityId = -1;
		if (syncToServer) {
			syncIfChanged();
		} else {
			lastSyncedEntityId = -1;
		}
	}

	private static void syncIfChanged() {
		if (lockedEntityId != lastSyncedEntityId) {
			lastSyncedEntityId = lockedEntityId;
			if (Minecraft.getInstance().getConnection() != null) {
		ModNetworking.sendToServer(new LockOnSyncPayload(lockedEntityId));
			}
		}
	}
}
