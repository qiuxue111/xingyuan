package com.castoricescythe.client.renderer;

import com.castoricescythe.item.CastoricePolluxScytheItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Video 2 Charging Aura VFX Renderer (compatible with YSM 2.6.5, Vanilla, Sodium & Iris!):
 * 1. World-Space 3D Magenta-Violet Gather Halo Ring + Ground Sigil + 4 Orbiting Glowing Butterflies (Video 2 #02..#05 & #03!)
 * 2. First-Person Screen-Flank Neon Magenta-Cyan-Violet Energy Vignette while holding RMB to charge!
 */
public final class CastoriceChargeVfxRenderer {
    private static final float CHARGE_READY = 10.0F;
    private static final float JUST_START = 14.0F;
    private static final float JUST_END = 24.0F;
    private static final int SEGS = 28;

    private CastoriceChargeVfxRenderer() {
    }

    public static void renderWorldChargeAuras(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        float partialTicks = event.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vec3 camPos = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();

        for (Player player : mc.level.players()) {
            if (!player.isAlive() || !player.isUsingItem()) {
                continue;
            }
            if (!(player.getUseItem().getItem() instanceof CastoricePolluxScytheItem)) {
                continue;
            }
            float ticks = player.getTicksUsingItem() + partialTicks;
            if (ticks < 1.0F) {
                continue;
            }
            boolean localFp = firstPerson && player == mc.player;
            renderPlayerChargeHalo(poseStack, buffer, camPos, player, ticks, partialTicks, localFp);
        }
    }

    private static void renderPlayerChargeHalo(
            PoseStack poseStack, MultiBufferSource.BufferSource buffer, Vec3 camPos,
            Player player, float ticks, float partialTicks, boolean localFp
    ) {
        double px = Mth.lerp(partialTicks, player.xo, player.getX()) - camPos.x;
        double py = Mth.lerp(partialTicks, player.yo, player.getY()) - camPos.y;
        double pz = Mth.lerp(partialTicks, player.zo, player.getZ()) - camPos.z;

        float ramp = Mth.clamp(ticks / CHARGE_READY, 0.0F, 1.0F);
        boolean ready = ticks >= CHARGE_READY;
        boolean inJust = ticks >= JUST_START && ticks <= JUST_END;
        float alpha = (localFp ? 0.45F : 0.95F) * ramp;

        int mainR = inJust ? 255 : (ready ? 236 : 196);
        int mainG = inJust ? 196 : (ready ? 108 : 88);
        int mainB = 255;

        VertexConsumer add = buffer.getBuffer(CastoriceRenderTypes.ADDITIVE_VOID);
        VertexConsumer dark = buffer.getBuffer(CastoriceRenderTypes.AMETHYST_GLASS);

        poseStack.pushPose();
        poseStack.translate(px, py, pz);

        // 1. Ground spinning amethyst gather ring around caster's feet
        poseStack.pushPose();
        poseStack.translate(0.0, 0.10, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(ticks * 4.5F));
        float gr = 1.25F + 0.55F * ramp;
        drawRingXZ(poseStack.last().pose(), add, gr, gr - 0.24F, mainR, mainG, mainB, Math.round(alpha * 215.0F));
        drawRingXZ(poseStack.last().pose(), dark, gr * 0.92F, gr * 0.65F, 36, 8, 72, Math.round(alpha * 145.0F));
        poseStack.popPose();

        // 2. Signature Video 2 #03 Vertical Magenta-Violet Halo Ring behind/around the caster!
        if (!localFp) {
            poseStack.pushPose();
            poseStack.translate(0.0, 1.25, 0.0);
            float bodyYaw = Mth.lerp(partialTicks, player.yBodyRotO, player.yBodyRot);
            poseStack.mulPose(Axis.YP.rotationDegrees(-bodyYaw));
            poseStack.mulPose(Axis.XP.rotationDegrees(14.0F));
            poseStack.mulPose(Axis.ZP.rotationDegrees(ticks * 5.2F));
            float hr = 1.15F + 0.85F * ramp;
            drawRingXY(poseStack.last().pose(), add, hr, hr - 0.18F, mainR, mainG, mainB, Math.round(alpha * 235.0F));
            if (inJust) {
                // Cyan-white iridescent outer shimmer during JUST window!
                drawRingXY(poseStack.last().pose(), add, hr + 0.22F, hr + 0.04F, 56, 232, 255, Math.round(alpha * 200.0F));
            }
            poseStack.popPose();
        }

        // 3. 4 Orbiting glowing amethyst butterflies circling the charging player!
        for (int i = 0; i < 4; i++) {
            float ang = ticks * 0.16F + i * (Mth.PI * 0.5F);
            float rad = 1.15F + 0.35F * Mth.sin(ticks * 0.12F + i);
            float by = 0.85F + 0.65F * Mth.sin(ticks * 0.14F + i * 1.3F);
            float flap = Mth.sin(ticks * 0.95F + i) * 38.0F;
            poseStack.pushPose();
            poseStack.translate(Mth.cos(ang) * rad, by, Mth.sin(ang) * rad);
            poseStack.mulPose(Axis.YP.rotationDegrees(-ang * Mth.RAD_TO_DEG));
            poseStack.scale(0.55F, 0.55F, 0.55F);
            for (int side : new int[]{-1, 1}) {
                poseStack.pushPose();
                poseStack.mulPose(Axis.ZP.rotationDegrees(side * flap));
                Matrix4f bm = poseStack.last().pose();
                add.addVertex(bm, 0, 0, 0.12F).setColor(255, 245, 255, Math.round(alpha * 235.0F));
                add.addVertex(bm, side * 0.52F, 0.04F, 0.26F).setColor(mainR, mainG, mainB, Math.round(alpha * 225.0F));
                add.addVertex(bm, side * 0.50F, 0.0F, -0.14F).setColor(175, 76, 255, Math.round(alpha * 185.0F));
                add.addVertex(bm, 0, 0, -0.12F).setColor(255, 235, 255, Math.round(alpha * 220.0F));
                poseStack.popPose();
            }
            poseStack.popPose();
        }

        poseStack.popPose();
        buffer.endLastBatch();
    }

    public static void renderFirstPersonChargeOverlay(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui || !player.isUsingItem()) {
            return;
        }
        if (!(player.getUseItem().getItem() instanceof CastoricePolluxScytheItem)) {
            return;
        }
        float ticks = player.getTicksUsingItem() + event.getPartialTick().getGameTimeDeltaPartialTick(true);
        float ramp = Mth.clamp(ticks / CHARGE_READY, 0.0F, 1.0F);
        boolean inJust = ticks >= JUST_START && ticks <= JUST_END;
        if (ramp <= 0.05F) {
            return;
        }

        GuiGraphics g = event.getGuiGraphics();
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int edgeW = Math.max(22, sw / 10);
        int edgeH = Math.max(18, sh / 9);

        int a = Math.round(ramp * (inJust ? 112.0F : 76.0F));
        int rgb = inJust ? 0xD85CFF : 0x6A1CB8;
        int col = (a << 24) | rgb;
        int zero = rgb;

        // Top & bottom violet-magenta charge vignette
        g.fillGradient(0, 0, sw, edgeH, col, zero);
        g.fillGradient(0, sh - edgeH, sw, sh, zero, col);

        // Crisp electric cyan-pink JUST inner frame pulse matching Image 2's iridescent cyan/pink palette!
        if (inJust) {
            int pulseA = Math.round((0.65F + 0.35F * Mth.sin(ticks * 1.1F)) * 120.0F);
            int cyan = (pulseA << 24) | 0x2CE6FF;
            g.fill(0, 0, sw, 2, cyan);
            g.fill(0, sh - 2, sw, sh, cyan);
            g.fill(0, 0, 2, sh, cyan);
            g.fill(sw - 2, 0, sw, sh, cyan);
        }
        // Subtle flank glow bars on far left/right
        int flankCol = (Math.round(a * 0.55F) << 24) | (inJust ? 0xFF66EE : 0x8F34E8);
        g.fill(0, edgeH, Math.max(4, edgeW / 5), sh - edgeH, flankCol);
        g.fill(sw - Math.max(4, edgeW / 5), edgeH, sw, sh - edgeH, flankCol);
    }

    private static void drawRingXZ(Matrix4f m, VertexConsumer vc, float rOut, float rIn, int r, int g, int b, int a) {
        for (int i = 0; i < SEGS; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / SEGS);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / SEGS);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            vc.addVertex(m, c0 * rOut, 0, s0 * rOut).setColor(r, g, b, a);
            vc.addVertex(m, c0 * rIn,  0, s0 * rIn).setColor(r, g, b, 0);
            vc.addVertex(m, c1 * rIn,  0, s1 * rIn).setColor(r, g, b, 0);
            vc.addVertex(m, c1 * rOut, 0, s1 * rOut).setColor(r, g, b, a);
        }
    }

    private static void drawRingXY(Matrix4f m, VertexConsumer vc, float rOut, float rIn, int r, int g, int b, int a) {
        for (int i = 0; i < SEGS; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / SEGS);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / SEGS);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            vc.addVertex(m, c0 * rOut, s0 * rOut, 0).setColor(r, g, b, a);
            vc.addVertex(m, c0 * rIn,  s0 * rIn,  0).setColor(r, g, b, 0);
            vc.addVertex(m, c1 * rIn,  s1 * rIn,  0).setColor(r, g, b, 0);
            vc.addVertex(m, c1 * rOut, s1 * rOut, 0).setColor(r, g, b, a);
        }
    }
}
