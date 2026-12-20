"""Round-trip visual QA renderer: imports ONLY the exported OBJs + aris_gear_mounts.json into a clean Blender scene.

Renders:
- 01_aris_face_closeup.png
- 02_aris_unarmored_front/34/back.png
- 03_aris_fitted_front/34/back.png
- 04_aris_pose_walk.png
- 05_steve_floating_front/34/side/back.png
- 06_exploded_gear.png
- 07_weapon_views.png
"""
from __future__ import annotations

import json
import math
import os
from pathlib import Path

import bpy
import mathutils

PROJ = Path(__file__).resolve().parent.parent
OBJ_DIR = PROJ / "obj"
TEX_DIR = PROJ / "textures"
REND_DIR = PROJ / "renders" / "raw"
REND_DIR.mkdir(parents=True, exist_ok=True)

MOUNTS = json.loads((OBJ_DIR / "aris_gear_mounts.json").read_text(encoding="utf-8"))


def mc_to_bl(v):
    """Inverse of bl_to_mc: MC (+X left, +Y up, +Z forward) -> Blender (+X left, -Y forward, +Z up)."""
    return mathutils.Vector((v[0], -v[2], v[1]))


def mc_rot_deg_to_bl_euler(rot_deg):
    """Convert MC Euler XYZ degrees (+X pitch, +Y yaw, +Z roll) to Blender world rotation matrix -> Euler."""
    rx, ry, rz = [math.radians(a) for a in rot_deg]
    # Build rotation in MC space (Y * X * Z) then conjugate by C = mc_to_bl linear map
    C = mathutils.Matrix(((1, 0, 0), (0, 0, -1), (0, 1, 0)))
    R_mc = mathutils.Euler((rx, ry, rz), "YXZ").to_matrix()
    R_bl = C @ R_mc @ C.inverted()
    return R_bl.to_euler()


def build_material_cache():
    mats = {}
    spec = {
        "aris_body": ("aris_body.png", False),
        "aris_armor": ("aris_body.png", False),
        "aris_face": ("aris_face.png", False),
        "aris_eyemouth": ("aris_eyemouth.png", False),
        "aris_hair": ("aris_hair.png", False),
        "aris_halo": ("aris_halo.png", True),
        "aris_weapon": ("aris_weapon.png", False),
    }
    for mname, (tfile, emissive) in spec.items():
        mat = bpy.data.materials.new(mname)
        mat.use_nodes = True
        nt = mat.node_tree
        nt.nodes.clear()
        out = nt.nodes.new("ShaderNodeOutputMaterial")
        tex = nt.nodes.new("ShaderNodeTexImage")
        img = bpy.data.images.load(str(TEX_DIR / tfile), check_existing=True)
        tex.image = img
        tex.interpolation = "Closest" if tfile in ("aris_body.png", "aris_weapon.png", "aris_halo.png") else "Linear"
        if emissive:
            em = nt.nodes.new("ShaderNodeEmission")
            em.inputs["Strength"].default_value = 1.65
            nt.links.new(tex.outputs["Color"], em.inputs["Color"])
            nt.links.new(em.outputs["Emission"], out.inputs["Surface"])
        else:
            bsdf = nt.nodes.new("ShaderNodeBsdfPrincipled")
            bsdf.inputs["Roughness"].default_value = 0.45 if mname == "aris_armor" else 0.78
            bsdf.inputs["Metallic"].default_value = 0.22 if mname == "aris_armor" else 0.0
            if "Specular IOR Level" in bsdf.inputs:
                bsdf.inputs["Specular IOR Level"].default_value = 0.25
            nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
            nt.links.new(bsdf.outputs["BSDF"], out.inputs["Surface"])
        mats[mname] = mat
    return mats


