package com.arisgear.client.renderer;

import com.arisgear.ArisGearMod;
import com.arisgear.client.ArisSupernovaClientState;
import com.arisgear.client.ArisUltimateCameraController;
import com.arisgear.client.ArisUltimateClientTrails;
import com.arisgear.client.ArisVfxSettings;
import com.arisgear.combat.ArisUltimateBeamManager;
import com.arisgear.network.ArisUltimateTrailPayload;
import com.arisgear.util.ArisTerrainSurface;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 1,000-Block Ground-Refracting Tier 3 Ultimate 『光！啊！』 & 1-Minute Pure Blue-White Flowing Light Ground Renderer
 * (100% Sodium + Iris + ImmediatelyFast compatible):
 *
 * 1. Dynamic Distance-Culled Streaming:
 *    - Scales with the player's actual render distance (up to 1,000m when loaded); stops immediately at unloaded chunks.
 * 2. Piecewise-Linear Colossal Hyper-Beam:
 *    - Renders ground-refracted bends, smooth 1–2 block terrain climbs, sky-shot upward trajectories,
 *      plasma refraction spheres, helical ribbons, accelerator rings, scrolling plasma mantle & blast curtains.
 * 3. Cyrene-Style Pure Blue & White Flowing Light Ground Effect (60s Gradual Dissolve):
 *    - Uses ArisTerrainSurface (full blocks, slabs, stairs, snow layers, paths & water surfaces; skips grass/flowers/leaves).
 *    - 8×8 spatial cell cache with 4×4 greedy coplanar quad merging, watertight exposed step side walls,
 *      24×24 seamless scrolling blue-white aurora ribbons, soft counter-scrolling shimmer & pure blue-white glowing plants.
 *    - Gradually erodes from outer edges inward and fades cleanly over 60 seconds (1200 ticks),
 *      and clears instantaneously on logout / world exit!
 */
public final class ArisUltimateTrailRenderer {
    private static final ResourceLocation HEX_CIRCUIT_OVERLAY_TEX =
            ArisGearMod.id("textures/vfx/aris_hex_circuit_overlay.png");
    private static final ResourceLocation HEX_CIRCUIT_GLOW_TEX =
            ArisGearMod.id("textures/vfx/aris_hex_circuit_glow.png");
    private static final ResourceLocation BEAM_PLASMA_TEX =
            ArisGearMod.id("textures/vfx/aris_beam_plasma.png");
    private static final ResourceLocation BLAST_CURTAIN_TEX =
            ArisGearMod.id("textures/vfx/aris_blast_curtain.png");

    private static final int CYL_SEGS = 16;
    private static final int CELL_SIZE = 8;
    private static final int MAX_MERGE_SPAN = 4; // 4×4 greedy coplanar merging!
    private static final int MAX_CELLS_SCANNED_PER_FRAME = 64; // Scans full feet pool + ~120m corridor symmetrically on Frame 1!
    private static final int MAX_PLANT_QUADS_PER_CELL = 44;
    private static final int TILE_BLOCKS = 20;   // 100% seamless periodic 5×6 hexagonal circuit conduit tile (4.0 blocks/hex)!
    private static final float TILE_SCALE = 1.0F / TILE_BLOCKS;
    private static final float POST_ULT_FADE_DELAY_TICKS = ArisUltimateBeamManager.TRAIL_FADE_DELAY_TICKS; // 20t = 1s after Ultimate finishes!
    private static final float POST_ULT_TOTAL_TICKS = ArisUltimateBeamManager.TRAIL_POST_ULT_TICKS;        // 300t = 15s after Ultimate finishes!

    /** Collected beam segment data for strictly sequential textured plasma & blast-curtain passes! */
    private record BeamRenderSeg(
            float sx, float sy, float sz,
            Vector3f dir, Vector3f side, Vector3f up,
            float len, float flareDist,
            float rCore, float rMid, float rOuter,
            float env, float age, boolean isFirst, boolean fpOwner,
            boolean hasBendBefore, boolean isGroundRefract, boolean hitEnd
    ) {
    }

    /** Greedy-merged ground top quad or exposed step side wall with per-corner smooth coverage! */
    private record GroundQuad(
            double x0, double y0, double z0,
            double x1, double y1, double z1,
            double x2, double y2, double z2,
            double x3, double y3, double z3,
            float u0, float v0, float u1, float v1,
            float cov0, float cov1, float cov2, float cov3,
            long bornTick,
            float nx, float ny, float nz
    ) {
    }

    /** Ground grass/flower/crop BakedModel silhouette in absolute world coordinates! */
    private record PlantQuad(
            double x0, double y0, double z0,
            double x1, double y1, double z1,
            double x2, double y2, double z2,
            double x3, double y3, double z3,
            float u0, float v0,
            float u1, float v1,
            float u2, float v2,
            float u3, float v3,
            float cov,
            long bornTick,
            float worldPhase,
            float nx, float ny, float nz,
            boolean tinted
    ) {
    }

    private record GroundCell(
            int cellX,
            int cellZ,
            int builtVersion,
            long maxBornTick,
            long ultEndTick,
            AABB worldAabb,
            List<GroundQuad> groundQuads,
            List<PlantQuad> plantQuads
    ) {
    }

    private static final class TrailRenderState {
        final Map<Long, GroundCell> cells = new HashMap<>(128);
        final Set<Long> emptyCells = new HashSet<>(64);
        int lastVersion = -1;
    }

    private static final class FootprintSample {
        float coverage;
        long bornTick;
        float refY;
    }

    private static final Map<Integer, TrailRenderState> TRAIL_STATES = new HashMap<>();

    // Pure-RAM per-frame snapshot for ArisWorldContrastPostEffect's RenderGuiEvent.Pre full-color post-collapse overlay
    // (ZERO GL/FBO switching during Stage.AFTER_PARTICLES, ZERO Iris fog washout!)
    private static final Matrix4f IDENTITY_MAT = new Matrix4f();
    private static final Matrix4f SNAP_PROJ_MAT = new Matrix4f();
    private static final Matrix4f SNAP_MV_MAT = new Matrix4f();
    private static Vec3 snapCamPos = Vec3.ZERO;
    private static float snapNowF = 0.0F;
    private static List<GroundCell> snapVisibleCells = List.of();
    private static List<BeamRenderSeg> snapBeamSegs = List.of();
    private static long snapTimestampNs = 0L;

    private ArisUltimateTrailRenderer() {
    }

    public static void clearCache() {
        TRAIL_STATES.clear();
        clearPostOverlaySnapshot();
    }

    private static void clearPostOverlaySnapshot() {
        snapVisibleCells = List.of();
        snapBeamSegs = List.of();
        snapTimestampNs = 0L;
    }

    static boolean hasFreshPostOverlaySnapshot() {
        return snapTimestampNs != 0L && (System.nanoTime() - snapTimestampNs) < 250_000_000L;
    }

    static Matrix4f getSnapshotProjMatrix() {
        return SNAP_PROJ_MAT;
    }

    static Matrix4f getSnapshotModelViewMatrix() {
        return SNAP_MV_MAT;
    }

    /**
     * Composites full-color pure blue-white Hexagonal Circuit Conduits AND the full 6-Shell Colossal Volumetric
     * Hyper-Beam (plus plasma mantle, flaring blast curtains, racing rings, helixes & impact spires) directly on top
     * of the 4-color collapsed mainRenderTarget in RenderGuiEvent.Pre:
     * - 100% of underlying grass/terrain inside hex centers stays collapsed dark ink-black/navy (ZERO green hole!)
     * - Pure blue-white hex conduits blaze razor-sharp over the dark collapsed terrain!
     * - Full 23m-wide white-cyan-sapphire-violet hyper-beam blazes across the collapsed world with ZERO Iris fog washout!
     */
    static void renderPostCollapseOverlays(Minecraft mc) {
        if (!hasFreshPostOverlaySnapshot() || mc == null) {
            return;
        }
        double cx = snapCamPos.x, cy = snapCamPos.y, cz = snapCamPos.z;
        float nowF = snapNowF;
        float timeSec = nowF * 0.05F;
        Tesselator tess = Tesselator.getInstance();

        // Pass O1: Full-color Hexagonal Circuit Conduits (transparent alpha=0 interiors reveal 100% dark collapsed ground!)
        if (ArisVfxSettings.groundConduits() && !snapVisibleCells.isEmpty()) {
            mc.getTextureManager().getTexture(HEX_CIRCUIT_OVERLAY_TEX).setFilter(true, false);
            RenderSystem.setShaderTexture(0, HEX_CIRCUIT_OVERLAY_TEX);
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.defaultBlendFunc();

            BufferBuilder baseBb = tess.getBuilder();
            baseBb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int c = 0, cn = snapVisibleCells.size(); c < cn; c++) {
                GroundCell cell = snapVisibleCells.get(c);
                float postUltAge = nowF - cell.ultEndTick;
                if (postUltAge >= POST_ULT_TOTAL_TICKS) continue;
                List<GroundQuad> quads = cell.groundQuads;
                for (int i = 0, n = quads.size(); i < n; i++) {
                    GroundQuad q = quads.get(i);
                    if (q.ny > 0.5F && cy < q.y0 - 0.35) continue;
                    if (q.ny < 0.5F && ((q.x0 - cx) * q.nx + (q.z0 - cz) * q.nz) > 0.35) continue;
                    float age = Math.max(0.0F, nowF - q.bornTick);

                    int ia0 = Math.round(252.0F * computeCornerAlpha(age, postUltAge, q.cov0));
                    int ia1 = Math.round(252.0F * computeCornerAlpha(age, postUltAge, q.cov1));
                    int ia2 = Math.round(252.0F * computeCornerAlpha(age, postUltAge, q.cov2));
                    int ia3 = Math.round(252.0F * computeCornerAlpha(age, postUltAge, q.cov3));
                    if ((ia0 | ia1 | ia2 | ia3) <= 3) continue;

                    baseBb.vertex((float) (q.x0 - cx), (float) (q.y0 - cy), (float) (q.z0 - cz)).uv(q.u0, q.v0).color(255, 255, 255, ia0).endVertex();
                    baseBb.vertex((float) (q.x1 - cx), (float) (q.y1 - cy), (float) (q.z1 - cz)).uv(q.u0, q.v1).color(255, 255, 255, ia1).endVertex();
                    baseBb.vertex((float) (q.x2 - cx), (float) (q.y2 - cy), (float) (q.z2 - cz)).uv(q.u1, q.v1).color(255, 255, 255, ia2).endVertex();
                    baseBb.vertex((float) (q.x3 - cx), (float) (q.y3 - cy), (float) (q.z3 - cz)).uv(q.u1, q.v0).color(255, 255, 255, ia3).endVertex();
                }
            }
            BufferBuilder.RenderedBuffer baseMesh = baseBb.endOrDiscardIfEmpty();
            if (baseMesh != null) BufferUploader.drawWithShader(baseMesh);

            // Pass O2: Pulsing Pure Additive Conduit Glow Surging Along the Hex Network!
            mc.getTextureManager().getTexture(HEX_CIRCUIT_GLOW_TEX).setFilter(true, false);
            RenderSystem.setShaderTexture(0, HEX_CIRCUIT_GLOW_TEX);
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);

