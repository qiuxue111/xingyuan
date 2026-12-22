"""Generate a crisp Minecraft-native Blockbench pure-cuboid Y-forked Miku Leek:
- 12 watertight pure cuboids (java_block / MC 1.21.1 legal +-22.5 deg rotations only, zero Z-fighting)
- Crisp 32x32 hand-crafted pixel-art texture (miku_leek_block.png)
- Crisp 32x32 pixel-art 2D GUI icon (miku_twin_leek_gui_icon.png)
- Editable Blockbench project (.bbmodel)
- Native Minecraft Java Item JSON (miku_leek_3d.json) with exact Tang-Dao display transforms
"""
from __future__ import annotations

import base64
import copy
import io
import json
import uuid
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
BB_DIR = ROOT / "blockbench"
MOD_RES = Path(__file__).resolve().parents[3] / "mods" / "neoforge-1.21.1" / "miku_twinblades" / "src" / "main" / "resources" / "assets" / "miku_twinblades"
MOD_MODELS = MOD_RES / "models" / "item"
MOD_TEX = MOD_RES / "textures" / "item"

BB_DIR.mkdir(parents=True, exist_ok=True)
MOD_MODELS.mkdir(parents=True, exist_ok=True)
MOD_TEX.mkdir(parents=True, exist_ok=True)


