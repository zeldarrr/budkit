"""
Makes the AirPods of the intro. From the android folder: python tools/intro_models.py app/src/main/res/raw/intro_models.bin

They are described by distance functions, turned into meshes, made lighter, and put back exactly on the surface. One unit is
one centimeter, x to the right, y up, z towards who looks. Needs numpy, scipy, scikit-image and fast-simplification.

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
from scipy.ndimage import gaussian_filter, map_coordinates, spline_filter
from skimage.measure import marching_cubes

SEAM = 0.87
GAP = 0.003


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


def cone(x, y, z, a, b, ra, rb):
    """Between two spheres that don't have the same size."""
    a, b = np.array(a), np.array(b)
    d = b - a
    t = np.clip(((x - a[0]) * d[0] + (y - a[1]) * d[1] + (z - a[2]) * d[2]) / d.dot(d), 0, 1)
    return length(x - a[0] - t * d[0], y - a[1] - t * d[1], z - a[2] - t * d[2]) - ra - (rb - ra) * t


def ellipsoid(x, y, z, c, r):
    x, y, z = x - c[0], y - c[1], z - c[2]
    k = length(x / r[0], y / r[1], z / r[2])
    return k * (k - 1) / np.maximum(length(x / r[0] ** 2, y / r[1] ** 2, z / r[2] ** 2), 1e-6)


# ---- the left bud: its head is at the origin, the side that goes in the ear is in front, its stem is behind

TIP_CENTER = np.array([0.70, -0.25, 0.785])
TIP_AXIS = np.array([0.67, -0.22, 0.71])
TIP_AXIS = TIP_AXIS / np.linalg.norm(TIP_AXIS)

STEM = (-0.27, -0.86)
STEM_RADIUS = 0.337
FOOT = -2.24


# From the stem to the head: the middle of each egg, half of its long side, of its short side, and of its depth.
# They all lean the same way: up behind, down towards the ear canal.
SPINE = np.array([
    (-0.270, -0.80, -0.860, 0.336, 0.336, 0.336),
    (-0.270, -0.52, -0.860, 0.337, 0.337, 0.337),
    (-0.269, -0.29, -0.843, 0.341, 0.341, 0.340),
    (-0.258, -0.11, -0.780, 0.358, 0.358, 0.355),
    (-0.232, 0.03, -0.672, 0.398, 0.398, 0.392),
    (-0.172, 0.105, -0.530, 0.465, 0.470, 0.445),
    (-0.085, 0.135, -0.360, 0.575, 0.548, 0.500),
    (-0.005, 0.130, -0.190, 0.712, 0.612, 0.525),
    (0.042, 0.100, -0.020, 0.812, 0.670, 0.540),
    (0.060, 0.065, 0.140, 0.872, 0.722, 0.545),
    (0.057, 0.038, 0.300, 0.898, 0.755, 0.535),
])
LEAN = np.radians(-32)


def curve(points, count):
    """A smooth line through these points."""
    padded = np.vstack([2 * points[0] - points[1], points, 2 * points[-1] - points[-2]])
    result = []
    for t in np.linspace(0, len(points) - 1.0001, count):
        i, k = int(t), t - int(t)
        a, b, c, d = padded[i:i + 4]
        result.append(0.5 * (2 * b + (c - a) * k + (2 * a - 5 * b + 4 * c - d) * k * k + (3 * b - a - 3 * c + d) * k ** 3))
    return np.array(result)


def rough_bud(x, y, z):
    # what touches the ear goes backwards
    sx = x + 0.60 * np.maximum(z - 0.20, 0) ** 2
    c, s = np.cos(LEAN), np.sin(LEAN)
    # it bends from the stem to the head without a neck
    head = np.full(np.shape(x), 9.0)
    for cx, cy, cz, long, short, deep in curve(SPINE, 60):
        dx, dy = sx - cx, y - cy
        head = np.minimum(head, ellipsoid(dx * c + dy * s, dy * c - dx * s, z, (0, 0, cz), (long, short, deep)))
    # a cylinder with a round end
    edge = 0.16
    out = length((x - STEM[0]) * 1.015, (z - STEM[1]) * 0.99) - STEM_RADIUS + edge
    end = np.maximum(FOOT + edge - y, y + 0.55)
    stem = length(np.maximum(out, 0), np.maximum(end, 0)) + np.minimum(np.maximum(out, end), 0) - edge
    return smooth_min(head, stem, 0.02)


