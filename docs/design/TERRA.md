# Terra — world generation design specification
Status: proposed design; not implemented. References: MASTERPLAN and FOUNDATION. All numeric defaults are tuning hypotheses.

## Player experience and constraints
Keep Overworld's standard vertical bounds. Regions should feel coherent rather than a patchwork of tiny biomes: mountain ranges, watersheds, transition forests and plains with discoverable caves, hot springs and abandoned structures. High peaks approach the build limit but preserve headroom for construction. Ocean depth, cave ecology, biome diversity and realistic plant scale must coexist with efficient chunk generation. New worlds only; preserve generation version/seed. No new dimension, horror or human NPC simulation. Naturally generated terrain must remain mineable/buildable using ordinary game mechanics.

## Generation architecture
Start with a Fabric-compatible data-driven noise world preset for all features that can use built-in generation primitives. Validate whether a custom chunk generator or narrow hooks are needed for watershed planning and regional geological constraints; do not replace the entire generator until a prototype shows the requirement. Use shared immutable sampler functions so surface, cave, aquifer, biome and structure decisions see the same inputs. Define a generation version per world; changing algorithms must not silently regenerate existing chunks.
- Coordinate scales: continental 2–16km; regional 512–4096 blocks; local 32–512; detail 4–32. Noise is seeded by world seed + named channel salt, not chunk order.
- Climate vector: temperature, moisture, elevation, continentalness, erosion, geothermal propensity and soil fertility. Blend region boundaries gradually except natural hard boundaries such as cliffs/coastlines.
- Continental base: land/sea curves and plate-like masks determine landmasses, islands and highland zones. Ridge noise creates connected ranges; erosion and valley masks moderate ruggedness. Preserve slopes and usable plains. Clamp surface targets to leave construction headroom.
- Geology: regional stratigraphic profiles blend material layers; deposit generation uses ore-host-rock combinations. Rare geological resources have multiple obtainable sources to avoid progression deadlocks.
- Surface decoration: use deterministic biome suitability tags and weighted feature variants. Large structures and trees have explicit bounds and stable owner chunks; neighboring chunks agree about candidates. Prefer bounded feature operations over whole-region scans.
- Caves: combine large chamber density fields, tunnels, local cave carving and vertical bands. Provide entrances or traversable paths for major cave networks; local aquifers respect water barriers. Cave ecosystems receive distinct plants, lighting and materials, with ordinary survival-friendly access and risk grading.
- Generate non-critical visual flora separately from simulation; no block entity per plant. Seasons alter appearance via runtime tint/materials and a budgeted subset of plants, not synchronous whole-chunk replacement.

## Hydrology prototype
True global flow networks across an infinite world are impractical without global computation. Use deterministic coarse regional hydrology instead:
1. Sample elevation and rainfall on a coarse grid (provisional 32 or 64 block cells), in bounded macro tiles with a halo.
2. Select shared tile-edge outlets via a world-seeded canonical border key. Both neighboring tiles use the same coordinates and elevations for shared passages. Coarse continental routing chooses an ocean-facing or lower-elevation direction; avoid circular tile dependencies by using an acyclic coarse flow potential. Inland closed basins may form lakes.
3. Compute a bounded priority-flood or depression-resolution pass within the tile and halo, flow directions and drainage accumulation. Interior path routing must honor shared edge constraints; no dependency on neighbor generation order. If exact continuity cannot be proven, use a coordinate-defined cross-tile spline backbone with local tributaries instead.
4. Trace major channel centerlines and create valley/channel masks. Width depends on accumulated flow and regional scale rather than chunk RNG. Use smoothed water levels; add rapids/waterfalls only where grade requires them. Constrain banks and channel bed to avoid clipping aquifer surfaces.
5. Cache immutable result tiles in a bounded LRU by seed, dimension, generation version and coordinate. Eviction deterministic in output; concurrency deduplicates identical tile jobs. No forced loading of existing or future chunks. For performance fallback, use simpler deterministic noise valleys/river centerlines.
6. Verify edge continuity in two generation orders and cache-evicted reruns. Stress-test extreme seeds and record river widths. Target common rivers 15–40 blocks, major channels up to ~100, many smaller streams.

