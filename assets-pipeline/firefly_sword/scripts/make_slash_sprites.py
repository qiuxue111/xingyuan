#!/usr/bin/env python3
"""Generate 6-frame 128x128 glowing cyan-mint Firefly anime crescent sword-slash textures."""
import json
import math
from pathlib import Path
from PIL import Image

REPO_ROOT = Path(__file__).resolve().parents[3]
MOD_ASSETS = REPO_ROOT / "mods" / "neoforge-1.21.1" / "firefly_sword" / "src" / "main" / "resources" / "assets" / "firefly_sword"
PARTICLE_TEX_DIR = MOD_ASSETS / "textures" / "particle"
PARTICLE_DEF_DIR = MOD_ASSETS / "particles"
PREVIEW_DIR = Path(__file__).resolve().parent.parent / "renders" / "slash_vfx"
PARTICLE_TEX_DIR.mkdir(parents=True, exist_ok=True)
PARTICLE_DEF_DIR.mkdir(parents=True, exist_ok=True)
PREVIEW_DIR.mkdir(parents=True, exist_ok=True)


def clamp(v, lo, hi):
    return max(lo, min(hi, v))


def smoothstep(a, b, x):
    t = clamp((x - a) / (b - a), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def lerp_rgb(c0, c1, t):
    t = clamp(t, 0.0, 1.0)
    return (
        int(round(c0[0] + (c1[0] - c0[0]) * t)),
        int(round(c0[1] + (c1[1] - c0[1]) * t)),
        int(round(c0[2] + (c1[2] - c0[2]) * t)),
    )


def render_slash_frame(frame_idx):
    """Render one crisp 128x128 anime energy crescent sweep frame (0..5).
    Oriented for MC QuadParticleRenderState (top of PNG = ny=-1 = forward +Z in front of player):
    Sweeps from player's right (ang=+20 deg) across dead-front top (ang=-90 deg) to player's left (ang=-200 deg).
    """
    params = [
        # (a_start, a_end, r_outer, thickness, alpha_scale, breakup)  -- sweeping from a_start down to a_end
        ( +22.0,  -78.0, 0.90, 0.22, 0.95, 0.00),  # frame 0: ignition leading edge on right-front
        ( +26.0, -145.0, 0.94, 0.38, 1.00, 0.00),  # frame 1: explosive mid-sweep across dead front
        (  +4.0, -198.0, 0.96, 0.44, 1.00, 0.00),  # frame 2: full dramatic 200-deg peak crescent!
        ( -50.0, -208.0, 0.96, 0.34, 0.88, 0.18),  # frame 3: silky glowing trailing energy ribbons
        (-105.0, -212.0, 0.95, 0.22, 0.62, 0.42),  # frame 4: wispy luminous afterimage + embers
        (-145.0, -215.0, 0.94, 0.14, 0.36, 0.65),  # frame 5: dissolving firefly glow wisps
    ]
    a_start, a_end, r_outer, max_thick, alpha_scale, breakup = params[frame_idx]

    W, H = 128, 128
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    px = img.load()

    # Palette: Firefly luminous white-lime razor rim -> bright aqua-mint core -> deep translucent cyan wake
    C_RIM   = (244, 255, 232)  # luminous pale firefly lime-white razor edge
    C_MID   = (124, 236, 234)  # vivid aqua-mint energy
    C_INNER = (54, 184, 206)   # deeper translucent cyan trailing mist

    for y in range(H):
        ny = (y - (H - 1) * 0.5) / (H * 0.5)  # -1 (top/front) .. +1 (bottom/back)
        for x in range(W):
            nx = (x - (W - 1) * 0.5) / (W * 0.5)  # -1 (left) .. +1 (right)
            r = math.hypot(nx, ny)
            if r < 0.22 or r > 0.99:
                continue
            ang = math.degrees(math.atan2(ny, nx))  # -180..+180
            # Unwrap angles > +60 deg into negative side (-300..-180) so [-215, +30] is continuous!
            if ang > 60.0:
                ang -= 360.0
            # Check angle in [a_end, a_start] (sweeping decreasing from a_start -> a_end)
            if ang > a_start + 8.0 or ang < a_end - 8.0:
                continue

            # Normalized progress along arc: 0 = tail (a_start), 1 = razor leading tip (a_end)
            u = (a_start - ang) / max(1.0, (a_start - a_end))
            if u < 0.0 or u > 1.0:
                continue

            # Tapered crescent profile: thin sharp tail -> thick sweeping belly -> razor pointed leading horn!
            taper_tail = smoothstep(0.0, 0.55, u)
            taper_tip = 1.0 - smoothstep(0.76, 1.0, u)
            # Keep leading edge ultra-crisp
            width_here = max_thick * (0.18 + 0.82 * taper_tail) * (0.12 + 0.88 * math.pow(taper_tip, 0.65))
            r_out_here = r_outer * (0.94 + 0.06 * math.sin(u * math.pi))
            r_in_here = r_out_here - width_here

            if r < r_in_here or r > r_out_here + 0.03:
                continue

            # Radial normalized position: 0 = inner wake, 1 = outer razor cutting rim
            v = clamp((r - r_in_here) / max(0.01, (r_out_here - r_in_here)), 0.0, 1.0)
            outer_falloff = 1.0 - smoothstep(r_out_here - 0.015, r_out_here + 0.025, r)
            inner_falloff = smoothstep(0.0, 0.42, v)
            arc_fade = smoothstep(0.0, 0.22, u) * (1.0 - smoothstep(0.90, 1.0, u))

            # Smooth flowing silk energy streaks along the arc (no harsh square hash dots!)
            rad_ang = math.radians(ang)
            streak1 = 0.5 + 0.5 * math.sin(v * 16.0 + rad_ang * 3.0)
            streak2 = 0.5 + 0.5 * math.sin(v * 28.0 - rad_ang * 5.0 + frame_idx * 1.1)
            wisp = 0.5 + 0.5 * math.sin(v * 22.0 + math.sin(rad_ang * 4.0) * 1.8)
            dissolve = 1.0
            if breakup > 0.0:
                threshold = breakup * (1.10 - v * 0.65) * (1.08 - u * 0.45)
                dissolve = smoothstep(threshold - 0.14, threshold + 0.20, wisp * 0.60 + streak1 * 0.40)

            # Color ramp from inner cyan -> mid mint -> razor bright lime-white rim!
            if v > 0.72:
                rgb = lerp_rgb(C_MID, C_RIM, (v - 0.72) / 0.28)
            else:
                rgb = lerp_rgb(C_INNER, C_MID, v / 0.72)

            # Extra bright energy vein near outer 82% radius & razor rim
            if 0.80 <= v <= 0.93 and u > 0.25:
                rgb = lerp_rgb(rgb, (255, 255, 245), 0.55)
            elif streak2 > 0.78 and v > 0.35:
                rgb = lerp_rgb(rgb, C_RIM, 0.35)

            alpha = outer_falloff * inner_falloff * arc_fade * alpha_scale * dissolve
            # Boost razor edge opacity slightly for sharp anime silhouette
            if v > 0.75:
                alpha = min(1.0, alpha * 1.25)

            ia = int(round(clamp(alpha, 0.0, 1.0) * 255))
            if ia > 4:
                px[x, y] = (rgb[0], rgb[1], rgb[2], ia)

    # Add crisp sparkling Firefly star motes along the wake (frames 1..5)
    if frame_idx >= 1:
        spark_angles = [a_start + (a_end - a_start) * k for k in (0.18, 0.34, 0.52, 0.68, 0.84)]
        for si, sa in enumerate(spark_angles):
            rad = math.radians(sa)
            sr = r_outer - max_thick * (0.35 + ((si * 37 + frame_idx * 19) % 10) * 0.07)
            sx = int(round((sr * math.cos(rad)) * (W * 0.5) + (W - 1) * 0.5))
            sy = int(round((sr * math.sin(rad)) * (H * 0.5) + (H - 1) * 0.5))
            sa_alpha = int(round(240 * alpha_scale))
            for ox, oy, mult in [(0, 0, 1.0), (-1, 0, 0.65), (1, 0, 0.65), (0, -1, 0.65), (0, 1, 0.65)]:
                xx, yy = sx + ox, sy + oy
                if 0 <= xx < W and 0 <= yy < H:
                    cur = px[xx, yy]
                    na = max(cur[3], int(sa_alpha * mult))
                    px[xx, yy] = (242, 255, 232, na)

    return img


def main():
    frames = []
    for i in range(6):
        im = render_slash_frame(i)
        out = PARTICLE_TEX_DIR / f"firefly_slash_{i}.png"
        im.save(out)
        frames.append(im)
        print("Saved:", out)

    # Particle JSON definition referencing all 6 frames
    pdef = {
        "textures": [f"firefly_sword:firefly_slash_{i}" for i in range(6)]
    }
    (PARTICLE_DEF_DIR / "firefly_slash.json").write_text(json.dumps(pdef, indent=2), encoding="utf-8")
    print("Saved particle json:", PARTICLE_DEF_DIR / "firefly_slash.json")

    # Save horizontal strip preview on dark background for visual inspection!
    strip = Image.new("RGB", (128 * 6 + 7 * 8, 128 + 16), (24, 29, 38))
    for i, im in enumerate(frames):
        bg = Image.new("RGBA", (128, 128), (32, 38, 48, 255))
        comp = Image.alpha_composite(bg, im).convert("RGB")
        strip.paste(comp, (8 + i * (128 + 8), 8))
    strip.save(PREVIEW_DIR / "firefly_slash_strip.png")
    print("Saved strip preview:", PREVIEW_DIR / "firefly_slash_strip.png")


if __name__ == "__main__":
    main()
