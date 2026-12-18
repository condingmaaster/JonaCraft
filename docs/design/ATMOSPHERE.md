# Atmosphere — season, weather and visual quality design

Status: implementation-independent design for the first vertical slice. No graphics or performance claims. MASTERPLAN and FOUNDATION remain authoritative.

## Scope and separation
Atmosphere is an optional Fabric module depending on Core, not a mandatory shader pack. Terra may provide climate/biome tags, Wildlife/Industry may opt into calendar events via versioned Core APIs; absent modules must not cause linkage errors. Server calendar/gameplay rules and client visuals have separate settings. Core owns the canonical calendar; Atmosphere presents it. No client-only class is loaded on a dedicated server.

First slice: one original wind effect (nearby vegetation sways in rendered space) OR an original capped rain-splash effect if wind requires incompatible rendering hooks. Choose after a minimal compatibility probe. The effect never moves blocks, changes hitboxes, modifies random ticks or changes rain mechanics. Support Off, Performance, Balanced, Ultra with immediate client toggle. No mandatory external shader, new dimensions or horror effects.

## Calendar contract (proposed v1)
- Four seasons, 24 game days each, 96-day cycle; configurable world creation setting, persisted with schema and generation-independent calendar epoch.
- Calendar advances from authoritative elapsed simulation time, not wall-clock/offline time; do not jump on sleep or time-of-day commands unless a later explicit rule says so. Use whole ticks and nonnegative long counters; test boundaries and reload.
- Expose immutable snapshot (season, day-in-season, normalized progress, revision); dispatch only transition events with stable season index. Consumers query snapshot after world load rather than depending on delivery of historical events. No scan of every block on a transition.
- Optional gameplay effects, e.g. growth-rate multiplier, update through validated bounded hooks, not client packets. Initial slice has visual-only weather and a calendar display; seasonal gameplay not complete yet.

## Rendering and assets
Use original authored/generated artwork only, with source files, creator, date and license/provenance tracked in a manifest. No copying/recoloring distributed Minecraft texture images. Initially produce three 32x32 original forest assets (bark, foliage, ground cover) with consistent color palette and tile edge checks; 64x64 reserved for visibly benefiting surfaces. Bake static detail and reuse atlases. Do not generate full replacement assets until the three-asset pipeline is tested.
- Wind phase from position, world time and a smooth deterministic low-frequency field. Render displacement bounded (provisional up to 0.06 blocks at tips, zero at plant base), fade at distance. Prefer shared material/uniform over per-plant ticking or entity creation. Avoid mesh rebuilds each frame. If Sodium-compatible hook cannot be verified, ship only the splash prototype with no shader modifications.
- Rain splash: sample camera-near loaded surfaces only; cap candidates and active particles; spawn at valid exposed rain locations. No full radius scan, no persistent block state. Puddles eventually use bounded surface decals, not fluid block mutation.
- Sky and fog later: bounded draw calls, daylight and season palettes, no mandatory postprocessing. Preserve visibility/accessibility, reduced motion and effects-off options.

| Profile | Splash candidates/tick (max) | Active particles (max) | Wind distance |
|---|---:|---:|---:|
| Off | 0 | 0 | 0 |
| Performance | 4 | 32 | 12 blocks |
| Balanced | 8 | 64 | 24 blocks |
| Ultra | 16 | 128 | 40 blocks |

These are conservative prototype limits, not measured optimum. Enforce caps regardless of frame rate. Skip work when world/camera unavailable; clear client caches on disconnect. Weather logic stays unchanged when any effect is disabled. Offer reduced motion independently.

## Dynamic quality and performance
Measure median FPS, p95/p99 frametime, 1% lows, render settings, heap/RSS and GPU time if available. Compare the same seed, position, weather and camera route with effect off/on at 1080p on Ryzen 4650U/Vega 6. Initial gate: target >=45 median FPS for combined slice; no claim until measured. Prefer visual downgrade (particles then wind radius) before user-consented render-distance adaptation. Smooth frame-time measurements, use hysteresis and cooldown; no simulation-distance or gameplay change. Test client-only mode and Fabric + Sodium/Lithium separately. Distribution goal <=5 GB combined JonaCraft mod assets/JARs, not a Java heap cap.

## Acceptance checklist
1. Clean independent Atmosphere + Core build; client startup and headless server startup without client-class linkage. With and without optional Terra/optimization mods; verify exact versions.
2. Repeat a fixed rain/wind scene, toggle effect off and observe no residual particles/displacement; check active counts never exceed cap even after slow frame.
3. Save/reload and switch worlds: calendar state and client revision reset correctly, no cross-world cache, old or malformed schema fails predictably.
4. Same gameplay outcome for all quality profiles; no server workload from cosmetic effect.
5. Three original textures pass dimensions, alpha, tiling and model reference checks; archive provenance for each. Visually inspect in-game at distance and near.
6. Record performance against baseline with repeatable route and at least three repeats; retain failed measurements; no public release until smoke and combined tests.