## Biome registry and initial catalog
All existing Overworld biome families eventually receive geometry, feature and surface revisions. First original biomes are data-driven entries, not hardcoded logic. Candidate schema: id, climate ranges/suitability, height curve, soil profile, season effects, tree species, geology tags, decorators, structures, spawn weights, fog/sky parameters, ambience.
Initial candidates:
| Biome | Context | Signature |
|---|---|---|
| old_growth_redwood | moist midland | large varied trunks, understory, streams |
| alpine_meadow | high open valley | flowers, short grass, rocks, mountain animals |
| maple_wood | temperate forest | seasonal broadleaf canopy |
| volcanic_highlands | geothermal region | basalt, ash, steam |
| glacier | high cold peaks | crevasses, meltwater |
| tropical_lagoon | warm coast | shallow reef, mangrove-like vegetation |
| desert_canyon | hot dry region | sandstone layers, rare oasis |
| cavern_mycological | damp deep caves | fungi, luminous flora |
| cavern_crystalline | sparse mineral caves | crystals, geological rewards |
Add more only after climate/spawn/asset validation. Biome borders use climate interpolation; terrain and biome sampler share inputs. Avoid replacing all familiar Vanilla resources with rare requirements. Creature spawns use Wildlife tags when installed, Vanilla-compatible defaults otherwise.

## Trees and vegetation
Define species templates with trunk radius, max height, age stages, branch architecture, root bounds, elevation/moisture constraints and variants. Initial tree types: oak, birch, spruce, maple, redwood with species-appropriate scale; redwoods rare-large but avoid max world height overflow. Generate large specimens with bounded deterministic candidate anchors. Wind is purely visual via Atmosphere; growth is authoritative and scheduled in budgeted random ticks. Spread obeys competition, light, soil and region density; do not allow forests to cover player structures or build across protected/occupied blocks. Add toggle for natural spread and growth rates.

## Structures and natural features
Use spacing/separation, deterministic regional placement and terrain-fit tests. Proposed exploration taxonomy: abandoned shrines, ruins, collapsed mines, geological landmarks, cliff temples, underground vaults and hot springs. Avoid copying existing structures or art. Every structure has a small variant pool, entry/access checks, loot budget and placement constraints; no overlap with spawn-safe areas or mandatory progression locks. Volcanoes are geological structures first, not uncontrolled world-destroying eruptions; geysers use bounded localized effects. Keep structural changes stable across save reloads.

## World generation settings
Immutable after world creation (or explicit new generation version): terrain scale, max peak height, river mode, rare biome abundance, cave density, structure distribution. Gameplay toggles: seasons, spread rates, weather effects, geyser hazards. Client only: fog, water visuals, vegetation movement, particles. Expose sane presets and seed-preview diagnostics later. Preserve existing save semantics.

## Performance
- Measure chunk-generation p50/p95/p99, wall time for fixed 10×10 chunk grid, time moving along a fixed route, peak heap and worker queue depth. Compare same seed/route to vanilla baseline. Test with/without Sodium/Lithium.
- Avoid per-column whole-tile recomputation: memoize bounded shared region samples, use coarse interpolation, sparse caches and immutable workers. Final world mutation must obey generation/thread contracts.
- Bound feature operations per chunk; do not let huge trees spawn redundant candidates. Track generated block counts, tile-cache hits, errors and queue depth.
- Limit async jobs and never call client rendering from common generation. No permanent chunk loading, no cross-world state leaks.
- Initial aspirational generation gate: no sustained server tick backlog or repeated freezes at test route; p95 chunk-gen time no more than 2x vanilla median reference p95 until optimizations proven, revise with data. Do not claim performance until measured on target hardware.
- World generation and simulation are separate: completed terrain does not require continuous re-evaluation.

