#!/usr/bin/env python3
"""Alder door, trapdoor, signs and hanging signs: original pixel art, standard library only.

Run from the repository root:

    python3 terra/tools/alder/paint_alder.py

Alder's own look, not a recoloured larch: freshly cut alder is a warm reddish orange, so the cut-wood
parts use one small red-orange ramp, the hanging sign bar uses the brighter stripped-log ramp, and every
fitting is dark iron. The door is three vertical boards with a four-pane window and two battens; the
trapdoor is a framed board panel with four vent slots; signs are two horizontal boards held by nails.
16x16 for blocks, items and the edit screen, 64x32 in the vanilla sign layouts, light from the top left.
"""
import os, random, struct, zlib

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'src', 'main', 'resources', 'assets',
                    'jonacraft_terra', 'textures')


def hexc(s):
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), 255)


CLEAR = (0, 0, 0, 0)
WOOD = [hexc(c) for c in ('4a2214', '6c331f', '8a462b', 'a65b39', 'bd6f48', 'd3895d')]    # cut alder
BRIGHT = [hexc(c) for c in ('6b2e16', '8f4122', 'a8502c', 'bd6236', 'cf7442', 'de8a55')]  # stripped alder
IRON = [hexc(c) for c in ('26272b', '45474d', '6c7078', '9a9ea6', 'c3c7cd')]


class Img:
    def __init__(self, w=16, h=16):
        self.w, self.h = w, h
        self.p = [[CLEAR] * w for _ in range(h)]

    def set(self, x, y, c):
        if 0 <= x < self.w and 0 <= y < self.h:
            self.p[y][x] = c

    def get(self, x, y):
        return self.p[y][x]

    def rect(self, x0, y0, x1, y1, c):          # inclusive
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.set(x, y, c)

    def save(self, rel):
        raw = b''.join(b'\x00' + bytes(v for px in row for v in px) for row in self.p)

        def chunk(t, c):
            return struct.pack('>I', len(c)) + t + c + struct.pack('>I', zlib.crc32(t + c) & 0xffffffff)
        data = (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', self.w, self.h, 8, 6, 0, 0, 0))
                + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))
        with open(os.path.join(ROOT, rel), 'wb') as f:
            f.write(data)


def vgrain(img, rng, x0, x1, y0, y1, pal=WOOD, base=3):
    """Vertical boards' grain: long streaks one shade darker, a few lit flecks, never noise."""
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            img.set(x, y, pal[base])
    for x in range(x0, x1 + 1):
        y = y0 + rng.randrange(0, max(1, y1 - y0))
        n = rng.randrange(2, 6)
        if rng.random() < 0.55:
            for k in range(n):
                if y + k <= y1:
                    img.set(x, y + k, pal[base - 1])
        if rng.random() < 0.25:
            img.set(x, y0 + rng.randrange(0, y1 - y0 + 1), pal[base + 1])


def hgrain(img, rng, x0, x1, y0, y1, pal=WOOD, base=3):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            img.set(x, y, pal[base])
    for y in range(y0, y1 + 1):
        x = x0 + rng.randrange(0, max(1, x1 - x0))
        n = rng.randrange(3, 8)
        if rng.random() < 0.6:
            for k in range(n):
                if x + k <= x1:
                    img.set(x + k, y, pal[base - 1])
        if rng.random() < 0.3:
            img.set(x0 + rng.randrange(0, x1 - x0 + 1), y, pal[base + 1])


def nail(img, x, y):
    img.set(x, y, IRON[3])


def boards(img, rng, y0, y1, seams=(5, 10)):
    """Three vertical boards across the full width; each board lit on its left column, seams dark."""
    vgrain(img, rng, 0, 15, y0, y1)
    for y in range(y0, y1 + 1):
        for s in seams:
            img.set(s, y, WOOD[1])
        for x in (0,) + tuple(s + 1 for s in seams):
            if img.get(x, y) == WOOD[3]:
                img.set(x, y, WOOD[4])
        img.set(15, y, WOOD[1])


