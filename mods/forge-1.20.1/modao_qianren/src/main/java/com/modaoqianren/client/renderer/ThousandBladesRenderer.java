package com.modaoqianren.client.renderer;

import com.modaoqianren.client.ModaoQianrenClient;
import com.modaoqianren.entity.ThousandBladesEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import com.modaoqianren.core.ModaoClientState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/** One controller per cast. The flight path, shutter samples and material are evaluated on the client. */
public class ThousandBladesRenderer extends EntityRenderer<ThousandBladesEntity> {

    private static final int STAGE2_ORBIT_COUNT = 48;
    private static final int TRAIL_HISTORY_LEN = 6;
    private final AlphaModVertexConsumer alphaVc = new AlphaModVertexConsumer();
    private final ShardMesh[] meshes = new ShardMesh[8];

    // Cache the OBJ quads once per bake. Passing a tint to ModelBlockRenderer has no effect
    // on an OBJ without a tint index. Submit to the native bulk writer through the alpha wrapper.
    private record ShardMesh(BakedModel model, BakedQuad[] faces) {
        static ShardMesh bake(BakedModel model) {
            RandomSource rand = RandomSource.create(42L);
            List<BakedQuad> faces = new ArrayList<>(model.getQuads(null, null, rand, ModelData.EMPTY, RenderType.translucent()));
            for (Direction side : Direction.values()) {
                faces.addAll(model.getQuads(null, side, rand, ModelData.EMPTY, RenderType.translucent()));
            }
            return new ShardMesh(model, faces.toArray(BakedQuad[]::new));
        }
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    // Target 7% coverage per metre of a straight, fully extended formation.
    // Sum the actual OBJ side areas at nominal scale, then normalize to the elliptical envelope.
    private static final double[] SIDE_AREAS = {
            .01698242, .01958984, .01058789, .02060547, .00967969, .01558594, .01955664, .02589844
    };
    private static final float WIDTH_SCALE = 1.38F;
    private static final float LENGTH_SCALE = 1.04F;
    private static final double ASPECT = 0.78;
    private static final double FILL = 0.070;

    /** History sample for Stage 1's genuine 18.5-meter swept curved translucent slash ribbon! */
    private record SweepSample(
            double timeSec,
            Vec3 hiltPos,
            Vec3 dir,
            double minReach,
            double maxReach,
            int beatId
    ) {}

    private static final class ShardState {
        final int variant;
        final float scale;
        final float spreadMult;
        final float spinSpeed;
        final float cantDeg;
        final float tiltDeg;
        final float phaseOffset;
        final float lateralA;
        final float lateralB;
        final float orbitRadius;
        final float orbitHeight;
        final float orbitTiltX;
        final float orbitTiltZ;
        final float orbitSpeed;
        final Vec3 coneDir;
        final float coneMaxDist;

        // Stage 2 LMB radial burst direction & amplitude
        final float burstDirA;
        final float burstDirB;
        final float burstDirFwd;
        final float burstDist;

        // Per-shard multi-frame curved motion trail history (drives silky Stage 2 camera-turn & burst trails!)
        final Vec3[] trailPts = new Vec3[TRAIL_HISTORY_LEN];
        int trailCount = 0;
        double lastTrailSec = -1.0;

        Vec3 pos;
        Vec3 prevPos;
        Vec3 vel = Vec3.ZERO;
        Vec3 coastVel = Vec3.ZERO;
        float rollAngle;
        float sizeFactor = 1.0F;
        boolean trailing;
        double trailUntil;
        float fadeAlpha = 1.0F;
        boolean hidden;

        // Straight-line chaos dash state (Stage 3 Phase 2)
        Vec3 dashStart;
        Vec3 dashEnd;
        float dashT = 1.0F;
        float dashDuration = 0.25F;

        ShardState(int idx, int total, Random rng, Vec3 origin, Vec3 castFwd, int mode) {
            this.variant = idx % ModaoQianrenClient.SHARD_MODELS.length;
            int mod5 = idx % 5;
            if (mod5 == 0) {
                this.scale = 0.62F + rng.nextFloat() * 0.22F;
                this.spreadMult = 0.48F;
            } else if (mod5 <= 2) {
                this.scale = 0.38F + rng.nextFloat() * 0.17F;
                this.spreadMult = 0.77F;
            } else {
                this.scale = 0.22F + rng.nextFloat() * 0.13F;
                this.spreadMult = 1.0F;
            }
            this.spinSpeed = (rng.nextBoolean() ? 1.0F : -1.0F) * (3.2F + rng.nextFloat() * 7.2F);
            this.cantDeg = (idx % 2 == 0 ? 1 : -1) * (13.0F + rng.nextFloat() * 24.0F);
            this.tiltDeg = (rng.nextFloat() - 0.5F) * 32.0F;
            boolean guard = mode == ThousandBladesEntity.MODE_STAGE2_HOMING && idx < STAGE2_ORBIT_COUNT;
            this.phaseOffset = guard
                    ? ((idx / 2) + (idx % 2) * 0.5F + rng.nextFloat() * 0.28F) * (Mth.TWO_PI / 24)
                    : rng.nextFloat() * Mth.TWO_PI;
            double goldenAng = idx * 2.39996323;
            double radial = (mod5 == 0 ? 0.35 : 0.61) + (mod5 == 0 ? 0.65 : 0.39) * (((idx * 7) % 13 + 0.5) / 13.0);
            this.lateralA = (float) (Math.cos(goldenAng) * radial);
            this.lateralB = (float) (Math.sin(goldenAng) * radial);
            this.rollAngle = rng.nextFloat() * Mth.TWO_PI;

            // Radial outward burst vector for Stage 2 LMB detonation
            double bAng = rng.nextDouble() * Mth.TWO_PI;
            this.burstDirA = (float) Math.cos(bAng);
            this.burstDirB = (float) Math.sin(bAng);
            this.burstDirFwd = (rng.nextFloat() - 0.5F) * 0.65F;
            this.burstDist = 3.5F + rng.nextFloat() * 3.5F;

            if (mode == ThousandBladesEntity.MODE_STAGE2_HOMING && idx < STAGE2_ORBIT_COUNT) {
                // Stage 2: 2 elegant tilted counter-rotating self-guard rings visible from every 3P/4P angle!
                int ring = idx % 2;
                this.orbitRadius = (ring == 0) ? (1.35F + rng.nextFloat() * 0.36F) : (1.78F + rng.nextFloat() * 0.42F);
                this.orbitHeight = (rng.nextFloat() - 0.40F) * 1.15F;
                this.orbitTiltX = (ring == 0 ? +0.42F : -0.40F) + (rng.nextFloat() - 0.5F) * 0.16F;
                this.orbitTiltZ = (ring == 0 ? +0.28F : -0.32F) + (rng.nextFloat() - 0.5F) * 0.16F;
                this.orbitSpeed = (ring == 0 ? 3.55F : -3.05F);
            } else {
                int ring = idx % 3;
                this.orbitRadius = switch (ring) {
                    case 0 -> 2.35F + rng.nextFloat() * 0.55F;
                    case 1 -> 3.35F + rng.nextFloat() * 0.65F;
                    default -> 4.35F + rng.nextFloat() * 0.70F;
                };
                this.orbitHeight = (rng.nextFloat() - 0.35F) * 2.2F;
                this.orbitTiltX = (ring - 1) * 0.38F + (rng.nextFloat() - 0.5F) * 0.22F;
                this.orbitTiltZ = (ring == 1 ? -0.32F : 0.28F) + (rng.nextFloat() - 0.5F) * 0.22F;
                this.orbitSpeed = (ring == 1 ? -1.0F : 1.0F) * (4.6F + rng.nextFloat() * 2.8F);
            }

            Vec3 upRef = Math.abs(castFwd.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            Vec3 right = castFwd.cross(upRef).normalize();
            Vec3 up = right.cross(castFwd).normalize();
            double coneAngle = Math.toRadians(28.5 * Math.sqrt(rng.nextDouble()));
            double az = rng.nextDouble() * Mth.TWO_PI;
            double sinA = Math.sin(coneAngle);
            this.coneDir = castFwd.scale(Math.cos(coneAngle))
                    .add(right.scale(Math.cos(az) * sinA))
                    .add(up.scale(Math.sin(az) * sinA))
                    .normalize();
            this.coneMaxDist = 11.0F + rng.nextFloat() * 17.5F;

            float frac = (idx + 0.5F) / Math.max(1, total);
            Vec3 initPos = (mode == ThousandBladesEntity.MODE_STAGE1_SLASH || mode == ThousandBladesEntity.MODE_STAGE2_HOMING)
                    ? origin.add(castFwd.scale(0.45 + frac * 2.35))
                    : origin;
            this.pos = initPos;
            this.prevPos = initPos;
            this.dashStart = initPos;
            this.dashEnd = initPos;
            this.trailPts[0] = initPos;
            this.trailCount = 1;
        }

        void pushTrailSample(Vec3 p, double nowSec, boolean reset) {
            if (reset || this.trailCount == 0) {
                this.trailPts[0] = p;
                this.trailCount = 1;
                this.lastTrailSec = nowSec;
                return;
            }
            if ((nowSec - this.lastTrailSec) >= 0.018) {
                int cap = Math.min(this.trailCount, TRAIL_HISTORY_LEN - 1);
                for (int k = cap; k >= 1; k--) {
                    this.trailPts[k] = this.trailPts[k - 1];
                }
                this.trailPts[0] = p;
                this.trailCount = Math.min(TRAIL_HISTORY_LEN, this.trailCount + 1);
                this.lastTrailSec = nowSec;
            }
        }
    }

