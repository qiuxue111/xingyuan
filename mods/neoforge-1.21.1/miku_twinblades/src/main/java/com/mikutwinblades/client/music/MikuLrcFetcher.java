package com.mikutwinblades.client.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mikutwinblades.MikuTwinBladesMod;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Automatic zero-key open-source LRC lyric fetcher backed by LRCLIB (https://lrclib.net, MIT).
 * - Runs strictly on the background DSP thread with a tight 5s timeout (never blocks rendering or offline play).
 * - Matches the closest track duration to avoid synced-timestamp drift between studio vs live edits.
 * - Saves <songBaseName>.lrc right next to the audio file in config/miku_twinblades/music/ for instant 100% offline reuse!
 */
public final class MikuLrcFetcher {
    private static final String SEARCH_ENDPOINT = "https://lrclib.net/api/search?q=";
    private static final long NEGATIVE_CACHE_MS = 7L * 24L * 3600L * 1000L;
    private static final Pattern TAG_BRACKETS = Pattern.compile("[\\[\\(（【][^\\]\\)）】]{1,28}[\\]\\)）】]");
    private static final Pattern LEADING_INDEX = Pattern.compile("^\\d{1,3}\\s*[.\\-_、]+\\s*");

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private MikuLrcFetcher() {
    }

    /**
     * Fetches and saves a companion .lrc file from LRCLIB when no local .lrc exists next to audioFile.
     * Returns parsed LrcTrack on success, or null cleanly when offline / unmatched.
     */
    public static MikuLrcParser.LrcTrack fetchAndCacheIfMissing(Path audioFile, Path cacheDir, float audioDurationSec, float leadingSilenceSec) {
        if (audioFile == null || audioFile.getParent() == null) {
            return null;
        }
        String fileName = audioFile.getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        String baseName = (dot > 0) ? fileName.substring(0, dot) : fileName;
        Path lrcOut = audioFile.getParent().resolve(baseName + ".lrc");
        if (Files.isRegularFile(lrcOut)) {
            return MikuLrcParser.findAndParseCompanionLrc(audioFile);
        }

        // Respect negative cache so unmatched local/obscure files aren't queried on every replay
        Path missMarker = cacheDir.resolve("nolrc_" + Integer.toHexString(baseName.hashCode()) + ".flag");
        try {
            if (Files.isRegularFile(missMarker)) {
                long age = System.currentTimeMillis() - Files.getLastModifiedTime(missMarker).toMillis();
                if (age >= 0 && age < NEGATIVE_CACHE_MS) {
                    return null;
                }
            }
        } catch (Exception ignored) {
        }

        List<String> queries = buildCandidateQueries(baseName);
        if (queries.isEmpty()) {
            return null;
        }

        String bestLrc = null;
        float bestDiff = Float.POSITIVE_INFINITY;
        boolean networkSucceeded = false;

        for (String q : queries) {
            try {
                String encoded = URLEncoder.encode(q, StandardCharsets.UTF_8);
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create(SEARCH_ENDPOINT + encoded))
                        .timeout(Duration.ofSeconds(5))
                        .header("User-Agent", "MikuTwinBlades/1.0 (Minecraft NeoForge 1.21.1)")
                        .header("Accept", "application/json")
                        .GET()
                        .build();
                HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() != 200) {
                    continue;
                }
                networkSucceeded = true;
                JsonElement root = JsonParser.parseString(resp.body());
                if (!root.isJsonArray()) {
                    continue;
                }
                JsonArray arr = root.getAsJsonArray();
                for (JsonElement el : arr) {
                    if (!el.isJsonObject()) continue;
                    JsonObject obj = el.getAsJsonObject();
                    if (!obj.has("syncedLyrics") || obj.get("syncedLyrics").isJsonNull()) continue;
                    String synced = obj.get("syncedLyrics").getAsString();
                    if (synced == null || synced.isBlank()) continue;

                    float candDur = (obj.has("duration") && !obj.get("duration").isJsonNull())
                            ? obj.get("duration").getAsFloat() : audioDurationSec;
                    float diff = Math.abs(candDur - audioDurationSec);
                    // Reject wildly mismatched versions (e.g. 90s TV-size vs 5-minute full track)
                    if (audioDurationSec > 20.0F && diff > 45.0F) {
                        continue;
                    }
                    if (diff < bestDiff) {
                        MikuLrcParser.LrcTrack check = MikuLrcParser.parseLrcText(synced);
                        if (check != null && !check.isEmpty()) {
                            bestDiff = diff;
                            bestLrc = synced;
                        }
                    }
                }
                if (bestLrc != null && bestDiff <= 12.0F) {
                    break; // Near-exact duration match found!
                }
            } catch (Exception ex) {
                MikuTwinBladesMod.LOGGER.debug("LRCLIB lookup skipped for '{}': {}", q, ex.getMessage());
            }
        }

        if (bestLrc != null) {
            String finalLrc = bestLrc;
            // If video-ripped audio has leading silence >= 0.75s and LRC has no explicit offset, auto-compensate!
            if (leadingSilenceSec >= 0.75F && !bestLrc.toLowerCase().contains("[offset:")) {
                int offMs = Math.round(leadingSilenceSec * 1000.0F);
                finalLrc = "[offset:" + offMs + "]\n" + bestLrc;
            }
            try {
                Files.writeString(lrcOut, finalLrc, StandardCharsets.UTF_8);
                MikuTwinBladesMod.LOGGER.info("Auto-fetched & cached synced LRC from LRCLIB: {}", lrcOut.getFileName());
            } catch (Exception ex) {
                MikuTwinBladesMod.LOGGER.warn("Could not save fetched LRC {}: {}", lrcOut.getFileName(), ex.getMessage());
            }
            return MikuLrcParser.parseLrcText(finalLrc);
        }

        if (networkSucceeded) {
            try {
                Files.createDirectories(cacheDir);
                Files.writeString(missMarker, baseName, StandardCharsets.UTF_8);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    public static List<String> buildCandidateQueries(String baseName) {
        List<String> out = new ArrayList<>();
        if (baseName == null || baseName.isBlank()) {
            return out;
        }
        String cleaned = LEADING_INDEX.matcher(baseName.trim()).replaceFirst("");
        cleaned = TAG_BRACKETS.matcher(cleaned).replaceAll(" ");
        cleaned = cleaned.replace('_', ' ').replaceAll("\\s+", " ").trim();
        if (cleaned.length() >= 2) {
            out.add(cleaned);
        }
        // If filename is "Artist - Title" or "Title - Artist", also try the right/left segments cleanly
        if (cleaned.contains(" - ")) {
            String[] parts = cleaned.split("\\s+-\\s+", 2);
            for (String p : parts) {
                String pt = p.trim();
                if (pt.length() >= 2 && !out.contains(pt)) {
                    out.add(pt);
                }
            }
        }
        return out;
    }
}
