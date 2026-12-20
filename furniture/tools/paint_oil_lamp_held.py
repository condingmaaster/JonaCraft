#!/usr/bin/env python3
"""Paints the animated flame strip of the held oil lamp and writes the display transforms of its item models.

Provenance script: every pixel is placed by the code below (no source images, no third-party art). Standard
library only. Run from the repository root:

    python3 furniture/tools/paint_oil_lamp_held.py

Texture: jonacraft_furniture:block/oil_lamp_flame_held, a strip of four 16 x 16 frames. Every frame is the
5 x 7 texel teardrop of the placed lamp (jonacraft_furniture:block/oil_lamp_flame, columns 6-10, rows 1-7, the
region its renderer draws on a 3 x 4.2 px quad), so the held and the placed flame are the same flame: frame 0
is that flame exactly (the script checks it). The body of the flame, the bright core (rows 3-5, an almost white
column inside a yellow body) and the root (red, a blue point at the wick) are the same in every frame; only the
upper three rows move, the way a flame does in a draught: frame 1 leans right, frame 2 leans left, frame 3 is
the short, bright flare (the tip gone, the core one row higher). The sequence in the .mcmeta mixes them
irregularly at 2 ticks a frame so that no two neighbouring frames repeat in an obvious rhythm.

Item models: the six variants and the base model of the lamp inherit the block model's display transforms, made
for a full cube; the lamp is 6 px wide and 13 px tall, so it ends up tiny in the hand and in the slot. This
script gives them their own: in the slot (30 / 225 degrees like every block item) the lamp fills the slot with a
one pixel margin (its projection is 8.5 px wide and 15.5 px tall at scale 1, centred 1.3 px below the model
centre), on the ground and in a frame larger than a cube would be, in the hand a little larger than a cube's
default; the hand rotations stay the vanilla block ones.
"""
import json, os

BASE = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets',
                    'jonacraft_furniture')
TEX = os.path.join(BASE, 'textures', 'block')
MODELS = os.path.join(BASE, 'models', 'item')

COLOURS = {
    't': (0xff, 0xd6, 0x6e, 0xbe),     # pale tip
    'y': (0xff, 0xde, 0x78, 0xff),     # yellow upper body
    'o': (0xff, 0x96, 0x2a, 0xe8),     # orange rim
    'r': (0xff, 0x9c, 0x30, 0x8c),     # thin, partly transparent rim
    'c': (0xff, 0xfa, 0xe2, 0xff),     # the core, almost white
    'Y': (0xff, 0xc4, 0x56, 0xff),     # yellow-orange body
    'R': (0xf0, 0x6e, 0x28, 0x64),     # root
    'b': (0x6e, 0x8c, 0xf0, 0xb9),     # blue point at the wick
}
# 5 columns (texture columns 6..10) x 7 rows (texture rows 1..7)
FRAMES = [
    ('..t..', '.ryr.', '.oyo.', 'rocor', 'oYcYo', 'rYcYr', '.RbR.'),     # 0: the placed lamp's flame
    ('...t.', '..ryr', '..oyo', 'rocor', 'oYcYo', 'rYcYr', '.RbR.'),     # 1: leans right
    ('.t...', 'ryr..', 'oyo..', 'rocor', 'oYcYo', 'rYcYr', '.RbR.'),     # 2: leans left
    ('.....', '..t..', '.rcr.', 'rocor', 'oYcYo', 'rYcYr', '.RbR.'),     # 3: short flare
]
# frame indices, 2 ticks each
SEQUENCE = [0, 1, 0, 2, 3, 0, 1, 3, 2, 0, 3, 1]

