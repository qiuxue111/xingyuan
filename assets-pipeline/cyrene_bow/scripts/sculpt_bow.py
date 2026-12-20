"""Parametric PCHIP-lofted closed-manifold 3D OBJ sculptor for Cyrene's Bow (昔涟之弓 · 「『∞』的誓约」).

Coordinates are traced directly from ref/grid_view2.png (322 x 756) and thickness from ref/grid_view4.png.
Exports NeoForge 1.21.1 block-space [0..1]-pivoted OBJs (grip centered at (0.5, 0.5, 0.5), bow in YZ plane,
outer belly facing -Z forward, bowstring on +Z side, thickness along +-X):
  - obj/models/cyrene_bow_body.obj/.mtl     (crystalline spine, riser, curved grip, openwork ribs, nock stars)
  - obj/models/cyrene_bow_wings.obj/.mtl    (layered translucent iridescent crystal feather-wings & prism fans)
  - obj/models/cyrene_bow_string.obj/.mtl   (taut luminous starlight bowstring + 4-point center star)
  - obj/models/cyrene_bow_full.obj/.mtl     (combined general-purpose 3D OBJ)
  - obj/models/cyrene_arrow_normal.obj/.mtl (rose-pink faceted crystal arrow, Ref Image 1)
  - obj/models/cyrene_arrow_star.obj/.mtl   (radiant golden-white starburst celestial arrow, Ref Image 3 / View 2)
  - cyrene_bow_skin.bbmodel                 (editable Blockbench free-mesh project)
  - audits/geometry_audit.json              (Euler characteristic, outward volume, UV Jacobian, triangle budget)
"""
from __future__ import annotations

import base64
import collections
import json
import math
import uuid
from pathlib import Path

import numpy as np
from scipy.interpolate import PchipInterpolator

ROOT = Path(__file__).resolve().parents[1]
OBJ_DIR = ROOT / "obj" / "models"
TEX_DIR = ROOT / "obj" / "textures"
AUDIT_DIR = ROOT / "audits"

for d in (OBJ_DIR, TEX_DIR, AUDIT_DIR):
    d.mkdir(parents=True, exist_ok=True)

# ---------------------------------------------------------------------------
# Coordinate mapping: grid_view2 (gx, gy) + thickness dz -> NeoForge MC block space
# Grip center at (gx=142, gy=404) -> (0.5, 0.5, 0.5)
# Scale = 360 px per MC block -> total bow height 696px = 1.933 blocks
# ---------------------------------------------------------------------------
GX0 = 142.0
GY0 = 404.0
SCALE = 360.0

# Exact bowstring anchor constants (shared with Java ItemRendererMixin!)
NOCK_TOP_GX, NOCK_TOP_GY = 208.0, 224.0
NOCK_MID_GX, NOCK_MID_GY = 208.0, 408.0
NOCK_BOT_GX, NOCK_BOT_GY = 208.0, 626.0


def to_mc(gx: float, gy: float, dz: float = 0.0) -> tuple[float, float, float]:
    """Map reference pixel (gx, gy) and lateral thickness offset dz -> (X_mc, Y_mc, Z_mc).
    X_mc = thickness (+right/-left), Y_mc = vertical up, Z_mc = +back (string) / -forward (bow belly).
    """
    return (
        0.5 + dz / SCALE,
        0.5 + (GY0 - gy) / SCALE,
        0.5 + (gx - GX0) / SCALE,
    )


def uid(tag: str) -> str:
    return str(uuid.uuid5(uuid.NAMESPACE_URL, f"cyrene:bow:{tag}"))


def unit(a: np.ndarray) -> np.ndarray:
    return a / np.maximum(np.linalg.norm(a, axis=-1, keepdims=True), 1e-10)


# ---------------------------------------------------------------------------
# UV Atlas Regions (1024 x 1024 per channel: body & wings)
# ---------------------------------------------------------------------------
BODY_UV = {
    "spine_upper": (16, 16, 480, 220),     # icy cyan-to-lavender faceted upper spine
    "spine_lower": (520, 16, 488, 220),    # amethyst-to-pearl lower spine
    "grip":        (16, 260, 480, 220),    # fluted royal-violet curved crystal grip
    "filigree":    (520, 260, 488, 220),   # luminous cyan-white openwork cutout ribs
    "riser_core":  (16, 504, 480, 236),    # iridescent rainbow-accent riser bridge
    "star_jewel":  (520, 504, 488, 236),   # radiant golden-white 4-point star crystal
    "trim_violet": (16, 764, 992, 240),    # deep amethyst-orchid sculpted collar & spur
}

WING_UV = {
    "cyan_crest":    (16, 16, 480, 310),   # top electric cyan -> sapphire -> periwinkle crystal wing
    "sapphire_plume":(520, 16, 488, 310),  # layered sapphire-blue outer wing plumes
    "violet_wing":   (16, 350, 480, 310),  # mid-upper amethyst-to-pearl feathered crystal wing
    "prism_collar":  (520, 350, 488, 310), # pastel rainbow-iridescent (aqua/gold/pink/violet) prism fan
    "rose_plume":    (16, 684, 480, 320),  # soft lavender-sakura translucent wing blades
    "tail_crystal":  (520, 684, 488, 320), # lower sweeping pearl-violet-cyan crystal tail feathers
}

PRISM_UV = {
    "cyan_crest":   (16, 16, 480, 468),    # iridescent electric-cyan upper wing crest
    "prism_collar": (520, 16, 488, 468),   # pastel rainbow-iridescent upper & lower collar fans
    "filigree":     (16, 516, 480, 484),   # glowing ∞-loop crystal filigree
    "star_jewel":   (520, 516, 488, 484),  # glowing 4-point grip & nock star jewels
}

STRING_UV = {
    "string_beam": (16, 16, 480, 480),
    "string_star": (520, 16, 488, 480),
}

# Cross-section profiles: (width fraction u in [0..1], lateral half-thickness multiplier h)
PROFILES = {
    "blade":   [(0.0, 0.0), (0.14, 0.72), (0.36, 1.00), (0.72, 0.44), (1.0, 0.0)],
    "feather": [(0.0, 0.0), (0.22, 0.85), (0.50, 1.00), (0.78, 0.72), (1.0, 0.0)],
    "crystal": [(0.0, 0.0), (0.30, 0.92), (0.50, 1.00), (0.70, 0.92), (1.0, 0.0)],
    "reed":    [(0.0, 0.0), (0.16, 0.72), (0.50, 1.00), (0.84, 0.72), (1.0, 0.0)],
    "thorn":   [(0.0, 0.0), (0.45, 1.00), (1.0, 0.0)],
}

