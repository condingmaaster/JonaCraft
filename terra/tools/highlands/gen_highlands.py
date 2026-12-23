#!/usr/bin/env python3
"""Generates the data files of the JonaCraft "Highlands" world preset (development prototype).

Inputs (both derived offline from the Minecraft 1.21.1 jar, nothing is downloaded):
  1. VANILLA: folder with the jar's data/minecraft/worldgen/ JSON (unzip the merged jar).
  2. DUMP:    text dump of vanilla's built-in overworld biome parameter list, written by DumpOverworldBiomes.java
              (calls OverworldBiomeBuilder.addBiomes, one line per point: biome then 6 min/max pairs and offset,
              quantised by 10000 exactly as Climate stores them).
  3. OUT:     terra/src/main/resources

Usage: python3 -I gen_highlands.py VANILLA_WORLDGEN DUMP OUT
Every tuning knob is a constant below; TERRA.md "Development prototype: Highlands preset" explains them.
"""
import json
import os
import sys

NS = 'jonacraft_terra'
P = NS + ':highlands/'

# World height: vanilla is min_y -64, height 384 (top 319). Highlands: height 448 (top 383).
MIN_Y, HEIGHT = -64, 448
TOP_SLIDE = (336, 352)            # vanilla 240..256: terrain density fades to air between these y levels
# Horizontal stretch of the climate noises (vanilla 0.25 each; smaller = larger landforms).
SCALE = {'continents': 0.16, 'erosion': 0.17, 'ridges': 0.16}
CLIMATE_SCALE = 0.2               # temperature / vegetation (vanilla 0.25): larger biome patches
# Mountain boost: offset' = offset + K * max(0, offset - C). Surface y ~ 128 + 128 * offset, so C = -0.25 is y ~ 96.
BOOST_K, BOOST_C = 1.0, -0.25
JAGGED_MUL = 1.6                  # vanilla peaks' jaggedness times this
VALLEY_FLAT = 0.03                # |ridges| below this counts as the valley floor (flat river plain)
RIVER_HALF = 800                  # river biome band |weirdness| < 0.08 (vanilla 0.05, quantised x10000)

REPLACE = {
    'minecraft:old_growth_spruce_taiga': NS + ':old_growth_redwood',
    'minecraft:old_growth_pine_taiga': NS + ':old_growth_redwood',
    'minecraft:birch_forest': NS + ':maple_wood',
    'minecraft:old_growth_birch_forest': NS + ':maple_wood',
    'minecraft:meadow': NS + ':alpine_meadow',
}

# Floodplain ("Bergtal-Aue"), surface points (depth 0 and 1) only, two parts:
# 1. Mountain valley floors: the valley slice |w| < RIVER_HALF (peaks-and-valleys at its lowest, flattened by
#    VALLEY_FLAT) at the low, mountainous erosion VALLEY_EROSION, inland (VALLEY_CONT), not frozen and not hot
#    (VALLEY_TEMP). Vanilla has no river there but middle biomes; every one of them except VALLEY_KEEP becomes
#    floodplain. Measured on seed 12345: these points lie at y 60-100 with 40-180 blocks of relief within 160 blocks.
# 2. River banks in hilly lowlands: the band RIVER_HALF <= |w| <= FLOOD_HALF beside the river band, inland but not far
#    inland, flat (erosion from FLOOD_EROSION up to the swamp boundary), cold or temperate, where vanilla puts one of
#    the lowland biomes in FLOOD_FROM.
# Boxes are split along the bounds first, which is exact for nearest-match.
FLOODPLAIN = NS + ':valley_floodplain'
VALLEY_EROSION = (-7800, -3750)    # vanilla erosion index 1 (index 0 below -0.78 is the peaks' erosion)
VALLEY_CONT = (-1100, 10000)       # near, mid and far inland
VALLEY_TEMP = (-4500, 5500)        # temperature index 1 to 3: no snowy and no hot biomes
VALLEY_KEEP = {NS + ':old_growth_redwood', NS + ':maple_wood', NS + ':alpine_meadow', 'minecraft:river',
               'minecraft:frozen_river', 'minecraft:swamp', 'minecraft:mangrove_swamp', 'minecraft:stony_shore',
               'minecraft:beach', 'minecraft:mushroom_fields', 'minecraft:desert', 'minecraft:badlands',
               'minecraft:eroded_badlands', 'minecraft:wooded_badlands'}
