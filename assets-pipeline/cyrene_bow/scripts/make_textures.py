"""High-resolution 1024x1024 procedural RGBA crystal, feather-wing, rainbow-prism & optical VFX textures
for Cyrene's Bow (昔涟之弓):
  - Normal Base Form (Ref Image 1 & View 1): satin pearlescent white-to-lavender wings + pastel rainbow prism collar
  - Awakened Crystal Skin Form (Ref Images 2-4 & Views 2-4): luminous Voronoi-faceted cyan-sapphire-amethyst-pink
    translucent crystal wings + radiant gold-white 4-point starlight string & starburst celestial arrow
  - Optical VFX sprites: cyrene_glow_orb.png & cyrene_star_flare.png (for live slot decorator & 3D starburst flares)
"""
from __future__ import annotations

import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

from sculpt_bow import BODY_UV, STRING_UV, WING_UV, TEX_DIR


def lerp_gradient(t: np.ndarray, stops: list[tuple[float, tuple[float, float, float]]]) -> np.ndarray:
    """Piecewise-linear RGB gradient over t in [0..1], returning (..., 3) float array."""
    t = np.clip(t, 0.0, 1.0)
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


def voronoi_crystal_patch(
    w: int, h: int,
    stops_u: list[tuple[float, tuple[float, float, float]]],
    rim_col: tuple[float, float, float],
    crack_col: tuple[float, float, float],
    alpha_range: tuple[float, float],
    cols: int = 10, rows: int = 5,
    facet_contrast: float = 1.0,
    feather_streaks: bool = True,
    seed: int = 2026,
) -> np.ndarray:
    """Generate a crystalline Voronoi-faceted + luminous feather-ribbed RGBA patch of size (h, w, 4)."""
    rng = np.random.default_rng(seed)
    iy, ix = np.mgrid[:rows, :cols]
    sx = (ix + rng.uniform(0.10, 0.90, ix.shape)) / cols
    sy = (iy + rng.uniform(0.10, 0.90, iy.shape)) / rows
    sites = np.stack([sx, sy], axis=-1).reshape(-1, 2)
    cell_tone = rng.uniform(-1.0, 1.0, len(sites))
    cell_slope = rng.uniform(-1.0, 1.0, (len(sites), 2))

    yy, xx = np.mgrid[:h, :w]
    u = (xx + 0.5) / w  # along blade length [0..1]
    v = (yy + 0.5) / h  # across blade width [0..1]

    # Aspect-aware coordinates for crisp elongated crystal facets
    aspect = w / max(h, 1.0)
    px = u * aspect
    py = v
    s_scaled = sites.copy()
    s_scaled[:, 0] *= aspect

    # Chunked nearest + 2nd-nearest Voronoi for exact facet bevel edges
    out = np.zeros((h, w, 4), dtype=np.uint8)
    base_rgb_full = lerp_gradient(u, stops_u)

    for y0 in range(0, h, 32):
        y1 = min(y0 + 32, h)
        qx = px[y0:y1, :]
        qy = py[y0:y1, :]
        d2 = (qx[..., None] - s_scaled[:, 0]) ** 2 + (qy[..., None] - s_scaled[:, 1]) ** 2
        order = np.argpartition(d2, kth=1, axis=2)[..., :2]
        a = order[..., 0]
        b = order[..., 1]

        sa = s_scaled[a]
        sb = s_scaled[b]
        diff = sb - sa
        dist = np.maximum(np.hypot(diff[..., 0], diff[..., 1]), 1e-6)
        nx = diff[..., 0] / dist
        ny = diff[..., 1] / dist
        dx = qx - sa[..., 0]
        dy = qy - sa[..., 1]
        edge = np.maximum(0.5 * dist - (dx * nx + dy * ny), 0.0)

        # Facet interior shading & specular crystal tilt
        plane = np.clip(0.5 + 0.48 * (nx * 0.72 - ny * 0.68), 0.0, 1.0)
        slope_val = (cell_slope[a, 0] * dx + cell_slope[a, 1] * dy) * 3.5
        facet_delta = (cell_tone[a] * 26.0 + (plane - 0.5) * 58.0 + slope_val * 24.0) * facet_contrast

        col = base_rgb_full[y0:y1, :].copy() + facet_delta[..., None]

        # Sweeping feather/crystal ridge highlight along blade center & sharp glowing outer edge
        vv = v[y0:y1, :]
        uu = u[y0:y1, :]
        edge_glow = np.exp(-((vv - 0.08) / 0.11) ** 2) + 0.85 * np.exp(-((vv - 0.92) / 0.11) ** 2)
        center_ridge = np.exp(-((vv - 0.42) / 0.14) ** 2) * 0.35

        if feather_streaks:
            # Fine anime feather/energy veins sweeping gently from root to tip
            vein = 0.5 + 0.5 * np.sin((vv * 16.0 + uu * 5.2 + 0.35 * np.sin(uu * 9.0)) * math.pi)
            vein = np.power(vein, 5.0) * 0.24
            col += (np.array(rim_col) - col) * vein[..., None]

        # Crisp white-cyan crystal facet bevel rim & subtle dark prism seam
        rim = np.clip(1.0 - edge / 0.032, 0.0, 1.0) * (0.28 + 0.62 * plane) * facet_contrast
        crack = np.clip(1.0 - edge / 0.013, 0.0, 1.0) * 0.45 * facet_contrast

        col += (np.array(rim_col) - col) * np.clip(rim + edge_glow * 0.52 + center_ridge, 0.0, 0.92)[..., None]
        col += (np.array(crack_col) - col) * crack[..., None]

        # Tip luminance surge (makes crystal tips gleam like Images 2-4!)
        tip_glow = np.clip((uu - 0.68) / 0.32, 0.0, 1.0) ** 1.5
        col += (np.array([245.0, 250.0, 255.0]) - col) * (tip_glow * 0.38)[..., None]

        # Micro stardust sparkles scattered inside crystal wings
        sparkle_hash = np.sin(qx * 73.1 + qy * 129.7 + seed) * 43758.5453
        sparkle = (sparkle_hash - np.floor(sparkle_hash)) > 0.9965
        col[sparkle] = np.minimum(255.0, col[sparkle] * 0.3 + 210.0)

        a_lo, a_hi = alpha_range
        alpha = a_lo + (a_hi - a_lo) * np.clip(0.32 + 0.50 * edge_glow + 0.45 * rim + 0.35 * tip_glow, 0.0, 1.0)
        alpha[sparkle] = 255.0

        out[y0:y1, :, :3] = np.clip(col, 0.0, 255.0).astype(np.uint8)
        out[y0:y1, :, 3] = np.clip(alpha, 0.0, 255.0).astype(np.uint8)

    return out


