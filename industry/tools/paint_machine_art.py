#!/usr/bin/env python3
"""Paints the press, gauge, chute and belt textures and the two press items of jonacraft_industry.

Provenance script: every pixel is placed by the code below (no source images, no third-party art).
Standard library only. Run from the repository root:

    python3 industry/tools/paint_machine_art.py

Conventions shared with the rest of the module: 16x16 block and item textures, one texel per model pixel,
small fixed ramps (the wood and iron ramps are the hand mill's), light from the top left.
The press screen is patched in place: only the vessel slot's ghost bottle is redrawn.
"""
import os, random, struct, zlib

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets',
                    'jonacraft_industry', 'textures')

def hexc(s):
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), 255)

def ramp(*xs):
    return [hexc(x) for x in xs]

# Ramps, dark to light. WOOD and IRON are exactly the hand mill's.
WOOD = ramp('4a3220', '65472c', '81603b', '9c7a4d', 'b79462')
IRON = ramp('2a2d33', '444952', '666d78', '8d95a1', 'b9c0ca')
LEATHER = ramp('1e1612', '2c201a', '3d2c22', '52392b', '6a4b37')
BRASS = ramp('4f3a14', '7a5a1e', 'a37b2c', 'c99f45', 'e8c770')
OIL = ramp('3d2b07', '634810', '86661c', 'ab8a33', 'd2b35c')
CREAM = ramp('8f8571', 'b5aa8f', 'cfc4a4', 'e2d9be', 'f1ebda')
RED = ramp('5a1710', '8f2519', 'c2402c', 'e0644a')
SOOT = ramp('171210', '231b17', '30251f')
CLEAR = (0, 0, 0, 0)


class Img:
    def __init__(self, w=16, h=16, fill=CLEAR):
        self.w, self.h = w, h
        self.p = [[fill] * w for _ in range(h)]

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
        path = os.path.join(ROOT, rel)
        raw = b''.join(b'\x00' + bytes(v for px in row for v in px) for row in self.p)

        def chunk(t, c):
            return struct.pack('>I', len(c)) + t + c + struct.pack('>I', zlib.crc32(t + c) & 0xffffffff)
        data = (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', self.w, self.h, 8, 6, 0, 0, 0))
                + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))
        with open(path, 'wb') as f:
            f.write(data)


def read_png(path):
    d = open(path, 'rb').read()
    i = 8; idat = b''
    while i < len(d):
        ln, = struct.unpack('>I', d[i:i + 4]); t = d[i + 4:i + 8]; c = d[i + 8:i + 8 + ln]; i += 12 + ln
        if t == b'IHDR':
            w, h, bd, ct = struct.unpack('>IIBB', c[:10])
        elif t == b'IDAT':
            idat += c
    assert bd == 8 and ct == 6
    raw = zlib.decompress(idat); stride = w * 4; prev = bytearray(stride); p = 0; img = Img(w, h)
    for y in range(h):
        f = raw[p]; line = bytearray(raw[p + 1:p + 1 + stride]); p += 1 + stride
        for x in range(stride):
            a = line[x - 4] if x >= 4 else 0; b = prev[x]; cc = prev[x - 4] if x >= 4 else 0
            if f == 1: line[x] = (line[x] + a) & 255
            elif f == 2: line[x] = (line[x] + b) & 255
            elif f == 3: line[x] = (line[x] + ((a + b) >> 1)) & 255
            elif f == 4:
                pp = a + b - cc; pa = abs(pp - a); pb = abs(pp - b); pc = abs(pp - cc)
                line[x] = (line[x] + (a if pa <= pb and pa <= pc else (b if pb <= pc else cc))) & 255
        prev = line
        img.p[y] = [tuple(line[x * 4:x * 4 + 4]) for x in range(w)]
    return img


