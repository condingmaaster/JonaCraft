#!/usr/bin/env python3
"""Writes the block, rotor and item models of the conveyor belt (flat and sloped), the chute (down and
side), the power gauge and the screw press. Provenance script, standard library only. Run from the
repository root:

    python3 industry/tools/build_machine_models.py

Rules kept here: every face has an explicit uv at one texel per pixel (fractional where the geometry is
fractional), faces that can never be seen are left out, faces on the block border carry their cullface,
no two coplanar faces overlap, rotor faces never cull. Item models of rotor blocks are the static
elements followed by the rotor elements, unchanged (the self-test compares them).
"""
import json, math, os

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets',
                    'jonacraft_industry', 'models')
NS = 'jonacraft_industry:block/'


def r(v):
    v = round(v, 3)
    return int(v) if v == int(v) else v


def auto(d, a, b):
    """Vanilla's automatic uv for a face of the box a..b (one texel per pixel)."""
    return {'down': [a[0], 16 - b[2], b[0], 16 - a[2]], 'up': [a[0], a[2], b[0], b[2]],
            'north': [16 - b[0], 16 - b[1], 16 - a[0], 16 - a[1]], 'south': [a[0], 16 - b[1], b[0], 16 - a[1]],
            'west': [a[2], 16 - b[1], b[2], 16 - a[1]], 'east': [16 - b[2], 16 - b[1], 16 - a[2], 16 - a[1]]}[d]


def box(name, a, b, faces, rotation=None, shade=True):
    """faces: {dir: (texture, uv or None, options)}; None uv means vanilla's automatic uv, written out."""
    out = {'name': name, 'from': [r(v) for v in a], 'to': [r(v) for v in b]}
    if rotation:
        out['rotation'] = rotation
    if not shade:
        out['shade'] = False
    fs = {}
    for d in ('north', 'east', 'south', 'west', 'up', 'down'):
        if d not in faces:
            continue
        spec = faces[d]
        tex, uv = spec[0], spec[1] if len(spec) > 1 else None
        opts = spec[2] if len(spec) > 2 else {}
        if uv is None:
            uv = auto(d, a, b)
        f = {'uv': [r(v) for v in uv], 'texture': '#' + tex}
        f.update(opts)
        fs[d] = f
    out['faces'] = fs
    return out


def dump(rel, model):
    """Two-space JSON with short arrays on one line, like a hand-written model."""
    text = json.dumps(model, indent=2)
    # fold number arrays onto one line
    import re
    text = re.sub(r'\[\s+([-0-9.,\s]+?)\s+\]', lambda m: '[' + ', '.join(x.strip() for x in m.group(1).split(',')) + ']', text)
    with open(os.path.join(ROOT, rel), 'w') as f:
        f.write(text + '\n')


def cull(d):
    return {'cullface': d}


# ---------------------------------------------------------------- conveyor belt

BELT_TEX = {'particle': NS + 'belt_frame', 'frame': NS + 'belt_frame', 'belt': NS + 'belt_surface'}


def rail_flat(name, x0, outer):
    a, b = [x0, 0, 0], [x0 + 2, 7, 16]
    inner = 'east' if outer == 'west' else 'west'
    return box(name, a, b, {
        outer: ('frame', [0, 9, 16, 16]),
        inner: ('frame', [0, 9, 16, 16]),
        'up': ('frame', [0, 0, 16, 2], {'rotation': 90}),
        'down': ('frame', [0, 14, 16, 16], {'rotation': 90, 'cullface': 'down'}),
        'north': ('frame', [0, 9, 2, 16], cull('north')),
        'south': ('frame', [14, 9, 16, 16], cull('south')),
    })


def belt_flat():
    els = [
        rail_flat('rail_west', 0, 'west'),
        rail_flat('rail_east', 14, 'east'),
        # The band with the end drums inside: top run, wraps at both ends, bottom run.
        box('band', [2, 1, 0], [14, 6, 16], {
            'up': ('belt', [2, 0, 14, 16]),
            'down': ('belt', [2, 0, 14, 16]),
            'north': ('belt', [2, 0, 14, 5], cull('north')),
            'south': ('belt', [2, 0, 14, 5], cull('south')),
        }),
    ]
    dump('block/belt.json', {'parent': 'minecraft:block/block', 'textures': BELT_TEX, 'elements': els})


