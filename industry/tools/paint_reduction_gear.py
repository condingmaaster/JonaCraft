#!/usr/bin/env python3
"""Paints the two wheel textures of the reduction gear: jonacraft_industry:block/reduction_gear_wheel (the big
iron wheel) and jonacraft_industry:block/reduction_gear_pinion (the small brass wheel).

Provenance script: every pixel is placed by the code below (no source images, no third-party art). Standard
library only; the helpers and ramps are those of paint_machine_art.py. Run from the repository root:

    python3 industry/tools/paint_reduction_gear.py

Both textures share one layout of swatches, which build_reduction_gear.py samples with explicit uv (the wheels
turn, so no light is painted into them; the shading of the sides comes from the game): rows 0-9 the plate
(a flat tone with a few lighter and darker specks), rows 10-11 the worn tooth faces (a lighter tone), rows 12-13
the spokes (a darker tone, so they read against the rim), row 14 the lit edge and row 15 the shaded edge of every
side face.
"""
import os, random, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from paint_machine_art import Img, IRON, BRASS


def swatches(ramp, seed, plate=2, tooth=3, spoke=1):
    img = Img(fill=ramp[plate])
    rng = random.Random(seed)
    for y in range(0, 10):
        for x in range(16):
            roll = rng.random()
            img.set(x, y, ramp[plate + 1] if roll < 0.12 else ramp[plate - 1] if roll > 0.9 else ramp[plate])
    for y in (10, 11):
        for x in range(16):
            img.set(x, y, ramp[tooth + 1] if rng.random() < 0.18 else ramp[tooth])
    for y in (12, 13):
        for x in range(16):
            img.set(x, y, ramp[spoke + 1] if rng.random() < 0.18 else ramp[spoke])
    for x in range(16):
        img.set(x, 14, ramp[tooth + 1] if rng.random() < 0.15 else ramp[tooth])
        img.set(x, 15, ramp[plate - 1])
    return img


def main():
    swatches(IRON, 83).save('block/reduction_gear_wheel.png')
    swatches(BRASS, 91).save('block/reduction_gear_pinion.png')


if __name__ == '__main__':
    main()
    print('painted')
