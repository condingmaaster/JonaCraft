#!/usr/bin/env python3
"""Writes the curved conveyor belt models (quarter turn, fed from the left or the right) and the belt blockstate.
Provenance script, standard library only. Run from the repository root:

    python3 industry/tools/build_belt_curve.py

The curve is the flat belt bent into a quarter circle of radius 8 px about the block corner between the feeding
edge and the front edge (for facing north fed from the west: the north-west corner). It is built from 1 px
rows of boxes, so it follows the circle in whole pixels (the same square texels as the rest of the belt art):
rails at radius 0..2 and 14..16, the band between 2 and 14, same heights as the flat belt (rails 7 px,
band 1..6 px). The band's top uses the belt texture with the cleats following the arc: each box takes the
part of the texture at its own angle (v runs along the arc, u across the band), and boxes in the first half
of the bend, where the belt travels along x, turn their texture a quarter. Faces that cannot be seen are left
out; faces on the block border carry their cullface.
"""
import json, math, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import build_machine_models as bm

ASSETS = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets',
                      'jonacraft_industry')
N = 16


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


def phi_t(x, z):
    """Fraction (0 at the west edge, 1 at the north edge) of a point round the corner (0, 0)."""
    return math.atan2(x, z) / (math.pi / 2)


def band_uv(pz, x0, x1):
    ts = [phi_t(x, z) for x in (x0, x1) for z in (pz, pz + 1) if x + z > 0]
    tc = phi_t((x0 + x1) / 2, pz + 0.5)
    ds = [math.hypot(x, z) for x in (x0, x1) for z in (pz, pz + 1)]
    u0 = 2 + max(0.0, min(12.0, min(ds) - 2))
    u1 = 2 + max(0.0, min(12.0, max(ds) - 2))
    if u1 - u0 < 0.5:
        u1 = u0 + 0.5
    v0 = 16 * (1 - max(ts))
    v1 = 16 * (1 - min(ts))
    if v1 - v0 < 0.5:
        v1 = v0 + 0.5
    return [u0, v0, u1, v1], (90 if tc < 0.5 else 0)


def curve(mirror):
    els = []
    covered = {(px, pz): kind(px, pz) for pz in range(N) for px in range(N)}

    def same(px, pz, k):
        return 0 <= px < N and 0 <= pz < N and covered[(px, pz)] == k

    for k, pz, x0, x1 in runs():
        if k == 'band':
            a, b = [x0, 1, pz], [x1, 6, pz + 1]
            uv, rot = band_uv(pz, x0, x1)
            faces = {'up': ('belt', uv, {'rotation': rot} if rot else {})}
        else:
            a, b = [x0, 0, pz], [x1, 7, pz + 1]
            faces = {'up': ('frame', [x0, pz, x1, pz + 1]),
                     'down': ('frame', None, {'cullface': 'down'})}
        # side faces: only where a neighbouring cell of another kind (or the open air) is on the other side
        def side(border):
            tex, uv = ('belt', [2, 0, 14, 5]) if k == 'band' else ('frame', None)
            return (tex, uv, {'cullface': border} if border else {})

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
                    spec[2]['cullface'] = swap.get(spec[2]['cullface'], spec[2]['cullface'])
            # mirrored up faces: the planar frame uv follows the box, the band's turn flips sign
            if k == 'band':
                spec = faces['up']
                if spec[2].get('rotation'):
                    faces['up'] = (spec[0], spec[1], {'rotation': 270})
            else:
                faces['up'] = ('frame', [a[0], a[2], b[0], b[2]])
        els.append(bm.box('%s_%d_%d' % (k, pz, x0 if not mirror else N - x1), a, b, faces))
    return {'parent': 'minecraft:block/block', 'textures': bm.BELT_TEX, 'elements': els}


def main():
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