def grain_rows(img, rng, y0, y1, x0=0, x1=15, pal=WOOD, base=2):
    """Horizontal wood grain: a base tone with short darker and lighter streaks along x."""
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            img.set(x, y, pal[base])
        x = x0 + rng.randrange(0, 3)
        while x <= x1:
            run = rng.randrange(2, 6)
            tone = rng.choice([base - 1, base - 1, base + 1])
            for k in range(run):
                if x + k <= x1:
                    img.set(x + k, y, pal[tone])
            x += run + rng.randrange(2, 6)


def grain_cols(img, rng, x0, x1, y0=0, y1=15, pal=WOOD, base=2):
    """Vertical wood grain, the hand mill's way: streaks running down a board."""
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            img.set(x, y, pal[base])
        y = y0 + rng.randrange(0, 3)
        while y <= y1:
            run = rng.randrange(2, 6)
            tone = rng.choice([base - 1, base - 1, base + 1])
            for k in range(run):
                if y + k <= y1:
                    img.set(x, y + k, pal[tone])
            y += run + rng.randrange(2, 6)


def bolt(img, x, y):
    """A 1-px iron bolt head lit from the top left, with its shadow below right."""
    img.set(x, y, IRON[3])
    img.set(x + 1, y + 1, IRON[0])


# ---------------------------------------------------------------- conveyor belt

def belt_surface():
    """Oiled leather band with a raised cross cleat every 4 px; stitched edges at x 2 and 13."""
    img = Img()
    rng = random.Random(11)
    for y in range(16):
        phase = y % 4
        for x in range(16):
            c = [LEATHER[4], LEATHER[3], LEATHER[0], LEATHER[1]][phase]
            if phase == 3 and rng.random() < 0.18:
                c = LEATHER[2]                         # worn spots in the band between cleats
            if phase == 1 and rng.random() < 0.12:
                c = LEATHER[2]
            img.set(x, y, c)
        # cleat ends taper a little at the stitched edges
        for x in (2, 13):
            img.set(x, y, LEATHER[1] if phase != 2 else LEATHER[0])
        if y % 2 == 0:
            img.set(2, y, LEATHER[3])                  # stitches
            img.set(13, y, LEATHER[3])
        for x in (0, 1, 14, 15):
            img.set(x, y, LEATHER[1] if phase != 2 else LEATHER[0])
    img.save('block/belt_surface.png')


def belt_frame():
    """Rails: rows 0-1 iron cap seen from above, rows 3-7 the sloped rail side (5 px),
    rows 9-15 the flat rail side (7 px: iron cap edge, oak beam with bolts)."""
    img = Img()
    rng = random.Random(23)
    grain_rows(img, rng, 0, 15)
    # iron cap from above: a lit edge, a flat, rivets every 4 px
    for x in range(16):
        img.set(x, 0, IRON[3]); img.set(x, 1, IRON[2])
    for x in range(1, 16, 4):
        img.set(x, 0, IRON[4]); img.set(x, 1, IRON[1])
    # sloped rail side, 5 rows
    for x in range(16):
        img.set(x, 3, IRON[3]); img.set(x, 4, IRON[1])
    grain_rows(img, rng, 5, 7)
    for x in range(16):
        img.set(x, 5, WOOD[3] if img.get(x, 5) != WOOD[1] else WOOD[2])
        img.set(x, 7, WOOD[1])
    img.rect(0, 2, 15, 2, WOOD[1]); img.rect(0, 8, 15, 8, WOOD[1])
    # flat rail side, 7 rows
    for x in range(16):
        img.set(x, 9, IRON[3]); img.set(x, 10, IRON[1])
    grain_rows(img, rng, 11, 14)
    for x in range(16):
        if img.get(x, 11) == WOOD[2]:
            img.set(x, 11, WOOD[3])                    # top of the beam catches the light
        img.set(x, 15, WOOD[0])
    for x in (3, 11):
        bolt(img, x, 12)
    img.save('block/belt_frame.png')


# ---------------------------------------------------------------- chute

