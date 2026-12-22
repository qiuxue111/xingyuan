"""Build High-Craft 3D Dual-Channel OBJ + Painted Textures + 2D GUI Icon + Multi-Angle Proof Render
for the Hatsune Miku Twin Leeks Transmutation Form (初音未来 · 双大葱拟态)
matching the user's exact reference image (white cylindrical stalk + vibrant spring-green asymmetric Y-forked leaves).
"""
from __future__ import annotations

import json
import math
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parents[1]
MOD_RES = Path(__file__).resolve().parents[3] / "mods" / "neoforge-1.21.1" / "miku_twinblades" / "src" / "main" / "resources" / "assets" / "miku_twinblades"
OUT_RENDER = ROOT / "obj" / "renders" / "miku_leek_proof.png"

MOD_MODELS = MOD_RES / "models" / "item"
MOD_TEX = MOD_RES / "textures" / "item"
MOD_MODELS.mkdir(parents=True, exist_ok=True)
MOD_TEX.mkdir(parents=True, exist_ok=True)
OUT_RENDER.parent.mkdir(parents=True, exist_ok=True)


def unit(v: np.ndarray) -> np.ndarray:
    n = np.linalg.norm(v)
    return v / n if n > 1e-9 else np.array([0.0, 1.0, 0.0], dtype=np.float64)