def paste_padded(atlas: np.ndarray, rect: tuple[int, int, int, int], patch: np.ndarray, pad: int = 8) -> None:
    x, y, w, h = rect
    # Pad edges into gutter so mipmapping / bilinear filtering NEVER bleeds dark seams!
    padded = np.pad(patch, ((pad, pad), (pad, pad), (0, 0)), mode="edge")
    x0 = max(0, x - pad)
    y0 = max(0, y - pad)
    x1 = min(atlas.shape[1], x + w + pad)
    y1 = min(atlas.shape[0], y + h + pad)
    px0 = x0 - (x - pad)
    py0 = y0 - (y - pad)
    atlas[y0:y1, x0:x1] = padded[py0:py0 + (y1 - y0), px0:px0 + (x1 - x0)]


def make_grip_patch(w: int, h: int, skin: bool) -> np.ndarray:
    """Sculpted royal-violet fluted crystal grip with luminous diagonal filigree stripes."""
    yy, xx = np.mgrid[:h, :w]
    u = xx / max(w - 1, 1)
    v = yy / max(h - 1, 1)

    if skin:
        base = lerp_gradient(u, [
            (0.0, (192, 138, 255)),
            (0.5, (148, 86, 236)),
            (1.0, (218, 152, 255)),
        ])
    else:
        base = lerp_gradient(u, [
            (0.0, (154, 102, 212)),
            (0.5, (124, 72, 188)),
            (1.0, (164, 114, 220)),
        ])

    # Graceful diagonal fluted bands wrapping the curved grip
    flute = 0.5 + 0.5 * np.sin((v * 8.0 + u * 3.0) * math.pi)
    ridge = np.exp(-((v - 0.5) / 0.16) ** 2)
    col = base * (0.78 + 0.30 * flute[..., None])
    hi_col = np.array([250.0, 235.0, 255.0]) if skin else np.array([228.0, 206, 250.0])
    col += (hi_col - col) * (ridge * (0.55 if skin else 0.35))[..., None]

    # Subtle golden-white diamond filigree line along spine center
    fil = np.exp(-((v - 0.5) / 0.045) ** 2) * (0.5 + 0.5 * np.cos(u * 14.0 * math.pi))
    col += (np.array([255.0, 245.0, 220.0]) - col) * (fil * (0.65 if skin else 0.30))[..., None]

    out = np.zeros((h, w, 4), dtype=np.uint8)
    out[..., :3] = np.clip(col, 0, 255).astype(np.uint8)
    out[..., 3] = 255
    return out


