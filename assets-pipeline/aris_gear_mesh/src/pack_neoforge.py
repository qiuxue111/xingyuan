"""Package NeoForge 1.21.1 resource pack, dual-mode mounts.json, and ZIP archive.

Follows workspace conventions:
- Item model (`models/item/aris_railgun.json`): NeoForge `neoforge:obj` loader,
  block-unit corner origin, `flip_v=false` with pre-flipped V (`1 - v`), `map_Kd #0`,
  and calibrated display poses (matching `castorice_scythe_mesh`).
- Entity/Armor/Player OBJs (`models/entity/aris_gear/`): +Y up, +Z forward, +X left,
  CCW winding, matching `v/vt/vn` positive 1-based indices, `# pivot_mc` header
  (matching `pollux_dragon_mesh`).
- Dual-mode mount config (`aris_gear_mounts.json`):
  1. Aris articulated character hierarchy + exact fitted armor mounts
  2. Steve 4-slot floating armor mounts (head, back, legs, feet)
"""
from __future__ import annotations

import json
import math
from hashlib import sha256
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

import numpy as np

PROJ = Path(__file__).resolve().parent.parent
OBJ_DIR = PROJ / "obj"
TEX_DIR = PROJ / "textures"
WORK_DIR = PROJ / "work"
NEO_DIR = PROJ / "neoforge_1.21.1"
MOD_ID = "aris_gear"

MAT_TEX = {
    "aris_body": ("aris_body.png", False),
    "aris_armor": ("aris_body.png", False),
    "aris_face": ("aris_face.png", False),
    "aris_eyemouth": ("aris_eyemouth.png", False),
    "aris_hair": ("aris_hair.png", False),
    "aris_halo": ("aris_halo.png", True),
    "aris_weapon": ("aris_weapon.png", False),
}


def pretty(obj) -> str:
    return json.dumps(obj, ensure_ascii=False, indent=2) + "\n"


def vec_sub(a, b):
    return [round(a[i] - b[i], 6) for i in range(3)]


