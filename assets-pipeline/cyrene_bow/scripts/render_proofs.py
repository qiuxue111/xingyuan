"""Supersampled 3D orthographic & 3/4 proof renderer + 128x128 GUI icon generator
directly reading exported NeoForge OBJ meshes and 1024x1024 RGBA crystal textures.
"""
from __future__ import annotations

from functools import lru_cache
import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[1]
OBJ_DIR = ROOT / "obj" / "models"
TEX_DIR = ROOT / "obj" / "textures"
OUT_DIR = ROOT / "renders"
OUT_DIR.mkdir(parents=True, exist_ok=True)


@lru_cache(None)
def load_tex(fname: str) -> np.ndarray:
    return np.asarray(Image.open(TEX_DIR / fname).convert("RGBA"), dtype=np.float32)


@lru_cache(None)
def load_obj(fname: str) -> tuple[np.ndarray, np.ndarray]:
    verts, uvs, tris = [], [], []
    for line in (OBJ_DIR / fname).read_text(encoding="ascii").splitlines():
        if not line or line.startswith("#"):
            continue
        toks = line.split()
        key = toks[0]
        if key == "v":
            verts.append([float(toks[1]), float(toks[2]), float(toks[3])])
        elif key == "vt":
            uvs.append([float(toks[1]), 1.0 - float(toks[2])])
        elif key == "f":
            row = []
            for t in toks[1:4]:
                parts = t.split("/")
                row.append((int(parts[0]) - 1, int(parts[1]) - 1))
            tris.append(row)
    pivot = np.array([0.0, 0.0, 0.0], dtype=np.float32) if "arrow" in fname else np.array([0.5, 0.5, 0.5], dtype=np.float32)
    v_arr = np.asarray(verts, dtype=np.float32) - pivot
    uv_arr = np.asarray(uvs, dtype=np.float32)
    t_arr = np.asarray(tris, dtype=np.int32)
    return v_arr[t_arr[:, :, 0]], uv_arr[t_arr[:, :, 1]]


