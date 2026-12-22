package com.modaoqianren.client;

import com.modaoqianren.ModaoQianrenMod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Unified Client-Side VFX Configuration Store for the entire Starlight Arsenal (星穹千刃武库):
 * - Persists all toggles cleanly in `config/arsenal_vfx_settings.properties`.
 * - Broadcasts instant live updates to all 6 bundled mods via System properties (`arsenal.vfx.<key>` + `arsenal.vfx.rev`)
 *   with ZERO cross-project compile coupling and ZERO restart required!
 */
public final class ArsenalVfxConfig {
    public static final String FILE_NAME = "arsenal_vfx_settings.properties";
    public static final String SYS_PREFIX = "arsenal.vfx.";
    public static final String SYS_REV = "arsenal.vfx.rev";

    // --- Shared Keys (identical across all 6 bundled mods!) ---
    public static final String ARIS_WORLD_CONTRAST       = "aris_world_contrast";
    public static final String ARIS_RENDER_FLICKER       = "aris_render_flicker";
    public static final String ARIS_GROUND_CONDUITS      = "aris_ground_conduits";
    public static final String ARIS_ULT_CINEMATIC_CAMERA = "aris_ult_cinematic_camera";
    public static final String ARIS_FLIGHT_HUD_PLUMES    = "aris_flight_hud_plumes";

    public static final String CYRENE_GROUND_EFFECT      = "cyrene_ground_effect";
    public static final String CYRENE_SKY_INFINITY       = "cyrene_sky_infinity";
    public static final String CYRENE_CHARGE_LANDING     = "cyrene_charge_landing";

    public static final String FIREFLY_SKY_CATACLYSM     = "firefly_sky_cataclysm";
    public static final String FIREFLY_CHARGE_AURA       = "firefly_charge_aura";

    public static final String CASTORICE_SCREEN_FLASH    = "castorice_screen_flash";
    public static final String CASTORICE_CHARGE_AURA     = "castorice_charge_aura";

    public static final String MIKU_GROUND_RIPPLES       = "miku_ground_ripples";
    public static final String MIKU_SOUND_DOMAIN         = "miku_sound_domain";

    public static final String ARSENAL_CAMERA_SHAKE      = "arsenal_camera_shake";
    public static final String ARSENAL_ITEM_GLOW         = "arsenal_item_glow";

    public enum Category {
        ALL("全部", 0xFF8CEBFF),
        ARIS("爱丽丝", 0xFF4CE6FF),
        CYRENE("昔涟弓", 0xFFFF9EE8),
        FIREFLY("流萤剑", 0xFF5BF5C8),
        CASTORICE("遐蝶镰", 0xFFD480FF),
        OTHER("初音/通用", 0xFFFFE28A);

        public final String label;
        public final int accentColor;

        Category(String label, int accentColor) {
            this.label = label;
            this.accentColor = accentColor;
        }
    }

    public record ToggleEntry(
            String key,
            Category category,
            String title,
            String subtitle,
            boolean defaultValue,
            boolean liteModeValue
    ) {
    }