def belt_slope():
    """Climbs towards the front (north) by one block: the belt's top runs from (z 16, y 6), level with a
    flat belt behind, to (z 0, y 22), level with a flat belt one up ahead. Tilted parts turn 45 degrees
    about x through (8, 14, 8) without rescaling, so texels stay square; parts longer than 16 px are cut
    in two halves with continuous uvs. The rails' sloped sides are 0.1 px inside the flat rails' planes
    and end exactly where a following slope's rails begin, so joints never share a plane."""
    s2 = math.sqrt(2.0)
    half = 8 * s2                      # 11.314: a 16-px run seen along the slope, per half block
    rot = {'angle': 45, 'axis': 'x', 'origin': [8, 14, 8]}
    els = []
    # belt: 1 px thick, local y 13..14, z from 8 - 2*half/2 .. 8 + ...
    z0, zm, z1 = 8 - half, 8, 8 + half
    for k, (za, zb, v0) in enumerate(((z0, zm, 0.0), (zm, z1, half - 8))):
        faces = {'up': ('belt', [2, v0, 14, v0 + half]), 'down': ('belt', [2, v0, 14, v0 + half])}
        if k == 0:
            faces['north'] = ('belt', [2, 0, 14, 1])
        else:
            faces['south'] = ('belt', [2, 0, 14, 1])
        els.append(box('belt_' + 'ab'[k], [1.8, 13, za], [14.2, 14, zb], faces, rot))
    # rails: 5 px thick (vertical depth 7 like the flat rail), top 1 px above the belt (vertical)
    top = 14 + 1 / s2
    bottom = top - 5
    ra = 8 - (8 * s2 + 1 / s2)        # front end: the top edge meets (z 0, y 23)
    rb = ra + 16 * s2                  # back end: the top edge meets (z 16, y 7)
    rm = (ra + rb) / 2
    for side, (x0, x1, outer) in (('west', (0.1, 1.9, 'west')), ('east', (14.1, 15.9, 'east'))):
        inner = 'east' if outer == 'west' else 'west'
        for k, (za, zb, u0) in enumerate(((ra, rm, 0.0), (rm, rb, 16 - half))):
            faces = {
                outer: ('frame', [u0, 3, u0 + half, 8]),
                inner: ('frame', [u0, 3, u0 + half, 8]),
                'up': ('frame', [u0, 0, u0 + half, 1.8], {'rotation': 90}),
                'down': ('frame', [u0, 6.2, u0 + half, 8], {'rotation': 90}),
            }
            if k == 0:
                faces['north'] = ('frame', [0, 3, 1.8, 8])
            else:
                faces['south'] = ('frame', [0, 3, 1.8, 8])
            els.append(box('rail_%s_%s' % (side, 'ab'[k]), [x0, bottom, za], [x1, top, zb], faces, rot))
    # the flat rail's last 4 px at the low end (a flat belt behind continues it), and the low drum
    for side, x0, outer in (('west', 0, 'west'), ('east', 14, 'east')):
        inner = 'east' if outer == 'west' else 'west'
        els.append(box('rail_end_' + side, [x0, 0, 12], [x0 + 2, 7, 16], {
            outer: ('frame', [12, 9, 16, 16] if outer == 'west' else [0, 9, 4, 16]),
            inner: ('frame', [12, 9, 16, 16] if inner == 'west' else [0, 9, 4, 16]),
            'north': ('frame', [0, 9, 2, 16]),
            'south': ('frame', [14, 9, 16, 16], cull('south')),
            'down': ('frame', [12, 14, 16, 16], {'rotation': 90, 'cullface': 'down'}),
        }))
    els.append(box('low_drum', [2, 1, 13], [14, 5, 16], {
        'north': ('belt', [2, 0, 14, 4]),
        'south': ('belt', [2, 0, 14, 4], cull('south')),
        'down': ('belt', [2, 0, 14, 3]),
    }))
    # legs under the high end, bolted to the outside of the rails, and their foot
    for side, x0, outer in (('west', 0, 'west'), ('east', 14, 'east')):
        inner = 'east' if outer == 'west' else 'west'
        els.append(box('leg_' + side, [x0, 0, 1], [x0 + 2, 15, 3], {
            outer: ('frame', [0, 11, 15, 13], {'rotation': 90}),
            inner: ('frame', [0, 11, 15, 13], {'rotation': 90}),
            'north': ('frame', [0, 11, 15, 13], {'rotation': 90}),
            'south': ('frame', [0, 11, 15, 13], {'rotation': 90}),
            'down': ('frame', [0, 13, 2, 15], cull('down')),
        }))
    els.append(box('foot', [2, 0, 1], [14, 2, 3], {
        'north': ('frame', [2, 13, 14, 15]),
        'south': ('frame', [2, 13, 14, 15]),
        'up': ('frame', [2, 11, 14, 13]),
        'down': ('frame', [2, 13, 14, 15], cull('down')),
    }))
    dump('block/belt_slope.json', {'parent': 'minecraft:block/block', 'textures': BELT_TEX, 'elements': els})


