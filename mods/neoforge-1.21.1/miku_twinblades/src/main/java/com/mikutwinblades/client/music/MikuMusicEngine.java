package com.mikutwinblades.client.music;

import com.mikutwinblades.MikuTwinBladesMod;
import com.mikutwinblades.client.MikuTwinBladesClient;
import com.mikutwinblades.client.music.MikuBeatAnalyzer.TrackAnalysis;
import com.mikutwinblades.core.MikuTwinPhase;
import com.mikutwinblades.network.MusicTempoSyncPayload;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * Client-side Custom Music Player & Live Tempo Sync Engine for Miku Twin Tang-Dao · 01:
 * - Scans <gameDir>/config/miku_twinblades/music/ for player-dropped .ogg / .wav / .mp3 tracks.
 * - Decodes & runs pure-Java FFT BPM + chorus-energy analysis asynchronously on a background thread.
 * - Plays tracks directly through Minecraft's LWJGL OpenAL context with exact AL_SEC_OFFSET synchronization.
 * - Drives live weapon attack speed multiplier [0.75x .. 1.75x] synced to server + beat pulse for HUD/blade glow!
 */
public final class MikuMusicEngine {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "MikuTwinBlades-MusicDSP");
        t.setDaemon(true);
        return t;
    });
    private static final AtomicInteger LOAD_GEN = new AtomicInteger(0);

    private static final List<Path> PLAYLIST = new ArrayList<>();
    private static int currentIndex = -1;

    private static Path activeFile = null;
    private static String activeTitle = "";
    private static volatile boolean loading = false;
    private static volatile String loadingName = "";
    private static volatile PendingLoad pendingReady = null;

    private static TrackAnalysis activeAnalysis = null;
    private static MikuLrcParser.LrcTrack activeLrc = null;
    private static List<String> fallbackLyrics = MikuLrcParser.BUILTIN_FALLBACK_LYRICS;
    private static volatile boolean pendingDomainSync = false;
    private static int lrcCursor = 0;
    private static int fallbackCursor = 0;
    private static long lastDomainLyricSentMs = 0L;
    private static int alSource = 0;
    private static int alBuffer = 0;
    private static boolean playing = false;
    private static boolean pausedByMenu = false;

    // Live 32-band real-time FFT spectrum state for the 360° Sound Domain audio visualizer & HUD
    private static final int FFT_SIZE = 1024;
    private static final int SPECTRUM_BANDS = 32;
    private static final float[] HANN_WINDOW = new float[FFT_SIZE];
    private static final float[] FFT_RE = new float[FFT_SIZE];
    private static final float[] FFT_IM = new float[FFT_SIZE];
    private static final float[] RAW_SPECTRUM_32 = new float[SPECTRUM_BANDS];
    private static final float[] LIVE_SPECTRUM_32 = new float[SPECTRUM_BANDS];
    private static final float[] LIVE_PEAKS_32 = new float[SPECTRUM_BANDS];
    private static float[] activeMonoDsp = null;
    private static int activeDspRate = 22050;
    private static long lastSpectrumUpdateNs = 0L;

    static {
        for (int i = 0; i < FFT_SIZE; i++) {
            HANN_WINDOW[i] = (float) (0.5 * (1.0 - Math.cos((2.0 * Math.PI * i) / (FFT_SIZE - 1))));
        }
    }

    // Live rhythm metrics read at 60-240 FPS by HUD & weapon renderer
    private static float smoothedEnergy = 0.35F;
    private static float livePulse = 0.0F;
    private static float liveSpeedMult = 1.0F;
    private static float livePlaybackSec = 0.0F;

    // Network sync throttle
    private static float lastSentSpeed = -1.0F;
    private static float lastSentEnergy = -1.0F;
    private static int syncTicks = 0;

    // Tap-Tempo ring buffer (up to 6 taps within 2.5s gaps)
    private static final long[] TAP_TIMES = new long[6];
    private static int tapCount = 0;
    private static long lastTapMs = 0L;

    public record DomainLyricEvent(String text, int revealTicks) {
    }

    private record PendingLoad(
            int gen, Path file, MikuAudioDecoder.DecodedAudio audio,
            TrackAnalysis analysis, MikuLrcParser.LrcTrack lrc, boolean forDomain
    ) {
    }

    private MikuMusicEngine() {
    }

    public static Path getMusicDir() {
        Path dir = Minecraft.getInstance().gameDirectory.toPath()
                .resolve("config").resolve(MikuTwinBladesMod.MOD_ID).resolve("music");
        ensureMusicDirReady(dir);
        return dir;
    }

    public static Path getCacheDir() {
        return getMusicDir().resolve(".beatcache");
    }

    private static void ensureMusicDirReady(Path dir) {
        try {
            if (!Files.exists(dir)) {
                Files.createDirectories(dir);
            }
            Path readme = dir.resolve("使用说明_README.txt");
            if (!Files.exists(readme)) {
                String guide = """
                        ============================================================
                        初音未来 · 苍律双刃 (Miku Twin Tang-Dao) 自定义音乐攻速联动
                        ============================================================
                        1. 将你的歌曲文件直接拖进本文件夹即可，支持格式：
                           - .mp3  (纯Java内嵌解码，推荐直接拖常见MP3)
                           - .ogg  (MC原生Vorbis，解码最快)
                           - .wav  (无损PCM)
                           注：不支持网易云 .ncm / QQ音乐 .qmc 加密格式。

                        2. 模组会在切歌时本地纯Java自动分析曲速(BPM)与主副歌能量：
                           - 慢歌 / 主歌：出手从容舒展（最低 0.75x）
                           - 快歌 / 副歌爆发：出手前摇、连丢间隔与飞刀回旋同步飙升（最高 1.75x，不削单发伤害）

                        3. 游戏内默认快捷键（可在「选项 -> 按键绑定 -> 初音未来·苍律双刃」修改）：
                           [M] 播放 / 暂停音乐
                           []] 下一首   |   [[] 上一首
                           [=] 倍速修正 (×2 / ÷2)，遇到 160 BPM 算成 80 BPM 时按一下即修正并记住
                           ['] Tap-Tempo：跟着音乐节拍连按 3~4 下即可手动锁定精准 BPM
                           [O] 打开本音乐文件夹并重新扫描新增歌曲

                        4. 也支持在文件名直接标定精准 BPM（依然保留自动副歌能量起伏）：
                           例如：千本樱 [154bpm].mp3  或  初音未来的消失 [240bpm].ogg

                        5. 【三阶段 · 音之领域（左键+右键）声波与可视化说明】：
                           - 展开持续整首乐曲的 360° 实时音频频谱可视化领域（若已在播歌则无缝衔接，未播歌则从头播放）。
                           - 领域内根据歌曲实时 BPM 与能量频率，从脚下持续释放扩散光环波纹，触碰敌对生物即造成伤害！
                           - 若未放入自定义歌曲，仍可使用默认节拍释放脚下波纹与动态频谱边界。
                        ============================================================
                        """;
                Files.writeString(readme, guide, StandardCharsets.UTF_8);
            }
            fallbackLyrics = MikuLrcParser.loadOrCreateFallbackLyrics(dir);
        } catch (IOException ex) {
            MikuTwinBladesMod.LOGGER.warn("Could not prepare music directory: {}", ex.getMessage());
        }
    }

    public static int rescanPlaylist() {
        Path dir = getMusicDir();
        List<Path> found = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir)) {
            s.filter(MikuAudioDecoder::isSupportedAudioFile)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase()))
                    .forEach(found::add);
        } catch (IOException ex) {
            MikuTwinBladesMod.LOGGER.warn("Failed scanning music folder: {}", ex.getMessage());
        }
        PLAYLIST.clear();
        PLAYLIST.addAll(found);
        if (activeFile != null) {
            currentIndex = PLAYLIST.indexOf(activeFile);
        } else if (!PLAYLIST.isEmpty()) {
            currentIndex = 0;
        } else {
            currentIndex = -1;
        }
        return PLAYLIST.size();
    }

    public static void openMusicFolderAndRescan() {
        Path dir = getMusicDir();
        int count = rescanPlaylist();
        Util.getPlatform().openFile(dir.toFile());
        notifyPlayer("♪ 已打开音乐目录并扫描到 " + count + " 首歌曲（支持 .mp3 / .ogg / .wav）");
    }

    public static void togglePlayPause() {
        // If Sound Domain ultimate is active, pressing [M] immediately cancels the domain AND pauses/stops music!
        if (MikuTwinBladesClient.isSoundDomainActive()) {
            boolean wasPlaying = false;
            if (loading) {
                LOAD_GEN.incrementAndGet();
                loading = false;
                pendingReady = null;
                wasPlaying = true;
            }
            if (alSource != 0 && AL10.alGetSourcei(alSource, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING) {
                AL10.alSourcePause(alSource);
                wasPlaying = true;
            }
            playing = false;
            pausedByMenu = false;
            MikuTwinBladesClient.onDomainSongEnded();
            notifyPlayer(wasPlaying
                    ? "⏹ 已取消音之领域并暂停：" + (activeTitle.isEmpty() ? "音乐" : activeTitle)
                    : "⏹ 已取消音之领域");
            forceSyncSoon();
            return;
        }
        if (PLAYLIST.isEmpty()) {
            rescanPlaylist();
        }
        if (PLAYLIST.isEmpty()) {
            openMusicFolderAndRescan();
            notifyPlayer("♪ 曲库为空！请将 .mp3 / .ogg / .wav 拖入刚打开的文件夹后再按 [M]");
            return;
        }
        if (loading) {
            notifyPlayer("♪ 正在分析曲目节奏，请稍候...");
            return;
        }
        if (alSource == 0 || activeAnalysis == null) {
            int idx = (currentIndex >= 0 && currentIndex < PLAYLIST.size()) ? currentIndex : 0;
            startLoadingTrack(idx);
            return;
        }
        int state = AL10.alGetSourcei(alSource, AL10.AL_SOURCE_STATE);
        if (state == AL10.AL_PLAYING) {
            AL10.alSourcePause(alSource);
            playing = false;
            pausedByMenu = false;
            notifyPlayer("⏸ 已暂停：" + activeTitle + "（攻速恢复 1.00x）");
        } else {
            AL10.alSourcePlay(alSource);
            playing = true;
            pausedByMenu = false;
            notifyPlayer("▶ 继续播放：" + activeTitle);
        }
        forceSyncSoon();
    }

    public static void nextTrack() {
        if (PLAYLIST.isEmpty()) {
            rescanPlaylist();
        }
        if (PLAYLIST.isEmpty()) {
            openMusicFolderAndRescan();
            return;
        }
        int next = (currentIndex + 1) % PLAYLIST.size();
        startLoadingTrack(next);
    }

    public static void prevTrack() {
        if (PLAYLIST.isEmpty()) {
            rescanPlaylist();
        }
        if (PLAYLIST.isEmpty()) {
            openMusicFolderAndRescan();
            return;
        }
        int prev = (currentIndex <= 0) ? (PLAYLIST.size() - 1) : (currentIndex - 1);
        startLoadingTrack(prev);
    }

    /** Cycles octave correction 1.0x -> 2.0x -> 0.5x and persists to cache! */
    public static void cycleOctaveCorrection() {
        if (activeAnalysis == null || activeFile == null) {
            notifyPlayer("♪ 请先按 [M] 播放一首歌曲后再调整倍速");
            return;
        }
        activeAnalysis.userBpmOverride = -1.0F;
        if (Math.abs(activeAnalysis.octaveMultiplier - 1.0F) < 0.1F) {
            activeAnalysis.octaveMultiplier = 2.0F;
        } else if (activeAnalysis.octaveMultiplier > 1.5F) {
            activeAnalysis.octaveMultiplier = 0.5F;
        } else {
            activeAnalysis.octaveMultiplier = 1.0F;
        }
        MikuBeatAnalyzer.saveOverrides(activeFile, getCacheDir(), activeAnalysis);
        notifyPlayer(String.format("♪ 节拍倍率已切为 %.1fx -> 当前有效 BPM: %.0f",
                activeAnalysis.octaveMultiplier, activeAnalysis.effectiveBpm()));
        forceSyncSoon();
    }

    /** Tap-Tempo: tap 3-4 beats to lock exact custom BPM and persist to cache! */
    public static void tapTempo() {
        if (activeAnalysis == null || activeFile == null) {
            notifyPlayer("♪ 请先按 [M] 播放一首歌曲后再使用 Tap-Tempo 测速");
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastTapMs > 2200L) {
            tapCount = 0;
        }
        lastTapMs = now;
        if (tapCount < TAP_TIMES.length) {
            TAP_TIMES[tapCount++] = now;
        } else {
            System.arraycopy(TAP_TIMES, 1, TAP_TIMES, 0, TAP_TIMES.length - 1);
            TAP_TIMES[TAP_TIMES.length - 1] = now;
        }
        if (tapCount < 3) {
            notifyPlayer("♪ Tap-Tempo 采样 (" + tapCount + "/3)，继续跟着鼓点按...");
            return;
        }
        double totalMs = TAP_TIMES[tapCount - 1] - TAP_TIMES[0];
        double avgInterval = totalMs / (tapCount - 1);
        if (avgInterval > 150.0 && avgInterval < 1500.0) {
            float tappedBpm = Mth.clamp((float) Math.round(60000.0 / avgInterval), 55.0F, 260.0F);
            activeAnalysis.userBpmOverride = tappedBpm;
            activeAnalysis.octaveMultiplier = 1.0F;
            MikuBeatAnalyzer.saveOverrides(activeFile, getCacheDir(), activeAnalysis);
            notifyPlayer(String.format("♪ Tap-Tempo 已锁定：%.0f BPM（已保存至缓存）", tappedBpm));
            forceSyncSoon();
        }
    }

    public static int getEstimatedDomainDurationTicks() {
        if (activeAnalysis != null) {
            float startSec = isActivelyPlaying() ? livePlaybackSec : 0.0F;
            float remSec = Math.max(12.0F, activeAnalysis.durationSec - startSec);
            return Mth.clamp(Math.round(remSec * 20.0F) + 20, 240, 14400);
        }
        return 2400; // Initial 120s buffer while async decoding finishes, then synced to exact song duration!
    }

    /**
     * Triggered when Stage 3 Sound Domain unfolds (Left + Right Click):
     * - If music is ALREADY actively playing: keeps playing seamlessly without restarting!
     * - Otherwise: starts playing cleanly from 0:00 for one full song!
     */
    public static void startOrContinueForDomain() {
        fallbackLyrics = MikuLrcParser.loadOrCreateFallbackLyrics(getMusicDir());
        lastDomainLyricSentMs = 0L;
        if (PLAYLIST.isEmpty()) {
            rescanPlaylist();
        }
        if (PLAYLIST.isEmpty()) {
            notifyPlayer("♪ 音之领域展开！（未放入自定义歌曲，启用内置节拍声波共鸣）");
            return;
        }
        if (isActivelyPlaying() && alSource != 0 && activeAnalysis != null && !loading) {
            // Already playing -> continue seamlessly from current playback timestamp!
            resetLrcCursorTo(livePlaybackSec);
            int remTicks = getEstimatedDomainDurationTicks();
            MikuTwinBladesClient.onDomainTrackSynced(remTicks, false);
            notifyPlayer("♪ 音之领域展开！无缝接续当前乐曲：" + activeTitle);
            return;
        }
        if (alSource != 0 && activeAnalysis != null && !loading) {
            // Loaded but paused/stopped -> start cleanly from 0:00!
            AL10.alSourceStop(alSource);
            AL10.alSourcef(alSource, AL11.AL_SEC_OFFSET, 0.0F);
            AL10.alSourcePlay(alSource);
            Minecraft mc = Minecraft.getInstance();
            mc.getMusicManager().stopPlaying();
            mc.getSoundManager().stop(null, SoundSource.MUSIC);
            playing = true;
            pausedByMenu = false;
            livePlaybackSec = 0.0F;
            lrcCursor = 0;
            forceSyncSoon();
            int remTicks = getEstimatedDomainDurationTicks();
            MikuTwinBladesClient.onDomainTrackSynced(remTicks, false);
            notifyPlayer("♪ 音之领域展开！从头播放：" + activeTitle);
            return;
        }
        int idx = (currentIndex >= 0 && currentIndex < PLAYLIST.size()) ? currentIndex : 0;
        pendingDomainSync = true;
        startLoadingTrack(idx, true);
    }

    /**
     * Polls the next lyric event to spawn inside Sound Domain:
     * - With a companion .lrc file: triggers strictly at exact line.timeSec() (never early!) with revealTicks
     *   matching the singing duration until the next lyric line so characters appear one-by-one while sung,
     *   then slam onto the enemy right as the next lyric begins!
     * - Without .lrc: falls back to default_lyrics.txt with 34-tick typewriter reveal.
     */
    public static DomainLyricEvent pollNextDomainLyric() {
        long nowMs = System.currentTimeMillis();
        if (hasActiveLrc()) {
            if (!isActivelyPlaying() || (nowMs - lastDomainLyricSentMs) < 150L) {
                return null;
            }
            float sec = livePlaybackSec; // Exact playback timestamp — never appear before singing!
            while (lrcCursor < activeLrc.lines.size()) {
                MikuLrcParser.LyricLine line = activeLrc.lines.get(lrcCursor);
                if (line.timeSec() <= sec) {
                    lrcCursor++;
                    if (!MikuLrcParser.isNonLyricOrHummingLine(line.text())) {
                        // Look ahead to the next real lyric timestamp so reveal completes right before next line!
                        float nextSec = -1.0F;
                        for (int j = lrcCursor; j < activeLrc.lines.size(); j++) {
                            MikuLrcParser.LyricLine nxt = activeLrc.lines.get(j);
                            if (!MikuLrcParser.isNonLyricOrHummingLine(nxt.text()) && nxt.timeSec() > line.timeSec() + 0.25F) {
                                nextSec = nxt.timeSec();
                                break;
                            }
                        }
                        float singDur = (nextSec > 0.0F)
                                ? Mth.clamp(nextSec - line.timeSec(), 0.85F, 5.20F)
                                : 2.20F;
                        int revealTicks = Mth.clamp(Math.round(singDur * 20.0F), 16, 104);
                        lastDomainLyricSentMs = nowMs;
                        return new DomainLyricEvent(MikuLrcParser.trimForMeteorDisplay(line.text()), revealTicks);
                    }
                } else {
                    break;
                }
            }
            return null;
        }

        // No .lrc companion file -> fallback phrase cadence with character-by-character reveal!
        if (nowMs - lastDomainLyricSentMs < 1850L) {
            return null;
        }
        lastDomainLyricSentMs = nowMs;
        if (fallbackLyrics == null || fallbackLyrics.isEmpty()) {
            fallbackLyrics = MikuLrcParser.BUILTIN_FALLBACK_LYRICS;
        }
        String text = fallbackLyrics.get(fallbackCursor % fallbackLyrics.size());
        fallbackCursor++;
        return new DomainLyricEvent(MikuLrcParser.trimForMeteorDisplay(text), 34);
    }

    public static boolean hasActiveLrc() {
        return activeLrc != null && !activeLrc.isEmpty();
    }

    private static float resolveVocalStartSec(MikuLrcParser.LrcTrack lrc, TrackAnalysis analysis) {
        if (lrc != null && !lrc.isEmpty()) {
            return Mth.clamp(lrc.firstVocalSec, 0.0F, Math.max(0.0F, analysis.durationSec - 3.0F));
        }
        return Mth.clamp(analysis.vocalStartSec, 0.0F, Math.max(0.0F, analysis.durationSec - 3.0F));
    }

    private static void resetLrcCursorTo(float sec) {
        lrcCursor = 0;
        if (activeLrc == null || activeLrc.isEmpty()) {
            return;
        }
        while (lrcCursor < activeLrc.lines.size() && activeLrc.lines.get(lrcCursor).timeSec() < sec) {
            lrcCursor++;
        }
    }

    private static void startLoadingTrack(int index) {
        startLoadingTrack(index, false);
    }

    private static void startLoadingTrack(int index, boolean forDomain) {
        if (index < 0 || index >= PLAYLIST.size()) {
            return;
        }
        Path file = PLAYLIST.get(index);
        currentIndex = index;
        String cleanName = stripExtension(file.getFileName().toString());
        int gen = LOAD_GEN.incrementAndGet();
        loading = true;
        loadingName = cleanName;
        pendingReady = null;
        if (!forDomain) {
            notifyPlayer("♪ 正在本地分析节奏：" + cleanName + "...");
        }

        Path cacheDir = getCacheDir();
        WORKER.submit(() -> {
            try {
                MikuAudioDecoder.DecodedAudio audio = MikuAudioDecoder.decode(file);
                TrackAnalysis analysis = MikuBeatAnalyzer.loadOrAnalyze(file, cacheDir, audio);
                // Keep local companion .lrc loading instant & offline (online lyric meteors currently paused)
                MikuLrcParser.LrcTrack lrc = MikuLrcParser.findAndParseCompanionLrc(file);
                if (LOAD_GEN.get() == gen) {
                    pendingReady = new PendingLoad(gen, file, audio, analysis, lrc, forDomain || pendingDomainSync);
                    pendingDomainSync = false;
                }
            } catch (Exception ex) {
                MikuTwinBladesMod.LOGGER.error("Failed loading track {}: {}", file.getFileName(), ex.getMessage());
                if (LOAD_GEN.get() == gen) {
                    loading = false;
                    pendingDomainSync = false;
                    Minecraft.getInstance().execute(() ->
                            notifyPlayer("⚠ 无法解码音频：" + cleanName + "（请确认不是加密文件）"));
                }
            }
        });
    }

    private static float estimateLeadingSilenceSec(float[] mono, int rate) {
        if (mono == null || rate <= 0) return 0.0F;
        int hop = Math.max(1, rate / 4); // 0.25s steps
        int limit = Math.min(mono.length, rate * 10);
        for (int off = 0; off + hop <= limit; off += hop) {
            double sq = 0.0;
            for (int i = 0; i < hop; i++) {
                float s = mono[off + i];
                sq += s * s;
            }
            if (Math.sqrt(sq / hop) > 0.004) {
                return (float) off / (float) rate;
            }
        }
        return 0.0F;
    }

    public static void tickClient() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return;
        }

        // Consume finished background decode + DSP analysis on the OpenAL/render thread
        PendingLoad ready = pendingReady;
        if (ready != null) {
            pendingReady = null;
            if (ready.gen == LOAD_GEN.get()) {
                startOpenAlPlayback(ready);
            }
        }

        // Suppress vanilla Minecraft background music whenever custom music is loading or playing!
        if (playing || loading) {
            mc.getMusicManager().stopPlaying();
            if (syncTicks % 10 == 0) {
                mc.getSoundManager().stop(null, SoundSource.MUSIC);
            }
        }

        // Handle game pause cleanly
        boolean gamePaused = mc.isPaused();
        if (alSource != 0) {
            int state = AL10.alGetSourcei(alSource, AL10.AL_SOURCE_STATE);
            if (gamePaused && playing && state == AL10.AL_PLAYING) {
                AL10.alSourcePause(alSource);
                pausedByMenu = true;
            } else if (!gamePaused && pausedByMenu && playing) {
                AL10.alSourcePlay(alSource);
                pausedByMenu = false;
            }

            // Update OpenAL gain synced to Master x Jukebox/Records volume (stays audible even when vanilla MC Music=0!)
            float master = mc.options.getSoundSourceVolume(SoundSource.MASTER);
            float records = mc.options.getSoundSourceVolume(SoundSource.RECORDS);
            float gain = Mth.clamp(master * (records > 0.01F ? records : 0.65F) * 0.72F, 0.0F, 1.0F);
            AL10.alSourcef(alSource, AL10.AL_GAIN, gain);

            // When current track finishes cleanly: if Sound Domain is active, end the domain at the exact end of the song!
            if (playing && !gamePaused && state == AL10.AL_STOPPED && !loading) {
                if (MikuTwinBladesClient.isSoundDomainActive()) {
                    playing = false;
                    MikuTwinBladesClient.onDomainSongEnded();
                    notifyPlayer("♪ 曲终 · 音之领域收束");
                    forceSyncSoon();
                } else if (PLAYLIST.size() > 1) {
                    nextTrack();
                } else if (PLAYLIST.size() == 1) {
                    AL10.alSourcePlay(alSource);
                }
            }
        }

        // Compute live energy, beat pulse, and smooth weapon speed multiplier
        if (playing && !gamePaused && alSource != 0 && activeAnalysis != null) {
            livePlaybackSec = Math.max(0.0F, AL10.alGetSourcef(alSource, AL11.AL_SEC_OFFSET));
            float rawE = activeAnalysis.sampleEnergy(livePlaybackSec);
            float rawP = activeAnalysis.samplePulse(livePlaybackSec);
            smoothedEnergy = Mth.lerp(0.22F, smoothedEnergy, rawE);
            livePulse = Math.max(rawP, livePulse * 0.72F);

            float bpm = activeAnalysis.effectiveBpm();
            float bpmFactor = 1.0F + ((bpm - 125.0F) / 125.0F) * 0.58F;
            float energyBoost = (smoothedEnergy - 0.35F) * 0.48F;
            float targetSpeed = Mth.clamp(bpmFactor + energyBoost, MikuTwinPhase.MIN_TEMPO_SPEED, MikuTwinPhase.MAX_TEMPO_SPEED);
            liveSpeedMult = Mth.lerp(0.24F, liveSpeedMult, targetSpeed);
        } else {
            smoothedEnergy = Mth.lerp(0.15F, smoothedEnergy, 0.35F);
            livePulse *= 0.70F;
            liveSpeedMult = Mth.lerp(0.20F, liveSpeedMult, 1.0F);
        }

        // Keep live 32-band FFT spectrum warm even when domain is active
        refreshLiveSpectrumIfNeeded();

        // Sync live tempo speed + live energy smoothly to server (drives both attack speed and beat-frequency ripples!)
        syncTicks++;
        boolean active = isActivelyPlaying();
        float targetNetSpeed = active ? liveSpeedMult : 1.0F;
        float energyOut = active ? smoothedEnergy : 0.45F;
        if (Math.abs(targetNetSpeed - lastSentSpeed) >= 0.025F
                || Math.abs(energyOut - lastSentEnergy) >= 0.06F
                || (active && syncTicks >= 6)
                || (!active && lastSentSpeed != 1.0F)) {
            syncTicks = 0;
            lastSentSpeed = targetNetSpeed;
            lastSentEnergy = energyOut;
            float bpmOut = (active && activeAnalysis != null) ? activeAnalysis.effectiveBpm() : 125.0F;
            PacketDistributor.sendToServer(new MusicTempoSyncPayload(targetNetSpeed, bpmOut, energyOut, active));
        }
    }

    private static void startOpenAlPlayback(PendingLoad ready) {
        releaseOpenAl();
        MikuAudioDecoder.DecodedAudio audio = ready.audio;
        ShortBuffer sb = MemoryUtil.memAllocShort(audio.pcm16().length);
        try {
            sb.put(audio.pcm16()).flip();
            alBuffer = AL10.alGenBuffers();
            int format = (audio.channels() == 1) ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16;
            AL10.alBufferData(alBuffer, format, sb, audio.sampleRate());

            alSource = AL10.alGenSources();
            AL10.alSourcei(alSource, AL10.AL_BUFFER, alBuffer);
            AL10.alSourcei(alSource, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
            AL10.alSource3f(alSource, AL10.AL_POSITION, 0.0F, 0.0F, 0.0F);
            AL10.alSourcei(alSource, AL10.AL_LOOPING, AL10.AL_FALSE);

            activeFile = ready.file;
            activeTitle = stripExtension(ready.file.getFileName().toString());
            activeAnalysis = ready.analysis;
            activeLrc = ready.lrc;
            activeMonoDsp = audio.monoDsp();
            activeDspRate = Math.max(8000, audio.dspSampleRate());
            Arrays.fill(LIVE_SPECTRUM_32, 0.0F);
            Arrays.fill(LIVE_PEAKS_32, 0.0F);

            AL10.alSourcePlay(alSource);
            Minecraft mc = Minecraft.getInstance();
            mc.getMusicManager().stopPlaying();
            mc.getSoundManager().stop(null, SoundSource.MUSIC);

            playing = true;
            pausedByMenu = false;
            loading = false;
            livePlaybackSec = 0.0F;
            lrcCursor = 0;
            forceSyncSoon();

            if (ready.forDomain && MikuTwinBladesClient.isSoundDomainActive()) {
                int remTicks = getEstimatedDomainDurationTicks();
                MikuTwinBladesClient.onDomainTrackSynced(remTicks, false);
                notifyPlayer(String.format("♪ 音之领域展开！从头播放：%s（%.0f BPM 声波波纹共鸣）",
                        activeTitle, activeAnalysis.effectiveBpm()));
            } else {
                notifyPlayer(String.format("▶ %s  |  %.0f BPM（[=]倍速 [']手点测速）",
                        activeTitle, activeAnalysis.effectiveBpm()));
            }
        } catch (Exception ex) {
            MikuTwinBladesMod.LOGGER.error("OpenAL playback error: {}", ex.getMessage());
            releaseOpenAl();
            loading = false;
            notifyPlayer("⚠ OpenAL 播放失败：" + ex.getMessage());
        } finally {
            MemoryUtil.memFree(sb);
        }
    }

    public static void stopAndCleanup() {
        LOAD_GEN.incrementAndGet();
        loading = false;
        pendingReady = null;
        playing = false;
        pausedByMenu = false;
        liveSpeedMult = 1.0F;
        livePulse = 0.0F;
        lastSentSpeed = -1.0F;
        lastSentEnergy = -1.0F;
        releaseOpenAl();
    }

    private static void releaseOpenAl() {
        activeMonoDsp = null;
        Arrays.fill(LIVE_SPECTRUM_32, 0.0F);
        Arrays.fill(LIVE_PEAKS_32, 0.0F);
        if (alSource != 0) {
            try {
                AL10.alSourceStop(alSource);
                AL10.alSourcei(alSource, AL10.AL_BUFFER, 0);
                AL10.alDeleteSources(alSource);
            } catch (Exception ignored) {
            }
            alSource = 0;
        }
        if (alBuffer != 0) {
            try {
                AL10.alDeleteBuffers(alBuffer);
            } catch (Exception ignored) {
            }
            alBuffer = 0;
        }
    }

    private static void forceSyncSoon() {
        syncTicks = 99;
    }

    private static void notifyPlayer(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.literal(text), true);
        }
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return (dot > 0) ? name.substring(0, dot) : name;
    }

    // ---- HUD & Visual Query Accessors ----
    public static boolean isActivelyPlaying() {
        return playing && !pausedByMenu && alSource != 0 && activeAnalysis != null;
    }

    public static boolean isLoading() {
        return loading;
    }

    public static String getDisplayTitle() {
        if (loading) {
            return "分析中: " + loadingName;
        }
        if (activeTitle.isEmpty()) {
            return "按 [M] 播放自定义音乐";
        }
        return activeTitle;
    }

    public static float getEffectiveBpm() {
        return (activeAnalysis != null) ? activeAnalysis.effectiveBpm() : 125.0F;
    }

    public static float getLiveSpeedMult() {
        return isActivelyPlaying() ? liveSpeedMult : 1.0F;
    }

    public static float getSmoothedEnergy() {
        return isActivelyPlaying() ? smoothedEnergy : 0.25F;
    }

    public static float getLivePulse() {
        return isActivelyPlaying() ? livePulse : 0.0F;
    }

    public static float getProgress01() {
        if (activeAnalysis == null || activeAnalysis.durationSec <= 0.1F) {
            return 0.0F;
        }
        return Mth.clamp(livePlaybackSec / activeAnalysis.durationSec, 0.0F, 1.0F);
    }

    public static String getTuningBadge() {
        if (activeAnalysis == null) {
            return "";
        }
        if (activeAnalysis.userBpmOverride > 1.0F) {
            return "LOCK";
        }
        if (Math.abs(activeAnalysis.octaveMultiplier - 1.0F) > 0.1F) {
            return String.format("×%.1f", activeAnalysis.octaveMultiplier);
        }
        return "DSP";
    }

    // ---- Real-Time 32-Band FFT Audio Spectrum Analyzer (60Hz Frame-Synced) ----
    public static float[] getLiveSpectrum32() {
        refreshLiveSpectrumIfNeeded();
        return LIVE_SPECTRUM_32;
    }

    public static float[] getLiveSpectrumPeaks32() {
        refreshLiveSpectrumIfNeeded();
        return LIVE_PEAKS_32;
    }

    private static void refreshLiveSpectrumIfNeeded() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.isPaused()) {
            return;
        }
        long nowNs = System.nanoTime();
        float dt = (lastSpectrumUpdateNs == 0L)
                ? 0.016F
                : Mth.clamp((nowNs - lastSpectrumUpdateNs) * 1.0E-9F, 0.0F, 0.10F);
        if (lastSpectrumUpdateNs != 0L && dt < 0.014F) {
            return;
        }
        lastSpectrumUpdateNs = nowNs;

        float[] mono = activeMonoDsp;
        if (isActivelyPlaying() && mono != null && mono.length >= FFT_SIZE) {
            float exactSec = Math.max(0.0F, AL10.alGetSourcef(alSource, AL11.AL_SEC_OFFSET));
            computeSpectrumBands(mono, activeDspRate, exactSec, RAW_SPECTRUM_32);
        } else {
            // Smooth musical fallback wave when Sound Domain is unfolded without a loaded song
            float t = (nowNs % 1_000_000_000_000L) * 1.0E-9F;
            for (int b = 0; b < SPECTRUM_BANDS; b++) {
                float u = b / (float) (SPECTRUM_BANDS - 1);
                float w1 = 0.5F + 0.5F * Mth.sin(t * 4.2F - u * 7.5F);
                float w2 = 0.5F + 0.5F * Mth.sin(t * 7.1F + u * 13.0F);
                float env = 0.65F + 0.35F * Mth.sin(u * Mth.PI);
                RAW_SPECTRUM_32[b] = Mth.clamp((0.16F + 0.36F * w1 + 0.18F * w2) * env, 0.08F, 0.85F);
            }
        }

        float riseAlpha = Math.min(1.0F, dt * 26.0F);
        float fallAlpha = Math.min(1.0F, dt * 11.0F);
        float peakDrop = dt * 0.62F;
        for (int b = 0; b < SPECTRUM_BANDS; b++) {
            float target = RAW_SPECTRUM_32[b];
            float cur = LIVE_SPECTRUM_32[b];
            float next = (target >= cur)
                    ? Mth.lerp(riseAlpha, cur, target)
                    : Mth.lerp(fallAlpha, cur, target);
            LIVE_SPECTRUM_32[b] = next;
            if (next >= LIVE_PEAKS_32[b]) {
                LIVE_PEAKS_32[b] = next;
            } else {
                LIVE_PEAKS_32[b] = Math.max(next, LIVE_PEAKS_32[b] - peakDrop);
            }
        }
    }

    /**
     * Pure deterministic 1024-pt Hann-windowed Radix-2 FFT binned into 32 logarithmic bands (45 Hz .. 9500 Hz).
     * Zero allocations per frame and directly unit-testable offline without OpenAL!
     */
    public static void computeSpectrumBands(float[] mono, int sampleRate, float playbackSec, float[] out32) {
        if (mono == null || mono.length < FFT_SIZE || sampleRate <= 0 || out32 == null || out32.length < SPECTRUM_BANDS) {
            return;
        }
        int center = Math.round(playbackSec * sampleRate);
        int start = Mth.clamp(center - FFT_SIZE / 2, 0, mono.length - FFT_SIZE);

        for (int i = 0; i < FFT_SIZE; i++) {
            FFT_RE[i] = mono[start + i] * HANN_WINDOW[i];
            FFT_IM[i] = 0.0F;
        }
        fftRadix2(FFT_RE, FFT_IM);

        double fMin = 45.0;
        double fMax = Math.min(9500.0, sampleRate * 0.45);
        double logRatio = Math.log(fMax / fMin);
        double invNorm = 1.0 / (FFT_SIZE * 0.25);

        for (int b = 0; b < SPECTRUM_BANDS; b++) {
            double f0 = fMin * Math.exp((logRatio * b) / SPECTRUM_BANDS);
            double f1 = fMin * Math.exp((logRatio * (b + 1)) / SPECTRUM_BANDS);
            int bin0 = Math.max(1, (int) Math.floor((f0 * FFT_SIZE) / sampleRate));
            int bin1 = Math.max(bin0 + 1, Math.min(FFT_SIZE / 2 - 1, (int) Math.ceil((f1 * FFT_SIZE) / sampleRate)));

            double sumSq = 0.0;
            double peakMag = 0.0;
            int count = bin1 - bin0;
            for (int k = bin0; k < bin1; k++) {
                double re = FFT_RE[k];
                double im = FFT_IM[k];
                double mag = Math.sqrt(re * re + im * im) * invNorm;
                sumSq += mag * mag;
                if (mag > peakMag) {
                    peakMag = mag;
                }
            }
            double rms = Math.sqrt(sumSq / Math.max(1, count));
            double blended = rms * 0.65 + peakMag * 0.35;

            // Gentle perceptual tilt so mids & treble shimmer visibly beside bass kicks
            double tilt = 0.82 + 0.078 * b;
            double db = 20.0 * Math.log10(blended * tilt + 1.0E-5);
            float norm = Mth.clamp((float) ((db + 46.0) / 36.0), 0.0F, 1.0F);
            out32[b] = (float) Math.pow(norm, 1.12);
        }
    }

    private static void fftRadix2(float[] re, float[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) {
                j ^= bit;
            }
            j ^= bit;
            if (i < j) {
                float tr = re[i];
                re[i] = re[j];
                re[j] = tr;
                float ti = im[i];
                im[i] = im[j];
                im[j] = ti;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2.0 * Math.PI / len;
            float wLenRe = (float) Math.cos(ang);
            float wLenIm = (float) Math.sin(ang);
            int half = len >> 1;
            for (int i = 0; i < n; i += len) {
                float wRe = 1.0F;
                float wIm = 0.0F;
                for (int j = 0; j < half; j++) {
                    int u = i + j;
                    int v = u + half;
                    float vr = re[v] * wRe - im[v] * wIm;
                    float vi = re[v] * wIm + im[v] * wRe;
                    re[v] = re[u] - vr;
                    im[v] = im[u] - vi;
                    re[u] += vr;
                    im[u] += vi;
                    float nextRe = wRe * wLenRe - wIm * wLenIm;
                    wIm = wRe * wLenIm + wIm * wLenRe;
                    wRe = nextRe;
                }
            }
        }
    }
}
