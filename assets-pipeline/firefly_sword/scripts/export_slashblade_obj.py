#!/usr/bin/env python3
"""Export Firefly's Spring Missive 3D sword into a 100% native SlashBlade: Resharped 1.21.1
triangulated OBJ model + unified 256x256 RGBA texture atlas (including custom SAM scabbard).

SlashBlade WavefrontObject requirements verified directly from SlashBladeResharped-2.2.3-1.21.1.jar:
  - Every face MUST be a triangle (3 vertices) because BladeRenderState renders VertexFormat.Mode.TRIANGLES.
  - WavefrontObject.parseTextureCoordinate flips V as (1.0f - v), and vt regex requires decimal floats.
  - Blade lies along -X: pommel at +X (~+53), grip centered at X=0, guard around X=-36, tip at X=-291.
  - Blade flat face lies in XY plane (width along Y, thickness along Z).
  - Rendered groups:
      blade, blade_luminous
      blade_damaged, blade_damaged_luminous, blade_fragment
      sheath, sheath_luminous
      effect
      item_blade, item_blade_luminous
      item_damaged, item_damaged_luminous
      item_bladens, item_bladens_luminous
"""
import json
import math
import re
from pathlib import Path
from PIL import Image, ImageDraw

REPO_ROOT = Path(__file__).resolve().parents[3]
SRC_MODEL = REPO_ROOT / "mods" / "fabric-26.4.1-reference" / "firefly_sword" / "src" / "main" / "resources" / "assets" / "firefly_sword" / "models" / "item" / "firefly_sword.json"
TEX_DIR = REPO_ROOT / "mods" / "neoforge-1.21.1" / "firefly_sword" / "src" / "main" / "resources" / "assets" / "firefly_sword" / "textures" / "item"
OUT_DIR = REPO_ROOT / "mods" / "neoforge-1.21.1" / "firefly_sword" / "src" / "main" / "resources" / "assets" / "firefly_sword" / "model" / "named"
PREVIEW_DIR = Path(__file__).resolve().parent.parent / "renders"

OUT_DIR.mkdir(parents=True, exist_ok=True)
PREVIEW_DIR.mkdir(parents=True, exist_ok=True)

# Coordinate mapping from Firefly MC model (centered X=8, Z=8, grip Y=-5.5, tip Y=30.02)
# to SlashBlade OBJ space (pommel +X, grip X=0, tip -X ~ -291, blade width Y, thickness Z).
GRIP_Y = -5.5
SB_SCALE = 8.20


def rot_pt(pt, origin, axis, angle_deg):
    if abs(angle_deg) < 1e-6:
        return pt
    x, y, z = pt[0] - origin[0], pt[1] - origin[1], pt[2] - origin[2]
    rad = math.radians(angle_deg)
    c, s = math.cos(rad), math.sin(rad)
    if axis == "x":
        nx, ny, nz = x, y * c - z * s, y * s + z * c
    elif axis == "y":
        nx, ny, nz = x * c + z * s, y, -x * s + z * c
    else:
        nx, ny, nz = x * c - y * s, x * s + y * c, z
    return (nx + origin[0], ny + origin[1], nz + origin[2])


def rot_vec(v, axis, angle_deg):
    return rot_pt(v, (0.0, 0.0, 0.0), axis, angle_deg)


def mc_to_sb_point(pt):
    """Pure +90 deg Z rotation + scale: det = +1 (preserves outward face winding!)."""
    x, y, z = pt
    sx = -(y - GRIP_Y) * SB_SCALE
    sy = (x - 8.0) * SB_SCALE
    sz = (z - 8.0) * SB_SCALE
    return (sx, sy, sz)


def mc_to_sb_normal(n):
    nx, ny, nz = n
    return (-ny, nx, nz)


