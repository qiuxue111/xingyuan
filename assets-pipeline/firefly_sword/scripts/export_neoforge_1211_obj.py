#!/usr/bin/env python3
"""Export our exact 102-cube Firefly Sword Blockbench model to MC 1.21.1 NeoForge
Composite + Dual-Pass OBJ models (opaque cutout hilt + fullbright translucent frosted crystal blade),
preserving 100% exact sub-degree cube angles without MC 1.21.1's 22.5-deg JSON limitation!"""
import json
import math
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[3]
SRC_MODEL = REPO_ROOT / "mods" / "fabric-26.4.1-reference" / "firefly_sword" / "src" / "main" / "resources" / "assets" / "firefly_sword" / "models" / "item" / "firefly_sword.json"
OUT_DIR = REPO_ROOT / "mods" / "neoforge-1.21.1" / "firefly_sword" / "src" / "main" / "resources" / "assets" / "firefly_sword" / "models" / "item"
OUT_DIR.mkdir(parents=True, exist_ok=True)


def rot_pt(pt, origin, axis, angle_deg):
    if abs(angle_deg) < 1e-6:
        return pt
    x, y, z = pt[0] - origin[0], pt[1] - origin[1], pt[2] - origin[2]
    rad = math.radians(angle_deg)
    c, s = math.cos(rad), math.sin(rad)
    if axis == "x":
        ny = y * c - z * s
        nz = y * s + z * c
        nx = x
    elif axis == "y":
        nx = x * c + z * s
        nz = -x * s + z * c
        ny = y
    else:  # z
        nx = x * c - y * s
        ny = x * s + y * c
        nz = z
    return (nx + origin[0], ny + origin[1], nz + origin[2])


def rot_vec(v, axis, angle_deg):
    return rot_pt(v, (0.0, 0.0, 0.0), axis, angle_deg)


def uv_corners(uv, rot_deg):
    """Return 4 (u, v) pairs in [0..1] for quad vertices (TL, BL, BR, TR) with optional MC face UV rotation."""
    u0, v0, u1, v1 = [c / 16.0 for c in uv]
    # Standard MC face mapping for vertices ordered CCW looking at outward face starting from top-left:
    # (u0,v0) -> (u0,v1) -> (u1,v1) -> (u1,v0)
    pts = [(u0, v0), (u0, v1), (u1, v1), (u1, v0)]
    steps = (int(rot_deg) // 90) % 4
    if steps:
        pts = pts[-steps:] + pts[:-steps]
    return pts


def face_def(fname, x0, y0, z0, x1, y1, z1):
    """Return (4 corner 3D coords in CCW outward order starting at UV top-left, outward normal)."""
    if fname == "north":  # -Z: looking from -Z toward +Z, TL=(x1,y1,z0), BL=(x1,y0,z0), BR=(x0,y0,z0), TR=(x0,y1,z0)
        return [(x1, y1, z0), (x1, y0, z0), (x0, y0, z0), (x0, y1, z0)], (0.0, 0.0, -1.0)
    if fname == "south":  # +Z: looking from +Z toward -Z, TL=(x0,y1,z1), BL=(x0,y0,z1), BR=(x1,y0,z1), TR=(x1,y1,z1)
        return [(x0, y1, z1), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1)], (0.0, 0.0, 1.0)
    if fname == "west":   # -X: looking from -X toward +X, TL=(x0,y1,z0), BL=(x0,y0,z0), BR=(x0,y0,z1), TR=(x0,y1,z1)
        return [(x0, y1, z0), (x0, y0, z0), (x0, y0, z1), (x0, y1, z1)], (-1.0, 0.0, 0.0)
    if fname == "east":   # +X: looking from +X toward -X, TL=(x1,y1,z1), BL=(x1,y0,z1), BR=(x1,y0,z0), TR=(x1,y1,z0)
        return [(x1, y1, z1), (x1, y0, z1), (x1, y0, z0), (x1, y1, z0)], (1.0, 0.0, 0.0)
    if fname == "up":     # +Y: looking from +Y down to -Y, TL=(x0,y1,z0), BL=(x0,y1,z1), BR=(x1,y1,z1), TR=(x1,y1,z0)
        return [(x0, y1, z0), (x0, y1, z1), (x1, y1, z1), (x1, y1, z0)], (0.0, 1.0, 0.0)
    if fname == "down":   # -Y: looking from -Y up to +Y, TL=(x0,y0,z1), BL=(x0,y0,z0), BR=(x1,y0,z0), TR=(x1,y0,z1)
        return [(x0, y0, z1), (x0, y0, z0), (x1, y0, z0), (x1, y0, z1)], (0.0, -1.0, 0.0)
    raise ValueError(fname)


