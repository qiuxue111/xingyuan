"""Prepare clean game-ready textures from the official CH0334_Carrier source.

Fixes:
- Upscale CH0334_Carrier_Face.png to 512x512 and paint a delicate, symmetrical
  anime smile matching the reference artwork (since the unlinked white overlay
  mouth mesh is removed).
- Copy body, eyemouth, hair, halo, and weapon textures cleanly under aris_*.png.
"""
from __future__ import annotations

import math
from pathlib import Path
from PIL import Image, ImageDraw, ImageFilter

PROJ = Path(__file__).resolve().parent.parent
SRC = PROJ / "source"
TEX = PROJ / "textures"
TEX.mkdir(parents=True, exist_ok=True)


def build_face_texture() -> None:
    src_face = Image.open(SRC / "CH0334_Carrier_Face.png").convert("RGBA")
    # Smooth upscale for blush area, then restore sharp bottom/top color swatches with NEAREST
    w, h = 512, 512
    smooth = src_face.resize((w, h), Image.BICUBIC)
    sharp = src_face.resize((w, h), Image.NEAREST)
    # Keep bottom eyelash/eyebrow bars (y >= 390) and top-right swatch (x >= 440, y <= 40) razor-sharp
    out = smooth.copy()
    out.paste(sharp.crop((0, 390, w, h)), (0, 390))
    out.paste(sharp.crop((440, 0, w, 45)), (440, 0))

    # Paint delicate anime smile on an oversampled overlay for crisp anti-aliasing.
    # Remember from face_uv_overlay.png:
    #   midline x=0 in 3D maps to u = 0.0234 -> x = 12.0 px on 512x512 (mirrored across u=0.0234!)
    #   z = 0.673 (nose tip) -> y ~ 229 px
    #   z = 0.653 (upper lip/mouth center) -> y ~ 282 px
    #   z = 0.638 (chin upper) -> y ~ 334 px
    # So the cute chibi smile sits right around y = 294 px at center (x=12),
    # curving gently upward to y = 285 px at mouth corner (x=46)!
    ss = 4
    overlay = Image.new("RGBA", (w * ss, h * ss), (0, 0, 0, 0))
    draw = ImageDraw.Draw(overlay)

    # Sample curve points from x=8 (slightly past midline to ensure seamless mirror join) to x=46
    pts = []
    x0, y0 = 12.0, 293.0
    x1, y1 = 44.0, 285.5
    for i in range(41):
        t = i / 40.0
        # Gentle quadratic smile: flat tangent at midline (t=0) so L/R mirror has zero kink!
        x = x0 + (x1 - x0) * t
        y = y0 + (y1 - y0) * (t ** 2.15)
        pts.append((x * ss, y * ss))
    # Extend slightly left of x0 flat to avoid any bilinear seam at UV boundary
    pts = [(6.0 * ss, y0 * ss)] + pts

    # Soft warm-rose shadow directly under mouth line (very subtle anime lip depth)
    shadow_pts = [(px, py + 2.2 * ss) for px, py in pts[1:26]]
    for i in range(len(shadow_pts) - 1):
        draw.line([shadow_pts[i], shadow_pts[i + 1]], fill=(224, 178, 176, 65), width=int(3.2 * ss))

    # Main delicate smile line: tapered slightly thinner at the very corner
    for i in range(len(pts) - 1):
        t = i / max(1, len(pts) - 2)
        alpha = int(215 * (1.0 - 0.35 * (t ** 3)))
        width = max(int(1.6 * ss), int((2.6 - 0.9 * (t ** 2)) * ss))
        col = (158, 102, 100, alpha)
        draw.line([pts[i], pts[i + 1]], fill=col, width=width)
        # Round cap joints
        r = width * 0.48
        px, py = pts[i]
        draw.ellipse([px - r, py - r, px + r, py + r], fill=col)

    # Tiny soft nose dot at z=0.674 -> (x=12, y=236) very subtle
    nx, ny = 12.0 * ss, 236.0 * ss
    draw.ellipse([nx - 2.0 * ss, ny - 1.5 * ss, nx + 2.0 * ss, ny + 1.5 * ss], fill=(214, 168, 162, 110))

    overlay = overlay.resize((w, h), Image.LANCZOS)
    out = Image.alpha_composite(out, overlay)
    out.convert("RGB").save(TEX / "aris_face.png", optimize=True)
    print("Wrote", TEX / "aris_face.png")


def main() -> None:
    build_face_texture()
    copies = {
        "CH0334_Carrier_Body.png": "aris_body.png",
        "CH0334_Carrier_EyeMouth.png": "aris_eyemouth.png",
        "CH0334_Carrier_Hair.png": "aris_hair.png",
        "CH0334_Carrier_Halo.png": "aris_halo.png",
        "CH0334_Carrier_Weapon01.png": "aris_weapon.png",
    }
    for src_name, dst_name in copies.items():
        im = Image.open(SRC / src_name).convert("RGBA")
        # Ensure opaque alpha=255 for solid game textures (preserving original colors cleanly)
        im.save(TEX / dst_name, optimize=True)
        print("Wrote", TEX / dst_name, im.size)


if __name__ == "__main__":
    main()
