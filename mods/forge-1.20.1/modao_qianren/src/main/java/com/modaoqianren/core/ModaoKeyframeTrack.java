package com.modaoqianren.core;

/**
 * Multi-keyframe animation track (ported directly from Firefly Sword's proven 6-channel choreography rig).
 */
public final class ModaoKeyframeTrack {
    public enum Ease {
        LINEAR,
        IN_QUAD,
        OUT_QUAD,
        IN_OUT_QUAD,
        IN_CUBIC,
        OUT_CUBIC,
        IN_OUT_CUBIC,
        SMOOTHERSTEP
    }

    public record Key(float t, float v0, float v1, float v2, float v3, float v4, float v5, Ease ease) {
        public static Key posRot(float t, float v0, float v1, float v2, float v3, float v4, float v5, Ease ease) {
            return new Key(t, v0, v1, v2, v3, v4, v5, ease);
        }
    }

    private final Key[] keys;

    public ModaoKeyframeTrack(Key... keys) {
        this.keys = keys;
    }

    public float[] sample(float t, float[] out) {
        if (t <= keys[0].t) {
            write(keys[0], out);
            return out;
        }
        int last = keys.length - 1;
        if (t >= keys[last].t) {
            write(keys[last], out);
            return out;
        }
        for (int i = 0; i < last; i++) {
            Key a = keys[i];
            Key b = keys[i + 1];
            if (t <= b.t) {
                float span = Math.max(1.0E-5F, b.t - a.t);
                float u = ease(clamp((t - a.t) / span, 0.0F, 1.0F), b.ease);
                out[0] = a.v0 + (b.v0 - a.v0) * u;
                out[1] = a.v1 + (b.v1 - a.v1) * u;
                out[2] = a.v2 + (b.v2 - a.v2) * u;
                out[3] = a.v3 + (b.v3 - a.v3) * u;
                out[4] = a.v4 + (b.v4 - a.v4) * u;
                out[5] = a.v5 + (b.v5 - a.v5) * u;
                return out;
            }
        }
        write(keys[last], out);
        return out;
    }

    private static void write(Key k, float[] out) {
        out[0] = k.v0;
        out[1] = k.v1;
        out[2] = k.v2;
        out[3] = k.v3;
        out[4] = k.v4;
        out[5] = k.v5;
    }

    public static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    public static float ease(float u, Ease mode) {
        float c = clamp(u, 0.0F, 1.0F);
        return switch (mode) {
            case LINEAR -> c;
            case IN_QUAD -> c * c;
            case OUT_QUAD -> 1.0F - (1.0F - c) * (1.0F - c);
            case IN_OUT_QUAD -> c < 0.5F ? 2.0F * c * c : 1.0F - 2.0F * (1.0F - c) * (1.0F - c);
            case IN_CUBIC -> c * c * c;
            case OUT_CUBIC -> {
                float inv = 1.0F - c;
                yield 1.0F - inv * inv * inv;
            }
            case IN_OUT_CUBIC -> c < 0.5F
                    ? 4.0F * c * c * c
                    : 1.0F - 4.0F * (1.0F - c) * (1.0F - c) * (1.0F - c);
            case SMOOTHERSTEP -> c * c * c * (c * (c * 6.0F - 15.0F) + 10.0F);
        };
    }
}