def uv_corners(uv, rot_deg):
    u0, v0, u1, v1 = [c / 16.0 for c in uv]
    pts = [(u0, v0), (u0, v1), (u1, v1), (u1, v0)]
    steps = (int(rot_deg) // 90) % 4
    if steps:
        pts = pts[-steps:] + pts[:-steps]
    return pts


def face_def(fname, x0, y0, z0, x1, y1, z1):
    if fname == "north":
        return [(x1, y1, z0), (x1, y0, z0), (x0, y0, z0), (x0, y1, z0)], (0.0, 0.0, -1.0)
    if fname == "south":
        return [(x0, y1, z1), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1)], (0.0, 0.0, 1.0)
    if fname == "west":
        return [(x0, y1, z0), (x0, y0, z0), (x0, y0, z1), (x0, y1, z1)], (-1.0, 0.0, 0.0)
    if fname == "east":
        return [(x1, y1, z1), (x1, y0, z1), (x1, y0, z0), (x1, y1, z0)], (1.0, 0.0, 0.0)
    if fname == "up":
        return [(x0, y1, z0), (x0, y1, z1), (x1, y1, z1), (x1, y1, z0)], (0.0, 1.0, 0.0)
    if fname == "down":
        return [(x0, y0, z1), (x0, y0, z0), (x1, y0, z0), (x1, y0, z1)], (0.0, -1.0, 0.0)
    raise ValueError(fname)