def build_mounts_json(meta: dict) -> dict:
    ch = meta["character"]
    gp = meta["gear_parts"]
    sl = meta["armor_slots"]
    wp = meta["weapon"]

    torso_p = ch["aris_torso"]["pivot_mc"]
    head_p = ch["aris_head"]["pivot_mc"]
    arm_l_p = ch["aris_arm_l"]["pivot_mc"]
    arm_r_p = ch["aris_arm_r"]["pivot_mc"]
    leg_l_p = ch["aris_leg_l"]["pivot_mc"]
    leg_r_p = ch["aris_leg_r"]["pivot_mc"]
    back_p = gp["gear_backpack_core"]["pivot_mc"]

    # 1. Aris articulated character hierarchy (all offsets in MC blocks, +X left, +Y up, +Z forward)
    aris_hierarchy = {
        "coordinate_system": "+X left, +Y up, +Z forward (Minecraft/NeoForge blocks)",
        "mc_scale": meta["mc_scale"],
        "total_height_unarmored_blocks": round(ch["aris_unarmored_full"]["local_bbox_max"][1], 4),
        "total_height_armored_with_halo_blocks": round(ch["aris_armored_full"]["local_bbox_max"][1], 4),
        "eye_height_blocks": 1.22,
        "arm_rest_apose_roll_deg": meta["arm_rest_apose_roll_deg"],
        "note": "In rest pose, arms angle outward by arm_rest_apose_roll_deg around Z. Rotate arm_l by -42 deg Z and arm_r by +42 deg Z for relaxed straight-down Minecraft idle arms.",
        "parts": {
            "aris_torso": {
                "obj": "models/entity/aris_gear/character/aris_torso.obj",
                "parent": "root",
                "world_pivot": torso_p,
                "offset_from_parent": torso_p,
                "mc_part": "body",
            },
            "aris_head": {
                "obj": "models/entity/aris_gear/character/aris_head.obj",
                "parent": "aris_torso",
                "world_pivot": head_p,
                "offset_from_parent": vec_sub(head_p, torso_p),
                "mc_part": "head",
            },
            "aris_hair_tail_l": {
                "obj": "models/entity/aris_gear/character/aris_hair_tail_l.obj",
                "parent": "aris_head",
                "world_pivot": ch["aris_hair_tail_l"]["pivot_mc"],
                "offset_from_parent": vec_sub(ch["aris_hair_tail_l"]["pivot_mc"], head_p),
                "mc_part": "head_secondary_sway",
            },
            "aris_hair_tail_r": {
                "obj": "models/entity/aris_gear/character/aris_hair_tail_r.obj",
                "parent": "aris_head",
                "world_pivot": ch["aris_hair_tail_r"]["pivot_mc"],
                "offset_from_parent": vec_sub(ch["aris_hair_tail_r"]["pivot_mc"], head_p),
                "mc_part": "head_secondary_sway",
            },
            "aris_arm_l": {
                "obj": "models/entity/aris_gear/character/aris_arm_l.obj",
                "parent": "aris_torso",
                "world_pivot": arm_l_p,
                "offset_from_parent": vec_sub(arm_l_p, torso_p),
                "mc_part": "left_arm",
            },
            "aris_arm_r": {
                "obj": "models/entity/aris_gear/character/aris_arm_r.obj",
                "parent": "aris_torso",
                "world_pivot": arm_r_p,
                "offset_from_parent": vec_sub(arm_r_p, torso_p),
                "mc_part": "right_arm",
            },
            "aris_leg_l": {
                "obj": "models/entity/aris_gear/character/aris_leg_l.obj",
                "parent": "root",
                "world_pivot": leg_l_p,
                "offset_from_parent": leg_l_p,
                "mc_part": "left_leg",
            },
            "aris_leg_r": {
                "obj": "models/entity/aris_gear/character/aris_leg_r.obj",
                "parent": "root",
                "world_pivot": leg_r_p,
                "offset_from_parent": leg_r_p,
                "mc_part": "right_leg",
            },
        },
        "full_references": {
            "unarmored": "models/entity/aris_gear/character/aris_unarmored_full.obj",
            "armored": "models/entity/aris_gear/character/aris_armored_full.obj",
        },
    }

    # 2. Aris Fitted Mode: zero-gap mounts onto Aris's articulated parts
    aris_fitted = {
        "helmet": {
            "combined_obj": "models/entity/aris_gear/armor_slots/armor_helmet.obj",
            "combined_attach_to": "aris_head",
            "combined_offset": vec_sub(sl["armor_helmet"]["pivot_mc"], head_p),
            "subparts": [
                {"name": "gear_halo", "obj": "models/entity/aris_gear/gear_parts/gear_halo.obj", "attach_to": "aris_head", "offset": vec_sub(gp["gear_halo"]["pivot_mc"], head_p), "rotation_deg": [0, 0, 0], "emissive": True},
                {"name": "gear_headset_l", "obj": "models/entity/aris_gear/gear_parts/gear_headset_l.obj", "attach_to": "aris_head", "offset": vec_sub(gp["gear_headset_l"]["pivot_mc"], head_p), "rotation_deg": [0, 0, 0]},
                {"name": "gear_headset_r", "obj": "models/entity/aris_gear/gear_parts/gear_headset_r.obj", "attach_to": "aris_head", "offset": vec_sub(gp["gear_headset_r"]["pivot_mc"], head_p), "rotation_deg": [0, 0, 0]},
            ],
        },
        "chestplate": {
            "combined_obj": "models/entity/aris_gear/armor_slots/armor_chestplate_fitted.obj",
            "combined_attach_to": "aris_torso",
            "combined_offset": vec_sub(sl["armor_chestplate_fitted"]["pivot_mc"], torso_p),
            "subparts": [
                {"name": "gear_backpack_core", "obj": "models/entity/aris_gear/gear_parts/gear_backpack_core.obj", "attach_to": "aris_torso", "offset": vec_sub(back_p, torso_p), "rotation_deg": [0, 0, 0]},
                {"name": "gear_wing_l", "obj": "models/entity/aris_gear/gear_parts/gear_wing_l.obj", "attach_to": "gear_backpack_core", "offset": vec_sub(gp["gear_wing_l"]["pivot_mc"], back_p), "rotation_deg": [0, 0, 0]},
                {"name": "gear_wing_r", "obj": "models/entity/aris_gear/gear_parts/gear_wing_r.obj", "attach_to": "gear_backpack_core", "offset": vec_sub(gp["gear_wing_r"]["pivot_mc"], back_p), "rotation_deg": [0, 0, 0]},
                {"name": "gear_cannon_l", "obj": "models/entity/aris_gear/gear_parts/gear_cannon_l.obj", "attach_to": "gear_backpack_core", "offset": vec_sub(gp["gear_cannon_l"]["pivot_mc"], back_p), "rotation_deg": [0, 0, 0]},
                {"name": "gear_cannon_r", "obj": "models/entity/aris_gear/gear_parts/gear_cannon_r.obj", "attach_to": "gear_backpack_core", "offset": vec_sub(gp["gear_cannon_r"]["pivot_mc"], back_p), "rotation_deg": [0, 0, 0]},
                {"name": "gear_missilepod_l", "obj": "models/entity/aris_gear/gear_parts/gear_missilepod_l.obj", "attach_to": "gear_backpack_core", "offset": vec_sub(gp["gear_missilepod_l"]["pivot_mc"], back_p), "rotation_deg": [0, 0, 0]},
                {"name": "gear_missilepod_r", "obj": "models/entity/aris_gear/gear_parts/gear_missilepod_r.obj", "attach_to": "gear_backpack_core", "offset": vec_sub(gp["gear_missilepod_r"]["pivot_mc"], back_p), "rotation_deg": [0, 0, 0]},
                {"name": "gear_chest_plate", "obj": "models/entity/aris_gear/gear_parts/gear_chest_plate.obj", "attach_to": "aris_torso", "offset": vec_sub(gp["gear_chest_plate"]["pivot_mc"], torso_p), "rotation_deg": [0, 0, 0]},
                {"name": "gear_arm_bracer_l", "obj": "models/entity/aris_gear/gear_parts/gear_arm_bracer_l.obj", "attach_to": "aris_arm_l", "offset": [0.0, 0.0, 0.0], "rotation_deg": [0, 0, 0]},
                {"name": "gear_arm_bracer_r", "obj": "models/entity/aris_gear/gear_parts/gear_arm_bracer_r.obj", "attach_to": "aris_arm_r", "offset": [0.0, 0.0, 0.0], "rotation_deg": [0, 0, 0]},
            ],
        },
        "leggings": {
            "combined_obj": "models/entity/aris_gear/armor_slots/armor_leggings_fitted.obj",
            "combined_attach_to": "aris_torso",
            "combined_offset": vec_sub(sl["armor_leggings_fitted"]["pivot_mc"], torso_p),
            "subparts": [
                {"name": "gear_waist_wings", "obj": "models/entity/aris_gear/gear_parts/gear_waist_wings.obj", "attach_to": "aris_torso", "offset": vec_sub(gp["gear_waist_wings"]["pivot_mc"], torso_p), "rotation_deg": [0, 0, 0]},
                {"name": "gear_knee_thruster_l", "obj": "models/entity/aris_gear/gear_parts/gear_knee_thruster_l.obj", "attach_to": "aris_leg_l", "offset": vec_sub(gp["gear_knee_thruster_l"]["pivot_mc"], leg_l_p), "rotation_deg": [0, 0, 0]},
                {"name": "gear_knee_thruster_r", "obj": "models/entity/aris_gear/gear_parts/gear_knee_thruster_r.obj", "attach_to": "aris_leg_r", "offset": vec_sub(gp["gear_knee_thruster_r"]["pivot_mc"], leg_r_p), "rotation_deg": [0, 0, 0]},
            ],
        },
        "boots": {
            "combined_obj": "models/entity/aris_gear/armor_slots/armor_boots_fitted.obj",
            "combined_attach_to": "root",
            "combined_offset": sl["armor_boots_fitted"]["pivot_mc"],
            "subparts": [
                {"name": "gear_boot_l", "obj": "models/entity/aris_gear/gear_parts/gear_boot_l.obj", "attach_to": "aris_leg_l", "offset": vec_sub(gp["gear_boot_l"]["pivot_mc"], leg_l_p), "rotation_deg": [0, 0, 0]},
                {"name": "gear_boot_r", "obj": "models/entity/aris_gear/gear_parts/gear_boot_r.obj", "attach_to": "aris_leg_r", "offset": vec_sub(gp["gear_boot_r"]["pivot_mc"], leg_r_p), "rotation_deg": [0, 0, 0]},
            ],
        },
    }

    # 3. Steve Floating 4-Slot Mode (vanilla player height = 1.875 blocks; torso Z=[-0.117,+0.117], head Z=[-0.234,+0.234])
    # All world_pos coordinates are in Steve's upright rest space (feet Y=0, +Z forward, +X left).
    steve_back_anchor = [0.0, 1.24, -0.24]
    steve_floating = {
        "steve_reference_dimensions": {
            "total_height": 1.875,
            "legs_y": [0.0, 0.703125],
            "torso_y": [0.703125, 1.40625],
            "torso_x": [-0.234375, 0.234375],
            "torso_z": [-0.117188, 0.117188],
            "head_y": [1.40625, 1.875],
            "head_x": [-0.234375, 0.234375],
            "head_z": [-0.234375, 0.234375],
        },
        "helmet": {
            "slot_description": "Floating above/behind Steve's head (Halo + Twin Cyber Antenna Ears)",
            "combined_obj": "models/entity/aris_gear/armor_slots/armor_helmet.obj",
            "combined_attach_to": "steve_head",
            "combined_world_pos": [0.0, 1.45, -0.10],
            "subparts": [
                {
                    "name": "gear_halo",
                    "obj": "models/entity/aris_gear/gear_parts/gear_halo.obj",
                    "attach_to": "steve_head",
                    "world_pos": [0.0, 2.12, -0.34],
                    "rotation_deg": [-12.0, 0.0, 0.0],
                    "scale": 1.05,
                    "emissive": True,
                    "hover_hint": {"bob_amp_y": 0.025, "bob_freq_hz": 0.55, "spin_deg_per_sec": 12.0},
                },
                {
                    "name": "gear_headset_l",
                    "obj": "models/entity/aris_gear/gear_parts/gear_headset_l.obj",
                    "attach_to": "steve_head",
                    "world_pos": [0.36, 1.83, -0.32],
                    "rotation_deg": [-12.0, 10.0, -8.0],
                    "scale": 1.0,
                    "hover_hint": {"bob_amp_y": 0.018, "bob_freq_hz": 0.70, "phase_rad": 0.6},
                },
                {
                    "name": "gear_headset_r",
                    "obj": "models/entity/aris_gear/gear_parts/gear_headset_r.obj",
                    "attach_to": "steve_head",
                    "world_pos": [-0.36, 1.83, -0.32],
                    "rotation_deg": [-12.0, -10.0, 8.0],
                    "scale": 1.0,
                    "hover_hint": {"bob_amp_y": 0.018, "bob_freq_hz": 0.70, "phase_rad": 0.6},
                },
            ],
        },
        "chestplate": {
            "slot_description": "Floating behind Steve's upper back (Backpack Core + Dual Wings + Dual Rail-Cannons + Missile Pods)",
            "combined_obj": "models/entity/aris_gear/armor_slots/armor_chestplate_floating.obj",
            "combined_attach_to": "steve_body",
            "combined_world_pos": steve_back_anchor,
            "subparts": [
                {
                    "name": "gear_backpack_core",
                    "obj": "models/entity/aris_gear/gear_parts/gear_backpack_core.obj",
                    "attach_to": "steve_body",
                    "world_pos": steve_back_anchor,
                    "rotation_deg": [0.0, 0.0, 0.0],
                    "scale": 1.0,
                    "hover_hint": {"bob_amp_y": 0.020, "bob_freq_hz": 0.45},
                },
                {
                    "name": "gear_wing_l",
                    "obj": "models/entity/aris_gear/gear_parts/gear_wing_l.obj",
                    "attach_to": "gear_backpack_core",
                    "offset_from_parent": vec_sub(gp["gear_wing_l"]["pivot_mc"], back_p),
                    "rotation_deg": [0.0, 0.0, 0.0],
                    "scale": 1.0,
                    "hover_hint": {"flap_amp_deg_y": 6.0, "flap_freq_hz": 0.50},
                },
                {
                    "name": "gear_wing_r",
                    "obj": "models/entity/aris_gear/gear_parts/gear_wing_r.obj",
                    "attach_to": "gear_backpack_core",
                    "offset_from_parent": vec_sub(gp["gear_wing_r"]["pivot_mc"], back_p),
                    "rotation_deg": [0.0, 0.0, 0.0],
                    "scale": 1.0,
                    "hover_hint": {"flap_amp_deg_y": -6.0, "flap_freq_hz": 0.50},
                },
                {
                    "name": "gear_cannon_l",
                    "obj": "models/entity/aris_gear/gear_parts/gear_cannon_l.obj",
                    "attach_to": "gear_backpack_core",
                    "offset_from_parent": vec_sub(gp["gear_cannon_l"]["pivot_mc"], back_p),
                    "rotation_deg": [0.0, 0.0, 0.0],
                    "scale": 1.0,
                    "hover_hint": {"aim_pitch_axis": "X", "idle_sway_deg": 2.5},
                },
                {
                    "name": "gear_cannon_r",
                    "obj": "models/entity/aris_gear/gear_parts/gear_cannon_r.obj",
                    "attach_to": "gear_backpack_core",
                    "offset_from_parent": vec_sub(gp["gear_cannon_r"]["pivot_mc"], back_p),
                    "rotation_deg": [0.0, 0.0, 0.0],
                    "scale": 1.0,
                    "hover_hint": {"aim_pitch_axis": "X", "idle_sway_deg": 2.5},
                },
                {
                    "name": "gear_missilepod_l",
                    "obj": "models/entity/aris_gear/gear_parts/gear_missilepod_l.obj",
                    "attach_to": "gear_backpack_core",
                    "offset_from_parent": vec_sub(gp["gear_missilepod_l"]["pivot_mc"], back_p),
                    "rotation_deg": [0.0, 0.0, 0.0],
                    "scale": 1.0,
                },
                {
                    "name": "gear_missilepod_r",
                    "obj": "models/entity/aris_gear/gear_parts/gear_missilepod_r.obj",
                    "attach_to": "gear_backpack_core",
                    "offset_from_parent": vec_sub(gp["gear_missilepod_r"]["pivot_mc"], back_p),
                    "rotation_deg": [0.0, 0.0, 0.0],
                    "scale": 1.0,
                },
            ],
        },
        "leggings": {
            "slot_description": "Floating behind Steve's waist/hips (Waist Wing Stabilizers ONLY — hollow leg rings omitted on Steve, kept for Aris fitted mode)",
            "combined_obj": "models/entity/aris_gear/armor_slots/armor_leggings_floating.obj",
            "combined_attach_to": "steve_body",
            "combined_world_pos": [0.0, 0.78, -0.43],
            "subparts": [
                {
                    "name": "gear_waist_wings",
                    "obj": "models/entity/aris_gear/gear_parts/gear_waist_wings.obj",
                    "attach_to": "steve_body",
                    "world_pos": [0.0, 0.78, -0.43],
                    "rotation_deg": [6.0, 0.0, 0.0],
                    "scale": 1.08,
                    "hover_hint": {"bob_amp_y": 0.015, "bob_freq_hz": 0.60, "phase_rad": 1.2},
                },
            ],
        },
        "boots": {
            "slot_description": "Optional pure vernier jet thruster pods floating behind Steve's ankles/heels (NO hollow shoe/calf shells; full mecha boots reserved for Aris fitted mode)",
            "optional_on_steve": True,
            "combined_obj": "models/entity/aris_gear/armor_slots/armor_boots_floating.obj",
            "combined_attach_to": "steve_body",
            "combined_world_pos": [0.0, 0.28, -0.34],
            "subparts": [
                {
                    "name": "gear_thruster_pod_l",
                    "obj": "models/entity/aris_gear/gear_parts/gear_thruster_pod_l.obj",
                    "attach_to": "steve_body",
                    "world_pos": [0.24, 0.28, -0.34],
                    "rotation_deg": [10.0, 10.0, 6.0],
                    "scale": 1.15,
                    "hover_hint": {"bob_amp_y": 0.022, "bob_freq_hz": 0.85, "phase_rad": 3.1, "flying_pitch_deg": 20.0},
                },
                {
                    "name": "gear_thruster_pod_r",
                    "obj": "models/entity/aris_gear/gear_parts/gear_thruster_pod_r.obj",
                    "attach_to": "steve_body",
                    "world_pos": [-0.24, 0.28, -0.34],
                    "rotation_deg": [10.0, -10.0, -6.0],
                    "scale": 1.15,
                    "hover_hint": {"bob_amp_y": 0.022, "bob_freq_hz": 0.85, "phase_rad": 3.1, "flying_pitch_deg": 20.0},
                },
            ],
        },
    }

    weapon_spec = {
        "item_model_id": f"{MOD_ID}:item/aris_railgun",
        "full_obj": "models/entity/aris_gear/weapon/weapon_railgun_full.obj",
        "orientation": "+Z muzzle forward, +Y blue top sight rail up, (0,0,0) = exact center of tan pistol grip handle",
        "recommended_mc_arm_pose": "HumanoidModel.ArmPose.CROSSBOW_HOLD (or BOW_AND_ARROW when aiming; right arm pitched forward ~78 deg, hand gripping pistol grip at (0,0,0))",
        "subparts": {
            name: {
                "obj": f"models/entity/aris_gear/weapon/{name}.obj",
                "offset_from_grip": wp[name]["pivot_mc"],
                "tris": wp[name]["tris"],
            }
            for name in ("weapon_railgun_body", "weapon_railgun_stock", "weapon_railgun_pack_01", "weapon_railgun_pack_02")
        },
    }

    return {
        "schema_version": 1,
        "mod_id": MOD_ID,
        "minecraft_target": "1.21.1 / NeoForge 21.1.x",
        "aris_character": aris_hierarchy,
        "aris_fitted_mode": aris_fitted,
        "steve_floating_mode": steve_floating,
        "weapon": weapon_spec,
    }


