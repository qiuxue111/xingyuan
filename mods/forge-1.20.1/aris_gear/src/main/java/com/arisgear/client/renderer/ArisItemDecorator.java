package com.arisgear.client.renderer;

import com.arisgear.ArisGearMod;
import com.arisgear.item.ArisArmorItem;
import com.arisgear.item.ArisRailgunItem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.IItemDecorator;
import org.joml.Matrix4f;

/**
 * Live animated slot VFX decorator for all 5 Aris Armed Gear items across every hotbar,
 * inventory, chest, and Creative tab slot — aligned 1:1 with Firefly Sword, Castorice Scythe,
 * Thousand Demon Daggers, and Cyrene Bow!
 */
public final class ArisItemDecorator implements IItemDecorator {
    public static final ArisItemDecorator INSTANCE = new ArisItemDecorator();

    private static final ResourceLocation GLOW_ORB_TEX = ArisGearMod.id("textures/vfx/aris_glow_orb.png");
    private static final ResourceLocation STAR_FLARE_TEX = ArisGearMod.id("textures/vfx/aris_star_flare.png");

    private ArisItemDecorator() {
    }

    @Override
    public boolean render(GuiGraphics gui, Font font, ItemStack stack, int xOffset, int yOffset) {
        if (!com.arisgear.client.ArisVfxSettings.itemGlow()) {
            return false;
        }
        Item item = stack.getItem();
        boolean isRailgun = item instanceof ArisRailgunItem;
        boolean isArmor = item instanceof ArisArmorItem;
        if (!isRailgun && !isArmor) {
            return false;
        }
        boolean flagship = isRailgun || (item instanceof ArisArmorItem armor && armor.isFlagshipPiece());

        float t = (Util.getMillis() % 120_000L) * 0.001F;
        float phaseOffset = xOffset * 0.07F + yOffset * 0.11F;
        float breathe = 0.5F + 0.5F * Mth.sin(t * (flagship ? 3.4F : 2.7F) + phaseOffset);

        gui.pose().pushPose();
        gui.pose().translate(0.0F, 0.0F, 200.0F);
        Matrix4f mat = gui.pose().last().pose();
        MultiBufferSource.BufferSource buffer = gui.bufferSource();

        float x0 = xOffset;
        float y0 = yOffset;
        float cx = x0 + 8.0F;
        float cy = y0 + 8.0F;

        // 1. Soft breathing Millennium cyber-cyan / aqua-white additive aura orb
        VertexConsumer orbVc = buffer.getBuffer(ArisRenderTypes.guiAdditiveGlow(GLOW_ORB_TEX));
        int orbAlpha = Math.round((flagship ? 86.0F : 68.0F) + breathe * (flagship ? 42.0F : 32.0F));
        int orbR = flagship ? Math.round(Mth.lerp(breathe, 74.0F, 182.0F)) : 82;
        int orbG = flagship ? Math.round(Mth.lerp(breathe, 214.0F, 250.0F)) : 226;
        int orbB = 255;
        drawGlowSprite(mat, orbVc, cx, cy, flagship ? 11.2F : 10.2F, 0.0F, orbR, orbG, orbB, orbAlpha);
        gui.flush();

        // 2. Diagonal flowing cyan-white crystal sheen + crisp Millennium cyber corner brackets
        VertexConsumer addVc = buffer.getBuffer(ArisRenderTypes.GUI_ADDITIVE);
        renderDiagonalSheen(mat, addVc, x0, y0, t, phaseOffset, flagship);
        renderCornerAccents(mat, addVc, x0, y0, breathe, flagship);
        gui.flush();

        // 3. Twinkling 4-point optical starlight glints locked onto each piece's focal accents
        VertexConsumer starVc = buffer.getBuffer(ArisRenderTypes.guiAdditiveGlow(STAR_FLARE_TEX));
        float f1 = (float) Math.pow(0.5F + 0.5F * Mth.sin(t * 3.8F + phaseOffset), 2.2);
        float f2 = (float) Math.pow(0.5F + 0.5F * Mth.sin(t * 3.1F + phaseOffset + 2.1F), 2.2);

        float p1x, p1y, p2x, p2y;
        if (isRailgun) {
            // Diagonal railgun muzzle (top-right) & power core (lower-left)
            p1x = 13.6F; p1y = 2.6F;
            p2x = 5.4F;  p2y = 10.8F;
        } else {
            ArmorItem.Type type = ((ArisArmorItem) item).getType();
            switch (type) {
                case HELMET -> {
                    // Halo crown & cyan headset core
                    p1x = 8.0F;  p1y = 2.6F;
                    p2x = 12.6F; p2y = 7.4F;
                }
                case CHESTPLATE -> {
                    // Right/Left wing emitter tips
                    p1x = 13.2F; p1y = 6.2F;
                    p2x = 3.0F;  p2y = 6.2F;
                }
                case LEGGINGS -> {
                    // Waist stabilizer wing tips
                    p1x = 13.4F; p1y = 11.4F;
                    p2x = 3.2F;  p2y = 11.4F;
                }
                default -> {
                    // Dual heel vernier thruster nozzles
                    p1x = 11.8F; p1y = 12.2F;
                    p2x = 4.4F;  p2y = 12.2F;
                }
            }
        }

        int a1 = Math.round((flagship ? 96.0F : 76.0F) + f1 * (flagship ? 140.0F : 132.0F));
        float r1 = (flagship ? 4.2F : 3.5F) + f1 * 1.8F;
        drawGlowSprite(mat, starVc, x0 + p1x, y0 + p1y, r1, t * 1.1F, 215, 250, 255, a1);

        int a2 = Math.round((flagship ? 92.0F : 72.0F) + f2 * (flagship ? 132.0F : 124.0F));
        float r2 = (flagship ? 3.8F : 3.2F) + f2 * 1.6F;
        drawGlowSprite(mat, starVc, x0 + p2x, y0 + p2y, r2, -t * 1.3F, 140, 242, 255, a2);

        // Orbiting Millennium halo sparkle on flagship items (Railgun & Wing Carrier Chestplate)
        if (flagship) {
            float orbitAng = t * 2.1F + phaseOffset;
            float ox = cx + Mth.cos(orbitAng) * 5.8F;
            float oy = cy + Mth.sin(orbitAng) * 5.8F;
            drawGlowSprite(mat, starVc, ox, oy, 2.6F + breathe * 1.0F, t * 2.4F,
                    175, 246, 255, Math.round(126.0F + breathe * 88.0F));
        }
        gui.flush();

        gui.pose().popPose();
        return false;
    }