def chute_boards():
    """Outside of the chute: vertical boards 4 px wide, iron bands at the rim and at the spout."""
    img = Img()
    rng = random.Random(31)
    for b in range(4):
        x0 = b * 4
        grain_cols(img, rng, x0, x0 + 3, base=2 if b % 2 == 0 else 3)
        for y in range(16):
            img.set(x0 + 3, y, WOOD[0] if y % 7 else WOOD[1])     # board joint, dark
            if img.get(x0, y) == WOOD[2] and rng.random() < 0.4:
                img.set(x0, y, WOOD[3])                            # lit left edge of each board
    for y in (1, 9):
        for x in range(16):
            img.set(x, y, IRON[3]); img.set(x, y + 1, IRON[1])
        for x in range(1, 16, 4):
            img.set(x, y, IRON[4]); img.set(x, y + 1, IRON[0])
    for x in range(16):
        img.set(x, 0, WOOD[4] if x % 4 != 3 else WOOD[2])        # the rim's top edge
        img.set(x, 7, WOOD[1] if x % 4 != 3 else WOOD[0])        # shadow under the basin
        img.set(x, 15, WOOD[0])
    img.save('block/chute_boards.png')


def chute_inside():
    """The basin seen from above: rim end grain (rows/cols 1-2 and 13-14), floor boards (3-12)
    and the square drop hole (5-10) that also shows as the spout's mouth."""
    img = Img()
    rng = random.Random(37)
    grain_rows(img, rng, 0, 15, base=1)
    for y in range(3, 13):
        for x in range(3, 13):
            img.set(x, y, WOOD[1] if (y - 3) % 3 != 2 else WOOD[0])
            if (y - 3) % 3 == 0 and rng.random() < 0.5:
                img.set(x, y, WOOD[2])
    # rim: end grain, lit on top
    for i in range(16):
        for j in (1, 2, 13, 14):
            img.set(i, j, WOOD[3] if (i + j) % 5 else WOOD[2])
            img.set(j, i, WOOD[3] if (i + j) % 5 else WOOD[2])
    for i in range(1, 15):
        img.set(i, 1, WOOD[4]); img.set(1, i, WOOD[4])
    # drop hole
    img.rect(5, 5, 10, 10, SOOT[0])
    for i in range(5, 11):
        img.set(i, 5, SOOT[2]); img.set(5, i, SOOT[1])   # the far inner walls catch a little light
    img.rect(4, 4, 11, 4, WOOD[0]); img.rect(4, 4, 4, 11, WOOD[0])
    img.rect(4, 11, 11, 11, WOOD[2]); img.rect(11, 4, 11, 11, WOOD[2])
    img.save('block/chute_inside.png')


# ---------------------------------------------------------------- power gauge

def gauge_dial():
    """Region 3..12 is the dial plate, one texel per pixel like every other face of the gauge: a brass
    bezel, a cream face and the scale arc the needle tip sweeps (-60..60 degrees around the pivot at u 8,
    v 9, radius about 3.6). At this size the arc has eight texels; the two on the left are red: the range
    below 8 units, too little for the press. The rest of the texture is bezel brass (the plate's edges)."""
    img = Img(fill=BRASS[2])
    for i in range(3, 13):
        img.set(i, 3, BRASS[4]); img.set(3, i, BRASS[3])
        img.set(i, 12, BRASS[1]); img.set(12, i, BRASS[1])
    img.set(3, 3, BRASS[3]); img.set(12, 3, BRASS[2]); img.set(3, 12, BRASS[2]); img.set(12, 12, BRASS[0])
    for y in range(4, 12):
        for x in range(4, 12):
            img.set(x, y, CREAM[3])
    for (x, y) in ((4, 4), (11, 4), (4, 11), (11, 11)):
        img.set(x, y, BRASS[2])                       # rounds the face's corners
    for i in range(5, 11):
        img.set(i, 4, CREAM[2])                       # shadow under the bezel's top edge
    img.set(4, 5, CREAM[2]); img.set(4, 6, CREAM[2])
    for i in range(5, 11):
        img.set(i, 11, CREAM[4])
    img.set(11, 10, CREAM[4]); img.set(11, 9, CREAM[4])
    arc = [(4, 7), (5, 6), (6, 5), (7, 5), (8, 5), (9, 5), (10, 6), (11, 7)]
    for i, (x, y) in enumerate(arc):
        img.set(x, y, RED[2] if i < 2 else IRON[1])
    img.set(11, 7, IRON[0])
    img.set(5, 7, hexc('e9c9b6'))                     # a faint red wash inside the low range
    img.set(7, 9, CREAM[1]); img.set(8, 9, CREAM[1]) # the hub's shadow
    img.save('block/power_gauge_dial.png')


