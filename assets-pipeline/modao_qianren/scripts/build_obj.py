"""Build the High-Poly Polygonal OBJ Edition & NeoForge 1.21.1 Dual-Channel Assets of Thousand Demon Daggers (魔刀千刃).

Outputs under assets-pipeline/modao_qianren/obj/:
- textures/modao_body.png           (1024x1024 opaque matte-black grip, guard & pale-blue demon-rune spine)
- textures/modao_blade.png          (1024x1024 translucent amethyst shattered-crystal mosaic atlas)
- textures/modao_scabbard.png       (512x512 opaque dark-purple/charcoal lacquer Tang-dao scabbard)
- modao_qianren_mesh_sword.bbmodel  (Editable Blockbench free-mesh sword project)
- modao_qianren_mesh.bbmodel        (Master editable Blockbench free-mesh project: sword + scabbard + 8 shards)
- models/modao_body.obj/.mtl        (General 3D OBJ: hilt, flat octagonal guard & diagonal black spine)
- models/modao_blade.obj/.mtl       (General 3D OBJ: double-beveled translucent crystal Tang-dao blade)
- models/modao_scabbard.obj/.mtl    (General 3D OBJ: beveled octagonal straight Tang-dao scabbard)
- models/modao_shard_01..08.obj/.mtl (General 3D OBJ: 8 distinct faceted crystal dagger-shards)
- neoforge_1.21.1/                  (Ready-to-drop MC 1.21.1 NeoForge assets + ZIP)
- audits/geometry_audit.json        (Watertight, normal, UV, area & triangle-budget verification report)
"""
from __future__ import annotations

import base64
import io
import json
import math
import uuid
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

import numpy as np
from PIL import Image, ImageDraw
from crystal_material import crystal_face, paint_shards

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "obj"
TEX_DIR = OUT / "textures"
OBJ_DIR = OUT / "models"
NEO_DIR = OUT / "neoforge_1.21.1"
NAMESPACE = "modao_qianren"

for d in (TEX_DIR, OBJ_DIR, NEO_DIR, OUT / "renders", OUT / "audits"):
    d.mkdir(parents=True, exist_ok=True)


def uid(tag: str) -> str:
    return str(uuid.uuid5(uuid.NAMESPACE_DNS, f"modao_qianren.mesh.{tag}"))


def unit(v: np.ndarray) -> np.ndarray:
    n = np.linalg.norm(v, axis=-1, keepdims=True)
    return np.divide(v, np.maximum(n, 1e-12))


# ---------------------------------------------------------------------------
# 1. High-resolution crisp procedural textures (no blurry upscaling!)
# ---------------------------------------------------------------------------
SPINE_START, SPINE_END = -3.62, 7.55

def make_body_texture_hq() -> Image.Image:
    """1024x1024 opaque texture:
    - [0..512, 0..512]     : Matte-black straight Tang-dao grip parallel wrap bands (12 angled bands)
    - [512..1024, 0..512]  : Dark gunmetal beveled guard, pommel & collar metal
    - [0..512, 512..1024]  : Jet-black diagonal spine side faces (+X/-X) with crisp pale ice-blue
                             stylized demon eye, serrated fang mouth & flowing ribbons (matching V9 + photo!)
    - [512..1024, 512..1024]: Matte-black blade spine & beveled edge steel
    """
    W = 1024
    img = Image.new("RGBA", (W, W), (22, 24, 30, 255))
    dr = ImageDraw.Draw(img)

    # The leather wrap follows the same twelve turns as the underlying mesh.
    # Each turn occupies exactly 40 rows. Keep the fold flush at the two ferrules.
    for y in range(512):
        j = (y-16) % 40
        value = 25 + 6 * math.sin(math.pi*j/40.) + 4 * math.exp(-((j-6)/4)**2)
        if j in (39,0,1):
            value = 10
        elif j == 3:
            value = 51
        for k in range(8):
            shade = 1.0 if k % 2 == 0 else (1.33 if k in (1,5) else .73)
            v = int(value * shade)
            dr.line([(16+k*60,y),(75+k*60,y)], fill=(v,v+1,v+5,255))

    # Machined dark steel. Narrow polished bevels bound the octagonal guard.
    rng = np.random.default_rng(34)
    for y in range(512):
        t = (y - 16) / 480
        edge = min(t,1-t)
        value = 29 + 6*math.cos(t*math.pi) + 41*math.exp(-((edge-.116)/.021)**2)
        value -= 15*math.exp(-((edge-.177)/.022)**2)
        for k in range(8):
            v = int(value * (1.0,1.32,1.10,.78,1.,1.32,1.10,.78)[k]+rng.uniform(-1.4,1.4))
            dr.line([(512+64*k,y),(575+64*k,y)],fill=(v,v+3,v+10,255))

    # Work in the physical side elevation (one blade width is 100 units).
    # Turn the engraving into atlas space only after drawing it, so the eye
    # and the four teeth keep their proportions on either face of the sword.
    span = (SPINE_END-SPINE_START) / 2.08 * 100.
    aa = 6
    tile = Image.new('RGBA',(round(span*aa),100*aa))
    ink = ImageDraw.Draw(tile)
    for j in range(100*aa):
        t = j/(100*aa)
        v = round(18 + 11*(1-t) + 17*math.exp(-((t-.055)/.032)**2) - 8*math.exp(-((t-.94)/.045)**2))
        ink.line([(0,j),(tile.width,j)],fill=(v,v+1,v+8,255))
    def sweep(knots, shade=(143,168,200,255), jagged=False):
        # Variable-width strokes with tapered ends, smooth at shared knots.
        points = np.asarray(knots,dtype=float)
        if not jagged:
            pad = np.pad(points, ((1,1),(0,0)), mode='edge')
            pts = []
            for i in range(len(points)-1):
                a,b,c,d = pad[i:i+4]
                for t in np.arange(16)/16.:
                    pts.append(b+.5*t*((c-a)+t*((2*a-5*b+4*c-d)+t*(-a+3*b-3*c+d))))
            points = np.asarray(pts+[points[-1]])
        xy = points[:,:2]
        tan = np.gradient(xy,axis=0)
        normal = np.column_stack((-tan[:,1],tan[:,0])) / np.maximum(.001,np.linalg.norm(tan,axis=1)[:,None])
        h = normal * np.maximum(.05,points[:,2:3]) * .5
        for shift,scale,col in [(1.45,1.19,(9,12,20,255)),(0,1.,shade),(-.85,.40,(178,195,217,255))]:
            stripe = np.vstack((xy+h*scale,(xy-h*scale)[::-1]))+[0,shift]
            ink.polygon([tuple(q) for q in np.rint(stripe*aa).astype(int)],fill=col)
    # Brow, eye and a fine slash in the iris.
    sweep([(-3,42,7),(24,44,8),(43,40,6),(60,28,5),(81,23,5),(98,2,4),(101,-3,3)])
    sweep([(39,41,5),(59,60,6),(82,53,5),(96,29,4),(100,-3,3)])
    sweep([(71,25,.6),(66,40,7),(67,59,1)])
    sweep([(-3,70,9),(22,70,9),(50,62,5),(78,60,3),(99,55,.3)])
    sweep([(-3,21,6),(28,28,6),(46,20,5),(56,-3,5)])
    sweep([(-2,95,5),(21,83,4),(45,84,5),(64,75,1)])
    # Swept jaw with teeth cut across the inside of its curve.
    sweep([(130,-3,5),(129,10,5),(119,14,5),(134,20,5),(121,26,5),(135,32,5),(118,37,5),(129,43,5),(111,46,4),(118,51,4),(100,56,2)],jagged=True)
    sweep([(159,-3,7),(152,22,6),(136,40,5),(114,53,4),(97,56,.2)])
    # Follow the actual S-shaped joint. Fade to a fine point before the tip.
    sweep([(77,87,.1),(93,74,6),(140,68,7),(181,51,6),(204,28,5),(215,-3,4)])
    sweep([(78,87,3),(122,84,6),(158,81,6),(201,61,5),(238,43,4),(278,36,.2)])
    sweep([(207,57,.2),(254,40,5),(294,35,8),(342,31,7),(376,19,6),(401,-3,3)])
    sweep([(289,0,1),(316,14,3),(350,16,.2)], (92,111,146,255))
    atlas = tile.transpose(Image.Transpose.ROTATE_90).resize((512,512),Image.Resampling.LANCZOS)
    img.paste(atlas,(0,512))

    # --- Quadrant 4: Solid black spine edge & dark bevel steel [512..1024, 512..1024] ---
    dr.rectangle([512, 512, 1023, 1023], fill=(19, 21, 28, 255))
    for x in range(512, 1024):
        t = 1.0 - abs((x - 768) / 256.0)
        v = int(19 + 24 * (t ** 2))
        dr.line([(x, 512), (x, 1023)], fill=(v, int(v * 1.06), int(v * 1.22), 255))

    return img


