package com.cyrenebow.client.renderer;

import com.cyrenebow.CyreneBowMod;
import com.cyrenebow.client.CyreneVfxSettings;
import com.cyrenebow.entity.InfinityNovaEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.BigDripleafBlock;
import net.minecraft.world.level.block.BigDripleafStemBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.SmallDripleafBlock;
import net.minecraft.world.level.block.SporeBlossomBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders Tier 3 Ultimate 《诗的「◦」誓约的「∞」》:
 * - Phase 1 (0..10s): Translucent flowing-iridescent 3D 「∞」 OBJ hovers majestically at Y + 22 in the sky.
 *   Meanwhile, incrementally pre-scans 8x8 terrain & plant cells across the 60m radius (zero impact hitch!).
 * - Phase 2 (10..11.1s): Accelerating plummet straight down to the ground.
 * - Phase 3 (11.1..31.1s = 20s): Ground blocks (4x4 greedy-merged + step walls) AND plants/flowers/crops/grass/leaves
 *   (exact BakedModel silhouettes!) within a 60m radius transform into flowing iridescent rainbow light!
 * - Phase 4 (31.1..36.1s = 5s): Smoothly dissolves from OUTSIDE (60m) to INSIDE (0m) with a shimmering rim wave!
 * Zero actual terrain blocks or plants are modified or broken — 100% Sodium/Iris/ImmediatelyFast compatible!
 */
public class InfinityNovaRenderer extends EntityRenderer<InfinityNovaEntity> {
    private static final ResourceLocation GROUND_TEX = CyreneBowMod.id("textures/entity/cyrene_ground_iridescent.png");
    private static final ResourceLocation GROUND_GLOW_TEX = CyreneBowMod.id("textures/entity/cyrene_ground_iridescent_glow.png");

    private static final int SCAN_RADIUS = 60;
    private static final int CELL_SIZE = 8;
    private static final int CELLS_PER_SIDE = ((SCAN_RADIUS * 2 + 1) + CELL_SIZE - 1) / CELL_SIZE; // 16
    private static final int TOTAL_CELLS = CELLS_PER_SIDE * CELLS_PER_SIDE; // 256
    private static final int MAX_MERGE_SPAN = 4;
    private static final int MAX_LEAF_QUADS_PER_CELL = 180;
    private static final int NO_GROUND = Integer.MIN_VALUE;

    /** Greedy-merged ground top quad or exposed step side wall with exact per-corner radial distances. */
    private record GroundQuad(
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float u0, float v0, float u1, float v1,
            float d0, float d1, float d2, float d3,
            float minDist, float nx, float ny, float nz
    ) {
    }

    /** Exact BakedModel plant/flower/grass/crop/leaf quad on BLOCK_ATLAS (zero Z-fighting outward normal push). */
    private record PlantQuad(
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float u0, float v0,
            float u1, float v1,
            float u2, float v2,
            float u3, float v3,
            float dist, float worldPhase,
            float nx, float ny, float nz,
            boolean tinted
    ) {
    }

    /** Spatial 8x8 cell for fast radial + frustum culling across the full 60m radius! */
    private record CellPatch(
            float minDist,
            AABB worldAabb,
            List<GroundQuad> groundQuads,
            List<PlantQuad> plantQuads
    ) {
    }

    private static final class PatchCache {
        final long createdMs;
        final double ex, ey, ez;
        final int cx, cy, cz;
        final float maxR;
        final List<CellPatch> cells = new ArrayList<>(200);
        int nextCellIdx = 0;

        PatchCache(InfinityNovaEntity entity) {
            this.createdMs = System.currentTimeMillis();
            this.ex = entity.getX();
            this.ey = entity.getY();
            this.ez = entity.getZ();
            this.cx = Mth.floor(ex);
            this.cy = Mth.floor(ey);
            this.cz = Mth.floor(ez);
            this.maxR = entity.getMaxRadius();
        }
    }

    private static final Map<Integer, PatchCache> SURFACE_CACHE = new ConcurrentHashMap<>();
    private Frustum lastFrustum;

    public InfinityNovaRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    public static void clearCache() {
        SURFACE_CACHE.clear();
    }

    @Override
    public boolean shouldRender(InfinityNovaEntity entity, Frustum camera, double camX, double camY, double camZ) {
        this.lastFrustum = camera;
        return true;
    }

