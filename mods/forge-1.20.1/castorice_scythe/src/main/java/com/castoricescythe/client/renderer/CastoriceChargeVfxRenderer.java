package com.castoricescythe.client.renderer;

import com.castoricescythe.client.CastoriceClientControls;
import com.castoricescythe.core.CastoriceCombatEngine;
import com.castoricescythe.core.ClientNewbudHudState;
import com.castoricescythe.entity.PolluxDragonEntity;
import com.castoricescythe.item.CastoricePolluxScytheItem;
import com.castoricescythe.item.CastoriceThanatosScytheItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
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
        if (!com.castoricescythe.client.CastoriceVfxSettings.chargeAura()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        float partialTicks = event.getPartialTick();
        Vec3 camPos = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();

        for (Player player : mc.level.players()) {
            if (!player.isAlive()) {
                continue;
            }
            boolean localUlt = (player == mc.player)
                    && player.getMainHandItem().getItem() instanceof CastoriceThanatosScytheItem
                    && com.castoricescythe.client.CastoriceClientUltState.isUltCharging();
            boolean rmbCharge = player.isUsingItem()
                    && player.getUseItem().getItem() instanceof CastoricePolluxScytheItem;
            if (!localUlt && !rmbCharge) {
                continue;
            }
            float ticks = localUlt
                    ? com.castoricescythe.client.CastoriceClientUltState.getChargeTicks(partialTicks)
                    : (player.getTicksUsingItem() + partialTicks);
            if (ticks < 1.0F) {
                continue;
            }
            boolean localFp = firstPerson && player == mc.player;
            renderPlayerChargeHalo(poseStack, buffer, camPos, player, ticks, partialTicks, localFp);
            if (localUlt) {
                renderLocalLandingSigil(poseStack, buffer, camPos, mc, mc.player, ticks, partialTicks);
            }
        }
    }

    /**
     * Renders Castorice's live 3D Nether Realm / Spectral Dragon Pollux / Void-Cleft landing sigil & sky beacon
     * matched 1:1 to `CastoriceCombatEngine.castChargedAbility(...)`:
     * - Tier 3 (Thanatos) summoning Nether Realm: 96m range 6-petal Death-Flower sigil + 36m Nether abyss pillar
     * - Tier 3 (Thanatos) with active hovering Pollux dragon: Early Dive Detonation warning sigil under Pollux + front Void-Cleft reticle
     * - Tier 2 (Pollux): Void-Cleft Dragon-Eye impact reticle & ground projection
     */
    private static void renderLocalLandingSigil(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffer,
            Vec3 camPos,
            Minecraft mc,
            LocalPlayer player,
            float ticks,
            float partialTicks
    ) {
        boolean isTier3 = com.castoricescythe.client.CastoriceClientUltState.isUltCharging()
                || player.getUseItem().getItem() instanceof CastoriceThanatosScytheItem;
        float ramp = Mth.clamp(ticks / CHARGE_READY, 0.0F, 1.0F);
        float smooth = ramp * ramp * (3.0F - 2.0F * ramp);
        boolean ready = ticks >= CHARGE_READY;
        boolean inJust = ticks >= JUST_START && ticks <= JUST_END;
        float pulse = inJust ? (0.86F + 0.14F * Mth.sin((ticks - JUST_START) * 1.25F)) : 1.0F;
        float alpha = Mth.clamp(ticks / 2.8F, 0.0F, 1.0F) * (inJust ? 0.96F : (ready ? 0.88F : 0.70F));

        LivingEntity locked = CastoriceClientControls.getLockedEntity(mc, player);

        if (!isTier3) {
            // Tier 2: Void-Cleft Dragon-Eye Tear landing reticle (10.2m / 22m lock-on)
            Vec3 cleftCenter = CastoriceCombatEngine.resolveVoidCleftCenter(mc.level, player, locked);
            Vec3 groundPos = CastoriceCombatEngine.findGroundBelow(mc.level, cleftCenter, player, 24.0);
            renderVoidCleftPreview(poseStack, buffer, camPos, cleftCenter, groundPos, ticks, smooth, ready, inJust, alpha);
            return;
        }

        // Tier 3: Check whether the player already has an active hovering Pollux dragon (Early Dive Detonation mode!)
        PolluxDragonEntity hoveringDragon = findActiveHoveringDragon(mc, player);
        if (hoveringDragon != null) {
            Vec3 dragonPos = hoveringDragon.getPosition(partialTicks);
            Vec3 diveGround = CastoriceCombatEngine.findGroundBelow(mc.level, dragonPos, player, 256.0);
            renderNetherDomainBeacon(poseStack, buffer, camPos, player, partialTicks, dragonPos, diveGround,
                    ticks, smooth, ready, inJust, pulse, alpha, true);
            return;
        }

        // Tier 3 Primary Ultimate: Summon 48~64m Nether Realm & Spectral Dragon Pollux strictly anchored to ground!
        Vec3 epicenter = CastoriceCombatEngine.resolveTargetPos(mc.level, player, locked, 96.0);
        Vec3 groundPos = CastoriceCombatEngine.findGroundBelow(mc.level, epicenter, player, 256.0);
        renderNetherDomainBeacon(poseStack, buffer, camPos, player, partialTicks, epicenter, groundPos,
                ticks, smooth, ready, inJust, pulse, alpha, false);
    }

    private static PolluxDragonEntity findActiveHoveringDragon(Minecraft mc, LocalPlayer player) {
        if (ClientNewbudHudState.getDomainRemaining() <= 0 || mc.level == null) {
            return null;
        }
        AABB box = player.getBoundingBox().inflate(160.0);
        PolluxDragonEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (PolluxDragonEntity d : mc.level.getEntitiesOfClass(PolluxDragonEntity.class, box,
                ent -> ent.isAlive() && ent.isUltimate() && !ent.isDiving())) {
            double d2 = d.distanceToSqr(player);
            if (d2 < bestDist) {
                bestDist = d2;
                best = d;
            }
        }
        return best;
    }

    private static void renderNetherDomainBeacon(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffer,
            Vec3 camPos,
            LocalPlayer player,
            float partialTicks,
            Vec3 epicenter,
            Vec3 groundPos,
            float ticks,
            float smooth,
            boolean ready,
            boolean inJust,
            float pulse,
            float alpha,
            boolean isDiveMode
    ) {
        double dist = player.getEyePosition(partialTicks).distanceTo(groundPos);
        float distScale = 1.0F + Mth.clamp(((float) dist - 16.0F) / 52.0F, 0.0F, 1.40F);

        int mainR = isDiveMode ? 255 : (inJust ? 255 : (ready ? 236 : 196));
        int mainG = isDiveMode ? 86  : (inJust ? 186 : (ready ? 104 : 84));
        int mainB = isDiveMode ? 228 : 255;

        int accR = inJust ? 72  : 196;
        int accG = inJust ? 236 : 78;
        int accB = 255;

        double gx = groundPos.x - camPos.x;
        double gy = groundPos.y + 0.08 - camPos.y;
        double gz = groundPos.z - camPos.z;

        float innerR = Mth.lerp(smooth, 3.6F, 2.45F) * pulse * distScale;
        float outerR = Mth.lerp(smooth, 6.8F, 5.9F) * distScale;

        // Pass 1: Dark obsidian-amethyst abyssal ground seal
        VertexConsumer dark = buffer.getBuffer(CastoriceRenderTypes.AMETHYST_GLASS);
        poseStack.pushPose();
        poseStack.translate(gx, gy, gz);
        drawRingXZ(poseStack.last().pose(), dark, outerR * 0.94F, innerR * 0.35F, 28, 6, 56, Math.round(alpha * 155.0F));
        poseStack.popPose();
        buffer.endLastBatch();

        // Pass 2: Glowing neon amethyst-magenta / Just cyan-pink Death-Flower sigil & Nether descent sky pillar!
        VertexConsumer add = buffer.getBuffer(CastoriceRenderTypes.ADDITIVE_VOID);
        poseStack.pushPose();
        poseStack.translate(gx, gy, gz);

        // 1. Inner dragon-eye contracting ring + 6-petal Nether Death-Flower star sigil!
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(ticks * (inJust ? 5.8F : 3.4F)));
        drawRingXZ(poseStack.last().pose(), add, innerR, innerR - 0.28F * distScale, mainR, mainG, mainB, Math.round(alpha * 235.0F));
        drawNetherFlowerPetalsXZ(poseStack.last().pose(), add, innerR * 0.92F, outerR * 0.96F, 0.24F * distScale, 6,
                mainR, mainG, mainB, accR, accG, accB, Math.round(alpha * 210.0F));
        poseStack.popPose();

        // 2. Counter-rotating outer Nether Realm compass ring + 8 outward 48~64m domain boundary chevrons
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-ticks * 2.2F));
        drawRingXZ(poseStack.last().pose(), add, outerR, outerR - 0.22F * distScale, accR, accG, accB, Math.round(alpha * 195.0F));
        drawNetherFlowerPetalsXZ(poseStack.last().pose(), add, outerR * 1.03F, outerR * 1.34F, 0.14F * distScale, 8,
                255, 240, 255, mainR, mainG, mainB, Math.round(alpha * 195.0F));
        poseStack.popPose();

        // 3. Tall 34m Nether Abyss Descent Pillar + 2 descending Pollux dive rings!
        float pillarH = (26.0F + 9.0F * smooth) * Math.min(1.5F, distScale);
        float pillarR = (isDiveMode ? 0.42F : 0.32F) * (inJust ? 1.22F : 1.0F) * distScale;
        drawNetherPillar(poseStack.last().pose(), add, pillarR, pillarH, mainR, mainG, mainB, Math.round(alpha * 185.0F));
        drawNetherPillar(poseStack.last().pose(), add, pillarR * 0.40F, pillarH * 0.84F, 255, 238, 255, Math.round(alpha * 225.0F));

        for (int k = 0; k < 2; k++) {
            float drop = ((ticks * (isDiveMode ? 0.085F : 0.048F)) + k * 0.5F) % 1.0F;
            float ry = (1.0F - drop) * (pillarH * 0.54F) + 0.22F;
            float rr = Mth.lerp(drop, innerR * 0.50F, innerR * 1.04F);
            int ra = Math.round(alpha * Mth.sin(drop * Mth.PI) * 205.0F);
            if (ra > 6) {
                poseStack.pushPose();
                poseStack.translate(0.0F, ry, 0.0F);
                drawRingXZ(poseStack.last().pose(), add, rr, rr - 0.18F * distScale, accR, accG, accB, ra);
                poseStack.popPose();
            }
        }

        poseStack.popPose();
        buffer.endLastBatch();
    }

    private static void renderVoidCleftPreview(
            PoseStack poseStack,
            MultiBufferSource.BufferSource buffer,
            Vec3 camPos,
            Vec3 cleftCenter,
            Vec3 groundPos,
            float ticks,
            float smooth,
            boolean ready,
            boolean inJust,
            float alpha
    ) {
        int mainR = inJust ? 255 : (ready ? 236 : 196);
        int mainG = inJust ? 186 : 96;
        int mainB = 255;

        VertexConsumer add = buffer.getBuffer(CastoriceRenderTypes.ADDITIVE_VOID);
        poseStack.pushPose();
        poseStack.translate(groundPos.x - camPos.x, groundPos.y + 0.08 - camPos.y, groundPos.z - camPos.z);

        float rad = Mth.lerp(smooth, 2.55F, 1.80F);
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(ticks * 4.2F));
        drawRingXZ(poseStack.last().pose(), add, rad, rad - 0.20F, mainR, mainG, mainB, Math.round(alpha * 210.0F));
        drawNetherFlowerPetalsXZ(poseStack.last().pose(), add, rad * 1.02F, rad * 1.42F, 0.12F, 4,
                255, 240, 255, mainR, mainG, mainB, Math.round(alpha * 195.0F));
        poseStack.popPose();

        float tetherH = Math.max(4.5F, (float) (cleftCenter.y - groundPos.y) + 2.2F);
        drawNetherPillar(poseStack.last().pose(), add, 0.14F, tetherH, mainR, mainG, mainB, Math.round(alpha * 155.0F));

        poseStack.popPose();
        buffer.endLastBatch();
    }

    private static void drawNetherFlowerPetalsXZ(
            Matrix4f m, VertexConsumer vc, float r0, float r1, float halfW, int petals,
            int rCore, int gCore, int bCore, int rTip, int gTip, int bTip, int a
    ) {
        float rMid = Mth.lerp(0.42F, r0, r1);
        for (int i = 0; i < petals; i++) {
            float ang = (float) (Math.PI * 2.0 * i / petals);
            float dx = Mth.cos(ang), dz = Mth.sin(ang);
            float px = -dz * halfW, pz = dx * halfW;

            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), dx * r0, 0.015F, dz * r0).color(rCore, gCore, bCore, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), dx * rMid + px, 0.015F, dz * rMid + pz).color(rTip, gTip, bTip, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), dx * r1, 0.015F, dz * r1).color(rTip, gTip, bTip, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), dx * rMid - px, 0.015F, dz * rMid - pz).color(rTip, gTip, bTip, a).endVertex();
        }
    }

    private static void drawNetherPillar(Matrix4f m, VertexConsumer vc, float radius, float height, int r, int g, int b, int a) {
        int sides = 10;
        for (int i = 0; i < sides; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / sides);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / sides);
            float x0 = Mth.cos(a0) * radius, z0 = Mth.sin(a0) * radius;
            float x1 = Mth.cos(a1) * radius, z1 = Mth.sin(a1) * radius;

            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0, 0.0F, z0).color(r, g, b, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x0 * 0.45F, height, z0 * 0.45F).color(r, g, b, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1 * 0.45F, height, z1 * 0.45F).color(r, g, b, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), x1, 0.0F, z1).color(r, g, b, a).endVertex();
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
                add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(bm), 0, 0, 0.12F).color(255, 245, 255, Math.round(alpha * 235.0F)).endVertex();
                add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(bm), side * 0.52F, 0.04F, 0.26F).color(mainR, mainG, mainB, Math.round(alpha * 225.0F)).endVertex();
                add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(bm), side * 0.50F, 0.0F, -0.14F).color(175, 76, 255, Math.round(alpha * 185.0F)).endVertex();
                add.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(bm), 0, 0, -0.12F).color(255, 235, 255, Math.round(alpha * 220.0F)).endVertex();
                poseStack.popPose();
            }
            poseStack.popPose();
        }

        poseStack.popPose();
        buffer.endLastBatch();
    }

    public static void renderFirstPersonChargeOverlay(RenderGuiEvent.Post event) {
        if (!com.castoricescythe.client.CastoriceVfxSettings.chargeAura()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.options.hideGui) {
            return;
        }
        boolean localUlt = player.getMainHandItem().getItem() instanceof CastoriceThanatosScytheItem
                && com.castoricescythe.client.CastoriceClientUltState.isUltCharging();
        boolean rmbCharge = player.isUsingItem()
                && player.getUseItem().getItem() instanceof CastoricePolluxScytheItem;
        if (!localUlt && !rmbCharge) {
            return;
        }
        float partial = event.getPartialTick();
        float ticks = localUlt
                ? com.castoricescythe.client.CastoriceClientUltState.getChargeTicks(partial)
                : (player.getTicksUsingItem() + partial);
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
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c0 * rOut, 0, s0 * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c0 * rIn, 0, s0 * rIn).color(r, g, b, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c1 * rIn, 0, s1 * rIn).color(r, g, b, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c1 * rOut, 0, s1 * rOut).color(r, g, b, a).endVertex();
        }
    }

    private static void drawRingXY(Matrix4f m, VertexConsumer vc, float rOut, float rIn, int r, int g, int b, int a) {
        for (int i = 0; i < SEGS; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / SEGS);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / SEGS);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c0 * rOut, s0 * rOut, 0).color(r, g, b, a).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c0 * rIn, s0 * rIn, 0).color(r, g, b, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c1 * rIn, s1 * rIn, 0).color(r, g, b, 0).endVertex();
            vc.vertex(com.castoricescythe.client.renderer.VertexMatrices.of(m), c1 * rOut, s1 * rOut, 0).color(r, g, b, a).endVertex();
        }
    }
}
