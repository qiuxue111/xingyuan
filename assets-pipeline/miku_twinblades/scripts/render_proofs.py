"""Offline Multi-View & Animated-Phase Proof Renderer for Hatsune Miku Future Sci-Fi Short Tang-Dao Twin Blades.

Renders the ACTUAL exported OBJ geometry + actual exported textures (with real frosted-glass alpha
compositing, subtle bloom halo on emissive channels, and 4 animation frames from the 16-frame strip).
Produces:
- obj/renders/miku_tangdao_showcase.png      (Dark studio beauty plate: profile, 3/4 twin pair, closeups & flow frames)
- obj/renders/miku_tangdao_orthographic.png  (Light studio engineering verification plate: front/side/thickness/back/tip)
"""
from __future__ import annotations

from functools import lru_cache
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

OBJ = Path(__file__).resolve().parents[1] / "obj"
OUT = OBJ / "renders"
OUT.mkdir(parents=True, exist_ok=True)
SS = 2
W, H = 1800, 1140


@lru_cache(None)
def load_tex(filename: str) -> np.ndarray:
    return np.array(Image.open(OBJ / "textures" / filename).convert("RGBA"))


@lru_cache(None)
def load_anim_frame(frame_idx: int) -> np.ndarray:
    strip = load_tex("miku_tangdao_blade.png")
    s = strip.shape[1]
    return strip[frame_idx * s:(frame_idx + 1) * s, :, :]


@lru_cache(None)
def load_mesh(name: str):
    vertices, texcoords, triangles = [], [], []
    for line in (OBJ / "models" / f"miku_tangdao_{name}.obj").read_text(encoding="ascii").splitlines():
        if not line.strip():
            continue
        key, *tokens = line.split()
        if key == "v":
            vertices.append(list(map(float, tokens)))
        elif key == "vt":
            u, v = map(float, tokens)
            texcoords.append((u, 1.0 - v))
        elif key == "f":
            triangles.append([tuple(int(s) - 1 for s in t.split("/")[:2]) for t in tokens])
    ids = np.asarray(triangles)
    return np.array(vertices)[ids[:, :, 0]], np.array(texcoords)[ids[:, :, 1]]


