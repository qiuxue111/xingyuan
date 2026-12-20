#!/usr/bin/env python3
"""Generate 3 bespoke 256x256 RGBA glowing Firefly/SAM VFX textures for MC 1.21.1 NeoForge:
  1. firefly_drive.png         - Flying crescent sword-wave blade arc (for FireflyDriveEntity)
  2. firefly_phantom_sword.png - Luminous crystal phantom Firefly blade (for FireflyPhantomSwordEntity)
  3. firefly_shockring.png     - Scorched Starlight / Super Break holographic shockwave ring (for FireflyNovaEntity)
Also saves a 3-panel dark-background preview to renders/vfx_textures_preview.png for visual QA!
"""
import math
from pathlib import Path
from PIL import Image, ImageDraw

REPO_ROOT = Path(__file__).resolve().parents[3]
OUT_DIR = REPO_ROOT / "mods" / "neoforge-1.21.1" / "firefly_sword" / "src" / "main" / "resources" / "assets" / "firefly_sword" / "textures" / "entity"
PREVIEW_DIR = Path(__file__).resolve().parent.parent / "renders"
OUT_DIR.mkdir(parents=True, exist_ok=True)
PREVIEW_DIR.mkdir(parents=True, exist_ok=True)


def clamp(v, lo, hi):
    return max(lo, min(hi, v))


