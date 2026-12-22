package com.mikutwinblades.client.music;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mikutwinblades.MikuTwinBladesMod;
import net.minecraft.util.Mth;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java Local DSP Beat & Energy Analyzer (zero AI, zero external dependencies):
 * 1) Computes 1024-pt Radix-2 FFT multi-band spectral flux (kick bass / snare-vocal mid / hi-hat high).
 * 2) Runs autocorrelation + harmonic comb-filter tempo estimation across 72..204 BPM with Vocaloid prior.
 * 3) Extracts a 20 Hz (50ms) normalized energy timeline (verse vs chorus surge!) and transient drum pulse curve.
 * 4) Persists tiny per-track JSON caches (~8KB) including user octave (x2 / /2) or Tap-Tempo overrides.
 */
public final class MikuBeatAnalyzer {
    private static final int FFT_SIZE = 1024;
    private static final int HOP_SIZE = 512;
    public static final int TIMELINE_HZ = 20; // 50ms resolution
    private static final float MIN_BPM = 72.0F;
    private static final float MAX_BPM = 204.0F;
    private static final Pattern FILENAME_BPM_PATTERN =
            Pattern.compile("(?:\\[|\\(|_|\\s|-)(\\d{2,3}(?:\\.\\d)?)\\s*bpm(?:\\]|\\)|$|_|\\s|-)", Pattern.CASE_INSENSITIVE);
    private static final int CACHE_VERSION = 3;
    private static final Gson GSON = new GsonBuilder().create();

    public static final class TrackAnalysis {
        public final float detectedBpm;
        public float userBpmOverride;   // <= 0 means use detectedBpm * octaveMultiplier
        public float octaveMultiplier;  // 1.0, 2.0, or 0.5
        public final float durationSec;
        public final float vocalStartSec; // Auto-detected vocal band entry (fallback when no .lrc exists)
        public final float[] energyCurve; // [0..1] at 20 Hz (verse vs chorus intensity)
        public final float[] pulseCurve;  // [0..1] at 20 Hz (beat transient pulse)

        public TrackAnalysis(float detectedBpm, float userBpmOverride, float octaveMultiplier,
                             float durationSec, float vocalStartSec, float[] energyCurve, float[] pulseCurve) {
            this.detectedBpm = detectedBpm;
            this.userBpmOverride = userBpmOverride;
            this.octaveMultiplier = octaveMultiplier;
            this.durationSec = durationSec;
            this.vocalStartSec = vocalStartSec;
            this.energyCurve = energyCurve;
            this.pulseCurve = pulseCurve;
        }

        public float effectiveBpm() {
            float raw = (userBpmOverride > 1.0F) ? userBpmOverride : (detectedBpm * octaveMultiplier);
            return Mth.clamp(raw, 55.0F, 260.0F);
        }

        public float sampleEnergy(float sec) {
            return sampleCurve(energyCurve, sec);
        }

        public float samplePulse(float sec) {
            return sampleCurve(pulseCurve, sec);
        }

        private static float sampleCurve(float[] curve, float sec) {
            if (curve == null || curve.length == 0) {
                return 0.35F;
            }
            float fIdx = sec * TIMELINE_HZ;
            int i0 = Mth.clamp((int) Math.floor(fIdx), 0, curve.length - 1);
            int i1 = Math.min(curve.length - 1, i0 + 1);
            float frac = Mth.clamp(fIdx - i0, 0.0F, 1.0F);
            return Mth.lerp(frac, curve[i0], curve[i1]);
        }
    }

    private MikuBeatAnalyzer() {
    }

    public static TrackAnalysis loadOrAnalyze(Path audioFile, Path cacheDir, MikuAudioDecoder.DecodedAudio audio) {
        Path cacheFile = cachePathFor(audioFile, cacheDir);
        long size = 0L;
        long mtime = 0L;
        try {
            size = Files.size(audioFile);
            mtime = Files.getLastModifiedTime(audioFile).toMillis();
        } catch (IOException ignored) {
        }

        TrackAnalysis cached = tryLoadCache(cacheFile, size, mtime);
        if (cached != null) {
            return cached;
        }

        float tagBpm = parseFilenameBpm(audioFile.getFileName().toString());
        TrackAnalysis fresh = analyzeMonoDsp(audio.monoDsp(), audio.dspSampleRate(), audio.durationSec(), tagBpm);
        saveCache(cacheFile, size, mtime, fresh);
        return fresh;
    }