def hex_rgba(h: str, a: int = 255) -> tuple[int, int, int, int]:
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def build_block_texture() -> Image.Image:
    """Build crisp 32x32 hard-edge Minecraft pixel-art atlas for the 12 pure-cuboid Miku Leek.
    UV coordinates in Minecraft JSON are in 0..16 space (1 UV unit = 2 pixels).
    Layout:
      [x=0..7,  y=0..23]  Strip 1 (u=0..4,  v=0..12): Lower Pearl-White Stalk
      [x=8..15, y=0..15]  Strip 2 (u=4..8,  v=0..8) : White->Green Sheath & Mid Green Stem
      [x=16..23,y=0..23]  Strip 3 (u=8..12, v=0..12): Upper Y-Fork Bright Spring-Green Leaves
      [x=24..31,y=0..7]   Cap A   (u=12..16,v=0..4) : Hollow Cut Leaf Tip Cap
      [x=24..31,y=8..15]  Cap B   (u=12..16,v=4..8) : Rounded Cream Root Base Cap
      [x=24..31,y=16..23] Cap C   (u=12..16,v=8..12): Green Stem Crotch Shoulder Cap
      [x=24..31,y=24..31] Cap D   (u=12..16,v=12..16): Pearl-White Stalk Shoulder Cap
      [x=0..15, y=24..31] Extra   (u=0..8,  v=12..16): Subtle Transition Collar Strip
    """
    img = Image.new("RGBA", (32, 32), hex_rgba("#5AC93A"))
    px = img.load()

    # --- Strip 1: Lower White Stalk (x=0..7, y=0..23) ---
    # 8px wide vertical fibrous shading: bright highlight on columns 2..4, gentle soft shadow on edges 0 & 7
    white_cols = [
        "#DCE7D8", "#EDF4EA", "#FFFFFF", "#F8FCF6",
        "#F2F8EF", "#E7F0E3", "#DCE7D8", "#D0DDD0",
    ]
    mint_top_cols = [
        "#C3E8B5", "#D7F3CA", "#E7FAD9", "#DFF6CE",
        "#D3F0C1", "#C6E8B4", "#BBE0A8", "#B0D69D",
    ]
    root_bot_cols = [
        "#CFC8B2", "#DFD9C5", "#EAE5D4", "#E5DFCD",
        "#DDD6C2", "#D5CEB9", "#CBC4AE", "#C1B9A2",
    ]
    for y in range(24):
        for x in range(8):
            if y <= 2:
                # Top collar pale mint step
                c = mint_top_cols[x] if (y == 0 or (y == 1 and x % 2 == 0)) else white_cols[x]
            elif y >= 20:
                # Warm ivory-cream root base
                c = root_bot_cols[x] if (y >= 21 or x in (0, 1, 6, 7)) else white_cols[x]
            else:
                # Clean fibrous vertical white stalk ribs
                if x == 3 and (y % 4 == 1):
                    c = "#FFFFFF"
                elif x == 5 and (y % 3 == 0):
                    c = "#E0EBDC"
                else:
                    c = white_cols[x]
            px[x, y] = hex_rgba(c)

    # --- Strip 2: Mid Stem & White->Green Sheath (x=8..15, y=0..15) ---
    green_mid_cols = [
        "#48B32D", "#5ECC40", "#76E254", "#8AF067",
        "#7CE659", "#66D347", "#52BE36", "#44A92A",
    ]
    green_pale_cols = [
        "#7AD660", "#96E67B", "#B3F49A", "#C4F8AE",
        "#B0F096", "#95E27A", "#7ED164", "#6DC054",
    ]
    for y in range(16):
        for i in range(8):
            x = 8 + i
            # Stepped diagonal pixel sheath transition at y=11..15
            step_offset = 1 if i in (2, 3, 4) else (0 if i in (1, 5) else -1)
            eff_y = y + step_offset
            if eff_y >= 14:
                c = white_cols[i]
            elif eff_y >= 12:
                c = mint_top_cols[i]
            elif eff_y >= 9:
                c = green_pale_cols[i]
            else:
                # Crisp pixel rib highlights
                if i == 3 and y % 3 == 1:
                    c = "#9CF77A"
                elif i == 6 and y % 3 == 2:
                    c = "#45AC2B"
                else:
                    c = green_mid_cols[i]
            px[x, y] = hex_rgba(c)

    # --- Strip 3: Upper Y-Fork Vibrant Spring-Green Leaves (x=16..23, y=0..23) ---
    leaf_tip_cols = [
        "#61D142", "#7BE757", "#94F570", "#AAFC87",
        "#98F674", "#7FE85B", "#69D748", "#55C037",
    ]
    leaf_mid_cols = [
        "#46B22B", "#5ECD3F", "#75E252", "#88EF64",
        "#79E456", "#62D142", "#4EBC32", "#3FA626",
    ]
    leaf_base_cols = [
        "#3A9D23", "#4DB831", "#60CD40", "#70DB4E",
        "#62CE42", "#50B934", "#3FA427", "#348F1E",
    ]
    for y in range(24):
        for i in range(8):
            x = 16 + i
            if y <= 5:
                c = leaf_tip_cols[i]
                if y == 0 and i in (2, 3, 4):
                    c = "#BAFF9A"
            elif y <= 17:
                c = leaf_mid_cols[i]
                if i == 3 and y % 4 == 2:
                    c = "#99F676"
                elif i == 5 and y % 4 == 0:
                    c = "#50BE34"
            else:
                c = leaf_base_cols[i]
            px[x, y] = hex_rgba(c)

    # --- Extra Strip: Sheath Collar Band (x=0..15, y=24..31) ---
    for y in range(24, 32):
        for x in range(16):
            i = x % 8
            if y <= 26:
                c = green_pale_cols[i]
            elif y <= 28:
                c = mint_top_cols[i]
            else:
                c = white_cols[i]
            px[x, y] = hex_rgba(c)

    # --- Cap A: Cut Leaf Tip Cap (x=24..31, y=0..7) ---
    # Concentric crisp Minecraft pixel leek ring: lush green outer rim, bright lime inner ring, fresh pale-green hollow center
    for dy in range(8):
        for dx in range(8):
            dist = max(abs(dx - 3.5), abs(dy - 3.5))
            if dist >= 3.0:
                c = "#56C638"
            elif dist >= 2.0:
                c = "#86EE62"
            elif dist >= 1.0:
                c = "#C6F9AD"
            else:
                c = "#4AA82E"
            px[24 + dx, dy] = hex_rgba(c)

    # --- Cap B: Cream Root Base Cap (x=24..31, y=8..15) ---
    for dy in range(8):
        for dx in range(8):
            dist = max(abs(dx - 3.5), abs(dy - 3.5))
            if dist >= 3.0:
                c = "#D2CBB6"
            elif dist >= 1.8:
                c = "#E5E0CE"
            else:
                c = "#C2B69A"
            px[24 + dx, 8 + dy] = hex_rgba(c)

    # --- Cap C: Green Stem Shoulder Cap (x=24..31, y=16..23) ---
    for dy in range(8):
        for dx in range(8):
            dist = max(abs(dx - 3.5), abs(dy - 3.5))
            c = "#4BB630" if dist >= 2.8 else ("#68D748" if dist >= 1.5 else "#7BE65A")
            px[24 + dx, 16 + dy] = hex_rgba(c)

    # --- Cap D: White Stalk Shoulder Cap (x=24..31, y=24..31) ---
    for dy in range(8):
        for dx in range(8):
            dist = max(abs(dx - 3.5), abs(dy - 3.5))
            c = "#D7E3D2" if dist >= 2.8 else ("#EEF6EA" if dist >= 1.5 else "#F9FDF7")
            px[24 + dx, 24 + dy] = hex_rgba(c)

    return img