    private static final class ClientShardSim {
        final ShardState[] shards;
        final Random rng;
        long lastNanos;
        double simTimeSec = 0.0;
        int lastPhase = -1;
        final List<Vec3> smoothedWaypoints = new ArrayList<>();
        final Deque<SweepSample> sweepRibbon = new ArrayDeque<>();
        double lastRibbonSampleTime = -1.0;
        double lastSweepTime;
        Vec3 previousEye;
        float previousYaw, previousPitch, previousAge;
        final double radiusPerMetre;
        boolean first = true;
        float stage2RecallSec = 0.0F;
        int lastBurstSeq = 0;
        double burstStartSec = -10.0;

        ClientShardSim(int count, int seed, Vec3 origin, Vec3 castFwd, int mode) {
            this.rng = new Random(seed * 31337L + 777L);
            this.shards = new ShardState[count];
            for (int i = 0; i < count; i++) {
                this.shards[i] = new ShardState(i, count, this.rng, origin, castFwd, mode);
            }
            double area = 0;
            for (int i = mode == ThousandBladesEntity.MODE_STAGE2_HOMING ? STAGE2_ORBIT_COUNT : 0; i < count; i++) {
                ShardState shard = shards[i];
                area += SIDE_AREAS[shard.variant] * shard.scale * shard.scale * WIDTH_SCALE * LENGTH_SCALE;
            }
            radiusPerMetre = Math.sqrt(area / (Math.PI * ASPECT * FILL));
            this.lastNanos = ModaoClientState.animationNanos();
        }
    }

    public ThousandBladesRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(ThousandBladesEntity entity, Frustum camera, double camX, double camY, double camZ) {
        return true;
    }

    @Override
    public ResourceLocation getTextureLocation(ThousandBladesEntity entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }

    @Override
    public void render(ThousandBladesEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        Player owner = entity.resolveOwner();
        if (owner == null) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        boolean isLocalFirstPerson = (owner == mc.player) && mc.options.getCameraType().isFirstPerson();

        Vec3 entityOrigin = new Vec3(
                Mth.lerp(partialTick, entity.xo, entity.getX()),
                Mth.lerp(partialTick, entity.yo, entity.getY()),
                Mth.lerp(partialTick, entity.zo, entity.getZ())
        );

        Vec3 ownerPos = new Vec3(
                Mth.lerp(partialTick, owner.xo, owner.getX()),
                Mth.lerp(partialTick, owner.yo, owner.getY()),
                Mth.lerp(partialTick, owner.zo, owner.getZ())
        );
        Vec3 ownerEye = ownerPos.add(0.0, owner.getEyeHeight() * 0.88, 0.0);
        Vec3 lookNow = owner.getViewVector(partialTick).normalize();
        float viewYaw = Mth.rotLerp(partialTick, owner.yRotO, owner.getYRot()) * Mth.DEG_TO_RAD;
        Vec3 viewRight = new Vec3(-Math.cos(viewYaw), 0, -Math.sin(viewYaw));

        // In 3rd/4th person, offset Stage 2's straight origin cleanly off the player's RIGHT SHOULDER so
        // the player's own torso/head/YSM hair NEVER occludes the straight shard stream!
        Vec3 rightHandOrigin = isLocalFirstPerson
                ? ownerEye.add(viewRight.scale(0.76)).add(0.0, -0.31, 0.0).add(lookNow.scale(0.76))
                : ownerEye.add(viewRight.scale(1.40)).add(0.0, 0.06, 0.0).add(lookNow.scale(0.76));

        Vec3 castFwd = Vec3.directionFromRotation(entity.getCastPitch(), entity.getCastYaw()).normalize();

        ClientShardSim sim = (entity.clientSim instanceof ClientShardSim existing) ? existing : null;
        if (sim == null || sim.shards.length != entity.getShardCount()) {
            sim = new ClientShardSim(entity.getShardCount(), entity.getId(), rightHandOrigin, castFwd, entity.getMode());
            entity.clientSim = sim;
        }

        long now = ModaoClientState.animationNanos();
        double elapsed = Math.max(0.0, (now - sim.lastNanos) * 1.0E-9);
        sim.lastNanos = now;
        int mode = entity.getMode();
        int phase = entity.getPhase();
        float smoothAge = entity.getSmoothClientAge();
        if (sim.first || (elapsed > 0 && !mc.isPaused())) {
            float dt = (float) Math.min(0.10, Math.max(1.0e-6, elapsed));
            sim.simTimeSec += elapsed;
            List<Vec3> lockedTargets = resolveTargetPositions(entity, partialTick);
            float ageSec = smoothAge / 20.0F;
            if (sim.lastPhase != phase) {
                onPhaseTransition(sim, mode, phase, ownerPos, lockedTargets);
                sim.lastPhase = phase;
            }
            switch (mode) {
                case ThousandBladesEntity.MODE_STAGE1_SLASH ->
                        updateStage1(sim, entity, owner, partialTick, smoothAge, dt, ownerEye);
                case ThousandBladesEntity.MODE_STAGE2_HOMING ->
                        updateStage2(sim, entity, smoothAge, ageSec, dt, ownerPos, ownerEye, rightHandOrigin, lookNow, lockedTargets);
                case ThousandBladesEntity.MODE_STAGE3_ULTIMATE ->
                        updateStage3(sim, entity, smoothAge, ageSec, dt, rightHandOrigin, ownerPos, lockedTargets);
                default -> {}
            }
            sim.first = false;
        }

        BakedModel[] models = ModaoQianrenClient.getShardBakedModels();
        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        boolean shadowPass = ModaoIrisCompat.isRenderingShadowPass();
        boolean shadersActive = ModaoIrisCompat.isShaderPackInUse();

        {
            // 1A. Pass-1 translucent faceted 3D amethyst crystal fragments (batched sequentially by RenderType!)
            VertexConsumer shardVc = bufferSource.getBuffer(ModaoRenderTypes.CRYSTAL_SHARD);
            renderShardBatch(sim, models, mode, castFwd, entityOrigin, camPos, poseStack, shardVc, false, shadersActive);

            // 1B. Pass-2 Iris-native self-luminous amethyst radiance (gbuffers_spidereyes: zero fog/sunset dimming at 15–60m!)
            if (!shadowPass) {
                VertexConsumer glowVc = bufferSource.getBuffer(ModaoRenderTypes.CRYSTAL_SHARD_GLOW);
                renderShardBatch(sim, models, mode, castFwd, entityOrigin, camPos, poseStack, glowVc, true, shadersActive);
            }

            if (!shadowPass) {
                Matrix4f mat = poseStack.last().pose();

                // 2. Stage 1: Genuine 18.5-meter 250Hz 3-band curved amethyst sweep wake (translucent base + Iris HDR glow!)
                if (mode == ThousandBladesEntity.MODE_STAGE1_SLASH && sim.sweepRibbon.size() >= 2) {
                    renderStage1SweptRibbon(sim, entityOrigin, mat, bufferSource, shadersActive);
                }

                // 3. Stage 2: Smooth multi-frame curved motion trails (gbuffers_spidereyes soft-feathered ribbons!)
                if (mode == ThousandBladesEntity.MODE_STAGE2_HOMING) {
                    renderStage2CurvedShardTrails(sim, entityOrigin, camPos, mat, bufferSource, shadersActive);
                } else if (mode == ThousandBladesEntity.MODE_STAGE3_ULTIMATE) {
                    renderStage3DashTrails(sim, phase, entityOrigin, camPos, mat, bufferSource, shadersActive);
                }
            }
        }
    }

