# Projects the vanilla 1.21.1 first-person shield and totem geometry (fixed 70 degree hand FOV,
# 16:9 window) with and without the JonaCraft Visuals held-item transform and prints the covered
# share of the screen and the top edge (share of the screen height from the bottom).
# The transform chain was read from the bytecode (javap) and the item model JSONs, see
# docs/design/VISUALS.md "On-screen effect". Approximation: idle pose, no swing, no view bob, the
# totem counted as its full 16x16 sprite square. Needs numpy. Not part of the Gradle build.
# Run: python3 visuals/tools/first_person_coverage.py
import math

import numpy as np


def T(x, y, z):
    m = np.eye(4)
    m[:3, 3] = [x, y, z]
    return m


def S(x, y=None, z=None):
    y = x if y is None else y
    z = x if z is None else z
    return np.diag([x, y, z, 1.0])


def Rx(d):
    a = math.radians(d); c, s = math.cos(a), math.sin(a)
    return np.array([[1, 0, 0, 0], [0, c, -s, 0], [0, s, c, 0], [0, 0, 0, 1.0]])


def Ry(d):
    a = math.radians(d); c, s = math.cos(a), math.sin(a)
    return np.array([[c, 0, s, 0], [0, 1, 0, 0], [-s, 0, c, 0], [0, 0, 0, 1.0]])


def Rz(d):
    a = math.radians(d); c, s = math.cos(a), math.sin(a)
    return np.array([[c, -s, 0, 0], [s, c, 0, 0], [0, 0, 1, 0], [0, 0, 0, 1.0]])


TAN = math.tan(math.radians(35))  # GameRenderer.getFov(camera, partialTick, false) = 70
ASPECT = 16 / 9
N = 480
GY, GX = np.mgrid[-1:1:N * 1j, -1:1:int(N * ASPECT) * 1j]


def box_faces(boxes):
    for (x0, y0, z0, dx, dy, dz) in boxes:
        c = [(x0 + a * dx, y0 + b * dy, z0 + e * dz) for a in (0, 1) for b in (0, 1) for e in (0, 1)]
        for f in ((0, 1, 3, 2), (4, 5, 7, 6), (0, 1, 5, 4), (2, 3, 7, 6), (0, 2, 6, 4), (1, 3, 7, 5)):
            yield [c[i] for i in f]


def project(m, p):
    v = m @ np.array([p[0], p[1], p[2], 1.0])
    z = -v[2]
    return v[0] / (z * TAN * ASPECT), v[1] / (z * TAN)


def fill(mask, quad):
    pos = np.ones_like(mask); neg = np.ones_like(mask)
    for i in range(4):
        (x1, y1), (x2, y2) = quad[i], quad[(i + 1) % 4]
        cr = (x2 - x1) * (GY - y1) - (y2 - y1) * (GX - x1)
        pos &= cr >= 0; neg &= cr <= 0
    mask |= pos | neg


def coverage(chain, boxes):
    mask = np.zeros(GX.shape, dtype=bool)
    for face in box_faces(boxes):
        fill(mask, [project(chain, p) for p in face])
    rows = np.where(mask.any(axis=1))[0]
    top = GY[rows.max(), 0] if len(rows) else -1.0
    return mask.mean(), (top + 1) / 2


def arm(right):
    # ItemInHandRenderer.applyItemArmTransform with equip progress 0
    return T((1 if right else -1) * 0.56, -0.52, -0.72)


def item_transform(right, json_left, json_right):
    # ItemTransform.apply: left hand negates translation x and rotation y/z of the lefthand entry
    t, r, s = json_right if right else json_left
    if right:
        return T(t[0] / 16, t[1] / 16, t[2] / 16) @ Rx(r[0]) @ Ry(r[1]) @ Rz(r[2]) @ S(s)
    return T(-t[0] / 16, t[1] / 16, t[2] / 16) @ Rx(r[0]) @ Ry(-r[1]) @ Rz(-r[2]) @ S(s)


# ShieldModel: plate addBox(-6,-11,-2, 12,22,1), handle addBox(-1,-3,-1, 2,6,6), in 1/16 units
SHIELD = [(-6 / 16, -11 / 16, -2 / 16, 12 / 16, 22 / 16, 1 / 16), (-1 / 16, -3 / 16, -1 / 16, 2 / 16, 6 / 16, 6 / 16)]
TOTEM = [(0, 0, 7.5 / 16, 1, 1, 1 / 16)]


def shield_chain(right, extra):
    disp = item_transform(right, ((10, 0, -10), (0, 180, 5), 1.25), ((-10, 2, -10), (0, 180, 5), 1.25))
    # ItemRenderer.render translate(-0.5); BlockEntityWithoutLevelRenderer scale(1,-1,-1)
    return arm(right) @ extra @ disp @ T(-.5, -.5, -.5) @ S(1, -1, -1)


def totem_chain(right, extra):
    disp = item_transform(right, ((1.13, 3.2, 1.13), (0, 90, -25), 0.68), ((1.13, 3.2, 1.13), (0, -90, 25), 0.68))
    return arm(right) @ extra @ disp @ T(-.5, -.5, -.5)


def extra(scale, dy):
    # VisualsHooks.beforeFirstPersonItem: translate(0, offset_y, 0) then scale(scale)
    return T(0, dy, 0) @ S(scale)


if __name__ == "__main__":
    pairs = ((0.7, -0.12), (0.8, -0.10), (0.9, -0.05), (0.6, -0.2))
    for name, chain, geo in (("shield", shield_chain, SHIELD), ("totem", totem_chain, TOTEM)):
        for right in (True, False):
            base = coverage(chain(right, np.eye(4)), geo)
            print(f"{name} {'right' if right else 'left '} vanilla: area {base[0]:.3f} top {base[1]:.3f}")
            for s, dy in pairs:
                c = coverage(chain(right, extra(s, dy)), geo)
                print(f"    scale {s} offset {dy}: area {c[0]:.3f} = {c[0] / base[0]:.2f} x vanilla, top {c[1]:.3f}")