## Acceptance and tests
- Same seed/version/settings produce matching chunk digests across sequential, randomized and parallel generation order, including tile boundaries; test at positive and negative coordinates.
- Fixed-seed test suite includes ocean, high mountains, caves, volcanic region, biome transition, river junction, spawn zone. Visual inspection validates silhouette, scale, accessibility and build headroom.
- Hydrology: matched border endpoints, no abrupt mismatched flow elevations, no accidental drainage loops, bounded cache.
- Resources: basic survival progression obtainable without crossing implausible distances; rare resources have explicit alternates.
- Caves: major chambers and portals have reachable paths, no unplanned holes to void, correct heights.
- Structures: bounds valid, overlap rules applied, no blocked spawn, loot valid. Trees: no orphan leaves/trunks across chunk edges and no overwrites of established nonreplaceable terrain.
- Save/reload preserves generator ID/version. Existing generated chunks unchanged. Unknown generation versions produce actionable error rather than silent corruption.
- Worldgen prototype passes combined foundation test before expanding biome catalog.

## Implementation slices (future)
T1: terrain preset and deterministic sampler tests; T2: mountain/valley and coast profiles; T3: hydrology prototype with seam tests; T4: forest/trees + cave ecosystem; T5: biome catalog and structure framework; T6: season/vegetation hooks; T7: integrated reference-hardware tests.
First playable slice: old-growth temperate forest adjacent to a mountain valley, one river channel and reachable cave, three original block/plant texture variants, one creature and mechanical machine integrated through separate modules.

## Open decisions (reversible suggestions)
- Choose natural river fidelity versus lower generation latency after two prototype benchmarks.
- Season length default proposal 24 in-game days per season (96-day year), tune with Survival.
- Decide whether volcanic eruptions are decorative only or localized, opt-in and non-destructive. Recommend decorative/local effects for initial release.
- Tune exact regional sizes, biome rarity and wildlife population caps on reference hardware before locking. No dimension changes.


## Development prototype: coordinate preview v1
The pure sampler classes in `terra` are an interim preview, not playable terrain (the module itself became a Fabric mod with the maple wood prototype below). It consumes the Core scoped seed API. A north-south meandering centerline and variable 15–40 block width are continuous in world coordinates, so chunk order/cache state cannot change them. Constant water level 63, channel floor 55–62, broad valley shoulders blended into ridge fields. Temperature/moisture are bounded suitability samples. This is deliberately not infinite-world hydrology: no drainage, lakes, tributaries, cave placement, biomes, actual blocks or generation-version persistence yet. The future Minecraft adapter must use standard height, preserve vanilla resources, and test actual generated chunks against world-order digests. Test integer edges, negative coordinates, shuffled and parallel samples, width, bed elevation, surface bounds and adjacent-column slopes.

## Development prototype: biome selection v1
`BiomeSelector` maps a preview sample to one biome id using data rules (`BiomeRule`: surface range, preferred temperature/moisture, tolerance). River channel columns always get the river id; when no rule allows the height the fallback (valley meadow) is used; ties resolve by id so rule order cannot change results. The vertical-slice table holds river, valley_meadow, maple_wood, old_growth_redwood and alpine_meadow; all ranges are tuning hypotheses. Pure Java only: no Minecraft biome registration, blocks, trees or spawn data yet. `BiomeSelfTest` checks five fixed seeds for known ids, height constraints, repeatability, presence of every slice biome, less than 0.1% isolated single-cell biomes on an 8-block grid, rule-order independence and rejection of invalid rules.

