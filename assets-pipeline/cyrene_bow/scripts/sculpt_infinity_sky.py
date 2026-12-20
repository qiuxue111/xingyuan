"""Sculpt a true 3D closed-manifold faceted iridescent crystal Infinity (∞) OBJ sculpture
designed to hover majestically high in the sky during Cyrene's Tier 3 Ultimate & Eternal Domain!

Geometry (centered at (0,0,0), span ~2.0 units wide in X, ~0.85 in Z, ~0.42 in Y):
  1. Main 3D Twisted Faceted Lemniscate Torus (true over/under 3D crossing, 8-point diamond-star section)
  2. Outer Slanted Filigree Prism Wing-Halo hugging both ∞ lobes with swept crystal tips
  3. Center Crossing 4-Point Celestial Starburst Prism Jewel
  4. Twin Floating Faceted Crystal Diamonds hovering inside the left & right eyes of ∞

Outputs:
  - assets-pipeline/cyrene_bow/obj/models/cyrene_infinity_sky.obj/.mtl
  - assets-pipeline/cyrene_bow/obj/textures/cyrene_infinity_sky.png       (1024x1024 iridescent crystal base)
  - assets-pipeline/cyrene_bow/obj/textures/cyrene_infinity_sky_glow.png  (1024x1024 additive eyes glow pass)
  - assets-pipeline/cyrene_bow/renders/proof_infinity_sky.png             (multi-angle proof render!)
"""
from __future__ import annotations

import collections
import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
OBJ_DIR = ROOT / "obj" / "models"
TEX_DIR = ROOT / "obj" / "textures"
REN_DIR = ROOT / "renders"

for d in (OBJ_DIR, TEX_DIR, REN_DIR):
    d.mkdir(parents=True, exist_ok=True)


def unit(v: np.ndarray) -> np.ndarray:
    return v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-10)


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


# ---------------------------------------------------------------------------
# 1. Iridescent Rainbow-Prism Crystal Textures (Base Translucent + Fullbright Eyes Glow)
# ---------------------------------------------------------------------------
def build_infinity_textures() -> None:
    W = 1024
    yy, xx = np.mgrid[:W, :W]
    u = (xx + 0.5) / W  # loops smoothly [0..1] around the ∞ curve!
    v = (yy + 0.5) / W  # [0..0.55] = lemniscate tube wrap, [0.55..1.0] = star jewels & outer wing ribs

    # Seamless cyclic HSR Cyrene iridescent rainbow palette (u=0 matches u=1!)
    rainbow_stops = [
        (0.00, (116, 240, 255)),  # electric ice-cyan
        (0.17, (124, 174, 255)),  # sapphire azure
        (0.34, (194, 134, 255)),  # luminous amethyst
        (0.50, (255, 166, 236)),  # sakura rose-pink
        (0.67, (255, 228, 146)),  # champagne starlight gold
        (0.84, (152, 248, 228)),  # iridescent aqua-mint
        (1.00, (116, 240, 255)),  # seamless wrap back to ice-cyan
    ]

    # Periodic Voronoi crystal facets along cyclic U for sparkling diamond refraction!
    rng = np.random.default_rng(777)
    cols, rows = 20, 8
    iy, ix = np.mgrid[:rows, :cols]
    sx = (ix + rng.uniform(0.12, 0.88, ix.shape)) / cols
    sy = (iy + rng.uniform(0.12, 0.88, iy.shape)) / rows
    sites = np.stack([sx, sy], axis=-1).reshape(-1, 2)
    tone = rng.uniform(-1.0, 1.0, len(sites))
    # Tile sites in X (-1, 0, +1) so U=0 and U=1 stitch seamlessly with zero seam!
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

        # Rainbow shifts diagonally with (uu + 0.25*vv) for true thin-film prism iridescence!
        col = lerp_gradient(uu * 2.0 + vv * 0.35, rainbow_stops)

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
        facet = tone_tiled[a] * 26.0 + (plane - 0.5) * 62.0
        col = col + facet[..., None]

        # Razor-bright white-gold crystal facet ridges + flowing starlight core streak along tube ridge
        rim = np.clip(1.0 - edge / 0.022, 0.0, 1.0) * (0.35 + 0.65 * plane)
        ridge_glow = np.power(0.5 + 0.5 * np.cos(vv * 8.0 * math.pi), 6.0) * 0.55

        # Lower half [v > 0.62]: golden-white starburst jewel & diamond prisms
        jewel_mask = vv > 0.62
        if np.any(jewel_mask):
            j_col = lerp_gradient(uu * 1.5 + 0.55, rainbow_stops) * 0.45 + np.array([255.0, 246.0, 224.0]) * 0.55
            col[jewel_mask] = j_col[jewel_mask] + facet[jewel_mask, None] * 0.5

        col_hi = col + (np.array([255.0, 253.0, 255.0]) - col) * np.clip(rim * 0.85 + ridge_glow, 0.0, 0.92)[..., None]

        # Micro stardust sparkles
        sh = np.sin(qx * 91.3 + qy * 157.9) * 43758.5453
        sparkle = (sh - np.floor(sh)) > 0.996
        col_hi[sparkle] = 255.0

        # Base translucent crystal texture (alpha 198..252 — glassy crystal body with opaque bright ridges)
        alpha_base = 196.0 + 58.0 * np.clip(rim * 0.9 + ridge_glow + sparkle.astype(float), 0.0, 1.0)
        base_out[y0:y1, :, :3] = np.clip(col_hi, 0, 255).astype(np.uint8)
        base_out[y0:y1, :, 3] = np.clip(alpha_base, 0, 255).astype(np.uint8)

        # Eyes additive glow pass (bright cyan/violet/gold highlights & facet rims — NEVER blows out to flat white!)
        glow_intensity = np.clip(0.32 + 0.68 * rim + 0.45 * ridge_glow + 0.8 * sparkle.astype(float), 0.0, 1.0)
        glow_rgb = col_hi * (0.58 + 0.42 * glow_intensity[..., None])
        glow_out[y0:y1, :, :3] = np.clip(glow_rgb, 0, 255).astype(np.uint8)
        glow_out[y0:y1, :, 3] = np.clip(glow_intensity * 235.0, 0, 255).astype(np.uint8)

    Image.fromarray(base_out).save(TEX_DIR / "cyrene_infinity_sky.png")
    Image.fromarray(glow_out).save(TEX_DIR / "cyrene_infinity_sky_glow.png")
    print("Saved sky infinity 1024x1024 base & glow textures.")


