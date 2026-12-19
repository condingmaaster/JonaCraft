# Performance: measurement, profiles, budgets

Status: first measured pass, 2026-12-19. All server numbers were taken headless on one development PC. Absolute
milliseconds will differ on other machines; the ratios between rows are what matter.

## 1. Diagnostics (in the jar, hooks only on request, op only)

`/jonacraft perf start|stop|report|digest` (permission level 2) and `/jonacraft profile`.

- **The measuring hooks are not loaded by default.** They are mixins in Core, behind a mixin config plugin
  (`PerfMixinPlugin`) that decides once at startup. A normal player or server has not a single hook woven into
  Minecraft's classes. The log says which case applies: `JonaCraft perf hooks: not applied (default; ...)` or
  `JonaCraft perf hooks: applied (diagnostics requested at startup)`.
- **To measure**, set `diagnostics.hooks=true` in `config/jonacraft/core.properties`, or start Java with
  `-Djonacraft.perf=true` (the system property, when given, wins over the file), then restart. Without the hooks,
  `perf start` and `perf report` refuse and say exactly this. `perf digest` and `/jonacraft profile` work either way.
- **Never blocks startup.** The config is `required: false` with `defaultRequire 0`: if Minecraft code changes and an
  injection point is missing, that hook is skipped with a log line instead of crashing the game.
- **The profile and every module knob work without the hooks.** They are plain settings, not measurements.
- **Cheap even when loaded.** Each loaded hook first reads one volatile boolean (`PerfProbe.enabled`) and returns
  until `perf start`. The one-hour tick ring is allocated by `start`, not before.
- **What `start` measures** until `stop` or until the server stops:
  - MSPT per tick: mean, p50, p95, p99, max. A ring of 72 000 ticks is kept, which is one hour.
  - Entities and block entities ticked per tick: all of them, vanilla included.
  - Per JonaCraft module, the server cost in ms/t, with the worst tick and calls per tick, for:
    - mob goals (goals of mod classes only);
    - move controls of mod classes;
    - ticks of mod entities;
    - ticks of mod block entities;
    - path requests.
    - Path requests are charged to the module whose code is running when the path is asked for. Nested sections
      count only once, in the module's exclusive total.
  - Worldgen per chunk: noise fill, surface, and decoration (worker threads).
  - Worldgen placed features per module (registry namespace), with the slowest single placement and its id.
  - A **terrain digest**: an order-independent hash of every chunk's blocks right after the surface stage, so two
    worlds can be compared. It is computed only while perf is on.
- **`/jonacraft perf digest x1 z1 x2 z2 [detail]`** hashes every block of the chunks in a box.
  - It only uses chunks that are already loaded, at most 256.
  - `detail` writes per-chunk block counts to `world/jonacraft/` (counted per block state, named once per chunk).
  - Sections of plain air are hashed in one step. It runs on the server thread and takes about 4 s for 256
    Highlands chunks. Debug use only.
- Every report line is also written to the server log.
- **Attribution notes:**
  - Wildlife wraps the vanilla fish `FollowFlockLeaderGoal` in its own `FlockGate`. So in the vanilla "far" tier,
    the follow-leader pathing shows up under wildlife.
  - Each section's start value carries its nesting depth, so a section that threw without closing is repaired by the
    enclosing section's end (and at the latest by the next tick). The worldgen state of each worker thread is
    stamped with the measurement it belongs to; state left from before a `stop`/`start` is discarded, not recorded.

## 2. Method

- **Driver.** `candidate/perf/scenarios.py` writes the console scripts. `candidate/perf/perf_driver.py` runs them:
  it starts `./gradlew --no-daemon :candidate:runServer` in a git-ignored `candidate/run`, waits for `Done (`, sends
  the commands over stdin, and ends with `stop`. Before starting it sets `diagnostics.hooks=true` in
  `candidate/run/config/jonacraft/core.properties` (other keys stay); `--untouched-config` skips that, to check a
  default start.
- **Server.** server-port 25631, `max-tick-time=-1`, `online-mode=false`, view and simulation distance 8, seed
  12345. `spawn-animals=true` plus `gamerule doMobSpawning false`. Daylight and weather cycles off, time 18000,
  difficulty normal.
- **No player is online**, so every mob is in the FAR tier. Fish tiers were forced with
  `/jonacraft_wildlife fishtier active|far`.
- **Windows.** One window is `perf start`, then 30 s (≈600 ticks), then `/tick query`, then `perf report`. There are
  two windows per scene and a 15 s warm-up after each scene is built.