    @Override
    public void render(
            InfinityNovaEntity entity, float entityYaw, float partialTick,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        float age = entity.tickCount + partialTick;
        if (age > InfinityNovaEntity.TOTAL_DURATION_TICKS) {
            SURFACE_CACHE.remove(entity.getId());
            return;
        }

        boolean groundEnabled = CyreneVfxSettings.groundEffect();
        boolean skyEnabled = CyreneVfxSettings.skyInfinity();

        // Incremental zero-stutter 60m terrain + plant pre-scan during the 10s sky hover (skipped when ground VFX OFF!)
        if (groundEnabled && age >= 90.0F) {
            PatchCache cache = getOrCreateCache(entity);
            if (cache.nextCellIdx < TOTAL_CELLS) {
                int budget = (age < InfinityNovaEntity.IMPACT_TICK - 8.0F) ? 4 : 18;
                advanceScan(entity.level(), cache, budget);
            }
        }

        poseStack.pushPose();
        Matrix4f mat = poseStack.last().pose();

        // =====================================================================
        // Phase 1 & 2: High-Translucency Flowing Sky 3D 「∞」 (Hover 0..200 -> Fall 200..222)
        // =====================================================================
        if (skyEnabled && age < InfinityNovaEntity.IMPACT_TICK + 4.0F) {
            float open = Mth.clamp(age / 16.0F, 0.0F, 1.0F);
            float easeOpen = 1.0F - (1.0F - open) * (1.0F - open) * (1.0F - open);

            float skyY;
            float tiltX;
            float spinSpeed;
            float skyScale;
            float skyAlpha = easeOpen;

            if (age < InfinityNovaEntity.DROP_START_TICK) {
                skyY = 22.0F + Mth.sin(age * 0.055F) * 0.85F;
                tiltX = 22.0F + Mth.sin(age * 0.035F) * 4.0F;
                spinSpeed = age * 0.85F;
                skyScale = 11.2F * easeOpen;
            } else {
                float dropT = Mth.clamp((age - InfinityNovaEntity.DROP_START_TICK)
                        / (float) (InfinityNovaEntity.IMPACT_TICK - InfinityNovaEntity.DROP_START_TICK), 0.0F, 1.0F);
                float easeFall = dropT * dropT * dropT;
                skyY = Mth.lerp(easeFall, 22.0F, 0.7F);
                tiltX = Mth.lerp(dropT, 22.0F, 4.0F);
                spinSpeed = InfinityNovaEntity.DROP_START_TICK * 0.85F + dropT * 240.0F;
                skyScale = Mth.lerp(easeFall, 11.2F, 12.8F);
                if (age > InfinityNovaEntity.IMPACT_TICK) {
                    skyAlpha = Mth.clamp(1.0F - (age - InfinityNovaEntity.IMPACT_TICK) / 4.0F, 0.0F, 1.0F);
                }

                VertexConsumer add = buffer.getBuffer(CyreneRenderTypes.ADDITIVE_VFX);
                float wakeH = Math.min(20.0F, (22.0F - skyY) + 3.0F);
                float wakeR = 2.4F * (1.0F - dropT * 0.3F);
                int sides = 16;
                for (int i = 0; i < sides; i++) {
                    float a0 = (Mth.TWO_PI * i) / sides + age * 0.12F;
                    float a1 = (Mth.TWO_PI * (i + 1)) / sides + age * 0.12F;
                    float x0 = Mth.cos(a0) * wakeR, z0 = Mth.sin(a0) * wakeR;
                    float x1 = Mth.cos(a1) * wakeR, z1 = Mth.sin(a1) * wakeR;
                    int ba = Math.round(135 * skyAlpha);
                    add.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), x0, skyY, z0).color(166, 236, 255, ba).endVertex();
                    add.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), x1, skyY, z1).color(236, 178, 255, ba).endVertex();
                    add.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), x1 * 0.4F, skyY + wakeH, z1 * 0.4F).color(255, 228, 168, 0).endVertex();
                    add.vertex(com.cyrenebow.client.renderer.VertexMatrices.of(mat), x0 * 0.4F, skyY + wakeH, z0 * 0.4F).color(255, 228, 168, 0).endVertex();
                }
            }

            CyreneInfinitySkyMesh skyMesh = CyreneInfinitySkyMesh.getOrLoad();
            if (skyMesh != null) {
                poseStack.pushPose();
                poseStack.translate(0.0F, skyY, 0.0F);
                poseStack.mulPose(Axis.YP.rotationDegrees(spinSpeed));
                poseStack.mulPose(Axis.XP.rotationDegrees(tiltX));
                poseStack.scale(skyScale, skyScale, skyScale);
                skyMesh.render(poseStack, buffer, skyAlpha, age * 0.05F);
                poseStack.popPose();
            }
        }

        // =====================================================================
        // Phase 3 & 4: 60m Ground Poetic Starlight Filigree + Plants + Impact Ripples!
        // =====================================================================
        if (groundEnabled && age >= InfinityNovaEntity.IMPACT_TICK) {
            float activeR = entity.computeActiveGroundRadius(age);
            if (activeR > 0.15F) {
                PatchCache cache = getOrCreateCache(entity);
                renderIridescentTerrainAndPlants(mat, buffer, cache.cells, activeR, age);
            }

            // Sweeping 60m impact shockwave rings right at impact (first 1.6s)
            float postAge = age - InfinityNovaEntity.IMPACT_TICK;
            if (postAge < 32.0F) {
                float f = postAge / 32.0F;
                float ringFade = 1.0F - f;
                float ringR = entity.getMaxRadius() * (1.0F - (1.0F - f) * (1.0F - f));
                VertexConsumer add = buffer.getBuffer(CyreneRenderTypes.ADDITIVE_VFX);
                ElysiumDomainRenderer.drawHorizontalRing(mat, add, ringR, 1.6F * ringFade, 0.35F, postAge * 0.05F,
                        152, 238, 255, Math.round(215 * ringFade), 80);
                ElysiumDomainRenderer.drawHorizontalRing(mat, add, ringR * 0.85F, 1.1F * ringFade, 0.55F, -postAge * 0.07F,
                        255, 212, 248, Math.round(180 * ringFade), 72);
            }
        }

        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    private void renderIridescentTerrainAndPlants(
            Matrix4f pm, MultiBufferSource buffer, List<CellPatch> cells, float activeR, float age
    ) {
        if (cells.isEmpty()) return;

        float ageSec = (age - InfinityNovaEntity.IMPACT_TICK) * 0.05F;
        boolean dissolving = age >= InfinityNovaEntity.DISSOLVE_START_TICK;
        float rimBand = dissolving ? 5.6F : 4.2F;

        // Gather cells visible inside active radius AND camera frustum
        Frustum frustum = this.lastFrustum;
        List<CellPatch> visibleCells = new ArrayList<>(cells.size());
        for (int i = 0, n = cells.size(); i < n; i++) {
            CellPatch cell = cells.get(i);
            if (cell.minDist > activeR) continue;
            if (frustum != null && !frustum.isVisible(cell.worldAabb)) continue;
            visibleCells.add(cell);
        }
        if (visibleCells.isEmpty()) return;

        float m00 = pm.m00(), m01 = pm.m10(), m02 = pm.m20(), m03 = pm.m30();
        float m10 = pm.m01(), m11 = pm.m11(), m12 = pm.m21(), m13 = pm.m31();
        float m20 = pm.m02(), m21 = pm.m12(), m22 = pm.m22(), m23 = pm.m32();

        // Enable smooth bilinear filtering on our 1024x1024 stained-glass floral & silk-ribbon filigree!
        Minecraft mc = Minecraft.getInstance();
        mc.getTextureManager().getTexture(GROUND_TEX).setFilter(true, false);
        mc.getTextureManager().getTexture(GROUND_GLOW_TEX).setFilter(true, false);

        float driftU = (ageSec * 0.011F) % 1.0F;
        float driftV = (ageSec * 0.007F) % 1.0F;
        float glowDriftU = (-ageSec * 0.009F) % 1.0F;
        if (glowDriftU < 0.0F) glowDriftU += 1.0F;
        float glowDriftV = (ageSec * 0.006F) % 1.0F;

        // =====================================================================
        // Pass 1: 4x4 Greedy-Merged Soft Moonlit Aurora Caustics & Drifting Sakura Petals (32x32 airy scale!)
        // =====================================================================
        VertexConsumer baseVc = buffer.getBuffer(RenderType.entityTranslucentEmissive(GROUND_TEX));
        int terrainLight = LightTexture.FULL_BRIGHT;

        for (int c = 0, cn = visibleCells.size(); c < cn; c++) {
            List<GroundQuad> gQuads = visibleCells.get(c).groundQuads;
            for (int i = 0, n = gQuads.size(); i < n; i++) {
                GroundQuad q = gQuads.get(i);
                if (q.minDist > activeR) continue;

                float f0 = smoothRadialFade(activeR, q.d0, rimBand);
                float f1 = smoothRadialFade(activeR, q.d1, rimBand);
                float f2 = smoothRadialFade(activeR, q.d2, rimBand);
                float f3 = smoothRadialFade(activeR, q.d3, rimBand);

                int a0 = Math.round(240.0F * f0);
                int a1 = Math.round(240.0F * f1);
                int a2 = Math.round(240.0F * f2);
                int a3 = Math.round(240.0F * f3);
                if ((a0 | a1 | a2 | a3) <= 3) continue;

                float ax = m00 * q.x0 + m01 * q.y0 + m02 * q.z0 + m03;
                float ay = m10 * q.x0 + m11 * q.y0 + m12 * q.z0 + m13;
                float az = m20 * q.x0 + m21 * q.y0 + m22 * q.z0 + m23;

                float bx = m00 * q.x1 + m01 * q.y1 + m02 * q.z1 + m03;
                float by = m10 * q.x1 + m11 * q.y1 + m12 * q.z1 + m13;
                float bz = m20 * q.x1 + m21 * q.y1 + m22 * q.z1 + m23;

                float cx = m00 * q.x2 + m01 * q.y2 + m02 * q.z2 + m03;
                float cy = m10 * q.x2 + m11 * q.y2 + m12 * q.z2 + m13;
                float cz = m20 * q.x2 + m21 * q.y2 + m22 * q.z2 + m23;

                float dx = m00 * q.x3 + m01 * q.y3 + m02 * q.z3 + m03;
                float dy = m10 * q.x3 + m11 * q.y3 + m12 * q.z3 + m13;
                float dz = m20 * q.x3 + m21 * q.y3 + m22 * q.z3 + m23;

                float u0 = q.u0 + driftU, u1 = q.u1 + driftU;
                float v0 = q.v0 + driftV, v1 = q.v1 + driftV;
                baseVc.vertex(ax, ay, az).color((a0 << 24) | 0xFFFFFF).uv(u0, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(terrainLight).normal(q.nx, q.ny, q.nz).endVertex();
                baseVc.vertex(bx, by, bz).color((a1 << 24) | 0xFFFFFF).uv(u0, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(terrainLight).normal(q.nx, q.ny, q.nz).endVertex();
                baseVc.vertex(cx, cy, cz).color((a2 << 24) | 0xFFFFFF).uv(u1, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(terrainLight).normal(q.nx, q.ny, q.nz).endVertex();
                baseVc.vertex(dx, dy, dz).color((a3 << 24) | 0xFFFFFF).uv(u1, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(terrainLight).normal(q.nx, q.ny, q.nz).endVertex();
            }
        }

        // =====================================================================
        // Pass 2: Gentle Counter-Drifting Starlight Water-Caustic Shimmer + Breathing Pulse (eyes pass!)
        // =====================================================================
        VertexConsumer glowVc = buffer.getBuffer(RenderType.eyes(GROUND_GLOW_TEX));

        for (int c = 0, cn = visibleCells.size(); c < cn; c++) {
            List<GroundQuad> gQuads = visibleCells.get(c).groundQuads;
            for (int i = 0, n = gQuads.size(); i < n; i++) {
                GroundQuad q = gQuads.get(i);
                if (q.minDist > activeR) continue;

                float radialWave = 0.50F + 0.50F * Mth.sin(q.minDist * 0.24F - ageSec * 2.2F);
                float pulseBoost = 0.58F + 0.52F * radialWave;

                int g0 = Mth.clamp(Math.round(computeGroundGlowByte(activeR, q.d0, rimBand) * pulseBoost), 0, 255);
                int g1 = Mth.clamp(Math.round(computeGroundGlowByte(activeR, q.d1, rimBand) * pulseBoost), 0, 255);
                int g2 = Mth.clamp(Math.round(computeGroundGlowByte(activeR, q.d2, rimBand) * pulseBoost), 0, 255);
                int g3 = Mth.clamp(Math.round(computeGroundGlowByte(activeR, q.d3, rimBand) * pulseBoost), 0, 255);
                if ((g0 | g1 | g2 | g3) <= 8) continue;

                float offX = q.nx * 0.004F;
                float offY = q.ny * 0.004F;
                float offZ = q.nz * 0.004F;

                float x0 = q.x0 + offX, y0 = q.y0 + offY, z0 = q.z0 + offZ;
                float x1 = q.x1 + offX, y1 = q.y1 + offY, z1 = q.z1 + offZ;
                float x2 = q.x2 + offX, y2 = q.y2 + offY, z2 = q.z2 + offZ;
                float x3 = q.x3 + offX, y3 = q.y3 + offY, z3 = q.z3 + offZ;

                float ax = m00 * x0 + m01 * y0 + m02 * z0 + m03;
                float ay = m10 * x0 + m11 * y0 + m12 * z0 + m13;
                float az = m20 * x0 + m21 * y0 + m22 * z0 + m23;

                float bx = m00 * x1 + m01 * y1 + m02 * z1 + m03;
                float by = m10 * x1 + m11 * y1 + m12 * z1 + m13;
                float bz = m20 * x1 + m21 * y1 + m22 * z1 + m23;

                float cx = m00 * x2 + m01 * y2 + m02 * z2 + m03;
                float cy = m10 * x2 + m11 * y2 + m12 * z2 + m13;
                float cz = m20 * x2 + m21 * y2 + m22 * z2 + m23;

                float dx = m00 * x3 + m01 * y3 + m02 * z3 + m03;
                float dy = m10 * x3 + m11 * y3 + m12 * z3 + m13;
                float dz = m20 * x3 + m21 * y3 + m22 * z3 + m23;

                int c0 = (g0 << 24) | (g0 << 16) | (g0 << 8) | g0;
                int c1 = (g1 << 24) | (g1 << 16) | (g1 << 8) | g1;
                int c2 = (g2 << 24) | (g2 << 16) | (g2 << 8) | g2;
                int c3 = (g3 << 24) | (g3 << 16) | (g3 << 8) | g3;

                float gu0 = q.u0 + glowDriftU, gu1 = q.u1 + glowDriftU;
                float gv0 = q.v0 + glowDriftV, gv1 = q.v1 + glowDriftV;
                glowVc.vertex(ax, ay, az).color(c0).uv(gu0, gv0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(q.nx, q.ny, q.nz).endVertex();
                glowVc.vertex(bx, by, bz).color(c1).uv(gu0, gv1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(q.nx, q.ny, q.nz).endVertex();
                glowVc.vertex(cx, cy, cz).color(c2).uv(gu1, gv1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(q.nx, q.ny, q.nz).endVertex();
                glowVc.vertex(dx, dy, dz).color(c3).uv(gu1, gv0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(q.nx, q.ny, q.nz).endVertex();
            }
        }

        // =====================================================================
        // Pass 3: Plants, Flowers, Grass, Crops, Vines & Foliage Iridescent Transformation!
        // Uses exact BLOCK_ATLAS BakedModel silhouettes with entityTranslucentEmissive (alpha-cutout safe!)
        // =====================================================================
        VertexConsumer plantVc = buffer.getBuffer(RenderType.entityTranslucentEmissive(InventoryMenu.BLOCK_ATLAS));
        float waveShift = ageSec * 0.26F;

        for (int c = 0, cn = visibleCells.size(); c < cn; c++) {
            List<PlantQuad> pQuads = visibleCells.get(c).plantQuads;
            if (pQuads.isEmpty()) continue;

            for (int i = 0, n = pQuads.size(); i < n; i++) {
                PlantQuad q = pQuads.get(i);
                if (q.dist > activeR) continue;

                float edgeDist = activeR - q.dist;
                float fade = Mth.clamp(edgeDist / rimBand, 0.0F, 1.0F);
                float smoothFade = fade * fade * (3.0F - 2.0F * fade);
                int alpha = Math.round((q.tinted ? 242.0F : 226.0F) * smoothFade);
                if (alpha <= 4) continue;

                float rimHighlight = (edgeDist < rimBand) ? Mth.sin(fade * Mth.PI) : 0.0F;
                int argb = sampleIridescentPlantColor(q.worldPhase * 0.14F - waveShift, q.tinted, rimHighlight, alpha);

                float ax = m00 * q.x0 + m01 * q.y0 + m02 * q.z0 + m03;
                float ay = m10 * q.x0 + m11 * q.y0 + m12 * q.z0 + m13;
                float az = m20 * q.x0 + m21 * q.y0 + m22 * q.z0 + m23;

                float bx = m00 * q.x1 + m01 * q.y1 + m02 * q.z1 + m03;
                float by = m10 * q.x1 + m11 * q.y1 + m12 * q.z1 + m13;
                float bz = m20 * q.x1 + m21 * q.y1 + m22 * q.z1 + m23;

                float cx = m00 * q.x2 + m01 * q.y2 + m02 * q.z2 + m03;
                float cy = m10 * q.x2 + m11 * q.y2 + m12 * q.z2 + m13;
                float cz = m20 * q.x2 + m21 * q.y2 + m22 * q.z2 + m23;

                float dx = m00 * q.x3 + m01 * q.y3 + m02 * q.z3 + m03;
                float dy = m10 * q.x3 + m11 * q.y3 + m12 * q.z3 + m13;
                float dz = m20 * q.x3 + m21 * q.y3 + m22 * q.z3 + m23;

                plantVc.vertex(ax, ay, az).color(argb).uv(q.u0, q.v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(q.nx, q.ny, q.nz).endVertex();
                plantVc.vertex(bx, by, bz).color(argb).uv(q.u1, q.v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(q.nx, q.ny, q.nz).endVertex();
                plantVc.vertex(cx, cy, cz).color(argb).uv(q.u2, q.v2).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(q.nx, q.ny, q.nz).endVertex();
                plantVc.vertex(dx, dy, dz).color(argb).uv(q.u3, q.v3).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(q.nx, q.ny, q.nz).endVertex();
            }
        }
    }

    private static float smoothRadialFade(float activeR, float dist, float rimBand) {
        if (dist >= activeR) return 0.0F;
        float t = Mth.clamp((activeR - dist) / rimBand, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static int computeGroundGlowByte(float activeR, float dist, float rimBand) {
        if (dist >= activeR) return 0;
        float edgeDist = activeR - dist;
        float fade = Mth.clamp(edgeDist / rimBand, 0.0F, 1.0F);
        float smoothFade = fade * fade * (3.0F - 2.0F * fade);
        float rimHighlight = (edgeDist < rimBand) ? Mth.sin(fade * Mth.PI) : 0.0F;
        float glow = (0.24F * smoothFade) + (0.60F * rimHighlight);
        return Math.round(Mth.clamp(glow * 210.0F, 0.0F, 255.0F));
    }

    /** Cyrene signature 5-stop liquid rainbow palette (crystal cyan -> lilac -> sakura rose -> champagne -> mint aqua). */
    private static int sampleIridescentPlantColor(float phase, boolean tinted, float rimHighlight, int alpha) {
        float t = phase - Mth.floor(phase);
        float s = t * 5.0F;
        int idx = Math.min(4, (int) s);
        float f = s - idx;

        float r0, g0, b0, r1, g1, b1;
        switch (idx) {
            case 0 -> { r0 = 128; g0 = 242; b0 = 255; r1 = 204; g1 = 158; b1 = 255; } // Crystal Cyan -> Lilac Orchid
            case 1 -> { r0 = 204; g0 = 158; b0 = 255; r1 = 255; g1 = 166; b1 = 236; } // Lilac -> Sakura Rose
            case 2 -> { r0 = 255; g0 = 166; b0 = 236; r1 = 255; g1 = 236; b1 = 182; } // Sakura -> Champagne Pearl
            case 3 -> { r0 = 255; g0 = 236; b0 = 182; r1 = 148; g1 = 255; b1 = 228; } // Champagne -> Mint Aqua
            default -> { r0 = 148; g0 = 255; b0 = 228; r1 = 128; g1 = 242; b1 = 255; } // Mint -> Crystal Cyan
        }

        float r = Mth.lerp(f, r0, r1);
        float g = Mth.lerp(f, g0, g1);
        float b = Mth.lerp(f, b0, b1);

        // Non-tinted colored flowers/crops lift toward pearl white so reds/yellows gleam iridescent without darkening
        if (!tinted) {
            r = Mth.lerp(0.45F, r, 255.0F);
            g = Mth.lerp(0.45F, g, 255.0F);
            b = Mth.lerp(0.45F, b, 255.0F);
        }

        if (rimHighlight > 0.01F) {
            float boost = Math.min(0.75F, rimHighlight * 0.72F);
            r = Mth.lerp(boost, r, 255.0F);
            g = Mth.lerp(boost, g, 252.0F);
            b = Mth.lerp(boost, b, 255.0F);
        }

        int ri = Mth.clamp(Math.round(r), 0, 255);
        int gi = Mth.clamp(Math.round(g), 0, 255);
        int bi = Mth.clamp(Math.round(b), 0, 255);
        return (alpha << 24) | (ri << 16) | (gi << 8) | bi;
    }

    // =========================================================================
    // Incremental 8x8 Spatial Cell Scanner (Ground 4x4 Greedy Merging + Real BakedModel Plants!)
    // =========================================================================
    private static PatchCache getOrCreateCache(InfinityNovaEntity entity) {
        int id = entity.getId();
        PatchCache existing = SURFACE_CACHE.get(id);
        if (existing != null) {
            return existing;
        }
        if (SURFACE_CACHE.size() > 6) {
            long cutoff = System.currentTimeMillis() - 45_000L;
            Iterator<Map.Entry<Integer, PatchCache>> it = SURFACE_CACHE.entrySet().iterator();
            while (it.hasNext()) {
                if (it.next().getValue().createdMs < cutoff) it.remove();
            }
        }
        PatchCache created = new PatchCache(entity);
        SURFACE_CACHE.put(id, created);
        return created;
    }

    private static void advanceScan(Level level, PatchCache cache, int cellBudget) {
        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        RandomSource rand = RandomSource.create(42L);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();

        int processed = 0;
        while (cache.nextCellIdx < TOTAL_CELLS && processed < cellBudget) {
            int idx = cache.nextCellIdx++;
            int cellX = idx % CELLS_PER_SIDE;
            int cellZ = idx / CELLS_PER_SIDE;

            int startDx = -SCAN_RADIUS + cellX * CELL_SIZE;
            int endDx = Math.min(SCAN_RADIUS, startDx + CELL_SIZE - 1);
            int startDz = -SCAN_RADIUS + cellZ * CELL_SIZE;
            int endDz = Math.min(SCAN_RADIUS, startDz + CELL_SIZE - 1);

            float cellMinDist = minDistToRect(
                    (float) (cache.cx + startDx - cache.ex),
                    (float) (cache.cx + endDx + 1 - cache.ex),
                    (float) (cache.cz + startDz - cache.ez),
                    (float) (cache.cz + endDz + 1 - cache.ez)
            );
            if (cellMinDist > cache.maxR + 0.6F) {
                continue;
            }

            CellPatch cell = scanSingleCell(level, dispatcher, rand, cache, startDx, endDx, startDz, endDz, cursor, above, neighbor);
            if (cell != null) {
                cache.cells.add(cell);
            }
            processed++;
        }
    }

    private static CellPatch scanSingleCell(
            Level level, BlockRenderDispatcher dispatcher, RandomSource rand, PatchCache cache,
            int startDx, int endDx, int startDz, int endDz,
            BlockPos.MutableBlockPos cursor, BlockPos.MutableBlockPos above, BlockPos.MutableBlockPos neighbor
    ) {
        int w = endDx - startDx + 1;
        int h = endDz - startDz + 1;
        // 1-block padded height grid so step side walls at cell borders seamlessly check neighbors!
        float[][] topY = new float[w + 2][h + 2];
        int[][] groundBlockY = new int[w][h];

        int yHighGround = Math.min(level.getMaxBuildHeight() - 2, cache.cy + 16);
        int yLowGround = Math.max(level.getMinBuildHeight() + 1, cache.cy - 20);
        float maxRF = cache.maxR + 0.55F;

        for (int gx = -1; gx <= w; gx++) {
            int dx = startDx + gx;
            int bx = cache.cx + dx;
            for (int gz = -1; gz <= h; gz++) {
                int dz = startDz + gz;
                int bz = cache.cz + dz;
                topY[gx + 1][gz + 1] = Float.NaN;
                if (gx >= 0 && gx < w && gz >= 0 && gz < h) {
                    groundBlockY[gx][gz] = NO_GROUND;
                }
                if (dx * dx + dz * dz > (SCAN_RADIUS + 2) * (SCAN_RADIUS + 2)) {
                    continue;
                }
                for (int y = yHighGround; y >= yLowGround; y--) {
                    cursor.set(bx, y, bz);
                    BlockState st = level.getBlockState(cursor);
                    float topH = getGroundBlockTopHeight(level, cursor, st);
                    if (topH > 0.0F) {
                        above.set(bx, y + 1, bz);
                        BlockState ab = level.getBlockState(above);
                        if (getGroundBlockTopHeight(level, above, ab) <= 0.0F) {
                            topY[gx + 1][gz + 1] = y + topH;
                            if (gx >= 0 && gx < w && gz >= 0 && gz < h) {
                                groundBlockY[gx][gz] = y;
                            }
                            break;
                        }
                    }
                }
            }
        }

        List<GroundQuad> groundQuads = new ArrayList<>(32);
        List<PlantQuad> plantQuads = new ArrayList<>(48);
        boolean[][] visited = new boolean[w][h];
        // Vast 32-block airy seamless moonlit aurora water-caustic & sakura petal tile (zero repetitive grid!)
        int tileBlocks = 32;
        float tileScale = 1.0F / tileBlocks;

        double minWorldX = Double.POSITIVE_INFINITY, minWorldY = Double.POSITIVE_INFINITY, minWorldZ = Double.POSITIVE_INFINITY;
        double maxWorldX = Double.NEGATIVE_INFINITY, maxWorldY = Double.NEGATIVE_INFINITY, maxWorldZ = Double.NEGATIVE_INFINITY;
        float minQuadDist = Float.POSITIVE_INFINITY;

        // 1. Greedy 4x4 Coplanar Ground Top Quad Merging
        for (int lx = 0; lx < w; lx++) {
            for (int lz = 0; lz < h; lz++) {
                if (visited[lx][lz]) continue;
                float yTopAbs = topY[lx + 1][lz + 1];
                if (Float.isNaN(yTopAbs)) continue;

                float centerDist = blockCenterDist(cache, startDx + lx, startDz + lz);
                if (centerDist > maxRF) continue;

                int spanX = 1;
                while (spanX < MAX_MERGE_SPAN && lx + spanX < w && !visited[lx + spanX][lz]) {
                    float ny = topY[lx + spanX + 1][lz + 1];
                    if (Float.isNaN(ny) || Math.abs(ny - yTopAbs) > 0.004F) break;
                    if (blockCenterDist(cache, startDx + lx + spanX, startDz + lz) > maxRF) break;
                    spanX++;
                }

                int spanZ = 1;
                outerZ:
                while (spanZ < MAX_MERGE_SPAN && lz + spanZ < h) {
                    for (int kx = 0; kx < spanX; kx++) {
                        if (visited[lx + kx][lz + spanZ]) break outerZ;
                        float ny = topY[lx + kx + 1][lz + spanZ + 1];
                        if (Float.isNaN(ny) || Math.abs(ny - yTopAbs) > 0.004F) break outerZ;
                        if (blockCenterDist(cache, startDx + lx + kx, startDz + lz + spanZ) > maxRF) break outerZ;
                    }
                    spanZ++;
                }

                for (int kx = 0; kx < spanX; kx++) {
                    for (int kz = 0; kz < spanZ; kz++) {
                        visited[lx + kx][lz + kz] = true;
                    }
                }

                int worldX0 = cache.cx + startDx + lx;
                int worldZ0 = cache.cz + startDz + lz;
                float bx0 = (float) (worldX0 - cache.ex);
                float bz0 = (float) (worldZ0 - cache.ez);
                float bx1 = bx0 + spanX;
                float bz1 = bz0 + spanZ;
                float yFace = (float) (yTopAbs + 0.015 - cache.ey);

                float u0 = Math.floorMod(worldX0, tileBlocks) * tileScale;
                float u1 = u0 + spanX * tileScale;
                float v0 = Math.floorMod(worldZ0, tileBlocks) * tileScale;
                float v1 = v0 + spanZ * tileScale;

                float d0 = Mth.sqrt(bx0 * bx0 + bz0 * bz0);
                float d1 = Mth.sqrt(bx0 * bx0 + bz1 * bz1);
                float d2 = Mth.sqrt(bx1 * bx1 + bz1 * bz1);
                float d3 = Mth.sqrt(bx1 * bx1 + bz0 * bz0);
                float qMinD = Math.min(Math.min(d0, d1), Math.min(d2, d3));
                if (qMinD < minQuadDist) minQuadDist = qMinD;

                groundQuads.add(new GroundQuad(
                        bx0, yFace, bz0,
                        bx0, yFace, bz1,
                        bx1, yFace, bz1,
                        bx1, yFace, bz0,
                        u0, v0, u1, v1,
                        d0, d1, d2, d3,
                        qMinD, 0.0F, 1.0F, 0.0F
                ));

                minWorldX = Math.min(minWorldX, worldX0);
                maxWorldX = Math.max(maxWorldX, worldX0 + spanX);
                minWorldZ = Math.min(minWorldZ, worldZ0);
                maxWorldZ = Math.max(maxWorldZ, worldZ0 + spanZ);
                minWorldY = Math.min(minWorldY, yTopAbs - 3.2);
                maxWorldY = Math.max(maxWorldY, yTopAbs + 0.25);
            }
        }

        // 2. Exposed Step Side Walls + 3. Plants, Flowers, Grass, Crops, Vines & Tree Leaves
        int cellLeafQuads = 0;
        for (int lx = 0; lx < w; lx++) {
            int dx = startDx + lx;
            int bx = cache.cx + dx;
            for (int lz = 0; lz < h; lz++) {
                int dz = startDz + lz;
                int bz = cache.cz + dz;
                float centerDist = blockCenterDist(cache, dx, dz);
                if (centerDist > maxRF) continue;

                float yTopAbs = topY[lx + 1][lz + 1];
                if (!Float.isNaN(yTopAbs)) {
                    float bx0 = (float) (bx - cache.ex);
                    float bz0 = (float) (bz - cache.ez);
                    float bx1 = bx0 + 1.0F;
                    float bz1 = bz0 + 1.0F;
                    float u0 = Math.floorMod(bx, tileBlocks) * tileScale;
                    float v0 = Math.floorMod(bz, tileBlocks) * tileScale;

                    addSideStepIfLower(groundQuads, topY, lx + 1, lz + 1, lx + 2, lz + 1, yTopAbs, cache.ey,
                            bx1 + 0.015F, bz1, bx1 + 0.015F, bz0, u0, v0, tileScale, 1, 0);
                    addSideStepIfLower(groundQuads, topY, lx + 1, lz + 1, lx, lz + 1, yTopAbs, cache.ey,
                            bx0 - 0.015F, bz0, bx0 - 0.015F, bz1, u0, v0, tileScale, -1, 0);
                    addSideStepIfLower(groundQuads, topY, lx + 1, lz + 1, lx + 1, lz + 2, yTopAbs, cache.ey,
                            bx0, bz1 + 0.015F, bx1, bz1 + 0.015F, u0, v0, tileScale, 0, 1);
                    addSideStepIfLower(groundQuads, topY, lx + 1, lz + 1, lx + 1, lz, yTopAbs, cache.ey,
                            bx1, bz0 - 0.015F, bx0, bz0 - 0.015F, u0, v0, tileScale, 0, -1);
                }

                // Scan Plants & Foliage in this column (ground plants + vines + lily pads + tree canopy!)
                int gY = groundBlockY[lx][lz];
                int yStart = (gY != NO_GROUND) ? (gY + 1) : Math.max(level.getMinBuildHeight() + 1, cache.cy - 10);
                int yEnd = Math.min(level.getMaxBuildHeight() - 2, (gY != NO_GROUND) ? (gY + 16) : (cache.cy + 16));

                for (int y = yStart; y <= yEnd; y++) {
                    cursor.set(bx, y, bz);
                    BlockState st = level.getBlockState(cursor);
                    if (st.isAir() || !st.getFluidState().isEmpty()) continue;

                    int kind = classifyPlantOrFoliage(st);
                    if (kind == 0) continue;
                    if (kind == 2 && cellLeafQuads >= MAX_LEAF_QUADS_PER_CELL) continue;

                    int beforeSize = plantQuads.size();
                    extractPlantQuads(level, dispatcher, rand, cache, cursor, neighbor, st, kind == 2, centerDist, plantQuads);
                    int added = plantQuads.size() - beforeSize;
                    if (added > 0) {
                        if (kind == 2) cellLeafQuads += added;
                        if (centerDist < minQuadDist) minQuadDist = centerDist;
                        minWorldX = Math.min(minWorldX, bx - 0.2);
                        maxWorldX = Math.max(maxWorldX, bx + 1.2);
                        minWorldZ = Math.min(minWorldZ, bz - 0.2);
                        maxWorldZ = Math.max(maxWorldZ, bz + 1.2);
                        minWorldY = Math.min(minWorldY, y - 0.1);
                        maxWorldY = Math.max(maxWorldY, y + 1.2);
                    }
                }
            }
        }

        if (groundQuads.isEmpty() && plantQuads.isEmpty()) {
            return null;
        }
        AABB worldAabb = new AABB(minWorldX, minWorldY, minWorldZ, maxWorldX, maxWorldY, maxWorldZ);
        return new CellPatch(minQuadDist, worldAabb, groundQuads, plantQuads);
    }

    private static void extractPlantQuads(
            Level level, BlockRenderDispatcher dispatcher, RandomSource rand, PatchCache cache,
            BlockPos pos, BlockPos.MutableBlockPos neighbor, BlockState state, boolean isLeaves,
            float dist, List<PlantQuad> out
    ) {
        BakedModel model = dispatcher.getBlockModel(state);
        if (model == null) return;

        Vec3 offset = state.getOffset(level, pos);
        double baseX = pos.getX() + offset.x - cache.ex;
        double baseY = pos.getY() + offset.y - cache.ey;
        double baseZ = pos.getZ() + offset.z - cache.ez;
        float worldPhase = pos.getX() * 0.058F + pos.getZ() * 0.046F + pos.getY() * 0.090F;
        long seed = state.getSeed(pos);

        if (isLeaves) {
            // Emit ONLY exposed outer canopy faces (skip interior leaf faces hidden between leaves/solid blocks!)
            Direction[] order = {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN};
            int emitted = 0;
            for (Direction dir : order) {
                neighbor.setWithOffset(pos, dir);
                BlockState nb = level.getBlockState(neighbor);
                if (nb.is(BlockTags.LEAVES) || nb.isSolidRender(level, neighbor)) {
                    continue;
                }
                rand.setSeed(seed);
                List<BakedQuad> quads = model.getQuads(state, dir, rand, ModelData.EMPTY, null);
                for (int i = 0, n = quads.size(); i < n; i++) {
                    appendBakedQuad(quads.get(i), baseX, baseY, baseZ, dist, worldPhase, out);
                    emitted++;
                }
            }
            if (emitted == 0) {
                // Fallback for custom leaf models that put faces under side == null
                neighbor.setWithOffset(pos, Direction.UP);
                if (!level.getBlockState(neighbor).is(BlockTags.LEAVES)) {
                    rand.setSeed(seed);
                    List<BakedQuad> quads = model.getQuads(state, null, rand, ModelData.EMPTY, null);
                    for (int i = 0, n = quads.size(); i < n; i++) {
                        appendBakedQuad(quads.get(i), baseX, baseY, baseZ, dist, worldPhase, out);
                    }
                }
            }
            return;
        }

        // Non-leaf plants (grass, tall grass, flowers, ferns, crops, saplings, bushes, sugarcane, bamboo, vines, petals, lily pads, cacti)
        rand.setSeed(seed);
        List<BakedQuad> general = model.getQuads(state, null, rand, ModelData.EMPTY, null);
        for (int i = 0, n = general.size(); i < n; i++) {
            appendBakedQuad(general.get(i), baseX, baseY, baseZ, dist, worldPhase, out);
        }
        for (Direction dir : Direction.values()) {
            rand.setSeed(seed);
            List<BakedQuad> sided = model.getQuads(state, dir, rand, ModelData.EMPTY, null);
            for (int i = 0, n = sided.size(); i < n; i++) {
                appendBakedQuad(sided.get(i), baseX, baseY, baseZ, dist, worldPhase, out);
            }
        }
    }

    private static void appendBakedQuad(
            BakedQuad quad, double baseX, double baseY, double baseZ,
            float dist, float worldPhase, List<PlantQuad> out
    ) {
        int[] data = quad.getVertices();
        if (data == null || data.length < 32) return;

        float vx0 = Float.intBitsToFloat(data[0]);
        float vy0 = Float.intBitsToFloat(data[1]);
        float vz0 = Float.intBitsToFloat(data[2]);
        float u0 = Float.intBitsToFloat(data[4]);
        float v0 = Float.intBitsToFloat(data[5]);

        float vx1 = Float.intBitsToFloat(data[8]);
        float vy1 = Float.intBitsToFloat(data[9]);
        float vz1 = Float.intBitsToFloat(data[10]);
        float u1 = Float.intBitsToFloat(data[12]);
        float v1 = Float.intBitsToFloat(data[13]);

        float vx2 = Float.intBitsToFloat(data[16]);
        float vy2 = Float.intBitsToFloat(data[17]);
        float vz2 = Float.intBitsToFloat(data[18]);
        float u2 = Float.intBitsToFloat(data[20]);
        float v2 = Float.intBitsToFloat(data[21]);

        float vx3 = Float.intBitsToFloat(data[24]);
        float vy3 = Float.intBitsToFloat(data[25]);
        float vz3 = Float.intBitsToFloat(data[26]);
        float u3 = Float.intBitsToFloat(data[28]);
        float v3 = Float.intBitsToFloat(data[29]);

        // True geometric outward normal (critical for diagonal cross-plants so front/back faces separate with zero Z-fighting!)
        float e1x = vx1 - vx0, e1y = vy1 - vy0, e1z = vz1 - vz0;
        float e2x = vx2 - vx0, e2y = vy2 - vy0, e2z = vz2 - vz0;
        float nx = e1y * e2z - e1z * e2y;
        float ny = e1z * e2x - e1x * e2z;
        float nz = e1x * e2y - e1y * e2x;
        float len = Mth.sqrt(nx * nx + ny * ny + nz * nz);
        if (len > 1e-5F) {
            nx /= len;
            ny /= len;
            nz /= len;
        } else {
            var dn = quad.getDirection().getNormal();
            nx = dn.getX();
            ny = dn.getY();
            nz = dn.getZ();
        }

        float push = 0.0085F;
        float ox = (float) baseX + nx * push;
        float oy = (float) baseY + ny * push;
        float oz = (float) baseZ + nz * push;

        out.add(new PlantQuad(
                vx0 + ox, vy0 + oy, vz0 + oz,
                vx1 + ox, vy1 + oy, vz1 + oz,
                vx2 + ox, vy2 + oy, vz2 + oz,
                vx3 + ox, vy3 + oy, vz3 + oz,
                u0, v0, u1, v1, u2, v2, u3, v3,
                dist, worldPhase, nx, ny, nz,
                quad.isTinted()
        ));
    }

    /** Returns 2 for tree leaves, 1 for grass/flowers/crops/bushes/vines/bamboo/sugarcane/cacti/petals/lily pads, 0 otherwise. */
    private static int classifyPlantOrFoliage(BlockState state) {
        if (state.is(BlockTags.LEAVES)) return 2;
        if (state.is(BlockTags.FLOWERS)
                || state.is(BlockTags.CROPS)
                || state.is(BlockTags.SAPLINGS)
                || state.is(BlockTags.REPLACEABLE_BY_TREES)) {
            return 1;
        }
        Block b = state.getBlock();
        if (b instanceof BushBlock
                || b instanceof VineBlock
                || b instanceof SugarCaneBlock
                || b instanceof BambooStalkBlock
                || b instanceof GrowingPlantBlock
                || b instanceof CactusBlock
                || b instanceof BigDripleafBlock
                || b instanceof BigDripleafStemBlock
                || b instanceof SmallDripleafBlock
                || b instanceof SporeBlossomBlock
                || state.is(Blocks.MOSS_CARPET)
                || state.is(Blocks.PINK_PETALS)
                || state.is(Blocks.LILY_PAD)
                || state.is(Blocks.GLOW_LICHEN)) {
            return 1;
        }
        return 0;
    }

    private static void addSideStepIfLower(
            List<GroundQuad> quads, float[][] grid,
            int gx, int gz, int nxIdx, int nzIdx, float yTopAbs, double ey,
            float xA, float zA, float xB, float zB,
            float u0, float v0, float tileScale, float normX, float normZ
    ) {
        float nY = grid[nxIdx][nzIdx];
        if (Float.isNaN(nY) || nY >= yTopAbs - 0.05F) return;
        float drop = Math.min(3.0F, yTopAbs - nY);
        float yHi = (float) (yTopAbs + 0.013 - ey);
        float yLo = (float) (yTopAbs - drop - ey);
        float dA = Mth.sqrt(xA * xA + zA * zA);
        float dB = Mth.sqrt(xB * xB + zB * zB);
        quads.add(new GroundQuad(
                xA, yHi, zA,
                xA, yLo, zA,
                xB, yLo, zB,
                xB, yHi, zB,
                u0, v0, u0 + tileScale, v0 + tileScale * drop,
                dA, dA, dB, dB,
                Math.min(dA, dB), normX, 0.0F, normZ
        ));
    }

    /** Returns top height in [0.12..1.0] for solid terrain blocks (EXCLUDING leaves/plants so ground under trees is also carpeted!), or -1. */
    private static float getGroundBlockTopHeight(Level level, BlockPos pos, BlockState state) {
        if (state.isAir() || !state.getFluidState().isEmpty()) return -1.0F;
        if (state.is(BlockTags.LEAVES) || classifyPlantOrFoliage(state) != 0) return -1.0F;
        if (state.isCollisionShapeFullBlock(level, pos) || state.isSolidRender(level, pos)) {
            return 1.0F;
        }
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) return -1.0F;
        if (shape.min(Direction.Axis.X) <= 0.01 && shape.max(Direction.Axis.X) >= 0.99
                && shape.min(Direction.Axis.Z) <= 0.01 && shape.max(Direction.Axis.Z) >= 0.99) {
            float maxY = (float) shape.max(Direction.Axis.Y);
            if (maxY >= 0.12F) return maxY;
        }
        return -1.0F;
    }

    private static float blockCenterDist(PatchCache cache, int dx, int dz) {
        float rx = (float) (cache.cx + dx + 0.5 - cache.ex);
        float rz = (float) (cache.cz + dz + 0.5 - cache.ez);
        return Mth.sqrt(rx * rx + rz * rz);
    }

    private static float minDistToRect(float minX, float maxX, float minZ, float maxZ) {
        float cx = Mth.clamp(0.0F, minX, maxX);
        float cz = Mth.clamp(0.0F, minZ, maxZ);
        return Mth.sqrt(cx * cx + cz * cz);
    }

    @Override
    public ResourceLocation getTextureLocation(InfinityNovaEntity entity) {
        return GROUND_TEX;
    }
}
