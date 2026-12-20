#!/usr/bin/env python3
"""Paints the wheel texture of the reduction gear (jonacraft_industry:block/reduction_gear_wheel).

Provenance script: every pixel is placed by the code below (no source images, no third-party art). Standard
library only; the helpers and ramps are those of paint_machine_art.py. Run from the repository root:

    python3 industry/tools/paint_reduction_gear.py

The wheel is seen from above, u = x and v = z in the model's own pixel grid (the gear's octagon and its teeth
sample exactly their region): an iron hub round the axle, oak felloes with dark joints, an iron tyre with
rivets and lighter oak cogs outside it. The small wheel of the gear only reaches the felloes, the big one
the tyre and the cogs, so one texture serves both. Rows 14-15 are the side: oak cogs in columns 0-3, the
iron tyre from column 4, as on the press's crown wheel.
"""
import os, random, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from paint_machine_art import Img, WOOD, IRON


def wheel():
    img = Img(fill=WOOD[2])
    rng = random.Random(83)
    for z in range(16):
        for x in range(16):
            cx, cz = x + 0.5 - 8, z + 0.5 - 8
            r = max(abs(cx), abs(cz), (abs(cx) + abs(cz)) / 1.42)
            if r < 2.1:                                   # hub
                c = IRON[2]
                if cx < 0 and cz < 0: c = IRON[3]
                if cx > 0 and cz > 0: c = IRON[1]
            elif r < 4.0:                                 # felloes: grain runs round the wheel
                c = WOOD[2] if rng.random() < 0.65 else rng.choice([WOOD[1], WOOD[3]])
                if abs(cx) < 0.6 or abs(cz) < 0.6:
                    c = WOOD[0]                           # joints between the four quarters
                elif cx < 0 and cz < 0 and rng.random() < 0.5:
                    c = WOOD[3]
            elif r < 5.2:                                 # tyre
                c = IRON[2]
                if cx + cz < 0: c = IRON[3]
                if (abs(cx) < 0.6 or abs(cz) < 0.6) and rng.random() < 0.9:
                    c = IRON[4]                           # rivets on the axes
            else:                                         # cogs
                c = WOOD[4] if cx + cz < 0 else WOOD[3]
            img.set(x, z, c)
    for x in range(16):
        img.set(x, 14, IRON[2] if x >= 4 else WOOD[3])
        img.set(x, 15, IRON[1] if x >= 4 else WOOD[2])
    for x in (5, 9):
        img.set(x, 14, IRON[4])
    img.save('block/reduction_gear_wheel.png')


if __name__ == '__main__':
    wheel()
    print('painted')
