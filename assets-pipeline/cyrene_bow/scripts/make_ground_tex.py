"""Generate seamless tileable 512x512 airy, broad flowing aurora iridescent light-stream ground textures
(base + soft glow pass) for Cyrene's Tier 3 Ultimate 60m terrain surface transformation.
Designed for wide 24-block world tiling: serene open pastel expanses + gentle sweeping silk light waves
(ZERO dense Voronoi clutter!).
"""
from __future__ import annotations

import math
from pathlib import Path

import numpy as np
from PIL import Image

from make_textures import lerp_gradient

TEX_DIR = Path(__file__).resolve().parents[1] / "obj" / "textures"
MOD_ENT_TEX = Path(__file__).resolve().parents[3] / "mods" / "neoforge-1.21.1" / "cyrene_bow" / "src" / "main" / "resources" / "assets" / "cyrene_bow" / "textures" / "entity"


def make_seamless_ground_iridescent() -> None:
    W = 512
    yy, xx = np.mgrid[:W, :W]
    u = xx / float(W)
    v = yy / float(W)

    # Low-frequency, wide, graceful periodic liquid-aurora warp (strictly 100% seamless in u & v!)
    au = u * math.tau
    av = v * math.tau
    warp_u = 0.068 * np.sin(av + 0.55 * np.cos(au)) + 0.024 * np.cos(au * 2.0 - av)
    warp_v = 0.068 * np.cos(au - 0.55 * np.sin(av)) + 0.024 * np.sin(av * 2.0 + au)

    su = u + warp_u
    sv = v + warp_v

    # Broad, luminous HSR Cyrene pastel aurora spectrum (open, serene, breathable!)
    rainbow_stops = [
        (0.00, (124, 238, 255)),  # crystal ice-cyan
        (0.18, (140, 188, 255)),  # dreamy periwinkle sky
        (0.36, (206, 156, 255)),  # soft orchid lilac
        (0.54, (255, 182, 240)),  # delicate sakura rose
        (0.72, (255, 236, 178)),  # warm champagne pearl
        (0.88, (166, 252, 234)),  # translucent aurora mint
        (1.00, (124, 238, 255)),  # seamless wrap
    ]

    # Single sweeping color cycle per 24-block tile -> calm, monumental scale!
    phase = np.mod(su + 0.5 * sv + 0.08 * np.sin((su - sv) * math.tau), 1.0)
    base_rgb = lerp_gradient(phase, rainbow_stops)

    # Gentle broad luminous silk-aurora ribbons (only 1 primary + 1 faint counter veil — spacious & clean!)
    silk_main = np.power(0.5 + 0.5 * np.sin((u - v + warp_u * 1.8) * math.tau), 6.0)
    silk_soft = np.power(0.5 + 0.5 * np.cos((u + v - warp_v * 1.5) * math.tau), 9.0) * 0.48
    broad_shimmer = 0.5 + 0.5 * np.sin((u * 2.0 + v + warp_u) * math.tau)
    veil = np.clip(silk_main * 0.55 + silk_soft * 0.42 + broad_shimmer * 0.08, 0.0, 0.85)

    col = base_rgb + (np.array([255.0, 254.0, 255.0]) - base_rgb) * (veil * 0.72)[..., None]

    # Sparse delicate starlight dust motes (not dense!)
    sh = np.sin(u * 137.3 + v * 199.7) * 43758.5453
    sparkle = (sh - np.floor(sh)) > 0.9988
    col[sparkle] = 255.0

    base_img = np.zeros((W, W, 4), dtype=np.uint8)
    base_img[..., :3] = np.clip(col, 0, 255).astype(np.uint8)
    base_img[..., 3] = np.clip(230.0 + 24.0 * veil, 0, 255).astype(np.uint8)

    # Airy soft glow pass: only the broad silk ribbon crests glow softly!
    g_int = np.clip(0.10 + 0.62 * (silk_main * 0.7 + silk_soft * 0.5) + 0.85 * sparkle.astype(float), 0.0, 1.0)
    glow_img = np.zeros((W, W, 4), dtype=np.uint8)
    glow_img[..., :3] = np.clip(col * g_int[..., None], 0, 255).astype(np.uint8)
    glow_img[..., 3] = np.clip(g_int * 175.0, 0, 255).astype(np.uint8)

    for folder in (TEX_DIR, MOD_ENT_TEX):
        Image.fromarray(base_img).save(folder / "cyrene_ground_iridescent.png")
        Image.fromarray(glow_img).save(folder / "cyrene_ground_iridescent_glow.png")
    print("Saved airy, broad 512x512 aurora ground textures to project and mod!")


if __name__ == "__main__":
    make_seamless_ground_iridescent()
