# JonaCraft developer candidate 0.1.0-dev.3

A first look for developers at one biome, one machine and one animal behaviour. This is not a release:
content is small, balance is untuned and nothing here has been seen in a game window yet.

## Install
Minecraft Java 1.21.1 with Fabric Loader 0.16.14 or newer, Java 21 and Fabric API for 1.21.1 (built against
0.116.7+1.21.1). Put Fabric API and these five JARs into `mods/`:
`jonacraft-core`, `jonacraft-terra`, `jonacraft-industry`, `jonacraft-wildlife`, `jonacraft-atmosphere`.
Use a new, disposable world. Worlds made with this candidate are not guaranteed to load in later builds.

## What to look at
- **Maple wood and redwood**: Create New World -> World tab -> World Type. Three previews on vanilla terrain:
  "JonaCraft: Maple Wood (preview)", the old-growth redwood preview, and a combined preview that alternates
  both biomes in 256-block squares. Both woods are complete building sets: log, stripped log, wood,
  stripped wood, planks, stairs, slab, fence, fence gate, door, trapdoor, button and pressure plate, plus
  leaves and sapling (maple leaves in red, orange and gold, and fallen leaves on the forest floor). Maple
  trees come in three sizes; redwoods grow tall, and four saplings in a 2x2 square grow a giant redwood.
  Signs and hanging signs exist for both woods (their rendering is unverified). No boats.
- **Soundscape** (in the two JonaCraft biomes): a quiet wind bed per biome, and sounds that come from real
  blocks around you: leaves rustle (more in rain), drips fall from leaves after rain, old redwood trunks
  creak, flowing water trickles, leaf litter scuttles. Birds are sparse and distant until real bird
  animals exist: songbirds by day, woodpecker tapping on a trunk, raven, and an owl at night in the
  redwoods. Bird, owl, raven and woodpecker-tapping sounds are public-domain or CC0 field recordings
  (sources in `atmosphere/SOUND_SOURCES.md`); wind, rustle, drips, creaks and water are synthesized.
  Switches: `config/jonacraft_atmosphere.properties`. Nobody has listened to these in game yet.
- **Hand mill**: craft it (planks, stick, planks / three cobblestone / three stone) or take it from the
  Functional Blocks creative tab. Right-click with an empty hand to crank. Sneak + right-click with empty
  hands (or right-click holding any non-millable item) opens its screen with input slot, output slot,
  progress arrow, rotation gauge and a crank button. Right-click with raw iron or bones quick-inserts.
  Raw iron gives 2 iron concentrate, which smelts into iron ingots; bones give 4 bone meal.
- **Wild wolves**: untamed adult wolves now act on hunger, thirst, fatigue and fear: they eat dropped meat,
  walk to water, rest, and keep away from players who are not sneaking. Tamed wolves are unchanged.
  `/jonacraft_wildlife debug true` shows each wild wolf's current action as a name tag and
  `/jonacraft_wildlife inspect` prints the nearest wolf's needs and memory (both need operator permission).
- `/jonacraft diagnostics` prints the Core scheduler counters.

## Verified so far
`./gradlew --no-daemon check build` passes with all pure-Java self-tests. On a headless dedicated server
(no client) the four mods loaded without errors; a preview world generated with maple logs, all three leaf
tones and fallen leaves around spawn; every maple tree feature could be placed by command; loot tables
dropped the expected items; the mill block placed with its block entity. Candidate 1 was also started as a
client by the project owner (biome, mill and wolf were used in game).

## Not verified
How the new maple blocks, trees and the mill screen look and behave in a client (the screen cannot open
on a headless server), sapling growth, axe stripping, leaf decay, behaviour feel, performance, and
compatibility with other mods. Wolf needs and memory are not saved and restart fresh after a reload.

## Optional companion mods
Third-party mods are not part of JonaCraft, are not bundled in any JAR and are not used by CI. To try one in
the development client, put its JAR into `candidate/run/mods/` (git-ignored); Fabric Loader remaps it at
start. Sound Physics Remastered 1.5.5 for Fabric 1.21.1 (GPL-3.0-only, from Modrinth) loaded this way on a
headless development server; its client-side effect has not been verified. It cannot be added as a Gradle
dependency here because it was built with a newer Loom than this project uses.

## Run from source
`./gradlew :candidate:runClient` starts a development client with all modules. `:candidate:runServer` needs
an accepted Minecraft EULA in `candidate/run/eula.txt`, which is your own decision and is never committed.
