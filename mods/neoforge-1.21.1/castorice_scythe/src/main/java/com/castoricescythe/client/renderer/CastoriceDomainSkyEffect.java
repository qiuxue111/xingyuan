package com.castoricescythe.client.renderer;

import com.castoricescythe.core.ClientNewbudHudState;
import com.castoricescythe.entity.PolluxDragonEntity;
import com.castoricescythe.entity.VoidCleftSlashEntity;
import com.castoricescythe.item.CastoriceScytheItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import java.util.List;

/**
 * Impact camera tremor & Newbud (新蕊) / Domain / Mooncocoon HUD bar controller.
 * (Sky dome and fog overrides removed per user request — normal world sky remains untouched!)
 */
public final class CastoriceDomainSkyEffect {
    private CastoriceDomainSkyEffect() {
    }

    private record ImpactPulse(float age, float flash, float shake) {
    }

    private static ImpactPulse sampleImpactPulse(float partialTicks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.gameRenderer == null) {
            return null;
        }
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        float bestAge = 0.0F;
        float flash = 0.0F;
        float shake = 0.0F;

        // Brief impact flash/tremor from Tier 2/3 VoidCleftSlashEntity
        List<VoidCleftSlashEntity> clefts = mc.level.getEntitiesOfClass(VoidCleftSlashEntity.class, AABB.ofSize(cam, 96.0, 64.0, 96.0));
        for (VoidCleftSlashEntity c : clefts) {
            float ca = c.tickCount + partialTicks;
            if (ca > 12.0F) continue;
            float distF = 1.0F - Mth.clamp((float) (Math.sqrt(c.distanceToSqr(cam)) - 22.0) / 42.0F, 0.0F, 1.0F);
            float fl = ca <= 8.0F ? (1.0F - ca / 8.0F) * (1.0F - ca / 8.0F) * 0.45F * distF : 0.0F;
            float sh = ca <= 11.0F ? (1.0F - ca / 11.0F) * (1.0F - ca / 11.0F) * (c.isJust() ? 0.90F : 0.65F) * distF : 0.0F;
            if (sh > shake || fl > flash) {
                bestAge = ca;
                flash = Math.max(flash, fl);
                shake = Math.max(shake, sh);
            }
        }

        // Opening & dive detonation tremor from PolluxDragonEntity
        List<PolluxDragonEntity> dragons = mc.level.getEntitiesOfClass(PolluxDragonEntity.class, AABB.ofSize(cam, 260.0, 220.0, 260.0));
        for (PolluxDragonEntity d : dragons) {
            float distFalloff = 1.0F - Mth.clamp((float) (Math.sqrt(d.distanceToSqr(cam)) - 70.0) / 110.0F, 0.0F, 1.0F);
            if (distFalloff <= 0.02F) continue;
            float age = d.tickCount + partialTicks;
            if (age <= 14.0F) {
                float dt = age / 14.0F;
                flash = Math.max(flash, (1.0F - dt) * (1.0F - dt) * 0.35F * distFalloff);
                shake = Math.max(shake, (1.0F - dt) * 0.45F * distFalloff);
                bestAge = age;
            }
            float impactTick = d.getDiveStartTick() + PolluxDragonEntity.DIVE_IMPACT_OFFSET;
            if (age >= impactTick && age <= impactTick + 20.0F) {
                float dt = (age - impactTick) / 20.0F;
                flash = Math.max(flash, (1.0F - dt) * (1.0F - dt) * 0.75F * distFalloff);
                shake = Math.max(shake, (1.0F - dt) * (1.0F - dt) * (d.isUltimate() ? 1.15F : 0.85F) * distFalloff);
                bestAge = age;
            }
        }