def import_mc_obj(rel_path: str, name: str, mats: dict, collection):
    """Parse our exported MC OBJ directly into a Blender mesh with exact +X, -Z, +Y mapping and back-face culling enabled."""
    path = OBJ_DIR / rel_path
    vs, vts, vns = [], [], []
    faces = []
    cur_mat = "aris_body"
    for line in path.read_text(encoding="ascii").splitlines():
        if line.startswith("v "):
            p = [float(x) for x in line.split()[1:4]]
            vs.append((p[0], -p[2], p[1]))
        elif line.startswith("vt "):
            t = [float(x) for x in line.split()[1:3]]
            vts.append((t[0], t[1]))
        elif line.startswith("vn "):
            n = [float(x) for x in line.split()[1:4]]
            vns.append((n[0], -n[2], n[1]))
        elif line.startswith("usemtl "):
            cur_mat = line.split()[1].strip()
        elif line.startswith("f "):
            toks = line.split()[1:]
            corners = [int(tok.split("/")[0]) - 1 for tok in toks]
            faces.append((cur_mat, corners))

    me = bpy.data.meshes.new(name)
    me.from_pydata(vs, [], [c for _, c in faces])
    me.polygons.foreach_set("use_smooth", [True] * len(me.polygons))
    uv_layer = me.uv_layers.new(name="UVMap")
    loop_normals = []
    mat_idx_map = {}
    for fi, (mname, corners) in enumerate(faces):
        if mname not in mat_idx_map:
            mat_idx_map[mname] = len(me.materials)
            m = mats[mname]
            m.use_backface_culling = True  # STRICT QA: catch any reversed winding or hollow shells!
            me.materials.append(m)
        poly = me.polygons[fi]
        poly.material_index = mat_idx_map[mname]
        for li, vi in zip(poly.loop_indices, corners):
            uv_layer.data[li].uv = vts[vi]
            loop_normals.append(vns[vi])
    me.normals_split_custom_set(loop_normals)
    me.update()
    obj = bpy.data.objects.new(name, me)
    collection.objects.link(obj)
    return obj


def make_flat_mat(name, rgba):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    bsdf = m.node_tree.nodes.get("Principled BSDF")
    bsdf.inputs["Base Color"].default_value = rgba
    bsdf.inputs["Roughness"].default_value = 0.85
    return m


def build_steve_mannequin(collection):
    """Build an accurate 1.875-block tall vanilla Minecraft Steve mannequin (feet at Z=0, facing -Y in Blender)."""
    root = bpy.data.objects.new("Steve_Root", None)
    collection.objects.link(root)

    skin = make_flat_mat("steve_skin", (0.76, 0.56, 0.44, 1.0))
    hair = make_flat_mat("steve_hair", (0.20, 0.13, 0.08, 1.0))
    shirt = make_flat_mat("steve_shirt", (0.09, 0.62, 0.68, 1.0))
    pants = make_flat_mat("steve_pants", (0.20, 0.24, 0.52, 1.0))
    shoes = make_flat_mat("steve_shoes", (0.34, 0.34, 0.36, 1.0))

    # Scale: 1 px = 0.9375 / 16 = 0.05859375 blocks
    px = 0.9375 / 16.0

    def add_box(name, cx, cy_mc, cz_mc, sx, sy_mc, sz_mc, mat):
        bpy.ops.mesh.primitive_cube_add(size=1.0)
        o = bpy.context.active_object
        o.name = name
        o.scale = (sx, sz_mc, sy_mc)
        o.location = (cx, -cz_mc, cy_mc)
        bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
        o.data.materials.append(mat)
        for col in list(o.users_collection):
            col.objects.unlink(o)
        collection.objects.link(o)
        o.parent = root
        return o

    # Legs (4x12x4 px each)
    add_box("Steve_LegL", +2 * px, 6 * px, 0, 4 * px, 12 * px, 4 * px, pants)
    add_box("Steve_LegR", -2 * px, 6 * px, 0, 4 * px, 12 * px, 4 * px, pants)
    add_box("Steve_ShoeL", +2 * px, 1 * px, 0, 4.05 * px, 2 * px, 4.05 * px, shoes)
    add_box("Steve_ShoeR", -2 * px, 1 * px, 0, 4.05 * px, 2 * px, 4.05 * px, shoes)
    # Torso (8x12x4 px)
    add_box("Steve_Torso", 0, 18 * px, 0, 8 * px, 12 * px, 4 * px, shirt)

    # Articulated shoulder pivots so Steve can properly raise arms to aim the railgun!
    def add_arm_pivot(name, sx_px, raise_rot_mc):
        piv = bpy.data.objects.new(name, None)
        collection.objects.link(piv)
        piv.parent = root
        piv.location = mc_to_bl((sx_px * px, 22 * px, 0.0))
        piv.rotation_euler = mc_rot_deg_to_bl_euler(raise_rot_mc)
        # Arm box centered at y = -4*px below shoulder (covers +2*px to -10*px)
        arm_b = add_box(name + "_Arm", 0, -4 * px, 0, 4 * px, 12 * px, 4 * px, skin)
        arm_b.parent = piv
        slv_b = add_box(name + "_Sleeve", 0, 0, 0, 4.08 * px, 4 * px, 4.08 * px, shirt)
        slv_b.parent = piv
        return piv

    # Clean Minecraft firearm aiming stance:
    # Right arm raised forward (-84 deg) gripping the tan pistol grip; left arm relaxed slightly back/down so grip is 100% unobstructed!
    arm_l_piv = add_arm_pivot("Steve_ArmL_Pivot", +6, (-14.0, 0.0, -6.0))
    arm_r_piv = add_arm_pivot("Steve_ArmR_Pivot", -6, (-84.0, 4.0, 0.0))

    # Head (8x8x8 px) + hair cap
    add_box("Steve_Head", 0, 28 * px, 0, 8 * px, 8 * px, 8 * px, skin)
    add_box("Steve_HairTop", 0, 31.2 * px, -0.3 * px, 8.1 * px, 2.0 * px, 8.1 * px, hair)
    add_box("Steve_HairBack", 0, 28.5 * px, -3.6 * px, 8.1 * px, 6.5 * px, 1.0 * px, hair)
    return root, arm_r_piv, arm_l_piv, px