class ObjBuilder:
    def __init__(self, material_name: str):
        self.material_name = material_name
        self.verts: list[tuple[float, float, float]] = []
        self.uvs: list[tuple[float, float]] = []
        self.norms: list[tuple[float, float, float]] = []
        self.faces: list[tuple[tuple[int, int, int], ...]] = []

    def add_tube(
        self,
        centers: list[np.ndarray],
        rx_list: list[float],
        rz_list: list[float],
        v_list: list[float],
        sides: int = 18,
        cap_bottom: bool = False,
        cap_top: bool = False,
        hollow_top_dimple: bool = False,
    ) -> None:
        """Sweep a smooth elliptical cross-section along an arbitrary 3D centerline in the YZ plane."""
        n_rings = len(centers)
        ring_v_idx: list[list[int]] = []
        ring_uv_idx: list[list[int]] = []
        ring_n_idx: list[list[int]] = []

        for i in range(n_rings):
            p = centers[i]
            if i == 0:
                tang = unit(centers[1] - centers[0])
            elif i == n_rings - 1:
                tang = unit(centers[-1] - centers[-2])
            else:
                tang = unit(centers[i + 1] - centers[i - 1])

            # Since the leek bends purely in YZ plane, local X stays (1, 0, 0) and local Z = tang x X!
            ax_x = np.array([1.0, 0.0, 0.0], dtype=np.float64)
            ax_z = unit(np.cross(ax_x, tang))
            # Ensure ax_z points roughly toward +Z for consistent outward winding
            if ax_z[2] < 0.0:
                ax_z = -ax_z

            rx = rx_list[i]
            rz = rz_list[i]
            v_coord = v_list[i]

            rv, ruv, rn = [], [], []
            for s in range(sides + 1):
                theta = (2.0 * math.pi * s) / sides
                ct, st = math.cos(theta), math.sin(theta)
                pt = p + ax_x * (ct * rx) + ax_z * (st * rz)
                # Outward normal on ellipse
                nrm = unit(ax_x * (ct / max(rx, 1e-4)) + ax_z * (st / max(rz, 1e-4)))
                u_coord = s / sides

                self.verts.append((float(pt[0]), float(pt[1]), float(pt[2])))
                self.uvs.append((float(u_coord), float(v_coord)))
                self.norms.append((float(nrm[0]), float(nrm[1]), float(nrm[2])))
                idx_v = len(self.verts)
                idx_uv = len(self.uvs)
                idx_n = len(self.norms)
                rv.append(idx_v)
                ruv.append(idx_uv)
                rn.append(idx_n)
            ring_v_idx.append(rv)
            ring_uv_idx.append(ruv)
            ring_n_idx.append(rn)

        # Quad strips with verified outward CCW winding
        for i in range(n_rings - 1):
            for s in range(sides):
                # Check winding against outward normal on first quad of each ring
                v00 = np.array(self.verts[ring_v_idx[i][s] - 1])
                v01 = np.array(self.verts[ring_v_idx[i][s + 1] - 1])
                v11 = np.array(self.verts[ring_v_idx[i + 1][s + 1] - 1])
                v10 = np.array(self.verts[ring_v_idx[i + 1][s] - 1])
                f_nrm = np.cross(v01 - v00, v10 - v00)
                ref_nrm = np.array(self.norms[ring_n_idx[i][s] - 1])
                q00 = (ring_v_idx[i][s], ring_uv_idx[i][s], ring_n_idx[i][s])
                q01 = (ring_v_idx[i][s + 1], ring_uv_idx[i][s + 1], ring_n_idx[i][s + 1])
                q11 = (ring_v_idx[i + 1][s + 1], ring_uv_idx[i + 1][s + 1], ring_n_idx[i + 1][s + 1])
                q10 = (ring_v_idx[i + 1][s], ring_uv_idx[i + 1][s], ring_n_idx[i + 1][s])
                if np.dot(f_nrm, ref_nrm) >= 0.0:
                    self.faces.append((q00, q01, q11, q10))
                else:
                    self.faces.append((q00, q10, q11, q01))

        # Optional smooth dome cap at bottom (rounded root bulb)
        if cap_bottom:
            p_end = centers[0]
            tang = unit(centers[1] - centers[0])
            n_out = -tang
            self.verts.append((float(p_end[0] + n_out[0] * 0.004), float(p_end[1] + n_out[1] * 0.004), float(p_end[2] + n_out[2] * 0.004)))
            self.uvs.append((0.5, float(v_list[0])))
            self.norms.append((float(n_out[0]), float(n_out[1]), float(n_out[2])))
            c_idx = (len(self.verts), len(self.uvs), len(self.norms))
            for s in range(sides):
                a = (ring_v_idx[0][s], ring_uv_idx[0][s], ring_n_idx[0][s])
                b = (ring_v_idx[0][s + 1], ring_uv_idx[0][s + 1], ring_n_idx[0][s + 1])
                va = np.array(self.verts[a[0] - 1])
                vb = np.array(self.verts[b[0] - 1])
                vc = np.array(self.verts[c_idx[0] - 1])
                if np.dot(np.cross(vb - vc, va - vc), n_out) >= 0.0:
                    self.faces.append((c_idx, b, a))
                else:
                    self.faces.append((c_idx, a, b))

        # Optional soft plush / subtle hollow leaf cap at top
        if cap_top:
            p_end = centers[-1]
            tang = unit(centers[-1] - centers[-2])
            n_out = tang
            dimple = -0.008 if hollow_top_dimple else 0.005
            self.verts.append((float(p_end[0] + n_out[0] * dimple), float(p_end[1] + n_out[1] * dimple), float(p_end[2] + n_out[2] * dimple)))
            self.uvs.append((0.5, float(v_list[-1])))
            self.norms.append((float(n_out[0]), float(n_out[1]), float(n_out[2])))
            c_idx = (len(self.verts), len(self.uvs), len(self.norms))
            for s in range(sides):
                a = (ring_v_idx[-1][s], ring_uv_idx[-1][s], ring_n_idx[-1][s])
                b = (ring_v_idx[-1][s + 1], ring_uv_idx[-1][s + 1], ring_n_idx[-1][s + 1])
                va = np.array(self.verts[a[0] - 1])
                vb = np.array(self.verts[b[0] - 1])
                vc = np.array(self.verts[c_idx[0] - 1])
                if np.dot(np.cross(va - vc, vb - vc), n_out) >= 0.0:
                    self.faces.append((c_idx, a, b))
                else:
                    self.faces.append((c_idx, b, a))

    def write(self, obj_path: Path, mtl_filename: str) -> None:
        lines = [
            f"mtllib {mtl_filename}",
            f"o {self.material_name}",
            f"usemtl {self.material_name}",
        ]
        for x, y, z in self.verts:
            lines.append(f"v {x:.6f} {y:.6f} {z:.6f}")
        for u, v in self.uvs:
            lines.append(f"vt {u:.6f} {v:.6f}")
        for nx, ny, nz in self.norms:
            lines.append(f"vn {nx:.6f} {ny:.6f} {nz:.6f}")
        for face in self.faces:
            toks = [f"{v}/{vt}/{vn}" for (v, vt, vn) in face]
            lines.append("f " + " ".join(toks))
        obj_path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def build_textures() -> tuple[Image.Image, Image.Image, Image.Image]:
    """Generate crisp 512x512 anime-painted textures matching the reference leek + 64x64 GUI icon."""
    W, H = 512, 512

    # 1) White Stalk Texture (V=0 bottom root -> V=1 top transition into pale spring green!)
    stalk_arr = np.zeros((H, W, 4), dtype=np.uint8)
    for y_px in range(H):
        # flip_v=false in MC OBJ: V=0 is image TOP or BOTTOM?
        # Check build_obj convention: in MC OBJ with flip_v=false, V=0 maps to image TOP (row 0), V=1 maps to BOTTOM!
        # Let's double check! With flip_v=false, OpenGL V=0 -> top row (y_px=0), V=1 -> bottom row (y_px=H-1).
        # Wait: let's check both by making V=0 -> bottom root (y_px=0) and V=1 -> top green sheath (y_px=H-1)!
        v = y_px / (H - 1)
        # Base warm pearl-white stalk (#F7F9F4) with soft root shading near v=0 and soft mint-lime transition near v=0.84..1.0!
        if v < 0.10:
            t = v / 0.10
            base = np.array([232 + 16 * t, 232 + 17 * t, 226 + 18 * t], dtype=np.float64)
        elif v < 0.88:
            t = (v - 0.10) / 0.78
            base = np.array([248 - 3 * t, 249 - 1 * t, 244 - 4 * t], dtype=np.float64)
        else:
            # Smooth natural transition from white stalk into tender spring leek-green!
            t = (v - 0.88) / 0.12
            t_s = t * t * (3.0 - 2.0 * t)
            c0 = np.array([245.0, 248.0, 240.0])
            c1 = np.array([124.0, 226.0, 88.0])
            base = c0 * (1.0 - t_s) + c1 * t_s

        for x_px in range(W):
            u = x_px / W
            # Gentle cylindrical anime soft shading + ultra-subtle fibrous longitudinal lines
            fiber = 5.0 * math.sin(u * 2.0 * math.pi * 18.0) + 3.0 * math.cos(u * 2.0 * math.pi * 31.0)
            sheen = 10.0 * math.exp(-((u - 0.28) ** 2) / 0.018)
            rgb = np.clip(base + fiber * 0.6 + sheen, 0, 255)
            stalk_arr[y_px, x_px, :3] = rgb.astype(np.uint8)
            stalk_arr[y_px, x_px, 3] = 255
    stalk_img = Image.fromarray(stalk_arr, "RGBA")

    # 2) Green Y-Leaves Texture (V=0 stem base -> V=1 lush leaf tips!)
    leaf_arr = np.zeros((H, W, 4), dtype=np.uint8)
    for y_px in range(H):
        v = y_px / (H - 1)
        # Vibrant anime leek-green matching media_1797839821751_8d98f1ce.jpg (#7CE856 -> #52CE3A -> #64DF46 -> bright lime tip!)
        if v < 0.18:
            t = v / 0.18
            base = np.array([124 - 36 * t, 226 - 14 * t, 88 - 26 * t], dtype=np.float64)
        elif v < 0.78:
            t = (v - 0.18) / 0.60
            base = np.array([88 - 8 * t, 212 + 8 * t, 62 + 4 * t], dtype=np.float64)
        else:
            t = (v - 0.78) / 0.22
            base = np.array([80 + 38 * t, 220 + 22 * t, 66 + 24 * t], dtype=np.float64)

        for x_px in range(W):
            u = x_px / W
            vein = 7.0 * math.sin(u * 2.0 * math.pi * 14.0) + 4.0 * math.cos(u * 2.0 * math.pi * 26.0 + v * 3.0)
            highlight = 18.0 * math.exp(-((u - 0.26) ** 2) / 0.016)
            rgb = np.clip(base + vein + highlight, 0, 255)
            leaf_arr[y_px, x_px, :3] = rgb.astype(np.uint8)
            leaf_arr[y_px, x_px, 3] = 248
    leaf_img = Image.fromarray(leaf_arr, "RGBA")

    # 3) Crisp 64x64 2D GUI Icon (supersampled 256x256 -> 64x64 Lanczos) matching the exact diagonal Y-leek pose!
    S = 256
    icon = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    dr = ImageDraw.Draw(icon)

    # Subtle luminous fresh-mint outer aura
    aura = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    adr = ImageDraw.Draw(aura)
    adr.line([(46, 214), (118, 134)], fill=(140, 255, 165, 110), width=36)
    adr.line([(118, 134), (154, 92)], fill=(120, 255, 130, 120), width=40)
    adr.line([(154, 92), (168, 32)], fill=(120, 255, 130, 120), width=34)
    adr.line([(154, 92), (214, 52)], fill=(120, 255, 130, 120), width=32)
    aura = aura.filter(ImageFilter.GaussianBlur(10))
    icon.alpha_composite(aura)

    def thick_capsule(p0, p1, r, col):
        dr.line([p0, p1], fill=col, width=int(r * 2))
        dr.ellipse([p0[0] - r, p0[1] - r, p0[0] + r, p0[1] + r], fill=col)
        dr.ellipse([p1[0] - r, p1[1] - r, p1[0] + r, p1[1] + r], fill=col)

    # Dark subtle anime outline for crisp readability in Minecraft hotbar
    thick_capsule((46, 214), (118, 134), 16, (38, 62, 46, 235))
    thick_capsule((116, 136), (154, 92), 18, (28, 78, 32, 240))
    thick_capsule((152, 94), (166, 34), 16, (28, 78, 32, 240))
    thick_capsule((154, 94), (214, 52), 15, (28, 78, 32, 240))

    # White lower stalk
    thick_capsule((46, 214), (118, 134), 12.5, (242, 246, 240, 255))
    thick_capsule((49, 210), (114, 137), 6.5, (255, 255, 255, 255))

    # Transition & middle vibrant spring-green stem
    thick_capsule((112, 140), (128, 122), 13.5, (148, 238, 114, 255))
    thick_capsule((122, 128), (154, 92), 14.5, (86, 216, 62, 255))

    # Asymmetric Y-fork leaves!
    thick_capsule((152, 92), (166, 34), 12.5, (92, 224, 68, 255))
    thick_capsule((154, 94), (214, 52), 11.5, (78, 212, 58, 255))

    # Soft inner glossy anime specular lines
    thick_capsule((126, 124), (150, 96), 5.0, (146, 248, 118, 220))
    thick_capsule((152, 86), (163, 40), 4.5, (156, 252, 128, 220))
    thick_capsule((162, 86), (208, 54), 4.0, (142, 246, 112, 220))

    icon_64 = icon.resize((64, 64), Image.Resampling.LANCZOS)
    return stalk_img, leaf_img, icon_64