## Development prototype: biome soundscapes
Status: built and self-tested (`./gradlew :atmosphere:check :atmosphere:build`), loads on a headless dedicated server; the owner has listened to earlier passes in game, but the current files, the client-played beds and the settings screen have **not been started in a client or heard by their author**. Module `atmosphere/`, mod id `jonacraft_atmosphere`, depends only on Fabric API; Terra and Core are optional. It does not yet contain the calendar, wind or splash work described above.

What exists
- **Wind beds (non-positional, played by the client).** While the camera is in `jonacraft_terra:maple_wood` or `jonacraft_terra:old_growth_redwood`, the client plays that biome's bed (40 s / 44 s stereo loop, a quiet dark wind murmur) as one looping sound instance relative to the listener with no distance attenuation, in the vanilla Ambient/Environment category (`client/BedSoundInstance`, modelled on vanilla's biome loop). The pure `logic/BedMixer` fades it in and out over 2 s, cross-fades on a biome change, follows the sliders every tick and is reset when the level unloads; at most one instance per bed exists. Biomes are **not** modified any more (no `BiomeModifications`, no biome ambient/mood/additions sound), so caves keep the vanilla cave mood and a dedicated server only registers the sound events. The two `ambient.*.mood` events and files are registered but unused.
- **Step one: sounds anchored to real blocks (client only).** `client/JonaCraftAtmosphereClient` looks at 3 random columns per client tick within 24 blocks of the camera (loaded chunks only, a handful of block lookups each, no scans, nothing on the server) and plays a mono sound at the block through the normal sound engine (`ClientLevel.playLocalSound`, linear distance attenuation, ranges from `attenuation_distance` in `sounds.json`). It is active only in the two JonaCraft biomes.

| Emitter | Source block | Gate | Category |
|---|---|---|---|
| songbird | leaves with sky access, >= 3 above and >= 10 blocks from the camera | day, no rain (more at dawn) | Ambient |
| owl | high leaves (>= 5 above, >= 12 away) | night, redwood biome, no thunder | Ambient |
| raven | sunlit high leaves (>= 5 above, >= 12 away) | day, no thunder, rare | Ambient |
| woodpecker | exposed log with >= 4 logs below, >= 10 away; a few bark particles on that face | day, no rain | Ambient |
| leaf rustle | any leaves | always; more frequent and louder in rain and thunder | Blocks |
| leaf fall | leaves with air below | maple biome, dry | Blocks |
| litter scuttle | block tag `jonacraft_atmosphere:leaf_litter` (optional entry `jonacraft_terra:fallen_maple_leaves`) | dry | Blocks |
| drip | below leaves with air underneath | during rain and 2 minutes after | Blocks |
| trunk creak | log with >= 4 logs below and >= 10 blocks of tree above | redwood biome | Blocks |
| water trickle | flowing (non-source) water | always | Blocks |

  All arithmetic lives in pure, tested classes (`logic/EmitterRules`, `EmitterScheduler`, `EmitterConfig`): per-type cooldowns (voices 25 s to 5 min, block sounds about 1 s to 2 min), a 12-tick minimum gap between any two emissions, at most 4 emitter sounds counted as playing, 3 samples per tick, fixed radius. Animal voices have no visible animal yet, so they are deliberately sparse and never close to the camera; block-owned sounds carry the soundscape. Loudness follows the vanilla Ambient/Environment and Blocks sliders; there is no custom audio code, so sound-propagation mods such as Sound Physics Remastered see ordinary positioned mono sounds.
