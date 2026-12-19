#!/usr/bin/env python3
"""Draws the citrine textures (original pixel art, MIT like the rest of the repository).

Writes three 16x16 RGBA PNGs into terra/src/main/resources/assets/jonacraft_terra/textures/:
  block/citrine_crystal.png  facet strips mapped onto the cluster models (see models/block/*citrine_cluster.json)
  block/citrine_block.png    a gem-cut tile: four facets around a bright table, bevelled edge
  item/citrine_shard.png     a single shard with a lit and a shaded facet and a dark outline

Standard library only. Optional: --preview DIR also writes 16x enlarged copies for inspection.
Run from the repository root: python3 terra/tools/crystals/gen_citrine.py
"""
import math
import os
import struct
import sys
import zlib

# Warm golden ramp, darkest to brightest. Index 0 is the outline colour of the item icon.
RAMP = [
    (0x3D, 0x17, 0x02),
    (0x7C, 0x2E, 0x05),
    (0xA9, 0x47, 0x0A),
    (0xD2, 0x6A, 0x12),
    (0xEC, 0x92, 0x1F),
    (0xF7, 0xB9, 0x3B),
    (0xFF, 0xD9, 0x6E),
    (0xFF, 0xF3, 0xC4),
]
OUT = "terra/src/main/resources/assets/jonacraft_terra/textures/"


def colour(index, alpha=255):
    r, g, b = RAMP[max(0, min(len(RAMP) - 1, index))]
    return (r, g, b, alpha)


def write_png(path, pixels, scale=1):
    height = len(pixels) * scale
    width = len(pixels[0]) * scale
    raw = bytearray()
    for row in pixels:
        line = bytearray([0])
        for px in row:
            line += bytes(px) * scale
        for _ in range(scale):
            raw += line
    def chunk(kind, data):
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(bytes(raw), 9)) + chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(png)


def crystal_strips():
    """Facet strips. Shaft sides use rows (12 - h) .. 12, so every crystal has the same dark base at row 11
    and taller crystals reach the brighter rows; tips use rows 0..3, flat terminations the 8..11 block."""
    row_ramp = [6, 6, 5, 5, 5, 5, 4, 4, 4, 4, 3, 3, 3, 2, 2, 2]
    img = [[colour(3) for _ in range(16)] for _ in range(16)]
    for y in range(16):
        base = row_ramp[y]
        # Lit facet, columns 0-3: bright leading edge, plain body, darker trailing edge.
        img[y][0] = colour(base + 1)
        img[y][1] = colour(base)
        img[y][2] = colour(base)
        img[y][3] = colour(base - 1)
        # Shaded facet, columns 4-7, with a pale internal streak.
        img[y][4] = colour(base - 1)
        img[y][5] = colour(base if 3 <= y <= 8 else base - 1)
        img[y][6] = colour(base - 1)
        img[y][7] = colour(base - 2)
    img[4][0] = colour(7)
    img[7][1] = colour(6)
    img[5][5] = colour(6)
    # Tip tops (u 8-11, v 0-3): bright with a white-gold glint.
    for y in range(4):
        for x in range(8, 12):
            img[y][x] = colour(6)
    img[1][9] = colour(7)
    img[1][10] = colour(7)
    img[2][9] = colour(7)
    # Flat terminations (u 8-11, v 4-7): pale ring, bright centre.
    for y in range(4, 8):
        for x in range(8, 12):
            edge = y in (4, 7) or x in (8, 11)
            img[y][x] = colour(5 if edge else 6)
    # Tip sides (u 12-15): lit rows 0-1, shaded rows 2-3.
    for x in range(12, 16):
        img[0][x] = colour(7 if x == 12 else 6)
        img[1][x] = colour(6 if x == 12 else 5)
        img[2][x] = colour(5 if x == 12 else 4)
        img[3][x] = colour(4 if x == 12 else 3)
    # Spare area (u 8-15, v 8-15, also used by break particles): diagonal facets.
    for y in range(8, 16):
        for x in range(8, 16):
            d = (x - 8) - (y - 8)
            img[y][x] = colour(6 if d == 0 else 5 if d > 2 else 4 if d > 0 else 3 if d > -3 else 2)
    return img