# ---------------------------------------------------------------- chute

CHUTE_TEX = {'particle': NS + 'chute_boards', 'boards': NS + 'chute_boards', 'inside': NS + 'chute_inside'}


def chute_basin():
    """Four walls (y 8..16) round a floor with the drop hole; boards outside, end grain on the rim."""
    return [
        box('wall_north', [1, 8, 1], [15, 16, 3], {
            'north': ('boards', [1, 0, 15, 8]), 'south': ('boards', [1, 0, 15, 8]),
            'west': ('boards', [1, 0, 3, 8]), 'east': ('boards', [13, 0, 15, 8]),
            'up': ('inside', [1, 1, 15, 3], cull('up')), 'down': ('inside', [1, 13, 15, 15])}),
        box('wall_south', [1, 8, 13], [15, 16, 15], {
            'north': ('boards', [1, 0, 15, 8]), 'south': ('boards', [1, 0, 15, 8]),
            'west': ('boards', [13, 0, 15, 8]), 'east': ('boards', [1, 0, 3, 8]),
            'up': ('inside', [1, 13, 15, 15], cull('up')), 'down': ('inside', [1, 1, 15, 3])}),
        box('wall_west', [1, 8, 3], [3, 16, 13], {
            'west': ('boards', [3, 0, 13, 8]), 'east': ('boards', [3, 0, 13, 8]),
            'up': ('inside', [1, 3, 3, 13], cull('up')), 'down': ('inside', [13, 3, 15, 13])}),
        box('wall_east', [13, 8, 3], [15, 16, 13], {
            'west': ('boards', [3, 0, 13, 8]), 'east': ('boards', [3, 0, 13, 8]),
            'up': ('inside', [13, 3, 15, 13], cull('up')), 'down': ('inside', [1, 3, 3, 13])}),
        box('floor', [3, 8, 3], [13, 9, 13], {
            'up': ('inside', [3, 3, 13, 13]), 'down': ('inside', [3, 3, 13, 13])}),
    ]


def chute_down():
    els = chute_basin() + [
        box('spout', [5, 0, 5], [11, 8, 11], {
            'north': ('boards', [5, 8, 11, 16]), 'south': ('boards', [5, 8, 11, 16]),
            'west': ('boards', [5, 8, 11, 16]), 'east': ('boards', [5, 8, 11, 16]),
            'down': ('inside', [5, 5, 11, 11], cull('down'))}),
    ]
    dump('block/chute.json', {'parent': 'minecraft:block/block', 'textures': CHUTE_TEX, 'elements': els})


def chute_side():
    """Same basin; the spout leaves through the front (north) as an open channel, 4 x 4 px inside."""
    els = chute_basin() + [
        box('spout_top', [5, 7, 0], [11, 8, 8], {
            'up': ('boards', [5, 0, 11, 8]), 'down': ('inside', [6, 5, 10, 9]),
            'north': ('boards', [5, 8, 11, 9], cull('north')),
            'west': ('boards', [0, 8, 8, 9]), 'east': ('boards', [8, 8, 16, 9])}),
        box('spout_bottom', [5, 2, 0], [11, 3, 8], {
            'up': ('inside', [6, 5, 10, 9]), 'down': ('boards', [5, 0, 11, 8]),
            'north': ('boards', [5, 13, 11, 14], cull('north')),
            'west': ('boards', [0, 13, 8, 14]), 'east': ('boards', [8, 13, 16, 14])}),
        box('spout_west', [5, 3, 0], [6, 7, 8], {
            'west': ('boards', [0, 9, 8, 13]), 'east': ('inside', [5, 6, 9, 10]),
            'north': ('boards', [10, 9, 11, 13], cull('north'))}),
        box('spout_east', [10, 3, 0], [11, 7, 8], {
            'east': ('boards', [8, 9, 16, 13]), 'west': ('inside', [6, 6, 10, 10]),
            'north': ('boards', [5, 9, 6, 13], cull('north'))}),
        box('spout_back', [6, 3, 3], [10, 7, 4], {
            'north': ('inside', [6, 6, 10, 10])}),
    ]
    dump('block/chute_side.json', {'parent': 'minecraft:block/block', 'textures': CHUTE_TEX, 'elements': els})