def in_grid(f, low, high, step):
    axes = [np.arange(a, b + step, step) for a, b in zip(low, high)]
    grid = np.meshgrid(*axes, indexing="ij")
    return axes, grid, f(*grid)


def between(axes, volume, step):
    """A function that reads this grid, smooth between its points."""
    values = spline_filter(volume, order=3)

    def read(x, y, z):
        inside = [np.clip(v, a[0], a[-1]) for v, a in zip((x, y, z), axes)]
        places = np.stack([(np.asarray(v, dtype=float) - a[0]) / step for v, a in zip(inside, axes)])
        outside = length(*(v - i for v, i in zip((x, y, z), inside)))
        return map_coordinates(values, places, order=3, prefilter=False, mode="nearest") + outside

    return read


def polish(f, low, high, step):
    """The same shape without its small bumps, and with a wide curve where the head leaves the stem."""
    axes, (x, y, z), volume = in_grid(f, low, high, step)
    fine, wide = (gaussian_filter(volume, amount / step, mode="nearest") for amount in (0.045, 0.17))
    under = np.exp(-(((x + 0.22) / 0.42) ** 2 + ((y + 0.52) / 0.26) ** 2 + ((z + 0.36) / 0.24) ** 2))
    # it takes a bit away from what is round
    return between(axes, fine + (wide - fine) * under - 0.003, step)


smooth_bud = polish(rough_bud, (-1.15, -2.55, -1.5), (1.3, 1.15, 1.2), 0.03)


def bud(x, y, z):
    # where the fingers press it
    shape = smooth_max(smooth_bud(x, y, z), -capsule(x, y, z, (0.32, -1.00, -0.95), (0.32, -1.50, -0.95), 0.27), 0.02)
    # what holds the ear tip
    neck = TIP_CENTER - 0.30 * TIP_AXIS
    return smooth_min(shape, capsule(x, y, z, neck - 0.3 * TIP_AXIS, neck, 0.40), 0.14)


def tip(x, y, z):
    """In its own space: z goes out of the ear tip."""
    # a soft cushion: almost flat behind, thinner and rounder in front
    r = length(x, y / 1.02)
    front = z > 0
    size, power = np.where(front, 0.53, 0.45), np.where(front, 2.35, 3.0)
    wide, deep = r / 0.605, abs(z + 0.02) / size
    k = np.maximum((wide ** power + deep ** power) ** (1 / power), 1e-3)
    cushion = (k - 1) / np.maximum(length((wide / k) ** (power - 1) / 0.605, (deep / k) ** (power - 1) / size), 1e-3)
    # open behind, where it goes around the bud
    cushion = smooth_max(cushion, -(length(np.maximum(r - 0.38, 0), np.maximum(z + 0.31, 0)) - 0.07), 0.08)
    # an oval hole that leans, with a very round edge
    c, s = np.cos(HOLE_LEAN), np.sin(HOLE_LEAN)
    hole = length((x * c - y * s) / 0.80, (x * s + y * c) / 1.22) - 0.205
    bottom = np.maximum(np.maximum(cushion, hole - 0.10), z - TIP_FLOOR)
    return np.minimum(smooth_max(cushion, -hole, 0.29), bottom)