def build_pixel_gui_icon() -> Image.Image:
    """Build a crisp 32x32 pixel-art 2D Minecraft inventory icon for the Blockbench Pure-Cuboid Y-Forked Miku Leek.
    Hard-edge pixel silhouette matching the user's photo orientation (bottom-left root -> top-right Y-fork),
    with a crisp dark-emerald/teal outer pixel outline and bright luminous highlights.
    """
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    px = img.load()

    # Draw pixel-art grid cleanly using explicit distance to crisp blocky segments (no AA blur!)
    def dist_seg(x: float, y: float, x1: float, y1: float, x2: float, y2: float) -> tuple[float, float]:
        vx, vy = x2 - x1, y2 - y1
        l2 = vx * vx + vy * vy
        t = max(0.0, min(1.0, ((x - x1) * vx + (y - y1) * vy) / l2))
        cx, cy = x1 + t * vx, y1 + t * vy
        return (((x - cx) ** 2 + (y - cy) ** 2) ** 0.5, t)

    # Segments in 32x32 pixel coords (y down):
    # Stalk: (6, 27) -> (14, 17)
    # Green mid stem: (14, 17) -> (18, 12)
    # Left taller leaf: (18, 12) -> (19, 4)
    # Right side leaf: (18, 12) -> (26, 6)
    mask = [[0] * 32 for _ in range(32)]  # 0=empty, 1=white, 2=transition, 3=green_mid, 4=leaf_bright

    for y in range(32):
        for x in range(32):
            d_s, t_s = dist_seg(x, y, 6.0, 27.0, 14.0, 17.0)
            d_m, t_m = dist_seg(x, y, 14.0, 17.0, 18.2, 11.8)
            d_l, t_l = dist_seg(x, y, 18.2, 11.8, 18.8, 4.0)
            d_r, t_r = dist_seg(x, y, 18.2, 11.8, 25.8, 5.8)

            # Determine interior crisp blocky thickness
            if d_l <= 1.85:
                mask[y][x] = 4 if t_l > 0.35 else 3
            if d_r <= 1.75:
                mask[y][x] = max(mask[y][x], 4 if t_r > 0.35 else 3)
            if d_m <= 2.05:
                mask[y][x] = max(mask[y][x], 2 if t_m < 0.25 else 3)
            if d_s <= 1.85:
                if t_s > 0.86:
                    mask[y][x] = max(mask[y][x], 2)
                else:
                    mask[y][x] = 1

    # Paint interior with crisp directional Minecraft pixel shading (top-left lit, bottom-right shaded)
    for y in range(32):
        for x in range(32):
            m = mask[y][x]
            if m == 0:
                continue
            # Check if near top-left edge (highlight) or bottom-right edge (shade)
            tl_empty = (x == 0 or y == 0 or mask[y - 1][x] == 0 or mask[y][x - 1] == 0)
            br_empty = (x == 31 or y == 31 or mask[y + 1][x] == 0 or mask[y][x + 1] == 0)

            if m == 1:  # White stalk
                if x <= 7 and y >= 26:
                    col = "#DDD6C2" if br_empty else "#ECE7D8"
                elif tl_empty:
                    col = "#FFFFFF"
                elif br_empty:
                    col = "#D4E1D0"
                else:
                    col = "#F3FAF0"
            elif m == 2:  # Transition sheath
                col = "#DCFAD0" if tl_empty else ("#9BE683" if br_empty else "#C1F4A8")
            elif m == 3:  # Mid green stem
                col = "#8DF06A" if tl_empty else ("#41A828" if br_empty else "#62D442")
            else:  # Bright upper leaves
                col = "#B0FF8D" if tl_empty else ("#4CC032" if br_empty else "#7AE858")
            px[x, y] = hex_rgba(col)

    # Crisp 1px Minecraft pixel-art dark outline (emerald-teal for leaves, cool slate-mint for stalk)
    for y in range(32):
        for x in range(32):
            if mask[y][x] != 0:
                continue
            adj = []
            for dy, dx in ((-1, 0), (1, 0), (0, -1), (0, 1)):
                ny, nx = y + dy, x + dx
                if 0 <= ny < 32 and 0 <= nx < 32 and mask[ny][nx] != 0:
                    adj.append(mask[ny][nx])
            if adj:
                dom = max(adj)
                if dom == 1:
                    px[x, y] = hex_rgba("#6E8778")
                else:
                    px[x, y] = hex_rgba("#1E6922")

    return img


