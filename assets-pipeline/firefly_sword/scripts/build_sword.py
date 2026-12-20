#!/usr/bin/env python3
"""Build Firefly's Sword (流萤·春日手信 剑) v2: high-fidelity sculpted hilt/grip/pommel/guard,
128x128 pixel-art UVs, selective inverted-hull glow, and Minecraft Java Display transforms."""
import base64
import json
import math
import sys
from pathlib import Path

import os
SKILL_SCRIPTS = Path(os.environ.get("MC_MODELING_SKILL_SCRIPTS", "."))
sys.path.insert(0, str(SKILL_SCRIPTS))
from bb_client import Client, structured

PROJ_DIR = Path(__file__).resolve().parent.parent
TEX_MAIN = PROJ_DIR / "textures" / "firefly_sword.png"
TEX_BLADE = PROJ_DIR / "textures" / "firefly_sword_blade.png"
TEX_GLOW = PROJ_DIR / "textures" / "firefly_sword_glow.png"


def uv_px(x0, y0, x1, y1, tex_size=128.0, logical=16.0):
    k = logical / tex_size
    return [round(x0 * k, 4), round(y0 * k, 4), round(x1 * k, 4), round(y1 * k, 4)]


def uv_blade_y(y_lo, y_hi, u_px0, u_px1):
    def y_to_vpx(y):
        t = (30.0 - y) / (30.0 - 11.0)
        return max(0.5, min(95.5, t * 95.0))
    return uv_px(u_px0, y_to_vpx(y_hi), u_px1, y_to_vpx(y_lo))


def all_faces_uv(front_uv, side_uv, top_uv=None, back_uv=None):
    t_uv = top_uv if top_uv is not None else side_uv
    b_uv = back_uv if back_uv is not None else front_uv
    return {
        "north": b_uv,
        "south": front_uv,
        "east": side_uv,
        "west": side_uv,
        "up": t_uv,
        "down": t_uv,
    }


def make_ribbon(name, p0, p1, width, thickness, z_center, extend=0.08, extra_props=None, uv_map=None):
    """Single-axis Z-rotated bar bridging p0=(x0,y0) -> p1=(x1,y1)."""
    x0, y0 = p0
    x1, y1 = p1
    if y1 < y0:
        x0, y0, x1, y1 = x1, y1, x0, y0
    dx = x1 - x0
    dy = y1 - y0
    length = math.hypot(dx, dy) + 2.0 * extend
    mx = (x0 + x1) / 2.0
    my = (y0 + y1) / 2.0
    angle = -math.degrees(math.atan2(dx, dy))
    if abs(angle) > 45.0:
        raise ValueError(f"Cube {name} Z-angle {angle:.2f} exceeds +-45 deg")
    c = {
        "name": name,
        "from": [round(mx - width / 2.0, 4), round(my - length / 2.0, 4), round(z_center - thickness / 2.0, 4)],
        "to": [round(mx + width / 2.0, 4), round(my + length / 2.0, 4), round(z_center + thickness / 2.0, 4)],
        "origin": [round(mx, 4), round(my, 4), round(z_center, 4)],
        "rotation": [0, 0, round(angle, 3)],
    }
    if extra_props:
        c.update(extra_props)
    return (c, uv_map)


def make_horiz_ribbon(name, p0, p1, height, thickness, z_center, extend=0.05, extra_props=None, uv_map=None):
    """Single-axis Z-rotated horizontal bar bridging p0=(x0,y0) -> p1=(x1,y1)."""
    x0, y0 = p0
    x1, y1 = p1
    dx = x1 - x0
    dy = y1 - y0
    length = math.hypot(dx, dy) + 2.0 * extend
    mx = (x0 + x1) / 2.0
    my = (y0 + y1) / 2.0
    if dx < 0:
        dx, dy = -dx, -dy
    angle = math.degrees(math.atan2(dy, dx))
    if abs(angle) > 45.0:
        raise ValueError(f"Cube {name} horiz Z-angle {angle:.2f} exceeds +-45 deg")
    c = {
        "name": name,
        "from": [round(mx - length / 2.0, 4), round(my - height / 2.0, 4), round(z_center - thickness / 2.0, 4)],
        "to": [round(mx + length / 2.0, 4), round(my + height / 2.0, 4), round(z_center + thickness / 2.0, 4)],
        "origin": [round(mx, 4), round(my, 4), round(z_center, 4)],
        "rotation": [0, 0, round(angle, 3)],
    }
    if extra_props:
        c.update(extra_props)
    return (c, uv_map)


