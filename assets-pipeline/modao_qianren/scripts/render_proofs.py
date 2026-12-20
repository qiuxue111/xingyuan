"""Orthographic model proofs using exported OBJ positions, UVs and material maps.

Run after build_obj.py. No browser, game client or image-generation service is needed.
These are material previews; the broken formation is laid out for inspection.
"""
from __future__ import annotations

from functools import lru_cache
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

OBJ = Path(__file__).resolve().parents[1] / 'obj'
OUT = OBJ / 'renders' / 'crystal'
OUT.mkdir(parents=True, exist_ok=True)
SS = 2
W, H = 1740, 1110


@lru_cache(None)
def texture(name):
    return np.array(Image.open(OBJ / 'textures' / f'modao_{name}.png').convert('RGBA'))


@lru_cache(None)
def load_mesh(name):
    vertices, texcoords, triangles = [], [], []
    for line in (OBJ / 'models' / f'modao_{name}.obj').read_text(encoding='ascii').splitlines():
        key, *tokens = line.split()
        if key == 'v':
            vertices.append(list(map(float, tokens)))
        if key == 'vt':
            u, v = map(float, tokens)
            texcoords.append((u, 1 - v))
        if key == 'f':
            triangles.append([tuple(int(s) - 1 for s in t.split('/')[:2]) for t in tokens])
    ids = np.asarray(triangles)
    return np.array(vertices)[ids[:, :, 0]], np.array(texcoords)[ids[:, :, 1]]


class Proof:
    def __init__(self, white=False):
        self.canvas = np.full((H * SS, W * SS, 3), (251, 251, 252) if white else (32, 38, 53), np.uint8)
        self.depth = np.full(self.canvas.shape[:2], -1e5, np.float32)
        self.white = white

    def render(self, name, x, y, scale, *, tilt=0., roll=0., yaw=0., clip=None):
        points, uv = load_mesh(name)
        crystal = name.startswith('shard') or name == 'blade'
        tex = texture('blade' if crystal else name)
        c, sn = np.cos(np.radians([tilt, roll, yaw])), np.sin(np.radians([tilt, roll, yaw]))
        a = np.array([[c[0], -sn[0], 0], [sn[0], c[0], 0], [0, 0, 1.]])
        b = np.array([[1., 0., 0.], [0., c[1], -sn[1]], [0., sn[1], c[1]]])
        r = np.array([[c[2], 0., sn[2]], [0., 1., 0.], [-sn[2], 0., c[2]]])
        transformed = points[..., [1,2,0]] @ (a @ r @ b).T
        transformed *= scale * SS
        transformed += np.array([x, y, 0.]) * SS
        bounds = np.array(clip or [0, 0, W, H]) * SS
        for xyz, st in zip(transformed, uv):
            u, v = xyz[1:] - xyz[0]
            normal = np.cross(u, v)
            det = normal[2]
            if det < 1e-7:
                continue
            x0, y0 = np.maximum(np.floor(xyz[:, :2].min(0)).astype(int), bounds[:2])
            x1, y1 = np.minimum(np.ceil(xyz[:, :2].max(0)).astype(int), bounds[2:])
            if x1 <= x0 or y1 <= y0:
                continue
            yy, xx = np.mgrid[y0:y1, x0:x1]
            dx, dy = xx + .5 - xyz[0,0], yy + .5 - xyz[0,1]
            s = (v[1] * dx - v[0] * dy) / det
            t = (u[0] * dy - u[1] * dx) / det
            z = xyz[0,2] + u[2] * s + v[2] * t
            mask = (s >= -1e-8) & (t >= -1e-8) & (s + t < 1.00000001) & (z > self.depth[yy, xx])
            if not mask.any():
                continue
            yy, xx = yy[mask], xx[mask]
            self.depth[yy,xx] = z[mask]
            coords = st[0] + (st[1] - st[0]) * s[mask, None] + (st[2] - st[0]) * t[mask, None]
            tx, ty = np.clip((coords * tex.shape[0]).astype(int), 0, tex.shape[0] - 1).T
            rgba = tex[ty,tx].astype(float)
            normal /= np.linalg.norm(normal)
            lit = np.clip(normal @ [-.3, -.65, .70], 0., 1.)
            factor = (.91 + .13 * lit) if crystal else (.76 + .61 * lit)
            opacity = rgba[:, 3:4] / 255.
            bg = self.canvas[yy,xx]
            self.canvas[yy,xx] = np.clip(rgba[:,:3] * factor * opacity + bg * (1. - opacity), 0, 255)

    def draw(self):
        self.im = Image.fromarray(self.canvas).resize((W, H), Image.Resampling.LANCZOS)
        self.pen = ImageDraw.Draw(self.im)
        self.ink, self.mute, self.accent, self.rule = (
            ('#282738', '#606276', '#7A42B4', '#D6D3E2') if self.white
            else ('#F5F1FF', '#B3BBCE', '#C99BFC', '#484D63')
        )

    def text(self, x, y, label, size=20, color=None, anchor="lm", heavy=False):
        fonts = Path('C:/Windows/Fonts')
        font = ImageFont.truetype(str(fonts / ('msyhbd.ttc' if heavy else 'msyh.ttc')), size)
        self.pen.text((x, y), label, self.ink if color is None else color, font, anchor=anchor)

    def line(self, x0, y0, x1, y1):
        self.pen.line((x0,y0,x1,y1), self.rule, 1)

    def header(self, title):
        self.text(74, 71, '魔刀千刃', 42, heavy=True)
        self.line(283, 53, 283, 93)
        self.text(318, 75, title, 23, self.accent)
        self.text(W-74, 75, 'MINECRAFT  1.21.1    /    NEOFORGE', 17, self.mute, 'rm')
        self.line(74, 128, W - 74, 128)

    def label(self, y, number, name, x=74):
        self.text(x,y,number,18,self.accent)
        self.text(x+45,y,name,21,heavy=True)

    def save(self, name):
        self.im.save(OUT / name)
        print(OUT / name)


