package com.arisgear.client.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Pure invoker mixin (zero inner classes) to read exact MC 1.21.1 hand FOV (`useFovSetting=false`)
 * and live world FOV (`useFovSetting=true`) so 1st-person world-space lasers align to the exact screen pixel
 * of the 1st-person held gun barrel at any FOV or aspect ratio!
 */
@Mixin(GameRenderer.class)
public interface ArisGameRendererAccessor {
    @Invoker("getFov")
    double arisGear$invokeGetFov(Camera camera, float partialTicks, boolean useFovSetting);
}
