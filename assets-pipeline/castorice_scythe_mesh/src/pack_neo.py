"""Build and verify the two NeoForge item passes from the editable mesh exports.

Run with Python 3.10+, NumPy and Pillow. No game or Gradle invocation.
"""
from __future__ import annotations

import argparse
from collections import Counter
from dataclasses import dataclass
from hashlib import sha256
from io import BytesIO
import json
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

import numpy as np
from PIL import Image

NAME = "castorice_scythe"
EDITION = "neoforge_1.21.1"
ASSETS = f"assets/{NAME}"
MODEL = f"{ASSETS}/models/item"
ITEM = f"{MODEL}/{NAME}.json"
PASSES = ("body", "blade")
OFFSET = np.array([8., 0., 8.])


def require(test, message):
    if not test:
        raise ValueError(message)


def pretty(data):
    return (json.dumps(data, ensure_ascii=False, indent=2, allow_nan=False) + "\n").encode()


@dataclass
class Mesh:
    pos: np.ndarray
    uv: np.ndarray
    normal: np.ndarray
    faces: np.ndarray


def parse_obj(raw: bytes) -> Mesh:
    """Resolve indices (including OBJ relative indices) in the actual file."""
    tables = {"v": [], "vt": [], "vn": []}
    faces = []
    for line_no, line in enumerate(raw.decode("utf-8-sig").splitlines(), 1):
        parts = line.partition("#")[0].split()
        if not parts:
            continue
        tag, *args = parts
        if tag in tables:
            require(len(args) == (2 if tag == "vt" else 3), f"Invalid {tag}, line {line_no}")
            tables[tag].append([float(value) for value in args])
        elif tag == "f":
            require(len(args) == 3, f"Expected triangulated faces, line {line_no}")
            face = []
            for token in args:
                indices = token.split("/")
                require(len(indices) == 3 and all(indices), f"Expected v/vt/vn, line {line_no}")
                corner = []
                for value, table in zip(indices, tables.values()):
                    i = int(value)
                    idx = i - 1 if i > 0 else len(table) + i
                    require(0 <= idx < len(table), f"Invalid OBJ index {value}, line {line_no}")
                    corner.append(idx)
                face.append(corner)
            faces.append(face)
    require(faces, "Empty OBJ")
    require(all(np.isfinite(a).all() for a in tables.values()), "Non-finite OBJ data")
    return Mesh(*(np.asarray(a) for a in tables.values()), np.asarray(faces))


def export_obj(part: str, src: Mesh):
    """Minecraft uses block units, a corner origin and here top-left origin UVs."""
    uv = src.uv.copy()
    uv[:, 1] = 1.0 - uv[:, 1]
    lines = [f"mtllib {NAME}_{part}.mtl"]
    for tag, table in (("v", (src.pos + OFFSET) / 16.), ("vt", uv), ("vn", src.normal)):
        lines.extend(tag + " " + " ".join(f"{n:.10f}" for n in row) for row in table)
    lines.extend([f"g {part}", f"usemtl {part}"])
    for tri in src.faces + 1:
        lines.append("f " + " ".join(f"{v}/{t}/{n}" for v, t, n in tri))
    return ("\n".join(lines) + "\n").encode()


def export_mtl(part):
    ka = "1 1 1" if part == "blade" else "0 0 0"
    slot = PASSES.index(part)
    return (f"newmtl {part}\nKa {ka}\nKd 1 1 1\nKs 0 0 0\nd 1\nmap_Kd #{slot}\n").encode()


def display(vertices):
    """Use the corresponding Java model's poses, fitting its GUI to this mesh."""
    def pose(rot, trans, scale):
        return {"rotation": rot, "translation": trans, "scale": [scale] * 3}

    # The Java item renderer pivots around the block centre.
    angle = np.deg2rad(-51.)
    c, s = np.cos(angle), np.sin(angle)
    xy = (vertices[:, :2] - [0, 8]) @ np.array([[c, s], [-s, c]])
    scale = np.floor(15. / np.ptp(xy, axis=0).max() * 10000) / 10000
    x, y = np.round(-.5 * (xy.min(0) + xy.max(0)) * scale, 4).tolist()
    return {
        "thirdperson_righthand": pose([22, -90, 0], [0, 1.85, 3.97], .84),
        "thirdperson_lefthand": pose([22, -90, 0], [0, 1.85, 3.97], .84),
        "firstperson_righthand": pose([-8, -58, 12], [-1, 1.4, -1.5], .46),
        "firstperson_lefthand": pose([-8, -58, 12], [-1, 1.4, -1.5], .46),
        "ground": pose([0, 0, -32], [0, 5.2, 0], .34),
        "gui": pose([0, 0, -51], [x, y, 0], float(scale)),
        "head": pose([0, 0, -35], [0, 12, 0], .7),
        "fixed": pose([0, 180, -51], [-x, y, 0], float(scale)),
    }


