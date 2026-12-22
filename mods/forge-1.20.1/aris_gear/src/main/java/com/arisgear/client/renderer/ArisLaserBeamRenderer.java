package com.arisgear.client.renderer;

import com.arisgear.client.ArisSupernovaClientState;
import com.arisgear.client.ArisUltimateCameraController;
import com.arisgear.entity.ArisLaserBeamEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * 3D Volumetric Electromagnetic Laser Beam & Corridor-Following Terrain Laser Scan Renderer
 * for 3-Tier Sword of Light: Supernova (Iris + Sodium + ImmediatelyFast 100% compatible).
 *
 * v1.4.1 Upgrades:
 * - Every laser erupts strictly from the held Sword of Light barrel tip (dynamically anchored to live
 *   3rd-person captured muzzle so the beam stays physically attached to the gun barrel throughout release!).
 * - Smooth 2-stage muzzle bell-mouth expansion: leaves the narrow gun bore cleanly (keeping 1st-person crystal clear!)
 *   and blossoms immediately into full colossal beam diameter!
 * - Tier 2 Charged Super Laser scaled >= 4.2x larger (core 1.55m / mid 3.70m / outer 5.90m + 12 giant rings + twin helixes!).
 * - Tier 3 Ultimate 『光！啊！』 scaled even larger (core 2.40m / mid 5.60m / outer 8.80m) with a full
 *   beam-aligned CORRIDOR terrain laser scan sweeping along the ENTIRE laser trajectory (±18 blocks wide!)
 *   plus concentric Millennium geometric arrays projected along the path and at the epicenter!
 */
public class ArisLaserBeamRenderer extends EntityRenderer<ArisLaserBeamEntity> {
    private static final int CYL_SEGS = 16;
    private static final float CORRIDOR_DU = 2.2F;
    private static final float CORRIDOR_DV = 2.0F;
    private static final int CORRIDOR_HALF_V = 9; // ±18 blocks wide across the entire laser path (36 blocks total!)

    /**
     * Beam-aligned terrain height grid following the ENTIRE horizontal trajectory of the laser beam
     * from just ahead of the held weapon muzzle (`uMin = 2.0m`) past the impact point (`uMax = horizLen + 14.0m`).
     */
    private static final class CorridorScanCache {
        final double originX;
        final double originZ;
        final float fwdX;
        final float fwdZ;
        final float rightX;
        final float rightZ;
        final float uMin;
        final float uMax;
        final int nu;
        final int nv;
        final float[][] heights; // [nu][nv]
        final long createdMs;

        CorridorScanCache(Level level, Vec3 startW, Vec3 endW) {
            this.originX = startW.x;
            this.originZ = startW.z;
            double dx = endW.x - startW.x;
            double dz = endW.z - startW.z;
            double hLen = Math.sqrt(dx * dx + dz * dz);
            if (hLen < 1.0) {
                this.fwdX = 0.0F;
                this.fwdZ = 1.0F;
                hLen = 20.0;
            } else {
                this.fwdX = (float) (dx / hLen);
                this.fwdZ = (float) (dz / hLen);
            }
            this.rightX = -this.fwdZ;
            this.rightZ = this.fwdX;

            this.uMin = 2.0F;
            float clampedLen = (float) Mth.clamp(hLen, 16.0, 114.0);
            this.uMax = clampedLen + 14.0F;
            this.nu = Mth.clamp((int) Math.ceil((this.uMax - this.uMin) / CORRIDOR_DU) + 1, 10, 62);
            this.nv = CORRIDOR_HALF_V * 2 + 1;
            this.heights = new float[this.nu][this.nv];
            this.createdMs = System.currentTimeMillis();

            int minBuild = level.getMinBuildHeight() + 1;
            for (int iu = 0; iu < this.nu; iu++) {
                float u = this.uMin + iu * CORRIDOR_DU;
                float uFrac = Mth.clamp(u / Math.max(1.0F, clampedLen), 0.0F, 1.0F);
                double refY = Mth.lerp(uFrac, startW.y - 1.4, endW.y);
                for (int iv = 0; iv < this.nv; iv++) {
                    float v = (iv - CORRIDOR_HALF_V) * CORRIDOR_DV;
                    int wx = Mth.floor(this.originX + this.fwdX * u + this.rightX * v);
                    int wz = Mth.floor(this.originZ + this.fwdZ * u + this.rightZ * v);
                    int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, wx, wz);
                    if (topY < minBuild || Math.abs(topY - refY) > 34.0) {
                        topY = Mth.floor(refY);
                    }
                    this.heights[iu][iv] = topY + 0.09F;
                }
            }
        }

        double worldX(int iu, int iv) {
            float u = this.uMin + iu * CORRIDOR_DU;
            float v = (iv - CORRIDOR_HALF_V) * CORRIDOR_DV;
            return this.originX + this.fwdX * u + this.rightX * v;
        }

        double worldZ(int iu, int iv) {
            float u = this.uMin + iu * CORRIDOR_DU;
            float v = (iv - CORRIDOR_HALF_V) * CORRIDOR_DV;
            return this.originZ + this.fwdZ * u + this.rightZ * v;
        }