def build_atlas(out_png: Path):
    """Pack 4 tiles into one crisp 256x256 RGBA SlashBlade atlas:
      Q0 (0..128,   0..128)  : Hilt / guard metallic & ivory (firefly_sword.png)
      Q1 (128..256, 0..128)  : Frosted cyan-mint energy blade (firefly_sword_blade.png, alpha tuned for crisp readability)
      Q2 (0..128,   128..256): Glow core + controlled-intensity additive plasma pass for blade_luminous
      Q3 (128..256, 128..256): Custom SAM Cybernetic Energy Scabbard (ivory white, dark slate, brushed gold, cyan vents)
    """
    atlas = Image.new("RGBA", (256, 256), (0, 0, 0, 0))

    hilt = Image.open(TEX_DIR / "firefly_sword.png").convert("RGBA").resize((128, 128), Image.Resampling.NEAREST)
    blade = Image.open(TEX_DIR / "firefly_sword_blade.png").convert("RGBA").resize((128, 128), Image.Resampling.NEAREST)
    glow = Image.open(TEX_DIR / "firefly_sword_glow.png").convert("RGBA")

    # Place Q0: Hilt (exact original)
    atlas.paste(hilt, (0, 0))

    # Place Q1: Frosted energy blade (ensure solid readable alpha >= 210 where visible so SlashBlade translucent pass looks luminous even in bright daylight)
    blade_q1 = blade.copy()
    px = blade_q1.load()
    for y in range(128):
        for x in range(128):
            r, g, b, a = px[x, y]
            if a > 12:
                na = min(255, int(a * 1.15 + 32))
                px[x, y] = (r, g, b, na)
    atlas.paste(blade_q1, (128, 0))

    # Place Q2: Top half (y=128..192) = glow core scaled cleanly; Bottom half (y=192..256) = soft additive aura version of blade
    # Actually keep Q2 split cleanly:
    #   Q2a (0..64, 128..192): glow core (scaled 4x from 16x16 -> 64x64)
    #   Q2b (64..128, 128..192): controlled additive cyan-mint blade plasma (40% intensity so additive blend gives neon bloom without clipping to pure white!)
    #   Q2c (0..128, 192..256): SAM sheath luminous cyan vent strip & runes!
    glow_scaled = glow.resize((64, 64), Image.Resampling.NEAREST)
    # Attenuate glow slightly for additive renderOverridedLuminous so emerald tint shines vividly
    gpx = glow_scaled.load()
    for y in range(64):
        for x in range(64):
            r, g, b, a = gpx[x, y]
            gpx[x, y] = (int(r * 0.55), int(g * 0.85), int(b * 0.80), int(a * 0.72))
    atlas.paste(glow_scaled, (0, 128))

    blade_lum = blade.resize((64, 64), Image.Resampling.BILINEAR)
    lpx = blade_lum.load()
    for y in range(64):
        for x in range(64):
            r, g, b, a = lpx[x, y]
            # Additive blend uses SRC_ALPHA * RGB + 1 * DST, so keep alpha ~ 0.32 and saturated cyan-mint tint
            lpx[x, y] = (int(r * 0.45), int(min(255, g * 0.92)), int(min(255, b * 0.88)), int(a * 0.34))
    atlas.paste(blade_lum, (64, 128))

    # Q2c (0..128, 192..256): Luminous sheath cyan energy channel
    draw = ImageDraw.Draw(atlas)
    for y in range(192, 256):
        t = (y - 192) / 63.0
        # Soft bright core along center of vent strip
        center = 1.0 - abs(t - 0.5) * 2.0
        r = int(42 + 65 * (center ** 2))
        g = int(175 + 70 * center)
        b = int(165 + 75 * center)
        a = int(115 + 95 * center)
        draw.line([(0, y), (127, y)], fill=(r, g, b, a))
    # Segmented glowing cooling ticks along the scabbard energy rail
    for sx in range(8, 128, 16):
        draw.rectangle([sx, 198, sx + 9, 250], fill=(115, 255, 232, 225))
        draw.rectangle([sx + 2, 206, sx + 7, 242], fill=(205, 255, 248, 245))

    # Place Q3 (128..256, 128..256): Custom SAM Energy Containment Scabbard texture!
    # Palette matched directly to Firefly's Spring Missive hilt:
    #   Ivory ceramic armor: (238, 242, 245) / shaded (198, 208, 214)
    #   Charcoal SAM frame:  (40, 48, 56) / highlight (66, 78, 88)
    #   Brushed glamoth gold:(222, 188, 102) / shadow (158, 124, 52)
    #   Teal accent trim:    (64, 196, 178)
    # Sub-regions inside Q3 (128..256, 128..256):
    #   Row 128..176: Ivory armor plate with fine panel seams & bevel highlight
    for y in range(128, 176):
        t = (y - 128) / 47.0
        shade = 1.0 - 0.14 * abs(t - 0.35)
        c = (int(238 * shade), int(243 * shade), int(246 * shade), 255)
        draw.line([(128, y), (255, y)], fill=c)
    # Panel seam lines & subtle teal pin-stripe
    draw.line([(128, 132), (255, 132)], fill=(176, 190, 198, 255))
    draw.line([(128, 170), (255, 170)], fill=(156, 170, 180, 255))
    for px_line in range(148, 256, 28):
        draw.line([(px_line, 128), (px_line, 175)], fill=(170, 184, 194, 255))
        draw.line([(px_line + 1, 128), (px_line + 1, 175)], fill=(250, 253, 255, 255))

    #   Row 176..216: Dark charcoal SAM mechanical spine + cyan vent recesses
    for y in range(176, 216):
        t = (y - 176) / 39.0
        shade = 0.85 + 0.25 * (1.0 - abs(t - 0.5) * 2.0)
        c = (int(40 * shade), int(48 * shade), int(58 * shade), 255)
        draw.line([(128, y), (255, y)], fill=c)
    for vx in range(134, 252, 16):
        draw.rectangle([vx, 184, vx + 9, 208], fill=(22, 32, 40, 255))
        draw.rectangle([vx + 2, 188, vx + 7, 204], fill=(64, 224, 200, 255))

    #   Row 216..256: Brushed Glamoth gold collar, tip cap & filigree trim
    for y in range(216, 256):
        t = (y - 216) / 39.0
        hi = 1.0 - 0.28 * abs(t - 0.3)
        c = (int(228 * hi), int(192 * hi), int(104 * hi), 255)
        draw.line([(128, y), (255, y)], fill=c)
    draw.rectangle([128, 216, 255, 220], fill=(154, 118, 48, 255))
    draw.rectangle([128, 251, 255, 255], fill=(138, 102, 40, 255))
    for gx in range(136, 256, 16):
        draw.line([(gx, 222), (gx + 6, 250)], fill=(250, 228, 152, 255))

    atlas.save(out_png)
    print(f"Saved unified 256x256 SlashBlade atlas -> {out_png}")