def smoothstep(a, b, x):
    t = clamp((x - a) / max(1e-6, b - a), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def lerp_rgb(c0, c1, t):
    t = clamp(t, 0.0, 1.0)
    return (
        int(round(c0[0] + (c1[0] - c0[0]) * t)),
        int(round(c0[1] + (c1[1] - c0[1]) * t)),
        int(round(c0[2] + (c1[2] - c0[2]) * t)),
    )


def make_drive_texture(path: Path):
    """256x256 flying crescent energy blade wave:
    Top of texture (v=0) = leading razor arc edge; Bottom (v=1) = silky feathered translucent plasma tail;
    Left/Right (u=0..1) = wingtip-to-wingtip along the curved crescent arc!
    """
    import random
    W, H = 256, 256
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    px = img.load()

    C_WHITE = (248, 255, 240)
    C_LIME  = (172, 255, 224)
    C_CYAN  = (68, 240, 228)
    C_DEEP  = (24, 150, 184)

    # Organic scattered firefly motes trailing in the wake (deterministic seed!)
    rng = random.Random(2026)
    motes = []
    for _ in range(26):
        mu = rng.uniform(0.14, 0.86)
        ms = abs(mu - 0.5) * 2.0
        vf = 0.06 + 0.62 * (ms ** 1.75)
        mv = vf + rng.uniform(0.18, 0.58) * (1.0 - 0.65 * ms)
        mr = rng.uniform(0.008, 0.018)
        motes.append((mu, mv, mr))

    for y in range(H):
        v = y / (H - 1.0)
        for x in range(W):
            u = x / (W - 1.0)
            s = abs(u - 0.5) * 2.0

            v_front = 0.06 + 0.62 * (s ** 1.75)
            thickness = 0.60 * (1.0 - 0.85 * (s ** 1.40)) + 0.06
            if v < v_front - 0.03 or v > v_front + thickness + 0.06:
                continue

            d = (v - v_front) / max(0.01, thickness)

            # Crisp glowing leading edge
            front_mask = smoothstep(-0.022, 0.030, v - v_front)

            # Silky continuous flowing plasma tail (ZERO discontinuity!)
            wave_u = u * 18.0 * math.pi
            ribbon1 = 0.5 + 0.5 * math.sin(wave_u + math.sin(v * 9.0) * 1.4)
            ribbon2 = 0.5 + 0.5 * math.sin(u * 31.0 * math.pi - v * 10.0 + 1.1)
            streak = 0.60 * ribbon1 + 0.40 * ribbon2

            # Smooth tail length modulated by streaks so wispy tendrils stream behind the crescent
            eff_end = 0.72 + 0.34 * streak
            back_mask = 1.0 - smoothstep(0.18, eff_end, d)
            back_mask = math.pow(clamp(back_mask, 0.0, 1.0), 1.35)

            tip_mask = 1.0 - smoothstep(0.84, 1.0, s)
            alpha = clamp(front_mask * back_mask * tip_mask, 0.0, 1.0)

            # Color gradient: blazing lime-white razor edge -> aqua-mint core -> translucent cyan silk wake
            if d < 0.14:
                rgb = lerp_rgb(C_WHITE, C_LIME, clamp(d / 0.14, 0.0, 1.0))
            elif d < 0.46:
                rgb = lerp_rgb(C_LIME, C_CYAN, (d - 0.14) / 0.32)
            else:
                rgb = lerp_rgb(C_CYAN, C_DEEP, clamp((d - 0.46) / 0.55, 0.0, 1.0))

            # Secondary inner glowing energy vein running parallel to the razor arc
            vein = math.exp(-((d - 0.22) / 0.065) ** 2) * (0.65 + 0.35 * ribbon1)
            rgb = lerp_rgb(rgb, C_WHITE, vein * 0.70)

            # Blend organic soft-glow firefly sparks trailing in the wake
            mote_boost = 0.0
            for mu, mv, mr in motes:
                md = math.hypot((u - mu) * 1.1, (v - mv) * 0.75)
                if md < mr * 2.2:
                    mote_boost = max(mote_boost, math.exp(-((md / mr) ** 2)))
            if mote_boost > 0.02:
                rgb = lerp_rgb(rgb, C_WHITE, clamp(mote_boost * 0.9, 0.0, 1.0))
                alpha = clamp(alpha + mote_boost * 0.72 * tip_mask, 0.0, 1.0)

            if alpha < 0.012:
                continue
            px[x, y] = (rgb[0], rgb[1], rgb[2], int(round(alpha * 255)))

    img.save(path)
    print(f"Saved -> {path}")


def make_phantom_sword_texture(path: Path):
    """256x256 texture atlas for 3D sculpted Firefly Phantom Sword entity:
      Left half  (x=0..128):  Luminous cyan-mint crystal blade gradient + glowing geometric runes (v=0 tip -> v=1 base)
      Top-right  (x=128..256, y=0..128): SAM ivory/gold/emerald winged guard & hilt trim
      Bot-right  (x=128..256, y=128..256): Soft translucent emerald outer energy halo aura
    """
    W, H = 256, 256
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    px = img.load()

    C_WHITE = (244, 255, 242)
    C_MINT  = (142, 247, 212)
    C_CYAN  = (68, 236, 224)
    C_TEAL  = (34, 178, 188)

    # Left half: Luminous crystal energy blade (x=0..127, y=0..255)
    for y in range(H):
        v = y / (H - 1.0)  # 0 = tip, 1 = hilt collar
        for x in range(128):
            u = x / 127.0
            center = 1.0 - abs(u - 0.5) * 2.0  # 1 along central ridge, 0 at sharp bevel edges
            # Bright razor edges + blazing white-mint central core spine!
            edge_glow = smoothstep(0.75, 1.0, abs(u - 0.5) * 2.0)
            core_glow = smoothstep(0.55, 1.0, center)
            tip_boost = 1.0 - smoothstep(0.0, 0.35, v)

            rgb = lerp_rgb(C_TEAL, C_CYAN, 0.45 + 0.55 * center)
            rgb = lerp_rgb(rgb, C_MINT, max(core_glow * 0.75, edge_glow * 0.65))
            rgb = lerp_rgb(rgb, C_WHITE, max(core_glow ** 2 * 0.7, tip_boost * 0.45))

            # Subtle diagonal Firefly filigree chevrons along the blade spine
            chevron = abs(((v * 14.0 + abs(u - 0.5) * 2.5) % 1.0) - 0.5)
            if chevron < 0.08 and 0.12 < v < 0.88 and center > 0.25:
                rgb = lerp_rgb(rgb, C_WHITE, 0.65)

            px[x, y] = (rgb[0], rgb[1], rgb[2], 238)

    # Top-right: SAM Hilt / Guard trim (ivory, charcoal, brushed gold, emerald gem core)
    draw = ImageDraw.Draw(img)
    # Ivory ceramic band (y=0..44)
    for y in range(0, 44):
        shade = 0.88 + 0.12 * math.sin((y / 43.0) * math.pi)
        draw.line([(128, y), (255, y)], fill=(int(238 * shade), int(244 * shade), int(248 * shade), 255))
    # Brushed gold crossguard trim (y=44..86)
    for y in range(44, 86):
        shade = 0.82 + 0.22 * math.sin(((y - 44) / 41.0) * math.pi)
        draw.line([(128, y), (255, y)], fill=(int(232 * shade), int(196 * shade), int(106 * shade), 255))
    # Glowing emerald core crystal (y=86..128)
    for y in range(86, 128):
        for x in range(128, 256):
            cx = abs((x - 192.0) / 64.0)
            cy = abs((y - 107.0) / 21.0)
            d = clamp(1.0 - max(cx, cy), 0.0, 1.0)
            rgb = lerp_rgb((42, 200, 178), (235, 255, 245), d ** 0.7)
            px[x, y] = (rgb[0], rgb[1], rgb[2], 255)

    # Bottom-right: Soft translucent energy halo aura for outer phantom sheath glow
    for y in range(128, 256):
        v = (y - 128) / 127.0
        for x in range(128, 256):
            u = (x - 128) / 127.0
            edge_fade = math.sin(u * math.pi) * math.sin(v * math.pi)
            rgb = lerp_rgb(C_CYAN, C_MINT, edge_fade)
            a = int(round(clamp(edge_fade * 0.55, 0.0, 1.0) * 255))
            px[x, y] = (rgb[0], rgb[1], rgb[2], a)

    img.save(path)
    print(f"Saved -> {path}")


def make_shockring_texture(path: Path):
    """256x256 radiant SAM Scorched Starlight / Super Break holographic shockwave ring:
    Blazing white-lime razor shockwave outer rim + cyan-mint energy band + 8-point starlight rays + inner tech runes!
    """
    W, H = 256, 256
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    px = img.load()

    C_WHITE = (248, 255, 242)
    C_LIME  = (176, 255, 224)
    C_CYAN  = (64, 242, 228)
    C_DEEP  = (24, 165, 192)

    for y in range(H):
        ny = (y - (H - 1) * 0.5) / (H * 0.5)
        for x in range(W):
            nx = (x - (W - 1) * 0.5) / (W * 0.5)
            r = math.hypot(nx, ny)
            if r > 0.99:
                continue
            ang = math.atan2(ny, nx)  # -pi..pi

            # 1. Primary blazing outer shockwave ring around r = 0.84
            ring_outer = math.exp(-((r - 0.84) / 0.055) ** 2)
            # Soft inward trailing cyan wave behind outer rim (r = 0.58..0.84)
            ring_trail = smoothstep(0.50, 0.82, r) * (1.0 - smoothstep(0.84, 0.96, r)) * 0.62

            # 2. Crisp secondary inner holographic tech-ring around r = 0.54 (segmented 8-arc SAM motif!)
            seg_wave = 0.5 + 0.5 * math.cos(ang * 8.0)
            seg_mask = smoothstep(0.18, 0.35, seg_wave)
            ring_inner = math.exp(-((r - 0.54) / 0.025) ** 2) * (0.35 + 0.65 * seg_mask)

            # 3. 8 radial Firefly starlight flare spikes cutting across the ring
            ray8 = math.pow(0.5 + 0.5 * math.cos(ang * 8.0), 14.0)
            ray_band = smoothstep(0.28, 0.52, r) * (1.0 - smoothstep(0.84, 0.98, r)) * ray8 * 0.85

            # 4. Delicate swirling plasma wisps inside ring
            wisp = 0.5 + 0.5 * math.sin(ang * 12.0 + r * 14.0)
            wisp_glow = smoothstep(0.35, 0.78, r) * (1.0 - smoothstep(0.82, 0.95, r)) * wisp * 0.25

            intensity = clamp(ring_outer * 1.05 + ring_trail + ring_inner * 0.85 + ray_band + wisp_glow, 0.0, 1.0)
            if intensity < 0.02:
                continue

            # Color mapping: hot white-lime core on ring peak & spikes -> aqua-mint -> deep cyan mist
            hot = clamp(ring_outer * 0.95 + ray_band * 0.85 + ring_inner * 0.55, 0.0, 1.0)
            if hot > 0.65:
                rgb = lerp_rgb(C_LIME, C_WHITE, (hot - 0.65) / 0.35)
            elif hot > 0.25:
                rgb = lerp_rgb(C_CYAN, C_LIME, (hot - 0.25) / 0.40)
            else:
                rgb = lerp_rgb(C_DEEP, C_CYAN, hot / 0.25)

            px[x, y] = (rgb[0], rgb[1], rgb[2], int(round(intensity * 255)))

    img.save(path)
    print(f"Saved -> {path}")


def make_preview(out_preview: Path):
    """Compose a 3-panel dark-background preview to visually inspect all 3 VFX textures."""
    t1 = Image.open(OUT_DIR / "firefly_drive.png").convert("RGBA")
    t2 = Image.open(OUT_DIR / "firefly_phantom_sword.png").convert("RGBA")
    t3 = Image.open(OUT_DIR / "firefly_shockring.png").convert("RGBA")

    W, H = 900, 340
    canvas = Image.new("RGBA", (W, H), (14, 18, 26, 255))
    draw = ImageDraw.Draw(canvas)

    panels = [
        (t1, 20, "1. Firefly Drive Wave (256x256)"),
        (t2, 322, "2. Phantom Sword Atlas (256x256)"),
        (t3, 624, "3. Scorched Shockring (256x256)"),
    ]
    for im, x0, label in panels:
        draw.rectangle([x0 - 4, 42, x0 + 260, 306], fill=(18, 24, 34, 255), outline=(74, 246, 232, 160), width=2)
        draw.text((x0, 16), label, fill=(142, 247, 212, 255))
        canvas.alpha_composite(im, (x0, 46))

    canvas.save(out_preview)
    print(f"Saved VFX preview -> {out_preview}")


def main():
    make_drive_texture(OUT_DIR / "firefly_drive.png")
    make_phantom_sword_texture(OUT_DIR / "firefly_phantom_sword.png")
    make_shockring_texture(OUT_DIR / "firefly_shockring.png")
    make_preview(PREVIEW_DIR / "vfx_textures_preview.png")


if __name__ == "__main__":
    main()
