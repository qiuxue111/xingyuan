"""Split official CH0334_Carrier (Q-version Armed Aris) into modular Minecraft/NeoForge OBJs.

Outputs:
- Generic standard OBJs (+Y up, +Z forward, +X left, CCW, bottom-left OBJ UVs, verified front normals)
  under:
    obj/character/      (8 articulated rigid parts + unarmored_full + armored_full)
    obj/armor_slots/    (4 combined slots: helmet, chestplate_floating, chestplate_fitted, leggings, boots)
    obj/gear_parts/     (18 fine-grained movable/floating sub-parts)
    obj/weapon/         (full railgun + 4 movable weapon sub-parts)
- Unified MTL (`obj/aris_gear.mtl`)
- Exact pivot & bone metadata JSON (`work/build_metadata.json`)
- Master checkpoint `.blend` (`work/aris_gear_master.blend`)
"""
from __future__ import annotations

import json
import math
import os
from collections import Counter
from pathlib import Path

import bmesh
import bpy
import mathutils

PROJ = Path(__file__).resolve().parent.parent
SRC_DIR = PROJ / "source"
TEX_DIR = PROJ / "textures"
OBJ_DIR = PROJ / "obj"
WORK_DIR = PROJ / "work"

# Minecraft scale relative to BA 1.0m scale (hair crown ~1.595m, skull ~1.49m, halo top ~1.89m)
MC_SCALE = 1.72

# Clean unified material mapping (all textures live in textures/aris_*.png)
MAT_REMAP = {
    "CH0334_Carrier_Body": "aris_body",
    "CH0334_Carrier_Body_Arms": "aris_armor",
    "CH0334_Carrier_Face": "aris_face",
    "CH0334_Carrier_Eyebrow": "aris_face",  # Eyebrow UVs intentionally sample dark strip in Face.png!
    "CH0334_Carrier_EyeMouth": "aris_eyemouth",
    "CH0334_Carrier_Hair": "aris_hair",
    "CH0334_Carrier_Halo": "aris_halo",
    "CH0334_Carrier_Weapon01": "aris_weapon",
}

MAT_TEX = {
    "aris_body": ("aris_body.png", False),
    "aris_armor": ("aris_body.png", False),
    "aris_face": ("aris_face.png", False),
    "aris_eyemouth": ("aris_eyemouth.png", False),
    "aris_hair": ("aris_hair.png", False),
    "aris_halo": ("aris_halo.png", True),    # emissive cyan glow
    "aris_weapon": ("aris_weapon.png", False),
}


def bl_to_mc(v: mathutils.Vector) -> mathutils.Vector:
    """Proper right-handed rotation (+90 deg X, det=+1) + MC_SCALE: +X left, +Y up, +Z forward."""
    return mathutils.Vector((v.x * MC_SCALE, v.z * MC_SCALE, -v.y * MC_SCALE))


def bl_n_to_mc(n: mathutils.Vector) -> mathutils.Vector:
    v = mathutils.Vector((n.x, n.z, -n.y))
    return v.normalized() if v.length > 1e-12 else mathutils.Vector((0.0, 1.0, 0.0))


def weapon_bl_to_mc(v: mathutils.Vector, grip_bl: mathutils.Vector) -> mathutils.Vector:
    """Proper right-handed rotation (det=+1) putting muzzle=+Z, top blue rail=+Y, handle at (0,0,0)."""
    d = v - grip_bl
    return mathutils.Vector((-d.y * MC_SCALE, d.x * MC_SCALE, d.z * MC_SCALE))


def weapon_n_to_mc(n: mathutils.Vector) -> mathutils.Vector:
    v = mathutils.Vector((-n.y, n.x, n.z))
    return v.normalized() if v.length > 1e-12 else mathutils.Vector((0.0, 1.0, 0.0))


def get_dom_bone(obj, poly, vg_map) -> str:
    bw = {}
    for vi in poly.vertices:
        for g in obj.data.vertices[vi].groups:
            bn = vg_map[g.group]
            bw[bn] = bw.get(bn, 0.0) + g.weight
    return max(bw.items(), key=lambda x: x[1])[0] if bw else "NONE"


def extract_tris_from_mesh(obj, poly_indices, transform_pos, transform_nrm):
    """Extract triangulated face list with world-transformed positions, UVs, normals, and unified material names."""
    me = obj.data
    me.calc_normals() if hasattr(me, "calc_normals") else None
    uv_layer = me.uv_layers.active.data
    mw = obj.matrix_world
    mn = mw.to_3x3().inverted().transposed()
    tris = []
    for pi in poly_indices:
        p = me.polygons[pi]
        src_mat = me.materials[p.material_index].name if p.material_index < len(me.materials) and me.materials[p.material_index] else "CH0334_Carrier_Body"
        mat_name = MAT_REMAP.get(src_mat, "aris_body")
        verts = []
        for vi, li in zip(p.vertices, p.loop_indices):
            co_w = mw @ me.vertices[vi].co
            n_w = (mn @ me.loops[li].normal).normalized() if hasattr(me.loops[li], "normal") else (mn @ me.vertices[vi].normal).normalized()
            uv = uv_layer[li].uv
            verts.append((transform_pos(co_w), (float(uv.x), float(uv.y)), transform_nrm(n_w)))
        # Fan triangulate if polygon has >3 verts
        for k in range(1, len(verts) - 1):
            tri = [verts[0], verts[k], verts[k + 1]]
            # Verify non-degenerate and ensure corner normals point into front hemisphere
            e1 = tri[1][0] - tri[0][0]
            e2 = tri[2][0] - tri[0][0]
            fn = e1.cross(e2)
            area = fn.length
            if area < 1e-8:
                continue
            fn /= area
            fixed_tri = []
            for pos, uv, vn in tri:
                dot = vn.dot(fn)
                if dot < 0.05:
                    vn = (vn + (0.45 - dot) * fn).normalized()
                fixed_tri.append((pos, uv, vn))
            tris.append((mat_name, fixed_tri))
    return tris