def map_uv_to_rect(u, v, x0, y0, x1, y1, atlas_size=256.0):
    """Map local [0..1] top-left image UV into an atlas sub-rectangle,
    returning OBJ (u, v_obj) where v_obj = 1.0 - v_image so SlashBlade's (1 - v) reads v_image cleanly!"""
    # Clamp slightly inward (0.25 px) to eliminate bilinear seam bleeding across quadrant boundaries
    eps = 0.25 / atlas_size
    au = (x0 / atlas_size) + eps + u * (((x1 - x0) / atlas_size) - 2.0 * eps)
    av_img = (y0 / atlas_size) + eps + v * (((y1 - y0) / atlas_size) - 2.0 * eps)
    return (au, 1.0 - av_img)


def extract_cube_tris(el, uv_rect, transform_pt=None, transform_norm=None):
    """Convert one Blockbench JSON cube element into triangulated faces in SlashBlade space."""
    f = el["from"]
    t = el["to"]
    rot = el.get("rotation", {})
    axis = rot.get("axis", "y")
    angle = float(rot.get("angle", 0.0))
    origin = tuple(rot.get("origin", [8.0, 8.0, 8.0]))
    inverted = ((t[0] - f[0]) * (t[1] - f[1]) * (t[2] - f[2])) < 0.0

    tris = []
    for fname, fdata in el["faces"].items():
        corners, norm = face_def(fname, f[0], f[1], f[2], t[0], t[1], t[2])
        if inverted:
            norm = (-norm[0], -norm[1], -norm[2])
        rcorners = [mc_to_sb_point(rot_pt(c, origin, axis, angle)) for c in corners]
        rnorm = mc_to_sb_normal(rot_vec(norm, axis, angle))
        if transform_pt is not None:
            rcorners = [transform_pt(p) for p in rcorners]
        if transform_norm is not None:
            rnorm = transform_norm(rnorm)

        raw_uvs = uv_corners(fdata["uv"], fdata.get("rotation", 0))
        uvs = [map_uv_to_rect(u, v, *uv_rect) for (u, v) in raw_uvs]

        # Split quad (0,1,2,3) into 2 CCW triangles: (0,1,2) and (0,2,3)
        tris.append(([rcorners[0], rcorners[1], rcorners[2]], [uvs[0], uvs[1], uvs[2]], rnorm))
        tris.append(([rcorners[0], rcorners[2], rcorners[3]], [uvs[0], uvs[2], uvs[3]], rnorm))
    return tris


def make_box_tris(x0, y0, z0, x1, y1, z1, uv_rect, transform_pt=None, transform_norm=None, shrink_x0_y=1.0, shrink_x0_z=1.0):
    """Create a tapered box directly in SlashBlade space (x0 is tip end, x1 is mouth/throat end)."""
    cy = 0.5 * (y0 + y1)
    cz = 0.5 * (z0 + z1)
    hy = 0.5 * (y1 - y0)
    hz = 0.5 * (z1 - z0)

    # 8 corners: x0 (tip) optionally tapered, x1 (throat) full
    p000 = (x0, cy - hy * shrink_x0_y, cz - hz * shrink_x0_z)
    p010 = (x0, cy + hy * shrink_x0_y, cz - hz * shrink_x0_z)
    p011 = (x0, cy + hy * shrink_x0_y, cz + hz * shrink_x0_z)
    p001 = (x0, cy - hy * shrink_x0_y, cz + hz * shrink_x0_z)

    p100 = (x1, y0, z0)
    p110 = (x1, y1, z0)
    p111 = (x1, y1, z1)
    p101 = (x1, y0, z1)

    quads = [
        ([p011, p001, p101, p111], (0.0, 0.0, 1.0)),   # +Z front
        ([p110, p100, p000, p010], (0.0, 0.0, -1.0)),  # -Z back
        ([p010, p011, p111, p110], (0.0, 1.0, 0.0)),   # +Y top edge
        ([p001, p000, p100, p101], (0.0, -1.0, 0.0)),  # -Y bottom edge
        ([p010, p000, p001, p011], (-1.0, 0.0, 0.0)),  # -X tip cap
        ([p111, p101, p100, p110], (1.0, 0.0, 0.0)),   # +X throat cap
    ]
    base_uv = [(0.0, 0.0), (0.0, 1.0), (1.0, 1.0), (1.0, 0.0)]
    uvs = [map_uv_to_rect(u, v, *uv_rect) for (u, v) in base_uv]

    tris = []
    for pts, norm in quads:
        if transform_pt is not None:
            pts = [transform_pt(p) for p in pts]
        if transform_norm is not None:
            norm = transform_norm(norm)
        tris.append(([pts[0], pts[1], pts[2]], [uvs[0], uvs[1], uvs[2]], norm))
        tris.append(([pts[0], pts[2], pts[3]], [uvs[0], uvs[2], uvs[3]], norm))
    return tris


