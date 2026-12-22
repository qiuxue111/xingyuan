package com.mikutwinblades.client.music;

import com.mikutwinblades.MikuTwinBladesMod;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Parses standard .lrc synchronized lyric files (auto-detecting UTF-8 vs GB18030/GBK so CJK lyrics never mojibake!),
 * locates the exact first singing timestamp (skipping metadata/credit headers), and provides customizable fallback
 * kinetic-typography lyrics from default_lyrics.txt when a song has no companion .lrc file.
 */
public final class MikuLrcParser {
    private static final Pattern TIME_TAG = Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]");
    private static final Pattern OFFSET_TAG = Pattern.compile("\\[offset:\\s*([+-]?\\d+)\\s*]", Pattern.CASE_INSENSITIVE);
    private static final Pattern CREDIT_LINE = Pattern.compile(
            "^(?:作词|作曲|编曲|混音|演唱|词|曲|策划|监制|母带|和声|调校|调教|制作|吉他|贝斯|鼓|弦乐|录音|出品|发行|PV|LRC|Lyric|Composer|Arranger|Vocal)\\s*[:：\\-/].*",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern PAREN_STAGE_CUE = Pattern.compile(
            "^[(\\[（【].*[)\\]）】]$"
    );
    private static final Pattern EN_HUM_WORD = Pattern.compile(
            "^(?:a+h*|o+h*|u+h*|m+h*|h+m+|h+a+|h+e+|h+o+|l+a+|n+a+|d+a+|d+u+|d+o+|w+o+a*h*|y+e+a*h*|y+a+h*|h+e+y+|o+o+h*|e+h+|i+h+|s+h+|b+a+|p+a+|t+a+|r+a+)$",
            Pattern.CASE_INSENSITIVE
    );
    private static final String CJK_HUM_CHARS =
            "啊阿哦喔噢呜乌嗯唔哼哈呵嘿嗨啦拉哒嗒嘀滴咦呀哇哎诶唉欸哟呦呐呢吁嘘嘶唔嗯呜啊"
                    + "あぁいぃうぅえぇおぉんーらりるれろはひふへほわを"
                    + "アァイィウゥエェオォンーラリルレロハヒフヘホワヲ";

    public static final List<String> BUILTIN_FALLBACK_LYRICS = List.of(
            "♪ 01 · MIKU ♪",
            "苍律共鸣",
            "未来の旋律",
            "音浪轰鸣",
            "世界第一的公主殿下",
            "青白流光",
            "初音ミク · 39",
            "旋律降临",
            "千本樱落",
            "ECHO OF 01",
            "音之领域展开",
            "SING FOR FUTURE",
            "苍翠回响",
            "♪ Do-Re-Mi-Fa-So ♪"
    );

    public record LyricLine(float timeSec, String text) {
    }

    public static final class LrcTrack {
        public final List<LyricLine> lines;
        public final float firstVocalSec;

        public LrcTrack(List<LyricLine> lines, float firstVocalSec) {
            this.lines = lines;
            this.firstVocalSec = firstVocalSec;
        }

        public boolean isEmpty() {
            return lines.isEmpty();
        }
    }

    private MikuLrcParser() {
    }

    public static LrcTrack findAndParseCompanionLrc(Path audioFile) {
        if (audioFile == null || audioFile.getParent() == null) {
            return null;
        }
        String fileName = audioFile.getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        String base = (dot > 0) ? fileName.substring(0, dot) : fileName;
        String targetLower = (base + ".lrc").toLowerCase(Locale.ROOT);

        Path exact = audioFile.getParent().resolve(base + ".lrc");
        Path found = Files.isRegularFile(exact) ? exact : null;
        if (found == null) {
            try (Stream<Path> s = Files.list(audioFile.getParent())) {
                found = s.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).equals(targetLower))
                        .findFirst().orElse(null);
            } catch (IOException ignored) {
            }
        }
        if (found == null) {
            return null;
        }
        try {
            byte[] raw = Files.readAllBytes(found);
            return parseLrcText(decodeSmartUtf8OrGbk(raw));
        } catch (IOException ex) {
            MikuTwinBladesMod.LOGGER.warn("Failed reading LRC {}: {}", found.getFileName(), ex.getMessage());
            return null;
        }
    }

    public static String decodeSmartUtf8OrGbk(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "";
        }
        int start = 0;
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) {
            return new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        }
        CharsetDecoder utf8 = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            CharBuffer cb = utf8.decode(ByteBuffer.wrap(bytes, start, bytes.length - start));
            return cb.toString();
        } catch (CharacterCodingException e) {
            try {
                return new String(bytes, Charset.forName("GB18030"));
            } catch (Exception ignored) {
                return new String(bytes, StandardCharsets.UTF_8);
            }
        }
    }

    public static LrcTrack parseLrcText(String content) {
        if (content == null || content.isBlank()) {
            return null;
        }
        float offsetSec = 0.0F;
        Matcher offM = OFFSET_TAG.matcher(content);
        if (offM.find()) {
            try {
                offsetSec = Float.parseFloat(offM.group(1)) / 1000.0F;
            } catch (NumberFormatException ignored) {
            }
        }

        List<LyricLine> parsed = new ArrayList<>();
        String[] rawLines = content.split("\\R");
        for (String raw : rawLines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            Matcher m = TIME_TAG.matcher(line);
            List<Float> stamps = new ArrayList<>();
            int lastEnd = 0;
            while (m.find()) {
                int min = Integer.parseInt(m.group(1));
                int sec = Integer.parseInt(m.group(2));
                String fracStr = m.group(3);
                float frac = 0.0F;
                if (fracStr != null && !fracStr.isEmpty()) {
                    frac = Integer.parseInt(fracStr) / (float) Math.pow(10, fracStr.length());
                }
                float t = Math.max(0.0F, min * 60.0F + sec + frac + offsetSec);
                stamps.add(t);
                lastEnd = m.end();
            }
            if (stamps.isEmpty()) {
                continue;
            }
            String text = line.substring(lastEnd).trim();
            // Strip nested inline word timestamps like <00:12.34>
            text = text.replaceAll("<\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?>", "").trim();
            if (text.isEmpty() || text.equals("//") || text.equals("-")) {
                continue;
            }
            for (float t : stamps) {
                parsed.add(new LyricLine(t, text));
            }
        }

        if (parsed.isEmpty()) {
            return null;
        }
        parsed.sort(Comparator.comparingDouble(LyricLine::timeSec));

        // Skip leading credit lines AND humming/vocalizing intro lines ("啊~", "嗯~", "La la la", "(哼唱)")!
        float firstVocal = parsed.get(0).timeSec();
        for (LyricLine l : parsed) {
            if (!isNonLyricOrHummingLine(l.text())) {
                firstVocal = l.timeSec();
                break;
            }
        }
        return new LrcTrack(parsed, firstVocal);
    }

    public static boolean isNonLyricOrHummingLine(String text) {
        return isCreditOrHeaderLine(text) || isHummingOrVocalizeLine(text);
    }

    public static boolean isCreditOrHeaderLine(String text) {
        if (text == null || text.isBlank()) {
            return true;
        }
        String t = text.trim();
        return CREDIT_LINE.matcher(t).matches()
                || t.startsWith("纯音乐")
                || t.startsWith("Music")
                || (t.contains(" - ") && t.length() < 28 && !t.contains(" "));
    }

    /**
     * Detects humming / vocalizing / ad-lib intro lines ("啊~哦~", "呜呜呜", "嗯~", "啦啦啦", "Ah~ Oh~", "La la la", "(哼唱)").
     */
    public static boolean isHummingOrVocalizeLine(String text) {
        if (text == null || text.isBlank()) {
            return true;
        }
        String trimmed = text.trim();
        if (PAREN_STAGE_CUE.matcher(trimmed).matches()) {
            return true;
        }
        // Strip punctuation, tildes, music notes, brackets, and elongation bars
        String stripped = trimmed.replaceAll("[\\p{Punct}\\s♪♫♬♩~～—…·•。，、！？：；（）【】「」『』《》“”‘’]+", " ").trim();
        if (stripped.isEmpty()) {
            return true;
        }
        String[] tokens = stripped.split("\\s+");
        for (String tok : tokens) {
            if (tok.isEmpty()) continue;
            if (tok.matches("^[A-Za-z]+$")) {
                if (!EN_HUM_WORD.matcher(tok).matches()) {
                    return false; // Real English word!
                }
            } else {
                // Check every CJK/Kana character in token
                for (int i = 0; i < tok.length(); i++) {
                    char c = tok.charAt(i);
                    if (Character.isDigit(c)) continue;
                    if (CJK_HUM_CHARS.indexOf(c) < 0) {
                        return false; // Contains a real lyrical character!
                    }
                }
            }
        }
        return true;
    }

    public static String trimForMeteorDisplay(String raw) {
        if (raw == null || raw.isBlank()) {
            return "♪ 01 · MIKU ♪";
        }
        String clean = raw.replaceAll("\\s+", " ").trim();
        if (clean.length() <= 16) {
            return clean;
        }
        // Prefer breaking at natural space/punctuation near the first half
        for (int i = 10; i <= Math.min(16, clean.length() - 1); i++) {
            char c = clean.charAt(i);
            if (c == ' ' || c == '，' || c == ',' || c == '、' || c == '。' || c == '!' || c == '！') {
                return clean.substring(0, i).trim();
            }
        }
        return clean.substring(0, 15).trim() + "…";
    }

    public static List<String> loadOrCreateFallbackLyrics(Path musicDir) {
        Path file = musicDir.resolve("default_lyrics.txt");
        try {
            if (!Files.exists(file)) {
                String header = "# 无同名 .lrc 歌词文件时，音之领域将随机抽取以下文字砸向敌人（每行一句，可自由修改）\n";
                Files.writeString(file, header + String.join("\n", BUILTIN_FALLBACK_LYRICS) + "\n", StandardCharsets.UTF_8);
                return BUILTIN_FALLBACK_LYRICS;
            }
            List<String> lines = new ArrayList<>();
            for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String s = raw.trim();
                if (!s.isEmpty() && !s.startsWith("#")) {
                    lines.add(s);
                }
            }
            return lines.isEmpty() ? BUILTIN_FALLBACK_LYRICS : lines;
        } catch (IOException ex) {
            return BUILTIN_FALLBACK_LYRICS;
        }
    }
}