- **Client config** `config/jonacraft_atmosphere.properties` (written with defaults on first start): `enabled`, `woodpecker_particles`, and `emitter.<songbird|owl|raven|woodpecker|leaf_rustle|leaf_fall|litter_scuttle|drip|trunk_creak|water_trickle>`, each `true`/`false`, plus the volume sliders in whole percent 0-100: `volume.master` (all JonaCraft atmosphere sounds, default 100), `volume.wind` (both wind beds, default 40), `volume.leaves` (rustle, leaf fall, litter scuttle), `volume.drips`, `volume.creak`, `volume.water`, `volume.animals` (songbird, owl, raven, woodpecker), default 100 each. Effective volume = base volume x category slider x master slider; the sliders only scale down, on top of the vanilla Ambient/Environment and Blocks sliders. Malformed values fall back to the default, out-of-range values are clamped, old files without `volume.*` keys keep working, and the file is written through a temporary file and an atomic move. `enabled=false` also silences the wind beds.
- **Settings screen.** Options > Music & Sounds has an extra button "JonaCraft Sounds..." (added with Fabric's `ScreenEvents.AFTER_INIT` / `Screens.getButtons`, placed to the right of Done when there is room, otherwise in the top-right corner). It opens `client/AtmosphereSoundsScreen` with one vanilla-style slider per key above, "Reset to defaults" and Done; changes apply immediately and are saved when the screen closes. A key mapping "Open JonaCraft sound settings" (category JonaCraft, unbound by default) opens the same screen. Labels are translated in en_us and de_de.
- **Leaf-litter block sounds.** Events `block.leaf_litter.{step,break,place,hit,fall}` and a ready `SoundType` (`JonaCraftAtmosphere.LEAF_LITTER_SOUNDS`) for the owner of fallen-leaf blocks to adopt; Terra is not modified by this module.

Sound event ids (namespace `jonacraft_atmosphere`, constants in `logic/AtmosphereIds`, registered in common code so servers and other modules can use them): `ambient.maple_wood.loop`, `ambient.maple_wood.mood`, `ambient.old_growth_redwood.loop`, `ambient.old_growth_redwood.mood`, `emitter.songbird`, `emitter.owl`, `emitter.raven`, `emitter.woodpecker`, `emitter.leaf_rustle`, `emitter.leaf_fall`, `emitter.litter_scuttle`, `emitter.drip`, `emitter.trunk_creak`, `emitter.water_trickle`, `block.leaf_litter.step|break|place|hit|fall`.

**Planned step two:** real small animals from the Wildlife module (songbird, woodpecker, owl, raven) emit `emitter.songbird`, `emitter.woodpecker`, `emitter.owl` and `emitter.raven` themselves from their own position. When that exists, the four voice emitters here are switched off (they already have their own config switches) and only the block-owned sounds stay in this module.

How the audio is made
- **Style guideline:** all atmosphere sounds must fit the vanilla Minecraft sound world: same loudness range, reduced, soft, slightly stylised; no hyper-realistic field-recording character. Vanilla files are used as a measured reference only (loudness, centroid, high-frequency share); no vanilla audio is copied or mixed in.
- 56 OGG Vorbis files, 44.1 kHz, about 2.1 MB. Songbird phrases, owl, raven and woodpecker tapping are short cleaned excerpts of **public-domain (NPS, USFWS) or CC0 field recordings** from Wikimedia Commons. Mood swells, drips, trunk creak, water trickle and a few spare voice variants are **synthesized** from noise and oscillators by scripts kept outside the repository. `atmosphere/SOUND_SOURCES.md` lists every file with source page, author, licence, excerpt and processing, and is packed into the jar.
- **Wind and leaves, second pass.** The first, purely synthesized wind beds and leaf sounds sounded like white noise in a listening test and were replaced. They are now built on a CC0 recording of a quiet autumn forest with falling leaves: the maple bed is that recording plus a light synthesized wind (noise shaped by slowly wandering resonant bands, low-frequency weighted, gusts with quiet gaps) and scattered real leaf contacts; the redwood bed is a deep synthesized wind of the same kind over a low-passed stretch of the recording; rustle gusts are real excerpts plus real leaf-contact grains following a gust envelope and a low whoosh; leaf falls are single real leaf landings; litter scuttles and the leaf-litter block sounds are granular arrangements of real leaf-contact grains.
- **Third pass (fit to vanilla).** In game the second-pass wind was realistic but far too loud and too "real" next to Minecraft's own sounds. Measured vanilla references: ambient loops about -40 LUFS with a centroid near 280 Hz and nothing above 2 kHz; cherry-leaves steps about -30 LUFS and bright (centroid 5.8 kHz); parrot idle about -20 LUFS with nothing above 4 kHz. The beds are now a mostly synthesized, smooth, low-passed murmur at -37 LUFS (before: -30 and -28) with only a little low-passed air from the CC0 recording and no leaf detail; rustle, leaf fall, litter and crunch are shorter, quieter and as bright as vanilla leaf blocks, built from real leaf-contact grains without the recording's background; bird, owl, raven and woodpecker excerpts are cut to compact phrases, band-passed and gated more tightly and lowered by 2-4 dB. Drip and water trickle files are unchanged but play at a lower `volume`. The before/after loudness table against the vanilla groups is in `SOUND_SOURCES.md`.
- Loops are closed with 5 s equal-power crossfades; seam values are in `SOUND_SOURCES.md`.

Limits and open points
- Not recorded for this project and not auditioned by the author: excerpts were chosen by signal analysis and spectrograms. A human must listen for faint background noise in the excerpts, for synthetic-sounding drips, creaks and trickle, and for the balance between bed, block sounds and voices.
- Both beds are now very quiet and dark (centroid 200-250 Hz, like vanilla's ambient loops); with the default wind slider at 40 % they may be nearly inaudible on laptop speakers. The slider goes up to 100 %.
- The settings screen, the options button position, the fades and the start/stop behaviour of the client-played beds have only been compiled and unit-tested, not seen or heard in a client.
- Bird species are North American/European forest birds chosen for plausibility, not biogeographic accuracy; the owl is a barred owl.
- Only an in-game start can show: whether the biome modification applies to Terra's biomes in every world preset, how often the samples actually hit leaves, logs, litter and water in Terra's forests (the rates are tuned on paper), audible ranges, loop streaming, subtitles, and the frame cost (expected negligible: about 20 block lookups per tick).
- "Height above ground" is approximated by height above the camera and by counting logs below; trees on slopes may behave differently.
