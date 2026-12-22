package com.arisgear.compat;

import com.arisgear.ArisGearMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.util.INBTSerializable;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Zero-coupling optional bridge for Yes Steve Model (YSM 2.6.x) on NeoForge 1.21.1.
 *
 * Design principles:
 * - Zero compile-time dependency and zero references to YSM's obfuscated internal classes.
 * - Auto-extracts the bundled Chibi Armed Aris YSM pack (`aris_chibi`) into `config/yes_steve_model/custom/aris_chibi`
 *   when YSM is loaded, while respecting existing user archives (`aris_chibi.zip` / `aris_chibi.ysm` / `auth/`) to avoid
 *   YSM's `duplicated_model` validation error.
 * - Reads live player YSM state through YSM's official NeoForge `yes_steve_model:model_id` AttachmentType (`INBTSerializable`).
 * - Switches and restores player models via YSM's official Brigadier commands (`/ysm model set`, `/ysm model disable`, `/ysm model reload`)
 *   using a silent OP-4 server CommandSourceStack (works cleanly in Survival even with cheats disabled).
 */
public final class ArisYsmBridge {
    public static final String YSM_MOD_ID = "yes_steve_model";
    public static final String ARIS_MODEL_ID = "aris_chibi";
    public static final String ARIS_TEXTURE_ID = "default";
    private static final String BUNDLED_ZIP_RESOURCE = "/aris_gear_ysm/aris_chibi.zip";
    private static final ResourceLocation YSM_MODEL_ATTACHMENT_ID =
            ResourceLocation.fromNamespaceAndPath(YSM_MOD_ID, "model_id");

    private static volatile AttachmentType<?> cachedModelAttachment;
    private static volatile boolean attachmentLookupAttempted;

    public record YsmModelSnapshot(String modelId, String textureId, boolean disabled) {
        public boolean isArisChibi() {
            return ARIS_MODEL_ID.equalsIgnoreCase(modelId);
        }

        public boolean isShowingArisChibi() {
            return isArisChibi() && !disabled;
        }

        /**
         * Identifies YSM 2.6.x's built-in Steve & Alex skins (`misc_2_steve`, `misc_1_alex`, `steve`, `alex`).
         * Does NOT match custom/anime YSM models (`aris_chibi`, `default`, `wine_fox`, etc.).
         */
        public boolean isYsmSteveOrAlex() {
            if (modelId == null || modelId.isBlank()) {
                return false;
            }
            String norm = modelId.trim().toLowerCase(Locale.ROOT).replace('\\', '/');
            return norm.equals("misc_1_alex")
                    || norm.equals("misc_2_steve")
                    || norm.equals("misc/1_alex")
                    || norm.equals("misc/2_steve")
                    || norm.equals("1_alex")
                    || norm.equals("2_steve")
                    || norm.equals("alex")
                    || norm.equals("steve")
                    || norm.endsWith(":alex")
                    || norm.endsWith(":steve")
                    || norm.endsWith(":misc_1_alex")
                    || norm.endsWith(":misc_2_steve");
        }
    }

    private ArisYsmBridge() {
    }

    public static boolean isYsmLoaded() {
        return ModList.get().isLoaded(YSM_MOD_ID);
    }

    public static void onCommonSetup(FMLCommonSetupEvent event) {
        if (!isYsmLoaded()) {
            return;
        }
        event.enqueueWork(() -> {
            ensureBundledModelInstalled(false);
        });
    }

    /**
     * Ensures the bundled `aris_chibi` YSM model pack exists under `config/yes_steve_model/custom/aris_chibi/`.
     *
     * @param forceOverwrite when true, refreshes the extracted folder even if SHA-256 stamp matches
     * @return true if files were written or refreshed on disk
     */
    public static synchronized boolean ensureBundledModelInstalled(boolean forceOverwrite) {
        if (!isYsmLoaded()) {
            return false;
        }
        try {
            Path configRoot = FMLPaths.CONFIGDIR.get();
            Path ysmRoot = configRoot.resolve(YSM_MOD_ID);
            Path customDir = ysmRoot.resolve("custom");
            Path authDir = ysmRoot.resolve("auth");

            // Guard against YSM `duplicated_model` error if the user manually placed an archive or auth pack
            if (!forceOverwrite && hasExternalArisPack(customDir, authDir)) {
                ArisGearMod.LOGGER.info("[ArisGear YSM] Detected user-provided '{}' pack under config/yes_steve_model; skipping auto-extract.", ARIS_MODEL_ID);
                return false;
            }

            byte[] zipBytes = readBundledZip();
            if (zipBytes == null || zipBytes.length == 0) {
                ArisGearMod.LOGGER.warn("[ArisGear YSM] Bundled YSM resource '{}' was not found inside mod jar.", BUNDLED_ZIP_RESOURCE);
                return false;
            }

            String bundledSha = sha256Hex(zipBytes);
            Path stampFile = configRoot.resolve(ArisGearMod.MOD_ID).resolve("ysm_" + ARIS_MODEL_ID + ".sha256");
            Path targetModelDir = customDir.resolve(ARIS_MODEL_ID);

            if (!forceOverwrite && isInstalledAndUpToDate(targetModelDir, stampFile, bundledSha)) {
                return false;
            }

            Files.createDirectories(customDir);
            extractBundledZip(zipBytes, customDir);

            Files.createDirectories(stampFile.getParent());
            Files.writeString(stampFile, bundledSha, StandardCharsets.UTF_8);

            ArisGearMod.LOGGER.info("[ArisGear YSM] Installed bundled Chibi Armed Aris YSM pack -> {}", targetModelDir.toAbsolutePath());
            return true;
        } catch (Exception ex) {
            ArisGearMod.LOGGER.error("[ArisGear YSM] Failed to install bundled '{}' YSM pack", ARIS_MODEL_ID, ex);
            return false;
        }
    }

