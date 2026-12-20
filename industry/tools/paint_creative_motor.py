#!/usr/bin/env python3
"""Paints the two textures of the creative test motor and writes its blockstate and models.

Provenance script: every pixel is placed by the code below (no source images, no third-party art). Standard
library only. Run from the repository root:

    python3 industry/tools/paint_creative_motor.py

The motor is a test device, deliberately unlike the wooden machines: a plain iron case with a yellow and
black warning band, a lightning-bolt plate and vent slots, so nobody takes it for part of the survival
progression. It is not a placeholder for a later engine.

Model, authored along Y (the blockstate lays it over for the other axes): still a closed 16 px block (it is an
opaque full block in the game, so no face may open up), but each end carries a 2 px deep recess with a brass
coupling flange standing in it, so it has a visible output. Body 2..14, an end plate of four boxes at each
end round a 8 x 8 px hole, the floor of the hole is the body's end face, the flange a 6 x 6 px box 1.5 px high.
Side textures are one continuous panel (the three boxes of a side take consecutive rows); the end texture is a
plan (u = x, v = z).
"""
import json, os, struct, sys, zlib

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import build_machine_models as bm

BASE = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets',
                    'jonacraft_industry')

def hexc(s):
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), 255)

IRON = [hexc(x) for x in ('2a2d33', '444952', '666d78', '8d95a1', 'b9c0ca')]
WARN_Y = hexc('d9a81e')
WARN_K = hexc('1d1a14')
BRASS = [hexc(x) for x in ('4f3a14', '7a5a1e', 'a37b2c', 'c99f45', 'e8c770')]

# hole in the end plates and the flange standing in it
HOLE = (4, 12)
FLANGE = (5, 11)


def save(pixels, name):
    raw = b''.join(b'\x00' + b''.join(bytes(p) for p in row) for row in pixels)
    def chunk(tag, data):
        body = tag + data
        return struct.pack('>I', len(data)) + body + struct.pack('>I', zlib.crc32(body) & 0xffffffff)
    png = (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', 16, 16, 8, 6, 0, 0, 0))
           + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))
    with open(os.path.join(BASE, 'textures', 'block', name), 'wb') as f:
        f.write(png)


BOLT = ('..##',
        '.##.',
        '####',
        '.##.',
        '##..')


