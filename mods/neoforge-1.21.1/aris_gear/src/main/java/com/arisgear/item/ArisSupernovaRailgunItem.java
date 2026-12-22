package com.arisgear.item;

import com.arisgear.util.ArisTextGradient;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * 3-Tier Giant Shoulder-Mounted Sword of Light ("光之剑：超新星 for 阿比舒", 2.50-block full-scale edition):
 * - Tier 1: Right-click fires rapid electromagnetic laser strictly from the weapon muzzle tip.
 * - Tier 2: Tap RMB = rapid laser; Hold RMB (0.6s, full mobility!) charges weapon-tip geometric singularity
 *           & releases a colossal 4x+ Super Laser (rooted & protected by an invincible blue laser barrier while firing!).
 * - Tier 3: Inherits T1/T2 + Hold Mouse Side Button 5 (1.0s, full mobility!) to charge upgraded mega-singularity
 *           & unleash Ultimate 『光！啊！』 — world darkening + corridor-following terrain laser scan + invincible blue barrier!
 *
 * Intentionally NEVER calls player.startUsingItem() so:
 * 1. Charging never incurs vanilla's 0.2x walk slowdown or sprint cancellation (full movement while charging!).
 * 2. YSM 2.6.5 never switches to `use_mainhand` (which previously dropped the cannon off the shoulder!).
 * 3. First-person & third-person shoulder-mount stance stays rock-solid throughout charging and release!
 */
public class ArisSupernovaRailgunItem extends ArisRailgunItem {
    private final int weaponTier;

    public ArisSupernovaRailgunItem(int weaponTier, Properties properties) {
        super(properties);
        this.weaponTier = weaponTier;
    }

    public int getWeaponTier() {
        return this.weaponTier;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 0;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        // Driven cleanly by client-side InputEvent + ArisSupernovaClientActions (no vanilla startUsingItem slowdown/arm-drop!)
        return InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.supernova.t" + this.weaponTier + ".tagline", false, 1.0F, true));
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.supernova.t1.skill", false, 2.0F, true));
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.supernova.t2.skill", false, 3.0F, true));
        if (this.weaponTier == 2) {
            tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.supernova.t2_ult.skill", false, 4.0F, true));
            tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.supernova.cinematic", false, 4.5F, true));
        } else if (this.weaponTier >= 3) {
            tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.supernova.t3.skill", false, 4.0F, true));
            tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.supernova.cinematic", false, 4.5F, true));
        }
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.supernova.barrier", false, 5.0F, true));
        tooltip.add(ArisTextGradient.cyberTranslated("tooltip.aris_gear.supernova.pose", false, 6.0F, true));
    }
}
