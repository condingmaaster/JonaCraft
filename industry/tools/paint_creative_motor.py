#!/usr/bin/env python3
"""Paints the two textures of the creative test motor and writes its blockstate and models.

Provenance script: every pixel is placed by the code below (no source images, no third-party art). Standard
library only. Run from the repository root:

    python3 industry/tools/paint_creative_motor.py

The motor is a test device, deliberately unlike the wooden machines: a plain iron case with a yellow and
black warning band, so nobody takes it for part of the survival progression. It is not a placeholder for a
later engine.
"""
import json, os, struct, zlib

BASE = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets',
                    'jonacraft_industry')

def hexc(s):
    return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), 255)

IRON = [hexc(x) for x in ('2a2d33', '444952', '666d78', '8d95a1', 'b9c0ca')]
WARN_Y = hexc('d9a81e')
WARN_K = hexc('1d1a14')
BRASS = [hexc(x) for x in ('4f3a14', '7a5a1e', 'a37b2c', 'c99f45', 'e8c770')]


def save(pixels, name):
    raw = b''.join(b'\x00' + b''.join(bytes(p) for p in row) for row in pixels)
    def chunk(tag, data):
        body = tag + data
        return struct.pack('>I', len(data)) + body + struct.pack('>I', zlib.crc32(body) & 0xffffffff)
    png = (b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', 16, 16, 8, 6, 0, 0, 0))
           + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))
    with open(os.path.join(BASE, 'textures', 'block', name), 'wb') as f:
        f.write(png)


def side():
    """Iron plate with a bevel, rivets in the corners and a diagonal warning band across the middle rows."""
    img = [[IRON[2]] * 16 for _ in range(16)]
    for i in range(16):
        for edge in (0, 15):
            img[edge][i] = IRON[3] if edge == 0 else IRON[0]
            img[i][edge] = IRON[3] if edge == 0 else IRON[0]
    for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
        img[y][x] = IRON[4]
    for y in range(6, 10):
        for x in range(1, 15):
            img[y][x] = WARN_Y if ((x + y) // 2) % 2 == 0 else WARN_K
    return img


def end():
    """The shaft end: an iron face with a brass collar round a dark socket."""
    img = [[IRON[2]] * 16 for _ in range(16)]
    for i in range(16):
        img[0][i] = img[i][0] = IRON[3]
        img[15][i] = img[i][15] = IRON[0]
    for y in range(16):
        for x in range(16):
            d2 = (x - 7.5) ** 2 + (y - 7.5) ** 2
            if d2 <= 4.5 ** 2:
                img[y][x] = BRASS[1] if d2 > 3.5 ** 2 else BRASS[3] if d2 > 2.2 ** 2 else IRON[0]
    return img


save(side(), 'creative_motor_side.png')
save(end(), 'creative_motor_end.png')

model = {
    'parent': 'minecraft:block/cube_column',
    'textures': {
        'particle': 'jonacraft_industry:block/creative_motor_side',
        'end': 'jonacraft_industry:block/creative_motor_end',
        'side': 'jonacraft_industry:block/creative_motor_side',
    },
}
with open(os.path.join(BASE, 'models', 'block', 'creative_motor.json'), 'w') as f:
    json.dump(model, f, indent=2)
    f.write('\n')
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