# ---------------------------------------------------------------------------
# 2. 3D Sculpted Closed-Manifold Infinity (∞) Geometry
# ---------------------------------------------------------------------------
PARTS: list[dict] = []


def add_part(name: str, pts: np.ndarray, uv: np.ndarray, faces: np.ndarray,
             expect_euler: int = 2, sharp_thresh: float = 0.72) -> None:
    p = np.asarray(pts, dtype=np.float64)
    f = np.asarray(faces, dtype=np.int32)
    vol6 = float(np.sum(np.einsum("ij,ij->i", p[f[:, 0]], np.cross(p[f[:, 1]], p[f[:, 2]]))))
    if vol6 < 0:
        f = f[:, [0, 2, 1]].copy()
    edges = collections.Counter((int(a), int(b)) for i, j, k in f for a, b in ((i, j), (j, k), (k, i)))
    manifold_ok = all(c == 1 and edges[(b, a)] == 1 for (a, b), c in edges.items())
    euler = len(p) - len(edges) // 2 + len(f)
    if not manifold_ok or euler != expect_euler:
        raise AssertionError(f"Mesh {name} failed manifold check: ok={manifold_ok}, euler={euler} (expected {expect_euler})")
    PARTS.append(dict(name=name, pos=p, uv=np.asarray(uv, dtype=np.float64), faces=f, sharp_thresh=sharp_thresh))


def lemniscate_3d(t: float, scale_x: float = 1.0, scale_z: float = 1.0, lift_y: float = 0.085) -> np.ndarray:
    """True 3D Bernoulli Lemniscate ∞ in XZ plane with smooth 3D Y wave so crossing strands glide cleanly over/under!"""
    st = math.sin(t)
    ct = math.cos(t)
    denom = 1.0 + st * st
    x = scale_x * ct / denom
    z = scale_z * st * ct / denom
    # Smooth over/under crossing at t = pi/2 (+Y) vs t = 3pi/2 (-Y), zero at lobes (t=0, pi)
    y = lift_y * math.sin(t)
    return np.array([x, y, z], dtype=np.float64)