def make_star_jewel_patch(w: int, h: int, skin: bool) -> np.ndarray:
    """Radiant 4-point celestial starlight prism jewel texture."""
    yy, xx = np.mgrid[:h, :w]
    dx = (xx + 0.5) / w - 0.5
    dy = (yy + 0.5) / h - 0.5
    r = np.hypot(dx, dy) * 2.0

    if skin:
        stops = [(0.0, (255, 255, 246)), (0.35, (255, 238, 194)), (0.70, (226, 198, 255)), (1.0, (168, 224, 255))]
    else:
        stops = [(0.0, (255, 248, 255)), (0.45, (238, 204, 255)), (1.0, (176, 128, 230))]
    col = lerp_gradient(r, stops)
    # Cross star glint
    cross = np.exp(-np.abs(dx) * 22.0) * np.exp(-np.abs(dy) * 3.5) + np.exp(-np.abs(dy) * 22.0) * np.exp(-np.abs(dx) * 3.5)
    col += (np.array([255.0, 255.0, 252.0]) - col) * np.clip(cross, 0, 0.9)[..., None]

    out = np.zeros((h, w, 4), dtype=np.uint8)
    out[..., :3] = np.clip(col, 0, 255).astype(np.uint8)
    out[..., 3] = 255
    return out


def build_bow_atlases() -> None:
    for skin in (False, True):
        tag = "skin" if skin else "normal"
        body = np.full((1024, 1024, 4), [145, 110, 205, 255], dtype=np.uint8)
        wings = np.full((1024, 1024, 4), [200, 175, 245, 225 if skin else 255], dtype=np.uint8)

        if skin:
            # --- SKIN BODY (Luminous crystalline frame matching Images 2-4 & View 2) ---
            paste_padded(body, BODY_UV["spine_upper"], voronoi_crystal_patch(
                *BODY_UV["spine_upper"][2:],
                stops_u=[(0.0, (176, 124, 248)), (0.42, (162, 168, 255)), (0.76, (124, 220, 255)), (1.0, (218, 252, 255))],
                rim_col=(244, 252, 255), crack_col=(92, 86, 178), alpha_range=(255, 255),
                cols=14, rows=4, facet_contrast=1.15, seed=101,
            ))
            paste_padded(body, BODY_UV["spine_lower"], voronoi_crystal_patch(
                *BODY_UV["spine_lower"][2:],
                stops_u=[(0.0, (186, 118, 244)), (0.45, (206, 152, 252)), (0.82, (226, 206, 255)), (1.0, (246, 240, 255))],
                rim_col=(255, 242, 255), crack_col=(104, 62, 166), alpha_range=(255, 255),
                cols=14, rows=4, facet_contrast=1.10, seed=102,
            ))
            paste_padded(body, BODY_UV["grip"], make_grip_patch(*BODY_UV["grip"][2:], skin=True))
            paste_padded(body, BODY_UV["filigree"], voronoi_crystal_patch(
                *BODY_UV["filigree"][2:],
                stops_u=[(0.0, (182, 162, 255)), (0.5, (158, 222, 255)), (1.0, (238, 248, 255))],
                rim_col=(255, 255, 255), crack_col=(108, 122, 206), alpha_range=(255, 255),
                cols=12, rows=3, facet_contrast=0.95, seed=103,
            ))
            paste_padded(body, BODY_UV["riser_core"], voronoi_crystal_patch(
                *BODY_UV["riser_core"][2:],
                stops_u=[(0.0, (188, 134, 252)), (0.35, (166, 228, 255)), (0.62, (252, 242, 198)), (0.85, (242, 176, 252)), (1.0, (210, 174, 255))],
                rim_col=(255, 252, 255), crack_col=(104, 86, 178), alpha_range=(255, 255),
                cols=10, rows=4, facet_contrast=1.05, seed=104,
            ))
            paste_padded(body, BODY_UV["star_jewel"], make_star_jewel_patch(*BODY_UV["star_jewel"][2:], skin=True))
            paste_padded(body, BODY_UV["trim_violet"], voronoi_crystal_patch(
                *BODY_UV["trim_violet"][2:],
                stops_u=[(0.0, (162, 86, 228)), (0.5, (214, 126, 240)), (1.0, (252, 174, 226))],
                rim_col=(255, 224, 255), crack_col=(92, 42, 136), alpha_range=(255, 255),
                cols=16, rows=4, facet_contrast=0.95, seed=105,
            ))

            # --- SKIN WINGS (Translucent Fullbright Iridescent Cyan -> Violet -> Sakura Crystal Wings!) ---
            paste_padded(wings, WING_UV["cyan_crest"], voronoi_crystal_patch(
                *WING_UV["cyan_crest"][2:],
                stops_u=[(0.0, (148, 132, 255)), (0.30, (92, 182, 255)), (0.66, (72, 232, 255)), (0.88, (166, 250, 255)), (1.0, (244, 255, 255))],
                rim_col=(246, 254, 255), crack_col=(56, 98, 206), alpha_range=(198, 250),
                cols=12, rows=6, facet_contrast=1.28, seed=201,
            ))
            paste_padded(wings, WING_UV["sapphire_plume"], voronoi_crystal_patch(
                *WING_UV["sapphire_plume"][2:],
                stops_u=[(0.0, (138, 118, 252)), (0.42, (88, 168, 255)), (0.84, (112, 228, 255)), (1.0, (224, 252, 255))],
                rim_col=(240, 252, 255), crack_col=(58, 82, 192), alpha_range=(190, 246),
                cols=11, rows=5, facet_contrast=1.24, seed=202,
            ))
            paste_padded(wings, WING_UV["violet_wing"], voronoi_crystal_patch(
                *WING_UV["violet_wing"][2:],
                stops_u=[(0.0, (168, 116, 246)), (0.45, (204, 162, 255)), (0.82, (228, 212, 255)), (1.0, (250, 244, 255))],
                rim_col=(255, 248, 255), crack_col=(104, 72, 182), alpha_range=(198, 248),
                cols=12, rows=6, facet_contrast=1.18, seed=203,
            ))
            paste_padded(wings, WING_UV["prism_collar"], voronoi_crystal_patch(
                *WING_UV["prism_collar"][2:],
                stops_u=[(0.0, (242, 164, 248)), (0.28, (156, 224, 255)), (0.56, (255, 244, 184)), (0.80, (246, 178, 250)), (1.0, (206, 228, 255))],
                rim_col=(255, 254, 252), crack_col=(118, 102, 186), alpha_range=(210, 252),
                cols=10, rows=5, facet_contrast=1.12, seed=204,
            ))
            paste_padded(wings, WING_UV["rose_plume"], voronoi_crystal_patch(
                *WING_UV["rose_plume"][2:],
                stops_u=[(0.0, (192, 134, 250)), (0.45, (232, 176, 255)), (0.85, (248, 218, 255)), (1.0, (255, 246, 255))],
                rim_col=(255, 248, 255), crack_col=(116, 76, 178), alpha_range=(194, 246),
                cols=11, rows=5, facet_contrast=1.15, seed=205,
            ))
            paste_padded(wings, WING_UV["tail_crystal"], voronoi_crystal_patch(
                *WING_UV["tail_crystal"][2:],
                stops_u=[(0.0, (186, 134, 248)), (0.45, (216, 176, 255)), (0.82, (236, 222, 255)), (1.0, (252, 248, 255))],
                rim_col=(255, 250, 255), crack_col=(108, 76, 176), alpha_range=(196, 246),
                cols=11, rows=5, facet_contrast=1.15, seed=206,
            ))
        else:
            # --- NORMAL BASE FORM (Ref Image 1 & View 1: Satin Pearlescent White-to-Lavender + Subtle Rainbow Collar) ---
            paste_padded(body, BODY_UV["spine_upper"], voronoi_crystal_patch(
                *BODY_UV["spine_upper"][2:],
                stops_u=[(0.0, (148, 98, 206)), (0.50, (182, 140, 228)), (0.85, (226, 204, 246)), (1.0, (248, 240, 255))],
                rim_col=(252, 246, 255), crack_col=(96, 62, 146), alpha_range=(255, 255),
                cols=10, rows=3, facet_contrast=0.42, seed=301,
            ))
            paste_padded(body, BODY_UV["spine_lower"], voronoi_crystal_patch(
                *BODY_UV["spine_lower"][2:],
                stops_u=[(0.0, (148, 96, 206)), (0.55, (194, 152, 234)), (1.0, (244, 232, 252))],
                rim_col=(250, 242, 255), crack_col=(94, 58, 142), alpha_range=(255, 255),
                cols=10, rows=3, facet_contrast=0.40, seed=302,
            ))
            paste_padded(body, BODY_UV["grip"], make_grip_patch(*BODY_UV["grip"][2:], skin=False))
            paste_padded(body, BODY_UV["filigree"], voronoi_crystal_patch(
                *BODY_UV["filigree"][2:],
                stops_u=[(0.0, (170, 128, 222)), (0.5, (214, 186, 242)), (1.0, (246, 236, 255))],
                rim_col=(252, 248, 255), crack_col=(104, 72, 156), alpha_range=(255, 255),
                cols=8, rows=2, facet_contrast=0.35, seed=303,
            ))
            paste_padded(body, BODY_UV["riser_core"], voronoi_crystal_patch(
                *BODY_UV["riser_core"][2:],
                stops_u=[(0.0, (158, 108, 214)), (0.40, (182, 224, 246)), (0.65, (246, 238, 186)), (1.0, (218, 166, 238))],
                rim_col=(252, 248, 255), crack_col=(96, 66, 148), alpha_range=(255, 255),
                cols=8, rows=3, facet_contrast=0.40, seed=304,
            ))
            paste_padded(body, BODY_UV["star_jewel"], make_star_jewel_patch(*BODY_UV["star_jewel"][2:], skin=False))
            paste_padded(body, BODY_UV["trim_violet"], voronoi_crystal_patch(
                *BODY_UV["trim_violet"][2:],
                stops_u=[(0.0, (132, 74, 186)), (0.5, (172, 106, 212)), (1.0, (212, 154, 228))],
                rim_col=(244, 222, 252), crack_col=(78, 42, 118), alpha_range=(255, 255),
                cols=10, rows=3, facet_contrast=0.38, seed=305,
            ))

            # Normal wings: smooth satin pearlescent lavender-white matching Image 1 (minimal crystal crackle)!
            for key, stops, s_seed in (
                ("cyan_crest",     [(0.0, (176, 132, 224)), (0.42, (222, 198, 246)), (0.85, (248, 240, 255)), (1.0, (255, 252, 255))], 401),
                ("sapphire_plume", [(0.0, (168, 124, 218)), (0.50, (218, 194, 244)), (1.0, (250, 242, 255))], 402),
                ("violet_wing",    [(0.0, (164, 118, 216)), (0.50, (214, 186, 242)), (1.0, (248, 236, 255))], 403),
                ("prism_collar",   [(0.0, (224, 158, 238)), (0.30, (156, 218, 248)), (0.58, (248, 238, 172)), (0.85, (236, 168, 236)), (1.0, (214, 188, 244))], 404),
                ("rose_plume",     [(0.0, (174, 128, 224)), (0.50, (224, 198, 246)), (1.0, (252, 240, 255))], 405),
                ("tail_crystal",   [(0.0, (168, 124, 220)), (0.50, (218, 192, 244)), (1.0, (250, 242, 255))], 406),
            ):
                paste_padded(wings, WING_UV[key], voronoi_crystal_patch(
                    *WING_UV[key][2:],
                    stops_u=stops,
                    rim_col=(255, 250, 255), crack_col=(118, 86, 168),
                    alpha_range=(250, 255),
                    cols=6, rows=3, facet_contrast=0.14, feather_streaks=True, seed=s_seed,
                ))

        Image.fromarray(body).save(TEX_DIR / f"cyrene_bow_{tag}_body.png")
        Image.fromarray(wings).save(TEX_DIR / f"cyrene_bow_{tag}_wings.png")
        print(f"Saved {tag} bow atlases (1024x1024)")

    # --- Luminous Starlight String Texture (shared, golden-white star core + glowing beam) ---
    str_tex = np.full((1024, 1024, 4), [255, 248, 232, 240], dtype=np.uint8)
    # Left half: luminous golden-white energy string beam
    yy, xx = np.mgrid[:512, :512]
    v = yy / 511.0
    col_beam = lerp_gradient(np.abs(v - 0.5) * 2.0, [
        (0.0, (255, 255, 246)),
        (0.5, (255, 242, 204)),
        (1.0, (230, 214, 255)),
    ])
    beam_patch = np.zeros((512, 512, 4), dtype=np.uint8)
    beam_patch[..., :3] = col_beam.astype(np.uint8)
    beam_patch[..., 3] = 245
    str_tex[:512, :512] = beam_patch
    paste_padded(str_tex, STRING_UV["string_star"], make_star_jewel_patch(*STRING_UV["string_star"][2:], skin=True))
    Image.fromarray(str_tex).save(TEX_DIR / "cyrene_bow_skin_string.png")
    # Normal string (crisp pearl-white)
    str_norm = np.full((1024, 1024, 4), [245, 240, 252, 255], dtype=np.uint8)
    paste_padded(str_norm, STRING_UV["string_star"], make_star_jewel_patch(*STRING_UV["string_star"][2:], skin=False))
    Image.fromarray(str_norm).save(TEX_DIR / "cyrene_bow_normal_string.png")