    private static float computeDistanceScale(int mode, double distToCam) {
        return switch (mode) {
            case ThousandBladesEntity.MODE_STAGE1_SLASH ->
                    1.0F + Mth.clamp((float) ((distToCam - 7.0) / 26.0), 0.0F, 0.45F);
            case ThousandBladesEntity.MODE_STAGE2_HOMING ->
                    1.0F + Mth.clamp((float) ((distToCam - 8.0) / 30.0), 0.0F, 0.65F);
            case ThousandBladesEntity.MODE_STAGE3_ULTIMATE ->
                    1.0F + Mth.clamp((float) ((distToCam - 10.0) / 48.0), 0.0F, 1.05F);
            default -> 1.0F;
        };
    }

    private void renderShardBatch(
            ClientShardSim sim, BakedModel[] models, int mode, Vec3 castFwd,
            Vec3 entityOrigin, Vec3 camPos, PoseStack poseStack,
            VertexConsumer targetVc, boolean glowPass, boolean shadersActive
    ) {
        for (int i = 0; i < sim.shards.length; i++) {
            ShardState s = sim.shards[i];
            if (s.hidden || s.fadeAlpha <= 0.015F) continue;
            BakedModel model = models[s.variant];
            if (model == null) continue;

            double distToCam = s.pos.distanceTo(camPos);
            float distanceScale = computeDistanceScale(mode, distToCam);
            float drawScale = s.scale * s.sizeFactor * distanceScale;
            float near = smooth((float) ((distToCam - 0.38) / 0.72));
            if (drawScale < 0.015F || near < 0.01F) continue;

            Vec3 rel = s.pos.subtract(entityOrigin);
            poseStack.pushPose();
            poseStack.translate(rel.x, rel.y, rel.z);

            Vec3 dir = s.vel.lengthSqr() > 1e-4 ? s.vel.normalize() : castFwd;
            float yaw = (float) Math.atan2(dir.x, dir.z);
            float horiz = (float) Math.sqrt(dir.x * dir.x + dir.z * dir.z);
            float pitch = (float) Math.atan2(horiz, dir.y);
            poseStack.mulPose(Axis.YP.rotation(yaw));
            poseStack.mulPose(Axis.XP.rotation(pitch));
            boolean lineShard = mode == ThousandBladesEntity.MODE_STAGE2_HOMING && i >= STAGE2_ORBIT_COUNT;
            poseStack.mulPose(Axis.ZP.rotationDegrees(s.cantDeg * (lineShard ? 1.48F : 1.0F)));
            poseStack.mulPose(Axis.XP.rotationDegrees(s.tiltDeg));
            float roll = lineShard ? s.rollAngle - 0.33F * Mth.sin(2 * s.rollAngle) : s.rollAngle;
            poseStack.mulPose(Axis.YP.rotation(roll));

            poseStack.scale(drawScale * 1.28F, drawScale * LENGTH_SCALE, drawScale * WIDTH_SCALE);
            poseStack.translate(-0.5F, 0.0F, -0.5F);

            float glint = 0.5F + 0.5F * Mth.sin(roll * 1.4F + s.phaseOffset);
            float red, green, blue, alphaScale;
            if (glowPass) {
                float distFactor = Mth.clamp((float) ((distToCam - 5.0) / 28.0), 0.0F, 1.0F);
                float baseGlow = shadersActive
                        ? Mth.lerp(distFactor, 0.36F, 0.96F)
                        : Mth.lerp(distFactor, 0.16F, 0.46F);
                red = Mth.lerp(glint, 0.84F, 0.98F);
                green = Mth.lerp(glint, 0.36F, 0.62F);
                blue = 1.0F;
                alphaScale = baseGlow * s.fadeAlpha * near;
            } else {
                red = Mth.lerp(glint, 0.78F, 1.0F);
                green = Mth.lerp(glint, 0.50F, 0.97F);
                blue = Mth.lerp(glint, 0.94F, 1.0F);
                alphaScale = s.fadeAlpha * near;
            }

            ShardMesh mesh = meshes[s.variant];
            if (mesh == null || mesh.model != model) {
                meshes[s.variant] = mesh = ShardMesh.bake(model);
            }
            VertexConsumer vc = alphaVc.reset(targetVc, alphaScale);
            for (BakedQuad face : mesh.faces) {
                // Forge 1.20.1: the alpha-aware putBulkData overload takes a trailing readExistingColor flag
                // (false = use the supplied red/green/blue/alpha, matching vanilla's 7-arg default).
                vc.putBulkData(poseStack.last(), face, red, green, blue, 1.0F,
                        LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, false);
            }
            poseStack.popPose();
        }
    }

    private static void emitRibbonVert(VertexConsumer vc, Matrix4f mat, float x, float y, float z,
                                       float r, float g, float b, float a, float u, float v) {
        vc.vertex(com.modaoqianren.client.renderer.VertexMatrices.of(mat), x, y, z)
                .color(r, g, b, a)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT)
                .normal(0.0F, 1.0F, 0.0F).endVertex();
    }

    private void renderStage3DashTrails(ClientShardSim sim, int phase, Vec3 entityOrigin, Vec3 camPos,
                                        Matrix4f mat, MultiBufferSource bufferSource, boolean shadersActive) {
        VertexConsumer trailVc = bufferSource.getBuffer(ModaoRenderTypes.ADDITIVE_RIBBON);
        float mult = phase == 2 ? 0.024F : 0.022F;
        float headBase = phase == 2
                ? (shadersActive ? 0.84F : 0.56F)
                : (shadersActive ? 0.62F : 0.40F);
        for (int i = 0; i < sim.shards.length; i++) {
            ShardState s = sim.shards[i];
            if (s.hidden || s.fadeAlpha < 0.02F) continue;
            Vec3 seg = s.vel;
            double speedPerSec = seg.length();
            if (speedPerSec < 3.0) continue;

            double distToCam = s.pos.distanceTo(camPos);
            float alphaHead = headBase * s.fadeAlpha;
            double tailLen = Math.min(phase == 2 ? 2.85 : 0.95, speedPerSec * mult);
            Vec3 tailWorld = s.pos.subtract(seg.normalize().scale(tailLen));
            Vec3 a = s.pos.subtract(entityOrigin);
            Vec3 b = tailWorld.subtract(entityOrigin);
            Vec3 side = computeBillboardSide(seg, camPos.subtract(s.pos));
            if (side.lengthSqr() < 1e-6) continue;

            double halfW = (0.042 + 0.0026 * Math.min(distToCam, 60.0)) * Math.max(0.45, s.scale);
            Vec3 sHead = side.scale(halfW);
            Vec3 sTail = side.scale(halfW * 0.14);

            emitRibbonVert(trailVc, mat, (float) (a.x + sHead.x), (float) (a.y + sHead.y), (float) (a.z + sHead.z),
                    0.90F, 0.54F, 1.00F, alphaHead, 0.0F, 0.0F);
            emitRibbonVert(trailVc, mat, (float) (a.x - sHead.x), (float) (a.y - sHead.y), (float) (a.z - sHead.z),
                    0.90F, 0.54F, 1.00F, alphaHead, 0.0F, 1.0F);
            emitRibbonVert(trailVc, mat, (float) (b.x - sTail.x), (float) (b.y - sTail.y), (float) (b.z - sTail.z),
                    0.56F, 0.16F, 0.96F, 0.0F, 1.0F, 1.0F);
            emitRibbonVert(trailVc, mat, (float) (b.x + sTail.x), (float) (b.y + sTail.y), (float) (b.z + sTail.z),
                    0.56F, 0.16F, 0.96F, 0.0F, 1.0F, 0.0F);
        }
    }