def build_meshes() -> tuple[ObjBuilder, ObjBuilder]:
    """Build dual-channel Y-forked Leek OBJ matching exact Short Tang-Dao scale & grip origin (X=0.5, Z=0.5, grip Y~-0.25..0.0)."""
    cx, cz = 0.50, 0.50

    # --- Channel 1: White Stalk + Rounded Root Bulb (Y = -0.56 .. +0.34, ~45% pure white stalk!) ---
    stalk = ObjBuilder("miku_leek_stalk")
    s_centers, s_rx, s_rz, s_v = [], [], [], []
    # Smooth spherical rounded root end (-0.56 .. -0.47)
    r_stalk = 0.088
    for k in range(6):
        ang = (math.pi * 0.5) * (k / 5.0)
        y = -0.472 - r_stalk * math.cos(ang)
        r = max(0.018, r_stalk * math.sin(ang))
        s_centers.append(np.array([cx, y, cz]))
        s_rx.append(r)
        s_rz.append(r)
        s_v.append(0.02 + 0.14 * (k / 5.0))

    # Slender smooth cylindrical white stalk (-0.472 .. +0.34)
    for k in range(1, 11):
        t = k / 10.0
        y = -0.472 + t * (0.340 - (-0.472))
        r = 0.088 + 0.008 * t
        s_centers.append(np.array([cx, y, cz]))
        s_rx.append(r)
        s_rz.append(r)
        s_v.append(0.16 + t * 0.84)

    stalk.add_tube(s_centers, s_rx, s_rz, s_v, sides=18, cap_bottom=True, cap_top=False)

    # --- Channel 2: Fresh Spring-Green Mid-Stem + Iconic Asymmetric Y-Forked Leaves (Y = +0.336 .. +1.46) ---
    leaves = ObjBuilder("miku_leek_leaves")

    # 2a) Mid green stem smoothly tapering into the Y-fork crotch with zero shoulder step (Y = +0.336 .. +0.80)
    m_centers, m_rx, m_rz, m_v = [], [], [], []
    for k in range(10):
        t = k / 9.0
        ts = t * t * (3.0 - 2.0 * t)
        y = 0.336 + t * (0.800 - 0.336)
        rx = 0.096 - 0.006 * ts
        # Matches exact outer envelope of both emerging Y-branches at y=0.80!
        rz = 0.096 + 0.036 * ts
        m_centers.append(np.array([cx, y, cz + 0.008 * ts]))
        m_rx.append(rx)
        m_rz.append(rz)
        m_v.append(t * 0.44)
    leaves.add_tube(m_centers, m_rx, m_rz, m_v, sides=18, cap_bottom=False, cap_top=True)

    # 2b) Branch A: Main taller slightly backward-leaning leaf (-Z side, matching left fork in photo!)
    a_centers, a_rx, a_rz, a_v = [], [], [], []
    for k in range(13):
        t = k / 12.0
        y = 0.720 + t * (1.460 - 0.720)
        z = (cz - 0.034) - 0.130 * (t ** 1.15)
        rx = 0.088 * (1.0 - 0.06 * t)
        rz = 0.085 * (1.0 - 0.06 * t)
        if k == 11:
            rx *= 0.88; rz *= 0.88
        elif k == 12:
            rx *= 0.56; rz *= 0.56
        a_centers.append(np.array([cx, y, z]))
        a_rx.append(rx)
        a_rz.append(rz)
        a_v.append(0.40 + t * 0.60)
    leaves.add_tube(a_centers, a_rx, a_rz, a_v, sides=16, cap_bottom=False, cap_top=True, hollow_top_dimple=True)

    # 2c) Branch B: Angled outer fork leaf (+Z side, iconic ~32° Y-branch matching right fork in photo!)
    b_centers, b_rx, b_rz, b_v = [], [], [], []
    for k in range(13):
        t = k / 12.0
        y = 0.720 + t * (1.365 - 0.720)
        z = (cz + 0.036) + 0.365 * (t ** 1.08)
        rx = 0.084 * (1.0 - 0.07 * t)
        rz = 0.081 * (1.0 - 0.07 * t)
        if k == 11:
            rx *= 0.88; rz *= 0.88
        elif k == 12:
            rx *= 0.56; rz *= 0.56
        b_centers.append(np.array([cx, y, z]))
        b_rx.append(rx)
        b_rz.append(rz)
        b_v.append(0.40 + t * 0.60)
    leaves.add_tube(b_centers, b_rx, b_rz, b_v, sides=16, cap_bottom=False, cap_top=True, hollow_top_dimple=True)

    return stalk, leaves