def build_arrow_textures() -> None:
    """1024x1024 textures for Normal Rose-Pink Arrow (Image 1) & Golden Starburst Arrow (Image 3 / View 2)."""
    # Normal arrow: sleek metallic rose-magenta shaft, diamond head, ribbed pink fletching
    norm = np.zeros((1024, 1024, 4), dtype=np.uint8)
    yy, xx = np.mgrid[:1024, :1024]
    u = xx / 1023.0
    v = yy / 1023.0
    # Left half: rose-pink shaft (top) + ribbed feather fletching (bottom)
    shaft_col = lerp_gradient(np.abs(u * 2.0 - 0.5) * 2.0, [
        (0.0, (252, 168, 204)), (0.5, (216, 102, 148)), (1.0, (162, 62, 106))
    ])
    norm[:512, :512, :3] = shaft_col[:512, :512].astype(np.uint8)
    norm[:512, :512, 3] = 255
    # Ribbed pink fletching
    rib = 0.5 + 0.5 * np.sin((xx[512:, :512] * 0.22 + yy[512:, :512] * 0.14))
    fletch = np.array([218.0, 96.0, 144.0]) * (0.78 + 0.32 * rib[..., None])
    norm[512:, :512, :3] = np.clip(fletch, 0, 255).astype(np.uint8)
    norm[512:, :512, 3] = 255
    # Right half: faceted pale-pink arrowhead
    head_col = lerp_gradient(v[:512, 512:] * 2.0, [(0.0, (255, 224, 240)), (0.5, (242, 152, 192)), (1.0, (194, 90, 138))])
    norm[:512, 512:, :3] = head_col.astype(np.uint8)
    norm[:512, 512:, 3] = 255
    norm[512:, 512:] = norm[:512, 512:]
    Image.fromarray(norm).save(TEX_DIR / "cyrene_arrow_normal.png")

    # Starburst celestial arrow: dazzling golden-white shaft + iridescent prism diamond head + star fletching
    star = np.zeros((1024, 1024, 4), dtype=np.uint8)
    # Shaft: golden-white core fading into pastel lilac-rose-cyan iridescence
    s_col = lerp_gradient(v[:512, :512] * 2.0, [
        (0.0, (255, 252, 224)), (0.38, (255, 232, 168)), (0.72, (238, 212, 255)), (1.0, (255, 236, 194))
    ])
    star[:512, :512, :3] = s_col.astype(np.uint8)
    star[:512, :512, 3] = 255
    # Head & star fins: blazing champagne-gold to diamond-white crystal
    star_head = voronoi_crystal_patch(
        512, 512,
        stops_u=[(0.0, (255, 255, 242)), (0.45, (255, 236, 174)), (0.85, (255, 206, 162)), (1.0, (236, 214, 255))],
        rim_col=(255, 255, 252), crack_col=(188, 146, 106), alpha_range=(255, 255),
        cols=8, rows=8, facet_contrast=0.75, seed=501,
    )
    star[:512, 512:] = star_head
    star[512:, 512:] = make_star_jewel_patch(512, 512, skin=True)
    star[512:, :512] = star[512:, 512:]
    Image.fromarray(star).save(TEX_DIR / "cyrene_arrow_star.png")
    print("Saved arrow textures (1024x1024)")