def setup_scene():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.engine = "BLENDER_EEVEE"
    scene.render.resolution_x = 900
    scene.render.resolution_y = 900
    scene.view_settings.view_transform = "Standard"
    scene.view_settings.look = "None"

    world = bpy.data.worlds.new("QAWorld")
    scene.world = world
    world.use_nodes = True
    bg = world.node_tree.nodes.get("Background")
    bg.inputs[0].default_value = (0.16, 0.18, 0.22, 1.0)
    bg.inputs[1].default_value = 0.95

    def add_sun(name, rot_deg, energy):
        ld = bpy.data.lights.new(name, type="SUN")
        ld.energy = energy
        lo = bpy.data.objects.new(name, ld)
        scene.collection.objects.link(lo)
        lo.rotation_euler = [math.radians(a) for a in rot_deg]

    add_sun("Key", (48, 0, 28), 2.1)
    add_sun("Fill", (65, 0, -45), 1.0)
    add_sun("Rim", (55, 0, 175), 1.15)

    # Subtle ground plane for scale reference
    bpy.ops.mesh.primitive_plane_add(size=12.0, location=(0, 0, -0.002))
    gnd = bpy.context.active_object
    gnd.name = "Ground"
    gm = make_flat_mat("ground_mat", (0.20, 0.22, 0.27, 1.0))
    gnd.data.materials.append(gm)

    cam_d = bpy.data.cameras.new("Cam")
    cam_d.lens = 50
    cam = bpy.data.objects.new("Cam", cam_d)
    scene.collection.objects.link(cam)
    scene.camera = cam
    return scene, cam, gnd


def look_at(cam, pos_bl, target_bl, lens=50):
    cam.data.lens = lens
    cam.location = mathutils.Vector(pos_bl)
    d = mathutils.Vector(target_bl) - cam.location
    cam.rotation_euler = d.to_track_quat("-Z", "Y").to_euler()


def render_to(scene, fname: str, res=(900, 900)):
    scene.render.resolution_x, scene.render.resolution_y = res
    scene.render.filepath = str(REND_DIR / fname)
    bpy.ops.render.render(write_still=True)


def clear_collection(col):
    for o in list(col.objects):
        bpy.data.objects.remove(o, do_unlink=True)