def add_inward_lining(tris, thickness_mc: float = 0.0045, dark_uv=(0.04, 0.95)):
    """For open thin armor shells, build a clean inward-offset back lining + subtle rim so floating armor never shows hollow backfaces.

    Uses welded positions to detect true open boundary edges; adds reversed inner faces ONLY for
    shells that actually have open boundaries, keeping exterior silhouette & UVs 100% unchanged!
    """
    if not tris:
        return tris, {"open_edges_before": 0, "lined_tris_added": 0}

    # Build welded vertex map
    v_pos = []
    v_map = {}
    tri_vids = []
    for _, t in tris:
        ids = []
        for pos, _, _ in t:
            k = (round(pos.x, 5), round(pos.y, 5), round(pos.z, 5))
            if k not in v_map:
                v_map[k] = len(v_pos)
                v_pos.append(pos.copy())
            ids.append(v_map[k])
        tri_vids.append(tuple(ids))

    # Count undirected & directed edges to find open boundaries
    edge_count = Counter()
    dir_edges = []
    for a, b, c in tri_vids:
        for u, v in ((a, b), (b, c), (c, a)):
            edge_count[(min(u, v), max(u, v))] += 1
            dir_edges.append((u, v))

    open_edge_set = {e for e, cnt in edge_count.items() if cnt == 1}
    if len(open_edge_set) < 4:
        return tris, {"open_edges_before": len(open_edge_set), "lined_tris_added": 0}

    # Find connected components of triangles to only line components that actually have open boundaries!
    vert_to_tris = {}
    for ti, (a, b, c) in enumerate(tri_vids):
        for vid in (a, b, c):
            vert_to_tris.setdefault(vid, []).append(ti)

    comp_id = [-1] * len(tris)
    comp_open = {}
    cid = 0
    for ti in range(len(tris)):
        if comp_id[ti] != -1:
            continue
        st = [ti]
        comp_id[ti] = cid
        has_open = False
        while st:
            cur = st.pop()
            a, b, c = tri_vids[cur]
            for u, v in ((a, b), (b, c), (c, a)):
                if (min(u, v), max(u, v)) in open_edge_set:
                    has_open = True
            for vid in (a, b, c):
                for nb in vert_to_tris[vid]:
                    if comp_id[nb] == -1:
                        comp_id[nb] = cid
                        st.append(nb)
        comp_open[cid] = has_open
        cid += 1

    # Compute smooth vertex normal per welded vertex (for clean inward offset)
    v_nrm = [mathutils.Vector((0.0, 0.0, 0.0)) for _ in range(len(v_pos))]
    for ti, (a, b, c) in enumerate(tri_vids):
        e1 = v_pos[b] - v_pos[a]
        e2 = v_pos[c] - v_pos[a]
        fn = e1.cross(e2)
        v_nrm[a] += fn
        v_nrm[b] += fn
        v_nrm[c] += fn
    for i in range(len(v_nrm)):
        if v_nrm[i].length > 1e-12:
            v_nrm[i].normalize()
        else:
            v_nrm[i] = mathutils.Vector((0.0, 1.0, 0.0))

    inner_pos = [v_pos[i] - v_nrm[i] * thickness_mc for i in range(len(v_pos))]

    added = []
    # Add inward reversed triangles for open components (mapped to dark inner armor tone)
    for ti, (mat_name, t) in enumerate(tris):
        if not comp_open[comp_id[ti]]:
            continue
        a, b, c = tri_vids[ti]
        pa, pb, pc = inner_pos[a], inner_pos[b], inner_pos[c]
        # Reversed winding: (a, c, b)
        e1 = pc - pa
        e2 = pb - pa
        fn = e1.cross(e2)
        if fn.length < 1e-8:
            continue
        fn.normalize()
        added.append(("aris_armor", [(pa, dark_uv, fn), (pc, dark_uv, fn), (pb, dark_uv, fn)]))

    # Stitch rim quads along every open directed boundary edge (u -> v)
    # Outer edge goes u -> v; rim quad connects (outer_u, outer_v, inner_v, inner_u) reversed for outward rim normal
    seen_boundary = set()
    for ti, (a, b, c) in enumerate(tri_vids):
        if not comp_open[comp_id[ti]]:
            continue
        for u, v in ((a, b), (b, c), (c, a)):
            key = (min(u, v), max(u, v))
            if key in open_edge_set and (u, v) not in seen_boundary:
                seen_boundary.add((u, v))
                ou, ov = v_pos[u], v_pos[v]
                iu, iv = inner_pos[u], inner_pos[v]
                # Two tris: (ov, ou, iu) and (ov, iu, iv) -> outward normal along rim edge
                for p0, p1, p2 in ((ov, ou, iu), (ov, iu, iv)):
                    fn = (p1 - p0).cross(p2 - p0)
                    if fn.length > 1e-8:
                        fn.normalize()
                        added.append(("aris_armor", [(p0, dark_uv, fn), (p1, dark_uv, fn), (p2, dark_uv, fn)]))

    return tris + added, {"open_edges_before": len(open_edge_set), "lined_tris_added": len(added)}


def write_mtl(path: Path, rel_tex_prefix: str = "../textures/"):
    lines = [
        "# Aris (Armed / CH0334_Carrier) Unified Material Library",
        "# +Y up, +Z forward | Standard OBJ MTL",
    ]
    for mname, (tex_file, emissive) in MAT_TEX.items():
        ka = "1.000 1.000 1.000" if emissive else "0.000 0.000 0.000"
        lines += [
            "",
            f"newmtl {mname}",
            f"Ka {ka}",
            "Kd 1.000 1.000 1.000",
            "Ks 0.000 0.000 0.000",
            "d 1.000",
            "illum 1",
            f"map_Kd {rel_tex_prefix}{tex_file}",
        ]
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text("\n".join(lines) + "\n", encoding="ascii", newline="\n")


