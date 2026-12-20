#!/usr/bin/env python3
"""Writes the block, rotor and item models of the reduction gear. Provenance script, standard library only;
the helpers are those of build_machine_models.py. Run from the repository root:

    python3 industry/tools/build_reduction_gear.py

The models are authored along Y with the big wheel up (the blockstate variants lay them towards each facing).
Static: the gearbox's wooden frame (its twelve beams, copied from gearbox.json) and a wooden bulkhead
between the two halves. Two rotors, drawn by the renderer about the vertical axle through the block centre
(the big half at half the speed of the small one):
  * small half (below): axle with iron collar and the brass pinion, a 6 x 6 px stepped octagon with
    8 teeth (one every 45 degrees);
  * big half (above): axle with iron collar and the iron wheel, an octagon-free 16-sided ring (16 bars)
    with four spokes, a hub boss and 16 teeth (one every 22.5 degrees), tip radius 7.5 px.
The teeth have the same module on both wheels (about 2.6 px of rim per tooth, half tooth, half gap) and the
tooth counts are 16 to 8, so the picture shows the 2:1 ratio it stands for. Tooth and bar boxes are authored
at one of the four axis directions and turned about the axle by -45, -22.5, 0, 22.5 or 45 degrees, the angles
a model may use; their faces sample fixed swatches of the wheel textures (no light baked into a part that
turns). Coplanar overlaps are avoided by shrinking each kind of part by a different 0.04 px in height.
Everything stays within 7.55 px of the axle: it never meets the frame's corner posts (8.5 px away) while turning.
Same rules as the other models: explicit uv at one texel per pixel, rotor faces never cull, the item model is
the static elements followed by both rotor halves, unchanged (the self-test compares them).
"""
import json, math, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from build_machine_models import NS, ROOT, box, dump

TEX = {'particle': NS + 'gearbox_frame', 'frame': NS + 'gearbox_frame', 'wood': NS + 'wheel_wood',
       'side': NS + 'shaft_side', 'end': NS + 'shaft_end', 'collar': NS + 'shaft_collar',
       'wheel': NS + 'reduction_gear_wheel', 'pinion': NS + 'reduction_gear_pinion'}
DISPLAY = {
    'gui': {'rotation': [30, 225, 0], 'translation': [0, 0, 0], 'scale': [0.625, 0.625, 0.625]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 3, 0], 'scale': [0.25, 0.25, 0.25]},
    'fixed': {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [0.5, 0.5, 0.5]},
    'head': {'rotation': [0, 0, 0], 'translation': [0, 14, 0], 'scale': [1, 1, 1]},
    'thirdperson_righthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.375, 0.375, 0.375]},
    'thirdperson_lefthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.375, 0.375, 0.375]},
    'firstperson_righthand': {'rotation': [0, 45, 0], 'translation': [0, 0, 0], 'scale': [0.4, 0.4, 0.4]},
    'firstperson_lefthand': {'rotation': [0, 225, 0], 'translation': [0, 0, 0], 'scale': [0.4, 0.4, 0.4]},
}
SIDE_V = (14, 16)                      # side rows of the wheel textures: lit edge, shaded edge
PLATE_V, TOOTH_V, SPOKE_V = 0, 10, 12    # first row of the plate, tooth and spoke swatches
FACES = ('north', 'south', 'west', 'east', 'up', 'down')
C = 8

# vertical layout (px)
PINION_Y = (3.5, 5.5)
WHEEL_Y = (10.0, 12.0)
HUB_Y = (9.5, 12.5)


def part(name, a, b, tex, top_v, rot_deg=0, skip=(), inset=0.0):
    """A box in one of the four axis positions about the axle, optionally turned about the axle; faces sample the
    swatch of `tex` starting at row top_v for the top and bottom, the side rows for the sides."""
    a = [a[0], a[1] + inset, a[2]]
    b = [b[0], b[1] - inset, b[2]]
    w, d = b[0] - a[0], b[2] - a[2]
    faces = {}
    for f in FACES:
        if f in skip:
            continue
        if f in ('up', 'down'):
            faces[f] = (tex, [0, top_v, w, top_v + d])
        else:
            width = w if f in ('north', 'south') else d
            faces[f] = (tex, [0, SIDE_V[0], width, SIDE_V[1]])
    rot = None
    if rot_deg:
        rot = {'angle': rot_deg, 'axis': 'y', 'origin': [C, (a[1] + b[1]) / 2, C]}
    return box(name, a, b, faces, rot)