    private static boolean hasExternalArisPack(Path customDir, Path authDir) {
        return Files.exists(customDir.resolve(ARIS_MODEL_ID + ".zip"))
                || Files.exists(customDir.resolve(ARIS_MODEL_ID + ".ysm"))
                || Files.exists(authDir.resolve(ARIS_MODEL_ID))
                || Files.exists(authDir.resolve(ARIS_MODEL_ID + ".zip"))
                || Files.exists(authDir.resolve(ARIS_MODEL_ID + ".ysm"));
    }

    private static boolean isInstalledAndUpToDate(Path targetModelDir, Path stampFile, String expectedSha) {
        if (!Files.isRegularFile(targetModelDir.resolve("ysm.json"))
                || !Files.isRegularFile(targetModelDir.resolve("models").resolve("main.json"))
                || !Files.isRegularFile(targetModelDir.resolve("textures").resolve("default.png"))
                || !Files.isRegularFile(stampFile)) {
            return false;
        }
        try {
            String stored = Files.readString(stampFile, StandardCharsets.UTF_8).trim();
            return expectedSha.equalsIgnoreCase(stored);
        } catch (IOException ignored) {
            return false;
        }
    }

    private static byte[] readBundledZip() throws IOException {
        try (InputStream in = ArisYsmBridge.class.getResourceAsStream(BUNDLED_ZIP_RESOURCE)) {
            if (in == null) {
                return null;
            }
            return in.readAllBytes();
        }
    }