def assemble_aris(col, mats, include_gear=True):
    """Assemble Aris purely from exported articulated OBJs + aris_gear_mounts.json."""
    objs = {}
    parts = MOUNTS["aris_character"]["parts"]

    # Create hierarchy in exact order
    order = ["aris_torso", "aris_head", "aris_hair_tail_l", "aris_hair_tail_r",
             "aris_arm_l", "aris_arm_r", "aris_leg_l", "aris_leg_r"]
    for pname in order:
        spec = parts[pname]
        rel = spec["obj"].replace("models/entity/aris_gear/", "")
        o = import_mc_obj(rel, pname, mats, col)
        if spec["parent"] == "root":
            o.location = mc_to_bl(spec["offset_from_parent"])
        else:
            o.parent = objs[spec["parent"]]
            o.location = mc_to_bl(spec["offset_from_parent"])
        objs[pname] = o

    if include_gear:
        for slot_name in ("helmet", "chestplate", "leggings", "boots"):
            for sp in MOUNTS["aris_fitted_mode"][slot_name]["subparts"]:
                rel = sp["obj"].replace("models/entity/aris_gear/", "")
                o = import_mc_obj(rel, sp["name"], mats, col)
                o.parent = objs[sp["attach_to"]]
                o.location = mc_to_bl(sp["offset"])
                objs[sp["name"]] = o
    return objs


