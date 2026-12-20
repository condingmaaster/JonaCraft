# JonaCraft developer candidate 0.1.0-dev.5

A first look for developers at one biome, one machine and one animal behaviour. This is not a release:
content is small, balance is untuned and nothing here has been seen in a game window yet.

## Install
Minecraft Java 1.21.1 with Fabric Loader 0.16.14 or newer, Java 21 and Fabric API for 1.21.1 (built against
0.116.7+1.21.1). Put Fabric API and these seven JARs into `mods/`:
`jonacraft-core`, `jonacraft-terra`, `jonacraft-industry`, `jonacraft-wildlife`, `jonacraft-atmosphere`, `jonacraft-voicechat`, `jonacraft-survival`.
Use a new, disposable world. Worlds made with this candidate are not guaranteed to load in later builds.

## What to look at
- **Worlds**: Create New World -> World tab -> World Type. "terra preview" alternates maple wood, old-growth
  redwood and alpine meadow in 256-block squares on vanilla terrain; each biome also has its own preview.
- **Woods**: maple, redwood and larch are complete building sets (log, stripped log, wood, stripped wood,
  planks, stairs, slab, fence, gate, door, trapdoor, button, pressure plate, sign, hanging sign, leaves,
  sapling). Four redwood saplings in a square grow a giant. No boats.
- **Alpine meadow**: gentian, edelweiss, alpine aster, alpine grass (short and tall), mountain heather,
  lichen stone boulders, scattered larches. Flowers give dyes.
- **Caves under the JonaCraft biomes**: glowcap mushrooms and blue/violet crystal clusters. Shards make
  crystal blocks and crystal lamps; glowcaps make stew (night vision) and cyan dye.
- **Signs resource pack**: "JonaCraft Signs" restyles all vanilla signs (on by default); "lighter dark woods"
  is an optional second pack. Options -> Resource Packs.
- **Machines** (no redstone): hand mill (41 datapack recipes, by-product slot), saw bench (log -> 6 planks,
  sawdust), shaft, water wheel. Crank by right-click, open the screen with sneak + right-click (empty
  hands). Hoppers feed from top/sides and collect below. A water wheel over flowing water drives shafts,
  which drive a mill or saw bench on its left/right face.
- **Animals**: songbird, woodpecker, owl, raven (their voices come from the animals) and deer in herds.
  Wild wolves, zombies and skeletons move with the new smoothing; combat values are vanilla.
  `/jonacraft_wildlife debug true` shows states as name tags, `inspect` prints details, `scare` startles.
  Switches: `config/jonacraft_wildlife.properties`.
- **Soundscape**: quiet wind bed per biome and block-anchored sounds; volume sliders under Options ->
  Music & Sounds -> "JonaCraft Sounds...".
- **Voice chat (optional)**: with Simple Voice Chat installed, monsters hear the microphone
  (`config/jonacraft_voicechat.properties`; creative players are ignored by default).

## Added in candidate 5
See `docs/DEVELOPMENT_STATUS.md` for the list and the evidence. In short: a JonaCraft creative tab; gearbox,
water wheel with a real body, saw and mill sounds, dough and flour recipes, sawdust piles; pressboard and
flat-pack furniture with connecting shelves; lanterns, torches, candles, pots and heads on slabs, stairs and
tables; carpets and laminate panels flush with the floor (sneak-place for the vanilla way); player combat
moves with stamina (keys under Controls -> "JonaCraft Combat", design in `docs/design/COMBAT.md`); mob
tactics; attack through grass and flowers; the "JonaCraft: Highlands" world type. Module JARs now also
include `jonacraft-visuals`, `jonacraft-furniture`, `jonacraft-building` and `jonacraft-combat`.

## Verified so far
`./gradlew --no-daemon check build` passes with all pure-Java self-tests. On headless dedicated servers
(no client): all modules load together without errors; the three-biome world generates; machines process
with exact item counts through hoppers and shafts; signs keep text across restarts; every animal can be
summoned and runs its state machine; deer graze and flee as a herd; the voice chat bridge registers with
Simple Voice Chat 2.6.28. The project owner played earlier candidates in a client and confirmed the maple
and redwood sets, signs, the turning mill crank and Sound Physics Remastered.

## Not verified
In a client: everything added after candidate 3's first client session — vanilla sign restyle, volume
screen, wind/leaf sounds after the loudness pass, alpine meadow and larch, cave life, water wheel, shaft and
saw bench models, all animal models and animations, monster movement in a real fight, natural water flow
driving the wheel, microphone-driven noise. Performance is unmeasured.

## Optional companion mods
Third-party mods are not part of JonaCraft, are not bundled in any JAR and are not used by CI. To try one in
the development client, put its JAR into `candidate/run/mods/` (git-ignored); Fabric Loader remaps it at
start. Sound Physics Remastered 1.5.5 for Fabric 1.21.1 (GPL-3.0-only, from Modrinth) loaded this way on a
headless development server; its client-side effect has not been verified. It cannot be added as a Gradle
dependency here because it was built with a newer Loom than this project uses.

## Run from source
`./gradlew :candidate:runClient` starts a development client with all modules. `:candidate:runServer` needs
an accepted Minecraft EULA in `candidate/run/eula.txt`, which is your own decision and is never committed.