def batten(img, y, x0=1, x1=14):
    """A 2-row cross batten, lit on top, shadowed below, nailed at both ends."""
    for x in range(x0, x1 + 1):
        img.set(x, y, WOOD[4] if x % 5 else WOOD[5])
        img.set(x, y + 1, WOOD[3] if x % 4 else WOOD[2])
    for x in range(x0, x1 + 1):
        img.set(x, y + 2, WOOD[1]) if y + 2 < 16 and img.get(x, y + 2)[3] else None
    nail(img, x0 + 1, y); nail(img, x1 - 1, y)


# ---------------------------------------------------------------- door and trapdoor

def door_top():
    img = Img()
    rng = random.Random(101)
    boards(img, rng, 0, 15)
    for x in range(16):
        img.set(x, 0, WOOD[2])                             # top edge of the leaf
    # window frame (3..12, 2..11): lit top and left, shadowed bottom and right
    for x in range(3, 13):
        img.set(x, 2, WOOD[5]); img.set(x, 11, WOOD[1])
    for y in range(2, 12):
        img.set(3, y, WOOD[5] if y < 11 else WOOD[1]); img.set(12, y, WOOD[1] if y > 2 else WOOD[5])
    # four panes, cross mullion of 2 px
    for x in range(4, 12):
        for y in range(3, 11):
            img.set(x, y, CLEAR)
    for x in range(4, 12):
        img.set(x, 6, WOOD[4]); img.set(x, 7, WOOD[2])
    for y in range(3, 11):
        if y not in (6, 7):
            img.set(7, y, WOOD[4]); img.set(8, y, WOOD[2])
    img.set(7, 6, WOOD[5]); img.set(8, 6, WOOD[4]); img.set(7, 7, WOOD[3]); img.set(8, 7, WOOD[2])
    batten(img, 13)
    img.save('block/alder_door_top.png')


def door_bottom():
    img = Img()
    rng = random.Random(102)
    boards(img, rng, 0, 15)
    batten(img, 4)
    batten(img, 11)
    for x in range(16):
        img.set(x, 15, WOOD[1])
    # iron pull ring on the latch side, above the upper batten
    img.set(12, 0, IRON[3]); img.set(11, 1, IRON[3]); img.set(13, 1, IRON[2]); img.set(12, 2, IRON[1])
    img.set(12, 1, WOOD[1])
    img.save('block/alder_door_bottom.png')


def trapdoor():
    img = Img()
    rng = random.Random(103)
    vgrain(img, rng, 0, 15, 0, 15)
    for y in range(2, 14):
        for s in (5, 10):
            img.set(s, y, WOOD[1])
    # frame: dark outer ring, lit top-left inner ring
    for i in range(16):
        for (x, y) in ((i, 0), (i, 15), (0, i), (15, i)):
            img.set(x, y, WOOD[1])
    for i in range(1, 15):
        img.set(i, 1, WOOD[5]); img.set(1, i, WOOD[5])
        img.set(i, 14, WOOD[2]); img.set(14, i, WOOD[2])
    img.set(14, 1, WOOD[4]); img.set(1, 14, WOOD[4])
    for (x, y) in ((1, 1), (14, 1), (1, 14), (14, 14)):
        nail(img, x, y)
    # two cross battens
    for y in (3, 11):
        for x in range(2, 14):
            img.set(x, y, WOOD[4]); img.set(x, y + 1, WOOD[2])
    # four vent slots between them
    for x in (3, 6, 9, 12):
        for y in range(6, 10):
            img.set(x, y, CLEAR)
        img.set(x, 5, WOOD[1]); img.set(x, 10, WOOD[4])
    img.save('block/alder_trapdoor.png')