- **Flat world scenarios** (no Highlands, so world generation does not interfere):
  - `idle`: nothing loaded except the spawn chunks.
  - `land100`: 100 mixed mobs in a 40×40 walled arena: 52 monsters (zombie, skeleton, spider, creeper, witch,
    pillager, vindicator), 43 farm animals and 5 deer.
  - `fish200`: 80 cod, 60 salmon and 60 tropical fish in a 32×32×7 pool. Measured once forced ACTIVE (schools on)
    and once forced FAR (vanilla behaviour).
  - `belts63`: 9 lines of water wheel → shaft → 7 belts → hand mill, each fed by a chest and a chute. That is 63
    belts and 99 ticking block entities.
- **Worldgen scenario.**
  - The world is new for every run.
  - The region is a fixed 16×16-chunk box, forceloaded at block x −1136..−881, z −208..47. That box is the
    reference stream region of seed 12345.
  - Gamerules `randomTickSpeed 0`, `doFireTick false` and `mobGriefing false` keep anything other than generation
    from changing blocks.
  - The decoration count is polled until it stops growing.
  - Highlands (`jonacraft_terra:highlands`) was run 6 times: twice per profile. `minecraft:normal`, with all mods
    loaded, was run once for reference.
- **Profile runs.** The profile is set in `candidate/run/config/jonacraft/core.properties`.
  - Flat: performance once, ultra once, balanced twice (one run before the knobs existed, one after).
  - Each run has two windows per scene.
- **Spread.** The spread below is the range of the window means. Measurements on this PC vary by about ±10 % between
  runs.

## 3. Numbers

### Server tick (flat world), MSPT

"mean" is the average of the window means. "range" is the lowest to highest window mean. "worst" is the single
slowest tick in any window of that cell. "mod ms/t" is the measured cost of the owning JonaCraft module inside the
tick: wildlife for mobs and fish, industry for belts.

| Scenario | Profile | windows | MSPT mean (range) | worst tick | mod ms/t mean (range) |
|---|---|---|---|---|---|
| idle | balanced | 4 | 0.18 (0.16–0.21) | 1.5 | – |
| idle | performance | 2 | 0.17 (0.16–0.17) | 0.9 | – |
| idle | ultra | 2 | 0.20 (0.19–0.20) | 0.9 | – |
| land100 | balanced | 4 | 2.13 (2.02–2.42) | 6.4 | 0.27 (0.24–0.32) |
| land100 | performance | 2 | 2.10 (2.09–2.11) | 10.8 | 0.24 (0.22–0.25) |
| land100 | ultra | 2 | 2.13 (2.06–2.19) | 5.5 | 0.26 (0.24–0.28) |
| fish200, schools on (ACTIVE) | balanced | 4 | 3.26 (3.10–3.36) | 10.4 | **0.78 (0.74–0.81)** |
| fish200, schools on (ACTIVE) | performance | 2 | 3.02 (3.00–3.04) | 7.9 | **0.51 (0.50–0.52)** |
| fish200, schools on (ACTIVE) | ultra | 2 | 3.48 (3.47–3.48) | 7.2 | **0.90 (0.89–0.90)** |
| fish200, vanilla (FAR) | balanced | 4 | 2.58 (2.38–2.73) | 31.9 * | 0.16 (0.15–0.18) |
| fish200, vanilla (FAR) | performance | 2 | 2.47 (2.38–2.55) | 7.5 | 0.16 |
| fish200, vanilla (FAR) | ultra | 2 | 2.83 (2.77–2.89) | 23.7 * | 0.16 |
| belts63 | balanced | 4 | 0.53 (0.46–0.64) | 3.8 | 0.15 (0.12–0.18) |
| belts63 | performance | 2 | 0.48 (0.45–0.50) | 2.6 | 0.15 (0.13–0.17) |
| belts63 | ultra | 2 | 0.52 (0.50–0.53) | 3.2 | 0.14 (0.13–0.16) |

\* The 24–32 ms ticks fall in the first window after switching all 200 fish from ACTIVE to FAR at once, when every
vanilla goal restarts together. In the second window the worst tick is 6–8 ms. This is a test artefact of the forced
switch. A player swimming away changes tiers per fish, spread over time.

What these numbers show:

- **Schooling at the ACTIVE tier is the largest steady server cost the mod adds.** For 200 fish it costs 0.78 ms/t,
  about 4 µs per fish per tick, at about 475 goal calls per tick.
  - The performance profile cuts it by a third, to 0.51 ms/t. The fish think every 10 ticks instead of 5.
  - Ultra (every 4 ticks) costs 0.90 ms/t.
  - The FAR tier, where wildlife yields to vanilla, costs 0.16 ms/t. That cost is the vanilla follow-leader goal
    running inside the wildlife wrapper.
