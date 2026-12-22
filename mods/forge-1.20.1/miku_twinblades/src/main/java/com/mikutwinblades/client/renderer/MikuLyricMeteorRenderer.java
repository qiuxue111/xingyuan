package com.mikutwinblades.client.renderer;

import com.mikutwinblades.entity.MikuLyricMeteorEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * Renders 3D Glowing Karaoke-Reveal Lyric Meteors (唱时逐字出现 -> 完整发光后砸向敌人):
 * - Phase 1 (0 .. revealTicks): Types characters left-to-right one by one in sync with the singer!
 * - Phase 2 (revealTicks .. +9): Completed glowing lyric rockets down trailing cyan-white energy streaks!
 * - Phase 3 (+9 .. +19): Dual expanding horizontal leek-teal & pearl-white shockwave rings on impact!
 */
public class MikuLyricMeteorRenderer extends EntityRenderer<MikuLyricMeteorEntity> {
    public MikuLyricMeteorRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public boolean shouldRender(MikuLyricMeteorEntity entity, Frustum camera, double camX, double camY, double camZ) {
        return true;
    }

    @Override
    public void render(
            MikuLyricMeteorEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        float age = entity.tickCount + partialTick;
        int revealTicks = entity.getRevealTicks();
        int fallEnd = revealTicks + MikuLyricMeteorEntity.FALL_TICKS;
        int totalTicks = entity.getTotalTicks();
        if (age >= totalTicks) return;

        Vec3 cur = entity.sampleCurrentPos(age);
        double rx = Mth.lerp(partialTick, entity.xo, entity.getX());
        double ry = Mth.lerp(partialTick, entity.yo, entity.getY());
        double rz = Mth.lerp(partialTick, entity.zo, entity.getZ());

        poseStack.pushPose();
        poseStack.translate(cur.x - rx, cur.y - ry, cur.z - rz);

        VertexConsumer add = buffer.getBuffer(MikuRenderTypes.ADDITIVE_VFX);

        // 1) Falling Meteor Light Streak (once lyric is complete & diving onto enemy!)
        if (age > revealTicks && age < fallEnd + 3.0F) {
            float diveU = Mth.clamp((age - revealTicks) / (float) MikuLyricMeteorEntity.FALL_TICKS, 0.0F, 1.0F);
            float streakFade = (age <= fallEnd) ? 1.0F : Mth.clamp(1.0F - (age - fallEnd) / 3.0F, 0.0F, 1.0F);
            float streakH = Mth.lerp(diveU, 1.6F, 5.8F);
            Matrix4f mat = poseStack.last().pose();
            float w = 0.28F * streakFade;
            int topA = Math.round(18.0F * streakFade);
            int botA = Math.round(215.0F * streakFade);
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), -w, 0.0F, 0.0F).color(240, 255, 255, botA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), w, 0.0F, 0.0F).color(240, 255, 255, botA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), w * 0.35F, streakH, 0.0F).color(57, 224, 210, topA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), -w * 0.35F, streakH, 0.0F).color(57, 224, 210, topA).endVertex();

            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), 0.0F, 0.0F, -w).color(240, 255, 255, botA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), 0.0F, 0.0F, w).color(240, 255, 255, botA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), 0.0F, streakH, w * 0.35F).color(57, 224, 210, topA).endVertex();
            add.vertex(com.mikutwinblades.client.renderer.VertexMatrices.of(mat), 0.0F, streakH, -w * 0.35F).color(57, 224, 210, topA).endVertex();
        }

        // 2) Impact Shockwave Rings (on smash!)
        if (age >= fallEnd) {
            float impU = Mth.clamp((age - fallEnd) / (float) MikuLyricMeteorEntity.IMPACT_TICKS, 0.0F, 1.0F);
            float fade = (1.0F - impU) * (1.0F - impU);
            Matrix4f mat = poseStack.last().pose();
            float rOuter = Mth.lerp(1.0F - (1.0F - impU) * (1.0F - impU), 0.7F, 4.6F);
            float rInner = Mth.lerp(impU, 0.4F, 3.0F);
            MikuSoundDomainRenderer.drawHorizontalRing(mat, add, rOuter, 0.34F * fade, 0.16F, impU * 1.5F,
                    0x39, 0xF0, 0xE2, Math.round(220 * fade), 32);
            MikuSoundDomainRenderer.drawHorizontalRing(mat, add, rInner, 0.20F * fade, 0.24F, -impU * 2.2F,
                    0xFF, 0xFF, 0xFF, Math.round(235 * fade), 28);
        }

        // 3) 3D Karaoke-Reveal Glowing Billboard Text!
        String fullText = entity.getLyricText();
        if (fullText != null && !fullText.isEmpty()) {
            String displayText = fullText;
            float textAlpha;
            float textScale;

            if (age < revealTicks) {
                // Reveal characters smoothly left-to-right over the first 84% of singing duration,
                // then hold 100% complete & glowing for the final 16% right before diving!
                float typeU = Mth.clamp(age / Math.max(4.0F, revealTicks * 0.84F), 0.0F, 1.0F);
                int totalChars = fullText.length();
                int shown = Mth.clamp((int) Math.ceil(typeU * totalChars), 1, totalChars);
                displayText = fullText.substring(0, shown);

                float readyBoost = (typeU >= 1.0F)
                        ? 1.0F + 0.10F * Mth.sin(((age - revealTicks * 0.84F) / Math.max(1.0F, revealTicks * 0.16F)) * Mth.PI)
                        : 1.0F;
                textScale = 0.088F * readyBoost;
                textAlpha = Mth.clamp(age / 3.0F, 0.25F, 1.0F);
            } else if (age < fallEnd) {
                textScale = 0.098F;
                textAlpha = 1.0F;
            } else {
                float impU = Mth.clamp((age - fallEnd) / (float) MikuLyricMeteorEntity.IMPACT_TICKS, 0.0F, 1.0F);
                textScale = Mth.lerp(impU, 0.115F, 0.165F);
                textAlpha = Mth.clamp(1.0F - impU * 1.25F, 0.0F, 1.0F);
                poseStack.translate(0.0F, impU * 1.1F, 0.0F);
            }

            if (textAlpha > 0.04F && !displayText.isEmpty()) {
                Font font = this.getFont();
                poseStack.pushPose();
                poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
                poseStack.scale(textScale, -textScale, textScale);
                // Anchor on fullText width so characters pop in cleanly left-to-right without horizontal jitter!
                float leftX = -font.width(fullText) * 0.5F;
                Matrix4f textMat = poseStack.last().pose();

                int aByte = Mth.clamp(Math.round(textAlpha * 255.0F), 8, 255);
                int glowA = Mth.clamp(Math.round(textAlpha * 215.0F), 6, 255);
                int tealCol = (glowA << 24) | 0x39E8DC;
                int whiteCol = (aByte << 24) | 0xFFFFFF;
                int bgPlate = (Mth.clamp(Math.round(textAlpha * 90.0F), 0, 255) << 24) | 0x082226;

                font.drawInBatch(displayText, leftX - 1.2F, -4.0F, tealCol, false, textMat, buffer, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
                font.drawInBatch(displayText, leftX + 1.2F, -4.0F, tealCol, false, textMat, buffer, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
                font.drawInBatch(displayText, leftX, -5.2F, tealCol, false, textMat, buffer, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
                font.drawInBatch(displayText, leftX, -2.8F, tealCol, false, textMat, buffer, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
                font.drawInBatch(displayText, leftX, -4.0F, whiteCol, false, textMat, buffer, Font.DisplayMode.NORMAL, bgPlate, LightTexture.FULL_BRIGHT);

                poseStack.popPose();
            }
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(MikuLyricMeteorEntity entity) {
        return new ResourceLocation("minecraft", "textures/misc/white.png");
    }
}