FLOOD_HALF = 1500
FLOOD_CONT = (-1100, 3000)        # near and mid inland
FLOOD_EROSION = (-2225, 5500)     # flatter half of the erosion range, swamp (erosion >= 0.55) excluded
FLOOD_TEMP = (-4500, 2000)        # cold and temperate
FLOOD_FROM = {'minecraft:plains', 'minecraft:sunflower_plains', 'minecraft:forest', 'minecraft:flower_forest',
              'minecraft:taiga'}


def load(path):
    with open(path, encoding='utf-8') as f:
        return json.load(f)


def write(out, rel, value, compact=False):
    path = os.path.join(out, rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, 'w', encoding='utf-8') as f:
        if compact:
            f.write(value)
        else:
            json.dump(value, f, indent=2)
            f.write('\n')


def rename(value, names):
    """Re-points references to vanilla overworld density functions at ours."""
    if isinstance(value, dict):
        return {k: rename(v, names) for k, v in value.items()}
    if isinstance(value, list):
        return [rename(v, names) for v in value]
    if isinstance(value, str) and value in names:
        return names[value]
    return value


def replace_slide(value):
    if isinstance(value, dict):
        if value.get('type') == 'minecraft:y_clamped_gradient' and value.get('from_y') == 240 and value.get('to_y') == 256:
            return dict(value, from_y=TOP_SLIDE[0], to_y=TOP_SLIDE[1])
        return {k: replace_slide(v) for k, v in value.items()}
    if isinstance(value, list):
        return [replace_slide(v) for v in value]
    return value


def density_functions(vanilla, out):
    df = vanilla + '/density_function/overworld/'
    names = {'minecraft:overworld/' + n: P + n for n in
             ['continents', 'erosion', 'ridges', 'ridges_folded', 'offset', 'factor', 'jaggedness', 'depth',
              'sloped_cheese']}
    files = {}
    for name, scale in SCALE.items():
        value = load(df + name + '.json')
        assert value['argument']['xz_scale'] == 0.25
        value['argument']['xz_scale'] = scale
        files[name] = value
    # Valley floor: |ridges| below VALLEY_FLAT folds to the lowest peaks-and-valleys value (-1).
    widened = {'type': 'minecraft:mul', 'argument1': 1.0 / (1.0 - VALLEY_FLAT), 'argument2': {
        'type': 'minecraft:max', 'argument1': 0.0, 'argument2': {
            'type': 'minecraft:add', 'argument1': -VALLEY_FLAT,
            'argument2': {'type': 'minecraft:abs', 'argument': P + 'ridges'}}}}
    folded = load(df + 'ridges_folded.json')
    inner = folded['argument2']['argument2']['argument']
    assert inner['argument2'] == {'type': 'minecraft:abs', 'argument': 'minecraft:overworld/ridges'}
    inner['argument2'] = widened
    files['ridges_folded'] = {'type': 'minecraft:flat_cache', 'argument': {'type': 'minecraft:cache_2d',
                                                                           'argument': folded}}
    files['offset_vanilla'] = rename(load(df + 'offset.json'), names)
    files['offset'] = {'type': 'minecraft:flat_cache', 'argument': {'type': 'minecraft:cache_2d', 'argument': {
        'type': 'minecraft:add', 'argument1': P + 'offset_vanilla', 'argument2': {
            'type': 'minecraft:mul', 'argument1': BOOST_K, 'argument2': {
                'type': 'minecraft:max', 'argument1': 0.0,
                'argument2': {'type': 'minecraft:add', 'argument1': -BOOST_C, 'argument2': P + 'offset_vanilla'}}}}}}
    files['factor'] = rename(load(df + 'factor.json'), names)
    files['jaggedness_vanilla'] = rename(load(df + 'jaggedness.json'), names)
    files['jaggedness'] = {'type': 'minecraft:flat_cache', 'argument': {'type': 'minecraft:cache_2d', 'argument': {
        'type': 'minecraft:mul', 'argument1': JAGGED_MUL, 'argument2': P + 'jaggedness_vanilla'}}}
    # Same slope as vanilla (3 density units per 384 blocks), carried on to the higher ceiling.
    depth = rename(load(df + 'depth.json'), names)
    gradient = depth['argument1']
    assert gradient['from_y'] == -64 and gradient['to_y'] == 320
    top = MIN_Y + HEIGHT
    gradient['to_y'] = top
    gradient['to_value'] = 1.5 - 3.0 * (top - MIN_Y) / 384.0
    files['depth'] = depth
    # Climate (biome) depth: the same gradient, but with the unboosted offset. Deep dark is picked by depth alone
    # (>= about 1.1), and the boosted offset would put it 60-200 blocks higher under every tall range (sculk over a
    # large part of the mountains, 15 ms per chunk of the sculk patch feature); the terrain keeps the boosted depth.
    files['depth_climate'] = json.loads(json.dumps(depth))
    files['depth_climate']['argument2'] = P + 'offset_vanilla'
    files['sloped_cheese'] = rename(load(df + 'sloped_cheese.json'), names)
    for name, value in files.items():
        write(out, 'data/%s/worldgen/density_function/highlands/%s.json' % (NS, name), value)
    return names