class Proof:
    def __init__(self, white: bool = False):
        bg = (244, 248, 251) if white else (19, 28, 39)
        self.canvas = np.full((H * SS, W * SS, 3), bg, np.float32)
        self.glow_buf = np.zeros((H * SS, W * SS, 3), np.float32)
        self.depth = np.full(self.canvas.shape[:2], -1e5, np.float32)
        self.white = white

    def render_part(self, name: str, x: float, y: float, scale: float, *,
                    tilt: float = 0.0, roll: float = 0.0, yaw: float = 0.0,
                    clip=None, blade_frame: int | None = None, mirror_x: bool = False):
        points, uv = load_mesh(name)
        if mirror_x:
            pts = points.copy()
            pts[..., 0] *= -1.0
            # Flip winding when mirroring X
            pts = pts[:, [0, 2, 1], :]
            uv = uv[:, [0, 2, 1], :]
        else:
            pts = points

        is_blade = (name == "blade")
        is_trim = (name == "trim_glow")
        if is_blade:
            tex = load_anim_frame(blade_frame) if blade_frame is not None else load_tex("miku_tangdao_blade_static.png")
        elif is_trim:
            tex = load_tex("miku_tangdao_trim_glow.png")
        else:
            tex = load_tex("miku_tangdao_body.png")

        c, sn = np.cos(np.radians([tilt, roll, yaw])), np.sin(np.radians([tilt, roll, yaw]))
        # Strictly RIGHT-HANDED 3D camera transform (zero mirroring — 100% faithful to Blender & Minecraft!):
        # Base horizontal orientation (tilt=0, roll=0, yaw=0) views the -X side with +Y (tip) RIGHT, -Z (spine) UP!
        # Setting yaw=180 flips cleanly to the +X side with +Y (tip) LEFT, -Z (spine) UP!
        # X_cam = +Y, Y_cam_up = -Z, Z_cam_out = (+Y) x (-Z) = -X  (right-handed!)
        cam_pts = np.stack([pts[..., 1], -pts[..., 2], -pts[..., 0]], axis=-1)
        rz_m = np.array([[c[0], -sn[0], 0.0], [sn[0], c[0], 0.0], [0.0, 0.0, 1.0]])  # tilt (CCW in view plane)
        rx_m = np.array([[1.0, 0.0, 0.0], [0.0, c[1], -sn[1]], [0.0, sn[1], c[1]]])  # roll (pitch around blade axis)
        ry_m = np.array([[c[2], 0.0, sn[2]], [0.0, 1.0, 0.0], [-sn[2], 0.0, c[2]]])  # yaw (turn around vertical axis)
        rot_pts = cam_pts @ (rz_m @ ry_m @ rx_m).T
        # Project to Y-down screen coordinates: screen_X = +X_cam, screen_Y = -Y_cam_up, screen_Z = +Z_cam_out
        transformed = np.stack([rot_pts[..., 0], -rot_pts[..., 1], rot_pts[..., 2]], axis=-1)
        transformed *= scale * SS
        transformed += np.array([x, y, 0.0]) * SS
        bounds = np.array(clip or [0, 0, W, H]) * SS

        # Sort translucent triangles back-to-front for accurate frosted glass layering!
        order = np.argsort(transformed[:, :, 2].mean(axis=1)) if (is_blade or is_trim) else range(len(transformed))
        tex_h, tex_w = tex.shape[0], tex.shape[1]

        for idx in order:
            xyz = transformed[idx]
            st = uv[idx]
            u_vec, v_vec = xyz[1:] - xyz[0]
            # Because screen_Y points downward, right-handed front-facing CCW triangles have (u_x*v_y - u_y*v_x) < 0!
            det = u_vec[0] * v_vec[1] - u_vec[1] * v_vec[0]
            if det > -1e-7:
                continue
            # True right-handed outward camera-space normal (Y_up)
            r0, r1, r2 = rot_pts[idx]
            normal = np.cross(r1 - r0, r2 - r0)
            x0, y0 = np.maximum(np.floor(xyz[:, :2].min(0)).astype(int), bounds[:2])
            x1, y1 = np.minimum(np.ceil(xyz[:, :2].max(0)).astype(int), bounds[2:])
            if x1 <= x0 or y1 <= y0:
                continue
            yy, xx = np.mgrid[y0:y1, x0:x1]
            dx, dy = xx + 0.5 - xyz[0, 0], yy + 0.5 - xyz[0, 1]
            s = (v_vec[1] * dx - v_vec[0] * dy) / det
            t = (u_vec[0] * dy - u_vec[1] * dx) / det
            z = xyz[0, 2] + u_vec[2] * s + v_vec[2] * t
            mask = (s >= -1e-7) & (t >= -1e-7) & (s + t <= 1.000001) & (z > self.depth[yy, xx] - (0.01 if is_trim else 0.0))
            if not mask.any():
                continue
            yy_m, xx_m = yy[mask], xx[mask]
            coords = st[0] + (st[1] - st[0]) * s[mask, None] + (st[2] - st[0]) * t[mask, None]
            tx = np.clip((coords[:, 0] * tex_w).astype(int), 0, tex_w - 1)
            ty = np.clip((coords[:, 1] * tex_h).astype(int), 0, tex_h - 1)
            rgba = tex[ty, tx].astype(np.float32)

            alpha = rgba[:, 3:4] / 255.0
            vis = alpha[:, 0] > 0.03
            if not vis.any():
                continue
            yy_m, xx_m = yy_m[vis], xx_m[vis]
            rgba = rgba[vis]
            alpha = alpha[vis]
            z_m = z[mask][vis]

            if not (is_blade or is_trim):
                self.depth[yy_m, xx_m] = z_m

            nrm = normal / max(float(np.linalg.norm(normal)), 1e-8)
            lit = float(np.clip(nrm @ np.array([-0.28, 0.58, 0.76]), 0.0, 1.0))
            spec = float(np.clip(nrm @ np.array([-0.15, 0.35, 0.92]), 0.0, 1.0)) ** 10.0

            if is_blade:
                # Translucent frosted glass with subtle satin specular & internal emission
                factor = 0.88 + 0.16 * lit
                col = rgba[:, :3] * factor + np.array([34.0, 48.0, 46.0]) * spec
                bg_c = self.canvas[yy_m, xx_m]
                self.canvas[yy_m, xx_m] = np.clip(col * alpha + bg_c * (1.0 - alpha), 0.0, 255.0)
                # Feed subtle cyan bloom into dark studio glow buffer
                if not self.white:
                    bright = np.maximum(0.0, (col.mean(axis=1, keepdims=True) - 160.0) / 95.0)
                    self.glow_buf[yy_m, xx_m] = np.maximum(self.glow_buf[yy_m, xx_m], col * alpha * (0.28 + 0.45 * bright))
            elif is_trim:
                col = rgba[:, :3] * 1.08
                bg_c = self.canvas[yy_m, xx_m]
                self.canvas[yy_m, xx_m] = np.clip(col * alpha + bg_c * (1.0 - alpha), 0.0, 255.0)
                if not self.white:
                    self.glow_buf[yy_m, xx_m] = np.maximum(self.glow_buf[yy_m, xx_m], col * alpha * 0.62)
            else:
                # Crisp satin pearl-white body shading
                factor = 0.72 + 0.34 * lit
                col = rgba[:, :3] * factor + np.array([18.0, 22.0, 25.0]) * spec
                self.canvas[yy_m, xx_m] = np.clip(col, 0.0, 255.0)

    def render_sword(self, x: float, y: float, scale: float, *,
                     tilt: float = 0.0, roll: float = 0.0, yaw: float = 0.0,
                     clip=None, blade_frame: int | None = None, mirror_x: bool = False):
        for part in ("body", "trim_glow", "blade"):
            self.render_part(part, x, y, scale, tilt=tilt, roll=roll, yaw=yaw,
                             clip=clip, blade_frame=blade_frame, mirror_x=mirror_x)

    def draw(self):
        base = self.canvas.copy()
        if not self.white and self.glow_buf.max() > 1.0:
            glow_im = Image.fromarray(np.clip(self.glow_buf, 0, 255).astype(np.uint8))
            glow_blur = glow_im.filter(ImageFilter.GaussianBlur(radius=14))
            base = np.clip(base + np.asarray(glow_blur, dtype=np.float32) * 0.48, 0.0, 255.0)
        self.im = Image.fromarray(base.astype(np.uint8)).resize((W, H), Image.Resampling.LANCZOS)
        self.pen = ImageDraw.Draw(self.im)
        self.ink, self.mute, self.accent, self.pink, self.rule = (
            ("#1A2734", "#5F7284", "#179A91", "#E04E8E", "#CBD8E2") if self.white
            else ("#F0FAFA", "#8CA5B5", "#5CECD9", "#FF78B4", "#2B3F52")
        )

    def text(self, x, y, label, size=20, color=None, anchor="lm", heavy=False):
        fonts = Path("C:/Windows/Fonts")
        font = ImageFont.truetype(str(fonts / ("msyhbd.ttc" if heavy else "msyh.ttc")), size)
        self.pen.text((x, y), label, self.ink if color is None else color, font, anchor=anchor)

    def line(self, x0, y0, x1, y1):
        self.pen.line((x0, y0, x1, y1), self.rule, 1)

    def header(self, subtitle: str):
        self.text(68, 66, "初音未来 · 科幻短唐刀双刃", 38, heavy=True)
        self.line(548, 46, 548, 86)
        self.text(576, 68, subtitle, 22, self.accent)
        self.text(W - 68, 68, "MINECRAFT 1.21.1  /  NEOFORGE  OBJ", 16, self.mute, "rm")
        self.line(68, 116, W - 68, 116)

    def label(self, y, num, title, x=68):
        self.text(x, y, num, 17, self.pink, heavy=True)
        self.text(x + 38, y, title, 20, heavy=True)

    def save(self, name: str):
        p = OUT / name
        self.im.save(p)
        print("Saved render:", p)