            BufferBuilder glowBb = tess.getBuilder();
            glowBb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int c = 0, cn = snapVisibleCells.size(); c < cn; c++) {
                GroundCell cell = snapVisibleCells.get(c);
                float postUltAge = nowF - cell.ultEndTick;
                if (postUltAge >= POST_ULT_TOTAL_TICKS) continue;
                List<GroundQuad> quads = cell.groundQuads;
                for (int i = 0, n = quads.size(); i < n; i++) {
                    GroundQuad q = quads.get(i);
                    if (q.ny > 0.5F && cy < q.y0 - 0.35) continue;
                    if (q.ny < 0.5F && ((q.x0 - cx) * q.nx + (q.z0 - cz) * q.nz) > 0.35) continue;
                    float age = Math.max(0.0F, nowF - q.bornTick);

                    float surge = age < 70.0F ? (1.0F + 0.35F * (1.0F - age / 70.0F)) : 1.0F;
                    float wave = 0.50F + 0.50F * Mth.sin((float) (q.x0 * 0.14 + q.z0 * 0.11) - timeSec * 2.8F);
                    float pulse = (0.52F + 0.48F * wave) * surge;

                    int g0 = Mth.clamp(Math.round(computeCornerAlpha(age, postUltAge, q.cov0) * pulse * 235.0F), 0, 255);
                    int g1 = Mth.clamp(Math.round(computeCornerAlpha(age, postUltAge, q.cov1) * pulse * 235.0F), 0, 255);
                    int g2 = Mth.clamp(Math.round(computeCornerAlpha(age, postUltAge, q.cov2) * pulse * 235.0F), 0, 255);
                    int g3 = Mth.clamp(Math.round(computeCornerAlpha(age, postUltAge, q.cov3) * pulse * 235.0F), 0, 255);
                    if ((g0 | g1 | g2 | g3) <= 8) continue;

                    float offX = q.nx * 0.004F, offY = q.ny * 0.004F, offZ = q.nz * 0.004F;
                    glowBb.vertex((float) (q.x0 - cx) + offX, (float) (q.y0 - cy) + offY, (float) (q.z0 - cz) + offZ).uv(q.u0, q.v0).color(g0, g0, g0, 255).endVertex();
                    glowBb.vertex((float) (q.x1 - cx) + offX, (float) (q.y1 - cy) + offY, (float) (q.z1 - cz) + offZ).uv(q.u0, q.v1).color(g1, g1, g1, 255).endVertex();
                    glowBb.vertex((float) (q.x2 - cx) + offX, (float) (q.y2 - cy) + offY, (float) (q.z2 - cz) + offZ).uv(q.u1, q.v1).color(g2, g2, g2, 255).endVertex();
                    glowBb.vertex((float) (q.x3 - cx) + offX, (float) (q.y3 - cy) + offY, (float) (q.z3 - cz) + offZ).uv(q.u1, q.v0).color(g3, g3, g3, 255).endVertex();
                }
            }
            BufferBuilder.RenderedBuffer glowMesh = glowBb.endOrDiscardIfEmpty();
            if (glowMesh != null) BufferUploader.drawWithShader(glowMesh);
        }

        // Pass O3: Full 6-Shell Volumetric Hyper-Beam + Muzzle Rings + Bend/Impact Orbs & Spires + Racing Rings + Helixes!
        if (!snapBeamSegs.isEmpty()) {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);

            BufferBuilder beamBb = tess.getBuilder();
            beamBb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (int i = 0, n = snapBeamSegs.size(); i < n; i++) {
                BeamRenderSeg seg = snapBeamSegs.get(i);
                float dCam = Mth.clamp(-(seg.sx * seg.dir.x + seg.sy * seg.dir.y + seg.sz * seg.dir.z), 0.0F, seg.len);
                float px = seg.sx + seg.dir.x * dCam;
                float py = seg.sy + seg.dir.y * dCam;
                float pz = seg.sz + seg.dir.z * dCam;
                float segDistSq = px * px + py * py + pz * pz;
                emitBeamVolumetricShellsAndDetails(IDENTITY_MAT, beamBb, seg, segDistSq, dCam);
            }
            BufferBuilder.RenderedBuffer beamMesh = beamBb.endOrDiscardIfEmpty();
            if (beamMesh != null) BufferUploader.drawWithShader(beamMesh);

            // Pass O4: Counter-Scrolling Turbulent Plasma Mantle Wrapping Every Beam Segment!
            mc.getTextureManager().getTexture(BEAM_PLASMA_TEX).setFilter(true, false);
            RenderSystem.setShaderTexture(0, BEAM_PLASMA_TEX);
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);

            BufferBuilder plasmaBb = tess.getBuilder();
            plasmaBb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            emitPostScrollingBeamPlasmaMantle(plasmaBb, snapBeamSegs, timeSec);
            BufferBuilder.RenderedBuffer plasmaMesh = plasmaBb.endOrDiscardIfEmpty();
            if (plasmaMesh != null) BufferUploader.drawWithShader(plasmaMesh);

            // Pass O5: Violent Flaring Blast Curtains at Muzzle, Ground Refraction & Mountain Impacts!
            mc.getTextureManager().getTexture(BLAST_CURTAIN_TEX).setFilter(true, false);
            RenderSystem.setShaderTexture(0, BLAST_CURTAIN_TEX);
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);

            BufferBuilder curtainBb = tess.getBuilder();
            curtainBb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            emitPostBeamBlastCurtains(curtainBb, snapBeamSegs, timeSec);
            BufferBuilder.RenderedBuffer curtainMesh = curtainBb.endOrDiscardIfEmpty();
            if (curtainMesh != null) BufferUploader.drawWithShader(curtainMesh);
        }
    }

    public static float getDynamicRenderDistance(Minecraft mc) {
        int chunks = mc != null && mc.options != null ? mc.options.getEffectiveRenderDistance() : 8;
        return Math.max(48.0F, chunks * 16.0F);
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        if (ArisUltimateClientTrails.isEmpty()) {
            if (!TRAIL_STATES.isEmpty()) {
                TRAIL_STATES.clear();
            }
            clearPostOverlaySnapshot();
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null) {
            return;
        }

        float partial = event.getPartialTick();
        long nowTick = level.getGameTime();
        float nowF = nowTick + partial;
        Vec3 camPos = event.getCamera().getPosition();
        Frustum frustum = event.getFrustum();
        float activeRenderDist = getDynamicRenderDistance(mc);

        // Prune client-expired trails (safety backup to server's exact 15s post-Ultimate removal packet)
        List<ArisUltimateClientTrails.ClientTrail> activeTrails = new ArrayList<>();
        Set<Integer> liveIds = new HashSet<>();
        for (ArisUltimateClientTrails.ClientTrail trail : ArisUltimateClientTrails.getAll()) {
            if (nowTick > trail.blastEndTick + ArisUltimateBeamManager.TRAIL_POST_ULT_TICKS + 30L) {
                ArisUltimateClientTrails.remove(trail.beamId);
                continue;
            }
            activeTrails.add(trail);
            liveIds.add(trail.beamId);
        }
        TRAIL_STATES.keySet().removeIf(id -> !liveIds.contains(id));

        if (activeTrails.isEmpty()) {
            return;
        }

        // Incremental zero-stutter cell scanning within dynamic render distance (skipped completely when toggled OFF!)
        boolean groundEnabled = ArisVfxSettings.groundConduits();
        int remainingScanBudget = MAX_CELLS_SCANNED_PER_FRAME;
        List<GroundCell> visibleCells = new ArrayList<>(groundEnabled ? 128 : 0);
        if (groundEnabled) {
            for (ArisUltimateClientTrails.ClientTrail trail : activeTrails) {
                TrailRenderState state = TRAIL_STATES.computeIfAbsent(trail.beamId, k -> new TrailRenderState());
                if (state.lastVersion != trail.version) {
                    // New waypoints arrived (resumed frontier!) -> allow re-checking previously empty border cells!
                    state.emptyCells.clear();
                    state.lastVersion = trail.version;
                }
                if (remainingScanBudget > 0) {
                    remainingScanBudget -= scanVisibleCellsIncremental(
                            level, trail, state, camPos, activeRenderDist, remainingScanBudget
                    );
                }
                collectVisibleAndEvictCells(state, camPos, frustum, activeRenderDist, nowF, visibleCells);
            }
        }

        PoseStack poseStack = event.getPoseStack();
        Matrix4f mat = poseStack.last().pose();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();

        // =====================================================================
        // STRICTLY SEQUENTIAL RENDER PASSES (100% Sodium + Iris + ImmediatelyFast Safe!)
        // =====================================================================
        if (!visibleCells.isEmpty()) {
            renderBlueFlowingGround(mat, buffer, visibleCells, camPos, nowF);
        }

        // Collect all live hyper-beam segments first so textured plasma, blast curtains, & additive shells flush cleanly!
        List<BeamRenderSeg> beamSegs = new ArrayList<>(24);
        boolean drewAdditive = false;
        VertexConsumer addVc = buffer.getBuffer(ArisRenderTypes.ADDITIVE_BEAM);

        // Pass 4 (ADDITIVE_BEAM): 6-Shell Volumetric Hyper-Beam + Racing Rings + Helixes!
        for (ArisUltimateClientTrails.ClientTrail trail : activeTrails) {
            if (nowF <= trail.blastEndTick + 2.0F) {
                if (renderPolylineHyperBeam(mc, level, trail, mat, addVc, camPos, activeRenderDist, nowF, partial, beamSegs)) {
                    drewAdditive = true;
                }
            }
        }
        if (drewAdditive) {
            buffer.endBatch(ArisRenderTypes.ADDITIVE_BEAM);
        }

        // Pass 5 (ADDITIVE_TEXTURED BEAM_PLASMA): High-speed dual counter-scrolling turbulent plasma sleeves wrapping the beam!
        if (!beamSegs.isEmpty()) {
            RenderType plasmaRt = ArisRenderTypes.additiveTextured(BEAM_PLASMA_TEX);
            VertexConsumer pVc = buffer.getBuffer(plasmaRt);
            renderScrollingBeamPlasmaMantle(mat, pVc, beamSegs, nowF * 0.05F);
            buffer.endBatch(plasmaRt);
        }

        // Pass 6 (ADDITIVE_TEXTURED BLAST_CURTAIN): Violent flaring blast sleeves around the beam muzzle/bends/impact!
        if (!beamSegs.isEmpty()) {
            RenderType curtainRt = ArisRenderTypes.additiveTextured(BLAST_CURTAIN_TEX);
            VertexConsumer cVc = buffer.getBuffer(curtainRt);
            if (renderBeamBlastCurtains(mat, cVc, beamSegs, nowF * 0.05F)) {
                buffer.endBatch(curtainRt);
            }
        }

        // Capture pure-RAM snapshot for ArisWorldContrastPostEffect's RenderGuiEvent.Pre post-collapse overlay
        SNAP_PROJ_MAT.set(event.getProjectionMatrix());
        // Forge 1.20.1: the stage pose stack top already IS the camera model-view matrix (no getModelViewMatrix()).
        SNAP_MV_MAT.set(mat);
        snapCamPos = camPos;
        snapNowF = nowF;
        snapVisibleCells = visibleCells;
        snapBeamSegs = beamSegs;
        snapTimestampNs = System.nanoTime();
    }

    // =========================================================================
    // PART 1: 1,000m Stationary-Turret Live Sweeping & 6-Shell Volumetric Hyper-Beam Renderer
    // =========================================================================
    private static boolean renderPolylineHyperBeam(
            Minecraft mc, Level level, ArisUltimateClientTrails.ClientTrail trail,
            Matrix4f mat, VertexConsumer vc, Vec3 camPos, float activeRenderDist, float nowF, float partial,
            List<BeamRenderSeg> outSegs
    ) {
        boolean isLocalOwner = mc.player != null && mc.player.getId() == trail.ownerEntityId;
        boolean fpOwner = isLocalOwner
                && mc.options.getCameraType().isFirstPerson()
                && !ArisUltimateCameraController.isCameraDetached();
        boolean inTurretPhase = nowF <= trail.turretEndTick + 0.5F
                && ArisSupernovaClientState.isBarrierActive(trail.ownerEntityId);

        List<ArisUltimateTrailPayload.Waypoint> pts = trail.waypoints;
        boolean finishedEnd = trail.finished;

        // Live 60-240 FPS zero-stutter client turret prediction for the local firing player!
        if (inTurretPhase && isLocalOwner && mc.player.isAlive()) {
            Camera cam = mc.gameRenderer.getMainCamera();
            Vector3f lookF = cam.getLookVector();
            Vector3f upF = cam.getUpVector();
            Vector3f leftF = cam.getLeftVector();
            Vec3 camLook = new Vec3(lookF.x, lookF.y, lookF.z).normalize();
            Vec3 camUp = new Vec3(upF.x, upF.y, upF.z).normalize();
            Vec3 camRight = new Vec3(-leftF.x, -leftF.y, -leftF.z).normalize();

            Vec3 liveMuzzle;
            Vec3 liveAimDir;
            if (fpOwner) {
                liveMuzzle = ArisSupernovaMuzzleRenderer.computeLiveFirstPersonMuzzleWorld(mc, partial);
                // Converge straight from FOV-matched 1P barrel pixel onto the screen-center crosshair `+`!
                Vec3 farAim = camPos.add(camLook.scale(64.0));
                HitResult hit = level.clip(new ClipContext(
                        camPos, farAim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player
                ));
                double hitDist = hit.getType() == HitResult.Type.BLOCK
                        ? Math.max(6.0, camPos.distanceTo(hit.getLocation()))
                        : 48.0;
                Vec3 aimTarget = camPos.add(camLook.scale(hitDist));
                Vec3 conv = aimTarget.subtract(liveMuzzle);
                liveAimDir = conv.lengthSqr() > 1.0E-4 ? conv.normalize() : camLook;
            } else {
                Vec3 eye = mc.player.getEyePosition(partial);
                liveAimDir = mc.player.getViewVector(partial).normalize();
                Vec3 captured = ArisSupernovaClientState.getRecentThirdPersonMuzzle(trail.ownerEntityId);
                if (captured != null && captured.distanceToSqr(eye) <= 4.5 * 4.5) {
                    liveMuzzle = captured;
                } else {
                    Vec3 right = liveAimDir.cross(new Vec3(0.0, 1.0, 0.0));
                    right = right.lengthSqr() > 1.0E-4 ? right.normalize() : new Vec3(1.0, 0.0, 0.0);
                    Vec3 upVec = right.cross(liveAimDir).normalize();
                    liveMuzzle = eye.add(liveAimDir.scale(1.85)).add(right.scale(0.48)).add(upVec.scale(-0.58));
                }
            }

            ArisTerrainSurface.TraceResult live = ArisTerrainSurface.traceLiveBeamPreview(
                    level, liveMuzzle, liveAimDir, Math.min(ArisUltimateBeamManager.MAX_RANGE, activeRenderDist + 16.0)
            );
            if (live.points().size() >= 2) {
                List<ArisUltimateTrailPayload.Waypoint> livePts = new ArrayList<>(live.points().size());
                long stamp = trail.createdTick;
                for (ArisTerrainSurface.TracePoint tp : live.points()) {
                    livePts.add(new ArisUltimateTrailPayload.Waypoint(
                            (float) tp.x(), (float) tp.y(), (float) tp.z(), stamp, tp.nearGround()
                    ));
                }
                pts = livePts;
                finishedEnd = live.hitSolidEnd();
            }
        }

        if (pts.size() < 2) {
            return false;
        }

        float cullDistSq = (activeRenderDist + 24.0F) * (activeRenderDist + 24.0F);
        float detailDistSq = 135.0F * 135.0F;
        boolean drewAny = false;

        Vec3 prevDir = null;
        for (int i = 0; i < pts.size() - 1; i++) {
            var wpA = pts.get(i);
            var wpB = pts.get(i + 1);

            boolean isPrimaryBlast = inTurretPhase || (wpB.reachedTick() <= trail.turretEndTick + 2L);
            float segLife = isPrimaryBlast
                    ? Math.max(24.0F, trail.blastEndTick - trail.createdTick)
                    : ArisUltimateBeamManager.RESUME_BLAST_TICKS;
            float segAge = isPrimaryBlast
                    ? Math.max(0.0F, nowF - trail.createdTick)
                    : (nowF - wpB.reachedTick());
            if (segAge < -1.0F || segAge > segLife) {
                prevDir = null;
                continue;
            }
            float clampedAge = Math.max(0.0F, segAge);
            float rampIn = Mth.clamp(clampedAge / 4.0F, 0.0F, 1.0F);
            float fadeTail = isPrimaryBlast ? 16.0F : Math.min(20.0F, segLife * 0.36F);
            float fadeOut = clampedAge < (segLife - fadeTail)
                    ? 1.0F
                    : Mth.clamp(1.0F - (clampedAge - (segLife - fadeTail)) / fadeTail, 0.0F, 1.0F);
            float env = rampIn * fadeOut * fadeOut;
            if (env <= 0.015F) {
                prevDir = null;
                continue;
            }

            Vec3 startW = new Vec3(wpA.x(), wpA.y(), wpA.z());
            Vec3 endW = new Vec3(wpB.x(), wpB.y(), wpB.z());

            // Keep segment 0 locked smoothly onto held weapon barrel in BOTH 1st-person (FOV-matched!) & 3rd-person!
            if (i == 0 && !inTurretPhase && trail.ownerEntityId >= 0) {
                if (fpOwner) {
                    Vec3 live1p = ArisSupernovaMuzzleRenderer.computeLiveFirstPersonMuzzleWorld(mc, partial);
                    if (live1p.distanceToSqr(startW) <= 5.5 * 5.5) {
                        startW = live1p;
                    }
                } else {
                    Vec3 liveMuzzle = ArisSupernovaClientState.getRecentThirdPersonMuzzle(trail.ownerEntityId);
                    if (liveMuzzle != null && liveMuzzle.distanceToSqr(startW) <= 3.5 * 3.5) {
                        startW = liveMuzzle;
                    }
                }
            }

            double segDistSq = ArisUltimateClientTrails.distSqPointToSegment(
                    camPos.x, camPos.y, camPos.z,
                    startW.x, startW.y, startW.z,
                    endW.x, endW.y, endW.z
            );
            if (segDistSq > cullDistSq) {
                prevDir = endW.subtract(startW).normalize();
                continue;
            }

            Vec3 delta = endW.subtract(startW);
            float len = (float) delta.length();
            if (len < 0.15F) {
                continue;
            }

            float sx = (float) (startW.x - camPos.x);
            float sy = (float) (startW.y - camPos.y);
            float sz = (float) (startW.z - camPos.z);

            Vector3f dir = new Vector3f((float) (delta.x / len), (float) (delta.y / len), (float) (delta.z / len));
            Vector3f refUp = Math.abs(dir.y) > 0.92F ? new Vector3f(1.0F, 0.0F, 0.0F) : new Vector3f(0.0F, 1.0F, 0.0F);
            Vector3f side = new Vector3f(dir).cross(refUp).normalize();
            Vector3f up = new Vector3f(side).cross(dir).normalize();

            float pulse = 1.0F + 0.065F * Mth.sin(clampedAge * 1.45F + i * 0.6F);
            // 6-Shell Soft Volumetric Orbital Hyper-Beam (Video 2 volumetric bloom aesthetic in Aris White-Cyan-Violet!):
            // Identical colossal scale in mid-air AND on the ground!
            float fpRadScale = fpOwner ? 0.80F : 1.0F;
            float rCore = 2.40F * env * pulse * fpRadScale;
            float rMid = 5.55F * env * pulse * fpRadScale;
            float rOuter = 8.90F * env * pulse * fpRadScale;
            float flareDist = (i == 0) ? Math.min(len * 0.42F, fpOwner ? 9.0F : 5.5F) : 1.0F;

            Vec3 curDirVec = new Vec3(dir.x, dir.y, dir.z);
            boolean hasBend = prevDir != null && prevDir.dot(curDirVec) < 0.985;
            boolean isGroundRefract = hasBend && prevDir.y < -0.15 && Math.abs(curDirVec.y) < 0.25;
            boolean hitEndNow = (i == pts.size() - 2 && finishedEnd);

            BeamRenderSeg seg = new BeamRenderSeg(
                    sx, sy, sz, dir, side, up, len, flareDist,
                    rCore, rMid, rOuter, env, clampedAge, i == 0, fpOwner,
                    hasBend, isGroundRefract, hitEndNow
            );
            outSegs.add(seg);

            float dCam = Mth.clamp(-(sx * dir.x + sy * dir.y + sz * dir.z), 0.0F, len);
            emitBeamVolumetricShellsAndDetails(mat, vc, seg, (float) segDistSq, dCam);

            prevDir = curDirVec;
            drewAny = true;
        }

        return drewAny;
    }

    /**
     * Shared 6-shell volumetric hyper-beam + muzzle rings + refraction/impact orbs & spires + racing accelerator rings
     * + twin plasma helixes emitter used identically by BOTH Stage.AFTER_PARTICLES (normal / OFF-flicker frames)
     * and RenderGuiEvent.Pre (post-collapse full-color ON frames)!
     */
    private static void emitBeamVolumetricShellsAndDetails(
            Matrix4f mat, VertexConsumer vc, BeamRenderSeg seg, float segDistSq, float dCam
    ) {
        boolean fpOwner = seg.fpOwner;
        float env = seg.env;
        float clampedAge = seg.age;

        int needleA  = Math.round((fpOwner ? 225.0F : 255.0F) * env);
        int coreA    = Math.round((fpOwner ? 172.0F : 245.0F) * env);
        int cyanA    = Math.round((fpOwner ? 105.0F : 178.0F) * env);
        int blueA    = Math.round((fpOwner ? 68.0F  : 118.0F) * env);
        int violetA  = Math.round((fpOwner ? 42.0F  : 78.0F)  * env);
        int scatterA = Math.round((fpOwner ? 22.0F  : 40.0F)  * env);

        if (seg.isFirst) {
            float muzzleScale = fpOwner ? 0.42F : 0.78F;
            drawBellMouthBeam(mat, vc, seg.sx, seg.sy, seg.sz, seg.dir, seg.side, seg.up, seg.len, seg.flareDist * 0.85F,
                    0.09F * muzzleScale, seg.rCore * 0.46F, 255, 255, 255, needleA);
            drawBellMouthBeam(mat, vc, seg.sx, seg.sy, seg.sz, seg.dir, seg.side, seg.up, seg.len, seg.flareDist,
                    0.16F * muzzleScale, seg.rCore, 232, 250, 255, coreA);
            drawBellMouthBeam(mat, vc, seg.sx, seg.sy, seg.sz, seg.dir, seg.side, seg.up, seg.len, seg.flareDist * 1.06F,
                    0.28F * muzzleScale, seg.rMid * 0.74F, 82, 238, 255, cyanA);
            drawBellMouthBeam(mat, vc, seg.sx, seg.sy, seg.sz, seg.dir, seg.side, seg.up, seg.len, seg.flareDist * 1.12F,
                    0.40F * muzzleScale, seg.rMid * 1.16F, 52, 148, 255, blueA);
            drawBellMouthBeam(mat, vc, seg.sx, seg.sy, seg.sz, seg.dir, seg.side, seg.up, seg.len, seg.flareDist * 1.20F,
                    0.52F * muzzleScale, seg.rOuter * 0.94F, 146, 112, 255, violetA);
            drawBellMouthBeam(mat, vc, seg.sx, seg.sy, seg.sz, seg.dir, seg.side, seg.up, seg.len, seg.flareDist * 1.32F,
                    0.68F * muzzleScale, seg.rOuter * 1.32F, 92, 128, 255, scatterA);

            if (seg.len > 4.0F) {
                float d1 = Math.min(seg.len * 0.35F, fpOwner ? 5.2F : 2.8F);
                float b1 = Mth.clamp(d1 / Math.max(1.0F, seg.flareDist), 0.35F, 1.0F);
                drawRingOriented(mat, vc, seg.sx + seg.dir.x * d1, seg.sy + seg.dir.y * d1, seg.sz + seg.dir.z * d1,
                        seg.side, seg.up, seg.rMid * 1.15F * b1, (fpOwner ? 0.18F : 0.34F) * env, 24,
                        235, 250, 255, Math.round((fpOwner ? 150.0F : 225.0F) * env));
            }
            if (seg.len > seg.flareDist + 1.5F) {
                float df = seg.flareDist;
                drawRingOriented(mat, vc, seg.sx + seg.dir.x * df, seg.sy + seg.dir.y * df, seg.sz + seg.dir.z * df,
                        seg.side, seg.up, seg.rOuter * 0.96F, (fpOwner ? 0.24F : 0.44F) * env, 28,
                        135, 232, 255, Math.round((fpOwner ? 135.0F : 208.0F) * env));
            }
        } else {
            drawTaperedCylinder(mat, vc, seg.sx, seg.sy, seg.sz, seg.dir, seg.side, seg.up, 0.0F, seg.len, seg.rCore * 0.46F, seg.rCore * 0.46F, 255, 255, 255, needleA);
            drawTaperedCylinder(mat, vc, seg.sx, seg.sy, seg.sz, seg.dir, seg.side, seg.up, 0.0F, seg.len, seg.rCore, seg.rCore, 232, 250, 255, coreA);
            drawTaperedCylinder(mat, vc, seg.sx, seg.sy, seg.sz, seg.dir, seg.side, seg.up, 0.0F, seg.len, seg.rMid * 0.74F, seg.rMid * 0.74F, 82, 238, 255, cyanA);
            drawTaperedCylinder(mat, vc, seg.sx, seg.sy, seg.sz, seg.dir, seg.side, seg.up, 0.0F, seg.len, seg.rMid * 1.16F, seg.rMid * 1.16F, 52, 148, 255, blueA);
            drawTaperedCylinder(mat, vc, seg.sx, seg.sy, seg.sz, seg.dir, seg.side, seg.up, 0.0F, seg.len, seg.rOuter * 0.94F, seg.rOuter * 0.94F, 146, 112, 255, violetA);
            drawTaperedCylinder(mat, vc, seg.sx, seg.sy, seg.sz, seg.dir, seg.side, seg.up, 0.0F, seg.len, seg.rOuter * 1.32F, seg.rOuter * 1.32F, 92, 128, 255, scatterA);
        }

        if (seg.hasBendBefore) {
            float bendR = seg.rMid * 1.32F;
            drawPlasmaJointOrb(mat, vc, seg.sx, seg.sy, seg.sz, bendR * 0.55F, 255, 255, 255, Math.round((fpOwner ? 190.0F : 245.0F) * env));
            drawPlasmaJointOrb(mat, vc, seg.sx, seg.sy, seg.sz, bendR, 92, 232, 255, Math.round((fpOwner ? 105.0F : 155.0F) * env));
            drawPlasmaJointOrb(mat, vc, seg.sx, seg.sy, seg.sz, bendR * 1.48F, 152, 118, 255, Math.round((fpOwner ? 52.0F : 84.0F) * env));
            if (seg.isGroundRefract) {
                float flashR = 6.0F + 16.5F * (1.0F - (1.0F - Mth.clamp(clampedAge / 24.0F, 0.0F, 1.0F))
                        * (1.0F - Mth.clamp(clampedAge / 24.0F, 0.0F, 1.0F)));
                drawRingOriented(mat, vc, seg.sx, seg.sy - 1.35F, seg.sz,
                        new Vector3f(1, 0, 0), new Vector3f(0, 0, 1),
                        flashR, 0.62F, 32, 125, 238, 255, Math.round(215 * env));
                drawRingOriented(mat, vc, seg.sx, seg.sy - 1.30F, seg.sz,
                        new Vector3f(1, 0, 0), new Vector3f(0, 0, 1),
                        flashR * 0.62F, 0.36F, 28, 255, 255, 255, Math.round(235 * env));
                drawTaperedCylinder(mat, vc, seg.sx, seg.sy - 1.4F, seg.sz,
                        new Vector3f(0, 1, 0), new Vector3f(1, 0, 0), new Vector3f(0, 0, 1),
                        0.0F, 68.0F, 3.2F * env, 0.35F, 210, 238, 255, Math.round(135 * env));
            }
        }

        if (segDistSq <= 135.0F * 135.0F && seg.len >= 3.0F) {
            float startSkip = seg.isFirst ? (fpOwner ? 6.5F : 3.0F) : 0.0F;
            float detailStart = Math.max(startSkip, dCam - 125.0F);
            float detailEnd = Math.min(seg.len - 0.5F, dCam + 125.0F);

            if (detailEnd > detailStart + 1.0F) {
                float ringStep = 9.0F;
                float phaseOff = (clampedAge * 4.0F) % ringStep;
                float firstRing = detailStart + ((phaseOff - (detailStart % ringStep) + ringStep) % ringStep);
                for (float d = firstRing; d < detailEnd; d += ringStep) {
                    float rx = seg.sx + seg.dir.x * d;
                    float ry = seg.sy + seg.dir.y * d;
                    float rz = seg.sz + seg.dir.z * d;
                    float ringScale = seg.isFirst ? Mth.clamp(d / Math.max(1.0F, seg.flareDist), 0.35F, 1.0F) : 1.0F;
                    drawRingOriented(mat, vc, rx, ry, rz, seg.side, seg.up,
                            seg.rMid * 1.18F * ringScale, (fpOwner ? 0.22F : 0.36F) * env, 20,
                            148, 244, 255, Math.round((fpOwner ? 125.0F : 192.0F) * env));
                }
                drawBeamHelixRange(mat, vc, seg.sx, seg.sy, seg.sz, seg.dir, seg.side, seg.up,
                        detailStart, detailEnd, seg.flareDist,
                        seg.rMid * 1.05F, clampedAge, 2, 130, 242, 255,
                        Math.round((fpOwner ? 115.0F : 178.0F) * env));
            }
        }

        if (seg.hitEnd) {
            float ex = seg.sx + seg.dir.x * seg.len;
            float ey = seg.sy + seg.dir.y * seg.len;
            float ez = seg.sz + seg.dir.z * seg.len;
            float impR = 4.6F + (clampedAge * 0.48F);
            drawPlasmaJointOrb(mat, vc, ex, ey, ez, seg.rMid * 0.72F, 255, 255, 255, Math.round(240 * env));
            drawPlasmaJointOrb(mat, vc, ex, ey, ez, seg.rMid * 1.28F, 130, 235, 255, Math.round(185 * env));
            drawPlasmaJointOrb(mat, vc, ex, ey, ez, seg.rMid * 1.85F, 158, 120, 255, Math.round(92 * env));
            drawRingOriented(mat, vc, ex, ey, ez, seg.side, seg.up, impR, 0.60F * env, 28,
                    105, 236, 255, Math.round(215 * env));
            drawRingOriented(mat, vc, ex, ey, ez, seg.side, seg.up, impR * 0.62F, 0.38F * env, 24,
                    255, 255, 255, Math.round(240 * env));
            drawTaperedCylinder(mat, vc, ex, ey, ez,
                    new Vector3f(0, 1, 0), new Vector3f(1, 0, 0), new Vector3f(0, 0, 1),
                    0.0F, 58.0F, 2.8F * env, 0.32F, 215, 242, 255, Math.round(150 * env));
        }
    }

    // =========================================================================
    // PART 2: 100% Seamless Pure Blue-White Hexagonal Circuit Conduits Directly Over Real Blocks!
    //         (Opaque silk carpet removed — real Minecraft terrain shines cleanly underneath the glowing conduits!)
    // =========================================================================
    private static void renderBlueFlowingGround(
            Matrix4f pm, MultiBufferSource.BufferSource buffer,
            List<GroundCell> visibleCells, Vec3 camPos, float nowF
    ) {
        float timeSec = nowF * 0.05F;

        float m00 = pm.m00(), m01 = pm.m10(), m02 = pm.m20(), m03 = pm.m30();
        float m10 = pm.m01(), m11 = pm.m11(), m12 = pm.m21(), m13 = pm.m31();
        float m20 = pm.m02(), m21 = pm.m12(), m22 = pm.m22(), m23 = pm.m32();

        double cx = camPos.x, cy = camPos.y, cz = camPos.z;
        int fullLight = LightTexture.FULL_BRIGHT;

        // ---------------------------------------------------------------------
        // Pass 1: 100% Seamless World-Anchored Pure Blue-White Hexagonal Honeycomb + Circuit Conduits!
        //         Transparent hex interiors keep real Minecraft terrain visible underneath!
        // ---------------------------------------------------------------------
        VertexConsumer baseVc = buffer.getBuffer(RenderType.entityTranslucentEmissive(HEX_CIRCUIT_OVERLAY_TEX));
        boolean drewBase = false;
        for (int c = 0, cn = visibleCells.size(); c < cn; c++) {
            GroundCell cell = visibleCells.get(c);
            float postUltAge = nowF - cell.ultEndTick;
            if (postUltAge >= POST_ULT_TOTAL_TICKS) continue;
            List<GroundQuad> quads = cell.groundQuads;
            for (int i = 0, n = quads.size(); i < n; i++) {
                GroundQuad q = quads.get(i);
                float age = Math.max(0.0F, nowF - q.bornTick);

                int ia0 = Math.round(250.0F * computeCornerAlpha(age, postUltAge, q.cov0));
                int ia1 = Math.round(250.0F * computeCornerAlpha(age, postUltAge, q.cov1));
                int ia2 = Math.round(250.0F * computeCornerAlpha(age, postUltAge, q.cov2));
                int ia3 = Math.round(250.0F * computeCornerAlpha(age, postUltAge, q.cov3));
                if ((ia0 | ia1 | ia2 | ia3) <= 3) continue;

                float rx0 = (float) (q.x0 - cx), ry0 = (float) (q.y0 - cy), rz0 = (float) (q.z0 - cz);
                float rx1 = (float) (q.x1 - cx), ry1 = (float) (q.y1 - cy), rz1 = (float) (q.z1 - cz);
                float rx2 = (float) (q.x2 - cx), ry2 = (float) (q.y2 - cy), rz2 = (float) (q.z2 - cz);
                float rx3 = (float) (q.x3 - cx), ry3 = (float) (q.y3 - cy), rz3 = (float) (q.z3 - cz);

                float ax = m00 * rx0 + m01 * ry0 + m02 * rz0 + m03;
                float ay = m10 * rx0 + m11 * ry0 + m12 * rz0 + m13;
                float az = m20 * rx0 + m21 * ry0 + m22 * rz0 + m23;

                float bx = m00 * rx1 + m01 * ry1 + m02 * rz1 + m03;
                float by = m10 * rx1 + m11 * ry1 + m12 * rz1 + m13;
                float bz = m20 * rx1 + m21 * ry1 + m22 * rz1 + m23;

                float px = m00 * rx2 + m01 * ry2 + m02 * rz2 + m03;
                float py = m10 * rx2 + m11 * ry2 + m12 * rz2 + m13;
                float pz = m20 * rx2 + m21 * ry2 + m22 * rz2 + m23;

                float dx = m00 * rx3 + m01 * ry3 + m02 * rz3 + m03;
                float dy = m10 * rx3 + m11 * ry3 + m12 * rz3 + m13;
                float dz = m20 * rx3 + m21 * ry3 + m22 * rz3 + m23;

                baseVc.vertex(ax, ay, az).color((ia0 << 24) | 0xFFFFFF).uv(q.u0, q.v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(q.nx, q.ny, q.nz).endVertex();
                baseVc.vertex(bx, by, bz).color((ia1 << 24) | 0xFFFFFF).uv(q.u0, q.v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(q.nx, q.ny, q.nz).endVertex();
                baseVc.vertex(px, py, pz).color((ia2 << 24) | 0xFFFFFF).uv(q.u1, q.v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(q.nx, q.ny, q.nz).endVertex();
                baseVc.vertex(dx, dy, dz).color((ia3 << 24) | 0xFFFFFF).uv(q.u1, q.v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(q.nx, q.ny, q.nz).endVertex();
                drewBase = true;
            }
        }
        if (drewBase) {
            buffer.endBatch(RenderType.entityTranslucentEmissive(HEX_CIRCUIT_OVERLAY_TEX));
        }

        // ---------------------------------------------------------------------
        // Pass 2: Alive Pulsing Energy Flow Surging Along the Hex Circuit Conduits (RenderType.eyes!)
        // ---------------------------------------------------------------------
        VertexConsumer glowVc = buffer.getBuffer(RenderType.eyes(HEX_CIRCUIT_GLOW_TEX));
        boolean drewGlow = false;

        for (int c = 0, cn = visibleCells.size(); c < cn; c++) {
            GroundCell cell = visibleCells.get(c);
            float postUltAge = nowF - cell.ultEndTick;
            if (postUltAge >= POST_ULT_TOTAL_TICKS) continue;
            List<GroundQuad> quads = cell.groundQuads;
            for (int i = 0, n = quads.size(); i < n; i++) {
                GroundQuad q = quads.get(i);
                float age = Math.max(0.0F, nowF - q.bornTick);

                float surge = age < 70.0F ? (1.0F + 0.35F * (1.0F - age / 70.0F)) : 1.0F;
                float wave = 0.50F + 0.50F * Mth.sin((float) (q.x0 * 0.14 + q.z0 * 0.11) - timeSec * 2.8F);
                float pulse = (0.48F + 0.52F * wave) * surge;

                int g0 = Mth.clamp(Math.round(computeCornerAlpha(age, postUltAge, q.cov0) * pulse * 225.0F), 0, 255);
                int g1 = Mth.clamp(Math.round(computeCornerAlpha(age, postUltAge, q.cov1) * pulse * 225.0F), 0, 255);
                int g2 = Mth.clamp(Math.round(computeCornerAlpha(age, postUltAge, q.cov2) * pulse * 225.0F), 0, 255);
                int g3 = Mth.clamp(Math.round(computeCornerAlpha(age, postUltAge, q.cov3) * pulse * 225.0F), 0, 255);
                if ((g0 | g1 | g2 | g3) <= 8) continue;

                float offX = q.nx * 0.004F;
                float offY = q.ny * 0.004F;
                float offZ = q.nz * 0.004F;

                float rx0 = (float) (q.x0 - cx) + offX, ry0 = (float) (q.y0 - cy) + offY, rz0 = (float) (q.z0 - cz) + offZ;
                float rx1 = (float) (q.x1 - cx) + offX, ry1 = (float) (q.y1 - cy) + offY, rz1 = (float) (q.z1 - cz) + offZ;
                float rx2 = (float) (q.x2 - cx) + offX, ry2 = (float) (q.y2 - cy) + offY, rz2 = (float) (q.z2 - cz) + offZ;
                float rx3 = (float) (q.x3 - cx) + offX, ry3 = (float) (q.y3 - cy) + offY, rz3 = (float) (q.z3 - cz) + offZ;

                float ax = m00 * rx0 + m01 * ry0 + m02 * rz0 + m03;
                float ay = m10 * rx0 + m11 * ry0 + m12 * rz0 + m13;
                float az = m20 * rx0 + m21 * ry0 + m22 * rz0 + m23;

                float bx = m00 * rx1 + m01 * ry1 + m02 * rz1 + m03;
                float by = m10 * rx1 + m11 * ry1 + m12 * rz1 + m13;
                float bz = m20 * rx1 + m21 * ry1 + m22 * rz1 + m23;

                float px = m00 * rx2 + m01 * ry2 + m02 * rz2 + m03;
                float py = m10 * rx2 + m11 * ry2 + m12 * rz2 + m13;
                float pz = m20 * rx2 + m21 * ry2 + m22 * rz2 + m23;

                float dx = m00 * rx3 + m01 * ry3 + m02 * rz3 + m03;
                float dy = m10 * rx3 + m11 * ry3 + m12 * rz3 + m13;
                float dz = m20 * rx3 + m21 * ry3 + m22 * rz3 + m23;

                int c0 = (g0 << 24) | (g0 << 16) | (g0 << 8) | g0;
                int c1 = (g1 << 24) | (g1 << 16) | (g1 << 8) | g1;
                int c2 = (g2 << 24) | (g2 << 16) | (g2 << 8) | g2;
                int c3 = (g3 << 24) | (g3 << 16) | (g3 << 8) | g3;

                glowVc.vertex(ax, ay, az).color(c0).uv(q.u0, q.v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(q.nx, q.ny, q.nz).endVertex();
                glowVc.vertex(bx, by, bz).color(c1).uv(q.u0, q.v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(q.nx, q.ny, q.nz).endVertex();
                glowVc.vertex(px, py, pz).color(c2).uv(q.u1, q.v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(q.nx, q.ny, q.nz).endVertex();
                glowVc.vertex(dx, dy, dz).color(c3).uv(q.u1, q.v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(q.nx, q.ny, q.nz).endVertex();
                drewGlow = true;
            }
        }
        if (drewGlow) {
            buffer.endBatch(RenderType.eyes(HEX_CIRCUIT_GLOW_TEX));
        }

        // ---------------------------------------------------------------------
        // Pass 3: Ground Plants/Grass/Flowers Pure Blue & White Flowing Glow!
        // ---------------------------------------------------------------------
        VertexConsumer plantVc = buffer.getBuffer(RenderType.entityTranslucentEmissive(InventoryMenu.BLOCK_ATLAS));
        float waveShift = timeSec * 0.26F;
        boolean drewPlants = false;

        for (int c = 0, cn = visibleCells.size(); c < cn; c++) {
            GroundCell cell = visibleCells.get(c);
            float postUltAge = nowF - cell.ultEndTick;
            if (postUltAge >= POST_ULT_TOTAL_TICKS) continue;
            List<PlantQuad> pQuads = cell.plantQuads;
            if (pQuads.isEmpty()) continue;

            for (int i = 0, n = pQuads.size(); i < n; i++) {
                PlantQuad q = pQuads.get(i);
                float age = Math.max(0.0F, nowF - q.bornTick);

                float fade = computeCornerAlpha(age, postUltAge, q.cov);
                int alpha = Math.round((q.tinted ? 242.0F : 226.0F) * fade);
                if (alpha <= 4) continue;

                float rimHighlight = (q.cov > 0.02F && q.cov < 0.45F) ? Mth.sin((q.cov / 0.45F) * Mth.PI) : 0.0F;
                int argb = sampleBlueWhitePlantColor(q.worldPhase * 0.14F - waveShift, q.tinted, rimHighlight, alpha);

                float rx0 = (float) (q.x0 - cx), ry0 = (float) (q.y0 - cy), rz0 = (float) (q.z0 - cz);
                float rx1 = (float) (q.x1 - cx), ry1 = (float) (q.y1 - cy), rz1 = (float) (q.z1 - cz);
                float rx2 = (float) (q.x2 - cx), ry2 = (float) (q.y2 - cy), rz2 = (float) (q.z2 - cz);
                float rx3 = (float) (q.x3 - cx), ry3 = (float) (q.y3 - cy), rz3 = (float) (q.z3 - cz);

                float ax = m00 * rx0 + m01 * ry0 + m02 * rz0 + m03;
                float ay = m10 * rx0 + m11 * ry0 + m12 * rz0 + m13;
                float az = m20 * rx0 + m21 * ry0 + m22 * rz0 + m23;

                float bx = m00 * rx1 + m01 * ry1 + m02 * rz1 + m03;
                float by = m10 * rx1 + m11 * ry1 + m12 * rz1 + m13;
                float bz = m20 * rx1 + m21 * ry1 + m22 * rz1 + m23;

                float px = m00 * rx2 + m01 * ry2 + m02 * rz2 + m03;
                float py = m10 * rx2 + m11 * ry2 + m12 * rz2 + m13;
                float pz = m20 * rx2 + m21 * ry2 + m22 * rz2 + m23;

                float dx = m00 * rx3 + m01 * ry3 + m02 * rz3 + m03;
                float dy = m10 * rx3 + m11 * ry3 + m12 * rz3 + m13;
                float dz = m20 * rx3 + m21 * ry3 + m22 * rz3 + m23;

                plantVc.vertex(ax, ay, az).color(argb).uv(q.u0, q.v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(q.nx, q.ny, q.nz).endVertex();
                plantVc.vertex(bx, by, bz).color(argb).uv(q.u1, q.v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(q.nx, q.ny, q.nz).endVertex();
                plantVc.vertex(px, py, pz).color(argb).uv(q.u2, q.v2).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(q.nx, q.ny, q.nz).endVertex();
                plantVc.vertex(dx, dy, dz).color(argb).uv(q.u3, q.v3).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(q.nx, q.ny, q.nz).endVertex();
                drewPlants = true;
            }
        }
        if (drewPlants) {
            buffer.endBatch(RenderType.entityTranslucentEmissive(InventoryMenu.BLOCK_ATLAS));
        }
    }

    private static float computeCornerAlpha(float bornAge, float postUltAge, float cov) {
        if (cov <= 0.005F || postUltAge >= POST_ULT_TOTAL_TICKS) {
            return 0.0F;
        }
        float safeBorn = Math.max(0.0F, bornAge);
        float rampIn = Mth.clamp((safeBorn + 0.85F) / 5.5F, 0.0F, 1.0F);
        float smoothCov = cov * cov * (3.0F - 2.0F * cov);
        if (postUltAge <= POST_ULT_FADE_DELAY_TICKS) {
            return rampIn * smoothCov;
        }
        float d = Mth.clamp(
                (postUltAge - POST_ULT_FADE_DELAY_TICKS) / (POST_ULT_TOTAL_TICKS - POST_ULT_FADE_DELAY_TICKS),
                0.0F, 1.0F
        );
        float erode = Mth.clamp((cov - d * 0.72F) / Math.max(0.28F, 1.0F - d * 0.72F), 0.0F, 1.0F);
        float smoothErode = erode * erode * (3.0F - 2.0F * erode);
        float globalFade = (float) Math.pow(1.0F - d, 1.25);
        return rampIn * smoothErode * globalFade;
    }

    /** Cyrene-calibrated gentle blue-white shimmer + soft edge rim (zero blowout under Iris bloom!). */
    private static int computeBlueFlowGlowByte(float bornAge, float postUltAge, float cov) {
        float a = computeCornerAlpha(bornAge, postUltAge, cov);
        if (a <= 0.01F) {
            return 0;
        }
        float rim = (cov > 0.02F && cov < 0.45F) ? Mth.sin((cov / 0.45F) * Mth.PI) : 0.0F;
        float dissolveRim = 0.0F;
        if (postUltAge > POST_ULT_FADE_DELAY_TICKS) {
            dissolveRim = (a > 0.04F && a < 0.55F) ? Mth.sin((a / 0.55F) * Mth.PI) * 0.65F : 0.0F;
        }
        float glow = (0.24F * a) + (0.60F * Math.min(1.0F, rim + dissolveRim) * Math.min(1.0F, a * 1.4F));
        return Math.round(Mth.clamp(glow * 210.0F, 0.0F, 255.0F));
    }

    /** Strictly pure blue & white 3-stop flowing silk palette (sky azure -> soft ice blue -> pearl white). */
    private static int sampleBlueWhitePlantColor(float phase, boolean tinted, float rimHighlight, int alpha) {
        float t = phase - Mth.floor(phase);
        float s = t * 3.0F;
        int idx = Math.min(2, (int) s);
        float f = s - idx;

        float r0, g0, b0, r1, g1, b1;
        switch (idx) {
            case 0 -> { r0 = 78;  g0 = 174; b0 = 255; r1 = 168; g1 = 226; b1 = 255; } // Sky Azure -> Soft Ice Blue
            case 1 -> { r0 = 168; g0 = 226; b0 = 255; r1 = 248; g1 = 252; b1 = 255; } // Soft Ice Blue -> Pearl White
            default -> { r0 = 248; g0 = 252; b0 = 255; r1 = 78; g1 = 174; b1 = 255; } // Pearl White -> Sky Azure
        }

        float r = Mth.lerp(f, r0, r1);
        float g = Mth.lerp(f, g0, g1);
        float b = Mth.lerp(f, b0, b1);

        if (!tinted) {
            r = Mth.lerp(0.45F, r, 255.0F);
            g = Mth.lerp(0.45F, g, 255.0F);
            b = Mth.lerp(0.45F, b, 255.0F);
        }
        if (rimHighlight > 0.01F) {
            float boost = Math.min(0.72F, rimHighlight * 0.68F);
            r = Mth.lerp(boost, r, 250.0F);
            g = Mth.lerp(boost, g, 253.0F);
            b = Mth.lerp(boost, b, 255.0F);
        }

        int ri = Mth.clamp(Math.round(r), 0, 255);
        int gi = Mth.clamp(Math.round(g), 0, 255);
        int bi = Mth.clamp(Math.round(b), 0, 255);
        return (alpha << 24) | (ri << 16) | (gi << 8) | bi;
    }

    // =========================================================================
    // Spatial 8×8 Cell Streaming & Irregular Footprint Evaluation
    // =========================================================================
    private static int scanVisibleCellsIncremental(
            Level level, ArisUltimateClientTrails.ClientTrail trail, TrailRenderState state,
            Vec3 camPos, float activeRenderDist, int budget
    ) {
        int scanned = 0;
        float maxDistSq = (activeRenderDist + 16.0F) * (activeRenderDist + 16.0F);
        Set<Long> candidateKeys = new HashSet<>(64);

        // 1. Expanded player-centered collapse pool when firing within 18.5m of ground!
        List<ArisUltimateTrailPayload.Waypoint> pts = trail.waypoints;
        boolean includeFeetPool = pts.isEmpty() || (pts.get(0).y() - trail.feetOrigin.y <= 18.5);
        if (includeFeetPool) {
            addCellsInRect(
                    candidateKeys,
                    trail.feetOrigin.x - 27.0, trail.feetOrigin.x + 27.0,
                    trail.feetOrigin.z - 27.0, trail.feetOrigin.z + 27.0,
                    camPos, maxDistSq
            );
        }

        // 2. Include cells along ALL historical turret-swept ground scars within renderDist!
        List<ArisUltimateTrailPayload.GroundScar> scars = trail.scars;
        for (int i = 0, n = scars.size(); i < n; i++) {
            var sc = scars.get(i);
            double minX = Math.min(sc.x0(), sc.x1()) - 22.0;
            double maxX = Math.max(sc.x0(), sc.x1()) + 22.0;
            double minZ = Math.min(sc.z0(), sc.z1()) - 22.0;
            double maxZ = Math.max(sc.z0(), sc.z1()) + 22.0;
            if (!rectWithinDistSq(minX, maxX, minZ, maxZ, camPos.x, camPos.z, maxDistSq)) {
                continue;
            }
            addCellsAlongSegment(candidateKeys, sc.x0(), sc.z0(), sc.x1(), sc.z1(), 22.0, camPos, maxDistSq);
        }

        // 3. Include cells along EVERY live near-ground segment — INCLUDING straight level/slight-upward beams
        //    that never physically touched the ground but skim close over the terrain (<= 18m)!
        for (int i = 0; i < pts.size() - 1; i++) {
            var a = pts.get(i);
            var b = pts.get(i + 1);
            boolean segNear = a.nearGround() && b.nearGround();
            if (!segNear) {
                double dx = b.x() - a.x(), dz = b.z() - a.z();
                segNear = (a.nearGround() || b.nearGround()) && (dx * dx + dz * dz <= 64.0);
            }
            if (!segNear) {
                continue;
            }
            double minX = Math.min(a.x(), b.x()) - 22.0;
            double maxX = Math.max(a.x(), b.x()) + 22.0;
            double minZ = Math.min(a.z(), b.z()) - 22.0;
            double maxZ = Math.max(a.z(), b.z()) + 22.0;
            if (!rectWithinDistSq(minX, maxX, minZ, maxZ, camPos.x, camPos.z, maxDistSq)) {
                continue;
            }
            addCellsAlongSegment(candidateKeys, a.x(), a.z(), b.x(), b.z(), 22.0, camPos, maxDistSq);
        }

        if (candidateKeys.isEmpty()) {
            return 0;
        }

        // Sort candidate cells strictly nearest-to-player-feet FIRST so the entire 360° tactical circle
        // and nearby beam corridor ALWAYS scan & refresh symmetrically before distant 100-192m cells!
        // (Eliminates unordered HashSet half-plane holes & Pass-0-starving-Pass-1 during turret sweeps!)
        double originX = trail.feetOrigin.x;
        double originZ = trail.feetOrigin.z;
        List<Long> orderedKeys = new ArrayList<>(candidateKeys.size());
        for (Long key : candidateKeys) {
            if (state.emptyCells.contains(key)) {
                continue;
            }
            GroundCell existing = state.cells.get(key);
            if (existing != null && existing.builtVersion == trail.version) {
                continue;
            }
            orderedKeys.add(key);
        }
        if (orderedKeys.isEmpty()) {
            return 0;
        }
        orderedKeys.sort((k1, k2) -> {
            int cx1 = (int) (k1 >> 32), cz1 = (int) (long) k1;
            int cx2 = (int) (k2 >> 32), cz2 = (int) (long) k2;
            double dx1 = (cx1 * CELL_SIZE + 4.0) - originX;
            double dz1 = (cz1 * CELL_SIZE + 4.0) - originZ;
            double dx2 = (cx2 * CELL_SIZE + 4.0) - originX;
            double dz2 = (cz2 * CELL_SIZE + 4.0) - originZ;
            return Double.compare(dx1 * dx1 + dz1 * dz1, dx2 * dx2 + dz2 * dz2);
        });

        BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
        RandomSource rand = RandomSource.create(97L);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
        FootprintSample sample = new FootprintSample();

        for (int i = 0, n = orderedKeys.size(); i < n && scanned < budget; i++) {
            Long key = orderedKeys.get(i);
            int cellX = (int) (key >> 32);
            int cellZ = (int) (long) key;
            int worldX0 = cellX * CELL_SIZE;
            int worldZ0 = cellZ * CELL_SIZE;
            if (!level.hasChunk((worldX0 + 4) >> 4, (worldZ0 + 4) >> 4)) {
                continue;
            }

            GroundCell built = scanSingleCell(
                    level, dispatcher, rand, trail, cellX, cellZ, cursor, above, sample
            );
            if (built != null) {
                state.cells.put(key, built);
            } else {
                state.emptyCells.add(key);
            }
            scanned++;
        }
        return scanned;
    }

    private static void collectVisibleAndEvictCells(
            TrailRenderState state, Vec3 camPos, Frustum frustum,
            float activeRenderDist, float nowF, List<GroundCell> outVisible
    ) {
        double renderDistSq = (activeRenderDist + 8.0) * (activeRenderDist + 8.0);
        double evictDistSq = (activeRenderDist + 64.0) * (activeRenderDist + 64.0);
        double nearAlwaysRenderSq = 76.0 * 76.0; // Never let fast sphere-frustum mods (e.g. GPUBooster) false-cull nearby cells!

        Iterator<Map.Entry<Long, GroundCell>> it = state.cells.entrySet().iterator();
        while (it.hasNext()) {
            GroundCell cell = it.next().getValue();
            if ((nowF - cell.ultEndTick) >= POST_ULT_TOTAL_TICKS) {
                it.remove();
                continue;
            }
            double cx = cell.cellX * CELL_SIZE + 4.0;
            double cz = cell.cellZ * CELL_SIZE + 4.0;
            double dx = cx - camPos.x;
            double dz = cz - camPos.z;
            double dSq = dx * dx + dz * dz;
            if (dSq > evictDistSq) {
                it.remove();
                continue;
            }
            if (dSq > renderDistSq) {
                continue;
            }
            if (dSq > nearAlwaysRenderSq && frustum != null && !frustum.isVisible(cell.worldAabb)) {
                continue;
            }
            outVisible.add(cell);
        }
    }

    private static void addCellsInRect(
            Set<Long> out, double minX, double maxX, double minZ, double maxZ, Vec3 camPos, float maxDistSq
    ) {
        int cMinX = Math.floorDiv(Mth.floor(minX), CELL_SIZE);
        int cMaxX = Math.floorDiv(Mth.floor(maxX), CELL_SIZE);
        int cMinZ = Math.floorDiv(Mth.floor(minZ), CELL_SIZE);
        int cMaxZ = Math.floorDiv(Mth.floor(maxZ), CELL_SIZE);
        for (int cx = cMinX; cx <= cMaxX; cx++) {
            double centerX = cx * CELL_SIZE + 4.0;
            double dx = centerX - camPos.x;
            for (int cz = cMinZ; cz <= cMaxZ; cz++) {
                double centerZ = cz * CELL_SIZE + 4.0;
                double dz = centerZ - camPos.z;
                if (dx * dx + dz * dz <= maxDistSq) {
                    out.add(packCellKey(cx, cz));
                }
            }
        }
    }

    private static void addCellsAlongSegment(
            Set<Long> out, double ax, double az, double bx, double bz,
            double pad, Vec3 camPos, float maxDistSq
    ) {
        double dx = bx - ax, dz = bz - az;
        double len = Math.sqrt(dx * dx + dz * dz);
        int steps = Math.max(1, (int) Math.ceil(len / 12.0));
        for (int s = 0; s <= steps; s++) {
            double t = s / (double) steps;
            double px = ax + dx * t;
            double pz = az + dz * t;
            double cdx = px - camPos.x;
            double cdz = pz - camPos.z;
            if (cdx * cdx + cdz * cdz > maxDistSq + pad * pad * 4.0) {
                continue;
            }
            addCellsInRect(out, px - pad, px + pad, pz - pad, pz + pad, camPos, maxDistSq);
        }
    }

    private static boolean rectWithinDistSq(
            double minX, double maxX, double minZ, double maxZ, double px, double pz, double maxDistSq
    ) {
        double cx = Mth.clamp(px, minX, maxX);
        double cz = Mth.clamp(pz, minZ, maxZ);
        double dx = cx - px;
        double dz = cz - pz;
        return dx * dx + dz * dz <= maxDistSq;
    }

    private static long packCellKey(int cellX, int cellZ) {
        return (((long) cellX) << 32) | (cellZ & 0xFFFFFFFFL);
    }

    /**
     * Smooth height proximity attenuation for straight/airborne beams passing close over terrain:
     * - 0 .. 10.5 blocks above ground: 100% full flowing-ground width & intensity!
     * - 10.5 .. 18.5 blocks above ground: silky organic taper to 0 so rising beams fade naturally off terrain!
     */
    private static float computeBeamHeightFactor(float beamY, float knownSurfY) {
        if (Float.isNaN(knownSurfY)) {
            return 1.0F;
        }
        float alt = beamY - knownSurfY;
        if (alt >= 18.5F || alt < -5.5F) {
            return 0.0F;
        }
        if (alt <= 10.5F) {
            return 1.0F;
        }
        float u = Mth.clamp(1.0F - (alt - 10.5F) / 8.0F, 0.0F, 1.0F);
        return u * u * (3.0F - 2.0F * u);
    }

    /**
     * Evaluates our organic irregular blue plasma footprint at world XZ (continuous across cells, zero grid seams!):
     * - Player feet pool: irregular jagged circular plasma pool whenever firing near ground (including upward sky shots).
     * - Beam corridor (scars + live waypoints): lights up terrain beneath EVERY ground-refracted OR straight low-skimming
     *   beam passing within 18.5 blocks of the surface, with smooth altitude taper as a rising beam climbs away!
     */
    private static void evaluateFootprint(
            ArisUltimateClientTrails.ClientTrail trail, double wx, double wz, float knownSurfY, FootprintSample out
    ) {
        out.coverage = 0.0F;
        out.bornTick = trail.createdTick;
        out.refY = (float) trail.feetOrigin.y;

        double dfx = wx - trail.feetOrigin.x;
        double dfz = wz - trail.feetOrigin.z;
        float radialFromPlayer = (float) Math.sqrt(dfx * dfx + dfz * dfz);

        float noise = sampleIrregularNoise((float) wx, (float) wz);
        List<ArisUltimateTrailPayload.Waypoint> pts = trail.waypoints;
        boolean includeFeetPool = pts.isEmpty() || (pts.get(0).y() - trail.feetOrigin.y <= 18.5);

        // 1. Irregular organic player-centered blue-white flowing pool
        if (includeFeetPool) {
            float angle = (float) Math.atan2(dfz, dfx);
            float angularLobing = Mth.sin(angle * 3.0F + 0.7F) * 2.6F
                    + Mth.cos(angle * 5.0F - 1.2F) * 1.85F
                    + Mth.sin(angle * 7.0F + 2.1F) * 1.05F;
            float feetBaseR = trail.skyShot ? 19.0F : 17.5F;
            float feetRadius = feetBaseR + angularLobing + noise * 4.6F;
            if (radialFromPlayer < feetRadius) {
                float cov = Mth.clamp((feetRadius - radialFromPlayer) / 4.6F, 0.0F, 1.0F);
                if (cov > out.coverage) {
                    out.coverage = cov;
                    out.bornTick = trail.createdTick;
                    out.refY = (float) trail.feetOrigin.y;
                }
            }
        }

        // 2. Historical turret-swept ground scars (includes swept straight near-ground strokes!)
        double bestRefDistSq = Double.POSITIVE_INFINITY;
        List<ArisUltimateTrailPayload.GroundScar> scars = trail.scars;
        for (int i = 0, n = scars.size(); i < n; i++) {
            var sc = scars.get(i);
            double minX = Math.min(sc.x0(), sc.x1()) - 25.0;
            double maxX = Math.max(sc.x0(), sc.x1()) + 25.0;
            if (wx < minX || wx > maxX) continue;
            double minZ = Math.min(sc.z0(), sc.z1()) - 25.0;
            double maxZ = Math.max(sc.z0(), sc.z1()) + 25.0;
            if (wz < minZ || wz > maxZ) continue;

            double abx = sc.x1() - sc.x0();
            double abz = sc.z1() - sc.z0();
            double lenSq = abx * abx + abz * abz;
            double t = lenSq > 1.0E-5 ? Mth.clamp(((wx - sc.x0()) * abx + (wz - sc.z0()) * abz) / lenSq, 0.0, 1.0) : 0.0;
            double projX = sc.x0() + abx * t;
            double projZ = sc.z0() + abz * t;
            double perpDistSq = (wx - projX) * (wx - projX) + (wz - projZ) * (wz - projZ);
            float segBeamY = (float) Mth.lerp(t, sc.y0(), sc.y1());
            float segRefY = segBeamY - 1.6F;
            if (out.coverage <= 0.005F && perpDistSq < bestRefDistSq) {
                bestRefDistSq = perpDistSq;
                out.refY = segRefY;
            }
            float hFactor = computeBeamHeightFactor(segBeamY, knownSurfY);
            if (hFactor <= 0.01F) continue;
            float perpDist = (float) Math.sqrt(perpDistSq);
            float halfWidth = (12.8F + noise * 5.6F) * (0.48F + 0.52F * hFactor);
            if (perpDist < halfWidth) {
                float cov = Mth.clamp((halfWidth - perpDist) / 4.6F, 0.0F, 1.0F) * hFactor;
                if (cov > out.coverage) {
                    out.coverage = cov;
                    out.bornTick = sc.bornTick();
                    out.refY = segRefY;
                }
            }
        }

        // 3. Organic irregular flowing-light corridor along near-ground laser path
        for (int i = 0; i < pts.size() - 1; i++) {
            var a = pts.get(i);
            var b = pts.get(i + 1);
            boolean segNear = a.nearGround() && b.nearGround();
            if (!segNear) {
                double sdx = b.x() - a.x(), sdz = b.z() - a.z();
                segNear = (a.nearGround() || b.nearGround()) && (sdx * sdx + sdz * sdz <= 64.0);
            }
            if (!segNear) {
                continue;
            }
            double minX = Math.min(a.x(), b.x()) - 25.0;
            double maxX = Math.max(a.x(), b.x()) + 25.0;
            if (wx < minX || wx > maxX) continue;
            double minZ = Math.min(a.z(), b.z()) - 25.0;
            double maxZ = Math.max(a.z(), b.z()) + 25.0;
            if (wz < minZ || wz > maxZ) continue;

            double abx = b.x() - a.x();
            double abz = b.z() - a.z();
            double lenSq = abx * abx + abz * abz;
            double t = lenSq > 1.0E-5 ? Mth.clamp(((wx - a.x()) * abx + (wz - a.z()) * abz) / lenSq, 0.0, 1.0) : 0.0;
            double projX = a.x() + abx * t;
            double projZ = a.z() + abz * t;
            double perpDistSq = (wx - projX) * (wx - projX) + (wz - projZ) * (wz - projZ);
            float segBeamY = (float) Mth.lerp(t, a.y(), b.y());
            float segRefY = segBeamY - 1.6F;
            if (out.coverage <= 0.005F && perpDistSq < bestRefDistSq) {
                bestRefDistSq = perpDistSq;
                out.refY = segRefY;
            }
            float hFactor = computeBeamHeightFactor(segBeamY, knownSurfY);
            if (hFactor <= 0.01F) continue;
            float perpDist = (float) Math.sqrt(perpDistSq);

            float halfWidth = (13.2F + noise * 5.8F) * (0.48F + 0.52F * hFactor);
            if ((a.y() - b.y() > 1.2F && b.nearGround() && t > 0.65)
                    || (i == pts.size() - 2 && trail.finished && t > 0.78)) {
                halfWidth += 4.2F * hFactor;
            }
            if (perpDist < halfWidth) {
                float cov = Mth.clamp((halfWidth - perpDist) / 4.6F, 0.0F, 1.0F) * hFactor;
                if (cov > out.coverage) {
                    out.coverage = cov;
                    out.bornTick = Math.round(Mth.lerp(t, a.reachedTick(), b.reachedTick()));
                    out.refY = segRefY;
                }
            }
        }
    }

    /** Multi-octave continuous organic noise in ~[-1.0 .. +1.0] for jagged, non-geometric flowing edges. */
    private static float sampleIrregularNoise(float wx, float wz) {
        float n1 = Mth.sin(wx * 0.17F + wz * 0.11F) * Mth.cos(wx * 0.09F - wz * 0.21F);
        float n2 = Mth.sin(wx * 0.37F - wz * 0.29F + 1.4F) * 0.52F;
        float n3 = Mth.cos(wx * 0.075F + wz * 0.135F - 0.8F) * 0.48F;
        float n4 = Mth.sin(wx * 0.63F + wz * 0.51F + 2.6F) * 0.22F;
        return Mth.clamp((n1 + n2 + n3 + n4) * 0.62F, -1.0F, 1.0F);
    }

    private static GroundCell scanSingleCell(
            Level level, BlockRenderDispatcher dispatcher, RandomSource rand,
            ArisUltimateClientTrails.ClientTrail trail, int cellX, int cellZ,
            BlockPos.MutableBlockPos cursor, BlockPos.MutableBlockPos above, FootprintSample sample
    ) {
        int baseX = cellX * CELL_SIZE;
        int baseZ = cellZ * CELL_SIZE;

        // 1-block padded height & coverage grid for seamless step side walls & 4×4 greedy merging!
        float[][] topY = new float[CELL_SIZE + 2][CELL_SIZE + 2];
        float[][] covGrid = new float[CELL_SIZE][CELL_SIZE];
        long[][] bornGrid = new long[CELL_SIZE][CELL_SIZE];
        int[][] groundBlockY = new int[CELL_SIZE][CELL_SIZE];

        boolean anyCovered = false;
        long maxBorn = trail.createdTick;

        for (int gx = -1; gx <= CELL_SIZE; gx++) {
            int bx = baseX + gx;
            for (int gz = -1; gz <= CELL_SIZE; gz++) {
                int bz = baseZ + gz;
                topY[gx + 1][gz + 1] = Float.NaN;
                boolean inside = (gx >= 0 && gx < CELL_SIZE && gz >= 0 && gz < CELL_SIZE);
                if (inside) {
                    covGrid[gx][gz] = 0.0F;
                    bornGrid[gx][gz] = trail.createdTick;
                    groundBlockY[gx][gz] = Integer.MIN_VALUE;
                }

                evaluateFootprint(trail, bx + 0.5, bz + 0.5, Float.NaN, sample);
                if (inside && sample.coverage <= 0.005F) {
                    continue;
                }

                float surfY = ArisTerrainSurface.sampleSurfaceAround(
                        level, bx, bz, Mth.floor(sample.refY), 16, 24, cursor, above
                );
                if (!Float.isNaN(surfY)) {
                    topY[gx + 1][gz + 1] = surfY;
                    if (inside) {
                        // Re-evaluate with exact terrain height for silky height-based attenuation on straight skimming beams!
                        evaluateFootprint(trail, bx + 0.5, bz + 0.5, surfY, sample);
                        covGrid[gx][gz] = sample.coverage;
                        bornGrid[gx][gz] = sample.bornTick;
                        if (sample.bornTick > maxBorn) maxBorn = sample.bornTick;
                        if (sample.coverage > 0.005F) {
                            groundBlockY[gx][gz] = Mth.floor(surfY - 0.02F);
                            anyCovered = true;
                        }
                    }
                }
            }
        }

        if (!anyCovered) {
            return null;
        }

        List<GroundQuad> groundQuads = new ArrayList<>(24);
        List<PlantQuad> plantQuads = new ArrayList<>(24);
        boolean[][] visited = new boolean[CELL_SIZE][CELL_SIZE];

        double minWX = Double.POSITIVE_INFINITY, minWY = Double.POSITIVE_INFINITY, minWZ = Double.POSITIVE_INFINITY;
        double maxWX = Double.NEGATIVE_INFINITY, maxWY = Double.NEGATIVE_INFINITY, maxWZ = Double.NEGATIVE_INFINITY;

        // 1. Greedy 4×4 Coplanar Top Quad Merging
        for (int lx = 0; lx < CELL_SIZE; lx++) {
            for (int lz = 0; lz < CELL_SIZE; lz++) {
                if (visited[lx][lz] || covGrid[lx][lz] <= 0.005F) continue;
                float yTop = topY[lx + 1][lz + 1];
                if (Float.isNaN(yTop)) continue;
                long born = bornGrid[lx][lz];

                int spanX = 1;
                while (spanX < MAX_MERGE_SPAN && lx + spanX < CELL_SIZE && !visited[lx + spanX][lz]) {
                    if (covGrid[lx + spanX][lz] <= 0.005F) break;
                    float ny = topY[lx + spanX + 1][lz + 1];
                    if (Float.isNaN(ny) || Math.abs(ny - yTop) > 0.004F) break;
                    if (Math.abs(bornGrid[lx + spanX][lz] - born) > 12L) break;
                    spanX++;
                }

                int spanZ = 1;
                outerZ:
                while (spanZ < MAX_MERGE_SPAN && lz + spanZ < CELL_SIZE) {
                    for (int kx = 0; kx < spanX; kx++) {
                        if (visited[lx + kx][lz + spanZ] || covGrid[lx + kx][lz + spanZ] <= 0.005F) break outerZ;
                        float ny = topY[lx + kx + 1][lz + spanZ + 1];
                        if (Float.isNaN(ny) || Math.abs(ny - yTop) > 0.004F) break outerZ;
                        if (Math.abs(bornGrid[lx + kx][lz + spanZ] - born) > 12L) break outerZ;
                    }
                    spanZ++;
                }

                for (int kx = 0; kx < spanX; kx++) {
                    for (int kz = 0; kz < spanZ; kz++) {
                        visited[lx + kx][lz + kz] = true;
                    }
                }

                double x0 = baseX + lx;
                double z0 = baseZ + lz;
                double x1 = x0 + spanX;
                double z1 = z0 + spanZ;
                double yFace = yTop + 0.017;

                float u0 = Math.floorMod(baseX + lx, TILE_BLOCKS) * TILE_SCALE;
                float u1 = u0 + spanX * TILE_SCALE;
                float v0 = Math.floorMod(baseZ + lz, TILE_BLOCKS) * TILE_SCALE;
                float v1 = v0 + spanZ * TILE_SCALE;

                evaluateFootprint(trail, x0, z0, yTop, sample); float c0 = sample.coverage;
                evaluateFootprint(trail, x0, z1, yTop, sample); float c1 = sample.coverage;
                evaluateFootprint(trail, x1, z1, yTop, sample); float c2 = sample.coverage;
                evaluateFootprint(trail, x1, z0, yTop, sample); float c3 = sample.coverage;

                groundQuads.add(new GroundQuad(
                        x0, yFace, z0,
                        x0, yFace, z1,
                        x1, yFace, z1,
                        x1, yFace, z0,
                        u0, v0, u1, v1,
                        c0, c1, c2, c3,
                        born, 0.0F, 1.0F, 0.0F
                ));

                minWX = Math.min(minWX, x0); maxWX = Math.max(maxWX, x1);
                minWZ = Math.min(minWZ, z0); maxWZ = Math.max(maxWZ, z1);
                minWY = Math.min(minWY, yTop - 3.2); maxWY = Math.max(maxWY, yTop + 0.35);
            }
        }

        // 2. Exposed Vertical Step Side Walls + 3. Ground Plant Silhouettes (skipping tree canopies!)
        for (int lx = 0; lx < CELL_SIZE; lx++) {
            int bx = baseX + lx;
            for (int lz = 0; lz < CELL_SIZE; lz++) {
                float cov = covGrid[lx][lz];
                if (cov <= 0.005F) continue;
                int bz = baseZ + lz;
                float yTop = topY[lx + 1][lz + 1];
                long born = bornGrid[lx][lz];

                if (!Float.isNaN(yTop)) {
                    double x0 = bx, z0 = bz, x1 = bx + 1.0, z1 = bz + 1.0;
                    float u0 = Math.floorMod(bx, TILE_BLOCKS) * TILE_SCALE;
                    float v0 = Math.floorMod(bz, TILE_BLOCKS) * TILE_SCALE;

                    addSideStepIfLower(groundQuads, topY, lx + 1, lz + 1, lx + 2, lz + 1, yTop,
                            x1 + 0.015, z1, x1 + 0.015, z0, u0, v0, cov, born, 1.0F, 0.0F);
                    addSideStepIfLower(groundQuads, topY, lx + 1, lz + 1, lx, lz + 1, yTop,
                            x0 - 0.015, z0, x0 - 0.015, z1, u0, v0, cov, born, -1.0F, 0.0F);
                    addSideStepIfLower(groundQuads, topY, lx + 1, lz + 1, lx + 1, lz + 2, yTop,
                            x0, z1 + 0.015, x1, z1 + 0.015, u0, v0, cov, born, 0.0F, 1.0F);
                    addSideStepIfLower(groundQuads, topY, lx + 1, lz + 1, lx + 1, lz, yTop,
                            x1, z0 - 0.015, x0, z0 - 0.015, u0, v0, cov, born, 0.0F, -1.0F);
                }

                // Ground plants directly above ground block (grass, flowers, crops, bushes, petals — NOT leaves!)
                int gY = groundBlockY[lx][lz];
                if (gY != Integer.MIN_VALUE && plantQuads.size() < MAX_PLANT_QUADS_PER_CELL) {
                    for (int dy = 1; dy <= 2; dy++) {
                        int py = gY + dy;
                        if (py >= level.getMaxBuildHeight() - 1) break;
                        cursor.set(bx, py, bz);
                        BlockState st = level.getBlockState(cursor);
                        if (st.isAir() || !st.getFluidState().isEmpty() || st.is(BlockTags.LEAVES)) continue;
                        if (!ArisTerrainSurface.isFoliageOrPlant(st)) break;

                        int before = plantQuads.size();
                        extractGroundPlantQuads(level, dispatcher, rand, cursor, st, cov, born, plantQuads);
                        if (plantQuads.size() > before) {
                            minWX = Math.min(minWX, bx - 0.2); maxWX = Math.max(maxWX, bx + 1.2);
                            minWZ = Math.min(minWZ, bz - 0.2); maxWZ = Math.max(maxWZ, bz + 1.2);
                            minWY = Math.min(minWY, py - 0.1); maxWY = Math.max(maxWY, py + 1.2);
                        }
                        if (plantQuads.size() >= MAX_PLANT_QUADS_PER_CELL) break;
                    }
                }
            }
        }

        if (groundQuads.isEmpty() && plantQuads.isEmpty()) {
            return null;
        }
        AABB worldAabb = new AABB(minWX - 0.5, minWY, minWZ - 0.5, maxWX + 0.5, maxWY + 0.5, maxWZ + 0.5);
        return new GroundCell(cellX, cellZ, trail.version, maxBorn, trail.blastEndTick, worldAabb, groundQuads, plantQuads);
    }

    // =========================================================================
    // PART 3: Hyper-Beam Textured Plasma Mantle & Flaring Blast Curtains
    // =========================================================================

    /**
     * Pass 5 (ADDITIVE_TEXTURED BEAM_PLASMA): Dual counter-scrolling high-velocity plasma turbulence mantle
     * wrapping every hyper-beam segment so the laser roars with living energy filaments (Video 2 5.2s/6.8s!)
     */
    private static void renderScrollingBeamPlasmaMantle(
            Matrix4f pm, VertexConsumer vc, List<BeamRenderSeg> segs, float timeSec
    ) {
        int fullLight = LightTexture.FULL_BRIGHT;
        for (int s = 0, sn = segs.size(); s < sn; s++) {
            BeamRenderSeg seg = segs.get(s);
            float vScroll1 = -timeSec * 5.8F;
            float vScroll2 = -timeSec * 3.4F;
            float vTile = Math.max(1.0F, seg.len / 14.0F);
            float rIn = seg.rMid * 0.78F;
            float rOut = seg.rOuter * 0.84F;
            float rMuzIn = seg.isFirst ? (seg.fpOwner ? 0.14F : 0.34F) : rIn;
            float rMuzOut = seg.isFirst ? (seg.fpOwner ? 0.24F : 0.56F) : rOut;

            int c1 = Math.round((seg.fpOwner ? 155.0F : 225.0F) * seg.env);
            int c2 = Math.round((seg.fpOwner ? 95.0F : 155.0F) * seg.env);
            int argb1 = (c1 << 24) | (c1 << 16) | (c1 << 8) | c1;
            int argb2 = (c2 << 24) | (Math.round(c2 * 0.85F) << 16) | (Math.round(c2 * 0.72F) << 8) | c2;

            drawTexturedBeamTube(pm, vc, seg, rMuzIn, rIn, vScroll1, vTile, 0.0F, argb1, fullLight);
            drawTexturedBeamTube(pm, vc, seg, rMuzOut, rOut, vScroll2, vTile * 0.65F, timeSec * 0.45F, argb2, fullLight);
        }
    }

    private static void drawTexturedBeamTube(
            Matrix4f pm, VertexConsumer vc, BeamRenderSeg seg,
            float rMuz, float rFull, float vScroll, float vTile, float uOff, int argb, int fullLight
    ) {
        if (((argb >>> 24) & 0xFF) <= 5) return;
        if (seg.isFirst && seg.len > seg.flareDist + 0.2F) {
            float mid = seg.flareDist * 0.45F;
            float rMid = Mth.lerp(0.50F, rMuz, rFull);
            float vMid = vScroll + vTile * (mid / seg.len);
            float vFlare = vScroll + vTile * (seg.flareDist / seg.len);
            emitTexturedCyl(pm, vc, seg, 0.0F, mid, rMuz, rMid, vScroll, vMid, uOff, argb, fullLight);
            emitTexturedCyl(pm, vc, seg, mid, seg.flareDist, rMid, rFull, vMid, vFlare, uOff, argb, fullLight);
            emitTexturedCyl(pm, vc, seg, seg.flareDist, seg.len, rFull, rFull, vFlare, vScroll + vTile, uOff, argb, fullLight);
        } else {
            emitTexturedCyl(pm, vc, seg, 0.0F, seg.len, rMuz, rFull, vScroll, vScroll + vTile, uOff, argb, fullLight);
        }
    }

    private static void emitTexturedCyl(
            Matrix4f pm, VertexConsumer vc, BeamRenderSeg seg,
            float d0, float d1, float r0, float r1, float v0, float v1, float uOff, int argb, int fullLight
    ) {
        if (d1 <= d0 + 1.0E-4F) return;
        float m00 = pm.m00(), m01 = pm.m10(), m02 = pm.m20(), m03 = pm.m30();
        float m10 = pm.m01(), m11 = pm.m11(), m12 = pm.m21(), m13 = pm.m31();
        float m20 = pm.m02(), m21 = pm.m12(), m22 = pm.m22(), m23 = pm.m32();

        float ax = seg.sx + seg.dir.x * d0, ay = seg.sy + seg.dir.y * d0, az = seg.sz + seg.dir.z * d0;
        float bx = seg.sx + seg.dir.x * d1, by = seg.sy + seg.dir.y * d1, bz = seg.sz + seg.dir.z * d1;
        int segs = 12;
        for (int i = 0; i < segs; i++) {
            float u0 = uOff + (i / (float) segs) * 2.0F;
            float u1 = uOff + ((i + 1) / (float) segs) * 2.0F;
            float a0 = (float) (Math.PI * 2.0 * i / segs);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / segs);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

            float nx0 = seg.side.x * c0 + seg.up.x * s0, ny0 = seg.side.y * c0 + seg.up.y * s0, nz0 = seg.side.z * c0 + seg.up.z * s0;
            float nx1 = seg.side.x * c1 + seg.up.x * s1, ny1 = seg.side.y * c1 + seg.up.y * s1, nz1 = seg.side.z * c1 + seg.up.z * s1;

            float p0x = ax + nx0 * r0, p0y = ay + ny0 * r0, p0z = az + nz0 * r0;
            float p1x = ax + nx1 * r0, p1y = ay + ny1 * r0, p1z = az + nz1 * r0;
            float p2x = bx + nx1 * r1, p2y = by + ny1 * r1, p2z = bz + nz1 * r1;
            float p3x = bx + nx0 * r1, p3y = by + ny0 * r1, p3z = bz + nz0 * r1;

            vc.vertex(m00 * p0x + m01 * p0y + m02 * p0z + m03, m10 * p0x + m11 * p0y + m12 * p0z + m13, m20 * p0x + m21 * p0y + m22 * p0z + m23).color(argb).uv(u0, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(nx0, ny0, nz0).endVertex();
            vc.vertex(m00 * p1x + m01 * p1y + m02 * p1z + m03, m10 * p1x + m11 * p1y + m12 * p1z + m13, m20 * p1x + m21 * p1y + m22 * p1z + m23).color(argb).uv(u1, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(nx1, ny1, nz1).endVertex();
            vc.vertex(m00 * p2x + m01 * p2y + m02 * p2z + m03, m10 * p2x + m11 * p2y + m12 * p2z + m13, m20 * p2x + m21 * p2y + m22 * p2z + m23).color(argb).uv(u1, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(nx1, ny1, nz1).endVertex();
            vc.vertex(m00 * p3x + m01 * p3y + m02 * p3z + m03, m10 * p3x + m11 * p3y + m12 * p3z + m13, m20 * p3x + m21 * p3y + m22 * p3z + m23).color(argb).uv(u0, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(nx0, ny0, nz0).endVertex();
        }
    }

    /**
     * Pass 6A (ADDITIVE_TEXTURED BLAST_CURTAIN): Violent flaring plasma shock-wave curtains erupting around
     * the muzzle bloom, ground-refraction epicenters, & impact cliffs (Video 2 5.2s flame-wave collar!).
     */
    private static boolean renderBeamBlastCurtains(
            Matrix4f pm, VertexConsumer vc, List<BeamRenderSeg> segs, float timeSec
    ) {
        int fullLight = LightTexture.FULL_BRIGHT;
        boolean drew = false;
        Vector3f worldX = new Vector3f(1, 0, 0);
        Vector3f worldY = new Vector3f(0, 1, 0);
        Vector3f worldZ = new Vector3f(0, 0, 1);

        for (int s = 0, sn = segs.size(); s < sn; s++) {
            BeamRenderSeg seg = segs.get(s);
            int bA = Math.round((seg.fpOwner ? 140.0F : 225.0F) * seg.env);
            if (bA <= 6) continue;
            int argb = (bA << 24) | (bA << 16) | (bA << 8) | bA;

            // Flaring shock-plume collar around muzzle bloom!
            if (seg.isFirst && seg.len > 4.0F) {
                float dBase = Math.min(seg.len * 0.45F, seg.fpOwner ? 6.5F : 3.6F);
                float collarLen = seg.fpOwner ? 7.5F : 11.5F;
                emitTexturedCone(pm, vc,
                        seg.sx + seg.dir.x * dBase, seg.sy + seg.dir.y * dBase, seg.sz + seg.dir.z * dBase,
                        seg.dir, seg.side, seg.up,
                        collarLen, seg.rMid * 0.72F, seg.rOuter * 1.48F, timeSec * 1.4F, argb, fullLight);
                drew = true;
            }
            // Violent outward-ripping vertical flame-wave crown at ground-refraction point!
            if (seg.isGroundRefract) {
                emitTexturedCone(pm, vc, seg.sx, seg.sy - 1.35F, seg.sz,
                        worldY, worldX, worldZ,
                        16.0F, seg.rMid * 1.05F, seg.rOuter * 2.25F, -timeSec * 1.1F, argb, fullLight);
                drew = true;
            }
            // Roaring impact plume crown at mountain/tree hit!
            if (seg.hitEnd) {
                float ex = seg.sx + seg.dir.x * seg.len;
                float ey = seg.sy + seg.dir.y * seg.len;
                float ez = seg.sz + seg.dir.z * seg.len;
                emitTexturedCone(pm, vc, ex, ey - 0.8F, ez,
                        worldY, worldX, worldZ,
                        18.0F, seg.rMid * 0.90F, seg.rOuter * 2.10F, timeSec * 1.25F, argb, fullLight);
                drew = true;
            }
        }
        return drew;
    }

    private static void emitTexturedCone(
            Matrix4f pm, VertexConsumer vc,
            float bx, float by, float bz, Vector3f axis, Vector3f uAxis, Vector3f vAxis,
            float height, float rBase, float rTop, float uScroll, int argb, int fullLight
    ) {
        float m00 = pm.m00(), m01 = pm.m10(), m02 = pm.m20(), m03 = pm.m30();
        float m10 = pm.m01(), m11 = pm.m11(), m12 = pm.m21(), m13 = pm.m31();
        float m20 = pm.m02(), m21 = pm.m12(), m22 = pm.m22(), m23 = pm.m32();

        float tx = bx + axis.x * height, ty = by + axis.y * height, tz = bz + axis.z * height;
        int segs = 16;
        for (int i = 0; i < segs; i++) {
            float u0 = uScroll + (i / (float) segs) * 2.0F;
            float u1 = uScroll + ((i + 1) / (float) segs) * 2.0F;
            float a0 = (float) (Math.PI * 2.0 * i / segs);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / segs);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

            float nx0 = uAxis.x * c0 + vAxis.x * s0, ny0 = uAxis.y * c0 + vAxis.y * s0, nz0 = uAxis.z * c0 + vAxis.z * s0;
            float nx1 = uAxis.x * c1 + vAxis.x * s1, ny1 = uAxis.y * c1 + vAxis.y * s1, nz1 = uAxis.z * c1 + vAxis.z * s1;

            float p0x = bx + nx0 * rBase, p0y = by + ny0 * rBase, p0z = bz + nz0 * rBase;
            float p1x = bx + nx1 * rBase, p1y = by + ny1 * rBase, p1z = bz + nz1 * rBase;
            float p2x = tx + nx1 * rTop,  p2y = ty + ny1 * rTop,  p2z = tz + nz1 * rTop;
            float p3x = tx + nx0 * rTop,  p3y = ty + ny0 * rTop,  p3z = tz + nz0 * rTop;

            // v=1.0 is hot base root, v=0.0 is wispy flame tongue tips!
            vc.vertex(m00 * p0x + m01 * p0y + m02 * p0z + m03, m10 * p0x + m11 * p0y + m12 * p0z + m13, m20 * p0x + m21 * p0y + m22 * p0z + m23).color(argb).uv(u0, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(nx0, ny0, nz0).endVertex();
            vc.vertex(m00 * p1x + m01 * p1y + m02 * p1z + m03, m10 * p1x + m11 * p1y + m12 * p1z + m13, m20 * p1x + m21 * p1y + m22 * p1z + m23).color(argb).uv(u1, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(nx1, ny1, nz1).endVertex();
            vc.vertex(m00 * p2x + m01 * p2y + m02 * p2z + m03, m10 * p2x + m11 * p2y + m12 * p2z + m13, m20 * p2x + m21 * p2y + m22 * p2z + m23).color(argb).uv(u1, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(nx1, ny1, nz1).endVertex();
            vc.vertex(m00 * p3x + m01 * p3y + m02 * p3z + m03, m10 * p3x + m11 * p3y + m12 * p3z + m13, m20 * p3x + m21 * p3y + m22 * p3z + m23).color(argb).uv(u0, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(fullLight).normal(nx0, ny0, nz0).endVertex();
        }
    }

    /** Direct PositionTexColor plasma mantle emitter for RenderGuiEvent.Pre post-collapse composite (zero Iris fog!). */
    private static void emitPostScrollingBeamPlasmaMantle(BufferBuilder bb, List<BeamRenderSeg> segs, float timeSec) {
        for (int s = 0, sn = segs.size(); s < sn; s++) {
            BeamRenderSeg seg = segs.get(s);
            float vScroll1 = -timeSec * 5.8F;
            float vScroll2 = -timeSec * 3.4F;
            float vTile = Math.max(1.0F, seg.len / 14.0F);
            float rIn = seg.rMid * 0.78F;
            float rOut = seg.rOuter * 0.84F;
            float rMuzIn = seg.isFirst ? (seg.fpOwner ? 0.14F : 0.34F) : rIn;
            float rMuzOut = seg.isFirst ? (seg.fpOwner ? 0.24F : 0.56F) : rOut;

            int c1 = Mth.clamp(Math.round((seg.fpOwner ? 155.0F : 230.0F) * seg.env), 0, 255);
            int c2 = Mth.clamp(Math.round((seg.fpOwner ? 95.0F : 165.0F) * seg.env), 0, 255);
            drawTexturedBeamTubePosTexCol(bb, seg, rMuzIn, rIn, vScroll1, vTile, 0.0F, c1, c1, c1);
            drawTexturedBeamTubePosTexCol(bb, seg, rMuzOut, rOut, vScroll2, vTile * 0.65F, timeSec * 0.45F,
                    Math.round(c2 * 0.85F), Math.round(c2 * 0.76F), c2);
        }
    }

    private static void drawTexturedBeamTubePosTexCol(
            BufferBuilder bb, BeamRenderSeg seg,
            float rMuz, float rFull, float vScroll, float vTile, float uOff, int r, int g, int b
    ) {
        if ((r | g | b) <= 5) return;
        if (seg.isFirst && seg.len > seg.flareDist + 0.2F) {
            float mid = seg.flareDist * 0.45F;
            float rMid = Mth.lerp(0.50F, rMuz, rFull);
            float vMid = vScroll + vTile * (mid / seg.len);
            float vFlare = vScroll + vTile * (seg.flareDist / seg.len);
            emitTexturedCylPosTexCol(bb, seg, 0.0F, mid, rMuz, rMid, vScroll, vMid, uOff, r, g, b);
            emitTexturedCylPosTexCol(bb, seg, mid, seg.flareDist, rMid, rFull, vMid, vFlare, uOff, r, g, b);
            emitTexturedCylPosTexCol(bb, seg, seg.flareDist, seg.len, rFull, rFull, vFlare, vScroll + vTile, uOff, r, g, b);
        } else {
            emitTexturedCylPosTexCol(bb, seg, 0.0F, seg.len, rMuz, rFull, vScroll, vScroll + vTile, uOff, r, g, b);
        }
    }

    private static void emitTexturedCylPosTexCol(
            BufferBuilder bb, BeamRenderSeg seg,
            float d0, float d1, float r0, float r1, float v0, float v1, float uOff, int r, int g, int b
    ) {
        if (d1 <= d0 + 1.0E-4F) return;
        float ax = seg.sx + seg.dir.x * d0, ay = seg.sy + seg.dir.y * d0, az = seg.sz + seg.dir.z * d0;
        float bx = seg.sx + seg.dir.x * d1, by = seg.sy + seg.dir.y * d1, bz = seg.sz + seg.dir.z * d1;
        int segs = 12;
        for (int i = 0; i < segs; i++) {
            float u0 = uOff + (i / (float) segs) * 2.0F;
            float u1 = uOff + ((i + 1) / (float) segs) * 2.0F;
            float a0 = (float) (Math.PI * 2.0 * i / segs);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / segs);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

            float nx0 = seg.side.x * c0 + seg.up.x * s0, ny0 = seg.side.y * c0 + seg.up.y * s0, nz0 = seg.side.z * c0 + seg.up.z * s0;
            float nx1 = seg.side.x * c1 + seg.up.x * s1, ny1 = seg.side.y * c1 + seg.up.y * s1, nz1 = seg.side.z * c1 + seg.up.z * s1;

            bb.vertex(ax + nx0 * r0, ay + ny0 * r0, az + nz0 * r0).uv(u0, v0).color(r, g, b, 255).endVertex();
            bb.vertex(ax + nx1 * r0, ay + ny1 * r0, az + nz1 * r0).uv(u1, v0).color(r, g, b, 255).endVertex();
            bb.vertex(bx + nx1 * r1, by + ny1 * r1, bz + nz1 * r1).uv(u1, v1).color(r, g, b, 255).endVertex();
            bb.vertex(bx + nx0 * r1, by + ny0 * r1, bz + nz0 * r1).uv(u0, v1).color(r, g, b, 255).endVertex();
        }
    }

    /** Direct PositionTexColor blast-curtain emitter for RenderGuiEvent.Pre post-collapse composite. */
    private static void emitPostBeamBlastCurtains(BufferBuilder bb, List<BeamRenderSeg> segs, float timeSec) {
        Vector3f worldX = new Vector3f(1, 0, 0);
        Vector3f worldY = new Vector3f(0, 1, 0);
        Vector3f worldZ = new Vector3f(0, 0, 1);

        for (int s = 0, sn = segs.size(); s < sn; s++) {
            BeamRenderSeg seg = segs.get(s);
            int bA = Mth.clamp(Math.round((seg.fpOwner ? 140.0F : 228.0F) * seg.env), 0, 255);
            if (bA <= 6) continue;

            if (seg.isFirst && seg.len > 4.0F) {
                float dBase = Math.min(seg.len * 0.45F, seg.fpOwner ? 6.5F : 3.6F);
                float collarLen = seg.fpOwner ? 7.5F : 11.5F;
                emitTexturedConePosTexCol(bb,
                        seg.sx + seg.dir.x * dBase, seg.sy + seg.dir.y * dBase, seg.sz + seg.dir.z * dBase,
                        seg.dir, seg.side, seg.up,
                        collarLen, seg.rMid * 0.72F, seg.rOuter * 1.48F, timeSec * 1.4F, bA);
            }
            if (seg.isGroundRefract) {
                emitTexturedConePosTexCol(bb, seg.sx, seg.sy - 1.35F, seg.sz,
                        worldY, worldX, worldZ,
                        16.0F, seg.rMid * 1.05F, seg.rOuter * 2.25F, -timeSec * 1.1F, bA);
            }
            if (seg.hitEnd) {
                float ex = seg.sx + seg.dir.x * seg.len;
                float ey = seg.sy + seg.dir.y * seg.len;
                float ez = seg.sz + seg.dir.z * seg.len;
                emitTexturedConePosTexCol(bb, ex, ey - 0.8F, ez,
                        worldY, worldX, worldZ,
                        18.0F, seg.rMid * 0.90F, seg.rOuter * 2.10F, timeSec * 1.25F, bA);
            }
        }
    }

    private static void emitTexturedConePosTexCol(
            BufferBuilder bb,
            float bx, float by, float bz, Vector3f axis, Vector3f uAxis, Vector3f vAxis,
            float height, float rBase, float rTop, float uScroll, int bA
    ) {
        float tx = bx + axis.x * height, ty = by + axis.y * height, tz = bz + axis.z * height;
        int segs = 16;
        for (int i = 0; i < segs; i++) {
            float u0 = uScroll + (i / (float) segs) * 2.0F;
            float u1 = uScroll + ((i + 1) / (float) segs) * 2.0F;
            float a0 = (float) (Math.PI * 2.0 * i / segs);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / segs);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

            float nx0 = uAxis.x * c0 + vAxis.x * s0, ny0 = uAxis.y * c0 + vAxis.y * s0, nz0 = uAxis.z * c0 + vAxis.z * s0;
            float nx1 = uAxis.x * c1 + vAxis.x * s1, ny1 = uAxis.y * c1 + vAxis.y * s1, nz1 = uAxis.z * c1 + vAxis.z * s1;

            bb.vertex(bx + nx0 * rBase, by + ny0 * rBase, bz + nz0 * rBase).uv(u0, 1.0F).color(bA, bA, bA, 255).endVertex();
            bb.vertex(bx + nx1 * rBase, by + ny1 * rBase, bz + nz1 * rBase).uv(u1, 1.0F).color(bA, bA, bA, 255).endVertex();
            bb.vertex(tx + nx1 * rTop, ty + ny1 * rTop, tz + nz1 * rTop).uv(u1, 0.0F).color(bA, bA, bA, 255).endVertex();
            bb.vertex(tx + nx0 * rTop, ty + ny0 * rTop, tz + nz0 * rTop).uv(u0, 0.0F).color(bA, bA, bA, 255).endVertex();
        }
    }

    private static void addSideStepIfLower(
            List<GroundQuad> quads, float[][] grid,
            int gx, int gz, int nxIdx, int nzIdx, float yTop,
            double xA, double zA, double xB, double zB,
            float u0, float v0, float cov, long born, float normX, float normZ
    ) {
        float nY = grid[nxIdx][nzIdx];
        if (Float.isNaN(nY) || nY >= yTop - 0.05F) return;
        float drop = Math.min(3.0F, yTop - nY);
        double yHi = yTop + 0.015;
        double yLo = yTop - drop;
        quads.add(new GroundQuad(
                xA, yHi, zA,
                xA, yLo, zA,
                xB, yLo, zB,
                xB, yHi, zB,
                u0, v0, u0 + TILE_SCALE, v0 + TILE_SCALE * drop,
                cov, cov, cov, cov,
                born, normX, 0.0F, normZ
        ));
    }

    private static void extractGroundPlantQuads(
            Level level, BlockRenderDispatcher dispatcher, RandomSource rand,
            BlockPos pos, BlockState state, float cov, long born, List<PlantQuad> out
    ) {
        BakedModel model = dispatcher.getBlockModel(state);
        if (model == null) return;
        Vec3 offset = state.getOffset(level, pos);
        double baseX = pos.getX() + offset.x;
        double baseY = pos.getY() + offset.y;
        double baseZ = pos.getZ() + offset.z;
        float worldPhase = pos.getX() * 0.14F + pos.getZ() * 0.11F + pos.getY() * 0.18F;
        long seed = state.getSeed(pos);

        rand.setSeed(seed);
        List<BakedQuad> general = model.getQuads(state, null, rand, ModelData.EMPTY, null);
        for (int i = 0, n = general.size(); i < n; i++) {
            appendPlantQuad(general.get(i), baseX, baseY, baseZ, cov, born, worldPhase, out);
        }
        for (Direction dir : Direction.values()) {
            rand.setSeed(seed);
            List<BakedQuad> sided = model.getQuads(state, dir, rand, ModelData.EMPTY, null);
            for (int i = 0, n = sided.size(); i < n; i++) {
                appendPlantQuad(sided.get(i), baseX, baseY, baseZ, cov, born, worldPhase, out);
            }
        }
    }

    private static void appendPlantQuad(
            BakedQuad quad, double baseX, double baseY, double baseZ,
            float cov, long born, float worldPhase, List<PlantQuad> out
    ) {
        int[] data = quad.getVertices();
        if (data == null || data.length < 32) return;

        float vx0 = Float.intBitsToFloat(data[0]), vy0 = Float.intBitsToFloat(data[1]), vz0 = Float.intBitsToFloat(data[2]);
        float u0 = Float.intBitsToFloat(data[4]), v0 = Float.intBitsToFloat(data[5]);

        float vx1 = Float.intBitsToFloat(data[8]), vy1 = Float.intBitsToFloat(data[9]), vz1 = Float.intBitsToFloat(data[10]);
        float u1 = Float.intBitsToFloat(data[12]), v1 = Float.intBitsToFloat(data[13]);

        float vx2 = Float.intBitsToFloat(data[16]), vy2 = Float.intBitsToFloat(data[17]), vz2 = Float.intBitsToFloat(data[18]);
        float u2 = Float.intBitsToFloat(data[20]), v2 = Float.intBitsToFloat(data[21]);

        float vx3 = Float.intBitsToFloat(data[24]), vy3 = Float.intBitsToFloat(data[25]), vz3 = Float.intBitsToFloat(data[26]);
        float u3 = Float.intBitsToFloat(data[28]), v3 = Float.intBitsToFloat(data[29]);

        float e1x = vx1 - vx0, e1y = vy1 - vy0, e1z = vz1 - vz0;
        float e2x = vx2 - vx0, e2y = vy2 - vy0, e2z = vz2 - vz0;
        float nx = e1y * e2z - e1z * e2y;
        float ny = e1z * e2x - e1x * e2z;
        float nz = e1x * e2y - e1y * e2x;
        float len = Mth.sqrt(nx * nx + ny * ny + nz * nz);
        if (len > 1e-5F) {
            nx /= len; ny /= len; nz /= len;
        } else {
            var dn = quad.getDirection().getNormal();
            nx = dn.getX(); ny = dn.getY(); nz = dn.getZ();
        }

        double push = 0.0085;
        double ox = baseX + nx * push;
        double oy = baseY + ny * push;
        double oz = baseZ + nz * push;

        out.add(new PlantQuad(
                vx0 + ox, vy0 + oy, vz0 + oz,
                vx1 + ox, vy1 + oy, vz1 + oz,
                vx2 + ox, vy2 + oy, vz2 + oz,
                vx3 + ox, vy3 + oy, vz3 + oz,
                u0, v0, u1, v1, u2, v2, u3, v3,
                cov, born, worldPhase, nx, ny, nz, quad.isTinted()
        ));
    }

    // =========================================================================
    // Beam Geometry Primitives
    // =========================================================================
    private static void drawBellMouthBeam(
            Matrix4f mat, VertexConsumer vc,
            float sx, float sy, float sz, Vector3f dir, Vector3f side, Vector3f up,
            float len, float flareDist, float rMuzzle, float rFull,
            int r, int g, int b, int a
    ) {
        if (a <= 4) return;
        float midDist = flareDist * 0.42F;
        float rMid = Mth.lerp(0.48F, rMuzzle, rFull);
        drawTaperedCylinder(mat, vc, sx, sy, sz, dir, side, up, 0.0F, midDist, rMuzzle, rMid, r, g, b, a);
        drawTaperedCylinder(mat, vc, sx, sy, sz, dir, side, up, midDist, flareDist, rMid, rFull, r, g, b, a);
        if (len > flareDist + 0.05F) {
            drawTaperedCylinder(mat, vc, sx, sy, sz, dir, side, up, flareDist, len, rFull, rFull, r, g, b, a);
        }
    }

    private static void drawTaperedCylinder(
            Matrix4f mat, VertexConsumer vc,
            float sx, float sy, float sz, Vector3f dir, Vector3f side, Vector3f up,
            float dStart, float dEnd, float rStart, float rEnd, int r, int g, int b, int a
    ) {
        if (a <= 4 || dEnd <= dStart + 1e-4F) return;
        float ax = sx + dir.x * dStart, ay = sy + dir.y * dStart, az = sz + dir.z * dStart;
        float bx = sx + dir.x * dEnd,   by = sy + dir.y * dEnd,   bz = sz + dir.z * dEnd;
        for (int i = 0; i < CYL_SEGS; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / CYL_SEGS);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / CYL_SEGS);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

            float ox0 = side.x * c0 + up.x * s0, oy0 = side.y * c0 + up.y * s0, oz0 = side.z * c0 + up.z * s0;
            float ox1 = side.x * c1 + up.x * s1, oy1 = side.y * c1 + up.y * s1, oz1 = side.z * c1 + up.z * s1;

            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), ax + ox0 * rStart, ay + oy0 * rStart, az + oz0 * rStart).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), ax + ox1 * rStart, ay + oy1 * rStart, az + oz1 * rStart).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), bx + ox1 * rEnd, by + oy1 * rEnd, bz + oz1 * rEnd).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), bx + ox0 * rEnd, by + oy0 * rEnd, bz + oz0 * rEnd).color(r, g, b, a).endVertex();
        }
    }

    private static void drawPlasmaJointOrb(
            Matrix4f mat, VertexConsumer vc, float cx, float cy, float cz,
            float radius, int r, int g, int b, int a
    ) {
        if (a <= 4 || radius < 0.08F) return;
        int rings = 6;
        int segs = 12;
        for (int ir = 0; ir < rings; ir++) {
            float phi0 = (float) (-Math.PI * 0.5 + Math.PI * ir / rings);
            float phi1 = (float) (-Math.PI * 0.5 + Math.PI * (ir + 1) / rings);
            float y0 = Mth.sin(phi0) * radius, r0 = Mth.cos(phi0) * radius;
            float y1 = Mth.sin(phi1) * radius, r1 = Mth.cos(phi1) * radius;
            for (int is = 0; is < segs; is++) {
                float t0 = (float) (Math.PI * 2.0 * is / segs);
                float t1 = (float) (Math.PI * 2.0 * (is + 1) / segs);
                float c0 = Mth.cos(t0), s0 = Mth.sin(t0);
                float c1 = Mth.cos(t1), s1 = Mth.sin(t1);
                vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), cx + c0 * r0, cy + y0, cz + s0 * r0).color(r, g, b, a).endVertex();
                vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), cx + c1 * r0, cy + y0, cz + s1 * r0).color(r, g, b, a).endVertex();
                vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), cx + c1 * r1, cy + y1, cz + s1 * r1).color(r, g, b, a).endVertex();
                vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), cx + c0 * r1, cy + y1, cz + s0 * r1).color(r, g, b, a).endVertex();
            }
        }
    }

    private static void drawBeamHelixRange(
            Matrix4f mat, VertexConsumer vc,
            float sx, float sy, float sz, Vector3f dir, Vector3f side, Vector3f up,
            float dStart, float dEnd, float flareDist, float fullRadius, float age, int strands,
            int r, int g, int b, int a
    ) {
        if (a <= 4 || dEnd <= dStart + 1.5F) return;
        int steps = Mth.clamp((int) ((dEnd - dStart) / 2.2F), 10, 56);
        float ribbonHW = fullRadius * 0.085F;
        for (int st = 0; st < strands; st++) {
            float phaseOff = (float) (Math.PI * 2.0 * st / strands);
            for (int i = 0; i < steps; i++) {
                float d0 = Mth.lerp(i / (float) steps, dStart, dEnd);
                float d1 = Mth.lerp((i + 1) / (float) steps, dStart, dEnd);
                float r0 = fullRadius * Mth.clamp(d0 / Math.max(1.0F, flareDist), 0.25F, 1.0F);
                float r1 = fullRadius * Mth.clamp(d1 / Math.max(1.0F, flareDist), 0.25F, 1.0F);
                float ang0 = d0 * 0.32F - age * 0.55F + phaseOff;
                float ang1 = d1 * 0.32F - age * 0.55F + phaseOff;
                float c0 = Mth.cos(ang0), s0 = Mth.sin(ang0);
                float c1 = Mth.cos(ang1), s1 = Mth.sin(ang1);

                float x0 = sx + dir.x * d0 + (side.x * c0 + up.x * s0) * r0;
                float y0 = sy + dir.y * d0 + (side.y * c0 + up.y * s0) * r0;
                float z0 = sz + dir.z * d0 + (side.z * c0 + up.z * s0) * r0;

                float x1 = sx + dir.x * d1 + (side.x * c1 + up.x * s1) * r1;
                float y1 = sy + dir.y * d1 + (side.y * c1 + up.y * s1) * r1;
                float z1 = sz + dir.z * d1 + (side.z * c1 + up.z * s1) * r1;

                float px = side.x * c0 + up.x * s0;
                float py = side.y * c0 + up.y * s0;
                float pz = side.z * c0 + up.z * s0;

                vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0 - px * ribbonHW, y0 - py * ribbonHW, z0 - pz * ribbonHW).color(r, g, b, a).endVertex();
                vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0 + px * ribbonHW, y0 + py * ribbonHW, z0 + pz * ribbonHW).color(r, g, b, a).endVertex();
                vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1 + px * ribbonHW, y1 + py * ribbonHW, z1 + pz * ribbonHW).color(r, g, b, a).endVertex();
                vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1 - px * ribbonHW, y1 - py * ribbonHW, z1 - pz * ribbonHW).color(r, g, b, a).endVertex();
            }
        }
    }

    private static void drawRingOriented(
            Matrix4f mat, VertexConsumer vc,
            float cx, float cy, float cz, Vector3f u, Vector3f v,
            float radius, float halfThick, int segs, int r, int g, int b, int a
    ) {
        if (a <= 4) return;
        float rIn = Math.max(0.03F, radius - halfThick);
        float rOut = radius + halfThick;
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / segs);
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / segs);
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

            float dx0 = u.x * c0 + v.x * s0, dy0 = u.y * c0 + v.y * s0, dz0 = u.z * c0 + v.z * s0;
            float dx1 = u.x * c1 + v.x * s1, dy1 = u.y * c1 + v.y * s1, dz1 = u.z * c1 + v.z * s1;

            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), cx + dx0 * rIn, cy + dy0 * rIn, cz + dz0 * rIn).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), cx + dx0 * rOut, cy + dy0 * rOut, cz + dz0 * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), cx + dx1 * rOut, cy + dy1 * rOut, cz + dz1 * rOut).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), cx + dx1 * rIn, cy + dy1 * rIn, cz + dz1 * rIn).color(r, g, b, a).endVertex();
        }
    }
}
