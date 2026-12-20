"""Export the modular Aris character, 4-slot fine-grained gear, and weapon OBJs into an editable Blockbench 5.0 .bbmodel."""
from __future__ import annotations

import base64
import json
import uuid
from pathlib import Path
from PIL import Image

PROJ = Path(__file__).resolve().parent.parent
OBJ_DIR = PROJ / "obj"
TEX_DIR = PROJ / "textures"
WORK_DIR = PROJ / "work"

TEX_LIST = [
    ("aris_body", "aris_body.png"),
    ("aris_face", "aris_face.png"),
    ("aris_eyemouth", "aris_eyemouth.png"),
    ("aris_hair", "aris_hair.png"),
    ("aris_halo", "aris_halo.png"),
    ("aris_weapon", "aris_weapon.png"),
]
MAT_TO_TEX_IDX = {
    "aris_body": 0,
    "aris_armor": 0,
    "aris_face": 1,
    "aris_eyemouth": 2,
    "aris_hair": 3,
    "aris_halo": 4,
    "aris_weapon": 5,
}


def uid(seed: str) -> str:
    return str(uuid.uuid5(uuid.NAMESPACE_DNS, f"aris_gear.{seed}"))


def parse_obj(path: Path):
    vs, vts = [], []
    faces = []  # (mat, [(vi, vti), ...])
    cur_mat = "aris_body"
    pivot = [0.0, 0.0, 0.0]
    for line in path.read_text(encoding="ascii").splitlines():
        if line.startswith("# pivot_mc "):
            pivot = [float(x) for x in line.split()[2:5]]
        elif line.startswith("v "):
            vs.append([float(x) for x in line.split()[1:4]])
        elif line.startswith("vt "):
            vts.append([float(x) for x in line.split()[1:3]])
        elif line.startswith("usemtl "):
            cur_mat = line.split()[1].strip()
        elif line.startswith("f "):
            toks = line.split()[1:]
            corners = []
            for tok in toks:
                parts = tok.split("/")
                corners.append((int(parts[0]) - 1, int(parts[1]) - 1))
            faces.append((cur_mat, corners))
    return pivot, vs, vts, faces


