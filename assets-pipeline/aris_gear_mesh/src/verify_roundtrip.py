"""Full automated round-trip validator and visual showcase sheet composer for aris_gear_mesh.

Validates:
- Every generic OBJ in obj/ and every NeoForge OBJ in neoforge_1.21.1/ (indices, finite coords,
  triangulation, non-degenerate triangles, unit normals, front-hemisphere winding, UV [0,1]).
- All MTL material definitions & PNG texture targets.
- aris_gear_mounts.json referential integrity (every referenced OBJ exists).
- aris_gear_neoforge_1.21.1.zip byte-for-byte match against neoforge_1.21.1/.
- aris_gear_overview.bbmodel structural validity.
- Composes clean multi-view presentation PNGs in renders/.
- Writes checks/manifest.json with SHA-256 checksums and full audit stats.
"""
from __future__ import annotations

import json
from hashlib import sha256
from pathlib import Path
from zipfile import ZipFile

import numpy as np
from PIL import Image, ImageDraw

PROJ = Path(__file__).resolve().parent.parent
OBJ_DIR = PROJ / "obj"
TEX_DIR = PROJ / "textures"
NEO_DIR = PROJ / "neoforge_1.21.1"
REND_RAW = PROJ / "renders" / "raw"
REND_OUT = PROJ / "renders"
CHECKS_DIR = PROJ / "checks"
CHECKS_DIR.mkdir(parents=True, exist_ok=True)


def verify_obj(path: Path) -> dict:
    vs, vts, vns = [], [], []
    faces = []
    mtllib = None
    used_mats = set()
    for ln, line in enumerate(path.read_text(encoding="ascii").splitlines(), 1):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        parts = line.split()
        tag, args = parts[0], parts[1:]
        if tag == "mtllib":
            mtllib = args[0]
        elif tag == "usemtl":
            used_mats.add(args[0])
        elif tag == "v":
            assert len(args) == 3, f"{path}:{ln} bad v"
            vs.append([float(x) for x in args])
        elif tag == "vt":
            assert len(args) == 2, f"{path}:{ln} bad vt"
            vts.append([float(x) for x in args])
        elif tag == "vn":
            assert len(args) == 3, f"{path}:{ln} bad vn"
            vns.append([float(x) for x in args])
        elif tag == "f":
            assert len(args) == 3, f"{path}:{ln} non-triangle face"
            tri = []
            for tok in args:
                p = tok.split("/")
                assert len(p) == 3 and all(p), f"{path}:{ln} bad f token {tok}"
                vi, ti, ni = int(p[0]) - 1, int(p[1]) - 1, int(p[2]) - 1
                assert 0 <= vi < len(vs) and 0 <= ti < len(vts) and 0 <= ni < len(vns), f"{path}:{ln} index OOB"
                tri.append((vi, ti, ni))
            faces.append(tri)

    assert faces, f"{path}: empty OBJ"
    V = np.asarray(vs, dtype=np.float64)
    VT = np.asarray(vts, dtype=np.float64)
    VN = np.asarray(vns, dtype=np.float64)
    F = np.asarray(faces, dtype=np.int64)

    assert np.isfinite(V).all() and np.isfinite(VT).all() and np.isfinite(VN).all(), f"{path}: non-finite values"
    assert VT.min() >= -1e-6 and VT.max() <= 1.0 + 1e-6, f"{path}: UV outside [0,1]: {VT.min()}..{VT.max()}"
    nlen = np.linalg.norm(VN, axis=1)
    assert np.max(np.abs(nlen - 1.0)) < 0.005, f"{path}: non-unit normal max err={np.max(np.abs(nlen - 1.0))}"

    xyz = V[F[:, :, 0]]
    cross = np.cross(xyz[:, 1] - xyz[:, 0], xyz[:, 2] - xyz[:, 0])
    area = np.linalg.norm(cross, axis=1)
    assert area.min() > 1e-12, f"{path}: degenerate triangle area={area.min()}"
    fn = cross / area[:, None]
    vn_tri = VN[F[:, :, 2]]
    dots = (vn_tri * fn[:, None, :]).sum(axis=2)
    min_dot = float(dots.min())
    assert min_dot > 0.0, f"{path}: inverted corner normal dot={min_dot}"

    # Verify mtllib exists
    assert mtllib is not None, f"{path}: missing mtllib"
    mtl_path = (path.parent / mtllib).resolve()
    assert mtl_path.exists(), f"{path}: missing MTL {mtl_path}"
    mtl_text = mtl_path.read_text(encoding="ascii")
    mtl_mats = {l.split()[1] for l in mtl_text.splitlines() if l.startswith("newmtl ")}
    assert used_mats.issubset(mtl_mats), f"{path}: undefined mats {used_mats - mtl_mats}"

    return {
        "verts": int(len(V)),
        "tris": int(len(F)),
        "materials": sorted(used_mats),
        "min_normal_dot": round(min_dot, 5),
        "bbox_min": [round(float(x), 5) for x in V.min(axis=0)],
        "bbox_max": [round(float(x), 5) for x in V.max(axis=0)],
    }


