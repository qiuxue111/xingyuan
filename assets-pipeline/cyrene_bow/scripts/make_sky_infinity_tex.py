"""Regenerate vivid, high-saturation flowing rainbow translucent + additive self-emissive
textures for Cyrene's 3D Sky Infinity (∞) sculpture so it radiates unmistakable colorful
flowing prismatic light (day, night, vanilla & Iris shaders) while staying crystal-translucent.
"""
from __future__ import annotations

import math
import shutil
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
OUT_LOCAL = ROOT / "obj" / "textures"
OUT_MOD = Path(__file__).resolve().parents[3] / "mods" / "neoforge-1.21.1" / "cyrene_bow" / "src" / "main" / "resources" / "assets" / "cyrene_bow" / "textures" / "entity"

OUT_LOCAL.mkdir(parents=True, exist_ok=True)
OUT_MOD.mkdir(parents=True, exist_ok=True)


def lerp_gradient(t: np.ndarray, stops: list[tuple[float, tuple[float, float, float]]]) -> np.ndarray:
    t = np.mod(t, 1.0)
    out = np.zeros(t.shape + (3,), dtype=np.float64)
    for i in range(len(stops) - 1):
        t0, c0 = stops[i]
        t1, c1 = stops[i + 1]
        mask = (t >= t0) & (t <= t1 if i == len(stops) - 2 else t < t1)
        if not np.any(mask):
            continue
        f = (t[mask] - t0) / max(t1 - t0, 1e-6)
        out[mask] = np.array(c0) * (1.0 - f[:, None]) + np.array(c1) * f[:, None]
    return out


