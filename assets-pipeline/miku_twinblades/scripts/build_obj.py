"""Build High-Poly Dual/Tri-Channel OBJ & Editable Blockbench .bbmodel Assets
for Hatsune Miku Future Sci-Fi Short Tang-Dao Twin Blades (初音未来 · 科幻短唐刀双刃).

Outputs under assets-pipeline/miku_twinblades/obj/:
- textures/miku_tangdao_body.png          (1024x1024 opaque pearl-white & brushed-silver sci-fi Tang-Dao fittings)
- textures/miku_tangdao_blade_static.png  (1024x1024 HQ frosted Miku-teal glass blade + sci-fi flowing waveform/circuit veins)
- textures/miku_tangdao_blade.png         (512x8192 16-frame seamlessly animated flowing frosted-glass strip for MC 1.21.1)
- textures/miku_tangdao_blade.png.mcmeta  (Minecraft smooth interpolated animation metadata)
- textures/miku_tangdao_trim_glow.png     (512x512 emissive mint-teal light channels & glowing pastel-pink '01' plate)
- miku_tangdao_mesh.bbmodel               (Editable Blockbench 5.0 free-mesh project with embedded textures)
- models/miku_tangdao_body.obj/.mtl       (General 3D OBJ: pommel, recessed-channel grip, guard & asymmetric spine collar)
- models/miku_tangdao_blade.obj/.mtl      (General 3D OBJ: straight double-beveled short Tang-Dao blade with chisel tip)
- models/miku_tangdao_trim_glow.obj/.mtl  (General 3D OBJ: recessed glowing grip/guard light inlays & '01' emissive accents)
- models/miku_tangdao_full.obj/.mtl       (Combined single-file OBJ for instant drag-and-drop preview in Blender/viewers)
- neoforge_1.21.1/                        (Ready-to-drop MC 1.21.1 NeoForge composite OBJ assets + ZIP)
- audits/geometry_audit.json              (Watertight manifold, outward winding, UV bounds & polygon budget audit)
"""
from __future__ import annotations

import base64
import io
import json
import math
import uuid
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "obj"
TEX_DIR = OUT / "textures"
OBJ_DIR = OUT / "models"
NEO_DIR = OUT / "neoforge_1.21.1"
NAMESPACE = "miku_twinblades"

for d in (TEX_DIR, OBJ_DIR, NEO_DIR, OUT / "renders", OUT / "audits"):
    d.mkdir(parents=True, exist_ok=True)


def uid(tag: str) -> str:
    return str(uuid.uuid5(uuid.NAMESPACE_DNS, f"{NAMESPACE}.mesh.{tag}"))


def unit(v: np.ndarray) -> np.ndarray:
    n = np.linalg.norm(v, axis=-1, keepdims=True)
    return np.divide(v, np.maximum(n, 1e-12))


# ---------------------------------------------------------------------------
# 1. Shared Dimensional Blueprint (Blockbench Units; total length = 33.00u)
#    Coordinate convention matching NeoForge 1.21.1 & modao_qianren:
#      +Y = up toward chisel tip (grip anchored around Y = -4.8)
#      -Z = straight Tang-Dao back spine (white sci-fi collar + tip apex)
#      +Z = straight Tang-Dao razor cutting edge (diagonal chisel slope)
#      ±X = blade/hilt thickness
# ---------------------------------------------------------------------------
Y_POMMEL_BOT = -8.80
Y_POMMEL_TOP = -7.65
Y_GRIP_TOP = -0.58
Y_COLLAR_TOP = 0.00
Y_GUARD_TOP = 0.72

Y_BLADE_BASE = 0.66
Y_TIP_START = 21.15
Y_TIP_APEX = 24.20

Z_SPINE = -0.92
Z_EDGE = 0.96
Z_BEVEL_RIDGE = 0.36  # 鎬筋 (shinogi ridge separating frosted flat core from bright bevel edge)

Y_HABAKI_BASE = 0.70
Y_HABAKI_TOP = 7.65


# ---------------------------------------------------------------------------
# 2. High-Resolution Procedural Textures
# ---------------------------------------------------------------------------
def make_body_texture() -> Image.Image:
    """1024x1024 opaque pearl-white & brushed pale-silver sci-fi Tang-Dao fittings:
    - Q1 [0..512, 0..512]     : Pearl-white straight grip scales with clean diagonal cyber seams & recessed center bevel
    - Q2 [512..1024, 0..512]  : Brushed pearl-white & platinum-silver guard, ferrule & hexagonal pommel cap
    - Q3 [0..512, 512..1024]  : Asymmetric white spine collar (+X/-X) with micro-panel lines, pink trim & crisp '01'
    - Q4 [512..1024, 512..1024]: Subtle metallic rim / spine cap shading
    """
    W = 1024
    img = Image.new("RGBA", (W, W), (236, 243, 248, 255))
    dr = ImageDraw.Draw(img)

    # --- Q1: Pearl-white grip body [0..512, 0..512] ---
    # Horizontal u wraps around the 12-vertex channeled grip ring; vertical v runs along grip Y
    yy, xx = np.mgrid[0:512, 0:512]
    u = xx / 512.0
    v = yy / 512.0
    # Smooth pearl-white shading with subtle cool silver gradient along circumference
    lum = 238.0 + 12.0 * np.cos((u * 4.0) * math.pi) - 10.0 * np.abs(v - 0.5)
    # Fine satin micro-finish
    rng = np.random.default_rng(101)
    grain = rng.normal(0.0, 1.4, (512, 512))
    r = np.clip(lum - 4.0 + grain, 0, 255)
    g = np.clip(lum + 1.0 + grain, 0, 255)
    b = np.clip(lum + 7.0 + grain, 0, 255)
    q1 = np.stack([r, g, b, np.full((512, 512), 255.0)], axis=-1).astype(np.uint8)
    q1_im = Image.fromarray(q1)
    d1 = ImageDraw.Draw(q1_im)

    # Crisp sci-fi panel seam grooves along the pearl-white grip cheeks
    seam_col = (146, 162, 178, 255)
    hi_col = (252, 254, 255, 255)
    # Horizontal collar/pommel panel bands
    for y_band in (42, 152, 366, 468):
        d1.line([(0, y_band), (511, y_band)], fill=seam_col, width=3)
        d1.line([(0, y_band + 3), (511, y_band + 3)], fill=hi_col, width=2)
    # Diagonal sci-fi chamfer lines framing the grip scales (resembling the concept art's grip lines)
    for x_off in (0, 128, 256, 384):
        d1.line([(x_off + 12, 42), (x_off + 32, 152)], fill=seam_col, width=3)
        d1.line([(x_off + 116, 42), (x_off + 96, 152)], fill=seam_col, width=3)
        d1.line([(x_off + 32, 366), (x_off + 12, 468)], fill=seam_col, width=3)
        d1.line([(x_off + 96, 366), (x_off + 116, 468)], fill=seam_col, width=3)
        # Soft recessed shadow channel at u centers of +X/-X faces (u ~ 0.0 and 0.5)
    # Subtle pale-cyan recessed trough tint along the narrow channel bands
    for cx in (0, 256, 511):
        d1.rectangle([max(0, cx - 10), 0, min(511, cx + 10), 511], fill=(195, 224, 230, 255))
    img.paste(q1_im, (0, 0))

    # --- Q2: Guard, ferrule & pommel brushed pearl-white / platinum metal [512..1024, 0..512] ---
    yy2, xx2 = np.mgrid[0:512, 0:512]
    t2 = yy2 / 512.0
    edge2 = np.minimum(t2, 1.0 - t2)
    val2 = 228.0 + 16.0 * np.cos(t2 * math.pi) + 22.0 * np.exp(-((edge2 - 0.14) / 0.04) ** 2)
    val2 -= 28.0 * np.exp(-((edge2 - 0.24) / 0.025) ** 2)
    # Cool brushed platinum shading
    g2 = rng.normal(0.0, 1.8, (512, 512))
    q2 = np.stack([
        np.clip(val2 - 6.0 + g2, 0, 255),
        np.clip(val2 + 0.0 + g2, 0, 255),
        np.clip(val2 + 8.0 + g2, 0, 255),
        np.full((512, 512), 255.0),
    ], axis=-1).astype(np.uint8)
    q2_im = Image.fromarray(q2)
    d2 = ImageDraw.Draw(q2_im)
    # Subtle dark-silver precision groove lines & thin pastel-pink pinstripe on the guard edge band
    d2.line([(0, 128), (511, 128)], fill=(138, 152, 168, 255), width=4)
    d2.line([(0, 134), (511, 134)], fill=(252, 132, 182, 255), width=6)  # soft sakura-pink guard stripe!
    d2.line([(0, 141), (511, 141)], fill=(138, 152, 168, 255), width=3)
    d2.line([(0, 384), (511, 384)], fill=(142, 158, 174, 255), width=4)
    # Hexagonal fastener detail strip for pommel faces (around y=220..300)
    for hx in (64, 192, 320, 448):
        cy_h = 256
        pts_o = [(hx + 26 * math.cos(a), cy_h + 26 * math.sin(a)) for a in np.linspace(0, math.tau, 7)[:-1]]
        pts_i = [(hx + 17 * math.cos(a), cy_h + 17 * math.sin(a)) for a in np.linspace(0, math.tau, 7)[:-1]]
        d2.polygon(pts_o, fill=(214, 224, 234, 255), outline=(126, 144, 160, 255))
        d2.polygon(pts_i, fill=(238, 246, 250, 255), outline=(104, 212, 206, 255))
    img.paste(q2_im, (512, 0))

    # --- Q3: Asymmetric white sci-fi spine collar (+X/-X side faces) [0..512, 512..1024] ---
    # UV mapping: u in [0..512] corresponds to z in [Z_SPINE..Z_EDGE] (-0.92..+0.96),
    #             v in [512..1024] corresponds to y in [Y_HABAKI_TOP..Y_HABAKI_BASE] (top=512, bottom=1024)
    q3_im = Image.new("RGBA", (512, 512), (242, 247, 252, 255))
    d3 = ImageDraw.Draw(q3_im)
    for y in range(512):
        t = y / 511.0
        # Gentle top-to-bottom porcelain highlight gradient
        c = int(248 - 16 * t)
        d3.line([(0, y), (511, y)], fill=(c - 4, c, c + 6, 255))
    # Clean diagonal futuristic bevel seam & silver-grey stepped notch on spine collar
    # (The crisp glowing '01' badge is rendered solely by the aspect-matched emissive trim_glow plate -> zero doubling/distortion!)
    d3.polygon([(0, 420), (512, 420), (512, 512), (0, 512)], fill=(228, 236, 244, 255))
    d3.line([(0, 418), (512, 418)], fill=(138, 152, 168, 255), width=5)
    d3.line([(0, 426), (512, 426)], fill=(255, 118, 174, 255), width=7)  # crisp pink habaki chevron line
    # Diagonal trim parallel to the collar step & crisp micro-accent dash near upper bevel
    d3.line([(16, 40), (145, 40), (215, 290), (490, 418)], fill=(144, 160, 176, 255), width=4)
    d3.line([(22, 40), (22, 418)], fill=(154, 172, 186, 255), width=4)
    # Subtle tiny cyan micro-indicator bar above the '01' badge area
    d3.rectangle([42, 128, 118, 140], fill=(92, 228, 218, 255))
    img.paste(q3_im, (0, 512))

    # --- Q4: Clean brushed platinum-white spine rim & caps [512..1024, 512..1024] ---
    q4_im = Image.new("RGBA", (512, 512), (226, 235, 242, 255))
    d4 = ImageDraw.Draw(q4_im)
    for x in range(512):
        t = 1.0 - abs((x - 256.0) / 256.0)
        v4 = int(214 + 34 * (t ** 1.6))
        d4.line([(x, 0), (x, 511)], fill=(v4 - 5, v4, v4 + 7, 255))
    d4.line([(252, 0), (252, 511)], fill=(120, 232, 224, 255), width=8)
    img.paste(q4_im, (512, 512))

    return img


