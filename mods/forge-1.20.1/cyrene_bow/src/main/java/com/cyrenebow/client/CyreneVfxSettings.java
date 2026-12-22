package com.cyrenebow.client;

import com.cyrenebow.CyreneBowMod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Zero-overhead live VFX settings reader synced instantaneously with the Starlight Arsenal
 * VFX Control Center UI (`config/arsenal_vfx_settings.properties` + `arsenal.vfx.*` system bus).
 */
public final class CyreneVfxSettings {
    private static final String FILE_NAME = "arsenal_vfx_settings.properties";
    private static final String PREFIX = "arsenal.vfx.";
    private static final String SYS_REV = "arsenal.vfx.rev";

    private static final String KEY_GROUND_EFFECT = "cyrene_ground_effect";
    private static final String KEY_SKY_INFINITY = "cyrene_sky_infinity";
    private static final String KEY_CHARGE_LANDING = "cyrene_charge_landing";
    private static final String KEY_ITEM_GLOW = "arsenal_item_glow";

    private static volatile boolean groundEffect = true;
    private static volatile boolean skyInfinity = true;
    private static volatile boolean chargeLanding = true;
    private static volatile boolean itemGlow = true;

    private static volatile boolean initialized = false;
    private static volatile String lastRev = null;
    private static volatile long lastPollNs = 0L;

    private CyreneVfxSettings() {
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
        groundEffect = readBool(KEY_GROUND_EFFECT, true);
        skyInfinity = readBool(KEY_SKY_INFINITY, true);
        chargeLanding = readBool(KEY_CHARGE_LANDING, true);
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
            groundEffect = parseProp(p, KEY_GROUND_EFFECT, true);
            skyInfinity = parseProp(p, KEY_SKY_INFINITY, true);
            chargeLanding = parseProp(p, KEY_CHARGE_LANDING, true);
            itemGlow = parseProp(p, KEY_ITEM_GLOW, true);
        } catch (Throwable ex) {
            CyreneBowMod.LOGGER.warn("[CyreneBow] Failed reading {}: {}", FILE_NAME, ex.toString());
        }
    }

    private static boolean parseProp(Properties p, String key, boolean def) {
        String s = p.getProperty(key);
        return s == null ? def : Boolean.parseBoolean(s.trim());
    }

    public static boolean groundEffect() {
        refreshIfNeeded();
        return groundEffect;
    }

    public static boolean skyInfinity() {
        refreshIfNeeded();
        return skyInfinity;
    }

    public static boolean chargeLanding() {
        refreshIfNeeded();
        return chargeLanding;
    }

    public static boolean itemGlow() {
        refreshIfNeeded();
        return itemGlow;
    }
}