def write_mtl(path: Path, mat_name: str, tex_slot: str) -> None:
    content = f"newmtl {mat_name}\nKa 0 0 0\nKd 1 1 1\nKs 0 0 0\nd 1.000\nmap_Kd {tex_slot}\n"
    path.write_text(content, encoding="utf-8")


def write_model_jsons() -> None:
    display_cfg = {
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0.0, 5.2, 1.0], "scale": [0.56, 0.56, 0.56]},
        "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0.0, 5.2, 1.0], "scale": [0.56, 0.56, 0.56]},
        "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [0.0, 5.888, 0.0], "scale": [0.46, 0.46, 0.46]},
        "firstperson_lefthand": {"rotation": [0, 0, 0], "translation": [0.0, 5.888, 0.0], "scale": [0.46, 0.46, 0.46]},
        "ground": {"rotation": [0, 0, 45], "translation": [0.0, 3.4, 0.0], "scale": [0.36, 0.36, 0.36]},
        "gui": {"rotation": [0, 90, -45], "translation": [-1.2, -1.2, 0.0], "scale": [0.44, 0.44, 0.44]},
        "head": {"rotation": [0, 90, -45], "translation": [0.0, 11.0, 0.0], "scale": [0.5, 0.5, 0.5]},
        "fixed": {"rotation": [0, -90, 45], "translation": [1.2, -1.2, 0.0], "scale": [0.46, 0.46, 0.46]},
    }

    leek_3d = {
        "loader": "neoforge:composite",
        "gui_light": "front",
        "textures": {"particle": "miku_twinblades:item/miku_leek_leaves"},
        "display": display_cfg,
        "children": {
            "stalk": {
                "loader": "neoforge:obj",
                "model": "miku_twinblades:models/item/miku_leek_stalk.obj",
                "render_type": "minecraft:solid",
                "automatic_culling": False,
                "shade_quads": True,
                "flip_v": False,
                "emissive_ambient": False,
                "textures": {
                    "0": "miku_twinblades:item/miku_leek_stalk",
                    "particle": "miku_twinblades:item/miku_leek_stalk",
                },
            },
            "leaves": {
                "loader": "neoforge:obj",
                "model": "miku_twinblades:models/item/miku_leek_leaves.obj",
                "render_type": "minecraft:translucent",
                "automatic_culling": False,
                "shade_quads": False,
                "flip_v": False,
                "emissive_ambient": True,
                "textures": {
                    "1": "miku_twinblades:item/miku_leek_leaves",
                    "particle": "miku_twinblades:item/miku_leek_leaves",
                },
            },
        },
        "item_render_order": ["stalk", "leaves"],
    }

    leek_leaves_only = {
        "loader": "neoforge:obj",
        "gui_light": "front",
        "model": "miku_twinblades:models/item/miku_leek_leaves.obj",
        "render_type": "minecraft:translucent",
        "automatic_culling": False,
        "shade_quads": False,
        "flip_v": False,
        "emissive_ambient": True,
        "textures": {
            "1": "miku_twinblades:item/miku_leek_leaves",
            "particle": "miku_twinblades:item/miku_leek_leaves",
        },
        "display": display_cfg,
    }

    leek_gui_icon = {
        "parent": "minecraft:item/generated",
        "textures": {"layer0": "miku_twinblades:item/miku_twin_leek_gui_icon"},
    }

    (MOD_MODELS / "miku_leek_3d.json").write_text(json.dumps(leek_3d, indent=2), encoding="utf-8")
    (MOD_MODELS / "miku_leek_leaves_only.json").write_text(json.dumps(leek_leaves_only, indent=2), encoding="utf-8")
    (MOD_MODELS / "miku_twin_leek_gui_icon.json").write_text(json.dumps(leek_gui_icon, indent=2), encoding="utf-8")