def gauge_needle():
    """Column 1, rows 2-11: the needle (dark red, black tip at the top). Cols 10-11, rows 10-11: the brass hub."""
    img = Img(fill=RED[1])
    for y in range(16):
        img.set(1, y, RED[2])
    for y in range(2, 4):
        img.set(1, y, SOOT[1])
    img.set(10, 10, BRASS[4]); img.set(11, 10, BRASS[3]); img.set(10, 11, BRASS[3]); img.set(11, 11, BRASS[1])
    img.set(12, 10, BRASS[2]); img.set(12, 11, BRASS[1]); img.set(10, 12, BRASS[2]); img.set(11, 12, BRASS[1])
    img.set(12, 12, BRASS[0])
    img.save('block/power_gauge_needle.png')


# ---------------------------------------------------------------- screw press

def press_frame():
    """Heavy oak for posts, crossbeam and gear: vertical grain, darker edge texels every 2 px so a 2-px post
    reads as a squared beam, iron strap at rows 6-7 (the crossbeam band)."""
    img = Img()
    rng = random.Random(41)
    grain_cols(img, rng, 0, 15, base=2)
    for x in range(16):
        for y in range(16):
            if x % 4 == 3:
                img.set(x, y, WOOD[1] if img.get(x, y) != WOOD[1] else WOOD[0])
            elif x % 4 == 0 and img.get(x, y) == WOOD[2]:
                img.set(x, y, WOOD[3])
    for x in range(16):
        img.set(x, 0, WOOD[4] if x % 4 != 3 else WOOD[2])
    img.save('block/screw_press_frame.png')


def press_basin():
    """The tub: rows 0-1 the rim seen from above (end grain), rows 10-15 the side: lit rim row 10/11,
    staves, an iron hoop at row 13, dark foot at row 15."""
    img = Img()
    rng = random.Random(43)
    grain_rows(img, rng, 0, 15, base=2)
    for x in range(16):
        img.set(x, 0, WOOD[4] if x % 3 else WOOD[3]); img.set(x, 1, WOOD[3] if x % 5 else WOOD[2])
    for x in range(16):
        img.set(x, 11, WOOD[3] if x % 4 else WOOD[4])
        img.set(x, 13, IRON[2]); img.set(x, 14, IRON[1])
        img.set(x, 15, WOOD[0])
        if x % 4 == 2:
            img.set(x, 12, WOOD[1])                       # stave joints
    for x in range(2, 16, 6):
        img.set(x, 13, IRON[4])
    img.save('block/screw_press_basin.png')


def press_oil():
    """Fresh seed oil standing in the tub: warm gold, slow rings around the screw, light from the top left."""
    import math
    img = Img()
    for y in range(16):
        for x in range(16):
            r = math.hypot(x + 0.5 - 8, y + 0.5 - 8)
            c = OIL[2]
            if 4.6 <= r < 5.4 or 2.6 <= r < 3.2:
                c = OIL[1] if (x + y) % 3 else OIL[2]
            if 5.4 <= r < 6.0 and x + y < 14:
                c = OIL[3]
            img.set(x, y, c)
    for (x, y) in ((3, 4), (4, 3), (4, 4), (5, 3), (3, 5)):
        img.set(x, y, OIL[4])
    for (x, y) in ((6, 3), (3, 6), (5, 4)):
        img.set(x, y, OIL[3])
    img.save('block/screw_press_oil.png')


