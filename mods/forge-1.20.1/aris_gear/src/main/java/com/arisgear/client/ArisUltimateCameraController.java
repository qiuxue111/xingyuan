package com.arisgear.client;

import com.arisgear.ArisGearMod;
import com.arisgear.entity.ArisLaserBeamEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Toggleable Aerial Cinematic Camera Mode (default ON) for Sword of Light: Supernova Tier 3 Ultimate 『光！啊！』:
 * - Detaches the camera smoothly upward into a soaring orbital sky vantage (+26m high, -18m back, +7.5m side)
 *   whenever the local player unleashes Sword of Light's Ultimate so the full 1,000m volumetric beam,
 *   nuclear halftone ground, tactical shockwave rings, & Blue Laser Barrier are clearly visible from above!
 * - Keeps live turret-aim control responsive while gliding smoothly with a subtle cinema crane arc.
 * - Includes automatic ceiling/cavern collision pullback so firing indoors never clips inside solid blocks.
 * - Persists user ON/OFF preference cleanly in `config/aris_gear_client.properties` (toggled via [K] or `/ariscam`).
 * - Scoped exclusively to Sword of Light: Supernova Ultimate (does not affect other weapons).
 */
public final class ArisUltimateCameraController {
    public record CameraPose(double x, double y, double z, float yaw, float pitch, float roll, float blend) {
    }

    private static final String CONFIG_FILE = "aris_gear_client.properties";
    private static final String PROP_CINEMATIC = "supernova_ultimate_cinematic_camera";
    private static final int AFTERMATH_HOLD_TICKS = 34; // 1.7s post-barrier scenic sky linger

    private static boolean configLoaded = false;
    private static boolean enabled = true; // Default ON as requested!

    private static boolean sequenceActive = false;
    private static int aftermathTicksLeft = 0;
    private static int sequenceTicks = 0;
    private static float smoothedYawDeg = 0.0F;
    private static float blend = 0.0F;
    private static float prevBlend = 0.0F;
    private static long lastFrameNs = 0L;

    // Last computed sky pose so ease-out stays buttery smooth even after barrier expires!
    private static Vec3 lastSkyPos = Vec3.ZERO;
    private static float lastSkyYaw = 0.0F;
    private static float lastSkyPitch = 42.0F;
    private static boolean hasLastSkyPose = false;

    private ArisUltimateCameraController() {
    }

    public static boolean isEnabled() {
        ensureConfigLoaded();
        return ArisVfxSettings.ultCinematicCamera();
    }

    public static void setEnabled(boolean value, LocalPlayer player) {
        ensureConfigLoaded();
        enabled = value;
        saveConfig();
        ArisVfxSettings.setUltCinematicCamera(value);
        if (!enabled) {
            sequenceActive = false;
            aftermathTicksLeft = 0;
            blend = 0.0F;
            prevBlend = 0.0F;
            hasLastSkyPose = false;
        }
        if (player != null) {
            player.displayClientMessage(Component.translatable(
                    enabled ? "message.aris_gear.cinematic_on" : "message.aris_gear.cinematic_off"
            ), true);
        }
    }

    public static void toggleEnabled(LocalPlayer player) {
        setEnabled(!isEnabled(), player);
    }

    /**
     * True whenever the aerial cinematic camera is detached from the player's normal POV (blend > 2%).
     * Used to hide 1st-person hands and render the player's full 3rd-person body + 17m colossal laser!
     */
    public static boolean isCameraDetached() {
        return isEnabled() && (blend > 0.02F || prevBlend > 0.02F);
    }

    public static void reset() {
        sequenceActive = false;
        aftermathTicksLeft = 0;
        sequenceTicks = 0;
        blend = 0.0F;
        prevBlend = 0.0F;
        hasLastSkyPose = false;
        lastFrameNs = 0L;
    }