def main():
    scene, cam, gnd = setup_scene()
    mats = build_material_cache()
    stage = bpy.data.collections.new("Stage")
    scene.collection.children.link(stage)

    # 1. Aris Unarmored + Face Close-up
    objs = assemble_aris(stage, mats, include_gear=False)
    look_at(cam, (0.0, -0.95, 1.24), (0.0, 0.0, 1.23), lens=70)
    render_to(scene, "01_face_closeup.png", (800, 800))

    look_at(cam, (0.0, -3.1, 0.88), (0.0, 0.0, 0.82), lens=50)
    render_to(scene, "02_unarmored_front.png", (720, 900))
    look_at(cam, (2.2, -2.3, 1.05), (0.0, 0.0, 0.82), lens=50)
    render_to(scene, "02_unarmored_34.png", (720, 900))
    look_at(cam, (0.0, 3.1, 0.90), (0.0, 0.0, 0.82), lens=50)
    render_to(scene, "02_unarmored_back.png", (720, 900))

    # 2. Aris Fitted Armored (all 4 slots + fine-grained subparts from mounts.json)
    clear_collection(stage)
    objs = assemble_aris(stage, mats, include_gear=True)
    look_at(cam, (0.0, -3.6, 1.02), (0.0, 0.05, 0.95), lens=50)
    render_to(scene, "03_fitted_front.png", (800, 900))
    look_at(cam, (2.6, -2.7, 1.20), (0.0, 0.12, 0.94), lens=50)
    render_to(scene, "03_fitted_34.png", (800, 900))
    look_at(cam, (0.0, 3.8, 1.05), (0.0, 0.15, 0.94), lens=50)
    render_to(scene, "03_fitted_back.png", (800, 900))

    # 3. Articulated Walking + Aiming Pose Test (verifies joint pivots + fitted gear following limbs!)
    objs["aris_head"].rotation_euler = mc_rot_deg_to_bl_euler((5.0, -18.0, 0.0))
    objs["aris_hair_tail_l"].rotation_euler = mc_rot_deg_to_bl_euler((12.0, 0.0, 8.0))
    objs["aris_hair_tail_r"].rotation_euler = mc_rot_deg_to_bl_euler((12.0, 0.0, -8.0))
    objs["aris_arm_l"].rotation_euler = mc_rot_deg_to_bl_euler((-22.0, 0.0, -34.0))
    objs["aris_arm_r"].rotation_euler = mc_rot_deg_to_bl_euler((25.0, 0.0, 34.0))
    objs["aris_leg_l"].rotation_euler = mc_rot_deg_to_bl_euler((-24.0, 0.0, 0.0))
    objs["aris_leg_r"].rotation_euler = mc_rot_deg_to_bl_euler((22.0, 0.0, 0.0))
    objs["gear_wing_l"].rotation_euler = mc_rot_deg_to_bl_euler((0.0, -12.0, 6.0))
    objs["gear_wing_r"].rotation_euler = mc_rot_deg_to_bl_euler((0.0, 12.0, -6.0))
    objs["gear_cannon_l"].rotation_euler = mc_rot_deg_to_bl_euler((28.0, 0.0, 0.0))
    objs["gear_cannon_r"].rotation_euler = mc_rot_deg_to_bl_euler((28.0, 0.0, 0.0))
    look_at(cam, (2.3, -2.9, 1.15), (0.0, 0.10, 0.92), lens=50)
    render_to(scene, "04_aris_pose_test.png", (900, 900))

    # 4. STEVE FLOATING 4-SLOT MODE (true 1.875-block Steve + all floating subparts from mounts.json + proper firearm hold!)
    clear_collection(stage)
    steve, arm_r_piv, arm_l_piv, px = build_steve_mannequin(stage)
    s_objs = {}
    sf = MOUNTS["steve_floating_mode"]
    for slot_name in ("helmet", "chestplate", "leggings", "boots"):
        for sp in sf[slot_name]["subparts"]:
            rel = sp["obj"].replace("models/entity/aris_gear/", "")
            o = import_mc_obj(rel, sp["name"], mats, stage)
            sc = sp.get("scale", 1.0)
            o.scale = (sc, sc, sc)
            if "offset_from_parent" in sp and sp["attach_to"] in s_objs:
                o.parent = s_objs[sp["attach_to"]]
                o.location = mc_to_bl(sp["offset_from_parent"])
            else:
                o.location = mc_to_bl(sp["world_pos"])
            o.rotation_euler = mc_rot_deg_to_bl_euler(sp.get("rotation_deg", [0, 0, 0]))
            s_objs[sp["name"]] = o

    # Mount railgun directly inside Steve's raised right hand at exact pistol grip (0,0,0)!
    # Right arm is raised -84 deg around X; hand center is at local (0, -9.2*px, 0) -> counter-pitch +84 deg so barrel aims level forward!
    weap = import_mc_obj("weapon/weapon_railgun_full.obj", "Steve_Railgun", mats, stage)
    weap.parent = arm_r_piv
    weap.location = mc_to_bl((0.0, -9.2 * px, 0.015))
    weap.rotation_euler = mc_rot_deg_to_bl_euler((84.0, 0.0, 0.0))
    bpy.context.view_layer.update()

    look_at(cam, (0.0, -4.3, 1.18), (0.0, 0.10, 1.08), lens=48)
    render_to(scene, "05_steve_front.png", (760, 900))
    look_at(cam, (3.2, -3.5, 1.36), (-0.08, -0.08, 1.06), lens=46)
    render_to(scene, "05_steve_34.png", (820, 900))
    look_at(cam, (-4.5, -0.10, 1.18), (0.0, -0.12, 1.05), lens=45)
    render_to(scene, "05_steve_side.png", (860, 900))
    look_at(cam, (0.0, 4.2, 1.25), (0.0, 0.20, 1.08), lens=48)
    render_to(scene, "05_steve_back.png", (760, 900))
    # Close-up of Steve's raised right hand gripping the railgun pistol grip!
    look_at(cam, (-1.55, -0.82, 1.38), (-0.32, -0.60, 1.28), lens=65)
    render_to(scene, "05_steve_gun_closeup.png", (800, 600))

    # 5. Exploded Showcase of the 4 Slots + Subparts (viewing from front-3/4 AND back-3/4 to verify shell lining!)
    clear_collection(stage)
    gnd.hide_render = True
    # Row layout: Helmet (top), Chestplate subparts (mid), Leggings & Boots (bottom)
    placements = [
        ("gear_parts/gear_halo.obj", (0.0, 1.82, 0.0), (15, 0, 0)),
        ("gear_parts/gear_headset_l.obj", (0.55, 1.72, 0.0), (0, -15, 0)),
        ("gear_parts/gear_headset_r.obj", (-0.55, 1.72, 0.0), (0, 15, 0)),
        ("gear_parts/gear_backpack_core.obj", (0.0, 1.05, 0.0), (0, 180, 0)),
        ("gear_parts/gear_wing_l.obj", (0.88, 1.10, 0.0), (0, -15, 0)),
        ("gear_parts/gear_wing_r.obj", (-0.88, 1.10, 0.0), (0, 15, 0)),
        ("gear_parts/gear_cannon_l.obj", (1.68, 1.25, 0.0), (0, 155, 0)),
        ("gear_parts/gear_cannon_r.obj", (-1.68, 1.25, 0.0), (0, -155, 0)),
        ("gear_parts/gear_missilepod_l.obj", (1.15, 1.65, 0.0), (0, 140, 0)),
        ("gear_parts/gear_missilepod_r.obj", (-1.15, 1.65, 0.0), (0, -140, 0)),
        ("gear_parts/gear_waist_wings.obj", (0.0, 0.35, 0.0), (0, 180, 0)),
        ("gear_parts/gear_knee_thruster_l.obj", (0.65, 0.35, 0.0), (0, -25, 0)),
        ("gear_parts/gear_knee_thruster_r.obj", (-0.65, 0.35, 0.0), (0, 25, 0)),
        ("gear_parts/gear_boot_l.obj", (1.18, 0.25, 0.0), (0, -35, 0)),
        ("gear_parts/gear_boot_r.obj", (-1.18, 0.25, 0.0), (0, 35, 0)),
        ("gear_parts/gear_chest_plate.obj", (0.0, -0.22, 0.0), (0, 0, 0)),
        ("gear_parts/gear_arm_bracer_l.obj", (0.50, -0.18, 0.0), (0, 0, -20)),
        ("gear_parts/gear_arm_bracer_r.obj", (-0.50, -0.18, 0.0), (0, 0, 20)),
    ]
    for rel, mc_p, rot_d in placements:
        o = import_mc_obj(rel, Path(rel).stem, mats, stage)
        o.location = mc_to_bl(mc_p)
        o.rotation_euler = mc_rot_deg_to_bl_euler(rot_d)
    look_at(cam, (0.0, -5.6, 0.85), (0.0, 0.0, 0.82), lens=45)
    render_to(scene, "06_exploded_gear.png", (1400, 950))

    # 6. Weapon Railgun Orthographic & Exploded Subparts (using live mounts.json grip offsets!)
    clear_collection(stage)
    w_subs = MOUNTS["weapon"]["subparts"]
    w_full = import_mc_obj("weapon/weapon_railgun_full.obj", "w_full", mats, stage)
    w_full.location = mc_to_bl((0.0, 0.30, 0.0))

    # Exploded subparts below
    wb = import_mc_obj("weapon/weapon_railgun_body.obj", "wb", mats, stage)
    wb.location = mc_to_bl((0.0, -0.35, 0.0))
    st_off = w_subs["weapon_railgun_stock"]["offset_from_grip"]
    ws = import_mc_obj("weapon/weapon_railgun_stock.obj", "ws", mats, stage)
    ws.location = mc_to_bl((0.0, -0.35 + st_off[1], st_off[2] - 0.14))
    p1_off = w_subs["weapon_railgun_pack_01"]["offset_from_grip"]
    wp1 = import_mc_obj("weapon/weapon_railgun_pack_01.obj", "wp1", mats, stage)
    wp1.location = mc_to_bl((0.0, -0.35 + p1_off[1] - 0.08, p1_off[2]))
    p2_off = w_subs["weapon_railgun_pack_02"]["offset_from_grip"]
    wp2 = import_mc_obj("weapon/weapon_railgun_pack_02.obj", "wp2", mats, stage)
    wp2.location = mc_to_bl((0.0, -0.35 + p2_off[1] - 0.12, p2_off[2]))

    look_at(cam, (2.6, -0.22, 0.06), (0.0, -0.20, 0.02), lens=50)
    render_to(scene, "07_weapon_side_exploded.png", (1200, 800))

    print("ALL QA RENDERS COMPLETED")


if __name__ == "__main__":
    main()
