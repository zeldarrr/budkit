"""
Makes the AirPods of the intro. From the android folder: python tools/intro_models.py app/src/main/res/raw/intro_models.bin

They are described by distance functions, turned into meshes, made lighter, and put back exactly on the surface. One unit is
one centimeter, x to the right, y up, z towards who looks. Needs numpy, scikit-image and fast-simplification.

File, little endian: what the lid turns around (3 floats), where the left bud is in the case (3 floats) and how it's turned there
(4 floats), the number of surfaces, then for each one the part it belongs to, its material (both in the order of the app), its
number of vertices, number of indices and scale (float), then the
vertices (int16: 3 for the place, 1 for the light that gets there, 3 for the normal, 1 of padding) and the
indices (uint16, padded to 4 bytes).
"""
import struct
import sys

import fast_simplification
import numpy as np
from skimage.measure import marching_cubes

SEAM = 0.90
GAP = 0.007
WALL = 0.17


def length(*v):
    return np.sqrt(sum(c * c for c in v))


def smooth_min(a, b, k):
    h = np.clip(0.5 + 0.5 * (b - a) / k, 0, 1)
    return b + (a - b) * h - k * h * (1 - h)


def smooth_max(a, b, k):
    return -smooth_min(-a, -b, k)


def rounded_box(x, y, z, hx, hy, hz, r):
    qx, qy, qz = abs(x) - hx + r, abs(y) - hy + r, abs(z) - hz + r
    return length(np.maximum(qx, 0), np.maximum(qy, 0), np.maximum(qz, 0)) + np.minimum(np.maximum(np.maximum(qx, qy), qz), 0) - r


def capsule(x, y, z, a, b, r):
    a, b = np.array(a), np.array(b)
    d = b - a
    t = np.clip(((x - a[0]) * d[0] + (y - a[1]) * d[1] + (z - a[2]) * d[2]) / d.dot(d), 0, 1)
    return length(x - a[0] - t * d[0], y - a[1] - t * d[1], z - a[2] - t * d[2]) - r


def sphere(x, y, z, c, r):
    return length(x - c[0], y - c[1], z - c[2]) - r


# ---- the bud: its head is at the origin, the side that goes in the ear is in front

TIP_CENTER = np.array([0.50, -0.29, 0.50])
TIP_AXIS = np.array([0.60, -0.27, 0.75])
TIP_AXIS = TIP_AXIS / np.linalg.norm(TIP_AXIS)


def bud(x, y, z):
    # an egg that leans towards the ear
    head = smooth_min(sphere(x, y, z, (-0.12, 0.05, -0.10), 0.70), sphere(x, y, z, (0.20, -0.14, 0.20), 0.56), 0.55)
    nozzle = capsule(x, y, z, (0.15, -0.10, 0.10), TIP_CENTER - 0.08 * TIP_AXIS, 0.31)
    head = smooth_min(head, nozzle, 0.22)
    stem = rounded_box(x - 0.02, y + 1.32, z + 0.14, 0.315, 1.03, 0.27, 0.235)
    stem = np.maximum(stem, -(y + 2.36))
    return smooth_min(head, stem, 0.13)


def tip(x, y, z):
    """In its own space: z goes out of the ear tip."""
    r = length(x, y)
    # wide and flat, like a mushroom
    k = length(r / 0.60, z / 0.40)
    dome = (k - 1) * 0.42 * np.clip(k, 0.6, 1.2)
    hole = length(x / 0.80, y / 1.12) - 0.165
    hole = np.maximum(hole, 0.17 - z)
    return smooth_max(dome, -hole, 0.13)


def tip_basis():
    w = TIP_AXIS
    u = np.cross([0, 1, 0], w)
    u /= np.linalg.norm(u)
    return u, np.cross(w, u), w


def tip_on_bud(x, y, z):
    u, v, w = tip_basis()
    x, y, z = x - TIP_CENTER[0], y - TIP_CENTER[1], z - TIP_CENTER[2]
    return tip(x * u[0] + y * u[1] + z * u[2], x * v[0] + y * v[1] + z * v[2], x * w[0] + y * w[1] + z * w[2])


# ---- the case

def outside(x, y, z):
    hx, hy, hz, r, depth_r = 3.11, 2.36, 1.09, 1.72, 0.97
    qx, qy = np.maximum(abs(x) - hx + r, 0), np.maximum(abs(y) - hy + r, 0)
    # corners that start slowly, like those of a phone
    front = (qx ** 2.35 + qy ** 2.35) ** (1 / 2.35) + np.minimum(np.maximum(abs(x) - hx + r, abs(y) - hy + r), 0) - r
    a, b = front + depth_r, abs(z) - (hz - depth_r)
    return length(np.maximum(a, 0), np.maximum(b, 0)) + np.minimum(np.maximum(a, b), 0) - depth_r


def thumb(x, y, z):
    """Where the thumb opens it."""
    return capsule(x, y, z, (-1.15, SEAM, 1.42), (1.15, SEAM, 1.42), 0.375)


HINGE = (0, 0.9, -0.98)

# where the buds are in the case, turned towards its middle
DOCK = (1.40, 0.66, 0.04)
DOCK_TURN = np.radians(52)


def docked(x, y, z):
    """The left one. The other one is on the other side of a mirror."""
    x, y, z = x + DOCK[0], y - DOCK[1], z - DOCK[2]
    c, s = np.cos(-DOCK_TURN), np.sin(-DOCK_TURN)
    x, z = c * x + s * z, -s * x + c * z
    return np.minimum(bud(x, y, z), tip_on_bud(x, y, z))


