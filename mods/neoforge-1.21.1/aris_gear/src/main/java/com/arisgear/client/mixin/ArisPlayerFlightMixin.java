package com.arisgear.client.mixin;

import com.arisgear.client.ArisSupernovaClientState;
import com.arisgear.combat.ArisSupernovaCombat;
import com.arisgear.flight.ArisClientState;
import com.arisgear.flight.ArisFlightController;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Common (Client + Server) flight speed authority for Aris Armed Gear:
 * Returns exact progressive horizontal flight velocity (12 -> 30 -> 100 -> 200 m/s over 0s -> 11s -> 16s -> 20s),
 * and locks velocity to 0.0 while the player is firing inside the invincible Blue Laser Barrier!
 */
@Mixin(Player.class)
public abstract class ArisPlayerFlightMixin {
    @Inject(method = "getFlyingSpeed", at = @At("RETURN"), cancellable = true)
    private void arisGear$applyExactProgressiveFlySpeed(CallbackInfoReturnable<Float> cir) {
        Player self = (Player) (Object) this;
        // Root player cleanly in mid-air while releasing Sword of Light charged/ultimate beam inside Blue Laser Barrier!
        boolean barrierActive = self.level().isClientSide()
                ? ArisSupernovaClientState.isBarrierActive(self.getId())
                : ArisSupernovaCombat.isFiringBarrierActive(self);
        if (barrierActive) {
            cir.setReturnValue(0.0F);
            return;
        }
        if (!self.getAbilities().flying || self.isPassenger()) {
            return;
        }
        if (ArisFlightController.computeMaxFlightTicks(self) <= 0) {
            return;
        }
        float targetMs;
        if (self.level().isClientSide()) {
            ArisClientState.PlayerVisualState st = ArisClientState.get(self.getId());
            targetMs = st.targetSpeedMs() > 0.5F ? st.targetSpeedMs() : ArisFlightController.SPEED_STAGE1_START_MS;
        } else {
            targetMs = ArisFlightController.getLiveTargetSpeedMs(self);
        }
        cir.setReturnValue(targetMs / ArisFlightController.BLOCKS_PER_SEC_PER_FLY_SPEED);
    }
}
