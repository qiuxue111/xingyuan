package com.modaoqianren.client.renderer;

import com.modaoqianren.ModaoQianrenMod;
import com.modaoqianren.item.ModaoQianrenItem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.IItemDecorator;
import org.joml.Matrix4f;

/**
 * Live animated slot VFX decorator for all 3 tiers of Thousand Demon Daggers (魔刀千刃)
 * matching Firefly Sword, Castorice Scythe, and Cyrene Bow across every hotbar, inventory,
 * chest, and creative tab slot!
 */
public final class ModaoItemDecorator implements IItemDecorator {
    public static final ModaoItemDecorator INSTANCE = new ModaoItemDecorator();

    private static final ResourceLocation GLOW_ORB_TEX = ModaoQianrenMod.id("textures/entity/modao_glow_orb.png");
    private static final ResourceLocation STAR_FLARE_TEX = ModaoQianrenMod.id("textures/entity/modao_star_flare.png");

    // Exact [0..16] slot coordinates measured directly from the rendered 128x128 elongated-hilt Tang-dao GUI icons
    private static final float BLADE_TIP_X = 14.82F;
    private static final float BLADE_TIP_Y = 2.08F;
    private static final float GUARD_CORE_X = 4.41F;
    private static final float GUARD_CORE_Y = 11.59F;

    private ModaoItemDecorator() {
    }

    @Override
    public boolean render(GuiGraphics gui, Font font, ItemStack stack, int xOffset, int yOffset) {
        if (!com.modaoqianren.client.ArsenalVfxConfig.isEnabled(com.modaoqianren.client.ArsenalVfxConfig.ARSENAL_ITEM_GLOW)) {
            return false;
        }
        if (!(stack.getItem() instanceof ModaoQianrenItem item)) {
            return false;
        }
        int tier = item.getWeaponTier();
        boolean ultimate = tier >= 3;
        boolean upgraded = tier >= 2;

        float t = (Util.getMillis() % 120_000L) * 0.001F;
        float phaseOffset = xOffset * 0.07F + yOffset * 0.11F;
        float breathe = 0.5F + 0.5F * Mth.sin(t * (ultimate ? 3.4F : 2.6F) + phaseOffset);

        gui.pose().pushPose();
        gui.pose().translate(0.0F, 0.0F, 200.0F);
        Matrix4f mat = gui.pose().last().pose();
        MultiBufferSource.BufferSource buffer = gui.bufferSource();

        float x0 = xOffset;
        float y0 = yOffset;
        float cx = x0 + 8.0F;
        float cy = y0 + 8.0F;

        // 1. Soft breathing amethyst / royal violet-gold additive aura orb over the blade
        VertexConsumer orbVc = buffer.getBuffer(ModaoRenderTypes.guiAdditiveGlow(GLOW_ORB_TEX));
        int orbAlpha = Math.round((ultimate ? 96.0F : (upgraded ? 70.0F : 48.0F))
                + breathe * (ultimate ? 44.0F : (upgraded ? 34.0F : 24.0F)));
        int orbR = ultimate ? Math.round(Mth.lerp(breathe, 198.0F, 255.0F)) : (upgraded ? 196 : 168);
        int orbG = ultimate ? Math.round(Mth.lerp(breathe, 98.0F, 218.0F)) : (upgraded ? 102 : 84);
        int orbB = ultimate ? Math.round(Mth.lerp(breathe, 255.0F, 152.0F)) : 255;
        drawGlowSprite(mat, orbVc, cx + 0.3F, cy - 0.3F,
                ultimate ? 11.4F : (upgraded ? 10.2F : 9.0F),
                0.0F, orbR, orbG, orbB, orbAlpha);
        gui.flush();

        // 2. Diagonal flowing violet-white sheen ribbon sweeping hilt -> tip + glowing corner brackets (Tier 2/3)
        VertexConsumer addVc = buffer.getBuffer(ModaoRenderTypes.GUI_ADDITIVE);
        renderDiagonalSheen(mat, addVc, x0, y0, t, phaseOffset, upgraded);
        if (upgraded) {
            renderCornerAccents(mat, addVc, x0, y0, breathe, ultimate);
        }
        gui.flush();

        // 3. Twinkling 4-point optical starlight flares locked onto the Tang-dao chisel tip & octagonal guard
        VertexConsumer starVc = buffer.getBuffer(ModaoRenderTypes.guiAdditiveGlow(STAR_FLARE_TEX));
        float tipTwinkle = (float) Math.pow(0.5F + 0.5F * Mth.sin(t * 3.8F + phaseOffset), 2.2);
        float guardTwinkle = (float) Math.pow(0.5F + 0.5F * Mth.sin(t * 3.1F + phaseOffset + 2.1F), 2.2);

        int tipA = Math.round((ultimate ? 105.0F : (upgraded ? 76.0F : 46.0F))
                + tipTwinkle * (ultimate ? 138.0F : (upgraded ? 152.0F : 112.0F)));
        float tipR = (ultimate ? 4.4F : (upgraded ? 3.7F : 2.9F)) + tipTwinkle * 1.9F;
        drawGlowSprite(mat, starVc, x0 + BLADE_TIP_X, y0 + BLADE_TIP_Y, tipR, t * 1.1F,
                245, 214, 255, tipA);

        int guardA = Math.round((ultimate ? 112.0F : (upgraded ? 82.0F : 36.0F))
                + guardTwinkle * (ultimate ? 132.0F : (upgraded ? 146.0F : 90.0F)));
        float guardR = (ultimate ? 4.4F : (upgraded ? 3.5F : 2.4F)) + guardTwinkle * 1.8F;
        drawGlowSprite(mat, starVc, x0 + GUARD_CORE_X, y0 + GUARD_CORE_Y, guardR, -t * 1.3F,
                upgraded ? 255 : 224,
                upgraded ? (ultimate ? 228 : 196) : 172,
                upgraded ? (ultimate ? 148 : 255) : 255,
                guardA);

        // Orbiting amethyst shard glint for Tier 3!
        if (ultimate) {
            float orbitAng = t * 2.2F + phaseOffset;
            float ox = cx + Mth.cos(orbitAng) * 5.8F;
            float oy = cy + Mth.sin(orbitAng) * 5.8F;
            drawGlowSprite(mat, starVc, ox, oy, 2.7F + breathe * 1.1F, t * 2.5F,
                    224, 162, 255, Math.round(132.0F + breathe * 95.0F));
        }
        gui.flush();

        gui.pose().popPose();
        return false;
    }