def press_thread():
    """The iron screw (see build_machine_models.press_screw). Columns 0-5: the 3-px spindle's faces, the thread
    root between the bars, dark, its far texel darker still so the square spindle reads round. Rows 0-5 of
    columns 7-11: the thread bars (top, crest, end of the cut, underside), 12-15 x 12-15: the cap."""
    img = Img(fill=IRON[1])
    for v in range(16):
        for col in range(6):
            img.set(col, v, [IRON[1], IRON[1], hexc('383c44')][col % 3])
    # thread bars: top (row 0), crest (row 2), end grain of the cut (col 11), underside (row 4)
    for x in range(7, 11):
        img.set(x, 0, IRON[4]); img.set(x, 1, IRON[3])
        img.set(x, 2, IRON[3] if x % 3 else IRON[4]); img.set(x, 3, IRON[2])
        img.set(x, 4, IRON[1]); img.set(x, 5, IRON[0])
    img.set(11, 2, IRON[2]); img.set(11, 3, IRON[2])
    # cap: a domed iron end, lit from the top left
    img.rect(12, 12, 14, 14, IRON[2])
    img.set(12, 12, IRON[4]); img.set(13, 12, IRON[3]); img.set(12, 13, IRON[3])
    img.set(14, 14, IRON[0]); img.set(13, 14, IRON[1]); img.set(14, 13, IRON[1])
    img.save('block/screw_press_thread.png')


def press_gear():
    """The crown wheel seen from above (u = x, v = z, the press's own pixel grid, so the octagon and its
    teeth sample exactly their region): an iron collar round the screw, oak felloes in four quarters with
    dark joints and lighter oak cogs. Rows 14-15 are the side: oak cogs in columns 0-3, the wheel's iron
    tyre with rivets from column 4."""
    img = Img(fill=WOOD[2])
    rng = random.Random(47)
    for z in range(16):
        for x in range(16):
            cx, cz = x + 0.5 - 8, z + 0.5 - 8
            r = max(abs(cx), abs(cz), (abs(cx) + abs(cz)) / 1.42)
            if r < 2.1:                                   # collar
                c = IRON[2]
                if cx < 0 and cz < 0: c = IRON[3]
                if cx > 0 and cz > 0: c = IRON[1]
            elif r < 3.0:                                 # felloes: grain runs round the wheel
                c = WOOD[2] if rng.random() < 0.65 else rng.choice([WOOD[1], WOOD[3]])
                if abs(cx) < 0.6 or abs(cz) < 0.6:
                    c = WOOD[0]                           # joints between the four quarters
                elif cx < 0 and cz < 0 and rng.random() < 0.5:
                    c = WOOD[3]
            else:                                         # cogs
                c = WOOD[4] if cx + cz < 0 else WOOD[3]
            img.set(x, z, c)
    for x in range(16):
        img.set(x, 14, IRON[2] if x >= 4 else WOOD[3])
        img.set(x, 15, IRON[1] if x >= 4 else WOOD[2])
    for x in (5, 9):
        img.set(x, 14, IRON[4])
    img.save('block/screw_press_gear.png')