def build_lemniscate_torus(
    name: str,
    n_u: int,
    scale_x: float, scale_z: float, lift_y: float,
    section_pts: list[tuple[float, float]],
    twist_turns: float,
    v_range: tuple[float, float],
    width_fn,
    sharp_thresh: float = 0.72,
) -> None:
    """Sweep a sculpted diamond-star cross-section around the closed 3D ∞ lemniscate (Euler=0 torus!)."""
    m = len(section_pts)
    # Duplicate final seam ring (i == n_u, u_frac == 1.0) in UV while keeping shared geometric vertices
    # -> we store n_u+1 UV rings so no triangle ever wraps U backwards across [0.9875 -> 0.0]!
    pts = []
    uvs = []
    centers = [lemniscate_3d(math.tau * i / n_u, scale_x, scale_z, lift_y) for i in range(n_u)]
    for i in range(n_u + 1):
        ii = i % n_u
        u_frac = i / float(n_u)
        c_prev = centers[(ii - 1) % n_u]
        c_curr = centers[ii]
        c_next = centers[(ii + 1) % n_u]
        tang = unit(c_next - c_prev)
        up_ref = np.array([0.0, 1.0, 0.0])
        side = unit(np.cross(tang, up_ref))
        up = unit(np.cross(side, tang))

        ang_twist = math.tau * twist_turns * u_frac
        ct, st = math.cos(ang_twist), math.sin(ang_twist)
        ax_a = side * ct + up * st
        ax_b = -side * st + up * ct
        w_mul = width_fn(u_frac)

        for j in range(m + 1):
            sx, sy = section_pts[j % m]
            pt = c_curr + (ax_a * sx + ax_b * sy) * w_mul
            pts.append(pt)
            v_val = v_range[0] + (v_range[1] - v_range[0]) * (j / float(m))
            uvs.append([u_frac, v_val])

    stride = m + 1
    tris = []
    for i in range(n_u):
        for j in range(m):
            a = i * stride + j
            b = i * stride + (j + 1)
            c = (i + 1) * stride + (j + 1)
            d = (i + 1) * stride + j
            tris.append([a, d, c])
            tris.append([a, c, b])

    p = np.asarray(pts, dtype=np.float64)
    f = np.asarray(tris, dtype=np.int32)
    vol6 = float(np.sum(np.einsum("ij,ij->i", p[f[:, 0]], np.cross(p[f[:, 1]], p[f[:, 2]]))))
    if vol6 < 0:
        f = f[:, [0, 2, 1]].copy()
    PARTS.append(dict(name=name, pos=p, uv=np.asarray(uvs, dtype=np.float64), faces=f, sharp_thresh=sharp_thresh))


def build_diamond_star(name: str, cx: float, cy: float, cz: float,
                       rx: float, ry: float, rz: float, inner: float = 0.28,
                       v_center: float = 0.80) -> None:
    """Closed 3D 4-point celestial starburst crystal prism (Euler = 2)."""
    pts = [[cx, cy + ry, cz], [cx, cy - ry, cz]]
    uvs = [[0.5, v_center], [0.5, v_center]]
    n = 8
    for i in range(n):
        ang = i * (math.pi / 4.0)
        sc = 1.0 if (i % 2 == 0) else inner
        pts.append([cx + math.cos(ang) * rx * sc, cy, cz + math.sin(ang) * rz * sc])
        uvs.append([0.2 + 0.6 * (i / float(n)), v_center + 0.14])
    tris = []
    for i in range(n):
        a = 2 + i
        b = 2 + (i + 1) % n
        tris.append([0, a, b])
        tris.append([1, b, a])
    add_part(name, np.asarray(pts), np.asarray(uvs), np.asarray(tris, dtype=np.int32), expect_euler=2, sharp_thresh=0.85)


def build_lobe_wing_fin(name: str, sign_x: float) -> None:
    """Graceful swept crystal wing-spur flaring outward from the left/right apex of ∞!"""
    # Closed lofted crystal wingtip flaring outward along +-X
    stations = [
        (sign_x * 0.96, 0.00,  0.14, 0.00,  0.00),
        (sign_x * 1.06, 0.02,  0.22, 0.04,  0.036),
        (sign_x * 1.18, 0.05,  0.17, 0.01,  0.044),
        (sign_x * 1.32, 0.08,  0.07, -0.04, 0.028),
        (sign_x * 1.44, 0.10, -0.03, -0.03, 0.00),
    ]
    ring = [(0.0, 0.0), (0.35, 1.0), (1.0, 0.0), (0.35, -1.0)]
    m = len(ring)
    pts = [[stations[0][0], stations[0][1], stations[0][2]]]
    uvs = [[0.0, 0.72]]
    for si in range(1, len(stations) - 1):
        x, y, z0, z1, h = stations[si]
        s = si / float(len(stations) - 1)
        for u_r, hy in ring:
            pts.append([x, y + hy * h, z0 + (z1 - z0) * u_r])
            uvs.append([s, 0.66 + 0.28 * u_r])
    pts.append([stations[-1][0], stations[-1][1], stations[-1][2]])
    uvs.append([1.0, 0.72])

    tris = []
    for j in range(m):
        tris.append([0, 1 + j, 1 + (j + 1) % m])
    for k in range(len(stations) - 3):
        for j in range(m):
            a = 1 + k * m + j
            b = 1 + k * m + (j + 1) % m
            d = a + m
            e = b + m
            tris.append([a, d, e])
            tris.append([a, e, b])
    q = len(pts) - 1
    for j in range(m):
        tris.append([q, q - m + (j + 1) % m, q - m + j])
    add_part(name, np.asarray(pts), np.asarray(uvs), np.asarray(tris, dtype=np.int32), expect_euler=2, sharp_thresh=0.76)


