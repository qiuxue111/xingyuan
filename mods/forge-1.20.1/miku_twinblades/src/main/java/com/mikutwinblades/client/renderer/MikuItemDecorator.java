package com.mikutwinblades.client.renderer;

import com.mikutwinblades.MikuTwinBladesMod;
import com.mikutwinblades.item.MikuTwinBladesItem;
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
 * Live animated slot VFX decorator for all 3 tiers of Miku Twin Blades (葱音未来-1/2/3阶)
 * matching Modao Qianren, Firefly Sword, Castorice Scythe, Cyrene Bow, and Aris Gear across
 * every hotbar, inventory, chest, accessory slot, and unified Arsenal creative tab!
 */
public final class MikuItemDecorator implements IItemDecorator {
    public static final MikuItemDecorator INSTANCE = new MikuItemDecorator();

    private static final ResourceLocation GLOW_ORB_TEX = MikuTwinBladesMod.id("textures/entity/miku_glow_orb.png");
    private static final ResourceLocation STAR_FLARE_TEX = MikuTwinBladesMod.id("textures/entity/miku_star_flare.png");

    private MikuItemDecorator() {
    }

    @Override
    public boolean render(GuiGraphics gui, Font font, ItemStack stack, int xOffset, int yOffset) {
        if (!com.mikutwinblades.client.MikuVfxSettings.itemGlow()) {
            return false;
        }
        if (!(stack.getItem() instanceof MikuTwinBladesItem item)) {
            return false;
        }
        int tier = item.getTier();
        boolean ultimate = tier >= 3;
        boolean upgraded = tier >= 2;
        boolean isLeek = MikuTwinBladesItem.getWeaponForm(stack) == MikuTwinBladesItem.FORM_TWIN_LEEKS;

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

        // 1. Soft breathing Miku-teal / spring-leek / sakura-teal additive aura orb over the icon
        VertexConsumer orbVc = buffer.getBuffer(MikuRenderTypes.guiAdditiveGlow(GLOW_ORB_TEX));
        int orbAlpha = Math.round((ultimate ? 96.0F : (upgraded ? 70.0F : 48.0F))
                + breathe * (ultimate ? 44.0F : (upgraded ? 34.0F : 24.0F)));
        int orbR, orbG, orbB;
        if (isLeek) {
            orbR = ultimate ? Math.round(Mth.lerp(breathe, 118.0F, 232.0F)) : (upgraded ? 128 : 108);
            orbG = 248;
            orbB = ultimate ? Math.round(Mth.lerp(breathe, 140.0F, 226.0F)) : (upgraded ? 156 : 132);
        } else {
            orbR = ultimate ? Math.round(Mth.lerp(breathe, 72.0F, 255.0F)) : (upgraded ? 76 : 64);
            orbG = ultimate ? Math.round(Mth.lerp(breathe, 238.0F, 186.0F)) : (upgraded ? 236 : 226);
            orbB = ultimate ? Math.round(Mth.lerp(breathe, 232.0F, 224.0F)) : 230;
        }
        drawGlowSprite(mat, orbVc, cx, cy,
                ultimate ? 11.4F : (upgraded ? 10.2F : 9.0F),
                0.0F, orbR, orbG, orbB, orbAlpha);
        gui.flush();

        // 2. Diagonal flowing cyan-white / lime-white sheen ribbon + glowing corner brackets (Tier 2 & Tier 3)
        VertexConsumer addVc = buffer.getBuffer(MikuRenderTypes.GUI_ADDITIVE);
        renderDiagonalSheen(mat, addVc, x0, y0, t, phaseOffset, upgraded, isLeek);
        if (upgraded) {
            renderCornerAccents(mat, addVc, x0, y0, breathe, ultimate, isLeek);
        }
        gui.flush();

        // 3. Twinkling 4-point optical starlight flares locked onto both tips (Tang-Dao crossed tips / Leek Y-fork tips!)
        VertexConsumer starVc = buffer.getBuffer(MikuRenderTypes.guiAdditiveGlow(STAR_FLARE_TEX));
        float tipTwinkle = (float) Math.pow(0.5F + 0.5F * Mth.sin(t * 3.8F + phaseOffset), 2.2);
        float secTwinkle = (float) Math.pow(0.5F + 0.5F * Mth.sin(t * 3.1F + phaseOffset + 2.1F), 2.2);

        float tip1X = isLeek ? 9.5F : 11.6F;
        float tip1Y = isLeek ? 2.5F : 4.1F;
        float tip2X = isLeek ? 12.8F : 4.1F;
        float tip2Y = isLeek ? 3.2F : 4.4F;

        int tipA = Math.round((ultimate ? 105.0F : (upgraded ? 76.0F : 46.0F))
                + tipTwinkle * (ultimate ? 138.0F : (upgraded ? 152.0F : 112.0F)));
        float tipR = (ultimate ? 4.4F : (upgraded ? 3.7F : 2.9F)) + tipTwinkle * 1.9F;
        drawGlowSprite(mat, starVc, x0 + tip1X, y0 + tip1Y, tipR, t * 1.1F,
                isLeek ? 228 : 210, 255, isLeek ? 220 : 252, tipA);

        int secA = Math.round((ultimate ? 110.0F : (upgraded ? 80.0F : 36.0F))
                + secTwinkle * (ultimate ? 132.0F : (upgraded ? 146.0F : 90.0F)));
        float secR = (ultimate ? 4.2F : (upgraded ? 3.4F : 2.4F)) + secTwinkle * 1.8F;
        drawGlowSprite(mat, starVc, x0 + tip2X, y0 + tip2Y, secR, -t * 1.3F,
                ultimate ? 255 : (isLeek ? 210 : 196),
                ultimate ? 210 : 255,
                ultimate ? 236 : (isLeek ? 204 : 250),
                secA);

        // Orbiting musical cyan-pink starlight glint for Tier 3!
        if (ultimate) {
            float orbitAng = t * 2.2F + phaseOffset;
            float ox = cx + Mth.cos(orbitAng) * 5.8F;
            float oy = cy + Mth.sin(orbitAng) * 5.8F;
            drawGlowSprite(mat, starVc, ox, oy, 2.7F + breathe * 1.1F, t * 2.5F,
                    isLeek ? 196 : 168, 255, isLeek ? 196 : 248,
                    Math.round(132.0F + breathe * 95.0F));
        }
        gui.flush();

        gui.pose().popPose();
        return false;
    }