def build_sam_sheath(transform_pt=None, transform_norm=None):
    """Build sleek SAM-armor cybernetic scabbard covering X=[-300, -50] cleanly with a flared
    upper containment cradle for Firefly's signature infinity-loop blade base (zero poke-through!)."""
    IVORY = (128, 128, 256, 176)
    CARBON = (128, 176, 256, 216)
    GOLD = (128, 216, 256, 256)
    LUM_VENT = (0, 192, 128, 256)

    sheath_tris = []
    lum_tris = []

    # 1. Flared upper SAM containment cradle enclosing the figure-8 blade base (X = -152 .. -54, Y up to +-24.5)
    sheath_tris += make_box_tris(-152.0, -23.0, -5.6, -54.0, 23.0, 5.6, CARBON, transform_pt, transform_norm, shrink_x0_y=0.60, shrink_x0_z=0.90)
    # Sculpted upper & lower ivory wing-guards on the scabbard cradle
    sheath_tris += make_box_tris(-146.0, 8.0, -6.4, -60.0, 25.0, 6.4, IVORY, transform_pt, transform_norm, shrink_x0_y=0.62, shrink_x0_z=0.88)
    sheath_tris += make_box_tris(-146.0, -25.0, -6.4, -60.0, -8.0, 6.4, IVORY, transform_pt, transform_norm, shrink_x0_y=0.62, shrink_x0_z=0.88)
    # Gold throat collar (Koiguchi) matching Firefly's core bezel
    sheath_tris += make_box_tris(-62.0, -25.8, -7.0, -50.0, 25.8, 7.0, GOLD, transform_pt, transform_norm)

    # 2. Main tapered carbon chassis enclosing mid-to-tip blade (X = -286 .. -148)
    sheath_tris += make_box_tris(-286.0, -14.8, -5.1, -148.0, 14.8, 5.1, CARBON, transform_pt, transform_norm, shrink_x0_y=0.68, shrink_x0_z=0.82)
    # Upper & lower ivory SAM armor plates along main body
    sheath_tris += make_box_tris(-274.0, 4.2, -5.9, -150.0, 16.0, 5.9, IVORY, transform_pt, transform_norm, shrink_x0_y=0.72, shrink_x0_z=0.86)
    sheath_tris += make_box_tris(-274.0, -16.0, -5.9, -150.0, -4.2, 5.9, IVORY, transform_pt, transform_norm, shrink_x0_y=0.72, shrink_x0_z=0.86)

    # 3. Gold transition ring (mid-lock) & armored spear-point tip cap (Kojiri)
    sheath_tris += make_box_tris(-158.0, -17.0, -6.4, -144.0, 17.0, 6.4, GOLD, transform_pt, transform_norm)
    sheath_tris += make_box_tris(-300.0, -10.8, -4.6, -270.0, 10.8, 4.6, GOLD, transform_pt, transform_norm, shrink_x0_y=0.18, shrink_x0_z=0.35)

    # 4. Glowing SAM cyan energy rail vents on BOTH front (+Z) and back (-Z) faces
    lum_tris += make_box_tris(-268.0, -2.8, 5.15, -66.0, 2.8, 6.25, LUM_VENT, transform_pt, transform_norm, shrink_x0_y=0.62, shrink_x0_z=0.95)
    lum_tris += make_box_tris(-268.0, -2.8, -6.25, -66.0, 2.8, -5.15, LUM_VENT, transform_pt, transform_norm, shrink_x0_y=0.62, shrink_x0_z=0.95)
    # Glowing cradle energy ribs + throat emitter
    lum_tris += make_box_tris(-136.0, 16.5, -6.8, -68.0, 19.5, 6.8, LUM_VENT, transform_pt, transform_norm, shrink_x0_y=0.7, shrink_x0_z=0.95)
    lum_tris += make_box_tris(-136.0, -19.5, -6.8, -68.0, -16.5, 6.8, LUM_VENT, transform_pt, transform_norm, shrink_x0_y=0.7, shrink_x0_z=0.95)

    return sheath_tris, lum_tris