# ---------------------------------------------------------------- power gauge

GAUGE_TEX = {'particle': NS + 'wheel_wood', 'wood': NS + 'wheel_wood', 'dial': NS + 'power_gauge_dial',
             'needle': NS + 'power_gauge_needle', 'collar': NS + 'shaft_collar'}
GAUGE_DISPLAY = {
    'gui': {'rotation': [30, 225, 0], 'translation': [0, 0, 0], 'scale': [0.8, 0.8, 0.8]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 3, 0], 'scale': [0.25, 0.25, 0.25]},
    'fixed': {'rotation': [0, 180, 0], 'translation': [0, 0, 0], 'scale': [0.5, 0.5, 0.5]},
}


def gauge():
    static = [
        box('housing', [3, 3, 4], [13, 13, 12], {
            'south': ('wood', None), 'west': ('wood', None), 'east': ('wood', None),
            'up': ('wood', None), 'down': ('wood', None)}),
        box('dial', [3, 3, 3], [13, 13, 4], {
            'north': ('dial', [3, 3, 13, 13]),
            'up': ('dial', [3, 3, 13, 4]), 'down': ('dial', [3, 12, 13, 13]),
            'west': ('dial', [12, 3, 13, 13]), 'east': ('dial', [3, 3, 4, 13])}),
        box('collar_west', [2.5, 4.5, 4.5], [3, 11.5, 11.5], {
            'west': ('collar', [4.5, 4.5, 11.5, 11.5]),
            'north': ('collar', [13, 4.5, 13.5, 11.5]), 'south': ('collar', [2.5, 4.5, 3, 11.5]),
            'up': ('collar', [2.5, 4.5, 3, 11.5]), 'down': ('collar', [2.5, 4.5, 3, 11.5])}),
        box('collar_east', [13, 4.5, 4.5], [13.5, 11.5, 11.5], {
            'east': ('collar', [4.5, 4.5, 11.5, 11.5]),
            'north': ('collar', [2.5, 4.5, 3, 11.5]), 'south': ('collar', [13, 4.5, 13.5, 11.5]),
            'up': ('collar', [13, 4.5, 13.5, 11.5]), 'down': ('collar', [13, 4.5, 13.5, 11.5])}),
    ]
    rotor = [
        box('needle', [7.75, 6.5, 2.5], [8.25, 11.5, 3], {
            'north': ('needle', [1, 2, 1.5, 7]),
            'west': ('needle', [1, 2, 1.5, 7]), 'east': ('needle', [1, 2, 1.5, 7]),
            'up': ('needle', [1, 2, 1.5, 2.5]), 'down': ('needle', [1, 6.5, 1.5, 7])}),
        box('hub', [7.25, 6.25, 2.25], [8.75, 7.75, 3], {
            'north': ('needle', [10, 10, 11.5, 11.5]),
            'west': ('needle', [10, 10, 10.75, 11.5]), 'east': ('needle', [10.75, 10, 11.5, 11.5]),
            'up': ('needle', [10, 10, 11.5, 10.75]), 'down': ('needle', [10, 10.75, 11.5, 11.5])}),
    ]
    dump('block/power_gauge.json', {'parent': 'minecraft:block/block', 'ambientocclusion': False,
                                    'textures': GAUGE_TEX, 'elements': static})
    dump('block/power_gauge_rotor.json', {'parent': 'minecraft:block/block', 'ambientocclusion': False,
                                          'textures': GAUGE_TEX, 'elements': rotor})
    dump('item/power_gauge.json', {'parent': 'minecraft:block/block', 'ambientocclusion': False,
                                   'textures': GAUGE_TEX, 'display': GAUGE_DISPLAY, 'elements': static + rotor})


# ---------------------------------------------------------------- screw press

