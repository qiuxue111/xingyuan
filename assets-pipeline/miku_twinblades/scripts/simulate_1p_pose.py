"""Exact Minecraft 1.21.1 1st-Person PoseStack + 70-deg FOV Camera Simulator
for calibrating Miku Twin Tang-Dao · 01 (Right Hand Reverse-Grip + Left Hand Forward-Grip).

Reproduces the EXACT matrix multiplication order of:
1. ItemInHandRenderer#applyItemArmTransform -> MikuTwinAnimator.applyFirstPersonPose
2. PlayerRenderer#renderRightHand / renderLeftHand -> PlayerModel arm box
3. MikuTwinAnimator.applyFirstPersonBladeTransform
4. ItemRenderer#render -> ItemTransform.apply -> translate(-0.5, -0.5, -0.5) -> OBJ vertices!
"""
from __future__ import annotations

import math
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

OBJ_DIR = Path(__file__).resolve().parent.parent / "obj"
NEO_OBJ_DIR = Path(__file__).resolve().parents[3] / "mods" / "neoforge-1.21.1" / "miku_twinblades" / "src" / "main" / "resources" / "assets" / "miku_twinblades" / "models" / "item"
OUT_IMG = OBJ_DIR / "renders" / "sim_1p_preview.png"


def T(x, y, z):
    m = np.eye(4, dtype=np.float64)
    m[:3, 3] = [x, y, z]
    return m


def S(x, y, z):
    m = np.eye(4, dtype=np.float64)
    m[0, 0], m[1, 1], m[2, 2] = x, y, z
    return m


def Rx(deg):
    r = math.radians(deg)
    c, s = math.cos(r), math.sin(r)
    return np.array([[1, 0, 0, 0], [0, c, -s, 0], [0, s, c, 0], [0, 0, 0, 1]], dtype=np.float64)


def Ry(deg):
    r = math.radians(deg)
    c, s = math.cos(r), math.sin(r)
    return np.array([[c, 0, s, 0], [0, 1, 0, 0], [-s, 0, c, 0], [0, 0, 0, 1]], dtype=np.float64)


def Rz(deg):
    r = math.radians(deg)
    c, s = math.cos(r), math.sin(r)
    return np.array([[c, -s, 0, 0], [s, c, 0, 0], [0, 0, 1, 0], [0, 0, 0, 1]], dtype=np.float64)


def load_neoforge_obj(name: str):
    verts, uvs, tris = [], [], []
    for line in (NEO_OBJ_DIR / f"miku_tangdao_{name}.obj").read_text(encoding="ascii").splitlines():
        if not line.strip():
            continue
        k, *tok = line.split()
        if k == "v":
            verts.append(list(map(float, tok)))
        elif k == "vt":
            uvs.append(list(map(float, tok)))
        elif k == "f":
            tris.append([tuple(int(s) - 1 for s in t.split("/")[:2]) for t in tok])
    ids = np.asarray(tris)
    return np.asarray(verts)[ids[:, :, 0]], np.asarray(uvs)[ids[:, :, 1]]


