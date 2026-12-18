# JonaCraft developer candidate 0.1.0-dev.1

A first look for developers at one biome, one machine and one animal behaviour. This is not a release:
content is small, balance is untuned and nothing here has been seen in a game window yet.

## Install
Minecraft Java 1.21.1 with Fabric Loader 0.16.14 or newer, Java 21 and Fabric API for 1.21.1 (built against
0.116.7+1.21.1). Put Fabric API and these four JARs into `mods/`:
`jonacraft-core`, `jonacraft-terra`, `jonacraft-industry`, `jonacraft-wildlife`.
Use a new, disposable world. Worlds made with this candidate are not guaranteed to load in later builds.

## What to look at
- **Maple wood biome**: Create New World -> More -> World Type -> "JonaCraft: Maple Wood (preview)". The whole
  overworld is `jonacraft_terra:maple_wood` on vanilla terrain: a forest with autumn foliage colours. It uses
  vanilla trees; birch leaves keep their fixed vanilla tint.
- **Hand mill**: craft it (planks, stick, planks / three cobblestone / three stone) or take it from the
  Functional Blocks creative tab. Right-click with raw iron or bones to insert, right-click with an empty hand
  to crank, sneak + right-click with empty hands to take the output. Raw iron gives 2 iron concentrate, which
  smelts into iron ingots; bones give 4 bone meal. No GUI and no animation yet.
- **Wild wolves**: untamed adult wolves now act on hunger, thirst, fatigue and fear: they eat dropped meat,
  walk to water, rest, and keep away from players who are not sneaking. Tamed wolves are unchanged.
  `/jonacraft_wildlife debug true` shows each wild wolf's current action as a name tag and
  `/jonacraft_wildlife inspect` prints the nearest wolf's needs and memory (both need operator permission).
- `/jonacraft diagnostics` prints the Core scheduler counters.

## Verified so far
`./gradlew --no-daemon check build` passes with all pure-Java self-tests. On a headless dedicated server
(no client) the four mods loaded without errors, a world with the preview preset generated, the biome was
found at spawn, the mill processed raw iron, dropped its contents when broken and kept its state across a
restart, and a summoned wolf ate dropped beef and showed its debug tag.

## Not verified
Anything visual (biome colours, mill model and textures in the world, wolf resting pose), the Create World
entry, player interaction with the mill, behaviour feel, performance, and compatibility with other mods.
Wolf needs and memory are not saved and restart fresh after a reload.

## Run from source
`./gradlew :candidate:runClient` starts a development client with all modules. `:candidate:runServer` needs
an accepted Minecraft EULA in `candidate/run/eula.txt`, which is your own decision and is never committed.