    private static void renderDiagonalSheen(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, float t, float phaseOffset, boolean upgraded
    ) {
        float cycle = (t * 0.44F + phaseOffset * 0.15F) % 1.0F;
        if (cycle > 0.44F) {
            return;
        }
        float p = cycle / 0.44F;
        float env = Mth.sin(p * (float) Math.PI);
        int peakA = Math.round(env * (upgraded ? 98.0F : 68.0F));
        if (peakA <= 4) {
            return;
        }

        float s = Mth.lerp(p, 2.0F, 14.0F);
        float band = 2.4F;
        float lx0 = Mth.clamp(s - band, 0.5F, 15.5F);
        float lx1 = Mth.clamp(s, 0.5F, 15.5F);
        float lx2 = Mth.clamp(s + band, 0.5F, 15.5F);

        float yMid = 16.0F - s;
        float ly0 = Mth.clamp(yMid + band, 0.5F, 15.5F);
        float ly1 = Mth.clamp(yMid, 0.5F, 15.5F);
        float ly2 = Mth.clamp(yMid - band, 0.5F, 15.5F);

        emitQuad(mat, vc,
                x0 + lx0, y0 + ly0, 192, 112, 255, 0,
                x0 + lx1, y0 + ly1, 250, 232, 255, peakA,
                x0 + Mth.clamp(lx1 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly1 + 1.8F, 0.5F, 15.5F), 250, 232, 255, peakA,
                x0 + Mth.clamp(lx0 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly0 + 1.8F, 0.5F, 15.5F), 192, 112, 255, 0);
        emitQuad(mat, vc,
                x0 + lx1, y0 + ly1, 250, 232, 255, peakA,
                x0 + lx2, y0 + ly2, 192, 112, 255, 0,
                x0 + Mth.clamp(lx2 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly2 + 1.8F, 0.5F, 15.5F), 192, 112, 255, 0,
                x0 + Mth.clamp(lx1 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly1 + 1.8F, 0.5F, 15.5F), 250, 232, 255, peakA);
    }