BLADE_SPAN = 42.4399 - 0.05


def make_blade_texture_hq(shards) -> Image.Image:
    """Match UV [4, 508] x [8, 1016] to the real blade. Pad for mip levels."""
    rgba = np.full((1024, 1024, 4), [85, 40, 142, 228], np.uint8)
    face = crystal_face(504, 1008, BLADE_SPAN / 2.08)
    rgba[:, :512] = np.pad(face, ((8, 8), (4, 4), (0, 0)), mode='edge')
    paint_shards(rgba, shards)
    return Image.fromarray(rgba)


def make_scabbard_texture_hq() -> Image.Image:
    """512x512 opaque matte dark-purple/charcoal lacquer Tang-dao scabbard + dark gunmetal fittings."""
    W = 512
    img = Image.new("RGBA", (W, W), (28, 22, 38, 255))
    dr = ImageDraw.Draw(img)
    # Left half [0..256]: dark-purple matte lacquer body
    for x in range(256):
        d = abs(x - 127.5) / 127.5
        r = int(42 - 18 * d)
        g = int(32 - 14 * d)
        b = int(58 - 22 * d)
        dr.line([(x, 0), (x, 511)], fill=(r, g, b, 255))
    # Subtle lacquer highlight band
    for x in range(62, 92):
        t = 1.0 - abs(x - 77) / 15.0
        dr.line([(x, 0), (x, 511)], fill=(int(42 + 16 * t), int(32 + 14 * t), int(58 + 24 * t), 255))
    # Right half [256..512]: brushed dark gunmetal fittings
    dr.rectangle([256, 0, 511, 511], fill=(38, 42, 52, 255))
    for k in range(18):
        v = int(72 - k * 1.8)
        dr.rectangle([256 + k, k, 511 - k, 511 - k], outline=(v, int(v * 1.05), int(v * 1.18), 255))
    dr.line([(260, 170), (508, 170)], fill=(18, 20, 26, 255), width=4)
    dr.line([(260, 176), (508, 176)], fill=(78, 86, 102, 255), width=3)
    dr.line([(260, 340), (508, 340)], fill=(18, 20, 26, 255), width=4)
    dr.line([(260, 346), (508, 346)], fill=(78, 86, 102, 255), width=3)
    return img


# ---------------------------------------------------------------------------
# 2. Clean Closed Polygonal Mesh Builders (strictly outward winding & clean UVs!)
# ---------------------------------------------------------------------------
def ensure_outward_closed(pos: np.ndarray, faces: np.ndarray) -> np.ndarray:
    """Verify signed volume of closed mesh; flip winding if negative so all normals point outward."""
    v0 = pos[faces[:, 0]]
    v1 = pos[faces[:, 1]]
    v2 = pos[faces[:, 2]]
    vol6 = np.sum(np.einsum("ij,ij->i", v0, np.cross(v1, v2)))
    if vol6 < 0:
        return faces[:, [0, 2, 1]].copy()
    return faces


def oct_ring(rx: float, rz: float, chamfer: float = 0.28) -> np.ndarray:
    """8-vertex CCW octagon in XZ plane (looking from +Y down -> CCW around +Y gives outward side normals)."""
    cx = rx * (1.0 - chamfer)
    cz = rz * (1.0 - chamfer)
    pts = [
        ( rx,  cz), ( cx,  rz), (-cx,  rz), (-rx,  cz),
        (-rx, -cz), (-cx, -rz), ( cx, -rz), ( rx, -cz),
    ]
    return np.asarray(pts, dtype=np.float64)


