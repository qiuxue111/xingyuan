package com.cyrenebow.client.mixin;

import com.cyrenebow.item.CyreneBowOriginItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Silky 1st-person bow draw animation for Cyrene's Bow:
 * Gently raises & tilts the crystal-wing bow inward when drawing so the cyan crest wing
 * frames the right/left side cleanly while the glowing starburst arrow aims straight ahead!
 */
@Mixin(ItemInHandRenderer.class)
public abstract class CyreneItemInHandRendererMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "applyItemArmTransform", at = @At("HEAD"), cancellable = true)
    private void cyreneBow$applyFirstPersonBowTransform(
            PoseStack poseStack, HumanoidArm arm, float equipProgress, CallbackInfo ci
    ) {
        LocalPlayer player = this.minecraft.player;
        if (player == null) return;
        InteractionHand hand = (arm == player.getMainArm()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof CyreneBowOriginItem bow)) {
            return;
        }

        int armSign = (arm == HumanoidArm.RIGHT) ? 1 : -1;
        boolean pulling = player.isUsingItem() && player.getUsedItemHand() == hand;
        float partial = this.minecraft.getTimer().getGameTimeDeltaPartialTick(true);
        float pull = pulling
                ? Mth.clamp((player.getTicksUsingItem() + partial) / (float) bow.getFullDrawTicks(), 0.0F, 1.0F)
                : 0.0F;
        float smooth = pull * pull * (3.0F - 2.0F * pull);

        float effectiveEquip = pulling ? 0.0F : equipProgress;
        float tx = armSign * Mth.lerp(smooth, 0.56F, 0.34F);
        float ty = Mth.lerp(smooth, -0.44F, -0.22F) + effectiveEquip * -0.58F;
        float tz = Mth.lerp(smooth, -0.78F, -0.68F);

        poseStack.translate(tx, ty, tz);
        if (pulling) {
            // Subtle high-energy crystalline resonance micro-tremor at full draw
            float jitter = pull >= 0.95F ? Mth.sin((player.tickCount + partial) * 1.9F) * 0.004F : 0.0F;
            poseStack.translate(jitter, -jitter * 0.6F, 0.0F);
            // Graceful archer cant (tilts upper cyan wing slightly inward toward aim line)
            poseStack.mulPose(Axis.ZP.rotationDegrees(armSign * Mth.lerp(smooth, 0.0F, 14.0F)));
            poseStack.mulPose(Axis.YP.rotationDegrees(armSign * Mth.lerp(smooth, 0.0F, 10.0F)));
        }
        ci.cancel();
    }
}