# how deep the hole of the ear tip is
TIP_FLOOR = 0.12
HOLE_LEAN = np.radians(24)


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
    hx, hy, hz, r = 3.11, 2.36, 1.09, 1.72
    # how far the round edges go, along the front and along the depth
    along, deep = 1.24, 1.06
    qx, qy = np.maximum(abs(x) - hx + r, 0), np.maximum(abs(y) - hy + r, 0)
    # corners that start slowly, like those of a phone
    front = (qx ** 2.35 + qy ** 2.35) ** (1 / 2.35) + np.minimum(np.maximum(abs(x) - hx + r, abs(y) - hy + r), 0) - r
    a, b = np.maximum(front + along, 0) / along, np.maximum(abs(z) - hz + deep, 0) / deep
    k = np.maximum((a ** 2.1 + b ** 2.1) ** (1 / 2.1), 1e-3)
    edge = (k - 1) / np.maximum(length((a / k) ** 1.1 / along, (b / k) ** 1.1 / deep), 0.5)
    return np.where(k > 0.35, edge, np.maximum(front, abs(z) - hz))


def thumb(x, y, z):
    """Where the thumb opens it: a shallow place with a clear edge."""
    shape = length(np.maximum(abs(x) - 1.215, 0), y - SEAM) - 0.16
    return bowl(shape, 1.056 - z, 0.05)


def outline(corners, r):
    """Seen from above, a round shape that goes near these corners: a function of x and z."""
    corners = np.array(corners)
    line = curve(np.vstack([corners[-2:], corners, corners[:3]]), 24 * (len(corners) + 4))[48:-48 + 1]
    step = 0.02
    xs, zs = np.arange(-3.4, 0.6, step), np.arange(-1.5, 1.5, step)
    x, z = np.meshgrid(xs, zs, indexing="ij")
    best, inside = np.full(x.shape, 1e9), np.zeros(x.shape, bool)
    for (ax, az), (bx, bz) in zip(line, np.roll(line, -1, axis=0)):
        ex, ez, wx, wz = bx - ax, bz - az, x - ax, z - az
        t = np.clip((wx * ex + wz * ez) / max(ex * ex + ez * ez, 1e-12), 0, 1)
        best = np.minimum(best, length(wx - ex * t, wz - ez * t))
        # how many times a line that leaves from there crosses it
        crosses = (az > z) != (bz > z)
        inside ^= crosses & (wx < (z - az) * ex / (ez if ez else 1e-12))
    values = spline_filter(gaussian_filter(np.where(inside, -best, best) - r, 0.05 / step), order=3)

    def read(x, z):
        places = np.stack([(np.clip(x, xs[0], xs[-1]) - xs[0]) / step, (np.clip(z, zs[0], zs[-1]) - zs[0]) / step])
        return map_coordinates(values, places, order=3, prefilter=False, mode="nearest")

    return read


def bowl(around, above, r):
    """Round at the bottom. Both are distances: to its sides, and to its bottom."""
    a, b = around + r, above + r
    return length(np.maximum(a, 0), np.maximum(b, 0)) + np.minimum(np.maximum(a, b), 0) - r


# seen from above, for the left bud: it leans, so the front corner outside isn't needed
around_base = outline([(-0.57, 0.09), (-0.80, 0.32), (-1.70, 0.31), (-2.31, -0.22), (-1.55, -0.18), (-0.80, -0.14)], 0.45)
around_lid = outline([(-0.58, 0.0), (-0.95, 0.38), (-1.93, 0.42), (-2.27, -0.30), (-1.60, -0.36), (-0.95, -0.36)], 0.50)


# what the lid turns around
HINGE = (0, 1.07, -0.99)

# where the left bud is in the case: its stem leans out and back, and the ear tips face each other
DOCK = np.array([-1.72, 1.13, 0.015])
DOCK_LEAN = np.array([-0.31, 1, -0.36]) / np.linalg.norm([-0.31, 1, -0.36])
DOCK_TURN = np.radians(46)


def times(p, q):
    (ax, ay, az, aw), (bx, by, bz, bw) = p, q
    return np.array([
        aw * bx + ax * bw + ay * bz - az * by, aw * by - ax * bz + ay * bw + az * bx,
        aw * bz + ax * by - ay * bx + az * bw, aw * bw - ax * bx - ay * by - az * bz
    ])