def verify_mtl_textures(mtl_path: Path, allow_slot_refs: bool = False) -> list[str]:
    found = []
    for line in mtl_path.read_text(encoding="ascii").splitlines():
        if line.startswith("map_Kd "):
            ref = line.split(" ", 1)[1].strip()
            if allow_slot_refs and ref.startswith("#"):
                found.append(ref)
                continue
            tpath = (mtl_path.parent / ref).resolve()
            assert tpath.exists(), f"{mtl_path}: missing texture {tpath}"
            with Image.open(tpath) as im:
                im.verify()
            found.append(ref)
    return found


def verify_mounts(mounts_path: Path, assets_root: Path) -> int:
    data = json.loads(mounts_path.read_text(encoding="utf-8"))
    checked = 0

    def walk(node):
        nonlocal checked
        if isinstance(node, dict):
            for k, v in node.items():
                if isinstance(v, str) and v.endswith(".obj"):
                    target = assets_root / v
                    assert target.exists(), f"mounts.json broken ref: {v}"
                    checked += 1
                else:
                    walk(v)
        elif isinstance(node, list):
            for it in node:
                walk(it)

    walk(data)
    return checked


def verify_bbmodel(bb_path: Path) -> dict:
    data = json.loads(bb_path.read_text(encoding="utf-8"))
    assert data["meta"]["format_version"] == "5.0"
    assert data["meta"]["model_format"] == "free"
    ntex = len(data["textures"])
    tot_v = 0
    tot_f = 0
    for el in data["elements"]:
        verts = el["vertices"]
        tot_v += len(verts)
        for f in el["faces"].values():
            tot_f += 1
            assert 0 <= f["texture"] < ntex
            for vk in f["vertices"]:
                assert vk in verts
    return {"elements": len(data["elements"]), "textures": ntex, "vertices": tot_v, "faces": tot_f}


def compose_row(img_paths: list[Path], out_path: Path, target_h: int = 860, pad: int = 16, bg=(34, 38, 46)):
    imgs = []
    for p in img_paths:
        im = Image.open(p).convert("RGB")
        scale = target_h / im.height
        nw = int(round(im.width * scale))
        imgs.append(im.resize((nw, target_h), Image.LANCZOS))
    total_w = sum(im.width for im in imgs) + pad * (len(imgs) + 1)
    canvas = Image.new("RGB", (total_w, target_h + pad * 2), bg)
    x = pad
    for im in imgs:
        canvas.paste(im, (x, pad))
        x += im.width + pad
    canvas.save(out_path, optimize=True)
    print("Composed", out_path)


def compose_sheets():
    compose_row(
        [REND_RAW / "01_face_closeup.png", REND_RAW / "02_unarmored_front.png", REND_RAW / "02_unarmored_back.png", REND_RAW / "04_aris_pose_test.png"],
        REND_OUT / "01_aris_character_and_pose.png",
        target_h=820,
    )
    compose_row(
        [REND_RAW / "03_fitted_front.png", REND_RAW / "03_fitted_34.png", REND_RAW / "03_fitted_back.png"],
        REND_OUT / "02_aris_fitted_turnaround.png",
        target_h=860,
    )
    compose_row(
        [REND_RAW / "05_steve_front.png", REND_RAW / "05_steve_34.png", REND_RAW / "05_steve_side.png", REND_RAW / "05_steve_back.png"],
        REND_OUT / "03_steve_floating_turnaround.png",
        target_h=860,
    )
    compose_row(
        [REND_RAW / "06_exploded_gear.png", REND_RAW / "07_weapon_side_exploded.png"],
        REND_OUT / "04_exploded_gear_and_weapon.png",
        target_h=820,
    )


