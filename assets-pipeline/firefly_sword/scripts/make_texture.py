#!/usr/bin/env python3
"""Generate crisp pixel-art textures for Firefly's Sword (v3):
1. firefly_sword.png       (128x128, opaque)      : Mecha hilt, white/gold/dark armor, vents, grip, core crystal
2. firefly_sword_blade.png (128x128, translucent) : Gradient frosted semi-transparent energy blade, helix, wing blades & pommel fin
3. firefly_sword_glow.png  (16x16, front-only)    : Selective inverted-hull glow halo palette
"""
import math
from pathlib import Path
from PIL import Image

OUT_DIR = Path(__file__).resolve().parent.parent / "textures"
OUT_DIR.mkdir(parents=True, exist_ok=True)


def lerp_rgb(c0, c1, t):
    t = max(0.0, min(1.0, t))
    return tuple(int(round(a + (b - a) * t)) for a, b in zip(c0, c1))


def stepped_ramp(stops, t, steps=16):
    t = max(0.0, min(1.0, t))
    tq = round(t * (steps - 1)) / (steps - 1) if steps > 1 else t
    for i in range(len(stops) - 1):
        t0, c0 = stops[i]
        t1, c1 = stops[i + 1]
        if t0 <= tq <= t1:
            local = (tq - t0) / (t1 - t0) if t1 > t0 else 0.0
            return lerp_rgb(c0, c1, local)
    return stops[-1][1]


def fill_rect(px, x0, y0, x1, y1, color):
    rgba = color if len(color) == 4 else (*color, 255)
    for y in range(y0, y1):
        for x in range(x0, x1):
            px[x, y] = rgba


def frost_jitter(x, y):
    """Deterministic subtle micro-frosted crystalline pixel grain in [-1, +1] (zero random blur)."""
    # Ordered Bayer-like crystalline shimmer hash
    h = ((x * 73 + y * 137) ^ (x * 17 - y * 31)) & 15
    return (h - 7.5) / 7.5  # -1.0 .. +1.0


def clamp8(v):
    return max(0, min(255, int(round(v))))


def apply_frost(rgb, alpha, x, y, lum_amp=10, alpha_amp=14):
    j = frost_jitter(x, y)
    r = clamp8(rgb[0] + j * lum_amp)
    g = clamp8(rgb[1] + j * lum_amp * 0.9)
    b = clamp8(rgb[2] + j * lum_amp * 0.8)
    a = clamp8(alpha + j * alpha_amp)
    return (r, g, b, a)