def render_showcase():
    """Dark studio showcase plate matching our concept art's dark blue-slate ambiance."""
    p = Proof(white=False)

    # 01 Full straight profile (horizontal across top-left)
    p.render_sword(350, 315, 28.0, tilt=0, roll=-8, yaw=4, clip=(68, 175, 1020, 480))

    # 02 Dynamic Twin-Blade Pair in 3/4 view (neatly framed inside top-right box, tip up-right!)
    p.render_sword(1210, 385, 18.0, tilt=32, roll=-22, yaw=18, clip=(1030, 175, 1745, 485))
    p.render_sword(1365, 425, 18.0, tilt=32, roll=20, yaw=-16, mirror_x=True, clip=(1030, 175, 1745, 485))

    # 03 Closeup: hilt, guard, recessed glow & crisp '01' spine collar (bottom-left)
    p.render_sword(335, 810, 58.0, tilt=6, roll=-15, yaw=16, clip=(68, 560, 740, 1090))

    # 04 Closeup: frosted-glass diagonal chisel tip (斜切先) & circuit veins (bottom-mid)
    # Tip apex is at Y=+24.20; place Y=+24.20 near x=1225 so Y=+16..24.2 fills x=780..1240!
    p.render_sword(1225 - 24.20 * 62.0, 815, 62.0, tilt=0, roll=-12, yaw=12, clip=(770, 560, 1265, 1090))

    # 05 Animated Flowing Frosted-Glass Strip Preview (4 phases standing upright, tip UP!)
    for idx, fi in enumerate((0, 4, 8, 12)):
        cx = 1355 + idx * 106
        p.render_sword(cx, 918, 14.5, tilt=90, roll=0, yaw=0, blade_frame=fi, clip=(1295, 560, 1745, 1045))

    p.draw()
    p.header("三通道 OBJ  /  磨砂葱绿流光质感预览")
    p.label(152, "01", "单刃侧视（全长 33u 轻量化短唐刀）", 68)
    p.label(152, "02", "双持 3/4 立体斜视（左右对称镜像）", 1040)
    p.line(68, 498, W - 68, 498)
    p.label(534, "03", "珠光白护手、凹槽灯带与 01 护鞘特写", 68)
    p.line(755, 515, 755, 1090)
    p.label(534, "04", "磨砂玻璃斜切先与电路纹路特写", 780)
    p.line(1280, 515, 1280, 1090)
    p.label(534, "05", "16 帧动态流光四相位对照", 1305)
    for idx, fi in enumerate((0, 4, 8, 12)):
        p.text(1355 + idx * 106, 1066, f"F{fi:02d}", 15, p.mute, "mm")

    p.save("miku_tangdao_showcase.png")


