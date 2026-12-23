#!/usr/bin/env python3
"""Writes the console scripts for the headless performance scenarios (docs/design/PERFORMANCE.md).

Each script is a list of console commands plus driver directives (see perf_driver.py):
  wait <seconds>        pause
  mark <label>          write a marker line into the result file
  window <label> <sec>  /jonacraft perf start, wait, /tick query, /jonacraft perf report (one measured window)
Everything is deterministic: fixed positions, fixed counts, no randomness.
The perf commands need the measuring hooks, which are off by default; perf_driver.py turns them on
(diagnostics.hooks=true in candidate/run/config/jonacraft/core.properties) before it starts the server.
"""
import sys
from pathlib import Path

WINDOW = 30      # seconds per measured window (600 ticks at 20 TPS)
WARMUP = 15      # seconds after setting up a scene before the first window
REPEATS = 2      # windows per scene in one server run


def windows(label):
    out = [f"wait {WARMUP}"]
    for i in range(1, REPEATS + 1):
        out.append(f"window {label}#{i} {WINDOW}")
    return out


def common():
    return [
        "gamerule doMobSpawning false",
        "gamerule doDaylightCycle false",
        "gamerule doWeatherCycle false",
        "gamerule doPatrolSpawning false",
        "gamerule doTraderSpawning false",
        "time set 18000",
        "weather clear",
        "difficulty normal",
    ]