def base(x, y, z):
    shell = smooth_max(outside(x, y, z), y - (SEAM - GAP), 0.05)
    # the part that holds the buds is a bit lower than the edge
    inside = np.maximum(outside(x, y, z) + WALL, (SEAM - 0.13) - y)
    shape = smooth_max(shell, -inside, 0.06)
    holes = np.full(x.shape, 9.0)
    for lift in np.arange(0, 2.2, 0.12):
        holes = np.minimum(holes, docked(-abs(x), y - lift, z))
    # without going through the walls
    holes = smooth_max(holes - 0.055, outside(x, y, z) + 0.12, 0.10)
    shape = smooth_max(shape, -holes, 0.05)
    return smooth_max(shape, -thumb(x, y, z), 0.05)


def lid(x, y, z):
    shell = smooth_max(outside(x, y, z), (SEAM + GAP) - y, 0.05)
    shape = smooth_max(shell, -(outside(x, y, z) + WALL), 0.07)
    return smooth_max(shape, -thumb(x, y, z), 0.05)


def gradient(f, p, e):
    g = np.stack([f(*(p + e * axis).T) - f(*(p - e * axis).T) for axis in np.eye(3)], axis=1)
    return g / np.maximum(np.linalg.norm(g, axis=1, keepdims=True), 1e-9)


def mesh(f, low, high, step, triangles, occluder=None, reach=0.9, even=None):
    axes = [np.arange(a, b + step, step) for a, b in zip(low, high)]
    grid = np.meshgrid(*axes, indexing="ij")
    # one slice after the other: the memory of the computer isn't only for this
    volume = np.stack([f(*[g[i] for g in grid]) for i in range(len(axes[0]))]).astype(np.float32)
    points, faces, _, _ = marching_cubes(volume, 0.0, spacing=(step,) * 3)
    points = (points + np.array(low)).astype(np.float32)
    faces = faces.astype(np.int32)
    # only what is mostly flat: long triangles show on what is round
    if triangles:
        points, faces = fast_simplification.simplify(points, faces, target_count=triangles, agg=2)
    points = points.astype(np.float64)
    for _ in range(4):
        d = f(*points.T)
        points -= gradient(f, points, 0.004) * np.clip(d, -step, step)[:, None] * 0.9
    normals = gradient(f, points, 0.012)
    # the triangles have to face outside
    a, b, c = (points[faces[:, i]] for i in range(3))
    face = np.cross(b - a, c - a)
    wrong = (face * (normals[faces[:, 0]] + normals[faces[:, 1]] + normals[faces[:, 2]])).sum(1) < 0
    if wrong.mean() > 0.5:
        faces = faces[:, ::-1]
        wrong = ~wrong
    print("  à l'envers: %.2f %%" % (100 * wrong.mean()))
    occluder = occluder or f
    dark = np.zeros(len(points))
    weight = 1.0
    for h in np.linspace(0.06, reach, 6):
        dark += weight * np.maximum(0, h - occluder(*(points + normals * h).T)) / h
        weight *= 0.72
    light = np.clip(1 - 0.42 * dark, 0, 1)
    if even is not None:
        # long triangles would draw rays there
        light = np.where(even(points, normals), 0.88, light)
    return points, normals, light, faces


def on_bud(points, normals, light, faces):
    """From the space of the ear tip to the one of the bud."""
    turn = np.stack(tip_basis())
    return points @ turn + TIP_CENTER, normals @ turn, light, faces


def write(path, meshes):
    with open(path, "wb") as file:
        turn = (0, np.sin(DOCK_TURN / 2), 0, np.cos(DOCK_TURN / 2))
        file.write(struct.pack("<10fi", *HINGE, -DOCK[0], *DOCK[1:], *turn, len(meshes)))
        for (name, part, material), (points, normals, light, faces) in meshes.items():
            scale = float(abs(points).max())
            assert len(points) < 65536
            data = np.zeros(len(points), dtype=[("p", "<i2", 3), ("l", "<i2"), ("n", "<i2", 4)])
            data["p"] = np.round(points / scale * 32767)
            data["n"][:, :3] = np.round(normals * 32767)
            data["l"] = np.round(light * 32767)
            indices = faces.astype("<u2").tobytes()
            file.write(struct.pack("<iiiif", part, material, len(points), faces.size, scale))
            file.write(data.tobytes())
            file.write(indices + b"\0" * (-len(indices) % 4))
            print(name, len(points), "points", len(faces), "triangles, échelle %.3f" % scale)


if __name__ == "__main__":
    detail = float(sys.argv[2]) if len(sys.argv) > 2 else 1.0
    step = 0.034 / detail ** 0.5
    write(sys.argv[1], {
        ("base", 0, 0): mesh(base, (-3.3, -2.55, -1.3), (3.3, 1.1, 1.3), step, int(21000 * detail),
                     even=lambda p, n: (n[:, 1] > 0.98) & (abs(p[:, 1] - SEAM + 0.13) < 0.02)),
        ("lid", 1, 0): mesh(lid, (-3.3, 0.75, -1.3), (3.3, 2.55, 1.3), step, int(13000 * detail)),
        ("bud", 2, 1): mesh(bud, (-1.1, -2.6, -1.1), (1.2, 1.0, 1.2), 0.046 / detail ** 0.5, None, lambda *p: np.minimum(bud(*p), tip_on_bud(*p)), 0.4),
        ("tip", 2, 2): on_bud(*mesh(tip, (-0.75, -0.75, -0.6), (0.75, 0.75, 0.6), 0.05 / detail ** 0.5, None, None, 0.3)),
    })