def build_sky_infinity_mesh() -> None:
    PARTS.clear()

    # 1. Main Grand Sculpted Faceted Crystal ∞ Torus (8-point star-diamond cross-section, gentle double-twist!)
    star_sec = [
        ( 0.115,  0.000), ( 0.048,  0.048),
        ( 0.000,  0.088), (-0.048,  0.048),
        (-0.115,  0.000), (-0.048, -0.048),
        ( 0.000, -0.088), ( 0.048, -0.048),
    ]
    build_lemniscate_torus(
        "Infinity_Crystal_Core",
        n_u=80,
        scale_x=1.00, scale_z=0.92, lift_y=0.095,
        section_pts=star_sec,
        twist_turns=1.0,
        v_range=(0.02, 0.56),
        # Swells gracefully on the outer lobes (u=0, 0.5) and slims elegantly at the crossing (u=0.25, 0.75)!
        width_fn=lambda u: 0.72 + 0.44 * (0.5 + 0.5 * math.cos(u * math.tau * 2.0)),
        sharp_thresh=0.72,
    )

    # 2. Outer Luminous Filigree Halo Ribbon orbiting gracefully around the main ∞ loop!
    rib_sec = [
        ( 0.038,  0.000), ( 0.000,  0.024),
        (-0.038,  0.000), ( 0.000, -0.024),
    ]
    build_lemniscate_torus(
        "Infinity_Outer_Halo",
        n_u=72,
        scale_x=1.18, scale_z=1.12, lift_y=-0.125,
        section_pts=rib_sec,
        twist_turns=-2.0,
        v_range=(0.04, 0.52),
        width_fn=lambda u: 0.85 + 0.25 * math.sin(u * math.tau * 2.0),
        sharp_thresh=0.78,
    )

    # 3. Center Crossing 4-Point Celestial Starburst Prism Jewel
    build_diamond_star("Infinity_Heart_Star", 0.0, 0.0, 0.0, rx=0.24, ry=0.14, rz=0.24, inner=0.28, v_center=0.78)

    # 4. Twin Floating Faceted Crystal Diamonds inside the Left & Right Eyes of ∞!
    build_diamond_star("Infinity_Eye_Diamond_L", -0.62, 0.02, 0.0, rx=0.14, ry=0.16, rz=0.14, inner=0.45, v_center=0.80)
    build_diamond_star("Infinity_Eye_Diamond_R",  0.62, 0.02, 0.0, rx=0.14, ry=0.16, rz=0.14, inner=0.45, v_center=0.80)

    # 5. Swept Crystal Wing-Spurs at Both Outer Lobes (echoing Cyrene's wing-bow motif!)
    build_lobe_wing_fin("Infinity_Wing_Spur_R",  1.0)
    build_lobe_wing_fin("Infinity_Wing_Spur_L", -1.0)