def make_display_transforms() -> dict:
    """Exact calibrated display transforms matching Miku Twin Tang-Dao so all 1P/3P/YSM/boomerang poses align seamlessly."""
    return {
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0.0, 5.2, 1.0], "scale": [0.56, 0.56, 0.56]},
        "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0.0, 5.2, 1.0], "scale": [0.56, 0.56, 0.56]},
        "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [0.0, 5.888, 0.0], "scale": [0.46, 0.46, 0.46]},
        "firstperson_lefthand": {"rotation": [0, 0, 0], "translation": [0.0, 5.888, 0.0], "scale": [0.46, 0.46, 0.46]},
        "ground": {"rotation": [0, 0, 45], "translation": [0.0, 3.4, 0.0], "scale": [0.36, 0.36, 0.36]},
        "gui": {"rotation": [0, 90, -45], "translation": [-1.2, -1.2, 0.0], "scale": [0.44, 0.44, 0.44]},
        "head": {"rotation": [0, 90, -45], "translation": [0.0, 11.0, 0.0], "scale": [0.5, 0.5, 0.5]},
        "fixed": {"rotation": [0, -90, 45], "translation": [1.2, -1.2, 0.0], "scale": [0.46, 0.46, 0.46]},
    }


def make_cube(
    name: str,
    group: str,
    from_pt: list[float],
    to_pt: list[float],
    side_uv: list[float],
    up_uv: list[float],
    down_uv: list[float],
    rot_origin: list[float] | None = None,
    rot_axis: str = "x",
    rot_angle: float = 0.0,
) -> dict:
    """Create a canonical cube spec usable for both .bbmodel and MC Java JSON export."""
    return {
        "uuid": str(uuid.uuid5(uuid.NAMESPACE_DNS, f"miku_leek_block.{group}.{name}")),
        "name": name,
        "group": group,
        "from": from_pt,
        "to": to_pt,
        "rot_origin": rot_origin if rot_origin is not None else [8.0, 0.0, 8.0],
        "rot_axis": rot_axis,
        "rot_angle": rot_angle,
        "faces": {
            "north": side_uv,
            "east": side_uv,
            "south": side_uv,
            "west": side_uv,
            "up": up_uv,
            "down": down_uv,
        },
    }