def write_obj_mtl(stem, elements, mat_defs):
    obj_lines = [f"# Firefly Sword 1.21.1 NeoForge OBJ ({stem})", f"mtllib {stem}.mtl", ""]
    v_idx = 1
    vt_idx = 1
    vn_idx = 1

    # Group faces by material key
    by_mat = {}
    for el in elements:
        f = el["from"]
        t = el["to"]
        rot = el.get("rotation", {})
        axis = rot.get("axis", "y")
        angle = float(rot.get("angle", 0.0))
        origin = tuple(rot.get("origin", [8.0, 8.0, 8.0]))
        inverted = ((t[0] - f[0]) * (t[1] - f[1]) * (t[2] - f[2])) < 0.0

        for fname, fdata in el["faces"].items():
            tex = fdata["texture"]  # "#0", "#1", "#2"
            mat_name = mat_defs[tex][0]
            corners, norm = face_def(fname, f[0], f[1], f[2], t[0], t[1], t[2])
            if inverted:
                # Flip normal inward to match inverted-hull winding
                norm = (-norm[0], -norm[1], -norm[2])
            rcorners = [rot_pt(c, origin, axis, angle) for c in corners]
            rnorm = rot_vec(norm, axis, angle)
            uvs = uv_corners(fdata["uv"], fdata.get("rotation", 0))
            by_mat.setdefault(mat_name, []).append((rcorners, uvs, rnorm))

    total_quads = 0
    for mat_name, quads in by_mat.items():
        obj_lines.append(f"g {stem}_{mat_name}")
        obj_lines.append(f"usemtl {mat_name}")
        for rcorners, uvs, rnorm in quads:
            for cx, cy, cz in rcorners:
                obj_lines.append(f"v {cx / 16.0:.6f} {cy / 16.0:.6f} {cz / 16.0:.6f}")
            for u, v in uvs:
                obj_lines.append(f"vt {u:.6f} {v:.6f}")
            obj_lines.append(f"vn {rnorm[0]:.6f} {rnorm[1]:.6f} {rnorm[2]:.6f}")
            f_str = " ".join(f"{v_idx + i}/{vt_idx + i}/{vn_idx}" for i in range(4))
            obj_lines.append(f"f {f_str}")
            v_idx += 4
            vt_idx += 4
            vn_idx += 1
            total_quads += 1
        obj_lines.append("")

    (OUT_DIR / f"{stem}.obj").write_text("\n".join(obj_lines), encoding="utf-8")

    mtl_lines = [f"# Firefly Sword 1.21.1 NeoForge MTL ({stem})", ""]
    for tex_key, (mat_name, ka, map_kd) in mat_defs.items():
        if mat_name in by_mat:
            mtl_lines.extend([
                f"newmtl {mat_name}",
                f"Ka {ka}",
                "Kd 1.0000 1.0000 1.0000",
                "Ks 0.0000 0.0000 0.0000",
                "d 1.0000",
                f"map_Kd {map_kd}",
                "",
            ])
    (OUT_DIR / f"{stem}.mtl").write_text("\n".join(mtl_lines), encoding="utf-8")
    return total_quads


def main():
    src = json.loads(SRC_MODEL.read_text(encoding="utf-8"))
    elements = src["elements"]

    hilt_els = []
    blade_els = []
    for el in elements:
        textures_used = {fd["texture"] for fd in el["faces"].values()}
        if "#1" in textures_used or "#2" in textures_used:
            blade_els.append(el)
        else:
            hilt_els.append(el)

    hilt_quads = write_obj_mtl(
        "firefly_sword_hilt",
        hilt_els,
        {"#0": ("hilt_mat", "0.0000 0.0000 0.0000", "#0")},
    )
    blade_quads = write_obj_mtl(
        "firefly_sword_blade",
        blade_els,
        {
            "#1": ("blade_mat", "1.0000 1.0000 1.0000", "#1"),
            "#2": ("glow_mat", "1.0000 1.0000 1.0000", "#2"),
        },
    )

    composite = {
        "loader": "neoforge:composite",
        "textures": {
            "particle": "firefly_sword:item/firefly_sword"
        },
        "display": src["display"],
        "children": {
            "hilt": {
                "loader": "neoforge:obj",
                "model": "firefly_sword:models/item/firefly_sword_hilt.obj",
                "render_type": "minecraft:cutout",
                "automatic_culling": False,
                "shade_quads": True,
                "flip_v": False,
                "emissive_ambient": False,
                "textures": {
                    "0": "firefly_sword:item/firefly_sword"
                }
            },
            "blade": {
                "loader": "neoforge:obj",
                "model": "firefly_sword:models/item/firefly_sword_blade.obj",
                "render_type": "minecraft:translucent",
                "automatic_culling": False,
                "shade_quads": False,
                "flip_v": False,
                "emissive_ambient": True,
                "textures": {
                    "1": "firefly_sword:item/firefly_sword_blade",
                    "2": "firefly_sword:item/firefly_sword_glow"
                }
            }
        },
        "item_render_order": ["hilt", "blade"]
    }
    (OUT_DIR / "firefly_sword.json").write_text(json.dumps(composite, indent=2), encoding="utf-8")

    # Resonant SlashBlade-linked variant uses OUR EXACT Firefly Sword model (NOT a katana!)
    resonant = {"parent": "firefly_sword:item/firefly_sword"}
    (OUT_DIR / "firefly_sword_resonant.json").write_text(json.dumps(resonant, indent=2), encoding="utf-8")

    print(f"Exported NeoForge 1.21.1 Composite OBJ model cleanly!")
    print(f"  Hilt : {len(hilt_els)} cubes ({hilt_quads} quads) -> minecraft:cutout")
    print(f"  Blade: {len(blade_els)} cubes ({blade_quads} quads) -> minecraft:translucent + emissive fullbright")


if __name__ == "__main__":
    main()