LAMP_DISPLAY = {
    'gui': {'rotation': [30, 225, 0], 'translation': [0, 1.2, 0], 'scale': [0.95, 0.95, 0.95]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 4.2, 0], 'scale': [0.4, 0.4, 0.4]},
    'fixed': {'rotation': [0, 0, 0], 'translation': [0, 1.0, 0], 'scale': [0.7, 0.7, 0.7]},
    'thirdperson_righthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.55, 0.55, 0.55]},
    'thirdperson_lefthand': {'rotation': [75, 45, 0], 'translation': [0, 2.5, 0], 'scale': [0.55, 0.55, 0.55]},
    'firstperson_righthand': {'rotation': [0, 45, 0], 'translation': [0, 1.0, 0], 'scale': [0.65, 0.65, 0.65]},
    'firstperson_lefthand': {'rotation': [0, 225, 0], 'translation': [0, 1.0, 0], 'scale': [0.65, 0.65, 0.65]},
}


def read_png(path):
    import struct, zlib
    data = open(path, 'rb').read()
    pos, idat = 8, b''
    while pos < len(data):
        n, tag = struct.unpack('>I4s', data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + n]
        pos += 12 + n
        if tag == b'IHDR':
            w, h = struct.unpack('>II', body[:8])
        elif tag == b'IDAT':
            idat += body
    raw = zlib.decompress(idat)
    stride, prev, rows, p = w * 4, bytearray(w * 4), [], 0
    for _ in range(h):
        f, line = raw[p], bytearray(raw[p + 1:p + 1 + w * 4])
        p += 1 + w * 4
        for i in range(w * 4):
            a = line[i - 4] if i >= 4 else 0
            b = prev[i]
            c = prev[i - 4] if i >= 4 else 0
            if f == 1: line[i] = (line[i] + a) & 255
            elif f == 2: line[i] = (line[i] + b) & 255
            elif f == 3: line[i] = (line[i] + (a + b) // 2) & 255
            elif f == 4:
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                line[i] = (line[i] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        rows.append([tuple(line[x * 4:x * 4 + 4]) for x in range(w)])
        prev = line
    return rows


def write_png(path, rows):
    import struct, zlib
    h, w = len(rows), len(rows[0])
    raw = b''.join(b'\x00' + bytes(v for p in row for v in p) for row in rows)

    def chunk(tag, d):
        b = tag + d
        return struct.pack('>I', len(d)) + b + struct.pack('>I', zlib.crc32(b) & 0xffffffff)
    with open(path, 'wb') as f:
        f.write(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 6, 0, 0, 0))
                + chunk(b'IDAT', zlib.compress(raw, 9)) + chunk(b'IEND', b''))


def frame(index):
    rows = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
    for dy, line in enumerate(FRAMES[index]):
        for dx, ch in enumerate(line):
            if ch != '.':
                rows[1 + dy][6 + dx] = COLOURS[ch]
    return rows


def paint():
    placed = read_png(os.path.join(TEX, 'oil_lamp_flame.png'))
    f0 = frame(0)
    for y in range(1, 8):
        assert placed[y][6:11] == f0[y][6:11], 'frame 0 must be the placed lamp flame (row %d)' % y
    strip = []
    for i in range(4):
        strip += frame(i)
    write_png(os.path.join(TEX, 'oil_lamp_flame_held.png'), strip)
    with open(os.path.join(TEX, 'oil_lamp_flame_held.png.mcmeta'), 'w') as f:
        f.write(json.dumps({'animation': {'frametime': 2, 'frames': SEQUENCE}}, indent=2))


def displays():
    names = ['oil_lamp'] + ['oil_lamp_%s_%d' % (k, n) for k in ('oil', 'lit') for n in (1, 2, 3)]
    for name in names:
        path = os.path.join(MODELS, name + '.json')
        model = json.load(open(path))
        out = {}
        for key, value in model.items():
            if key == 'display':
                continue
            out[key] = value
            if key == 'parent':
                out['display'] = LAMP_DISPLAY       # right after the parent, before textures
        with open(path, 'w') as f:
            f.write(json.dumps(out, indent=2) + '\n')


if __name__ == '__main__':
    paint()
    displays()
    print('painted, display transforms written')