def make_z_ribbon(name, p0_zy, p1_zy, width_x, thickness_z, x_center=8.0, extend=0.04, extra_props=None, uv_map=None):
    """Single-axis X-rotated bar bridging p0=(z0,y0) -> p1=(z1,y1) for side-view mecha bevels/spurs."""
    z0, y0 = p0_zy
    z1, y1 = p1_zy
    if y1 < y0:
        z0, y0, z1, y1 = z1, y1, z0, y0
    dz = z1 - z0
    dy = y1 - y0
    length = math.hypot(dz, dy) + 2.0 * extend
    mz = (z0 + z1) / 2.0
    my = (y0 + y1) / 2.0
    # Rotating +Y bar by +theta around +X tilts +Y toward +Z (right-hand rule: y' = y cos - z sin, z' = y sin + z cos)
    angle = math.degrees(math.atan2(dz, dy))
    if abs(angle) > 45.0:
        raise ValueError(f"Cube {name} X-angle {angle:.2f} exceeds +-45 deg")
    c = {
        "name": name,
        "from": [round(x_center - width_x / 2.0, 4), round(my - length / 2.0, 4), round(mz - thickness_z / 2.0, 4)],
        "to": [round(x_center + width_x / 2.0, 4), round(my + length / 2.0, 4), round(mz + thickness_z / 2.0, 4)],
        "origin": [round(x_center, 4), round(my, 4), round(mz, 4)],
        "rotation": [round(angle, 3), 0, 0],
    }
    if extra_props:
        c.update(extra_props)
    return (c, uv_map)


def box(name, x0, y0, z0, x1, y1, z1, rot=(0, 0, 0), origin=None, extra_props=None, uv_map=None):
    c = {
        "name": name,
        "from": [round(x0, 4), round(y0, 4), round(z0, 4)],
        "to": [round(x1, 4), round(y1, 4), round(z1, 4)],
        "origin": [round(v, 4) for v in (origin if origin else ((x0 + x1) / 2.0, (y0 + y1) / 2.0, (z0 + z1) / 2.0))],
        "rotation": [round(v, 3) for v in rot],
    }
    if extra_props:
        c.update(extra_props)
    return (c, uv_map)


def mirror_x(item, new_name, center_x=8.0, mirror_uv_x=False):
    cube, uv_map = item
    f, t, o, r = cube["from"], cube["to"], cube["origin"], cube["rotation"]
    out = dict(cube)
    out["name"] = new_name
    out["from"] = [round(2 * center_x - t[0], 4), f[1], f[2]]
    out["to"] = [round(2 * center_x - f[0], 4), t[1], t[2]]
    out["origin"] = [round(2 * center_x - o[0], 4), o[1], o[2]]
    out["rotation"] = [r[0], -r[1], -r[2]]
    new_uv = dict(uv_map) if uv_map else None
    if new_uv and mirror_uv_x:
        for face in ("south", "north"):
            if face in new_uv:
                u0, v0, u1, v1 = new_uv[face]
                new_uv[face] = [u1, v0, u0, v1]
    return (out, new_uv)


def mirror_z(item, new_name, center_z=8.0):
    cube, uv_map = item
    f, t, o, r = cube["from"], cube["to"], cube["origin"], cube["rotation"]
    out = dict(cube)
    out["name"] = new_name
    out["from"] = [f[0], f[1], round(2 * center_z - t[2], 4)]
    out["to"] = [t[0], t[1], round(2 * center_z - f[2], 4)]
    out["origin"] = [o[0], o[1], round(2 * center_z - o[2], 4)]
    out["rotation"] = [-r[0], -r[1], r[2]]
    return (out, dict(uv_map) if uv_map else None)


def make_inverted_shell(name, source_cube, thickness, uv_rect):
    f, t = source_cube["from"], source_cube["to"]
    shell = {
        "name": name,
        "from": [round(t[0] + thickness, 4), round(t[1] + thickness, 4), round(t[2] + thickness, 4)],
        "to": [round(f[0] - thickness, 4), round(f[1] - thickness, 4), round(f[2] - thickness, 4)],
        "origin": list(source_cube["origin"]),
        "rotation": list(source_cube["rotation"]),
        "shade": False,
        "light_emission": 15,
    }
    uv_map = {face: list(uv_rect) for face in ("north", "south", "east", "west", "up", "down")}
    return (shell, uv_map)