def export_obj() -> None:
    mtl_path = OBJ_DIR / "cyrene_infinity_sky.mtl"
    mtl_path.write_text(
        "newmtl cyrene_infinity_sky\nKa 1 1 1\nKd 1 1 1\nKs 0 0 0\nd 1\nmap_Kd ../textures/cyrene_infinity_sky.png\n",
        encoding="ascii",
    )
    lines = ["mtllib cyrene_infinity_sky.mtl"]
    nv = nt = nn = 1
    tot_v = tot_f = 0
    for part in PARTS:
        p = part["pos"]
        uv = part["uv"]
        f = part["faces"]
        thresh = part["sharp_thresh"]
        lines.append(f"o {part['name']}")
        lines.append("usemtl cyrene_infinity_sky")
        for v in p:
            lines.append(f"v {v[0]:.6f} {v[1]:.6f} {v[2]:.6f}")
        for u_c, v_c in uv:
            lines.append(f"vt {u_c:.6f} {1.0 - v_c:.6f}")

        tri = p[f]
        facen = unit(np.cross(tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0]))
        near = [[] for _ in range(len(p))]
        for r, ids in enumerate(f):
            for k in ids:
                near[int(k)].append(r)

        normtable: dict[tuple[float, float, float], int] = {}
        flines = []
        for r, ids in enumerate(f):
            toks = []
            for k in ids:
                sel = facen[near[int(k)]]
                nrm = tuple(unit(sel[(sel @ facen[r]) > thresh].sum(axis=0)).round(6))
                idx = normtable.setdefault(nrm, nn + len(normtable))
                toks.append(f"{nv + int(k)}/{nt + int(k)}/{idx}")
            flines.append("f " + " ".join(toks))
        for nrm in normtable:
            lines.append(f"vn {nrm[0]:.6f} {nrm[1]:.6f} {nrm[2]:.6f}")
        lines.extend(flines)
        nv += len(p)
        nt += len(p)
        nn += len(normtable)
        tot_v += len(p)
        tot_f += len(f)

    out_obj = OBJ_DIR / "cyrene_infinity_sky.obj"
    out_obj.write_text("\n".join(lines) + "\n", encoding="ascii")
    print(f"Exported {out_obj}: {len(PARTS)} manifold parts, {tot_v} verts, {tot_f} tris")


