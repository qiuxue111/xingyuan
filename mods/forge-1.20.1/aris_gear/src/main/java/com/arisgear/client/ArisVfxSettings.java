package com.arisgear.client;

import com.arisgear.ArisGearMod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Zero-overhead live client VFX settings reader synced instantaneously with the Starlight Arsenal
 * VFX Control Center UI (`config/arsenal_vfx_settings.properties` + `arsenal.vfx.*` system bus).
 */
public final class ArisVfxSettings {
    private static final String FILE_NAME = "arsenal_vfx_settings.properties";
    private static final String PREFIX = "arsenal.vfx.";
    private static final String SYS_REV = "arsenal.vfx.rev";

    private static final String KEY_WORLD_CONTRAST = "aris_world_contrast";
    private static final String KEY_RENDER_FLICKER = "aris_render_flicker";
    private static final String KEY_GROUND_CONDUITS = "aris_ground_conduits";
    private static final String KEY_ULT_CINEMATIC = "aris_ult_cinematic_camera";
    private static final String KEY_FLIGHT_HUD_PLUMES = "aris_flight_hud_plumes";
    private static final String KEY_CAMERA_SHAKE = "arsenal_camera_shake";
    private static final String KEY_ITEM_GLOW = "arsenal_item_glow";

    private static volatile boolean worldContrast = true;
    private static volatile boolean renderFlicker = true;
    private static volatile boolean groundConduits = true;
    private static volatile boolean ultCinematicCamera = true;
    private static volatile boolean flightHudPlumes = true;
    private static volatile boolean cameraShake = true;
    private static volatile boolean itemGlow = true;

    private static volatile boolean initialized = false;
    private static volatile String lastRev = null;
    private static volatile long lastPollNs = 0L;

    private ArisVfxSettings() {
    }

    private static void refreshIfNeeded() {
        long now = System.nanoTime();
        if (initialized && (now - lastPollNs) < 50_000_000L) {
            return;
        }
        lastPollNs = now;
        String rev = System.getProperty(SYS_REV);
        if (!initialized && rev == null) {
            loadFromDiskFallback();
            initialized = true;
            return;
        }
        if (initialized && rev != null && rev.equals(lastRev)) {
            return;
        }
        lastRev = rev;
        initialized = true;
        worldContrast = readBool(KEY_WORLD_CONTRAST, true);
        renderFlicker = readBool(KEY_RENDER_FLICKER, true);
        groundConduits = readBool(KEY_GROUND_CONDUITS, true);
        ultCinematicCamera = readBool(KEY_ULT_CINEMATIC, true);
        flightHudPlumes = readBool(KEY_FLIGHT_HUD_PLUMES, true);
        cameraShake = readBool(KEY_CAMERA_SHAKE, true);
        itemGlow = readBool(KEY_ITEM_GLOW, true);
    }

    private static boolean readBool(String key, boolean def) {
        String s = System.getProperty(PREFIX + key);
        return s == null ? def : Boolean.parseBoolean(s);
    }

    private static void loadFromDiskFallback() {
        try {
            Path cfg = FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
            if (!Files.exists(cfg)) return;
            Properties p = new Properties();
            try (InputStream in = Files.newInputStream(cfg)) {
                p.load(in);
            }
            worldContrast = parseProp(p, KEY_WORLD_CONTRAST, true);
            renderFlicker = parseProp(p, KEY_RENDER_FLICKER, true);
            groundConduits = parseProp(p, KEY_GROUND_CONDUITS, true);
            ultCinematicCamera = parseProp(p, KEY_ULT_CINEMATIC, true);
            flightHudPlumes = parseProp(p, KEY_FLIGHT_HUD_PLUMES, true);
            cameraShake = parseProp(p, KEY_CAMERA_SHAKE, true);
            itemGlow = parseProp(p, KEY_ITEM_GLOW, true);
        } catch (Throwable ex) {
            ArisGearMod.LOGGER.warn("[ArisGear] Failed reading {}: {}", FILE_NAME, ex.toString());
        }
    }

    private static boolean parseProp(Properties p, String key, boolean def) {
        String s = p.getProperty(key);
        return s == null ? def : Boolean.parseBoolean(s.trim());
    }

    public static boolean worldContrast() {
        refreshIfNeeded();
        return worldContrast;
    }

    public static boolean renderFlicker() {
        refreshIfNeeded();
        return renderFlicker;
    }

    public static boolean groundConduits() {
        refreshIfNeeded();
        return groundConduits;
    }

    public static boolean ultCinematicCamera() {
        refreshIfNeeded();
        return ultCinematicCamera;
    }

    public static boolean flightHudPlumes() {
        refreshIfNeeded();
        return flightHudPlumes;
    }

    public static boolean cameraShake() {
        refreshIfNeeded();
        return cameraShake;
    }

    public static boolean itemGlow() {
        refreshIfNeeded();
        return itemGlow;
    }

    /** Bidirectional sync so toggling via [K] or /ariscam immediately reflects inside the VFX UI too! */
    public static void setUltCinematicCamera(boolean enabled) {
        ultCinematicCamera = enabled;
        initialized = true;
        System.setProperty(PREFIX + KEY_ULT_CINEMATIC, Boolean.toString(enabled));
        long next = 1L;
        String cur = System.getProperty(SYS_REV);
        if (cur != null) {
            try {
                next = Long.parseLong(cur) + 1L;
            } catch (NumberFormatException ignored) {
            }
        }
        String newRev = Long.toString(next);
        lastRev = newRev;
        System.setProperty(SYS_REV, newRev);
        try {
            Path cfg = FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
            Files.createDirectories(cfg.getParent());
            Properties p = new Properties();
            if (Files.exists(cfg)) {
                try (InputStream in = Files.newInputStream(cfg)) {
                    p.load(in);
                }
            }
            p.setProperty(KEY_ULT_CINEMATIC, Boolean.toString(enabled));
            try (OutputStream out = Files.newOutputStream(cfg)) {
                p.store(out, "Starlight Arsenal (星穹千刃武库) Client VFX Settings");
            }
        } catch (Throwable ex) {
            ArisGearMod.LOGGER.warn("[ArisGear] Failed syncing {}: {}", FILE_NAME, ex.toString());
        }
    }
}
