package com.mikutwinblades.client;

import com.mikutwinblades.MikuTwinBladesMod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Zero-overhead live VFX settings reader synced instantaneously with the Starlight Arsenal
 * VFX Control Center UI (`config/arsenal_vfx_settings.properties` + `arsenal.vfx.*` system bus).
 */
public final class MikuVfxSettings {
    private static final String FILE_NAME = "arsenal_vfx_settings.properties";
    private static final String PREFIX = "arsenal.vfx.";
    private static final String SYS_REV = "arsenal.vfx.rev";

    private static final String KEY_GROUND_RIPPLES = "miku_ground_ripples";
    private static final String KEY_SOUND_DOMAIN = "miku_sound_domain";
    private static final String KEY_ITEM_GLOW = "arsenal_item_glow";

    private static volatile boolean groundRipples = true;
    private static volatile boolean soundDomain = true;
    private static volatile boolean itemGlow = true;

    private static volatile boolean initialized = false;
    private static volatile String lastRev = null;
    private static volatile long lastPollNs = 0L;

    private MikuVfxSettings() {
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
        groundRipples = readBool(KEY_GROUND_RIPPLES, true);
        soundDomain = readBool(KEY_SOUND_DOMAIN, true);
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
            groundRipples = parseProp(p, KEY_GROUND_RIPPLES, true);
            soundDomain = parseProp(p, KEY_SOUND_DOMAIN, true);
            itemGlow = parseProp(p, KEY_ITEM_GLOW, true);
        } catch (Throwable ex) {
            MikuTwinBladesMod.LOGGER.warn("[MikuTwinBlades] Failed reading {}: {}", FILE_NAME, ex.toString());
        }
    }

    private static boolean parseProp(Properties p, String key, boolean def) {
        String s = p.getProperty(key);
        return s == null ? def : Boolean.parseBoolean(s.trim());
    }

    public static boolean groundRipples() {
        refreshIfNeeded();
        return groundRipples;
    }

    public static boolean soundDomain() {
        refreshIfNeeded();
        return soundDomain;
    }

    public static boolean itemGlow() {
        refreshIfNeeded();
        return itemGlow;
    }
}