def radial(name, k, steps, r0, r1, hw, y, tex, top_v, inset, skip_inner=False):
    """A box reaching from radius r0 to r1 with half width hw, in direction k of `steps` equal directions round
    the axle (clockwise from north); built at the nearest axis direction and turned by the remainder."""
    theta = 360.0 * k / steps
    base = int(round(theta / 90.0)) % 4
    resid = theta - 90.0 * round(theta / 90.0)
    if base == 0:   # north
        a, b, inner = [C - hw, y[0], C - r1], [C + hw, y[1], C - r0], 'south'
    elif base == 1:  # east
        a, b, inner = [C + r0, y[0], C - hw], [C + r1, y[1], C + hw], 'west'
    elif base == 2:  # south
        a, b, inner = [C - hw, y[0], C + r0], [C + hw, y[1], C + r1], 'north'
    else:           # west
        a, b, inner = [C - r1, y[0], C - hw], [C - r0, y[1], C + hw], 'east'
    return part(name, a, b, tex, top_v, -resid, ('%s' % inner,) if skip_inner else (), inset)


def pinion(y):
    """A stepped octagon of 6 px across (apothem 3) with eight teeth, in brass."""
    els = [part('pinion_middle', [C - 2.1, y[0], C - 3], [C + 2.1, y[1], C + 3], 'pinion', PLATE_V),
           part('pinion_west', [C - 3, y[0], C - 2], [C - 2.1, y[1], C + 2], 'pinion', PLATE_V, skip=('east',)),
           part('pinion_east', [C + 2.1, y[0], C - 2], [C + 3, y[1], C + 2], 'pinion', PLATE_V, skip=('west',))]
    for k in range(8):
        els.append(radial('pinion_tooth_%d' % k, k, 8, 2.7, 4.2, 0.75, y, 'pinion', TOOTH_V, 0.08, True))
    return els


def wheel(y):
    """The big wheel: sixteen ring bars (apothem 4.6 to 6.0), four spokes, a hub boss and sixteen teeth, in iron."""
    els = []
    for k in range(16):
        els.append(radial('wheel_rim_%d' % k, k, 16, 4.6, 6.0, 1.3, y, 'wheel', PLATE_V, 0.04 if k % 2 else 0.0))
    for k in range(4):
        els.append(radial('wheel_spoke_%d' % k, k, 4, 2.9, 4.8, 1.0, y, 'wheel', SPOKE_V, 0.08))
    for k in range(16):
        els.append(radial('wheel_tooth_%d' % k, k, 16, 5.8, 7.5, 0.75, y, 'wheel', TOOTH_V, 0.08, True))
    return els


def half(name, y0, y1, collar_y0, collar_y1, wheel_elements, hub=None):
    """One half of the axle (4 px square, like a shaft) with its iron collar, its wheel and optionally a hub boss."""
    end = 'down' if name == 'small' else 'up'
    els = [box('axle_' + name, [6, y0, 6], [10, y1, 10], {
        'north': ('side', None), 'south': ('side', None), 'west': ('side', None), 'east': ('side', None),
        end: ('end', [6, 6, 10, 10])}),
        box('collar_' + name, [5, collar_y0, 5], [11, collar_y1, 11], {d: ('collar', None) for d in FACES})]
    if hub:
        els.append(box('hub_' + name, [5, hub[0], 5], [11, hub[1], 11], {d: ('collar', None) for d in FACES}))
    return els + wheel_elements


def frame():
    """The gearbox's twelve beams, as committed in gearbox.json (without its core)."""
    with open(os.path.join(ROOT, 'block', 'gearbox.json')) as f:
        return [e for e in json.load(f)['elements'] if e['name'].startswith('beam_')]


def bulkhead():
    from build_machine_models import octagon
    return octagon('bulkhead', 7.25, 8.75, 5, 4, 'wood')


def main():
    static = frame() + bulkhead()
    small = half('small', 0, 8, 1, 3, pinion(PINION_Y))
    big = half('big', 8, 16, 13, 15, wheel(WHEEL_Y), HUB_Y)
    head = {'parent': 'minecraft:block/block', 'ambientocclusion': False, 'textures': TEX}
    dump('block/reduction_gear.json', dict(head, elements=static))
    dump('block/reduction_gear_rotor.json', dict(head, elements=small))
    dump('block/reduction_gear_rotor_big.json', dict(head, elements=big))
    dump('item/reduction_gear.json', dict(head, display=DISPLAY, elements=static + small + big))
    print('models written: %d static, %d small, %d big elements' % (len(static), len(small), len(big)))


if __name__ == '__main__':
    main()