def dock_rotation():
    axis = np.cross([0, 1, 0], DOCK_LEAN)
    angle = np.arccos(DOCK_LEAN[1])
    lean = np.append(axis / np.linalg.norm(axis) * np.sin(angle / 2), np.cos(angle / 2))
    return times(lean, (0, np.sin(DOCK_TURN / 2), 0, np.cos(DOCK_TURN / 2)))


def dock_matrix():
    qx, qy, qz, qw = dock_rotation()
    return np.array([
        [1 - 2 * (qy * qy + qz * qz), 2 * (qx * qy - qz * qw), 2 * (qx * qz + qy * qw)],
        [2 * (qx * qy + qz * qw), 1 - 2 * (qx * qx + qz * qz), 2 * (qy * qz - qx * qw)],
        [2 * (qx * qz - qy * qw), 2 * (qy * qz + qx * qw), 1 - 2 * (qx * qx + qy * qy)]
    ])


def docked(x, y, z):
    """The left one. The other one is on the other side of a mirror."""
    m = dock_matrix()
    x, y, z = x - DOCK[0], y - DOCK[1], z - DOCK[2]
    x, y, z = (m[0][i] * x + m[1][i] * y + m[2][i] * z for i in range(3))
    return np.minimum(bud(x, y, z), tip_on_bud(x, y, z))


def way_out(x, y, z):
    """All the places the left bud goes through when it leaves: the same way as in IntroTimeline.kt."""
    path = np.full(np.shape(x), 9.0)
    for height in np.arange(0, 1.9, 0.055):
        way = np.array([0, height, 0]) + (DOCK_LEAN - [0, 1, 0]) * (1 - np.exp(-height))
        path = np.minimum(path, docked(x - way[0], y - way[1], z - way[2]))
    return path


def inside_base(x, y, z):
    foot = DOCK + dock_matrix() @ (STEM[0], FOOT + 0.36, STEM[1])
    well = capsule(x, y, z, foot, foot + 3 * DOCK_LEAN, 0.375)
    basin = bowl(around_base(x, z), 0.44 - y, 0.42)
    return smooth_min(smooth_min(basin, well, 0.22), way_out(x, y, z) - 0.004, 0.05)


INSIDE_STEP = 0.04
inside_axes, _, inside_volume = in_grid(inside_base, (-3.2, -1.8, -1.2), (0.2, 1.4, 1.2), INSIDE_STEP)
holes_of_base = between(inside_axes, gaussian_filter(inside_volume, 0.9), INSIDE_STEP)


def base(x, y, z):
    shape = smooth_max(outside(x, y, z), y - (SEAM - GAP), 0.022)
    # without going through the walls
    holes = smooth_max(holes_of_base(-abs(x), y, z), outside(x, y, z) + 0.12, 0.10)
    return smooth_max(smooth_max(shape, -holes, 0.10), -thumb(x, y, z), 0.025)


def hinge(x, y, z):
    """The metal plate that holds the lid. It stays with the base, and ends before what is inside the lid once it's open."""
    return rounded_box(x, y - 0.915, z + 1.072, 0.80, 0.155, 0.022, 0.02)


def lid(x, y, z):
    shape = smooth_max(outside(x, y, z), (SEAM + GAP) - y, 0.022)
    basin = bowl(around_lid(-abs(x), z), y - 2.16, 0.75)
    shape = smooth_max(shape, -smooth_max(basin, outside(x, y, z) + 0.12, 0.16), 0.12)
    # the plate has its own place
    shape = smooth_max(shape, -rounded_box(x, y - 0.915, z + 1.11, 0.815, 0.17, 0.068, 0.03), 0.015)
    return smooth_max(shape, -thumb(x, y, z), 0.025)


def gradient(f, p, e):
    g = np.stack([f(*(p + e * axis).T) - f(*(p - e * axis).T) for axis in np.eye(3)], axis=1)
    return g / np.maximum(np.linalg.norm(g, axis=1, keepdims=True), 1e-9)