def loft_rings(rings_xz: list[np.ndarray], ys: list[float],
               u_range: tuple[float, float], v_range: tuple[float, float],
               cap_bottom: bool = True, cap_top: bool = True) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Loft a sequence of equal-count closed XZ rings along Y into a watertight triangulated mesh."""
    n_r = len(rings_xz)
    n_p = len(rings_xz[0])
    pos = []
    uv = []
    faces = []
    y_min, y_max = min(ys), max(ys)
    y_span = max(y_max - y_min, 1e-6)
    u0, u1 = u_range
    v0, v1 = v_range

    # Duplicate seam vertex (n_p + 1 per ring) for clean UV wrapping
    for r_idx, (ring, y) in enumerate(zip(rings_xz, ys)):
        vf = v1 - ((y - y_min) / y_span) * (v1 - v0)  # top=v0, bottom=v1
        for k in range(n_p + 1):
            x, z = ring[k % n_p]
            uf = u0 + (k / n_p) * (u1 - u0)
            pos.append([x, y, z])
            uv.append([uf, vf])

    stride = n_p + 1
    for r in range(n_r - 1):
        for k in range(n_p):
            a = r * stride + k
            b = a + 1
            c = (r + 1) * stride + k + 1
            d = (r + 1) * stride + k
            faces.append([a, b, c])
            faces.append([a, c, d])

    if cap_bottom:
        ci = len(pos)
        pos.append([0.0, ys[0], 0.0])
        uv.append([(u0 + u1) * 0.5, v1])
        for k in range(n_p):
            faces.append([ci, k + 1, k])
    if cap_top:
        ci = len(pos)
        pos.append([0.0, ys[-1], 0.0])
        uv.append([(u0 + u1) * 0.5, v0])
        base = (n_r - 1) * stride
        for k in range(n_p):
            faces.append([ci, base + k, base + k + 1])

    pos_a = np.asarray(pos, dtype=np.float64)
    uv_a = np.asarray(uv, dtype=np.float64)
    faces_a = ensure_outward_closed(pos_a, np.asarray(faces, dtype=np.int32))
    return pos_a, uv_a, faces_a


def build_hilt_mesh_parts() -> list[tuple[str, str, str, np.ndarray, np.ndarray, np.ndarray]]:
    """Build opaque body meshes: pommel, sculpted 12-band grip, collar, beveled octagonal guard, & diagonal black demon-spine."""
    parts = []

    # 1) Pommel cap (Y = -14.0 .. -12.65)
    ys_p = [-14.0, -13.85, -13.10, -12.95, -12.65]
    rs_p = [
        oct_ring(0.56, 0.86, 0.30),
        oct_ring(0.68, 1.00, 0.28),
        oct_ring(0.68, 1.00, 0.28),
        oct_ring(0.60, 0.90, 0.28),
        oct_ring(0.63, 0.94, 0.28),
    ]
    p, uv, f = loft_rings(rs_p, ys_p, (530.0, 990.0), (20.0, 240.0))
    parts.append(("00_body", "pommel", "metal", p, uv, f))

    # The slanted joints have a shallow lip. The first and last rings
    # flatten against the caps so there is no slit through the grip.
    y0, y1, turns = -12.65, -5.13, 12
    step = (y1-y0)/turns
    ys_g, rs_g = [], []
    for i in range(turns):
        for t,rx,rz in [(0,.572,.883),(.072,.592,.903),(.89,.596,.907),(.97,.58,.888)]:
            ys_g.append(y0+(i+t)*step)
            rs_g.append(oct_ring(rx,rz,.32))
    ys_g.append(y1)
    rs_g.append(oct_ring(.572,.883,.32))
    p, uv, f = loft_rings(rs_g, ys_g, (16.,496.),(16.,496.))
    roll = np.clip(np.minimum(p[:,1]-y0,y1-p[:,1])/step,0.,1.)
    p[:,1] -= .221 * roll * p[:,2]
    parts.append(("00_body","grip_bands","leather",p,uv,f))

    # Short throat collar, thin octagonal guard and close-fitting blade socket.
    def fitting(name,ys,sections,chamfer):
        rings = [oct_ring(x,z,chamfer) for x,z in sections]
        p,uv,f = loft_rings(rings,ys,(512.,1023.),(16.,496.))
        parts.append(("00_body",name,"metal",p,uv,f))
    fitting("hilt_collar",[-5.13,-5.04,-4.65,-4.56],
            [(.60,.926),(.65,.988),(.65,.988),(.61,.95)],.3)
    fitting("guard_plate",[-4.56,-4.465,-4.075,-3.98],
            [(1.22,2.16),(1.33,2.30),(1.33,2.30),(1.22,2.16)],.34)
    fitting("guard_socket",[-3.98,-3.93,-3.69,SPINE_START],
            [(.406,1.074),(.425,1.114),(.395,1.090),(.34,1.046)],.17)

    # Both materials sample this one curve. It eases out of the base,
    # hugs the back for a few inches and turns in at the very end.
    seam_samples = [
        (SPINE_START,1.04),(-1.40,1.04),(.05,1.04),
        (.30,.97),(.62,.78),(1.06,.50),(1.43,.31),(1.85,.18),
        (2.44,.096),(3.82,.013),(4.97,-.052),(5.61,-.13),
        (6.08,-.245),(6.52,-.415),(7.05,-.675),(SPINE_END,-1.03),
    ]

    # Build closed beveled solid prism with planar UV mapping onto Quadrant 3 ([0..512, 512..1024])
    # Cross-section at each Y slice has 4 profile points along Z (spine back, shoulder, front-bevel, front-edge)
    # mirrored on +X and -X so every face is crisp and watertight!
    pos_b = []
    uv_b = []
    faces_b = []

    def black_uv(z_val: float, y_val: float) -> tuple[float, float]:
        u = np.clip((z_val - (-1.04)) / 2.08, 0.0, 1.0) * 510.0 + 1.0
        v = 1022.0 - np.clip((y_val - SPINE_START) / (SPINE_END - SPINE_START), 0.0, 1.0) * 508.0
        return (float(u), float(v))

    # Build explicit double-sided + rim watertight mesh for the black spine wedge:
    # Separate front (+X), back (-X), and perimeter rim vertices so hard-edge normals split crisply!
    n_s = len(seam_samples)
    # Thickness profile: spine Z=-1.04 has x=0.30, tapering smoothly to x=0.25 at diagonal seam edge
    # Outline polygon in (Y, Z) plane (counter-clockwise when viewed from +X):
    # Guard bottom (SPINE_START, -1.04) -> (SPINE_START, +1.04) -> along seam_samples up to (SPINE_END, -1.03) -> down spine back to (-3.30, -1.04)
    # Better: build as a structured strip of quads between spine (Z=-1.04) and seam (Z=z_front) for each Y row!
    def build_profile_panel(y_z_pairs: list[tuple[float, float, float]],
                            x_fn_spine, x_fn_mid, x_fn_front,
                            uv_side_fn, uv_rim_box) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
        """Build a closed double-beveled blade slab over (y, z_back, z_front) stations."""
        # 3 Z columns per station: back (z_b), ridge (z_m), front (z_f)
        # Separate +X face, -X face, back-rim, front-rim, bottom-cap, top-cap for razor-crisp normals!
        V = []
        T = []
        F = []
        ns = len(y_z_pairs)

        def add_v(pt, uvp):
            V.append(pt)
            T.append(uvp)
            return len(V) - 1

        # +X side and -X side grids (ns rows x 3 cols)
        for sign in (+1.0, -1.0):
            grid = []
            for y, zb, zf in y_z_pairs:
                zm = zb + (zf - zb) * 0.62
                row = [
                    add_v([sign * x_fn_spine(y), y, zb], uv_side_fn(zb, y)),
                    add_v([sign * x_fn_mid(y),   y, zm], uv_side_fn(zm, y)),
                    add_v([sign * x_fn_front(y), y, zf], uv_side_fn(zf, y)),
                ]
                grid.append(row)
            for i in range(ns - 1):
                for j in range(2):
                    a, b = grid[i][j], grid[i][j + 1]
                    c, d = grid[i + 1][j + 1], grid[i + 1][j]
                    if sign > 0:
                        F.append([a, d, c])
                        F.append([a, c, b])
                    else:
                        F.append([a, b, c])
                        F.append([a, c, d])

        # Back rim (along zb) & Front rim (along zf)
        ru0, rv0, ru1, rv1 = uv_rim_box
        y_min_p, y_max_p = y_z_pairs[0][0], y_z_pairs[-1][0]
        yspan = max(y_max_p - y_min_p, 1e-6)
        for is_front in (False, True):
            r_pos = []
            r_neg = []
            for y, zb, zf in y_z_pairs:
                zv = zf if is_front else zb
                xv = x_fn_front(y) if is_front else x_fn_spine(y)
                vv = rv1 - ((y - y_min_p) / yspan) * (rv1 - rv0)
                r_pos.append(add_v([+xv, y, zv], (ru1, vv)))
                r_neg.append(add_v([-xv, y, zv], (ru0, vv)))
            for i in range(ns - 1):
                if is_front:
                    F.append([r_pos[i], r_pos[i + 1], r_neg[i + 1]])
                    F.append([r_pos[i], r_neg[i + 1], r_neg[i]])
                else:
                    F.append([r_pos[i], r_neg[i + 1], r_pos[i + 1]])
                    F.append([r_pos[i], r_neg[i], r_neg[i + 1]])

        # Bottom cap (i=0) and Top cap (i=ns-1)
        for is_top in (False, True):
            idx = ns - 1 if is_top else 0
            y, zb, zf = y_z_pairs[idx]
            zm = zb + (zf - zb) * 0.62
            p_pts = [
                add_v([+x_fn_spine(y), y, zb], (ru1, rv0)),
                add_v([+x_fn_mid(y),   y, zm], (ru1, (rv0 + rv1) * 0.5)),
                add_v([+x_fn_front(y), y, zf], (ru1, rv1)),
            ]
            n_pts = [
                add_v([-x_fn_spine(y), y, zb], (ru0, rv0)),
                add_v([-x_fn_mid(y),   y, zm], (ru0, (rv0 + rv1) * 0.5)),
                add_v([-x_fn_front(y), y, zf], (ru0, rv1)),
            ]
            for j in range(2):
                if is_top:
                    F.append([p_pts[j], n_pts[j], n_pts[j + 1]])
                    F.append([p_pts[j], n_pts[j + 1], p_pts[j + 1]])
                else:
                    F.append([p_pts[j], n_pts[j + 1], n_pts[j]])
                    F.append([p_pts[j], p_pts[j + 1], n_pts[j + 1]])

        Va = np.asarray(V, dtype=np.float64)
        Ta = np.asarray(T, dtype=np.float64)
        Fa = ensure_outward_closed(Va, np.asarray(F, dtype=np.int32))
        return Va, Ta, Fa

    black_stations = [(y, -1.04, zf) for y, zf in seam_samples]
    p_bs, uv_bs, f_bs = build_profile_panel(
        black_stations,
        x_fn_spine=lambda y: 0.30,
        x_fn_mid=lambda y: 0.31,
        x_fn_front=lambda y: 0.25,
        uv_side_fn=black_uv,
        uv_rim_box=(540.0, 540.0, 990.0, 990.0),
    )
    parts.append(("00_body", "black_demon_spine", "metal", p_bs, uv_bs, f_bs))

    return parts, seam_samples, build_profile_panel


def build_blade_mesh_parts(seam_samples, build_profile_panel) -> list[tuple[str, str, str, np.ndarray, np.ndarray, np.ndarray]]:
    """Build translucent amethyst crystal Tang-dao blade fitting seamlessly against black_demon_spine!

    Extended +1/3 longer (total blade length 46.3 units: Y = -3.85 .. +42.45, blade-to-hilt ~5.0:1!),
    strictly parallel straight spine (Z=-1.04) and cutting edge (Z=+1.04) above the wedge to 40.36,
    with razor-sharp double-beveled Tang-dao cross-section and 45° straight-bevel tip (Y=40.36..42.45)!
    """
    # One hundredth of a unit at the back of each section is
    # kept inside the black bevel. No light can enter between the two solids.
    stations = [(y,max(-1.04,z-.01),1.04) for y,z in seam_samples if y >= .05] + [

        (12.55, -1.04,  1.04),
        (19.50, -1.04,  1.04),
        (26.45, -1.04,  1.04),
        (33.40, -1.04,  1.04),
        (40.36, -1.04,  1.04),  # start of straight 45° Tang-dao chisel tip bevel
        (41.40, -1.04,  0.00),
        (42.4399, -1.04, -1.0399),  # razor-sharp Tang-dao tip corner at spine (+1/3 longer!)
    ]

    def blade_uv(z_val: float, y_val: float) -> tuple[float, float]:
        # Left half of 1024x1024 atlas: U in [4..508] (spine=4 -> bright beveled cutting edge=508)
        u = np.clip((z_val - (-1.04)) / 2.08, 0.0, 1.0) * 504.0 + 4.0
        # Map full 42.4-unit crystal blade smoothly along V in [8..1016]
        v = 1016.0 - np.clip((y_val - 0.05) / BLADE_SPAN, 0.0, 1.0) * 1008.0
        return (float(u), float(v))

    # Slight authentic Tang-dao distal taper across the extended 42.4-unit blade
    def taper(y: float) -> float:
        return 1.0 - 0.26 * np.clip((y - 5.60) / 36.85, 0.0, 1.0)

    p, uv, f = build_profile_panel(
        stations,
        x_fn_spine=lambda y: 0.21 * taper(y),
        x_fn_mid=lambda y: 0.24 * taper(y),
        x_fn_front=lambda y: 0.025,
        uv_side_fn=blade_uv,
        uv_rim_box=(476.0, 8.0, 508.0, 1016.0),
    )
    return [("01_blade", "crystal_blade", "blade", p, uv, f)]


def build_scabbard_mesh_parts() -> list[tuple[str, str, str, np.ndarray, np.ndarray, np.ndarray]]:
    """Straight beveled octagonal matte dark-purple/charcoal Tang-dao scabbard matching +1/3 longer blade."""
    parts = []
    # Throat collar (Y = -3.85 .. -2.45)
    p, uv, f = loft_rings(
        [oct_ring(0.62, 1.38, 0.28), oct_ring(0.66, 1.42, 0.28), oct_ring(0.66, 1.42, 0.28), oct_ring(0.60, 1.36, 0.28)],
        [-3.85, -3.70, -2.60, -2.45], (268.0, 500.0), (16.0, 160.0)
    )
    parts.append(("02_scabbard", "scabbard_throat", "scabbard", p, uv, f))

    # Main straight lacquer body (Y = -2.45 .. 41.20)
    p, uv, f = loft_rings(
        [oct_ring(0.56, 1.30, 0.30), oct_ring(0.56, 1.30, 0.30)],
        [-2.45, 41.20], (16.0, 240.0), (16.0, 496.0)
    )
    parts.append(("02_scabbard", "scabbard_body", "scabbard", p, uv, f))

    # Mid suspension band (鞘环, Y = 10.20 .. 11.55)
    p, uv, f = loft_rings(
        [oct_ring(0.60, 1.36, 0.28), oct_ring(0.65, 1.41, 0.28), oct_ring(0.65, 1.41, 0.28), oct_ring(0.60, 1.36, 0.28)],
        [10.20, 10.35, 11.40, 11.55], (268.0, 500.0), (180.0, 330.0)
    )
    parts.append(("02_scabbard", "scabbard_band", "scabbard", p, uv, f))

    # Tang-dao end chape (鞘尾, Y = 41.20 .. 43.00)
    p, uv, f = loft_rings(
        [oct_ring(0.60, 1.36, 0.28), oct_ring(0.65, 1.41, 0.28), oct_ring(0.65, 1.41, 0.28), oct_ring(0.54, 1.24, 0.32)],
        [41.20, 41.35, 42.80, 43.00], (268.0, 500.0), (350.0, 496.0)
    )
    parts.append(("02_scabbard", "scabbard_chape", "scabbard", p, uv, f))
    return parts


def make_faceted_shard(poly_yz: list[tuple[float, float]], half_thick: float,
                       u_box: tuple[float, float, float, float]) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Create a closed double-faceted 3D crystal dagger-shard from a CCW 2D polygon in (Y, Z).

    Each shard has two raised crystal apex peaks (+X and -X) and sharp thin bevel perimeter edges,
    so it catches light like a razor-sharp faceted amethyst crystal fragment from EVERY 3D angle!
    """
    pts = np.asarray(poly_yz, dtype=np.float64)
    # Center at (0, 0)
    pts -= pts.mean(axis=0, keepdims=True)
    n = len(pts)
    ymin, zmin = pts.min(axis=0)
    ymax, zmax = pts.max(axis=0)
    yspan = max(ymax - ymin, 1e-6)
    zspan = max(zmax - zmin, 1e-6)
    u0, v0, u1, v1 = u_box

    def map_uv(y, z):
        u = u0 + ((z - zmin) / zspan) * (u1 - u0)
        v = v1 - ((y - ymin) / yspan) * (v1 - v0)
        return [float(u), float(v)]

    edge_thick = half_thick * 0.16
    V = []
    T = []
    F = []

    # +X facet fan (center peak at +half_thick, perimeter at +edge_thick)
    c_pos = len(V)
    V.append([+half_thick, 0.0, 0.0])
    T.append(map_uv(0.,0.))
    ring_pos = []
    for y, z in pts:
        ring_pos.append(len(V))
        V.append([+edge_thick, float(y), float(z)])
        T.append(map_uv(y, z))

    # -X facet fan
    c_neg = len(V)
    V.append([-half_thick, 0.0, 0.0])
    T.append(map_uv(0.,0.))
    ring_neg = []
    for y, z in pts:
        ring_neg.append(len(V))
        V.append([-edge_thick, float(y), float(z)])
        T.append(map_uv(y, z))

    for i in range(n):
        j = (i + 1) % n
        F.append([c_pos, ring_pos[j], ring_pos[i]])
        F.append([c_neg, ring_neg[i], ring_neg[j]])
        # Sharp bevel rim quad
        F.append([ring_pos[i], ring_pos[j], ring_neg[j]])
        F.append([ring_pos[i], ring_neg[j], ring_neg[i]])

    Va = np.asarray(V, dtype=np.float64)
    Ta = np.asarray(T, dtype=np.float64)
    Fa = ensure_outward_closed(Va, np.asarray(F, dtype=np.int32))
    return Va, Ta, Fa