def make_arm_tris(is_left: bool):
    """Vanilla PlayerModel rightArm / leftArm box in ModelPart local coordinates (1 unit = 1 block = 16px).
    In PlayerModel:
      rightArm pivot = (-5/16, +2/16, 0), box x=[-3..+1], y=[-2..+10], z=[-2..+2]
      leftArm  pivot = (+5/16, +2/16, 0), box x=[-1..+3], y=[-2..+10], z=[-2..+2]
    Note: Fist end is at y=+10/16 (y=+8.5/16 center of hand), shoulder end is at y=-2/16!
    In vanilla renderHand, rightArm is rendered directly with NO scale(-1,-1,1):
      - Thumb side of rightArm (inner side toward body) is +X (x=+1/16)!
      - Pinky side of rightArm (outer side) is -X (x=-3/16)!
      - Back of hand is -Z (z=-2/16) or +Z depending on yaw!
    """
    if not is_left:
        x0, x1 = (-5 - 3) / 16.0, (-5 + 1) / 16.0
    else:
        x0, x1 = (5 - 1) / 16.0, (5 + 3) / 16.0
    y0, y1 = (2 - 2) / 16.0, (2 + 10) / 16.0
    z0, z1 = -2 / 16.0, 2 / 16.0

    # Color code faces so we clearly see wrist/sleeve vs fist/skin & THUMB side!
    # Fist half: y in [6.5/16..12/16] (skin peach), Sleeve half: y in [0..6.5/16] (white/dark cuff)
    ym = (2 + 6.5) / 16.0
    boxes = [
        (x0, x1, y0, ym, z0, z1, (225, 232, 240), False),  # sleeve
        (x0, x1, ym, y1, z0, z1, (242, 206, 188), True),   # fist/hand skin
    ]
    tris, cols = [], []
    for bx0, bx1, by0, by1, bz0, bz1, base_col, is_fist in boxes:
        # Mark inner/thumb face slightly rosier on fist (+X for rightArm, -X for leftArm) for unambiguous QA!
        faces = [
            ([bx1, by0, bz1], [bx1, by0, bz0], [bx1, by1, bz0], [bx1, by1, bz1], 1.00, not is_left),  # +X (thumb on Right)
            ([bx0, by0, bz0], [bx0, by0, bz1], [bx0, by1, bz1], [bx0, by1, bz0], 0.85, is_left),      # -X (thumb on Left)
            ([bx0, by0, bz1], [bx1, by0, bz1], [bx1, by1, bz1], [bx0, by1, bz1], 0.92, False),        # +Z
            ([bx1, by0, bz0], [bx0, by0, bz0], [bx0, by1, bz0], [bx1, by1, bz0], 0.78, False),        # -Z
            ([bx0, by1, bz1], [bx1, by1, bz1], [bx1, by1, bz0], [bx0, by1, bz0], 1.05, False),        # +Y (fingertip end)
            ([bx0, by0, bz0], [bx1, by0, bz0], [bx1, by0, bz1], [bx0, by0, bz1], 0.65, False),        # -Y (shoulder)
        ]
        for p0, p1, p2, p3, sh, is_thumb in faces:
            if is_fist and is_thumb:
                c = (255, 165, 165)  # soft red tint marking exact THUMB face of the fist!
            else:
                c = tuple(int(min(255, v * sh)) for v in base_col)
            tris.append([p0, p1, p2]); cols.append(c)
            tris.append([p0, p2, p3]); cols.append(c)
    return np.asarray(tris, dtype=np.float64), cols