    public static void tick(Minecraft mc) {
        boolean activeEnabled = isEnabled();
        LocalPlayer player = mc.player;
        if (!activeEnabled || player == null || mc.level == null || !player.isAlive()) {
            sequenceActive = false;
            aftermathTicksLeft = 0;
            prevBlend = blend;
            blend = Math.max(0.0F, blend - 0.14F);
            if (blend <= 0.001F) {
                hasLastSkyPose = false;
            }
            return;
        }

        ArisSupernovaClientState.BarrierVisual bv = ArisSupernovaClientState.getBarrier(player.getId());
        boolean ultFiring = bv != null && bv.mode == ArisLaserBeamEntity.MODE_ULTIMATE;

        if (ultFiring) {
            if (!sequenceActive) {
                sequenceActive = true;
                sequenceTicks = 0;
                smoothedYawDeg = player.getYRot();
                hasLastSkyPose = false;
            } else {
                sequenceTicks++;
                // Smoothly follow player turret yaw so sweeping the laser glides gracefully from the sky!
                smoothedYawDeg = Mth.rotLerp(0.14F, smoothedYawDeg, player.getYRot());
            }
            aftermathTicksLeft = AFTERMATH_HOLD_TICKS;
        } else if (aftermathTicksLeft > 0) {
            aftermathTicksLeft--;
            sequenceTicks++;
            smoothedYawDeg = Mth.rotLerp(0.06F, smoothedYawDeg, player.getYRot());
        } else {
            sequenceActive = false;
        }

        prevBlend = blend;
        if (sequenceActive || aftermathTicksLeft > 0) {
            // Crisp 0.42s swoop ascent into the sky right on ignition!
            blend = Math.min(1.0F, blend + 0.125F);
        } else {
            // Silky 0.65s descent back into normal 1P/3P POV!
            blend = Math.max(0.0F, blend - 0.075F);
            if (blend <= 0.001F) {
                hasLastSkyPose = false;
            }
        }
    }

    /**
     * Computes smooth sky-detached camera override for ArisCameraMixin.
     * Returns null when cinematic mode is disabled or completely inactive.
     */
    public static CameraPose computeOverride(Camera camera, Entity entity, float partialTick) {
        if (!isEnabled()) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || entity != player) {
            return null;
        }

        float rawBlend = Mth.lerp(partialTick, prevBlend, blend);
        if (rawBlend <= 0.002F) {
            return null;
        }
        // Smoothstep cubic easing for zero harsh camera jerks
        float smooth = rawBlend * rawBlend * (3.0F - 2.0F * rawBlend);

        Vec3 normalPos = camera.getPosition();
        float normalYaw = camera.getYRot();
        float normalPitch = camera.getXRot();

        Vec3 playerPos = player.getPosition(partialTick);
        float liveYaw = Mth.rotLerp(0.18F, smoothedYawDeg, Mth.rotLerp(partialTick, player.yRotO, player.getYRot()));
        float playerPitch = Mth.lerp(partialTick, player.xRotO, player.getXRot());

        // Gentle cinematic orbital crane drift (+14 degrees across 4.5s)
        float timeSec = (sequenceTicks + partialTick) * 0.05F;
        float orbitDriftDeg = Mth.clamp(timeSec * 3.2F, 0.0F, 16.0F);
        float camBaseYawDeg = liveYaw + orbitDriftDeg;
        float yawRad = camBaseYawDeg * Mth.DEG_TO_RAD;