def noise_settings(vanilla, out, names):
    settings = load(vanilla + '/noise_settings/overworld.json')
    settings['noise']['height'] = HEIGHT
    router = settings['noise_router']
    for key in ['final_density', 'initial_density_without_jaggedness']:
        router[key] = replace_slide(rename(router[key], names))
    for key in ['continents', 'erosion', 'ridges', 'depth']:
        router[key] = names[router[key]]
    router['depth'] = P + 'depth_climate'
    for key in ['temperature', 'vegetation']:
        assert router[key]['xz_scale'] == 0.25
        router[key]['xz_scale'] = CLIMATE_SCALE
    text = json.dumps(settings)
    assert '"from_y": 240' not in text and 'minecraft:overworld/depth' not in text
    write(out, 'data/%s/worldgen/noise_settings/highlands.json' % NS, settings)
    dim = load(os.path.join(vanilla, '..', 'dimension_type', 'overworld.json'))
    dim['height'] = HEIGHT
    dim['logical_height'] = HEIGHT
    write(out, 'data/%s/dimension_type/highlands.json' % NS, dim)


AXES = ['temperature', 'humidity', 'continentalness', 'erosion', 'depth', 'weirdness']


def biome_points(dump):
    points = []
    with open(dump, encoding='utf-8') as f:
        for line in f:
            parts = line.split()
            biome = REPLACE.get(parts[0], parts[0])
            nums = [int(x) for x in parts[1:]]
            ranges = [[nums[2 * i], nums[2 * i + 1]] for i in range(6)]
            w = ranges[5]
            # Wider river band: vanilla's valley slice is |weirdness| < 0.05; its neighbours start at 0.05.
            w[0] = {-500: -RIVER_HALF, 500: RIVER_HALF}.get(w[0], w[0])
            w[1] = {-500: -RIVER_HALF, 500: RIVER_HALF}.get(w[1], w[1])
            points.append((biome, ranges, nums[12]))
    return points


def split(points, axis, cut):
    out = []
    for biome, ranges, offset in points:
        lo, hi = ranges[axis]
        if lo < cut < hi:
            for span in ([lo, cut], [cut, hi]):
                parts = [list(r) for r in ranges]
                parts[axis] = span
                out.append((biome, parts, offset))
        else:
            out.append((biome, ranges, offset))
    return out


