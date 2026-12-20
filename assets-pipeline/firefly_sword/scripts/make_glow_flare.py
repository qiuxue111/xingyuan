"""Generate pure optical Gaussian bloom + delicate 4-point starlight lens flare sprite
for Firefly Sword v2.5.0 additive glow passes (guaranteed zero border cutoff!).
"""
import math
from pathlib import Path
from PIL import Image, ImageDraw

REPO_ROOT = Path(__file__).resolve().parents[3]
OUT_DIR = REPO_ROOT / "mods" / "neoforge-1.21.1" / "firefly_sword" / "src" / "main" / "resources" / "assets" / "firefly_sword" / "textures" / "entity"
PREVIEW_DIR = Path(__file__).resolve().parent.parent / "renders"
OUT_DIR.mkdir(parents=True, exist_ok=True)
PREVIEW_DIR.mkdir(parents=True, exist_ok=True)


def clamp(v, lo=0.0, hi=1.0):
    return max(lo, min(hi, v))


def smoothstep(e0, e1, x):
    t = clamp((x - e0) / (e1 - e0))
    return t * t * (3.0 - 2.0 * t)


def make_soft_orb(path: Path):
    """256x256 pure radial Gaussian soft light orb (100% seamless zero border!).
    Used with additive blending (SRC_ALPHA, ONE) + bilinear blur for soft volumetric bloom halos.
    """
    W, H = 256, 256
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    px = img.load()
    for y in range(H):
        ny = (y - (H - 1) * 0.5) / (H * 0.5)
        for x in range(W):
            nx = (x - (W - 1) * 0.5) / (W * 0.5)
            r = math.hypot(nx, ny)
            if r >= 0.96:
                continue
            # Pure smooth optical Gaussian bloom (no flat plateau, silky exponential falloff)
            core = math.exp(-((r / 0.22) ** 2)) * 0.58
            mid  = math.exp(-((r / 0.48) ** 2)) * 0.34
            wide = math.exp(-((r / 0.72) ** 2)) * 0.14
            # Smooth zero-clamping envelope so alpha hits exact 0 well before texture boundary
            edge = 1.0 - smoothstep(0.62, 0.94, r)
            val = clamp((core + mid + wide) * edge, 0.0, 1.0)
            a = int(round(val * 255))
            if a > 0:
                px[x, y] = (255, 255, 255, a)
    img.save(path)
    print(f"Saved -> {path}")


def make_star_flare(path: Path):
    """256x256 anime optical 4-point diffraction starlight flare + radial halo (zero border!)."""
    W, H = 256, 256
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    px = img.load()
    for y in range(H):
        ny = (y - (H - 1) * 0.5) / (H * 0.5)
        for x in range(W):
            nx = (x - (W - 1) * 0.5) / (W * 0.5)
            r = math.hypot(nx, ny)
            if r >= 0.96:
                continue
            ax, ay = abs(nx), abs(ny)
            # Soft spherical bloom core
            core = math.exp(-((r / 0.13) ** 2)) * 1.1
            halo = math.exp(-((r / 0.36) ** 2)) * 0.42

            # Razor-thin long horizontal & vertical optical diffraction spikes
            spike_h = math.exp(-((ay / 0.024) ** 2)) * math.exp(-((ax / 0.52) ** 2)) * 0.95
            spike_v = math.exp(-((ax / 0.024) ** 2)) * math.exp(-((ay / 0.52) ** 2)) * 0.95
            # Subtle secondary 45-deg diamond glint
            d1 = abs(nx + ny) * 0.7071
            d2 = abs(nx - ny) * 0.7071
            diag1 = math.exp(-((d1 / 0.022) ** 2)) * math.exp(-((d2 / 0.28) ** 2)) * 0.45
            diag2 = math.exp(-((d2 / 0.022) ** 2)) * math.exp(-((d1 / 0.28) ** 2)) * 0.45

            edge = 1.0 - smoothstep(0.68, 0.95, r)
            val = clamp((core + halo + spike_h + spike_v + diag1 + diag2) * edge, 0.0, 1.0)
            a = int(round(val * 255))
            if a > 0:
                px[x, y] = (255, 255, 255, a)
    img.save(path)
    print(f"Saved -> {path}")


def make_preview():
    orb = Image.open(OUT_DIR / "firefly_glow_orb.png").convert("RGBA")
    star = Image.open(OUT_DIR / "firefly_star_flare.png").convert("RGBA")

    # Tint preview onto dark night sky to simulate cyan-mint additive bloom
    def tint(im, rgb):
        out = Image.new("RGBA", im.size, (0, 0, 0, 0))
        sp = im.load()
        dp = out.load()
        for y in range(im.height):
            for x in range(im.width):
                _, _, _, a = sp[x, y]
                if a:
                    # Bright core shifts toward pure white like real bloom!
                    f = (a / 255.0) ** 2.0
                    r = int(rgb[0] + (255 - rgb[0]) * f)
                    g = int(rgb[1] + (255 - rgb[1]) * f)
                    b = int(rgb[2] + (255 - rgb[2]) * f)
                    dp[x, y] = (r, g, b, a)
        return out

    canvas = Image.new("RGBA", (600, 320), (10, 14, 22, 255))
    draw = ImageDraw.Draw(canvas)
    draw.text((20, 14), "1. Soft Bloom Orb (Additive)", fill=(142, 247, 212, 255))
    draw.text((320, 14), "2. Starlight Flare (Additive)", fill=(142, 247, 212, 255))
    canvas.alpha_composite(tint(orb, (56, 238, 224)), (20, 42))
    canvas.alpha_composite(tint(star, (118, 252, 224)), (320, 42))
    out_p = PREVIEW_DIR / "glow_flares_preview.png"
    canvas.save(out_p)
    print(f"Saved preview -> {out_p}")


if __name__ == "__main__":
    make_soft_orb(OUT_DIR / "firefly_glow_orb.png")
    make_star_flare(OUT_DIR / "firefly_star_flare.png")
    make_preview()
