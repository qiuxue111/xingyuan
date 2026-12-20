"""Generate ultra-clean, smooth silky satin-plane RGBA textures for Cyrene's Bow (昔涟之弓)
with ZERO Voronoi crystal cracks — matching the sleek anime satin-pearl look of HSR Ref Images 1-4:
  - cyrene_bow_skin_body.png & cyrene_bow_skin_wings.png (1024x1024 smooth pearl-lavender / sky-cyan planes)
  - cyrene_bow_normal_body.png & cyrene_bow_normal_wings.png (1024x1024 smooth satin lavender-white planes)
  - cyrene_bow_skin_prism.png (512x8192 16-frame smooth liquid-silk flowing rainbow animation + .mcmeta)
  - cyrene_bow_normal_prism.png (512x512 smooth pastel rainbow collar)
"""
from __future__ import annotations

import json
import math
import shutil
from pathlib import Path

import numpy as np
from PIL import Image

from sculpt_bow import BODY_UV, PRISM_UV, STRING_UV, WING_UV, TEX_DIR
from make_textures import lerp_gradient, paste_padded, make_star_jewel_patch

MOD_ITEM_TEX = Path(__file__).resolve().parents[3] / "mods" / "neoforge-1.21.1" / "cyrene_bow" / "src" / "main" / "resources" / "assets" / "cyrene_bow" / "textures" / "item"


def smooth_satin_patch(
    w: int, h: int,
    stops_u: list[tuple[float, tuple[float, float, float]]],
    rim_col: tuple[float, float, float],
    shadow_col: tuple[float, float, float],
    alpha_range: tuple[float, float],
    tip_bright: float = 0.28,
    rim_strength: float = 0.42,
    silk_sheen: float = 0.16,
) -> np.ndarray:
    """Buttery-smooth planar anime satin/pearl gradient patch with ZERO Voronoi cracks or shard noise."""
    yy, xx = np.mgrid[:h, :w]
    u = (xx + 0.5) / w  # root -> tip [0..1]
    v = (yy + 0.5) / h  # across width [0..1]

    # 1. Pure smooth longitudinal color gradient
    col = lerp_gradient(u, stops_u)

    # 2. Gentle smooth cross-width anime satin curvature (subtle depth, completely smooth plane!)
    # Slight soft shadow along inner root edge, luminous satin sheen through upper-mid plane
    center_band = np.exp(-((v - 0.36) / 0.28) ** 2) * silk_sheen
    soft_shade = np.exp(-((v - 0.86) / 0.20) ** 2) * 0.14
    col = col + (np.array(rim_col) - col) * center_band[..., None]
    col = col + (np.array(shadow_col) - col) * soft_shade[..., None]

    # 3. Clean crisp anime outer-edge pearl highlight (defines each wing & limb cleanly without cracks!)
    edge_top = np.exp(-((v - 0.04) / 0.065) ** 2)
    edge_bot = np.exp(-((v - 0.96) / 0.065) ** 2) * 0.65
    edge_hi = np.clip(edge_top + edge_bot, 0.0, 1.0) * rim_strength
    col = col + (np.array(rim_col) - col) * edge_hi[..., None]

    # 4. Graceful luminous tip fade toward pearlescent white
    tip = np.clip((u - 0.62) / 0.38, 0.0, 1.0) ** 1.45
    col = col + (np.array([252.0, 250.0, 255.0]) - col) * (tip * tip_bright)[..., None]

    a_lo, a_hi = alpha_range
    alpha = a_lo + (a_hi - a_lo) * np.clip(0.35 + 0.45 * edge_hi + 0.35 * tip, 0.0, 1.0)

    out = np.zeros((h, w, 4), dtype=np.uint8)
    out[..., :3] = np.clip(col, 0.0, 255.0).astype(np.uint8)
    out[..., 3] = np.clip(alpha, 0.0, 255.0).astype(np.uint8)
    return out