def door_item():
    img = Img()
    rng = random.Random(104)
    vgrain(img, rng, 4, 11, 2, 14)
    for y in range(1, 16):
        img.set(3, y, WOOD[0]); img.set(12, y, WOOD[0])
    for x in range(3, 13):
        img.set(x, 1, WOOD[0]); img.set(x, 15, WOOD[0])
    for y in range(2, 15):
        img.set(4, y, WOOD[4]); img.set(11, y, WOOD[2])
        img.set(8, y, WOOD[1]) if y > 8 else None
    # window: four 2x2 panes behind a cross
    for (x, y) in ((5, 3), (6, 3), (5, 4), (6, 4), (9, 3), (10, 3), (9, 4), (10, 4),
                   (5, 6), (6, 6), (5, 7), (6, 7), (9, 6), (10, 6), (9, 7), (10, 7)):
        img.set(x, y, CLEAR)
    for x in range(5, 11):
        img.set(x, 5, WOOD[4])
    for y in (3, 4, 6, 7):
        img.set(7, y, WOOD[4]); img.set(8, y, WOOD[2])
    img.set(7, 5, WOOD[5]); img.set(8, 5, WOOD[4])
    for x in range(5, 11):
        img.set(x, 8, WOOD[1])
    for y in (10, 13):
        for x in range(4, 12):
            img.set(x, y, WOOD[4] if x != 11 else WOOD[3])
        nail(img, 5, y)
    img.set(10, 11, IRON[3]); img.set(10, 12, IRON[1])
    img.save('item/alder_door.png')


# ---------------------------------------------------------------- signs

def plank_face(img, rng, x0, y0, x1, y1, seam):
    """A sign face: horizontal boards split at row `seam`, framed by one darker pixel, nails at the ends."""
    hgrain(img, rng, x0, x1, y0, y1)
    for x in range(x0, x1 + 1):
        img.set(x, seam, WOOD[1])
        if img.get(x, seam + 1) == WOOD[3]:
            img.set(x, seam + 1, WOOD[4])
        if img.get(x, y0 + 1) == WOOD[3]:
            img.set(x, y0 + 1, WOOD[4])
    for x in range(x0, x1 + 1):
        img.set(x, y0, WOOD[2]); img.set(x, y1, WOOD[1])
    for y in range(y0, y1 + 1):
        img.set(x0, y, WOOD[2]); img.set(x1, y, WOOD[1])
    for y in (y0 + 2, seam + 2):
        nail(img, x0 + 2, y); nail(img, x1 - 2, y)


def end_grain(img, x0, y0, x1, y1):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            img.set(x, y, WOOD[4] if (x + 2 * y) % 5 else WOOD[3])


def side_grain(img, x0, y0, x1, y1):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            img.set(x, y, WOOD[2] if (y % 3) else WOOD[3])


def sign_entity():
    img = Img(64, 32)
    rng = random.Random(201)
    end_grain(img, 2, 0, 49, 1)                          # top (2..25) and bottom (26..49) of the board
    side_grain(img, 0, 2, 1, 13); side_grain(img, 26, 2, 27, 13)
    plank_face(img, rng, 2, 2, 25, 13, 7)                # front
    plank_face(img, rng, 28, 2, 51, 13, 7)               # back
    end_grain(img, 2, 14, 5, 15)                         # post ends
    for x in range(0, 8):                                # post sides
        for y in range(16, 30):
            img.set(x, y, WOOD[3] if x % 2 == 0 else WOOD[2])
        if rng.random() < 0.7:
            y = 16 + rng.randrange(0, 10)
            for k in range(rng.randrange(2, 5)):
                img.set(x, y + k, WOOD[1])
    for y in range(16, 30):
        img.set(0, y, WOOD[4]); img.set(2, y, WOOD[4])
    img.save('entity/signs/alder.png')


def chains(img, x0, y0, w, h, mask):
    """Iron chain links (pixel positions from the layout), lit on their upper left."""
    for (x, y) in mask:
        up_left = (x - 1, y) not in mask or (x, y - 1) not in mask
        img.set(x, y, IRON[3] if up_left else IRON[2])


