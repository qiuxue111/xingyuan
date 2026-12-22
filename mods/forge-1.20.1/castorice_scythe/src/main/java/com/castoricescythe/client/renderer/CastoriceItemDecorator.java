package com.castoricescythe.client.renderer;

import com.castoricescythe.CastoriceScytheMod;
import com.castoricescythe.item.CastoricePolluxScytheItem;
import com.castoricescythe.item.CastoriceThanatosScytheItem;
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
 * Live animated slot VFX decorator for all 3 Castorice Scythe tiers across every inventory,
 * hotbar, chest, crafting, and creative tab slot!
 * Renders strictly with additive blending (SRC_ALPHA, ONE) so it illuminates and shimmers over
 * the high-clarity 128x128 emissive scythe GUI icons without ever muddying the crescent silhouette:
 * 1. Soft breathing amethyst / orchid-gold additive aura halo centered over the scythe head
 * 2. Smooth diagonal lilac-white crystal sheen sweeping from shaft butt to crescent blade
 * 3. Luminous animated corner frame brackets (Tier 2 Pollux violet, Tier 3 Thanatos amethyst-gold)
 * 4. Twinkling 4-point optical starlight glints locked onto the exact blade tip & pearl orb coordinates,
 *    plus an orbiting Nether-Realm starlight accent for Tier 3 Thanatos!
 */
public final class CastoriceItemDecorator implements IItemDecorator {
    public static final CastoriceItemDecorator INSTANCE = new CastoriceItemDecorator();

    private static final ResourceLocation GLOW_ORB_TEX = CastoriceScytheMod.id("textures/entity/castorice_glow_orb.png");
    private static final ResourceLocation STAR_FLARE_TEX = CastoriceScytheMod.id("textures/entity/castorice_star_flare.png");

    // Exact [0..16] slot coordinates measured directly from the rendered 128x128 GUI scythe icon
    private static final float BLADE_TIP_X = 5.76F;
    private static final float BLADE_TIP_Y = 2.22F;
    private static final float PEARL_ORB_X = 11.99F;
    private static final float PEARL_ORB_Y = 5.37F;

    private CastoriceItemDecorator() {
    }

    @Override
    public boolean render(GuiGraphics gui, Font font, ItemStack stack, int xOffset, int yOffset) {
        if (!com.castoricescythe.client.CastoriceVfxSettings.itemGlow()) {
            return false;
        }
        boolean ultimate = stack.getItem() instanceof CastoriceThanatosScytheItem;
        boolean upgraded = stack.getItem() instanceof CastoricePolluxScytheItem;

        // Smooth time-based animation (slightly offset by slot coordinates so multiple scythes shimmer organically)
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

        // 1. Soft breathing amethyst / orchid-gold additive aura orb over the scythe head
        VertexConsumer orbVc = buffer.getBuffer(CastoriceRenderTypes.guiAdditiveGlow(GLOW_ORB_TEX));
        int orbAlpha = Math.round((ultimate ? 96.0F : (upgraded ? 70.0F : 48.0F))
                + breathe * (ultimate ? 44.0F : (upgraded ? 34.0F : 24.0F)));
        int orbR = ultimate ? Math.round(Mth.lerp(breathe, 204.0F, 255.0F)) : (upgraded ? 210 : 178);
        int orbG = ultimate ? Math.round(Mth.lerp(breathe, 118.0F, 224.0F)) : (upgraded ? 122 : 108);
        int orbB = ultimate ? Math.round(Mth.lerp(breathe, 255.0F, 162.0F)) : 255;
        drawGlowSprite(mat, orbVc, cx + 0.8F, cy - 1.2F,
                ultimate ? 11.4F : (upgraded ? 10.2F : 9.0F),
                0.0F, orbR, orbG, orbB, orbAlpha);
        gui.flush();

        // 2. Diagonal lilac-white crystal sheen ribbon + glowing corner brackets (Tier 2/3)
        VertexConsumer addVc = buffer.getBuffer(CastoriceRenderTypes.GUI_ADDITIVE);
        renderDiagonalSheen(mat, addVc, x0, y0, t, phaseOffset, upgraded);
        if (upgraded) {
            renderCornerAccents(mat, addVc, x0, y0, breathe, ultimate);
        }
        gui.flush();

        // 3. Twinkling 4-point optical starlight glints on crescent blade tip & pearl orb core
        VertexConsumer starVc = buffer.getBuffer(CastoriceRenderTypes.guiAdditiveGlow(STAR_FLARE_TEX));
        float tipTwinkle = (float) Math.pow(0.5F + 0.5F * Mth.sin(t * 3.8F + phaseOffset), 2.2);
        float coreTwinkle = (float) Math.pow(0.5F + 0.5F * Mth.sin(t * 3.1F + phaseOffset + 2.1F), 2.2);

        // Crescent blade tip orchid-white starlight glint
        int tipA = Math.round((ultimate ? 102.0F : (upgraded ? 72.0F : 42.0F))
                + tipTwinkle * (ultimate ? 138.0F : (upgraded ? 155.0F : 112.0F)));
        float tipR = (ultimate ? 4.3F : (upgraded ? 3.6F : 2.8F)) + tipTwinkle * 1.9F;
        drawGlowSprite(mat, starVc, x0 + BLADE_TIP_X, y0 + BLADE_TIP_Y, tipR, t * 1.1F,
                245, 214, 255, tipA);

        // Pearl orb core starlight glint (supernova champagne-gold on Tier 3, warm gold-lilac on Tier 2, lilac-white on Tier 1)
        int coreA = Math.round((ultimate ? 112.0F : (upgraded ? 82.0F : 36.0F))
                + coreTwinkle * (ultimate ? 132.0F : (upgraded ? 148.0F : 92.0F)));
        float coreR = (ultimate ? 4.5F : (upgraded ? 3.6F : 2.5F)) + coreTwinkle * 1.8F;
        drawGlowSprite(mat, starVc, x0 + PEARL_ORB_X, y0 + PEARL_ORB_Y, coreR, -t * 1.3F,
                upgraded ? 255 : 228,
                upgraded ? (ultimate ? 232 : 216) : 186,
                upgraded ? (ultimate ? 148 : 196) : 255,
                coreA);

        // Extra orbiting Nether-Realm butterfly starlight for Tier 3 Thanatos!
        if (ultimate) {
            float orbitAng = t * 2.1F + phaseOffset;
            float ox = cx + Mth.cos(orbitAng) * 5.8F;
            float oy = cy + Mth.sin(orbitAng) * 5.8F;
            drawGlowSprite(mat, starVc, ox, oy, 2.7F + breathe * 1.1F, t * 2.4F,
                    224, 170, 255, Math.round(130.0F + breathe * 95.0F));
        }
        gui.flush();

        gui.pose().popPose();
        return false;
    }