def make_smooth_grip(w: int, h: int, skin: bool) -> np.ndarray:
    """Sleek smooth satin lilac-amethyst curved grip with a single clean pearl centerpiece highlight."""
    yy, xx = np.mgrid[:h, :w]
    u = xx / max(w - 1, 1)
    v = yy / max(h - 1, 1)

    if skin:
        stops = [(0.0, (206, 166, 255)), (0.5, (176, 128, 248)), (1.0, (228, 184, 255))]
        hi = np.array([255.0, 246.0, 255.0])
    else:
        stops = [(0.0, (178, 134, 232)), (0.5, (152, 102, 214)), (1.0, (194, 152, 242))]
        hi = np.array([242.0, 228.0, 255.0])

    col = lerp_gradient(u, stops)
    # Single silky specular band along grip center
    sheen = np.exp(-((v - 0.45) / 0.18) ** 2) * 0.42
    col = col + (hi - col) * sheen[..., None]
    out = np.zeros((h, w, 4), dtype=np.uint8)
    out[..., :3] = np.clip(col, 0, 255).astype(np.uint8)
    out[..., 3] = 255
    return out


def build_smooth_bow_atlases() -> None:
    for skin in (False, True):
        tag = "skin" if skin else "normal"
        body = np.full((1024, 1024, 4), [196, 168, 248, 255], dtype=np.uint8)
        wings = np.full((1024, 1024, 4), [228, 214, 255, 240 if skin else 255], dtype=np.uint8)

        if skin:
            # --- SKIN BODY: Smooth luminous pearl-lavender & periwinkle satin planes ---
            paste_padded(body, BODY_UV["spine_upper"], smooth_satin_patch(
                *BODY_UV["spine_upper"][2:],
                stops_u=[(0.0, (192, 152, 255)), (0.45, (186, 194, 255)), (0.78, (158, 230, 255)), (1.0, (238, 252, 255))],
                rim_col=(252, 254, 255), shadow_col=(142, 118, 224), alpha_range=(255, 255),
                tip_bright=0.34, rim_strength=0.45,
            ))
            paste_padded(body, BODY_UV["spine_lower"], smooth_satin_patch(
                *BODY_UV["spine_lower"][2:],
                stops_u=[(0.0, (196, 148, 252)), (0.50, (224, 186, 255)), (0.85, (242, 226, 255)), (1.0, (254, 248, 255))],
                rim_col=(255, 250, 255), shadow_col=(148, 108, 216), alpha_range=(255, 255),
                tip_bright=0.30, rim_strength=0.42,
            ))
            paste_padded(body, BODY_UV["grip"], make_smooth_grip(*BODY_UV["grip"][2:], skin=True))
            paste_padded(body, BODY_UV["filigree"], smooth_satin_patch(
                *BODY_UV["filigree"][2:],
                stops_u=[(0.0, (204, 188, 255)), (0.5, (184, 234, 255)), (1.0, (248, 252, 255))],
                rim_col=(255, 255, 255), shadow_col=(154, 146, 232), alpha_range=(255, 255),
                tip_bright=0.35, rim_strength=0.45,
            ))
            paste_padded(body, BODY_UV["riser_core"], smooth_satin_patch(
                *BODY_UV["riser_core"][2:],
                stops_u=[(0.0, (206, 164, 255)), (0.38, (182, 236, 255)), (0.68, (255, 244, 212)), (1.0, (236, 198, 255))],
                rim_col=(255, 254, 255), shadow_col=(156, 134, 224), alpha_range=(255, 255),
                tip_bright=0.25, rim_strength=0.40,
            ))
            paste_padded(body, BODY_UV["star_jewel"], make_star_jewel_patch(*BODY_UV["star_jewel"][2:], skin=True))
            paste_padded(body, BODY_UV["trim_violet"], smooth_satin_patch(
                *BODY_UV["trim_violet"][2:],
                stops_u=[(0.0, (184, 122, 244)), (0.5, (226, 160, 252)), (1.0, (254, 204, 244))],
                rim_col=(255, 238, 255), shadow_col=(136, 86, 198), alpha_range=(255, 255),
                tip_bright=0.26, rim_strength=0.38,
            ))

            # --- SKIN WINGS: Ultra-clean silky translucent pastel lavender / sky-cyan anime wing planes! ---
            paste_padded(wings, WING_UV["cyan_crest"], smooth_satin_patch(
                *WING_UV["cyan_crest"][2:],
                stops_u=[(0.0, (176, 168, 255)), (0.35, (132, 212, 255)), (0.72, (124, 244, 255)), (1.0, (242, 255, 255))],
                rim_col=(252, 255, 255), shadow_col=(112, 148, 236), alpha_range=(224, 252),
                tip_bright=0.36, rim_strength=0.48,
            ))
            paste_padded(wings, WING_UV["sapphire_plume"], smooth_satin_patch(
                *WING_UV["sapphire_plume"][2:],
                stops_u=[(0.0, (174, 158, 255)), (0.45, (146, 204, 255)), (0.82, (186, 238, 255)), (1.0, (244, 254, 255))],
                rim_col=(250, 254, 255), shadow_col=(118, 134, 230), alpha_range=(220, 250),
                tip_bright=0.34, rim_strength=0.46,
            ))
            paste_padded(wings, WING_UV["violet_wing"], smooth_satin_patch(
                *WING_UV["violet_wing"][2:],
                stops_u=[(0.0, (194, 152, 252)), (0.45, (226, 196, 255)), (0.82, (244, 232, 255)), (1.0, (255, 252, 255))],
                rim_col=(255, 252, 255), shadow_col=(150, 118, 224), alpha_range=(226, 252),
                tip_bright=0.32, rim_strength=0.45,
            ))
            paste_padded(wings, WING_UV["prism_collar"], smooth_satin_patch(
                *WING_UV["prism_collar"][2:],
                stops_u=[(0.0, (246, 186, 252)), (0.30, (176, 236, 255)), (0.60, (255, 246, 200)), (1.0, (226, 238, 255))],
                rim_col=(255, 255, 254), shadow_col=(168, 158, 228), alpha_range=(232, 255),
                tip_bright=0.28, rim_strength=0.42,
            ))
            paste_padded(wings, WING_UV["rose_plume"], smooth_satin_patch(
                *WING_UV["rose_plume"][2:],
                stops_u=[(0.0, (210, 162, 254)), (0.48, (242, 202, 255)), (0.85, (252, 232, 255)), (1.0, (255, 252, 255))],
                rim_col=(255, 252, 255), shadow_col=(164, 122, 222), alpha_range=(224, 252),
                tip_bright=0.30, rim_strength=0.44,
            ))
            paste_padded(wings, WING_UV["tail_crystal"], smooth_satin_patch(
                *WING_UV["tail_crystal"][2:],
                stops_u=[(0.0, (204, 162, 254)), (0.48, (232, 204, 255)), (0.82, (246, 238, 255)), (1.0, (255, 254, 255))],
                rim_col=(255, 254, 255), shadow_col=(158, 126, 224), alpha_range=(226, 252),
                tip_bright=0.32, rim_strength=0.44,
            ))
        else:
            # --- NORMAL BASE FORM (Ref Image 1: Pure smooth pearlescent satin lavender-white!) ---
            paste_padded(body, BODY_UV["spine_upper"], smooth_satin_patch(
                *BODY_UV["spine_upper"][2:],
                stops_u=[(0.0, (176, 132, 232)), (0.50, (206, 174, 244)), (0.85, (238, 224, 252)), (1.0, (252, 248, 255))],
                rim_col=(255, 252, 255), shadow_col=(132, 96, 188), alpha_range=(255, 255),
                tip_bright=0.25, rim_strength=0.38,
            ))
            paste_padded(body, BODY_UV["spine_lower"], smooth_satin_patch(
                *BODY_UV["spine_lower"][2:],
                stops_u=[(0.0, (176, 132, 232)), (0.55, (214, 182, 246)), (1.0, (248, 240, 255))],
                rim_col=(254, 250, 255), shadow_col=(130, 94, 184), alpha_range=(255, 255),
                tip_bright=0.24, rim_strength=0.36,
            ))
            paste_padded(body, BODY_UV["grip"], make_smooth_grip(*BODY_UV["grip"][2:], skin=False))
            paste_padded(body, BODY_UV["filigree"], smooth_satin_patch(
                *BODY_UV["filigree"][2:],
                stops_u=[(0.0, (194, 158, 238)), (0.5, (228, 206, 248)), (1.0, (252, 246, 255))],
                rim_col=(255, 252, 255), shadow_col=(142, 112, 198), alpha_range=(255, 255),
                tip_bright=0.25, rim_strength=0.36,
            ))
            paste_padded(body, BODY_UV["riser_core"], smooth_satin_patch(
                *BODY_UV["riser_core"][2:],
                stops_u=[(0.0, (186, 142, 234)), (0.40, (198, 234, 252)), (0.68, (252, 244, 202)), (1.0, (232, 190, 248))],
                rim_col=(255, 254, 255), shadow_col=(138, 108, 192), alpha_range=(255, 255),
                tip_bright=0.22, rim_strength=0.35,
            ))
            paste_padded(body, BODY_UV["star_jewel"], make_star_jewel_patch(*BODY_UV["star_jewel"][2:], skin=False))
            paste_padded(body, BODY_UV["trim_violet"], smooth_satin_patch(
                *BODY_UV["trim_violet"][2:],
                stops_u=[(0.0, (162, 106, 216)), (0.5, (198, 140, 234)), (1.0, (232, 184, 246))],
                rim_col=(250, 236, 255), shadow_col=(116, 72, 168), alpha_range=(255, 255),
                tip_bright=0.20, rim_strength=0.34,
            ))

            for key, stops in (
                ("cyan_crest",     [(0.0, (196, 158, 238)), (0.42, (232, 214, 250)), (0.85, (250, 246, 255)), (1.0, (255, 254, 255))]),
                ("sapphire_plume", [(0.0, (190, 152, 234)), (0.50, (228, 208, 248)), (1.0, (252, 248, 255))]),
                ("violet_wing",    [(0.0, (188, 148, 232)), (0.50, (226, 204, 248)), (1.0, (252, 244, 255))]),
                ("prism_collar",   [(0.0, (236, 178, 246)), (0.30, (172, 228, 252)), (0.58, (254, 244, 188)), (0.85, (244, 186, 246)), (1.0, (226, 206, 250))]),
                ("rose_plume",     [(0.0, (196, 156, 238)), (0.50, (234, 212, 250)), (1.0, (254, 246, 255))]),
                ("tail_crystal",   [(0.0, (192, 154, 236)), (0.50, (230, 208, 248)), (1.0, (252, 248, 255))]),
            ):
                paste_padded(wings, WING_UV[key], smooth_satin_patch(
                    *WING_UV[key][2:],
                    stops_u=stops,
                    rim_col=(255, 252, 255), shadow_col=(146, 114, 196), alpha_range=(252, 255),
                    tip_bright=0.22, rim_strength=0.38,
                ))

        for fname, arr in ((f"cyrene_bow_{tag}_body.png", body), (f"cyrene_bow_{tag}_wings.png", wings)):
            Image.fromarray(arr).save(TEX_DIR / fname)
            shutil.copy2(TEX_DIR / fname, MOD_ITEM_TEX / fname)
            print(f"Saved smooth satin {fname}")