def build_8_shards() -> list[tuple[str, np.ndarray, np.ndarray, np.ndarray]]:
    """8 distinct razor-sharp faceted amethyst crystal shards (sized cleanly in Blockbench units ~2.5..5.2)."""
    specs = [
        ("shard_01", [(-2.4, -0.35), (-1.2, 0.72), (1.0, 0.58), (2.7, -0.10), (0.6, -0.65)], 0.24, (530, 30, 740, 260)),
        ("shard_02", [(-1.8, -0.80), (-0.4, 0.95), (1.7, 0.65), (2.0, -0.45), (0.2, -1.05)], 0.26, (760, 30, 990, 260)),
        ("shard_03", [(-2.2, -0.55), (-1.6, 0.68), (2.5, 0.05)], 0.22, (530, 280, 740, 510)),
        ("shard_04", [(-2.1, -0.70), (-1.4, 0.85), (1.9, 0.80), (2.3, -0.40)], 0.23, (760, 280, 990, 510)),
        ("shard_05", [(-2.9, -0.20), (-0.8, 0.42), (3.0, 0.00), (-0.8, -0.42)], 0.20, (530, 530, 740, 760)),
        ("shard_06", [(-1.9, 0.0), (0.0, 1.05), (1.9, 0.0), (0.0, -1.05)], 0.25, (760, 530, 990, 760)),
        ("shard_07", [(-2.0, -0.60), (-0.6, 0.88), (1.4, 0.92), (2.2, 0.05), (0.9, -0.85)], 0.24, (530, 780, 740, 1000)),
        ("shard_08", [(-2.2, -0.85), (-2.2, 0.85), (0.8, 0.85), (2.6, -0.85)], 0.23, (760, 780, 990, 1000)),
    ]
    return [(name, *make_faceted_shard(poly, th, ubox)) for name, poly, th, ubox in specs]