- **The 100 land mobs cost about 1.9 ms/t over idle, and nearly all of it is vanilla.**
  - The wildlife layer is 0.24–0.32 ms/t: goals about 0.16–0.22, move control about 0.03, deer entity ticks about
    0.09, and paths about 0.1.
  - Paths average 0.2 requests per tick, with single path ticks up to 2.7 ms.
  - The profile makes no difference here beyond noise, which is expected: there is no land knob (see section 5).
- **The 63 belts and machines cost about 0.15 ms/t in total** (99 block entities). They are cheap; no knob was added.
  - Not verified in this run: that the mills were actually powered and grinding. The scene builds them as in the
    industry docs, but the driver does not read their state.

### World generation (worker threads), Highlands, 256-chunk region

Noise and surface ran for 576 chunks (the region plus its generation border); 484 chunks were decorated. All six
Highlands runs, two per profile:

| Stage | mean ms/chunk (range over 6 runs) | worst chunk | vanilla `normal` (1 run) |
|---|---|---|---|
| noise | 50.9 (46.3–54.5) | 150 | 39.5 |
| surface | 9.5 (9.3–9.9) | 41 | 8.3 |
| decorate (all features) | 17.1 (16.9–17.4) | 719 | 6.9 |
| of which terra features | 2.05 (2.00–2.14) | 709 (one `mountain_stream` placement) | 0.005 |
| of which vanilla features | 14.7 (14.5–14.8) | 76 (`sculk_patch_deep_dark`) | 6.6 |

- Per-chunk times are wall times on worker threads that run in parallel, so they include contention. Compare them
  only with each other.
- Highlands is 448 blocks tall; `normal` is 384.
- The whole region was done in about 25 s in every run. The poll interval is 5 s, so this number is coarse.
- During generation the server tick (`/tick query`) averaged 2.6–2.7 ms. The perf MSPT max of about 15 s comes from
  the `forceload add` command itself, which loads the 256 chunks synchronously. It is not caused by generation.

### Profile independence of world generation (tested)

| Check | balanced | performance | ultra |
|---|---|---|---|
| terrain digest after noise and surface, 576 chunks | 13909c0c8455b075 | 13909c0c8455b075 | 13909c0c8455b075 |
| terra feature placements in the region | 968 | 968 | 968 |
| vanilla feature placements | 26 668 | 26 668 | 26 668 |

- The full block digest after decoration (`perf digest`) is **not** reproducible between two runs of the **same**
  profile. Two balanced runs differed in 176 of 256 chunks.
  - The differences are vanilla deep-dark sculk patches, ore and stone blobs, citrine clusters and a few water
    blocks. These come from features that reach across chunk borders and are placed in whatever order the worker
    threads finish chunks.
  - Profile pairs differ in the same way and by the same amount (terra and water blocks: 117 changed for the
    balanced/balanced control against 75–185 for the profile pairs, out of about 33 000).
  - So the full digest cannot prove independence. The terrain digest and the placement counts can.
- **Citrine draws (QA round).** `CaveCrystalFeature` used to draw its random numbers only after a world read
  succeeded, so a read that depends on chunk order also shifted every later roll. It now draws all offsets, face
  orders and size rolls for every attempt up front, before reading the world. Re-run, two fresh balanced worlds
  (Highlands, seed 12345, same box; this time with structures on, the runs above had `generate-structures=false`):
  - terrain digest `6bf39fe0df6bc4f6` over 576 chunks in both runs; 968 terra and 26 670 vanilla placements in both;
  - the full digest still differs in 212 of 256 chunks. Sculk changed in 154 chunks (31 616 blocks), ores in 118,
    vanilla stone blobs (diorite, andesite, granite), and water in 11 chunks (88 blocks);
  - citrine still differs in 32 chunks (66 clusters of about 300), and **every one of those chunks also has changed
    sculk or ores**. The clusters grow from stone faces next to air, and those faces are what the vanilla blobs
    and sculk change. The draw order was not the main cause; what is left follows vanilla's order dependence;
  - stream numbers unchanged: region A 20 springs, ends WATER 15 / POND 4 / LENGTH 1, `streamcheck` 0 of 11 475
    recorded cells changed.
