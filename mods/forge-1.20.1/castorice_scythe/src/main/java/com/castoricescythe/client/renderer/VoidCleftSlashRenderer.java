package com.castoricescythe.client.renderer;

import com.castoricescythe.entity.VoidCleftSlashEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * Faithful 3D recreation of Image 2 & Video 2 (二阶蓄力效果：划开黑紫空间裂口 + 裂口中央青粉虹彩 3D 球形竖瞳龙眼!):
 * - Faces straight across the player's forward sightline (-entity.getYRot(), NO 180° flip!)
 * - Layer 1 (VOID_TEAR_CORE): Jagged pitch-black diagonal spatial tear ripping reality open (daylight & Iris proof!)
 * - Layer 2 (3D Spherical Dragon Eye): Real 28x14 curved 3D hemisphere dome protruding inside the tear:
 *     * Outer iridescent electric cyan-blue lensing rim (#14EEFF -> #2C88FF)
 *     * Mid glowing neon magenta-pink -> deep violet iris with 32 radial fibrous striations
 *     * Tall razor-sharp pitch-black vertical slit dragon pupil tilted ~14° (VOID_TEAR_CORE)
 *     * Blazing pure-white starburst glare right across the center of the pupil!
 * - Layer 3 (ADDITIVE_VOID): Blazing neon-magenta & white upper/lower torn-space lips framing the eye like dimensional eyelids!
 * - Layer 4: Twinkling void starlight specks + 6 fluttering amethyst-pink butterflies!
 */
public class VoidCleftSlashRenderer extends EntityRenderer<VoidCleftSlashEntity> {
    private static final int RIBBON_SEGS = 32;
    private static final int EYE_LON = 28;
    private static final int EYE_LAT = 12;

    public VoidCleftSlashRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
    }

    @Override
    public void render(
            VoidCleftSlashEntity entity, float yaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        float age = entity.tickCount + partialTicks;
        float life = VoidCleftSlashEntity.DEFAULT_LIFETIME;
        float progress = Mth.clamp(age / life, 0.0F, 1.0F);

        // Timeline:
        //  0..3:  Razor slash rips horizontally across air
        //  3..8:  Spatial tear rips wide open & 3D Spherical Dragon Eye swells into view
        //  8..25: Peak Image 2 hold (giant pitch-black tear + glowing cyan-pink spherical vertical-slit dragon eye!)
        // 25..34: Pupil narrows, eye recedes, spatial tear zips shut!
        float cutEnv = Mth.clamp(age / 2.0F, 0.0F, 1.0F);
        float tearOpen = Mth.clamp((age - 1.5F) / 5.5F, 0.0F, 1.0F);
        tearOpen = 1.0F - (1.0F - tearOpen) * (1.0F - tearOpen);
        float closeEnv = age < 24.0F ? 1.0F : Mth.clamp((life - age) / (life - 24.0F), 0.0F, 1.0F);
        float openWidthFactor = tearOpen * closeEnv;
        float masterAlpha = cutEnv * (age < 26.0F ? 1.0F : Mth.clamp((life - age) / 8.0F, 0.0F, 1.0F));
        if (masterAlpha <= 0.02F) {
            return;
        }

        float scale = entity.getScale() * (entity.isJust() ? 1.18F : 1.0F);

        VertexConsumer voidCore = buffer.getBuffer(CastoriceRenderTypes.VOID_TEAR_CORE);
        VertexConsumer add = buffer.getBuffer(CastoriceRenderTypes.ADDITIVE_VOID);

        poseStack.pushPose();
        // Local +Z = away from player (forward), XY plane = perpendicular to player look (faces straight at viewer!)
        poseStack.mulPose(Axis.YP.rotationDegrees(-entity.getYRot()));
        poseStack.mulPose(Axis.XP.rotationDegrees(Mth.clamp(entity.getXRot() * 0.35F, -25.0F, 25.0F)));

        // =========================================================================
        // A. Diagonal Pitch-Black Torn Space Rift + Neon Magenta Torn Lips (Image 2 -21° tilt!)
        // =========================================================================
        poseStack.pushPose();
        poseStack.mulPose(Axis.ZP.rotationDegrees(-21.0F));
        Matrix4f rm = poseStack.last().pose();

        float halfLen = 14.2F * scale * (0.35F + 0.65F * cutEnv);
        float maxHalfH = 3.45F * scale * (0.14F + 0.86F * openWidthFactor);

        // Layer 1: Jagged Pitch-Black Spatial Tear Void Interior (behind eye, z = +0.25)
        drawJaggedSpaceTear(rm, voidCore, halfLen, maxHalfH, 0.25F,
                4, 1, 11, Math.round(masterAlpha * 250.0F),
                24, 5, 58, Math.round(masterAlpha * 235.0F));

        // Twinkling violet starlight specks inside the torn pitch-black dimension
        if (openWidthFactor > 0.25F) {
            for (int i = 0; i < 14; i++) {
                float u = (i + 0.5F) / 14.0F;
                float sx = Mth.lerp(u, -halfLen * 0.72F, halfLen * 0.72F);
                float sy = Mth.sin(i * 2.7F + age * 0.08F) * maxHalfH * 0.55F * Mth.sin(u * Mth.PI);
                float s = (0.09F + (i % 3) * 0.05F) * scale;
                int sa = Math.round(openWidthFactor * masterAlpha * 220.0F);
                add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(rm), sx - s, sy, 0.18F).color(235, 168, 255, sa).endVertex();
                add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(rm), sx, sy + s, 0.18F).color(255, 245, 255, sa).endVertex();
                add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(rm), sx + s, sy, 0.18F).color(235, 168, 255, sa).endVertex();
                add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(rm), sx, sy - s, 0.18F).color(255, 245, 255, sa).endVertex();
            }
        }

        // Layer 3: Upper & Lower Blazing Neon-Magenta Torn-Space Lips (in front at z = -0.35 so they frame the spherical eye like eyelids!)
        drawTornSpaceLip(rm, add, halfLen * 1.04F, maxHalfH * 0.84F, maxHalfH * 1.24F, -0.35F,
                255, 74, 248, Math.round(masterAlpha * 250.0F), 255, 238, 255, Math.round(masterAlpha * 255.0F));
        drawTornSpaceLip(rm, add, halfLen * 1.04F, -maxHalfH * 0.84F, -maxHalfH * 1.24F, -0.35F,
                255, 74, 248, Math.round(masterAlpha * 250.0F), 255, 238, 255, Math.round(masterAlpha * 255.0F));

        // Electric deep-violet outer aura haze along both lips
        drawTornSpaceLip(rm, add, halfLen * 1.08F, maxHalfH * 1.12F, maxHalfH * 1.85F, -0.32F,
                122, 42, 255, Math.round(masterAlpha * 165.0F), 122, 42, 255, 0);
        drawTornSpaceLip(rm, add, halfLen * 1.08F, -maxHalfH * 1.12F, -maxHalfH * 1.85F, -0.32F,
                122, 42, 255, Math.round(masterAlpha * 165.0F), 122, 42, 255, 0);

        // Initial razor-bright white-pink slash line (ticks 0..7)
        float initFlash = Mth.clamp(1.0F - age / 7.5F, 0.0F, 1.0F);
        if (initFlash > 0.02F) {
            drawJaggedSpaceTear(rm, add, halfLen * 1.12F, 0.52F * scale * initFlash, -0.45F,
                    255, 250, 255, Math.round(initFlash * 255.0F), 255, 118, 255, Math.round(initFlash * 235.0F));
        }
        poseStack.popPose();

        // =========================================================================
        // B. TRUE 3D SPHERICAL DRAGON EYE INSIDE THE TORN SPACE (CENTER OF IMAGE 2!)
        //    Curved 3D orb protruding gently toward the viewer (negative Z) inside the tear:
        //    - Outer electric cyan-turquoise curved lensing rim (#14EEFF -> #2C88FF)
        //    - Radiant pink-magenta -> violet spherical fibrous iris
        //    - Tall pitch-black tilted vertical slit dragon pupil (VOID_TEAR_CORE)
        //    - Blazing white starburst core glare right across the pupil center!
        // =========================================================================
        float eyeEnv = Mth.clamp((age - 2.2F) / 4.8F, 0.0F, 1.0F) * closeEnv;
        if (eyeEnv > 0.03F) {
            poseStack.pushPose();
            // Slight 3D pop forward so the eye clearly sits inside the opened spatial rift
            poseStack.translate(0.0, 0.0, 0.10);
            float eyeRadius = (3.15F * scale) * (0.68F + 0.32F * eyeEnv);
            float eyeDepth = eyeRadius * 0.58F;
            Matrix4f em = poseStack.last().pose();

            // 1. Curved 3D Spherical Eye Dome (Cyan outer rim -> Neon Pink-Magenta -> Deep Violet inner iris!)
            renderSphericalDragonEyeDome(em, voidCore, add, eyeRadius, eyeDepth, eyeEnv * masterAlpha, age);

            // 2. 32 Radial Fibrous Iris Striations curving along the 3D sphere surface!
            renderIrisFibers(em, voidCore, add, eyeRadius, eyeDepth, eyeEnv * masterAlpha, age);

            // 3. Tall Razor-Sharp Pitch-Black Vertical Slit Dragon Pupil tilted -14° (exact Image 2 pupil!)
            poseStack.pushPose();
            poseStack.mulPose(Axis.ZP.rotationDegrees(-14.0F));
            Matrix4f pm = poseStack.last().pose();
            float pupilHalfH = eyeRadius * 0.88F;
            // Subtle breathing contraction as the eye glares then closes
            float pupilHalfW = eyeRadius * (0.115F * (0.45F + 0.55F * eyeEnv));
            renderVerticalSlitPupil(pm, voidCore, add, pupilHalfW, pupilHalfH, eyeDepth + 0.06F, eyeEnv * masterAlpha);
            poseStack.popPose();

            // 4. Blazing Pure-White Core Glare + Radial Starburst Needles right across the pupil center!
            float glareEnv = eyeEnv * (0.72F + 0.28F * Mth.clamp(1.0F - (age - 4.0F) / 14.0F, 0.0F, 1.0F));
            renderEyeCenterGlare(em, add, eyeRadius, eyeDepth + 0.12F, glareEnv * masterAlpha, age);

            poseStack.popPose();
        }

        // =========================================================================
        // C. 6 Glowing Flapping Amethyst-Pink Butterflies Scattering Around the Torn Rift!
        // =========================================================================
        for (int i = 0; i < 6; i++) {
            float ang = i * 1.06F + progress * 0.42F;
            float dist = (3.8F + progress * 8.2F) * scale * (0.78F + (i % 3) * 0.20F);
            float bx = Mth.cos(ang) * dist;
            float by = ((i % 2 == 0 ? 1.2F : -0.8F) * 1.4F) + progress * 2.0F;
            float bz = -0.6F + Mth.sin(ang) * 2.8F;
            float flap = Mth.sin(age * 0.95F + i * 1.7F) * 42.0F;

            poseStack.pushPose();
            poseStack.translate(bx, by, bz);
            poseStack.mulPose(Axis.YP.rotationDegrees(-ang * Mth.RAD_TO_DEG + 90.0F));
            poseStack.scale(0.88F * scale, 0.88F * scale, 0.88F * scale);
            drawMiniButterfly(poseStack, add, flap, Math.round(masterAlpha * 235.0F));
            poseStack.popPose();
        }

        poseStack.popPose();
    }

    /**
     * Renders the true curved 3D spherical orb of the dragon eye (front hemisphere protruding along -Z).
     */
    private static void renderSphericalDragonEyeDome(
            Matrix4f m, VertexConsumer voidCore, VertexConsumer add,
            float R, float depthZ, float alpha, float age
    ) {
        for (int lat = 0; lat < EYE_LAT; lat++) {
            float f0 = lat / (float) EYE_LAT;         // 0 = center of eye, 1 = outer spherical rim
            float f1 = (lat + 1) / (float) EYE_LAT;
            float theta0 = f0 * (Mth.PI * 0.5F);
            float theta1 = f1 * (Mth.PI * 0.5F);

            float rad0 = Mth.sin(theta0) * R;
            float rad1 = Mth.sin(theta1) * R;
            float z0 = -Mth.cos(theta0) * depthZ;
            float z1 = -Mth.cos(theta1) * depthZ;

            int[] c0 = sampleEyeSphereColor(f0);
            int[] c1 = sampleEyeSphereColor(f1);
            int a0 = Math.round(alpha * c0[3]);
            int a1 = Math.round(alpha * c1[3]);

            // Solid translucent spherical base (ensures eye reads rich & solid even in bright daylight!)
            for (int lon = 0; lon < EYE_LON; lon++) {
                float p0 = (float) (Math.PI * 2.0 * lon / EYE_LON);
                float p1 = (float) (Math.PI * 2.0 * (lon + 1) / EYE_LON);
                float cx0 = Mth.cos(p0), sy0 = Mth.sin(p0);
                float cx1 = Mth.cos(p1), sy1 = Mth.sin(p1);

                voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cx0 * rad0, sy0 * rad0, z0).color(c0[0], c0[1], c0[2], a0).endVertex();
                voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cx0 * rad1, sy0 * rad1, z1).color(c1[0], c1[1], c1[2], a1).endVertex();
                voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cx1 * rad1, sy1 * rad1, z1).color(c1[0], c1[1], c1[2], a1).endVertex();
                voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cx1 * rad0, sy1 * rad0, z0).color(c0[0], c0[1], c0[2], a0).endVertex();

                // Additive luminous bloom on the cyan outer rim (f >= 0.78) and glowing pink mid-iris!
                if (f1 >= 0.76F) {
                    int rimA0 = f0 >= 0.76F ? Math.round(alpha * 220.0F) : 0;
                    int rimA1 = Math.round(alpha * (f1 > 0.94F ? 160.0F : 245.0F));
                    add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cx0 * rad0, sy0 * rad0, z0 - 0.02F).color(34, 228, 255, rimA0).endVertex();
                    add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cx0 * rad1, sy0 * rad1, z1 - 0.02F).color(24, 238, 255, rimA1).endVertex();
                    add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cx1 * rad1, sy1 * rad1, z1 - 0.02F).color(24, 238, 255, rimA1).endVertex();
                    add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cx1 * rad0, sy1 * rad0, z0 - 0.02F).color(34, 228, 255, rimA0).endVertex();
                } else if (f1 >= 0.30F) {
                    int glowA = Math.round(alpha * 115.0F);
                    add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cx0 * rad0, sy0 * rad0, z0 - 0.02F).color(255, 118, 244, glowA).endVertex();
                    add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cx0 * rad1, sy0 * rad1, z1 - 0.02F).color(235, 86, 255, glowA).endVertex();
                    add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cx1 * rad1, sy1 * rad1, z1 - 0.02F).color(235, 86, 255, glowA).endVertex();
                    add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cx1 * rad0, sy1 * rad0, z0 - 0.02F).color(255, 118, 244, glowA).endVertex();
                }
            }
        }
    }

    /**
     * Exact radial color profile sampled from Image 2's spherical dragon eye:
     * center (0.0) glowing white-pink -> mid (0.45) vibrant hot magenta-violet -> inner rim (0.78) bright pink-lavender -> outer rim (0.90..1.0) electric cyan-blue!
     */
    private static int[] sampleEyeSphereColor(float f) {
        if (f < 0.28F) {
            float u = f / 0.28F;
            return new int[]{
                    Math.round(Mth.lerp(u, 255, 242)),
                    Math.round(Mth.lerp(u, 236, 138)),
                    255, 242
            };
        } else if (f < 0.68F) {
            float u = (f - 0.28F) / 0.40F;
            return new int[]{
                    Math.round(Mth.lerp(u, 242, 165)),
                    Math.round(Mth.lerp(u, 138, 48)),
                    Math.round(Mth.lerp(u, 255, 222)), 235
            };
        } else if (f < 0.84F) {
            float u = (f - 0.68F) / 0.16F;
            return new int[]{
                    Math.round(Mth.lerp(u, 165, 255)),
                    Math.round(Mth.lerp(u, 48, 128)),
                    Math.round(Mth.lerp(u, 222, 246)), 238
            };
        } else {
            float u = (f - 0.84F) / 0.16F;
            return new int[]{
                    Math.round(Mth.lerp(u, 44, 24)),
                    Math.round(Mth.lerp(u, 228, 148)),
                    255,
                    Math.round(Mth.lerp(u, 242, 165))
            };
        }
    }

    /**
     * 32 radial dark-violet & bright pink-white fibrous iris striations following the 3D sphere curvature!
     */
    private static void renderIrisFibers(
            Matrix4f m, VertexConsumer voidCore, VertexConsumer add,
            float R, float depthZ, float alpha, float age
    ) {
        int rays = 32;
        for (int i = 0; i < rays; i++) {
            float ang = (float) (Math.PI * 2.0 * i / rays) + age * 0.012F;
            float spread = (float) (Math.PI / rays) * 0.55F;
            float fIn = 0.22F;
            float fOut = (i % 2 == 0) ? 0.82F : 0.72F;

            float r0 = Mth.sin(fIn * Mth.HALF_PI) * R;
            float r1 = Mth.sin(fOut * Mth.HALF_PI) * R;
            float z0 = -Mth.cos(fIn * Mth.HALF_PI) * depthZ - 0.03F;
            float z1 = -Mth.cos(fOut * Mth.HALF_PI) * depthZ - 0.03F;

            float cL = Mth.cos(ang - spread), sL = Mth.sin(ang - spread);
            float cR = Mth.cos(ang + spread), sR = Mth.sin(ang + spread);
            float cM = Mth.cos(ang), sM = Mth.sin(ang);

            if (i % 2 == 0) {
                // Dark radial abyssal iris vein for mythic dragon eye depth (Image 2 right-half dark veins!)
                int da = Math.round(alpha * 175.0F);
                voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cM * r0, sM * r0, z0).color(24, 4, 52, da).endVertex();
                voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cL * r1, sL * r1, z1).color(44, 8, 88, 0).endVertex();
                voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cR * r1, sR * r1, z1).color(44, 8, 88, 0).endVertex();
                voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cM * r0, sM * r0, z0).color(24, 4, 52, da).endVertex();
            } else {
                // Luminous white-pink radiating iris flare fiber
                int ba = Math.round(alpha * 165.0F);
                add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cM * r0, sM * r0, z0 - 0.01F).color(255, 224, 255, ba).endVertex();
                add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cL * r1, sL * r1, z1 - 0.01F).color(255, 96, 242, 0).endVertex();
                add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cR * r1, sR * r1, z1 - 0.01F).color(255, 96, 242, 0).endVertex();
                add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), cM * r0, sM * r0, z0 - 0.01F).color(255, 224, 255, ba).endVertex();
            }
        }
    }

    /**
     * Tall razor-sharp pitch-black vertical slit dragon pupil curving cleanly over the front of the 3D sphere!
     */
    private static void renderVerticalSlitPupil(
            Matrix4f m, VertexConsumer voidCore, VertexConsumer add,
            float halfW, float halfH, float frontDepthZ, float alpha
    ) {
        int segs = 14;
        int pa = Math.round(alpha * 255.0F);
        int rimA = Math.round(alpha * 235.0F);
        for (int i = 0; i < segs; i++) {
            float u0 = i / (float) segs;
            float u1 = (i + 1) / (float) segs;
            float y0 = Mth.lerp(u0, -halfH, halfH);
            float y1 = Mth.lerp(u1, -halfH, halfH);
            // Sharp almond/slit profile: pointed needle tips at top & bottom, narrow sleek center!
            float t0 = Mth.sin(u0 * Mth.PI);
            float t1 = Mth.sin(u1 * Mth.PI);
            float w0 = halfW * t0 * t0;
            float w1 = halfW * t1 * t1;
            // Curve Z gently with the sphere surface!
            float z0 = -frontDepthZ * Mth.sqrt(Math.max(0.08F, 1.0F - (y0 / (halfH * 1.12F)) * (y0 / (halfH * 1.12F))));
            float z1 = -frontDepthZ * Mth.sqrt(Math.max(0.08F, 1.0F - (y1 / (halfH * 1.12F)) * (y1 / (halfH * 1.12F))));

            // Pitch-black vertical slit pupil core
            voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), -w0, y0, z0).color(4, 0, 10, pa).endVertex();
            voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), w0, y0, z0).color(4, 0, 10, pa).endVertex();
            voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), w1, y1, z1).color(4, 0, 10, pa).endVertex();
            voidCore.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), -w1, y1, z1).color(4, 0, 10, pa).endVertex();

            // Crisp neon violet-white pupil outline rim so the vertical slit reads dramatically against the white glare!
            float ew0 = w0 + 0.06F * t0;
            float ew1 = w1 + 0.06F * t1;
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), -ew0, y0, z0 + 0.01F).color(235, 118, 255, rimA).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), -w0, y0, z0 + 0.01F).color(255, 240, 255, rimA).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), -w1, y1, z1 + 0.01F).color(255, 240, 255, rimA).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), -ew1, y1, z1 + 0.01F).color(235, 118, 255, rimA).endVertex();

            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), w0, y0, z0 + 0.01F).color(255, 240, 255, rimA).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), ew0, y0, z0 + 0.01F).color(235, 118, 255, rimA).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), ew1, y1, z1 + 0.01F).color(235, 118, 255, rimA).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), w1, y1, z1 + 0.01F).color(255, 240, 255, rimA).endVertex();
        }
    }

    private static void renderEyeCenterGlare(
            Matrix4f m, VertexConsumer add, float R, float frontZ, float alpha, float age
    ) {
        int segs = 20;
        float rCore = R * 0.34F;
        int ca = Math.round(alpha * 225.0F);
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / segs);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / segs);
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0, 0, -frontZ).color(255, 252, 255, ca).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), Mth.cos(a0) * rCore, Mth.sin(a0) * rCore, -frontZ).color(255, 172, 255, 0).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), Mth.cos(a1) * rCore, Mth.sin(a1) * rCore, -frontZ).color(255, 172, 255, 0).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0, 0, -frontZ).color(255, 252, 255, ca).endVertex();
        }
        // 8 sharp starburst glare needles radiating from center of the eye
        for (int i = 0; i < 8; i++) {
            float ang = (float) (Math.PI * 2.0 * i / 8.0) + age * 0.03F;
            float c = Mth.cos(ang), s = Mth.sin(ang);
            float px = -s * 0.14F, py = c * 0.14F;
            float len = R * (i % 2 == 0 ? 1.05F : 0.68F);
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), px, py, -frontZ).color(255, 250, 255, Math.round(alpha * 235.0F)).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), -px, -py, -frontZ).color(255, 250, 255, Math.round(alpha * 235.0F)).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c * len, s * len, -frontZ + 0.15F).color(255, 96, 245, 0).endVertex();
            add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c * len, s * len, -frontZ + 0.15F).color(255, 96, 245, 0).endVertex();
        }
    }

    private static float jag(int i, float amp) {
        return (((i * 11) % 7) - 3) * 0.34F * amp;
    }

    private static void drawJaggedSpaceTear(
            Matrix4f m, VertexConsumer vc, float halfLen, float halfH, float zOff,
            int cR, int cG, int cB, int cA, int eR, int eG, int eB, int eA
    ) {
        for (int i = 0; i < RIBBON_SEGS; i++) {
            float u0 = i / (float) RIBBON_SEGS;
            float u1 = (i + 1) / (float) RIBBON_SEGS;
            float x0 = Mth.lerp(u0, -halfLen, halfLen);
            float x1 = Mth.lerp(u1, -halfLen, halfLen);
            float t0 = Mth.sin(u0 * Mth.PI);
            float t1 = Mth.sin(u1 * Mth.PI);
            // Tapered eye-opening almond/lens silhouette widened around center to cradle the spherical dragon eye!
            float wTop0 = halfH * t0 + jag(i, 0.32F) * t0;
            float wTop1 = halfH * t1 + jag(i + 1, 0.32F) * t1;
            float wBot0 = halfH * t0 + jag(i + 3, 0.32F) * t0;
            float wBot1 = halfH * t1 + jag(i + 4, 0.32F) * t1;

            int aC0 = Math.round(cA * Math.min(1.0F, t0 * 1.4F));
            int aC1 = Math.round(cA * Math.min(1.0F, t1 * 1.4F));
            int aE0 = Math.round(eA * t0);
            int aE1 = Math.round(eA * t1);

            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0, wTop0, zOff).color(eR, eG, eB, aE0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0, 0.0F, zOff).color(cR, cG, cB, aC0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1, 0.0F, zOff).color(cR, cG, cB, aC1).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1, wTop1, zOff).color(eR, eG, eB, aE1).endVertex();

            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0, 0.0F, zOff).color(cR, cG, cB, aC0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0, -wBot0, zOff).color(eR, eG, eB, aE0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1, -wBot1, zOff).color(eR, eG, eB, aE1).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1, 0.0F, zOff).color(cR, cG, cB, aC1).endVertex();
        }
    }

    private static void drawTornSpaceLip(
            Matrix4f m, VertexConsumer vc, float halfLen, float innerH, float outerH, float zOff,
            int rOut, int gOut, int bOut, int aOut, int rIn, int gIn, int bIn, int aIn
    ) {
        for (int i = 0; i < RIBBON_SEGS; i++) {
            float u0 = i / (float) RIBBON_SEGS;
            float u1 = (i + 1) / (float) RIBBON_SEGS;
            float x0 = Mth.lerp(u0, -halfLen, halfLen);
            float x1 = Mth.lerp(u1, -halfLen, halfLen);
            float t0 = Mth.sin(u0 * Mth.PI);
            float t1 = Mth.sin(u1 * Mth.PI);
            float j0 = jag(i + (innerH > 0 ? 0 : 3), 0.28F) * t0;
            float j1 = jag(i + 1 + (innerH > 0 ? 0 : 3), 0.28F) * t1;

            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0, outerH * t0 + j0, zOff).color(rOut, gOut, bOut, Math.round(aOut * t0)).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0, innerH * t0 + j0, zOff).color(rIn, gIn, bIn, Math.round(aIn * t0)).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1, innerH * t1 + j1, zOff).color(rIn, gIn, bIn, Math.round(aIn * t1)).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1, outerH * t1 + j1, zOff).color(rOut, gOut, bOut, Math.round(aOut * t1)).endVertex();
        }
    }

    private static void drawMiniButterfly(PoseStack poseStack, VertexConsumer vc, float flapDeg, int a) {
        for (int side : new int[]{-1, 1}) {
            poseStack.pushPose();
            poseStack.mulPose(Axis.ZP.rotationDegrees(side * flapDeg));
            Matrix4f m = poseStack.last().pose();
            float s = side;
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0.0F, 0.0F, 0.14F).color(255, 245, 255, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), s * 0.56F, 0.05F, 0.30F).color(246, 112, 255, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), s * 0.60F, 0.0F, -0.10F).color(186, 86, 255, Math.round(a * 0.85F)).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), 0.0F, 0.0F, -0.12F).color(255, 235, 255, a).endVertex();
            poseStack.popPose();
        }
    }

    @Override
    public ResourceLocation getTextureLocation(VoidCleftSlashEntity entity) {
        return new ResourceLocation("minecraft", "textures/misc/white.png");
    }
}