def hanging_entity():
    img = Img(64, 32)
    rng = random.Random(202)
    # bar of stripped alder: top 4..19, bottom 20..35 (rows 0..3), sides rows 4..5
    for x in range(4, 36):
        for y in range(0, 4):
            img.set(x, y, BRIGHT[4] if (x + y * 3) % 7 else BRIGHT[3])
    for x in range(4, 20):
        img.set(x, 0, BRIGHT[5])
    for x in range(0, 40):
        img.set(x, 4, BRIGHT[4] if (x % 6) else BRIGHT[5])
        img.set(x, 5, BRIGHT[2])
    for x in (0, 1, 2, 3, 20, 21, 22, 23):
        img.set(x, 4, BRIGHT[3]); img.set(x, 5, BRIGHT[1])
    # chains: two straight chains (0..11) and the V chains (14..35), rows 6..11
    straight = '.#..#..#..#.', '#.##.##.##.#', '#.##.##.##.#', '.#..#..#..#.', '#.##.##.##.#', '#.##.##.##.#'
    v = ('..##......##..##......##', '...#......#....#......#.', '....##..##......##..##..',
         '.....#..#........#..#...', '......##..........##....', '......##..........##....')
    mask = set()
    for j, row in enumerate(straight):
        for i, ch in enumerate(row):
            if ch == '#':
                mask.add((i, 6 + j))
    for j, row in enumerate(v):
        for i, ch in enumerate(row):
            if ch == '#':
                mask.add((13 + i, 6 + j))
    chains(img, 0, 6, 0, 0, mask)
    # board: top 2..15 and bottom 16..29 on rows 12..13, sides rows 14..23
    end_grain(img, 2, 12, 29, 13)
    side_grain(img, 0, 14, 1, 23); side_grain(img, 16, 14, 17, 23)
    plank_face(img, rng, 2, 14, 15, 23, 18)
    plank_face(img, rng, 18, 14, 31, 23, 18)
    img.save('entity/signs/hanging/alder.png')


def hanging_gui():
    """Edit screen: the board with its two chains above it."""
    img = Img()
    rng = random.Random(203)
    for cx in (3, 12):
        for (dx, y) in ((0, 0), (-1, 1), (1, 1), (-1, 2), (1, 2), (0, 3), (-1, 4), (1, 4), (-1, 5), (1, 5)):
            img.set(cx + dx, y, IRON[3] if dx < 0 else IRON[2] if dx == 0 else IRON[1])
    plank_face(img, rng, 1, 6, 14, 15, 10)
    img.save('gui/hanging_signs/alder.png')


def sign_item():
    img = Img()
    rng = random.Random(204)
    hgrain(img, rng, 1, 14, 2, 10)
    for x in range(1, 15):
        img.set(x, 2, WOOD[0]); img.set(x, 10, WOOD[0]); img.set(x, 6, WOOD[1])
        if x not in (1, 14):
            img.set(x, 3, WOOD[5] if x % 4 else WOOD[4])
    for y in range(2, 11):
        img.set(1, y, WOOD[0]); img.set(14, y, WOOD[0])
    for y in (3, 4, 5, 7, 8, 9):
        img.set(2, y, WOOD[4])
    nail(img, 3, 4); nail(img, 12, 4); nail(img, 3, 8); nail(img, 12, 8)
    for y in range(11, 15):
        img.set(7, y, WOOD[3]); img.set(8, y, WOOD[1])
    img.set(7, 14, WOOD[0]); img.set(8, 14, WOOD[0])
    img.save('item/alder_sign.png')


def hanging_sign_item():
    img = Img()
    rng = random.Random(205)
    for x in range(2, 14):
        img.set(x, 1, BRIGHT[4] if x % 5 else BRIGHT[5]); img.set(x, 2, BRIGHT[1])
    for cx in (4, 11):
        for (dx, y) in ((0, 3), (-1, 4), (1, 4), (-1, 5), (1, 5), (0, 6)):
            img.set(cx + dx, y, IRON[3] if dx <= 0 else IRON[1])
    hgrain(img, rng, 1, 14, 7, 14)
    for x in range(1, 15):
        img.set(x, 7, WOOD[0]); img.set(x, 14, WOOD[0]); img.set(x, 10, WOOD[1])
        if x not in (1, 14):
            img.set(x, 8, WOOD[5] if x % 4 else WOOD[4])
    for y in range(7, 15):
        img.set(1, y, WOOD[0]); img.set(14, y, WOOD[0])
    nail(img, 3, 9); nail(img, 12, 9)
    img.save('item/alder_hanging_sign.png')


if __name__ == '__main__':
    door_top(); door_bottom(); trapdoor(); door_item()
    sign_entity(); hanging_entity(); hanging_gui(); sign_item(); hanging_sign_item()
    print('alder painted')