    /**
     * Multi-frame curved soft-feathered additive amethyst ribbons behind moving Stage 2 shards:
     * uses RENDERTYPE_EYES_SHADER (gbuffers_spidereyes under Iris) so trails stay luminous under shaders
     * and scale cleanly with distance so far shards never thin out into sub-pixel noise!
     */
    private void renderStage2CurvedShardTrails(ClientShardSim sim, Vec3 entityOrigin, Vec3 camPos,
                                               Matrix4f mat, MultiBufferSource bufferSource, boolean shadersActive) {
        VertexConsumer vc = bufferSource.getBuffer(ModaoRenderTypes.ADDITIVE_RIBBON);
        float alphaGain = shadersActive ? 0.74F : 0.50F;
        for (int i = 0; i < sim.shards.length; i++) {
            ShardState s = sim.shards[i];
            if (!s.trailing || s.hidden || s.fadeAlpha <= 0.02F || s.trailCount < 2) continue;

            double totalArc = s.pos.distanceTo(s.trailPts[0]);
            for (int k = 0; k < s.trailCount - 1; k++) {
                totalArc += s.trailPts[k].distanceTo(s.trailPts[k + 1]);
            }
            if (totalArc < 0.14) continue;

            double distToCam = s.pos.distanceTo(camPos);
            float distW = 1.0F + Mth.clamp((float) ((distToCam - 6.0) / 22.0), 0.0F, 1.65F);
            float intensity = Mth.clamp((float) ((totalArc - 0.14) / 0.95), 0.30F, 1.0F);
            boolean isOrbitRing = i < STAGE2_ORBIT_COUNT;
            float baseHalfW = (0.044F * s.scale * Math.min(s.sizeFactor, 1.35F) + 0.008F)
                    * (0.68F + 0.32F * intensity) * distW * (isOrbitRing ? 0.78F : 1.0F);
            float baseAlpha = alphaGain * intensity * s.fadeAlpha * (isOrbitRing ? 0.76F : 1.0F);

            int totalPts = s.trailCount + 1;
            for (int segIdx = 0; segIdx < totalPts - 1; segIdx++) {
                Vec3 w0 = (segIdx == 0) ? s.pos : s.trailPts[segIdx - 1];
                Vec3 w1 = s.trailPts[segIdx];
                Vec3 seg = w0.subtract(w1);
                double segLen = seg.length();
                if (segLen < 0.008 || segLen > 4.5) continue;

                float t0 = (float) segIdx / (float) (totalPts - 1);
                float t1 = (float) (segIdx + 1) / (float) (totalPts - 1);
                float f0 = (1.0F - t0) * (1.0F - t0);
                float f1 = (1.0F - t1) * (1.0F - t1);

                Vec3 side = computeBillboardSide(seg, camPos.subtract(w0));
                if (side.lengthSqr() < 1e-6) continue;
                Vec3 s0 = side.scale(baseHalfW * (0.20F + 0.80F * f0));
                Vec3 s1 = side.scale(baseHalfW * (0.20F + 0.80F * f1));

                Vec3 a = w0.subtract(entityOrigin);
                Vec3 b = w1.subtract(entityOrigin);
                float a0 = baseAlpha * f0;
                float a1 = baseAlpha * f1;

                emitRibbonVert(vc, mat, (float) (a.x + s0.x), (float) (a.y + s0.y), (float) (a.z + s0.z),
                        0.90F, 0.56F, 1.00F, a0, t0, 0.0F);
                emitRibbonVert(vc, mat, (float) (a.x - s0.x), (float) (a.y - s0.y), (float) (a.z - s0.z),
                        0.90F, 0.56F, 1.00F, a0, t0, 1.0F);
                emitRibbonVert(vc, mat, (float) (b.x - s1.x), (float) (b.y - s1.y), (float) (b.z - s1.z),
                        0.58F, 0.18F, 0.96F, a1, t1, 1.0F);
                emitRibbonVert(vc, mat, (float) (b.x + s1.x), (float) (b.y + s1.y), (float) (b.z + s1.z),
                        0.58F, 0.18F, 0.96F, a1, t1, 0.0F);
            }
        }
    }

    /**
     * Renders Stage 1's 18.5-meter 250Hz 3-band curved amethyst sweeping wake in two Iris-native passes:
     * - Pass A: textured translucent deep-violet body (readable even against bright daytime sky/clouds)
     * - Pass B: additive HDR amethyst glow via gbuffers_spidereyes (vivid & bloom-lit under shaders!)
     */
    private void renderStage1SweptRibbon(ClientShardSim sim, Vec3 entityOrigin, Matrix4f mat,
                                         MultiBufferSource bufferSource, boolean shadersActive) {
        List<SweepSample> samples = new ArrayList<>(sim.sweepRibbon);
        VertexConsumer transVc = bufferSource.getBuffer(ModaoRenderTypes.TRANSLUCENT_RIBBON);
        emitStage1WakePass(sim, samples, entityOrigin, mat, transVc, false, shadersActive);
        VertexConsumer addVc = bufferSource.getBuffer(ModaoRenderTypes.ADDITIVE_WAKE);
        emitStage1WakePass(sim, samples, entityOrigin, mat, addVc, true, shadersActive);
    }

    private static void emitStage1WakePass(ClientShardSim sim, List<SweepSample> samples, Vec3 entityOrigin,
                                           Matrix4f mat, VertexConsumer vc, boolean additive, boolean shadersActive) {
        final double ribbonLifeSec = 0.22;
        float coreA = additive ? (shadersActive ? 0.24F : 0.15F) : 0.11F;
        float edgeA = additive ? (shadersActive ? 0.44F : 0.28F) : 0.20F;
        float outA  = additive ? (shadersActive ? 0.72F : 0.46F) : 0.30F;

        for (int k = 0; k < samples.size() - 1; k++) {
            SweepSample s0 = samples.get(k);
            SweepSample s1 = samples.get(k + 1);
            if (s0.beatId != s1.beatId || s0.beatId == 0) continue;
            if ((s1.timeSec - s0.timeSec) > 0.09) continue;

            double age0 = sim.simTimeSec - s0.timeSec;
            double age1 = sim.simTimeSec - s1.timeSec;
            if (age0 > ribbonLifeSec && age1 > ribbonLifeSec) continue;

            float f0 = Mth.clamp((float) (1.0 - age0 / ribbonLifeSec), 0.0F, 1.0F);
            float f1 = Mth.clamp((float) (1.0 - age1 / ribbonLifeSec), 0.0F, 1.0F);
            float fade0 = f0 * f0;
            float fade1 = f1 * f1;
            if (fade0 < 0.015F && fade1 < 0.015F) continue;

            double rIn0 = Mth.lerp(0.15, s0.minReach, s0.maxReach);
            double rCore0 = Mth.lerp(0.58, s0.minReach, s0.maxReach);
            double rEdge0 = Mth.lerp(0.84, s0.minReach, s0.maxReach);
            double rOut0 = s0.maxReach + 0.32;

            double rIn1 = Mth.lerp(0.15, s1.minReach, s1.maxReach);
            double rCore1 = Mth.lerp(0.58, s1.minReach, s1.maxReach);
            double rEdge1 = Mth.lerp(0.84, s1.minReach, s1.maxReach);
            double rOut1 = s1.maxReach + 0.32;

            Vec3 pIn0 = s0.hiltPos.add(s0.dir.scale(rIn0)).subtract(entityOrigin);
            Vec3 pCore0 = s0.hiltPos.add(s0.dir.scale(rCore0)).subtract(entityOrigin);
            Vec3 pEdge0 = s0.hiltPos.add(s0.dir.scale(rEdge0)).subtract(entityOrigin);
            Vec3 pOut0 = s0.hiltPos.add(s0.dir.scale(rOut0)).subtract(entityOrigin);

            Vec3 pIn1 = s1.hiltPos.add(s1.dir.scale(rIn1)).subtract(entityOrigin);
            Vec3 pCore1 = s1.hiltPos.add(s1.dir.scale(rCore1)).subtract(entityOrigin);
            Vec3 pEdge1 = s1.hiltPos.add(s1.dir.scale(rEdge1)).subtract(entityOrigin);
            Vec3 pOut1 = s1.hiltPos.add(s1.dir.scale(rOut1)).subtract(entityOrigin);

            emitRibbonVert(vc, mat, (float) pIn0.x, (float) pIn0.y, (float) pIn0.z, 0.42F, 0.10F, 0.82F, 0.0F, 0.0F, 0.0F);
            emitRibbonVert(vc, mat, (float) pCore0.x, (float) pCore0.y, (float) pCore0.z, 0.62F, 0.22F, 0.96F, coreA * fade0, 0.0F, 1.0F);
            emitRibbonVert(vc, mat, (float) pCore1.x, (float) pCore1.y, (float) pCore1.z, 0.62F, 0.22F, 0.96F, coreA * fade1, 1.0F, 1.0F);
            emitRibbonVert(vc, mat, (float) pIn1.x, (float) pIn1.y, (float) pIn1.z, 0.42F, 0.10F, 0.82F, 0.0F, 1.0F, 0.0F);

            emitRibbonVert(vc, mat, (float) pCore0.x, (float) pCore0.y, (float) pCore0.z, 0.62F, 0.22F, 0.96F, coreA * fade0, 0.0F, 0.0F);
            emitRibbonVert(vc, mat, (float) pEdge0.x, (float) pEdge0.y, (float) pEdge0.z, 0.80F, 0.36F, 1.00F, edgeA * fade0, 0.0F, 1.0F);
            emitRibbonVert(vc, mat, (float) pEdge1.x, (float) pEdge1.y, (float) pEdge1.z, 0.80F, 0.36F, 1.00F, edgeA * fade1, 1.0F, 1.0F);
            emitRibbonVert(vc, mat, (float) pCore1.x, (float) pCore1.y, (float) pCore1.z, 0.62F, 0.22F, 0.96F, coreA * fade1, 1.0F, 0.0F);

            emitRibbonVert(vc, mat, (float) pEdge0.x, (float) pEdge0.y, (float) pEdge0.z, 0.80F, 0.36F, 1.00F, edgeA * fade0, 0.0F, 0.0F);
            emitRibbonVert(vc, mat, (float) pOut0.x, (float) pOut0.y, (float) pOut0.z, 0.95F, 0.68F, 1.00F, outA * fade0, 0.0F, 1.0F);
            emitRibbonVert(vc, mat, (float) pOut1.x, (float) pOut1.y, (float) pOut1.z, 0.95F, 0.68F, 1.00F, outA * fade1, 1.0F, 1.0F);
            emitRibbonVert(vc, mat, (float) pEdge1.x, (float) pEdge1.y, (float) pEdge1.z, 0.80F, 0.36F, 1.00F, edgeA * fade1, 1.0F, 0.0F);
        }
    }