def build_sky_infinity_emissive_textures() -> None:
    W = 1024
    yy, xx = np.mgrid[:W, :W]
    u = (xx + 0.5) / W  # Seamless periodic [0..1] along the ∞ lemniscate loop
    v = (yy + 0.5) / W

    # Vivid, high-chroma HSR Cyrene prismatic spectrum (seamless wrap u=0 == u=1)
    vivid_stops = [
        (0.00, (34, 238, 255)),   # blazing crystal cyan
        (0.16, (72, 138, 255)),   # luminous sapphire azure
        (0.32, (186, 84, 255)),   # electric amethyst violet
        (0.50, (255, 92, 224)),   # neon sakura magenta-rose
        (0.67, (255, 212, 82)),   # radiant starlight champagne gold
        (0.84, (58, 255, 208)),   # aurora aqua-mint
        (1.00, (34, 238, 255)),   # seamless wrap
    ]

    # Periodic crystal Voronoi facets along cyclic U for faceted diamond refraction
    rng = np.random.default_rng(777)
    cols, rows = 20, 8
    iy, ix = np.mgrid[:rows, :cols]
    sx = (ix + rng.uniform(0.12, 0.88, ix.shape)) / cols
    sy = (iy + rng.uniform(0.12, 0.88, iy.shape)) / rows
    sites = np.stack([sx, sy], axis=-1).reshape(-1, 2)
    tone = rng.uniform(-1.0, 1.0, len(sites))
    sites_tiled = np.concatenate([
        sites + np.array([-1.0, 0.0]),
        sites,
        sites + np.array([1.0, 0.0]),
    ], axis=0)
    tone_tiled = np.concatenate([tone, tone, tone], axis=0)
    aspect = 2.6
    st_scaled = sites_tiled.copy()
    st_scaled[:, 0] *= aspect

    base_out = np.zeros((W, W, 4), dtype=np.uint8)
    glow_out = np.zeros((W, W, 4), dtype=np.uint8)

    for y0 in range(0, W, 32):
        y1 = min(y0 + 32, W)
        uu = u[y0:y1, :]
        vv = v[y0:y1, :]
        qx = uu * aspect
        qy = vv

        # Flowing diagonal liquid wave distortion (strictly periodic in U!)
        warp = 0.055 * np.sin(math.tau * (uu * 2.0 + vv * 1.4)) + 0.032 * np.cos(math.tau * (uu * 4.0 - vv * 2.2))
        col_vivid = lerp_gradient(uu * 2.0 + vv * 0.45 + warp, vivid_stops)

        # Voronoi facets
        d2 = (qx[..., None] - st_scaled[:, 0]) ** 2 + (qy[..., None] - st_scaled[:, 1]) ** 2
        order = np.argpartition(d2, kth=1, axis=2)[..., :2]
        a = order[..., 0]
        b = order[..., 1]
        sa = st_scaled[a]
        sb = st_scaled[b]
        diff = sb - sa
        dist = np.maximum(np.hypot(diff[..., 0], diff[..., 1]), 1e-6)
        nx = diff[..., 0] / dist
        ny = diff[..., 1] / dist
        dx = qx - sa[..., 0]
        dy = qy - sa[..., 1]
        edge = np.maximum(0.5 * dist - (dx * nx + dy * ny), 0.0)

        plane = np.clip(0.5 + 0.48 * (nx * 0.7 - ny * 0.7), 0.0, 1.0)
        facet = tone_tiled[a] * 24.0 + (plane - 0.5) * 48.0

        # Razor crystal facet rims + flowing luminous energy ribbons wrapping helically along ∞!
        rim = np.clip(1.0 - edge / 0.024, 0.0, 1.0) * (0.38 + 0.62 * plane)
        ribbon_a = np.power(0.5 + 0.5 * np.cos(math.tau * (uu * 3.0 + vv * 2.0 + warp * 2.0)), 4.0)
        ribbon_b = np.power(0.5 + 0.5 * np.cos(math.tau * (uu * 5.0 - vv * 3.0)), 6.0)
        ribbon = np.clip(ribbon_a * 0.85 + ribbon_b * 0.55, 0.0, 1.0)

        # Starlight micro-sparkles
        sh = np.sin(qx * 91.3 + qy * 157.9) * 43758.5453
        sparkle = (sh - np.floor(sh)) > 0.9955

        # Lower UV band [v > 0.62]: central starburst prism jewels (golden-iridescent crystal)
        jewel_mask = vv > 0.62
        base_rgb = col_vivid + facet[..., None] * 0.75
        if np.any(jewel_mask):
            j_col = lerp_gradient(uu * 2.0 + 0.62, vivid_stops) * 0.65 + np.array([255.0, 236.0, 175.0]) * 0.35
            base_rgb[jewel_mask] = j_col[jewel_mask] + facet[jewel_mask, None] * 0.5

        # Keep chroma RICH on base pass (only crisp specular peak goes pearly white, never washes out!)
        base_hi = base_rgb + (np.array([255.0, 252.0, 255.0]) - base_rgb) * np.clip(rim * 0.58 + ribbon * 0.25, 0.0, 0.68)[..., None]
        base_hi[sparkle] = 255.0

        # Translucent crystal body alpha (112..228 so the sky & stars shine through glassy crystal facets!)
        alpha_base = 116.0 + 112.0 * np.clip(rim * 0.75 + ribbon * 0.55 + sparkle.astype(float), 0.0, 1.0)
        base_out[y0:y1, :, :3] = np.clip(base_hi, 0, 255).astype(np.uint8)
        base_out[y0:y1, :, 3] = np.clip(alpha_base, 0, 255).astype(np.uint8)

        # ADDITIVE EYES GLOW PASS:
        # Deep dark valleys -> adds ZERO gray fog!
        # Flowing rainbow ribbons & facet rims -> blazing, pure high-saturation colorful self-emissive light!
        glow_energy = np.clip(0.14 + 0.72 * ribbon + 0.68 * rim + 0.95 * sparkle.astype(float), 0.0, 1.0)
        # Boost color saturation on glow pass (shift slightly in hue for iridescent dual-layer depth!)
        glow_hue_rgb = lerp_gradient(uu * 2.0 - vv * 0.35 + warp * 1.4, vivid_stops)
        if np.any(jewel_mask):
            glow_hue_rgb[jewel_mask] = lerp_gradient(uu * 2.0 + 0.55, vivid_stops)[jewel_mask] * 0.75 + np.array([255.0, 224.0, 128.0]) * 0.25
        # Only tiny peak cores lean white; ribbons stay deeply colorful!
        peak_white = np.clip((ribbon * rim) * 1.4 + sparkle.astype(float) * 0.85, 0.0, 0.65)
        glow_rgb = glow_hue_rgb * (1.0 - peak_white[..., None]) + 255.0 * peak_white[..., None]
        glow_rgb = glow_rgb * np.power(glow_energy, 1.15)[..., None]

        glow_out[y0:y1, :, :3] = np.clip(glow_rgb, 0, 255).astype(np.uint8)
        glow_out[y0:y1, :, 3] = np.clip(glow_energy * 245.0, 0, 255).astype(np.uint8)

    for fname, arr in (("cyrene_infinity_sky.png", base_out), ("cyrene_infinity_sky_glow.png", glow_out)):
        p_local = OUT_LOCAL / fname
        Image.fromarray(arr).save(p_local)
        shutil.copy2(p_local, OUT_MOD / fname)
        print(f"Saved vivid emissive {fname} -> {OUT_MOD / fname}")


if __name__ == "__main__":
    build_sky_infinity_emissive_textures()