class Renderer:
    def __init__(self, width: int, height: int, bg_rgba: tuple[int, int, int, int], ss: int = 2):
        self.w = width
        self.h = height
        self.ss = ss
        self.canvas = np.zeros((height * ss, width * ss, 4), dtype=np.float32)
        self.canvas[..., 0] = bg_rgba[0]
        self.canvas[..., 1] = bg_rgba[1]
        self.canvas[..., 2] = bg_rgba[2]
        self.canvas[..., 3] = bg_rgba[3]
        self.depth = np.full((height * ss, width * ss), -1e6, dtype=np.float32)

    def render_mesh(
        self, obj_name: str, tex_name: str,
        cx: float, cy: float, scale: float,
        yaw_deg: float = 0.0, pitch_deg: float = 0.0, roll_deg: float = 0.0,
        emissive: bool = False, double_sided: bool = False,
        clip: tuple[int, int, int, int] | None = None,
        offset_local: tuple[float, float, float] = (0.0, 0.0, 0.0),
    ) -> None:
        pts, uvs = load_obj(obj_name)
        tex = load_tex(tex_name)
        tw, th = tex.shape[1], tex.shape[0]

        p = pts + np.array(offset_local, dtype=np.float32)
        # Map MC bow space (X=thickness, Y=up, Z=back/string) -> screen right=(+Z), screen down=(-Y), depth=(+X)
        # Wait: in grid_view2, outer bow curve (-Z) is LEFT, bowstring (+Z) is RIGHT, +Y is UP!
        # So default Front View (yaw=0): screen_x = +Z, screen_y = -Y, depth_z = +X!
        q = np.stack([p[..., 2], -p[..., 1], p[..., 0]], axis=-1)

        ry, rx, rz = np.radians([yaw_deg, pitch_deg, roll_deg])
        cy_, sy_ = math.cos(ry), math.sin(ry)
        cx_, sx_ = math.cos(rx), math.sin(rx)
        cz_, sz_ = math.cos(rz), math.sin(rz)
        Ry = np.array([[cy_, 0, sy_], [0, 1, 0], [-sy_, 0, cy_]], dtype=np.float32)
        Rx = np.array([[1, 0, 0], [0, cx_, -sx_], [0, sx_, cx_]], dtype=np.float32)
        Rz = np.array([[cz_, -sz_, 0], [sz_, cz_, 0], [0, 0, 1]], dtype=np.float32)
        R = Rz @ Rx @ Ry
        q = q @ R.T

        q = q * (scale * self.ss)
        q[..., 0] += cx * self.ss
        q[..., 1] += cy * self.ss

        H_px, W_px = self.canvas.shape[:2]
        if clip is None:
            bx0, by0, bx1, by1 = 0, 0, W_px, H_px
        else:
            bx0, by0, bx1, by1 = [int(v * self.ss) for v in clip]
            bx0, by0 = max(0, bx0), max(0, by0)
            bx1, by1 = min(W_px, bx1), min(H_px, by1)

        # Sort back-to-front for clean translucent blending on crystal wings
        z_order = np.argsort(q[:, :, 2].mean(axis=1))
        light_dir = np.array([-0.28, -0.45, 0.85], dtype=np.float32)
        light_dir /= np.linalg.norm(light_dir)

        for idx in z_order:
            tri = q[idx]
            st = uvs[idx]
            u = tri[1] - tri[0]
            v = tri[2] - tri[0]
            nrm = np.cross(u, v)
            det = float(nrm[2])
            if abs(det) < 1e-6:
                continue
            if not double_sided and det > 0.0:
                # Note: screen Y points DOWN, so outward front-facing right-handed triangles have det < 0
                continue
            n_len = float(np.linalg.norm(nrm))
            if n_len < 1e-8:
                continue
            n_unit = (-nrm if det < 0 else nrm) / n_len

            x0 = max(bx0, int(math.floor(float(tri[:, 0].min()))))
            x1 = min(bx1, int(math.ceil(float(tri[:, 0].max()))))
            y0 = max(by0, int(math.floor(float(tri[:, 1].min()))))
            y1 = min(by1, int(math.ceil(float(tri[:, 1].max()))))
            if x1 <= x0 or y1 <= y0:
                continue

            yy, xx = np.mgrid[y0:y1, x0:x1]
            dx = xx + 0.5 - tri[0, 0]
            dy = yy + 0.5 - tri[0, 1]
            inv_det = 1.0 / det
            s = (v[1] * dx - v[0] * dy) * inv_det
            t = (u[0] * dy - u[1] * dx) * inv_det
            z = tri[0, 2] + u[2] * s + v[2] * t
            mask = (s >= -1e-5) & (t >= -1e-5) & (s + t <= 1.00001) & (z > self.depth[yy, xx])
            if not np.any(mask):
                continue

            ys = yy[mask]
            xs = xx[mask]
            sm = s[mask]
            tm = t[mask]
            zm = z[mask]

            uv_s = st[0] + (st[1] - st[0]) * sm[:, None] + (st[2] - st[0]) * tm[:, None]
            tx = np.clip((uv_s[:, 0] * (tw - 1)).astype(np.int32), 0, tw - 1)
            ty = np.clip((uv_s[:, 1] * (th - 1)).astype(np.int32), 0, th - 1)
            rgba = tex[ty, tx]

            ndotl = max(0.0, float(np.dot(n_unit, light_dir)))
            if emissive:
                # Fullbright emissive with subtle facet sparkle modulation (matching RENDERTYPE_EYES_SHADER)
                lit = 0.90 + 0.16 * ndotl
            else:
                lit = 0.72 + 0.36 * ndotl

            a = rgba[:, 3:4] / 255.0
            rgb = np.clip(rgba[:, :3] * lit, 0.0, 255.0)
            dst = self.canvas[ys, xs]
            out_a = a + (dst[:, 3:4] / 255.0) * (1.0 - a)
            out_rgb = rgb * a + dst[:, :3] * (1.0 - a)
            self.canvas[ys, xs, :3] = np.clip(out_rgb, 0.0, 255.0)
            self.canvas[ys, xs, 3:4] = np.clip(out_a * 255.0, 0.0, 255.0)
            # Depth write for opaque or strong crystal faces
            strong = (rgba[:, 3] >= 180.0)
            if np.any(strong):
                self.depth[ys[strong], xs[strong]] = zm[strong]

    def to_image(self) -> Image.Image:
        im = Image.fromarray(np.clip(self.canvas, 0, 255).astype(np.uint8), mode="RGBA")
        if self.ss > 1:
            im = im.resize((self.w, self.h), Image.Resampling.LANCZOS)
        return im