    public static final List<ToggleEntry> ENTRIES = List.of(
            // Aris Armed Gear & Sword of Light
            new ToggleEntry(ARIS_WORLD_CONTRAST, Category.ARIS,
                    "爱丽丝大招 · 4色高对比度世界崩坏",
                    "释放『光！啊！』时将周围世界拉满对比度崩坏为墨黑/蓝白轮廓",
                    true, false),
            new ToggleEntry(ARIS_RENDER_FLICKER, Category.ARIS,
                    "爱丽丝大招 · 渲染开关闪烁",
                    "崩坏渲染在大招期间于开启与正常世界之间高频切屏闪烁",
                    true, false),
            new ToggleEntry(ARIS_GROUND_CONDUITS, Category.ARIS,
                    "爱丽丝大招 · 地面六边形流光管线",
                    "激光掠过地面后保留 60 秒的蓝白六边形科技电路纹路",
                    true, false),
            new ToggleEntry(ARIS_ULT_CINEMATIC_CAMERA, Category.ARIS,
                    "爱丽丝大招 · 高空动画运镜视角",
                    "大招发射时视角脱离并升空俯瞰全局激光（与按键 [K] / /ariscam 同步）",
                    true, true),
            new ToggleEntry(ARIS_FLIGHT_HUD_PLUMES, Category.ARIS,
                    "爱丽丝武装 · 飞行驾驶舱 HUD 与尾焰",
                    "飞行时的第一人称半透明玻璃仪表盘、速度线与蓝白推进尾焰",
                    true, true),

            // Cyrene Bow
            new ToggleEntry(CYRENE_GROUND_EFFECT, Category.CYRENE,
                    "昔涟弓大招 · 地面星穹流光纹与涟漪",
                    "60 米范围地面繁花誓约流光纹路、发光花草与落地冲击涟漪",
                    true, false),
            new ToggleEntry(CYRENE_SKY_INFINITY, Category.CYRENE,
                    "昔涟弓大招 · 天空巨型「∞」圣环",
                    "高空悬浮并坠落的 3D 虹彩「∞」圣环模型与坠落尾迹",
                    true, true),
            new ToggleEntry(CYRENE_CHARGE_LANDING, Category.CYRENE,
                    "昔涟弓大招 · 蓄力落点预示光标",
                    "长按大招蓄力时在地面显示的「∞」落点范围与星光指引柱",
                    true, true),

            // Firefly Sword
            new ToggleEntry(FIREFLY_SKY_CATACLYSM, Category.FIREFLY,
                    "流萤剑大招 · 天地变色与全屏闪光",
                    "释放终结技时的天幕极光变色、风暴雾效与引爆瞬时闪屏",
                    true, false),
            new ToggleEntry(FIREFLY_CHARGE_AURA, Category.FIREFLY,
                    "流萤剑 · 蓄力周身光环与侧翼光晕",
                    "蓄力时的 3D 晶体光环、落点预示及第一人称屏幕两侧光翼",
                    true, true),

            // Castorice Scythe
            new ToggleEntry(CASTORICE_SCREEN_FLASH, Category.CASTORICE,
                    "遐蝶镰 · 裂隙与冥龙引爆闪屏",
                    "虚空裂隙与冥龙俯冲引爆瞬间的紫白全屏冲击闪光",
                    true, false),
            new ToggleEntry(CASTORICE_CHARGE_AURA, Category.CASTORICE,
                    "遐蝶镰 · 蓄力冥蝶光环与落点预示",
                    "蓄力时周身冥蝶汇聚环、大招地面法阵预示与第一人称暗角",
                    true, true),

            // Miku Twinblades & Global
            new ToggleEntry(MIKU_GROUND_RIPPLES, Category.OTHER,
                    "初音双刃 · 地面音波涟漪波纹",
                    "贴合地形方块扩散的葱绿白光音波涟漪冲击波",
                    true, false),
            new ToggleEntry(MIKU_SOUND_DOMAIN, Category.OTHER,
                    "初音双刃 · 音之领域 360° 频谱环",
                    "围绕 22 米地形贴地律动的 72 柱实时音频 FFT 频谱光墙",
                    true, true),
            new ToggleEntry(ARSENAL_CAMERA_SHAKE, Category.OTHER,
                    "全局 · 技能与大招镜头震动",
                    "爱丽丝、流萤、遐蝶大招引爆及后坐力镜头抖动总开关",
                    true, false),
            new ToggleEntry(ARSENAL_ITEM_GLOW, Category.OTHER,
                    "全局 · 物品栏动态流光与星芒",
                    "快捷栏与背包中所有武库武器装备图标的呼吸光晕与星芒装饰",
                    true, true)
    );

    private static final Map<String, Boolean> VALUES = new LinkedHashMap<>();
    private static boolean loaded = false;
    private static long localRev = 0L;

    private ArsenalVfxConfig() {
    }