def render_1p_scene(
    pose_right: np.ndarray, hand_right: np.ndarray, blade_right: np.ndarray,
    pose_left: np.ndarray, hand_left: np.ndarray, blade_left: np.ndarray,
    item_display_scale: float = 0.48,
    item_display_ty: float = 0.384,  # 0.80 * 0.48 -> anchors grip Y=-4.8u (-0.30 + -0.50 = -0.80) EXACTLY at (0,0,0)!
    out_path: Path = OUT_IMG,
    title: str = "",
):
    W, H = 1280, 720
    fov_y = math.radians(70.0)
    fy = (H * 0.5) / math.tan(fov_y * 0.5)
    fx = fy
    cx, cy = W * 0.5, H * 0.5

    canvas = np.full((H, W, 3), (46, 56, 68), dtype=np.float32)
    depth = np.full((H, W), 1e9, dtype=np.float32)

    body_v, body_uv = load_neoforge_obj("body")
    trim_v, trim_uv = load_neoforge_obj("trim_glow")
    blade_v, blade_uv = load_neoforge_obj("blade")

    body_tex = np.asarray(Image.open(OBJ_DIR / "textures" / "miku_tangdao_body.png").convert("RGBA"))
    trim_tex = np.asarray(Image.open(OBJ_DIR / "textures" / "miku_tangdao_trim_glow.png").convert("RGBA"))
    blade_tex = np.asarray(Image.open(OBJ_DIR / "textures" / "miku_tangdao_blade_static.png").convert("RGBA"))

    def project_tris(M, tri_pts, flat_cols=None, uvs=None, tex=None, translucent=False):
        ones = np.ones((*tri_pts.shape[:2], 1), dtype=np.float64)
        hom = np.concatenate([tri_pts, ones], axis=-1)
        cam = np.einsum("ij,nkj->nki", M, hom)[..., :3]

        # Back-to-front sort for translucent
        order = np.argsort(cam[:, :, 2].mean(axis=1)) if translucent else range(len(cam))
        for idx in order:
            p = cam[idx]
            if (p[:, 2] >= -0.05).any():
                continue  # behind near clip plane!
            # Camera space: +X right, +Y up, -Z forward
            nrm = np.cross(p[1] - p[0], p[2] - p[0])
            if np.dot(nrm, -p[0]) <= 0:
                continue  # backface cull
            sx = cx + (p[:, 0] / (-p[:, 2])) * fx
            sy = cy - (p[:, 1] / (-p[:, 2])) * fy
            vz = -p[:, 2]  # positive depth forward

            x0 = max(0, int(math.floor(sx.min())))
            y0 = max(0, int(math.floor(sy.min())))
            x1 = min(W, int(math.ceil(sx.max())))
            y1 = min(H, int(math.ceil(sy.max())))
            if x1 <= x0 or y1 <= y0:
                continue
            denom = (sy[1] - sy[2]) * (sx[0] - sx[2]) + (sx[2] - sx[1]) * (sy[0] - sy[2])
            if abs(denom) < 1e-6:
                continue
            yy, xx = np.mgrid[y0:y1, x0:x1]
            px, py = xx + 0.5, yy + 0.5
            w0 = ((sy[1] - sy[2]) * (px - sx[2]) + (sx[2] - sx[1]) * (py - sy[2])) / denom
            w1 = ((sy[2] - sy[0]) * (px - sx[2]) + (sx[0] - sx[2]) * (py - sy[2])) / denom
            w2 = 1.0 - w0 - w1
            inside = (w0 >= -1e-4) & (w1 >= -1e-4) & (w2 >= -1e-4)
            if not inside.any():
                continue
            # Perspective-correct depth
            inv_z = w0 / vz[0] + w1 / vz[1] + w2 / vz[2]
            z_cur = 1.0 / np.maximum(inv_z, 1e-6)
            mask = inside & (z_cur < depth[yy, xx])
            if not mask.any():
                continue
            ym, xm = yy[mask], xx[mask]
            zm = z_cur[mask]
            if flat_cols is not None:
                n_u = nrm / max(1e-8, float(np.linalg.norm(nrm)))
                lit = 0.68 + 0.32 * max(0.0, float(np.dot(n_u, np.array([0.2, 0.6, 0.77]))))
                canvas[ym, xm] = np.clip(np.array(flat_cols[idx]) * lit, 0, 255)
                depth[ym, xm] = zm
            else:
                st = uvs[idx]
                u_c = (w0[mask] * st[0, 0] / vz[0] + w1[mask] * st[1, 0] / vz[1] + w2[mask] * st[2, 0] / vz[2]) * zm
                v_c = (w0[mask] * st[0, 1] / vz[0] + w1[mask] * st[1, 1] / vz[1] + w2[mask] * st[2, 1] / vz[2]) * zm
                th, tw = tex.shape[0], tex.shape[1]
                tx = np.clip((u_c * tw).astype(int), 0, tw - 1)
                ty = np.clip((v_c * th).astype(int), 0, th - 1)
                rgba = tex[ty, tx].astype(np.float32)
                a = rgba[:, 3:4] / 255.0
                vis = a[:, 0] > 0.05
                if not vis.any():
                    continue
                ym, xm, zm, rgba, a = ym[vis], xm[vis], zm[vis], rgba[vis], a[vis]
                if not translucent:
                    n_u = nrm / max(1e-8, float(np.linalg.norm(nrm)))
                    lit = 0.72 + 0.28 * max(0.0, float(np.dot(n_u, np.array([0.2, 0.6, 0.77]))))
                    canvas[ym, xm] = np.clip(rgba[:, :3] * lit, 0, 255)
                    depth[ym, xm] = zm
                else:
                    canvas[ym, xm] = np.clip(rgba[:, :3] * a + canvas[ym, xm] * (1.0 - a), 0, 255)

    item_base = T(0.0, item_display_ty, 0.0) @ S(item_display_scale, item_display_scale, item_display_scale) @ T(-0.5, -0.5, -0.5)

    for is_left, M_pose, M_hand, M_blade in (
        (False, pose_right, hand_right, blade_right),
        (True, pose_left, hand_left, blade_left),
    ):
        arm_t, arm_c = make_arm_tris(is_left)
        project_tris(M_pose @ M_hand, arm_t, flat_cols=arm_c)
        M_sw = M_pose @ M_blade @ item_base
        project_tris(M_sw, body_v, uvs=body_uv, tex=body_tex, translucent=False)
        project_tris(M_sw, trim_v, uvs=trim_uv, tex=trim_tex, translucent=True)
        project_tris(M_sw, blade_v, uvs=blade_uv, tex=blade_tex, translucent=True)

        # Print exact camera-space verification of grip center, blade tip, and cutting edge (+Z)!
        grip_cam = (M_sw @ np.array([0.5, -0.30, 0.5, 1.0]))[:3]
        tip_cam = (M_sw @ np.array([0.5, 24.2 / 16.0, 0.5, 1.0]))[:3]
        edge_vec = (M_sw @ np.array([0.5, 0.5, 0.5 + 1.0, 1.0]))[:3] - (M_sw @ np.array([0.5, 0.5, 0.5, 1.0]))[:3]
        fist_cam = (M_pose @ M_hand @ np.array([(-6 if not is_left else 6) / 16.0, 10.5 / 16.0, 0.0, 1.0]))[:3]
        side_lbl = "LEFT (正握: 刃外背内)" if is_left else "RIGHT (反握: 刃内背外)"
        print(f"[{side_lbl}] fist={np.round(fist_cam,3)}  grip={np.round(grip_cam,3)}  err={np.linalg.norm(fist_cam-grip_cam):.4f}")
        print(f"    blade_dir={np.round((tip_cam-grip_cam)/np.linalg.norm(tip_cam-grip_cam),3)}  edge(+Z)_dir={np.round(edge_vec/np.linalg.norm(edge_vec),3)}")

    im = Image.fromarray(np.clip(canvas, 0, 255).astype(np.uint8))
    dr = ImageDraw.Draw(im)
    # Crosshair
    dr.line([(cx - 10, cy), (cx + 10, cy)], fill=(255, 255, 255), width=2)
    dr.line([(cx, cy - 10), (cx, cy + 10)], fill=(255, 255, 255), width=2)
    if title:
        dr.text((20, 16), title, fill=(220, 255, 250))
    im.save(out_path)
    print("Saved 1P simulation:", out_path)