def build_charge_effect_shell():
    """Wrapped translucent shell around the blade for SlashBlade's SA charging swirl aura."""
    # Uses standard [0..1] UV so SlashBlade's scrolling creeper_armor swirl flows along the blade!
    return make_box_tris(-298.0, -16.0, -6.8, -48.0, 16.0, 6.8, (0, 0, 256, 256), shrink_x0_y=0.35, shrink_x0_z=0.45)


def make_icon_transform(scale=0.40, angle_deg=-135.0, shift_x=0.0, shift_y=0.0, shift_z=0.0):
    """Transform a SlashBlade-space blade (pommel +54 .. tip -291 along X) into a crisp
    45-degree diagonal GUI icon fitting inside [-60..+60] (bottom-left pommel -> top-right tip)!
    With angle_deg = -135: cos=-0.707, sin=-0.707 -> (-1, 0) tip maps to (+0.707, +0.707) TOP-RIGHT!"""
    x_mid = -118.5
    rad = math.radians(angle_deg)
    c, s = math.cos(rad), math.sin(rad)

    def tf_pt(p):
        px = (p[0] - x_mid) * scale
        py = p[1] * scale
        pz = p[2] * scale
        rx = px * c - py * s + shift_x
        ry = px * s + py * c + shift_y
        rz = pz + shift_z
        return (rx, ry, rz)

    def tf_norm(n):
        rx = n[0] * c - n[1] * s
        ry = n[0] * s + n[1] * c
        return (rx, ry, n[2])

    return tf_pt, tf_norm


def write_slashblade_obj(out_obj: Path, groups: dict):
    lines = [
        "# Firefly's Spring Missive (流萤·春日手信) - Native SlashBlade: Resharped 1.21.1 OBJ",
        "# Generated from exact 102-cube Firefly Sword model + SAM cybernetic scabbard",
        "",
    ]
    v_idx = 1
    vt_idx = 1
    vn_idx = 1
    tri_total = 0

    for gname, tris in groups.items():
        if not tris:
            continue
        lines.append(f"g {gname}")
        for pts, uvs, norm in tris:
            for x, y, z in pts:
                lines.append(f"v {x:.5f} {y:.5f} {z:.5f}")
            for u, v in uvs:
                lines.append(f"vt {u:.5f} {v:.5f}")
            lines.append(f"vn {norm[0]:.5f} {norm[1]:.5f} {norm[2]:.5f}")
            lines.append(
                f"f {v_idx}/{vt_idx}/{vn_idx} {v_idx+1}/{vt_idx+1}/{vn_idx} {v_idx+2}/{vt_idx+2}/{vn_idx}"
            )
            v_idx += 3
            vt_idx += 3
            vn_idx += 1
            tri_total += 1
        lines.append("")

    out_obj.write_text("\n".join(lines), encoding="utf-8")
    print(f"Wrote SlashBlade OBJ -> {out_obj} ({tri_total} triangles across {len(groups)} groups)")
    return lines