def land_arena():
    # 40 x 40 walled arena at x 100..139, z 0..39 on the flat world surface (ground y -61).
    cmds = ["forceload add 96 -8 144 48",
            "fill 99 -60 -1 140 -58 -1 stone", "fill 99 -60 40 140 -58 40 stone",
            "fill 99 -60 -1 99 -58 40 stone", "fill 140 -60 -1 140 -58 40 stone"]
    mobs = ([("zombie", 20), ("skeleton", 12), ("spider", 8), ("creeper", 5), ("witch", 3),
             ("pillager", 2), ("vindicator", 2),
             ("cow", 15), ("sheep", 12), ("pig", 8), ("chicken", 8), ("jonacraft_wildlife:deer", 5)])
    i = 0
    for kind, count in mobs:
        for _ in range(count):
            x = 102 + (i % 10) * 4
            z = 2 + (i // 10) * 4
            ident = kind if ":" in kind else "minecraft:" + kind
            cmds.append(f"summon {ident} {x}.5 -60 {z}.5")
            i += 1
    return cmds


def land_clear():
    return ["kill @e[type=!minecraft:player,x=96,y=-70,z=-8,dx=48,dy=40,dz=56]", "forceload remove 96 -8 144 48"]


def fish_pool():
    # 32 x 32 x 7 glass pool at x 200..231, z 0..31; 200 fish on a fixed grid.
    cmds = ["forceload add 192 -8 240 40",
            "fill 199 -61 -1 232 -53 32 glass hollow",
            "fill 200 -60 0 231 -54 31 water"]
    kinds = [("cod", 80), ("salmon", 60), ("tropical_fish", 60)]
    i = 0
    for kind, count in kinds:
        for _ in range(count):
            x = 202 + (i % 14) * 2
            z = 2 + ((i // 14) % 14) * 2
            y = -59 + (i // 196) * 2 + (i % 3)
            cmds.append(f"summon minecraft:{kind} {x}.5 {y} {z}.5")
            i += 1
    return cmds


def fish_clear():
    return ["kill @e[type=!minecraft:player,x=192,y=-70,z=-8,dx=48,dy=40,dz=48]",
            "fill 199 -61 -1 232 -53 32 air", "forceload remove 192 -8 240 40"]


BELT_LINES = 9
BELTS_PER_LINE = 7


def belt_lines():
    """Nine lines, each: water wheel (power 8) -> shaft -> 7 belts -> hand mill, fed by chest -> chute.

    63 belts, 9 mills, 9 wheels, 9 shafts, 9 chutes, 9 chests in total. Lines run along +z at x = 300 + 8 i.
    """
    cmds = ["forceload add 288 -16 384 32"]
    for line in range(BELT_LINES):
        x = 300 + 8 * line
        # Channel one block above the ground under the wheel: source at x-3, flowing east; stone walls.
        cmds.append(f"fill {x - 4} -60 -1 {x + 4} -60 -1 stone")
        cmds.append(f"fill {x - 4} -60 1 {x + 4} -60 1 stone")
        cmds.append(f"setblock {x - 4} -60 0 stone")
        cmds.append(f"setblock {x + 4} -60 0 stone")
        cmds.append(f"setblock {x - 3} -60 0 water")
        for k, dx in enumerate(range(-2, 4)):
            cmds.append(f"setblock {x + dx} -60 0 water[level={k + 1}]")
        cmds.append(f"setblock {x} -58 0 jonacraft_industry:water_wheel[axis=z]")
        cmds.append(f"setblock {x} -58 1 jonacraft_industry:shaft[axis=z]")
        for z in range(2, 2 + BELTS_PER_LINE):
            cmds.append(f"setblock {x} -58 {z} jonacraft_industry:belt[facing=south,slope=flat]")
        cmds.append(f"setblock {x} -58 {2 + BELTS_PER_LINE} jonacraft_industry:hand_mill[facing=east]")
        cmds.append(f"setblock {x} -57 2 jonacraft_industry:chute[facing=down]")
        cmds.append(f"setblock {x} -56 2 minecraft:chest{{Items:[{{Slot:0b,id:\"minecraft:wheat\",count:64}},"
                    f"{{Slot:1b,id:\"minecraft:wheat\",count:64}},{{Slot:2b,id:\"minecraft:wheat\",count:64}}]}}")
    return cmds


def belt_clear():
    return ["fill 290 -61 -2 370 -54 14 air", "fill 290 -61 -2 370 -61 14 grass_block",
            "kill @e[type=minecraft:item]", "forceload remove 288 -16 384 32"]


def flat_script(fish_tiers=True):
    s = ["mark start"] + common()
    s += ["mark idle", "wait 20"] + windows("idle")
    s += ["mark land100"] + land_arena() + windows("land100") + land_clear()
    s += ["mark fish200"] + fish_pool()
    if fish_tiers:
        s += ["jonacraft_wildlife fishtier active"] + windows("fish200-active")
        s += ["jonacraft_wildlife fishtier far"] + windows("fish200-far")
        s += ["jonacraft_wildlife fishtier auto"]
    else:
        s += windows("fish200")
    s += fish_clear()
    s += ["mark belts"] + belt_lines() + windows("belts63") + belt_clear()
    s += ["mark end", "stop"]
    return s


def worldgen_script(label):
    # Fixed 16 x 16 chunk region (256 chunks = the forceload maximum; chunk x -71..-56, z -13..2) around block
    # -1000/-80, the reference stream region of seed 12345.
    # The digest compares blocks after generation, so nothing else may change blocks in the forceloaded region:
    # no random ticks (grass, leaves, crops), no fire, no mob griefing (sheep eating grass).
    freeze = ["gamerule randomTickSpeed 0", "gamerule doFireTick false", "gamerule mobGriefing false"]
    s = ["mark start"] + common() + freeze + ["wait 20", "jonacraft perf start", f"mark gen-{label}",
                                      "forceload add -1136 -208 -881 47"]
    s += ["genwait 240", "tick query", "jonacraft perf report", "jonacraft perf digest -1136 -208 -881 47 detail",
          "forceload remove -1136 -208 -881 47", "mark end", "stop"]
    return s


def determinism_script():
    """One run of the two-world comparison (determinism.py): the worldgen region, then a block dump of it for
    blockdiff.py, the citrine census and the stream reference numbers of region A. The dump comes before
    streamcheck, which schedules fluid ticks."""
    freeze = ["gamerule randomTickSpeed 0", "gamerule doFireTick false", "gamerule mobGriefing false"]
    s = ["mark start"] + common() + freeze + ["wait 20", "jonacraft perf start", "mark gen-determinism",
                                      "forceload add -1136 -208 -881 47"]
    s += ["genwait 240", "jonacraft perf report", "jonacraft perf digest -1136 -208 -881 47 detail",
          "jonacraft_terra blockdump -1136 -208 -881 47", "wait 10",
          "execute positioned -1000 0 -80 run jonacraft_terra crystals 8",
          "execute positioned -1000 100 -80 run jonacraft_terra streams 256",
          "execute positioned -1000 100 -80 run jonacraft_terra plandigest 1024",
          "execute positioned -1000 100 -80 run jonacraft_terra streamcheck start 256", "wait 20",
          "jonacraft_terra streamcheck result", "wait 2",
          "forceload remove -1136 -208 -881 47", "mark end", "stop"]
    return s


def main():
    out = Path(sys.argv[1] if len(sys.argv) > 1 else ".")
    out.mkdir(parents=True, exist_ok=True)
    (out / "flat.txt").write_text("\n".join(flat_script()) + "\n")
    (out / "worldgen.txt").write_text("\n".join(worldgen_script("region")) + "\n")
    (out / "determinism.txt").write_text("\n".join(determinism_script()) + "\n")


if __name__ == "__main__":
    main()