def render_orthographic():
    """Light studio engineering verification sheet (strict orthographic alignment, thickness & back checks)."""
    p = Proof(white=True)
    scale = 38.0
    base_x = 120 + 9.0 * scale

    # 01 +X Right Side Orthographic
    p.render_sword(base_x, 260, scale, tilt=0, roll=0, yaw=0)
    # 02 Spine / Edge Thickness Orthographic (roll = -90)
    p.render_sword(base_x, 455, scale, tilt=0, roll=-90, yaw=0)
    # 03 -X Left Side Orthographic (yaw = 180)
    p.render_sword(W - base_x, 650, scale, tilt=0, roll=0, yaw=180)

    # 04 Hilt + Guard + '01' Collar 3/4 inspection
    p.render_sword(520, 935, 62.0, tilt=0, roll=-18, yaw=16, clip=(68, 790, 980, 1100))
    # 05 Chisel Tip Bevel inspection
    p.render_sword(1670 - 24.2 * 82.0, 935, 82.0, tilt=0, roll=-12, yaw=10, clip=(1020, 790, 1732, 1100))

    p.draw()
    p.header("正交工程校验视图  /  几何厚度与贴图对齐")
    p.label(155, "01", "正面（+X 侧正交）", 68)
    p.line(68, 360, W - 68, 360)
    p.label(392, "02", "刀脊厚度视图（90° 俯仰）", 68)
    p.line(68, 530, W - 68, 530)
    p.label(566, "03", "背面（-X 侧正交）", 68)
    p.line(68, 765, W - 68, 765)
    p.label(804, "04", "刀柄护手与 01 护鞘接缝核查", 68)
    p.line(1000, 790, 1000, 1095)
    p.label(804, "05", "斜切先刀尖截面核查", 1025)
    p.save("miku_tangdao_orthographic.png")


if __name__ == "__main__":
    render_showcase()
    render_orthographic()