def verify_obj_against_slashblade_regex(lines):
    """Validate EVERY line against SlashBlade WavefrontObject.java's exact regexes!"""
    v_re = re.compile(r"^v( (-)?\d+(\.\d+)?){3,4} *$")
    vn_re = re.compile(r"^vn( (-)?\d+(\.\d+)?){3,4} *$")
    vt_re = re.compile(r"^vt( (-)?\d+\.\d+){2,3} *$")
    f_re = re.compile(r"^f( \d+/\d+/\d+){3} *$")
    g_re = re.compile(r"^[go]( [\w\d.]+) *$")

    bad = []
    for ln, raw in enumerate(lines, 1):
        s = raw.strip()
        if not s or s.startswith("#"):
            continue
        if s.startswith("v "):
            ok = bool(v_re.match(s))
        elif s.startswith("vn "):
            ok = bool(vn_re.match(s))
        elif s.startswith("vt "):
            ok = bool(vt_re.match(s))
        elif s.startswith("f "):
            ok = bool(f_re.match(s))
        elif s.startswith("g ") or s.startswith("o "):
            ok = bool(g_re.match(s))
        else:
            ok = False
        if not ok:
            bad.append((ln, s))
    assert not bad, f"OBJ regex validation failed on {len(bad)} lines, first: {bad[:5]}"
    print("OBJ regex audit PASSED 100% against SlashBlade WavefrontObject grammar!")


def render_preview(groups, atlas_path: Path, out_img: Path):
    """Generate a quick orthographic wireframe/shaded 3-panel visual check (Blade, Sheath, GUI Icon)."""
    atlas = Image.open(atlas_path).convert("RGBA")
    apx = atlas.load()
    W, H = 1200, 520
    img = Image.new("RGBA", (W, H), (16, 22, 30, 255))
    draw = ImageDraw.Draw(img)

    def sample_color(uvs, luminous=False):
        u = sum(p[0] for p in uvs) / 3.0
        v_img = 1.0 - (sum(p[1] for p in uvs) / 3.0)
        ix = max(0, min(255, int(u * 255)))
        iy = max(0, min(255, int(v_img * 255)))
        r, g, b, a = apx[ix, iy]
        if luminous:
            return (min(255, r + 90), min(255, g + 110), min(255, b + 100), 220)
        return (r, g, b, max(180, a))

    def draw_panel(gnames, rect, cx_world, cy_world, scale, title):
        x0, y0, x1, y1 = rect
        draw.rectangle(rect, fill=(22, 30, 42, 255), outline=(74, 246, 232, 160), width=2)
        draw.text((x0 + 12, y0 + 10), title, fill=(142, 247, 212, 255))
        pcx = 0.5 * (x0 + x1)
        pcy = 0.5 * (y0 + y1) + 12

        # Collect & painter-sort by Z
        items = []
        for gn in gnames:
            lum = "luminous" in gn
            for pts, uvs, _ in groups.get(gn, []):
                zavg = sum(p[2] for p in pts) / 3.0 + (0.2 if lum else 0.0)
                items.append((zavg, pts, uvs, lum))
        items.sort(key=lambda t: t[0])

        for _, pts, uvs, lum in items:
            poly = [(pcx + (p[0] - cx_world) * scale, pcy - (p[1] - cy_world) * scale) for p in pts]
            col = sample_color(uvs, lum)
            draw.polygon(poly, fill=col)

    draw_panel(["blade", "blade_luminous"], (20, 20, 760, 250), -118.0, 0.0, 1.95, "1. Blade + Blade Luminous (World XY: Grip=0, Tip=-291)")
    draw_panel(["blade", "blade_luminous", "sheath", "sheath_luminous"], (20, 270, 760, 500), -118.0, 0.0, 1.95, "2. Sheathed Assembly (SAM Scabbard + Firefly Hilt)")
    draw_panel(["item_blade", "item_blade_luminous"], (780, 20, 1180, 250), 0.0, 0.0, 1.45, "3. GUI Icon (item_blade)")
    draw_panel(["item_damaged", "item_damaged_luminous"], (780, 270, 1180, 500), 0.0, 0.0, 1.45, "4. Broken Icon (item_damaged)")

    img.save(out_img)
    print(f"Saved multi-panel visual verification preview -> {out_img}")


