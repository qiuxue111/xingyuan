"""Generate razor-clear 64x64 Minecraft GUI icons for both Firefly Swords directly from
the actual 3D Firefly Sword render (full_front.png), proportioned heroically to fill the
entire 16x16 inventory slot diagonally with luminous bloom, crisp dark-teal contrast rim,
and distinct overdrive starlight aura for the upgraded Resonant sword!
"""
import math
from pathlib import Path
from PIL import Image, ImageDraw, ImageEnhance, ImageFilter

REPO_ROOT = Path(__file__).resolve().parents[3]
SRC_RENDER = REPO_ROOT / "showcase" / "firefly_sword_front.png"
OUT_DIR = REPO_ROOT / "mods" / "neoforge-1.21.1" / "firefly_sword" / "src" / "main" / "resources" / "assets" / "firefly_sword" / "textures" / "item"
PREVIEW_DIR = Path(__file__).resolve().parent.parent / "renders"


def make_sword_gui_icon(out_path: Path, tier: int):
    """tier: 0 = Base, 1 = Starlight Overdrive, 2 = Final Form (Scorched Star Apocalypse)."""
    src = Image.open(SRC_RENDER).convert("RGBA")
    bbox = src.getbbox()
    cropped = src.crop(bbox)
    cw, ch = cropped.size

    # Slightly broaden width (1.58x; 1.65x for Ultimate) so the signature braided double-helix & crossguard wings
    # stay bold and unmistakably legible even when viewed inside a 16x16 Minecraft inventory slot!
    hero_w = int(round(cw * (1.66 if tier == 2 else 1.58)))
    hero_h = ch
    hero = cropped.resize((hero_w, hero_h), Image.Resampling.LANCZOS)

    # Boost contrast & color vibrancy slightly so hilt details & glowing cyan blade pop clearly
    r, g, b, a = hero.split()
    rgb = Image.merge("RGB", (r, g, b))
    rgb = ImageEnhance.Contrast(rgb).enhance(1.24 if tier == 2 else 1.18)
    rgb = ImageEnhance.Color(rgb).enhance(1.30 if tier == 2 else 1.22)
    rgb = ImageEnhance.Brightness(rgb).enhance(1.16 if tier == 2 else 1.10)
    # Slightly strengthen blade alpha so translucent tips stay vivid against dark grey MC slots
    a = a.point(lambda v: 0 if v < 12 else min(255, int(v * (1.48 if tier == 2 else 1.38) + (46 if tier == 2 else 38))))
    hero = Image.merge("RGBA", (*rgb.split(), a))

    # Place onto oversized square canvas before -45 deg diagonal rotation (pommel bottom-left -> tip top-right)
    pad = int(max(hero_w, hero_h) * 1.35)
    stage = Image.new("RGBA", (pad, pad), (0, 0, 0, 0))
    stage.paste(hero, ((pad - hero_w) // 2, (pad - hero_h) // 2), hero)

    # Rotate -45 degrees (clockwise 45 deg -> vertical up becomes top-right!)
    rot = stage.rotate(-45.0, resample=Image.Resampling.BICUBIC, expand=True)
    rbbox = rot.getbbox()
    rot_crop = rot.crop(rbbox)

    # Scale cleanly onto 64x64 canvas with tight 2px margin -> fills ~94% of the diagonal slot!
    SIZE = 64
    target = 60
    rw, rh = rot_crop.size
    scale = min(target / rw, target / rh)
    nw = max(1, int(round(rw * scale)))
    nh = max(1, int(round(rh * scale)))
    sword_64 = rot_crop.resize((nw, nh), Image.Resampling.LANCZOS)

    # Place centered on 64x64 transparent layer
    sword_layer = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    ox = (SIZE - nw) // 2
    oy = (SIZE - nh) // 2
    sword_layer.paste(sword_64, (ox, oy), sword_64)

    # 1. Soft outer luminous glow aura behind the sword (plus celestial eclipse ring for tier == 2!)
    alpha_mask = sword_layer.split()[3]
    glow_blur_wide = alpha_mask.filter(ImageFilter.GaussianBlur(radius=5.2 if tier == 2 else (4.5 if tier == 1 else 3.2)))
    glow_blur_tight = alpha_mask.filter(ImageFilter.GaussianBlur(radius=1.8 if tier == 2 else 1.6))

    canvas = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    cpx = canvas.load()
    gw = glow_blur_wide.load()
    gt = glow_blur_tight.load()

    for y in range(SIZE):
        for x in range(SIZE):
            w_val = gw[x, y] / 255.0
            t_val = gt[x, y] / 255.0
            diag = ((x / 63.0) + (1.0 - y / 63.0)) * 0.5

            ring_add = 0.0
            if tier == 2:
                # Celestial golden-blue solar eclipse halo ring centered behind the crossguard/helix!
                rcx, rcy = 31.0, 33.0
                dist = math.hypot(x - rcx, y - rcy)
                ring_add = math.exp(-((dist - 19.5) / 1.9) ** 2) * 0.85
                inner_corona = math.exp(-((dist - 14.0) / 5.5) ** 2) * 0.35
                ring_add = max(ring_add, inner_corona)

            if w_val <= 0.01 and t_val <= 0.01 and ring_add <= 0.02:
                continue

            if tier == 2:
                # Supernova Blue-White + Radiant Star-Gold outer corona!
                gold_mix = max(0.0, 1.0 - abs(diag - 0.38) * 2.6) * 0.65 + ring_add * 0.45
                gold_mix = min(1.0, gold_mix)
                base_r = int(85 + (255 - 85) * gold_mix)
                base_g = int(218 + (236 - 218) * gold_mix)
                base_b = int(255 + (152 - 255) * gold_mix)
                a_out = min(235, int(w_val * 150 + t_val * 155 + ring_add * 175))
            elif tier == 1:
                base_r = int(86 + 110 * max(0.0, 1.0 - abs(diag - 0.34) * 3.5))
                base_g = int(218 + 34 * diag)
                base_b = int(255 - 45 * max(0.0, 1.0 - abs(diag - 0.34) * 3.5))
                a_out = min(215, int((w_val * 135 + t_val * 145)))
            else:
                base_r = int(68 + 70 * diag)
                base_g = int(215 + 32 * diag)
                base_b = 255
                a_out = min(175, int((w_val * 105 + t_val * 120)))
            cpx[x, y] = (min(255, base_r), min(255, base_g), min(255, base_b), a_out)

    # 2. Crisp subtle dark-teal micro-contour (1px) around solid silhouette for high readability on bright slots too
    contour_mask = alpha_mask.filter(ImageFilter.MaxFilter(3))
    contour = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    c_px = contour.load()
    cm = contour_mask.load()
    am = alpha_mask.load()
    for y in range(SIZE):
        for x in range(SIZE):
            edge = max(0, cm[x, y] - am[x, y])
            if edge > 25:
                c_px[x, y] = (14, 42, 76, min(185, int(edge * 0.78)))
    canvas.alpha_composite(contour)

    # 3. Composite our crisp bright sword silhouette on top!
    canvas.alpha_composite(sword_layer)

    # 4. Starlight glints for upgraded & Ultimate swords
    if tier >= 1:
        glint = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
        gpx = glint.load()
        stars = [
            (22, 42, 9.0 if tier == 2 else 7.5, (255, 240, 165)),  # Golden-white core glint at SAM crossguard
            (52, 12, 8.5 if tier == 2 else 6.5, (235, 252, 255)),  # Ice-white glint near sword tip
            (37, 27, 5.5 if tier == 2 else 4.5, (180, 240, 255)),  # Cyan-blue sparkle along helix
        ]
        if tier == 2:
            stars.append((14, 24, 5.0, (140, 224, 255)))  # Left eclipse wing glint
            stars.append((44, 48, 5.0, (255, 232, 155)))  # Right eclipse wing glint
        for sx, sy, sr, col in stars:
            for y in range(max(0, int(sy - sr - 2)), min(SIZE, int(sy + sr + 3))):
                for x in range(max(0, int(sx - sr - 2)), min(SIZE, int(sx + sr + 3))):
                    dx, dy = abs(x - sx), abs(y - sy)
                    r_dist = math.hypot(dx, dy)
                    core = math.exp(-((r_dist / (sr * 0.25)) ** 2))
                    sh = math.exp(-((dy / 0.85) ** 2)) * math.exp(-((dx / (sr * 0.78)) ** 2))
                    sv = math.exp(-((dx / 0.85) ** 2)) * math.exp(-((dy / (sr * 0.78)) ** 2))
                    val = min(1.0, core * 0.98 + (sh + sv) * 0.88)
                    a_s = int(round(val * 245))
                    if a_s > 6:
                        old = gpx[x, y]
                        if a_s > old[3]:
                            gpx[x, y] = (col[0], col[1], col[2], a_s)
        canvas.alpha_composite(glint)

    canvas.save(out_path)
    print(f"Saved GUI icon -> {out_path}")


def make_slot_preview():
    im1 = Image.open(OUT_DIR / "firefly_sword_gui.png").convert("RGBA")
    im2 = Image.open(OUT_DIR / "firefly_sword_resonant_gui.png").convert("RGBA")
    im3 = Image.open(OUT_DIR / "firefly_sword_ultimate_gui.png").convert("RGBA")

    W, H = 760, 290
    bg = Image.new("RGBA", (W, H), (30, 32, 38, 255))
    draw = ImageDraw.Draw(bg)
    draw.text((20, 12), "Simulated MC Inventory Slots (Top: 4x Zoom | Bottom: Actual 32px / 48px)", fill=(160, 232, 255, 255))

    items = [
        (im1, "1. Base Firefly Sword"),
        (im2, "2. Starlight Overdrive"),
        (im3, "3. FINAL: Scorched Star Apocalypse"),
    ]
    for idx, (im, label) in enumerate(items):
        bx = 28 + idx * 244
        draw.rectangle([bx - 4, 42, bx + 132, 178], fill=(55, 55, 55, 255), outline=(255, 255, 255, 200))
        draw.rectangle([bx, 46, bx + 128, 174], fill=(139, 139, 139, 255))
        bg.alpha_composite(im.resize((128, 128), Image.Resampling.NEAREST), (bx, 46))
        draw.text((bx, 184), label, fill=(220, 245, 255, 255))

        for s_idx, sz in enumerate([32, 48]):
            sx = bx + s_idx * 68
            sy = 212
            draw.rectangle([sx - 2, sy - 2, sx + sz + 2, sy + sz + 2], fill=(55, 55, 55, 255), outline=(220, 220, 220, 180))
            draw.rectangle([sx, sy, sx + sz, sy + sz], fill=(139, 139, 139, 255))
            bg.alpha_composite(im.resize((sz, sz), Image.Resampling.LANCZOS), (sx, sy))

    out_p = PREVIEW_DIR / "gui_icons_preview.png"
    bg.save(out_p)
    print(f"Saved slot preview -> {out_p}")


if __name__ == "__main__":
    make_sword_gui_icon(OUT_DIR / "firefly_sword_gui.png", tier=0)
    make_sword_gui_icon(OUT_DIR / "firefly_sword_resonant_gui.png", tier=1)
    make_sword_gui_icon(OUT_DIR / "firefly_sword_ultimate_gui.png", tier=2)
    make_slot_preview()