def build_textures():
    # =========================================================================
    # 1. OPAQUE HILT & MECHA ARMOR ATLAS (firefly_sword.png, 128x128, Alpha=255)
    # Kept strictly opaque so Minecraft renders mecha hilt in SOLID layer (zero sorting glitches!)
    # =========================================================================
    hilt = Image.new("RGBA", (128, 128), (34, 38, 44, 255))
    hpx = hilt.load()

    # Hero Guard Core Crystal (x=96..126, y=0..34) - crisp opaque glowing SAM core gem
    for y in range(0, 34):
        for x in range(96, 126):
            lx = x - 96
            dx = abs(lx - 14.5) / 14.5
            dy = abs(y - 16.5) / 16.5
            dist = max(dx, dy * 0.92)
            if dist > 0.86:
                col = (48, 158, 174)
            elif dist > 0.70:
                col = (80, 204, 214)
            elif dist > 0.40:
                col = (114, 228, 230)
            else:
                col = (158, 246, 242)
            hpx[x, y] = (*col, 255)
    for cy_d in (12, 22):
        for dy_ in range(-7, 8):
            yy = cy_d + dy_
            if 2 <= yy <= 31:
                span = max(0, 7 - abs(dy_))
                hpx[96 + 15 - span, yy] = (232, 255, 248, 255)
                hpx[96 + 14 + span, yy] = (232, 255, 248, 255)
                if span >= 2:
                    hpx[96 + 15 - (span - 2), yy] = (64, 178, 192, 255)
                    hpx[96 + 14 + (span - 2), yy] = (64, 178, 192, 255)
    fill_rect(hpx, 109, 15, 113, 19, (242, 255, 250))

    # White Mecha Armor Panels (x=40..68, y=66..96)
    fill_rect(hpx, 40, 66, 68, 96, (228, 231, 237))
    fill_rect(hpx, 41, 67, 67, 70, (246, 248, 252))
    fill_rect(hpx, 41, 67, 44, 95, (238, 241, 246))
    fill_rect(hpx, 41, 92, 67, 95, (182, 188, 198))
    fill_rect(hpx, 64, 67, 67, 95, (192, 198, 208))
    for x in range(40, 68):
        hpx[x, 66] = (68, 72, 80, 255)
        hpx[x, 95] = (60, 64, 72, 255)
    for y in range(66, 96):
        hpx[40, y] = (68, 72, 80, 255)
        hpx[67, y] = (60, 64, 72, 255)
    fill_rect(hpx, 44, 80, 64, 81, (142, 148, 160))
    fill_rect(hpx, 44, 81, 64, 82, (245, 247, 250))

    # Champagne-Gold Mecha Metal + Ribbed Pommel Backplate (x=70..96, y=66..96)
    fill_rect(hpx, 70, 66, 96, 96, (186, 160, 114))
    fill_rect(hpx, 72, 68, 94, 71, (226, 206, 160))
    fill_rect(hpx, 76, 68, 81, 94, (214, 192, 146))
    for rx in (74, 82, 90):
        fill_rect(hpx, rx, 68, rx + 1, 94, (148, 124, 86))
    fill_rect(hpx, 71, 92, 95, 95, (130, 108, 74))
    fill_rect(hpx, 92, 67, 95, 95, (142, 118, 82))
    for x in range(70, 96):
        hpx[x, 66] = (92, 76, 50, 255)
        hpx[x, 95] = (84, 68, 44, 255)
    for y in range(66, 96):
        hpx[70, y] = (92, 76, 50, 255)
        hpx[95, y] = (84, 68, 44, 255)

    # Dark Charcoal Mecha Armor (y=66..81) & Recessed Intake Vent w/ Cyan Micro-Slit (y=81..96)
    fill_rect(hpx, 98, 66, 126, 81, (54, 58, 65))
    fill_rect(hpx, 100, 67, 124, 69, (78, 83, 92))
    fill_rect(hpx, 100, 78, 124, 80, (36, 39, 44))
    fill_rect(hpx, 104, 72, 120, 75, (42, 45, 51))
    fill_rect(hpx, 98, 81, 126, 96, (38, 41, 47))
    fill_rect(hpx, 101, 84, 123, 93, (22, 24, 28))
    fill_rect(hpx, 108, 87, 116, 90, (82, 212, 222))
    fill_rect(hpx, 110, 88, 114, 89, (192, 252, 246))

    # Slender Grip Wrap: Front/Back double gold pinstripes (x=40..54) & Side dark panel + gold frame (x=55..68)
    fill_rect(hpx, 40, 98, 54, 126, (58, 60, 65))
    fill_rect(hpx, 40, 98, 42, 126, (188, 162, 116))
    fill_rect(hpx, 52, 98, 54, 126, (188, 162, 116))
    fill_rect(hpx, 45, 99, 46, 125, (206, 182, 134))
    fill_rect(hpx, 48, 99, 49, 125, (206, 182, 134))
    fill_rect(hpx, 46, 99, 48, 125, (38, 40, 44))
    fill_rect(hpx, 55, 98, 68, 126, (62, 64, 70))
    fill_rect(hpx, 55, 98, 58, 126, (188, 162, 116))
    fill_rect(hpx, 65, 98, 68, 126, (188, 162, 116))
    fill_rect(hpx, 58, 98, 59, 126, (40, 42, 46))
    fill_rect(hpx, 64, 98, 65, 126, (40, 42, 46))

    # Pommel back white slotted armor (x=20..38, y=98..126)
    fill_rect(hpx, 20, 98, 38, 126, (226, 230, 236))
    fill_rect(hpx, 21, 99, 37, 102, (244, 246, 250))
    fill_rect(hpx, 27, 104, 31, 120, (44, 47, 53))
    fill_rect(hpx, 28, 106, 30, 118, (26, 28, 32))
    fill_rect(hpx, 20, 98, 21, 126, (72, 76, 84))
    fill_rect(hpx, 37, 98, 38, 126, (72, 76, 84))

    # Opaque Solid Swatches (x=70..126, y=98..126)
    swatches_hilt = [
        (70, 98, (232, 236, 242)),   # white_solid
        (80, 98, (192, 166, 118)),   # gold_solid
        (90, 98, (54, 58, 64)),      # dark_solid
        (100, 98, (24, 26, 31)),     # vent_black
        (110, 98, (96, 214, 222)),   # cyan_solid
        (120, 98, (186, 246, 214)),  # mint_tip_solid
        (70, 110, (146, 238, 234)),  # glow_aqua_edge
        (80, 110, (226, 254, 216)),  # glow_tip_edge
        (90, 110, (158, 134, 92)),   # gold_dark_edge
        (100, 110, (196, 202, 212)), # white_shadow
        (110, 110, (68, 184, 196)),  # crystal_side
        (120, 110, (240, 255, 242)), # core_highlight
    ]
    for sx, sy, col in swatches_hilt:
        fill_rect(hpx, sx, sy, sx + 8, sy + 8, col)

    hilt.save(OUT_DIR / "firefly_sword.png")
    print("Saved opaque hilt atlas: firefly_sword.png (128x128)")

    # =========================================================================
    # 2. TRANSLUCENT FROSTED-CRYSTAL ENERGY BLADE ATLAS (firefly_sword_blade.png, 128x128)
    # Dedicated translucent texture (Minecraft 26.1+ sprite alpha / force_translucent):
    # - Luminous inner filigree veins: crisp Alpha ~245-255 (always legible!)
    # - Frosted crystalline body: smooth vertical + edge alpha gradient (220 at base -> 165 mid -> 135 frosted tip/edges)
    # - Micro-frosted ordered crystalline grain for authentic frosted-glass look without blur!
    # =========================================================================
    blade = Image.new("RGBA", (128, 128), (110, 225, 228, 180))
    bpx = blade.load()

    BLADE_STOPS = [
        (0.00, (232, 255, 212)),
        (0.18, (192, 248, 210)),
        (0.45, (128, 228, 228)),
        (0.75, (96, 210, 220)),
        (1.00, (80, 196, 212)),
    ]
    EDGE_STOPS = [
        (0.00, (245, 255, 232)),
        (0.22, (212, 252, 226)),
        (0.55, (158, 244, 238)),
        (1.00, (128, 230, 234)),
    ]
    VEIN_BRIGHT = (238, 255, 232)
    VEIN_SOFT = (188, 248, 238)
    VEIN_CORE = (250, 255, 244)
    AQUA_DEEP = (64, 170, 188)

    # ZONE A1: Main Blade Spine / Broad Face (x=0..24, y=0..96)
    # Base (y=95): Alpha ~218 -> Mid (y=48): Alpha ~185 -> Tip (y=0): Alpha ~150; frosted crystal grain!
    for y in range(0, 96):
        t = y / 95.0  # 0=tip, 1=base
        base = stepped_ramp(BLADE_STOPS, t, steps=14)
        edge = stepped_ramp(EDGE_STOPS, t, steps=14)
        inner_depth = lerp_rgb(base, AQUA_DEEP, 0.18 if t > 0.2 else 0.08)
        base_alpha = 152 + 66 * t  # 152 near tip -> 218 near base!
        for x in range(0, 24):
            dx = abs(x - 11.5)
            if dx >= 9.5:
                col, a = edge, base_alpha - 22
            elif dx >= 7.0:
                col, a = lerp_rgb(base, edge, 0.45), base_alpha - 10
            elif dx <= 2.5:
                col, a = lerp_rgb(base, VEIN_SOFT, 0.30), base_alpha + 14
            else:
                col, a = (inner_depth if dx > 4.5 else base), base_alpha
            bpx[x, y] = apply_frost(col, a, x, y, lum_amp=11, alpha_amp=14)

    # Crisp luminous interlaced filigree veins (high alpha 242-255 so veins gleam inside frosted glass!)
    for y in range(4, 93):
        t = y / 95.0
        vein_c = VEIN_CORE if t < 0.25 else VEIN_BRIGHT
        wave1 = 11.5 + 7.2 * math.sin((y - 6) * 0.145)
        wave2 = 11.5 - 7.2 * math.sin((y - 6) * 0.145)
        inner_w = 11.5 + 3.4 * math.sin((y - 12) * 0.19)
        inner_w2 = 11.5 - 3.4 * math.sin((y - 12) * 0.19)
        for wx, vc, va in [(wave1, vein_c, 252), (wave2, vein_c, 252), (inner_w, VEIN_SOFT, 232), (inner_w2, VEIN_SOFT, 232)]:
            ix = int(round(wx))
            if 1 <= ix <= 22:
                bpx[ix, y] = (*vc, va)
        if y < 38:
            bpx[11, y] = (*VEIN_CORE, 255)
            bpx[12, y] = (*VEIN_CORE, 255)

    for mx, my in [(7, 18), (16, 24), (9, 36), (14, 44), (6, 52), (17, 61), (10, 70), (13, 81), (8, 86)]:
        bpx[mx, my] = (255, 255, 248, 255)

    # ZONE A2: Frosted Beveled Outer Edge Strip (x=26..38, y=0..96)
    # More translucent toward outer cutting edge (Alpha ~118..178) -> genuine glowing translucent glass edge!
    for y in range(0, 96):
        t = y / 95.0
        edge = stepped_ramp(EDGE_STOPS, t, steps=14)
        mid = stepped_ramp(BLADE_STOPS, t, steps=14)
        edge_a = 122 + 54 * t  # 122 at tip edge -> 176 at lower edge
        for x in range(26, 38):
            lx = x - 26
            if lx in (0, 1, 10, 11):
                col = lerp_rgb(edge, (250, 255, 244), 0.40)
                a = edge_a + 18  # luminous frosted glass bevel highlight along razor edge
            elif lx in (5, 6):
                col = VEIN_BRIGHT if (y % 7 < 4) else edge
                a = 225 if (y % 7 < 4) else edge_a
            else:
                col = mid if lx in (3, 4, 7, 8) else edge
                a = edge_a - 8
            bpx[x, y] = apply_frost(col, a, x, y, lum_amp=12, alpha_amp=15)

    # ZONE B: Double-Helix Frosted Energy Ribbon (x=40..60, y=0..64)
    # Higher opacity near guard (Alpha ~230) gently fading up to ~195 near blade merge!
    for y in range(0, 64):
        t = y / 63.0  # 0=upper, 1=lower near guard
        rib_base = lerp_rgb((116, 230, 232), (84, 204, 216), t)
        rib_rim = lerp_rgb((174, 248, 244), (132, 234, 236), t)
        rib_edge = (60, 170, 190)
        rib_a = 192 + 38 * t
        for x in range(40, 60):
            lx = x - 40
            if lx in (0, 19):
                bpx[x, y] = (*rib_edge, clamp8(rib_a + 18))
            elif lx in (1, 2, 17, 18):
                bpx[x, y] = apply_frost(rib_rim, rib_a + 12, x, y, 8, 10)
            elif lx in (9, 10):
                bpx[x, y] = (*VEIN_BRIGHT, 252)
            elif lx in (8, 11):
                bpx[x, y] = (*VEIN_SOFT, 232)
            else:
                bpx[x, y] = apply_frost(rib_base, rib_a, x, y, 10, 12)
    for cy in (12, 28, 44, 56):
        for off in range(0, 5):
            if 0 <= cy + off < 64:
                bpx[45 + off, cy + off] = (*VEIN_BRIGHT, 250)
                bpx[54 - off, cy + off] = (*VEIN_BRIGHT, 250)

    # ZONE C1: Main Guard Energy Wing (x=62..94, y=0..24) - frosted gradient from base (225) to outer tip (135)!
    for x in range(62, 94):
        t = (x - 62) / 31.0  # 0=outer tip, 1=inner base
        base = stepped_ramp([
            (0.0, (226, 254, 228)),
            (0.26, (152, 240, 236)),
            (0.65, (100, 216, 224)),
            (1.0, (74, 190, 206)),
        ], t, steps=8)
        rim = lerp_rgb(base, (246, 255, 246), 0.45)
        wa = 136 + 88 * t
        for y in range(0, 24):
            if y in (0, 1, 22, 23):
                bpx[x, y] = apply_frost(rim, wa + 22, x, y, 8, 10)
            elif y in (11, 12):
                bpx[x, y] = (*VEIN_BRIGHT, 250)
            elif y in (10, 13):
                bpx[x, y] = (*VEIN_SOFT, 225)
            else:
                bpx[x, y] = apply_frost(base, wa, x, y, 11, 14)

    # ZONE C2: Upper Petal Energy Wing (x=62..94, y=26..58) - frosted gradient from base (220) to tip (135)!
    for y in range(26, 58):
        t = (y - 26) / 31.0  # 0=tip, 1=base
        base = stepped_ramp([
            (0.0, (218, 254, 230)),
            (0.35, (136, 236, 234)),
            (1.0, (78, 196, 210)),
        ], t, steps=7)
        rim = lerp_rgb(base, (242, 255, 246), 0.45)
        pa = 138 + 82 * t
        for x in range(62, 94):
            lx = x - 62
            if lx in (0, 1, 30, 31):
                bpx[x, y] = apply_frost(rim, pa + 20, x, y, 8, 10)
            elif lx in (15, 16):
                bpx[x, y] = (*VEIN_BRIGHT, 248)
            else:
                bpx[x, y] = apply_frost(base, pa, x, y, 11, 14)

    # ZONE C4: Pommel Energy Spear-Fin (x=96..126, y=36..62) - frosted gradient top(220) -> bottom tip(145)!
    for y in range(36, 62):
        t = (y - 36) / 25.0  # 0=top near armor, 1=bottom tip
        base = lerp_rgb((88, 210, 220), (212, 254, 234), t)
        fa = 220 - 72 * t
        for x in range(96, 126):
            lx = x - 96
            if lx in (14, 15):
                bpx[x, y] = (*VEIN_BRIGHT, 250)
            elif lx in (0, 1, 28, 29):
                bpx[x, y] = apply_frost(lerp_rgb(base, (242, 255, 246), 0.40), fa + 18, x, y, 8, 10)
            else:
                bpx[x, y] = apply_frost(base, fa, x, y, 10, 13)

    # Frosted translucent side swatches on blade atlas (x=70..126, y=98..126)
    swatches_blade = [
        (110, 98,  (102, 218, 226, 200)),  # cyan_frosted
        (120, 98,  (196, 250, 220, 150)),  # mint_tip_frosted
        (70, 110,  (148, 240, 236, 185)),  # glow_aqua_edge_frosted
        (80, 110,  (228, 255, 220, 148)),  # glow_tip_edge_frosted
    ]
    for sx, sy, rgba in swatches_blade:
        for yy in range(sy, sy + 8):
            for xx in range(sx, sx + 8):
                bpx[xx, yy] = apply_frost(rgba[:3], rgba[3], xx, yy, 9, 12)

    blade.save(OUT_DIR / "firefly_sword_blade.png")
    print("Saved translucent frosted blade atlas: firefly_sword_blade.png (128x128)")

    # =========================================================================
    # 3. SELECTIVE INVERTED-HULL GLOW PALETTE (firefly_sword_glow.png, 16x16)
    # =========================================================================
    glow = Image.new("RGBA", (16, 16), (138, 244, 238, 255))
    gpx = glow.load()
    fill_rect(gpx, 0, 0, 8, 8, (148, 248, 240))
    fill_rect(gpx, 8, 0, 16, 8, (216, 254, 220))
    fill_rect(gpx, 0, 8, 8, 16, (94, 224, 228))
    fill_rect(gpx, 8, 8, 16, 16, (240, 255, 244))
    glow.save(OUT_DIR / "firefly_sword_glow.png")
    print("Saved glow outline palette: firefly_sword_glow.png (16x16)")


if __name__ == "__main__":
    build_textures()