def build_cubes() -> list[dict]:
    """12 pure Minecraft cuboids (0 deg & +-22.5 deg single-axis rotations only; MC 1.21.1 java_block 100% legal)."""
    # UV constants in MC 0..16 space (on 32x32 atlas, 1 UV unit = 2 pixels):
    UV_WHITE_ROOT = [0, 9.5, 4, 12]
    UV_WHITE_LOWER = [0, 8, 4, 11]
    UV_WHITE_SHAFT = [0, 1, 4, 10.5]
    UV_SHEATH_BAND = [0, 12, 4, 16]
    UV_GREEN_LOWER = [4, 2, 8, 7.5]
    UV_GREEN_CROTCH = [4, 0, 8, 4.5]
    UV_LEAF_BASE = [8, 6, 12, 12]
    UV_LEAF_UPPER = [8, 1.5, 12, 7.5]
    UV_LEAF_TIP = [8, 0, 12, 2.5]

    UV_CAP_LEAF = [12, 0, 16, 4]
    UV_CAP_ROOT = [12, 4, 16, 8]
    UV_CAP_GREEN = [12, 8, 16, 12]
    UV_CAP_WHITE = [12, 12, 16, 16]

    cubes = [
        # --- Group 1: stalk (Pearl-White Lower Stalk & Root Bulb, Y=-9.0..+5.3) ---
        make_cube("root_tip", "stalk", [7.0, -9.0, 7.0], [9.0, -8.0, 9.0],
                  UV_WHITE_ROOT, UV_CAP_WHITE, UV_CAP_ROOT),
        make_cube("root_taper", "stalk", [6.75, -8.0, 6.75], [9.25, -6.5, 9.25],
                  UV_WHITE_LOWER, UV_CAP_WHITE, UV_CAP_ROOT),
        make_cube("stalk_white_shaft", "stalk", [6.5, -6.5, 6.5], [9.5, 4.4, 9.5],
                  UV_WHITE_SHAFT, UV_CAP_WHITE, UV_CAP_WHITE),
        make_cube("sheath_collar", "stalk", [6.44, 3.9, 6.44], [9.56, 5.3, 9.56],
                  UV_SHEATH_BAND, UV_CAP_GREEN, UV_CAP_WHITE),

        # --- Group 2: stem (Spring-Green Mid Stem & Y-Crotch Flare, Y=+5.3..+12.6) ---
        make_cube("stem_green_lower", "stem", [6.5, 5.3, 6.5], [9.5, 9.6, 9.5],
                  UV_GREEN_LOWER, UV_CAP_GREEN, UV_CAP_WHITE),
        make_cube("stem_green_crotch", "stem", [6.46, 9.6, 6.38], [9.54, 12.5, 9.62],
                  UV_GREEN_CROTCH, UV_CAP_GREEN, UV_CAP_GREEN),

        # --- Group 3: leaf_left (Taller Main Leaf, -22.5 deg around X -> opens toward -Z) ---
        make_cube("leaf_left_base", "leaf_left", [6.62, 11.2, 6.22], [9.38, 18.2, 8.78],
                  UV_LEAF_BASE, UV_CAP_GREEN, UV_CAP_GREEN,
                  rot_origin=[8.0, 12.0, 7.45], rot_axis="x", rot_angle=-22.5),
        make_cube("leaf_left_upper", "leaf_left", [6.85, 18.2, 6.42], [9.15, 22.8, 8.58],
                  UV_LEAF_UPPER, UV_CAP_LEAF, UV_CAP_GREEN,
                  rot_origin=[8.0, 12.0, 7.45], rot_axis="x", rot_angle=-22.5),
        make_cube("leaf_left_cap", "leaf_left", [7.15, 22.8, 6.7], [8.85, 23.6, 8.3],
                  UV_LEAF_TIP, UV_CAP_LEAF, UV_CAP_GREEN,
                  rot_origin=[8.0, 12.0, 7.45], rot_axis="x", rot_angle=-22.5),

        # --- Group 4: leaf_right (Shorter Asymmetric Branch Leaf, +22.5 deg around X -> opens toward +Z) ---
        make_cube("leaf_right_base", "leaf_right", [6.68, 11.1, 7.28], [9.32, 17.4, 9.78],
                  UV_LEAF_BASE, UV_CAP_GREEN, UV_CAP_GREEN,
                  rot_origin=[8.0, 11.9, 8.55], rot_axis="x", rot_angle=22.5),
        make_cube("leaf_right_upper", "leaf_right", [6.9, 17.4, 7.48], [9.1, 21.3, 9.58],
                  UV_LEAF_UPPER, UV_CAP_LEAF, UV_CAP_GREEN,
                  rot_origin=[8.0, 11.9, 8.55], rot_axis="x", rot_angle=22.5),
        make_cube("leaf_right_cap", "leaf_right", [7.2, 21.3, 7.78], [8.8, 22.1, 9.28],
                  UV_LEAF_TIP, UV_CAP_LEAF, UV_CAP_GREEN,
                  rot_origin=[8.0, 11.9, 8.55], rot_axis="x", rot_angle=22.5),
    ]
    return cubes