def main() -> None:
    tex_entries = []
    tex_sizes = {}
    for idx, (key, fname) in enumerate(TEX_LIST):
        fpath = TEX_DIR / fname
        raw = fpath.read_bytes()
        with Image.open(fpath) as im:
            w, h = im.size
        tex_sizes[idx] = (w, h)
        tex_entries.append({
            "name": fname,
            "folder": "",
            "namespace": "aris_gear",
            "id": str(idx),
            "width": w,
            "height": h,
            "uv_width": w,
            "uv_height": h,
            "visible": True,
            "uuid": uid(f"tex.{key}"),
            "internal": True,
            "saved": True,
            "render_mode": "default",
            "render_sides": "front",
            "source": "data:image/png;base64," + base64.b64encode(raw).decode("ascii"),
        })

    # Organized Blockbench outliner structure (16 BB units = 1 MC block)
    # Place weapon cleanly beside Aris's right side (X = -13 BB units, Y = 10 BB units) so nothing overlaps on open!
    sections = [
        ("Character_Aris", 0, [
            ("aris_head", OBJ_DIR / "character/aris_head.obj", None),
            ("aris_hair_tail_l", OBJ_DIR / "character/aris_hair_tail_l.obj", None),
            ("aris_hair_tail_r", OBJ_DIR / "character/aris_hair_tail_r.obj", None),
            ("aris_torso", OBJ_DIR / "character/aris_torso.obj", None),
            ("aris_arm_l", OBJ_DIR / "character/aris_arm_l.obj", None),
            ("aris_arm_r", OBJ_DIR / "character/aris_arm_r.obj", None),
            ("aris_leg_l", OBJ_DIR / "character/aris_leg_l.obj", None),
            ("aris_leg_r", OBJ_DIR / "character/aris_leg_r.obj", None),
        ]),
        ("Slot1_Helmet", 1, [
            ("gear_halo", OBJ_DIR / "gear_parts/gear_halo.obj", None),
            ("gear_headset_l", OBJ_DIR / "gear_parts/gear_headset_l.obj", None),
            ("gear_headset_r", OBJ_DIR / "gear_parts/gear_headset_r.obj", None),
        ]),
        ("Slot2_Chestplate", 2, [
            ("gear_backpack_core", OBJ_DIR / "gear_parts/gear_backpack_core.obj", None),
            ("gear_wing_l", OBJ_DIR / "gear_parts/gear_wing_l.obj", None),
            ("gear_wing_r", OBJ_DIR / "gear_parts/gear_wing_r.obj", None),
            ("gear_cannon_l", OBJ_DIR / "gear_parts/gear_cannon_l.obj", None),
            ("gear_cannon_r", OBJ_DIR / "gear_parts/gear_cannon_r.obj", None),
            ("gear_missilepod_l", OBJ_DIR / "gear_parts/gear_missilepod_l.obj", None),
            ("gear_missilepod_r", OBJ_DIR / "gear_parts/gear_missilepod_r.obj", None),
            ("gear_chest_plate", OBJ_DIR / "gear_parts/gear_chest_plate.obj", None),
            ("gear_arm_bracer_l", OBJ_DIR / "gear_parts/gear_arm_bracer_l.obj", None),
            ("gear_arm_bracer_r", OBJ_DIR / "gear_parts/gear_arm_bracer_r.obj", None),
        ]),
        ("Slot3_Leggings", 3, [
            ("gear_waist_wings", OBJ_DIR / "gear_parts/gear_waist_wings.obj", None),
            ("gear_knee_thruster_l", OBJ_DIR / "gear_parts/gear_knee_thruster_l.obj", None),
            ("gear_knee_thruster_r", OBJ_DIR / "gear_parts/gear_knee_thruster_r.obj", None),
        ]),
        ("Slot4_Boots", 4, [
            ("gear_boot_l", OBJ_DIR / "gear_parts/gear_boot_l.obj", None),
            ("gear_boot_r", OBJ_DIR / "gear_parts/gear_boot_r.obj", None),
            ("gear_thruster_pod_l", OBJ_DIR / "gear_parts/gear_thruster_pod_l.obj", None),
            ("gear_thruster_pod_r", OBJ_DIR / "gear_parts/gear_thruster_pod_r.obj", None),
        ]),
        ("Weapon_Railgun", 5, [
            ("weapon_railgun_body", OBJ_DIR / "weapon/weapon_railgun_body.obj", [-1.10, 0.72, 0.0]),
            ("weapon_railgun_stock", OBJ_DIR / "weapon/weapon_railgun_stock.obj", [-1.10, 0.72, 0.0]),
            ("weapon_railgun_pack_01", OBJ_DIR / "weapon/weapon_railgun_pack_01.obj", [-1.10, 0.72, 0.0]),
            ("weapon_railgun_pack_02", OBJ_DIR / "weapon/weapon_railgun_pack_02.obj", [-1.10, 0.72, 0.0]),
        ]),
    ]

    groups = []
    outliner = []
    elements = []

    for gi, (gname, color, items) in enumerate(sections):
        guuid = uid(f"grp.{gname}")
        groups.append({"name": gname, "uuid": guuid, "origin": [0, 0, 0], "children": [], "color": color, "isOpen": True})
        branch = {"uuid": guuid, "children": [], "isOpen": True}
        outliner.append(branch)

        for name, obj_path, world_shift in items:
            pivot, vs, vts, faces = parse_obj(obj_path)
            shift = world_shift if world_shift is not None else [0.0, 0.0, 0.0]
            # In Blockbench, mesh origin is in BB units (16 = 1 block), and vertices are local to mesh origin!
            origin_bb = [round((pivot[i] + shift[i]) * 16.0, 5) for i in range(3)]

            # Weld identical 3D positions inside BB mesh (Blockbench stores per-face UVs on shared vertex keys!)
            pos_map = {}
            bb_verts = {}
            v_index_to_key = []
            for p in vs:
                kpos = (round(p[0], 5), round(p[1], 5), round(p[2], 5))
                vk = pos_map.get(kpos)
                if vk is None:
                    vk = f"v{len(pos_map):x}"
                    pos_map[kpos] = vk
                    bb_verts[vk] = [round(p[0] * 16.0, 5), round(p[1] * 16.0, 5), round(p[2] * 16.0, 5)]
                v_index_to_key.append(vk)

            bb_faces = {}
            for fi, (mat, corners) in enumerate(faces):
                tidx = MAT_TO_TEX_IDX.get(mat, 0)
                tw, th = tex_sizes[tidx]
                fkeys = [v_index_to_key[vi] for vi, _ in corners]
                # Skip degenerate faces after position welding
                if len(set(fkeys)) < 3:
                    continue
                uv_dict = {}
                for (vi, vti), vk in zip(corners, fkeys):
                    u, v = vts[vti]
                    uv_dict[vk] = [round(u * tw, 3), round((1.0 - v) * th, 3)]
                bb_faces[f"f{fi:x}"] = {
                    "vertices": fkeys,
                    "uv": uv_dict,
                    "texture": tidx,
                }

            euuid = uid(f"el.{name}")
            branch["children"].append(euuid)
            elements.append({
                "type": "mesh",
                "uuid": euuid,
                "name": name,
                "color": color,
                "origin": origin_bb,
                "rotation": [0, 0, 0],
                "vertices": bb_verts,
                "faces": bb_faces,
                "export": True,
                "visibility": name not in ("gear_thruster_pod_l", "gear_thruster_pod_r"),
                "shading": "smooth",
            })

    bbmodel = {
        "meta": {"format_version": "5.0", "model_format": "free", "box_uv": False},
        "name": "aris_gear_overview",
        "resolution": {"width": 512, "height": 512},
        "elements": elements,
        "groups": groups,
        "outliner": outliner,
        "textures": tex_entries,
    }
    out_path = PROJ / "aris_gear_overview.bbmodel"
    out_path.write_text(json.dumps(bbmodel, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print(f"Wrote {out_path} ({out_path.stat().st_size:,} bytes, {len(elements)} editable mesh elements)")


if __name__ == "__main__":
    main()