def write_obj(path: Path, part_name: str, tris, pivot_mc: mathutils.Vector, mtl_rel: str):
    """Export triangulated OBJ centered at pivot_mc, deduplicating (v, vt, vn) tuples -> clean 1-based v/v/v."""
    path.parent.mkdir(parents=True, exist_ok=True)
    # Group by material for clean batches
    by_mat = {}
    for mat_name, tri in tris:
        by_mat.setdefault(mat_name, []).append(tri)

    uniq_map = {}
    verts = []
    uvs = []
    nrms = []
    mat_faces = {}

    bmin = [1e9, 1e9, 1e9]
    bmax = [-1e9, -1e9, -1e9]

    for mat_name in sorted(by_mat.keys()):
        flist = []
        for tri in by_mat[mat_name]:
            fidx = []
            for pos, uv, nrm in tri:
                lp = pos - pivot_mc
                for d in range(3):
                    if lp[d] < bmin[d]: bmin[d] = lp[d]
                    if lp[d] > bmax[d]: bmax[d] = lp[d]
                # Clamp UV inside [0, 1] for strict NeoForge/MC validation
                u = min(1.0, max(0.0, uv[0]))
                v = min(1.0, max(0.0, uv[1]))
                key = (
                    round(lp.x, 6), round(lp.y, 6), round(lp.z, 6),
                    round(u, 6), round(v, 6),
                    round(nrm.x, 5), round(nrm.y, 5), round(nrm.z, 5),
                )
                idx = uniq_map.get(key)
                if idx is None:
                    idx = len(verts) + 1
                    uniq_map[key] = idx
                    verts.append((lp.x, lp.y, lp.z))
                    uvs.append((u, v))
                    nrms.append((nrm.x, nrm.y, nrm.z))
                fidx.append(idx)
            flist.append(tuple(fidx))
        mat_faces[mat_name] = flist

    lines = [
        f"# Aris Gear | part={part_name} | units=MC_blocks | +Y up, +Z forward, +X left | CCW | OBJ bottom-left UV",
        f"# pivot_mc {pivot_mc.x:.6f} {pivot_mc.y:.6f} {pivot_mc.z:.6f}",
        f"mtllib {mtl_rel}",
        f"o {part_name}",
    ]
    lines.extend(f"v {x:.7f} {y:.7f} {z:.7f}" for x, y, z in verts)
    lines.extend(f"vt {u:.7f} {v:.7f}" for u, v in uvs)
    lines.extend(f"vn {nx:.7f} {ny:.7f} {nz:.7f}" for nx, ny, nz in nrms)
    for mat_name, flist in mat_faces.items():
        lines.append(f"usemtl {mat_name}")
        lines.extend(f"f {a}/{a}/{a} {b}/{b}/{b} {c}/{c}/{c}" for a, b, c in flist)

    path.write_text("\n".join(lines) + "\n", encoding="ascii", newline="\n")
    return {
        "file": str(path.relative_to(PROJ)).replace("\\", "/"),
        "verts": len(verts),
        "tris": sum(len(fl) for fl in mat_faces.values()),
        "materials": {m: len(fl) for m, fl in mat_faces.items()},
        "pivot_mc": [round(pivot_mc.x, 6), round(pivot_mc.y, 6), round(pivot_mc.z, 6)],
        "local_bbox_min": [round(x, 5) for x in bmin],
        "local_bbox_max": [round(x, 5) for x in bmax],
    }


def tris_centroid(tris) -> mathutils.Vector:
    acc = mathutils.Vector((0.0, 0.0, 0.0))
    cnt = 0
    for _, tri in tris:
        for p, _, _ in tri:
            acc += p
            cnt += 1
    return acc / max(1, cnt)


