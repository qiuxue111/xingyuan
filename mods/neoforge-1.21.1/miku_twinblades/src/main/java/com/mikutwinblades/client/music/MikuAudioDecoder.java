package com.mikutwinblades.client.music;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Multi-format local audio decoder with magic-byte sniffing & automatic ffmpeg pipe fallback:
 * - Standard .ogg (LWJGL STBVorbis), .wav (JDK AudioSystem), .mp3 (shaded pure-Java JLayer)
 * - Bilibili/YouTube M4A/AAC/MP4 files (even when renamed to .mp3!), .flac, .opus, .webm via local ffmpeg pipe!
 * - Strictly rejects corrupt/false-sync decodes (< 1.0s on files > 32KB) so OpenAL NEVER loops a 12ms "di-di-di" buzz.
 */
public final class MikuAudioDecoder {
    private static final int MAX_DURATION_SEC = 12 * 60;
    private static final int DSP_TARGET_RATE = 22050;
    private static final int FFMPEG_RATE = 44100;

    public record DecodedAudio(
            short[] pcm16,
            int channels,
            int sampleRate,
            float[] monoDsp,
            int dspSampleRate,
            float durationSec
    ) {
    }

    private MikuAudioDecoder() {
    }

    public static boolean isSupportedAudioFile(Path path) {
        if (path == null || !Files.isRegularFile(path)) {
            return false;
        }
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".ogg") || name.endsWith(".wav") || name.endsWith(".mp3")
                || name.endsWith(".m4a") || name.endsWith(".aac") || name.endsWith(".flac")
                || name.endsWith(".opus") || name.endsWith(".mp4") || name.endsWith(".webm");
    }

    public static DecodedAudio decode(Path file) throws IOException {
        long fileSize = Files.size(file);
        byte[] head = readHeaderBytes(file, 16);

        // 1) Magic-byte detection (NEVER trust file extension alone — Bilibili downloads often rename M4A/MP4 to .mp3!)
        if (isMp4OrM4a(head) || isFlac(head) || isWebmOrMkv(head)) {
            return decodeViaFfmpeg(file, "MP4/M4A/AAC/FLAC");
        }
        if (isRiffWave(head)) {
            try {
                DecodedAudio wav = decodeWav(file);
                if (isPlausibleDuration(wav, fileSize)) {
                    return wav;
                }
            } catch (IOException ignored) {
            }
            return decodeViaFfmpeg(file, "WAV");
        }
        if (isOgg(head)) {
            try {
                DecodedAudio ogg = decodeOgg(file);
                if (isPlausibleDuration(ogg, fileSize)) {
                    return ogg;
                }
            } catch (IOException ignored) {
            }
            return decodeViaFfmpeg(file, "OGG/Opus");
        }

        // 2) Try pure-Java JLayer for genuine MP3 streams (ID3 header or MPEG frame sync)
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (isId3OrMp3Sync(head) || name.endsWith(".mp3")) {
            try {
                DecodedAudio mp3 = decodeMp3(file);
                if (isPlausibleDuration(mp3, fileSize)) {
                    return mp3;
                }
            } catch (IOException ignored) {
            }
        }

        // 3) Universal ffmpeg pipe fallback for non-standard/renamed containers (AAC ADTS, M4A, Opus, etc.)
        return decodeViaFfmpeg(file, "Audio");
    }

    private static boolean isPlausibleDuration(DecodedAudio audio, long fileSize) {
        if (audio == null || audio.pcm16().length == 0) {
            return false;
        }
        // Any >32KB music file that decoded to <1.0s is almost certainly a false frame sync on a non-MP3 container!
        return !(fileSize > 32_768L && audio.durationSec() < 1.0F);
    }

    private static byte[] readHeaderBytes(Path file, int maxLen) throws IOException {
        byte[] buf = new byte[maxLen];
        try (InputStream in = Files.newInputStream(file)) {
            int n = in.read(buf);
            if (n < 0) return new byte[0];
            if (n < maxLen) {
                byte[] trimmed = new byte[n];
                System.arraycopy(buf, 0, trimmed, 0, n);
                return trimmed;
            }
            return buf;
        }
    }

    private static boolean isMp4OrM4a(byte[] h) {
        return h.length >= 8 && h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p';
    }

    private static boolean isFlac(byte[] h) {
        return h.length >= 4 && h[0] == 'f' && h[1] == 'L' && h[2] == 'a' && h[3] == 'C';
    }

    private static boolean isWebmOrMkv(byte[] h) {
        return h.length >= 4 && (h[0] & 0xFF) == 0x1A && (h[1] & 0xFF) == 0x45
                && (h[2] & 0xFF) == 0xDF && (h[3] & 0xFF) == 0xA3;
    }

    private static boolean isRiffWave(byte[] h) {
        return h.length >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'A' && h[10] == 'V' && h[11] == 'E';
    }

    private static boolean isOgg(byte[] h) {
        return h.length >= 4 && h[0] == 'O' && h[1] == 'g' && h[2] == 'g' && h[3] == 'S';
    }

    private static boolean isId3OrMp3Sync(byte[] h) {
        if (h.length >= 3 && h[0] == 'I' && h[1] == 'D' && h[2] == '3') {
            return true;
        }
        return h.length >= 2 && (h[0] & 0xFF) == 0xFF && ((h[1] & 0xE0) == 0xE0);
    }

    private static String resolveFfmpegExecutable() {
        List<String> candidates = List.of(
                "C:\\Program Files\\ffmpeg\\bin\\ffmpeg.exe",
                "C:\\ffmpeg\\bin\\ffmpeg.exe",
                "D:\\ffmpeg\\bin\\ffmpeg.exe",
                System.getProperty("user.home", "") + "\\scoop\\shims\\ffmpeg.exe",
                System.getenv("LOCALAPPDATA") != null
                        ? System.getenv("LOCALAPPDATA") + "\\Microsoft\\WinGet\\Links\\ffmpeg.exe"
                        : ""
        );
        for (String c : candidates) {
            if (c != null && !c.isEmpty() && Files.isRegularFile(Path.of(c))) {
                return c;
            }
        }
        return "ffmpeg";
    }

    private static DecodedAudio decodeViaFfmpeg(Path file, String formatHint) throws IOException {
        String exe = resolveFfmpegExecutable();
        ProcessBuilder pb = new ProcessBuilder(
                exe, "-v", "error", "-nostdin",
                "-i", file.toAbsolutePath().toString(),
                "-vn", "-ac", "2", "-ar", String.valueOf(FFMPEG_RATE),
                "-f", "s16le", "pipe:1"
        );
        Process proc;
        try {
            proc = pb.start();
        } catch (IOException ex) {
            throw new IOException("此文件为 " + formatHint + " 封装（非标准 MP3），且未找到本地 ffmpeg，请转为标准 .mp3/.ogg/.wav", ex);
        }

        // Drain stderr on a daemon thread so ffmpeg never blocks on stderr pipe buffer
        ByteArrayOutputStream errOut = new ByteArrayOutputStream();
        Thread errThread = new Thread(() -> {
            try (InputStream es = proc.getErrorStream()) {
                es.transferTo(errOut);
            } catch (IOException ignored) {
            }
        }, "MikuMusic-FFmpegErr");
        errThread.setDaemon(true);
        errThread.start();

        int maxBytes = FFMPEG_RATE * 2 * 2 * MAX_DURATION_SEC;
        ByteArrayOutputStream pcmOut = new ByteArrayOutputStream(512 * 1024);
        try (InputStream stdout = new BufferedInputStream(proc.getInputStream(), 65536)) {
            byte[] buf = new byte[32768];
            int total = 0;
            int read;
            while ((read = stdout.read(buf)) > 0) {
                int take = Math.min(read, maxBytes - total);
                if (take > 0) {
                    pcmOut.write(buf, 0, take);
                    total += take;
                }
                if (total >= maxBytes) {
                    proc.destroyForcibly();
                    break;
                }
            }
        }

        int exit = -1;
        try {
            exit = proc.waitFor();
            errThread.join(1000L);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }

        byte[] bytes = pcmOut.toByteArray();
        int samples = bytes.length / 2;
        if (samples < FFMPEG_RATE) {
            String errMsg = errOut.toString().trim();
            throw new IOException("ffmpeg 解码失败 (exit=" + exit + "): " + (errMsg.isEmpty() ? file.getFileName() : errMsg));
        }

        short[] pcm = new short[samples];
        for (int i = 0; i < samples; i++) {
            int lo = bytes[i * 2] & 0xFF;
            int hi = bytes[i * 2 + 1];
            pcm[i] = (short) ((hi << 8) | lo);
        }
        return buildDecoded(pcm, 2, FFMPEG_RATE);
    }

    private static DecodedAudio decodeOgg(Path file) throws IOException {
        byte[] raw = Files.readAllBytes(file);
        ByteBuffer nativeBuf = MemoryUtil.memAlloc(raw.length);
        ShortBuffer decoded = null;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            nativeBuf.put(raw).flip();
            IntBuffer channelsBuf = stack.mallocInt(1);
            IntBuffer rateBuf = stack.mallocInt(1);
            decoded = STBVorbis.stb_vorbis_decode_memory(nativeBuf, channelsBuf, rateBuf);
            if (decoded == null) {
                throw new IOException("STBVorbis failed to decode OGG: " + file.getFileName());
            }
            int channels = Math.max(1, Math.min(2, channelsBuf.get(0)));
            int sampleRate = Math.max(8000, rateBuf.get(0));
            int maxSamples = Math.min(decoded.remaining(), sampleRate * channels * MAX_DURATION_SEC);
            short[] pcm = new short[maxSamples];
            decoded.get(pcm, 0, maxSamples);
            return buildDecoded(pcm, channels, sampleRate);
        } finally {
            MemoryUtil.memFree(nativeBuf);
            if (decoded != null) {
                MemoryUtil.memFree(decoded);
            }
        }
    }

    private static DecodedAudio decodeWav(Path file) throws IOException {
        try (InputStream rawIn = new BufferedInputStream(Files.newInputStream(file));
             AudioInputStream ais = AudioSystem.getAudioInputStream(rawIn)) {
            AudioFormat srcFmt = ais.getFormat();
            int targetChannels = Math.max(1, Math.min(2, srcFmt.getChannels()));
            int sampleRate = Math.max(8000, Math.round(srcFmt.getSampleRate()));
            AudioFormat pcmFmt = new AudioFormat(
                    AudioFormat.Encoding.PCM_SIGNED,
                    sampleRate,
                    16,
                    targetChannels,
                    targetChannels * 2,
                    sampleRate,
                    false
            );
            try (AudioInputStream converted = AudioSystem.getAudioInputStream(pcmFmt, ais)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream(256 * 1024);
                byte[] buf = new byte[16384];
                int maxBytes = sampleRate * targetChannels * 2 * MAX_DURATION_SEC;
                int total = 0;
                int read;
                while ((read = converted.read(buf)) > 0) {
                    int take = Math.min(read, maxBytes - total);
                    if (take <= 0) {
                        break;
                    }
                    out.write(buf, 0, take);
                    total += take;
                }
                byte[] bytes = out.toByteArray();
                int samples = bytes.length / 2;
                short[] pcm = new short[samples];
                for (int i = 0; i < samples; i++) {
                    int lo = bytes[i * 2] & 0xFF;
                    int hi = bytes[i * 2 + 1];
                    pcm[i] = (short) ((hi << 8) | lo);
                }
                return buildDecoded(pcm, targetChannels, sampleRate);
            }
        } catch (Exception ex) {
            throw new IOException("Failed to decode WAV: " + file.getFileName(), ex);
        }
    }

    private static DecodedAudio decodeMp3(Path file) throws IOException {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            Bitstream bitstream = new Bitstream(in);
            Decoder decoder = new Decoder();
            short[] accum = new short[44100 * 2 * 30];
            int count = 0;
            int channels = 2;
            int sampleRate = 44100;
            boolean headerRead = false;
            int maxSamples = 44100 * 2 * MAX_DURATION_SEC;

            Header frameHeader;
            while ((frameHeader = bitstream.readFrame()) != null) {
                SampleBuffer output = (SampleBuffer) decoder.decodeFrame(frameHeader, bitstream);
                if (!headerRead) {
                    channels = Math.max(1, Math.min(2, output.getChannelCount()));
                    sampleRate = Math.max(8000, output.getSampleFrequency());
                    maxSamples = sampleRate * channels * MAX_DURATION_SEC;
                    headerRead = true;
                }
                short[] frameBuf = output.getBuffer();
                int len = output.getBufferLength();
                if (count + len > maxSamples) {
                    len = Math.max(0, maxSamples - count);
                }
                if (count + len > accum.length) {
                    int newSize = Math.min(maxSamples, Math.max(accum.length * 2, count + len + 65536));
                    short[] grown = new short[newSize];
                    System.arraycopy(accum, 0, grown, 0, count);
                    accum = grown;
                }
                if (len > 0) {
                    System.arraycopy(frameBuf, 0, accum, count, len);
                    count += len;
                }
                bitstream.closeFrame();
                if (count >= maxSamples) {
                    break;
                }
            }
            try {
                bitstream.close();
            } catch (Exception ignored) {
            }
            if (!headerRead || count == 0) {
                throw new IOException("Empty or unreadable MP3 stream: " + file.getFileName());
            }
            short[] pcm = new short[count];
            System.arraycopy(accum, 0, pcm, 0, count);
            return buildDecoded(pcm, channels, sampleRate);
        } catch (IOException io) {
            throw io;
        } catch (Exception ex) {
            throw new IOException("Failed to decode MP3: " + file.getFileName(), ex);
        }
    }

    private static DecodedAudio buildDecoded(short[] pcm, int channels, int sampleRate) {
        int frames = pcm.length / channels;
        float durationSec = (float) frames / (float) sampleRate;

        int stride = Math.max(1, Math.round((float) sampleRate / (float) DSP_TARGET_RATE));
        int dspRate = Math.max(8000, sampleRate / stride);
        int dspLen = Math.max(1, frames / stride);
        float[] mono = new float[dspLen];
        float invNorm = 1.0F / (32768.0F * channels);

        for (int i = 0; i < dspLen; i++) {
            int fStart = i * stride;
            int fEnd = Math.min(frames, fStart + stride);
            double sum = 0.0;
            int n = 0;
            for (int f = fStart; f < fEnd; f++) {
                int base = f * channels;
                float s = 0.0F;
                for (int c = 0; c < channels; c++) {
                    s += pcm[base + c];
                }
                sum += s * invNorm;
                n++;
            }
            mono[i] = (n > 0) ? (float) (sum / n) : 0.0F;
        }

        return new DecodedAudio(pcm, channels, sampleRate, mono, dspRate, durationSec);
    }
}