def build_model_spec():
    EMISSIVE = {"shade": False, "light_emission": 15}

    # Padded swatches (2px safe margins)
    SW_WHITE      = uv_px(71, 99, 77, 105)
    SW_WHITE_SHD  = uv_px(101, 111, 107, 117)
    SW_GOLD       = uv_px(81, 99, 87, 105)
    SW_GOLD_DK    = uv_px(91, 111, 97, 117)
    SW_DARK       = uv_px(91, 99, 97, 105)
    SW_VENT       = uv_px(101, 99, 107, 105)
    SW_CYAN       = uv_px(111, 99, 117, 105)
    SW_MINT_TIP   = uv_px(121, 99, 127, 105)
    SW_AQUA_EDGE  = uv_px(71, 111, 77, 117)
    SW_TIP_EDGE   = uv_px(81, 111, 87, 117)
    SW_CRYS_SIDE  = uv_px(111, 111, 117, 117)

    UV_WHITE_PNL  = all_faces_uv(uv_px(41, 67, 67, 95), SW_WHITE_SHD, SW_WHITE)
    UV_GOLD_PNL   = all_faces_uv(uv_px(71, 67, 95, 95), SW_GOLD_DK, SW_GOLD)
    UV_GOLD_RIB   = all_faces_uv(uv_px(72, 68, 94, 94), SW_GOLD_DK, SW_GOLD)
    UV_DARK_PNL   = all_faces_uv(uv_px(99, 67, 125, 80), SW_DARK, SW_DARK)
    UV_VENT_CYAN  = all_faces_uv(uv_px(100, 82, 124, 95), SW_VENT, SW_VENT)
    UV_GRIP_SHAFT = all_faces_uv(
        front_uv=uv_px(40, 99, 54, 125),
        side_uv=uv_px(55, 99, 68, 125),
        top_uv=SW_DARK,
        back_uv=uv_px(40, 99, 54, 125),
    )
    UV_POM_BACK_W = all_faces_uv(uv_px(21, 99, 37, 125), SW_WHITE_SHD, SW_WHITE)
    UV_CORE_CRYS  = all_faces_uv(uv_px(97, 1, 125, 33), SW_CRYS_SIDE, SW_AQUA_EDGE)
    UV_CRYS_CAP   = all_faces_uv(uv_px(103, 4, 119, 14), SW_CRYS_SIDE, SW_AQUA_EDGE)
    UV_POM_ENERGY = all_faces_uv(uv_px(98, 37, 124, 61), SW_AQUA_EDGE, SW_MINT_TIP)
    UV_POM_TIP    = all_faces_uv(uv_px(104, 52, 118, 61), SW_MINT_TIP, SW_MINT_TIP)
    UV_HELIX_LO   = all_faces_uv(uv_px(41, 32, 59, 63), SW_CYAN, SW_AQUA_EDGE)
    UV_HELIX_MID  = all_faces_uv(uv_px(41, 10, 59, 56), SW_AQUA_EDGE, SW_AQUA_EDGE)
    UV_HELIX_HI   = all_faces_uv(uv_px(41, 1, 59, 32), SW_AQUA_EDGE, SW_AQUA_EDGE)

    groups = {}

    # =========================================================================
    # 1. SCULPTED ARTICULATED MECHA POMMEL (Y: -12.06 .. -6.68)
    # Matched to ref_hilt_ultra_front.png, ref_hilt_ultra_back.png & ref_hilt_ultra_side.png!
    # =========================================================================
    # Sleek tall hollow spear-diamond cyan energy fin at bottom
    p_fin_lo_l = make_ribbon("pommel_energy_lo_l", (7.95, -11.96), (7.36, -9.85), 0.25, 0.22, 8.0, extend=0.05, extra_props=EMISSIVE, uv_map=UV_POM_ENERGY)
    p_fin_hi_l = make_ribbon("pommel_energy_hi_l", (7.36, -9.85),  (7.58, -9.15), 0.24, 0.22, 8.0, extend=0.05, extra_props=EMISSIVE, uv_map=UV_POM_ENERGY)
    # Diamond-flared champagne-gold side wing fins (hugs beak tightly!)
    p_gwing_lo_l = make_ribbon("pommel_gold_wing_lo_l", (7.64, -9.72), (7.34, -9.02), 0.25, 0.56, 8.0, extend=0.04, uv_map=UV_GOLD_PNL)
    p_gwing_hi_l = make_ribbon("pommel_gold_wing_hi_l", (7.34, -9.02), (7.60, -8.12), 0.25, 0.56, 8.0, extend=0.04, uv_map=UV_GOLD_PNL)
    # Front white diamond cowl arch (points upward at Y=-7.58, framing the cyan chevron gem below!)
    p_fw_l = make_ribbon("pommel_front_white_l", (7.64, -9.15), (7.96, -7.75), 0.24, 0.28, 8.32, extend=0.04, uv_map=UV_WHITE_PNL)
    # Upper dark sleeve tapered cheeks
    p_neck_l = make_ribbon("pommel_neck_trim_l", (7.60, -8.18), (7.72, -6.92), 0.18, 0.72, 8.0, extend=0.04, uv_map=UV_WHITE_PNL)
    # Inlaid glowing cyan chevron jewel on front (+Z) + tiny cyan side accents on back (-Z)
    pom_gem = box("pommel_cyan_gem", 7.82, -9.48, 8.16, 8.18, -8.98, 8.54, extra_props=EMISSIVE, uv_map=UV_CORE_CRYS)

    groups["pommel"] = [
        # Hollow spear-diamond energy tip
        box("pommel_energy_tip", 7.89, -12.06, 7.89, 8.11, -11.62, 8.11, extra_props=EMISSIVE, uv_map=UV_POM_TIP),
        p_fin_lo_l, mirror_x(p_fin_lo_l, "pommel_energy_lo_r"),
        p_fin_hi_l, mirror_x(p_fin_hi_l, "pommel_energy_hi_r"),
        # Sculpted double-prong gold lower claw/beak inside upper diamond notch
        box("pommel_gold_beak_core", 7.78, -10.16, 7.68, 8.22, -9.35, 8.32, uv_map=UV_GOLD_PNL),
        box("pommel_gold_prong_l",   7.79, -10.42, 7.78, 7.94, -10.02, 8.22, uv_map=UV_GOLD_PNL),
        box("pommel_gold_prong_r",   8.06, -10.42, 7.78, 8.21, -10.02, 8.22, uv_map=UV_GOLD_PNL),
        # Central dark inner pommel frame (tapers smoothly into slender grip)
        box("pommel_dark_body",      7.62, -9.35, 7.56, 8.38, -7.45, 8.44, uv_map=UV_DARK_PNL),
        box("pommel_dark_neck",      7.68, -7.60, 7.60, 8.32, -6.72, 8.40, uv_map=UV_DARK_PNL),
        # Front (+Z): white diamond shield + cyan chevron gem (matches ref_hilt_ultra_front.png!)
        p_fw_l, mirror_x(p_fw_l, "pommel_front_white_r"),
        box("pommel_front_white_fill", 7.76, -8.95, 8.24, 8.24, -8.10, 8.50, uv_map=UV_WHITE_PNL),
        pom_gem,
        # Back (-Z): brushed gold ribbed upper plate + white slotted tail-cap (matches ref_hilt_ultra_back.png!)
        box("pommel_back_gold_plate", 7.70, -8.78, 7.46, 8.30, -7.45, 7.72, uv_map=UV_GOLD_RIB),
        box("pommel_back_cyan_l",     7.58, -8.68, 7.52, 7.72, -8.12, 7.76, extra_props=EMISSIVE, uv_map=UV_CRYS_CAP),
        box("pommel_back_cyan_r",     8.28, -8.68, 7.52, 8.42, -8.12, 7.76, extra_props=EMISSIVE, uv_map=UV_CRYS_CAP),
        box("pommel_back_white_tail", 7.72, -9.82, 7.44, 8.28, -8.66, 7.74, uv_map=UV_POM_BACK_W),
        # Flanking diamond gold wing fins + tapered neck trim
        p_gwing_lo_l, mirror_x(p_gwing_lo_l, "pommel_gold_wing_lo_r"),
        p_gwing_hi_l, mirror_x(p_gwing_hi_l, "pommel_gold_wing_hi_r"),
        p_neck_l, mirror_x(p_neck_l, "pommel_neck_trim_r"),
    ]

    # =========================================================================
    # 2. SLENDER OVAL GRIP & SCULPTED GOLD V-BOLSTERS (Y: -6.95 .. -3.90)
    # Real proportion: slender X width (~0.76) & deeper Z profile (~0.94),
    # crisp downward gold V-chevron on front/back + dark recessed side panel + Z-flared spurs!
    # =========================================================================
    g_vtop_l = make_ribbon("grip_vbolster_top_l", (8.00, -4.58), (7.62, -3.94), 0.22, 1.04, 8.0, extend=0.05, uv_map=UV_GOLD_PNL)
    g_vbot_l = make_ribbon("grip_vbolster_bot_l", (8.00, -6.58), (7.62, -7.04), 0.20, 0.92, 8.0, extend=0.04, uv_map=UV_GOLD_PNL)
    # Sleek forward/back Z-flared mecha spurs visible in ref_hilt_ultra_side.png (tucked clean behind gold V-chevron!)
    g_spur_lo_f = make_z_ribbon("grip_spur_lo_f", (8.40, -4.22), (8.60, -3.58), 0.52, 0.20, 8.0, extend=0.03, uv_map=UV_DARK_PNL)
    g_spur_hi_f = make_z_ribbon("grip_spur_hi_f", (8.60, -3.58), (8.42, -2.96), 0.58, 0.22, 8.0, extend=0.03, uv_map=UV_DARK_PNL)

    groups["grip"] = [
        # Slender sculpted oval shaft (front/back have double gold pinstripes; sides show dark panel + front/back gold rails!)
        box("grip_shaft_main", 7.62, -6.82, 7.52, 8.38, -4.16, 8.48, uv_map=UV_GRIP_SHAFT),
        # Subtle raised front/back gold corner rails (leaves dark recessed side panel 100% visible in side view!)
        box("grip_rail_fl", 7.58, -6.76, 8.32, 7.68, -4.20, 8.51, uv_map=UV_GOLD_PNL),
        box("grip_rail_fr", 8.32, -6.76, 8.32, 8.42, -4.20, 8.51, uv_map=UV_GOLD_PNL),
        box("grip_rail_bl", 7.58, -6.76, 7.49, 7.68, -4.20, 7.68, uv_map=UV_GOLD_PNL),
        box("grip_rail_br", 8.32, -6.76, 7.49, 8.42, -4.20, 7.68, uv_map=UV_GOLD_PNL),
        # Top & bottom sculpted gold V-chevrons (sharp V point on front & back!)
        g_vtop_l, mirror_x(g_vtop_l, "grip_vbolster_top_r"),
        g_vbot_l, mirror_x(g_vbot_l, "grip_vbolster_bot_r"),
        # Side-view Z-flared mecha spurs (front +Z and mirrored back -Z!)
        g_spur_lo_f, mirror_z(g_spur_lo_f, "grip_spur_lo_b"),
        g_spur_hi_f, mirror_z(g_spur_hi_f, "grip_spur_hi_b"),
    ]

    # =========================================================================
    # 3. SCULPTED HOURGLASS COLLAR & CENTRAL GUARD CORE (Y: -4.20 .. +1.40)
    # White arched (∩) mecha saddle + dark hourglass neck + hexagonal diamond core crystal!
    # =========================================================================
    col_arch_l  = make_ribbon("collar_white_arch_l", (7.64, -3.38), (7.96, -2.62), 0.24, 1.02, 8.0, extend=0.04, uv_map=UV_WHITE_PNL)
    col_flank_l = make_ribbon("collar_dark_flank_l", (7.62, -3.95), (7.48, -2.65), 0.24, 0.90, 8.0, extend=0.04, uv_map=UV_DARK_PNL)
    peak_l      = make_ribbon("core_peak_l",         (7.44, 0.34),  (7.94, 1.32),  0.34, 1.00, 8.0, extend=0.05, uv_map=UV_DARK_PNL)
    bez_top_l   = make_ribbon("core_gold_bezel_tl",  (7.52, 0.16),  (7.96, 1.02),  0.24, 1.12, 8.0, extend=0.04, uv_map=UV_GOLD_PNL)
    bez_bot_l   = make_ribbon("core_gold_bezel_bl",  (7.52, -1.78), (7.96, -2.42), 0.24, 1.12, 8.0, extend=0.04, uv_map=UV_GOLD_PNL)
    cheek_lo_l  = make_ribbon("core_cheek_l_lo",     (7.14, -2.18), (7.16, -0.78), 0.44, 0.98, 8.0, extend=0.04, uv_map=UV_WHITE_PNL)
    cheek_hi_l  = make_ribbon("core_cheek_l_hi",     (7.18, -0.82), (7.44, 0.48),  0.38, 0.92, 8.0, extend=0.04, uv_map=UV_WHITE_PNL)
    core_crys   = box("core_crystal_main", 7.62, -1.74, 7.26, 8.38, 0.24, 8.74, extra_props=EMISSIVE, uv_map=UV_CORE_CRYS)

    groups["guard_core"] = [
        # Hourglass dark neck + sculpted white arch collar (matches ref_hilt_ultra_front.png!)
        box("collar_dark_waist",    7.60, -4.16, 7.52, 8.40, -3.22, 8.48, uv_map=UV_DARK_PNL),
        box("collar_dark_upper",    7.50, -3.32, 7.56, 8.50, -2.42, 8.44, uv_map=UV_DARK_PNL),
        col_flank_l, mirror_x(col_flank_l, "collar_dark_flank_r"),
        col_arch_l,  mirror_x(col_arch_l,  "collar_white_arch_r"),
        # Central dark diamond housing
        box("core_housing_dark",    7.36, -2.52, 7.42, 8.64, 0.48, 8.58, uv_map=UV_DARK_PNL),
        peak_l, mirror_x(peak_l, "core_peak_r"),
        box("core_housing_peak_fill", 7.78, 0.44, 7.48, 8.22, 1.38, 8.52, uv_map=UV_DARK_PNL),
        # Champagne-gold diamond bezel framing the crystal (angled chevron top & bottom!)
        box("core_gold_bezel_mid",  7.48, -1.80, 7.35, 8.52, 0.24, 8.65, uv_map=UV_GOLD_PNL),
        bez_top_l, mirror_x(bez_top_l, "core_gold_bezel_tr"),
        bez_bot_l, mirror_x(bez_bot_l, "core_gold_bezel_br"),
        # Hexagonal glowing cyan core crystal (sleek beveled lozenge)
        core_crys,
        box("core_crystal_top",     7.76, 0.16, 7.29, 8.24, 0.72, 8.71, extra_props=EMISSIVE, uv_map=UV_CRYS_CAP),
        box("core_crystal_bot",     7.76, -2.14, 7.29, 8.24, -1.66, 8.71, extra_props=EMISSIVE, uv_map=UV_CRYS_CAP),
        # Sculpted flanking white mecha wing-cheeks
        cheek_lo_l, mirror_x(cheek_lo_l, "core_cheek_r_lo"),
        cheek_hi_l, mirror_x(cheek_hi_l, "core_cheek_r_hi"),
    ]

    # =========================================================================
    # 4. REFINED 4-PETAL WING CROSSGUARD (swept leaf blades + cyan micro-slit vents!)
    # =========================================================================
    UV_WING_EN_U = all_faces_uv(uv_px(63, 1, 93, 12), SW_MINT_TIP, SW_AQUA_EDGE)
    UV_WING_EN_D = all_faces_uv(uv_px(63, 12, 93, 23), SW_MINT_TIP, SW_AQUA_EDGE)
    UV_WING_TIP  = all_faces_uv(uv_px(63, 4, 74, 20), SW_MINT_TIP, SW_MINT_TIP)
    UV_UPETAL_EN = all_faces_uv(uv_px(63, 27, 93, 57), SW_AQUA_EDGE, SW_MINT_TIP)
    UV_UPETAL_TP = all_faces_uv(uv_px(68, 27, 88, 40), SW_MINT_TIP, SW_MINT_TIP)

    wings = []
    # Main Left Wing: graceful sweeping curved leaf silhouette (zero corner step above white armor!)
    mw_en_u_l   = make_horiz_ribbon("wing_main_energy_u_l",   (3.16, -1.42), (5.05, -1.24), 0.34, 0.34, 8.0, extend=0.03, extra_props=EMISSIVE, uv_map=UV_WING_EN_U)
    mw_en_u2_l  = make_horiz_ribbon("wing_main_energy_u2_l",  (4.95, -1.24), (6.58, -1.52), 0.34, 0.32, 8.0, extend=0.02, extra_props=EMISSIVE, uv_map=UV_WING_EN_U)
    mw_en_d_l   = make_horiz_ribbon("wing_main_energy_d_l",   (3.16, -1.46), (6.64, -2.16), 0.42, 0.32, 8.0, extend=0.03, extra_props=EMISSIVE, uv_map=UV_WING_EN_D)
    mw_en_mid_l = make_horiz_ribbon("wing_main_energy_mid_l", (3.68, -1.52), (6.54, -1.80), 0.56, 0.30, 8.0, extend=0.03, extra_props=EMISSIVE, uv_map=UV_WING_TIP)
    mw_arm_u_l  = make_horiz_ribbon("wing_main_white_u_l",    (4.60, -1.48), (6.64, -1.32), 0.40, 0.66, 8.0, extend=0.04, uv_map=UV_WHITE_PNL)
    mw_arm_d_l  = make_horiz_ribbon("wing_main_white_d_l",    (4.60, -1.52), (6.64, -1.86), 0.40, 0.64, 8.0, extend=0.04, uv_map=UV_WHITE_PNL)
    mw_vent_l   = make_horiz_ribbon("wing_main_vent_l",       (5.52, -1.55), (6.36, -1.62), 0.34, 0.74, 8.0, extend=0.02, uv_map=UV_VENT_CYAN)

    for c in [mw_en_u_l, mw_en_u2_l, mw_en_d_l, mw_en_mid_l, mw_arm_u_l, mw_arm_d_l, mw_vent_l]:
        wings.append(c)
        wings.append(mirror_x(c, c[0]["name"][:-2] + "_r", mirror_uv_x=True))

    # Upper Diagonal Petal Wing Left: sculpted diamond-leaf shape (tapered outer+inner ribs -> sharp leaf tip!)
    uw_en_out_l = make_ribbon("wing_upper_energy_out_l", (6.26, -0.25), (5.72, 1.48), 0.40, 0.32, 8.0, extend=0.04, extra_props=EMISSIVE, uv_map=UV_UPETAL_EN)
    uw_en_in_l  = make_ribbon("wing_upper_energy_in_l",  (6.62, -0.42), (5.78, 1.45), 0.38, 0.30, 8.0, extend=0.03, extra_props=EMISSIVE, uv_map=UV_UPETAL_TP)
    uw_arm_l    = make_ribbon("wing_upper_white_l",      (6.58, -0.58), (6.16, 0.62), 0.50, 0.62, 8.0, extend=0.04, uv_map=UV_WHITE_PNL)
    uw_vent_l   = make_ribbon("wing_upper_vent_l",       (6.52, -0.32), (6.30, 0.26), 0.26, 0.70, 8.0, extend=0.02, uv_map=UV_VENT_CYAN)

    for c in [uw_en_out_l, uw_en_in_l, uw_arm_l, uw_vent_l]:
        wings.append(c)
        wings.append(mirror_x(c, c[0]["name"][:-2] + "_r", mirror_uv_x=True))

    groups["guard_wings"] = wings

    # =========================================================================
    # 5. ICONIC DOUBLE-HELIX ENERGY BRAID (Y: +0.62 .. +12.30)
    # =========================================================================
    UV_ARCH_MERGE = all_faces_uv(uv_blade_y(10.8, 12.4, 27, 36), SW_AQUA_EDGE, SW_AQUA_EDGE)
    arch_l = make_ribbon("helix_arch_l", (7.26, 11.00), (7.90, 12.30), 0.60, 0.36, 8.00, extend=0.04, extra_props=EMISSIVE, uv_map=UV_ARCH_MERGE)
    groups["helix_braid"] = [
        make_ribbon("helix_a_root",  (7.32, 0.64), (6.18, 2.15), 0.82, 0.33, 8.12, extend=0.06, extra_props=EMISSIVE, uv_map=UV_HELIX_LO),
        make_ribbon("helix_a_cross", (6.18, 2.15), (9.20, 7.80), 0.80, 0.32, 8.16, extend=0.07, extra_props=EMISSIVE, uv_map=UV_HELIX_MID),
        make_ribbon("helix_a_upper", (9.20, 7.80), (8.80, 11.45), 0.80, 0.33, 8.10, extend=0.08, extra_props=EMISSIVE, uv_map=UV_HELIX_HI),
        make_ribbon("helix_b_root",  (8.68, 0.64), (9.82, 2.15), 0.82, 0.33, 7.88, extend=0.06, extra_props=EMISSIVE, uv_map=UV_HELIX_LO),
        make_ribbon("helix_b_cross", (9.82, 2.15), (6.80, 7.80), 0.80, 0.32, 7.84, extend=0.07, extra_props=EMISSIVE, uv_map=UV_HELIX_MID),
        make_ribbon("helix_b_upper", (6.80, 7.80), (7.20, 11.45), 0.80, 0.33, 7.90, extend=0.08, extra_props=EMISSIVE, uv_map=UV_HELIX_HI),
        arch_l,
        mirror_x(arch_l, "helix_arch_r"),
    ]

    # =========================================================================
    # 6. MAIN ENERGY BLADE & LANCET TIP (Y: +11.35 .. +30.02)
    # =========================================================================
    def blade_spine_uv(y0, y1):
        return all_faces_uv(uv_blade_y(y0, y1, 2, 22), SW_AQUA_EDGE, SW_TIP_EDGE)

    def blade_edge_uv(y0, y1, side="l"):
        u0, u1 = (26.5, 32.0) if side == "l" else (32.0, 37.5)
        s_sw = SW_TIP_EDGE if y0 > 24 else SW_AQUA_EDGE
        return all_faces_uv(uv_blade_y(y0, y1, u0, u1), s_sw, SW_TIP_EDGE)

    groups["main_blade"] = [
        box("blade_spine_arch", 7.64, 11.80, 7.75, 8.36, 12.50, 8.25, extra_props=EMISSIVE, uv_map=blade_spine_uv(11.80, 12.50)),
        box("blade_spine_lo",   7.48, 12.10, 7.73, 8.52, 18.25, 8.27, extra_props=EMISSIVE, uv_map=blade_spine_uv(12.10, 18.25)),
        make_ribbon("blade_edge_l_lo", (7.14, 11.35), (7.38, 18.20), 0.46, 0.34, 8.00, extend=0.05, extra_props=EMISSIVE, uv_map=blade_edge_uv(11.35, 18.20, "l")),
        make_ribbon("blade_edge_r_lo", (8.86, 11.35), (8.62, 18.20), 0.46, 0.34, 8.00, extend=0.05, extra_props=EMISSIVE, uv_map=blade_edge_uv(11.35, 18.20, "r")),
        box("blade_spine_hi",   7.50, 18.25, 7.74, 8.50, 25.25, 8.26, extra_props=EMISSIVE, uv_map=blade_spine_uv(18.25, 25.25)),
        make_ribbon("blade_edge_l_hi", (7.38, 18.22), (7.34, 25.20), 0.42, 0.34, 8.00, extend=0.02, extra_props=EMISSIVE, uv_map=blade_edge_uv(18.22, 25.20, "l")),
        make_ribbon("blade_edge_r_hi", (8.62, 18.22), (8.66, 25.20), 0.42, 0.34, 8.00, extend=0.02, extra_props=EMISSIVE, uv_map=blade_edge_uv(18.22, 25.20, "r")),
        box("blade_tip_spine",  7.62, 25.25, 7.77, 8.38, 28.45, 8.23, extra_props=EMISSIVE, uv_map=blade_spine_uv(25.25, 28.45)),
        make_ribbon("blade_tip_edge_l", (7.38, 25.18), (7.93, 29.75), 0.48, 0.32, 8.00, extend=0.03, extra_props=EMISSIVE, uv_map=blade_edge_uv(25.18, 29.75, "l")),
        make_ribbon("blade_tip_edge_r", (8.62, 25.18), (8.07, 29.75), 0.48, 0.32, 8.00, extend=0.03, extra_props=EMISSIVE, uv_map=blade_edge_uv(25.18, 29.75, "r")),
        box("blade_tip_needle", 7.89, 28.45, 7.84, 8.11, 30.02, 8.16, extra_props=EMISSIVE, uv_map=blade_spine_uv(28.45, 30.00)),
    ]

    # 7. SELECTIVE INVERTED-HULL GLOW SHELLS (hero crystal + pommel gem ONLY!)
    glow_shells = [
        make_inverted_shell("core_crystal_glow_shell", core_crys[0], 0.06, [1.5, 1.5, 6.5, 6.5]),
        make_inverted_shell("pommel_gem_glow_shell", pom_gem[0], 0.05, [1.5, 1.5, 6.5, 6.5]),
    ]

    return groups, glow_shells


