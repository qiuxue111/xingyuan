"""Generate animated 16-frame flowing iridescent rainbow-prism texture strip (.png + .png.mcmeta)
for ONLY the iridescent prism parts of Cyrene's Bow (cyrene_bow_prism.obj), plus static normal prism texture
and upgraded high-translucency sky ∞ textures!
"""
from __future__ import annotations

import json
import math
from pathlib import Path

import numpy as np
from PIL import Image

from sculpt_bow import PRISM_UV, TEX_DIR
from make_textures import lerp_gradient, paste_padded, voronoi_crystal_patch, make_star_jewel_patch


def build_animated_prism_textures() -> None:
    """Build 512x(512*16) seamlessly looping animated rainbow-prism shimmer strip for Skin Tier 2/3,
    and 512x512 crisp static satin-iridescent prism texture for Normal Tier 1."""
    FRAMES = 16
    S = 512  # 512x512 per frame (half of 1024 UV space -> exact proportional mapping!)

    # Scale PRISM_UV (1024 coords) -> 512 coords
    rects_512 = {k: (x // 2, y // 2, w // 2, h // 2) for k, (x, y, w, h) in PRISM_UV.items()}

    # 1. Static normal prism texture (Ref Image 1: subtle pastel rainbow on satin lavender, non-emissive)
    norm_atlas = np.full((S, S, 4), [200, 172, 238, 255], dtype=np.uint8)
    paste_padded(norm_atlas, rects_512["cyan_crest"], voronoi_crystal_patch(
        *rects_512["cyan_crest"][2:],
        stops_u=[(0.0, (176, 134, 224)), (0.45, (224, 200, 248)), (1.0, (254, 248, 255))],
        rim_col=(255, 250, 255), crack_col=(118, 86, 168), alpha_range=(250, 255),
        cols=6, rows=4, facet_contrast=0.16, seed=601,
    ), pad=4)
    paste_padded(norm_atlas, rects_512["prism_collar"], voronoi_crystal_patch(
        *rects_512["prism_collar"][2:],
        stops_u=[(0.0, (226, 158, 238)), (0.30, (152, 218, 248)), (0.58, (250, 240, 168)), (0.85, (238, 168, 238)), (1.0, (214, 188, 246))],
        rim_col=(255, 252, 255), crack_col=(112, 86, 168), alpha_range=(252, 255),
        cols=6, rows=4, facet_contrast=0.22, seed=602,
    ), pad=4)
    paste_padded(norm_atlas, rects_512["filigree"], voronoi_crystal_patch(
        *rects_512["filigree"][2:],
        stops_u=[(0.0, (170, 128, 222)), (0.5, (216, 188, 244)), (1.0, (248, 238, 255))],
        rim_col=(252, 248, 255), crack_col=(106, 74, 158), alpha_range=(255, 255),
        cols=6, rows=3, facet_contrast=0.22, seed=603,
    ), pad=4)
    paste_padded(norm_atlas, rects_512["star_jewel"], make_star_jewel_patch(*rects_512["star_jewel"][2:], skin=False), pad=4)
    Image.fromarray(norm_atlas).save(TEX_DIR / "cyrene_bow_normal_prism.png")

    # 2. Animated 16-frame Flowing Rainbow-Prism Emissive Strip (炫彩流光!)
    # Precompute static crystal facet modulation masks per quadrant so only the luminous rainbow wave flows smoothly!
    rainbow_loop = [
        (0.00, (108, 244, 255)),  # ice cyan
        (0.18, (118, 174, 255)),  # sapphire
        (0.36, (206, 132, 255)),  # amethyst
        (0.54, (255, 164, 238)),  # sakura pink
        (0.72, (255, 234, 146)),  # champagne gold
        (0.88, (148, 252, 226)),  # iridescent aqua-mint
        (1.00, (108, 244, 255)),  # seamless wrap
    ]

    # Build base static Voronoi facet shading templates (grayscale brightness + rim mask + alpha)
    base_templates = {}
    for key, seed, a_range in (
        ("cyan_crest",   701, (192, 248)),
        ("prism_collar", 702, (208, 252)),
        ("filigree",     703, (238, 255)),
    ):
        _, _, rw, rh = rects_512[key]
        # Neutral gray template encodes pure crystal facet shading & rim highlights!
        tmpl = voronoi_crystal_patch(
            rw, rh,
            stops_u=[(0.0, (150, 150, 150)), (1.0, (180, 180, 180))],
            rim_col=(255, 255, 255), crack_col=(65, 65, 85),
            alpha_range=a_range, cols=9, rows=6, facet_contrast=1.18, feather_streaks=True, seed=seed,
        )
        yy, xx = np.mgrid[:rh, :rw]
        base_templates[key] = (
            tmpl[..., :3].mean(axis=-1) / 255.0,  # luminance multiplier [0.3..1.0]
            tmpl[..., 3],                          # alpha
            (xx + 0.5) / rw,                       # u in [0..1]
            (yy + 0.5) / rh,                       # v in [0..1]
        )

    strip = np.zeros((S * FRAMES, S, 4), dtype=np.uint8)
    star_base = make_star_jewel_patch(*rects_512["star_jewel"][2:], skin=True).astype(np.float32)

    for fi in range(FRAMES):
        phase = fi / float(FRAMES)
        frame = np.full((S, S, 4), [140, 210, 255, 225], dtype=np.uint8)

        for key, speed_mul, bias in (
            ("cyan_crest",   1.0, 0.00),
            ("prism_collar", 1.0, 0.32),
            ("filigree",     1.0, 0.62),
        ):
            lum, alpha, uu, vv = base_templates[key]
            # Flowing diagonal rainbow wave moving cleanly from root -> tip every cycle!
            t_flow = np.mod(uu * 1.35 + vv * 0.35 - phase * speed_mul + bias, 1.0)
            rgb_flow = lerp_gradient(t_flow, rainbow_loop)

            # Travelling glossy highlight wave crest sweeping along the blade!
            glint = np.power(0.5 + 0.5 * np.cos((uu * 1.4 - phase + bias) * math.tau), 6.0)

            # Blend crystal facet lighting + flowing rainbow + white-gold travelling sheen
            col = rgb_flow * (0.48 + 0.72 * lum[..., None])
            col += (np.array([255.0, 254.0, 255.0]) - col) * np.clip(glint * 0.52 + np.maximum(0.0, lum - 0.78) * 1.8, 0.0, 0.90)[..., None]

            # For cyan_crest, keep subtle cyan-sapphire anchor while letting the rainbow stream wash through!
            if key == "cyan_crest":
                cyan_anchor = np.array([112.0, 226.0, 255.0])
                col = col * 0.68 + cyan_anchor * (0.32 * (0.55 + 0.45 * lum[..., None]))

            patch = np.zeros((lum.shape[0], lum.shape[1], 4), dtype=np.uint8)
            patch[..., :3] = np.clip(col, 0, 255).astype(np.uint8)
            patch[..., 3] = alpha
            paste_padded(frame, rects_512[key], patch, pad=4)

        # Star jewel gentle iridescent breathing glow
        star_tint = lerp_gradient(np.array([phase]), rainbow_loop)[0]
        sb = star_base.copy()
        sb[..., :3] = np.clip(sb[..., :3] * 0.75 + star_tint * 0.32, 0, 255)
        paste_padded(frame, rects_512["star_jewel"], sb.astype(np.uint8), pad=4)

        strip[fi * S:(fi + 1) * S, :, :] = frame

    Image.fromarray(strip).save(TEX_DIR / "cyrene_bow_skin_prism.png")
    mcmeta = {
        "animation": {
            "interpolate": True,
            "frametime": 2,
        }
    }
    (TEX_DIR / "cyrene_bow_skin_prism.png.mcmeta").write_text(json.dumps(mcmeta, indent=2) + "\n", encoding="utf-8")
    print(f"Saved animated 16-frame flowing rainbow prism strip ({S}x{S*FRAMES}) + .mcmeta!")


def boost_sky_infinity_translucency() -> None:
    """Make the sky 3D ∞ texture more ethereal, glassy & translucent (higher transparency as requested!)."""
    base_p = TEX_DIR / "cyrene_infinity_sky.png"
    glow_p = TEX_DIR / "cyrene_infinity_sky_glow.png"
    base = np.asarray(Image.open(base_p).convert("RGBA"), dtype=np.float32)
    glow = np.asarray(Image.open(glow_p).convert("RGBA"), dtype=np.float32)

    # Reduce base alpha from [196..254] -> ethereal translucent crystal glass [92..168] (bright ridges stay visible, interiors sheer!)
    a_norm = np.clip((base[..., 3] - 196.0) / 58.0, 0.0, 1.0)
    base[..., 3] = 92.0 + a_norm * 78.0
    # Soften eyes glow pass slightly so transparent sky ∞ looks luminous & dreamy, never opaque!
    glow[..., 3] *= 0.72
    glow[..., :3] *= 0.85

    Image.fromarray(np.clip(base, 0, 255).astype(np.uint8)).save(base_p)
    Image.fromarray(np.clip(glow, 0, 255).astype(np.uint8)).save(glow_p)
    print("Upgraded sky ∞ textures to higher ethereal translucency (alpha 92..170)!")


if __name__ == "__main__":
    build_animated_prism_textures()
    boost_sky_infinity_translucency()