def press_plate():
    """The follower (pressing plate) seen from above, u = x and v = z: three oak boards across the press
    with dark seams, an iron hoop round the edge and an iron socket (6..10) where the screw sits. Below
    the top view: row 12 the socket's side, rows 13-14 the plate's side (iron hoop over oak)."""
    img = Img(fill=WOOD[2])
    rng = random.Random(59)
    grain_rows(img, rng, 4, 11, 4, 11)
    for x in range(4, 12):
        img.set(x, 6, WOOD[0]); img.set(x, 9, WOOD[0])    # board seams
        img.set(x, 7, WOOD[3] if img.get(x, 7) == WOOD[2] else img.get(x, 7))
    # hoop: the outermost texel ring of the 8-px octagon
    for z in range(4, 12):
        for x in range(4, 12):
            cx, cz = x + 0.5 - 8, z + 0.5 - 8
            if abs(cx) > 3 or abs(cz) > 3 or abs(cx) + abs(cz) > 6:
                img.set(x, z, IRON[2] if cx + cz < 0 else IRON[1])
            if abs(cx) > 3 and abs(cz) > 2 or abs(cz) > 3 and abs(cx) > 2:
                img.set(x, z, IRON[1])
    img.set(4, 7, IRON[3]); img.set(7, 4, IRON[3]); img.set(5, 5, IRON[3])
    # socket
    img.rect(6, 6, 9, 9, IRON[2])
    img.set(6, 6, IRON[4]); img.set(7, 6, IRON[3]); img.set(6, 7, IRON[3])
    img.set(9, 9, IRON[0]); img.set(8, 9, IRON[1]); img.set(9, 8, IRON[1])
    # sides
    for x in range(16):
        img.set(x, 12, IRON[2])
        img.set(x, 13, IRON[3] if x % 4 else IRON[4])
        img.set(x, 14, WOOD[2] if rng.random() < 0.7 else WOOD[1])
        img.set(x, 15, WOOD[0])
    img.save('block/screw_press_plate.png')


# ---------------------------------------------------------------- items

def item_seed_oil():
    """A corked flask of golden seed oil (original drawing): round body, short neck, oil to two thirds."""
    G = ramp('26343a', '6d878e', 'a7c1c4', 'e4f1f1')   # outline, glass, glass light, glint
    CORK = ramp('5b3a1e', '8a5f34', 'b88a55')
    img = Img()
    body = {5: (6, 9), 6: (5, 10), 7: (4, 11), 8: (3, 12), 9: (3, 12), 10: (3, 12), 11: (3, 12), 12: (3, 12),
            13: (4, 11), 14: (5, 10)}
    for y, (a, b) in body.items():
        for x in range(a, b + 1):
            img.set(x, y, G[1])
    for y in (3, 4):
        img.set(7, y, G[1]); img.set(8, y, G[1])
    # oil, rows 9-14, with its lit surface line
    for y in range(9, 15):
        a, b = body[y]
        for x in range(a, b + 1):
            img.set(x, y, OIL[2])
    a, b = body[9]
    for x in range(a, b + 1):
        img.set(x, 9, OIL[4])
    for y in range(10, 15):
        a, b = body[y]
        img.set(a, y, OIL[3]); img.set(b, y, OIL[1])
        if y >= 12:
            img.set(b - 1, y, OIL[1])
    img.set(9, 13, OIL[1]); img.set(8, 14, OIL[1]); img.set(9, 14, OIL[1])
    img.set(5, 10, OIL[4])
    # outline all round
    shape = [(x, y) for y in range(16) for x in range(16) if img.get(x, y) != CLEAR]
    for x, y in shape:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, ny = x + dx, y + dy
            if 0 <= nx < 16 and 0 <= ny < 16 and img.get(nx, ny) == CLEAR and ny > 2:
                img.set(nx, ny, G[0])
    # glass light on the left shoulder, a glint
    img.set(5, 7, G[2]); img.set(4, 8, G[2]); img.set(5, 6, G[3]); img.set(7, 4, G[2])
    # cork
    img.rect(6, 0, 9, 2, CORK[1]); img.set(6, 0, CORK[2]); img.set(7, 0, CORK[2]); img.set(6, 1, CORK[2])
    img.set(9, 1, CORK[0]); img.set(9, 2, CORK[0]); img.set(8, 2, CORK[0])
    img.save('item/seed_oil.png')


