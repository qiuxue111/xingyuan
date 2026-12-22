package com.modaoqianren.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.modaoqianren.item.ModaoQianrenItem;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Eliminates vanilla's 0.2x walk-speed slowdown & sprint cancel while charging/channeling Modao Qianren!
 * Uses MixinExtras @ModifyExpressionValue at priority 900 so it composes 100% conflict-free with
 * CyreneLocalPlayerMixin's @Redirect (priority 1000) in the same all-in-one Jar-in-Jar bundle!
 */
@Mixin(value = LocalPlayer.class, priority = 900)
public abstract class ModaoLocalPlayerMixin {
    @ModifyExpressionValue(
            method = "aiStep",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z")
    )
    private boolean modaoQianren$noChargeSlowdownInAiStep(boolean original) {
        if (!original) {
            return false;
        }
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (self.getUseItem().getItem() instanceof ModaoQianrenItem) {
            return false;
        }
        return true;
    }

    @ModifyExpressionValue(
            method = "canStartSprinting",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z")
    )
    private boolean modaoQianren$allowSprintWhileCharging(boolean original) {
        if (!original) {
            return false;
        }
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (self.getUseItem().getItem() instanceof ModaoQianrenItem) {
            return false;
        }
        return true;
    }
}