def validate_spec(groups, glow_shells):
    total = 0
    for gname, items in list(groups.items()) + [("glow_outline", glow_shells)]:
        for c, _ in items:
            total += 1
            for v in c["from"] + c["to"]:
                if not (-16.0 <= v <= 32.0):
                    raise ValueError(f"Out of [-16,32] in {c['name']}: {v}")
            nz = [a for a in c["rotation"] if abs(a) > 1e-6]
            if len(nz) > 1 or (nz and abs(nz[0]) > 45.0):
                raise ValueError(f"Illegal rotation in {c['name']}: {c['rotation']}")
    print(f"Pre-flight OK: {len(groups)+1} groups, {total} cubes (all within [-16,32] & single-axis +-45 deg)")
    return total


def main():
    groups, glow_shells = build_model_spec()
    validate_spec(groups, glow_shells)

    main_b64 = "data:image/png;base64," + base64.b64encode(TEX_MAIN.read_bytes()).decode("ascii")
    blade_b64 = "data:image/png;base64," + base64.b64encode(TEX_BLADE.read_bytes()).decode("ascii")
    glow_b64 = "data:image/png;base64," + base64.b64encode(TEX_GLOW.read_bytes()).decode("ascii")

    # Decide which cubes get the dedicated translucent frosted energy blade texture vs opaque hilt texture!
    def is_frosted_energy(gname, cname):
        if gname in ("main_blade", "helix_braid"):
            return True
        if cname.startswith(("wing_main_energy", "wing_upper_energy", "wing_upper_tip", "pommel_energy")):
            return True
        return False

    with Client() as c:
        info = structured(c.tool("get_project_info", {}))
        proj_uuid = info["project"]["uuid"]
        print(f"Project: {info['project']['name']} ({proj_uuid})")

        c.tool("risky_eval", {
            "code": "(()=>{Outliner.root.slice().forEach(n=>n.remove());Texture.all.slice().forEach(t=>t.remove());Canvas.updateAll();return {cleared:true}})()"
        })

        c.tool("create_texture", {
            "name": "firefly_sword",
            "width": 128,
            "height": 128,
            "data": main_b64,
            "render_sides": "auto",
        })
        c.tool("create_texture", {
            "name": "firefly_sword_blade",
            "width": 128,
            "height": 128,
            "data": blade_b64,
            "render_sides": "auto",
        })
        c.tool("create_texture", {
            "name": "firefly_sword_glow",
            "width": 16,
            "height": 16,
            "data": glow_b64,
            "render_sides": "front",
        })

        tex_list = structured(c.tool("list_textures", {}))
        tex_items = tex_list if isinstance(tex_list, list) else tex_list.get("textures", [])
        tex_map = {t["name"]: t["uuid"] for t in tex_items}
        main_tex_id = tex_map.get("firefly_sword") or tex_map.get("firefly_sword.png")
        blade_tex_id = tex_map.get("firefly_sword_blade") or tex_map.get("firefly_sword_blade.png")
        glow_tex_id = tex_map.get("firefly_sword_glow") or tex_map.get("firefly_sword_glow.png")

        uv_queue = []
        for gname, items in groups.items():
            c.tool("add_group", {"name": gname, "origin": [8, 0, 8], "parent": "root"})
            c.tool("place_cube", {
                "group": gname,
                "texture": main_tex_id,
                "faces": True,
                "elements": [it[0] for it in items],
            })
            for cube_def, uv_map in items:
                if uv_map:
                    tid = blade_tex_id if is_frosted_energy(gname, cube_def["name"]) else main_tex_id
                    uv_queue.append((cube_def["name"], tid, uv_map))

        c.tool("add_group", {"name": "glow_outline", "origin": [8, 0, 8], "parent": "root"})
        c.tool("place_cube", {
            "group": "glow_outline",
            "texture": glow_tex_id,
            "faces": True,
            "elements": [it[0] for it in glow_shells],
        })
        for cube_def, uv_map in glow_shells:
            uv_queue.append((cube_def["name"], glow_tex_id, uv_map))

        for cname, tid, uv_map in uv_queue:
            faces_patch = {face: {"uv": coords, "texture": tid} for face, coords in uv_map.items()}
            c.tool("set_cube_uv", {"id": cname, "faces": faces_patch})

        display_slots = {
            "thirdperson_righthand": {"rotation": [0, 90, 0],      "translation": [0, 10.8, 1.8],  "scale": [0.76, 0.76, 0.76]},
            "thirdperson_lefthand":  {"rotation": [0, -90, 0],     "translation": [0, 10.8, 1.8],  "scale": [0.76, 0.76, 0.76]},
            "firstperson_righthand": {"rotation": [-12, 70, 10],   "translation": [2.2, 4.6, 0.4], "scale": [0.44, 0.44, 0.44]},
            "firstperson_lefthand":  {"rotation": [-12, -70, -10], "translation": [2.2, 4.6, 0.4], "scale": [0.44, 0.44, 0.44]},
            "gui":                   {"rotation": [0, 0, -45],     "translation": [-0.6, -0.6, 0], "scale": [0.50, 0.50, 0.50]},
            "ground":                {"rotation": [0, 0, -45],     "translation": [0, 4.8, 0],     "scale": [0.40, 0.40, 0.40]},
            "fixed":                 {"rotation": [0, 180, -45],   "translation": [0, -0.5, 0],    "scale": [0.52, 0.52, 0.52]},
            "head":                  {"rotation": [0, 0, -45],     "translation": [0, 12, 0],      "scale": [0.85, 0.85, 0.85]},
        }
        for slot, tf in display_slots.items():
            c.tool("set_display_transform", {"slot": slot, **tf})

        c.tool("risky_eval", {"code": "(()=>{Canvas.updateAllUVs();Canvas.updateAll();return {ok:true}})()"})
        after = structured(c.tool("get_project_info", {}))
        print("Finished v2 sculpted hilt build:", after["counts"])
        (PROJ_DIR / "build_meta.json").write_text(json.dumps({
            "project_uuid": proj_uuid,
            "counts": after["counts"],
            "textures": tex_map,
            "groups": {**{k: len(v) for k, v in groups.items()}, "glow_outline": len(glow_shells)},
        }, indent=2, ensure_ascii=False), encoding="utf-8")


if __name__ == "__main__":
    main()