    private static void renderDiagonalSheen(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, float t, float phaseOffset, boolean flagship
    ) {
        float cycle = (t * 0.42F + phaseOffset * 0.15F) % 1.0F;
        if (cycle > 0.44F) {
            return;
        }
        float p = cycle / 0.44F;
        float env = Mth.sin(p * (float) Math.PI);
        int peakA = Math.round(env * (flagship ? 96.0F : 76.0F));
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
                x0 + lx0, y0 + ly0, 96, 224, 255, 0,
                x0 + lx1, y0 + ly1, 238, 252, 255, peakA,
                x0 + Mth.clamp(lx1 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly1 + 1.8F, 0.5F, 15.5F), 238, 252, 255, peakA,
                x0 + Mth.clamp(lx0 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly0 + 1.8F, 0.5F, 15.5F), 96, 224, 255, 0);
        emitQuad(mat, vc,
                x0 + lx1, y0 + ly1, 238, 252, 255, peakA,
                x0 + lx2, y0 + ly2, 96, 224, 255, 0,
                x0 + Mth.clamp(lx2 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly2 + 1.8F, 0.5F, 15.5F), 96, 224, 255, 0,
                x0 + Mth.clamp(lx1 + 1.8F, 0.5F, 15.5F), y0 + Mth.clamp(ly1 + 1.8F, 0.5F, 15.5F), 238, 252, 255, peakA);
    }

    private static void renderCornerAccents(Matrix4f mat, VertexConsumer vc, float x0, float y0, float breathe, boolean flagship) {
        int a = Math.round((flagship ? 104.0F : 80.0F) + breathe * (flagship ? 88.0F : 70.0F));
        int r = Math.round(Mth.lerp(breathe, 78.0F, flagship ? 228.0F : 196.0F));
        int g = Math.round(Mth.lerp(breathe, 214.0F, 250.0F));
        int b = 255;
        float len = flagship ? 4.3F : 3.5F;
        float th = flagship ? 0.95F : 0.85F;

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
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0, y0, 0.0F).color(r0, g0, b0, a0).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1, y1, 0.0F).color(r1, g1, b1, a1).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x2, y2, 0.0F).color(r2, g2, b2, a2).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x3, y3, 0.0F).color(r3, g3, b3, a3).endVertex();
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

        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0, y0, 0.0F).color(red, green, blue, alpha).uv(0.0F, 0.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1, y1, 0.0F).color(red, green, blue, alpha).uv(0.0F, 1.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x2, y2, 0.0F).color(red, green, blue, alpha).uv(1.0F, 1.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x3, y3, 0.0F).color(red, green, blue, alpha).uv(1.0F, 0.0F).uv2(LightTexture.FULL_BRIGHT).endVertex();
    }
}
