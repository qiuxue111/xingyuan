package com.arisgear.client.mixin;

import com.arisgear.client.ArisOfficialSkinCache;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Pure delegator mixin (zero inner classes): automatically swaps Vanilla Steve/Alex fallback skin to the
 * official Mojang player skin matching the player's username when holding Sword of Light: Supernova!
 */
@Mixin(AbstractClientPlayer.class)
public abstract class ArisAbstractClientPlayerMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void arisGear$applyOfficialMojangSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        PlayerSkin base = cir.getReturnValue();
        PlayerSkin override = ArisOfficialSkinCache.resolveSkinOverride((AbstractClientPlayer) (Object) this, base);
        if (override != null && override != base) {
            cir.setReturnValue(override);
        }
    }
}