def mesh(f, low, high, step, triangles, occluder=None, reach=0.9, even=None, darkest=0.0):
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
        # an edge that is only round isn't in the shade
        dark += weight * np.maximum(0, 0.75 * h - occluder(*(points + normals * h).T)) / (0.75 * h)
        weight *= 0.72
    light = np.clip(1 - 0.42 * dark, 0, 1)
    light = darkest + (1 - darkest) * light
    if even is not None:
        # long triangles would draw rays there
        light = np.where(even(points, normals), 0.97, light)
    return points, normals, light, faces


def on_bud(points, normals, light, faces):
    """From the space of the ear tip to the one of the bud."""
    turn = np.stack(tip_basis())
    return points @ turn + TIP_CENTER, normals @ turn, light, faces


LETTERS = {
    "L": [[(-0.05, 0.10), (-0.05, -0.10), (0.055, -0.10)]],
    "R": [[(-0.05, -0.10), (-0.05, 0.10), (0.005, 0.10), (0.038, 0.092), (0.055, 0.072), (0.058, 0.048), (0.050, 0.022), (0.030, 0.006),
           (0.0, 0.0), (-0.05, 0.0)], [(0.006, 0.0), (0.062, -0.10)]]
}


def letter(name, mirrored):
    """Written on the front of the stem. The right bud is drawn in a mirror: what's on it has to be backwards here."""
    points, faces = [], []
    for line in LETTERS[name]:
        for a, b in zip(line, line[1:]):
            a, b = np.array(a), np.array(b)
            along = (b - a) / np.linalg.norm(b - a)
            across = np.array([-along[1], along[0]]) * 0.0065
            start = len(points)
            # in small steps, to follow the stem
            for t in np.linspace(0, 1, 5):
                at = a - along * 0.0065 + (b - a + along * 0.013) * t
                points += [at + across, at - across]
            for i in range(start, start + 8, 2):
                faces += [(i, i + 1, i + 2), (i + 2, i + 1, i + 3)]
    flat = np.array(points) * (-1 if mirrored else 1, 1) + (-0.17, -1.72)
    faces = np.array(faces)
    out = np.stack([flat[:, 0] - STEM[0], np.zeros(len(flat)), np.sqrt(STEM_RADIUS ** 2 - (1.015 * (flat[:, 0] - STEM[0])) ** 2) / 0.99], axis=1)
    normals = out / np.linalg.norm(out, axis=1, keepdims=True)
    points = np.stack([flat[:, 0], flat[:, 1], np.full(len(flat), STEM[1])], axis=1) + [0, 0, 0]
    points[:, 2] += out[:, 2] + 0.004
    a, b, c = (points[faces[:, i]] for i in range(3))
    wrong = (np.cross(b - a, c - a) * normals[faces[:, 0]]).sum(1) < 0
    faces[wrong] = faces[wrong][:, ::-1]
    return points, normals, np.ones(len(points)), faces


def write(path, meshes):
    with open(path, "wb") as file:
        file.write(struct.pack("<10fi", *HINGE, *DOCK, *dock_rotation(), len(meshes)))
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
    step = 0.023 / detail ** 0.5
    write(sys.argv[1], {
        ("base", 0, 0): mesh(base, (-3.3, -2.55, -1.3), (3.3, 1.1, 1.3), step, int(40000 * detail),
                     even=lambda p, n: (n[:, 1] > 0.98) & (abs(p[:, 1] - SEAM) < 0.03)),
        ("lid", 1, 0): mesh(lid, (-3.3, 0.75, -1.3), (3.3, 2.55, 1.3), step, int(26000 * detail)),
        ("bud", 2, 1): mesh(bud, (-1.0, -2.4, -1.35), (1.2, 1.0, 1.1), 0.046 / detail ** 0.5, None, None, 0.34, darkest=0.72),
        ("tip", 2, 2): on_bud(*mesh(tip, (-0.72, -0.72, -0.55), (0.72, 0.72, 0.55), 0.034 / detail ** 0.5, None, None, 0.3, darkest=0.3)),
        ("hinge", 0, 9): mesh(hinge, (-0.9, 0.7, -1.13), (0.9, 1.36, -0.94), 0.02, 700),
        ("left", 3, 11): letter("L", False),
        ("right", 4, 11): letter("R", True),
    })
