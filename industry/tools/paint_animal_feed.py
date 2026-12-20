#!/usr/bin/env python3
"""Paints the animal feed item (jonacraft_industry:item/animal_feed): a burlap sack of feed.

Provenance script: every pixel is placed by the code below (no source images, no third-party art). Standard
library only; the helpers are those of paint_machine_art.py. Run from the repository root:

    python3 industry/tools/paint_animal_feed.py

A sack of pale grey-tan burlap with a folded cuff and a heap of golden pellets showing over it, a cream label
with two printed lines on the front and a stitched seam down the right, so it cannot be taken for the press
cake (a dark round cake) or flour (white). Light from the top left, a one pixel dark outline like the module's
other items.
"""
import os, random, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from paint_machine_art import Img, ramp, CLEAR

BURLAP = ramp('4d3f27', '7d6b45', 'a39065', 'c4b184', 'ddcda0')
PELLET = ramp('6f6320', 'a6962f', 'cdbb48', 'e6d878')
INK = ramp('4a3a1c')[0]
OUTLINE = ramp('3a2c18')[0]

# inner shape: row -> (first x, last x)
BODY = {6: (3, 12), 7: (2, 13), 8: (2, 13), 9: (2, 13), 10: (2, 13), 11: (2, 13), 12: (2, 13), 13: (3, 12),
        14: (4, 11)}
CUFF = {4: (3, 12), 5: (3, 12)}
HEAP = {1: (6, 9), 2: (5, 10), 3: (4, 11)}


def sack():
    img = Img()
    rng = random.Random(71)
    for y, (a, b) in HEAP.items():
        for x in range(a, b + 1):
            c = PELLET[2]
            if y == 1 or (y == 2 and x < 8):
                c = PELLET[3]
            if x == b:
                c = PELLET[1]
            if rng.random() < 0.2:
                c = PELLET[0] if rng.random() < 0.4 else PELLET[3]
            img.set(x, y, c)
    for y, (a, b) in CUFF.items():                     # the folded cuff: lit upper lip, shaded roll below it
        for x in range(a, b + 1):
            if y == 4:
                c = BURLAP[4] if x < b - 1 else BURLAP[3]
            else:
                c = BURLAP[2] if x < b - 1 else BURLAP[1]
            img.set(x, y, c)
    for x in range(3, 13):
        if img.get(x, 5) == BURLAP[2] and x % 3 == 0:
            img.set(x, 5, BURLAP[1])                   # the shadow the cuff throws, broken up like a weave
    for y, (a, b) in BODY.items():
        for x in range(a, b + 1):
            if x < a + 2:
                c = BURLAP[3]
            elif x < b - 2:
                c = BURLAP[2]
            elif x < b:
                c = BURLAP[1]
            else:
                c = BURLAP[0]
            if c in (BURLAP[3], BURLAP[2]) and (x + 2 * y) % 5 == 0:
                c = BURLAP[2] if c == BURLAP[3] else BURLAP[1]        # the weave, sparse
            if y >= 13:
                c = BURLAP[1] if c in (BURLAP[3], BURLAP[2]) else BURLAP[0]
            img.set(x, y, c)
    for y in range(7, 14, 2):                          # stitched seam, right side
        img.set(11, y, BURLAP[0])
    for y in range(8, 13):                             # the label: cream, lit on top and left, with two printed lines
        for x in range(5, 11):
            c = BURLAP[4]
            if x == 10 or y == 12:
                c = BURLAP[3]
            img.set(x, y, c)
    for x in range(6, 10):
        img.set(x, 9, INK)
    for x in range(6, 9):
        img.set(x, 11, INK)
    shape = [(x, y) for y in range(16) for x in range(16) if img.get(x, y) != CLEAR]
    for x, y in shape:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, ny = x + dx, y + dy
            if 0 <= nx < 16 and 0 <= ny < 16 and img.get(nx, ny) == CLEAR:
                img.set(nx, ny, OUTLINE)
    img.save('item/animal_feed.png')


if __name__ == '__main__':
    sack()
    print('painted')
