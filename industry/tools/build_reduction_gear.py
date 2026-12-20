#!/usr/bin/env python3
"""Writes the block, rotor and item models of the reduction gear. Provenance script, standard library only;
the helpers are those of build_machine_models.py. Run from the repository root:

    python3 industry/tools/build_reduction_gear.py

The models are authored along Y with the big wheel up (the blockstate variants lay them towards each facing).
Static: a wooden bulkhead between the two halves. Rotor (small half, below): axle with collar and the small
toothed wheel. Rotor big half (above, drawn at half the speed): axle with collar and the big toothed wheel.
Same rules as the other models: explicit uv at one texel per pixel, rotor faces never cull, the item model is
the static elements followed by both rotor halves, unchanged (the self-test compares them).
"""
import math, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from build_machine_models import NS, box, dump, octagon

TEX = {'particle': NS + 'wheel_wood', 'wood': NS + 'wheel_wood', 'side': NS + 'shaft_side', 'end': NS + 'shaft_end',
       'collar': NS + 'shaft_collar', 'gear': NS + 'reduction_gear_wheel'}
DISPLAY = {
    'gui': {'rotation': [30, 225, 0], 'translation': [0, 0, 0], 'scale': [0.8, 0.8, 0.8]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 3, 0], 'scale': [0.25, 0.25, 0.25]},
    'fixed': {'rotation': [0, 0, 0], 'translation': [0, 0, 0], 'scale': [0.5, 0.5, 0.5]},
}
SIDE_V = (14, 15.5)   # the rim rows of the wheel texture
FACES = ('north', 'south', 'west', 'east', 'up', 'down')


def toothed_wheel(prefix, y0, y1, long, short):
    """A stepped octagon (the press's way) with eight teeth: four on the axes, four turned by 45 degrees."""
    els = octagon(prefix, y0, y1, long, short, 'gear', side_v=SIDE_V)
    c = 8
    axis = (('north', [c - 0.5, y0, c - long - 1], [c + 0.5, y1, c - long], 'south'),
            ('south', [c - 0.5, y0, c + long], [c + 0.5, y1, c + long + 1], 'north'),
            ('west', [c - long - 1, y0, c - 0.5], [c - long, y1, c + 0.5], 'east'),
            ('east', [c + long, y0, c - 0.5], [c + long + 1, y1, c + 0.5], 'west'))
    for name, a, b, inner in axis:
        els.append(box('%s_tooth_%s' % (prefix, name), a, b, {
            d: ('gear', None if d in ('up', 'down') else [1, SIDE_V[0], 2, SIDE_V[1]]) for d in FACES if d != inner}))
    # the diagonal teeth start where the octagon's notched corner is, a little inside it, and are turned
    # 45 degrees about the axle; 0.05 px thinner than the wheel so their top and bottom never share its plane
    start = short * math.sqrt(2) - 0.1
    rot = {'angle': 45, 'axis': 'y', 'origin': [c, (y0 + y1) / 2, c]}
    diagonal = (('ne', [c - 0.5, y0 + 0.05, c - start - 1.3], [c + 0.5, y1 - 0.05, c - start], 'south'),
                ('sw', [c - 0.5, y0 + 0.05, c + start], [c + 0.5, y1 - 0.05, c + start + 1.3], 'north'),
                ('nw', [c - start - 1.3, y0 + 0.05, c - 0.5], [c - start, y1 - 0.05, c + 0.5], 'east'),
                ('se', [c + start, y0 + 0.05, c - 0.5], [c + start + 1.3, y1 - 0.05, c + 0.5], 'west'))
    for name, a, b, inner in diagonal:
        # top and bottom sample the cog zone of the wheel; a tooth reaching past the block edge is shifted back into the texture
        top = [a[0], a[2], b[0], b[2]]
        low = min(top[0], top[1], 0.0)
        top = [v - low for v in top]
        high = max(max(top) - 16.0, 0.0)
        top = [v - high for v in top]
        els.append(box('%s_tooth_%s' % (prefix, name), a, b, {
            d: ('gear', top if d in ('up', 'down') else [1, SIDE_V[0] + 0.05, 2, SIDE_V[1] - 0.05])
            for d in FACES if d != inner}, rot))
    return els


def half(name, y0, y1, collar_y0, collar_y1, wheel):
    """One half of the axle (4 px square, like a shaft) with its iron collar and its wheel."""
    end = 'down' if name == 'small' else 'up'
    els = [box('axle_' + name, [6, y0, 6], [10, y1, 10], {
        'north': ('side', None), 'south': ('side', None), 'west': ('side', None), 'east': ('side', None),
        end: ('end', [6, 6, 10, 10])}),
        box('collar_' + name, [5, collar_y0, 5], [11, collar_y1, 11], {d: ('collar', None) for d in FACES})]
    return els + wheel


def main():
    static = octagon('bulkhead', 7.25, 8.75, 5, 4, 'wood')
    small = half('small', 0, 8, 1, 3, toothed_wheel('small', 4, 5.5, 3, 2))
    big = half('big', 8, 16, 13, 15, toothed_wheel('big', 10.5, 12, 6, 5))
    head = {'parent': 'minecraft:block/block', 'ambientocclusion': False, 'textures': TEX}
    dump('block/reduction_gear.json', dict(head, elements=static))
    dump('block/reduction_gear_rotor.json', dict(head, elements=small))
    dump('block/reduction_gear_rotor_big.json', dict(head, elements=big))
    dump('item/reduction_gear.json', dict(head, display=DISPLAY, elements=static + small + big))
    print('models written')


if __name__ == '__main__':
    main()