## Development prototype: maple wood biome and preview preset
`terra` is now a Fabric mod (`jonacraft_terra`, Loom, depends on `jonacraft_core` and Fabric API) whose initializer registers the maple blocks described in the next section. It ships one data-driven biome, `jonacraft_terra:maple_wood`: the vanilla 1.21.1 forest feature, carver and spawner lists in unchanged order (forest flowers, grass, default ores, springs), except that the vanilla oak/birch tree feature is replaced by the maple trees and leaf litter below; temperature 0.6, downfall 0.7, rain, plus autumn biome effects (ochre `grass_color`, warm fog, muted sky and water; the orange-red `foliage_color` now only tints vanilla leaves a player plants, the maple leaves are untinted). The world preset `jonacraft_terra:maple_wood_preview` is added to the `minecraft:normal` preset tag: Create World → More → World Type → "JonaCraft: Maple Wood (preview)". Limits: it is a fixed single-biome overworld on vanilla `minecraft:overworld` noise terrain (oceans, mountains and caves are vanilla, every column reports maple_wood); Nether and End are vanilla; it is not connected to `TerrainPreview`/`BiomeSelector` generation, which stay pure Java. `WorldgenDataSelfTest` parses the bundled JSON strictly and checks ids, required biome keys, 11 feature steps, vegetation order, the preset, tag, lang files and mod metadata. The author has never launched the game with this data: registry loading, feature order and the visual result are unverified until a developer starts a client.

## Development prototype: maple blocks and trees
The maple wood has its own blocks (ids in `TerraIds`, registered by `JonaCraftTerra`, each with a block item): `maple_log`, `stripped_maple_log` (axe stripping via Fabric `StrippableBlockRegistry`), `maple_wood`, `maple_planks`, three untinted leaf blocks `red_maple_leaves`, `orange_maple_leaves`, `golden_maple_leaves` (vanilla `LeavesBlock`: decay, persistent, waterlogged), `maple_sapling` and `fallen_maple_leaves`, a one-pixel leaf litter without collision that needs a sturdy top face, is replaceable and is tagged `replaceable_by_trees`. Properties, burn values, compost chances, loot (shears/silk touch, sapling chance, sticks), recipes (4 planks from anything in `jonacraft_terra:maple_logs`, 3 wood from 4 logs) and tags (`logs`, `logs_that_burn`, `leaves`, `planks`, `saplings`, `mineable/axe`, `mineable/hoe`, `overworld_natural_logs`) follow the vanilla equivalents. The client entrypoint `fabric.client.JonaCraftTerraClient` only sets cutout render layers. Ten original 16x16 textures were drawn from hand-designed pixel grids and stamp layouts (generator script kept outside the repository; no vanilla or third-party pixels).
Trees are data: seven `minecraft:tree` configured features. Small (straight trunk 5–7, oak-sized crown) and medium (trunk 7–9, 7-wide blob crown, the widest one trunk keeps from decaying) each exist in a red, orange and golden variant with one dominant tone and a few leaves of the neighbouring tone; `maple_large` is a rare branching old-growth tree (fancy trunk 10–14) with a mixed crown. Every tree has a `*_checked` placed feature (`would_survive` on the sapling). `trees_maple_wood` picks about 7% large, 55% medium and 38% small trees, 8–9 attempts per chunk; `fallen_maple_leaves_patch` scatters litter on dirt-tagged ground, positioned with the `MOTION_BLOCKING_NO_LEAVES` heightmap so it also lies under crowns. The sapling grows a small tree, with 10% chance a medium one, in a random tone; large trees do not grow from saplings.
Limits: no stripped wood, slabs, stairs, doors, signs or boats; one sapling for all tones; a single litter texture (rotated per position); no falling-leaf particles; tree shapes use only vanilla trunk and foliage placers. `WorldgenDataSelfTest` checks that every block id has block state, models, item model, both languages and a loot table, that every texture reference is a 16x16 RGBA PNG, and that recipes, tags, tree, selector and placed-feature files reference each other, the blocks and the sapling's feature keys consistently. The author compiled against the mapped 1.21.1 jar but has never launched the game with these blocks: registry and data loading, tree shapes and density, litter amount, render layers and how the textures read in the world are unverified until a developer starts a client.