def make_trim_glow_texture() -> Image.Image:
    """512x512 emissive trim atlas:
    - Left half [0..256, 0..512]   : Luminous Miku mint-teal (#6CF7E8 -> #D4FFF9) light channel core
    - Top-right [256..512, 0..256] : Crisp neon pastel-pink (#FF6CA8 -> #FFC4DE) guard/collar light trim
    - Bot-right [256..512, 256..512]: Transparent cutout glowing pink '01' micro-plate for collar inlay
    """
    S = 512
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    dr = ImageDraw.Draw(img)

    # Left half: luminous mint-teal light bar with bright white-cyan center filament
    for x in range(256):
        d = abs(x - 127.5) / 127.5
        t = max(0.0, 1.0 - d)
        r = int(78 + 158 * (t ** 2.2))
        g = int(236 + 19 * (t ** 1.4))
        b = int(226 + 29 * (t ** 1.4))
        dr.line([(x, 0), (x, 511)], fill=(r, g, b, 255))

    # Top-right: luminous pastel sakura-pink glow trim
    for y in range(256):
        d = abs(y - 127.5) / 127.5
        t = max(0.0, 1.0 - d)
        r = int(248 + 7 * t)
        g = int(96 + 106 * (t ** 2.0))
        b = int(162 + 64 * (t ** 1.8))
        dr.line([(256, y), (511, y)], fill=(r, g, b, 255))

    # Bottom-right [264..504, 264..504]: crisp HORIZONTAL upright glowing sakura-pink '01'
    # Physical badge_01 plate spans dy = 1.04u (mapped to U along blade axis) x dz = 0.48u (mapped to V spine->edge).
    # Draw in physical aspect (440x203) -> resize to 240x240 UV tile so on the 3D blade it renders at exact crisp proportion!
    glyph = Image.new("RGBA", (440, 203), (0, 0, 0, 0))
    dg = ImageDraw.Draw(glyph)
    glow_col = (248, 62, 144, 255)
    core_col = (255, 204, 230, 255)
    # Crisp futuristic '0' (left half)
    dg.rounded_rectangle([32, 24, 198, 178], radius=24, outline=glow_col, width=26)
    # Crisp futuristic '1' (right half)
    dg.rectangle([308, 24, 342, 178], fill=glow_col)
    dg.polygon([(256, 54), (308, 24), (308, 56), (266, 78)], fill=glow_col)
    dg.rectangle([258, 152, 396, 178], fill=glow_col)
    halo = glyph.filter(ImageFilter.GaussianBlur(radius=9))
    dg2 = ImageDraw.Draw(glyph)
    dg2.rounded_rectangle([41, 33, 189, 169], radius=18, outline=core_col, width=8)
    dg2.rectangle([320, 32, 330, 170], fill=core_col)
    dg2.rectangle([268, 160, 386, 169], fill=core_col)
    combined_g = Image.alpha_composite(halo, glyph)
    uv_tile = combined_g.resize((240, 240), Image.Resampling.LANCZOS)
    img.paste(uv_tile, (264, 264))
    return img