def build_neoforge_item_railgun(src_obj_path: Path):
    """Convert weapon_railgun_full.obj into NeoForge 1.21.1 neoforge:obj item model (block corner origin + flip_v=false)."""
    vs, vts, vns, faces = [], [], [], []
    for line in src_obj_path.read_text(encoding="ascii").splitlines():
        if line.startswith("v "):
            vs.append([float(x) for x in line.split()[1:4]])
        elif line.startswith("vt "):
            vts.append([float(x) for x in line.split()[1:3]])
        elif line.startswith("vn "):
            vns.append([float(x) for x in line.split()[1:4]])
        elif line.startswith("f "):
            faces.append(line)

    vs_arr = np.asarray(vs, dtype=np.float64)
    # Shift grip (0,0,0) to Minecraft block center (0.5, 0.5, 0.5) so item display rotations pivot cleanly at grip!
    vs_neo = vs_arr + np.array([0.5, 0.5, 0.5])
    # Pre-flip V for NeoForge flip_v=false (matches castorice_scythe_mesh)
    vts_neo = np.asarray(vts, dtype=np.float64)
    vts_neo[:, 1] = 1.0 - vts_neo[:, 1]

    obj_lines = [
        "# Aris Railgun | NeoForge 1.21.1 item OBJ | block units, grip at (0.5, 0.5, 0.5), flip_v=false",
        "mtllib aris_railgun.mtl",
        "g aris_railgun",
    ]
    obj_lines.extend(f"v {x:.8f} {y:.8f} {z:.8f}" for x, y, z in vs_neo)
    obj_lines.extend(f"vt {u:.8f} {v:.8f}" for u, v in vts_neo)
    obj_lines.extend(f"vn {nx:.8f} {ny:.8f} {nz:.8f}" for nx, ny, nz in vns)
    obj_lines.append("usemtl aris_weapon")
    obj_lines.extend(faces)

    mtl_text = (
        "newmtl aris_weapon\n"
        "Ka 0 0 0\n"
        "Kd 1 1 1\n"
        "Ks 0 0 0\n"
        "d 1\n"
        "map_Kd #0\n"
    )

    # Compute clean GUI fit scale from weapon YZ side profile
    yz = vs_arr[:, [2, 1]]  # Z=length, Y=height
    span = np.ptp(yz, axis=0).max()
    gui_scale = round(float(0.92 / span), 4)
    cx = float(0.5 * (yz[:, 0].min() + yz[:, 0].max()))
    cy = float(0.5 * (yz[:, 1].min() + yz[:, 1].max()))
    # In GUI rotated Y=+90 (so +Z muzzle points right/up-right along +X) and Z=-35 tilt:
    item_json = {
        "loader": "neoforge:obj",
        "model": f"{MOD_ID}:models/item/aris_railgun.obj",
        "render_type": "minecraft:solid",
        "automatic_culling": False,
        "shade_quads": True,
        "flip_v": False,
        "emissive_ambient": False,
        "gui_light": "front",
        "textures": {
            "0": f"{MOD_ID}:item/aris_weapon",
            "particle": f"{MOD_ID}:item/aris_weapon",
        },
        "display": {
            "thirdperson_righthand": {"rotation": [0, 180, 0], "translation": [0.0, 0.5, 0.5], "scale": [0.95, 0.95, 0.95]},
            "thirdperson_lefthand": {"rotation": [0, 180, 0], "translation": [0.0, 0.5, 0.5], "scale": [0.95, 0.95, 0.95]},
            "firstperson_righthand": {"rotation": [4, 174, -2], "translation": [1.5, 2.0, 0.0], "scale": [0.72, 0.72, 0.72]},
            "firstperson_lefthand": {"rotation": [4, 174, -2], "translation": [1.5, 2.0, 0.0], "scale": [0.72, 0.72, 0.72]},
            "ground": {"rotation": [0, 0, 90], "translation": [0.0, 3.0, 0.0], "scale": [0.55, 0.55, 0.55]},
            "gui": {"rotation": [20, 135, -18], "translation": [round(-cx * gui_scale * 8, 3), round(-cy * gui_scale * 8, 3), 0.0], "scale": [gui_scale, gui_scale, gui_scale]},
            "fixed": {"rotation": [0, 90, 0], "translation": [round(-cx * gui_scale * 12, 3), round(-cy * gui_scale * 12, 3), 0.0], "scale": [gui_scale, gui_scale, gui_scale]},
            "head": {"rotation": [0, 90, 0], "translation": [0.0, 10.0, 0.0], "scale": [0.85, 0.85, 0.85]},
        },
    }
    return ("\n".join(obj_lines) + "\n").encode("ascii"), mtl_text.encode("ascii"), pretty(item_json).encode("utf-8")