    /** Sweeps a delicate diagonal lilac-white crystal sheen across the 16x16 slot every ~2.5s. */
    private static void renderDiagonalSheen(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, float t, float phaseOffset, boolean upgraded
    ) {
        float cycle = (t * 0.40F + phaseOffset * 0.15F) % 1.0F;
        if (cycle > 0.42F) {
            return;
        }
        float p = cycle / 0.42F;
        float env = Mth.sin(p * (float) Math.PI);
        int peakA = Math.round(env * (upgraded ? 94.0F : 64.0F));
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
                x0 + lx0, y0 + ly0, 198, 128, 255, 0,
                x0 + lx1, y0 + ly1, 252, 236, 255, peakA,
                x0 + Mth.clamp(lx1 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly1 + 1.8F, 0.5F, 15.5F), 252, 236, 255, peakA,
                x0 + Mth.clamp(lx0 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly0 + 1.8F, 0.5F, 15.5F), 198, 128, 255, 0);
        emitQuad(mat, vc,
                x0 + lx1, y0 + ly1, 252, 236, 255, peakA,
                x0 + lx2, y0 + ly2, 198, 128, 255, 0,
                x0 + Mth.clamp(lx2 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly2 + 1.8F, 0.5F, 15.5F), 198, 128, 255, 0,
                x0 + Mth.clamp(lx1 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly1 + 1.8F, 0.5F, 15.5F), 252, 236, 255, peakA);
    }

    /** Draws crisp glowing corner brackets framing Tier 2 (Pollux) and Tier 3 (Thanatos) slots. */
    private static void renderCornerAccents(Matrix4f mat, VertexConsumer vc, float x0, float y0, float breathe, boolean ultimate) {
        int a = Math.round((ultimate ? 112.0F : 78.0F) + breathe * (ultimate ? 95.0F : 72.0F));
        int r = ultimate ? Math.round(Mth.lerp(breathe, 206.0F, 255.0F)) : Math.round(Mth.lerp(breathe, 178.0F, 242.0F));
        int g = ultimate ? Math.round(Mth.lerp(breathe, 124.0F, 224.0F)) : Math.round(Mth.lerp(breathe, 108.0F, 188.0F));
        int b = ultimate ? Math.round(Mth.lerp(breathe, 255.0F, 162.0F)) : 255;
        float len = ultimate ? 4.5F : 3.5F;
        float th = ultimate ? 1.0F : 0.85F;

        // Top-left
        rect(mat, vc, x0, y0, x0 + len, y0 + th, r, g, b, a);
        rect(mat, vc, x0, y0, x0 + th, y0 + len, r, g, b, a);
        // Top-right
        rect(mat, vc, x0 + 16.0F - len, y0, x0 + 16.0F, y0 + th, r, g, b, a);
        rect(mat, vc, x0 + 16.0F - th, y0, x0 + 16.0F, y0 + len, r, g, b, a);
        // Bottom-left
        rect(mat, vc, x0, y0 + 16.0F - th, x0 + len, y0 + 16.0F, r, g, b, a);
        rect(mat, vc, x0, y0 + 16.0F - len, x0 + th, y0 + 16.0F, r, g, b, a);
        // Bottom-right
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
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(mat), x0, y0, 0.0F).color(r0, g0, b0, a0).endVertex();
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(mat), x1, y1, 0.0F).color(r1, g1, b1, a1).endVertex();
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(mat), x2, y2, 0.0F).color(r2, g2, b2, a2).endVertex();
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(mat), x3, y3, 0.0F).color(r3, g3, b3, a3).endVertex();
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

        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(mat), x0, y0, 0.0F).color(red, green, blue, alpha).uv(0.0F, 0.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(mat), x1, y1, 0.0F).color(red, green, blue, alpha).uv(0.0F, 1.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(mat), x2, y2, 0.0F).color(red, green, blue, alpha).uv(1.0F, 1.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(mat), x3, y3, 0.0F).color(red, green, blue, alpha).uv(1.0F, 0.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }
}