def _render_frosted_blade_frame(size: int, phase: float, rng_grain: np.ndarray) -> np.ndarray:
    """Render one frame (size x size RGBA) of the translucent frosted Miku-teal glass blade
    with futuristic flowing audio-waveform + 45°-angled circuit light veins!

    UV layout on blade (square atlas):
    - Left half  [0..size/2, 0..size]     : Blade side faces (+X/-X)
        u_local in [0..1] -> Z from Z_SPINE (-0.92, left) to Z_EDGE (+0.96, right)
        v_local in [0..1] -> Y from Y_TIP_APEX (24.20, top v=0) to Y_BLADE_BASE (0.66, bottom v=1)
        shinogi bevel ridge sits at u_local = (Z_BEVEL_RIDGE - Z_SPINE) / (Z_EDGE - Z_SPINE) ~= 0.681
    - Right half [size/2..size, 0..size]  : Frosted glass spine rim & cutting-edge bevel rim
    """
    half = size // 2
    yy, xx = np.mgrid[0:size, 0:half]
    u = (xx + 0.5) / float(half)   # 0 = spine (-Z), 1 = razor edge (+Z)
    v = (yy + 0.5) / float(size)   # 0 = tip apex, 1 = guard root
    y_norm = 1.0 - v               # 0 = guard root, 1 = tip apex

    u_ridge = (Z_BEVEL_RIDGE - Z_SPINE) / (Z_EDGE - Z_SPINE)  # ~0.681

    # 1) Frosted glass satin base color (Miku leek-teal #39C5BB -> luminous ice-mint #B8FFF5)
    # Deeper frosted body near spine, lighter satin sheen toward bevel & tip!
    bevel_t = np.clip((u - u_ridge) / max(1.0 - u_ridge, 1e-4), 0.0, 1.0)
    core_t = np.clip(u / u_ridge, 0.0, 1.0)

    # Diagonal soft frosted refraction bands (subtle satin glass look!)
    frost_sheen = 0.5 + 0.5 * np.sin((y_norm * 4.2 - u * 1.4) * math.pi)
    frost_sheen2 = 0.5 + 0.5 * np.cos((y_norm * 7.8 + u * 2.1) * math.pi)

    # Base frosted color: rich translucent Miku teal with deeper frosted core so circuit veins POP cleanly!
    r = 34.0 + 30.0 * y_norm + 24.0 * frost_sheen * (1.0 - bevel_t) + 128.0 * (bevel_t ** 1.45)
    g = 182.0 + 34.0 * y_norm + 20.0 * frost_sheen * (1.0 - bevel_t) + 56.0 * (bevel_t ** 1.15)
    b = 176.0 + 36.0 * y_norm + 22.0 * frost_sheen2 * (1.0 - bevel_t) + 62.0 * (bevel_t ** 1.15)

    # Subtle satin frosted micro-grain (tactile frosted glass feel, never harsh noise!)
    grain = rng_grain[:size, :half]
    r += grain * 10.0
    g += grain * 12.0
    b += grain * 12.0

    # Crisp frosted bevel ridge line (鎬筋) + bright translucent spine & cutting-edge Fresnel rim!
    ridge_line = np.exp(-((u - u_ridge) / 0.016) ** 2)
    spine_rim = np.exp(-(u / 0.042) ** 2)
    edge_rim = np.exp(-((1.0 - u) / 0.048) ** 2)
    tip_glow = np.exp(-((1.0 - y_norm) / 0.14) ** 2) * 0.42

    rim_boost = np.clip(ridge_line * 0.58 + spine_rim * 0.42 + edge_rim * 0.85 + tip_glow, 0.0, 1.0)
    r += (240.0 - r) * rim_boost * 0.72
    g += (255.0 - g) * rim_boost * 0.78
    b += (253.0 - b) * rim_boost * 0.76

    # Alpha: genuine frosted-glass translucency!
    # Interior core ~168..194 (clearly semi-translucent frosted glass), edges/bevels ~208..236 (thicker Fresnel edge)
    alpha = 166.0 + 18.0 * frost_sheen + 32.0 * (bevel_t ** 1.4) + 34.0 * edge_rim + 22.0 * spine_rim + 18.0 * ridge_line

    # 2) Travelling sci-fi energy pulse wave (sweeps smoothly root -> tip across the 16 frames!)
    # Two soft harmonic pulses for silky continuous flow
    flow_wave = np.exp(-((np.mod(y_norm - phase + 0.5, 1.0) - 0.5) / 0.16) ** 2)
    flow_wave2 = 0.55 * np.exp(-((np.mod(y_norm - phase + 0.0, 1.0) - 0.5) / 0.11) ** 2)
    pulse = np.clip(0.38 + 0.92 * np.maximum(flow_wave, flow_wave2), 0.35, 1.35)

    # 3) Draw crisp futuristic glowing patterns onto a separate high-precision mask layer
    mask_im = Image.new("L", (half, size), 0)
    dm = ImageDraw.Draw(mask_im)
    px_u = lambda uf: int(round(uf * (half - 1)))
    px_y = lambda yn: int(round((1.0 - yn) * (size - 1)))
    lw_thin = max(1, round(size / 290.0))
    lw_med = max(2, round(size / 170.0))

    # --- A. Vertical Audio Waveform / EQ Pulse Bars (y_norm in 0.19 .. 0.56, centered at u = 0.39) ---
    u_wave_c = 0.385
    # Fine center stem line connecting root -> waveform -> upper circuits
    dm.line([(px_u(u_wave_c), px_y(0.10)), (px_u(u_wave_c), px_y(0.62))], fill=125, width=lw_thin)
    n_bars = 44
    for i in range(n_bars):
        t_bar = i / float(n_bars - 1)
        yn = 0.20 + t_bar * 0.35
        # Symmetrical Hatsune Miku vocal waveform envelope with live phase shimmer!
        env = math.sin(t_bar * math.pi) ** 0.72
        amp = (
            0.35
            + 0.42 * abs(math.sin(t_bar * 13.0 + phase * math.tau))
            + 0.28 * abs(math.cos(t_bar * 29.0 - phase * math.tau * 2.0))
        ) * env
        half_w = 0.020 + 0.175 * amp
        y_px = px_y(yn)
        x0 = px_u(max(0.08, u_wave_c - half_w))
        x1 = px_u(min(u_ridge - 0.05, u_wave_c + half_w))
        # Modulate bar brightness with travelling pulse
        bar_val = int(np.clip(165 + 88 * math.exp(-(((yn - phase + 0.5) % 1.0 - 0.5) / 0.15) ** 2), 140, 255))
        dm.line([(x0, y_px), (x1, y_px)], fill=bar_val, width=max(1, round(size / 320.0)))

    # --- B. Sleek Futuristic 45°-Angled Sci-Fi Circuit Traces & Micro-Nodes (matching concept art!) ---
    circuits = [
        # Main spine-side flowing circuit ascending to tip
        [(0.28, 0.08), (0.28, 0.17), (0.18, 0.22), (0.18, 0.57), (0.28, 0.62), (0.28, 0.76), (0.19, 0.81), (0.19, 0.92)],
        # Center-right main trace ascending from waveform to chisel tip
        [(0.385, 0.58), (0.385, 0.68), (0.48, 0.73), (0.48, 0.84), (0.31, 0.90), (0.22, 0.955)],
        # Inner short branch near mid-blade
        [(0.48, 0.22), (0.56, 0.26), (0.56, 0.49), (0.48, 0.54)],
        # Upper bevel parallel trace
        [(0.57, 0.58), (0.57, 0.79), (0.43, 0.85)],
        # Lower collar connector trace
        [(0.16, 0.10), (0.16, 0.19)],
    ]
    nodes = [
        (0.18, 0.22), (0.18, 0.57), (0.28, 0.76), (0.19, 0.92),
        (0.48, 0.73), (0.48, 0.84), (0.22, 0.955),
        (0.56, 0.26), (0.56, 0.49), (0.57, 0.79), (0.43, 0.85),
    ]
    for path in circuits:
        pts = [(px_u(pu), px_y(py)) for pu, py in path]
        dm.line(pts, fill=238, width=lw_med, joint="curve")
    node_r = max(3, round(size / 112.0))
    for nu, ny in nodes:
        cx_n, cy_n = px_u(nu), px_y(ny)
        dm.ellipse([cx_n - node_r, cy_n - node_r, cx_n + node_r, cy_n + node_r], fill=255)
        dm.ellipse([cx_n - node_r - lw_thin, cy_n - node_r - lw_thin,
                    cx_n + node_r + lw_thin, cy_n + node_r + lw_thin], outline=180, width=lw_thin)

    # Soft bloom halo + crisp sharp circuit/waveform core
    halo_im = mask_im.filter(ImageFilter.GaussianBlur(radius=max(1.5, size / 140.0)))
    vein_core = np.asarray(mask_im, dtype=np.float32) / 255.0
    vein_halo = np.asarray(halo_im, dtype=np.float32) / 255.0

    # Modulate flowing glow intensity by travelling wave pulse!
    glow_strength = np.clip((vein_core * 1.05 + vein_halo * 0.72) * pulse, 0.0, 1.35)
    # Bright luminous ice-mint / pure white-cyan glowing filaments inside the frosted glass!
    r += (232.0 - r) * np.clip(glow_strength * 0.82, 0.0, 0.94) + 22.0 * vein_core * np.clip(pulse - 0.5, 0.0, 1.0)
    g += (255.0 - g) * np.clip(glow_strength * 0.92, 0.0, 0.98)
    b += (252.0 - b) * np.clip(glow_strength * 0.90, 0.0, 0.96)
    alpha = np.clip(alpha + vein_core * 58.0 + vein_halo * 24.0, 152.0, 246.0)

    # Subtle ambient moving shimmer across the whole frosted glass
    shimmer = np.exp(-((np.mod(y_norm - phase + 0.25, 1.0) - 0.5) / 0.14) ** 2) * 0.16
    r += (242.0 - r) * shimmer
    g += (255.0 - g) * shimmer
    b += (252.0 - b) * shimmer

    # Assemble full square atlas: left half = blade sides, right half = frosted bevel/spine rims
    frame = np.zeros((size, size, 4), dtype=np.uint8)
    frame[:, :half, 0] = np.clip(r, 0, 255).astype(np.uint8)
    frame[:, :half, 1] = np.clip(g, 0, 255).astype(np.uint8)
    frame[:, :half, 2] = np.clip(b, 0, 255).astype(np.uint8)
    frame[:, :half, 3] = np.clip(alpha, 0, 255).astype(np.uint8)

    # Right half [half..size]: glowing frosted rim (brightest at center, frosty teal edges)
    yr, xr = np.mgrid[0:size, 0:half]
    ur = (xr + 0.5) / float(half)
    yr_n = 1.0 - (yr + 0.5) / float(size)
    center_t = 1.0 - np.abs(ur - 0.5) * 2.0
    rim_pulse = 0.12 * np.exp(-((np.mod(yr_n - phase + 0.5, 1.0) - 0.5) / 0.18) ** 2)
    rr = 112.0 + 118.0 * (center_t ** 1.6) + 32.0 * yr_n + 90.0 * rim_pulse
    gr = 232.0 + 23.0 * (center_t ** 1.2) + 12.0 * yr_n + 20.0 * rim_pulse
    br = 226.0 + 27.0 * (center_t ** 1.2) + 14.0 * yr_n + 24.0 * rim_pulse
    ar = 202.0 + 36.0 * (center_t ** 1.3)
    frame[:, half:, 0] = np.clip(rr, 0, 255).astype(np.uint8)
    frame[:, half:, 1] = np.clip(gr, 0, 255).astype(np.uint8)
    frame[:, half:, 2] = np.clip(br, 0, 255).astype(np.uint8)
    frame[:, half:, 3] = np.clip(ar, 0, 255).astype(np.uint8)
    return frame