def build_smooth_prism_textures() -> None:
    """Smooth silky liquid-rainbow 16-frame animation for Skin prism + smooth static Normal prism (ZERO crystal cracks!)."""
    FRAMES = 16
    S = 512
    rects_512 = {k: (x // 2, y // 2, w // 2, h // 2) for k, (x, y, w, h) in PRISM_UV.items()}

    # 1. Static smooth normal prism
    norm_atlas = np.full((S, S, 4), [216, 192, 246, 255], dtype=np.uint8)
    paste_padded(norm_atlas, rects_512["cyan_crest"], smooth_satin_patch(
        *rects_512["cyan_crest"][2:],
        stops_u=[(0.0, (196, 158, 238)), (0.45, (234, 216, 252)), (1.0, (255, 252, 255))],
        rim_col=(255, 253, 255), shadow_col=(148, 118, 198), alpha_range=(252, 255),
    ), pad=4)
    paste_padded(norm_atlas, rects_512["prism_collar"], smooth_satin_patch(
        *rects_512["prism_collar"][2:],
        stops_u=[(0.0, (236, 178, 246)), (0.30, (172, 228, 252)), (0.58, (254, 244, 188)), (0.85, (244, 186, 246)), (1.0, (226, 206, 250))],
        rim_col=(255, 254, 255), shadow_col=(154, 128, 206), alpha_range=(252, 255),
    ), pad=4)
    paste_padded(norm_atlas, rects_512["filigree"], smooth_satin_patch(
        *rects_512["filigree"][2:],
        stops_u=[(0.0, (194, 158, 238)), (0.5, (228, 208, 248)), (1.0, (252, 248, 255))],
        rim_col=(255, 252, 255), shadow_col=(144, 114, 198), alpha_range=(255, 255),
    ), pad=4)
    paste_padded(norm_atlas, rects_512["star_jewel"], make_star_jewel_patch(*rects_512["star_jewel"][2:], skin=False), pad=4)
    Image.fromarray(norm_atlas).save(TEX_DIR / "cyrene_bow_normal_prism.png")
    shutil.copy2(TEX_DIR / "cyrene_bow_normal_prism.png", MOD_ITEM_TEX / "cyrene_bow_normal_prism.png")

    # 2. Smooth 16-frame liquid-silk flowing rainbow prism strip (NO Voronoi cracks!)
    rainbow_loop = [
        (0.00, (112, 244, 255)),  # silky ice cyan
        (0.18, (132, 184, 255)),  # sapphire sky
        (0.36, (212, 146, 255)),  # pastel orchid
        (0.54, (255, 172, 240)),  # sakura silk
        (0.72, (255, 238, 162)),  # champagne pearl
        (0.88, (158, 254, 232)),  # aurora mint
        (1.00, (112, 244, 255)),  # seamless wrap
    ]

    strip = np.zeros((S * FRAMES, S, 4), dtype=np.uint8)
    star_base = make_star_jewel_patch(*rects_512["star_jewel"][2:], skin=True).astype(np.float32)

    for fi in range(FRAMES):
        phase = fi / float(FRAMES)
        frame = np.full((S, S, 4), [168, 224, 255, 240], dtype=np.uint8)

        for key, bias, a_lo, a_hi in (
            ("cyan_crest",   0.00, 224, 254),
            ("prism_collar", 0.32, 232, 255),
            ("filigree",     0.62, 248, 255),
        ):
            _, _, rw, rh = rects_512[key]
            yy, xx = np.mgrid[:rh, :rw]
            uu = (xx + 0.5) / rw
            vv = (yy + 0.5) / rh

            # Silky undulating liquid-silk rainbow wave (pure smooth plane!)
            silk_wave = 0.05 * np.sin((vv * 2.0 + uu * 1.5 - phase) * math.tau)
            t_flow = np.mod(uu * 1.25 + vv * 0.28 + silk_wave - phase + bias, 1.0)
            col = lerp_gradient(t_flow, rainbow_loop)

            # Travelling silky pearl sheen + crisp smooth outer edge rim!
            glint = np.power(0.5 + 0.5 * np.cos((uu * 1.3 - phase + bias) * math.tau), 5.0)
            edge_hi = np.clip(np.exp(-((vv - 0.04) / 0.07) ** 2) + 0.7 * np.exp(-((vv - 0.96) / 0.07) ** 2), 0.0, 1.0)
            col = col + (np.array([255.0, 254.0, 255.0]) - col) * np.clip(glint * 0.42 + edge_hi * 0.48, 0.0, 0.82)[..., None]

            if key == "cyan_crest":
                cyan_anchor = np.array([128.0, 234, 255.0])
                col = col * 0.72 + cyan_anchor * 0.28

            alpha = a_lo + (a_hi - a_lo) * np.clip(0.40 + 0.45 * edge_hi + 0.30 * glint, 0.0, 1.0)
            patch = np.zeros((rh, rw, 4), dtype=np.uint8)
            patch[..., :3] = np.clip(col, 0, 255).astype(np.uint8)
            patch[..., 3] = np.clip(alpha, 0, 255).astype(np.uint8)
            paste_padded(frame, rects_512[key], patch, pad=4)

        star_tint = lerp_gradient(np.array([phase]), rainbow_loop)[0]
        sb = star_base.copy()
        sb[..., :3] = np.clip(sb[..., :3] * 0.76 + star_tint * 0.30, 0, 255)
        paste_padded(frame, rects_512["star_jewel"], sb.astype(np.uint8), pad=4)

        strip[fi * S:(fi + 1) * S, :, :] = frame

    Image.fromarray(strip).save(TEX_DIR / "cyrene_bow_skin_prism.png")
    shutil.copy2(TEX_DIR / "cyrene_bow_skin_prism.png", MOD_ITEM_TEX / "cyrene_bow_skin_prism.png")
    mcmeta = {"animation": {"interpolate": True, "frametime": 2}}
    mc_txt = json.dumps(mcmeta, indent=2) + "\n"
    (TEX_DIR / "cyrene_bow_skin_prism.png.mcmeta").write_text(mc_txt, encoding="utf-8")
    (MOD_ITEM_TEX / "cyrene_bow_skin_prism.png.mcmeta").write_text(mc_txt, encoding="utf-8")
    print("Saved smooth liquid-silk 16-frame cyrene_bow_skin_prism.png + .mcmeta!")


if __name__ == "__main__":
    build_smooth_bow_atlases()
    build_smooth_prism_textures()