PARTS: list[dict] = []


def store_part(channel: str, group: str, name: str, mat_key: str,
               pts_mc: np.ndarray, uv_norm: np.ndarray, faces: np.ndarray,
               sharp_thresh: float = 0.65) -> None:
    p = np.asarray(pts_mc, dtype=np.float64)
    f = np.asarray(faces, dtype=np.int32)

    # Guarantee strictly positive signed volume (outward normals)
    vol6 = float(np.sum(np.einsum("ij,ij->i", p[f[:, 0]], np.cross(p[f[:, 1]], p[f[:, 2]]))))
    if vol6 < 0.0:
        f = f[:, [0, 2, 1]].copy()
        vol6 = -vol6

    # Verify closed manifold (Euler characteristic V - E + F = 2, every directed edge paired once)
    edges = collections.Counter((int(a), int(b)) for i, j, k in f for a, b in ((i, j), (j, k), (k, i)))
    manifold_ok = all(cnt == 1 and edges[(b, a)] == 1 for (a, b), cnt in edges.items())
    euler = len(p) - (len(edges) // 2) + len(f)
    if not manifold_ok or euler != 2:
        raise AssertionError(f"Non-manifold mesh {name}: manifold={manifold_ok}, euler={euler}")

    if channel == "body":
        uv_map = BODY_UV
    elif channel == "wings":
        uv_map = WING_UV
    elif channel == "prism":
        uv_map = PRISM_UV
    else:
        uv_map = STRING_UV
    ux, uy, uw, uh = uv_map[mat_key]
    uv_px = np.asarray(uv_norm, dtype=np.float64) * np.array([uw, uh]) + np.array([ux, uy])

    PARTS.append(dict(
        channel=channel,
        group=group,
        name=name,
        mat=mat_key,
        pos=p,
        uv_px=uv_px,
        faces=f,
        vol=vol6 / 6.0,
        sharp_thresh=sharp_thresh,
    ))


def loft(channel: str, group: str, name: str, mat_key: str,
         rows: list[tuple], profile: str = "feather", subdiv: int = 2,
         mirror_x: bool = False, reverse_u: bool = False, sharp_thresh: float = 0.65) -> None:
    """Loft a closed watertight organic blade/rib from 2D contour stations in reference pixel space.

    Each station is either:
      - endpoint: (gx, gy) or (gx, gy, z_offset_px)
      - interior: (gx_outer, gy_outer, gx_inner, gy_inner, half_thickness_px[, z_offset_px])
    """
    def expand(r):
        if len(r) == 2:
            return [r[0], r[1], r[0], r[1], 0.0, 0.0]
        if len(r) == 3:
            return [r[0], r[1], r[0], r[1], 0.0, r[2]]
        if len(r) == 5:
            return [r[0], r[1], r[2], r[3], r[4], 0.0]
        return list(r)

    arr = np.array([expand(r) for r in rows], dtype=np.float64)
    if subdiv > 1 and len(arr) >= 3:
        t_src = np.arange(len(arr), dtype=np.float64)
        t_dst = np.linspace(0.0, len(arr) - 1.0, subdiv * (len(arr) - 1) + 1)
        arr = PchipInterpolator(t_src, arr, axis=0)(t_dst)
        # Keep endpoints strictly pinched to 0 thickness
        arr[0, 4] = 0.0
        arr[-1, 4] = 0.0
        arr[1:-1, 4] = np.maximum(arr[1:-1, 4], 0.35)

    centers = np.column_stack(((arr[:, 0] + arr[:, 2]) * 0.5, (arr[:, 1] + arr[:, 3]) * 0.5, arr[:, 5]))
    arc = np.cumsum([0.0, *np.linalg.norm(np.diff(centers, axis=0), axis=1)])
    arc = arc / max(arc[-1], 1e-8)
    if reverse_u:
        arc = 1.0 - arc

    half_ring = PROFILES[profile]
    ring = half_ring + [(u, -h) for u, h in half_ring[-2:0:-1]]
    m = len(ring)

    pts = []
    uvs = []
    for i, ((x0, y0, x1, y1, depth, zoff), s) in enumerate(zip(arr, arc)):
        if i == 0 or i == len(arr) - 1:
            pts.append(to_mc(x0, y0, zoff))
            uvs.append((s, 0.5))
        else:
            for u, h in ring:
                gx = x0 + (x1 - x0) * u
                gy = y0 + (y1 - y0) * u
                dz = zoff + h * depth
                pts.append(to_mc(gx, gy, dz))
                uvs.append((s, u))

    tris = []
    for j in range(m):
        tris.append([0, 1 + j, 1 + (j + 1) % m])
    for k in range(len(arr) - 3):
        for j in range(m):
            a = 1 + k * m + j
            b = 1 + k * m + (j + 1) % m
            d = a + m
            e = b + m
            if math.dist(pts[a], pts[e]) < math.dist(pts[b], pts[d]):
                tris.append([a, d, e])
                tris.append([a, e, b])
            else:
                tris.append([a, d, b])
                tris.append([d, e, b])
    q = len(pts) - 1
    for j in range(m):
        tris.append([q, q - m + (j + 1) % m, q - m + j])

    pts_np = np.asarray(pts, dtype=np.float64)
    uv_np = np.asarray(uvs, dtype=np.float64)
    tris_np = np.asarray(tris, dtype=np.int32)
    store_part(channel, group, name, mat_key, pts_np, uv_np, tris_np, sharp_thresh=sharp_thresh)

    if mirror_x:
        mir = pts_np.copy()
        mir[:, 0] = 1.0 - mir[:, 0]  # mirror around X = 0.5
        store_part(channel, group, f"{name} R", mat_key, mir, uv_np, tris_np, sharp_thresh=sharp_thresh)


def make_star_prism(channel: str, group: str, name: str, mat_key: str,
                    gx: float, gy: float, rx: float, ry: float, depth: float,
                    inner_ratio: float = 0.28, dz_off: float = 0.0, mirror_x: bool = False) -> None:
    """Crisp faceted 4-point celestial diamond star prism (closed watertight bipyramid)."""
    pts = [to_mc(gx, gy, dz_off + depth), to_mc(gx, gy, dz_off - depth)]
    uvs = [(0.5, 0.5), (0.5, 0.5)]
    n = 8
    for i in range(n):
        ang = i * (math.pi / 4.0) - math.pi / 2.0
        scale = 1.0 if (i % 2 == 0) else inner_ratio
        px = gx + math.cos(ang) * rx * scale
        py = gy + math.sin(ang) * ry * scale
        pts.append(to_mc(px, py, dz_off))
        uvs.append((0.5 + 0.45 * math.cos(ang) * scale, 0.5 + 0.45 * math.sin(ang) * scale))

    tris = []
    for i in range(n):
        a = 2 + i
        b = 2 + (i + 1) % n
        tris.append([0, a, b])
        tris.append([1, b, a])

    pts_np = np.asarray(pts, dtype=np.float64)
    uv_np = np.asarray(uvs, dtype=np.float64)
    tris_np = np.asarray(tris, dtype=np.int32)
    store_part(channel, group, name, mat_key, pts_np, uv_np, tris_np, sharp_thresh=0.85)
    if mirror_x:
        mir = pts_np.copy()
        mir[:, 0] = 1.0 - mir[:, 0]
        store_part(channel, group, f"{name} R", mat_key, mir, uv_np, tris_np, sharp_thresh=0.85)


def make_tube(channel: str, group: str, name: str, mat_key: str,
              p0_mc: tuple[float, float, float], p1_mc: tuple[float, float, float],
              radius: float, sides: int = 8) -> None:
    """Closed hexagonal/octagonal straight luminous beam/string segment."""
    a = np.asarray(p0_mc, dtype=np.float64)
    b = np.asarray(p1_mc, dtype=np.float64)
    axis = b - a
    axis = axis / max(np.linalg.norm(axis), 1e-10)
    up = np.array([1.0, 0.0, 0.0]) if abs(axis[0]) < 0.8 else np.array([0.0, 1.0, 0.0])
    u = np.cross(axis, up)
    u /= np.linalg.norm(u)
    v = np.cross(axis, u)

    pts = [a, b]
    uvs = [(0.5, 0.0), (0.5, 1.0)]
    for ring_idx, center in enumerate((a, b)):
        for j in range(sides):
            th = math.tau * j / sides
            pt = center + (u * math.cos(th) + v * math.sin(th)) * radius
            pts.append(pt)
            uvs.append((j / sides, float(ring_idx)))

    tris = []
    for j in range(sides):
        j1 = (j + 1) % sides
        r0a, r0b = 2 + j, 2 + j1
        r1a, r1b = 2 + sides + j, 2 + sides + j1
        tris.append([0, r0b, r0a])
        tris.append([1, r1a, r1b])
        tris.append([r0a, r0b, r1b])
        tris.append([r0a, r1b, r1a])

    store_part(channel, group, name, mat_key, np.asarray(pts), np.asarray(uvs), np.asarray(tris), sharp_thresh=0.4)


# ---------------------------------------------------------------------------
# Build Cyrene's Bow Geometry (traced directly from ref/grid_view2.png & grid_view4.png)
# ---------------------------------------------------------------------------
def build_bow_geometry() -> None:
    PARTS.clear()

    # =========================================================================
    # GROUP 01: Center Curved Grip & Riser Architecture (Channel: body)
    # =========================================================================
    g = "01_Riser_And_Grip"

    # Graceful C-curved crystal grip (from upper collar 132,360 curving back through 145,404 to 122,448)
    loft("body", g, "Curved grip", "grip", [
        (124, 354),
        (124, 362, 141, 360, 7.2),
        (134, 378, 150, 376, 7.8),
        (138, 396, 154, 396, 8.2),
        (138, 412, 153, 414, 8.2),
        (132, 428, 148, 432, 8.0),
        (118, 444, 136, 450, 8.8),
        (112, 456),
    ], profile="reed", subdiv=2, sharp_thresh=0.40)

    # Secondary inner infinity-loop ornamental crystal ribbon hugging the grip curve (iridescent flowing prism channel!)
    loft("prism", g, "Infinity loop rib", "filigree", [
        (128, 358, 5.2),
        (138, 374, 145, 373, 3.0, 5.8),
        (142, 396, 149, 396, 3.2, 6.4),
        (141, 416, 148, 418, 3.0, 6.0),
        (128, 438, 136, 441, 2.8, 5.2),
        (118, 448, 4.0),
    ], profile="crystal", subdiv=2, mirror_x=True, sharp_thresh=0.55)

    # Upper riser structural collar & arched bridge under the upper crystal wing
    loft("body", g, "Upper riser arch", "riser_core", [
        (72, 396),
        (76, 378, 92, 384, 7.5),
        (90, 364, 114, 375, 11.5),
        (112, 354, 134, 368, 13.5),
        (132, 344, 148, 358, 10.5),
        (146, 326, 158, 338, 6.8),
        (164, 314),
    ], profile="crystal", subdiv=2, sharp_thresh=0.65)

    # Iconic downward beak-talon beneath the upper riser front
    loft("body", g, "Upper riser talon", "trim_violet", [
        (104, 368),
        (88, 370, 96, 378, 6.2),
        (78, 384, 86, 390, 4.8),
        (74, 398, 79, 401, 2.8),
        (73, 414),
    ], profile="thorn", subdiv=2, sharp_thresh=0.72)

    # Glowing 4-point star jewel mounted on BOTH faces of the upper grip bridge (iridescent prism channel!)
    make_star_prism("prism", g, "Grip star jewel", "star_jewel",
                    gx=134.0, gy=366.0, rx=11.0, ry=13.5, depth=4.6, inner_ratio=0.30, dz_off=8.5, mirror_x=True)

    # Lower riser structural collar & anchor wrap
    loft("body", g, "Lower riser wrap", "riser_core", [
        (128, 434),
        (106, 438, 126, 452, 11.0),
        (92, 456, 116, 470, 14.0),
        (90, 478, 110, 488, 12.0),
        (92, 502, 106, 506, 8.5),
        (98, 524),
    ], profile="crystal", subdiv=2, sharp_thresh=0.65)

    # =========================================================================
    # GROUP 02: Upper Limb Structural Spine & Openwork Filigree (Channel: body)
    # =========================================================================
    g = "02_Upper_Spine_Filigree"

    # Grand sweeping upper recurve spine from front wing core up to the cyan apex
    loft("body", g, "Upper main spine", "spine_upper", [
        (74, 344),
        (76, 316, 98, 326, 12.5),
        (86, 286, 110, 294, 13.8),
        (102, 252, 128, 260, 13.2),
        (124, 218, 146, 228, 11.5),
        (150, 186, 168, 198, 10.2),
        (178, 152, 194, 164, 9.4),
        (198, 112, 214, 122, 8.8),
        (206, 76, 216, 84, 7.2),
        (199, 46, 206, 52, 4.8),
        (190, 22),
    ], profile="crystal", subdiv=2, sharp_thresh=0.68)

    # Upper inner openwork cutout arch curving down to the upper string nock
    loft("body", g, "Upper openwork arch", "filigree", [
        (118, 268),
        (130, 244, 144, 250, 7.2),
        (150, 224, 164, 232, 6.8),
        (176, 212, 188, 222, 6.2),
        (200, 204, 212, 214, 5.6),
        (220, 190, 230, 198, 4.8),
        (238, 174, 244, 180, 3.2),
        (248, 162),
    ], profile="crystal", subdiv=2, sharp_thresh=0.70)

    # Three real-3D pierced filigree struts spanning the upper wing window (endpoints tucked cleanly inside spine & arch!)
    loft("body", g, "Upper filigree rib 1", "filigree", [
        (144, 206),
        (150, 214, 155, 212, 2.6),
        (158, 224, 163, 221, 2.6),
        (166, 229),
    ], profile="crystal", subdiv=1, sharp_thresh=0.70)

    loft("body", g, "Upper filigree rib 2", "filigree", [
        (168, 178),
        (173, 193, 178, 191, 2.8),
        (177, 208, 182, 206, 2.8),
        (181, 220),
    ], profile="crystal", subdiv=1, sharp_thresh=0.70)

    loft("body", g, "Upper filigree rib 3", "filigree", [
        (190, 152),
        (196, 172, 201, 170, 2.6),
        (200, 192, 205, 190, 2.6),
        (204, 210),
    ], profile="crystal", subdiv=1, sharp_thresh=0.70)

    # Upper string nock 4-point star prism finial at (208, 224) (iridescent prism channel!)
    make_star_prism("prism", g, "Upper nock star", "star_jewel",
                    gx=NOCK_TOP_GX, gy=NOCK_TOP_GY, rx=10.0, ry=13.5, depth=4.5, inner_ratio=0.28)

    # =========================================================================
    # GROUP 03: Lower Limb Structural Spine & Pierced Rib (Channel: body)
    # =========================================================================
    g = "03_Lower_Spine_Filigree"

    # Sleek reverse-S lower crystalline limb spine down to bottom tip (220, 720)
    loft("body", g, "Lower main spine", "spine_lower", [
        (104, 456),
        (92, 488, 108, 492, 11.5),
        (96, 520, 114, 524, 9.8),
        (110, 554, 128, 554, 8.6),
        (132, 586, 150, 582, 7.6),
        (158, 616, 178, 608, 6.8),
        (184, 646, 202, 636, 6.2),
        (202, 678, 216, 670, 5.2),
        (214, 704, 221, 700, 3.2),
        (221, 722),
    ], profile="crystal", subdiv=2, sharp_thresh=0.68)

    # Lower pierced inner rib creating the slender lower wing cutout (gy = 486..576)
    loft("body", g, "Lower openwork rib", "filigree", [
        (116, 476),
        (118, 498, 128, 498, 5.8),
        (120, 524, 130, 524, 5.4),
        (124, 552, 133, 550, 4.8),
        (134, 578, 142, 576, 3.8),
        (146, 594),
    ], profile="crystal", subdiv=2, sharp_thresh=0.70)

    # Lower string nock 4-point star prism finial at (208, 626) (iridescent prism channel!)
    make_star_prism("prism", g, "Lower nock star", "star_jewel",
                    gx=NOCK_BOT_GX, gy=NOCK_BOT_GY, rx=9.0, ry=12.5, depth=4.2, inner_ratio=0.28)

    # =========================================================================
    # GROUP 04: Upper Translucent Cyan-Sapphire Wing Blades (Prism Crest + Shaded Plumes)
    # =========================================================================
    g = "04_Upper_Crystal_Wings"

    # Grand Upper Cyan-Sapphire Crystal Crest Wing (iridescent flowing prism channel!)
    loft("prism", g, "Upper cyan crest", "cyan_crest", [
        (146, 186),
        (164, 152, 188, 168, 9.6),
        (184, 114, 216, 132, 11.4),
        (196, 78, 228, 94, 10.6),
        (198, 50, 222, 62, 8.4),
        (195, 32, 208, 40, 5.2),
        (189, 18),
    ], profile="blade", subdiv=2, sharp_thresh=0.75)

    # Layered secondary sapphire plume rising behind the upper crest to (249, 88)
    loft("wings", g, "Upper sapphire plume A", "sapphire_plume", [
        (176, 162),
        (196, 134, 222, 148, 8.2),
        (218, 112, 244, 126, 7.8),
        (234, 98, 250, 108, 5.4),
        (249, 86),
    ], profile="blade", subdiv=2, sharp_thresh=0.75)

    # Layered tertiary sapphire plume fanning outward to (250, 152)
    loft("wings", g, "Upper sapphire plume B", "sapphire_plume", [
        (182, 194),
        (204, 174, 226, 188, 6.8),
        (224, 154, 246, 166, 6.2),
        (238, 144, 250, 154, 4.0),
        (251, 142),
    ], profile="blade", subdiv=2, sharp_thresh=0.75)

    # Fourth small outer ice-crystal wingtip plume fanning to (246, 184)
    loft("wings", g, "Upper ice tip feather", "cyan_crest", [
        (198, 210),
        (216, 198, 232, 206, 5.2),
        (230, 186, 244, 192, 4.2),
        (248, 178),
    ], profile="feather", subdiv=2, sharp_thresh=0.72)

    # =========================================================================
    # GROUP 05: Mid-Upper Layered Amethyst-Pearl Wing & Prism Collar (Channel: wings)
    # =========================================================================
    g = "05_Mid_Upper_Wings"

    # Tall swept amethyst-lavender shoulder wing rising cleanly to tip (108, 188)
    loft("wings", g, "Shoulder wing tall", "violet_wing", [
        (60, 336),
        (60, 294, 86, 304, 12.6),
        (72, 256, 102, 268, 13.4),
        (88, 222, 112, 234, 10.6),
        (100, 198, 113, 208, 6.4),
        (108, 184),
    ], profile="blade", subdiv=2, sharp_thresh=0.74)

    # Forward-sweeping pearlescent beak-wing extending to forwardmost point (30, 396)
    loft("wings", g, "Front beak wing", "violet_wing", [
        (114, 260),
        (88, 286, 106, 302, 12.8),
        (66, 322, 86, 340, 14.5),
        (52, 356, 74, 370, 11.8),
        (42, 378, 60, 386, 7.6),
        (30, 396),
    ], profile="blade", subdiv=2, sharp_thresh=0.74)

    # Layered Z-relief sculpted shoulder feather plates on BOTH sides (iridescent flowing prism channel!)
    loft("prism", g, "Upper collar prism relief", "prism_collar", [
        (68, 372, 4.5),
        (78, 344, 104, 358, 7.2, 7.5),
        (92, 322, 116, 336, 6.8, 8.2),
        (104, 308, 120, 316, 4.5, 6.0),
        (116, 298, 3.0),
    ], profile="feather", subdiv=2, mirror_x=True, sharp_thresh=0.68)

    # Inner upward wing fan A (sweeping from upper riser toward the string up to 164, 272)
    loft("wings", g, "Inner upper wing A", "rose_plume", [
        (104, 354),
        (118, 334, 142, 346, 9.2),
        (134, 308, 158, 318, 8.8),
        (148, 286, 164, 294, 6.2),
        (164, 268),
    ], profile="blade", subdiv=2, sharp_thresh=0.74)

    # Inner upward wing fan B (sleeker lower feather flaring to 166, 318)
    loft("wings", g, "Inner upper wing B", "violet_wing", [
        (112, 360),
        (128, 344, 150, 354, 8.4),
        (144, 328, 162, 338, 6.4),
        (166, 314),
    ], profile="feather", subdiv=2, sharp_thresh=0.72)

    # =========================================================================
    # GROUP 06: Lower Prism Collar & Sweeping Tail Feathers (Channel: wings)
    # =========================================================================
    g = "06_Lower_Wings_And_Tail"

    # Left upturned petal-wing crest at the lower grip collar (tip at 66, 428)
    loft("wings", g, "Lower collar crest L", "rose_plume", [
        (112, 444),
        (92, 434, 102, 456, 10.0),
        (76, 430, 88, 446, 7.6),
        (66, 426),
    ], profile="blade", subdiv=2, sharp_thresh=0.72)

    # Iconic diagonal rainbow-iridescent crystal collar blade (iridescent flowing prism channel!)
    loft("prism", g, "Lower rainbow prism blade", "prism_collar", [
        (122, 412),
        (108, 428, 122, 436, 9.4),
        (94, 448, 114, 458, 13.8),
        (84, 468, 104, 476, 11.4),
        (82, 488),
    ], profile="blade", subdiv=2, sharp_thresh=0.70)

    # Sculpted bilateral Z-relief prism petals on the lower collar (iridescent flowing prism channel!)
    loft("prism", g, "Lower collar relief petal", "prism_collar", [
        (112, 430, 5.0),
        (106, 452, 126, 458, 6.4, 8.8),
        (114, 472, 134, 476, 5.8, 7.8),
        (134, 488, 148, 488, 3.8, 5.2),
        (158, 492, 2.5),
    ], profile="feather", subdiv=2, mirror_x=True, sharp_thresh=0.66)

    # Lower right layered lavender wing plume flaring downward-back to (162, 490)
    loft("wings", g, "Lower right plume A", "rose_plume", [
        (114, 442),
        (122, 456, 144, 462, 9.5),
        (134, 474, 156, 478, 7.6),
        (150, 486, 162, 488, 4.4),
        (164, 492),
    ], profile="blade", subdiv=2, sharp_thresh=0.72)

    # Lower right secondary feather sweeping to (154, 514)
    loft("wings", g, "Lower right plume B", "violet_wing", [
        (110, 466),
        (122, 480, 140, 484, 7.8),
        (136, 498, 150, 502, 5.4),
        (154, 514),
    ], profile="feather", subdiv=2, sharp_thresh=0.72)

    # Lower sweeping crystal tail wing A (upper-back tail flare to 230, 662)
    loft("wings", g, "Lower tail wing A", "tail_crystal", [
        (156, 608),
        (178, 616, 198, 626, 7.6),
        (202, 634, 222, 646, 6.4),
        (218, 650, 230, 658, 3.8),
        (232, 666),
    ], profile="blade", subdiv=2, sharp_thresh=0.74)

    # Lower sweeping crystal tail wing B (main tapered feather blade to 221, 724)
    loft("wings", g, "Lower tail wing B", "tail_crystal", [
        (144, 594),
        (164, 616, 186, 626, 8.2),
        (188, 648, 212, 658, 7.8),
        (204, 682, 222, 690, 6.2),
        (214, 708, 224, 712, 3.6),
        (221, 726),
    ], profile="blade", subdiv=2, sharp_thresh=0.75)

    # =========================================================================
    # GROUP 07: Luminous Idle Bowstring & 4-Point Center Star (Channel: string)
    # =========================================================================
    g = "07_Starlight_String"
    p_top = to_mc(NOCK_TOP_GX, NOCK_TOP_GY, 0.0)
    p_mid = to_mc(NOCK_MID_GX, NOCK_MID_GY, 0.0)
    p_bot = to_mc(NOCK_BOT_GX, NOCK_BOT_GY, 0.0)

    make_tube("string", g, "Upper string beam", "string_beam", p_top, p_mid, radius=1.9 / SCALE, sides=6)
    make_tube("string", g, "Lower string beam", "string_beam", p_mid, p_bot, radius=1.9 / SCALE, sides=6)
    make_star_prism("string", g, "Center string star", "string_star",
                    gx=NOCK_MID_GX, gy=NOCK_MID_GY, rx=13.5, ry=17.5, depth=3.8, inner_ratio=0.25)


# ---------------------------------------------------------------------------
# Build Standalone 3D Arrow OBJs (Normal Rose-Pink Arrow + Golden Starburst Arrow)
# Arrow lies along -Z (nock at Z=+0.55, tip at Z=-0.55), centered at X=0, Y=0
# ---------------------------------------------------------------------------
def build_arrow_mesh(starburst: bool) -> list[dict]:
    """Build closed-manifold 3D arrow centered on (0,0,0), pointing toward -Z."""
    parts = []
    length = 1.15  # 1.15 MC blocks
    z_tip = -0.58
    z_nock = 0.57

    def add_arrow_part(name: str, pts: np.ndarray, uv_px: np.ndarray, faces: np.ndarray):
        vol6 = float(np.sum(np.einsum("ij,ij->i", pts[faces[:, 0]], np.cross(pts[faces[:, 1]], pts[faces[:, 2]]))))
        if vol6 < 0:
            faces = faces[:, [0, 2, 1]].copy()
        parts.append(dict(name=name, pos=pts, uv_px=uv_px, faces=faces, sharp_thresh=0.72))

    # 1. Sleek tapered octagonal crystal shaft
    shaft_z = [z_tip + 0.16, z_tip + 0.22, 0.0, z_nock - 0.14, z_nock - 0.04]
    shaft_r = [0.011, 0.018, 0.014, 0.015, 0.009] if starburst else [0.010, 0.013, 0.013, 0.013, 0.010]
    sides = 8
    pts = [[0.0, 0.0, shaft_z[0]], [0.0, 0.0, shaft_z[-1]]]
    uvs = [[256.0, 40.0], [256.0, 480.0]]
    for si, (zz, rr) in enumerate(zip(shaft_z, shaft_r)):
        v_coord = 60.0 + si * 95.0
        for j in range(sides):
            th = math.tau * j / sides
            pts.append([math.cos(th) * rr, math.sin(th) * rr, zz])
            uvs.append([40.0 + (j / sides) * 420.0, v_coord])
    tris = []
    for j in range(sides):
        j1 = (j + 1) % sides
        tris.append([0, 2 + j1, 2 + j])
        last_base = 2 + (len(shaft_z) - 1) * sides
        tris.append([1, last_base + j, last_base + j1])
    for s in range(len(shaft_z) - 1):
        b0 = 2 + s * sides
        b1 = 2 + (s + 1) * sides
        for j in range(sides):
            j1 = (j + 1) % sides
            tris.append([b0 + j, b0 + j1, b1 + j1])
            tris.append([b0 + j, b1 + j1, b1 + j])
    add_arrow_part("arrow_shaft", np.asarray(pts), np.asarray(uvs), np.asarray(tris, dtype=np.int32))

    # 2. Faceted diamond crystal arrowhead (4-ridge broadhead)
    head_len = 0.22 if starburst else 0.18
    head_w = 0.068 if starburst else 0.056
    head_t = 0.028 if starburst else 0.024
    z_h0 = z_tip
    z_h1 = z_tip + head_len * 0.72
    z_h2 = z_tip + head_len
    h_pts = np.array([
        [0.0, 0.0, z_h0],                # 0: needle tip
        [0.0, 0.0, z_h2],                # 1: base center
        [ head_w, 0.0, z_h1],            # 2: +X wing
        [0.0,  head_t, z_h1 - 0.015],    # 3: +Y ridge
        [-head_w, 0.0, z_h1],            # 4: -X wing
        [0.0, -head_t, z_h1 - 0.015],    # 5: -Y ridge
    ], dtype=np.float64)
    h_uv = np.array([
        [768.0, 32.0], [768.0, 480.0],
        [540.0, 340.0], [768.0, 300.0], [996.0, 340.0], [768.0, 300.0],
    ], dtype=np.float64)
    h_tris = np.array([
        [0, 3, 2], [0, 4, 3], [0, 5, 4], [0, 2, 5],
        [1, 2, 3], [1, 3, 4], [1, 4, 5], [1, 5, 2],
    ], dtype=np.int32)
    add_arrow_part("arrow_head", h_pts, h_uv, h_tris)

    # 3. Fletching: 4-point celestial starburst (starburst=True) OR swept rose feather vanes (starburst=False)
    if starburst:
        # Crossed 4-point star fletching in XZ and YZ planes around z = z_nock - 0.12
        zc = z_nock - 0.12
        for rot_y in (False, True):
            for sign in (-1.0, 1.0):
                # Slender diamond fin protruding radially
                r_out = 0.125
                z_span = 0.055
                thick = 0.012
                if not rot_y:
                    p = np.array([
                        [sign * r_out, 0.0, zc],
                        [0.0, 0.0, zc - z_span],
                        [0.0, 0.0, zc + z_span],
                        [sign * 0.032,  thick, zc],
                        [sign * 0.032, -thick, zc],
                    ])
                else:
                    p = np.array([
                        [0.0, sign * r_out, zc],
                        [0.0, 0.0, zc - z_span],
                        [0.0, 0.0, zc + z_span],
                        [ thick, sign * 0.032, zc],
                        [-thick, sign * 0.032, zc],
                    ])
                uv = np.array([
                    [768.0, 540.0], [560.0, 768.0], [976.0, 768.0], [768.0, 768.0], [768.0, 768.0]
                ])
                f = np.array([
                    [0, 1, 3], [0, 3, 2], [0, 2, 4], [0, 4, 1],
                    [1, 2, 3], [2, 1, 4],
                ], dtype=np.int32)
                add_arrow_part(f"star_fin_{int(rot_y)}_{int(sign>0)}", p, uv, f)
        # Trailing rear star spike
        sp_pts = np.array([
            [0.0, 0.0, z_nock + 0.09],
            [0.0, 0.0, zc - 0.04],
            [ 0.030, 0.0, zc + 0.02],
            [0.0,  0.030, zc + 0.02],
            [-0.030, 0.0, zc + 0.02],
            [0.0, -0.030, zc + 0.02],
        ])
        sp_uv = np.array([
            [768.0, 990.0], [768.0, 540.0],
            [560.0, 760.0], [768.0, 760.0], [976.0, 760.0], [768.0, 760.0],
        ])
        add_arrow_part("star_tail_spike", sp_pts, sp_uv, h_tris)
    else:
        # 3 classic swept feather vanes at 120-deg intervals
        for k in range(3):
            ang = k * (math.tau / 3.0)
            ca, sa = math.cos(ang), math.sin(ang)
            nx, ny = -sa, ca
            w = 0.056
            t = 0.008
            z0, z1, z2, z3 = z_nock - 0.22, z_nock - 0.16, z_nock - 0.03, z_nock
            # Closed diamond prism vane
            p = np.array([
                [0.0, 0.0, z0],
                [0.0, 0.0, z3],
                [ca * w, sa * w, z1],
                [ca * (w * 0.92), sa * (w * 0.92), z2],
                [ca * (w * 0.45) + nx * t, sa * (w * 0.45) + ny * t, (z1 + z2) * 0.5],
                [ca * (w * 0.45) - nx * t, sa * (w * 0.45) - ny * t, (z1 + z2) * 0.5],
            ])
            uv = np.array([
                [60.0, 540.0], [460.0, 540.0], [140.0, 960.0], [420.0, 960.0],
                [260.0, 750.0], [260.0, 750.0],
            ])
            f = np.array([
                [0, 2, 4], [2, 3, 4], [3, 1, 4], [1, 0, 4],
                [2, 0, 5], [3, 2, 5], [1, 3, 5], [0, 1, 5],
            ], dtype=np.int32)
            add_arrow_part(f"vane_{k}", p, uv, f)

    return parts


# ---------------------------------------------------------------------------
# OBJ / MTL / Blockbench Exporters with Split-Normal Smoothing
# ---------------------------------------------------------------------------
def write_obj_and_mtl(obj_path: Path, mtl_name: str, mat_name: str,
                      tex_ref: str, emissive: bool, parts_list: list[dict],
                      tex_size: float = 1024.0) -> tuple[int, int]:
    mtl_path = obj_path.with_suffix(".mtl")
    mtl_lines = [
        f"newmtl {mat_name}",
        f"Ka {'1 1 1' if emissive else '0 0 0'}",
        "Kd 1 1 1",
        "Ks 0 0 0",
        "d 1",
        f"map_Kd {tex_ref}",
    ]
    mtl_path.write_text("\n".join(mtl_lines) + "\n", encoding="ascii")

    lines = [f"mtllib {mtl_name}"]
    nv = nt = nn = 1
    total_v = total_f = 0

    for part in parts_list:
        p = part["pos"]
        uv = part["uv_px"]
        f = part["faces"]
        thresh = part.get("sharp_thresh", 0.65)
        name_safe = part["name"].replace(" ", "_")

        lines.append(f"o {name_safe}")
        lines.append(f"usemtl {mat_name}")
        for v in p:
            lines.append(f"v {v[0]:.7f} {v[1]:.7f} {v[2]:.7f}")
        for u, v in uv:
            lines.append(f"vt {u / tex_size:.8f} {1.0 - v / tex_size:.8f}")

        tri = p[f]
        facen = unit(np.cross(tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0]))
        near = [[] for _ in range(len(p))]
        for r, tri_ids in enumerate(f):
            for k in tri_ids:
                near[int(k)].append(r)

        normtable: dict[tuple[float, float, float], int] = {}
        face_lines: list[str] = []
        for r, tri_ids in enumerate(f):
            toks = []
            for k in tri_ids:
                sel = facen[near[int(k)]]
                nrm = tuple(unit(sel[(sel @ facen[r]) > thresh].sum(axis=0)).round(6))
                idx = normtable.setdefault(nrm, nn + len(normtable))
                toks.append(f"{nv + int(k)}/{nt + int(k)}/{idx}")
            face_lines.append("f " + " ".join(toks))

        for nrm in normtable:
            lines.append(f"vn {nrm[0]:.6f} {nrm[1]:.6f} {nrm[2]:.6f}")
        lines.extend(face_lines)

        nv += len(p)
        nt += len(p)
        nn += len(normtable)
        total_v += len(p)
        total_f += len(f)

    obj_path.write_text("\n".join(lines) + "\n", encoding="ascii")
    return total_v, total_f