        // Horizontal firing direction (+Z at yaw=0, -X at yaw=+90 -> Minecraft standard Vec3.directionFromRotation)
        Vec3 fwdXZ = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad)).normalize();
        Vec3 rightXZ = new Vec3(-fwdXZ.z, 0.0, fwdXZ.x); // Player's right side

        // Target sky vantage: +24 blocks high, 17 blocks behind, 6.5 blocks to the right (clean balanced orbital framing!)
        Vec3 desiredSkyPos = playerPos
                .add(0.0, 24.0, 0.0)
                .add(fwdXZ.scale(-17.0))
                .add(rightXZ.scale(6.5));

        // Cave / roof safety check so camera never clips inside solid blocks!
        Vec3 rayStart = playerPos.add(0.0, player.getEyeHeight() + 0.5, 0.0);
        HitResult clip = mc.level.clip(new ClipContext(
                rayStart, desiredSkyPos, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player
        ));
        Vec3 safeSkyPos = desiredSkyPos;
        if (clip.getType() == HitResult.Type.BLOCK) {
            Vec3 hitLoc = clip.getLocation();
            Vec3 toCam = hitLoc.subtract(rayStart);
            double d = toCam.length();
            if (d > 2.2) {
                safeSkyPos = rayStart.add(toCam.scale((d - 0.85) / d));
            } else {
                safeSkyPos = rayStart.add(0.0, 1.5, 0.0);
            }
        }

        // Aim focal point ~22 blocks down the live laser corridor so BOTH player & colossal beam fill the frame!
        float aimYawRad = Mth.rotLerp(partialTick, player.yRotO, player.getYRot()) * Mth.DEG_TO_RAD;
        Vec3 liveFwdXZ = new Vec3(-Mth.sin(aimYawRad), 0.0, Mth.cos(aimYawRad)).normalize();
        double verticalAimBias = Mth.clamp(-Mth.sin(playerPitch * Mth.DEG_TO_RAD) * 14.0, -4.0, 14.0);
        Vec3 lookTarget = playerPos
                .add(liveFwdXZ.scale(22.0))
                .add(0.0, 1.8 + verticalAimBias, 0.0);

        Vec3 lookDelta = lookTarget.subtract(safeSkyPos);
        double horizDist = Math.sqrt(lookDelta.x * lookDelta.x + lookDelta.z * lookDelta.z);
        float skyYaw = (float) (Math.toDegrees(Math.atan2(-lookDelta.x, lookDelta.z)));
        float skyPitch = (float) (Math.toDegrees(-Math.atan2(lookDelta.y, Math.max(0.001, horizDist))));

        // Smooth frame-to-frame sky pose damping (prevents sudden jump if ceiling clip toggles)
        long nowNs = System.nanoTime();
        float dt = (lastFrameNs == 0L) ? 0.016F : Mth.clamp((nowNs - lastFrameNs) / 1.0E9F, 0.001F, 0.1F);
        lastFrameNs = nowNs;
        if (!hasLastSkyPose) {
            lastSkyPos = safeSkyPos;
            lastSkyYaw = skyYaw;
            lastSkyPitch = skyPitch;
            hasLastSkyPose = true;
        } else {
            float damp = 1.0F - (float) Math.exp(-10.0F * dt);
            lastSkyPos = lastSkyPos.lerp(safeSkyPos, damp);
            lastSkyYaw = Mth.rotLerp(damp, lastSkyYaw, skyYaw);
            lastSkyPitch = Mth.lerp(damp, lastSkyPitch, skyPitch);
        }

        Vec3 finalPos = normalPos.lerp(lastSkyPos, smooth);
        float finalYaw = Mth.rotLerp(smooth, normalYaw, lastSkyYaw);
        float finalPitch = Mth.lerp(smooth, normalPitch, lastSkyPitch);
        // Keep aerial horizon rock-steady and level (0 roll avoids tilted horizon seams under wide FOV!)
        return new CameraPose(finalPos.x, finalPos.y, finalPos.z, finalYaw, finalPitch, 0.0F, smooth);
    }

    private static void ensureConfigLoaded() {
        if (configLoaded) {
            return;
        }
        configLoaded = true;
        try {
            Path cfg = FMLPaths.CONFIGDIR.get().resolve(CONFIG_FILE);
            if (Files.exists(cfg)) {
                Properties p = new Properties();
                try (InputStream in = Files.newInputStream(cfg)) {
                    p.load(in);
                }
                String v = p.getProperty(PROP_CINEMATIC);
                if (v != null) {
                    enabled = Boolean.parseBoolean(v.trim());
                }
            }
        } catch (Throwable ex) {
            ArisGearMod.LOGGER.warn("[ArisGear] Failed reading {}: {}", CONFIG_FILE, ex.toString());
        }
    }

    private static void saveConfig() {
        try {
            Path cfg = FMLPaths.CONFIGDIR.get().resolve(CONFIG_FILE);
            Files.createDirectories(cfg.getParent());
            Properties p = new Properties();
            if (Files.exists(cfg)) {
                try (InputStream in = Files.newInputStream(cfg)) {
                    p.load(in);
                }
            }
            p.setProperty(PROP_CINEMATIC, Boolean.toString(enabled));
            try (OutputStream out = Files.newOutputStream(cfg)) {
                p.store(out, "Aris Armed Gear client preferences");
            }
        } catch (Throwable ex) {
            ArisGearMod.LOGGER.warn("[ArisGear] Failed writing {}: {}", CONFIG_FILE, ex.toString());
        }
    }
}
