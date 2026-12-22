package com.arisgear.client.mixin;

import com.arisgear.client.ArisUltimateCameraController;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pure-delegation Camera mixin (zero inner classes, zero lambdas) enabling the toggleable
 * Aerial Cinematic Camera Mode when unleashing Sword of Light: Supernova Tier 3 Ultimate 『光！啊！』.
 *
 * MC 1.20.1 adaptation: `Camera#setRotation(float, float)` only takes yaw/pitch (1.21.1 has a 3-arg variant
 * with roll). To preserve the cinematic banking roll we call the 2-arg setter (which also refreshes the
 * forwards/up/left basis vectors) and then rewrite the camera quaternion with the roll term, recomputing
 * the same three basis vectors exactly as vanilla Camera#setRotation does.
 */
@Mixin(value = Camera.class, priority = 1200)
public abstract class ArisCameraMixin {
    private static final float ARIS_DEG_TO_RAD = (float) (Math.PI / 180.0);

    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    @Final
    private Quaternionf rotation;

    @Shadow
    @Final
    private Vector3f forwards;

    @Shadow
    @Final
    private Vector3f up;

    @Shadow
    @Final
    private Vector3f left;

    @Inject(method = "setup", at = @At("TAIL"))
    private void arisGear$applySupernovaAerialCamera(
            BlockGetter level, Entity entity, boolean detachedArg, boolean thirdPersonReverse,
            float partialTick, CallbackInfo ci
    ) {
        ArisUltimateCameraController.CameraPose pose = ArisUltimateCameraController.computeOverride(
                (Camera) (Object) this, entity, partialTick
        );
        if (pose == null) {
            return;
        }
        this.detached = true;
        this.setPosition(pose.x(), pose.y(), pose.z());
        this.setRotation(pose.yaw(), pose.pitch());
        if (Math.abs(pose.roll()) > 1.0E-4F) {
            // Re-apply the full YXZ camera quaternion including roll, then rebuild the view basis vectors.
            this.rotation.rotationYXZ(-pose.yaw() * ARIS_DEG_TO_RAD, pose.pitch() * ARIS_DEG_TO_RAD, pose.roll() * ARIS_DEG_TO_RAD);
            this.forwards.set(0.0F, 0.0F, 1.0F).rotate(this.rotation);
            this.up.set(0.0F, 1.0F, 0.0F).rotate(this.rotation);
            this.left.set(1.0F, 0.0F, 0.0F).rotate(this.rotation);
        }
    }
}
