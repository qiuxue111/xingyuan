"""Generate Minecraft 1.21.1 mod visual & audio assets for Miku Twin Tang-Dao (初音未来 · 科幻短唐刀双刃):
1. textures/item/miku_twin_tangdao_gui_icon.png  (256x256 crossed twin short Tang-Dao crisp GUI icon)
2. textures/entity/miku_trail_white.png          (64x64 solid white alpha-feathered ribbon)
3. textures/entity/miku_trail_soft.png           (128x128 soft Gaussian-feathered glow ribbon)
4. textures/entity/miku_spin_disc.png            (256x256 translucent frosted-teal spinning boomerang disc halo)
5. textures/particle/miku_note_0..3.png          (64x64 crisp glowing musical notes & cyan star sparks)
6. sounds/miku_throw_right.ogg, miku_throw_left.ogg, miku_blade_hit.ogg, miku_blade_catch.ogg (cyber-Miku harmonic SFX)
"""
from __future__ import annotations

import math
import subprocess
import tempfile
import wave
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parents[1]
MOD_RES = Path(__file__).resolve().parents[3] / "mods" / "neoforge-1.21.1" / "miku_twinblades" / "src" / "main" / "resources" / "assets" / "miku_twinblades"
OBJ_RENDERS = ROOT / "obj" / "renders"

for sub in ("textures/item", "textures/entity", "textures/particle", "sounds"):
    (MOD_RES / sub).mkdir(parents=True, exist_ok=True)