def build_vfx_sprites() -> None:
    """Bilinear optical glow orb & 4-point starlight flare sprites (128x128 RGBA) for GUI slot & 3D VFX."""
    N = 128
    yy, xx = np.mgrid[:N, :N]
    dx = (xx + 0.5) / N * 2.0 - 1.0
    dy = (yy + 0.5) / N * 2.0 - 1.0
    r = np.hypot(dx, dy)

    # 1. Smooth radial glow orb
    orb_a = np.clip(np.exp(-r * r * 4.2) * (1.0 - np.clip((r - 0.72) / 0.28, 0.0, 1.0)), 0.0, 1.0)
    orb = np.zeros((N, N, 4), dtype=np.uint8)
    orb[..., :3] = 255
    orb[..., 3] = (orb_a * 255.0).astype(np.uint8)
    Image.fromarray(orb).save(TEX_DIR / "cyrene_glow_orb.png")

    # 2. Razor-crisp 4-point celestial starburst flare
    core = np.exp(-r * r * 18.0)
    ray_x = np.exp(-np.abs(dy) * 16.0) * np.exp(-np.abs(dx) * 2.6)
    ray_y = np.exp(-np.abs(dx) * 16.0) * np.exp(-np.abs(dy) * 2.6)
    diag = 0.28 * np.exp(-np.abs(dx - dy) * 14.0) * np.exp(-r * 3.8) + 0.28 * np.exp(-np.abs(dx + dy) * 14.0) * np.exp(-r * 3.8)
    fade = 1.0 - np.clip((r - 0.78) / 0.22, 0.0, 1.0)
    star_a = np.clip((core + 0.92 * ray_x + 0.92 * ray_y + diag) * fade, 0.0, 1.0)
    star = np.zeros((N, N, 4), dtype=np.uint8)
    star[..., :3] = 255
    star[..., 3] = (star_a * 255.0).astype(np.uint8)
    Image.fromarray(star).save(TEX_DIR / "cyrene_star_flare.png")
    print("Saved optical VFX sprites (128x128)")


if __name__ == "__main__":
    build_bow_atlases()
    build_arrow_textures()
    build_vfx_sprites()