        return (flash > 0.015F || shake > 0.015F) ? new ImpactPulse(bestAge, flash, shake) : null;
    }

    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        ImpactPulse pulse = sampleImpactPulse((float) event.getPartialTick());
        if (pulse == null || pulse.shake <= 0.01F) {
            return;
        }
        float t = pulse.age * 2.7F;
        float amp = pulse.shake * 2.1F;
        event.setYaw(event.getYaw() + Mth.sin(t * 1.6F) * amp);
        event.setPitch(event.getPitch() + Mth.cos(t * 2.1F) * amp * 0.8F);
        event.setRoll(event.getRoll() + Mth.sin(t * 1.2F + 0.9F) * amp);
    }

    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui) {
            return;
        }
        GuiGraphics g = event.getGuiGraphics();
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();

        // 1. Brief impact flash on Void Cleft / Dragon Dive detonation (NO persistent sky/vignette darkening!)
        ImpactPulse pulse = sampleImpactPulse(event.getPartialTick().getGameTimeDeltaPartialTick(true));
        if (pulse != null && pulse.flash > 0.02F) {
            int flashA = Mth.clamp(Math.round(pulse.flash * 110.0F), 0, 145);
            if (flashA > 3) {
                g.fill(0, 0, sw, sh, (flashA << 24) | 0xF3D4FF);
            }
        }

        // 2. Compact sleek 「新蕊」 (Newbud) + 「遗世冥域」 + 「月茧」 HUD bar above hotbar when holding Castorice Scythe
        if (!(player.getMainHandItem().getItem() instanceof CastoriceScytheItem)) {
            return;
        }
        int newbud = ClientNewbudHudState.getNewbud();
        int domRem = ClientNewbudHudState.getDomainRemaining();
        int domMax = ClientNewbudHudState.getDomainMax();
        int cocoonCd = ClientNewbudHudState.getCocoonCooldownTicks();
        boolean activeDom = domRem > 0 && domMax > 0;

        int barW = 128;
        int barH = 6;
        int x = (sw - barW) / 2;
        int y = sh - 54;

        g.fill(x - 2, y - 12, x + barW + 2, y + barH + 2, 0xA8120822);
        int borderColor = activeDom ? 0xFFF2C6FF : (newbud >= 100 ? 0xFFE5A4FF : 0xCC8A4FCF);
        g.fill(x - 2, y - 12, x + barW + 2, y - 11, borderColor);
        g.fill(x - 2, y + barH + 1, x + barW + 2, y + barH + 2, borderColor);

        g.fill(x, y, x + barW, y + barH, 0xCC24123A);
        float fillFrac = activeDom ? Mth.clamp(domRem / (float) domMax, 0.0F, 1.0F) : (newbud / 100.0F);
        int fillW = Math.round(barW * fillFrac);
        if (fillW > 0) {
            int cLeft = activeDom ? 0xFFB85CFF : (newbud >= 100 ? 0xFFD977FF : 0xFF8E44EC);
            int cRight = activeDom ? 0xFFFFE6FF : (newbud >= 100 ? 0xFFFFF0FF : 0xFFE2A8FF);
            g.fillGradient(x, y, x + fillW, y + barH, cLeft, cRight);
        }

        Font font = mc.font;
        String leftLabel = activeDom
                ? Component.translatable("castorice_scythe.hud.bar_domain", String.format("%.1fs", domRem / 20.0F)).getString()
                : Component.translatable("castorice_scythe.hud.bar_newbud", newbud).getString();
        String rightLabel = cocoonCd > 0
                ? Component.translatable("castorice_scythe.hud.bar_cocoon_cd", (cocoonCd + 19) / 20).getString()
                : Component.translatable("castorice_scythe.hud.bar_cocoon_ready").getString();

        g.drawString(font, leftLabel, x + 1, y - 10, activeDom || newbud >= 100 ? 0xFFF8E1FF : 0xFFE2C4FF, true);
        int rw = font.width(rightLabel);
        g.drawString(font, rightLabel, x + barW - rw - 1, y - 10, cocoonCd > 0 ? 0xFF9F8BB5 : 0xFFC8F7FF, true);
    }
}