    public static void saveOverrides(Path audioFile, Path cacheDir, TrackAnalysis analysis) {
        if (audioFile == null || analysis == null) {
            return;
        }
        Path cacheFile = cachePathFor(audioFile, cacheDir);
        long size = 0L;
        long mtime = 0L;
        try {
            size = Files.size(audioFile);
            mtime = Files.getLastModifiedTime(audioFile).toMillis();
        } catch (IOException ignored) {
        }
        saveCache(cacheFile, size, mtime, analysis);
    }

    public static float parseFilenameBpm(String fileName) {
        if (fileName == null) {
            return -1.0F;
        }
        Matcher m = FILENAME_BPM_PATTERN.matcher(fileName);
        if (m.find()) {
            try {
                float val = Float.parseFloat(m.group(1));
                if (val >= 50.0F && val <= 260.0F) {
                    return val;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return -1.0F;
    }

    public static TrackAnalysis analyzeMonoDsp(float[] mono, int sampleRate, float durationSec, float filenameTagBpm) {
        int totalFrames = Math.max(1, (mono.length - FFT_SIZE) / HOP_SIZE);
        float frameRate = (float) sampleRate / (float) HOP_SIZE;

        float[] hann = new float[FFT_SIZE];
        for (int i = 0; i < FFT_SIZE; i++) {
            hann[i] = 0.5F * (1.0F - (float) Math.cos(2.0 * Math.PI * i / (FFT_SIZE - 1)));
        }

        int halfBins = FFT_SIZE / 2;
        float binHz = (float) sampleRate / (float) FFT_SIZE;
        int bassStart = Math.max(1, Math.round(40.0F / binHz));
        int bassEnd = Math.min(halfBins - 1, Math.round(200.0F / binHz));
        int vocalStartBin = Math.max(bassEnd + 1, Math.round(320.0F / binHz));
        int consStartBin = Math.max(vocalStartBin + 1, Math.round(1600.0F / binHz));
        int midEnd = Math.min(halfBins - 1, Math.round(2000.0F / binHz));
        int vocalEndBin = Math.min(halfBins - 1, Math.round(3400.0F / binHz));
        int consEndBin = Math.min(halfBins - 1, Math.round(5500.0F / binHz));
        int highEnd = Math.min(halfBins - 1, Math.round(8000.0F / binHz));

        float[] prevMag = new float[halfBins];
        float[] re = new float[FFT_SIZE];
        float[] im = new float[FFT_SIZE];
        float[] onsetFlux = new float[totalFrames];
        float[] frameRms = new float[totalFrames];
        float[] vocalBandE = new float[totalFrames];
        float[] consonantFlux = new float[totalFrames];

        for (int f = 0; f < totalFrames; f++) {
            int offset = f * HOP_SIZE;
            double sqSum = 0.0;
            for (int i = 0; i < FFT_SIZE; i++) {
                float s = (offset + i < mono.length) ? mono[offset + i] : 0.0F;
                sqSum += s * s;
                re[i] = s * hann[i];
                im[i] = 0.0F;
            }
            frameRms[f] = (float) Math.sqrt(sqSum / FFT_SIZE);

            fftRadix2(re, im);

            float bassFlux = 0.0F;
            float midFlux = 0.0F;
            float highFlux = 0.0F;
            float vocAcc = 0.0F;
            float consAcc = 0.0F;
            for (int b = bassStart; b <= highEnd; b++) {
                float rawMag = (float) Math.hypot(re[b], im[b]);
                if (b >= vocalStartBin && b <= vocalEndBin) {
                    vocAcc += rawMag;
                }
                float mag = (float) Math.log1p(rawMag * 6.0);
                float diff = mag - prevMag[b];
                prevMag[b] = mag;
                if (diff > 0.0F) {
                    if (b >= consStartBin && b <= consEndBin) {
                        consAcc += diff;
                    }
                    if (b <= bassEnd) {
                        bassFlux += diff;
                    } else if (b <= midEnd) {
                        midFlux += diff;
                    } else {
                        highFlux += diff;
                    }
                }
            }
            onsetFlux[f] = bassFlux * 1.40F + midFlux * 0.95F + highFlux * 0.65F;
            vocalBandE[f] = vocAcc / Math.max(1, vocalEndBin - vocalStartBin + 1);
            consonantFlux[f] = consAcc;
        }

        // Adaptive local mean subtraction -> sharp drum/rhythm onset peaks!
        float[] novelty = new float[totalFrames];
        int win = Math.max(4, Math.round(frameRate * 0.35F));
        double[] prefix = new double[totalFrames + 1];
        for (int i = 0; i < totalFrames; i++) {
            prefix[i + 1] = prefix[i] + onsetFlux[i];
        }
        for (int i = 0; i < totalFrames; i++) {
            int a = Math.max(0, i - win);
            int b = Math.min(totalFrames, i + win + 1);
            float localMean = (float) ((prefix[b] - prefix[a]) / Math.max(1, b - a));
            novelty[i] = Math.max(0.0F, onsetFlux[i] - localMean * 1.08F);
        }

        float detectedBpm = (filenameTagBpm > 1.0F)
                ? filenameTagBpm
                : estimateBpmAutocorr(novelty, frameRate);

        // Build 20 Hz energy timeline (RMS + onset density combined, percentile-normalized so chorus pops!)
        int timelineLen = Math.max(1, Math.round(Math.max(1.0F, durationSec) * TIMELINE_HZ));
        float[] rawEnergy = new float[timelineLen];
        float[] rawPulse = new float[timelineLen];

        for (int i = 0; i < timelineLen; i++) {
            float t0 = (float) i / TIMELINE_HZ;
            float t1 = (float) (i + 1) / TIMELINE_HZ;
            int f0 = Mth.clamp((int) Math.floor(t0 * frameRate), 0, totalFrames - 1);
            int f1 = Mth.clamp((int) Math.ceil(t1 * frameRate), f0 + 1, totalFrames);
            float rmsSum = 0.0F;
            float novMax = 0.0F;
            float novSum = 0.0F;
            for (int f = f0; f < f1; f++) {
                rmsSum += frameRms[f];
                novSum += novelty[f];
                if (novelty[f] > novMax) {
                    novMax = novelty[f];
                }
            }
            int cnt = Math.max(1, f1 - f0);
            rawEnergy[i] = (rmsSum / cnt) * 0.70F + (novSum / cnt) * 0.045F;
            rawPulse[i] = novMax;
        }

        // Smooth energy slightly over ~0.6s window so verse->chorus ramp is silky
        float[] smoothEnergy = new float[timelineLen];
        int eWin = 6;
        for (int i = 0; i < timelineLen; i++) {
            int a = Math.max(0, i - eWin);
            int b = Math.min(timelineLen - 1, i + eWin);
            float s = 0.0F;
            for (int j = a; j <= b; j++) {
                s += rawEnergy[j];
            }
            smoothEnergy[i] = s / (b - a + 1);
        }

        float[] normEnergy = normalizePercentile(smoothEnergy, 0.15F, 0.95F);
        float[] normPulse = normalizePercentile(rawPulse, 0.20F, 0.98F);
        float vocalStartSec = estimateVocalStartSec(vocalBandE, consonantFlux, frameRate, durationSec);

        return new TrackAnalysis(
                detectedBpm,
                filenameTagBpm > 1.0F ? filenameTagBpm : -1.0F,
                1.0F,
                durationSec,
                vocalStartSec,
                normEnergy,
                normPulse
        );
    }

    /**
     * Pure-DSP fallback for jumping past humming/ambient intros to real articulated singing when no .lrc file exists:
     * Requires BOTH sustained vocal-band energy (320..3400Hz) AND syllable/consonant articulation flux (1600..5500Hz),
     * skipping smooth low-flux "ah~/hmm~" humming intros!
     */
    private static float estimateVocalStartSec(float[] vocalBandE, float[] consonantFlux, float frameRate, float durationSec) {
        if (vocalBandE.length < 64 || durationSec < 8.0F) {
            return 0.0F;
        }
        // Smooth both curves over a ~1.0s rolling window to measure sustained articulated lyrics (not brief hums!)
        int win = Math.max(8, Math.round(frameRate * 0.50F));
        int n = vocalBandE.length;
        float[] smVoc = new float[n];
        float[] smCons = new float[n];
        double[] pVoc = new double[n + 1];
        double[] pCons = new double[n + 1];
        for (int i = 0; i < n; i++) {
            pVoc[i + 1] = pVoc[i] + vocalBandE[i];
            pCons[i + 1] = pCons[i] + consonantFlux[i];
        }
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - win);
            int b = Math.min(n, i + win + 1);
            float inv = 1.0F / Math.max(1, b - a);
            smVoc[i] = (float) ((pVoc[b] - pVoc[a]) * inv);
            smCons[i] = (float) ((pCons[b] - pCons[a]) * inv);
        }

        float[] sVoc = Arrays.copyOf(smVoc, n);
        float[] sCons = Arrays.copyOf(smCons, n);
        Arrays.sort(sVoc);
        Arrays.sort(sCons);
        float vocThresh = Math.max(1e-4F, sVoc[Mth.clamp((int) (n * 0.85F), 0, n - 1)] * 0.55F);
        float consThresh = Math.max(1e-4F, sCons[Mth.clamp((int) (n * 0.85F), 0, n - 1)] * 0.52F);

        int sustainFrames = Math.max(10, Math.round(frameRate * 1.10F));
        int searchLimit = Math.min(n - sustainFrames, Math.round(Math.min(durationSec * 0.50F, 65.0F) * frameRate));
        int startFrame = Math.min(searchLimit, Math.round(frameRate * 1.0F));

        int streak = 0;
        for (int f = startFrame; f < searchLimit; f++) {
            if (smVoc[f] >= vocThresh && smCons[f] >= consThresh) {
                streak++;
                if (streak >= sustainFrames) {
                    float foundSec = Math.max(0.0F, (f - sustainFrames) / frameRate - 0.10F);
                    return Mth.clamp(foundSec, 0.0F, Math.max(0.0F, durationSec - 6.0F));
                }
            } else {
                streak = 0;
            }
        }
        return 0.0F;
    }

    private static float estimateBpmAutocorr(float[] novelty, float frameRate) {
        int n = novelty.length;
        if (n < 64) {
            return 128.0F;
        }
        int minLag = Math.max(4, Math.round(frameRate * 60.0F / MAX_BPM));
        int maxLag = Math.min(n / 2 - 1, Math.round(frameRate * 60.0F / MIN_BPM));
        if (maxLag <= minLag) {
            return 128.0F;
        }

        // Compute normalized autocorrelation across tempo lag range (subsample stride 2 if track > 3 min for speed)
        int step = (n > 8000) ? 2 : 1;
        double[] corr = new double[maxLag + 1];
        for (int lag = minLag; lag <= maxLag; lag++) {
            double acc = 0.0;
            int cnt = 0;
            for (int i = 0; i < n - lag; i += step) {
                acc += novelty[i] * novelty[i + lag];
                cnt++;
            }
            corr[lag] = (cnt > 0) ? (acc / cnt) : 0.0;
        }

        // Score every candidate lag with harmonic reinforcement (2*lag and lag/2) + perceptual Vocaloid prior (~136 BPM)
        int bestLag = minLag;
        double bestScore = -1.0;
        for (int lag = minLag; lag <= maxLag; lag++) {
            float bpm = (frameRate * 60.0F) / lag;
            double base = corr[lag];
            double h2 = (lag * 2 <= maxLag) ? corr[lag * 2] * 0.45 : 0.0;
            double half = (lag / 2 >= minLag) ? corr[lag / 2] * 0.30 : 0.0;
            double logDist = Math.log(bpm / 136.0) / 0.42;
            double prior = Math.exp(-0.5 * logDist * logDist);
            double score = (base + h2 + half) * (0.55 + 0.45 * prior);
            if (score > bestScore) {
                bestScore = score;
                bestLag = lag;
            }
        }

        // Parabolic interpolation around bestLag for sub-frame BPM accuracy
        float refinedLag = bestLag;
        if (bestLag > minLag && bestLag < maxLag) {
            double yL = corr[bestLag - 1];
            double yC = corr[bestLag];
            double yR = corr[bestLag + 1];
            double denom = (yL - 2.0 * yC + yR);
            if (Math.abs(denom) > 1e-9) {
                float delta = (float) (0.5 * (yL - yR) / denom);
                refinedLag += Mth.clamp(delta, -0.5F, 0.5F);
            }
        }
        float bpm = (frameRate * 60.0F) / Math.max(1.0F, refinedLag);
        return Math.round(Mth.clamp(bpm, MIN_BPM, MAX_BPM) * 2.0F) * 0.5F;
    }

    private static float[] normalizePercentile(float[] arr, float lowPct, float highPct) {
        if (arr.length == 0) {
            return new float[0];
        }
        float[] sorted = Arrays.copyOf(arr, arr.length);
        Arrays.sort(sorted);
        float lo = sorted[Mth.clamp((int) (sorted.length * lowPct), 0, sorted.length - 1)];
        float hi = sorted[Mth.clamp((int) (sorted.length * highPct), 0, sorted.length - 1)];
        float span = Math.max(1e-5F, hi - lo);
        float[] out = new float[arr.length];
        for (int i = 0; i < arr.length; i++) {
            out[i] = Mth.clamp((arr[i] - lo) / span, 0.0F, 1.0F);
        }
        return out;
    }

    private static void fftRadix2(float[] re, float[] im) {
        int n = re.length;
        int j = 0;
        for (int i = 1; i < n; i++) {
            int bit = n >> 1;
            while ((j & bit) != 0) {
                j ^= bit;
                bit >>= 1;
            }
            j ^= bit;
            if (i < j) {
                float tr = re[i]; re[i] = re[j]; re[j] = tr;
                float ti = im[i]; im[i] = im[j]; im[j] = ti;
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
                for (int k = 0; k < half; k++) {
                    int uIdx = i + k;
                    int vIdx = uIdx + half;
                    float uRe = re[uIdx];
                    float uIm = im[uIdx];
                    float vRe = re[vIdx] * wRe - im[vIdx] * wIm;
                    float vIm = re[vIdx] * wIm + im[vIdx] * wRe;
                    re[uIdx] = uRe + vRe;
                    im[uIdx] = uIm + vIm;
                    re[vIdx] = uRe - vRe;
                    im[vIdx] = uIm - vIm;
                    float nextRe = wRe * wLenRe - wIm * wLenIm;
                    wIm = wRe * wLenIm + wIm * wLenRe;
                    wRe = nextRe;
                }
            }
        }
    }

    private static Path cachePathFor(Path audioFile, Path cacheDir) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] dig = md.digest(audioFile.getFileName().toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02x", dig[i]));
            }
            return cacheDir.resolve(sb + ".json");
        } catch (Exception ex) {
            return cacheDir.resolve(Math.abs(audioFile.getFileName().toString().hashCode()) + ".json");
        }
    }

    private static TrackAnalysis tryLoadCache(Path cacheFile, long fileSize, long lastModified) {
        if (!Files.isRegularFile(cacheFile)) {
            return null;
        }
        try {
            JsonObject obj = JsonParser.parseString(Files.readString(cacheFile, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!obj.has("ver") || obj.get("ver").getAsInt() != CACHE_VERSION) {
                return null;
            }
            if (obj.get("size").getAsLong() != fileSize || obj.get("mtime").getAsLong() != lastModified) {
                return null;
            }
            float detectedBpm = obj.get("detectedBpm").getAsFloat();
            float userOverride = obj.get("userBpmOverride").getAsFloat();
            float octave = obj.get("octaveMultiplier").getAsFloat();
            float dur = obj.get("durationSec").getAsFloat();
            if (fileSize > 32_768L && dur < 1.0F) {
                return null; // Reject corrupted/false-sync legacy caches
            }
            float vocalStart = obj.has("vocalStartSec") ? obj.get("vocalStartSec").getAsFloat() : 0.0F;
            float[] energy = decodeCurve(obj.get("energyB64").getAsString());
            float[] pulse = decodeCurve(obj.get("pulseB64").getAsString());
            return new TrackAnalysis(detectedBpm, userOverride, octave, dur, vocalStart, energy, pulse);
        } catch (Exception ex) {
            return null;
        }
    }

    private static void saveCache(Path cacheFile, long fileSize, long lastModified, TrackAnalysis a) {
        try {
            Files.createDirectories(cacheFile.getParent());
            JsonObject obj = new JsonObject();
            obj.addProperty("ver", CACHE_VERSION);
            obj.addProperty("size", fileSize);
            obj.addProperty("mtime", lastModified);
            obj.addProperty("detectedBpm", a.detectedBpm);
            obj.addProperty("userBpmOverride", a.userBpmOverride);
            obj.addProperty("octaveMultiplier", a.octaveMultiplier);
            obj.addProperty("durationSec", a.durationSec);
            obj.addProperty("vocalStartSec", a.vocalStartSec);
            obj.addProperty("energyB64", encodeCurve(a.energyCurve));
            obj.addProperty("pulseB64", encodeCurve(a.pulseCurve));
            Files.writeString(cacheFile, GSON.toJson(obj), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            MikuTwinBladesMod.LOGGER.warn("Failed to save beat cache {}: {}", cacheFile.getFileName(), ex.getMessage());
        }
    }

    private static String encodeCurve(float[] arr) {
        byte[] b = new byte[arr.length];
        for (int i = 0; i < arr.length; i++) {
            b[i] = (byte) Mth.clamp(Math.round(arr[i] * 255.0F), 0, 255);
        }
        return Base64.getEncoder().encodeToString(b);
    }

    private static float[] decodeCurve(String b64) {
        byte[] b = Base64.getDecoder().decode(b64);
        float[] out = new float[b.length];
        for (int i = 0; i < b.length; i++) {
            out[i] = (b[i] & 0xFF) / 255.0F;
        }
        return out;
    }
}