def render_bow(r: Renderer, variant: str, cx: float, cy: float, scale: float,
               yaw: float = 0.0, pitch: float = 0.0, roll: float = 0.0,
               clip=None, with_string: bool = True) -> None:
    em = (variant == "skin")
    r.render_mesh("cyrene_bow_body.obj", f"cyrene_bow_{variant}_body.png",
                  cx, cy, scale, yaw_deg=yaw, pitch_deg=pitch, roll_deg=roll, emissive=em, clip=clip)
    r.render_mesh("cyrene_bow_wings.obj", f"cyrene_bow_{variant}_wings.png",
                  cx, cy, scale, yaw_deg=yaw, pitch_deg=pitch, roll_deg=roll, emissive=True, double_sided=True, clip=clip)
    if with_string:
        r.render_mesh("cyrene_bow_string.obj", f"cyrene_bow_{variant}_string.png",
                      cx, cy, scale, yaw_deg=yaw, pitch_deg=pitch, roll_deg=roll, emissive=True, clip=clip)


def render_arrow_upright(r: Renderer, star: bool, cx: float, cy: float, scale: float,
                         yaw: float = 0.0, clip=None) -> None:
    """Render arrow vertically pointing UP (matching the 4-view concept layout!)."""
    obj = "cyrene_arrow_star.obj" if star else "cyrene_arrow_normal.obj"
    tex = "cyrene_arrow_star.png" if star else "cyrene_arrow_normal.png"
    # Arrow model points toward -Z -> in screen coords (+Z right, -Y down), -Z is LEFT.
    # Rotate roll=+90 deg so -Z (left) turns to -Y (UP)!
    r.render_mesh(obj, tex, cx, cy, scale, yaw_deg=yaw, roll_deg=90.0, emissive=star, clip=clip)


def make_proof_plate() -> None:
    W, H = 1920, 1080
    r = Renderer(W, H, (24, 28, 46, 255), ss=2)

    scale = 395.0
    cy = 575.0

    # 01: Normal Form Front + Rose Arrow
    render_bow(r, "normal", 215, cy, scale, yaw=0)
    render_arrow_upright(r, False, 355, cy + 25, scale)

    # 02: Awakened Skin Form Front + Golden Starburst Arrow
    render_bow(r, "skin", 575, cy, scale, yaw=0)
    render_arrow_upright(r, True, 718, cy + 25, scale)

    # 03: Awakened Skin Back (yaw=180)
    render_bow(r, "skin", 960, cy, scale, yaw=180)

    # 04: Awakened Skin 90-deg Edge/Side Profile (yaw=90)
    render_bow(r, "skin", 1210, cy, scale, yaw=90)

    # 05: Awakened Skin 3/4 Hero Beauty Angle (yaw=-34, pitch=8)
    render_bow(r, "skin", 1565, 510, 350.0, yaw=-36, pitch=10, roll=-6)

    # 06: Close-up of Upper Cyan Openwork Wing & Center Prism Grip (bottom right insets)
    render_bow(r, "skin", 1370, 1170, 620.0, yaw=-12, pitch=4, clip=(1320, 745, 1610, 1030))
    render_bow(r, "skin", 1745, 900, 760.0, yaw=16, pitch=5, clip=(1625, 745, 1885, 1030))

    im = r.to_image()
    dr = ImageDraw.Draw(im)
    font_b = ImageFont.truetype("C:/Windows/Fonts/msyhbd.ttc", 34)
    font_m = ImageFont.truetype("C:/Windows/Fonts/msyhbd.ttc", 20)
    font_s = ImageFont.truetype("C:/Windows/Fonts/msyh.ttc", 16)

    dr.text((54, 32), "昔涟之弓 · 「『∞』的誓约」", fill=(246, 242, 255), font=font_b)
    dr.text((510, 44), "双通道高模 OBJ / 实体与发光晶翼材质正交验证", fill=(168, 224, 255), font=font_m)
    dr.text((W - 54, 46), "MINECRAFT 1.21.1  /  NEOFORGE", fill=(162, 174, 206), font=font_s, anchor="ra")
    dr.line([(54, 92), (W - 54, 92)], fill=(72, 82, 118), width=2)

    labels = [
        (245, 108, "01  普通形态（图一）"),
        (615, 108, "02  晶翼皮肤正视（图二～四）"),
        (960, 108, "03  皮肤背视"),
        (1210, 108, "04  90° 侧视厚度"),
        (1565, 108, "05  3/4 立体斜视"),
    ]
    for lx, ly, txt in labels:
        dr.text((lx, ly), txt, fill=(224, 214, 255), font=font_m, anchor="ma")

    dr.rectangle([1320, 745, 1610, 1030], outline=(110, 152, 210), width=2)
    dr.rectangle([1625, 745, 1885, 1030], outline=(182, 134, 225), width=2)
    dr.rectangle([1321, 746, 1510, 778], fill=(22, 26, 44))
    dr.rectangle([1626, 746, 1805, 778], fill=(22, 26, 44))
    dr.text((1332, 752), "06 上翼镂空晶羽特写", fill=(168, 232, 255), font=font_s)
    dr.text((1637, 752), "07 ∞握把与星芒特写", fill=(242, 204, 255), font=font_s)

    out_path = OUT_DIR / "proof_4view.png"
    im.convert("RGB").save(out_path)
    print("Saved 4-view proof plate:", out_path)