- **Citrine after carvers.** The grottos now run right after each chunk's carvers and see only their own chunk
  (TERRA.md, citrine grottos). `candidate/perf/determinism.py <worktree> <outdir>` runs two fresh worlds and compares
  them block by block (`/jonacraft_terra blockdump`, `blockdiff.py`). Two runs, structures on, 256 chunks:
  - before: 181 chunks and 107 714 blocks differ; mod blocks 55 in 28 chunks (54 citrine, 1 river pebble);
    water 112 blocks in 7 chunks;
  - after: 211 chunks and 121 386 blocks differ, **mod blocks 0**; all differences are vanilla sculk, sculk veins,
    stone and ore blobs, and flowing water (431 blocks in 8 chunks: cave springs falling past differing sculk veins
    at y 10-72, aquifer water against glow lichen; no stream column); the vanilla share varies from run to run;
  - stream numbers again unchanged (20 springs, 15/4/1, 0 of 11 475 cells). The timings of that run are not
    comparable: other builds loaded the laptop (load average 15-20), so even the unchanged noise sampling took
    0.078 ms instead of 0.042 ms; streams 6.5-7.1 ms per chunk, decoration 41-43 ms per chunk.
  - `perf digest` hashes numeric block-state ids, and those are not stable between two server starts in the dev
    setup (every jonacraft_terra id once shifted by 780). Identical blocks can give another digest; `blockdiff.py`
    compares state names.
- **Static check.** `WorldgenDataSelfTest.profileIndependence` scans every terra `.java` and `.json` source. It fails
  if any of them mentions the profile (`PerformanceProfile`, `performance_profile`, `JonaCraftCore.profile`) or the
  probe. Path separators are normalised to `/`.
- **Stream planning and world generation do not change with the profile.** No profile value reaches terra.

## 4. The profile

There is one setting, in `config/jonacraft/core.properties`: `profile=performance|balanced|ultra`. The default is
balanced. The aliases low/medium/default/high are also accepted.

- **How modules read it.** Core publishes the profile as a plain string under the Fabric object-share key
  `jonacraft_core:performance_profile`.
  - Wildlife and furniture have no compile dependency on Core. They read it from the object share: wildlife at
    server start, furniture when its renderer is built.
  - Industry depends on Core and calls `JonaCraftCore.profile()` when its renderers are built.
  - A module running without Core uses its own default, which is balanced.
- **A profile only picks defaults.** A value written explicitly into a module's own config always wins, whatever the
  profile. The profile keys are written commented out in the default files, so they follow the profile until someone
  uncomments them.
- **Balanced is exactly the behaviour from before the profile existed.**
- **Invalid values.** An unknown profile value (a typo) gives balanced with a warning in the log; every other value
  in `core.properties` is kept. That is as lenient as the modules.
- **Explicit module values, one rule for all three modules.** A whole number is explicit and is clamped into the
  knob's range (so `0` or `-5` give the minimum). A missing key, a blank value, `auto`, `profile` or any other text
  means "not set", and the profile decides. Ranges: fish think interval 2–40 ticks, all draw distances 8–128 blocks,
  particle thinning 1–8. The default config files say the same next to each key.

| Knob | Module, side | performance | balanced | ultra | Explicit key (wins) | Evidence |
|---|---|---|---|---|---|---|
| Fish school think interval near a player (ACTIVE tier; the NEAR tier is twice this) | wildlife, server | 10 ticks | 5 | 4 | `performance.fish_think_ticks` in `jonacraft_wildlife.properties` (2–40) | measured: 0.51 / 0.78 / 0.90 ms/t for 200 fish |
| Items on belts, draw distance | industry, client | 24 blocks | 64 | 64 | `render.item_distance` in `jonacraft_industry.properties` (8–128) | static: up to 4 item draws per belt |
| Turning parts, draw distance (the water wheel twice this) | industry, client | 32 (wheel 64) | 64 (128) | 96 (192) | `render.part_distance` (8–128) | static: see section 6 |
| Machine particles | industry, client | about half | all | all | `render.particle_every` (1–8) | static: see section 6 |
| Shelf contents, draw distance | furniture, client | 24 blocks | 64 | 64 | `render.shelf_item_distance` in `jonacraft_furniture.properties` (8–128) | static: up to 9 item draws per shelf |
| World generation, stream planning | terra | same | same | same | – | tested, section 3 |
| Core scheduler limits | core | same | same | same | own keys | self-test |

## 5. Budgets considered and not added

There is no knob unless numbers show it matters.

- **Wildlife path budget** (6 new paths per tick). Paths cost about 0.1 ms/t at 0.2 requests per tick for 100 land
  mobs, and 16 requests per tick (vanilla follow-leader) for 200 FAR fish. A lower cap would not show in these
  numbers.
