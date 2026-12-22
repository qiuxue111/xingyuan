package com.arisgear.client;

import com.arisgear.ArisGearMod;
import com.arisgear.item.ArisSupernovaRailgunItem;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Asynchronous Mojang Official Skin Resolver & Texture Cache for Aris Armed Gear:
 * - Automatically detects the player's username (`player.getGameProfile().getName()`) and fetches the matching
 *   official Mojang Java Edition skin (texture PNG + classic WIDE / slim SLIM arm model) off the render thread!
 * - Primary: official `api.mojang.com` + `sessionserver.mojang.com` + `textures.minecraft.net`.
 * - Fallback: `api.ashcon.app/mojang/v2/user/<name>` if Mojang rate-limits.
 * - Converts legacy 64x32 skins automatically to 64x64 so arms & legs render cleanly in Minecraft 1.20.1.
 * - Never blocks the game thread and gracefully falls back to the player's launcher skin if offline or unregistered.
 *
 * Forge 1.20.1 port note: 1.20.1 has no `PlayerSkin` record / `AbstractClientPlayer#getSkin()`; skin texture and
 * slim/wide model are resolved in `PlayerRenderer` (texture from `AbstractClientPlayer#getSkinTextureLocation()`,
 * model from `getModelName()`). We therefore only override the texture via `PlayerRenderer#getTextureLocation`
 * (see ArisPlayerRendererMixin) and keep the locally loaded wide/slim model; official-skin slim/wide mismatch is
 * a cosmetic limitation documented in FORGE_PORT_NOTES.md.
 */
public final class ArisOfficialSkinCache {
    private static final Pattern VALID_MC_NAME = Pattern.compile("^[A-Za-z0-9_]{3,16}$");
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private enum Status {
        LOADING,
        READY,
        FAILED
    }

    private static final class SkinEntry {
        volatile Status status = Status.LOADING;
        volatile ResourceLocation textureLoc;
        volatile String textureUrl;
        volatile boolean slim = false;
    }

    private static final Map<String, SkinEntry> CACHE = new ConcurrentHashMap<>();

    private ArisOfficialSkinCache() {
    }

    public static ResourceLocation resolveSkinOverride(AbstractClientPlayer player, ResourceLocation baseSkin) {
        if (player == null || baseSkin == null) {
            return baseSkin;
        }
        boolean holdingSupernova = player.getMainHandItem().getItem() instanceof ArisSupernovaRailgunItem
                || player.getOffhandItem().getItem() instanceof ArisSupernovaRailgunItem;
        if (!holdingSupernova) {
            return baseSkin;
        }
        // Only apply when rendering Vanilla Steve/Alex (never interfere with aris_chibi morph)
        if (ArisGearClient.isRenderingChibiAris(player)) {
            return baseSkin;
        }

        String rawName = player.getGameProfile() != null ? player.getGameProfile().getName() : null;
        if (rawName == null || !VALID_MC_NAME.matcher(rawName).matches()) {
            return baseSkin;
        }
        String key = rawName.toLowerCase(Locale.ROOT);
        SkinEntry entry = CACHE.computeIfAbsent(key, k -> startAsyncFetch(rawName, k));
        if (entry.status != Status.READY || entry.textureLoc == null) {
            return baseSkin;
        }
        return entry.textureLoc;
    }

    private static SkinEntry startAsyncFetch(String username, String lowerKey) {
        SkinEntry entry = new SkinEntry();
        CompletableFuture.runAsync(() -> fetchOfficialSkin(username, lowerKey, entry));
        return entry;
    }

