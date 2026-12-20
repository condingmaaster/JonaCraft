#!/usr/bin/env python3
"""Compares two block dumps of /jonacraft_terra blockdump position by position (standard library only).

Usage: blockdiff.py <dirA> <dirB> [--detail <file>]

Each directory holds blockdump.bin.gz and blockdump-palette.txt from one run (same build, so the same state ids).
Prints the chunks and blocks that differ, the differing positions by namespace of the block states involved
("mod blocks differing" counts every position where either run has a jonacraft_* block), the most frequent
block changes, and the water changes. With --detail, every differing mod block and water block is listed with its
chunk-local position, the distance to the nearest chunk border, the block it hangs on (for blocks with a facing)
in both runs and the number of other differing blocks within 2 blocks.
"""
import gzip
import re
import struct
import sys
from array import array
from collections import Counter, defaultdict
from pathlib import Path

MAGIC = 0x4A434244
NAME = re.compile(r"Block\{([^}]*)\}(\[.*\])?")
FACING = re.compile(r"facing=(\w+)")
STEP = {"up": (0, 1, 0), "down": (0, -1, 0), "north": (0, 0, -1), "south": (0, 0, 1),
        "east": (1, 0, 0), "west": (-1, 0, 0)}


class Dump:
    def __init__(self, folder):
        folder = Path(folder)
        self.palette = {}
        for line in (folder / "blockdump-palette.txt").read_text().splitlines():
            ident, _, state = line.partition(" ")
            self.palette[int(ident)] = state
        with gzip.open(folder / "blockdump.bin.gz", "rb") as f:
            data = f.read()
        magic, version, self.min_section, self.sections, count = struct.unpack_from(">5i", data, 0)
        if magic != MAGIC or version != 1:
            raise SystemExit(f"{folder}: not a version 1 block dump")
        self.chunk_bytes = self.sections * 4096 * 4
        self.chunks = {}
        offset = 20
        for _ in range(count):
            cx, cz = struct.unpack_from(">2i", data, offset)
            offset += 8
            self.chunks[(cx, cz)] = data[offset:offset + self.chunk_bytes]
            offset += self.chunk_bytes
        self._decoded = {}

    def section(self, key, s):
        cached = self._decoded.get((key, s))
        if cached is None:
            raw = self.chunks[key][s * 16384:(s + 1) * 16384]
            cached = array("i")
            cached.frombytes(raw)
            if sys.byteorder == "little":
                cached.byteswap()
            self._decoded[(key, s)] = cached
        return cached

    def state(self, x, y, z):
        key = (x >> 4, z >> 4)
        s = (y >> 4) - self.min_section
        if key not in self.chunks or not 0 <= s < self.sections:
            return None
        return self.palette[self.section(key, s)[((y & 15) << 8) | ((z & 15) << 4) | (x & 15)]]


def namespace(state):
    m = NAME.match(state or "")
    return m.group(1).split(":")[0] if m else "?"


def block(state):
    m = NAME.match(state or "")
    return m.group(1) if m else str(state)


def is_mod(state):
    return namespace(state).startswith("jonacraft")


def is_water(state):
    return state is not None and (block(state) == "minecraft:water" or "waterlogged=true" in state)