def subdivide_character_source(src_obj, levels: int = 1, sharp_deg: float = 50.0,
                               skip_mats=None, drop_mouth_32: bool = False):
    """Weld UV-split vertices, crease sharp/material/boundary edges, apply Catmull-Clark Subsurf,
    and return a temporary triangulated high-poly mesh object with interpolated vertex groups intact."""
    me = src_obj.data.copy()
    tmp_obj = bpy.data.objects.new(src_obj.name + "_SubdivTmp", me)
    bpy.context.scene.collection.objects.link(tmp_obj)
    tmp_obj.matrix_world = src_obj.matrix_world.copy()
    for vg in src_obj.vertex_groups:
        tmp_obj.vertex_groups.new(name=vg.name)
    for vi, v in enumerate(src_obj.data.vertices):
        for g in v.groups:
            tmp_obj.vertex_groups[g.group].add([vi], g.weight, "REPLACE")

    bm = bmesh.new()
    bm.from_mesh(me)
    bm.verts.ensure_lookup_table()
    bm.faces.ensure_lookup_table()

    drop_faces = set()
    dropped_mouth = 0
    if drop_mouth_32:
        vg_h = {vg.index: vg.name for vg in src_obj.vertex_groups}
        em_idx = [i for i, m in enumerate(me.materials) if m and m.name == "CH0334_Carrier_EyeMouth"][0]
        em_polys = []
        for fi, f in enumerate(bm.faces):
            if f.material_index != em_idx:
                continue
            bw = {}
            for v in f.verts:
                for g in src_obj.data.vertices[v.index].groups:
                    bn = vg_h[g.group]
                    bw[bn] = bw.get(bn, 0.0) + g.weight
            if bw and max(bw.items(), key=lambda x: x[1])[0] == "Bip001 Head":
                em_polys.append(fi)
        pos_map = {}
        for idx, fi in enumerate(em_polys):
            for v in bm.faces[fi].verts:
                k = (round(v.co.x, 4), round(v.co.y, 4), round(v.co.z, 4))
                pos_map.setdefault(k, []).append(idx)
        vis = set()
        for idx in range(len(em_polys)):
            if idx in vis:
                continue
            st = [idx]
            vis.add(idx)
            comp = []
            while st:
                c = st.pop()
                comp.append(em_polys[c])
                for v in bm.faces[em_polys[c]].verts:
                    for nb in pos_map[(round(v.co.x, 4), round(v.co.y, 4), round(v.co.z, 4))]:
                        if nb not in vis:
                            vis.add(nb)
                            st.append(nb)
            pts = [src_obj.matrix_world @ v.co for fi in comp for v in bm.faces[fi].verts]
            ax = sum(p.x for p in pts) / len(pts)
            az = sum(p.z for p in pts) / len(pts)
            if abs(ax) < 0.015 and az < 0.67:
                for fi in comp:
                    drop_faces.add(bm.faces[fi])
                dropped_mouth += len(comp)

    if skip_mats:
        skip_idxs = {i for i, m in enumerate(me.materials) if m and m.name in skip_mats}
        for f in bm.faces:
            if f.material_index in skip_idxs:
                drop_faces.add(f)

    if drop_faces:
        bmesh.ops.delete(bm, geom=list(drop_faces), context="FACES")

    bmesh.ops.remove_doubles(bm, verts=bm.verts[:], dist=0.00015)

    crease_attr = bm.edges.layers.float.get("crease_edge") or bm.edges.layers.float.new("crease_edge")
    sharp_rad = math.radians(sharp_deg)
    for e in bm.edges:
        if e.is_boundary or len(e.link_faces) != 2:
            e[crease_attr] = 1.0
        else:
            f0, f1 = e.link_faces[0], e.link_faces[1]
            if f0.material_index != f1.material_index:
                e[crease_attr] = 1.0
            elif e.calc_face_angle(0.0) > sharp_rad:
                e[crease_attr] = 0.95
            else:
                e[crease_attr] = 0.0

    bmesh.ops.join_triangles(
        bm, faces=bm.faces[:],
        angle_face_threshold=math.radians(38.0),
        angle_shape_threshold=math.radians(40.0),
        cmp_uvs=True, cmp_seam=True, cmp_sharp=True, cmp_materials=True,
    )
    bm.to_mesh(me)
    bm.free()

    mod = tmp_obj.modifiers.new("Subsurf", "SUBSURF")
    mod.subdivision_type = "CATMULL_CLARK"
    mod.levels = levels
    mod.render_levels = levels
    mod.uv_smooth = "PRESERVE_BOUNDARIES"
    mod.boundary_smooth = "PRESERVE_CORNERS"
    mod.use_creases = True

    deps = bpy.context.evaluated_depsgraph_get()
    eval_obj = tmp_obj.evaluated_get(deps)
    eval_me = bpy.data.meshes.new_from_object(eval_obj, preserve_all_data_layers=True, depsgraph=deps)
    bm2 = bmesh.new()
    bm2.from_mesh(eval_me)
    bmesh.ops.triangulate(bm2, faces=bm2.faces[:])
    bm2.to_mesh(eval_me)
    bm2.free()
    eval_me.polygons.foreach_set("use_smooth", [True] * len(eval_me.polygons))
    eval_me.update()

    hp_obj = bpy.data.objects.new(src_obj.name + "_HighPoly", eval_me)
    bpy.context.scene.collection.objects.link(hp_obj)
    hp_obj.matrix_world = src_obj.matrix_world.copy()
    for vg in tmp_obj.vertex_groups:
        hp_obj.vertex_groups.new(name=vg.name)
    bpy.data.objects.remove(tmp_obj, do_unlink=True)
    print(f"High-poly subdivided {src_obj.name}: {len(src_obj.data.polygons)} -> {len(eval_me.polygons)} tris")
    return hp_obj, dropped_mouth