PRESS_TEX = {'particle': NS + 'screw_press_frame', 'frame': NS + 'screw_press_frame', 'basin': NS + 'screw_press_basin',
             'metal': NS + 'hand_mill_metal', 'collar': NS + 'shaft_collar', 'oil': NS + 'screw_press_oil',
             'thread': NS + 'screw_press_thread', 'gear': NS + 'screw_press_gear', 'plate': NS + 'screw_press_plate'}
MACHINE_DISPLAY = {
    'gui': {'rotation': [30, 225, 0], 'translation': [0, 0, 0], 'scale': [0.625, 0.625, 0.625]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 3, 0], 'scale': [0.25, 0.25, 0.25]},
    'fixed': {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [0.5, 0.5, 0.5]},
    'head': {'rotation': [0, 0, 0], 'translation': [0, 14, 0], 'scale': [1, 1, 1]},
    'thirdperson_righthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.375, 0.375, 0.375]},
    'thirdperson_lefthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.375, 0.375, 0.375]},
    'firstperson_righthand': {'rotation': [0, 45, 0], 'translation': [0, 0, 0], 'scale': [0.4, 0.4, 0.4]},
    'firstperson_lefthand': {'rotation': [0, 225, 0], 'translation': [0, 0, 0], 'scale': [0.4, 0.4, 0.4]},
}


def octagon(prefix, y0, y1, half_long, half_short, tex, top=True, bottom=True, side_v=None):
    """A stepped octagon around the vertical centre line: a long middle bar and two side bars, no overlaps."""
    c = 8
    L, S = half_long, half_short
    parts = []
    sv = side_v if side_v is not None else (16 - y1, 16 - y0)

    def faces(a, b, skip):
        f = {}
        for d in ('north', 'south', 'west', 'east'):
            if d in skip:
                continue
            u = auto(d, a, b)
            f[d] = (tex, [u[0], sv[0], u[2], sv[1]])
        if top:
            f['up'] = (tex, None)
        if bottom:
            f['down'] = (tex, None)
        return f
    a, b = [c - S, y0, c - L], [c + S, y1, c + L]
    parts.append(box(prefix + '_middle', a, b, faces(a, b, ())))
    a, b = [c - L, y0, c - S], [c - S, y1, c + S]
    parts.append(box(prefix + '_west', a, b, faces(a, b, ('east',))))
    a, b = [c + S, y0, c - S], [c + L, y1, c + S]
    parts.append(box(prefix + '_east', a, b, faces(a, b, ('west',))))
    return parts


# thread: STARTS parallel helices of LEAD px rise per turn; bars BAR px high standing OUT px off the spindle,
# centres from Y0 up to Y1
STARTS, LEAD, BAR, OUT, Y0, Y1 = 3, 5.0, 0.75, 0.6, 6.2, 12.0


def press_screw():
    """The iron screw: a 3-px square spindle with a three-start right-hand thread. Each thread is wound as one
    bar per face, turned 22.5 degrees so that it climbs 1.25 px across its face (east, north, west, south,
    east again: a 5-px lead); the three starts lie 5/3 px apart, so every face shows a bar every 1.67 px.
    Bars overlap at the corners, so the helix reads unbroken from every side; turning clockwise seen from
    above (as the renderer drives it), the thread appears to run downwards, the screw pressing. The bars'
    outer faces stay in x or z planes 0.6 px off the spindle, so no bar face shares a plane with another
    face. Spindle faces start 1.25 texture rows apart, matching the rise (the root texture has no lines)."""
    els = [box('screw', [6.5, 6, 6.5], [9.5, 16.5, 9.5], {
        'east': ('thread', [0, 0, 3, 10.5]), 'north': ('thread', [3, 1.25, 6, 11.75]),
        'west': ('thread', [0, 2.5, 3, 13]), 'south': ('thread', [3, 3.75, 6, 14.25]),
        'up': ('thread', [12, 12, 15, 15])})]
    lo, hi, out, h = 6.25, 9.75, OUT, BAR / 2
    crest = {'up': [7, 0, 10.5, OUT], 'down': [7, 4, 10.5, 4 + OUT], 'end': [11, 2, 11 + OUT, 2 + BAR],
             'out': [7, 2, 10.5, 2 + BAR]}
    bars = sorted((6.3 + j * LEAD / STARTS + 1.25 * k, k % 4) for j in range(STARTS) for k in range(-8, 12))
    for k, (c, side) in enumerate(b for b in bars if Y0 <= b[0] <= Y1):
        face = ('east', 'north', 'west', 'south')[side]
        if face == 'north':
            a, b, axis, angle, outer, inner = [lo, c - h, 6.5 - out], [hi, c + h, 6.5], 'z', -22.5, 'north', 'south'
            origin = [8, c, 6.5]
        elif face == 'south':
            a, b, axis, angle, outer, inner = [lo, c - h, 9.5], [hi, c + h, 9.5 + out], 'z', 22.5, 'south', 'north'
            origin = [8, c, 9.5]
        elif face == 'west':
            a, b, axis, angle, outer, inner = [6.5 - out, c - h, lo], [6.5, c + h, hi], 'x', -22.5, 'west', 'east'
            origin = [6.5, c, 8]
        else:
            a, b, axis, angle, outer, inner = [9.5, c - h, lo], [9.5 + out, c + h, hi], 'x', 22.5, 'east', 'west'
            origin = [9.5, c, 8]
        ends = ('east', 'west') if axis == 'z' else ('north', 'south')
        faces = {outer: ('thread', crest['out']), 'up': ('thread', crest['up'], {'rotation': 0 if axis == 'z' else 90}),
                 'down': ('thread', crest['down'], {'rotation': 0 if axis == 'z' else 90})}
        for e in ends:
            faces[e] = ('thread', crest['end'])
        els.append(box('thread_%d' % k, a, b, faces, {'angle': angle, 'axis': axis, 'origin': origin}))
    return els