def main():
    args = sys.argv[1:]
    detail = None
    if "--detail" in args:
        i = args.index("--detail")
        detail = Path(args[i + 1])
        del args[i:i + 2]
    a, b = Dump(args[0]), Dump(args[1])
    if (a.min_section, a.sections) != (b.min_section, b.sections):
        raise SystemExit("dumps have different heights")
    common = sorted(set(a.chunks) & set(b.chunks))
    # Numeric state ids are not stable between two server starts: the JonaCraft modules may register their blocks
    # in another order (seen: every jonacraft_terra id shifted by 780). So states are compared by name; equal
    # bytes count as equal only where every id in them names the same state in both runs.
    stable = {i for i, name in a.palette.items() if b.palette.get(i) == name}
    shifted = len(set(a.palette.values()) & set(b.palette.values())) - len(stable)
    diffs = []
    for key in common:
        for s in range(a.sections):
            lo, hi = s * 16384, (s + 1) * 16384
            sa, sb = a.section(key, s), b.section(key, s)
            if a.chunks[key][lo:hi] == b.chunks[key][lo:hi] and set(sa) <= stable:
                continue
            y0 = (a.min_section + s) * 16
            pa, pb = a.palette, b.palette
            for i in range(4096):
                if sa[i] != sb[i] or sa[i] not in stable:
                    if pa[sa[i]] == pb[sb[i]]:
                        continue
                    diffs.append((key[0] * 16 + (i & 15), y0 + (i >> 8), key[1] * 16 + ((i >> 4) & 15),
                                  a.palette[sa[i]], b.palette[sb[i]]))
    chunks = defaultdict(int)
    by_namespace = Counter()
    changes = Counter()
    mod, water = [], []
    for x, y, z, sa, sb in diffs:
        chunks[(x >> 4, z >> 4)] += 1
        for ns in sorted({namespace(sa), namespace(sb)}):
            by_namespace[ns] += 1
        changes[f"{block(sa)} -> {block(sb)}"] += 1
        if is_mod(sa) or is_mod(sb):
            mod.append((x, y, z, sa, sb))
        if is_water(sa) or is_water(sb):
            water.append((x, y, z, sa, sb))
    mod_chunks = {(x >> 4, z >> 4) for x, y, z, _, _ in mod}
    water_chunks = {(x >> 4, z >> 4) for x, y, z, _, _ in water}
    print(f"chunks compared: {len(common)} (only in A: {len(set(a.chunks) - set(b.chunks))},"
          f" only in B: {len(set(b.chunks) - set(a.chunks))})")
    print(f"state ids that name another state in the other run (compared by name): {shifted}")
    print(f"chunks differing: {len(chunks)}")
    print(f"blocks differing: {len(diffs)}")
    print(f"mod blocks differing: {len(mod)} in {len(mod_chunks)} chunks")
    print(f"vanilla-only blocks differing: {len(diffs) - len(mod)}")
    print(f"water blocks differing: {len(water)} in {len(water_chunks)} chunks")
    print("by namespace (a position counts once for each namespace among its two states): "
          + ", ".join(f"{ns} {n}" for ns, n in by_namespace.most_common()))
    print("most frequent changes A -> B:")
    for change, n in changes.most_common(25):
        print(f"  {n:7d}  {change}")
    if detail is not None:
        near = defaultdict(int)
        cells = {(x, y, z) for x, y, z, _, _ in diffs}

        def neighbours(x, y, z):
            n = 0
            for dx in range(-2, 3):
                for dy in range(-2, 3):
                    for dz in range(-2, 3):
                        if (dx or dy or dz) and (x + dx, y + dy, z + dz) in cells:
                            n += 1
            return n

        def support(dump, x, y, z, state):
            m = FACING.search(state or "")
            if not m or m.group(1) not in STEP:
                return "-"
            dx, dy, dz = STEP[m.group(1)]
            return block(dump.state(x - dx, y - dy, z - dz))

        with open(detail, "w") as out:
            for title, rows in (("mod", mod), ("water", water)):
                out.write(f"# {title}: x y z | chunk-local x z | border distance | A state | B state | support A |"
                          f" support B | other differing blocks within 2\n")
                for x, y, z, sa, sb in rows:
                    lx, lz = x & 15, z & 15
                    border = min(lx, lz, 15 - lx, 15 - lz)
                    sup_a = support(a, x, y, z, sa if is_mod(sa) else sb)
                    sup_b = support(b, x, y, z, sa if is_mod(sa) else sb)
                    out.write(f"{x} {y} {z} | {lx} {lz} | {border} | {sa} | {sb} | {sup_a} | {sup_b} |"
                              f" {neighbours(x, y, z)}\n")
        print(f"detail: {detail}")


if __name__ == "__main__":
    main()