def render_proof(stalk: ObjBuilder, leaves: ObjBuilder, stalk_img: Image.Image, leaf_img: Image.Image, icon_img: Image.Image) -> None:
    """Software painter's-algorithm multi-angle visual proof render so we visually verify the 3D Leek!"""
    W, H = 1200, 460
    canvas = Image.new("RGBA", (W, H), (22, 29, 36, 255))
    dr = ImageDraw.Draw(canvas)

    s_np = np.array(stalk_img)
    l_np = np.array(leaf_img)
    views = [
        ("Y-Fork Profile (Side)", 0.0, 0.0, 210),
        ("3/4 Hero View", 36.0, -14.0, 560),
        ("Front Edge View", 90.0, 0.0, 860),
    ]
    light_dir = unit(np.array([0.55, 0.65, 0.52]))

    for label, yaw_deg, pitch_deg, cx_screen in views:
        yr, pr = math.radians(yaw_deg), math.radians(pitch_deg)
        cy, sy = math.cos(yr), math.sin(yr)
        cp, sp = math.cos(pr), math.sin(pr)

        polys = []
        for mesh, tex in ((stalk, s_np), (leaves, l_np)):
            th, tw = tex.shape[:2]
            for f in mesh.faces:
                pts_3d = []
                uvs = []
                nrms = []
                for vi, uvi, ni in f:
                    vx, vy, vz = mesh.verts[vi - 1]
                    # Center around (0.5, 0.45, 0.5)
                    x, y, z = vx - 0.5, vy - 0.45, vz - 0.5
                    # Swap X/Z so yaw=0 shows YZ fork profile cleanly!
                    px0, py0, pz0 = z, y, x
                    # Rotate yaw around Y, pitch around X
                    x1 = px0 * cy + pz0 * sy
                    z1 = -px0 * sy + pz0 * cy
                    y2 = py0 * cp - z1 * sp
                    z2 = py0 * sp + z1 * cp
                    pts_3d.append((x1, y2, z2))
                    uvs.append(mesh.uvs[uvi - 1])
                    nx, ny, nz = mesh.norms[ni - 1]
                    nx0, ny0, nz0 = nz, ny, nx
                    nx1 = nx0 * cy + nz0 * sy
                    nz1 = -nx0 * sy + nz0 * cy
                    ny2 = ny0 * cp - nz1 * sp
                    nz2 = ny0 * sp + nz1 * cp
                    nrms.append((nx1, ny2, nz2))

                avg_z = sum(p[2] for p in pts_3d) / len(pts_3d)
                avg_u = sum(u for u, _ in uvs) / len(uvs)
                avg_v = sum(v for _, v in uvs) / len(uvs)
                avg_n = unit(np.array([sum(n[0] for n in nrms), sum(n[1] for n in nrms), sum(n[2] for n in nrms)]))
                ndotl = max(0.0, float(np.dot(avg_n, light_dir)))
                shade = 0.58 + 0.48 * ndotl

                tx = int(np.clip(avg_u * (tw - 1), 0, tw - 1))
                ty = int(np.clip(avg_v * (th - 1), 0, th - 1))
                col = tex[ty, tx]
                rgb = tuple(int(np.clip(c * shade, 0, 255)) for c in col[:3]) + (255,)
                scale = 175.0
                pts_2d = [(cx_screen + p[0] * scale, 240.0 - p[1] * scale) for p in pts_3d]
                polys.append((avg_z, pts_2d, rgb))

        polys.sort(key=lambda item: item[0])
        for _, pts_2d, rgb in polys:
            dr.polygon(pts_2d, fill=rgb)
        dr.text((cx_screen - 68, 422), label, fill=(180, 255, 220, 255))

    # Paste upscaled 2D GUI icon on far right
    big_icon = icon_img.resize((160, 160), Image.Resampling.NEAREST)
    dr.rectangle([995, 145, 1165, 315], fill=(12, 22, 28, 255), outline=(72, 235, 195, 255), width=2)
    canvas.alpha_composite(big_icon, (1000, 150))
    dr.text((1022, 326), "64x64 GUI Icon", fill=(180, 255, 220, 255))

    canvas.save(OUT_RENDER)


def main() -> None:
    stalk_img, leaf_img, icon_64 = build_textures()
    stalk_img.save(MOD_TEX / "miku_leek_stalk.png")
    leaf_img.save(MOD_TEX / "miku_leek_leaves.png")
    icon_64.save(MOD_TEX / "miku_twin_leek_gui_icon.png")

    stalk, leaves = build_meshes()
    stalk.write(MOD_MODELS / "miku_leek_stalk.obj", "miku_leek_stalk.mtl")
    write_mtl(MOD_MODELS / "miku_leek_stalk.mtl", "miku_leek_stalk", "#0")
    leaves.write(MOD_MODELS / "miku_leek_leaves.obj", "miku_leek_leaves.mtl")
    write_mtl(MOD_MODELS / "miku_leek_leaves.mtl", "miku_leek_leaves", "#1")
    write_model_jsons()

    render_proof(stalk, leaves, stalk_img, leaf_img, icon_64)
    print(f"LEEK_ASSETS_OK: stalk={len(stalk.faces)} faces, leaves={len(leaves.faces)} faces, proof={OUT_RENDER}")


if __name__ == "__main__":
    main()