def inputs(root):
    return {part: parse_obj((root / "obj" / f"{NAME}_{part}.obj").read_bytes())
            for part in PASSES}


def build(root, sources):
    files = {"pack.mcmeta": pretty({"pack": {
        "pack_format": 34,
        "description": "遐蝶镰刀 · NeoForge 1.21.1 · 双通道网格物品资源",
    }})}
    model = {"loader": "neoforge:composite", "gui_light": "front",
             "textures": {"particle": f"{NAME}:item/{NAME}_body"},
             "display": display(np.vstack([src.pos for src in sources.values()])),
             "children": {}, "item_render_order": list(PASSES)}
    for slot, part in enumerate(PASSES):
        blade = part == "blade"
        stem = f"{NAME}_{part}"
        texture = f"{NAME}:item/{stem}"
        model["children"][part] = {
            "loader": "neoforge:obj", "model": f"{NAME}:models/item/{stem}.obj",
            "render_type": "minecraft:translucent" if blade else "minecraft:solid",
            "automatic_culling": False, "shade_quads": not blade, "flip_v": False,
            "emissive_ambient": blade, "textures": {str(slot): texture, "particle": texture},
        }
        files[f"{MODEL}/{stem}.obj"] = export_obj(part, sources[part])
        files[f"{MODEL}/{stem}.mtl"] = export_mtl(part)
        files[f"{ASSETS}/textures/item/{stem}.png"] = (root / "textures" / f"{stem}.png").read_bytes()
    files[ITEM] = pretty(model)
    return files


def mesh_stats(mesh, src, warnings, part):
    require(np.array_equal(mesh.faces, src.faces), "Geometry index order changed")
    require(np.allclose(mesh.pos * 16 - OFFSET, src.pos, rtol=0, atol=1e-8), "Position mismatch")
    require(np.allclose(mesh.uv * [1, -1] + [0, 1], src.uv, rtol=0, atol=1e-8), "UV mismatch")
    require(np.allclose(mesh.normal, src.normal, rtol=0, atol=1e-8), "Normal mismatch")
    require(mesh.uv.min() >= 0 and mesh.uv.max() <= 1, "UV outside [0,1]")
    require(np.max(np.abs(np.linalg.norm(mesh.normal, axis=1) - 1)) < .001, "Non-unit normal")
    xyz = mesh.pos[mesh.faces[:, :, 0]]
    normal = mesh.normal[mesh.faces[:, :, 2]]
    cross = np.cross(xyz[:, 1] - xyz[:, 0], xyz[:, 2] - xyz[:, 0])
    area = np.linalg.norm(cross, axis=1)
    require(np.all(area > 1e-14), f"Degenerate triangle in {part}")
    opposed = int(((normal.mean(1) * cross).sum(1) < -1e-6 * area).sum())
    # Weld only for topology metrics. The OBJ keeps UV seams and sharp edges.
    _, corners = np.unique(xyz.reshape((-1, 3)), axis=0, return_inverse=True)
    tris = corners.reshape((-1, 3))
    duplicates = len(tris) - len(np.unique(np.sort(tris, axis=1), axis=0))
    edges = Counter(tuple(sorted((a, b))) for tri in tris for a, b in zip(tri, np.roll(tri, -1)))
    boundary = sum(count == 1 for count in edges.values())
    overused = sum(count > 2 for count in edges.values())
    for count, label in [(opposed, "triangles with opposed average vertex normals"),
                         (duplicates, "duplicate triangles"), (boundary, "open edges"),
                         (overused, "edges incident to more than two triangles")]:
        if count:
            warnings.append(f"{part}: {count} {label}")
    return {"positions": len(mesh.pos), "uvs": len(mesh.uv), "normals": len(mesh.normal),
            "triangles": len(mesh.faces), "bounds_blocks": [mesh.pos.min(0).tolist(), mesh.pos.max(0).tolist()],
            "uv_range": [mesh.uv.min(0).tolist(), mesh.uv.max(0).tolist()],
            "opposed_normals": opposed, "duplicate_triangles": duplicates,
            "boundary_edges": boundary, "edges_over_two_faces": overused}