def export_java_json(cubes: list[dict], out_path: Path) -> dict:
    """Export pure native Minecraft 1.21.1 Java Item JSON (zero OBJ loader, zero illegal angles)."""
    elements = []
    for c in cubes:
        elem: dict = {
            "name": c["name"],
            "from": c["from"],
            "to": c["to"],
            "faces": {
                face: {"uv": uv, "texture": "#0"}
                for face, uv in c["faces"].items()
            },
        }
        if abs(c["rot_angle"]) > 1e-6:
            elem["rotation"] = {
                "angle": c["rot_angle"],
                "axis": c["rot_axis"],
                "origin": c["rot_origin"],
            }
        elements.append(elem)

    model = {
        "credit": "Made with Blockbench (Pure Cuboid Miku Leek)",
        "texture_size": [32, 32],
        "gui_light": "front",
        "textures": {
            "0": "miku_twinblades:item/miku_leek_block",
            "particle": "miku_twinblades:item/miku_leek_block",
        },
        "elements": elements,
        "display": make_display_transforms(),
    }
    out_path.write_text(json.dumps(model, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return model


def export_bbmodel(cubes: list[dict], tex_img: Image.Image, tex_path: Path, out_path: Path) -> dict:
    """Export an editable Blockbench 5.x java_block .bbmodel project with embedded PNG texture."""
    buf = io.BytesIO()
    tex_img.save(buf, format="PNG")
    b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    tex_uuid = str(uuid.uuid5(uuid.NAMESPACE_DNS, "miku_leek_block.texture.0"))

    bb_elements = []
    groups_map: dict[str, list[str]] = {"stalk": [], "stem": [], "leaf_left": [], "leaf_right": []}

    for c in cubes:
        rot_vec = [0.0, 0.0, 0.0]
        axis_idx = {"x": 0, "y": 1, "z": 2}[c["rot_axis"]]
        rot_vec[axis_idx] = c["rot_angle"]

        # Blockbench java_block stores UVs in 0..16 logical resolution space when resolution is 16x16
        # (and with resolution 32x32? Wait: in Blockbench java_block format, UV space is ALWAYS 0..16 regardless of PNG size!)
        bb_elem = {
            "name": c["name"],
            "box_uv": False,
            "rescale": False,
            "locked": False,
            "light_emission": 0,
            "render_order": "default",
            "allow_mirror_modeling": True,
            "from": c["from"],
            "to": c["to"],
            "autouv": 0,
            "color": 3 if c["group"] != "stalk" else 0,
            "origin": c["rot_origin"],
            "rotation": rot_vec,
            "faces": {
                face: {"uv": uv, "texture": 0}
                for face, uv in c["faces"].items()
            },
            "type": "cube",
            "uuid": c["uuid"],
        }
        bb_elements.append(bb_elem)
        groups_map[c["group"]].append(c["uuid"])

    outliner = []
    group_origins = {
        "stalk": [8, 0, 8],
        "stem": [8, 9, 8],
        "leaf_left": [8, 12.2, 7.2],
        "leaf_right": [8, 12.0, 8.8],
    }
    for gname, children in groups_map.items():
        outliner.append({
            "name": gname,
            "origin": group_origins[gname],
            "color": 3 if gname != "stalk" else 0,
            "uuid": str(uuid.uuid5(uuid.NAMESPACE_DNS, f"miku_leek_block.group.{gname}")),
            "export": True,
            "mirror_uv": False,
            "isOpen": True,
            "locked": False,
            "visibility": True,
            "autouv": 0,
            "children": children,
        })

    bb = {
        "meta": {"format_version": "4.10", "model_format": "java_block", "box_uv": False},
        "name": "miku_leek_block",
        "model_identifier": "miku_twinblades:item/miku_leek_3d",
        "visible_box": [1, 1, 0],
        "variable_placeholders": "",
        "variable_placeholder_buttons": [],
        "timeline_setups": [],
        "unhandled_root_fields": {},
        "resolution": {"width": 16, "height": 16},
        "elements": bb_elements,
        "outliner": outliner,
        "textures": [
            {
                "path": str(tex_path),
                "name": "miku_leek_block.png",
                "folder": "item",
                "namespace": "miku_twinblades",
                "id": "0",
                "group": "",
                "width": 32,
                "height": 32,
                "uv_width": 16,
                "uv_height": 16,
                "particle": True,
                "use_as_default": False,
                "layers_enabled": False,
                "sync_to_project": "",
                "render_mode": "default",
                "render_sides": "auto",
                "frame_time": 1,
                "frame_order_type": "loop",
                "frame_order": "",
                "frame_interpolate": False,
                "visible": True,
                "internal": True,
                "saved": True,
                "uuid": tex_uuid,
                "relative_path": str(tex_path),
                "source": f"data:image/png;base64,{b64}",
            }
        ],
        "display": make_display_transforms(),
    }
    out_path.write_text(json.dumps(bb, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return bb


def main() -> None:
    tex_img = build_block_texture()
    tex_path = MOD_TEX / "miku_leek_block.png"
    tex_img.save(tex_path)
    tex_img.save(BB_DIR / "miku_leek_block.png")

    icon_img = build_pixel_gui_icon()
    icon_path = MOD_TEX / "miku_twin_leek_gui_icon.png"
    icon_img.save(icon_path)
    icon_img.save(BB_DIR / "miku_twin_leek_gui_icon.png")

    cubes = build_cubes()
    java_path = MOD_MODELS / "miku_leek_3d.json"
    export_java_json(cubes, java_path)

    bb_path = BB_DIR / "miku_leek_block.bbmodel"
    export_bbmodel(cubes, tex_img, tex_path, bb_path)

    # Also update miku_leek_leaves_only.json to point to the pure-cuboid model (or keep clean)
    print(f"OK | cubes={len(cubes)} faces={len(cubes) * 6}")
    print(f"  texture : {tex_path}")
    print(f"  gui_icon: {icon_path}")
    print(f"  java_mod: {java_path}")
    print(f"  bbmodel : {bb_path}")


if __name__ == "__main__":
    main()