        float sampleWorldY(double wx, double wz, float fallbackY) {
            double rx = wx - this.originX;
            double rz = wz - this.originZ;
            float u = (float) (rx * this.fwdX + rz * this.fwdZ);
            float v = (float) (rx * this.rightX + rz * this.rightZ);
            int iu = Math.round((u - this.uMin) / CORRIDOR_DU);
            int iv = Math.round(v / CORRIDOR_DV) + CORRIDOR_HALF_V;
            if (iu < 0 || iu >= this.nu || iv < 0 || iv >= this.nv) {
                return fallbackY + 0.09F;
            }
            return this.heights[iu][iv];
        }
    }

    private static final Map<Integer, CorridorScanCache> SCAN_CACHE = new HashMap<>();

    public ArisLaserBeamRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    public static void clearCache() {
        SCAN_CACHE.clear();
    }

    @Override
    public boolean shouldRender(ArisLaserBeamEntity entity, Frustum frustum, double camX, double camY, double camZ) {
        return true;
    }

    @Override
    public ResourceLocation getTextureLocation(ArisLaserBeamEntity entity) {
        return new ResourceLocation("minecraft", "textures/misc/white.png");
    }

    @Override
    public void render(
            ArisLaserBeamEntity entity, float entityYaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight
    ) {
        int mode = entity.getMode();
        float life = entity.getLifetime();
        float age = entity.tickCount + partialTicks;
        if (age > life) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        int ownerId = entity.getOwnerEntityId();
        boolean ownerFirstPerson = mc.player != null
                && mc.player.getId() == ownerId
                && mc.options.getCameraType().isFirstPerson()
                && !ArisUltimateCameraController.isCameraDetached();

        // Keep beam anchored straight to the physical held Sword of Light barrel tip!
        Vec3 startW = entity.getStartPos();
        Vec3 endW = entity.getEndPos();
        boolean isLocalOwner = mc.player != null && mc.player.getId() == ownerId;

        if (mode == ArisLaserBeamEntity.MODE_CHARGED && isLocalOwner && age < life - 3.0F) {
            // Stationary-turret 60-240Hz smooth view tracking + exact FOV-matched 1P muzzle lock!
            Camera cam = mc.gameRenderer.getMainCamera();
            Vec3 camPos = cam.getPosition();
            Vector3f lookF = cam.getLookVector();
            Vec3 camLook = new Vec3(lookF.x, lookF.y, lookF.z).normalize();

            if (ownerFirstPerson) {
                startW = ArisSupernovaMuzzleRenderer.computeLiveFirstPersonMuzzleWorld(mc, partialTicks);
                Vec3 farEnd = camPos.add(camLook.scale(88.0));
                HitResult hit = entity.level().clip(new ClipContext(
                        camPos, farEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player
                ));
                double hitDist = hit.getType() == HitResult.Type.MISS ? 88.0 : camPos.distanceTo(hit.getLocation());
                endW = camPos.add(camLook.scale(Math.max(6.0, hitDist)));
            } else {
                Vec3 liveMuzzle = ArisSupernovaClientState.getRecentThirdPersonMuzzle(ownerId);
                Vec3 eye = mc.player.getEyePosition(partialTicks);
                Vec3 view = mc.player.getViewVector(partialTicks).normalize();
                if (liveMuzzle != null && liveMuzzle.distanceToSqr(eye) <= 4.5 * 4.5) {
                    startW = liveMuzzle;
                } else {
                    Vec3 right = view.cross(new Vec3(0.0, 1.0, 0.0));
                    right = right.lengthSqr() > 1.0E-4 ? right.normalize() : new Vec3(1.0, 0.0, 0.0);
                    Vec3 upVec = right.cross(view).normalize();
                    startW = eye.add(view.scale(1.85)).add(right.scale(0.48)).add(upVec.scale(-0.58));
                }
                Vec3 farEnd = eye.add(view.scale(88.0));
                HitResult hit = entity.level().clip(new ClipContext(
                        eye, farEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player
                ));
                double hitDist = hit.getType() == HitResult.Type.MISS ? 88.0 : eye.distanceTo(hit.getLocation());
                endW = eye.add(view.scale(Math.max(6.0, hitDist)));
            }
        } else if (ownerFirstPerson && isLocalOwner && age <= 6.0F) {
            // Keep Tier 1 normal shots & post-turret tails pixel-locked onto the 1st-person gun barrel tip!
            startW = ArisSupernovaMuzzleRenderer.computeLiveFirstPersonMuzzleWorld(mc, partialTicks);
        } else if (!ownerFirstPerson && ownerId >= 0) {
            Vec3 liveMuzzle = ArisSupernovaClientState.getRecentThirdPersonMuzzle(ownerId);
            if (liveMuzzle != null && liveMuzzle.distanceToSqr(startW) <= 3.5 * 3.5) {
                startW = liveMuzzle;
            }
        }
        Vec3 delta = endW.subtract(startW);
        float len = (float) delta.length();
        if (len < 0.25F) {
            return;
        }

        Vec3 entityPos = entity.getPosition(partialTicks);
        float sx = (float) (startW.x - entityPos.x);
        float sy = (float) (startW.y - entityPos.y);
        float sz = (float) (startW.z - entityPos.z);

        Vector3f dir = new Vector3f((float) delta.x / len, (float) delta.y / len, (float) delta.z / len);
        Vector3f refUp = Math.abs(dir.y) > 0.92F ? new Vector3f(1.0F, 0.0F, 0.0F) : new Vector3f(0.0F, 1.0F, 0.0F);
        Vector3f side = new Vector3f(dir).cross(refUp).normalize();
        Vector3f up = new Vector3f(side).cross(dir).normalize();

        float env;
        if (mode == ArisLaserBeamEntity.MODE_NORMAL) {
            float fade = 1.0F - Mth.clamp(age / life, 0.0F, 1.0F);
            env = (float) Math.pow(fade, 0.65);
        } else if (mode == ArisLaserBeamEntity.MODE_CHARGED) {
            float rampIn = Mth.clamp(age / 2.2F, 0.0F, 1.0F);
            float fadeOut = age < life * 0.60F ? 1.0F : Mth.clamp(1.0F - (age - life * 0.60F) / (life * 0.40F), 0.0F, 1.0F);
            env = rampIn * fadeOut * fadeOut;
        } else {
            float rampIn = Mth.clamp(age / 4.0F, 0.0F, 1.0F);
            float fadeOut = age < (life - 22.0F) ? 1.0F : Mth.clamp(1.0F - (age - (life - 22.0F)) / 22.0F, 0.0F, 1.0F);
            env = rampIn * fadeOut * fadeOut;
        }

        if (env <= 0.015F) {
            return;
        }

        Matrix4f mat = poseStack.last().pose();

        if (mode == ArisLaserBeamEntity.MODE_ULTIMATE) {
            CorridorScanCache cache = getOrBuildScanCache(entity);
            // Pass 1 (TRANSLUCENT_VEIL): Darkened obsidian-indigo ground veil along the ENTIRE traversed corridor!
            renderUltimateCorridorVeil(cache, entityPos, mat, buffer, age, env);
            // Pass 2 (SCAN_LINES): Blazing violet-white & cyan terrain ridges + circuit traces along the ENTIRE path!
            renderUltimateCorridorScanLines(cache, entityPos, mat, buffer, age, env);

            // Pass 3 (ADDITIVE_BEAM): Colossal Hyper-Beam + Corridor Scan Rails + Path & Epicenter Geometric Arrays!
            VertexConsumer addVc = buffer.getBuffer(ArisRenderTypes.ADDITIVE_BEAM);
            renderUltimateHyperBeamAndCorridorSigils(cache, entity, entityPos, mat, addVc, sx, sy, sz, dir, side, up, len, age, env, ownerFirstPerson);
            return;
        }

        VertexConsumer addVc = buffer.getBuffer(ArisRenderTypes.ADDITIVE_BEAM);
        if (mode == ArisLaserBeamEntity.MODE_NORMAL) {
            renderNormalBeam(mat, addVc, sx, sy, sz, dir, side, up, len, age, env, ownerFirstPerson);
        } else {
            renderChargedBeam(mat, addVc, sx, sy, sz, dir, side, up, len, age, env, ownerFirstPerson);
        }
    }

    // =========================================================================
    // Tier 1/2/3 Normal Rapid Laser (Clean & Crisp from Muzzle Tip)
    // =========================================================================
    private static void renderNormalBeam(
            Matrix4f mat, VertexConsumer vc,
            float sx, float sy, float sz, Vector3f dir, Vector3f side, Vector3f up,
            float len, float age, float env, boolean fpOwner
    ) {
        float rCore = 0.065F * (0.65F + 0.35F * env);
        float rGlow = 0.195F * (0.65F + 0.35F * env);
        float nearMult = fpOwner ? 0.45F : 0.85F;

        drawTaperedCylinder(mat, vc, sx, sy, sz, dir, side, up, 0.0F, len, rCore * nearMult, rCore, 255, 255, 255, Math.round(240 * env));
        drawTaperedCylinder(mat, vc, sx, sy, sz, dir, side, up, 0.0F, len, rGlow * nearMult, rGlow, 60, 232, 255, Math.round(150 * env));

        float mR = (0.14F + age * 0.045F) * (fpOwner ? 0.65F : 1.0F);
        drawRingOriented(mat, vc, sx, sy, sz, side, up, mR, 0.035F, 14, 150, 245, 255, Math.round(190 * env));
        float ex = sx + dir.x * len, ey = sy + dir.y * len, ez = sz + dir.z * len;
        drawRingOriented(mat, vc, ex, ey, ez, side, up, 0.25F + age * 0.14F, 0.06F, 16, 120, 242, 255, Math.round(210 * env));
    }

    // =========================================================================
    // Tier 2/3 Charged Super Laser — >= 4.2x LARGER Colossal Cyan-White Beam!
    // (Prev: 0.36 / 0.88 / 1.42 -> Now: 1.55 / 3.70 / 5.90 blocks radius!)
    // =========================================================================
    private static void renderChargedBeam(
            Matrix4f mat, VertexConsumer vc,
            float sx, float sy, float sz, Vector3f dir, Vector3f side, Vector3f up,
            float len, float age, float env, boolean fpOwner
    ) {
        float pulse = 0.92F + 0.10F * Mth.sin(age * 1.4F);
        // Hand-carried low-hip muzzle keeps the screen open, so let 1P Tier 2 beam bloom dramatically downrange
        // with clean semi-transparent optical density so targets & hit reactions remain clearly visible!
        float flareDist = Math.min(len * (fpOwner ? 0.44F : 0.35F), fpOwner ? 9.5F : 4.2F);

        float rCoreMuzzle = fpOwner ? 0.085F : 0.26F;
        float rMidMuzzle  = fpOwner ? 0.20F  : 0.62F;
        float rOutMuzzle  = fpOwner ? 0.34F  : 1.05F;

        float rCoreFull = (fpOwner ? 1.05F : 1.55F) * pulse;
        float rMidFull  = (fpOwner ? 2.55F : 3.70F) * pulse;
        float rOutFull  = (fpOwner ? 4.20F : 5.90F) * pulse;

        int coreA = Math.round((fpOwner ? 178.0F : 248.0F) * env);
        int midA  = Math.round((fpOwner ? 96.0F  : 172.0F) * env);
        int outA  = Math.round((fpOwner ? 44.0F  : 98.0F)  * env);

        drawBellMouthBeam(mat, vc, sx, sy, sz, dir, side, up, len, flareDist, rCoreMuzzle, rCoreFull, 255, 255, 255, coreA);
        drawBellMouthBeam(mat, vc, sx, sy, sz, dir, side, up, len, flareDist, rMidMuzzle, rMidFull, 74, 236, 255, midA);
        drawBellMouthBeam(mat, vc, sx, sy, sz, dir, side, up, len, flareDist, rOutMuzzle, rOutFull, 65, 138, 255, outA);

        // Crisp muzzle blast ring right at the barrel tip (compact in 1P!)
        drawRingOriented(mat, vc, sx + dir.x * 0.2F, sy + dir.y * 0.2F, sz + dir.z * 0.2F,
                side, up, (fpOwner ? 0.28F : 0.95F) + age * (fpOwner ? 0.015F : 0.04F), fpOwner ? 0.045F : 0.16F,
                18, 220, 250, 255, Math.round((fpOwner ? 145.0F : 220.0F) * env));

        // 12 Racing Millennium Accelerator Rings hurtling down the beam (pushed downrange in 1P so view stays clear!)
        int ringCount = 12;
        for (int i = 0; i < ringCount; i++) {
            float d = ((i * (len / ringCount) + age * 3.0F) % Math.max(6.0F, len));
            if (d < (fpOwner ? 10.5F : 2.5F)) continue;
            float bloom = Mth.clamp(d / Math.max(1.0F, flareDist), 0.35F, 1.0F);
            float rx = sx + dir.x * d, ry = sy + dir.y * d, rz = sz + dir.z * d;
            float ringR = ((fpOwner ? 1.45F : 4.25F) + (fpOwner ? 0.35F : 1.15F) * Mth.sin(i * 1.1F + age * 0.45F)) * bloom * (0.80F + 0.20F * env);
            int segs = (i % 2 == 0) ? 8 : 20;
            drawRingOriented(mat, vc, rx, ry, rz, side, up, ringR, (fpOwner ? 0.12F : 0.28F) * bloom, segs,
                    (i % 2 == 0) ? 230 : 110, 246, 255, Math.round((fpOwner ? 115.0F : 195.0F) * env));
        }

        // Twin counter-twisting helical energy ribbons orbiting the beam body!
        drawBeamHelix(mat, vc, sx, sy, sz, dir, side, up, len, flareDist, (fpOwner ? 1.25F : 3.85F) * pulse, age, 2,
                150, 244, 255, Math.round((fpOwner ? 105.0F : 175.0F) * env), fpOwner ? 10.0F : 1.5F);

        // Colossal multi-ring impact shockwave (kept 100% vivid at the enemy impact point!)
        float ex = sx + dir.x * len, ey = sy + dir.y * len, ez = sz + dir.z * len;
        drawRingOriented(mat, vc, ex, ey, ez, side, up, 3.2F + age * 0.65F, 0.48F, 28, 165, 248, 255, Math.round(215 * env));
        drawRingOriented(mat, vc, ex, ey, ez, new Vector3f(1, 0, 0), new Vector3f(0, 0, 1), 4.2F + age * 0.78F, 0.60F, 32, 95, 228, 255, Math.round(180 * env));
    }

    // =========================================================================
    // Tier 3 Ultimate 『光！啊！』 — World-Shattering Hyper-Beam + Corridor Laser Scan!
    // =========================================================================
    private static void renderUltimateHyperBeamAndCorridorSigils(
            CorridorScanCache cache, ArisLaserBeamEntity entity, Vec3 entityPos,
            Matrix4f mat, VertexConsumer vc,
            float sx, float sy, float sz, Vector3f dir, Vector3f side, Vector3f up,
            float len, float age, float env, boolean fpOwner
    ) {
        float pulse = 0.93F + 0.09F * Mth.sin(age * 1.15F);
        float flareDist = Math.min(len * 0.35F, fpOwner ? 6.2F : 5.0F);

        // 1. Colossal 3-shell hyper-beam emerging straight from the held weapon tip and blossoming to 17.6m wide!
        float rCoreMuzzle = fpOwner ? 0.16F : 0.32F;
        float rMidMuzzle  = fpOwner ? 0.36F : 0.78F;
        float rOutMuzzle  = fpOwner ? 0.62F : 1.35F;

        drawBellMouthBeam(mat, vc, sx, sy, sz, dir, side, up, len, flareDist, rCoreMuzzle, 2.40F * pulse, 255, 255, 255, Math.round(252 * env));
        drawBellMouthBeam(mat, vc, sx, sy, sz, dir, side, up, len, flareDist, rMidMuzzle,  5.60F * pulse, 110, 236, 255, Math.round(178 * env));
        drawBellMouthBeam(mat, vc, sx, sy, sz, dir, side, up, len, flareDist, rOutMuzzle,  8.80F * pulse, 148, 128, 255, Math.round(102 * env));

        // 2. Wide V-shaped sweeping laser scan wings fanning left & right across the corridor edges!
        float sweepAngle = 0.20F + 0.36F * Mth.clamp(age / 22.0F, 0.0F, 1.0F) + 0.06F * Mth.sin(age * 0.28F);
        float wingLen = Math.min(len * 0.96F, 68.0F);
        for (int sign : new int[]{-1, 1}) {
            float cs = Mth.cos(sweepAngle);
            float sn = Mth.sin(sweepAngle) * sign;
            Vector3f wingDir = new Vector3f(
                    dir.x * cs + side.x * sn,
                    dir.y * cs + side.y * sn,
                    dir.z * cs + side.z * sn
            ).normalize();
            Vector3f wingSide = new Vector3f(wingDir).cross(up).normalize();
            float off = fpOwner ? 5.2F : 1.8F;
            float wsx = sx + dir.x * off;
            float wsy = sy + dir.y * off;
            float wsz = sz + dir.z * off;
            drawRibbonQuad(mat, vc, wsx, wsy, wsz,
                    wsx + wingDir.x * wingLen, wsy + wingDir.y * wingLen, wsz + wingDir.z * wingLen,
                    wingSide, 0.45F, 5.4F, 238, 240, 255, Math.round(165 * env), 155, 178, 255, Math.round(30 * env));
            drawRibbonQuad(mat, vc, wsx, wsy, wsz,
                    wsx + wingDir.x * wingLen, wsy + wingDir.y * wingLen, wsz + wingDir.z * wingLen,
                    wingSide, 0.18F, 1.8F, 255, 255, 255, Math.round(220 * env), 165, 242, 255, Math.round(72 * env));
        }

        // 3. 16 Colossal Rotating Millennium Accelerator Rings hurtling down the hyper-beam!
        int ringCount = 16;
        for (int i = 0; i < ringCount; i++) {
            float d = ((i * (len / ringCount) + age * 3.6F) % Math.max(8.0F, len));
            if (d < (fpOwner ? 5.6F : 2.8F)) continue;
            float bloom = Mth.clamp(d / Math.max(1.0F, flareDist), 0.35F, 1.0F);
            float rx = sx + dir.x * d, ry = sy + dir.y * d, rz = sz + dir.z * d;
            float rRing = (6.6F + 1.8F * Mth.sin(i * 0.9F + age * 0.35F)) * bloom * (0.82F + 0.18F * env);
            int segs = (i % 2 == 0) ? 6 : 16;
            drawRingOriented(mat, vc, rx, ry, rz, side, up, rRing, 0.34F * bloom, segs,
                    (i % 2 == 0) ? 242 : 120, (i % 2 == 0) ? 236 : 238, 255, Math.round(195 * env));
        }

        // Twin high-voltage helix ribbons orbiting the hyper-beam
        drawBeamHelix(mat, vc, sx, sy, sz, dir, side, up, len, flareDist, 6.1F * pulse, age * 1.25F, 3,
                205, 222, 255, Math.round(165 * env), fpOwner ? 5.5F : 2.0F);

        // 4. Corridor-Following Ground Scan Elements along the ENTIRE trajectory!
        float scanReachU = Mth.clamp((age / 18.0F) * (cache.uMax + 6.0F), 10.0F, cache.uMax + 6.0F);
        float waveU = cache.uMin + ((age * 4.2F) % Math.max(16.0F, cache.uMax - cache.uMin + 8.0F));

        // 4a. Blazing transverse laser scanner bar racing along the ground underneath the ENTIRE beam path!
        if (waveU <= scanReachU) {
            int waveIu = Mth.clamp(Math.round((waveU - cache.uMin) / CORRIDOR_DU), 0, cache.nu - 1);
            Vector3f fwdVec = new Vector3f(cache.fwdX, 0.0F, cache.fwdZ);
            for (int iv = 0; iv < cache.nv - 1; iv++) {
                float x0 = (float) (cache.worldX(waveIu, iv) - entityPos.x);
                float z0 = (float) (cache.worldZ(waveIu, iv) - entityPos.z);
                float y0 = cache.heights[waveIu][iv] - (float) entityPos.y + 0.18F;
                float x1 = (float) (cache.worldX(waveIu, iv + 1) - entityPos.x);
                float z1 = (float) (cache.worldZ(waveIu, iv + 1) - entityPos.z);
                float y1 = cache.heights[waveIu][iv + 1] - (float) entityPos.y + 0.18F;
                float edgeDist = Math.abs((iv + 0.5F - CORRIDOR_HALF_V) / (float) CORRIDOR_HALF_V);
                float edgeFade = 1.0F - edgeDist * edgeDist * 0.65F;
                int a = Math.round(225 * env * edgeFade);
                drawRibbonQuad(mat, vc, x0, y0, z0, x1, y1, z1, fwdVec, 0.65F, 0.65F,
                        245, 250, 255, a, 245, 250, 255, a);
            }
        }

        // 4b. Dual glowing boundary scan-rails along the left & right edges of the traversed corridor!
        Vector3f rightVec = new Vector3f(cache.rightX, 0.0F, cache.rightZ);
        for (int sideIv : new int[]{1, cache.nv - 2}) {
            for (int iu = 0; iu < cache.nu - 1; iu++) {
                float u0 = cache.uMin + iu * CORRIDOR_DU;
                if (u0 > scanReachU) break;
                float x0 = (float) (cache.worldX(iu, sideIv) - entityPos.x);
                float z0 = (float) (cache.worldZ(iu, sideIv) - entityPos.z);
                float y0 = cache.heights[iu][sideIv] - (float) entityPos.y + 0.15F;
                float x1 = (float) (cache.worldX(iu + 1, sideIv) - entityPos.x);
                float z1 = (float) (cache.worldZ(iu + 1, sideIv) - entityPos.z);
                float y1 = cache.heights[iu + 1][sideIv] - (float) entityPos.y + 0.15F;
                float waveBoost = Mth.clamp(1.0F - Math.abs(u0 - waveU) / 8.0F, 0.0F, 1.0F);
                int a = Math.round((135.0F + 95.0F * waveBoost) * env);
                drawRibbonQuad(mat, vc, x0, y0, z0, x1, y1, z1, rightVec, 0.24F, 0.24F,
                        155, 232, 255, a, 195, 200, 255, a);
            }
        }

        // 4c. Projected Millennium Geometric Arrays spaced along the traversed beam corridor!
        float rot1 = age * 0.045F;
        float rot2 = -age * 0.068F;
        float pathLen = cache.uMax - 14.0F;
        int midCheckpoints = Mth.clamp((int) (pathLen / 24.0F), 1, 4);
        for (int cp = 1; cp <= midCheckpoints; cp++) {
            float u = (pathLen * cp) / (midCheckpoints + 1.0F);
            if (u > scanReachU) continue;
            float cpGrow = Mth.clamp((scanReachU - u) / 14.0F, 0.0F, 1.0F);
            double cx = cache.originX + cache.fwdX * u;
            double cz = cache.originZ + cache.fwdZ * u;
            drawRingXZConformed(mat, vc, cache, entityPos, cx, cz, 7.5F * cpGrow, 0.34F, 28, rot1 + cp, 235, 240, 255, Math.round(195 * env));
            drawRingXZConformed(mat, vc, cache, entityPos, cx, cz, 12.8F * cpGrow, 0.26F, 36, rot2 - cp, 138, 228, 255, Math.round(155 * env));
        }

        // 4d. Colossal 4-Ring Concentric Millennium Geometric Circle + 16 Radial Spokes at Impact Epicenter (Ref Image 1!)
        Vec3 endW = entity.getEndPos();
        float gx = (float) (endW.x - entityPos.x);
        float gz = (float) (endW.z - entityPos.z);
        float gy = cache.sampleWorldY(endW.x, endW.z, (float) endW.y) - (float) entityPos.y + 0.16F;

        float expand = Mth.clamp(age / 18.0F, 0.0F, 1.0F);
        float smoothExp = 1.0F - (1.0F - expand) * (1.0F - expand);

        drawRingXZConformed(mat, vc, cache, entityPos, endW.x, endW.z, 4.8F * smoothExp, 0.45F, 32, rot1, 255, 252, 255, Math.round(235 * env));
        drawRingXZConformed(mat, vc, cache, entityPos, endW.x, endW.z, 9.6F * smoothExp, 0.50F, 36, rot2, 225, 232, 255, Math.round(220 * env));
        drawRingXZConformed(mat, vc, cache, entityPos, endW.x, endW.z, 14.5F * smoothExp, 0.38F, 40, rot1 * 0.7F, 140, 234, 255, Math.round(190 * env));
        drawRingXZConformed(mat, vc, cache, entityPos, endW.x, endW.z, 17.5F * smoothExp, 0.30F, 44, rot2 * 0.5F, 165, 148, 255, Math.round(155 * env));

        for (int k = 0; k < 16; k++) {
            float a = (float) (k * Math.PI * 2.0 / 16.0) + rot1;
            float r0 = (k % 2 == 0 ? 4.8F : 9.6F) * smoothExp;
            float r1 = (k % 2 == 0 ? 17.5F : 14.5F) * smoothExp;
            double wx0 = endW.x + Mth.cos(a) * r0, wz0 = endW.z + Mth.sin(a) * r0;
            double wx1 = endW.x + Mth.cos(a) * r1, wz1 = endW.z + Mth.sin(a) * r1;
            float y0 = cache.sampleWorldY(wx0, wz0, (float) endW.y) - (float) entityPos.y + 0.16F;
            float y1 = cache.sampleWorldY(wx1, wz1, (float) endW.y) - (float) entityPos.y + 0.16F;
            Vector3f perp = new Vector3f(-Mth.sin(a), 0.0F, Mth.cos(a));
            drawRibbonQuad(mat, vc,
                    (float) (wx0 - entityPos.x), y0, (float) (wz0 - entityPos.z),
                    (float) (wx1 - entityPos.x), y1, (float) (wz1 - entityPos.z),
                    perp, 0.15F, 0.11F,
                    245, 246, 255, Math.round(215 * env),
                    135, 226, 255, Math.round(155 * env));
        }

        // Tall incandescent sky discharge spire at impact epicenter
        drawTaperedCylinder(mat, vc, gx, gy, gz, new Vector3f(0, 1, 0), new Vector3f(1, 0, 0), new Vector3f(0, 0, 1),
                0.0F, 52.0F, 2.2F * smoothExp, 0.35F, 240, 248, 255, Math.round(190 * env));
    }

    /**
     * Pass 1 (TRANSLUCENT_VEIL): Dark obsidian-indigo ground contrast shroud hugging EVERY traversed terrain block
     * along the 36-block-wide corridor following the entire laser trajectory!
     */
    private static void renderUltimateCorridorVeil(
            CorridorScanCache cache, Vec3 entityPos, Matrix4f mat, MultiBufferSource buffer, float age, float env
    ) {
        float scanReachU = Mth.clamp((age / 18.0F) * (cache.uMax + 6.0F), 10.0F, cache.uMax + 6.0F);
        VertexConsumer vc = buffer.getBuffer(ArisRenderTypes.TRANSLUCENT_VEIL);

        for (int iu = 0; iu < cache.nu - 1; iu++) {
            float uMid = cache.uMin + (iu + 0.5F) * CORRIDOR_DU;
            if (uMid > scanReachU) break;
            float frontFade = Mth.clamp((scanReachU - uMid) / 6.0F, 0.0F, 1.0F);
            float endFade = 1.0F - Mth.clamp((uMid - (cache.uMax - 8.0F)) / 8.0F, 0.0F, 1.0F);

            for (int iv = 0; iv < cache.nv - 1; iv++) {
                float vNorm = Math.abs(((iv + 0.5F) - CORRIDOR_HALF_V) / (float) CORRIDOR_HALF_V);
                float sideFade = 1.0F - Mth.clamp((vNorm - 0.62F) / 0.38F, 0.0F, 1.0F);
                int a = Math.round(152.0F * env * frontFade * endFade * sideFade);
                if (a <= 4) continue;

                float x00 = (float) (cache.worldX(iu, iv) - entityPos.x);
                float z00 = (float) (cache.worldZ(iu, iv) - entityPos.z);
                float y00 = cache.heights[iu][iv] - (float) entityPos.y;

                float x10 = (float) (cache.worldX(iu + 1, iv) - entityPos.x);
                float z10 = (float) (cache.worldZ(iu + 1, iv) - entityPos.z);
                float y10 = cache.heights[iu + 1][iv] - (float) entityPos.y;

                float x11 = (float) (cache.worldX(iu + 1, iv + 1) - entityPos.x);
                float z11 = (float) (cache.worldZ(iu + 1, iv + 1) - entityPos.z);
                float y11 = cache.heights[iu + 1][iv + 1] - (float) entityPos.y;

                float x01 = (float) (cache.worldX(iu, iv + 1) - entityPos.x);
                float z01 = (float) (cache.worldZ(iu, iv + 1) - entityPos.z);
                float y01 = cache.heights[iu][iv + 1] - (float) entityPos.y;

                vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x00, y00, z00).color(8, 6, 22, a).endVertex();
                vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x10, y10, z10).color(8, 6, 22, a).endVertex();
                vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x11, y11, z11).color(8, 6, 22, a).endVertex();
                vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x01, y01, z01).color(8, 6, 22, a).endVertex();
            }
        }
    }

    /**
     * Pass 2 (SCAN_LINES): Blazing violet-white & electric-cyan terrain elevation ridges, longitudinal circuit traces,
     * and sweeping scanner wave illumination following the ENTIRE laser trajectory!
     */
    private static void renderUltimateCorridorScanLines(
            CorridorScanCache cache, Vec3 entityPos, Matrix4f mat, MultiBufferSource buffer, float age, float env
    ) {
        float scanReachU = Mth.clamp((age / 18.0F) * (cache.uMax + 6.0F), 10.0F, cache.uMax + 6.0F);
        float waveU = cache.uMin + ((age * 4.2F) % Math.max(16.0F, cache.uMax - cache.uMin + 8.0F));
        VertexConsumer vc = buffer.getBuffer(ArisRenderTypes.SCAN_LINES);

        for (int iu = 0; iu < cache.nu - 1; iu++) {
            float u = cache.uMin + iu * CORRIDOR_DU;
            if (u > scanReachU) break;
            float frontFade = Mth.clamp((scanReachU - u) / 5.0F, 0.0F, 1.0F);
            float endFade = 1.0F - Mth.clamp((u - (cache.uMax - 7.0F)) / 7.0F, 0.0F, 1.0F);
            float waveBoost = Mth.clamp(1.0F - Math.abs(u - waveU) / 5.5F, 0.0F, 1.0F);

            for (int iv = 0; iv < cache.nv - 1; iv++) {
                float vNorm = Math.abs((iv - CORRIDOR_HALF_V) / (float) CORRIDOR_HALF_V);
                float sideFade = 1.0F - Mth.clamp((vNorm - 0.68F) / 0.32F, 0.0F, 1.0F);
                float fade = env * frontFade * endFade * sideFade;
                if (fade <= 0.04F) continue;

                float x00 = (float) (cache.worldX(iu, iv) - entityPos.x);
                float z00 = (float) (cache.worldZ(iu, iv) - entityPos.z);
                float y00 = cache.heights[iu][iv] - (float) entityPos.y + 0.07F;

                float x10 = (float) (cache.worldX(iu + 1, iv) - entityPos.x);
                float z10 = (float) (cache.worldZ(iu + 1, iv) - entityPos.z);
                float y10 = cache.heights[iu + 1][iv] - (float) entityPos.y + 0.07F;

                float x01 = (float) (cache.worldX(iu, iv + 1) - entityPos.x);
                float z01 = (float) (cache.worldZ(iu, iv + 1) - entityPos.z);
                float y01 = cache.heights[iu][iv + 1] - (float) entityPos.y + 0.07F;

                boolean ridgeU = Math.abs(y10 - y00) >= 0.45F;
                boolean ridgeV = Math.abs(y01 - y00) >= 0.45F;
                boolean circuitU = ((iv & 1) == 0) && (((iu + iv * 3) & 3) != 0);
                boolean circuitV = ((iu & 1) == 0) && (((iu * 5 + iv) & 3) != 0);

                if (ridgeU || circuitU || waveBoost > 0.25F) {
                    float intensity = Math.min(1.0F, (ridgeU ? 0.98F : 0.48F) + waveBoost * 0.65F);
                    int a = Math.round(240.0F * fade * intensity);
                    int r = (ridgeU || waveBoost > 0.35F) ? 245 : 172;
                    int g = (ridgeU || waveBoost > 0.35F) ? 242 : 186;
                    if (a > 6) {
                        emitLine(mat, vc, x00, y00, z00, x10, y10, z10, r, g, 255, a);
                    }
                }
                if (ridgeV || circuitV || waveBoost > 0.25F) {
                    float intensity = Math.min(1.0F, (ridgeV ? 0.98F : 0.48F) + waveBoost * 0.65F);
                    int a = Math.round(240.0F * fade * intensity);
                    int r = (ridgeV || waveBoost > 0.35F) ? 230 : 118;
                    int g = (ridgeV || waveBoost > 0.35F) ? 248 : 228;
                    if (a > 6) {
                        emitLine(mat, vc, x00, y00, z00, x01, y01, z01, r, g, 255, a);
                    }
                }
            }
        }
    }

    private static CorridorScanCache getOrBuildScanCache(ArisLaserBeamEntity entity) {
        int id = entity.getId();
        CorridorScanCache cached = SCAN_CACHE.get(id);
        if (cached != null) {
            return cached;
        }
        if (SCAN_CACHE.size() > 16) {
            long now = System.currentTimeMillis();
            Iterator<Map.Entry<Integer, CorridorScanCache>> it = SCAN_CACHE.entrySet().iterator();
            while (it.hasNext()) {
                if (now - it.next().getValue().createdMs > 15_000L) {
                    it.remove();
                }
            }
        }
        CorridorScanCache fresh = new CorridorScanCache(entity.level(), entity.getStartPos(), entity.getEndPos());
        SCAN_CACHE.put(id, fresh);
        return fresh;
    }

    // =========================================================================
    // Geometry Helpers
    // =========================================================================

    /**
     * 2-stage bell-mouth laser cylinder: erupts cleanly from narrow gun bore (`0 -> flareDist`)
     * and blossoms smoothly into colossal full-width laser (`flareDist -> len`)!
     */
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

            float ox0 = side.x * c0 + up.x * s0;
            float oy0 = side.y * c0 + up.y * s0;
            float oz0 = side.z * c0 + up.z * s0;
            float ox1 = side.x * c1 + up.x * s1;
            float oy1 = side.y * c1 + up.y * s1;
            float oz1 = side.z * c1 + up.z * s1;

            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), ax + ox0 * rStart, ay + oy0 * rStart, az + oz0 * rStart).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), ax + ox1 * rStart, ay + oy1 * rStart, az + oz1 * rStart).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), bx + ox1 * rEnd, by + oy1 * rEnd, bz + oz1 * rEnd).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), bx + ox0 * rEnd, by + oy0 * rEnd, bz + oz0 * rEnd).color(r, g, b, a).endVertex();
        }
    }

    private static void drawBeamHelix(
            Matrix4f mat, VertexConsumer vc,
            float sx, float sy, float sz, Vector3f dir, Vector3f side, Vector3f up,
            float len, float flareDist, float fullRadius, float age, int strands,
            int r, int g, int b, int a, float startSkip
    ) {
        if (a <= 4 || len <= startSkip + 2.0F) return;
        int steps = Mth.clamp((int) ((len - startSkip) / 1.8F), 10, 48);
        float ribbonHW = fullRadius * 0.085F;
        for (int st = 0; st < strands; st++) {
            float phaseOff = (float) (Math.PI * 2.0 * st / strands);
            for (int i = 0; i < steps; i++) {
                float d0 = Mth.lerp(i / (float) steps, startSkip, len);
                float d1 = Mth.lerp((i + 1) / (float) steps, startSkip, len);
                float r0 = fullRadius * Mth.clamp(d0 / Math.max(1.0F, flareDist), 0.25F, 1.0F);
                float r1 = fullRadius * Mth.clamp(d1 / Math.max(1.0F, flareDist), 0.25F, 1.0F);
                float ang0 = d0 * 0.34F - age * 0.55F + phaseOff;
                float ang1 = d1 * 0.34F - age * 0.55F + phaseOff;
                float c0 = Mth.cos(ang0), s0 = Mth.sin(ang0);
                float c1 = Mth.cos(ang1), s1 = Mth.sin(ang1);

                float x0 = sx + dir.x * d0 + (side.x * c0 + up.x * s0) * r0;
                float y0 = sy + dir.y * d0 + (side.y * c0 + up.y * s0) * r0;
                float z0 = sz + dir.z * d0 + (side.z * c0 + up.z * s0) * r0;

                float x1 = sx + dir.x * d1 + (side.x * c1 + up.x * s1) * r1;
                float y1 = sy + dir.y * d1 + (side.y * c1 + up.y * s1) * r1;
                float z1 = sz + dir.z * d1 + (side.z * c1 + up.z * s1) * r1;

                Vector3f radial = new Vector3f(side.x * c0 + up.x * s0, side.y * c0 + up.y * s0, side.z * c0 + up.z * s0);
                drawRibbonQuad(mat, vc, x0, y0, z0, x1, y1, z1, radial, ribbonHW, ribbonHW, r, g, b, a, r, g, b, a);
            }
        }
    }

    private static void drawRingOriented(
            Matrix4f mat, VertexConsumer vc,
            float cx, float cy, float cz, Vector3f u, Vector3f v,
            float radius, float halfThick, int segs, int r, int g, int b, int a
    ) {
        if (a <= 4) return;
        float rIn = Math.max(0.02F, radius - halfThick);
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

    private static void drawRingXZConformed(
            Matrix4f mat, VertexConsumer vc, CorridorScanCache cache, Vec3 entityPos,
            double centerWX, double centerWZ, float radius, float halfThick, int segs, float rot,
            int r, int g, int b, int a
    ) {
        if (a <= 4 || radius < 0.25F) return;
        float rIn = Math.max(0.05F, radius - halfThick);
        float rOut = radius + halfThick;
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (Math.PI * 2.0 * i / segs) + rot;
            float a1 = (float) (Math.PI * 2.0 * (i + 1) / segs) + rot;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

            double wx0i = centerWX + c0 * rIn,  wz0i = centerWZ + s0 * rIn;
            double wx0o = centerWX + c0 * rOut, wz0o = centerWZ + s0 * rOut;
            double wx1o = centerWX + c1 * rOut, wz1o = centerWZ + s1 * rOut;
            double wx1i = centerWX + c1 * rIn,  wz1i = centerWZ + s1 * rIn;

            float y0 = cache.sampleWorldY(wx0o, wz0o, (float) entityPos.y) - (float) entityPos.y + 0.16F;
            float y1 = cache.sampleWorldY(wx1o, wz1o, (float) entityPos.y) - (float) entityPos.y + 0.16F;

            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), (float) (wx0i - entityPos.x), y0, (float) (wz0i - entityPos.z)).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), (float) (wx0o - entityPos.x), y0, (float) (wz0o - entityPos.z)).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), (float) (wx1o - entityPos.x), y1, (float) (wz1o - entityPos.z)).color(r, g, b, a).endVertex();
            vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), (float) (wx1i - entityPos.x), y1, (float) (wz1i - entityPos.z)).color(r, g, b, a).endVertex();
        }
    }

    private static void drawRibbonQuad(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, float z0, float x1, float y1, float z1,
            Vector3f perp, float hw0, float hw1,
            int r0, int g0, int b0, int a0,
            int r1, int g1, int b1, int a1
    ) {
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0 - perp.x * hw0, y0 - perp.y * hw0, z0 - perp.z * hw0).color(r0, g0, b0, a0).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0 + perp.x * hw0, y0 + perp.y * hw0, z0 + perp.z * hw0).color(r0, g0, b0, a0).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1 + perp.x * hw1, y1 + perp.y * hw1, z1 + perp.z * hw1).color(r1, g1, b1, a1).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1 - perp.x * hw1, y1 - perp.y * hw1, z1 - perp.z * hw1).color(r1, g1, b1, a1).endVertex();
    }

    private static void emitLine(
            Matrix4f mat, VertexConsumer vc,
            float x0, float y0, float z0, float x1, float y1, float z1,
            int r, int g, int b, int a
    ) {
        float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        float inv = 1.0F / Math.max(1e-4F, Mth.sqrt(dx * dx + dy * dy + dz * dz));
        float nx = dx * inv, ny = dy * inv, nz = dz * inv;
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x0, y0, z0).color(r, g, b, a).normal(nx, ny, nz).endVertex();
        vc.vertex(com.arisgear.client.renderer.VertexMatrices.of(mat), x1, y1, z1).color(r, g, b, a).normal(nx, ny, nz).endVertex();
    }
}