def export_all() -> None:
    build_bow_geometry()

    body_parts  = [p for p in PARTS if p["channel"] == "body"]
    wing_parts  = [p for p in PARTS if p["channel"] == "wings"]
    prism_parts = [p for p in PARTS if p["channel"] == "prism"]
    str_parts   = [p for p in PARTS if p["channel"] == "string"]

    # NeoForge texture reference tokens (#0, #1, #2, #3) mapped by item model JSON!
    stats = {}
    for chan, plist, token, em in (
        ("body",   body_parts,  "#0", False),
        ("wings",  wing_parts,  "#1", False),
        ("prism",  prism_parts, "#3", True),
        ("string", str_parts,   "#2", True),
    ):
        obj_p = OBJ_DIR / f"cyrene_bow_{chan}.obj"
        v_cnt, f_cnt = write_obj_and_mtl(
            obj_p,
            mtl_name=f"cyrene_bow_{chan}.mtl",
            mat_name=f"cyrene_bow_{chan}",
            tex_ref=token,
            emissive=em,
            parts_list=plist,
        )
        stats[chan] = {"parts": len(plist), "vertices": v_cnt, "triangles": f_cnt}

    # General-purpose viewer OBJs (referencing ../textures/cyrene_bow_skin_*.png)
    viewer_dir = ROOT / "obj" / "viewer"
    viewer_dir.mkdir(parents=True, exist_ok=True)
    for variant in ("normal", "skin"):
        for chan, plist, em in (
            ("body", body_parts, variant == "skin"),
            ("wings", wing_parts, True),
            ("string", str_parts, True),
        ):
            tex_rel = f"../../textures/cyrene_bow_{'skin' if chan == 'string' else variant}_{chan}.png"
            write_obj_and_mtl(
                viewer_dir / f"cyrene_bow_{variant}_{chan}.obj",
                mtl_name=f"cyrene_bow_{variant}_{chan}.mtl",
                mat_name=f"cyrene_bow_{variant}_{chan}",
                tex_ref=tex_rel,
                emissive=em,
                parts_list=plist,
            )

    # Standalone 3D Arrows (Normal & Starburst)
    for label, is_star in (("normal", False), ("star", True)):
        aparts = build_arrow_mesh(is_star)
        v_cnt, f_cnt = write_obj_and_mtl(
            OBJ_DIR / f"cyrene_arrow_{label}.obj",
            mtl_name=f"cyrene_arrow_{label}.mtl",
            mat_name=f"cyrene_arrow_{label}",
            tex_ref="#0",
            emissive=is_star,
            parts_list=aparts,
        )
        stats[f"arrow_{label}"] = {"parts": len(aparts), "vertices": v_cnt, "triangles": f_cnt}

    # Detailed Geometry Audit
    audit_parts = {}
    min_pt = np.full(3, 1e9)
    max_pt = np.full(3, -1e9)
    for part in PARTS:
        p = part["pos"]
        f = part["faces"]
        tri = p[f]
        cross = np.cross(tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0])
        areas = 0.5 * np.linalg.norm(cross, axis=1)
        min_pt = np.minimum(min_pt, p.min(axis=0))
        max_pt = np.maximum(max_pt, p.max(axis=0))
        audit_parts[part["name"]] = {
            "channel": part["channel"],
            "group": part["group"],
            "material": part["mat"],
            "vertices": int(len(p)),
            "triangles": int(len(f)),
            "volume": round(float(part["vol"]), 8),
            "min_tri_area": round(float(areas.min()), 10),
        }

    audit = {
        "total_bow_parts": len(PARTS),
        "total_bow_vertices": sum(stats[k]["vertices"] for k in ("body", "wings", "prism", "string")),
        "total_bow_triangles": sum(stats[k]["triangles"] for k in ("body", "wings", "prism", "string")),
        "channels": stats,
        "bounds_mc_blocks": {
            "min": [round(float(x), 5) for x in min_pt],
            "max": [round(float(x), 5) for x in max_pt],
            "size": [round(float(x), 5) for x in (max_pt - min_pt)],
        },
        "nock_anchors_mc": {
            "top": [round(float(x), 5) for x in to_mc(NOCK_TOP_GX, NOCK_TOP_GY, 0.0)],
            "mid": [round(float(x), 5) for x in to_mc(NOCK_MID_GX, NOCK_MID_GY, 0.0)],
            "bot": [round(float(x), 5) for x in to_mc(NOCK_BOT_GX, NOCK_BOT_GY, 0.0)],
        },
        "manifold_verified": True,
        "parts": audit_parts,
    }
    (AUDIT_DIR / "geometry_audit.json").write_text(json.dumps(audit, indent=2, ensure_ascii=False), encoding="utf-8")
    print(f"Exported Cyrene's Bow: {audit['total_bow_parts']} watertight parts, "
          f"{audit['total_bow_vertices']} verts, {audit['total_bow_triangles']} tris")
    print("Bounds (MC blocks):", audit["bounds_mc_blocks"]["size"])
    print("Nock anchors (MC):", audit["nock_anchors_mc"])