def crystal_plate():
    p = Proof()
    scale = 27.6
    base = 88 + 14 * scale
    p.render('body', base, 285, scale, roll=-10, yaw=2.)
    p.render('blade', base, 285, scale, roll=-10, yaw=2.)
    p.render('body', base, 547, scale, roll=-10, yaw=2.)
    # Separated demonstration, using only the actual standalone shard meshes.
    rng = np.random.default_rng(71)
    for row, n, h, start, end in [(0, 10, 0, 584, 1590), (1, 9, -53, 658, 1565),
                                  (2, 10, 53, 656, 1615), (3, 7, -89, 772, 1518), (4, 7, 88, 695, 1486)]:
        for i, sx in enumerate(np.linspace(start, end, n)):
            k = (i + 3 * row) % 8 + 1
            size = (18.3 if row == 0 else 12.9 if row <= 2 else 6.4)
            p.render(f'shard_{k:02}', sx, 547 + h + rng.uniform(-10,10),
                     size * rng.uniform(.8,1.03), tilt=rng.uniform(-26,24),
                     roll=rng.uniform(-48,36), yaw=rng.uniform(-24,24))
    for i in range(8):
        p.render(f'shard_{i+1:02}', 170 + i * 200, 905, 37., roll=-19. + i * 5.5, tilt=-55)
    p.draw()
    p.header('紫晶碎刃  /  OBJ 材质预览')
    p.label(177, '01', '完整刀身')
    p.line(74, 387, W - 74, 387)
    p.label(431, '02', '碎片分离示意')
    p.line(74, 695, W - 74, 695)
    p.label(743, '03', '八种独立碎片')
    for i in range(8):
        p.text(170 + i*200, 1040, f'0{i+1}', 18, p.mute, 'mm')
    p.save('crystals.png')


def ortho_plate():
    p = Proof(white=True)
    scale = 27.6
    base = 88 + 14 * scale
    for name in ('body','blade'):
        p.render(name, base, 266, scale)
        p.render(name, base, 475, scale, roll=-90)
        p.render(name, W - base, 685, scale, yaw=180)
    for name in ('body', 'blade'):
        p.render(name, 600, 951, 55., roll=-14, yaw=16, clip=(79,831,944,1090))
        p.render(name, 1640 - 42.44 * 88, 951, 88, clip=(1058,825,1666,1090))
    p.draw()
    p.header('正交视图  /  OBJ 模型')
    p.label(168,'01','正面')
    p.line(74,367,W-74,367)
    p.label(408,'02','侧面')
    p.line(74,558,W-74,558)
    p.label(604,'03','背面')
    p.line(74,788,W-74,788)
    p.label(827,'04','护手与黑脊')
    p.line(997,819,997,1069)
    p.label(827,'05','刀尖',1058)
    p.save('orthographic.png')


if __name__ == '__main__':
    crystal_plate()
    ortho_plate()
