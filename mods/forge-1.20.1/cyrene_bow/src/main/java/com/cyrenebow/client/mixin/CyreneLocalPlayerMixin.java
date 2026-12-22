package com.cyrenebow.client.mixin;

import com.cyrenebow.item.CyreneBowOriginItem;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates the vanilla 0.2x walk-speed & sprint-cancel slowdown while charging Cyrene's Bow!
 */
@Mixin(LocalPlayer.class)
public abstract class CyreneLocalPlayerMixin {
    @Redirect(
            method = "aiStep",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z")
    )
    private boolean cyreneBow$noChargeSlowdownInAiStep(LocalPlayer self) {
        if (self.isUsingItem() && self.getUseItem().getItem() instanceof CyreneBowOriginItem) {
            return false;
        }
        return self.isUsingItem();
    }

    @Redirect(
            method = "canStartSprinting",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z")
    )
    private boolean cyreneBow$allowSprintWhileCharging(LocalPlayer self) {
        if (self.isUsingItem() && self.getUseItem().getItem() instanceof CyreneBowOriginItem) {
            return false;
        }
        return self.isUsingItem();
    }
}