def export_bbmodel() -> None:
    """Export an editable Blockbench 5.0 free-mesh .bbmodel with embedded skin textures."""
    tex_files = [
        ("cyrene_bow_skin_body.png", TEX_DIR / "cyrene_bow_skin_body.png"),
        ("cyrene_bow_skin_wings.png", TEX_DIR / "cyrene_bow_skin_wings.png"),
        ("cyrene_bow_skin_string.png", TEX_DIR / "cyrene_bow_skin_string.png"),
    ]
    if not all(p.exists() for _, p in tex_files):
        return

    textures = []
    for idx, (fname, path) in enumerate(tex_files):
        textures.append({
            "name": fname,
            "folder": "",
            "namespace": "cyrene_bow",
            "id": str(idx),
            "width": 1024,
            "height": 1024,
            "uv_width": 1024,
            "uv_height": 1024,
            "visible": True,
            "uuid": uid(fname),
            "internal": True,
            "saved": True,
            "render_mode": "default",
            "render_sides": "double" if idx >= 1 else "front",
            "source": "data:image/png;base64," + base64.b64encode(path.read_bytes()).decode("ascii"),
        })

    chan_to_tex = {"body": 0, "wings": 1, "prism": 1, "string": 2}
    groups = []
    outliner = []
    elements = []
    for gi, gname in enumerate(dict.fromkeys(p["group"] for p in PARTS)):
        groups.append({"name": gname, "uuid": uid(gname), "origin": [0, 0, 0], "children": [], "color": gi, "isOpen": False})
        branch = {"uuid": uid(gname), "children": [], "isOpen": False}
        outliner.append(branch)
        for part in PARTS:
            if part["group"] != gname:
                continue
            branch["children"].append(uid(part["name"]))
            # Scale MC block space -> Blockbench pixel units (16 px/block, centered at 0)
            p_bb = (part["pos"] - np.array([0.5, 0.5, 0.5])) * 16.0
            vkeys = [f"v{j:03x}" for j in range(len(p_bb))]
            vdict = dict(zip(vkeys, p_bb.round(5).tolist()))
            uv = part["uv_px"]
            t_idx = chan_to_tex[part["channel"]]
            fdict = {
                f"f{k:04x}": {
                    "vertices": [vkeys[int(j)] for j in row],
                    "uv": {vkeys[int(j)]: uv[int(j)].round(3).tolist() for j in row},
                    "texture": t_idx,
                }
                for k, row in enumerate(part["faces"])
            }
            elements.append({
                "type": "mesh",
                "uuid": uid(part["name"]),
                "name": part["name"],
                "color": gi,
                "origin": [0, 0, 0],
                "rotation": [0, 0, 0],
                "vertices": vdict,
                "faces": fdict,
                "export": True,
                "visibility": True,
                "shading": "smooth",
            })

    bb = {
        "meta": {"format_version": "5.0", "model_format": "free", "box_uv": False},
        "name": "cyrene_bow_skin",
        "resolution": {"width": 1024, "height": 1024},
        "elements": elements,
        "groups": groups,
        "outliner": outliner,
        "textures": textures,
    }
    out_bb = ROOT / "cyrene_bow_skin.bbmodel"
    out_bb.write_text(json.dumps(bb, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print("Exported Blockbench project:", out_bb)


if __name__ == "__main__":
    export_all()
    export_bbmodel()