- **Land-mob tiers.** Without a player every land mob is FAR already. The whole wildlife layer is 0.24–0.32 ms/t for
  100 mobs, against about 1.7 ms/t of vanilla mob AI. Nothing to win here.
- **Industry server ticks.** 0.15 ms/t for 63 belts and their machines.
- **Atmosphere stream scan.** It is client-only and already bounded: 32 columns and at most 200 block reads per tick,
  and 4 voices.

## 6. Client side: static evidence, NOT MEASURED

Nothing in this section was measured. There was no client run. The counts come from the code.

- **Industry block entity renderers:**
  - `BeltRenderer`: one `ItemRenderer.renderStatic` per item on the belt, at most 4 per belt (`BeltTrack`), so 252
    draws for the 63-belt scene. The draw distance is now the profile's (64 before, the vanilla default).
  - `RotatingPartRenderer`: re-transforms the baked quads of a rotor model on the CPU every frame and writes them
    into the solid buffer. That is one part each for mill, saw bench, screw press and shaft, two for the power gauge
    (needle and axle) and three for the gearbox. The water wheel uses a 128 draw distance on balanced.
  - Machine particles while working: the mill rolls 1 in 4 per tick, the saw bench 1 in 3 and the press 1 in 6. At
    most about 0.33 particles per machine per tick; the performance profile halves that.
- **Furniture:**
  - `ShelfUnitRenderer`: at most 9 item draws per shelf unit and 5 per wall shelf.
  - Oil lamps: `RenderType.translucent()`. Translucent blocks are sorted per frame and are the most expensive layer
    on tile GPUs.
  - Seat: `NoopRenderer`.
- **Wildlife:** two `MobRenderer`s with `HierarchicalModel` (deer and birds). Each costs about the same as a vanilla
  mob.
- **Terra:** `cutoutMipped` and `cutout` block layers (leaves and plants). No block entity renderers.
- **Visuals:** mixins on `GameRenderer`, `ItemInHandRenderer` and `ScreenEffectRenderer`. Per frame they do the
  pass-through-plants overlay, the fire overlay and the held-item offset, a few matrix operations each.
- **Combat:** one `HudRenderCallback` and one client tick handler. Server particle bursts of 8–12 per move.
- **Building:** the torch and candle particle mixins only move particles. `BlockStateBaseMixin` hooks `getOffset`
  and `getShape` at RETURN. That is one callback object per call on a hot path, with the result cached in
  `SeatCache`.
- **Atmosphere:** sound instances (stream, wind, bed, loops), with at most 4 stream voices, plus one bark particle
  source. Client ticks are bounded as described in section 5.

**Android note (GL translation layer).** On Android the game runs through a GL-to-GLES/Vulkan translation layer. The
features above that touch the GPU are:

- the translucent lamp glass;
- cutout and cutout-mipped plants (alpha test);
- item models drawn by belts and shelves through `renderStatic`, many small draws;
- the CPU-transformed rotor quads;
- the two entity models;
- the HUD callback;
- the hand and screen-effect mixins.

The mod has no custom shaders, no post effects, no framebuffers and no custom render types.

## 7. What to switch off first on a weak device

1. Set `profile=performance` in `config/jonacraft/core.properties`.
2. **Server:** many fish near players? Set `water.enabled=false` in `jonacraft_wildlife.properties`, or raise
   `performance.fish_think_ticks`. This is the largest steady mod cost found.
3. **Client:**
   - lower `render.item_distance` and `render.shelf_item_distance`, which cut the many small item draws;
   - set `render.particle_every=4`;
   - switch off the visuals pass-through overlay (`pass_through_plants.enabled=false`) if frames are tight.
4. **New worlds on a slow CPU:** Highlands generation costs about 2.5× vanilla decoration per chunk. Pre-generate or
   play `normal`. No profile changes world generation; that is deliberate.

## 8. Not measured

- All client frame cost: renderers, particles, translucent sorting, Android translation layer.
- Players: every server scenario ran with no player online. ACTIVE and NEAR tiers were forced for fish only. Land
  tiers, and the steering interval that depends on them, were not exercised.
- Villagers, raids, birds, wolves, drowned and guardians. No scenario for them.
- Whether the mills in `belts63` were actually powered and grinding (see section 3).
- Worldgen wall time finer than 5 s; memory and GC; network traffic and chunk sending.
- Voicechat, combat and building server cost: no scenario.
- Real hardware other than this PC.