def make_blade_textures() -> tuple[Image.Image, Image.Image, dict]:
    """Generate:
    1) 1024x1024 ultra-sharp static frosted-glass blade atlas (for .bbmodel, general OBJ & ortho proofs)
    2) 512x(512*16) seamlessly looping 16-frame animated flowing frosted-glass strip + .mcmeta for MC 1.21.1
    """
    # Smooth tactile frosted-glass micro-grain (softly blurred Gaussian noise -> satin frost!)
    rng = np.random.default_rng(3939)  # 39 = Miku!
    raw_1024 = rng.normal(0.0, 1.0, (1024, 512)).astype(np.float32)
    grain_im_1024 = Image.fromarray(np.clip(raw_1024 * 40.0 + 128.0, 0, 255).astype(np.uint8))
    grain_im_1024 = grain_im_1024.filter(ImageFilter.GaussianBlur(radius=1.1))
    grain_1024 = (np.asarray(grain_im_1024, dtype=np.float32) - 128.0) / 40.0

    static_rgba = _render_frosted_blade_frame(1024, phase=0.36, rng_grain=grain_1024)
    static_img = Image.fromarray(static_rgba)

    # 16-frame animated flowing strip at 512x512 per frame (exact proportional UV mapping!)
    S = 512
    FRAMES = 16
    grain_512 = np.asarray(grain_im_1024.resize((S // 2, S), Image.Resampling.BILINEAR), dtype=np.float32)
    grain_512 = (grain_512 - 128.0) / 40.0

    strip = np.zeros((S * FRAMES, S, 4), dtype=np.uint8)
    for fi in range(FRAMES):
        phase = fi / float(FRAMES)
        strip[fi * S:(fi + 1) * S, :, :] = _render_frosted_blade_frame(S, phase=phase, rng_grain=grain_512)

    anim_img = Image.fromarray(strip)
    mcmeta = {
        "animation": {
            "interpolate": True,
            "frametime": 2,
        }
    }
    return static_img, anim_img, mcmeta


# ---------------------------------------------------------------------------
# 3. Clean Closed Watertight Polygonal Mesh Builders
# ---------------------------------------------------------------------------
def ensure_outward_closed(pos: np.ndarray, faces: np.ndarray) -> np.ndarray:
    """Verify signed volume of closed mesh; flip winding if negative so all normals point outward."""
    v0 = pos[faces[:, 0]]
    v1 = pos[faces[:, 1]]
    v2 = pos[faces[:, 2]]
    vol6 = np.sum(np.einsum("ij,ij->i", v0, np.cross(v1, v2)))
    if vol6 < 0:
        return faces[:, [0, 2, 1]].copy()
    return faces


def oct_ring(rx: float, rz: float, chamfer: float = 0.28) -> np.ndarray:
    """8-vertex CCW octagon in XZ plane."""
    cx = rx * (1.0 - chamfer)
    cz = rz * (1.0 - chamfer)
    return np.asarray([
        ( rx,  cz), ( cx,  rz), (-cx,  rz), (-rx,  cz),
        (-rx, -cz), (-cx, -rz), ( cx, -rz), ( rx, -cz),
    ], dtype=np.float64)


def channeled_grip_ring(rx: float, rz: float, slot_w: float = 0.16, slot_depth: float = 0.065,
                        chamfer: float = 0.28) -> np.ndarray:
    """16-vertex CCW chamfered octagonal grip ring with crisp recessed longitudinal light grooves on +X and -X!"""
    cx = rx * (1.0 - chamfer)
    cz = rz * (1.0 - chamfer)
    ri = rx - slot_depth
    return np.asarray([
        ( ri,  slot_w), ( rx,  slot_w + 0.06), ( rx,  cz), ( cx,  rz),
        (-cx,  rz), (-rx,  cz), (-rx,  slot_w + 0.06), (-ri,  slot_w),
        (-ri, -slot_w), (-rx, -slot_w - 0.06), (-rx, -cz), (-cx, -rz),
        ( cx, -rz), ( rx, -cz), ( rx, -slot_w - 0.06), ( ri, -slot_w),
    ], dtype=np.float64)


def loft_rings(rings_xz: list[np.ndarray], ys: list[float],
               u_range: tuple[float, float], v_range: tuple[float, float],
               cap_bottom: bool = True, cap_top: bool = True) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Loft equal-count closed XZ rings along Y into a strictly watertight triangulated mesh."""
    n_r = len(rings_xz)
    n_p = len(rings_xz[0])
    pos, uv, faces = [], [], []
    y_min, y_max = min(ys), max(ys)
    y_span = max(y_max - y_min, 1e-6)
    u0, u1 = u_range
    v0, v1 = v_range

    for ring, y in zip(rings_xz, ys):
        vf = v1 - ((y - y_min) / y_span) * (v1 - v0)
        for k in range(n_p + 1):
            x, z = ring[k % n_p]
            uf = u0 + (k / n_p) * (u1 - u0)
            pos.append([x, y, z])
            uv.append([uf, vf])

    stride = n_p + 1
    for r in range(n_r - 1):
        for k in range(n_p):
            a = r * stride + k
            b = a + 1
            c = (r + 1) * stride + k + 1
            d = (r + 1) * stride + k
            faces.append([a, b, c])
            faces.append([a, c, d])

    if cap_bottom:
        ci = len(pos)
        pos.append([0.0, ys[0], 0.0])
        uv.append([(u0 + u1) * 0.5, v1])
        for k in range(n_p):
            faces.append([ci, k + 1, k])
    if cap_top:
        ci = len(pos)
        pos.append([0.0, ys[-1], 0.0])
        uv.append([(u0 + u1) * 0.5, v0])
        base = (n_r - 1) * stride
        for k in range(n_p):
            faces.append([ci, base + k, base + k + 1])

    pos_a = np.asarray(pos, dtype=np.float64)
    uv_a = np.asarray(uv, dtype=np.float64)
    faces_a = ensure_outward_closed(pos_a, np.asarray(faces, dtype=np.int32))
    return pos_a, uv_a, faces_a


def box_prism(x0: float, x1: float, y0: float, y1: float, z0: float, z1: float,
              uv_box: tuple[float, float, float, float]) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Build a crisp closed 6-face watertight rectangular prism with clean per-face UVs."""
    u0, v0, u1, v1 = uv_box
    V, T, F = [], [], []

    def quad(p0, p1, p2, p3):
        b = len(V)
        V.extend([p0, p1, p2, p3])
        T.extend([(u0, v1), (u1, v1), (u1, v0), (u0, v0)])
        F.append([b, b + 1, b + 2])
        F.append([b, b + 2, b + 3])

    # +X, -X, +Z, -Z, +Y, -Y (strictly outward CCW winding)
    quad([x1, y0, z1], [x1, y0, z0], [x1, y1, z0], [x1, y1, z1])
    quad([x0, y0, z0], [x0, y0, z1], [x0, y1, z1], [x0, y1, z0])
    quad([x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1])
    quad([x1, y0, z0], [x0, y0, z0], [x0, y1, z0], [x1, y1, z0])
    quad([x0, y1, z1], [x1, y1, z1], [x1, y1, z0], [x0, y1, z0])
    quad([x0, y0, z0], [x1, y0, z0], [x1, y0, z1], [x0, y0, z1])

    pos_a = np.asarray(V, dtype=np.float64)
    uv_a = np.asarray(T, dtype=np.float64)
    faces_a = ensure_outward_closed(pos_a, np.asarray(F, dtype=np.int32))
    return pos_a, uv_a, faces_a


def build_profile_panel(stations: list[tuple[float, float, float]],
                        z_cols_fn, x_cols_fn,
                        uv_side_fn, uv_rim_box: tuple[float, float, float, float]) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Build a strictly watertight multi-column beveled Tang-Dao blade/collar slab over (y, z_back, z_front) stations.
    Separate +X, -X, back-rim, front-rim, bottom-cap, top-cap vertices for razor-crisp crease normals!
    """
    V, T, F = [], [], []
    ns = len(stations)
    nc = len(z_cols_fn(*stations[0]))

    def add_v(pt, uvp):
        V.append(pt)
        T.append(uvp)
        return len(V) - 1

    # +X and -X side surfaces
    for sign in (+1.0, -1.0):
        grid = []
        for y, zb, zf in stations:
            zs = z_cols_fn(y, zb, zf)
            xs = x_cols_fn(y, zb, zf)
            row = [add_v([sign * xv, y, zv], uv_side_fn(zv, y)) for xv, zv in zip(xs, zs)]
            grid.append(row)
        for i in range(ns - 1):
            for j in range(nc - 1):
                a, b = grid[i][j], grid[i][j + 1]
                c, d = grid[i + 1][j + 1], grid[i + 1][j]
                if sign > 0:
                    F.append([a, d, c])
                    F.append([a, c, b])
                else:
                    F.append([a, b, c])
                    F.append([a, c, d])

    # Back rim (col 0) & Front rim (col nc-1)
    ru0, rv0, ru1, rv1 = uv_rim_box
    y_min_p, y_max_p = stations[0][0], stations[-1][0]
    yspan = max(y_max_p - y_min_p, 1e-6)
    for is_front in (False, True):
        r_pos, r_neg = [], []
        for y, zb, zf in stations:
            zs = z_cols_fn(y, zb, zf)
            xs = x_cols_fn(y, zb, zf)
            zv = zs[-1] if is_front else zs[0]
            xv = xs[-1] if is_front else xs[0]
            vv = rv1 - ((y - y_min_p) / yspan) * (rv1 - rv0)
            r_pos.append(add_v([+xv, y, zv], (ru1, vv)))
            r_neg.append(add_v([-xv, y, zv], (ru0, vv)))
        for i in range(ns - 1):
            if is_front:
                F.append([r_pos[i], r_pos[i + 1], r_neg[i + 1]])
                F.append([r_pos[i], r_neg[i + 1], r_neg[i]])
            else:
                F.append([r_pos[i], r_neg[i + 1], r_pos[i + 1]])
                F.append([r_pos[i], r_neg[i], r_neg[i + 1]])

    # Bottom cap (i=0) & Top cap (i=ns-1)
    for is_top in (False, True):
        idx = ns - 1 if is_top else 0
        y, zb, zf = stations[idx]
        zs = z_cols_fn(y, zb, zf)
        xs = x_cols_fn(y, zb, zf)
        p_pts = [add_v([+xv, y, zv], (ru1, rv0 + (k / (nc - 1)) * (rv1 - rv0))) for k, (xv, zv) in enumerate(zip(xs, zs))]
        n_pts = [add_v([-xv, y, zv], (ru0, rv0 + (k / (nc - 1)) * (rv1 - rv0))) for k, (xv, zv) in enumerate(zip(xs, zs))]
        for j in range(nc - 1):
            if is_top:
                F.append([p_pts[j], n_pts[j], n_pts[j + 1]])
                F.append([p_pts[j], n_pts[j + 1], p_pts[j + 1]])
            else:
                F.append([p_pts[j], n_pts[j + 1], n_pts[j]])
                F.append([p_pts[j], p_pts[j + 1], n_pts[j + 1]])

    Va = np.asarray(V, dtype=np.float64)
    Ta = np.asarray(T, dtype=np.float64)
    Fa = ensure_outward_closed(Va, np.asarray(F, dtype=np.int32))
    return Va, Ta, Fa


def build_body_parts() -> list[tuple[str, str, np.ndarray, np.ndarray, np.ndarray]]:
    """Build opaque pearl-white & brushed-silver futuristic short Tang-Dao hilt, guard & asymmetric spine collar."""
    parts = []

    # 1) Beveled hexagonal-octagon pommel cap (Y = -8.80 .. -7.65)
    ys_p = [Y_POMMEL_BOT, -8.62, -7.85, Y_POMMEL_TOP]
    rs_p = [
        oct_ring(0.46, 0.72, 0.34),
        oct_ring(0.60, 0.90, 0.30),
        oct_ring(0.60, 0.90, 0.30),
        oct_ring(0.55, 0.84, 0.30),
    ]
    p, uv, f = loft_rings(rs_p, ys_p, (520.0, 1012.0), (190.0, 322.0))
    parts.append(("00_body", "pommel_cap", p, uv, f))

    # 2) Sleek straight sci-fi grip with recessed center light channels on +X and -X (Y = -7.65 .. -0.58)
    ys_g = [Y_POMMEL_TOP, -7.45, -6.55, -2.05, -1.15, Y_GRIP_TOP]
    rs_g = [
        channeled_grip_ring(0.54, 0.82, 0.14, 0.06),
        channeled_grip_ring(0.57, 0.86, 0.15, 0.07),
        channeled_grip_ring(0.56, 0.85, 0.15, 0.07),
        channeled_grip_ring(0.57, 0.86, 0.15, 0.07),
        channeled_grip_ring(0.59, 0.89, 0.15, 0.07),
        channeled_grip_ring(0.55, 0.85, 0.14, 0.06),
    ]
    p, uv, f = loft_rings(rs_g, ys_g, (8.0, 504.0), (8.0, 504.0))
    parts.append(("00_body", "grip_body", p, uv, f))

    # 3) Short throat collar ferrule (Y = -0.58 .. 0.00)
    ys_c = [Y_GRIP_TOP, -0.46, -0.10, Y_COLLAR_TOP]
    rs_c = [
        oct_ring(0.58, 0.90, 0.28),
        oct_ring(0.63, 0.96, 0.26),
        oct_ring(0.63, 0.96, 0.26),
        oct_ring(0.60, 0.93, 0.26),
    ]
    p, uv, f = loft_rings(rs_c, ys_c, (520.0, 1012.0), (20.0, 165.0))
    parts.append(("00_body", "hilt_collar", p, uv, f))

    # 4) Ultra-sleek slim Tang-Dao beveled crossguard (窄格, Y = 0.00 .. 0.72)
    ys_gd = [Y_COLLAR_TOP, 0.12, 0.60, Y_GUARD_TOP]
    rs_gd = [
        oct_ring(0.92, 1.92, 0.24),
        oct_ring(1.04, 2.08, 0.22),
        oct_ring(1.04, 2.08, 0.22),
        oct_ring(0.92, 1.92, 0.24),
    ]
    p, uv, f = loft_rings(rs_gd, ys_gd, (520.0, 1012.0), (40.0, 210.0))
    parts.append(("00_body", "guard_plate", p, uv, f))

    # 5) Asymmetric Pearl-White Sci-Fi Blade Collar / Spine Clamp (刀镡护鞘, Y = 0.70 .. 7.65)
    # Wraps full blade base (Z=-0.96..+0.96) up to Y=1.70, then sweeps cleanly diagonally up the spine (-Z)
    # to form the iconic white sci-fi spine sleeve carrying the crisp pink '01' emblem!
    habaki_stations = [
        (Y_HABAKI_BASE, -0.96,  0.96),
        (1.62,          -0.96,  0.96),
        (2.35,          -0.96,  0.12),
        (3.05,          -0.96, -0.34),
        (6.45,          -0.96, -0.34),
        (7.65,          -0.96, -0.82),  # sleek diagonal upper bevel cutoff on spine!
    ]

    def habaki_uv(z_val: float, y_val: float) -> tuple[float, float]:
        u = np.clip((z_val - (-0.96)) / (0.96 - (-0.96)), 0.0, 1.0) * 504.0 + 4.0
        v = 1020.0 - np.clip((y_val - Y_HABAKI_BASE) / (Y_HABAKI_TOP - Y_HABAKI_BASE), 0.0, 1.0) * 504.0
        return (float(u), float(v))

    def habaki_z_cols(y, zb, zf):
        return [zb, zb + (zf - zb) * 0.65, zf]

    def habaki_x_cols(y, zb, zf):
        # Slightly proud of the blade (x=0.335 vs blade 0.24) with crisp beveled front chamfer -> zero z-fighting!
        t_top = np.clip((y - 6.45) / max(Y_HABAKI_TOP - 6.45, 1e-4), 0.0, 1.0)
        x_core = 0.345 - 0.025 * t_top
        return [x_core, x_core + 0.008, 0.275]

    p, uv, f = build_profile_panel(
        habaki_stations,
        z_cols_fn=habaki_z_cols,
        x_cols_fn=habaki_x_cols,
        uv_side_fn=habaki_uv,
        uv_rim_box=(532.0, 532.0, 1004.0, 1004.0),
    )
    parts.append(("00_body", "blade_collar_habaki", p, uv, f))
    return parts


def build_trim_glow_parts() -> list[tuple[str, str, np.ndarray, np.ndarray, np.ndarray]]:
    """Build lightweight emissive sci-fi light inlays (512x512 trim_glow atlas):
    - Recessed mint-teal grip light bars (+X and -X)
    - Luminous mint-teal outer rim & soft sakura-pink inner stripe on guard
    - Crisp glowing pink '01' micro-plates flush on both sides of the spine collar
    """
    parts = []

    # 1) Recessed glowing mint-teal grip core strips on +X and -X (sitting cleanly inside grip channel!)
    for tag, x0, x1 in (("grip_glow_pos", 0.495, 0.530), ("grip_glow_neg", -0.530, -0.495)):
        p, uv, f = box_prism(x0, x1, -7.42, -0.78, -0.115, 0.115, (18.0, 16.0, 238.0, 496.0))
        parts.append(("01_trim_glow", tag, p, uv, f))

    # 2) Hairline luminous mint-teal perimeter light groove around the guard outer rim
    ys_gg = [0.29, 0.43]
    rs_gg = [oct_ring(1.058, 2.098, 0.22), oct_ring(1.058, 2.098, 0.22)]
    p, uv, f = loft_rings(rs_gg, ys_gg, (24.0, 232.0), (16.0, 496.0))
    parts.append(("01_trim_glow", "guard_cyan_rim", p, uv, f))

    # 3) Subtle sakura-pink neon accent band under guard collar
    ys_pg = [-0.28, -0.14]
    rs_pg = [oct_ring(0.648, 0.978, 0.26), oct_ring(0.648, 0.978, 0.26)]
    p, uv, f = loft_rings(rs_pg, ys_pg, (272.0, 496.0), (16.0, 240.0))
    parts.append(("01_trim_glow", "collar_pink_ring", p, uv, f))

    # 4) Emissive sakura-pink '01' micro-plates mounted cleanly (+0.008u proud) on +X/-X faces of spine collar
    # Custom UV orientation per side so '01' reads 100% UPRIGHT, NON-MIRRORED with top toward spine (-Z) on BOTH faces!
    def make_badge_plate(x0: float, x1: float, is_pos_x: bool):
        y0, y1, z0, z1 = 3.70, 4.74, -0.88, -0.40
        u0, v0, u1, v1 = 264.0, 264.0, 504.0, 504.0
        clear_uv = (266.0, 266.0)  # transparent pixel for thin rim edges of micro-plate
        V, T, F = [], [], []
        def q(pts, uvs):
            b = len(V)
            V.extend(pts)
            T.extend(uvs)
            F.append([b, b + 1, b + 2])
            F.append([b, b + 2, b + 3])
        # +X face: spine (-Z=z0) is TOP when tip (+Y=y1) points LEFT -> top-left=(y1,z0), top-right=(y0,z0)
        q([[x1, y0, z1], [x1, y0, z0], [x1, y1, z0], [x1, y1, z1]],
          [(u1, v1), (u1, v0), (u0, v0), (u0, v1)] if is_pos_x else [clear_uv] * 4)
        # -X face: spine (-Z=z0) is TOP when tip (+Y=y1) points RIGHT -> top-left=(y0,z0), top-right=(y1,z0)
        q([[x0, y0, z0], [x0, y0, z1], [x0, y1, z1], [x0, y1, z0]],
          [(u0, v0), (u0, v1), (u1, v1), (u1, v0)] if not is_pos_x else [clear_uv] * 4)
        # Thin edges use transparent UV so zero colored halo box appears around the digits
        q([[x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1]], [clear_uv] * 4)
        q([[x1, y0, z0], [x0, y0, z0], [x0, y1, z0], [x1, y1, z0]], [clear_uv] * 4)
        q([[x0, y1, z1], [x1, y1, z1], [x1, y1, z0], [x0, y1, z0]], [clear_uv] * 4)
        q([[x0, y0, z0], [x1, y0, z0], [x1, y0, z1], [x0, y0, z1]], [clear_uv] * 4)
        pa = np.asarray(V, dtype=np.float64)
        ta = np.asarray(T, dtype=np.float64)
        fa = ensure_outward_closed(pa, np.asarray(F, dtype=np.int32))
        return pa, ta, fa

    for tag, x0, x1, is_pos in (("badge_01_pos", 0.348, 0.360, True), ("badge_01_neg", -0.360, -0.348, False)):
        p, uv, f = make_badge_plate(x0, x1, is_pos)
        parts.append(("01_trim_glow", tag, p, uv, f))

    return parts


def build_blade_parts() -> list[tuple[str, str, np.ndarray, np.ndarray, np.ndarray]]:
    """Build the watertight straight double-beveled short Tang-Dao translucent frosted-glass blade!

    Cross-section along Z (4 columns -> 3 smooth bevel faces per side):
      Col 0: straight spine back (Z_SPINE = -0.92, x = 0.21)
      Col 1: spine bevel shoulder (x = 0.245)
      Col 2: 鎬筋 shinogi ridge (Z_BEVEL_RIDGE = +0.36, x = 0.235)
      Col 3: razor cutting edge (Z_EDGE = +0.96, x = 0.024)
    Tip: crisp Tang-Dao diagonal kissaki (斜切先) from Y=21.15 (Z=+0.96) up to Y=24.20 (Z=-0.92)!
    """
    # Subtle smooth curve on kissaki cutting edge (pure Tang-Dao sleek chisel bevel)
    tip_stations = []
    n_tip = 6
    for i in range(1, n_tip + 1):
        t = i / float(n_tip)
        y = Y_TIP_START + t * (Y_TIP_APEX - Y_TIP_START)
        # Very subtle graceful convex sweep near tip apex (like concept art!)
        zf = Z_EDGE - (Z_EDGE - (Z_SPINE + 0.04)) * (t ** 1.08)
        tip_stations.append((y, Z_SPINE, zf))

    stations = [
        (Y_BLADE_BASE, Z_SPINE, Z_EDGE),
        (4.20,         Z_SPINE, Z_EDGE),
        (8.40,         Z_SPINE, Z_EDGE),
        (12.60,        Z_SPINE, Z_EDGE),
        (16.80,        Z_SPINE, Z_EDGE),
        (Y_TIP_START,  Z_SPINE, Z_EDGE),
    ] + tip_stations

    def blade_z_cols(y, zb, zf):
        span = zf - zb
        # Maintain shinogi ridge proportionally along the straight shaft and smoothly converge at the chisel tip
        u_sh = (Z_BEVEL_RIDGE - Z_SPINE) / (Z_EDGE - Z_SPINE)
        return [
            zb,
            zb + span * 0.16,
            zb + span * u_sh,
            zf,
        ]

    def blade_x_cols(y, zb, zf):
        # Gentle distal thickness taper along blade + razor taper at kissaki tip (keeps zero-degenerate caps!)
        t_len = np.clip((y - Y_BLADE_BASE) / (Y_TIP_APEX - Y_BLADE_BASE), 0.0, 1.0)
        t_tip = np.clip((y - Y_TIP_START) / (Y_TIP_APEX - Y_TIP_START), 0.0, 1.0)
        scale = (1.0 - 0.12 * t_len) * (1.0 - 0.68 * (t_tip ** 1.35))
        return [
            max(0.020, 0.205 * scale),
            max(0.024, 0.245 * scale),
            max(0.022, 0.232 * scale),
            max(0.014, 0.024 * (1.0 - 0.35 * t_tip)),
        ]

    def blade_uv(z_val: float, y_val: float) -> tuple[float, float]:
        # Maps onto left half [4..508, 4..1020] of the 1024x1024 blade atlas
        u = np.clip((z_val - Z_SPINE) / (Z_EDGE - Z_SPINE), 0.0, 1.0) * 504.0 + 4.0
        v = 1020.0 - np.clip((y_val - Y_BLADE_BASE) / (Y_TIP_APEX - Y_BLADE_BASE), 0.0, 1.0) * 1016.0
        return (float(u), float(v))

    p, uv, f = build_profile_panel(
        stations,
        z_cols_fn=blade_z_cols,
        x_cols_fn=blade_x_cols,
        uv_side_fn=blade_uv,
        uv_rim_box=(524.0, 12.0, 1012.0, 1012.0),
    )
    return [("02_blade", "frosted_tangdao_blade", p, uv, f)]


# ---------------------------------------------------------------------------
# 4. OBJ, MTL, Blockbench 5.0 .bbmodel & NeoForge 1.21.1 Composite Exporters
# ---------------------------------------------------------------------------
def write_obj_and_mtl(obj_path: Path, mtl_path: Path, mtl_name: str, tex_ref: str,
                      meshes: list[tuple[str, np.ndarray, np.ndarray, np.ndarray]],
                      tex_size: int, emissive: bool, neoforge_mode: bool,
                      alpha_d: float = 1.0):
    ka = "1 1 1" if emissive else "0 0 0"
    mtl_lines = [
        f"newmtl {mtl_name}",
        f"Ka {ka}",
        "Kd 1 1 1",
        "Ks 0 0 0",
        f"d {1.0 if neoforge_mode else alpha_d:.3f}",
    ]
    if not neoforge_mode:
        mtl_lines.append("illum 1")
    mtl_lines.append(f"map_Kd {tex_ref}")
    if emissive and not neoforge_mode:
        mtl_lines.append("Ke 1 1 1")
        mtl_lines.append(f"map_Ke {tex_ref}")
    mtl_path.write_text("\n".join(mtl_lines) + "\n", encoding="ascii")

    offset = np.array([8.0, 0.0, 8.0]) if neoforge_mode else np.array([0.0, 0.0, 0.0])
    scale = 1.0 / 16.0 if neoforge_mode else 1.0

    lines = [f"mtllib {mtl_path.name}"]
    nv = nt = nn = 1
    for mname, pos, uv, faces in meshes:
        lines.append(f"g {mname}")
        lines.append(f"usemtl {mtl_name}")
        pos_out = (pos + offset) * scale
        for row in pos_out:
            lines.append(f"v {row[0]:.8f} {row[1]:.8f} {row[2]:.8f}")
        for u, v in uv:
            u_norm = u / tex_size
            v_norm = (v / tex_size) if neoforge_mode else (1.0 - v / tex_size)
            lines.append(f"vt {u_norm:.8f} {v_norm:.8f}")

        tri = pos[faces]
        facen = unit(np.cross(tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0]))
        near = [[] for _ in range(len(pos))]
        for r, tri_ids in enumerate(faces):
            for k in tri_ids:
                near[k].append(r)

        thresh = 0.78  # Crisp split along Tang-Dao bevels & sci-fi chamfers
        normtable = {}
        flines = []
        for r, tri_ids in enumerate(faces):
            idx_s = []
            for k in tri_ids:
                sel = facen[near[k]]
                nrm = tuple(unit(sel[(sel @ facen[r]) > thresh].sum(axis=0)).round(7))
                ni = normtable.setdefault(nrm, nn + len(normtable))
                idx_s.append(f"{nv + k}/{nt + k}/{ni}")
            flines.append("f " + " ".join(idx_s))
        for nrm in normtable:
            lines.append(f"vn {nrm[0]:.7f} {nrm[1]:.7f} {nrm[2]:.7f}")
        lines.extend(flines)
        nv += len(pos)
        nt += len(pos)
        nn += len(normtable)

    obj_path.write_text("\n".join(lines) + "\n", encoding="ascii")


def write_combined_obj(obj_path: Path, mtl_path: Path,
                       channels: list[tuple[str, str, int, bool, float, list]]):
    """Write a single multi-material OBJ + MTL for instant Blender/viewer drag-and-drop preview."""
    mtl_lines = []
    for mat_n, tex_rel, _, emissive, alpha_d, _ in channels:
        mtl_lines += [
            f"newmtl {mat_n}",
            f"Ka {'1 1 1' if emissive else '0 0 0'}",
            "Kd 1 1 1",
            "Ks 0 0 0",
            f"d {alpha_d:.3f}",
            "illum 1",
            f"map_Kd {tex_rel}",
        ]
        if emissive:
            mtl_lines += ["Ke 1 1 1", f"map_Ke {tex_rel}"]
        mtl_lines.append("")
    mtl_path.write_text("\n".join(mtl_lines), encoding="ascii")

    lines = [f"mtllib {mtl_path.name}"]
    nv = nt = nn = 1
    for mat_n, _, tex_size, _, _, mlist in channels:
        for mname, pos, uv, faces in mlist:
            lines += [f"o {mname}", f"usemtl {mat_n}"]
            for r in pos:
                lines.append(f"v {r[0]:.8f} {r[1]:.8f} {r[2]:.8f}")
            for u, v in uv:
                lines.append(f"vt {u / tex_size:.8f} {1.0 - v / tex_size:.8f}")
            tri = pos[faces]
            facen = unit(np.cross(tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0]))
            near = [[] for _ in range(len(pos))]
            for ri, tids in enumerate(faces):
                for k in tids:
                    near[k].append(ri)
            ntab = {}
            fls = []
            for ri, tids in enumerate(faces):
                idx_s = []
                for k in tids:
                    sel = facen[near[k]]
                    nrm = tuple(unit(sel[(sel @ facen[ri]) > 0.78].sum(axis=0)).round(7))
                    ni = ntab.setdefault(nrm, nn + len(ntab))
                    idx_s.append(f"{nv + k}/{nt + k}/{ni}")
                fls.append("f " + " ".join(idx_s))
            for nrm in ntab:
                lines.append(f"vn {nrm[0]:.7f} {nrm[1]:.7f} {nrm[2]:.7f}")
            lines.extend(fls)
            nv += len(pos)
            nt += len(pos)
            nn += len(ntab)
    obj_path.write_text("\n".join(lines) + "\n", encoding="ascii")


def encode_bb_free_tex(name: str, img: Image.Image, idx: int) -> dict:
    buf = io.BytesIO()
    img.save(buf, "PNG")
    return {
        "name": f"{name}.png",
        "folder": "",
        "namespace": NAMESPACE,
        "id": str(idx),
        "width": img.width,
        "height": img.height,
        "uv_width": img.width,
        "uv_height": img.height,
        "visible": True,
        "uuid": uid(f"tex.{name}"),
        "internal": True,
        "saved": True,
        "render_mode": "default",
        "render_sides": "front",
        "source": "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode("ascii"),
    }


def write_bb_free_model(out_path: Path, label: str,
                        grouped: list[tuple[str, str, int, np.ndarray, np.ndarray, np.ndarray]],
                        textures: list[dict]):
    els, grps, tree = [], [], []
    for gi, gname in enumerate(dict.fromkeys(x[0] for x in grouped)):
        gu = uid(f"grp.{label}.{gname}")
        grps.append({"name": gname, "uuid": gu, "origin": [0, 0, 0], "children": [], "color": gi % 8, "isOpen": True})
        branch = {"uuid": gu, "children": [], "isOpen": True}
        tree.append(branch)
        for g, mname, tex_i, p, uv, f in grouped:
            if g != gname:
                continue
            mu = uid(f"mesh.{label}.{mname}")
            branch["children"].append(mu)
            keys = [f"v{j:04x}" for j in range(len(p))]
            vv = dict(zip(keys, p.round(6).tolist()))
            faces_dict = {
                f"f{k:04x}": {
                    "vertices": [keys[j] for j in row],
                    "uv": {keys[j]: uv[j].round(3).tolist() for j in row},
                    "texture": tex_i,
                }
                for k, row in enumerate(f)
            }
            els.append({
                "type": "mesh",
                "uuid": mu,
                "name": mname,
                "color": gi % 8,
                "origin": [0, 0, 0],
                "rotation": [0, 0, 0],
                "vertices": vv,
                "faces": faces_dict,
                "export": True,
                "visibility": True,
                "shading": "flat",
            })
    doc = {
        "meta": {"format_version": "5.0", "model_format": "free", "box_uv": False},
        "name": label,
        "resolution": {"width": 1024, "height": 1024},
        "elements": els,
        "groups": grps,
        "outliner": tree,
        "textures": textures,
    }
    out_path.write_text(json.dumps(doc, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")


def neoforge_twin_tangdao_display() -> dict:
    """Display transforms tuned specifically for compact nimble short Tang-Dao twin blades (33.0u total)."""
    return {
        "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0.0, 5.2, 1.0], "scale": [0.56, 0.56, 0.56]},
        "thirdperson_lefthand":  {"rotation": [0, 0, 0], "translation": [0.0, 5.2, 1.0], "scale": [0.56, 0.56, 0.56]},
        "firstperson_righthand": {"rotation": [0, 0, 0], "translation": [0.0, 5.888, 0.0], "scale": [0.46, 0.46, 0.46]},
        "firstperson_lefthand":  {"rotation": [0, 0, 0], "translation": [0.0, 5.888, 0.0], "scale": [0.46, 0.46, 0.46]},
        "ground":                {"rotation": [0, 0, 45], "translation": [0.0, 3.4, 0.0], "scale": [0.36, 0.36, 0.36]},
        "gui":                   {"rotation": [0, 90, -45], "translation": [-1.2, -1.2, 0.0], "scale": [0.44, 0.44, 0.44]},
        "head":                  {"rotation": [0, 90, -45], "translation": [0.0, 11.0, 0.0], "scale": [0.50, 0.50, 0.50]},
        "fixed":                 {"rotation": [0, -90, 45], "translation": [1.2, -1.2, 0.0], "scale": [0.46, 0.46, 0.46]},
    }


def main():
    body_img = make_body_texture()
    trim_img = make_trim_glow_texture()
    blade_static_img, blade_anim_img, blade_mcmeta = make_blade_textures()

    body_img.save(TEX_DIR / "miku_tangdao_body.png")
    trim_img.save(TEX_DIR / "miku_tangdao_trim_glow.png")
    blade_static_img.save(TEX_DIR / "miku_tangdao_blade_static.png")
    blade_anim_img.save(TEX_DIR / "miku_tangdao_blade.png")
    (TEX_DIR / "miku_tangdao_blade.png.mcmeta").write_text(
        json.dumps(blade_mcmeta, indent=2) + "\n", encoding="utf-8"
    )

    body_parts = build_body_parts()
    trim_parts = build_trim_glow_parts()
    blade_parts = build_blade_parts()

    # 1) Strict Geometry Audit (manifold edge twin check, positive volume, non-degenerate areas, UV bounds)
    audit = {"parts": {}, "totals": {}}
    all_named = (
        [(m[1], m[2], m[3], m[4], 1024) for m in body_parts]
        + [(m[1], m[2], m[3], m[4], 512) for m in trim_parts]
        + [(m[1], m[2], m[3], m[4], 1024) for m in blade_parts]
    )
    total_tris = 0
    total_verts = 0
    bb_min = np.array([1e9, 1e9, 1e9])
    bb_max = np.array([-1e9, -1e9, -1e9])

    for name, pos, uv, faces, tsz in all_named:
        tri = pos[faces]
        cross = np.cross(tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0])
        areas = 0.5 * np.linalg.norm(cross, axis=1)
        vol6 = float(np.sum(np.einsum("ij,ij->i", tri[:, 0], np.cross(tri[:, 1], tri[:, 2]))))
        assert areas.min() > 1e-8, f"Degenerate tri in {name}: {areas.min()}"
        _, ids = np.unique(np.round(pos, 7), axis=0, return_inverse=True)
        welded = ids.reshape(-1)[faces]
        edges = np.stack((welded, np.roll(welded, -1, axis=1)), axis=-1).reshape(-1, 2)
        directed = set(map(tuple, edges.tolist()))
        assert len(directed) == len(edges) and all((b, a) in directed for a, b in directed), f"Non-manifold in {name}"
        assert vol6 > 0, f"Inverted winding in {name}: vol6={vol6}"
        assert uv.min() >= 0.0 and uv.max() <= tsz, f"UV out of bounds in {name}: [{uv.min()}, {uv.max()}] vs {tsz}"

        bb_min = np.minimum(bb_min, pos.min(axis=0))
        bb_max = np.maximum(bb_max, pos.max(axis=0))
        audit["parts"][name] = {
            "vertices": int(len(pos)),
            "triangles": int(len(faces)),
            "min_tri_area": round(float(areas.min()), 7),
            "closed_positive_volume": True,
            "watertight_manifold": True,
        }
        total_tris += len(faces)
        total_verts += len(pos)

    audit["totals"] = {
        "body_triangles": sum(len(x[4]) for x in body_parts),
        "trim_glow_triangles": sum(len(x[4]) for x in trim_parts),
        "blade_triangles": sum(len(x[4]) for x in blade_parts),
        "single_blade_total_triangles": total_tris,
        "dual_wield_total_triangles": total_tris * 2,
        "single_blade_total_vertices": total_verts,
        "bbox_min": np.round(bb_min, 4).tolist(),
        "bbox_max": np.round(bb_max, 4).tolist(),
        "total_length_bb_units": round(float(bb_max[1] - bb_min[1]), 4),
    }
    (OUT / "audits" / "geometry_audit.json").write_text(json.dumps(audit, indent=2), encoding="utf-8")

    # 2) Editable Blockbench 5.0 free-mesh .bbmodel
    bb_tx = [
        encode_bb_free_tex("miku_tangdao_body", body_img, 0),
        encode_bb_free_tex("miku_tangdao_trim_glow", trim_img, 1),
        encode_bb_free_tex("miku_tangdao_blade_static", blade_static_img, 2),
    ]
    # Note: Blockbench free-mesh uses pixel UVs matching texture uv_width/uv_height!
    grouped_bb = (
        [(g, n, 0, p, uv, f) for g, n, p, uv, f in body_parts]
        + [(g, n, 1, p, uv, f) for g, n, p, uv, f in trim_parts]
        + [(g, n, 2, p, uv, f) for g, n, p, uv, f in blade_parts]
    )
    write_bb_free_model(OUT / "miku_tangdao_mesh.bbmodel", "miku_tangdao_mesh", grouped_bb, bb_tx)

    # 3) General-Purpose 3D OBJ + MTL (for Blender, viewers, offline proofs)
    body_m = [(x[1], x[2], x[3], x[4]) for x in body_parts]
    trim_m = [(x[1], x[2], x[3], x[4]) for x in trim_parts]
    blade_m = [(x[1], x[2], x[3], x[4]) for x in blade_parts]

    write_obj_and_mtl(OBJ_DIR / "miku_tangdao_body.obj", OBJ_DIR / "miku_tangdao_body.mtl",
                      "miku_tangdao_body", "../textures/miku_tangdao_body.png",
                      body_m, 1024, emissive=False, neoforge_mode=False)
    write_obj_and_mtl(OBJ_DIR / "miku_tangdao_trim_glow.obj", OBJ_DIR / "miku_tangdao_trim_glow.mtl",
                      "miku_tangdao_trim_glow", "../textures/miku_tangdao_trim_glow.png",
                      trim_m, 512, emissive=True, neoforge_mode=False)
    write_obj_and_mtl(OBJ_DIR / "miku_tangdao_blade.obj", OBJ_DIR / "miku_tangdao_blade.mtl",
                      "miku_tangdao_blade", "../textures/miku_tangdao_blade_static.png",
                      blade_m, 1024, emissive=True, neoforge_mode=False, alpha_d=0.78)
    write_combined_obj(
        OBJ_DIR / "miku_tangdao_full.obj",
        OBJ_DIR / "miku_tangdao_full.mtl",
        [
            ("miku_tangdao_body", "../textures/miku_tangdao_body.png", 1024, False, 1.0, body_m),
            ("miku_tangdao_trim_glow", "../textures/miku_tangdao_trim_glow.png", 512, True, 1.0, trim_m),
            ("miku_tangdao_blade", "../textures/miku_tangdao_blade_static.png", 1024, True, 0.78, blade_m),
        ],
    )

    # 4) NeoForge 1.21.1 Multi-Channel Composite OBJ Assets
    neo_mod = NEO_DIR / "assets" / NAMESPACE / "models" / "item"
    neo_tex = NEO_DIR / "assets" / NAMESPACE / "textures" / "item"
    neo_mod.mkdir(parents=True, exist_ok=True)
    neo_tex.mkdir(parents=True, exist_ok=True)

    for fname in (
        "miku_tangdao_body.png",
        "miku_tangdao_trim_glow.png",
        "miku_tangdao_blade.png",
        "miku_tangdao_blade.png.mcmeta",
    ):
        (neo_tex / fname).write_bytes((TEX_DIR / fname).read_bytes())

    write_obj_and_mtl(neo_mod / "miku_tangdao_body.obj", neo_mod / "miku_tangdao_body.mtl",
                      "miku_tangdao_body", "#0", body_m, 1024, emissive=False, neoforge_mode=True)
    write_obj_and_mtl(neo_mod / "miku_tangdao_trim_glow.obj", neo_mod / "miku_tangdao_trim_glow.mtl",
                      "miku_tangdao_trim_glow", "#1", trim_m, 512, emissive=True, neoforge_mode=True)
    write_obj_and_mtl(neo_mod / "miku_tangdao_blade.obj", neo_mod / "miku_tangdao_blade.mtl",
                      "miku_tangdao_blade", "#2", blade_m, 1024, emissive=True, neoforge_mode=True)

    disp = neoforge_twin_tangdao_display()
    composite_json = {
        "loader": "neoforge:composite",
        "gui_light": "front",
        "textures": {"particle": f"{NAMESPACE}:item/miku_tangdao_body"},
        "display": disp,
        "children": {
            "body": {
                "loader": "neoforge:obj",
                "model": f"{NAMESPACE}:models/item/miku_tangdao_body.obj",
                "render_type": "minecraft:solid",
                "automatic_culling": False,
                "shade_quads": True,
                "flip_v": False,
                "emissive_ambient": False,
                "textures": {
                    "0": f"{NAMESPACE}:item/miku_tangdao_body",
                    "particle": f"{NAMESPACE}:item/miku_tangdao_body",
                },
            },
            "trim_glow": {
                "loader": "neoforge:obj",
                "model": f"{NAMESPACE}:models/item/miku_tangdao_trim_glow.obj",
                "render_type": "minecraft:translucent",
                "automatic_culling": False,
                "shade_quads": False,
                "flip_v": False,
                "emissive_ambient": True,
                "textures": {
                    "1": f"{NAMESPACE}:item/miku_tangdao_trim_glow",
                    "particle": f"{NAMESPACE}:item/miku_tangdao_body",
                },
            },
            "blade": {
                "loader": "neoforge:obj",
                "model": f"{NAMESPACE}:models/item/miku_tangdao_blade.obj",
                "render_type": "minecraft:translucent",
                "automatic_culling": False,
                "shade_quads": False,
                "flip_v": False,
                "emissive_ambient": True,
                "textures": {
                    "2": f"{NAMESPACE}:item/miku_tangdao_blade",
                    "particle": f"{NAMESPACE}:item/miku_tangdao_blade",
                },
            },
        },
        "item_render_order": ["body", "trim_glow", "blade"],
    }
    (neo_mod / "miku_tangdao_3d.json").write_text(json.dumps(composite_json, indent=2) + "\n", encoding="utf-8")

    # Standalone emissive blade-only & glow-pass models (for Iris HDR bloom dual-pass injection!)
    blade_only_json = {
        "loader": "neoforge:obj",
        "gui_light": "front",
        "model": f"{NAMESPACE}:models/item/miku_tangdao_blade.obj",
        "render_type": "minecraft:translucent",
        "automatic_culling": False,
        "shade_quads": False,
        "flip_v": False,
        "emissive_ambient": True,
        "textures": {
            "2": f"{NAMESPACE}:item/miku_tangdao_blade",
            "particle": f"{NAMESPACE}:item/miku_tangdao_blade",
        },
        "display": disp,
    }
    (neo_mod / "miku_tangdao_blade_only.json").write_text(json.dumps(blade_only_json, indent=2) + "\n", encoding="utf-8")

    (NEO_DIR / "pack.mcmeta").write_text(json.dumps({
        "pack": {"pack_format": 34, "description": "初音未来 · 科幻短唐刀双刃 高模 OBJ 资源包 (NeoForge 1.21.1)"}
    }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    zip_path = OUT / "miku_tangdao_obj_neoforge_1.21.1.zip"
    with ZipFile(zip_path, "w", ZIP_DEFLATED) as zf:
        for pth in sorted(NEO_DIR.rglob("*")):
            if pth.is_file():
                zf.write(pth, pth.relative_to(NEO_DIR).as_posix())

    print("Miku Short Tang-Dao OBJ + .bbmodel build complete!")
    print(json.dumps(audit["totals"], indent=2))
    print("NeoForge OBJ ZIP:", zip_path)


if __name__ == "__main__":
    main()