def verify(files, sources):
    """Resolve paths and slots from the emitted JSON, OBJ and MTL, not side metadata."""
    def location(s, texture=False):
        ns, path = s.split(":")
        require(ns == NAME and ".." not in path, f"Unexpected resource location {s}")
        return f"assets/{ns}/" + (f"textures/{path}.png" if texture else path)

    warnings = []
    meta, model = (json.loads(files[key]) for key in ("pack.mcmeta", ITEM))
    require(meta["pack"]["pack_format"] == 34, "Resource pack version mismatch")
    require(model["loader"] == "neoforge:composite", "Expected composite loader")
    require(model["item_render_order"] == list(PASSES) and set(model["children"]) == set(PASSES),
            "Unexpected children or render order")
    require(location(model["textures"]["particle"], True) in files, "Missing particle texture")
    passes = {}
    for part in PASSES:
        child = model["children"][part]
        blade = part == "blade"
        render = "minecraft:translucent" if blade else "minecraft:solid"
        require(child["render_type"] == render and child["loader"] == "neoforge:obj", "Loader mismatch")
        require(not child["automatic_culling"] and not child["flip_v"] and child["shade_quads"] != blade
                and child["emissive_ambient"] == blade, "Unexpected pass flags")
        obj = location(child["model"])
        lines = files[obj].decode().splitlines()
        lib, = [line.split()[1] for line in lines if line.startswith("mtllib ")]
        name, = [line.split()[1] for line in lines if line.startswith("usemtl ")]
        mtl = obj.rsplit("/", 1)[0] + "/" + lib
        fields = dict(line.split(maxsplit=1) for line in files[mtl].decode().splitlines() if line)
        require(fields["newmtl"] == name and fields["Kd"] == "1 1 1", "Material mismatch")
        require(fields["Ka"] == ("1 1 1" if blade else "0 0 0"), "Ambient color mismatch")
        slot = fields["map_Kd"]
        require(slot == f"#{PASSES.index(part)}", "Wrong texture slot")
        png = location(child["textures"][slot[1:]], True)
        with Image.open(BytesIO(files[png])) as image:
            require(image.format == "PNG" and image.size in ((512, 512), (1024, 1024)), "Invalid texture")
            alpha = image.convert("RGBA").getchannel("A")
            pixels = alpha.histogram()
            partial = sum(pixels[1:255])
            require(partial > 0 if blade else alpha.getextrema() == (255, 255), "Alpha mismatch")
        stats = mesh_stats(parse_obj(files[obj]), sources[part], warnings, part)
        stats.update({"render_type": render, "baked_light": 15 if blade else 0,
                      "texture": png, "dimensions": alpha.size, "alpha_range": alpha.getextrema(),
                      "translucent_texels": partial})
        passes[part] = stats
    triangles = sum(p["triangles"] for p in passes.values())
    if not 2500 <= triangles <= 6000:
        warnings.append("Outside suggested 2,500 to 6,000 triangle range")
    return {"minecraft": "1.21.1", "target_neoforge": "21.1.268", "pack_format": 34,
            "item_model": ITEM, "triangles": triangles, "expected_baked_quads": triangles,
            "passes": passes, "errors": [], "warnings": warnings,
            "verified": ["ZIP CRC and expanded file equality", "JSON > OBJ > MTL > PNG resolution",
                         "Vertex, normal, winding-index and UV round trip", "PNG size and alpha"],
            "limitations": ["Static resource checks only. No game launch or model baking.",
                            "Item registration, shaders, transparency sorting and frame rate untested."]}


def archive(files):
    buf = BytesIO()
    with ZipFile(buf, "w") as z:
        for path, data in sorted(files.items()):
            z.writestr(ZipInfo(path), data, compress_type=ZIP_DEFLATED, compresslevel=9)
    return buf.getvalue()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--verify-only", action="store_true", help="Read existing outputs without writing")
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    sources = inputs(root)
    expected = build(root, sources)
    directory = root / EDITION
    bundle = root / f"{NAME}_{EDITION}.zip"
    if not args.verify_only:
        verify(expected, sources)
        for name, raw in expected.items():
            dest = directory / name
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes(raw)
        bundle.write_bytes(archive(expected))
    with ZipFile(bundle) as z:
        require(z.testzip() is None, "ZIP CRC failure")
        require(sorted(z.namelist()) == sorted(expected), "Unexpected ZIP entries")
        actual = {name: z.read(name) for name in z.namelist()}
    for name, raw in actual.items():
        require(raw == (directory / name).read_bytes() == expected[name], f"Stale asset {name}")
    report = verify(actual, sources)
    report["zip_sha256"] = sha256(bundle.read_bytes()).hexdigest()
    report["files_sha256"] = {name: sha256(data).hexdigest() for name, data in actual.items()}
    if not args.verify_only:
        (root / "checks").mkdir(exist_ok=True)
        (root / "checks" / f"{EDITION}.json").write_bytes(pretty(report))
    print(f"{bundle.name} / {report['triangles']} triangles / {len(actual)} files")
    print(f"0 structural errors, {len(report['warnings'])} warnings")
    for text in report["warnings"]:
        print(text)


if __name__ == "__main__":
    main()

