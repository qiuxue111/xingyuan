package com.modaoqianren.client.mixin;

import com.modaoqianren.item.ModaoQianrenItem;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates vanilla's 0.2x walk-speed slowdown & sprint cancel while charging/channeling Modao Qianren!
 * <p>
 * Forge 1.20.1 port: the original NeoForge 1.21.1 version used MixinExtras
 * {@code @ModifyExpressionValue}, which is not bundled with Forge 47.4.0 / Mixin 0.8.5 by default.
 * The two {@code LocalPlayer#isUsingItem()} call sites in {@code aiStep()} and the single call site in
 * {@code canStartSprinting()} are now handled with standard Sponge Mixin {@link Redirect}, returning
 * {@code false} while a Modao Qianren item is being used/channelled (identical semantics).
 */
@Mixin(value = LocalPlayer.class, priority = 900)
public abstract class ModaoLocalPlayerMixin {
    @Redirect(
            method = "aiStep",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z")
    )
    private boolean modaoQianren$noChargeSlowdownInAiStep(LocalPlayer self) {
        return self.isUsingItem() && !(self.getUseItem().getItem() instanceof ModaoQianrenItem);
    }

    @Redirect(
            method = "canStartSprinting",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z")
    )
    private boolean modaoQianren$allowSprintWhileCharging(LocalPlayer self) {
        return self.isUsingItem() && !(self.getUseItem().getItem() instanceof ModaoQianrenItem);
    }
}