def main():
    report = {
        "pass": True,
        "generic_objs": {},
        "neoforge_objs": {},
        "neoforge_item_obj": None,
        "mounts_refs_verified": 0,
        "bbmodel": None,
        "zip_files_verified": 0,
        "sha256": {},
    }

    # 1. Generic OBJs + MTL
    verify_mtl_textures(OBJ_DIR / "aris_gear.mtl", allow_slot_refs=False)
    for obj_p in sorted(OBJ_DIR.rglob("*.obj")):
        rel = str(obj_p.relative_to(PROJ)).replace("\\", "/")
        report["generic_objs"][rel] = verify_obj(obj_p)

    # 2. NeoForge Entity OBJs + Item OBJ + MTLs + JSON
    assets_root = NEO_DIR / "assets" / "aris_gear"
    verify_mtl_textures(assets_root / "models/entity/aris_gear/aris_gear.mtl", allow_slot_refs=False)
    verify_mtl_textures(assets_root / "models/item/aris_railgun.mtl", allow_slot_refs=True)
    for obj_p in sorted((assets_root / "models/entity/aris_gear").rglob("*.obj")):
        rel = str(obj_p.relative_to(NEO_DIR)).replace("\\", "/")
        report["neoforge_objs"][rel] = verify_obj(obj_p)

    item_obj = assets_root / "models/item/aris_railgun.obj"
    report["neoforge_item_obj"] = verify_obj(item_obj)
    item_json = json.loads((assets_root / "models/item/aris_railgun.json").read_text(encoding="utf-8"))
    assert item_json["loader"] == "neoforge:obj"
    assert item_json["flip_v"] is False
    assert (assets_root / "textures/item/aris_weapon.png").exists()

    # 3. mounts.json integrity
    report["mounts_refs_verified"] = verify_mounts(assets_root / "aris_gear_mounts.json", assets_root)

    # 4. ZIP round-trip byte match
    zip_path = PROJ / "aris_gear_neoforge_1.21.1.zip"
    with ZipFile(zip_path, "r") as zf:
        z_names = sorted(zf.namelist())
        disk_files = sorted(str(p.relative_to(NEO_DIR)).replace("\\", "/") for p in NEO_DIR.rglob("*") if p.is_file())
        assert z_names == disk_files, "ZIP file list mismatch!"
        for name in z_names:
            z_bytes = zf.read(name)
            d_bytes = (NEO_DIR / name).read_bytes()
            assert z_bytes == d_bytes, f"ZIP byte mismatch for {name}"
        report["zip_files_verified"] = len(z_names)

    # 5. Blockbench .bbmodel validation
    bb_path = PROJ / "aris_gear_overview.bbmodel"
    report["bbmodel"] = verify_bbmodel(bb_path)

    # 6. SHA-256 of key deliverables
    for key_file in (zip_path, bb_path, OBJ_DIR / "aris_gear_mounts.json"):
        rel = str(key_file.relative_to(PROJ)).replace("\\", "/")
        report["sha256"][rel] = sha256(key_file.read_bytes()).hexdigest()

    # 7. Compose visual showcase sheets
    if (REND_RAW / "07_weapon_side_exploded.png").exists():
        compose_sheets()

    out_manifest = CHECKS_DIR / "manifest.json"
    out_manifest.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"ALL CHECKS PASSED! generic_objs={len(report['generic_objs'])}, neoforge_objs={len(report['neoforge_objs'])}, "
          f"mounts_refs={report['mounts_refs_verified']}, zip_files={report['zip_files_verified']}, bbmodel={report['bbmodel']}")


if __name__ == "__main__":
    main()
