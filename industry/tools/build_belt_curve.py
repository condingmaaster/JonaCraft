#!/usr/bin/env python3
"""Writes the curved conveyor belt models (quarter turn, fed from the left or the right), the plan texture
they share and the belt blockstate. Provenance script, standard library only. Run from the repository root:

    python3 industry/tools/build_belt_curve.py

The curve is the flat belt bent into a quarter circle of radius 8 px about the block corner between the feeding
edge and the front edge (for facing north fed from the west: the north-west corner). It is built from 1 px
rows of boxes, so it follows the circle in whole pixels (the same square texels as the rest of the belt art):
rails at radius 0..2 and 14..16, the band between 2 and 14, same heights as the flat belt (rails 7 px,
band 1..6 px).

Every top face (band and rails) samples one 16 x 16 *plan* texture, jonacraft_industry:block/belt_curve_top,
with u = x and v = z of the block, so a model pixel is exactly one texel and nothing is stretched or sheared.
The texture is painted here: the leather band is the flat belt's texture warped round the corner (the cleat
rows become radial lines, 12 rows over the quarter turn, so the phase meets the straight belts at both ends:
at the front edge row 0 of the band texture, at the feeding edge row 12, a multiple of the 4-row cleat
period), each cell taking the colour most common under it (no blended colours, the belt palette stays
exactly the belt's); the rails are the flat rail's iron cap, lit side towards the larger radius, rivets about
every 4 px along the arc. The curve to the right is the same boxes mirrored, with the plan uv mirrored.
Side faces that can never be seen are left out; faces on the block border carry their cullface.
"""
import json, math, os, sys
from collections import Counter

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import build_machine_models as bm
import paint_machine_art as pma

ASSETS = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets',
                      'jonacraft_industry')
N = 16
TEX = dict(bm.BELT_TEX, top=bm.NS + 'belt_curve_top')
RIVET_SPACING = 3.93        # px along the outer rail's centre line, about the flat rail's 4
BAND_ROWS = 12              # rows of the belt texture over the quarter turn: three cleats


def kind(px, pz):
    d = math.hypot(px + 0.5, pz + 0.5)
    if d < 2:
        return 'inner'
    if d < 14:
        return 'band'
    if d < 16:
        return 'outer'
    return None


def runs():
    """Per row, the maximal runs of one kind: (kind, pz, x0, x1)."""
    out = []
    for pz in range(N):
        px = 0
        while px < N:
            k = kind(px, pz)
            if k is None:
                px += 1
                continue
            x0 = px
            while px < N and kind(px, pz) == k:
                px += 1
            out.append((k, pz, x0, px))
    return out


# ---------------------------------------------------------------- the plan texture

def band_color(belt, x, z):
    """Most common belt-texture colour under the cell (x, z), sampled 4 x 4; ties go to the centre sample."""
    votes, centre = Counter(), None
    for a in range(4):
        for b in range(4):
            px, pz = x + (a + 0.5) / 4, z + (b + 0.5) / 4
            r = math.hypot(px, pz)
            angle = math.atan2(pz, px)                    # 0 at the front edge (north), pi/2 at the feeding edge
            u = int(min(13.0, max(2.0, r)))
            v = int(angle / (math.pi / 2) * BAND_ROWS) % 16
            c = belt.get(u, v)
            votes[c] += 1
            if (a, b) == (1, 1):
                centre = c
    best = max(votes.values())
    return centre if votes[centre] == best else votes.most_common(1)[0][0]


