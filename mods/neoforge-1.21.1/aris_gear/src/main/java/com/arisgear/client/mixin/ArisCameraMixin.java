package com.arisgear.client.mixin;

import com.arisgear.client.ArisUltimateCameraController;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Pure-delegation Camera mixin (zero inner classes, zero lambdas) enabling the toggleable
 * Aerial Cinematic Camera Mode when unleashing Sword of Light: Supernova Tier 3 Ultimate 『光！啊！』.
 */
@Mixin(value = Camera.class, priority = 1200)
public abstract class ArisCameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot, float roll);

    @Inject(method = "setup", at = @At("TAIL"))
    private void arisGear$applySupernovaAerialCamera(
            BlockGetter level, Entity entity, boolean detachedArg, boolean thirdPersonReverse,
            float partialTick, CallbackInfo ci
    ) {
        ArisUltimateCameraController.CameraPose pose = ArisUltimateCameraController.computeOverride(
                (Camera) (Object) this, entity, partialTick
        );
        if (pose != null) {
            this.detached = true;
            this.setPosition(pose.x(), pose.y(), pose.z());
            this.setRotation(pose.yaw(), pose.pitch(), pose.roll());
        }
    }
}