def press():
    static = [
        box('basin_floor', [1, 0, 1], [15, 2, 15], {
            'north': ('basin', [1, 14, 15, 16]), 'south': ('basin', [1, 14, 15, 16]),
            'west': ('basin', [1, 14, 15, 16]), 'east': ('basin', [1, 14, 15, 16]),
            'down': ('basin', [1, 1, 15, 15], cull('down'))}),
        box('basin_wall_north', [1, 2, 1], [15, 5, 2], {
            'north': ('basin', [1, 11, 15, 14]), 'south': ('basin', [1, 11, 15, 14]),
            'west': ('basin', [1, 11, 2, 14]), 'east': ('basin', [14, 11, 15, 14]),
            'up': ('basin', [1, 0, 15, 1])}),
        box('basin_wall_south', [1, 2, 14], [15, 5, 15], {
            'north': ('basin', [1, 11, 15, 14]), 'south': ('basin', [1, 11, 15, 14]),
            'west': ('basin', [14, 11, 15, 14]), 'east': ('basin', [1, 11, 2, 14]),
            'up': ('basin', [1, 0, 15, 1])}),
        box('basin_wall_west', [1, 2, 2], [2, 5, 14], {
            'west': ('basin', [2, 11, 14, 14]), 'east': ('basin', [2, 11, 14, 14]),
            'up': ('basin', [2, 0, 14, 1], {'rotation': 90})}),
        box('basin_wall_east', [14, 2, 2], [15, 5, 14], {
            'west': ('basin', [2, 11, 14, 14]), 'east': ('basin', [2, 11, 14, 14]),
            'up': ('basin', [2, 0, 14, 1], {'rotation': 90})}),
        box('oil', [2, 2, 2], [14, 3.5, 14], {'up': ('oil', [2, 2, 14, 14])}),
        box('spout', [7, 3, 0], [9, 4, 1], {
            'north': ('metal', [7, 12, 9, 13], cull('north')), 'up': ('metal', [7, 0, 9, 1]),
            'down': ('metal', [7, 15, 9, 16]), 'west': ('metal', [0, 12, 1, 13]), 'east': ('metal', [15, 12, 16, 13])}),
        box('post_west', [1, 5, 6], [3, 16, 10], {
            'north': ('frame', [13, 0, 15, 11]), 'south': ('frame', [1, 0, 3, 11]),
            'west': ('frame', [6, 0, 10, 11]), 'east': ('frame', [6, 0, 10, 11]),
            'up': ('frame', [1, 6, 3, 10], cull('up'))}),
        box('post_east', [13, 5, 6], [15, 16, 10], {
            'north': ('frame', [1, 0, 3, 11]), 'south': ('frame', [13, 0, 15, 11]),
            'west': ('frame', [6, 0, 10, 11]), 'east': ('frame', [6, 0, 10, 11]),
            'up': ('frame', [13, 6, 15, 10], cull('up'))}),
        box('crossbeam', [3, 13, 6], [13, 16, 10], {
            'north': ('frame', [3, 0, 13, 3], {'rotation': 0}), 'south': ('frame', [3, 0, 13, 3]),
            'up': ('frame', [3, 6, 13, 10], cull('up')), 'down': ('frame', [3, 6, 13, 10])}),
        box('collar_west', [0, 6, 6], [1, 10, 10], {
            'west': ('collar', [6, 6, 10, 10], cull('west')),
            'north': ('collar', [15, 6, 16, 10]), 'south': ('collar', [0, 6, 1, 10]),
            'up': ('collar', [0, 6, 1, 10]), 'down': ('collar', [0, 6, 1, 10])}),
        box('collar_east', [15, 6, 6], [16, 10, 10], {
            'east': ('collar', [6, 6, 10, 10], cull('east')),
            'north': ('collar', [0, 6, 1, 10]), 'south': ('collar', [15, 6, 16, 10]),
            'up': ('collar', [15, 6, 16, 10]), 'down': ('collar', [15, 6, 16, 10])}),
    ]
    rotor = press_screw()
    # pressing plate (the follower): an 8-px stepped octagon of oak boards in an iron hoop, 2 px thick,
    # hanging in the tub above the oil; top and bottom are one top-view texture, the sides its row 13..15
    rotor += octagon('plate', 3.75, 5.5, 4, 3, 'plate', side_v=(13, 14.75))
    # boss: the iron socket where the screw meets the plate
    rotor.append(box('plate_boss', [6, 5.5, 6], [10, 6, 10], {
        d: ('plate', [6, 12, 10, 12.5]) for d in ('north', 'south', 'west', 'east')} | {'up': ('plate', [6, 6, 10, 10])}))
    # drive gear: the screw is turned by the shaft through this crown wheel, not by hand. A 6-px oak disc in
    # an iron rim with eight teeth (four of them turned by 45 degrees); top and bottom are one top-view
    # texture, the rim is its rows 14-15.
    rotor += octagon('gear', 10.5, 12, 3, 2, 'gear', side_v=(14, 15.5))
    # each tooth leaves out the face that sits on the gear rim
    for name, a, b, inner in (('tooth_north', [7.5, 10.5, 4], [8.5, 12, 5], 'south'),
                              ('tooth_south', [7.5, 10.5, 11], [8.5, 12, 12], 'north'),
                              ('tooth_west', [4, 10.5, 7.5], [5, 12, 8.5], 'east'),
                              ('tooth_east', [11, 10.5, 7.5], [12, 12, 8.5], 'west')):
        rotor.append(box(name, a, b, {d: ('gear', None if d in ('up', 'down') else [1, 14, 2, 15.5])
                                      for d in ('north', 'south', 'west', 'east', 'up', 'down') if d != inner}))
    # the diagonal teeth reach into the gear (their inner end is hidden inside it); 0.05 px thinner than the
    # gear so their top and bottom never share a plane with it
    rot45 = {'angle': 45, 'axis': 'y', 'origin': [8, 11.25, 8]}
    for name, a, b, inner in (('tooth_ne', [7.5, 10.55, 4], [8.5, 11.95, 5.3], 'south'),
                              ('tooth_sw', [7.5, 10.55, 10.7], [8.5, 11.95, 12], 'north'),
                              ('tooth_nw', [4, 10.55, 7.5], [5.3, 11.95, 8.5], 'east'),
                              ('tooth_se', [10.7, 10.55, 7.5], [12, 11.95, 8.5], 'west')):
        rotor.append(box(name, a, b, {d: ('gear', None if d in ('up', 'down') else [1, 14.05, 2, 15.45])
                                      for d in ('north', 'south', 'west', 'east', 'up', 'down') if d != inner}, rot45))
    dump('block/screw_press.json', {'parent': 'minecraft:block/block', 'ambientocclusion': False,
                                    'textures': PRESS_TEX, 'elements': static})
    dump('block/screw_press_rotor.json', {'parent': 'minecraft:block/block', 'ambientocclusion': False,
                                          'textures': PRESS_TEX, 'elements': rotor})
    dump('item/screw_press.json', {'parent': 'minecraft:block/block', 'ambientocclusion': False,
                                   'textures': PRESS_TEX, 'display': MACHINE_DISPLAY, 'elements': static + rotor})


if __name__ == '__main__':
    belt_flat(); belt_slope()
    chute_down(); chute_side()
    gauge()
    press()
    print('models written')