def make_gui_icon():
    """Render a crisp 256x256 crossed twin short Tang-Dao GUI icon using the actual OBJ meshes."""
    import sys
    sys.path.insert(0, str(ROOT / "scripts"))
    from render_proofs import load_mesh, load_tex

    # Render directly onto transparent 512x512 canvas then downsample to 256x256 with crisp AA & cyan aura!
    S = 512
    canvas = np.zeros((S, S, 4), dtype=np.float32)
    depth = np.full((S, S), -1e5, dtype=np.float32)
    glow = np.zeros((S, S, 3), dtype=np.float32)

    def draw_blade(cx, cy, scale, tilt, roll, yaw, mirror_x=False):
        for part in ("body", "trim_glow", "blade"):
            pts, uv = load_mesh(part)
            if mirror_x:
                pts = pts.copy()
                pts[..., 0] *= -1.0
                pts = pts[:, [0, 2, 1], :]
                uv = uv[:, [0, 2, 1], :]
            tex = load_tex(
                "miku_tangdao_blade_static.png" if part == "blade"
                else ("miku_tangdao_trim_glow.png" if part == "trim_glow" else "miku_tangdao_body.png")
            )
            c, sn = np.cos(np.radians([tilt, roll, yaw])), np.sin(np.radians([tilt, roll, yaw]))
            cam_pts = np.stack([pts[..., 1], -pts[..., 2], -pts[..., 0]], axis=-1)
            rz_m = np.array([[c[0], -sn[0], 0.0], [sn[0], c[0], 0.0], [0.0, 0.0, 1.0]])
            rx_m = np.array([[1.0, 0.0, 0.0], [0.0, c[1], -sn[1]], [0.0, sn[1], c[1]]])
            ry_m = np.array([[c[2], 0.0, sn[2]], [0.0, 1.0, 0.0], [-sn[2], 0.0, c[2]]])
            rot_pts = cam_pts @ (rz_m @ ry_m @ rx_m).T
            transformed = np.stack([rot_pts[..., 0], -rot_pts[..., 1], rot_pts[..., 2]], axis=-1)
            transformed *= scale
            transformed += np.array([cx, cy, 0.0])

            is_trans = part in ("blade", "trim_glow")
            order = np.argsort(transformed[:, :, 2].mean(axis=1)) if is_trans else range(len(transformed))
            th, tw = tex.shape[0], tex.shape[1]
            for idx in order:
                xyz = transformed[idx]
                st = uv[idx]
                u_v, v_v = xyz[1:] - xyz[0]
                det = u_v[0] * v_v[1] - u_v[1] * v_v[0]
                if det > -1e-6:
                    continue
                r0, r1, r2 = rot_pts[idx]
                normal = np.cross(r1 - r0, r2 - r0)
                x0 = max(0, int(math.floor(xyz[:, 0].min())))
                y0 = max(0, int(math.floor(xyz[:, 1].min())))
                x1 = min(S, int(math.ceil(xyz[:, 0].max())))
                y1 = min(S, int(math.ceil(xyz[:, 1].max())))
                if x1 <= x0 or y1 <= y0:
                    continue
                yy, xx = np.mgrid[y0:y1, x0:x1]
                dx, dy = xx + 0.5 - xyz[0, 0], yy + 0.5 - xyz[0, 1]
                s_c = (v_v[1] * dx - v_v[0] * dy) / det
                t_c = (u_v[0] * dy - u_v[1] * dx) / det
                z_c = xyz[0, 2] + u_v[2] * s_c + v_v[2] * t_c
                mask = (s_c >= -1e-6) & (t_c >= -1e-6) & (s_c + t_c <= 1.000001) & (z_c > depth[yy, xx] - (0.02 if part == "trim_glow" else 0.0))
                if not mask.any():
                    continue
                ym, xm = yy[mask], xx[mask]
                coords = st[0] + (st[1] - st[0]) * s_c[mask, None] + (st[2] - st[0]) * t_c[mask, None]
                tx = np.clip((coords[:, 0] * tw).astype(int), 0, tw - 1)
                ty = np.clip((coords[:, 1] * th).astype(int), 0, th - 1)
                rgba = tex[ty, tx].astype(np.float32)
                a = rgba[:, 3:4] / 255.0
                vis = a[:, 0] > 0.05
                if not vis.any():
                    continue
                ym, xm, rgba, a = ym[vis], xm[vis], rgba[vis], a[vis]
                zm = z_c[mask][vis]
                if not is_trans:
                    depth[ym, xm] = zm
                nrm = normal / max(float(np.linalg.norm(normal)), 1e-8)
                lit = float(np.clip(nrm @ np.array([-0.25, 0.55, 0.78]), 0.0, 1.0))
                col = rgba[:, :3] * (0.94 + 0.14 * lit if is_trans else 0.78 + 0.30 * lit)
                dst_rgb = canvas[ym, xm, :3]
                dst_a = canvas[ym, xm, 3:4] / 255.0
                out_a = a + dst_a * (1.0 - a)
                out_rgb = (col * a + dst_rgb * dst_a * (1.0 - a)) / np.maximum(out_a, 1e-4)
                canvas[ym, xm, :3] = np.clip(out_rgb, 0.0, 255.0)
                canvas[ym, xm, 3:4] = np.clip(out_a * 255.0, 0.0, 255.0)
                if is_trans:
                    glow[ym, xm] = np.maximum(glow[ym, xm], col * a * 0.75)

    # Graceful symmetrical upward-crossed X twin short Tang-Dao cleanly centered inside 512x512 slot!
    # Back blade (hilt bottom-right, tip pointing up-left!)
    draw_blade(334, 344, 12.0, tilt=134, roll=-10, yaw=8, mirror_x=False)
    # Front blade (hilt bottom-left, tip pointing up-right!)
    draw_blade(178, 344, 12.0, tilt=46, roll=10, yaw=-8, mirror_x=False)

    # Soft translucent cyan aura behind blades for instant hotbar readability
    glow_im = Image.fromarray(np.clip(glow, 0, 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(radius=14))
    glow_arr = np.asarray(glow_im, dtype=np.float32)
    glow_a = np.clip(glow_arr.max(axis=-1, keepdims=True) * 0.78, 0.0, 180.0)
    base_im = Image.fromarray(np.clip(canvas, 0, 255).astype(np.uint8), "RGBA")
    aura_rgba = np.concatenate([glow_arr, glow_a], axis=-1).astype(np.uint8)
    aura_im = Image.fromarray(aura_rgba, "RGBA")
    final_im = Image.alpha_composite(aura_im, base_im).resize((256, 256), Image.Resampling.LANCZOS)
    out_p = MOD_RES / "textures/item/miku_twin_tangdao_gui_icon.png"
    final_im.save(out_p)
    final_im.save(OBJ_RENDERS / "miku_twin_tangdao_gui_icon.png")
    print("Saved GUI icon:", out_p)


def make_trail_and_disc_textures():
    """Generate crisp feathered trail ribbons and translucent spinning boomerang disc halo."""
    # 1) miku_trail_white.png (64x64 clean alpha across V edges so translucent ribbons have soft edges)
    yy, xx = np.mgrid[0:64, 0:64]
    v = (yy + 0.5) / 64.0
    edge = np.sin(v * math.pi) ** 0.65
    arr = np.full((64, 64, 4), 255, dtype=np.uint8)
    arr[..., 3] = np.clip(edge * 255.0, 0, 255).astype(np.uint8)
    Image.fromarray(arr, "RGBA").save(MOD_RES / "textures/entity/miku_trail_white.png")

    # 2) miku_trail_soft.png (128x128 smooth Gaussian-feathered additive trail core)
    yy2, xx2 = np.mgrid[0:128, 0:128]
    v2 = (yy2 + 0.5) / 128.0
    u2 = (xx2 + 0.5) / 128.0
    prof_v = np.exp(-((v2 - 0.5) / 0.22) ** 2)
    prof_u = np.clip(np.minimum(u2 / 0.08, (1.0 - u2) / 0.08), 0.0, 1.0)
    a2 = np.clip(prof_v * prof_u * 255.0, 0, 255).astype(np.uint8)
    arr2 = np.full((128, 128, 4), 255, dtype=np.uint8)
    arr2[..., 3] = a2
    Image.fromarray(arr2, "RGBA").save(MOD_RES / "textures/entity/miku_trail_soft.png")

    # 3) miku_spin_disc.png (256x256 frosted Miku-teal + whisper sakura-pink spinning boomerang disc halo!)
    S = 256
    yy3, xx3 = np.mgrid[0:S, 0:S]
    dx = (xx3 + 0.5 - S * 0.5) / (S * 0.5)
    dy = (yy3 + 0.5 - S * 0.5) / (S * 0.5)
    rad = np.sqrt(dx * dx + dy * dy)
    ang = np.arctan2(dy, dx)

    # Outer razor speed ring + inner frosted sweep smear + subtle dual-blade symmetry modulation
    outer_ring = np.exp(-((rad - 0.86) / 0.075) ** 2)
    mid_ring = np.exp(-((rad - 0.64) / 0.14) ** 2) * 0.55
    inner_ring = np.exp(-((rad - 0.36) / 0.04) ** 2) * 0.40
    # Dual spiral comet wakes representing the spinning blade tip + hilt
    swirl = 0.55 + 0.45 * np.cos(ang * 2.0 - rad * 5.2)
    pink_rim = np.exp(-((rad - 0.93) / 0.025) ** 2) * (0.45 + 0.55 * np.sin(ang * 2.0 + 0.8) ** 2)

    alpha = np.clip((outer_ring * 0.92 + mid_ring * 0.62 + inner_ring) * swirl * (rad < 0.99), 0.0, 1.0)
    r = np.clip(72.0 + 165.0 * outer_ring + 183.0 * pink_rim, 0, 255)
    g = np.clip(234.0 + 21.0 * outer_ring - 125.0 * pink_rim * 0.85, 0, 255)
    b = np.clip(226.0 + 29.0 * outer_ring - 42.0 * pink_rim * 0.45, 0, 255)
    disc = np.stack([r, g, b, np.clip(alpha * 235.0, 0, 255)], axis=-1).astype(np.uint8)
    Image.fromarray(disc, "RGBA").save(MOD_RES / "textures/entity/miku_spin_disc.png")
    print("Saved trail & spinning disc textures.")


def make_note_particles():
    """Create 4 crisp glowing 64x64 particle sprites: eighth note, beamed sixteenth note, cyan star, diamond spark."""
    def finish_glow(im: Image.Image, out_name: str):
        halo = im.filter(ImageFilter.GaussianBlur(radius=3.5))
        res = Image.alpha_composite(halo, im)
        res.save(MOD_RES / "textures/particle" / out_name)

    teal = (78, 242, 228, 255)
    bright = (224, 255, 252, 255)
    pink = (255, 118, 178, 255)

    # 0: Single eighth note (♪)
    im0 = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    d0 = ImageDraw.Draw(im0)
    d0.ellipse([16, 38, 34, 52], fill=teal)
    d0.rectangle([29, 12, 35, 44], fill=teal)
    d0.polygon([(35, 12), (50, 20), (48, 29), (35, 21)], fill=teal)
    d0.ellipse([20, 41, 30, 49], fill=bright)
    d0.line([(32, 15), (32, 42)], fill=bright, width=2)
    finish_glow(im0, "miku_note_0.png")

    # 1: Double beamed eighth note (♫)
    im1 = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    d1 = ImageDraw.Draw(im1)
    d1.ellipse([10, 40, 25, 52], fill=teal)
    d1.ellipse([36, 36, 51, 48], fill=teal)
    d1.rectangle([21, 14, 26, 44], fill=teal)
    d1.rectangle([47, 10, 52, 40], fill=teal)
    d1.polygon([(21, 14), (52, 10), (52, 18), (21, 22)], fill=teal)
    d1.line([(23, 18), (49, 14)], fill=bright, width=2)
    finish_glow(im1, "miku_note_1.png")

    # 2: Crisp 4-point cyan-white cyber star spark
    im2 = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    d2 = ImageDraw.Draw(im2)
    pts = [(32, 6), (38, 26), (58, 32), (38, 38), (32, 58), (26, 38), (6, 32), (26, 26)]
    d2.polygon(pts, fill=teal)
    pts_i = [(32, 16), (35, 29), (48, 32), (35, 35), (32, 48), (29, 35), (16, 32), (29, 29)]
    d2.polygon(pts_i, fill=bright)
    finish_glow(im2, "miku_note_2.png")

    # 3: Tiny sakura-pink accented hollow diamond (Miku hair-ornament spark!)
    im3 = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    d3 = ImageDraw.Draw(im3)
    d3.polygon([(32, 12), (52, 32), (32, 52), (12, 32)], outline=pink, width=6)
    d3.polygon([(32, 22), (42, 32), (32, 42), (22, 32)], fill=bright)
    finish_glow(im3, "miku_note_3.png")
    print("Saved 4 glowing music-note & spark particles.")


def _write_ogg(samples: np.ndarray, sr: int, out_ogg: Path):
    samples = np.clip(samples, -0.98, 0.98)
    pcm = (samples * 32767.0).astype(np.int16)
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tf:
        wav_path = Path(tf.name)
    try:
        with wave.open(str(wav_path), "wb") as wf:
            wf.setnchannels(1)
            wf.setsampwidth(2)
            wf.setframerate(sr)
            wf.writeframes(pcm.tobytes())
        subprocess.run(
            ["ffmpeg", "-y", "-loglevel", "error", "-i", str(wav_path), "-c:a", "libvorbis", "-q:a", "5", str(out_ogg)],
            check=True,
        )
    finally:
        wav_path.unlink(missing_ok=True)


def make_sfx():
    """Synthesize 4 crisp, airy futuristic cyber-Miku harmonic sound effects (.ogg)."""
    sr = 44100
    rng = np.random.default_rng(39)

    def bandpass_noise(n, f_lo, f_hi):
        noise = rng.normal(0.0, 1.0, n)
        spec = np.fft.rfft(noise)
        freqs = np.fft.rfftfreq(n, 1.0 / sr)
        mask = np.exp(-0.5 * ((freqs - 0.5 * (f_lo + f_hi)) / max(100.0, 0.35 * (f_hi - f_lo))) ** 2)
        out = np.fft.irfft(spec * mask, n=n)
        return out / max(1e-5, np.max(np.abs(out)))

    # 1) miku_throw_right.ogg: sleek air-slice whoosh + bright crystal E5 (659.25Hz) -> B5 (987.77Hz) chirp
    dur = 0.34
    t = np.linspace(0, dur, int(sr * dur), endpoint=False)
    env_w = np.sin(np.clip(t / 0.14, 0, 1) * math.pi * 0.5) * np.exp(-t * 9.5)
    whoosh = bandpass_noise(len(t), 1200, 5400) * env_w * 0.42
    # Harmonic upward synth pitch-glide
    f_glide = 659.25 + (987.77 - 659.25) * (1.0 - np.exp(-t * 22.0))
    phase = np.cumsum(2.0 * math.pi * f_glide / sr)
    tone = (0.55 * np.sin(phase) + 0.28 * np.sin(2.0 * phase) + 0.14 * np.sin(3.0 * phase)) * np.exp(-t * 11.0) * 0.38
    sparkle = np.sin(2.0 * math.pi * 1975.5 * t) * np.exp(-t * 18.0) * 0.18
    _write_ogg(whoosh + tone + sparkle, sr, MOD_RES / "sounds/miku_throw_right.ogg")

    # 2) miku_throw_left.ogg: slightly higher harmonic answer F#5 (739.99Hz) -> C#6 (1108.73Hz) so R->L sounds musical!
    f_glide_l = 739.99 + (1108.73 - 739.99) * (1.0 - np.exp(-t * 24.0))
    phase_l = np.cumsum(2.0 * math.pi * f_glide_l / sr)
    whoosh_l = bandpass_noise(len(t), 1500, 6200) * env_w * 0.40
    tone_l = (0.55 * np.sin(phase_l) + 0.26 * np.sin(2.0 * phase_l) + 0.15 * np.sin(3.0 * phase_l)) * np.exp(-t * 11.5) * 0.38
    sparkle_l = np.sin(2.0 * math.pi * 2217.5 * t) * np.exp(-t * 19.0) * 0.18
    _write_ogg(whoosh_l + tone_l + sparkle_l, sr, MOD_RES / "sounds/miku_throw_left.ogg")

    # 3) miku_blade_hit.ogg: razor glass-crystal slice + crisp transient chime
    dur_h = 0.24
    th = np.linspace(0, dur_h, int(sr * dur_h), endpoint=False)
    crack = bandpass_noise(len(th), 2600, 9500) * np.exp(-th * 38.0) * 0.48
    ring = (
        0.52 * np.sin(2.0 * math.pi * 1318.5 * th) * np.exp(-th * 16.0)
        + 0.34 * np.sin(2.0 * math.pi * 1975.5 * th) * np.exp(-th * 21.0)
        + 0.22 * np.sin(2.0 * math.pi * 2637.0 * th) * np.exp(-th * 26.0)
    ) * 0.45
    _write_ogg(crack + ring, sr, MOD_RES / "sounds/miku_blade_hit.ogg")

    # 4) miku_blade_catch.ogg: light crisp magnetic crystal snap + bright harmonic shimmer
    dur_c = 0.22
    tc = np.linspace(0, dur_c, int(sr * dur_c), endpoint=False)
    snap = bandpass_noise(len(tc), 1800, 7200) * np.exp(-tc * 45.0) * 0.30
    chime = (
        0.48 * np.sin(2.0 * math.pi * 1567.98 * tc) * np.exp(-tc * 14.0)
        + 0.36 * np.sin(2.0 * math.pi * 2349.32 * tc) * np.exp(-tc * 18.0)
        + 0.20 * np.sin(2.0 * math.pi * 3135.96 * tc) * np.exp(-tc * 24.0)
    ) * 0.36
    _write_ogg(snap + chime, sr, MOD_RES / "sounds/miku_blade_catch.ogg")
    print("Saved 4 synthesized cyber-Miku .ogg SFX files.")


if __name__ == "__main__":
    make_gui_icon()
    make_trail_and_disc_textures()
    make_note_particles()
    make_sfx()
