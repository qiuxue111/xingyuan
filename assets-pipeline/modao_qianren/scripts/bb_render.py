"""Render multi-angle offscreen views of any .bbmodel in Blockbench 5.2.4 MCP without disturbing user tabs."""
from __future__ import annotations

import json
import sys
import time
import uuid
from pathlib import Path

from PIL import Image, ImageDraw

import os
sys.path.insert(0, os.environ.get("MC_MODELING_SKILL_SCRIPTS", ""))
from bb_client import Client, structured
from bb_capture import image_data


def ev(c: Client, code: str):
    return structured(c.tool("risky_eval", {"code": "(()=>{" + code + "})()"}))


def render_model(bbmodel_path: Path, out_dir: Path, is_java_block: bool = True,
                 include_master: bool = False):
    bbmodel_path = bbmodel_path.resolve()
    out_dir.mkdir(parents=True, exist_ok=True)
    # Center of our sword in Blockbench scene coords:
    # In java_block, Blockbench maps JSON [8, 0, 8] to scene [0, 0, 0] (i.e. offset by -8 in X and Z)!
    # In free format, mesh vertices are centered directly at X=0, Z=0, Y in [-14..30.8] -> mid Y ~ 8.4!
    cx, cy, cz = 0.0, 14.0, 0.0

    views = {
        "left":          ([cx - 75, cy, cz],        [cx, cy, cz],        0.35),
        "right":         ([cx + 75, cy, cz],        [cx, cy, cz],        0.35),
        "spine":         ([cx, cy, cz - 75],        [cx, cy, cz],        0.35),
        "edge":          ([cx, cy, cz + 75],        [cx, cy, cz],        0.35),
        "oblique":       ([cx + 52, cy + 8, cz + 42],[cx, cy, cz],       0.35),
        "guard_closeup": ([cx + 32, 0.2, cz + 10],  [cx, 0.2, cz],       2.30),
        "tip_closeup":   ([cx + 32, 39.8, cz + 8],  [cx, 39.8, cz],      2.60),
    }
    if include_master:
        views["master_kit"] = ([cx + 72, cy, cz + 18], [cx, cy, cz], 0.41)

    with Client() as c:
        before = ev(c, "return {uuids: ModelProject.all.map(p=>p.uuid), active: Project ? Project.uuid : null}")
        ev(c, f"const p={json.dumps(str(bbmodel_path))};"
              "Blockbench.read([p],{readtype:'text'},files=>{"
              "if(files[0]&&files[0].path===p)Codecs.project.load(JSON.parse(files[0].content),{path:p});});"
              "return {requested:p};")
        opened_uuid = None
        for _ in range(25):
            time.sleep(0.25)
            st = ev(c, "return {active: Project ? Project.uuid : null, path: Project ? Project.save_path : null, "
                       "cubes: Cube.all.length, meshes: Mesh.all.length, tex: Texture.all.map(t=>[t.name,t.width,t.height,t.error])}")
            if st["path"] and Path(st["path"]).resolve() == bbmodel_path:
                opened_uuid = st["active"]
                print("Loaded in Blockbench:", st)
                break
        if not opened_uuid:
            raise RuntimeError(f"Failed to open {bbmodel_path} in Blockbench")

        vid = "modao_" + uuid.uuid4().hex[:8]
        c.tool("create_offscreen_view", {"id": vid, "width": 840, "height": 840, "antialias": not is_java_block, "copy_view": "none"})
        states = {}
        try:
            for vname, (pos, tgt, zoom) in views.items():
                res = c.tool("set_camera_angle", {
                    "view": vid,
                    "position": pos,
                    "target": tgt,
                    "projection": "orthographic",
                    "zoom": zoom,
                    "format": "png",
                })
                (out_dir / f"{vname}.png").write_bytes(image_data(res))
                states[vname] = structured(res).get("view", {})
        finally:
            try:
                c.tool("delete_offscreen_view", {"view": vid})
            except Exception as exc:
                print("Cleanup note:", exc)
            # Close the temporary tab we opened if it wasn't open before
            if opened_uuid not in before["uuids"]:
                ev(c, f"const t=ModelProject.all.find(p=>p.uuid==={json.dumps(opened_uuid)});"
                      "if(t){t.saved=true;t.close();}return {closed:true};")

        (out_dir / "cameras.json").write_text(json.dumps(states, indent=2), encoding="utf-8")

    # Build a crisp 2x4 or 2x3 contact sheet for fast visual review
    names = list(views.keys())
    cols = 4
    rows = (len(names) + cols - 1) // cols
    cell = 520
    sheet = Image.new("RGBA", (cols * cell, rows * cell), (32, 36, 44, 255))
    dr = ImageDraw.Draw(sheet)
    for idx, vname in enumerate(names):
        im = Image.open(out_dir / f"{vname}.png").convert("RGBA").resize((cell, cell), Image.Resampling.LANCZOS)
        bg = Image.new("RGBA", (cell, cell), (38, 43, 54, 255))
        comp = Image.alpha_composite(bg, im)
        r, col = divmod(idx, cols)
        sheet.paste(comp, (col * cell, r * cell))
        dr.rectangle([col * cell + 6, r * cell + 6, col * cell + 170, r * cell + 30], fill=(16, 18, 24, 210))
        dr.text((col * cell + 14, r * cell + 12), vname, fill=(235, 225, 255, 255))
    sheet.save(out_dir / "contact_sheet.png")
    print("Saved contact sheet:", out_dir / "contact_sheet.png")


if __name__ == "__main__":
    model = Path(sys.argv[1])
    out = Path(sys.argv[2])
    is_jb = "--mesh" not in sys.argv
    inc_m = "--master" in sys.argv
    render_model(model, out, is_java_block=is_jb, include_master=inc_m)