    private static void renderCornerAccents(Matrix4f mat, VertexConsumer vc, float x0, float y0, float breathe, boolean ultimate) {
        int a = Math.round((ultimate ? 112.0F : 78.0F) + breathe * (ultimate ? 95.0F : 72.0F));
        int r = ultimate ? Math.round(Mth.lerp(breathe, 202.0F, 255.0F)) : Math.round(Mth.lerp(breathe, 174.0F, 238.0F));
        int g = ultimate ? Math.round(Mth.lerp(breathe, 112.0F, 222.0F)) : Math.round(Mth.lerp(breathe, 96.0F, 182.0F));
        int b = ultimate ? Math.round(Mth.lerp(breathe, 255.0F, 156.0F)) : 255;
        float len = ultimate ? 4.5F : 3.5F;
        float th = ultimate ? 1.0F : 0.85F;

        rect(mat, vc, x0, y0, x0 + len, y0 + th, r, g, b, a);
        rect(mat, vc, x0, y0, x0 + th, y0 + len, r, g, b, a);
        rect(mat, vc, x0 + 16.0F - len, y0, x0 + 16.0F, y0 + th, r, g, b, a);
        rect(mat, vc, x0 + 16.0F - th, y0, x0 + 16.0F, y0 + len, r, g, b, a);
        rect(mat, vc, x0, y0 + 16.0F - th, x0 + len, y0 + 16.0F, r, g, b, a);
        rect(mat, vc, x0, y0 + 16.0F - len, x0 + th, y0 + 16.0F, r, g, b, a);
        rect(mat, vc, x0 + 16.0F - len, y0 + 16.0F - th, x0 + 16.0F, y0 + 16.0F, r, g, b, a);
        rect(mat, vc, x0 + 16.0F - th, y0 + 16.0F - len, x0 + 16.0F, y0 + 16.0F, r, g, b, a);
    }

    private static void rect(Matrix4f mat, VertexConsumer vc, float x0, float y0, float x1, float y1, int r, int g, int b, int a) {
        emitQuad(mat, vc, x0, y0, r, g, b, a, x0, y1, r, g, b, a, x1, y1, r, g, b, a, x1, y0, r, g, b, a);
    }

    private static void emitQuad(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, int r0, int g0, int b0, int a0,
            float x1, float y1, int r1, int g1, int b1, int a1,
            float x2, float y2, int r2, int g2, int b2, int a2,
            float x3, float y3, int r3, int g3, int b3, int a3
    ) {
        vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(mat), x0, y0, 0.0F).color(r0, g0, b0, a0).endVertex();
        vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(mat), x1, y1, 0.0F).color(r1, g1, b1, a1).endVertex();
        vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(mat), x2, y2, 0.0F).color(r2, g2, b2, a2).endVertex();
        vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(mat), x3, y3, 0.0F).color(r3, g3, b3, a3).endVertex();
    }

    private static void drawGlowSprite(
            Matrix4f mat, VertexConsumer vc,
            float cx, float cy, float r, float rotRad,
            int red, int green, int blue, int alpha
    ) {
        if (alpha <= 3) {
            return;
        }
        float c = Mth.cos(rotRad), s = Mth.sin(rotRad);
        float x0 = cx + (-r * c + r * s), y0 = cy + (-r * s - r * c);
        float x1 = cx + (-r * c - r * s), y1 = cy + (-r * s + r * c);
        float x2 = cx + (+r * c - r * s), y2 = cy + (+r * s + r * c);
        float x3 = cx + (+r * c + r * s), y3 = cy + (+r * s - r * c);

        vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(mat), x0, y0, 0.0F).color(red, green, blue, alpha).uv(0.0F, 0.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(mat), x1, y1, 0.0F).color(red, green, blue, alpha).uv(0.0F, 1.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(mat), x2, y2, 0.0F).color(red, green, blue, alpha).uv(1.0F, 1.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(mat), x3, y3, 0.0F).color(red, green, blue, alpha).uv(1.0F, 0.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }
}