if __name__ == "__main__":
    # =========================================================================
    # CALIBRATED ASYMMETRIC DUAL POSE:
    # 1) RIGHT HAND (在前 · 反握: 大拇指靠脸/内握刀把起点，小拇指朝外伸出刀刃，刀背在外、刀刃在内!)
    #    - Fist locked at (0,0,0) of pose_right -> ZERO detachment!
    #    - Blade +Y points UP-RIGHT (~+28°) & slightly forward out of pinky side!
    #    - Cutting edge (+Z) points UP-LEFT (INWARD / 刀刃在内), Spine (-Z, white collar + 01) points DOWN-RIGHT (OUTWARD / 刀背在外)!
    #
    # 2) LEFT HAND (在后 · 正握: 看图二! 左手拳头在左下稍后，小拇指靠左下握刀把，大拇指/虎口朝右上伸出刀刃，
    #    刀背在内/靠自己、刀刃在外/朝前上方!)
    #    - Fist locked at (0,0,0) of pose_left -> ZERO detachment!
    #    - Blade +Y points UP-RIGHT (~+28°) & forward out of thumb side!
    #    - Cutting edge (+Z) points UP-LEFT / OUTWARD-FORWARD (刀刃在外), Spine (-Z, white collar + 01) points DOWN-RIGHT / INWARD (刀背在内)!
    # =========================================================================

    def build_arm_orient_from_fist(fist_edge_raw, blade_dir_raw):
        """Build exact right-handed 4x4 arm rotation matrix keeping fist_edge (+Y_arm) 100% EXACT:
          +Y_arm = fist_dir = blade cutting edge (+Z_blade)   [dot == +1.00000!]
          -X_arm = blade_dir (+Y_blade: exits Right Pinky / Left Thumb!), orthogonalized to +Y_arm
          +Z_arm = (+X_arm) x (+Y_arm)
        Keeping +Y_arm fixed guarantees exact mirror-symmetric inward-V arms between Left & Right!
        """
        y_arm = np.asarray(fist_edge_raw, dtype=np.float64)
        y_arm /= np.linalg.norm(y_arm)
        b = np.asarray(blade_dir_raw, dtype=np.float64)
        b = b - np.dot(b, y_arm) * y_arm
        b /= np.linalg.norm(b)
        x_arm = -b
        z_arm = np.cross(x_arm, y_arm)
        z_arm /= np.linalg.norm(z_arm)
        M = np.eye(4, dtype=np.float64)
        M[:3, 0] = x_arm
        M[:3, 1] = y_arm
        M[:3, 2] = z_arm
        return M

    def mat_to_yxz_deg(M):
        """Decompose R = Ry(yaw) @ Rx(pitch) @ Rz(roll) in degrees for Minecraft PoseStack (mulPose YP -> XP -> ZP)."""
        # R = Ry(y) Rx(x) Rz(z):
        # R[1,2] = -sin(x)
        # R[0,2] = sin(y)*cos(x), R[2,2] = cos(y)*cos(x)
        # R[1,0] = cos(x)*sin(z), R[1,1] = cos(x)*cos(z)
        sx = np.clip(-M[1, 2], -1.0, 1.0)
        rx = math.degrees(math.asin(sx))
        ry = math.degrees(math.atan2(M[0, 2], M[2, 2]))
        rz = math.degrees(math.atan2(M[1, 0], M[1, 1]))
        # Verify reconstruction
        err = np.max(np.abs((Ry(ry) @ Rx(rx) @ Rz(rz))[:3, :3] - M[:3, :3]))
        assert err < 1e-6, f"Euler err={err}"
        return ry, rx, rz

    # Exact rigid lock: blade +Y -> -X_arm (Right Pinky / Left Thumb), blade +Z (edge!) -> +Y_arm (Fist direction!)
    R_arm_to_blade = Rz(90) @ Ry(90)

    # v17-B Right + v16-A Left (USER APPROVED):
    # Exact symmetric inward-V arms (fist_edge = [+-0.34, +0.36, -0.87]), dot(edge, fist_dir) == +1.00000!
    # 1) RIGHT HAND (v17-B: 左移并拉近 tx=+0.28, ty=-0.30, tz=-0.62 · 反握 · 刀背在外/刀刃在内 · 右刀更大更清晰):
    pose_r = T(0.28, -0.30, -0.62)
    orient_r = build_arm_orient_from_fist(fist_edge_raw=[-0.34, 0.36, -0.87], blade_dir_raw=[0.91, -0.14, -0.39])
    ry_r, rx_r, rz_r = mat_to_yxz_deg(orient_r)
    hand_r = orient_r @ S(0.62, 0.62, 0.62) @ T(0.355, -0.640, 0.0)
    blade_r = orient_r @ R_arm_to_blade @ T(0.0, 0.045, 0.0)

    # 2) LEFT HAND (v16-A 不动: tx=-0.44, ty=-0.34, tz=-0.68 · 正握 · 刀背在内/刀刃在外 · 刀衔紧贴大拇指红圈):
    pose_l = T(-0.44, -0.34, -0.68)
    orient_l = build_arm_orient_from_fist(fist_edge_raw=[0.34, 0.36, -0.87], blade_dir_raw=[0.82, 0.32, 0.47])
    ry_l, rx_l, rz_l = mat_to_yxz_deg(orient_l)
    hand_l = orient_l @ S(0.62, 0.62, 0.62) @ T(-0.355, -0.640, 0.0)
    blade_l = orient_l @ R_arm_to_blade @ T(0.0, -0.035, 0.0)

    print(f"JAVA EULER RIGHT (YP, XP, ZP): ({ry_r:.2f}F, {rx_r:.2f}F, {rz_r:.2f}F)")
    print(f"JAVA EULER LEFT  (YP, XP, ZP): ({ry_l:.2f}F, {rx_l:.2f}F, {rz_l:.2f}F)")

    # Verify dot(edge, fist_dir) == +1.0000 for BOTH hands!
    for lbl, ori, bl in (("RIGHT", orient_r, blade_r), ("LEFT", orient_l, blade_l)):
        fist_dir = (ori @ np.array([0, 1, 0, 0]))[:3]
        edge_dir = (bl @ np.array([0, 0, 1, 0]))[:3]
        blade_dir = (bl @ np.array([0, 1, 0, 0]))[:3]
        print(f"LOCK CHECK [{lbl}]: dot(edge, fist_dir)={np.dot(edge_dir, fist_dir):.5f}  fist/edge={np.round(fist_dir,3)}  blade={np.round(blade_dir,3)}")

    render_1p_scene(
        pose_r, hand_r, blade_r,
        pose_l, hand_l, blade_l,
        item_display_scale=0.46,
        item_display_ty=0.368,
        title="v17-B Right + v16-A Left (Approved) | Symmetric Inward-V | dot=1.000",
    )