def item_press_cake():
    """A round cake of pressed seed meal seen from a little above: pale top with hull flecks and a light
    front lip, a rim ribbed by the press cloth, outlined like the module's other items."""
    T = ramp('3f2b14', '6b4a24', '8c6634', 'a9824a', 'c9a46a')
    img = Img()
    rng = random.Random(53)
    top = {3: (5, 10), 4: (3, 12), 5: (2, 13), 6: (2, 13), 7: (2, 13), 8: (3, 12), 9: (5, 10)}
    side = {8: (2, 13), 9: (2, 13), 10: (2, 13), 11: (2, 13), 12: (3, 12), 13: (5, 10)}
    for y, (a, b) in side.items():
        for x in range(a, b + 1):
            img.set(x, y, T[2] if x % 2 == 0 else T[1])
    for y, (a, b) in top.items():
        for x in range(a, b + 1):
            img.set(x, y, T[3])
    for x in range(3, 13):                              # front lip of the top surface
        img.set(x, 8 if x in (3, 4, 11, 12) else 9, T[4])
    for x in range(5, 11):
        img.set(x, 9, T[4])
    for (x, y) in ((4, 4), (5, 4), (3, 5), (6, 3), (7, 3)):
        img.set(x, y, T[4])
    for y, (a, b) in top.items():
        for x in range(a, b + 1):
            if img.get(x, y) == T[3] and rng.random() < 0.2:
                img.set(x, y, T[2])
    for (x, y) in ((8, 5), (10, 6), (6, 7)):
        img.set(x, y, T[1])
    for y in range(10, 14):                             # shade the right of the rim
        a, b = side[y]
        img.set(b, y, T[0]); img.set(b - 1, y, T[1])
    shape = [(x, y) for y in range(16) for x in range(16) if img.get(x, y) != CLEAR]
    for x, y in shape:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, ny = x + dx, y + dy
            if 0 <= nx < 16 and 0 <= ny < 16 and img.get(nx, ny) == CLEAR:
                img.set(nx, ny, T[0])
    img.save('item/press_cake.png')


# ---------------------------------------------------------------- press screen: the vessel ghost

def press_screen_ghost():
    """Redraws only the 16x16 interior of the vessel slot (44,48): a clear bottle silhouette in the slot's
    shadow tone, like the inventory's own empty-slot hints."""
    path = os.path.join(ROOT, 'gui', 'container', 'screw_press.png')
    img = read_png(path)
    x0, y0 = 44, 48
    bg = img.get(x0 + 2, y0 + 14)
    dark = tuple(max(0, int(v * 0.78)) for v in bg[:3]) + (255,)
    light = tuple(min(255, int(v * 1.07)) for v in bg[:3]) + (255,)
    for y in range(16):
        for x in range(16):
            img.set(x0 + x, y0 + y, bg)
    shape = {2: (6, 9), 3: (7, 8), 4: (7, 8), 5: (6, 9), 6: (5, 10), 7: (4, 11), 8: (3, 12), 9: (3, 12),
             10: (3, 12), 11: (3, 12), 12: (3, 12), 13: (4, 11), 14: (5, 10)}
    for y, (a, b) in shape.items():
        for x in range(a, b + 1):
            img.set(x0 + x, y0 + y, dark)
    # a lighter lower edge so it reads as pressed into the slot
    for y, (a, b) in shape.items():
        img.set(x0 + b + 1, y0 + y, light)
    for x in range(6, 10):
        img.set(x0 + x, y0 + 15, light)
    img.save('gui/container/screw_press.png')


if __name__ == '__main__':
    belt_surface(); belt_frame()
    chute_boards(); chute_inside()
    gauge_dial(); gauge_needle()
    press_frame(); press_basin(); press_oil(); press_thread(); press_gear(); press_plate()
    item_seed_oil(); item_press_cake()
    press_screen_ghost()
    print('painted')