def main():
    atlas_png = OUT_DIR / "firefly_blade.png"
    out_obj = OUT_DIR / "firefly_blade.obj"
    build_atlas(atlas_png)

    src = json.loads(SRC_MODEL.read_text(encoding="utf-8"))
    elements = src["elements"]

    Q0_HILT = (0, 0, 128, 128)
    Q1_BLADE = (128, 0, 256, 128)
    Q2A_GLOW = (0, 128, 64, 192)
    Q2B_BLADE_LUM = (64, 128, 128, 192)

    hilt_els = []
    energy_els = []
    glow_els = []
    for el in elements:
        texs = {fd["texture"] for fd in el["faces"].values()}
        if "#2" in texs:
            glow_els.append(el)
        elif "#1" in texs:
            energy_els.append(el)
        else:
            hilt_els.append(el)

    # Split broken blade cleanly at Y = 11.5 (keep full hilt + winged guard + lower infinity-loop stub)
    def is_lower_stub(el):
        return max(el["from"][1], el["to"][1]) <= 11.5

    def build_blade_groups(tf_pt=None, tf_norm=None, damaged=False):
        base_tris = []
        lum_tris = []
        for el in hilt_els:
            base_tris += extract_cube_tris(el, Q0_HILT, tf_pt, tf_norm)
        for el in energy_els:
            if damaged and not is_lower_stub(el):
                continue
            base_tris += extract_cube_tris(el, Q1_BLADE, tf_pt, tf_norm)
            lum_tris += extract_cube_tris(el, Q2B_BLADE_LUM, tf_pt, tf_norm)
        for el in glow_els:
            lum_tris += extract_cube_tris(el, Q2A_GLOW, tf_pt, tf_norm)
        return base_tris, lum_tris

    blade_tris, blade_lum_tris = build_blade_groups(damaged=False)
    dmg_tris, dmg_lum_tris = build_blade_groups(damaged=True)

    # Fragment = detached upper energy blade
    frag_tris = []
    for el in energy_els:
        if not is_lower_stub(el):
            frag_tris += extract_cube_tris(el, Q1_BLADE)

    sheath_tris, sheath_lum_tris = build_sam_sheath()
    effect_tris = build_charge_effect_shell()

    # GUI / Inventory icons (45-deg diagonal: bottom-left pommel -> top-right glowing tip!)
    # Crossed display: glowing drawn Firefly Sword in front (-135 deg) + SAM Scabbard crossed behind (-45 deg)!
    icon_blade_pt, icon_blade_n = make_icon_transform(scale=0.40, angle_deg=-135.0, shift_x=0.0, shift_y=0.0, shift_z=6.0)
    icon_sheath_pt, icon_sheath_n = make_icon_transform(scale=0.35, angle_deg=-45.0, shift_x=4.0, shift_y=-4.0, shift_z=-6.0)

    ib_tris, ib_lum_tris = build_blade_groups(icon_blade_pt, icon_blade_n, damaged=False)
    is_tris, is_lum_tris = build_sam_sheath(icon_sheath_pt, icon_sheath_n)

    # No-scabbard icon = solo drawn Firefly Sword centered cleanly
    ins_pt, ins_n = make_icon_transform(scale=0.41, angle_deg=-135.0, shift_x=0.0, shift_y=0.0, shift_z=0.0)
    ins_tris, ins_lum_tris = build_blade_groups(ins_pt, ins_n, damaged=False)

    # Damaged icon = broken glowing hilt stub crossed over SAM scabbard
    idmg_tris, idmg_lum_tris = build_blade_groups(icon_blade_pt, icon_blade_n, damaged=True)

    groups = {
        "blade": blade_tris,
        "blade_luminous": blade_lum_tris,
        "blade_damaged": dmg_tris,
        "blade_damaged_luminous": dmg_lum_tris,
        "blade_fragment": frag_tris,
        "sheath": sheath_tris,
        "sheath_luminous": sheath_lum_tris,
        "effect": effect_tris,
        "item_blade": ib_tris + is_tris,
        "item_blade_luminous": ib_lum_tris + is_lum_tris,
        "item_bladens": ins_tris,
        "item_bladens_luminous": ins_lum_tris,
        "item_damaged": idmg_tris + is_tris,
        "item_damaged_luminous": idmg_lum_tris + is_lum_tris,
    }

    lines = write_slashblade_obj(out_obj, groups)
    verify_obj_against_slashblade_regex(lines)
    render_preview(groups, atlas_png, PREVIEW_DIR / "slashblade_preview.png")


if __name__ == "__main__":
    main()