    private static void extractBundledZip(byte[] zipBytes, Path customDir) throws IOException {
        Path normalizedRoot = customDir.toAbsolutePath().normalize();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String rawName = entry.getName().replace('\\', '/');
                if (rawName.isEmpty() || rawName.startsWith("/") || rawName.contains("..")) {
                    zis.closeEntry();
                    continue;
                }
                Path outPath = normalizedRoot.resolve(rawName).normalize();
                if (!outPath.startsWith(normalizedRoot)) {
                    throw new IOException("Blocked unsafe zip entry outside YSM custom dir: " + rawName);
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(outPath);
                } else {
                    if (outPath.getParent() != null) {
                        Files.createDirectories(outPath.getParent());
                    }
                    Files.write(outPath, zis.readAllBytes());
                }
                zis.closeEntry();
            }
        }
    }

    private static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(data));
        } catch (Exception ex) {
            return Integer.toHexString(java.util.Arrays.hashCode(data));
        }
    }

    private static AttachmentType<?> resolveModelAttachment() {
        if (!isYsmLoaded()) {
            return null;
        }
        if (!attachmentLookupAttempted) {
            cachedModelAttachment = NeoForgeRegistries.ATTACHMENT_TYPES.get(YSM_MODEL_ATTACHMENT_ID);
            attachmentLookupAttempted = true;
            if (cachedModelAttachment == null) {
                ArisGearMod.LOGGER.warn("[ArisGear YSM] AttachmentType '{}' not found in NeoForge registry.", YSM_MODEL_ATTACHMENT_ID);
            }
        }
        return cachedModelAttachment;
    }

    /**
     * Reads the player's current YSM model state from NeoForge's `yes_steve_model:model_id` attachment.
     * Safe to call on both server and client sides without touching any obfuscated YSM classes.
     */
    public static Optional<YsmModelSnapshot> readPlayerYsmModel(Player player) {
        if (player == null || !isYsmLoaded()) {
            return Optional.empty();
        }
        AttachmentType<?> type = resolveModelAttachment();
        if (type == null) {
            return Optional.empty();
        }
        try {
            Optional<?> existing = player.getExistingData(type);
            if (existing.isEmpty()) {
                return Optional.empty();
            }
            Object raw = existing.get();
            if (raw instanceof INBTSerializable<?> serializable) {
                Tag serialized = serializable.serializeNBT(player.registryAccess());
                if (serialized instanceof CompoundTag tag) {
                    String modelId = tag.getString("model_id");
                    String texture = stripPngSuffix(tag.getString("select_texture"));
                    boolean disabled = tag.getBoolean("disabled");
                    return Optional.of(new YsmModelSnapshot(modelId, texture, disabled));
                }
            }
        } catch (Exception ex) {
            ArisGearMod.LOGGER.debug("[ArisGear YSM] Unable to inspect YSM attachment for {}", player.getScoreboardName(), ex);
        }
        return Optional.empty();
    }

    public static boolean isPlayerShowingArisChibi(Player player) {
        return readPlayerYsmModel(player).map(YsmModelSnapshot::isShowingArisChibi).orElse(false);
    }

    /**
     * Applies `aris_chibi` to the player via YSM's official server command, ensuring YSM rendering is enabled.
     *
     * @return true if the player's YSM attachment verified `aris_chibi` active immediately after execution
     */
    public static boolean applyArisChibiModel(ServerPlayer player) {
        if (!isYsmLoaded() || player == null || player.getServer() == null) {
            return false;
        }
        Optional<YsmModelSnapshot> before = readPlayerYsmModel(player);
        if (before.isPresent() && before.get().disabled()) {
            runSilentCommand(player.getServer(), "ysm model disable " + player.getStringUUID() + " false");
        }
        String cmd = "ysm model set " + player.getStringUUID() + " " + quoteArg(ARIS_MODEL_ID) + " \"-\" true";
        runSilentCommand(player.getServer(), cmd);

        Optional<YsmModelSnapshot> after = readPlayerYsmModel(player);
        return after.map(YsmModelSnapshot::isShowingArisChibi).orElse(false);
    }

    /**
     * Restores the player's previous YSM model, texture, and disabled flag cleanly.
     */
    public static boolean restorePlayerModel(ServerPlayer player, String prevModelId, String prevTexture, boolean prevDisabled) {
        if (!isYsmLoaded() || player == null || player.getServer() == null) {
            return false;
        }
        String targetModel = (prevModelId == null || prevModelId.isBlank() || ARIS_MODEL_ID.equalsIgnoreCase(prevModelId))
                ? "default"
                : prevModelId;
        String cleanTex = stripPngSuffix(prevTexture);
        String targetTex = cleanTex.isBlank() ? "-" : cleanTex;

        String cmd = "ysm model set " + player.getStringUUID() + " " + quoteArg(targetModel) + " " + quoteArg(targetTex) + " true";
        runSilentCommand(player.getServer(), cmd);

        Optional<YsmModelSnapshot> after = readPlayerYsmModel(player);
        if (after.isPresent() && after.get().isArisChibi() && !"default".equalsIgnoreCase(targetModel)) {
            // Previous custom model may have been removed; fall back cleanly to YSM default
            runSilentCommand(player.getServer(), "ysm model set " + player.getStringUUID() + " \"default\" \"-\" true");
            after = readPlayerYsmModel(player);
        }

        if (prevDisabled) {
            runSilentCommand(player.getServer(), "ysm model disable " + player.getStringUUID() + " true");
        }

        return after.map(snap -> !snap.isArisChibi() || snap.disabled()).orElse(true);
    }

    /**
     * Enables or disables YSM rendering for a player silently via YSM's official `/ysm model disable` command.
     * Used to yield cleanly to Vanilla Steve/Alex rendering (with two-handed shoulder-cradle arms!) when holding
     * Sword of Light: Supernova while the player is using YSM's built-in Steve or Alex skin.
     */
    public static void setYsmDisabled(ServerPlayer player, boolean disabled) {
        if (!isYsmLoaded() || player == null || player.getServer() == null) {
            return;
        }
        runSilentCommand(player.getServer(), "ysm model disable " + player.getStringUUID() + " " + disabled);
    }

    /**
     * Re-checks the bundled model on disk and triggers `/ysm model reload` silently.
     */
    public static void triggerYsmReload(MinecraftServer server, boolean forceReextract) {
        if (!isYsmLoaded() || server == null) {
            return;
        }
        ensureBundledModelInstalled(forceReextract);
        runSilentCommand(server, "ysm model reload");
    }

    private static void runSilentCommand(MinecraftServer server, String commandWithoutSlash) {
        try {
            CommandSourceStack silentSource = server.createCommandSourceStack()
                    .withPermission(4)
                    .withSuppressedOutput();
            server.getCommands().performPrefixedCommand(silentSource, commandWithoutSlash);
        } catch (Exception ex) {
            ArisGearMod.LOGGER.warn("[ArisGear YSM] Command '{}' failed: {}", commandWithoutSlash, ex.getMessage());
        }
    }

    private static String stripPngSuffix(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 4 && trimmed.toLowerCase(Locale.ROOT).endsWith(".png")) {
            return trimmed.substring(0, trimmed.length() - 4);
        }
        return trimmed;
    }

    private static String quoteArg(String value) {
        String escaped = value.replace("\\", "\\\\").replace("\"", "\\\"");
        return "\"" + escaped + "\"";
    }
}
