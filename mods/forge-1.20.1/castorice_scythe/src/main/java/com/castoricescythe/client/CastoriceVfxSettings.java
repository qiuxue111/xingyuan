package com.castoricescythe.client;

import com.castoricescythe.CastoriceScytheMod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Zero-overhead live VFX settings reader synced instantaneously with the Starlight Arsenal
 * VFX Control Center UI (`config/arsenal_vfx_settings.properties` + `arsenal.vfx.*` system bus).
 */
public final class CastoriceVfxSettings {
    private static final String FILE_NAME = "arsenal_vfx_settings.properties";
    private static final String PREFIX = "arsenal.vfx.";
    private static final String SYS_REV = "arsenal.vfx.rev";

    private static final String KEY_SCREEN_FLASH = "castorice_screen_flash";
    private static final String KEY_CHARGE_AURA = "castorice_charge_aura";
    private static final String KEY_CAMERA_SHAKE = "arsenal_camera_shake";
    private static final String KEY_ITEM_GLOW = "arsenal_item_glow";

    private static volatile boolean screenFlash = true;
    private static volatile boolean chargeAura = true;
    private static volatile boolean cameraShake = true;
    private static volatile boolean itemGlow = true;

    private static volatile boolean initialized = false;
    private static volatile String lastRev = null;
    private static volatile long lastPollNs = 0L;

    private CastoriceVfxSettings() {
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
        screenFlash = readBool(KEY_SCREEN_FLASH, true);
        chargeAura = readBool(KEY_CHARGE_AURA, true);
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
            screenFlash = parseProp(p, KEY_SCREEN_FLASH, true);
            chargeAura = parseProp(p, KEY_CHARGE_AURA, true);
            cameraShake = parseProp(p, KEY_CAMERA_SHAKE, true);
            itemGlow = parseProp(p, KEY_ITEM_GLOW, true);
        } catch (Throwable ex) {
            CastoriceScytheMod.LOGGER.warn("[CastoriceScythe] Failed reading {}: {}", FILE_NAME, ex.toString());
        }
    }

    private static boolean parseProp(Properties p, String key, boolean def) {
        String s = p.getProperty(key);
        return s == null ? def : Boolean.parseBoolean(s.trim());
    }

    public static boolean screenFlash() {
        refreshIfNeeded();
        return screenFlash;
    }

    public static boolean chargeAura() {
        refreshIfNeeded();
        return chargeAura;
    }

    public static boolean cameraShake() {
        refreshIfNeeded();
        return cameraShake;
    }

    public static boolean itemGlow() {
        refreshIfNeeded();
        return itemGlow;
    }
}