def side():
    """One panel: bevelled edge, a lightning-bolt plate on top, a diagonal warning band across the middle,
    three vent slots below, rivets in the corners. Light from the top left."""
    img = [[IRON[2]] * 16 for _ in range(16)]
    for i in range(16):
        img[0][i] = img[i][0] = IRON[3]
        img[15][i] = img[i][15] = IRON[0]
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
        img[y][x] = IRON[4]
        img[y + 1][x + 1] = IRON[1]
    # the bolt plate: a dark inset 6 x 6 with the yellow bolt on it
    for y in range(1, 7):
        for x in range(5, 11):
            img[y][x] = IRON[0] if (y in (1,) or x == 5) else IRON[1]
    for dy, row in enumerate(BOLT):
        for dx, ch in enumerate(row):
            if ch == '#':
                img[2 + dy][6 + dx] = WARN_Y
    # warning band rows 7..10 with a dark rule above and a lit rule below
    for x in range(1, 15):
        img[7][x] = IRON[0]
        img[12][x] = IRON[3]
    for y in range(8, 12):
        for x in range(1, 15):
            img[y][x] = WARN_Y if ((x + y) // 2) % 2 == 0 else WARN_K
    # a vent slot with a lit lip under it
    for x in range(4, 12):
        img[13][x] = IRON[0]
        img[14][x] = IRON[3]
    return img


def end():
    """Plan of an end: the rim plate with bevel and four bolts, the dark floor of the hole and the brass flange
    (its top at 5..11 with a dark socket in the middle; its side takes the first rows of the same region)."""
    img = [[IRON[2]] * 16 for _ in range(16)]
    for i in range(16):
        img[0][i] = img[i][0] = IRON[3]
        img[15][i] = img[i][15] = IRON[0]
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
        img[y][x] = IRON[4]
        img[y + 1][x + 1] = IRON[1]
    h0, h1 = HOLE
    for y in range(h0 - 1, h1 + 1):                     # inner edge of the rim: dark above and left, lit below and right
        for x in range(h0 - 1, h1 + 1):
            if h0 <= x < h1 and h0 <= y < h1:
                img[y][x] = IRON[0]                     # the floor of the hole
            elif y == h0 - 1 or x == h0 - 1:
                img[y][x] = IRON[1]
            else:
                img[y][x] = IRON[3]
    f0, f1 = FLANGE
    for y in range(f0, f1):
        for x in range(f0, f1):
            c = BRASS[2]
            if y == f0 or x == f0:
                c = BRASS[4]
            elif y == f1 - 1 or x == f1 - 1:
                c = BRASS[1]
            elif y == f0 + 1 or x == f0 + 1:
                c = BRASS[3]
            elif y == f1 - 2 or x == f1 - 2:
                c = BRASS[2]
            img[y][x] = c
    for y in (7, 8):                                    # the socket in the middle
        for x in (7, 8):
            img[y][x] = IRON[0]
    img[7][7] = IRON[1]
    return img


def models():
    wall = ('side', [0, 13, 8, 15])                     # inner wall of the hole: dark lower rows of the panel
    els = [bm.box('body', [0, 2, 0], [16, 14, 16], {
        'north': ('side', None, {'cullface': 'north'}), 'south': ('side', None, {'cullface': 'south'}),
        'west': ('side', None, {'cullface': 'west'}), 'east': ('side', None, {'cullface': 'east'}),
        'up': ('end', [0, 0, 16, 16]), 'down': ('end', [0, 0, 16, 16])})]
    h0, h1 = HOLE
    for end_name, y0, y1, face, sign in (('top', 14, 16, 'up', 1), ('bottom', 0, 2, 'down', -1)):
        def strip(name, a, b, inner):
            faces = {'north': ('side', None, {'cullface': 'north'}) if a[2] == 0 else None,
                     'south': ('side', None, {'cullface': 'south'}) if b[2] == 16 else None,
                     'west': ('side', None, {'cullface': 'west'}) if a[0] == 0 else None,
                     'east': ('side', None, {'cullface': 'east'}) if b[0] == 16 else None}
            faces = {d: spec for d, spec in faces.items() if spec}
            faces[face] = ('end', [a[0], a[2], b[0], b[2]], {'cullface': face})
            if inner:
                uvw = b[2] - a[2] if inner in ('east', 'west') else b[0] - a[0]
                faces[inner] = ('side', [0, 13, uvw, 15])
            return bm.box('%s_%s' % (end_name, name), a, b, faces)
        els.append(strip('north', [0, y0, 0], [16, y1, h0], 'south'))
        els.append(strip('south', [0, y0, h1], [16, y1, 16], 'north'))
        els.append(strip('west', [0, y0, h0], [h0, y1, h1], 'east'))
        els.append(strip('east', [h1, y0, h0], [16, y1, h1], 'west'))
        f0, f1 = FLANGE
        fy0, fy1 = (14, 15.5) if sign > 0 else (0.5, 2)
        side_uv = [f0, f0, f1, f0 + 1.5]
        faces = {d: ('end', side_uv) for d in ('north', 'south', 'west', 'east')}
        faces[face] = ('end', [f0, f0, f1, f1])
        els.append(bm.box('flange_' + end_name, [f0, fy0, f0], [f1, fy1, f1], faces))
    return {'parent': 'minecraft:block/block',
            'textures': {'particle': 'jonacraft_industry:block/creative_motor_side',
                         'end': 'jonacraft_industry:block/creative_motor_end',
                         'side': 'jonacraft_industry:block/creative_motor_side'},
            'elements': els}


def main():
    save(side(), 'creative_motor_side.png')
    save(end(), 'creative_motor_end.png')
    bm.dump('block/creative_motor.json', models())
    with open(os.path.join(BASE, 'models', 'item', 'creative_motor.json'), 'w') as f:
        json.dump({'parent': 'jonacraft_industry:block/creative_motor'}, f, indent=2)
        f.write('\n')
    rotations = {'y': {}, 'z': {'x': 90}, 'x': {'x': 90, 'y': 90}}
    variants = {}
    for axis, rot in rotations.items():
        for setting in range(5):
            entry = {'model': 'jonacraft_industry:block/creative_motor'}
            entry.update(rot)
            variants['axis=%s,setting=%d' % (axis, setting)] = entry
    with open(os.path.join(BASE, 'blockstates', 'creative_motor.json'), 'w') as f:
        json.dump({'variants': variants}, f, indent=2)
        f.write('\n')


if __name__ == '__main__':
    main()