def make_silhouette_check() -> None:
    """Side-by-side comparison of Concept View 2 vs our 3D OBJ Front Render at exact matching pixel scale."""
    ref = Image.open(ROOT / "ref" / "grid_view2.png").convert("RGBA")
    rw, rh = ref.size
    # Render our 3D OBJ at exact pixel mapping: SCALE = 360.0 -> scale = 360.0, cx = 142, cy = 404!
    r = Renderer(rw, rh, (24, 28, 46, 255), ss=2)
    render_bow(r, "skin", 142.0, 404.0, 360.0, yaw=0.0)
    render_arrow_upright(r, True, 270.0, 424.0, 360.0)
    obj_im = r.to_image()

    # Edge view check against grid_view4.png
    ref4 = Image.open(ROOT / "ref" / "grid_view4.png").convert("RGBA")
    r4w, r4h = ref4.size
    r4 = Renderer(r4w, r4h, (24, 28, 46, 255), ss=2)
    render_bow(r4, "skin", 80.0, 404.0, 360.0, yaw=90.0)
    obj4_im = r4.to_image()

    comp = Image.new("RGB", (rw * 2 + r4w * 2 + 24, rh + 50), (20, 23, 38))
    comp.paste(ref.convert("RGB"), (0, 50))
    comp.paste(obj_im.convert("RGB"), (rw + 6, 50))
    comp.paste(ref4.convert("RGB"), (rw * 2 + 18, 50))
    comp.paste(obj4_im.convert("RGB"), (rw * 2 + r4w + 24, 50))

    dr = ImageDraw.Draw(comp)
    f = ImageFont.truetype("C:/Windows/Fonts/msyhbd.ttc", 20)
    dr.text((rw // 2, 14), "概念图正视", fill=(255, 240, 180), font=f, anchor="ma")
    dr.text((rw + 6 + rw // 2, 14), "3D OBJ 实渲正视", fill=(150, 235, 255), font=f, anchor="ma")
    dr.text((rw * 2 + 18 + r4w // 2, 14), "概念图侧视", fill=(255, 240, 180), font=f, anchor="ma")
    dr.text((rw * 2 + r4w + 24 + r4w // 2, 14), "3D OBJ 实渲侧视", fill=(150, 235, 255), font=f, anchor="ma")

    out_path = OUT_DIR / "silhouette_check.png"
    comp.save(out_path)
    print("Saved silhouette check:", out_path)


def make_gui_icons() -> None:
    """Render 3 crisp 128x128 emissive GUI icons directly from our 3D OBJs with subtle contrast rim & tier flares!"""
    star_sprite = Image.open(TEX_DIR / "cyrene_star_flare.png").convert("RGBA")
    orb_sprite = Image.open(TEX_DIR / "cyrene_glow_orb.png").convert("RGBA")

    configs = [
        ("cyrene_bow_origin_gui.png",   "normal", False, (176, 128, 244), 0.35),
        ("cyrene_bow_elysium_gui.png",  "skin",   False, (96, 206, 255),  0.58),
        ("cyrene_bow_infinity_gui.png", "skin",   True,  (255, 220, 138), 0.85),
    ]
    for fname, variant, with_gold_arrow, glow_rgb, glow_strength in configs:
        r = Renderer(128, 128, (0, 0, 0, 0), ss=4)
        # Centered diagonal bow filling the 128x128 MC slot cleanly!
        render_bow(r, variant, 58.0, 68.0, 68.0, yaw=-10.0, pitch=5.0, roll=38.0)
        if with_gold_arrow:
            # Golden starburst arrow nocked squarely through the grip aiming toward upper-left!
            r.render_mesh("cyrene_arrow_star.obj", "cyrene_arrow_star.png",
                          58.0, 64.0, 74.0, yaw_deg=-10.0, pitch_deg=5.0, roll_deg=38.0, emissive=True)
        fg = r.to_image()

        # Subtle dark-violet contrast rim behind foreground so pale crystal reads clearly on MC's #8B8B8B slots!
        alpha_ch = fg.split()[3]
        shadow_a = alpha_ch.filter(ImageFilter.MaxFilter(5)).filter(ImageFilter.GaussianBlur(1.2))
        rim = Image.new("RGBA", (128, 128), (32, 18, 56, 0))
        rim.putalpha(shadow_a.point(lambda a: int(a * 0.68)))

        canvas = Image.new("RGBA", (128, 128), (0, 0, 0, 0))
        orb = orb_sprite.resize((120, 120), Image.Resampling.LANCZOS)
        orb_arr = np.asarray(orb, dtype=np.float32)
        orb_arr[..., 0] = glow_rgb[0]
        orb_arr[..., 1] = glow_rgb[1]
        orb_arr[..., 2] = glow_rgb[2]
        orb_arr[..., 3] *= glow_strength * 0.44
        canvas.alpha_composite(Image.fromarray(orb_arr.astype(np.uint8)), (4, 4))
        canvas.alpha_composite(rim)
        canvas.alpha_composite(fg)

        if with_gold_arrow:
            # Radiant golden-white starburst flare at upper-left arrowhead tip!
            st = star_sprite.resize((54, 54), Image.Resampling.LANCZOS)
            st_arr = np.asarray(st, dtype=np.float32)
            st_arr[..., 0] = 255
            st_arr[..., 1] = 236
            st_arr[..., 2] = 172
            st_arr[..., 3] *= 0.96
            canvas.alpha_composite(Image.fromarray(st_arr.astype(np.uint8)), (2, 12))
            # Secondary cyan star glint on top wingtip
            st2 = star_sprite.resize((34, 34), Image.Resampling.LANCZOS)
            st2_arr = np.asarray(st2, dtype=np.float32)
            st2_arr[..., 0] = 166
            st2_arr[..., 1] = 244
            st2_arr[..., 2] = 255
            st2_arr[..., 3] *= 0.88
            canvas.alpha_composite(Image.fromarray(st2_arr.astype(np.uint8)), (88, 2))
        elif variant == "skin":
            st = star_sprite.resize((40, 40), Image.Resampling.LANCZOS)
            st_arr = np.asarray(st, dtype=np.float32)
            st_arr[..., 0] = 166
            st_arr[..., 1] = 244
            st_arr[..., 2] = 255
            st_arr[..., 3] *= 0.90
            canvas.alpha_composite(Image.fromarray(st_arr.astype(np.uint8)), (84, 0))

        out_p = TEX_DIR / fname
        canvas.save(out_p)
        print("Saved GUI icon:", out_p)


if __name__ == "__main__":
    make_proof_plate()
    make_silhouette_check()
    make_gui_icons()