    private static Vec3 computeBillboardSide(Vec3 seg, Vec3 toCam) {
        Vec3 side = seg.cross(toCam);
        double minSq = 1e-4 * seg.lengthSqr() * Math.max(1e-4, toCam.lengthSqr());
        if (side.lengthSqr() < minSq) {
            Vec3 segNorm = seg.normalize();
            Vec3 ref = Math.abs(segNorm.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            side = seg.cross(ref);
        }
        return side.lengthSqr() > 1e-8 ? side.normalize() : Vec3.ZERO;
    }

    private void onPhaseTransition(ClientShardSim sim, int mode, int phase, Vec3 ownerPos, List<Vec3> targets) {
        if (mode == ThousandBladesEntity.MODE_STAGE3_ULTIMATE && phase == 2) {
            for (ShardState s : sim.shards) {
                pickNext60mStraightDash(s, sim.rng, ownerPos, targets);
                s.dashDuration *= 0.83F + sim.rng.nextFloat() * 0.34F;
            }
        }
    }

    private void pickNext60mStraightDash(ShardState s, Random rng, Vec3 center, List<Vec3> targets) {
        s.dashStart = s.pos;
        boolean aimMob = !targets.isEmpty() && rng.nextFloat() < 0.78F;
        if (aimMob) {
            Vec3 mobPos = targets.get(rng.nextInt(targets.size()));
            Vec3 toMob = mobPos.subtract(s.dashStart);
            double d = toMob.length();
            if (d > 1.5) {
                double overshoot = 6.0 + rng.nextDouble() * 8.0;
                Vec3 end = s.dashStart.add(toMob.normalize().scale(Math.min(95.0, d + overshoot)));
                Vec3 rel = end.subtract(center);
                if (rel.length() > 60.0) {
                    end = center.add(rel.normalize().scale(58.5));
                }
                s.dashEnd = end;
            } else {
                s.dashEnd = randomPointInSphere(center, rng, 18.0, 58.0);
            }
        } else {
            s.dashEnd = randomPointInSphere(center, rng, 12.0, 59.0);
        }
        double dist = s.dashStart.distanceTo(s.dashEnd);
        float speed = 68.0F + rng.nextFloat() * 62.0F;
        s.dashDuration = Math.max(0.14F, Math.min(0.68F, (float) (dist / speed)));
        s.dashT = 0.0F;
    }

    private Vec3 randomPointInSphere(Vec3 center, Random rng, double minR, double maxR) {
        double theta = rng.nextDouble() * Mth.TWO_PI;
        double u = rng.nextDouble() * 2.0 - 1.0;
        double r = minR + (maxR - minR) * Math.cbrt(rng.nextDouble());
        double sinPhi = Math.sqrt(Math.max(0.0, 1.0 - u * u));
        double dy = Mth.clamp(u * r * 0.55 + 4.5, -3.5, 28.0);
        return center.add(Math.cos(theta) * sinPhi * r, dy, Math.sin(theta) * sinPhi * r);
    }

    // -----------------------------------------------------------------------
    // STAGE 1: 136 Multi-Scale Shards + 250Hz 3-Band Curved Sweeping Ribbon Wake!
    // -----------------------------------------------------------------------
    // Re-evaluate the quartic trajectory at exact 4 ms intervals, including between
    // displayed frames. A single sample per render would collapse to 30–60 Hz.
    private static void sampleSweep(ClientShardSim sim, int beat, boolean chained, Vec3 eye, float yaw, float pitch, float age) {
        final double step = 1.0 / 250;
        int cutEnd = ThousandBladesEntity.getStage1CutEnd(beat);
        if (sim.previousEye == null || sim.simTimeSec - sim.lastSweepTime > 0.25
                || sim.previousEye.distanceToSqr(eye) > 16 || age - sim.previousAge > 8) {
            sim.sweepRibbon.clear();
            sim.previousEye = eye;
            sim.previousYaw = yaw;
            sim.previousPitch = pitch;
            sim.previousAge = age;
            sim.lastRibbonSampleTime = sim.simTimeSec - step;
        }
        double timeSpan = Math.max(1.0e-9, sim.simTimeSec - sim.lastSweepTime);
        float[] angles = new float[3];
        while (sim.lastRibbonSampleTime + step <= sim.simTimeSec + 1.0e-9) {
            double time = sim.lastRibbonSampleTime += step;
            float t = Mth.clamp((float) ((time - sim.lastSweepTime) / timeSpan), 0, 1);
            float a = Mth.lerp(t, sim.previousAge, age);
            if (a <= ThousandBladesEntity.S1_PREP_END || a > cutEnd) {
                continue;
            }

            float viewYaw = Mth.rotLerp(t, sim.previousYaw, yaw);
            float viewPitch = Mth.lerp(t, sim.previousPitch, pitch) * 0.72F;
            ThousandBladesEntity.sampleStage1Angles(beat, a, chained, angles);
            Vec3 dir = Vec3.directionFromRotation(Mth.clamp(viewPitch + angles[1], -84, 84), viewYaw + angles[0]);
            Vec3 origin = sim.previousEye.lerp(eye, t).add(0, -0.22, 0).add(dir.scale(0.84));
            float lagFloor = (chained && beat > 1) ? 0.0F : (float) ThousandBladesEntity.S1_PREP_END;
            ThousandBladesEntity.sampleStage1Angles(beat, Math.max(lagFloor, a - 1.15F), chained, angles);
            Vec3 tip = Vec3.directionFromRotation(Mth.clamp(viewPitch + angles[1], -84, 84), viewYaw + angles[0]);
            sim.sweepRibbon.addLast(new SweepSample(time, origin, tip, 0.85, ThousandBladesEntity.stage1TipReach(beat, a, chained), beat));
        }
        sim.previousEye = eye;
        sim.previousYaw = yaw;
        sim.previousPitch = pitch;
        sim.previousAge = age;
        sim.lastSweepTime = sim.simTimeSec;
        while (!sim.sweepRibbon.isEmpty() && sim.simTimeSec - sim.sweepRibbon.peekFirst().timeSec > 0.22) {
            sim.sweepRibbon.removeFirst();
        }
    }

    private void updateStage1(ClientShardSim sim, ThousandBladesEntity entity, Player owner, float pt, float age, float dt,
                              Vec3 ownerEye) {
        int beat = entity.getStage1Beat();
        boolean chained = entity.isStage1Chained();
        int cutEnd = ThousandBladesEntity.getStage1CutEnd(beat);
        int totalEnd = ThousandBladesEntity.getStage1TotalEnd(beat);
        boolean peelOut = !chained || beat == 1;

        float liveYaw = Mth.rotLerp(pt, owner.yRotO, owner.getYRot());
        float livePitch = Mth.lerp(pt, owner.xRotO, owner.getXRot());
        int n = sim.shards.length;

        float[] baseAng = new float[3];
        float[] shardAng = new float[3];
        ThousandBladesEntity.sampleStage1Angles(beat, age, chained, baseAng);
        Vec3 baseDir = Vec3.directionFromRotation(
                Mth.clamp(livePitch * 0.72F + baseAng[1], -84.0F, 84.0F),
                liveYaw + baseAng[0]
        ).normalize();
        Vec3 liveHiltTip = ownerEye.add(0.0, -0.22, 0.0).add(baseDir.scale(0.84));

        sampleSweep(sim, beat, chained, ownerEye, liveYaw, livePitch, age);
        double radius = sim.radiusPerMetre / Math.sqrt(17.95);

        for (int i = 0; i < n; i++) {
            ShardState s = sim.shards[i];
            s.prevPos = s.pos;
            if (age <= cutEnd) {
                s.hidden = false;
                s.fadeAlpha = 1.0F;
            }
            float frac = (i + 0.5F) / n;
            double restDist = 0.30 + frac * 2.35;
            double extDist = 0.55 + frac * 17.95;

            if (age <= ThousandBladesEntity.S1_PREP_END) {
                if (peelOut) {
                    // Never stack 136 visible shards on top of the intact starting edge.
                    s.hidden = true;
                    s.fadeAlpha = 0.0F;
                    Vec3 next = liveHiltTip.add(baseDir.scale(restDist));
                    Vec3 stepVel = sim.first ? baseDir.scale(14.0) : next.subtract(s.pos).scale(1.0 / dt);
                    s.vel = stepVel.lengthSqr() > 0.25 ? stepVel : baseDir.scale(14.0);
                    s.pos = next;
                    if (sim.first) {
                        s.prevPos = next;
                    }
                } else {
                    // Chained Beat 2/3: shards are already out at 18.5m gliding cleanly off-screen into the next slash!
                    float laggedAge = Math.max(0.0F, age - frac * 1.15F);
                    ThousandBladesEntity.sampleStage1Angles(beat, laggedAge, true, shardAng);
                    Vec3 shardDir = Vec3.directionFromRotation(
                            Mth.clamp(livePitch * 0.72F + shardAng[1], -84.0F, 84.0F),
                            liveYaw + shardAng[0]
                    ).normalize();
                    Vec3 upRef = Math.abs(shardDir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
                    Vec3 right = shardDir.cross(upRef).normalize();
                    Vec3 up = right.cross(shardDir).normalize();

                    s.sizeFactor = 1.0F + frac * 0.38F;
                    double spread = radius * s.spreadMult * s.sizeFactor;
                    Vec3 next = liveHiltTip.add(shardDir.scale(extDist))
                            .add(right.scale(s.lateralA * spread))
                            .add(up.scale(s.lateralB * spread * ASPECT));
                    if (sim.first) {
                        s.vel = shardDir.scale(30.0);
                        s.prevPos = next;
                    } else {
                        Vec3 stepVel = next.subtract(s.pos).scale(1.0 / dt);
                        s.vel = stepVel.lengthSqr() > 0.25 ? stepVel : shardDir.scale(30.0);
                    }
                    s.pos = next;
                }
            } else if (age <= cutEnd) {
                if (peelOut) {
                    float globalExt = Mth.clamp(
                            (age - ThousandBladesEntity.S1_PREP_END) / (float) (cutEnd - ThousandBladesEntity.S1_PREP_END),
                            0.0F, 1.0F
                    );
                    float detachOrder = 1.0F - frac;
                    float stagger = (beat == 1) ? 0.62F : 0.45F;
                    float localExt = Mth.clamp((globalExt - detachOrder * stagger) / (1.0F - stagger), 0.0F, 1.0F);
                    float flyEase = 1.0F - (1.0F - localExt) * (1.0F - localExt);

                    double dist = Mth.lerp(flyEase, restDist, extDist);
                    float laggedAge = Math.max((float) ThousandBladesEntity.S1_PREP_END, age - frac * flyEase * 1.15F);
                    ThousandBladesEntity.sampleStage1Angles(beat, laggedAge, false, shardAng);
                    Vec3 shardDir = Vec3.directionFromRotation(
                            Mth.clamp(livePitch * 0.72F + shardAng[1], -84.0F, 84.0F),
                            liveYaw + shardAng[0]
                    ).normalize();

                    s.fadeAlpha = smooth(localExt / 0.30F);
                    s.sizeFactor = 0.35F + (0.65F + frac * 0.38F) * flyEase;
                    double spread = flyEase * radius * s.spreadMult * s.sizeFactor;
                    Vec3 upRef = Math.abs(shardDir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
                    Vec3 right = shardDir.cross(upRef).normalize();
                    Vec3 up = right.cross(shardDir).normalize();

                    Vec3 next = liveHiltTip.add(shardDir.scale(dist))
                            .add(right.scale(s.lateralA * spread))
                            .add(up.scale(s.lateralB * spread * ASPECT));
                    if (sim.first) {
                        s.vel = shardDir.scale(32.0);
                        s.prevPos = next;
                    } else {
                        Vec3 stepVel = next.subtract(s.pos).scale(1.0 / dt);
                        s.vel = stepVel.lengthSqr() > 0.25 ? stepVel : shardDir.scale(32.0);
                    }
                    double speedLen = s.vel.length();
                    Vec3 cappedVel = speedLen > 24.0 ? s.vel.scale(24.0 / speedLen) : s.vel;
                    s.coastVel = s.coastVel.lengthSqr() < 0.01 ? cappedVel : s.coastVel.lerp(cappedVel, Math.min(1.0, dt * 14.0));
                    s.pos = next;
                } else {
                    float laggedAge = Math.max(0.0F, age - frac * 1.25F);
                    ThousandBladesEntity.sampleStage1Angles(beat, laggedAge, true, shardAng);
                    Vec3 shardDir = Vec3.directionFromRotation(
                            Mth.clamp(livePitch * 0.72F + shardAng[1], -84.0F, 84.0F),
                            liveYaw + shardAng[0]
                    ).normalize();

                    Vec3 upRef = Math.abs(shardDir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
                    Vec3 right = shardDir.cross(upRef).normalize();
                    Vec3 up = right.cross(shardDir).normalize();

                    s.sizeFactor = 1.0F + frac * 0.38F;
                    double spread = radius * s.spreadMult * s.sizeFactor;
                    Vec3 next = liveHiltTip.add(shardDir.scale(extDist))
                            .add(right.scale(s.lateralA * spread))
                            .add(up.scale(s.lateralB * spread * ASPECT));
                    if (sim.first) {
                        s.vel = shardDir.scale(34.0);
                        s.prevPos = next;
                    } else {
                        Vec3 stepVel = next.subtract(s.pos).scale(1.0 / dt);
                        s.vel = stepVel.lengthSqr() > 0.25 ? stepVel : shardDir.scale(34.0);
                    }
                    double speedLen = s.vel.length();
                    Vec3 cappedVel = speedLen > 24.0 ? s.vel.scale(24.0 / speedLen) : s.vel;
                    s.coastVel = s.coastVel.lengthSqr() < 0.01 ? cappedVel : s.coastVel.lerp(cappedVel, Math.min(1.0, dt * 14.0));
                    s.pos = next;
                }
            } else {
                // Keep coasting naturally along this beat's diagonal sweep momentum while fading smoothly to invisible!
                float recGlobal = Mth.clamp(
                        (age - cutEnd) / (float) (totalEnd - cutEnd),
                        0.0F, 1.0F
                );
                float localFade = Mth.clamp((recGlobal - frac * 0.25F) / 0.75F, 0.0F, 1.0F);
                s.fadeAlpha = Math.min(s.fadeAlpha, 1.0F - smooth(localFade));
                s.hidden = s.fadeAlpha <= 0.015F;
                if (s.coastVel.lengthSqr() < 0.25) {
                    s.coastVel = baseDir.scale(10.0);
                }
                s.pos = s.pos.add(s.coastVel.scale(dt));
                s.coastVel = s.coastVel.scale(Math.pow(0.32, dt));
                s.vel = s.coastVel;
            }
            s.rollAngle += s.spinSpeed * dt;
        }
    }

    // -----------------------------------------------------------------------
    // STAGE 2: 48 Self-Orbiting Double-Ring Guard Shards + 132 Staggered Straight/Homing Shards!
    //   - Right-shoulder flank origin in 3P -> NEVER hidden behind player body/YSM hair!
    //   - Multi-frame curved trails whenever turning camera, orbiting, homing, or detonating LMB burst!
    //   - Press LMB while holding RMB -> explosive radial outward burst -> magnetic snap-back!
    // -----------------------------------------------------------------------
    private void updateStage2(ClientShardSim sim, ThousandBladesEntity entity, float age, float ageSec, float dt,
                              Vec3 ownerPos, Vec3 ownerEye, Vec3 hiltOrigin, Vec3 lookNow, List<Vec3> targets) {
        int n = sim.shards.length;

        // Detect new LMB burst sequence from server
        int seq = entity.getBurstSeq();
        if (seq != sim.lastBurstSeq) {
            sim.lastBurstSeq = seq;
            sim.burstStartSec = sim.simTimeSec;
        }
        float burstAmp = 0.0F;
        double burstElapsed = sim.simTimeSec - sim.burstStartSec;
        if (sim.burstStartSec > 0.0 && burstElapsed >= 0.0 && burstElapsed < 0.64) {
            if (burstElapsed < 0.18) {
                float t = (float) (burstElapsed / 0.18);
                float inv = 1.0F - t;
                burstAmp = 1.0F - inv * inv * inv; // Explosive fast blast outward!
            } else if (burstElapsed < 0.30) {
                burstAmp = 1.0F; // Dramatic midair suspension peak
            } else {
                float t = (float) ((burstElapsed - 0.30) / 0.34);
                float smooth = t * t * (3.0F - 2.0F * t);
                burstAmp = 1.0F - smooth; // Magnetic snap-back into straight line!
            }
        }

        // Stage 2 end: orbiting ring shards KEEP orbiting smoothly while straight-line shards KEEP flying forward along their trajectory as they fade out!
        if (entity.isRecalling()) {
            sim.stage2RecallSec += dt;
            float recGlobal = Mth.clamp(sim.stage2RecallSec / 0.48F, 0.0F, 1.0F);
            Vec3 orbitCenterRec = ownerPos.add(0.0, 1.18, 0.0);
            int orbitCountRec = Math.min(STAGE2_ORBIT_COUNT, n);
            for (int i = 0; i < n; i++) {
                ShardState s = sim.shards[i];
                s.prevPos = s.pos;
                float frac = (i + 0.5F) / n;
                float localFade = Mth.clamp((recGlobal - frac * 0.22F) / 0.78F, 0.0F, 1.0F);
                s.fadeAlpha = Math.min(s.fadeAlpha, 1.0F - smooth(localFade));
                s.hidden = s.fadeAlpha <= 0.015F;

                if (i < orbitCountRec) {
                    // Continue natural tilted double-ring orbit around owner while gracefully dissolving!
                    float radNow = s.orbitRadius + recGlobal * 0.35F;
                    float ang = ageSec * s.orbitSpeed + s.phaseOffset;
                    double lx = Math.cos(ang) * radNow;
                    double lz = Math.sin(ang) * radNow;
                    double ly = s.orbitHeight * 0.55 + Math.sin(ang * 2.0) * 0.22;
                    double ty = ly * Math.cos(s.orbitTiltX) - lz * Math.sin(s.orbitTiltX);
                    double tz = ly * Math.sin(s.orbitTiltX) + lz * Math.cos(s.orbitTiltX);
                    double tx = lx * Math.cos(s.orbitTiltZ) - ty * Math.sin(s.orbitTiltZ);
                    double fy = lx * Math.sin(s.orbitTiltZ) + ty * Math.cos(s.orbitTiltZ);
                    Vec3 next = s.pos.lerp(orbitCenterRec.add(tx, fy, tz), Math.min(1.0, dt * 18.0));
                    Vec3 stepVel = next.subtract(s.pos).scale(1.0 / dt);
                    s.vel = stepVel.lengthSqr() > 0.16 ? stepVel : s.vel;
                    s.pos = next;
                } else {
                    // Continue streaming forward along each straight-line shard's existing flight direction!
                    if (s.coastVel.lengthSqr() < 0.25) {
                        s.coastVel = s.vel.lengthSqr() > 0.25 ? s.vel : lookNow.scale(14.0);
                    }
                    s.pos = s.pos.add(s.coastVel.scale(dt));
                    s.coastVel = s.coastVel.scale(Math.pow(0.45, dt));
                    s.vel = s.coastVel;
                }
                s.trailing = s.trailing && sim.stage2RecallSec < 0.09F;
                s.pushTrailSample(s.pos, sim.simTimeSec, !s.trailing || s.hidden);
                s.rollAngle += s.spinSpeed * dt;
            }
            return;
        }
        sim.stage2RecallSec = 0.0F;

        // Build straight-line / piecewise-linear homing polyline starting cleanly off the right flank!
        List<Vec3> rawWaypoints = ThousandBladesEntity.stage2Path(ownerEye, hiltOrigin, lookNow, targets);
        boolean rerouted = sim.smoothedWaypoints.size() != rawWaypoints.size();
        if (sim.smoothedWaypoints.size() != rawWaypoints.size()) {
            sim.smoothedWaypoints.clear();
            sim.smoothedWaypoints.addAll(rawWaypoints);
        } else {
            double smoothRate = -Math.expm1(-dt * 22.0);
            for (int k = 0; k < rawWaypoints.size(); k++) {
                Vec3 cur = sim.smoothedWaypoints.get(k);
                Vec3 goal = rawWaypoints.get(k);
                sim.smoothedWaypoints.set(k, k == 0 ? goal : cur.lerp(goal, smoothRate));
            }
        }

        int segCount = sim.smoothedWaypoints.size() - 1;
        double[] cumLen = new double[segCount + 1];
        cumLen[0] = 0.0;
        for (int k = 0; k < segCount; k++) {
            cumLen[k + 1] = cumLen[k] + sim.smoothedWaypoints.get(k).distanceTo(sim.smoothedWaypoints.get(k + 1));
        }
        double totalPathLen = Math.max(0.5, cumLen[segCount]);

        float deployGlobal = Mth.clamp(age / 10.0F, 0.0F, 1.0F);
        // Stable longitudinal order eliminates the end-to-start teleport and its false long trail.
        double nominalRadius = sim.radiusPerMetre / Math.sqrt(totalPathLen);
        Vec3 orbitCenter = ownerPos.add(0.0, 1.18, 0.0);
        int orbitCount = Math.min(STAGE2_ORBIT_COUNT, n);
        int lineCount = Math.max(1, n - orbitCount);

        for (int i = 0; i < n; i++) {
            ShardState s = sim.shards[i];
            s.prevPos = s.pos;
            s.hidden = false;
            s.fadeAlpha = 1.0F;

            if (i < orbitCount) {
                // 48 Self-Orbiting Double-Ring Guard Shards around the player (unmistakable in 3P/4P!)
                float oDeploy = 1.0F - (1.0F - deployGlobal) * (1.0F - deployGlobal);
                float radNow = s.orbitRadius * oDeploy;
                s.sizeFactor = 1.34F * oDeploy;
                s.fadeAlpha = smooth((oDeploy - 0.28F) / 0.64F);
                s.trailing = oDeploy > 0.72F;
                float ang = ageSec * s.orbitSpeed + s.phaseOffset;
                double lx = Math.cos(ang) * radNow;
                double lz = Math.sin(ang) * radNow;
                double ly = (s.orbitHeight * 0.55 + Math.sin(ang * 2.0) * 0.22) * oDeploy;
                double ty = ly * Math.cos(s.orbitTiltX) - lz * Math.sin(s.orbitTiltX);
                double tz = ly * Math.sin(s.orbitTiltX) + lz * Math.cos(s.orbitTiltX);
                double tx = lx * Math.cos(s.orbitTiltZ) - ty * Math.sin(s.orbitTiltZ);
                double fy = lx * Math.sin(s.orbitTiltZ) + ty * Math.cos(s.orbitTiltZ);

                Vec3 goal = (oDeploy < 0.99F)
                        ? hiltOrigin.lerp(orbitCenter.add(tx, fy, tz), oDeploy)
                        : orbitCenter.add(tx, fy, tz);
                Vec3 next = s.pos.lerp(goal, -Math.expm1(-dt * 26.0));
                Vec3 stepVel = next.subtract(s.pos).scale(1.0 / dt);
                s.vel = stepVel.lengthSqr() > 0.16 ? stepVel : lookNow.scale(10.0);
                s.pos = next;
                s.pushTrailSample(next, sim.simTimeSec, !s.trailing);
                s.rollAngle += s.spinSpeed * (1.0F + burstAmp * 2.2F) * dt;
                continue;
            }

            // 132 Staggered Straight-Line / Auto-Homing Shards (+ Explosive Radial LMB Burst!)
            int li = i - orbitCount;
            float frac = (li + 0.5F) / lineCount;
            float detachOrder = 1.0F - frac;
            float localDeploy = Mth.clamp((deployGlobal - detachOrder * 0.62F) / 0.38F, 0.0F, 1.0F);
            float deployEase = 1.0F - (1.0F - localDeploy) * (1.0F - localDeploy);

            // Tip before root. Do not show the rest of the swarm piled up inside the hand.
            s.fadeAlpha = smooth(localDeploy / 0.32F);
            double pulse = Math.sin(ageSec * 3.0 - frac * 16.0 + s.phaseOffset) * 0.15;
            // In perspective, uniform world spacing collapses the far half onto the reticle.
            // A quadratic distribution moves more detail into the foreground. Divide the
            // radius by sqrt(du/dt) to retain the same area budget per metre of path.
            double t = frac + pulse / lineCount;
            double uPath = t * (0.65 + 0.35 * t);
            double spacing = 0.65 + 0.70 * t;
            double targetArc = uPath * totalPathLen * deployEase;
            float scale = (float) (1.02 + 1.12 * t);
            s.sizeFactor = scale * (0.25F + 0.75F * deployEase) * (1.0F + burstAmp * 0.44F);

            int segIdx = 0;
            while (segIdx < segCount - 1 && targetArc > cumLen[segIdx + 1]) {
                segIdx++;
            }
            double segLen = Math.max(1e-5, cumLen[segIdx + 1] - cumLen[segIdx]);
            double segT = Mth.clamp((targetArc - cumLen[segIdx]) / segLen, 0.0, 1.0);
            Vec3 pA = sim.smoothedWaypoints.get(segIdx);
            Vec3 pB = sim.smoothedWaypoints.get(segIdx + 1);
            Vec3 tangent = pB.subtract(pA).normalize();
            // Project the camera right vector onto the path normal plane. At steep pitches
            // this avoids the sudden 90-degree flip produced by a world-up cross product.
            Vec3 lateral = hiltOrigin.subtract(ownerEye);
            lateral = lateral.subtract(lookNow.scale(lateral.dot(lookNow)));
            Vec3 ortho = lateral.subtract(tangent.scale(lateral.dot(tangent)));
            Vec3 sideA = ortho.lengthSqr() > 0.001 ? ortho.normalize() : computeBillboardSide(tangent, lookNow);
            Vec3 sideB = sideA.cross(tangent).normalize();

            double spreadA = deployEase * nominalRadius * scale * s.spreadMult / Math.sqrt(spacing);
            double spreadB = spreadA * ASPECT;
            double hoverA = Math.sin(ageSec * 2.25 + s.phaseOffset) * 0.029 * deployEase;
            double hoverB = Math.cos(ageSec * 1.85 + s.phaseOffset * 1.3) * 0.022 * deployEase;
            Vec3 goal = pA.lerp(pB, segT)
                    .add(sideA.scale(s.lateralA * spreadA + hoverA))
                    .add(sideB.scale(s.lateralB * spreadB + hoverB));

            // Radial outward explosion offset when player presses Left-Click while holding Stage 2!
            if (burstAmp > 0.001F) {
                double bd = s.burstDist * burstAmp / Math.sqrt(1.0 + s.burstDirFwd * s.burstDirFwd);
                goal = goal.add(sideA.scale(s.burstDirA * bd))
                        .add(sideB.scale(s.burstDirB * bd))
                        .add(tangent.scale(s.burstDirFwd * bd));
            }

            boolean discontinuity = rerouted || s.pos.distanceToSqr(goal) > 81.0;
            Vec3 next = deployEase < 0.999F || sim.first ? goal : s.pos.lerp(goal, -Math.expm1(-dt * 43.0));
            Vec3 stepVel = next.subtract(s.pos).scale(1.0 / dt);
            double speed = stepVel.length();
            boolean moving = speed > 1.2 && deployEase >= 0.999F && !discontinuity;
            if (moving) s.trailUntil = sim.simTimeSec + 0.14;
            s.trailing = sim.simTimeSec < s.trailUntil && !discontinuity;
            s.vel = burstAmp > 0.02F && speed > 1.0 ? stepVel : tangent.scale(14.0);
            Vec3 desired = moving ? stepVel.scale(Math.min(1.0, 26.0 / speed)) : tangent.scale(8.0);
            s.coastVel = s.coastVel.lengthSqr() < 0.01 ? desired : s.coastVel.lerp(desired, -Math.expm1(-dt * 14.0));
            s.pos = next;
            s.pushTrailSample(next, sim.simTimeSec, discontinuity || !s.trailing);
            s.rollAngle += s.spinSpeed * (1.0F + burstAmp * 3.2F) * dt;
        }
    }

    // -----------------------------------------------------------------------
    // STAGE 3 ULTIMATE: Cone burst -> Self-orbit -> 60m straight-line chaos -> Return to scabbard
    // -----------------------------------------------------------------------
    private void updateStage3(ClientShardSim sim, ThousandBladesEntity entity, float age, float ageSec, float dt,
                              Vec3 hiltOrigin, Vec3 ownerPos, List<Vec3> targets) {
        int phase = entity.getPhase();
        Vec3 orbitCenter = ownerPos.add(0.0, 1.25, 0.0);

        for (int i = 0; i < sim.shards.length; i++) {
            ShardState s = sim.shards[i];
            s.prevPos = s.pos;
            s.hidden = false;
            s.fadeAlpha = smooth(age / 2.2F);
            s.sizeFactor = 1.23F;

            if (phase == 0) {
                float t = Mth.clamp(age / (float) ThousandBladesEntity.S3_CONE_END, 0.0F, 1.0F);
                float eased = 1.0F - (float) Math.pow(1.0 - t, 2.4);
                Vec3 goal = hiltOrigin.add(s.coneDir.scale(0.8 + s.coneMaxDist * eased));
                Vec3 next = s.pos.lerp(goal, Math.min(1.0, dt * 26.0));
                s.vel = next.subtract(s.pos).scale(1.0 / dt);
                s.pos = next;
            } else if (phase == 1) {
                float ang = ageSec * s.orbitSpeed + s.phaseOffset;
                double lx = Math.cos(ang) * s.orbitRadius;
                double lz = Math.sin(ang) * s.orbitRadius;
                double ly = s.orbitHeight * 0.45 + Math.sin(ang * 2.0) * 0.35;
                double ty = ly * Math.cos(s.orbitTiltX) - lz * Math.sin(s.orbitTiltX);
                double tz = ly * Math.sin(s.orbitTiltX) + lz * Math.cos(s.orbitTiltX);
                double tx = lx * Math.cos(s.orbitTiltZ) - ty * Math.sin(s.orbitTiltZ);
                double fy = lx * Math.sin(s.orbitTiltZ) + ty * Math.cos(s.orbitTiltZ);

                Vec3 goal = orbitCenter.add(tx, fy, tz);
                Vec3 next = s.pos.lerp(goal, Math.min(1.0, dt * 10.5));
                s.vel = next.subtract(s.pos).scale(1.0 / dt);
                s.pos = next;
            } else if (phase == 2) {
                s.dashT += dt / Math.max(0.08F, s.dashDuration);
                if (s.dashT >= 1.0F) {
                    pickNext60mStraightDash(s, sim.rng, orbitCenter, targets);
                }
                Vec3 next = s.dashStart.lerp(s.dashEnd, Mth.clamp(s.dashT, 0.0F, 1.0F));
                s.vel = next.subtract(s.pos).scale(1.0 / dt);
                double spdLen = s.vel.length();
                s.coastVel = spdLen > 38.0 ? s.vel.scale(38.0 / spdLen) : s.vel;
                s.pos = next;
            } else {
                // Stage 3 finale: every shard keeps streaking forward along its own straight-line flight vector as it fades out!
                float t = Mth.clamp((age - ThousandBladesEntity.S3_STORM_END) / 16.5F, 0.0F, 1.0F);
                if (s.coastVel.lengthSqr() < 0.25) {
                    s.coastVel = s.vel.lengthSqr() > 0.25 ? s.vel : s.coneDir.scale(20.0);
                }
                s.pos = s.pos.add(s.coastVel.scale(dt));
                s.coastVel = s.coastVel.scale(Math.pow(0.40, dt));
                s.vel = s.coastVel;
                s.fadeAlpha = Mth.clamp(1.0F - t * t, 0.0F, 1.0F);
                s.hidden = s.fadeAlpha <= 0.015F;
            }
            s.rollAngle += s.spinSpeed * dt;
        }
    }

    private List<Vec3> resolveTargetPositions(ThousandBladesEntity entity, float pt) {
        String csv = entity.getTargetIdsCsv();
        List<Vec3> out = new ArrayList<>();
        if (csv == null || csv.isEmpty()) {
            return out;
        }
        String[] parts = csv.split(",");
        for (String p : parts) {
            try {
                int id = Integer.parseInt(p.trim());
                Entity e = entity.level().getEntity(id);
                if (e instanceof LivingEntity le && le.isAlive()) {
                    out.add(new Vec3(
                            Mth.lerp(pt, le.xo, le.getX()),
                            Mth.lerp(pt, le.yo, le.getY()) + le.getBbHeight() * 0.55,
                            Mth.lerp(pt, le.zo, le.getZ())
                    ));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }
}
