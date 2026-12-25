"""Draws the noise the explosion and black hole shaders read. Tiles in both directions.
Red: billowing lumps (smoke), green: soft clouds, blue: thin ridges (cracks and streaks)."""
import os
import numpy as np
from PIL import Image

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../mod/src/main/resources/assets/tiktokchaos/textures/fx')
S = 256
rng = np.random.default_rng(7)
yy, xx = np.mgrid[0:S, 0:S] / S


def lumps(n):
    """Distance to the nearest of n x n jittered points, as round bumps: 1 in the middle, 0 at the borders."""
    pts = (np.stack(np.meshgrid(np.arange(n), np.arange(n)), -1).reshape(-1, 2) + rng.random((n * n, 2))) / n
    best = np.full((S, S), 9.0)
    for px, py in pts:
        dx = np.abs(xx - px); dy = np.abs(yy - py)
        best = np.minimum(best, np.hypot(np.minimum(dx, 1 - dx), np.minimum(dy, 1 - dy)))
    return np.clip(1 - (best * n / 1.05) ** 2, 0, 1)


def cracks(n):
    """Bright where the two nearest points are equally far away."""
    pts = (np.stack(np.meshgrid(np.arange(n), np.arange(n)), -1).reshape(-1, 2) + rng.random((n * n, 2))) / n
    all_ = np.stack([np.hypot(np.minimum(np.abs(xx - px), 1 - np.abs(xx - px)), np.minimum(np.abs(yy - py), 1 - np.abs(yy - py))) for px, py in pts])
    two = np.partition(all_, 1, 0)[:2] * n
    return np.exp(-(two[1] - two[0]) * 7)


def smooth(n):
    g = rng.random((n, n))
    x, y = xx * n, yy * n
    xi, yi = x.astype(int), y.astype(int)
    fx, fy = x - xi, y - yi
    fx, fy = fx ** 3 * (fx * (fx * 6 - 15) + 10), fy ** 3 * (fy * (fy * 6 - 15) + 10)
    at = lambda a, b: g[b % n, a % n]
    return (at(xi, yi) * (1 - fx) + at(xi + 1, yi) * fx) * (1 - fy) + (at(xi, yi + 1) * (1 - fx) + at(xi + 1, yi + 1) * fx) * fy


def level(a): return (a - a.min()) / (a.max() - a.min())


r = level(sum(lumps(n) * w for n, w in ((4, 1), (8, .55), (16, .3), (32, .16))))
g = level(sum(smooth(n) * w for n, w in ((4, 1), (8, .5), (16, .25), (32, .13), (64, .06))))
b = level(sum(cracks(n) * w for n, w in ((5, 1), (11, .5), (20, .25))))
os.makedirs(OUT, exist_ok=True)
Image.fromarray((np.stack([r, g, b], -1) * 255).astype('uint8')).save(f'{OUT}/noise.png')