# ---------------------------------------------------------------------------
# 3. OBJ, MTL, Blockbench .bbmodel & NeoForge 1.21.1 Exporters
# ---------------------------------------------------------------------------
def write_obj_and_mtl(obj_path: Path, mtl_path: Path, mtl_name: str, tex_ref: str,
                      meshes: list[tuple[str, np.ndarray, np.ndarray, np.ndarray]],
                      tex_size: int, emissive: bool, neoforge_mode: bool):
    """Write triangulated OBJ + MTL with crisp split/crease vertex normals."""
    ka = "1 1 1" if emissive else "0 0 0"
    mtl_lines = [
        f"newmtl {mtl_name}",
        f"Ka {ka}",
        "Kd 1 1 1",
        "Ks 0 0 0",
        "d 1",
    ]
    if not neoforge_mode:
        mtl_lines.append("illum 1")
    mtl_lines.append(f"map_Kd {tex_ref}")
    if emissive and not neoforge_mode:
        mtl_lines.append("Ke 1 1 1")
        mtl_lines.append(f"map_Ke {tex_ref}")
    mtl_path.write_text("\n".join(mtl_lines) + "\n", encoding="ascii")

    offset = np.array([8.0, 0.0, 8.0]) if neoforge_mode else np.array([0.0, 0.0, 0.0])
    scale = 1.0 / 16.0 if neoforge_mode else 1.0

    lines = [f"mtllib {mtl_path.name}"]
    nv = nt = nn = 1
    for mname, pos, uv, faces in meshes:
        lines.append(f"g {mname}")
        lines.append(f"usemtl {mtl_name}")
        pos_out = (pos + offset) * scale
        for row in pos_out:
            lines.append(f"v {row[0]:.8f} {row[1]:.8f} {row[2]:.8f}")
        for u, v in uv:
            # General OBJ uses bottom-left V (1 - v/W); NeoForge with flip_v=false uses top-left (v/W)!
            u_norm = u / tex_size
            v_norm = (v / tex_size) if neoforge_mode else (1.0 - v / tex_size)
            lines.append(f"vt {u_norm:.8f} {v_norm:.8f}")

        tri = pos[faces]
        facen = unit(np.cross(tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0]))
        near = [[] for _ in range(len(pos))]
        for r, tri_ids in enumerate(faces):
            for k in tri_ids:
                near[k].append(r)
        # Sharp crease split (> ~40°) so Tang-dao bevels, guard chamfers & crystal facets stay razor-crisp!
        thresh = .99999 if mname.startswith("shard_") else .78
        normtable = {}
        flines = []
        for r, tri_ids in enumerate(faces):
            idx_s = []
            for k in tri_ids:
                sel = facen[near[k]]
                nrm = tuple(unit(sel[(sel @ facen[r]) > thresh].sum(axis=0)).round(7))
                ni = normtable.setdefault(nrm, nn + len(normtable))
                idx_s.append(f"{nv + k}/{nt + k}/{ni}")
            flines.append("f " + " ".join(idx_s))
        for nrm in normtable:
            lines.append(f"vn {nrm[0]:.7f} {nrm[1]:.7f} {nrm[2]:.7f}")
        lines.extend(flines)
        nv += len(pos)
        nt += len(pos)
        nn += len(normtable)

    obj_path.write_text("\n".join(lines) + "\n", encoding="ascii")