    public static synchronized void ensureLoaded() {
        if (loaded) {
            // Pull back any external flip (e.g. player toggled [K] or /ariscam!)
            syncFromExternalIfChanged();
            return;
        }
        loaded = true;
        for (ToggleEntry e : ENTRIES) {
            VALUES.put(e.key, e.defaultValue);
        }
        Path file = getConfigPath();
        if (Files.exists(file)) {
            Properties props = new Properties();
            try (InputStream in = Files.newInputStream(file)) {
                props.load(in);
                for (ToggleEntry e : ENTRIES) {
                    String raw = props.getProperty(e.key);
                    if (raw != null) {
                        VALUES.put(e.key, Boolean.parseBoolean(raw.trim()));
                    }
                }
            } catch (Throwable ex) {
                ModaoQianrenMod.LOGGER.warn("[ArsenalVFX] Failed reading {}: {}", FILE_NAME, ex.toString());
            }
        }
        broadcastAndBumpRev();
    }

    private static void syncFromExternalIfChanged() {
        String sysRev = System.getProperty(SYS_REV);
        if (sysRev == null) return;
        try {
            long r = Long.parseLong(sysRev);
            if (r != localRev) {
                localRev = r;
                for (ToggleEntry e : ENTRIES) {
                    String v = System.getProperty(SYS_PREFIX + e.key);
                    if (v != null) {
                        VALUES.put(e.key, Boolean.parseBoolean(v));
                    }
                }
            }
        } catch (NumberFormatException ignored) {
        }
    }

    public static boolean isEnabled(String key) {
        ensureLoaded();
        Boolean val = VALUES.get(key);
        return val == null || val;
    }

    public static synchronized void setEnabled(String key, boolean enabled) {
        ensureLoaded();
        VALUES.put(key, enabled);
        broadcastAndBumpRev();
        save();
    }

    public static synchronized void toggle(String key) {
        setEnabled(key, !isEnabled(key));
    }

    public static synchronized void setAll(boolean enabled) {
        ensureLoaded();
        for (ToggleEntry e : ENTRIES) {
            VALUES.put(e.key, enabled);
        }
        broadcastAndBumpRev();
        save();
    }

    public static synchronized void applyLitePreset() {
        ensureLoaded();
        for (ToggleEntry e : ENTRIES) {
            VALUES.put(e.key, e.liteModeValue);
        }
        broadcastAndBumpRev();
        save();
    }

    public static synchronized void resetDefaults() {
        ensureLoaded();
        for (ToggleEntry e : ENTRIES) {
            VALUES.put(e.key, e.defaultValue);
        }
        broadcastAndBumpRev();
        save();
    }

    public static int countEnabled() {
        ensureLoaded();
        int c = 0;
        for (ToggleEntry e : ENTRIES) {
            if (Boolean.TRUE.equals(VALUES.get(e.key))) c++;
        }
        return c;
    }

    private static void broadcastAndBumpRev() {
        for (Map.Entry<String, Boolean> entry : VALUES.entrySet()) {
            System.setProperty(SYS_PREFIX + entry.getKey(), Boolean.toString(entry.getValue()));
        }
        long next = localRev + 1L;
        String cur = System.getProperty(SYS_REV);
        if (cur != null) {
            try {
                next = Math.max(next, Long.parseLong(cur) + 1L);
            } catch (NumberFormatException ignored) {
            }
        }
        localRev = next;
        System.setProperty(SYS_REV, Long.toString(localRev));
    }

    private static Path getConfigPath() {
        return FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
    }

    private static void save() {
        try {
            Path file = getConfigPath();
            Files.createDirectories(file.getParent());
            Properties props = new Properties();
            for (ToggleEntry e : ENTRIES) {
                props.setProperty(e.key, Boolean.toString(Boolean.TRUE.equals(VALUES.get(e.key))));
            }
            try (OutputStream out = Files.newOutputStream(file)) {
                props.store(out, "Starlight Arsenal (星穹千刃武库) Client VFX Settings");
            }
        } catch (Throwable ex) {
            ModaoQianrenMod.LOGGER.warn("[ArsenalVFX] Failed writing {}: {}", FILE_NAME, ex.toString());
        }
    }
}