    private static void renderDiagonalSheen(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, float t, float phaseOffset, boolean upgraded, boolean isLeek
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

        int er = isLeek ? 132 : 76;
        int eg = 248;
        int eb = isLeek ? 148 : 238;

        emitQuad(mat, vc,
                x0 + lx0, y0 + ly0, er, eg, eb, 0,
                x0 + lx1, y0 + ly1, 240, 255, 252, peakA,
                x0 + Mth.clamp(lx1 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly1 + 1.8F, 0.5F, 15.5F), 240, 255, 252, peakA,
                x0 + Mth.clamp(lx0 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly0 + 1.8F, 0.5F, 15.5F), er, eg, eb, 0);
        emitQuad(mat, vc,
                x0 + lx1, y0 + ly1, 240, 255, 252, peakA,
                x0 + lx2, y0 + ly2, er, eg, eb, 0,
                x0 + Mth.clamp(lx2 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly2 + 1.8F, 0.5F, 15.5F), er, eg, eb, 0,
                x0 + Mth.clamp(lx1 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly1 + 1.8F, 0.5F, 15.5F), 240, 255, 252, peakA);
    }

    private static void renderCornerAccents(
            Matrix4f mat, VertexConsumer vc, float x0, float y0, float breathe, boolean ultimate, boolean isLeek
    ) {
        int a = Math.round((ultimate ? 112.0F : 78.0F) + breathe * (ultimate ? 95.0F : 72.0F));
        int r, g, b;
        if (isLeek) {
            r = Math.round(Mth.lerp(breathe, 112.0F, 242.0F));
            g = 252;
            b = Math.round(Mth.lerp(breathe, 134.0F, 232.0F));
        } else if (ultimate) {
            r = Math.round(Mth.lerp(breathe, 72.0F, 255.0F));
            g = Math.round(Mth.lerp(breathe, 242.0F, 156.0F));
            b = Math.round(Mth.lerp(breathe, 236.0F, 212.0F));
        } else {
            r = Math.round(Mth.lerp(breathe, 66.0F, 214.0F));
            g = Math.round(Mth.lerp(breathe, 228.0F, 255.0F));
            b = Math.round(Mth.lerp(breathe, 224.0F, 252.0F));
        }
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
        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x0, y0, 0.0F).color(r0, g0, b0, a0).endVertex();
        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x1, y1, 0.0F).color(r1, g1, b1, a1).endVertex();
        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x2, y2, 0.0F).color(r2, g2, b2, a2).endVertex();
        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x3, y3, 0.0F).color(r3, g3, b3, a3).endVertex();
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

        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x0, y0, 0.0F).color(red, green, blue, alpha).uv(0.0F, 0.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x1, y1, 0.0F).color(red, green, blue, alpha).uv(0.0F, 1.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x2, y2, 0.0F).color(red, green, blue, alpha).uv(1.0F, 1.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), x3, y3, 0.0F).color(red, green, blue, alpha).uv(1.0F, 0.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }
}