def encode_bb_free_tex(name: str, img: Image.Image, idx: int) -> dict:
    buf = io.BytesIO()
    img.save(buf, "PNG")
    return {
        "name": f"{name}.png",
        "folder": "",
        "namespace": NAMESPACE,
        "id": str(idx),
        "width": img.width,
        "height": img.height,
        "uv_width": img.width,
        "uv_height": img.height,
        "visible": True,
        "uuid": uid(f"tex.{name}"),
        "internal": True,
        "saved": True,
        "render_mode": "default",
        "render_sides": "front",
        "source": "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode("ascii"),
    }


def write_bb_free_model(out_path: Path, label: str,
                        grouped: list[tuple[str, str, int, np.ndarray, np.ndarray, np.ndarray]],
                        textures: list[dict]):
    """Write editable Blockbench 5.0 free-mesh .bbmodel with embedded textures."""
    els = []
    grps = []
    tree = []
    for gi, gname in enumerate(dict.fromkeys(x[0] for x in grouped)):
        gu = uid(f"grp.{label}.{gname}")
        grps.append({"name": gname, "uuid": gu, "origin": [0, 0, 0], "children": [], "color": gi % 8, "isOpen": gi < 2})
        branch = {"uuid": gu, "children": [], "isOpen": gi < 2}
        tree.append(branch)
        for g, mname, tex_i, p, uv, f in grouped:
            if g != gname:
                continue
            mu = uid(f"mesh.{label}.{mname}")
            branch["children"].append(mu)
            keys = [f"v{j:04x}" for j in range(len(p))]
            vv = dict(zip(keys, p.round(6).tolist()))
            faces_dict = {
                f"f{k:04x}": {
                    "vertices": [keys[j] for j in row],
                    "uv": {keys[j]: uv[j].round(3).tolist() for j in row},
                    "texture": tex_i,
                }
                for k, row in enumerate(f)
            }
            els.append({
                "type": "mesh",
                "uuid": mu,
                "name": mname,
                "color": gi % 8,
                "origin": [0, 0, 0],
                "rotation": [0, 0, 0],
                "vertices": vv,
                "faces": faces_dict,
                "export": True,
                "visibility": True,
                "shading": "flat",
            })
    doc = {
        "meta": {"format_version": "5.0", "model_format": "free", "box_uv": False},
        "name": label,
        "resolution": {"width": 1024, "height": 1024},
        "elements": els,
        "groups": grps,
        "outliner": tree,
        "textures": textures,
    }
    out_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")


def neoforge_sword_display() -> dict:
    # Grip remains anchored at Y=-9.0 while blade extends +1/3 longer to Y=+42.45 (56.45 units total!)
    return {
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 7.2, 1.0], "scale": [0.58, 0.58, 0.58]},
        "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 7.2, 1.0], "scale": [0.58, 0.58, 0.58]},
        "firstperson_righthand": {"rotation": [-12, 12, 8], "translation": [1.8, 4.6, 0.8], "scale": [0.46, 0.46, 0.46]},
        "firstperson_lefthand": {"rotation": [-12, 12, 8], "translation": [1.8, 4.6, 0.8], "scale": [0.46, 0.46, 0.46]},
        "ground": {"rotation": [0, 0, 45], "translation": [0, 4.0, 0], "scale": [0.30, 0.30, 0.30]},
        "gui": {"rotation": [0, 90, -45], "translation": [-1.2, -1.6, 0], "scale": [0.28, 0.28, 0.28]},
        "head": {"rotation": [0, 90, -45], "translation": [0, 12.0, 0], "scale": [0.48, 0.48, 0.48]},
        "fixed": {"rotation": [0, -90, 45], "translation": [1.2, -1.6, 0], "scale": [0.30, 0.30, 0.30]},
    }