def build_entity_mtl() -> bytes:
    lines = ["# Aris Gear Entity/Armor MTL | NeoForge 1.21.1"]
    for mname, (tex_file, emissive) in MAT_TEX.items():
        ka = "1.000 1.000 1.000" if emissive else "0.000 0.000 0.000"
        rel = f"../../../textures/entity/{MOD_ID}/{tex_file}"
        lines += [
            "",
            f"newmtl {mname}",
            f"Ka {ka}",
            "Kd 1.000 1.000 1.000",
            "Ks 0.000 0.000 0.000",
            "d 1.000",
            "illum 1",
            f"map_Kd {rel}",
        ]
    return ("\n".join(lines) + "\n").encode("ascii")


def main() -> None:
    meta = json.loads((WORK_DIR / "build_metadata.json").read_text(encoding="utf-8"))
    mounts = build_mounts_json(meta)

    # Save mounts.json in obj/ as well for generic consumers
    (OBJ_DIR / "aris_gear_mounts.json").write_text(pretty(mounts), encoding="utf-8")

    # Assemble NeoForge 1.21.1 resource tree
    files: dict[str, bytes] = {}
    files["pack.mcmeta"] = pretty({
        "pack": {
            "pack_format": 34,
            "description": "临战爱丽丝 (CH0334) 人物/四件套浮游装备/电磁炮 · NeoForge 1.21.1 OBJ 资源包",
        }
    }).encode("utf-8")

    assets = f"assets/{MOD_ID}"
    files[f"{assets}/aris_gear_mounts.json"] = pretty(mounts).encode("utf-8")

    # Textures
    for tex in sorted(TEX_DIR.glob("aris_*.png")):
        raw = tex.read_bytes()
        files[f"{assets}/textures/entity/{MOD_ID}/{tex.name}"] = raw
    files[f"{assets}/textures/item/aris_weapon.png"] = (TEX_DIR / "aris_weapon.png").read_bytes()

    # Entity MTL + all 38 entity/character/armor/gear/weapon OBJs
    files[f"{assets}/models/entity/{MOD_ID}/aris_gear.mtl"] = build_entity_mtl()
    for sub in ("character", "armor_slots", "gear_parts", "weapon"):
        for obj_file in sorted((OBJ_DIR / sub).glob("*.obj")):
            files[f"{assets}/models/entity/{MOD_ID}/{sub}/{obj_file.name}"] = obj_file.read_bytes()

    # Handheld NeoForge item model for the railgun
    rail_obj, rail_mtl, rail_json = build_neoforge_item_railgun(OBJ_DIR / "weapon" / "weapon_railgun_full.obj")
    files[f"{assets}/models/item/aris_railgun.obj"] = rail_obj
    files[f"{assets}/models/item/aris_railgun.mtl"] = rail_mtl
    files[f"{assets}/models/item/aris_railgun.json"] = rail_json

    # Write unpacked NeoForge folder cleanly
    if NEO_DIR.exists():
        import shutil
        shutil.rmtree(NEO_DIR)
    for rel, content in sorted(files.items()):
        dst = NEO_DIR / rel
        dst.parent.mkdir(parents=True, exist_ok=True)
        dst.write_bytes(content)

    # Write deterministic ZIP
    zip_path = PROJ / f"{MOD_ID}_neoforge_1.21.1.zip"
    with ZipFile(zip_path, "w", compression=ZIP_DEFLATED, compresslevel=9) as zf:
        for rel, content in sorted(files.items()):
            zi = ZipInfo(rel, date_time=(2026, 12, 20, 0, 0, 0))
            zi.compress_type = ZIP_DEFLATED
            zf.writestr(zi, content)

    print(f"Packed {len(files)} files into {NEO_DIR} and {zip_path} ({zip_path.stat().st_size:,} bytes)")


if __name__ == "__main__":
    main()