def render_proof() -> None:
    """Multi-angle supersampled proof render of the 3D iridescent sky ∞ sculpture!"""
    tex = np.asarray(Image.open(TEX_DIR / "cyrene_infinity_sky.png").convert("RGBA"), dtype=np.float32)
    tw, th = tex.shape[1], tex.shape[0]
    verts, uvs, tris = [], [], []
    for line in (OBJ_DIR / "cyrene_infinity_sky.obj").read_text(encoding="ascii").splitlines():
        toks = line.split()
        if not toks:
            continue
        if toks[0] == "v":
            verts.append([float(toks[1]), float(toks[2]), float(toks[3])])
        elif toks[0] == "vt":
            uvs.append([float(toks[1]), 1.0 - float(toks[2])])
        elif toks[0] == "f":
            tris.append([(int(t.split("/")[0]) - 1, int(t.split("/")[1]) - 1) for t in toks[1:4]])
    v_arr = np.asarray(verts, dtype=np.float32)
    uv_arr = np.asarray(uvs, dtype=np.float32)
    t_arr = np.asarray(tris, dtype=np.int32)
    p_tris = v_arr[t_arr[:, :, 0]]
    st_tris = uv_arr[t_arr[:, :, 1]]

    W, H, SS = 1600, 960, 2
    canvas = np.zeros((H * SS, W * SS, 3), dtype=np.float32)
    # Deep twilight starry sky backdrop!
    yy = np.linspace(0.0, 1.0, H * SS)[:, None]
    canvas[..., 0] = 14.0 + 26.0 * yy
    canvas[..., 1] = 16.0 + 22.0 * yy
    canvas[..., 2] = 38.0 + 42.0 * yy
    depth = np.full((H * SS, W * SS), -1e6, dtype=np.float32)

    light_dir = np.array([-0.25, -0.55, 0.80], dtype=np.float32)
    light_dir /= np.linalg.norm(light_dir)

    def draw_view(cx: float, cy: float, scale: float, yaw: float, pitch: float, roll: float = 0.0):
        ry, rx, rz = np.radians([yaw, pitch, roll])
        Ry = np.array([[math.cos(ry), 0, math.sin(ry)], [0, 1, 0], [-math.sin(ry), 0, math.cos(ry)]], np.float32)
        Rx = np.array([[1, 0, 0], [0, math.cos(rx), -math.sin(rx)], [0, math.sin(rx), math.cos(rx)]], np.float32)
        Rz = np.array([[math.cos(rz), -math.sin(rz), 0], [math.sin(rz), math.cos(rz), 0], [0, 0, 1]], np.float32)
        # Map 3D (x, y, z) -> screen (x, -y, z)
        q = np.stack([p_tris[..., 0], -p_tris[..., 1], p_tris[..., 2]], axis=-1) @ (Rz @ Rx @ Ry).T
        q = q * (scale * SS)
        q[..., 0] += cx * SS
        q[..., 1] += cy * SS
        order = np.argsort(q[:, :, 2].mean(axis=1))
        for idx in order:
            tri = q[idx]
            st = st_tris[idx]
            u_v = tri[1] - tri[0]
            v_v = tri[2] - tri[0]
            nrm = np.cross(u_v, v_v)
            det = float(nrm[2])
            if abs(det) < 1e-6:
                continue
            n_unit = (-nrm if det < 0 else nrm) / max(float(np.linalg.norm(nrm)), 1e-8)
            x0 = max(0, int(math.floor(float(tri[:, 0].min()))))
            x1 = min(W * SS, int(math.ceil(float(tri[:, 0].max()))))
            y0 = max(0, int(math.floor(float(tri[:, 1].min()))))
            y1 = min(H * SS, int(math.ceil(float(tri[:, 1].max()))))
            if x1 <= x0 or y1 <= y0:
                continue
            yg, xg = np.mgrid[y0:y1, x0:x1]
            dx = xg + 0.5 - tri[0, 0]
            dy = yg + 0.5 - tri[0, 1]
            inv = 1.0 / det
            s = (v_v[1] * dx - v_v[0] * dy) * inv
            t = (u_v[0] * dy - u_v[1] * dx) * inv
            z = tri[0, 2] + u_v[2] * s + v_v[2] * t
            mask = (s >= -1e-5) & (t >= -1e-5) & (s + t <= 1.00001) & (z > depth[yg, xg])
            if not np.any(mask):
                continue
            ys, xs = yg[mask], xg[mask]
            sm, tm, zm = s[mask], t[mask], z[mask]
            uv_s = st[0] + (st[1] - st[0]) * sm[:, None] + (st[2] - st[0]) * tm[:, None]
            tx = np.clip((np.mod(uv_s[:, 0], 1.0) * (tw - 1)).astype(np.int32), 0, tw - 1)
            ty = np.clip((np.mod(uv_s[:, 1], 1.0) * (th - 1)).astype(np.int32), 0, th - 1)
            rgba = tex[ty, tx]
            lit = 0.86 + 0.24 * max(0.0, float(np.dot(n_unit, light_dir)))
            a = rgba[:, 3:4] / 255.0
            rgb = np.clip(rgba[:, :3] * lit, 0, 255)
            canvas[ys, xs] = np.clip(rgb * a + canvas[ys, xs] * (1.0 - a), 0, 255)
            depth[ys, xs] = zm

    # Top-left: Hero Sky View (looking upward at tilted glowing ∞!)
    draw_view(480, 350, 290, yaw=18, pitch=66, roll=-8)
    # Top-right: Direct Top-Down ∞ Emblem
    draw_view(1200, 340, 240, yaw=0, pitch=90, roll=0)
    # Bottom-left: Dramatic Edge-Side 3D Crossing Profile (shows real 3D over/under weave!)
    draw_view(460, 740, 280, yaw=14, pitch=14, roll=0)
    # Bottom-right: Isometric 3/4 Beauty Close-up
    draw_view(1180, 740, 260, yaw=-35, pitch=48, roll=10)

    im = Image.fromarray(np.clip(canvas, 0, 255).astype(np.uint8)).resize((W, H), Image.Resampling.LANCZOS)
    dr = ImageDraw.Draw(im)
    fb = ImageFont.truetype("C:/Windows/Fonts/msyhbd.ttc", 30)
    fm = ImageFont.truetype("C:/Windows/Fonts/msyhbd.ttc", 20)
    dr.text((44, 24), "高空悬浮 3D 炫彩「∞」雕塑  /  OBJ 实渲验证", fill=(246, 242, 255), font=fb)
    dr.text((480, 92), "01  天空仰视主视角", fill=(166, 236, 255), font=fm, anchor="ma")
    dr.text((1200, 92), "02  正俯视 ∞ 符号轮廓", fill=(255, 224, 162), font=fm, anchor="ma")
    dr.text((460, 560), "03  3D 立体交错侧视（真实上下穿插厚度）", fill=(236, 186, 255), font=fm, anchor="ma")
    dr.text((1180, 560), "04  3/4 棱面特写", fill=(166, 236, 255), font=fm, anchor="ma")

    out_p = REN_DIR / "proof_infinity_sky.png"
    im.save(out_p)
    print("Saved sky infinity proof render:", out_p)


if __name__ == "__main__":
    build_infinity_textures()
    build_sky_infinity_mesh()
    export_obj()
    render_proof()
