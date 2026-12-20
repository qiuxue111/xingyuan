"""Build the Blockbench Low-Poly (java_block, MC 1.21.1) edition of Thousand Demon Daggers (魔刀千刃).

Outputs under assets-pipeline/modao_qianren/lowpoly/:
- textures/modao_lowpoly_body.png     (128x128 opaque pixel-art body/hilt/guard/demon-spine atlas)
- textures/modao_lowpoly_blade.png    (512x512 translucent crystal atlas with a single continuous blade UV map)
- textures/modao_lowpoly_scabbard.png (64x64 opaque pixel-art Tang-dao scabbard atlas)
- modao_qianren_lowpoly.bbmodel       (Full editable Blockbench java_block project: sword + scabbard + 8 shards)
- modao_qianren_lowpoly_sword.bbmodel (Sword-only editable java_block project for clean turnaround inspection)
- models/modao_qianren.json           (Full assembled Java 1.21.1 item model)
- models/modao_qianren_hilt.json      (Shattered state: hilt + guard + diagonal black spine only)
- models/modao_qianren_scabbard.json  (Straight Tang-dao scabbard)
- models/modao_qianren_sheathed.json  (Hilt + guard + scabbard)
- models/modao_shard_01..08.json      (8 distinct low-poly translucent purple crystal shards)
- modao_qianren_lowpoly_rp_1.21.1.zip (Ready-to-use MC 1.21.1 resource pack)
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
OUT = ROOT / "lowpoly"
TEX_DIR = OUT / "textures"
MOD_DIR = OUT / "models"
NAMESPACE = "modao_qianren"

for d in (TEX_DIR, MOD_DIR, OUT / "renders", OUT / "audits"):
    d.mkdir(parents=True, exist_ok=True)


def uid(tag: str) -> str:
    return str(uuid.uuid5(uuid.NAMESPACE_DNS, f"modao_qianren.lowpoly.{tag}"))


def px(img: Image.Image, x: int, y: int, rgba: tuple[int, int, int, int]):
    if 0 <= x < img.width and 0 <= y < img.height:
        img.putpixel((x, y), rgba)


def make_body_texture() -> Image.Image:
    """128x128 crisp hard-edge pixel-art texture for hilt, guard, and black diagonal demon-rune spine.

    UV layout (in 0..128 pixel coords; Java JSON divides by 8 -> 0..16):
    - [0..48, 0..64]     : Grip parallel-band wrap (8 clean dark matte bands with diagonal seam)
    - [48..80, 0..32]    : Pommel & collar dark gunmetal with bevel highlights
    - [48..112, 32..80]  : Guard matte-black beveled octagonal metal (faces + edges)
    - [0..48, 64..128]   : Solid black diagonal spine side-face (+X / -X) with pale-blue demon eye,
                           serrated fang mouth, and flowing ribbon lines (Y mapped top=tip, bottom=guard)
    - [48..128, 80..128] : Solid black spine edge/bevel dark steel
    """
    img = Image.new("RGBA", (128, 128), (24, 26, 32, 255))
    dr = ImageDraw.Draw(img)

    # 1) Grip parallel bands [0..48, 0..64]
    dr.rectangle([0, 0, 47, 63], fill=(28, 30, 36, 255))
    for i in range(8):
        y0 = i * 8
        # Slight horizontal band shadow + body + highlight + diagonal overlap seam
        dr.rectangle([0, y0, 47, y0 + 7], fill=(32, 34, 42, 255))
        dr.line([(0, y0), (47, y0)], fill=(15, 16, 21, 255))
        dr.line([(0, y0 + 1), (47, y0 + 1)], fill=(46, 50, 60, 255))
        dr.line([(0, y0 + 6), (47, y0 + 6)], fill=(22, 24, 30, 255))
        dr.line([(0, y0 + 7), (47, y0 + 7)], fill=(12, 13, 17, 255))
        # Subtle parallel wrap slant crease matching reference photo
        for x in range(0, 48):
            sy = y0 + ((x // 10) % 2)
            if x in (14, 15, 34, 35):
                px(img, x, y0 + 2, (20, 22, 28, 255))
                px(img, x, y0 + 3, (17, 18, 24, 255))
                px(img, x, y0 + 4, (40, 44, 54, 255))
            if sy < 64 and x % 12 == 0:
                px(img, x, y0 + 5, (25, 27, 34, 255))
        # Edge darkening for cylindrical/rectangular wrap depth
        for dy in range(8):
            px(img, 0, y0 + dy, (18, 19, 24, 255))
            px(img, 1, y0 + dy, (22, 24, 30, 255))
            px(img, 46, y0 + dy, (22, 24, 30, 255))
            px(img, 47, y0 + dy, (18, 19, 24, 255))

    # 2) Pommel & Collar metal [48..80, 0..32]
    dr.rectangle([48, 0, 79, 31], fill=(36, 40, 48, 255))
    dr.rectangle([49, 1, 78, 30], outline=(58, 64, 76, 255))
    dr.line([(48, 0), (79, 0)], fill=(18, 20, 25, 255))
    dr.line([(48, 31), (79, 31)], fill=(18, 20, 25, 255))
    dr.line([(50, 14), (77, 14)], fill=(20, 22, 28, 255))
    dr.line([(50, 15), (77, 15)], fill=(64, 70, 84, 255))

    # 3) Guard matte-black beveled steel [48..112, 32..80]
    dr.rectangle([48, 32, 111, 79], fill=(28, 31, 38, 255))
    dr.rectangle([49, 33, 110, 78], outline=(62, 68, 82, 255))
    dr.rectangle([52, 36, 107, 75], outline=(18, 20, 26, 255))
    dr.rectangle([53, 37, 106, 74], fill=(33, 36, 45, 255))
    # Inner guard recessed bevel
    dr.rectangle([62, 46, 97, 65], fill=(22, 24, 30, 255), outline=(52, 58, 70, 255))

    # 4) Solid Black Diagonal Spine with Pale-Blue Stylized Demon Eye, Serrated Fang Mouth & Ribbons
    # Region: X in [0..48] (left=spine -Z, right=edge +Z), Y in [64..128] (top=64 -> Y=+5.25 tip, bottom=127 -> Y=-3.95 guard)
    dr.rectangle([0, 64, 47, 127], fill=(18, 20, 26, 255))
    # Subtle matte-black steel sheen along spine edge (left) and bevel
    dr.rectangle([0, 64, 3, 127], fill=(38, 42, 52, 255))
    dr.line([(4, 64), (4, 127)], fill=(26, 29, 36, 255))
    dr.line([(46, 64), (46, 127)], fill=(34, 38, 48, 255))

    c_main = (143, 168, 200, 255)   # pale steel-blue matching reference photo & V9
    c_hi = (178, 206, 242, 255)     # crisp inner ice-blue highlight
    c_edge = (82, 104, 142, 255)    # crisp edge transition (hard-edge pixel art, no blur)

    def draw_ribbon(pts, width=2):
        # Hard-edge thick polyline
        for k in range(len(pts) - 1):
            x0, y0 = pts[k]
            x1, y1 = pts[k + 1]
            steps = max(abs(x1 - x0), abs(y1 - y0), 1) * 2
            for s in range(steps + 1):
                t = s / steps
                x = int(round(x0 + (x1 - x0) * t))
                y = int(round(y0 + (y1 - y0) * t))
                for dx in range(-width, width + 1):
                    for dy in range(-1, 2):
                        if abs(dx) + abs(dy) <= width:
                            px(img, x + dx, y + dy, c_edge)
        for k in range(len(pts) - 1):
            x0, y0 = pts[k]
            x1, y1 = pts[k + 1]
            steps = max(abs(x1 - x0), abs(y1 - y0), 1) * 2
            for s in range(steps + 1):
                t = s / steps
                x = int(round(x0 + (x1 - x0) * t))
                y = int(round(y0 + (y1 - y0) * t))
                for dx in range(-(width - 1), width):
                    px(img, x + dx, y, c_main)
                px(img, x, y, c_hi)

    # Flowing outer spine ribbon sweeping all the way from guard (y=126) up toward spine tip (y=67)
    draw_ribbon([(12, 126), (11, 116), (15, 106), (13, 94), (9, 82), (7, 70), (6, 65)], width=2)
    # Second inner sweeping ribbon from guard curving down along the diagonal cut toward spine
    draw_ribbon([(38, 126), (34, 117), (28, 108), (22, 98), (18, 88), (13, 76), (9, 67)], width=2)
    # Stylized slanted demon eye (near guard, lower-right/middle of black base)
    draw_ribbon([(25, 123), (21, 118), (23, 112), (29, 115), (27, 122), (25, 123)], width=1)
    # Dark pupil slit inside the eye
    for dy in range(115, 120):
        px(img, 24, dy, (18, 20, 26, 255))
        px(img, 25, dy, (18, 20, 26, 255))
    # Serrated zigzag fanged mouth curving on the spine/upper-left side near guard
    draw_ribbon([(16, 118), (19, 112), (16, 109), (21, 105), (17, 102), (22, 98), (19, 95)], width=1)
    # Extra lower accent curl near guard edge
    draw_ribbon([(34, 126), (38, 122), (42, 117), (39, 111)], width=1)

    # 5) Solid black spine edge & dark bevel [48..128, 80..128]
    dr.rectangle([48, 80, 127, 127], fill=(20, 22, 28, 255))
    dr.rectangle([49, 81, 126, 126], outline=(42, 46, 56, 255))
    dr.line([(48, 104), (127, 104)], fill=(56, 62, 76, 255))

    atlas = np.array(img)
    for section in wedge_sections(False):
        y, z, rect = section_pixels(section, 22.5)
        atlas[rect] = atlas[np.clip((127 - (y + 6.85) / 7.20 * 63).astype(int), 64, 127),
                            np.clip(((z - 7.18) / 1.64 * 48).astype(int), 0, 47)]
    return Image.fromarray(atlas)


# A rectangle turned -a about the X axis covers the first half of a sloping
# cut. Its far left corner lies exactly on the spine. An upright filler covers
# the space underneath. Repeat on the remaining similar triangle. Java block
# elements can't end at an acute point, so leave <0.000051 unit at the nose.
def wedge_sections(tip):
    angle, base = (45., 29.66) if tip else (22.5, -3.95)
    rad = math.radians(angle)
    count = 15 if tip else 4
    for i in range(count):
        width = 1.64 / (2 ** i)
        oy = base + (1.64 - width) / math.tan(rad)
        oz = 7.18 + width
        dy, dz = width / (2 * math.sin(rad)), width / (2 * math.cos(rad))
        ymax = oy + dy * math.cos(rad)
        if tip:
            w = max(2, 96 >> i)
            rect = (236, sum(max(2, 96 >> k) for k in range(i)), w, w)
        else:
            rect = ((80, 0, 24, 32), (104, 0, 12, 16), (116, 0, 6, 8), (122, 0, 3, 4))[i]
        yield i, oy, oz, dy, dz, ymax, oz - width / 2, rect


def section_pixels(section, angle):
    """Bake a rotated surface into its own UV rectangle without rotating its crystal pattern."""
    _, oy, oz, dy, dz, _, _, (x0, y0, w, h) = section
    rad = math.radians(angle)
    v, u = np.mgrid[:h, :w]
    yy, zz = dy * (1 - (v + .5) / h), dz * ((u + .5) / w - 1.)
    return (oy + yy * math.cos(rad) + zz * math.sin(rad),
            oz - yy * math.sin(rad) + zz * math.cos(rad),
            np.s_[y0:y0+h, x0:x0+w])


def shard_tile(i):
    x, y = 341 + i % 2 * 86, 8 + i // 2 * 128
    return x, y, x + 76, y + 112


def make_blade_texture() -> Image.Image:
    atlas = np.full((512, 512, 4), [83, 36, 137, 235], dtype=np.uint8)
    face = crystal_face(232, 512, (31.30 + 3.95) / 1.64, seed=777)
    atlas[:, :232] = face
    for section in wedge_sections(True):
        y, z, rect = section_pixels(section, 45.)
        patch = face[np.clip(((31.30 - y) / 35.25 * 512).astype(int), 0, 511),
                     np.clip(((z - 7.18) / 1.64 * 232).astype(int), 0, 231)]
        if patch.shape[1] > 6:
            patch[:, -2:] = (224, 166, 255, 233)
        atlas[rect] = patch
    shards = []
    for i in range(8):
        x, y, u, v = shard_tile(i)
        points = [[x + 24 + i * 3, y + 70 - i * 4], [x,y], [u,y], [u,v], [x,v]]
        shards.append((None, None, np.array(points * 2, dtype=float), None))
    paint_shards(atlas, shards)
    return Image.fromarray(atlas)


def make_scabbard_texture() -> Image.Image:
    """64x64 crisp pixel-art matte dark-purple/charcoal Tang-dao scabbard with gunmetal fittings."""
    img = Image.new("RGBA", (64, 64), (30, 24, 42, 255))
    dr = ImageDraw.Draw(img)
    # Main matte dark-purple lacquer body [0..32, 0..64]
    dr.rectangle([0, 0, 31, 63], fill=(34, 26, 48, 255))
    for x in range(32):
        # Subtle cylindrical shading across scabbard width
        dist = abs(x - 15.5) / 15.5
        r = int(round(44 - 18 * dist))
        g = int(round(34 - 14 * dist))
        b = int(round(62 - 22 * dist))
        dr.line([(x, 0), (x, 63)], fill=(r, g, b, 255))
    # Subtle lacquer highlight stripe
    dr.line([(10, 0), (10, 63)], fill=(58, 46, 82, 255))
    # Dark gunmetal fittings [32..64, 0..64]
    dr.rectangle([32, 0, 63, 63], fill=(38, 42, 52, 255))
    dr.rectangle([33, 1, 62, 62], outline=(68, 74, 88, 255))
    dr.line([(32, 20), (63, 20)], fill=(20, 22, 28, 255))
    dr.line([(32, 21), (63, 21)], fill=(76, 84, 100, 255))
    dr.line([(32, 42), (63, 42)], fill=(20, 22, 28, 255))
    dr.line([(32, 43), (63, 43)], fill=(76, 84, 100, 255))
    return img


def cube(name: str, fr: list[float], to: list[float], tex_idx: int,
         uv_map: dict[str, list[float]], rot: tuple[str, float, list[float]] | None = None,
         shade: bool = True) -> dict:
    """Create a cube spec usable for both Blockbench java_block .bbmodel and MC 1.21.1 JSON."""
    c = {
        "name": name,
        "from": [round(v, 8) for v in fr],
        "to": [round(v, 8) for v in to],
        "tex_idx": tex_idx,
        "uv": {f: [round(v, 8) for v in uv] for f, uv in uv_map.items()},
        "shade": shade,
    }
    if rot is not None:
        axis, angle, origin = rot
        assert axis in ("x", "y", "z"), f"Bad axis {axis}"
        assert angle in (-45.0, -22.5, 0.0, 22.5, 45.0), f"Illegal 1.21.1 angle {angle}"
        c["rot"] = (axis, float(angle), [round(v, 8) for v in origin])
    for v in c["from"] + c["to"]:
        assert -16.0 <= v <= 32.0, f"Cube {name} out of Java [-16,32] bounds: {v}"
    return c


def box_uv(u0, v0, u1, v1) -> dict[str, list[float]]:
    r = [u0, v0, u1, v1]
    return {f: list(r) for f in ("north", "east", "south", "west", "up", "down")}


def build_hilt_and_root_cubes() -> list[dict]:
    """Hilt, guard and solid demon-rune spine in the Java block coordinate system."""
    cs = []
    # Texture 0 = body (128x128 -> UV coords in 0..16 Java space!)
    # UV helper: pixel coord / 8.0
    def p(x0, y0, x1, y1):
        return [x0 / 8.0, y0 / 8.0, x1 / 8.0, y1 / 8.0]

    # --- 1. Pommel (Y = -15.6 .. -14.55) ---
    cs.append(cube("pommel_cap", [7.46, -15.60, 7.18], [8.54, -14.90, 8.82], 0,
                   box_uv(*p(50, 2, 78, 13))))
    cs.append(cube("pommel_neck", [7.50, -14.90, 7.24], [8.50, -14.55, 8.76], 0,
                   box_uv(*p(50, 16, 78, 30))))

    # --- 2. Parallel-Band Straight Black Grip (Y = -14.55 .. -8.50, 7.6-unit grip -> 5.0:1 long blade ratio!) ---
    cs.append(cube("grip_core", [7.54, -14.55, 7.28], [8.46, -8.50, 8.72], 0, {
        "east": p(0, 0, 48, 64),
        "west": p(0, 0, 48, 64),
        "north": p(4, 0, 20, 64),
        "south": p(28, 0, 44, 64),
        "up": p(50, 2, 78, 12),
        "down": p(50, 2, 78, 12),
    }))
    cs.append(cube("hilt_collar", [7.48, -8.50, 7.20], [8.52, -8.00, 8.80], 0,
                   box_uv(*p(50, 2, 78, 14))))

    # --- 3. Flat Beveled Elongated Octagonal Tang-Dao Guard (Y = -8.00 .. -7.30) ---
    g_uv = box_uv(*p(50, 34, 110, 78))
    cs.append(cube("guard_center", [7.06, -8.00, 6.40], [8.94, -7.30, 9.60], 0, g_uv))
    cs.append(cube("guard_spine_flange", [7.30, -7.95, 5.98], [8.70, -7.35, 6.40], 0, g_uv))
    cs.append(cube("guard_edge_flange", [7.30, -7.95, 9.60], [8.70, -7.35, 10.02], 0, g_uv))
    cs.append(cube("guard_left_flange", [6.80, -7.95, 6.90], [7.06, -7.35, 9.10], 0, g_uv))
    cs.append(cube("guard_right_flange", [8.94, -7.95, 6.90], [9.20, -7.35, 9.10], 0, g_uv))
    cs.append(cube("guard_socket", [7.60, -7.30, 7.06], [8.40, -6.85, 8.94], 0,
                   box_uv(*p(52, 46, 98, 66))))

    # --- 4. Solid Black Diagonal Spine Wedge (Y = -6.85 .. +0.35, Z in [7.18 .. 8.82] = 1.64 slim blade width!) ---
    def spine_uv(z0, z1, y0, y1):
        u0 = (z0 - 7.18) / 1.64 * 48.0 / 8.0
        u1 = (z1 - 7.18) / 1.64 * 48.0 / 8.0
        v_top = (127.0 - (y1 - (-6.85)) / 7.20 * 63.0) / 8.0
        v_bot = (127.0 - (y0 - (-6.85)) / 7.20 * 63.0) / 8.0
        edge_uv = p(50, 82, 126, 126)
        return {
            "east": [u1, v_top, u0, v_bot],
            "west": [u0, v_top, u1, v_bot],
            "north": edge_uv,
            "south": edge_uv,
            "up": edge_uv,
            "down": edge_uv,
        }

    cs.append(cube("black_root_base", [7.74, -6.85, 7.18], [8.26, -3.95, 8.82], 0,
                   spine_uv(7.18, 8.82, -6.85, -3.95)))
    for i, oy, oz, dy, dz, end, mid, (u,v,w,h) in wedge_sections(False):
        side = spine_uv(7.18, mid, oy, end)
        side["east"] = p(u+w, v, u, v+h)
        side["west"] = p(u, v, u+w, v+h)
        cs.append(cube(f"black_slope_{i}", [7.728, oy, oz-dz], [8.272, oy+dy, oz], 0, side,
                       rot=("x", -22.5, [8., oy, oz])))
        cs.append(cube(f"black_spine_{i}", [7.74, oy, 7.18], [8.26, end, mid], 0,
                       spine_uv(7.18, mid, oy, end)))
    return cs


def build_blade_cubes() -> list[dict]:
    """Crystal slab and chisel, with V linear in physical Y from root to tip."""
    cs = []

    def blade_uv(z0, z1, y0, y1):
        u0, u1 = ((z - 7.18) / 1.64 * 7.25 for z in (z0, z1))
        v0, v1 = ((31.3 - y) / 35.25 * 16. for y in (y1, y0))
        return {
            "east": [u1, v0, u0, v1],
            "west": [u0, v0, u1, v1],
            "north": [u0, v0, u0 + .17, v1],
            "south": [max(u0, u1 - .17), v0, u1, v1],
            "up": [u0, v0, u1, min(16., v0 + .12)],
            "down": [u0, max(0., v1 - .12), u1, v1],
        }

    # The crystal continues behind the opaque wedge. Their silhouettes meet
    # exactly even at the first pixel where the hilt splits from the edge.
    cs.append(cube("blade_parallel", [7.82, -3.95, 7.18], [8.18, 29.66, 8.52], 1,
                   blade_uv(7.18, 8.52, -3.95, 29.66), shade=False))
    cs.append(cube("blade_bevel", [7.93, -3.95, 8.52], [8.07, 29.66, 8.82], 1,
                   blade_uv(8.52, 8.82, -3.95, 29.66), shade=False))
    for i, oy, oz, dy, dz, end, mid, (u, v, w, h) in wedge_sections(True):
        side = blade_uv(mid, oz, oy, end)
        side["east"] = [(u+w)/32, v/32, u/32, (v+h)/32]
        side["west"] = [u/32, v/32, (u+w)/32, (v+h)/32]
        cs.append(cube(f"blade_chisel_{i}", [7.851, oy, oz-dz], [8.149, oy+dy, oz], 1, side,
                       rot=("x", -45., [8., oy, oz]), shade=False))
        stop = 31.30 if i == 14 else end
        cs.append(cube(f"blade_tip_{i}", [7.861, oy, 7.18], [8.139, stop, mid], 1,
                       blade_uv(7.18, mid, oy, stop), shade=False))
    return cs


def build_scabbard_cubes() -> list[dict]:
    """Straight matte dark-purple/charcoal Tang-dao scabbard matching +1/3 elongated blade (Y=-7.30..+31.65)."""
    cs = []
    def s(x0, y0, x1, y1):
        return [x0 / 4.0, y0 / 4.0, x1 / 4.0, y1 / 4.0]

    body_uv = box_uv(*s(0, 0, 32, 64))
    metal_uv = box_uv(*s(32, 0, 64, 64))

    cs.append(cube("scabbard_throat", [7.46, -7.30, 6.88], [8.54, -6.15, 9.12], 2, metal_uv))
    cs.append(cube("scabbard_body_low", [7.52, -6.15, 6.96], [8.48, 4.60, 9.04], 2, body_uv))
    cs.append(cube("scabbard_mid_band", [7.46, 4.60, 6.88], [8.54, 5.75, 9.12], 2, metal_uv))
    cs.append(cube("scabbard_body_high", [7.52, 5.75, 6.96], [8.48, 30.05, 9.04], 2, body_uv))
    cs.append(cube("scabbard_chape", [7.46, 30.05, 6.88], [8.54, 31.65, 9.12], 2, metal_uv))
    return cs


def build_shard_variants() -> dict[str, list[dict]]:
    """8 distinct low-poly translucent purple crystal shards centered at (8, 8, 8)."""
    variants: dict[str, list[dict]] = {}

    def suv(index):
        return box_uv(*(v / 32 for v in shard_tile(index - 1)))

    # 1. Long asymmetric dagger sliver
    variants["shard_01"] = [
        cube("s1_core", [7.84, 5.2, 7.35], [8.16, 10.6, 8.55], 1, suv(1), shade=False),
        cube("s1_tip", [7.88, 9.8, 7.65], [8.12, 12.4, 8.45], 1, suv(1),
             rot=("x", -22.5, [8.0, 10.6, 8.0]), shade=False),
    ]
    # 2. Broad crystalline hexagonal plate
    variants["shard_02"] = [
        cube("s2_main", [7.82, 6.2, 6.9], [8.18, 9.8, 9.1], 1, suv(2), shade=False),
        cube("s2_diag", [7.86, 6.6, 7.2], [8.14, 9.4, 8.8], 1, suv(2),
             rot=("x", 45.0, [8.0, 8.0, 8.0]), shade=False),
    ]
    # 3. Acute triangular fang splinter
    variants["shard_03"] = [
        cube("s3_base", [7.85, 6.0, 7.45], [8.15, 9.4, 8.65], 1, suv(3), shade=False),
        cube("s3_point", [7.89, 8.2, 7.65], [8.11, 11.4, 8.35], 1, suv(3),
             rot=("x", 22.5, [8.0, 8.8, 8.0]), shade=False),
    ]
    # 4. Trapezoidal sharp beveled edge shard
    variants["shard_04"] = [
        cube("s4_body", [7.82, 5.8, 7.25], [8.18, 10.2, 8.45], 1, suv(4), shade=False),
        cube("s4_edge", [7.92, 6.2, 8.45], [8.08, 9.8, 8.95], 1, suv(4), shade=False),
    ]
    # 5. Slender needle crystal spike
    variants["shard_05"] = [
        cube("s5_needle", [7.88, 4.6, 7.68], [8.12, 11.4, 8.32], 1, suv(5), shade=False),
    ]
    # 6. Diamond rhombic facet
    variants["shard_06"] = [
        cube("s6_rhombus", [7.83, 6.4, 6.8], [8.17, 9.6, 9.2], 1, suv(6),
             rot=("x", 45.0, [8.0, 8.0, 8.0]), shade=False),
    ]
    # 7. Jagged pentagonal mid-blade chunk
    variants["shard_07"] = [
        cube("s7_a", [7.82, 6.0, 7.10], [8.18, 9.8, 8.70], 1, suv(7), shade=False),
        cube("s7_b", [7.86, 7.0, 7.60], [8.14, 10.6, 8.95], 1, suv(7),
             rot=("x", -22.5, [8.0, 8.0, 8.0]), shade=False),
    ]
    # 8. Tang-dao chisel tip fragment
    variants["shard_08"] = [
        cube("s8_spine", [7.83, 5.6, 7.15], [8.17, 10.2, 8.20], 1, suv(8), shade=False),
        cube("s8_bevel", [7.87, 6.2, 8.05], [8.13, 10.0, 8.85], 1, suv(8),
             rot=("x", -45.0, [8.0, 7.0, 8.6]), shade=False),
    ]
    return variants


def sword_display(scale_mult: float = 1.0) -> dict:
    """Calibrated MC 1.21.1 display poses for our 46-unit vertical Tang-dao (grip at Y=-9.0)."""
    return {
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 7.2, 1.0], "scale": [0.58 * scale_mult] * 3},
        "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 7.2, 1.0], "scale": [0.58 * scale_mult] * 3},
        "firstperson_righthand": {"rotation": [-12, 12, 8], "translation": [1.8, 4.6, 0.8], "scale": [0.46 * scale_mult] * 3},
        "firstperson_lefthand": {"rotation": [-12, 12, 8], "translation": [1.8, 4.6, 0.8], "scale": [0.46 * scale_mult] * 3},
        "ground": {"rotation": [0, 0, 45], "translation": [0, 4.0, 0], "scale": [0.34 * scale_mult] * 3},
        "gui": {"rotation": [0, 90, -45], "translation": [0.5, -0.5, 0], "scale": [0.35 * scale_mult] * 3},
        "head": {"rotation": [0, 90, -45], "translation": [0, 12.0, 0], "scale": [0.55 * scale_mult] * 3},
        "fixed": {"rotation": [0, -90, 45], "translation": [-0.5, -0.5, 0], "scale": [0.38 * scale_mult] * 3},
    }


def shard_display() -> dict:
    return {
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},
        "gui": {"rotation": [0, 90, -45], "translation": [0, 0, 0], "scale": [1.2, 1.2, 1.2]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.6, 0.6, 0.6]},
        "fixed": {"rotation": [0, -90, 45], "translation": [0, 0, 0], "scale": [1.2, 1.2, 1.2]},
    }


def to_java_json(cubes: list[dict], textures: dict[str, str], display: dict,
                 render_type: str | None = None) -> dict:
    elements = []
    for c in cubes:
        el = {
            "name": c["name"],
            "from": c["from"],
            "to": c["to"],
            "faces": {
                face: {"uv": uv, "texture": f"#{c['tex_idx']}"}
                for face, uv in c["uv"].items()
            },
        }
        if not c.get("shade", True):
            el["shade"] = False
        if "rot" in c:
            axis, angle, origin = c["rot"]
            el["rotation"] = {"axis": axis, "angle": angle, "origin": origin}
        elements.append(el)
    out = {
        "credit": "Modao Qianren Low-Poly Edition (MC 1.21.1 java_block)",
        "gui_light": "front",
        "textures": textures,
        "display": display,
        "elements": elements,
    }
    if render_type:
        out["render_type"] = render_type
    return out


def encode_tex_bb(name: str, img: Image.Image, idx: int) -> dict:
    buf = io.BytesIO()
    img.save(buf, "PNG")
    return {
        "path": str(TEX_DIR / f"{name}.png"),
        "name": f"{name}.png",
        "folder": "item",
        "namespace": NAMESPACE,
        "id": str(idx),
        "width": img.width,
        "height": img.height,
        "uv_width": 16,
        "uv_height": 16,
        "particle": idx == 0,
        "use_as_default": idx == 0,
        "visible": True,
        "mode": "bitmap",
        "saved": True,
        "uuid": uid(f"tex.{name}"),
        "source": "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode("ascii"),
    }


def to_bbmodel(name: str, groups_cubes: list[tuple[str, list[dict], bool]],
               bb_textures: list[dict], display: dict) -> dict:
    elements = []
    groups = []
    outliner = []
    for gi, (gname, cubes, visible) in enumerate(groups_cubes):
        g_uuid = uid(f"grp.{name}.{gname}")
        child_uuids = []
        for c in cubes:
            c_uuid = uid(f"cube.{name}.{gname}.{c['name']}")
            child_uuids.append(c_uuid)
            el = {
                "name": c["name"],
                "box_uv": False,
                "rescale": False,
                "locked": False,
                "from": c["from"],
                "to": c["to"],
                "autouv": 0,
                "color": gi % 8,
                "origin": c["rot"][2] if "rot" in c else [8, 8, 8],
                "rotation": [
                    c["rot"][1] if c["rot"][0] == "x" else 0,
                    c["rot"][1] if c["rot"][0] == "y" else 0,
                    c["rot"][1] if c["rot"][0] == "z" else 0,
                ] if "rot" in c else [0, 0, 0],
                "shade": c.get("shade", True),
                "faces": {
                    f: {"uv": uv, "texture": c["tex_idx"]}
                    for f, uv in c["uv"].items()
                },
                "type": "cube",
                "uuid": c_uuid,
                "visibility": visible,
            }
            elements.append(el)
        groups.append({
            "name": gname,
            "origin": [8, 8, 8],
            "color": gi % 8,
            "uuid": g_uuid,
            "export": True,
            "visibility": visible,
            "isOpen": gi < 2,
        })
        outliner.append({"uuid": g_uuid, "isOpen": gi < 2, "children": child_uuids})

    return {
        "meta": {"format_version": "4.10", "model_format": "java_block", "box_uv": False},
        "name": name,
        "model_identifier": name,
        "resolution": {"width": 16, "height": 16},
        "elements": elements,
        "groups": groups,
        "outliner": outliner,
        "textures": bb_textures,
        "display": display,
    }


def main():
    body_img = make_body_texture()
    blade_img = make_blade_texture()
    scabbard_img = make_scabbard_texture()

    body_img.save(TEX_DIR / "modao_lowpoly_body.png")
    blade_img.save(TEX_DIR / "modao_lowpoly_blade.png")
    scabbard_img.save(TEX_DIR / "modao_lowpoly_scabbard.png")

    hilt_cubes = build_hilt_and_root_cubes()
    blade_cubes = build_blade_cubes()
    scabbard_cubes = build_scabbard_cubes()
    shards = build_shard_variants()

    bb_textures = [
        encode_tex_bb("modao_lowpoly_body", body_img, 0),
        encode_tex_bb("modao_lowpoly_blade", blade_img, 1),
        encode_tex_bb("modao_lowpoly_scabbard", scabbard_img, 2),
    ]

    # 1) Sword-only editable .bbmodel (clean for turnaround renders)
    sword_bb = to_bbmodel(
        "modao_qianren_lowpoly_sword",
        [("hilt_and_black_root", hilt_cubes, True), ("purple_crystal_blade", blade_cubes, True)],
        bb_textures[:2],
        sword_display(),
    )
    (OUT / "modao_qianren_lowpoly_sword.bbmodel").write_text(
        json.dumps(sword_bb, ensure_ascii=False, indent=2), encoding="utf-8"
    )

    # 2) Master editable .bbmodel containing sword + scabbard (offset aside) + 8 shards (offset aside)
    scab_shifted = []
    for c in scabbard_cubes:
        cc = dict(c)
        cc["from"] = [c["from"][0], c["from"][1], c["from"][2] - 5.5]
        cc["to"] = [c["to"][0], c["to"][1], c["to"][2] - 5.5]
        scab_shifted.append(cc)

    shard_groups_shifted = []
    for idx, (sname, scubes) in enumerate(shards.items()):
        dy = -10.0 + idx * 5.2
        shifted = []
        for c in scubes:
            cc = dict(c)
            cc["from"] = [c["from"][0], round(c["from"][1] - 8.0 + dy, 4), round(c["from"][2] + 5.8, 4)]
            cc["to"] = [c["to"][0], round(c["to"][1] - 8.0 + dy, 4), round(c["to"][2] + 5.8, 4)]
            if "rot" in c:
                ax, ang, orig = c["rot"]
                cc["rot"] = (ax, ang, [orig[0], round(orig[1] - 8.0 + dy, 4), round(orig[2] + 5.8, 4)])
            shifted.append(cc)
        shard_groups_shifted.append((sname, shifted, True))

    master_bb = to_bbmodel(
        "modao_qianren_lowpoly",
        [
            ("hilt_and_black_root", hilt_cubes, True),
            ("purple_crystal_blade", blade_cubes, True),
            ("scabbard", scab_shifted, True),
            *shard_groups_shifted,
        ],
        bb_textures,
        sword_display(),
    )
    (OUT / "modao_qianren_lowpoly.bbmodel").write_text(
        json.dumps(master_bb, ensure_ascii=False, indent=2), encoding="utf-8"
    )

    # 3) Export MC 1.21.1 Java item JSON models
    tex_full = {
        "0": f"{NAMESPACE}:item/modao_lowpoly_body",
        "1": f"{NAMESPACE}:item/modao_lowpoly_blade",
        "particle": f"{NAMESPACE}:item/modao_lowpoly_body",
    }
    tex_hilt = {
        "0": f"{NAMESPACE}:item/modao_lowpoly_body",
        "particle": f"{NAMESPACE}:item/modao_lowpoly_body",
    }
    tex_scab = {
        "2": f"{NAMESPACE}:item/modao_lowpoly_scabbard",
        "particle": f"{NAMESPACE}:item/modao_lowpoly_scabbard",
    }
    tex_sheathed = {
        "0": f"{NAMESPACE}:item/modao_lowpoly_body",
        "2": f"{NAMESPACE}:item/modao_lowpoly_scabbard",
        "particle": f"{NAMESPACE}:item/modao_lowpoly_body",
    }
    tex_shard = {
        "1": f"{NAMESPACE}:item/modao_lowpoly_blade",
        "particle": f"{NAMESPACE}:item/modao_lowpoly_blade",
    }

    exported = {
        "modao_qianren.json": to_java_json(hilt_cubes + blade_cubes, tex_full, sword_display(), "minecraft:translucent"),
        "modao_qianren_hilt.json": to_java_json(hilt_cubes, tex_hilt, sword_display(), "minecraft:solid"),
        "modao_qianren_scabbard.json": to_java_json(scabbard_cubes, tex_scab, sword_display(), "minecraft:solid"),
        "modao_qianren_sheathed.json": to_java_json(hilt_cubes[:10] + scabbard_cubes, tex_sheathed, sword_display(), "minecraft:solid"),
    }
    for sname, scubes in shards.items():
        # The OBJ flight renderer subtracts (8, 0, 8), not the item GUI centre.
        # Use the same pivot so rolling a low-poly shard does not make it orbit.
        shard = to_java_json(scubes, tex_shard, shard_display(), "minecraft:translucent")
        pivot_y = (max(c["to"][1] for c in scubes) + min(c["from"][1] for c in scubes)) / 2.
        for element in shard["elements"]:
            for field in ("from", "to"):
                element[field] = list(element[field])
                element[field][1] = round(element[field][1] - pivot_y, 6)
            if "rotation" in element:
                rotation = element["rotation"]
                rotation["origin"] = list(rotation["origin"])
                rotation["origin"][1] = round(rotation["origin"][1] - pivot_y, 6)
        exported[f"modao_{sname}.json"] = shard

    exported["modao_blade_only.json"] = to_java_json(blade_cubes, tex_shard, {}, "minecraft:translucent")
    # Match the registered item IDs and both client blade-state thresholds.
    for tier in range(1, 4):
        exported[f"modao_qianren_tier{tier}.json"] = {
            **exported["modao_qianren.json"],
            "overrides": [
                {"predicate": {f"{NAMESPACE}:blade_state": value}, "model": f"{NAMESPACE}:item/modao_qianren_{suffix}"}
                for value, suffix in ((.5, "hilt"), (1., "sheathed"))
            ]
        }
    for fname, data in exported.items():
        (MOD_DIR / fname).write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")

    # 4) Build standalone MC 1.21.1 Low-Poly Resource Pack (folder + ZIP)
    rp_root = OUT / "resourcepack_1.21.1"
    rp_models = rp_root / "assets" / NAMESPACE / "models" / "item"
    rp_tex = rp_root / "assets" / NAMESPACE / "textures" / "item"
    rp_models.mkdir(parents=True, exist_ok=True)
    rp_tex.mkdir(parents=True, exist_ok=True)

    mcmeta = {
        "pack": {
            "pack_format": 34,
            "description": "魔刀千刃 · Blockbench 低模方块版资源包 (MC 1.21.1)",
        }
    }
    (rp_root / "pack.mcmeta").write_text(json.dumps(mcmeta, ensure_ascii=False, indent=2), encoding="utf-8")
    for fname, data in exported.items():
        (rp_models / fname).write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")
    for tname in ("modao_lowpoly_body.png", "modao_lowpoly_blade.png", "modao_lowpoly_scabbard.png"):
        (rp_tex / tname).write_bytes((TEX_DIR / tname).read_bytes())

    zip_path = OUT / "modao_qianren_lowpoly_rp_1.21.1.zip"
    with ZipFile(zip_path, "w", ZIP_DEFLATED) as zf:
        for pth in sorted(rp_root.rglob("*")):
            if pth.is_file():
                zf.write(pth, pth.relative_to(rp_root).as_posix())

    print(f"Low-poly build complete:")
    print(f"  Sword cubes: {len(hilt_cubes)} hilt/root + {len(blade_cubes)} blade = {len(hilt_cubes) + len(blade_cubes)}")
    print(f"  Scabbard cubes: {len(scabbard_cubes)}")
    print(f"  Shard variants: {len(shards)} ({sum(len(v) for v in shards.values())} cubes total)")
    print(f"  Resource pack ZIP: {zip_path}")


if __name__ == "__main__":
    main()