def floodplain(points):
    """Re-labels the floodplain boxes. Returns (points, number of re-labelled boxes)."""
    for axis, cuts in ((5, (-FLOOD_HALF, -RIVER_HALF, RIVER_HALF, FLOOD_HALF)), (2, FLOOD_CONT + VALLEY_CONT),
                       (3, FLOOD_EROSION + VALLEY_EROSION), (0, FLOOD_TEMP + VALLEY_TEMP)):
        for cut in cuts:
            points = split(points, axis, cut)
    out, count = [], 0
    for biome, ranges, offset in points:
        t, c, e, d, w = ranges[0], ranges[2], ranges[3], ranges[4], ranges[5]
        surface = d[0] == d[1] and d[0] in (0, 10000)
        banks = (biome in FLOOD_FROM and surface
                 and (RIVER_HALF <= w[0] and w[1] <= FLOOD_HALF or -FLOOD_HALF <= w[0] and w[1] <= -RIVER_HALF)
                 and FLOOD_CONT[0] <= c[0] and c[1] <= FLOOD_CONT[1]
                 and FLOOD_EROSION[0] <= e[0] and e[1] <= FLOOD_EROSION[1]
                 and FLOOD_TEMP[0] <= t[0] and t[1] <= FLOOD_TEMP[1])
        valley = (biome not in VALLEY_KEEP and biome != FLOODPLAIN and surface
                  and -RIVER_HALF <= w[0] and w[1] <= RIVER_HALF
                  and VALLEY_CONT[0] <= c[0] and c[1] <= VALLEY_CONT[1]
                  and VALLEY_EROSION[0] <= e[0] and e[1] <= VALLEY_EROSION[1]
                  and VALLEY_TEMP[0] <= t[0] and t[1] <= VALLEY_TEMP[1])
        inside = banks or valley
        if inside:
            count += 1
        out.append((FLOODPLAIN if inside else biome, ranges, offset))
    return out, count


def merge(points):
    """Merges points that differ in one axis with touching ranges. Exact: nearest-match distance to a union of
    touching intervals is the minimum of the distances, all other axes being equal."""
    changed = True
    while changed:
        changed = False
        for axis in range(6):
            groups = {}
            for biome, ranges, offset in points:
                key = (biome, offset, tuple(tuple(r) for i, r in enumerate(ranges) if i != axis))
                groups.setdefault(key, []).append(list(ranges[axis]))
            merged = []
            for (biome, offset, others), spans in groups.items():
                spans.sort()
                run = [spans[0]]
                for span in spans[1:]:
                    if span[0] == run[-1][1] or span == run[-1]:
                        run[-1][1] = max(run[-1][1], span[1])
                    else:
                        run.append(span)
                if len(run) < len(spans):
                    changed = True
                for span in run:
                    ranges = [list(r) for r in others]
                    ranges.insert(axis, span)
                    merged.append((biome, ranges, offset))
            points = merged
    return points


def fmt(v):
    return '%g' % (v / 10000.0)


def preset(points, out):
    lines = []
    for biome, ranges, offset in sorted(points, key=lambda p: (p[0], p[1])):
        params = []
        for axis, (lo, hi) in zip(AXES, ranges):
            params.append('"%s":%s' % (axis, fmt(lo) if lo == hi else '[%s,%s]' % (fmt(lo), fmt(hi))))
        params.append('"offset":%s' % fmt(offset))
        lines.append('{"biome":"%s","parameters":{%s}}' % (biome, ','.join(params)))
    overworld = ('{"type":"%s:highlands","generator":{"type":"minecraft:noise","settings":"%s:highlands",'
                 '"biome_source":{"type":"minecraft:multi_noise","biomes":[\n%s\n]}}}') % (NS, NS, ',\n'.join(lines))
    nether = json.dumps({'type': 'minecraft:the_nether', 'generator': {'type': 'minecraft:noise', 'biome_source': {
        'type': 'minecraft:multi_noise', 'preset': 'minecraft:nether'}, 'settings': 'minecraft:nether'}})
    end = json.dumps({'type': 'minecraft:the_end', 'generator': {'type': 'minecraft:noise', 'biome_source': {
        'type': 'minecraft:the_end'}, 'settings': 'minecraft:end'}})
    text = '{"dimensions":{\n"minecraft:overworld":%s,\n"minecraft:the_end":%s,\n"minecraft:the_nether":%s\n}}\n' % (
        overworld, end, nether)
    json.loads(text)
    write(out, 'data/%s/worldgen/world_preset/highlands.json' % NS, text, compact=True)
    return len(lines)


def main():
    vanilla, dump, out = sys.argv[1:4]
    names = density_functions(vanilla, out)
    noise_settings(vanilla, out, names)
    points = biome_points(dump)
    before = len(points)
    points, flooded = floodplain(points)
    print('floodplain boxes %d of %d after splitting' % (flooded, len(points)))
    points = merge(points)
    count = preset(points, out)
    shares = {}
    for biome, _, _ in points:
        shares[biome] = shares.get(biome, 0) + 1
    print('vanilla points %d -> %d after exact merge; biomes %d' % (before, count, len(shares)))


if __name__ == '__main__':
    main()