def main():
    # Relink source textures for sampling
    for img in bpy.data.images:
        bn = os.path.basename(img.filepath.replace("//", "").replace("\\", "/"))
        cand = SRC_DIR / bn
        if cand.exists():
            img.filepath = str(cand)
            img.reload()

    arm = bpy.data.objects["bone_CH_root"]
    arm.data.pose_position = "REST"
    root = bpy.data.objects["CH0334_Carrier"]
    root.scale = (1.0, 1.0, 1.0)
    bpy.context.view_layer.update()

    def bone_mc(bname: str) -> mathutils.Vector:
        b = arm.data.bones[bname]
        return bl_to_mc(arm.matrix_world @ b.head_local)

    # Pixel sampler on CH0334_Carrier_Body.png for exact skin-sleeve filtering
    body_img = bpy.data.images["CH0334_Carrier_Body.png.001"]
    bw_px, bh_px = body_img.size[0], body_img.size[1]
    b_px = list(body_img.pixels)

    def is_skin_poly(obj, poly) -> bool:
        uv_l = obj.data.uv_layers.active.data
        us = [uv_l[li].uv.x for li in poly.loop_indices]
        vs = [uv_l[li].uv.y for li in poly.loop_indices]
        u = sum(us) / len(us)
        v = sum(vs) / len(vs)
        x = max(0, min(bw_px - 1, int(u * bw_px)))
        y = max(0, min(bh_px - 1, int(v * bh_px)))
        idx = (y * bw_px + x) * 4
        r, g, b = b_px[idx], b_px[idx + 1], b_px[idx + 2]
        return r > 0.84 and g > 0.72 and b > 0.68 and (r - b) > 0.05 and (r - g) > 0.02

    # ------------------------------------------------------------------
    # 1. SPLIT CH0334_Head_Body -> gear_headset_l/r (crisp hard-surface) +
    #    HIGH-POLY subdivided aris_head, aris_hair_tail_l/r (Catmull-Clark Level 1)
    # ------------------------------------------------------------------
    head_obj = bpy.data.objects["CH0334_Head_Body"]
    head_gear_buckets = {"gear_headset_l": [], "gear_headset_r": []}
    for pi, p in enumerate(head_obj.data.polygons):
        mname = head_obj.data.materials[p.material_index].name
        if mname in ("CH0334_Carrier_Body", "CH0334_Carrier_Body_Arms"):
            pts = [head_obj.matrix_world @ head_obj.data.vertices[vi].co for vi in p.vertices]
            cx = sum(pt.x for pt in pts) / len(pts)
            head_gear_buckets["gear_headset_l" if cx >= 0.0 else "gear_headset_r"].append(pi)

    hp_head_obj, dropped_mouth_faces = subdivide_character_source(
        head_obj,
        levels=1,
        sharp_deg=50.0,
        skip_mats={"CH0334_Carrier_Body", "CH0334_Carrier_Body_Arms"},
        drop_mouth_32=True,
    )
    print(f"Dropped unlinked white mouth overlay faces: {dropped_mouth_faces}")
    vg_hp_h = {vg.index: vg.name for vg in hp_head_obj.vertex_groups}
    hp_head_buckets = {"aris_head": [], "aris_hair_tail_l": [], "aris_hair_tail_r": []}
    for pi, p in enumerate(hp_head_obj.data.polygons):
        dom = get_dom_bone(hp_head_obj, p, vg_hp_h)
        if dom.startswith("bone_hair_tailL"):
            hp_head_buckets["aris_hair_tail_l"].append(pi)
        elif dom.startswith("bone_hair_tailR"):
            hp_head_buckets["aris_hair_tail_r"].append(pi)
        else:
            hp_head_buckets["aris_head"].append(pi)

    head_tris = {
        **{k: extract_tris_from_mesh(hp_head_obj, idxs, bl_to_mc, bl_n_to_mc) for k, idxs in hp_head_buckets.items()},
        **{k: extract_tris_from_mesh(head_obj, idxs, bl_to_mc, bl_n_to_mc) for k, idxs in head_gear_buckets.items()},
    }

    # Halo
    halo_obj = bpy.data.objects["CH0334_Carrier_Halo"]
    halo_tris = extract_tris_from_mesh(halo_obj, range(len(halo_obj.data.polygons)), bl_to_mc, bl_n_to_mc)

    # ------------------------------------------------------------------
    # 2. SPLIT HIGH-POLY subdivided CH0334_Body -> aris_torso, aris_arm_l/r, aris_leg_l/r
    # ------------------------------------------------------------------
    body_obj = bpy.data.objects["CH0334_Body"]
    hp_body_obj, _ = subdivide_character_source(body_obj, levels=1, sharp_deg=52.0)
    vg_b = {vg.index: vg.name for vg in hp_body_obj.vertex_groups}

    def classify_body_bone(bn: str) -> str:
        if bn.startswith("Bip001 L ") or bn.startswith("Bip001_B_L "):
            if any(k in bn for k in ("UpperArm", "Forearm", "Hand", "Finger", "Wrist", "Deltoid")):
                return "aris_arm_l"
            if any(k in bn for k in ("Thigh", "Calf", "Foot", "Toe", "Knee")):
                return "aris_leg_l"
        if bn.startswith("Bip001 R ") or bn.startswith("Bip001_B_R "):
            if any(k in bn for k in ("UpperArm", "Forearm", "Hand", "Finger", "Wrist", "Deltoid")):
                return "aris_arm_r"
            if any(k in bn for k in ("Thigh", "Calf", "Foot", "Toe", "Knee")):
                return "aris_leg_r"
        return "aris_torso"

    body_buckets = {k: [] for k in ("aris_torso", "aris_arm_l", "aris_arm_r", "aris_leg_l", "aris_leg_r")}
    for pi, p in enumerate(hp_body_obj.data.polygons):
        dom = get_dom_bone(hp_body_obj, p, vg_b)
        body_buckets[classify_body_bone(dom)].append(pi)

    body_tris = {
        k: extract_tris_from_mesh(hp_body_obj, idxs, bl_to_mc, bl_n_to_mc)
        for k, idxs in body_buckets.items()
    }

    # ------------------------------------------------------------------
    # 3. SPLIT CH0334_Arms_Body -> 15 pure gear sub-parts (zero skin/body leakage!)
    # ------------------------------------------------------------------
    arms_obj = bpy.data.objects["CH0334_Arms_Body"]
    vg_a = {vg.index: vg.name for vg in arms_obj.vertex_groups}

    # KDTree of unarmored body vertices in local space (both parented identically to bone_CH_root)
    kd = mathutils.kdtree.KDTree(len(body_obj.data.vertices))
    for i, v in enumerate(body_obj.data.vertices):
        kd.insert(v.co, i)
    kd.balance()

    def classify_gear_bone(bn: str) -> str:
        if bn in ("bone_gearbody", "bone_gearbody_bag", "bone_gear_first_Rot_L", "bone_gear_first_Rot_R"):
            return "gear_backpack_core"
        if bn.startswith(("bone_gear_RotX_L", "bone_gear_RotZ_L", "bone_gear_wing_L", "bone_wing_L")):
            return "gear_wing_l"
        if bn.startswith(("bone_gear_RotX_R", "bone_gear_RotZ_R", "bone_gear_wing_R", "bone_wing_R")):
            return "gear_wing_r"
        if bn.startswith(("bone_gear_Pillar_L", "bone_gear_support_L", "bone_gear_cannon_")) and bn.endswith("_L"):
            return "gear_cannon_l"
        if bn.startswith(("bone_gear_Pillar_R", "bone_gear_support_R", "bone_gear_cannon_")) and bn.endswith("_R"):
            return "gear_cannon_r"
        if bn == "bone_missilepod_L":
            return "gear_missilepod_l"
        if bn == "bone_missilepod_R":
            return "gear_missilepod_r"
        if bn.startswith(("bone_wingwaist", "bone_gearparts")):
            return "gear_waist_wings"
        if bn in ("Bip001 Spine", "Bip001 Spine1", "Bip001 Pelvis"):
            return "gear_chest_plate"
        if bn.startswith(("Bip001 L UpperArm", "Bip001 L Forearm", "Bip001 L Clavicle", "Bip001_B_L UpperArm", "Bip001_B_L Deltoid", "Bip001_B_L Wrist")):
            return "gear_arm_bracer_l"
        if bn.startswith(("Bip001 R UpperArm", "Bip001 R Forearm", "Bip001 R Clavicle", "Bip001_B_R UpperArm", "Bip001_B_R Deltoid", "Bip001_B_R Wrist")):
            return "gear_arm_bracer_r"
        if bn in ("bone_gearknee_L", "bone_gearknee_LS_01", "bone_gearknee_LS_02", "bone_gearboost_L", "Bip001 L Thigh", "Bip001_B_L Knee"):
            return "gear_knee_thruster_l"
        if bn in ("bone_gearknee_R", "bone_gearknee_RS_01", "bone_gearknee_RS_02", "bone_gearboost_R", "Bip001 R Thigh", "Bip001_B_R Knee"):
            return "gear_knee_thruster_r"
        if bn in ("Bip001 L Calf", "Bip001 L Foot", "Bip001 L Toe0", "bone_gearankle_L", "bone_gearankle_b_L", "bone_gearmalleolous_L", "bone_geartalus_L", "bone_gearinstep_L"):
            return "gear_boot_l"
        if bn in ("Bip001 R Calf", "Bip001 R Foot", "Bip001 R Toe0", "bone_gearankle_R", "bone_gearankle_b_R", "bone_gearmalleolous_R", "bone_geartalus_R", "bone_gearinstep_R"):
            return "gear_boot_r"
        raise ValueError(f"Unclassified gear bone: {bn}")

    gear_buckets = {}
    skipped_body_dup = 0
    skipped_skin = 0
    for pi, p in enumerate(arms_obj.data.polygons):
        dists = [kd.find(arms_obj.data.vertices[vi].co)[2] for vi in p.vertices]
        if max(dists) < 0.0015:
            skipped_body_dup += 1
            continue
        if is_skin_poly(arms_obj, p):
            skipped_skin += 1
            continue
        dom = get_dom_bone(arms_obj, p, vg_a)
        slot = classify_gear_bone(dom)
        gear_buckets.setdefault(slot, []).append(pi)

    print(f"CH0334_Arms_Body filtered: body_dup={skipped_body_dup}, skin_sleeve={skipped_skin}")

    gear_tris = {
        "gear_halo": halo_tris,
        "gear_headset_l": head_tris["gear_headset_l"],
        "gear_headset_r": head_tris["gear_headset_r"],
    }
    for k, idxs in gear_buckets.items():
        gear_tris[k] = extract_tris_from_mesh(arms_obj, idxs, bl_to_mc, bl_n_to_mc)

    # Also extract pure standalone vernier jet thruster pods (bone_gearboost_L/R ONLY — zero hollow leg rings!)
    # specifically for clean Steve floating boots/thrusters (while keeping full gear_knee_thruster_l/r for Aris fitted mode!)
    for side, bname in (("l", "bone_gearboost_L"), ("r", "bone_gearboost_R")):
        pod_idxs = []
        for pi, p in enumerate(arms_obj.data.polygons):
            dists = [kd.find(arms_obj.data.vertices[vi].co)[2] for vi in p.vertices]
            if max(dists) < 0.0015 or is_skin_poly(arms_obj, p):
                continue
            if get_dom_bone(arms_obj, p, vg_a) == bname:
                pod_idxs.append(pi)
        gear_tris[f"gear_thruster_pod_{side}"] = extract_tris_from_mesh(arms_obj, pod_idxs, bl_to_mc, bl_n_to_mc)

    # Audit open edges on every gear part & add clean inward shell lining on open floating armor shells
    lining_report = {}
    # Line open detached shells that are meant to float in 3D space (avoiding see-through backsides on Steve)
    # Note: do NOT solidify Halo (thin flat glow geometry already closed) or solid closed pieces
    parts_to_line = [
        "gear_headset_l", "gear_headset_r",
        "gear_backpack_core", "gear_wing_l", "gear_wing_r",
        "gear_cannon_l", "gear_cannon_r", "gear_missilepod_l", "gear_missilepod_r",
        "gear_waist_wings", "gear_knee_thruster_l", "gear_knee_thruster_r",
        "gear_thruster_pod_l", "gear_thruster_pod_r",
        "gear_boot_l", "gear_boot_r",
        "gear_chest_plate", "gear_arm_bracer_l", "gear_arm_bracer_r",
    ]
    for pname in parts_to_line:
        # Use subtle 3mm MC-block inward lining so it never pokes through Aris's fitted body!
        gear_tris[pname], info = add_inward_lining(gear_tris[pname], thickness_mc=0.0032)
        lining_report[pname] = info
        print(f"  Lining audit {pname:22s}: open_edges={info['open_edges_before']:4d}, lined_added={info['lined_tris_added']:4d}")

    # ------------------------------------------------------------------
    # 4. SPLIT CH0334_Weapon01 by CONNECTED SPATIAL COMPONENTS (zero jagged seam cuts!)
    #    Origin (0,0,0) placed dead-center on the tan pistol grip handle so firearm holding
    #    wraps the player's right hand directly around the pistol grip!
    #    Keep weapon_railgun_full sleek (body + stock + pack_01; spare reload cube pack_02 exported separately)
    # ------------------------------------------------------------------
    weap_obj = bpy.data.objects["CH0334_Weapon01"]
    vg_w = {vg.index: vg.name for vg in weap_obj.vertex_groups}
    # Measured exact center of the tan pistol grip bar inside the trigger guard (BL world space):
    grip_bl = mathutils.Vector((-0.692, 0.0, 0.305))
    weap_buckets = {
        "weapon_railgun_body": [],
        "weapon_railgun_stock": [],
        "weapon_railgun_pack_01": [],
        "weapon_railgun_pack_02": [],
    }
    weap_bone_map = {
        "Bip001_Weapon": "weapon_railgun_body",
        "bone_buttstack": "weapon_railgun_stock",
        "bone_energypack_01": "weapon_railgun_pack_01",
        "bone_energypack_02": "weapon_railgun_pack_02",
    }
    w_me = weap_obj.data
    w_pos_to_p = {}
    for pi, p in enumerate(w_me.polygons):
        for vi in p.vertices:
            co = w_me.vertices[vi].co
            k = (round(co.x, 4), round(co.y, 4), round(co.z, 4))
            w_pos_to_p.setdefault(k, []).append(pi)
    w_vis = set()
    for pi in range(len(w_me.polygons)):
        if pi in w_vis:
            continue
        st = [pi]
        w_vis.add(pi)
        comp = []
        while st:
            c = st.pop()
            comp.append(c)
            for vi in w_me.polygons[c].vertices:
                co = w_me.vertices[vi].co
                k = (round(co.x, 4), round(co.y, 4), round(co.z, 4))
                for nb in w_pos_to_p[k]:
                    if nb not in w_vis:
                        w_vis.add(nb)
                        st.append(nb)
        # Assign whole connected component to its strongest bone (prevents cutting mixed-weight housing seams)
        b_tot = {}
        for cpi in comp:
            for vi in w_me.polygons[cpi].vertices:
                for g in w_me.vertices[vi].groups:
                    bn = vg_w[g.group]
                    b_tot[bn] = b_tot.get(bn, 0.0) + g.weight
        dom_b = max(b_tot.items(), key=lambda x: x[1])[0] if b_tot else "Bip001_Weapon"
        # Tie-breaker: keep receiver panels shared 50/50 between Weapon & Buttstack on main body
        if dom_b == "bone_buttstack" and b_tot.get("Bip001_Weapon", 0.0) >= b_tot.get("bone_buttstack", 0.0):
            dom_b = "Bip001_Weapon"
        weap_buckets[weap_bone_map[dom_b]].extend(comp)

    weap_tris = {
        k: extract_tris_from_mesh(weap_obj, idxs, lambda v: weapon_bl_to_mc(v, grip_bl), weapon_n_to_mc)
        for k, idxs in weap_buckets.items()
    }
    # Handheld full weapon omits spare floating reload magazine pack_02 (exported separately for reload animation!)
    weap_full_tris = []
    for k in ("weapon_railgun_body", "weapon_railgun_stock", "weapon_railgun_pack_01"):
        weap_full_tris.extend(weap_tris[k])

    # ------------------------------------------------------------------
    # 5. DEFINE EXACT PIVOTS IN MC WORLD COORDINATES
    # ------------------------------------------------------------------
    char_pivots = {
        "aris_head": bone_mc("Bip001 Neck"),
        "aris_hair_tail_l": bone_mc("bone_hair_tailL_01"),
        "aris_hair_tail_r": bone_mc("bone_hair_tailR_01"),
        "aris_torso": bone_mc("Bip001 Pelvis"),
        "aris_arm_l": bone_mc("Bip001 L UpperArm"),
        "aris_arm_r": bone_mc("Bip001 R UpperArm"),
        "aris_leg_l": bone_mc("Bip001 L Thigh"),
        "aris_leg_r": bone_mc("Bip001 R Thigh"),
    }

    # Exact A-pose shoulder rest angle (arm direction vs straight down -Y)
    l_shoulder = bone_mc("Bip001 L UpperArm")
    l_hand = bone_mc("Bip001 L Hand")
    arm_vec = (l_hand - l_shoulder).normalized()
    arm_rest_angle_deg = round(math.degrees(math.atan2(arm_vec.x, -arm_vec.y)), 2)

    halo_c = tris_centroid(gear_tris["gear_halo"])
    gear_pivots = {
        "gear_halo": mathutils.Vector((0.0, halo_c.y, halo_c.z)),
        "gear_headset_l": tris_centroid(gear_tris["gear_headset_l"]),
        "gear_headset_r": tris_centroid(gear_tris["gear_headset_r"]),
        "gear_backpack_core": bone_mc("bone_gearbody"),
        "gear_wing_l": bone_mc("bone_gear_first_Rot_L"),
        "gear_wing_r": bone_mc("bone_gear_first_Rot_R"),
        "gear_cannon_l": bone_mc("bone_gear_Pillar_L"),
        "gear_cannon_r": bone_mc("bone_gear_Pillar_R"),
        "gear_missilepod_l": bone_mc("bone_missilepod_L"),
        "gear_missilepod_r": bone_mc("bone_missilepod_R"),
        "gear_chest_plate": bone_mc("Bip001 Spine1"),
        "gear_arm_bracer_l": bone_mc("Bip001 L UpperArm"),
        "gear_arm_bracer_r": bone_mc("Bip001 R UpperArm"),
        "gear_waist_wings": bone_mc("bone_wingwaist_body"),
        "gear_knee_thruster_l": bone_mc("bone_gearknee_L"),
        "gear_knee_thruster_r": bone_mc("bone_gearknee_R"),
        "gear_thruster_pod_l": bone_mc("bone_gearboost_L"),
        "gear_thruster_pod_r": bone_mc("bone_gearboost_R"),
        "gear_boot_l": bone_mc("bone_gearankle_L"),
        "gear_boot_r": bone_mc("bone_gearankle_R"),
    }

    weap_pivots = {
        "weapon_railgun_full": mathutils.Vector((0.0, 0.0, 0.0)),
        "weapon_railgun_body": mathutils.Vector((0.0, 0.0, 0.0)),
        "weapon_railgun_stock": weapon_bl_to_mc(arm.matrix_world @ arm.data.bones["bone_buttstack"].head_local, grip_bl),
        "weapon_railgun_pack_01": weapon_bl_to_mc(arm.matrix_world @ arm.data.bones["bone_energypack_01"].head_local, grip_bl),
        "weapon_railgun_pack_02": weapon_bl_to_mc(arm.matrix_world @ arm.data.bones["bone_energypack_02"].head_local, grip_bl),
    }

    # Combined 4-slot armor bundles (using exact natural anchors; separate floating vs fitted where Steve differs!)
    slot_bundles = {
        "armor_helmet": (
            gear_tris["gear_halo"] + gear_tris["gear_headset_l"] + gear_tris["gear_headset_r"],
            bone_mc("Bip001 Head"),
        ),
        "armor_chestplate_floating": (
            gear_tris["gear_backpack_core"] + gear_tris["gear_wing_l"] + gear_tris["gear_wing_r"]
            + gear_tris["gear_cannon_l"] + gear_tris["gear_cannon_r"]
            + gear_tris["gear_missilepod_l"] + gear_tris["gear_missilepod_r"],
            bone_mc("bone_gearbody"),
        ),
        "armor_chestplate_fitted": (
            gear_tris["gear_backpack_core"] + gear_tris["gear_wing_l"] + gear_tris["gear_wing_r"]
            + gear_tris["gear_cannon_l"] + gear_tris["gear_cannon_r"]
            + gear_tris["gear_missilepod_l"] + gear_tris["gear_missilepod_r"]
            + gear_tris["gear_chest_plate"],
            bone_mc("Bip001 Spine1"),
        ),
        "armor_leggings_floating": (
            gear_tris["gear_waist_wings"],
            bone_mc("bone_wingwaist_body"),
        ),
        "armor_leggings_fitted": (
            gear_tris["gear_waist_wings"] + gear_tris["gear_knee_thruster_l"] + gear_tris["gear_knee_thruster_r"],
            bone_mc("bone_wingwaist_body"),
        ),
        "armor_boots_floating": (
            gear_tris["gear_thruster_pod_l"] + gear_tris["gear_thruster_pod_r"],
            mathutils.Vector((0.0, (gear_pivots["gear_thruster_pod_l"].y + gear_pivots["gear_thruster_pod_r"].y) * 0.5,
                              (gear_pivots["gear_thruster_pod_l"].z + gear_pivots["gear_thruster_pod_r"].z) * 0.5)),
        ),
        "armor_boots_fitted": (
            gear_tris["gear_boot_l"] + gear_tris["gear_boot_r"],
            mathutils.Vector((0.0, (gear_pivots["gear_boot_l"].y + gear_pivots["gear_boot_r"].y) * 0.5,
                              (gear_pivots["gear_boot_l"].z + gear_pivots["gear_boot_r"].z) * 0.5)),
        ),
    }

    # ------------------------------------------------------------------
    # 6. EXPORT ALL GENERIC OBJs + UNIFIED MTL
    # ------------------------------------------------------------------
    write_mtl(OBJ_DIR / "aris_gear.mtl", rel_tex_prefix="../textures/")
    meta = {
        "source_model": "CH0334_Carrier (Official Game-Rip Q-Version Armed Aris)",
        "mc_scale": MC_SCALE,
        "coordinate_system": "+X left, +Y up, +Z forward (Minecraft/NeoForge standard, CCW winding)",
        "arm_rest_apose_roll_deg": arm_rest_angle_deg,
        "dropped_white_mouth_tris": dropped_mouth_faces,
        "lining_report": lining_report,
        "character": {},
        "armor_slots": {},
        "gear_parts": {},
        "weapon": {},
    }

    # Character articulated parts
    char_all_tris = {
        "aris_head": head_tris["aris_head"],
        "aris_hair_tail_l": head_tris["aris_hair_tail_l"],
        "aris_hair_tail_r": head_tris["aris_hair_tail_r"],
        **body_tris,
    }
    for name, tris in char_all_tris.items():
        meta["character"][name] = write_obj(
            OBJ_DIR / "character" / f"{name}.obj", name, tris, char_pivots[name], "../aris_gear.mtl"
        )

    # Full unarmored & full armored character reference OBJs (origin at ground center 0,0,0)
    unarmored_full = []
    for t in char_all_tris.values():
        unarmored_full.extend(t)
    meta["character"]["aris_unarmored_full"] = write_obj(
        OBJ_DIR / "character" / "aris_unarmored_full.obj",
        "aris_unarmored_full", unarmored_full, mathutils.Vector((0.0, 0.0, 0.0)), "../aris_gear.mtl"
    )

    armored_full = list(unarmored_full)
    for k, t in gear_tris.items():
        # gear_thruster_pod_l/r are subsets of gear_knee_thruster_l/r for Steve floating mode; don't double-add to Aris!
        if k in ("gear_thruster_pod_l", "gear_thruster_pod_r"):
            continue
        armored_full.extend(t)
    meta["character"]["aris_armored_full"] = write_obj(
        OBJ_DIR / "character" / "aris_armored_full.obj",
        "aris_armored_full", armored_full, mathutils.Vector((0.0, 0.0, 0.0)), "../aris_gear.mtl"
    )

    # 4-slot combined armor OBJs
    for name, (tris, piv) in slot_bundles.items():
        meta["armor_slots"][name] = write_obj(
            OBJ_DIR / "armor_slots" / f"{name}.obj", name, tris, piv, "../aris_gear.mtl"
        )

    # 18 fine-grained gear sub-parts
    for name, tris in gear_tris.items():
        meta["gear_parts"][name] = write_obj(
            OBJ_DIR / "gear_parts" / f"{name}.obj", name, tris, gear_pivots[name], "../aris_gear.mtl"
        )

    # Weapon OBJs
    meta["weapon"]["weapon_railgun_full"] = write_obj(
        OBJ_DIR / "weapon" / "weapon_railgun_full.obj",
        "weapon_railgun_full", weap_full_tris, weap_pivots["weapon_railgun_full"], "../aris_gear.mtl"
    )
    for name, tris in weap_tris.items():
        meta["weapon"][name] = write_obj(
            OBJ_DIR / "weapon" / f"{name}.obj", name, tris, weap_pivots[name], "../aris_gear.mtl"
        )

    WORK_DIR.mkdir(parents=True, exist_ok=True)
    meta_path = WORK_DIR / "build_metadata.json"
    meta_path.write_text(json.dumps(meta, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"\nDONE! Exported {len(meta['character'])} character OBJs, {len(meta['armor_slots'])} slot OBJs, "
          f"{len(meta['gear_parts'])} fine-grained gear OBJs, {len(meta['weapon'])} weapon OBJs.")
    print("Metadata:", meta_path)


if __name__ == "__main__":
    main()