def main():
    body_img = make_body_texture_hq()
    shards = build_8_shards()
    blade_img = make_blade_texture_hq(shards)
    scab_img = make_scabbard_texture_hq()

    body_img.save(TEX_DIR / "modao_body.png")
    blade_img.save(TEX_DIR / "modao_blade.png")
    scab_img.save(TEX_DIR / "modao_scabbard.png")

    body_parts, seam_samples, build_profile_panel = build_hilt_mesh_parts()
    blade_parts = build_blade_mesh_parts(seam_samples, build_profile_panel)
    scab_parts = build_scabbard_mesh_parts()

    # 1) Audit geometry quality (positive volume, zero degenerate tris, UV bounds, counts)
    audit = {"parts": {}, "totals": {}}
    all_named = [(m[1], m[3], m[4], m[5], 1024 if m[2] != "scabbard" else 512) for m in body_parts + blade_parts + scab_parts]
    all_named += [(s[0], s[1], s[2], s[3], 1024) for s in shards]
    total_tris = 0
    total_verts = 0
    for name, pos, uv, faces, tsz in all_named:
        tri = pos[faces]
        cross = np.cross(tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0])
        areas = 0.5 * np.linalg.norm(cross, axis=1)
        vol6 = float(np.sum(np.einsum("ij,ij->i", tri[:, 0], np.cross(tri[:, 1], tri[:, 2]))))
        assert areas.min() > 1e-8, f"Degenerate tri in {name}: {areas.min()}"
        # OBJ vertices along UV seams share a position but use different UVs.
        # After welding positions, every directed edge must have exactly one twin.
        _, ids = np.unique(pos, axis=0, return_inverse=True)
        welded = ids.reshape(-1)[faces]
        edges = np.stack((welded, np.roll(welded, -1, axis=1)), axis=-1).reshape(-1, 2)
        directed = set(map(tuple, edges.tolist()))
        assert len(directed) == len(edges) and all((b, a) in directed for a, b in directed), name
        assert vol6 > 0, f"Inverted winding in {name}: vol6={vol6}"
        assert uv.min() >= 0.0 and uv.max() <= tsz, f"UV out of bounds in {name}"
        audit["parts"][name] = {
            "vertices": int(len(pos)),
            "triangles": int(len(faces)),
            "min_tri_area": round(float(areas.min()), 7),
            "closed_positive_volume": True,
        }
        total_tris += len(faces)
        total_verts += len(pos)
    audit["totals"] = {
        "body_triangles": sum(len(x[5]) for x in body_parts),
        "blade_triangles": sum(len(x[5]) for x in blade_parts),
        "scabbard_triangles": sum(len(x[5]) for x in scab_parts),
        "shards_8_triangles": sum(len(x[3]) for x in shards),
        "grand_total_triangles": total_tris,
        "grand_total_vertices": total_verts,
    }
    (OUT / "audits" / "geometry_audit.json").write_text(json.dumps(audit, indent=2), encoding="utf-8")

    # 2) Write editable Blockbench free-mesh .bbmodel files
    bb_tx = [
        encode_bb_free_tex("modao_body", body_img, 0),
        encode_bb_free_tex("modao_blade", blade_img, 1),
        encode_bb_free_tex("modao_scabbard", scab_img, 2),
    ]
    sword_grouped = [(g, n, 0, p, uv, f) for g, n, _, p, uv, f in body_parts] + [
        (g, n, 1, p, uv, f) for g, n, _, p, uv, f in blade_parts
    ]
    write_bb_free_model(OUT / "modao_qianren_mesh_sword.bbmodel", "modao_qianren_mesh_sword", sword_grouped, bb_tx[:2])

    master_grouped = list(sword_grouped)
    for g, n, _, p, uv, f in scab_parts:
        ps = p.copy()
        ps[:, 2] -= 5.2
        master_grouped.append((g, n, 2, ps, uv, f))
    for idx, (sname, p, uv, f) in enumerate(shards):
        ps = p.copy()
        ps[:, 1] += -10.0 + idx * 5.2
        ps[:, 2] += 5.4
        master_grouped.append(("03_shards", sname, 1, ps, uv, f))
    write_bb_free_model(OUT / "modao_qianren_mesh.bbmodel", "modao_qianren_mesh", master_grouped, bb_tx)

    # 3) Write General-Purpose 3D OBJ + MTL files (for Blender, Maya, Unity, general viewers)
    body_m = [(x[1], x[3], x[4], x[5]) for x in body_parts]
    blade_m = [(x[1], x[3], x[4], x[5]) for x in blade_parts]
    scab_m = [(x[1], x[3], x[4], x[5]) for x in scab_parts]

    write_obj_and_mtl(OBJ_DIR / "modao_body.obj", OBJ_DIR / "modao_body.mtl", "modao_body",
                      "../textures/modao_body.png", body_m, 1024, emissive=False, neoforge_mode=False)
    write_obj_and_mtl(OBJ_DIR / "modao_blade.obj", OBJ_DIR / "modao_blade.mtl", "modao_blade",
                      "../textures/modao_blade.png", blade_m, 1024, emissive=True, neoforge_mode=False)
    write_obj_and_mtl(OBJ_DIR / "modao_scabbard.obj", OBJ_DIR / "modao_scabbard.mtl", "modao_scabbard",
                      "../textures/modao_scabbard.png", scab_m, 512, emissive=False, neoforge_mode=False)
    # Also write a single combined full-sword OBJ (body + blade) for instant drag-and-drop preview!
    combined_mtl = (
        "newmtl modao_body\nKa 0 0 0\nKd 1 1 1\nKs 0 0 0\nd 1\nillum 1\nmap_Kd ../textures/modao_body.png\n\n"
        "newmtl modao_blade\nKa 1 1 1\nKd 1 1 1\nKs 0 0 0\nd 0.82\nillum 1\nmap_Kd ../textures/modao_blade.png\nKe 1 1 1\nmap_Ke ../textures/modao_blade.png\n"
    )
    (OBJ_DIR / "modao_qianren_full.mtl").write_text(combined_mtl, encoding="ascii")
    # Combine body + blade OBJ text cleanly
    write_obj_and_mtl(OBJ_DIR / "_tmp_b.obj", OBJ_DIR / "_tmp_b.mtl", "modao_body",
                      "../textures/modao_body.png", body_m, 1024, emissive=False, neoforge_mode=False)
    write_obj_and_mtl(OBJ_DIR / "_tmp_bl.obj", OBJ_DIR / "_tmp_bl.mtl", "modao_blade",
                      "../textures/modao_blade.png", blade_m, 1024, emissive=True, neoforge_mode=False)
    # Build properly index-offset combined OBJ
    comb_lines = ["mtllib modao_qianren_full.mtl"]
    nv = nt = nn = 1
    for mat_n, mlist in (("modao_body", body_m), ("modao_blade", blade_m)):
        for mname, pos, uv, faces in mlist:
            comb_lines += [f"o {mname}", f"usemtl {mat_n}"]
            for r in pos:
                comb_lines.append(f"v {r[0]:.8f} {r[1]:.8f} {r[2]:.8f}")
            for u, v in uv:
                comb_lines.append(f"vt {u/1024:.8f} {1.0 - v/1024:.8f}")
            tri = pos[faces]
            facen = unit(np.cross(tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0]))
            near = [[] for _ in range(len(pos))]
            for ri, tids in enumerate(faces):
                for k in tids:
                    near[k].append(ri)
            ntab = {}
            fls = []
            for ri, tids in enumerate(faces):
                idx_s = []
                for k in tids:
                    sel = facen[near[k]]
                    nrm = tuple(unit(sel[(sel @ facen[ri]) > 0.78].sum(axis=0)).round(7))
                    ni = ntab.setdefault(nrm, nn + len(ntab))
                    idx_s.append(f"{nv + k}/{nt + k}/{ni}")
                fls.append("f " + " ".join(idx_s))
            for nrm in ntab:
                comb_lines.append(f"vn {nrm[0]:.7f} {nrm[1]:.7f} {nrm[2]:.7f}")
            comb_lines.extend(fls)
            nv += len(pos); nt += len(pos); nn += len(ntab)
    (OBJ_DIR / "modao_qianren_full.obj").write_text("\n".join(comb_lines) + "\n", encoding="ascii")
    for tmp in ("_tmp_b.obj", "_tmp_b.mtl", "_tmp_bl.obj", "_tmp_bl.mtl"):
        (OBJ_DIR / tmp).unlink(missing_ok=True)

    for sname, p, uv, f in shards:
        write_obj_and_mtl(OBJ_DIR / f"modao_{sname}.obj", OBJ_DIR / f"modao_{sname}.mtl", f"modao_{sname}",
                          "../textures/modao_blade.png", [(sname, p, uv, f)], 1024, emissive=True, neoforge_mode=False)

    # 4) Write NeoForge 1.21.1 Dual-Channel Assets (ready to drop into mod resources!)
    neo_mod = NEO_DIR / "assets" / NAMESPACE / "models" / "item"
    neo_tex = NEO_DIR / "assets" / NAMESPACE / "textures" / "item"
    neo_mod.mkdir(parents=True, exist_ok=True)
    neo_tex.mkdir(parents=True, exist_ok=True)

    for tname in ("modao_body.png", "modao_blade.png", "modao_scabbard.png"):
        (neo_tex / tname).write_bytes((TEX_DIR / tname).read_bytes())

    write_obj_and_mtl(neo_mod / "modao_body.obj", neo_mod / "modao_body.mtl", "modao_body",
                      "#0", body_m, 1024, emissive=False, neoforge_mode=True)
    write_obj_and_mtl(neo_mod / "modao_blade.obj", neo_mod / "modao_blade.mtl", "modao_blade",
                      "#1", blade_m, 1024, emissive=True, neoforge_mode=True)
    write_obj_and_mtl(neo_mod / "modao_scabbard.obj", neo_mod / "modao_scabbard.mtl", "modao_scabbard",
                      "#2", scab_m, 512, emissive=False, neoforge_mode=True)
    # Also write hilt-only without the black spine? No, shattered state KEEPS hilt + guard + diagonal black demon-spine!
    # For sheathed state, body (hilt+guard) + scabbard (covering blade!) works cleanly since scabbard encloses blade root!
    # Wait: make a hilt_no_spine OBJ too so sheathed state never pokes black spine outside scabbard!
    hilt_only_m = [(x[1], x[3], x[4], x[5]) for x in body_parts if x[1] != "black_demon_spine"]
    write_obj_and_mtl(neo_mod / "modao_hilt_only.obj", neo_mod / "modao_hilt_only.mtl", "modao_body",
                      "#0", hilt_only_m, 1024, emissive=False, neoforge_mode=True)

    for sname, p, uv, f in shards:
        write_obj_and_mtl(neo_mod / f"modao_{sname}.obj", neo_mod / f"modao_{sname}.mtl", f"modao_{sname}",
                          "#1", [(sname, p, uv, f)], 1024, emissive=True, neoforge_mode=True)
        shard_json = {
            "loader": "neoforge:obj",
            "model": f"{NAMESPACE}:models/item/modao_{sname}.obj",
            "render_type": "minecraft:translucent",
            "automatic_culling": False,
            "shade_quads": False,
            "flip_v": False,
            "emissive_ambient": True,
            "textures": {
                "1": f"{NAMESPACE}:item/modao_blade",
                "particle": f"{NAMESPACE}:item/modao_blade",
            },
        }
        (neo_mod / f"modao_{sname}.json").write_text(json.dumps(shard_json, indent=2) + "\n", encoding="utf-8")

    disp = neoforge_sword_display()
    # Full assembled composite model (solid body + translucent emissive crystal blade)
    full_json = {
        "loader": "neoforge:composite",
        "gui_light": "front",
        "textures": {"particle": f"{NAMESPACE}:item/modao_body"},
        "display": disp,
        "children": {
            "body": {
                "loader": "neoforge:obj",
                "model": f"{NAMESPACE}:models/item/modao_body.obj",
                "render_type": "minecraft:solid",
                "automatic_culling": False,
                "shade_quads": True,
                "flip_v": False,
                "emissive_ambient": False,
                "textures": {"0": f"{NAMESPACE}:item/modao_body", "particle": f"{NAMESPACE}:item/modao_body"},
            },
            "blade": {
                "loader": "neoforge:obj",
                "model": f"{NAMESPACE}:models/item/modao_blade.obj",
                "render_type": "minecraft:translucent",
                "automatic_culling": False,
                "shade_quads": False,
                "flip_v": False,
                "emissive_ambient": True,
                "textures": {"1": f"{NAMESPACE}:item/modao_blade", "particle": f"{NAMESPACE}:item/modao_blade"},
            },
        },
        "item_render_order": ["body", "blade"],
    }
    (neo_mod / "modao_qianren_full.json").write_text(json.dumps(full_json, indent=2) + "\n", encoding="utf-8")

    # Shattered in-hand model (hilt + guard + diagonal black demon-spine ONLY!)
    shattered_json = {
        "loader": "neoforge:obj",
        "gui_light": "front",
        "model": f"{NAMESPACE}:models/item/modao_body.obj",
        "render_type": "minecraft:solid",
        "automatic_culling": False,
        "shade_quads": True,
        "flip_v": False,
        "emissive_ambient": False,
        "textures": {"0": f"{NAMESPACE}:item/modao_body", "particle": f"{NAMESPACE}:item/modao_body"},
        "display": disp,
    }
    (neo_mod / "modao_qianren_shattered.json").write_text(json.dumps(shattered_json, indent=2) + "\n", encoding="utf-8")

    # Sheathed in-hand model (hilt + guard + straight dark Tang-dao scabbard!)
    sheathed_json = {
        "loader": "neoforge:composite",
        "gui_light": "front",
        "textures": {"particle": f"{NAMESPACE}:item/modao_scabbard"},
        "display": disp,
        "children": {
            "hilt": {
                "loader": "neoforge:obj",
                "model": f"{NAMESPACE}:models/item/modao_hilt_only.obj",
                "render_type": "minecraft:solid",
                "automatic_culling": False,
                "shade_quads": True,
                "flip_v": False,
                "emissive_ambient": False,
                "textures": {"0": f"{NAMESPACE}:item/modao_body", "particle": f"{NAMESPACE}:item/modao_body"},
            },
            "scabbard": {
                "loader": "neoforge:obj",
                "model": f"{NAMESPACE}:models/item/modao_scabbard.obj",
                "render_type": "minecraft:solid",
                "automatic_culling": False,
                "shade_quads": True,
                "flip_v": False,
                "emissive_ambient": False,
                "textures": {"2": f"{NAMESPACE}:item/modao_scabbard", "particle": f"{NAMESPACE}:item/modao_scabbard"},
            },
        },
        "item_render_order": ["hilt", "scabbard"],
    }
    (neo_mod / "modao_qianren_sheathed.json").write_text(json.dumps(sheathed_json, indent=2) + "\n", encoding="utf-8")

    # Standalone scabbard model (for hip/waist render!)
    scabbard_json = {
        "loader": "neoforge:obj",
        "gui_light": "front",
        "model": f"{NAMESPACE}:models/item/modao_scabbard.obj",
        "render_type": "minecraft:solid",
        "automatic_culling": False,
        "shade_quads": True,
        "flip_v": False,
        "emissive_ambient": False,
        "textures": {"2": f"{NAMESPACE}:item/modao_scabbard", "particle": f"{NAMESPACE}:item/modao_scabbard"},
        "display": disp,
    }
    (neo_mod / "modao_qianren_scabbard.json").write_text(json.dumps(scabbard_json, indent=2) + "\n", encoding="utf-8")

    # Standalone NeoForge 1.21.1 OBJ Resource Pack ZIP
    (NEO_DIR / "pack.mcmeta").write_text(json.dumps({
        "pack": {"pack_format": 34, "description": "魔刀千刃 · 高模 OBJ 双通道资源包 (NeoForge 1.21.1)"}
    }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    zip_path = OUT / "modao_qianren_obj_neoforge_1.21.1.zip"
    with ZipFile(zip_path, "w", ZIP_DEFLATED) as zf:
        for pth in sorted(NEO_DIR.rglob("*")):
            if pth.is_file():
                zf.write(pth, pth.relative_to(NEO_DIR).as_posix())

    print("High-poly OBJ build complete!")
    print(json.dumps(audit["totals"], indent=2))
    print("NeoForge OBJ ZIP:", zip_path)


if __name__ == "__main__":
    main()