# Columns of the block texture: (width, fracture row, tone offset). Widths add up to 16; every column runs
# through the tile top to bottom, so tiles join in both directions.
COLUMNS = [(4, 5, 1), (3, 12, -1), (5, 2, 0), (4, 9, -1)]


def gem_block():
    """Packed crystal columns standing upright, like a polished geode wall: each column has a lit left edge,
    a lighter and a darker face, a dark right seam and one fracture (dark line over a bright one)."""
    img = [[None] * 16 for _ in range(16)]
    x0 = 0
    for width, fracture, tone in COLUMNS:
        for dx in range(width):
            x = x0 + dx
            # The fracture is the pointed tip of the crystal below it: highest in the middle of the column.
            peak = fracture - min(dx, width - 1 - dx)
            for y in range(16):
                # Gentle vertical gradient that restarts at the tip: brighter just below it.
                since = (y - peak) % 16
                gradient = 1 if since < 4 else 0 if since < 10 else -1
                if dx == 0:
                    c = 6
                elif dx == width - 1:
                    c = 2
                elif dx <= (width - 1) // 2:
                    c = 5
                else:
                    c = 4
                c += tone + (gradient if 0 < dx < width - 1 else 0)
                if y == (peak - 1) % 16:
                    c = 1
                elif y == peak % 16 and 0 < dx < width - 1:
                    c = 7 if dx == 1 else 6
                img[y][x] = colour(max(1, min(7, c)))
        x0 += width
    for x, y in ((1, 7), (9, 4), (13, 13)):
        img[y][x] = colour(7)
    return img


def shard_icon():
    """A single prism drawn on the diagonal x + y = 15: lit facet above the ridge, shaded below, pointed tip
    at the upper right, flat cut at the lower left, dark outline."""
    img = [[(0, 0, 0, 0)] * 16 for _ in range(16)]
    shape = {}
    for side in range(-2, 3):
        for t in range(-10, 13):
            if (15 + side + t) % 2:
                continue
            x, y = (15 + side + t) // 2, (15 + side - t) // 2
            top = 11 - abs(side) * 2 if abs(side) < 2 else 6
            bottom = -8 + abs(side) * 2 if abs(side) < 2 else -5
            if t > top or t < bottom or not (0 <= x < 16 and 0 <= y < 16):
                continue
            tip = t > 4
            if side <= -2:
                c = 5
            elif side == -1:
                c = 6 if t > -4 else 5
            elif side == 0:
                c = 7 if tip else 6
            elif side == 1:
                c = 4 if tip else 3
            else:
                c = 2
            shape[(x, y)] = c
    for (x, y), c in shape.items():
        img[y][x] = colour(c)
    for y in range(16):
        for x in range(16):
            if (x, y) not in shape and any((x + ox, y + oy) in shape for ox, oy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                img[y][x] = colour(0)
    return img


def main():
    preview = None
    if "--preview" in sys.argv:
        preview = sys.argv[sys.argv.index("--preview") + 1]
    images = {
        "block/citrine_crystal": crystal_strips(),
        "block/citrine_block": gem_block(),
        "item/citrine_shard": shard_icon(),
    }
    for name, img in images.items():
        write_png(OUT + name + ".png", img)
        if preview:
            write_png(os.path.join(preview, name.replace("/", "_") + "_x16.png"), img, 16)
    if preview:
        tiled = [[gem_block()[y % 16][x % 16] for x in range(48)] for y in range(48)]
        write_png(os.path.join(preview, "citrine_block_tiled_x8.png"), tiled, 8)


if __name__ == "__main__":
    main()