def paint_plan():
    belt = pma.read_png(os.path.join(pma.ROOT, 'block', 'belt_surface.png'))
    img = pma.Img()
    iron = pma.IRON
    rivets = set()
    radius = 15.0
    k = 0
    while True:
        s = (k + 0.375) * RIVET_SPACING
        if s > radius * math.pi / 2 - 1:
            break
        psi = s / radius
        for rr in (14.5, 15.5):
            rivets.add((int(rr * math.cos(psi)), int(rr * math.sin(psi))))
        k += 1
    for z in range(N):
        for x in range(N):
            kd = kind(x, z)
            d = math.hypot(x + 0.5, z + 0.5)
            if kd == 'band':
                img.set(x, z, band_color(belt, x, z))
            elif kd == 'outer':
                lit = d >= 15
                c = iron[3] if lit else iron[2]
                if (x, z) in rivets:
                    c = iron[4] if lit else iron[1]
                img.set(x, z, c)
            elif kd == 'inner':
                img.set(x, z, iron[3] if d > 1 else iron[2])
            else:
                img.set(x, z, iron[2])           # never sampled
    img.save('block/belt_curve_top.png')


# ---------------------------------------------------------------- the models

def curve(mirror):
    els = []
    covered = {(px, pz): kind(px, pz) for pz in range(N) for px in range(N)}

    def same(px, pz, k):
        return 0 <= px < N and 0 <= pz < N and covered[(px, pz)] == k

    for k, pz, x0, x1 in runs():
        plan = [x1, pz, x0, pz + 1] if mirror else [x0, pz, x1, pz + 1]
        if k == 'band':
            a, b = [x0, 1, pz], [x1, 6, pz + 1]
        else:
            a, b = [x0, 0, pz], [x1, 7, pz + 1]
        faces = {'up': ('top', plan)}
        if k == 'band':
            # the band's side faces are only seen where the belt is open: the two border edges that carry
            # a feeder or a follower (west and north); inside, the taller rails cover them
            if x0 == 0:
                u = min(max(pz, 2), 13)
                faces['west'] = ('belt', [u, 0, u + 1, 5], {'cullface': 'west'})
            if pz == 0:
                faces['north'] = ('belt', [x0, 0, x1, 5], {'cullface': 'north'})
            faces['down'] = ('belt', [x0, 3, x1, 4])
        else:
            faces['down'] = ('frame', [x0, 15, x1, 16], {'cullface': 'down'})

            def side(border):
                return ('frame', None, {'cullface': border} if border else {})
            if not same(x0 - 1, pz, k):
                faces['west'] = side('west' if x0 == 0 else None)
            if not same(x1, pz, k):
                faces['east'] = side('east' if x1 == N else None)
            if any(not same(x, pz - 1, k) for x in range(x0, x1)):
                faces['north'] = side('north' if pz == 0 else None)
            if any(not same(x, pz + 1, k) for x in range(x0, x1)):
                faces['south'] = side('south' if pz == N - 1 else None)
        if mirror:
            a, b = [N - b[0], a[1], a[2]], [N - a[0], b[1], b[2]]
            swap = {'west': 'east', 'east': 'west'}
            faces = {swap.get(d, d): spec for d, spec in faces.items()}
            for d, spec in list(faces.items()):
                if len(spec) > 2 and 'cullface' in spec[2]:
                    faces[d] = (spec[0], spec[1], {'cullface': swap.get(spec[2]['cullface'], spec[2]['cullface'])})
        els.append(bm.box('%s_%d_%d' % (k, pz, x0 if not mirror else N - x1), a, b, faces))
    return {'parent': 'minecraft:block/block', 'textures': TEX, 'elements': els}


def main():
    paint_plan()
    bm.dump('block/belt_curve_left.json', curve(False))
    bm.dump('block/belt_curve_right.json', curve(True))
    # blockstate: facing x slope, curves added to the existing twelve variants
    path = os.path.join(ASSETS, 'blockstates', 'belt.json')
    states = json.load(open(path))
    rot = {'north': 0, 'east': 90, 'south': 180, 'west': 270}
    for facing, y in rot.items():
        for name, model in (('curve_left', 'belt_curve_left'), ('curve_right', 'belt_curve_right')):
            entry = {'model': 'jonacraft_industry:block/' + model}
            if y:
                entry['y'] = y
            states['variants']['facing=%s,slope=%s' % (facing, name)] = entry
    with open(path, 'w') as f:
        json.dump(states, f, indent=2)
        f.write('\n')
    print('belt curve models written')


if __name__ == '__main__':
    main()