    private static void fetchOfficialSkin(String username, String lowerKey, SkinEntry entry) {
        try {
            SkinDescriptor desc = queryOfficialMojang(username);
            if (desc == null) {
                desc = queryAshconFallback(username);
            }
            if (desc == null || desc.skinUrl == null || desc.skinUrl.isBlank()) {
                entry.status = Status.FAILED;
                return;
            }

            byte[] pngBytes = downloadBytes(desc.skinUrl);
            if (pngBytes == null || pngBytes.length < 32) {
                entry.status = Status.FAILED;
                return;
            }

            NativeImage rawImg = NativeImage.read(new ByteArrayInputStream(pngBytes));
            NativeImage finalImg = normalizeSkinImage(rawImg);
            if (finalImg != rawImg) {
                rawImg.close();
            }

            ResourceLocation texId = ArisGearMod.id("dynamic/official_skin_" + lowerKey);
            boolean slimModel = desc.slim;
            String url = desc.skinUrl;

            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                try {
                    mc.getTextureManager().register(texId, new DynamicTexture(finalImg));
                    entry.textureLoc = texId;
                    entry.textureUrl = url;
                    entry.slim = slimModel;
                    entry.status = Status.READY;
                    ArisGearMod.LOGGER.info("[ArisGear Skin] Loaded official Mojang skin texture for '{}' (official model: {})",
                            username, slimModel ? "slim" : "wide");
                } catch (Exception ex) {
                    finalImg.close();
                    entry.status = Status.FAILED;
                }
            });
        } catch (Exception ex) {
            ArisGearMod.LOGGER.debug("[ArisGear Skin] Official skin lookup unavailable for '{}': {}", username, ex.getMessage());
            entry.status = Status.FAILED;
        }
    }

    private record SkinDescriptor(String skinUrl, boolean slim) {
    }

    private static SkinDescriptor queryOfficialMojang(String username) {
        try {
            String enc = URLEncoder.encode(username, StandardCharsets.UTF_8);
            String uuidJson = downloadString("https://api.mojang.com/users/profiles/minecraft/" + enc);
            if (uuidJson == null || uuidJson.isBlank()) {
                return null;
            }
            JsonObject obj = JsonParser.parseString(uuidJson).getAsJsonObject();
            if (!obj.has("id")) {
                return null;
            }
            String uuid = obj.get("id").getAsString();
            String profileJson = downloadString("https://sessionserver.mojang.com/session/minecraft/profile/" + uuid);
            if (profileJson == null || profileJson.isBlank()) {
                return null;
            }
            JsonObject prof = JsonParser.parseString(profileJson).getAsJsonObject();
            JsonArray props = prof.getAsJsonArray("properties");
            if (props == null) {
                return null;
            }
            for (JsonElement el : props) {
                JsonObject prop = el.getAsJsonObject();
                if ("textures".equals(prop.get("name").getAsString()) && prop.has("value")) {
                    byte[] decoded = Base64.getDecoder().decode(prop.get("value").getAsString());
                    JsonObject texRoot = JsonParser.parseString(new String(decoded, StandardCharsets.UTF_8)).getAsJsonObject();
                    if (texRoot.has("textures")) {
                        JsonObject textures = texRoot.getAsJsonObject("textures");
                        if (textures.has("SKIN")) {
                            JsonObject skin = textures.getAsJsonObject("SKIN");
                            String url = skin.has("url") ? skin.get("url").getAsString() : null;
                            boolean slim = false;
                            if (skin.has("metadata")) {
                                JsonObject meta = skin.getAsJsonObject("metadata");
                                slim = meta.has("model") && "slim".equalsIgnoreCase(meta.get("model").getAsString());
                            }
                            if (url != null && !url.isBlank()) {
                                return new SkinDescriptor(url, slim);
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static SkinDescriptor queryAshconFallback(String username) {
        try {
            String enc = URLEncoder.encode(username, StandardCharsets.UTF_8);
            String json = downloadString("https://api.ashcon.app/mojang/v2/user/" + enc);
            if (json == null || json.isBlank()) {
                return null;
            }
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (!root.has("textures")) return null;
            JsonObject textures = root.getAsJsonObject("textures");
            boolean slim = textures.has("slim") && textures.get("slim").getAsBoolean();
            if (textures.has("skin")) {
                JsonObject skin = textures.getAsJsonObject("skin");
                String url = skin.has("url") ? skin.get("url").getAsString() : null;
                if (url != null && !url.isBlank()) {
                    return new SkinDescriptor(url, slim);
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static String downloadString(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(6))
                    .header("User-Agent", "ArisGearMod/1.5.4")
                    .GET()
                    .build();
            HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() == 200) {
                return resp.body();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static byte[] downloadBytes(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("User-Agent", "ArisGearMod/1.5.4")
                    .GET()
                    .build();
            HttpResponse<InputStream> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
            if (resp.statusCode() == 200) {
                try (InputStream in = resp.body()) {
                    return in.readAllBytes();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /**
     * Converts legacy 64x32 Minecraft skins cleanly into modern 64x64 layout (mirroring right leg/arm to left leg/arm)
     * while leaving modern 64x64 skins untouched.
     */
    private static NativeImage normalizeSkinImage(NativeImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w == 64 && h == 32) {
            NativeImage out = new NativeImage(64, 64, true);
            out.fillRect(0, 0, 64, 64, 0);
            for (int y = 0; y < 32; y++) {
                for (int x = 0; x < 64; x++) {
                    out.setPixelRGBA(x, y, src.getPixelRGBA(x, y));
                }
            }
            // Mirror right leg (0,16..16,32) -> left leg (16,48..32,64) and right arm (40,16..56,32) -> left arm (32,48..48,64)
            copyRect(src, out, 4, 16, 20, 48, 4, 4);
            copyRect(src, out, 8, 16, 24, 48, 4, 4);
            copyRect(src, out, 0, 20, 24, 52, 4, 12);
            copyRect(src, out, 4, 20, 20, 52, 4, 12);
            copyRect(src, out, 8, 20, 16, 52, 4, 12);
            copyRect(src, out, 12, 20, 28, 52, 4, 12);

            copyRect(src, out, 44, 16, 36, 48, 4, 4);
            copyRect(src, out, 48, 16, 40, 48, 4, 4);
            copyRect(src, out, 40, 20, 40, 52, 4, 12);
            copyRect(src, out, 44, 20, 36, 52, 4, 12);
            copyRect(src, out, 48, 20, 32, 52, 4, 12);
            copyRect(src, out, 52, 20, 44, 52, 4, 12);
            return out;
        }
        return src;
    }

    private static void copyRect(NativeImage src, NativeImage dst, int sx, int sy, int dx, int dy, int rw, int rh) {
        for (int y = 0; y < rh; y++) {
            for (int x = 0; x < rw; x++) {
                dst.setPixelRGBA(dx + x, dy + y, src.getPixelRGBA(sx + (rw - 1 - x), sy + y));
            }
        }
    }
}
