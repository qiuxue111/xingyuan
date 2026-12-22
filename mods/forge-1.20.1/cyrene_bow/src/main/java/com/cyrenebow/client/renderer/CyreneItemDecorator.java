package com.cyrenebow.client.renderer;

import com.cyrenebow.CyreneBowMod;
import com.cyrenebow.item.CyreneBowOriginItem;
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
 * Live animated additive optical shimmer & twinkling 4-point starlight glints in every inventory / hotbar slot!
 */
public final class CyreneItemDecorator implements IItemDecorator {
    public static final CyreneItemDecorator INSTANCE = new CyreneItemDecorator();

    private static final ResourceLocation GLOW_ORB_TEX = CyreneBowMod.id("textures/entity/cyrene_glow_orb.png");
    private static final ResourceLocation STAR_FLARE_TEX = CyreneBowMod.id("textures/entity/cyrene_star_flare.png");

    private CyreneItemDecorator() {
    }

    @Override
    public boolean render(GuiGraphics gui, Font font, ItemStack stack, int xOffset, int yOffset) {
        if (!com.cyrenebow.client.CyreneVfxSettings.itemGlow()) {
            return false;
        }
        if (!(stack.getItem() instanceof CyreneBowOriginItem bow)) {
            return false;
        }
        int tier = bow.getTier();
        boolean tier3 = tier >= 3;
        boolean tier2 = tier >= 2;

        float t = (Util.getMillis() % 120_000L) * 0.001F;
        float phase = xOffset * 0.09F + yOffset * 0.13F;
        float breathe = 0.5F + 0.5F * Mth.sin(t * (tier3 ? 3.5F : 2.6F) + phase);

        gui.pose().pushPose();
        gui.pose().translate(0.0F, 0.0F, 200.0F);
        Matrix4f mat = gui.pose().last().pose();
        MultiBufferSource.BufferSource buf = gui.bufferSource();

        float cx = xOffset + 8.0F;
        float cy = yOffset + 8.0F;

        // 1. Soft breathing cyan / orchid / champagne-gold optical aura orb
        VertexConsumer orbVc = buf.getBuffer(CyreneRenderTypes.guiAdditiveGlow(GLOW_ORB_TEX));
        int orbA = Math.round((tier3 ? 92 : (tier2 ? 66 : 36)) + breathe * (tier3 ? 42 : 28));
        int orbR = tier3 ? Math.round(Mth.lerp(breathe, 138.0F, 255.0F)) : (tier2 ? 132 : 196);
        int orbG = tier3 ? Math.round(Mth.lerp(breathe, 224.0F, 228.0F)) : (tier2 ? 222 : 162);
        int orbB = tier3 ? Math.round(Mth.lerp(breathe, 255.0F, 148.0F)) : 255;
        drawSprite(mat, orbVc, cx, cy, tier3 ? 11.2F : (tier2 ? 10.0F : 8.5F), 0.0F, orbR, orbG, orbB, orbA);
        gui.flush();

        // 2. Twinkling 4-point starlight flares locked onto top cyan wingtip & arrowhead!
        VertexConsumer starVc = buf.getBuffer(CyreneRenderTypes.guiAdditiveGlow(STAR_FLARE_TEX));
        float tw1 = (float) Math.pow(0.5F + 0.5F * Mth.sin(t * 3.8F + phase), 2.1);
        float tw2 = (float) Math.pow(0.5F + 0.5F * Mth.sin(t * 3.2F + phase + 2.0F), 2.1);

        // Top-right cyan crystal wingtip glint
        drawSprite(mat, starVc, xOffset + 13.0F, yOffset + 2.4F,
                (tier2 ? 3.8F : 2.5F) + tw1 * 1.8F, t * 1.1F,
                tier2 ? 156 : 235, tier2 ? 242 : 210, 255,
                Math.round((tier2 ? 96 : 45) + tw1 * (tier2 ? 140 : 90)));

        // Tier 3 upper-left blazing golden starburst arrowhead flare + orbiting starlight mote
        if (tier3) {
            drawSprite(mat, starVc, xOffset + 3.4F, yOffset + 4.4F,
                    4.4F + tw2 * 2.0F, -t * 1.4F,
                    255, 232, 152, Math.round(115 + tw2 * 135));
            float ang = t * 2.2F + phase;
            drawSprite(mat, starVc, cx + Mth.cos(ang) * 5.8F, cy + Mth.sin(ang) * 5.8F,
                    2.6F + breathe * 1.0F, t * 2.4F,
                    236, 194, 255, Math.round(120 + breathe * 95));
        }
        gui.flush();

        gui.pose().popPose();
        return false;
    }

    private static void drawSprite(
            Matrix4f mat, VertexConsumer vc, float cx, float cy, float halfSize, float rotRad,
            int r, int g, int b, int a
    ) {
        if (a <= 2) return;
        float c = Mth.cos(rotRad) * halfSize;
        float s = Mth.sin(rotRad) * halfSize;
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx - c + s, cy - s - c, 0.0F).color(r, g, b, a).uv(0.0F, 0.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx - c - s, cy - s + c, 0.0F).color(r, g, b, a).uv(0.0F, 1.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx + c - s, cy + s + c, 0.0F).color(r, g, b, a).uv(1.0F, 1.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), cx + c + s, cy + s - c, 0.0F).color(r, g, b, a).uv(1.0F, 0.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }
}
