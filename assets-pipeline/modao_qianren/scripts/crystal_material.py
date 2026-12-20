"""Build amethyst materials in model space. Only numpy and Pillow are needed."""
from __future__ import annotations

import numpy as np


def crystal_face(width: int, height: int, aspect: float, seed: int = 2026) -> np.ndarray:
    """Rasterise in a metric where the blade is one unit wide, independent of UV packing."""
    rng = np.random.default_rng(seed)
    cols = 3
    rows = round(aspect * cols)
    iy, ix = np.mgrid[:rows, :cols]
    # Independent jitter, with a few smaller cells between neighbouring crystals.
    sites = np.stack(((ix + rng.uniform(.04, .96, ix.shape)) / cols,
                      (iy + rng.uniform(.04, .96, iy.shape)) / rows * aspect), -1).reshape(-1, 2)
    extra = sites[::9] + rng.uniform(-.12, .12, sites[::9].shape)
    sites = np.concatenate((sites, extra))
    palette = np.array([[123, 51, 191], [143, 74, 207], [159, 90, 225], [178, 107, 236],
                        [199, 129, 251], [166, 99, 218], [186, 123, 243]])
    base = palette[rng.integers(0, len(palette), len(sites))]
    slope = rng.uniform(-28, 31, (len(sites), 2))
    opacity = rng.uniform(199, 224, len(sites))
    # Restrict each stripe to neighbouring rows. Second-nearest distance gives
    # the edge of the local Voronoi cell, with antialiasing in physical units.
    out = np.zeros((height, width, 4), np.uint8)
    for y0 in range(0, height, 32):
        y1 = min(y0 + 32, height)
        yy, xx = np.mgrid[y0:y1, :width]
        x = (xx + .5) / width
        y = (yy + .5) / height * aspect
        local = np.flatnonzero((sites[:, 1] >= y.min() - 1.1) &
                               (sites[:, 1] <= y.max() + 1.1))
        d2 = ((x[..., None] - sites[local, 0]) ** 2 + (y[..., None] - sites[local, 1]) ** 2)
        order = np.argpartition(d2, kth=1, axis=2)[..., :2]
        a, b = local[order[..., 0]], local[order[..., 1]]
        nx, ny = np.moveaxis(sites[b] - sites[a], -1, 0)
        length = np.hypot(nx, ny)
        nx, ny = nx / length, ny / length
        dx, dy = x - sites[a, 0], y - sites[a, 1]
        edge = np.maximum(length * .5 - dx * nx - dy * ny, 0.)
        aa = np.maximum(np.hypot(nx / width, ny * aspect / height), .001)
        def band(radius):
            return np.clip((radius - edge) / aa + .5, 0., 1.)
        # One darker plane and one lighter plane meet at the interior of each crystal.
        plane = np.clip(.5 + .45 * (nx - ny), 0., 1.)
        intensity = (slope[a, 0] * dx + slope[a, 1] * dy) * cols
        intensity += (plane - .5) * 48 * np.clip(1. - 4.2 * edge, 0., 1.)
        # A cool central band and oblique rose highlights run across adjacent faces.
        refraction = np.sin(3.85*y + 1.55*x) * .5 + np.sin(6.25*y-2.1*x)*.25
        intensity += 13 + 36 * (2 * x - 1) ** 2 + refraction * 12
        intensity += 17 * np.clip(1.0 - np.abs(x - .21 - .11 * refraction) * 6,0,1)
        intensity += np.where((dx - .8*dy) * np.sign(slope[a,0]) > .045, 7, -4)
        color = base[a] + intensity[..., None] * [1., 1.10, .70]
        alpha = opacity[a]
        # Narrow facets catch light. The cutting edge is lilac, never white.
        bevel = np.clip((x - .82) / .18, 0, 1) ** 1.35
        color += (np.array([240., 202., 255.]) - color) * bevel[..., None] * .78
        rim = band(.023) * (.28 + .61 * plane)
        color += (np.array([242., 209., 255.]) - color) * rim[..., None]
        crack = band(.0078)
        color += (np.array([71., 33., 111.]) - color) * crack[..., None]
        alpha += (244. - alpha) * np.maximum(crack, rim)
        out[y0:y1, :, :3] = np.clip(color.round(), 0., 255.)
        out[y0:y1, :, 3] = alpha.round()
    return out


def paint_shards(atlas: np.ndarray, shards: list) -> None:
    """Use the actual UV triangle fans. Each OBJ samples a single cut gem, never a mosaic."""
    for index, (_, pos, uv, _) in enumerate(shards):
        center = uv[0]
        ring = uv[1:len(uv)//2]
        lo = np.floor(ring.min(0)).astype(int) - 7
        hi = np.ceil(ring.max(0)).astype(int) + 7
        yy, xx = np.mgrid[lo[1]:hi[1], lo[0]:hi[0]]
        ray = np.stack([xx + .5, yy + .5], -1) - center
        # Each side of this convex crystal lies at radial distance 1 on its
        # own plane. The maximum identifies the face containing a texture pixel.
        edge = np.roll(ring, -1, axis=0) - ring
        plane = np.stack([edge[:, 1], -edge[:, 0]], -1)
        plane /= ((ring - center) * plane).sum(1)[:, None]
        distances = ray @ plane.T
        face = distances.argmax(-1)
        radius = np.minimum(1., distances.max(-1))
        # Offset the highlight of each variant. Neighbour faces alternate
        # between amethyst and lavender even at a small in-game pixel size.
        n = len(ring)
        angles = (np.arange(n) + index * .61) * (2. * np.pi / n)
        tones = .55 + .25 * np.cos(angles) + .18 * np.where(np.arange(n) % 2, 1., -1.)
        facet = tones[face]
        dark = np.array([106., 39., 183.])
        light = np.array([231., 177., 255.])
        color = dark + (light - dark) * facet[..., None]
        color += (1. - radius[..., None]) * [27., 18., 13.]
        # Crisp internal bevel, then a dark-violet hairline around the perimeter.
        # The boundary between two cuts catches a thin internal reflection.
        second = np.partition(distances, -2, axis=-1)[..., -2]
        ridge = np.clip(1.-(distances.max(-1)-second)*25,0.,1.) * (.15+.46*facet)
        color += (np.array([244.,211.,255.]) - color) * ridge[...,None]
        gleam = np.clip((radius - .75) * 6.8, 0., 1.) * (.61 + .32 * facet)
        color += (np.array([245., 206., 255.]) - color) * gleam[..., None]
        outline = np.clip((radius - .941) * 40., 0., 1.)
        color += (np.array([71., 31., 126.]) - color) * outline[..., None]
        alpha = 211 + 15 * facet + 20 * np.maximum(outline, gleam)
        region = atlas[lo[1]:hi[1], lo[0]:hi[0]]
        region[..., :3] = np.clip(color.round(), 0., 255.)
        region[..., 3] = alpha.round()
