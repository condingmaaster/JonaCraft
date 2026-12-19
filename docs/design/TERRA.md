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

## Development prototype: wood families and redwood
This section supersedes the "no stripped wood, slabs, stairs, doors" limit above. `fabric.WoodFamily` registers the thirteen wood blocks of one wood from a single `TerraIds.Wood` id record: log, wood, stripped log, stripped wood, planks, stairs, slab, fence, fence gate, door, trapdoor, pressure plate and button. They are the vanilla block classes with the vanilla overworld-wood properties and a per-wood `BlockSetType`/`WoodType` copied from oak through Fabric's `BlockSetTypeBuilder`/`WoodTypeBuilder` (ids `jonacraft_terra:maple`, `jonacraft_terra:redwood`). The helper also registers axe stripping for log and wood and the vanilla burn values (logs 5/5, planks, stairs, slabs, fences and gates 5/20); doors use the vanilla two-block item. Furnace fuel needs no code in 1.21.1: vanilla derives it from the item tags the blocks are in (`logs`, `planks`, `wooden_stairs`, `wooden_slabs` 150, `wooden_doors` 200, `wooden_buttons` 100, ...). The nine original maple ids are unchanged. Maple now has 18 blocks (13 wood blocks, three leaf tones, sapling, leaf litter), redwood 15 (13 wood blocks, evergreen untinted `redwood_leaves`, `redwood_sapling`). Every member has block states (all stair shapes, slab types, fence multipart, gate, door halves/hinges, trapdoor), models on the vanilla template parents, item model, loot table (double slab drops two, door drops from the lower half), the standard recipes, block and item tags (`wooden_*`, `fence_gates`, `planks`, `mineable/axe`, family tag `<wood>_logs` including stripped wood) and English and German names. Door and trapdoor are on the cutout render layer. New original textures (generator script and hand-designed grids kept outside the repository): maple door (window panes, two panels), maple shutter trapdoor and door icon; redwood bark with deep straight furrows, log ends with thick bark and a pale sapwood ring, reddish heartwood planks in three wide boards, stripped log, needle foliage, conifer sapling, a banded board door with a barred window, a strapped hatch trapdoor and door icon.

Redwood trees are data: `redwood` (straight trunk 14–21, the lowest 6–9 blocks bare, narrow spruce-style cone) and `mega_redwood` (2x2 trunk 24–40 with the vanilla giant trunk and mega pine foliage placers, podzol around the base), each with a `*_checked` placed feature (`would_survive` on the redwood sapling). One sapling grows the normal tree, a 2x2 square of saplings the giant one. The biome `jonacraft_terra:old_growth_redwood` (the id already used by `BiomeSelector`) keeps the vanilla old growth spruce taiga carver, spawner and feature lists in their order, with the tree feature replaced by `trees_old_growth_redwood` (30% giant, 70% normal, 10–11 attempts per chunk); temperature 0.4, downfall 0.9, misty green-grey fog and teal water. World presets: `maple_wood_preview` (unchanged), `old_growth_redwood_preview` (fixed biome) and `terra_preview`, a `minecraft:checkerboard` source alternating both biomes in 256-block squares. Mixing the two biomes in one source is only safe because their per-step feature lists admit one common order; `WorldgenDataSelfTest` checks this with the same rule the game applies (no cycle in the union of consecutive-feature links, nodes being step plus feature).

Limits: boats are excluded on purpose (vehicles are out of scope for V1); signs were added later (see "Development prototype: signs"). Both families copy the oak sounds. The checkerboard preset is a review aid, not terrain design: square biome borders, vanilla noise terrain. The self-test additionally verifies that no block state, item model, block model, texture, loot, recipe or worldgen feature file is missing or unused, the variant key sets of every block, and that the sapling's feature keys are existing tree files with the matching trunk placer. The author compiled against the mapped 1.21.1 jar and checked the used constructors with `javap`, but never launched the game with this content: block registration, model and data loading, door and trapdoor rendering, tree shapes, giant tree density, leaf decay on the giant crowns and how the textures read in the world are unverified until a developer starts a client.

## Development prototype: signs
Both wood families have `<wood>_sign`, `<wood>_wall_sign`, `<wood>_hanging_sign` and `<wood>_wall_hanging_sign` (vanilla `StandingSignBlock`, `WallSignBlock`, `CeilingHangingSignBlock`, `WallHangingSignBlock` with the family's `WoodType` and the vanilla oak sign properties) plus one `SignItem` and one `HangingSignItem` per family (stack size 16, Functional Blocks tab after the cherry hanging sign). Ids live in `TerraIds.Wood#signBlocks()`/`signItems()`; `WoodFamily` creates the blocks, `JonaCraftTerra` registers them.

Mechanism, read from bytecode of Minecraft 1.21.1 (Mojang names) and `fabric-object-builder-api-v1` 15.2.1:
- Block entity: the signs reuse `BlockEntityType.SIGN` and `BlockEntityType.HANGING_SIGN`. Fabric's `BlockEntityTypeMixin` replaces the type's `validBlocks` set with a mutable `HashSet` at the end of the constructor and implements `FabricBlockEntityType#addSupportedBlock(Block)`, which Loom injects as an interface into `BlockEntityType`; `WoodFamily#registerSignBlockEntities` calls it for the four blocks.
- Renderer textures: `Sheets.SIGN_MATERIALS`/`HANGING_SIGN_MATERIALS` are built once in the static initializer of `Sheets` from `WoodType.values()` through `createSignMaterial`/`createHangingSignMaterial`. Vanilla builds `minecraft:entity/signs/<name>`; `TexturedRenderLayersMixin` intercepts both methods when the wood type name contains `:` and builds `<namespace>:entity/signs/<path>` and `<namespace>:entity/signs/hanging/<path>` on the sign atlas instead. The atlas `minecraft:atlases/signs.json` is a directory source over `entity/signs` in every namespace, so `jonacraft_terra:maple` needs `assets/jonacraft_terra/textures/entity/signs/maple.png` and `.../entity/signs/hanging/maple.png`, no atlas file of our own.
- Model layers: `LayerDefinitions.createRoots` adds one layer per `WoodType.values()` entry under `ModelLayers.createSignModelName`/`createHangingSignModelName`; `EntityModelLayersMixin` makes these `<namespace>:sign/<path>` and `<namespace>:hanging_sign/<path>` for namespaced names. Nothing to register.
- Hanging sign edit screen: `HangingSignEditScreenMixin` wraps the `ResourceLocation.withDefaultNamespace` call of the constructor, giving `<namespace>:textures/gui/hanging_signs/<path>.png`, drawn as a 16x16 texture scaled by 4.5.
- Timing: the wood types are registered in the static initializer of `JonaCraftTerra` (common entrypoint). This must happen before `Sheets` is first loaded on the client; that order is expected (main entrypoints run before rendering classes are used) but was not observed, because no client was started.

Texture layouts, taken from the model code (`SignRenderer.createSignLayer`, `HangingSignRenderer.createHangingSignLayer`, both 64x32) and confirmed against the dimensions of the vanilla files only: sign board box 24x12x2 at (0,0), stick 2x14x2 at (0,14); hanging sign top plank 16x2x4 at (0,0), flat chain pieces 3x6 at (0,6) and (6,6), the V-shaped chain pair 12x6 at (14,6), board 14x10x2 at (0,12). The PNGs are original, generated by a script kept outside the repository from the colours of the family's own planks (signs) and stripped log (hanging signs); item icons are 16x16.

Data: block states with a single variant and particle-only block models as in vanilla (wall blocks reuse the standing/ceiling model); recipes 6 planks + stick -> 3 signs and 6 stripped logs + 2 chains -> 6 hanging signs; block tags `standing_signs`, `wall_signs`, `ceiling_hanging_signs`, `wall_hanging_signs` and item tags `signs`, `hanging_signs`. The composed vanilla tags (`signs`, `all_signs`, `all_hanging_signs`, and through them `mineable/axe` and `wall_post_override`) are not touched. Each of the four blocks has its own loot table dropping the family's sign item: vanilla's `Properties.dropsLike(standingSign)` reads the other block's loot key immediately, which for a block that is not yet registered caches `minecraft:blocks/air` in both blocks. This was found on the test server (no drops) and is now guarded by a start-up check in `JonaCraftTerra`.

Verified on a headless dedicated dev server (all five modules, world type `terra_preview`, no client): the mods load without error lines; `setblock` places all eight blocks (standing with rotation, wall with facing, ceiling hanging attached and unattached, wall hanging); `data get block` reports `minecraft:sign` / `minecraft:hanging_sign` with `front_text` and `back_text`; `data merge block` sets text, colour, glow and wax; the text is still there after a server restart; `execute if block` passes for `#signs`, `#standing_signs`, `#wall_signs`, `#ceiling_hanging_signs`, `#wall_hanging_signs`, `#all_hanging_signs`, `#all_signs` and `#mineable/axe`; `execute if items` passes for the item tags; `setblock ... air destroy` drops the family's sign or hanging sign item for all eight blocks. `WorldgenDataSelfTest` covers ids, block states, models, item models, texture files and sizes, loot, recipes, tags and both languages.

Not verified (needs a client): that the sign and hanging sign render with our textures (a missing material would show as the missing-texture pattern or crash on first render), text placement on the boards, the standing sign edit screen, the hanging sign edit screen background, the two item icons, placement by hand (floor/wall/ceiling choice, attachment under fences and chains) and the creative tab position. Signs are not flammable blocks, as in vanilla; furnace fuel comes from the vanilla item tags.

## Development prototype: vanilla signs in the JonaCraft style
The Terra mod ships a built-in resource pack, `jonacraft_terra:jonacraft_signs` ("JonaCraft Signs"), that redraws the sign and hanging sign textures of the eleven vanilla 1.21.1 woods (oak, spruce, birch, jungle, acacia, dark oak, mangrove, cherry, bamboo, crimson, warped) in the style of the maple and redwood signs. It is enabled by default. To switch it off, open Options > Resource Packs and move "JonaCraft Signs" from the selected to the available column; vanilla signs then look as usual, our own maple and redwood signs are not affected.

Mechanism (bytecode of `fabric-resource-loader-v0` 1.3.1): `ResourceManagerHelper.registerBuiltinResourcePack(ResourceLocation, ModContainer, Component, ResourcePackActivationType)` with `DEFAULT_ENABLED`, called from the client entrypoint `JonaCraftTerraClient`; the pack folder is `resourcepacks/<id path>` inside the mod. The call is side-independent, but only the client uses textures, so a dedicated server does not register it. `pack.mcmeta` declares resource `pack_format` 34 (`pack_version.resource` in `version.json` of the 1.21.1 jar) and a translatable description with an English fallback.

Contents, 55 files in the `minecraft` namespace, names checked against the file listing of the game jar: `textures/entity/signs/<wood>.png` and `textures/entity/signs/hanging/<wood>.png` (64x32, same layout as our own signs), `textures/gui/hanging_signs/<wood>.png` (16x16), `textures/item/<wood>_sign.png` and `textures/item/<wood>_hanging_sign.png` (16x16). The textures are original redraws produced by the same generator as the maple and redwood signs (script outside the repository): same frame, board, grain and chain treatment, with a palette chosen by hand for each wood; bamboo uses narrow canes with node marks instead of grain. No vanilla texture was read or sampled.

Readability and the second pack: in the default pack spruce, dark oak, mangrove and crimson are drawn as dark as their planks (colours chosen by design). A second built-in pack, `jonacraft_terra:jonacraft_signs_light` ("JonaCraft Signs: lighter dark woods"), holds lighter boards for exactly these four woods (20 files). It is registered with activation type `NORMAL`, so it is off by default; to use it, move it to the selected column in Options > Resource Packs and place it above "JonaCraft Signs". `WorldgenDataSelfTest` decodes every board face inside its frame and computes the average relative luminance L; black text has the WCAG contrast (L + 0.05) / 0.05. The seven other woods and the whole light pack must reach 3:1 (L >= 0.10, the WCAG minimum for large or bold text). The four dark default boards are only reported, with a floor of L >= 0.02:

| Wood | Default pack | Light pack |
|---|---|---|
| spruce | 0.087 = 2.74:1 | 0.135 = 3.70:1 |
| dark oak | 0.030 = 1.61:1 | 0.123 = 3.45:1 |
| mangrove | 0.063 = 2.25:1 | 0.128 = 3.56:1 |
| crimson | 0.069 = 2.39:1 | 0.131 = 3.61:1 |

Default black text on the dark oak board is below 2:1 and will be hard to read; the other three are marginal. Options not implemented: the light pack (available now), a lighter inset panel behind the text area of the dark boards, or light default text for dark woods (a code change to sign defaults, outside a resource pack). Players can already dye sign text or make it glow.

Verified: self-test (metadata, exact file sets of both packs, sizes, lang keys, luminance) and, before the second pack and the darker redraws were added, a headless dedicated server start with the default pack inside the mod (no error lines, no additional data pack, vanilla and maple signs place normally). Not verified by the author in a client: that both packs are listed, the default one enabled and the light one available but off, that the light pack wins when placed above the default pack, that it overrides the vanilla textures (it must sit above the vanilla and mod resources; a player-installed pack placed above it wins, a pack below it is overridden for these 55 files), how the text reads on the dark boards in the world and in the edit screens, and the item icons.

## Development prototype: alpine meadow and larch
What exists (stages 1 and 2 of the wave; the glowing cave life of stage 3 was not started):
- Biome `jonacraft_terra:alpine_meadow`: the vanilla 1.21.1 meadow carver, ore, spring and spawner lists with our own decoration. Temperature 0.3 (rain at sea level, snow higher up), downfall 0.7, clear blue sky, pale fog, turquoise water, fresh green grass. Vegetation step in order: `glow_lichen`, `patch_tall_alpine_grass`, `patch_alpine_grass`, `alpine_flowers`, `patch_mountain_heather`, `patch_edelweiss`, `trees_alpine_larch`; step 2 adds `lichen_boulder` after the amethyst geode. Preset `alpine_meadow_preview` (fixed biome); `terra_preview` now alternates maple wood, old growth redwood and alpine meadow.
- Plants (cross models, cutout layer, untinted own textures, random XZ offset): `gentian` (blue dye, night vision stew), `edelweiss` (white dye, regeneration stew), `alpine_aster` (purple dye, saturation stew) are vanilla `FlowerBlock`s in `small_flowers` (hence in `flowers` for bees and in `enderman_holdable`); `alpine_grass` and the two-block `tall_alpine_grass` are replaceable, drop only to shears (the tall one drops two short ones) and bone meal grows the short into the tall form; `mountain_heather` is a low bush (pink dye). All are flammable and compostable like their vanilla counterparts. `lichen_stone` is a plain stone-strength cube (pickaxe) used by the boulder feature (vanilla `forest_rock` shape).
- `alpine_flowers` is a vanilla-style `flower` feature with a dual noise provider, so flowers grow in drifts: one area may hold gentian and heather but no aster. Edelweiss has its own small rare patch so that it occurs at all.
- Wood family `larch` through `WoodFamily`: the 13 wood blocks, four sign blocks and two sign items, `larch_leaves` (golden needle rosettes, untinted) and `larch_sapling`. Grey-brown scaly bark, warm yellow-red planks in four boards, a chalet door with a diamond window and a diagonal brace, a trapdoor with a saltire brace and open triangles.
- Trees: `larch` (trunk 8-12, whorls of radius 1-2) and `tall_larch` (13-19, radius 2), both vanilla straight trunk + spruce foliage placer with a bare lower trunk; the sapling grows the small one, 25% the tall one. Decision: no separate larch grove biome. The catalogue has no such entry and describes the alpine meadow as an open high valley, so larches are scattered over the meadow (one attempt in every second chunk, 30% tall) and the meadow stays open.

Limits: no potted flowers, no boats, no bee or stew test, no flower-specific particle or sound. The preview presets still use vanilla `minecraft:overworld` noise terrain: the alpine meadow covers whole 256-block squares from sea level to peak instead of high valleys. Connecting `TerrainPreview` mountain and river shapes to real terrain needs a custom chunk generator and is a separate task.

Verified by `WorldgenDataSelfTest` (10532 checks): ids, block states, models, 16x16 RGBA textures, loot, recipes, tags, both languages with exact key sets, worldgen references, presets, bounded patches, and one common feature order for the three `terra_preview` biomes.

Verified on a headless dedicated dev server (all modules, world type `terra_preview`, seed 20261218, no client): the mods load ("55 blocks and 12 sign blocks, 3 wood families"), the world generates without error lines, `locate biome` finds all three biomes, `execute if biome` confirms the alpine meadow at 632/132 and 704/192. Blocks counted there by `fill ... replace` in a 57x10x57 box around the surface (second area in brackets): gentian 66 (26), edelweiss 36 (37), alpine aster 0 (26), alpine grass 561 (474), tall alpine grass 21 (19), mountain heather 191 (26), lichen stone 29 (22), larch logs 20 (14) and larch leaves 107 (100) including a second box above. `place feature` succeeds for `larch`, `tall_larch`, `trees_alpine_larch`, `lichen_boulder`, `alpine_flowers`, `patch_alpine_grass`, `patch_tall_alpine_grass`, `patch_mountain_heather` and `patch_edelweiss`. `setblock` places every new block (all 19 larch blocks including the four signs, and the seven alpine blocks); tag checks pass for `logs_that_burn`, `planks`, `leaves`, `saplings`, `all_signs`, `wooden_doors`, `flowers`, `small_flowers`, `enderman_holdable`, `replaceable` and `mineable/pickaxe`. `loot spawn ... mine` drops the flower, the heather, alpine grass only with shears (two from the tall form), larch log, two slabs from a double slab, one door from the lower half and none from the upper, the sign items from the wall blocks, and leaves with shears.

Only a client can show: all textures in the world (cutout edges of the plants, the golden leaves at distance and with mipmaps, bark tiling on tall trunks), the larch sign and hanging sign rendering and edit screen, the larch silhouette, how dense and how colourful the meadow reads, biome colours, item icons, and bone meal on alpine grass.

## Development prototype: alpine meadow, larch and glowing caves (review round and cave life)
Changes after the first review of the section above (its counts describe the earlier data):
- Textures: `larch_log` redrawn as long vertical plates between meandering reddish furrows with staggered scale edges; `larch_leaves` uses rosettes of three sizes at irregular spacing; `lichen_stone` has three textures (`lichen_stone`, `lichen_stone_pale`, `lichen_stone_crusted`) with lichen kept inside the tile, chosen by weighted random block state variants, each with the four rotations of the top face.
- Flowers: `alpine_flowers` runs three drifts per chunk and mixes two to four kinds per drift; alpine grass patches are thinner; asters have their own patch in every chunk (`patch_alpine_aster`) because the noise drifts favour gentian. Vegetation step now: `glow_lichen`, tall grass, grass, `alpine_flowers`, heather, edelweiss, aster, `trees_alpine_larch`.

Glowing cave life (stage 3):
- `glowcap_mushroom` (light 7) and the two-block `tall_glowcap` (light 10): cross models, stand on any full solid block, no light limit, break without support. Bone meal on a glowcap makes at most three attempts to seed another one within two blocks, in loaded chunks only; nothing spreads on its own. Compost chance 0.65.
- `blue_crystal_cluster` and `violet_crystal_cluster`: the vanilla amethyst cluster class (six facings, waterloggable, light 5, cluster sound, pickaxe). Silk touch keeps the cluster, anything else gives two to four `crystal_shard`.
- Uses: four shards make a `crystal_block` (amethyst sound, pickaxe); four shards around a glowcap make a `crystal_lamp` (light 15, glass sound); two glowcaps and a bowl make `glowcap_stew` (6 hunger, always edible, 30 seconds of night vision, returns the bowl); a glowcap makes cyan dye.
- Underground decoration step of all three biomes, in the same order at its end: `glowcap_patch` (8 attempts per chunk, y -48 to 40, scan down to a floor, patch of 20 tries within 3 blocks, one in six tall), `crystal_patch_floor` and `crystal_patch_ceiling` (4 attempts each, y -60 to 0, scan down or up, 6 tries within 2 blocks, clusters pointing away from the surface they sit on). Only vanilla feature types; clusters on cave walls would need a feature class of our own and are not generated (they can be placed on walls by hand).

Limits: no shard or lamp variants per colour, no crystal chime on walking, the stew and bone meal were not exercised by a player, glowcaps are not in any mushroom tag (no mooshroom or mycelium behaviour).

Verified by `WorldgenDataSelfTest` (11322 checks): the new ids, block states including the cluster rotations and the lichen variants, models, textures, loot (silk touch and shard counts), the four recipes, tags, both languages, bounded cave patches with their height ranges and scan directions, the same cave features closing step 7 of every biome, and one common feature order for the three `terra_preview` biomes.

Verified on a headless dedicated dev server (fresh `terra_preview` world, seed 20261218, no client, no error lines; "61 blocks and 12 sign blocks, 3 wood families"). Surface counts by `fill ... replace` in a 57x10x57 box in four alpine areas (632/132, 704/192, 580/60, 700/60): gentian 416, 290, 620, 77; edelweiss 42, 30, 37, 11; alpine aster 55, 65, 94, 48; alpine grass 407, 421, 686, 596; tall alpine grass 18, 19, 28, 28; mountain heather 145, 30, 20, 71; larch logs over the full height 13, 11, 21, 26. Cave counts in a 57x57 column (glowcap, tall glowcap blocks, blue, violet clusters): maple wood 58, 12, 4, 4; old growth redwood 26, 4, 5, 2; alpine meadow 20, 3, 1, 5 and 0, 0, 3, 5 and 21, 4, 4, 4 and 6, 1, 4, 6. `setblock` places all new blocks; glowcaps stay on stone, a cluster hangs under deepslate and sits on a wall, and both break when the support is removed. Loot: tall glowcap 1 from the lower half and 0 from the upper, 4 and 3 shards from a cluster with a wooden pickaxe, the cluster itself with silk touch, lamp and block drop themselves. Both plain items exist (`summon item`). `place feature` succeeds for the three cave features and places glowcaps and clusters with the expected facing; a larch placed onto a gentian, a heather or tall alpine grass replaces the plant with its trunk.

Only a client can show: the glow of the caps and clusters in dark caves (block light only, the textures are not emissive), cluster and glowcap cutout edges, the crystal block chevrons on large walls, the lamp, how often the lichen variants repeat on a boulder, the redrawn bark on tall trunks, and whether the meadow now reads as flower-rich without being crowded by gentian.

## Development prototype: Highlands preset
World type "JonaCraft: Highlands" / "JonaCraft: Hochland" (`jonacraft_terra:highlands`, in the `minecraft:normal` preset tag). New worlds only. Fully data-driven: no chunk generator class, no mixin; vanilla files are not overwritten and the vanilla world types are unchanged. Nether and End are the vanilla generators.

**Design.** The overworld uses our dimension type and noise settings `jonacraft_terra:highlands`, both derived from vanilla 1.21.1 `overworld` (sea level 63, aquifers, ore veins, caves, default stone/water and the vanilla surface rule unchanged). Our density functions under `jonacraft_terra:highlands/` are vanilla copies re-pointed at each other, with these changes:
- Larger landforms: continentalness `xz_scale` 0.25 → 0.16, erosion 0.25 → 0.17, ridges 0.25 → 0.16 (ranges and valleys about 1.5x longer and wider); temperature and vegetation 0.25 → 0.2 (larger biome patches).
- Higher mountains: `offset = vanilla_offset + 1.0 * max(0, vanilla_offset + 0.25)`. The surface lies near y = 128 + 128 * offset, so terrain below about y 96 is unchanged (lowlands stay walkable) and every block of vanilla height above that counts double; jaggedness x1.6. (First version: 0.45 / -0.2 / x1.3, tuned after the measurements below.)
- Valley floors: the peaks-and-valleys fold uses `max(0, |ridges| - 0.03) / 0.97` (first version 0.05) instead of `|ridges|`, so a band of the ridge noise around zero gets the lowest (valley/river) terrain profile instead of a V-shaped notch.
- Wider rivers: the vanilla river slice of the biome list (|weirdness| < 0.05) is widened to |weirdness| < 0.08 (first version 0.10); together with the flat band above the river biome sits on a broader floodplain.

**World height decision.** Vanilla terrain cannot exceed about y 256: the noise router fades density to air between y 240 and 256 ("top slide"). To let the boosted peaks rise, the Highlands dimension type is y -64..383 (`height` = `logical_height` = 448, +64 blocks, a multiple of 16 within the `DimensionType` codec limits: height 16..4064, min_y >= -2032, min_y + height <= 2032), the top slide moves to y 336..352 and the depth gradient keeps the vanilla slope (3 density units per 384 blocks) up to the new top. This leaves 30+ blocks of build headroom above the highest possible terrain. Cost: 28 instead of 24 sections per column (+17 % section memory and lighting, mostly air) and noise evaluated over 448 instead of 384 blocks. This deliberately deviates from the "keep standard vertical bounds" line at the top of this document; it is reversible because it only applies to new Highlands worlds.

**Biome list.** Vanilla references its overworld list as the built-in preset `minecraft:overworld`; the list itself exists only in code (`OverworldBiomeBuilder`). `terra/tools/highlands/DumpOverworldBiomes.java` calls that builder offline (reflection, Minecraft jar on the classpath, no game start) and dumps all 7593 points; `terra/tools/highlands/gen_highlands.py` swaps biomes, widens the river band, merges points that differ in only one axis with touching ranges (exact for nearest-match, 7593 → 1683 entries, 330 kB) and writes the preset plus all density function, noise settings and dimension type files. Rerun it after tuning; its constants are the knobs named above.

| Vanilla biome in the list | Highlands | Where (vanilla climate slot) |
|---|---|---|
| old_growth_spruce_taiga, old_growth_pine_taiga | jonacraft_terra:old_growth_redwood | cool (temperature slot 1), humid (humidity 3-4), lowland to mid elevation |
| birch_forest, old_growth_birch_forest | jonacraft_terra:maple_wood | temperate (slot 2), humidity 3, middle and plateau land |
| meadow | jonacraft_terra:alpine_meadow | plateaus and slopes below the peaks (cool/temperate, humid) |
| jagged/frozen/stony peaks, snowy slopes, grove | unchanged | summits and high slopes |
| river, frozen_river | unchanged, band twice as wide | valley floors |
| all other vanilla surface, ocean and cave biomes | unchanged | as vanilla |

**Self-test** (`WorldgenDataSelfTest.highlands`, 58297 checks in total): preset structure with vanilla Nether/End, dimension type equal to vanilla apart from the height and within codec limits, noise settings equal to vanilla in block/fluid/surface rule/spawn target, every `jonacraft_terra:highlands/*` reference and every used vanilla density function resolves, no router gradient stops below the new top, every list entry has six axes within [-2, 2] and an offset in [0, 1], every biome id resolves (vanilla ones from `data/minecraft/worldgen/biome/` in the Minecraft jar on the test classpath), no gap on a 6^5 surface climate grid, and one common feature order across all 51 biomes of the list (FeatureSorter would refuse the world otherwise). No feature step of our biomes had to change.

**First measurement, first constants** (headless dev server, this laptop, seed 12345, no client). Both presets accepted, world created, no error or feature-order line in the log. Same sample for both: 100 chunks forced with `forceload add` at x = -2040, -1912, -1784, -1656 and z = -2040..1928 every 128 blocks (25 600 columns; 512 x 4096 block strip, one climate region: jungle/forest), heights and biomes read from the saved region files.

| seed 12345, same 100 chunks | vanilla `normal` | Highlands |
|---|---|---|
| surface min / mean / median / max | 60 / 74.2 / 69 / 150 | 30 / 89.9 / 81 / 171 |
| 90th / 99th percentile | 94 / 127 | 134 / 155 |
| land above y 100 / 120 / 160 / 200 | 5.4 % / 1.6 % / 0 / 0 | 31.0 % / 19.2 % / 0.9 % / 0 |
| river biome share | 8.4 % | 19.9 % |
| JonaCraft biomes in the strip | — | maple_wood 1.6 % (around -1912/-2040, -1912/-1912) |
| highest sampled chunk centre | 144 (dark forest) | 166 (stony_peaks at -1784/776) |
| 100 forced chunks (incl. neighbours) | 150 s | 144 s |
| spawn area preparation ("Done") | 6.8 s | 8.0 s / 8.5 s / 9.4 s (three starts) |

Generation speed is equal within the noise of this machine; another agent's dev server was running at the same time (load average 7-8), so absolute numbers are pessimistic and only the comparison means anything. Both runs logged one "Can't keep up" at the end, caused by the synchronous `forceload` commands, not by ticking.

**Mountain measurements** (headless dev server with `-Xmx3G` via `JAVA_TOOL_OPTIONS`, no client, no other server running; seeds 12345 and 20261218; no error and no feature-order line in any log). `locate biome` turned out to be useless for aiming: it searches in 3D and returns peaks biomes that lie under forests, so samples are aimed with generated terrain instead. Per world: two contiguous lines of chunks through spawn (x and z axis, -2048..2047, 511 chunks in batches of 128, `forceload remove all` + `save-all flush` between batches); the highest line column picks a 10 x 10 chunk block (160 x 160 blocks, 25 600 columns) around it; a transect runs from that peak to the nearest river (`locate biome minecraft:river` from the peak; rivers are surface-only so this works) and beyond, one column every 16 blocks. Heights are `MOTION_BLOCKING_NO_LEAVES` (terrain or water surface, no tree crowns) from the saved region files. Isolated single chunks are expensive (each drags a neighbourhood of proto chunks: ~2 s per chunk, and a 24 x 24 grid of isolated chunks ran out of a 3 GB heap after ~290 chunks); contiguous lines and blocks cost ~0.2 s per chunk.

| | vanilla 12345 | Highlands v1 12345 | **Highlands v2 12345** | vanilla 20261218 | **Highlands v2 20261218** |
|---|---|---|---|---|---|
| highest column on the 4096-block cross | 181 frozen_peaks (-712, 8) | 212 stony_peaks (-1096, 8) | **257** stony_peaks (-1080, 8) | 147 grove (1224, 8) | **199** snowy_slopes (1896, 8) |
| distance from x 0, z 0 to that summit (spawn is near there) | ~710 | ~1100 | ~1080 | ~1220 | ~1900 |
| cross: mean / p90 | 83 / 124 | 88 / 149 | 94 / 172 | 79 / 111 | 82 / 102 |
| cross: share above 120 / 160 / 200 / 250 | 10.4 / 2.0 / 0 / 0 % | 16.6 / 6.8 / 0.8 / 0 % | 20.5 / 11.9 / 4.7 / 0.8 % | 4.5 / 0 / 0 / 0 % | 4.5 / 2.2 / 0 / 0 % |
| mountain block mean / p90 / max | 153 / 176 / 190 | 191 / 208 / 213 | **235 / 253 / 263** | 129 / 144 / 161 | 172 / 196 / 208 |
| block share above 160 / 200 / 250 / 300 | 34 / 0 / 0 / 0 % | 98 / 26 / 0 / 0 % | 100 / 95 / 16 / 0 % | 0 / 0 / 0 / 0 % | 68 / 4 / 0 / 0 % |
| block relief (max - min) | 88 | 72 | 99 | 73 | 93 |
| transect: summit → river floor | 181 → 62, 119 | 212 → 62, 150 | **257 → 62, 195** | 147 → 62, 85 | 199 → 62, 137 |
| transect: water on the floor / floor within 4 blocks of the minimum | yes / 32 | yes / 32 | yes / 32 | yes / 16 | yes / 64 |
| 128 contiguous chunks per batch | 21-28 s | 21-26 s | 21-27 s | 18-21 s | 19-24 s |

Transect profiles (surface y every 16 blocks, `~` = water surface):
- Highlands v2, seed 12345, from (-1080, 8) towards the river at (-920, -152) and beyond: 257 258 233 221 198 196 154 125 93 85 73 62~ 62~ 75 92 114 175 190 212 230 172 169 116 94. Stony peaks fall in steps through forest to a plains floodplain (93 → 73), a 32-block river, then forest/grove rising to jagged peaks at 230 on the opposite side: a mountain valley with a river, peak to floor 195 blocks.
- Highlands v2, seed 20261218, from (1896, 8) to the river at (1736, 168): 199 195 185 174 151 142 135 146 148 71 62~ 62~ 62~ 62~ 69 82 116 135 130 102 122 (snowy slopes, cherry grove, plains, 64-block river, forest slope).
- Vanilla, seed 12345, from (-712, 8): 181 182 184 176 155 141 121 96 86 79 63 72 93 114 107 82 150 136 127 62~ (the river biome column sits at 63 without water; narrower valley).

Tuning v1 → v2 (seed 12345, same summit area): block max 213 → 263, block mean 191 → 235, cross share above 200 0.8 → 4.7 %, summit-to-river 150 → 195; v2 is now clearly above vanilla on both seeds (+73 and +47 blocks at the highest point, block maxima 263 vs 190 and 208 vs 161). Generation time per batch did not change measurably. The earlier first-version run had shown a 240-block-wide water body near spawn (seed 12345, x 32, z -320), which is why the flat valley band and the river band were narrowed in v2. Not yet seen: terrain above 300 (the top slide starts at 336, so there is room for one more step if the owner wants it).

JonaCraft biomes on the surface (each confirmed by forcing the chunk and reading the biome at the surface, Highlands v2): alpine_meadow seed 12345 (640, -608) y 123 and seed 20261218 (384, 256) y 122, on the cross at seed 20261218 (-904..-872, 8) y 97-117 (3.5 % of the cross); old_growth_redwood seed 12345 (872, 8) y 118 and seed 20261218 (-1984, -1632) y 68; maple_wood seed 12345 (-224, -512) y 62 and (8, -888) y 93, seed 20261218 (672, 672) y 126 and (8, 728..776) y 90-100 (3.7 % of the cross). Note: the `locate` hit for redwood at seed 12345 (352, -256) is an underground lush-caves column, the surface there is another biome.

Overview images (outside the repository, session scratchpad, 1 px = 4 blocks, every saved full or proto chunk): `highlands-height.png` / `highlands-biomes.png` show the 640 x 640 block area x -1344..-704, z -448..192 of seed 12345 v2 with the stony massif, the river valley and the jagged ridge opposite; `highlands-cross-*.png` the whole cross.

**Where to look first in a client** (new world, "JonaCraft: Highlands", seed 12345): high peak at x -1074, z -28 (y 263) and (-1080, 8) (y 257); the mountain valley with river: walk from (-1080, 8) towards (-920, -152), the river floor lies around (-955, -117), the jagged ridge opposite around (-865, -207); alpine_meadow at (640, -608); old_growth_redwood at (872, 8); maple_wood at (8, -888). Seed 20261218: alpine meadow at (-888, 8), maple wood at (8, 744), snowy slopes summit (1928, -34) with a 64-block river at (1736, 168).

**Rivers.** Rivers stay vanilla noise isolines of the ridge noise: they form continuous curves, are wider than vanilla where the band is wide, and hold water only where the valley floor reaches sea level; in high mountain valleys the river biome can sit above y 63 without water. This is not hydrology (no downhill flow, no tributary network); the Hydrology prototype above remains the plan for that.

**Connection to `TerrainPreview`.** None. The pure sampler draws its own river centreline and valley profile; mapping that onto real terrain would need a custom chunk generator or density function type in code. The Highlands preset deliberately stays within vanilla density functions, so the sampler remains a design reference only.

**Mountain streams** (Highlands only, code feature `jonacraft_terra:mountain_stream`). Narrow streams that rise at springs on the slopes, run downhill and end in a valley river, the sea or a small pond.
- Planning (`StreamPlanner`, pure Java): the world is split into 64-block spring cells; each cell rolls a spring (chance 0.45, SplitMix64 hash of seed and cell) at a lattice point whose terrain lies between y 100 and 230. From there the path takes the steepest downhill step among 8 neighbours on a 4-block lattice (at most two flat steps, no loops), up to 128 steps (512 blocks; 64 before round 3). Where no step goes down (a closed basin of the noise terrain) the planner floods outward from the pit (fill and spill): a bounded priority flood over the lattice (at most 1024 points within 32 lattice steps (256 and 16 before round 3), 4-connected, ordered by the highest point on the way, then height, then position, so the result depends only on the pit) finds the lowest point of the rim from which the terrain falls lower than the pit. If the rim rises at most 2 blocks above the pit, the stream cuts a notch through it; if it rises up to 20 blocks (8 before round 3), the basin becomes a small tarn whose level lies 3 blocks below the rim (the flood points below the rim whose surrounding lattice corners are all in the tarn or above the rim), and the stream leaves the tarn at the outlet. The path is cut back to its first point inside the flooded area and rejoined over the flooded points by the shortest 4-connected route to the outlet. A higher tarn that touches a lower one swallows it (nested basins). At most 16 escapes per stream (8 before), and all floods of one plan together visit at most 4 x 1024 points. It ends as `WATER` at the first column whose ground lies at or below sea level (the water there sits exactly at sea level, the level of the sea, rivers and lakes of the Highlands), as `POND` (radius 2) where the rim is higher than 20 blocks or the flood bound is reached, or as `LAKE` (see "Lakes above sea level" below), or as `LENGTH`. Paths with fewer than 8 steps or less than 12 blocks of drop are dropped. The path is rasterised into 4-connected columns (diagonals become staircases), 1 block wide, 2 blocks after the first 8 steps, 3 after 32 steps; the water level never rises downstream (tarns are flat), stays at least one block below the interpolated terrain outside tarns and never goes below sea level. Each column has a top and a floor level: tarn and mouth columns hold several sources down to the ground.
- Terrain height: the final density of the noise router evaluated at noise cell corners (every 8 blocks in y, the lattice is on the 4-block cell corners in x/z), scanning from a fixed y 256 down (or up while solid) and interpolating the zero crossing the same way the chunk generator does. No chunk is loaded or generated. Measured against vanilla `getBaseHeight` (`/jonacraft_terra heights`, 256 lattice points each): mean difference 0.65 and 0.55 blocks, maxima 63 and 28 (a cave or overhang at the scan start inside a peak); cost 0.38-0.47 ms against 4.5-4.6 ms per point (0.04 ms since round 3, see "Stream cost" below). The first version used `getBaseHeight` directly (4.9 ms per sample).
- Writing (`MountainStreamFeature`, fluid springs step, appended after every vanilla feature so vanilla feature seeds are unchanged; it returns at once unless the noise settings are `jonacraft_terra:highlands`): one call per chunk, which plans every stream reaching the chunk and writes only the chunk's own columns. Heights and plans live in a shared two-generation cache (`GenerationCache`: 2 x 65536 heights, 2 x 2048 stream cells; when the young map is full it becomes the old one and the previous old one is dropped, hits in the old map move back, so there is no clear-all spike); every value is pure per seed, so two threads computing the same entry give the same result.
- Which columns get water (`StreamColumns`, pure Java) depends only on the plan and on structure pieces, never on blocks found in the world, so the result is the same in any generation order. A planned column is active unless it lies within 12 blocks (the beardifier reach) of a structure piece bounding box that overlaps its water level up to 4 blocks above; structure pieces are fixed before features run (structure references of the 3x3 chunks; a structure counts for a column only when its start chunk lies within 7 chunks of the column's chunk, because the feature step can read starts only within 8 chunks and a neighbour's reference may point 9 chunks away; reading those crashed world generation once more chunks had streams). An active column gets sources from its planned level up to a top source, and where an active neighbour's top source lies higher, falling water up to it with level-7 flowing water in the top cell. The top source is one higher than planned where vanilla would create a source there anyway (two sources beside the cell above, a source below it; this spreads, so it is a fixed point over the planned columns within 8 blocks of the chunk, blocked ones included, which only adds safe raises and keeps the structure lookup to the 3x3 chunks; the spreading is limited to 6 rounds, and a raise still due after that becomes a mossy cobblestone ledge instead, so wide flat water such as a tarn cannot carry a raise chain past the 8-block window). Where a higher neighbour lies in a spot cold enough to snow, its surface source may freeze (`freeze_top_layer` or later random ticks), so the step is replaced by a packed ice ledge (packed ice does not melt). Below its bed every active column is filled solid down to the lowest neighbour level, so a lower neighbour's source cannot run into a cave or overhang under it. A non-active column next to an active one gets banks at every source height of its neighbours, so a stream ends cleanly at a structure (and at the planned end) instead of spilling. The self-test simulates the vanilla fluid rules (new liquid state, source conversion, spreading down and sideways) on every written cell of about 39000 synthetic stream columns with blocked patches, cold patches, all cold surfaces frozen and none frozen, and finds no cell that would change; leaving out the raise or the ledge makes it fail. No fluid ticks are scheduled.
- Per column: water at the planned level, a firm floor (gravel, clay or mossy cobblestone on soil, some gravel on stone), up to 4 blocks cleared above (the clearing stops at air, leaves, logs or fluid; the column itself is always written), banks filled up to the water level in dry neighbour columns with the surrounding material (grass on top, stone for sand/gravel/snow). A tree growing later on a stream column places its leaves into the water as waterlogged leaves.
- Tunable data: `worldgen/configured_feature/mountain_stream.json` (cell size, chance, spring band, maximum and minimum steps, minimum drop); the self-test checks keys and ranges and that the placement list is empty and no biome lists the feature. The codec also rejects inconsistent values at data pack load (min above max for steps or spring height, steps above 128, a cell size off the 4-block lattice) instead of failing in every chunk.
- Debug (`/jonacraft_terra`, operator level 2): `streams [radius]` lists planned streams with wet, dry and structure-blocked columns; `heights [points]` compares the fast height with vanilla; `streamcheck start [radius]` snapshots every loaded stream column and its neighbours and schedules a fluid tick on every fluid cell, `streamcheck result` reports which blocks changed; `crystals [chunks]` counts citrine clusters. Radius and points are capped at 256, chunks at 16, and stream listings stop planning new cells after 5 s and say so.

Measured (headless dev server, seed 12345, Highlands, no client; 256 forced chunks x -1120..-880, z -200..40, no error lines from these features; one "Can't keep up" from the synchronous `forceload`): `/jonacraft_terra streams` finds 3 springs within 300 blocks of spawn and 6 within 200 of (-1000, -80). Loaded, fully generated streams, water present on the planned level at every centre column:
- spring (-972, 136, -252) → pond (-944, 68, -192): 113 centre columns (164 with the wider lower part), drop 68, water 93 of 93 loaded; levels 136 131 114 106 104 100 94 90 86 81 80 75 69 68.
- spring (-1116, 141, -176) → pond (-1156, 93, -200): 73 columns, drop 48, water 65 of 65.
- spring (-1040, 197, -92) → pond (-1020, 134, -120): 49 columns, drop 63, water 49 of 49.
- spring (-888, 134, 36) → pond (-864, 103, 60): 49 columns, drop 31, water 27 of 49; the other 22 are ice (cold biome, vanilla `freeze_top_layer` freezes the surface water like any lake).

Stability after the QA fixes (same seed and area, fresh world, no error lines): `/jonacraft_terra streamcheck start 200` at (-1000, -80) recorded 3517 cells around the 186 stream columns whose 3x3 chunks were ticking and scheduled 313 fluid ticks; `streamcheck result` 15 s later: "0 of 3517 recorded cells changed (180 were water)". Before these fixes the same check changed 15 cells, all explained: 10 steps that lost their source when the cold stream's upper surface froze, a source that ran into air under a higher column (twice), and one vanilla source conversion with the flowing cell it fed. A second forced area around the nearest village (-1408, -1264) has no stream within 200 blocks, so structure interruption is shown by the self-test only. `streams 4096` and `heights 4096` are refused by the argument cap ("Integer must not be more than 256").

Before the valley outlets every measured stream ended in a pond: ponds were local minima of the steepest-descent path (the noise terrain has closed basins), not the length cap, so raising the cap alone would not have connected them.

**Valley outlets** (fill and spill, notches and tarns, see Planning above). Chosen over a longer node cap (does not help with closed basins), a free breadth-first look-ahead (unbounded cost) and steering by density functions (would change the terrain): the bounded flood is a pure function of the pit, costs at most 256 extra height samples per escape, and changes the terrain only inside the stream bed and the tarns. Measured (headless dev server, fresh Highlands world, seed 12345, no client, 256 forced chunks per region, same commands before and after; "before" is commit 565e451):

| Region (centre, radius 256) | springs | ends water / pond / length | tarns, notches | longest stream | longest to valley water | noise samples | ms per planned cell | ms per chunk |
|---|---|---|---|---|---|---|---|---|
| A (-1000, -80) before | 8 | 0 / 8 / 0 | - | 113 columns, drop 68 (pond) | none | 2501 | 3.4 | 2.2 |
| A after | 16 | 4 / 10 / 2 | 16, 45 | 333 columns, drop 138 (length cap) | 133 columns, drop 134: (-1040, 197, -92) to (-966, 63, -150) | 8549 | 9.3 | 7.5 |
| B (-1784, 776) before | 5 | 1 / 4 / 0 (water at sea + 1) | - | 81 columns, drop 52 | 81 columns | 4299 | 3.4 | 1.9 |
| B after | 11 | 4 / 6 / 1 | 11, 44 | 265 columns, drop 38 (length cap) | 237 columns, drop 78: (-1852, 141, 772) to (-1964, 63, 656), joined by a second stream at the same mouth | 15537 | 10.3 | 7.2 |

Twice as many springs now pass the minimum drop, because streams no longer stop in the first hollow; per stream the noise samples grew about 1.7 times (A: 312 to 534). The higher cost per chunk is the price of the floods and of the extra streams; it is planning in the shared cache (each height and each plan computed once per area) and was not optimised further. Water mouths end exactly at y 63 (sea level). Every written centre column that was loaded held water at its planned level (for example 193 of 193 and 105 of 105 for the two B streams above).

Stability: `streamcheck start 200` then `result` 20 s later: A "0 of 9209 recorded cells changed (598 were water)" in three fresh worlds; B "0 of 7851" in the final fresh world, but 4 and 5 changed cells in two earlier fresh worlds of the same seed. All of those were at stream steps under or beside tree leaves (the extended `streamcheck result` prints the recorded column stacks): trees decorate after the streams, and later neighbouring chunks too, so their leaves replace the level-7 top cell of a step (the falling water below it then dries up) or turn a source into waterlogged leaves, which no longer lets the flowing cell above it fall, so it spreads one cell sideways. Whether those cells have already reacted before the snapshot depends on block-update timing, which is why the count varies. `streamcheck result` now also counts changed cells with tree leaves within one block. No step order fixes this (a later chunk's trees still overhang), so it was a known limit (fixed in round 3 without a step order, see "Leaves and stream water" below). The first after-run crashed world generation in region B: the structure check read a structure start 9 chunks away, outside the generation region, which only became reachable with the longer streams; fixed (structure starts more than 7 chunks from a column's chunk are ignored for that column).

Self-test additions: a basin with an outlet (streams cross it through the tarn), pits (notches and tarns), a nested basin (the inner ridge and the upper basin end up under the lower tarn's water), the same plans in shuffled order with a shared height cache (identical results), at most 411 height samples per plan, and the vanilla fluid simulation over every written cell including tarns, mouths at sea-level water and natural sea water beside them (1827218 checks, 190 streams).

Limits of the valley outlets: about a quarter to a third of the streams reach valley water in the two regions; the rest still end in ponds (rim more than 8 blocks above the pit, or the basin larger than the 256-point flood) or at the 64-step cap. Rivers and lakes are only recognised at sea level (the Highlands rivers are carved to sea level); a stream can still end in a pond a few blocks from a river. Tarns are flat water up to several blocks deep inside the planned basin; their banks follow the noise heights, so a tarn can be cut off where a carver or later feature removed its rim. Wide flat water ends raise chains after 6 rounds with a mossy cobblestone ledge (seen twice in the synthetic bowl, never counted in the world). Not seen without a client: how tarns, notches, ledges, the widened lower course and the mouths into the sea look, and whether the stream visibly joins the river water without a wall or gap (the plan puts the mouth source at sea level next to the existing water, and the stability check found no flow there, but nobody looked).

**Stream cost (round 3).** Profiled first (new `streams profile` line): in region A 543 spring cells are planned for 543 chunks, each cell exactly once (the shared cache works: 76 % of the lattice lookups were computed, the rest were hits), 465 cells are rejected after at most two height samples (no spring roll, spring outside the height band) and 78 plans give a stream with about 135 lattice points each. Planning was practically all noise sampling: 8549 samples at 0.73 ms each under load are 6.2 s of the 6.3 s planning time, and the feature without planning costs almost nothing. So the lever was the cost of one sample, not the number of plans or floods. A sample evaluated the final density about 11 times (scan from y 256 down), and each single-point evaluation recomputed the climate part of the router from scratch, because the vanilla cache markers (`flat_cache`, `cache_2d`) only work inside a `NoiseChunk`: continentalness, erosion, ridges and the large offset, factor and jaggedness splines (the Highlands offset even evaluates the vanilla offset spline twice). `StreamDensity` is a copy of the router in which every `flat_cache`/`cache_2d` marker is a last-column memo (the wrapped functions are two-dimensional, which is why vanilla may cache them per column) and every other marker and referenced function a last-point memo; equal subtrees share one memo, copies are pooled per thread. The values are the router's own, so heights and plans are unchanged: `heights` compares both scans on 256 points per region and finds 0 differences, and both regions list exactly the same springs, ends, tarns, notches and profiles as before. A coarse-start scan (start above a 32-block grid's heights) was tried as well; it gave the same heights but saved little once the climate part was memoised, so it was left out.

| Same machine, fresh world, seed 12345 | baseline (d9c890a) | memoised |
|---|---|---|
| noise sample, under worldgen load | 0.73 / 0.71 ms | 0.051 / 0.049 ms |
| noise sample, `heights` (server thread) | 0.53 / 0.64 ms | 0.042 / 0.044 ms |
| per planned spring cell (A / A+B cumulative) | 11.6 / 13.0 ms | 0.97 / 1.03 ms |
| per chunk, planning included (A / A+B) | 10.1 / 9.6 ms | 1.07 / 0.89 ms |
| streams A / B | 16 / 11, ends A {LENGTH 2, POND 10, WATER 4}, B {1, 6, 4} | identical |
| `streamcheck` A / B | 0 of 8944 / 2 of 7401 (both at leaves) | 0 of 8944 / 2 of 7401 (both at leaves) |

(The round-2 table above measured 7.5 ms per chunk on a quieter machine; the baseline was rerun here on the same machine as the new code.) Planning is now about a tenth of the old ~2 ms per chunk before the basin extension, leaving room for the larger bounds below.

**Leaves and stream water (round 3).** The leaf cases of round 2 came from trees that decorate after the stream feature (in the same chunk, or in a later neighbouring chunk) and put leaves or waterlogged leaves into a stream cell. Terra now has one mixin, `TreeFeatureMixin`, at the head of the static `TreeFeature.validTreePos` (the check every vanilla tree, trunk placer and foliage placer uses before placing a log or a leaf). It answers false for a water block whose column is a planned stream column (`StreamCache.guardsWater`, using the pure plan of that chunk, memoised per chunk in a bounded `GenerationCache`), so no tree part replaces stream water. The answer depends only on the plan and on the block being water: whenever a tree runs after the stream water exists, it is refused there; a tree that runs before the stream feature of that chunk (a neighbour chunk's tree) finds no stream water yet, and the stream feature then writes its water cells over whatever is there (the water cells of a column are always written). The guard runs only during world generation (`WorldGenRegion`): a sapling or bone meal tree grows as in vanilla and the server thread never plans streams for it. Natural water outside planned columns, other worlds and vanilla presets are untouched (the guard returns at once for anything else; `guardsWater` is false unless the Highlands stream cache exists). The self-test got a leafy mode: leaves beside and above every written column, with the fluid simulation run over the same cells, still finds no cell that would change.

| `streamcheck` in fresh worlds (seed 12345, radius 256) | A (-1000, -80) | B (-1784, 776) | C (-1176, 368) |
|---|---|---|---|
| before (d9c890a and after goal 1) | 0 of 8944 | 2 of 7401, both at leaves | - |
| with the guard, 6 fresh worlds | 0 in all 6 (8944 cells, 11050 with the larger bounds below) | 0 of 7401 in all 6 | 0 of 65278 (final world, lake region below) |

Every run also reported 0 changed cells with leaves within one block. Limits: water anywhere in a planned column counts as occupied for trees, also water far below the stream (an aquifer), so a tree there is refused where vanilla would have allowed it (rare, harmless). The guard covers only code that asks `validTreePos` (all vanilla trees); a huge mushroom or another mod's feature that places blocks without it is not covered. Leaves of an earlier neighbour tree that hang beside the stream (not in a stream cell) stay, which the fluid simulation covers. Six fresh worlds with 0 against round 2's leaf cases in two of three B worlds is good evidence, but a count, not a proof.

**Lakes above sea level (round 3).** The Highlands noise aquifer fills some closed basins with water above sea level (lakes, mostly a few blocks deep). A stream used to flood such a basin as if it were dry and end in a tarn or pond beside or inside the lake. Now the planner asks the terrain at every pit, before the flood, whether water stands there (`Terrain.water`, pure per seed). If the surface lies above sea level and at or above the pit, the stream ends `LAKE`: the mouth is the first column whose ground lies at or below the lake surface while the incoming level is still at or above it, and its water sits exactly at the surface; water columns of that stream below the surface within 8 blocks of the mouth (the inner part of the last steps; tarn columns keep their level) are raised to it, so the stream does not lie as lower sources inside the lake. Where the rasterised path never reaches such a shore column (the lake sits in a pit the plan cannot reach below its level) it ends as a pond as before.
- In the game `Terrain.water` is `LakeProbe`: a one-column `NoiseChunk` built once per world (no structures, beardifier 0) that answers the vanilla aquifer for that column: its preliminary surface level is computed for the queried column itself (the vanilla one comes from the quart cache of a real chunk), then `Aquifer.computeSubstance` is asked upward from the stream's terrain height in the vanilla fluid picker (lava below y -54, water up to sea level as the global level) with the density interpolated in y between noise cell corners, at most 48 blocks up. It returns the top of the water it finds, or nothing. Memoised per column in a bounded `GenerationCache`, 0.19-0.29 ms per query, 1.3-2.4 queries per chunk. Planning stays pure (no chunk is read).
- Fail safe: the writer banks every dry cell beside a stream column and never replaces fluid cells with banks, so a lake that is really there takes the stream in, and if the probe is wrong (no lake there) the mouth is a pond held by its banks. The self-test builds a round basin with a lake 3 blocks deep and runs the vanilla fluid simulation with the lake present (stream joins at the surface, no cell changes) and with the lake missing (still no cell changes); planning without the lake gives no `LAKE` end; switching off the raise of the inner columns makes it fail.
- Debug: `streams` prints a `lakes` line (queries, hits, ms per query) and compares the probe with the loaded world on a 16-block grid and at the probe's positive pit columns; `streamtune <radius> <maxRise> <maxFlood> <floodRadius> <maxEscapes> <maxNodes>` plans an area again with other basin bounds and reports ends, tarns, notches, lake mouths, time and new noise samples, without writing a block (used for the bounds below).

Measured with the round-3 bounds of the next section:

| Measured (seed 12345, fresh world, radius 256) | result |
|---|---|
| `streams lakes` A and B: probe against the loaded world on a 16-block grid | 373 and 355 columns, no surface water above sea level in the world nor in the probe |
| A run: the probe's positive pit columns (anywhere in the planning reach) that were loaded | 12 of 12 with the same water top in the world |
| `streamtune 1536` around A (268 springs) | 4 `LAKE` ends, all into one lake near (-1180, 79, 377) |
| region C (-1176, 368) in the game | 4 `LAKE` ends, mouths at y 79 (lake surface 79), every loaded centre column wet except one each in two streams (not looked into); `streamcheck` 0 of 65278; the pit check listed 0 loaded positive pit columns here (not explained) |
| C before the inner-column raise | 5 changed cells at (-1180, 75, 376): stream sources below the lake surface inside the lake |

How reliable: the probe follows the vanilla aquifer code path, so positives that were checked matched exactly; what it does not see is listed here. The density between noise cells is interpolated like the chunk generator does, but without structure terrain adaptation (lakes beside structures), and the erosion/depth values that vanilla takes from the quart cache matter only in the deep dark, not at the surface. Carvers and features (vanilla lake features, springs, a carver that cuts a lake's rim) are not known, so such water is neither found nor protected against; a lake whose surface is not over a pit of the lattice (a lake on a slope held by a barrier, or water seen only between lattice points) is not found. Lakes are rare in the Highlands: in the two regions of the tables no lake was within reach at all, so false negatives could not be counted, only the 12 positives. The fail safe with a missing lake is shown in the self-test only, not in the world (no wrong positive was found to look at). Not seen without a client: how the mouths look at the lake shore.

**More streams to valley water (round 3).** With a sample now about 14 times cheaper, the basin bounds were raised. Variants were compared with `streamtune` on the same areas (pure planning, no blocks written), then the chosen one was run in fresh worlds:

| Bounds: max rise / flood points / flood radius / escapes / max steps | A (-1000, -80): water of springs | B (-1784, 776) |
|---|---|---|
| 8 / 256 / 16 / 8 / 64 (round 2) | 4 of 16 (25 %) | 4 of 11 |
| 16 / 1024 / 32 / 16 / 128 | 11 of 18 | 11 of 12 |
| **20 / 1024 / 32 / 16 / 128 (chosen)** | **15 of 20 (75 %)** | **12 of 12 (100 %)** |
| 24 / 2048 / 48 / 24 / 128 | 17 of 20 | 13 of 13 |

In the game with the chosen bounds: A ends {WATER 15, POND 4, LENGTH 1} with 37 tarns and 52 notches; B {WATER 12}; a wider plan of radius 1536 around A has 268 springs ending {WATER 194, LAKE 4, rest pond or length}, 74 % at valley water. The max rise had the largest effect in the variants; the 24-block variant was left out for the deeper tarns and the larger flood. More springs pass the minimum drop because fewer streams stop early, which is why the spring counts grow.

| Cost per chunk, planning included, fresh world (seed 12345) | ms |
|---|---|
| baseline (d9c890a), A | 10.1 |
| memoised samples, round-2 bounds, A | 1.07 |
| chosen bounds + lakes, A as the first region (1186 plans at 1.46 ms) | 3.22 |
| chosen bounds + lakes, C as the first region | 3.83-3.90 |
| cumulative after two regions / after three regions | 2.27-2.34 / 1.73-1.75 |

The planning reach grows from 328 to 648 blocks ((max steps + flood radius + 2) x 4), so the first area generated in a fresh world plans many cells around it that its neighbours reuse later; the cost per chunk falls as more of the world is generated. The 2-3 ms target is met in the running world but not for the first region of a fresh world (3.2-3.9 ms), which was accepted for three times as many streams reaching water. Every height check still matched the unmemoised scan (0 differences), and `streamcheck` stayed at 0 (see the leaves table). Limits: tarns can now be about 17 blocks deep (the self-test bounds water minus floor by max rise + 1) and larger flat water bodies in high basins; rims are still cut by at most 2 blocks and otherwise filled, so there are no deep cuts, but the look of these deeper tarns has not been seen without a client. The remaining ponds are rims above 20 blocks or basins larger than the flood; `LENGTH` ends remain at 128 steps.

**QA fixes (round 3).** `streamtune` arguments are capped (radius 16-2048, max rise 0-64, flood points 1-8192, flood radius 1-64, escapes 0-64, steps up to the codec's 128; anything else is refused with a message) and the command stops planning new cells after 20 s and says the result is incomplete. `streams` skips its lake check when the 5 s planning budget ran out (the check could plan more cells). The tree guard only acts in world generation (see above). The lake raise only touches columns within 8 blocks of the mouth and never tarn columns. All floods of one plan share a budget of 4 x the flood points (4096), which bounds the work and the tarn columns of one plan; a flood that would exceed it ends the stream in a pond. The lake probe returns "no water" instead of a false surface when the water goes on past its 48-block scan. Stream caches are kept per level instead of one static cache for the last level used. StreamSelfTest now plans with the shipped `max_nodes` 128 (WorldgenDataSelfTest checks they agree), adds a large shallow basin (110 x 240 blocks, floor 3 below its rim) whose streams run into the flood-point limit, and asserts a fixed ceiling of 2000 terrain samples per plan (measured 1309, that basin; about 65 ms at the game's 0.05 ms per sample).

Remaining known limits of this kind: one plan can still hold up to 4096 flood points and up to 16 tarns in memory while it runs, and a cached plan with large tarns could in the theoretical worst case list up to 4096 x 16 tarn columns (bounded by the flood budget; the size of real plans was not measured). The tree guard covers only code that asks `validTreePos`.

Older limits: the terrain height ignores carvers and surface features, so a stream can cross a carved cave mouth or end at a planned bank that a later feature changed; a column inside a structure margin interrupts the stream (it ends against banks on both sides). No meanders, no erosion of a real valley: the channel is at most one block deep below the planned level plus banks. Streams in cold biomes freeze, and their steps are packed ice ledges. Blocks outside the written columns and banks are assumed solid where the self-test needs it (terrain below a bank, ground of unplanned columns); a carver or later feature that opens them can still let water out. Not seen without a client: how the water steps and ice ledges look, whether banks look natural on steep slopes, and how an interrupted stream looks next to a village.

**Citrine grottos** (Highlands only, code feature `jonacraft_terra:citrine_grotto`). An original crystal family in warm honey-gold, clearly apart from the violet vanilla amethyst and from our blue/violet cross-model clusters:
- Blocks: `small_citrine_cluster`, `medium_citrine_cluster`, `large_citrine_cluster` (vanilla amethyst cluster class: six facings, waterloggable, breaks without support, pickaxe; collision boxes 4/9/13 high, light 2/3/5), `citrine_block` (pickaxe, drops itself). Item `citrine_shard`; four shards make a citrine block. Silk touch keeps a cluster; otherwise small 1, medium 1-2, large 2-4 shards, raised by Fortune with the vanilla ore formula (as amethyst clusters), then explosion decay. Creative tabs: clusters in natural blocks, block with the stones, shard in ingredients.
- Look: real 3D element models, not cross planes. Each cluster is a group of square prisms (3, 5, 7 crystals) that stand upright, turn 45 degrees or lean 22.5 degrees outward, each with a stepped pointed tip; all faces map onto one 16x16 facet texture `citrine_crystal` (lit facet, shaded facet with an internal streak, bright tips). `citrine_block` shows packed upright crystal columns with chevron fractures; the shard icon is a single diagonal prism with an outline. All three textures are original pixel art drawn by `terra/tools/crystals/gen_citrine.py` (standard library only), the models are written by `terra/tools/crystals/gen_citrine_models.py`; rerun both after changes.
- Sound: no new sound files; the vanilla amethyst cluster and block events played at pitch 1.4 / 1.3 (a brighter chime than amethyst).
- Generation (`CaveCrystalFeature`, appended last to the underground decoration step of every overworld biome, inert unless the noise settings are `jonacraft_terra:highlands`): 4 attempts per chunk at y -56..48; an attempt needs cave air at its origin, then tries 64 random air blocks within radius 5 and grows a cluster from a random sturdy stone or deepslate face next to each (floor, wall or ceiling, all six facings), large ones near the centre and small ones at the edge. Every write lies within 6 blocks of an origin inside the chunk.

Measured (headless dev server, fresh Highlands world, seed 12345, no client, no error lines; the earlier loot and recipe parse errors of the unregistered citrine ids are gone): `/jonacraft_terra crystals` counts 35 clusters in the 49 loaded chunks around spawn (0.71 per chunk) and 273 in 289 loaded chunks around (-1000, -80) after forcing 256 chunks (0.94 per chunk): small 106, medium 101, large 66; facing up 70, down 58, north 39, south 38, west 36, east 32 (floors, ceilings and all four wall directions). First cluster at (-1130, -36, -208). The same run repeated the stream numbers above exactly (same world seed, fresh world), so the streams are deterministic across worlds and runs.

Self-test (`WorldgenDataSelfTest`, 60206 checks): ids, block states with the six cluster rotations, element models (inside the block, vanilla rotation angles, every face on the `#crystal` facet texture with uv inside it, each size taller than the one before), texture count, shard drops per size with silk touch, recipe, pickaxe tag, both languages, grotto configuration (our feature type, the three sizes, radius at most 7, at most 8 attempts per chunk, below y 48) and that no biome file lists a code-placed feature.

Limits: clusters only grow on base stone (stone, deepslate, granite, diorite, andesite, tuff), not on ores, dripstone or calcite; grottos ignore water-filled caves (origin must be air); no budding block and no regrowth; light is block light only (the texture is not emissive). Not verified without a client: the models and textures in game, the soft light in a dark cave, the pitched sounds.

**Only a client can judge:** mountain silhouettes and whether the valleys read as valleys, how the wider rivers and floodplains look, snow and stone surfaces on the raised peaks, cave and ore distribution under higher terrain (ore heights are vanilla and absolute, so mountains have more stone above the ore bands), sky/cloud height relative to the new peaks, and client FPS with the taller columns.

## Development prototype: valley floodplain ("Bergtal-Aue") and stream banks ("Bachufer")

**What exists.**
- **Alder** (`alder_*`): the fourth wood family through `WoodFamily`. It has the 15 family blocks (log, wood, stripped log and wood, planks, stairs, slab, fence, fence gate, door, trapdoor, button, pressure plate, leaves, sapling), standing, wall and hanging signs, sign items, an `alder_logs` tag, the larch family's recipes, loot, stripping, flammability and composting, and twins in every vanilla tag that lists larch. Map colours: terracotta orange planks, terracotta black bark.
- **Two tree forms** (data features, both checked on the sapling with `would_survive`):
  - `alder`: a single straight stem 7-11 high with a narrow blob crown, radius 2 and height 4.
  - `alder_clump`: a multi-stemmed alder with the cherry trunk placer, 1-3 side stems at most 3 out, and small blob crowns.
  - The sapling grows the clump in 20 % of cases.
- **Plants**:
  - `sedge` (Segge): a waterline grass. It grows on soil, sand, gravel and clay, drops only with shears, and is replaceable.
  - `marsh_marigold` (Sumpfdotterblume): a flower giving yellow dye.
  - `meadowsweet` (Mädesüß): a flower giving white dye.
  - Both flowers are in `small_flowers`, compostable and flammable.
- **`river_pebbles`** (Flusskiesel): a sea-pickle-like block with 1-3 stones.
  - It waterlogs and stacks by right-clicking with the item.
  - It needs a sturdy face below, has no collision, and is mined with a pickaxe.
  - Each stone drops one pebble (explosion decay). Four pebbles craft into cobblestone.
- **No wet ground block.** Mud, clay and coarse dirt already cover the natural uses, and a new soil block would need its own farming and drop rules.
- **Biome `valley_floodplain`**:
  - Plains layout, temperature 0.6, downfall 0.8, lush green grass and foliage.
  - Vegetation: alders, sedge patches only next to water, marigold and meadowsweet patches, tall grass, sugar cane and pumpkins.
  - Spawns: no wolves, frogs added.
  - It is also in the `terra_preview` checkerboard.
- **Stream banks**: `StreamBanks` is pure; `MountainStreamFeature` writes the result.
  - Every bank column of a stream plan that is not a planned stream column is hashed by position: 16 % pebbles (1/2/3 stones at 50/30/20), 14 % sedge, 8 % moss carpet, the rest bare.
  - The block is set only where the ground is sturdy and dry at the bank level or one above it, with air above.
  - Sedge that cannot stay there becomes a pebble.
  - Writes stay inside the chunk. Planning is unchanged: only the plan and the position decide, and no block is read for the decision.
  - Which decoration a bank column gets is pure. Whether it is placed depends on what already stands in that column when the chunk decorates (for example plants a neighbour chunk's features put there first). So single pebbles, sedge or moss can differ between two runs of one seed; the stream water itself does not.

**Selection (Highlands only).** `gen_highlands.py` cuts the vanilla multi-noise boxes at the rule's bounds before merging. It relabels the surface boxes (depth 0 or 1) of plains, sunflower plains, forest, flower forest and taiga where all of these hold:
- weirdness |w| is in 0.08-0.15 (the band beside the Highlands river band, which is |w| < 0.08; vanilla's is 0.05),
- continentalness is in -0.11..0.30,
- erosion is in -0.2225..0.55 (swamps and windswept erosion keep their biomes),
- temperature is in -0.45..0.20.

Result: 134 of 15 753 split boxes, merged into 14 floodplain entries of `world_preset/highlands.json`. Vanilla presets, the nether, the end and the preview preset's own list are untouched (the preview only gains a checkerboard cell).

**Self-tests** (hooked into `check`):
- `WorldgenDataSelfTest`, 85 085 checks:
  - Alder ids, states, models, textures, loot, recipes and tags.
  - Both tree features: trunk and foliage limits, decaying leaves, `would_survive` on the sapling.
  - Grove placement: at most 4 a chunk, dry ground only.
  - The biome file: steps, own features only in steps 7 and 9, spawners, colours.
  - Patches: bounded, air only, sedge only beside water.
  - River pebble states, shapes, loot and the recipe.
  - Floodplain selection by nearest match over 8640 surface climates: the floodplain wins 228 of them, every one inside the rule, and it wins all 96 lowland climates of the rule.
- `StreamSelfTest`, 3 858 746 checks: bank decorations stay in their chunk and only on bank columns. They are never on a planned or written stream column, are the same in any shifted window, and sit in a cell that is air in the fluid model. No written water stands above that cell, and none beside it can spread into it: 2922 of 7863 decorated cells in the cone scenario are beside falling water, which never spreads sideways. Over all scenarios 17 518 bank columns are decorated. The shares hold within 1 % over 360 000 positions.

**Server runs** (headless, seed 12345, Highlands, fresh worlds, no client; three runs, 0 ERROR or Exception lines in each; one "Can't keep up" per `forceload`):

| Measured | result |
|---|---|
| Region A (-1000, -80), radius 256, same commands as the baseline | 20 springs, ends {WATER 15, POND 4, LENGTH 1}, 37 tarns, 52 notches (identical) |
| A `streamcheck` (2 fresh worlds) | 0 of 11 315 recorded cells changed (baseline: 0 of 11 050; more cells are now recorded around the same 1061 columns) |
| A cost per chunk, planning and bank decoration included | 3.30 and 3.71 ms (baseline 3.1-3.2; this machine varies by this much between identical runs) |
| A floodplain | none within 8 chunks (stony peaks, forest, savanna, grove, plains, river) |
| Nearest floodplain (`locate biome`) | from A (344, -1264), 1791 blocks; from (2000, 2000) 2422 blocks; from (-3000, 1000) 1651 blocks |
| Floodplain region F, 400 loaded chunks within 16 of (344, -1264) | floodplain 556 of 6400 surface columns (8.7 %) at x 334..506, z -1422..-1106, beside 1165 river columns and among plains (3473) and forest (1133) |
| F plants, first grove density (0-3 trees a chunk) | 68 alder logs and 527 alder leaves in the floodplain, about 8 trees |
| F plants, shipped density (1-4 a chunk) | 157 alder logs and 1176 alder leaves in the floodplain (about 18 trees; the debug counter finds 14 upright logs on soil), 105 sedge, 30 marsh marigold, 73 meadowsweet; no alder outside the floodplain |
| F `streamcheck` | 0 of 2616 cells changed (1 spring, ends WATER) |
| Bank decoration, A run (counters since start, 565 chunks) | 456 planned: 150 pebbles, 89 sedge, 64 moss placed, 153 skipped. In the 289 loaded chunks around A: 71 pebble blocks, 49 sedge, 29 moss carpets |

**Choices.**
- Floodplains are rare. They sit only on the lowland strips beside rivers, inside the rule above, which is why A has none. The strip width follows the |w| 0.08-0.15 band.
- The grove density was doubled after the first measurement (8 trees on about 35 chunk-areas of floodplain looked like plains with a stray tree). It is still an open meadow with clumps.
- A third of bank decorations are skipped, mostly where the noise ground differs from the bank level (carvers, later features, steep banks). That is accepted rather than forcing ground.

**Not shown.**
- Nothing was looked at in a client. That covers how the floodplain, the alder shapes (especially the cherry-placer clumps), the pebble models and the bank decoration look, and whether alder leaves read as alder next to maple and larch.
- Textures:
  - Drawn new (checked as enlarged previews only): log, log top, stripped log and top, planks, leaves, sapling, sedge, marsh marigold, meadowsweet, pebble block and item.
  - Door top and bottom, trapdoor, door, sign and hanging sign items, sign entity textures and hanging sign GUI were first a palette remap of the larch art. They are now drawn new by `terra/tools/alder/paint_alder.py`, and no longer follow the larch layout:
    - one red-orange cut-alder ramp with dark iron fittings
    - the door has three boards, a four-pane window and nailed battens
    - the trapdoor is a framed panel with four vent slots
    - the signs are two nailed boards; the hanging sign bar is stripped alder
    - the hanging sign chains are iron grey (the remap had made them brown)
    - the sign layouts (64x32) and their transparent areas are unchanged
    - checked as enlarged previews only
  - The sapling and the sedge were redrawn in round 2 (see below).
- Gameplay that was not tried: pebble stacking by hand, sapling growth of both forms, shears drop of sedge, the cobblestone recipe, frog spawns, composting.
- Not checked against structures: decoration next to village terrain (bank columns are not gated by the structure margin; the banks themselves never were).
- The tree counter of `/jonacraft_terra valley` missed some trees in this round (upright log on soil only); round 2 replaces it with connected log groups. Logs and leaves are counted exactly.
- One seed, three regions.
- Debug: `/jonacraft_terra valley [chunks]` (operator level 2, chunks at most 16, 5 s budget, loaded chunks only) prints surface biome columns, alder trees, logs, leaves, valley plants, pebbles and moss in and outside the floodplain, plus the bank decoration counters.

### Round 2: floodplain on mountain valley floors

The round-1 rule hit only lowland strips beside rivers. Real valley floors between Highlands mountains look different in the noise. A survey of seed 12345 classified grid points by terrain: lowest within 48 blocks (+4), slope at most 3 per 8 blocks, and at least 40 blocks of relief within 160. These floors have:
- erosion -0.78..-0.375,
- |w| mostly below 0.05 (the valley slice),
- continentalness mid to far inland,
- mostly temperate to warm temperature,
- height y 80-95,
- vanilla biomes plains, sparse jungle, forest and jungle.

The old rule (|w| 0.08-0.15, t at most 0.2, erosion at least -0.2225) missed all of them.

**Rule now (union, surface depth 0 or 1 only).**
- River banks: unchanged from round 1.
- Mountain valley floor:
  - |w| ≤ 0.08 (the Highlands river band itself; river biomes keep their boxes),
  - erosion -0.78..-0.375,
  - continentalness ≥ -0.11,
  - temperature -0.45..0.55,
  - any biome except a kept list.
- The kept list: old growth redwood, maple wood, alpine meadow, rivers, swamps, shores, beach, mushroom fields, desert and the badlands.

Result: 22 floodplain entries in `highlands.json` (8 of them valley floor). Vanilla presets are untouched. The self-test checks:
- every floodplain box is exactly one of the two parts;
- 72 of 72 dry mountain-valley climates and 96 of 96 lowland bank climates resolve to the floodplain;
- the floodplain holds at most 10 % of the surface grid (330 of 8640).

**Measured** (headless, seed 12345, fresh world, 0 ERROR or Exception lines). Grids come from the new `climate` command, which samples the noise without loading chunks, every 8 or 16 blocks. Before/after on the same grid uses a nearest match against both preset files; the after-preset agrees with the game at 99.95 %.

| Measured | before | after |
|---|---|---|
| Floodplain share, 66 049 points within 2048 of A | 0.29 % | 3.31 % (1719 points near mountains, 464 away) |
| Floodplain share, within 512 of A | 0 % | 10.9 % |
| Stream mouths within 512 of A with floodplain within 24 blocks / course within 8 blocks of it | 0 of 46 | 23 / 20 of 46 |
| Same, within 2048 of A | 10 of 425 | 94 / 74 of 425 (WATER ends 73 / 59 of 307) |
| Same, within 512 of F (344, -1264) | 10 of 25 | 12 / 7 of 25 |
| `valley 16` at A (-1000, -80) | 0 of 6400 | 0 of 6400 |
| `valley 16` 500 blocks west of A at (-1500, 140), the valley the A streams drain into | not measured | 2958 of 6400 columns (46 %), beside jungle 1453 and plains 1398; 291 alder trees inside, 4 outside |
| `valley 16` in F | 556 of 6400 | 556 of 6400 (bank part unchanged) |
| A streams 256 / `streamcheck` / cost | 20 springs, ends 15/4/1 | identical; 0 of 11 315 cells changed; 3.32 ms per chunk |
| F `streamcheck` | 0 of 2616 | 0 of 2616 |

**Why A itself has none.** Within ±256 blocks of A, none of the 4225 grid points (8-block step) is a valley floor by the terrain test above: 3666 are slope, 440 are below sea level (river, lakes), 119 other. Heights there run from y 40 to 280, spread evenly, so it is the flank of a range. Of the area, 32 points become floodplain, all at the south-west corner (x ≈ -1250, z ≈ 130), where the floor of the valley west of A begins.

**Replaced biomes** (share of each that goes to the floodplain, 66 049-point grid, overall / near mountains / away from them; near means at least 40 blocks of relief within 160):

| biome | overall | near mountains | away |
|---|---|---|---|
| sparse jungle | 19.1 % | 23.4 % | 10.7 % |
| bamboo jungle | 13.7 % | 11.7 % | 16.7 % |
| dark forest | 11.9 % | 9.2 % | 18.9 % |
| plains | 6.8 % | 10.7 % | 0.6 % |
| sunflower plains | 4.6 % | 6.2 % | 0 % |
| forest | 3.2 % | 4.5 % | 1.0 % |

No old floodplain point is lost. Floodplain heights: 1625 points at y 80-99 and 471 at y 60-79. Slope per 16 blocks: 840 at 0-3, 694 at 4-7, 280 at 8-11, then a tail; 69 points (3 %) have 32 or more.

**Other round-2 changes.**
- The `valley` tree counter now counts connected groups of alder logs (26-neighbourhood). A tree counts as in the floodplain when its lowest log is. Limits: trees cut by an unloaded chunk border count only their loaded part (and may be classed by a higher log), and trees whose logs touch count as one.
- New debug command `/jonacraft_terra climate <radius 64-2048> <step 4-256>` (operator level 2, at most 70 000 points, 20 s budget). It logs one line per point (height and the six noise values with the biome), and for each stream whose spring is inside, the mouth and course checks above.
- The sapling was redrawn as a thin grey-brown whip with alternate twigs, blunt notched leaves and a catkin. The sedge was redrawn as an arching keeled tuft with two seed spikes. Both were checked as enlarged previews only.
- Sedge is in the visuals pass-through plant tag, so attacks go through it like alpine grass.

**Choices the owner may reverse.**
- Warm valleys are included: jungle, bamboo jungle and dark forest valley floors become floodplain, which is a large share of them.
- The kept list keeps redwood, maple, alpine meadow, swamps, shores and dry biomes.
- Lake shores above sea level are not a separate part. Lakes are rare and mostly sit in the valley floors anyway.

**Not shown (round 2).**
- Nothing was seen in a client: whether the valley floodplain reads as a valley, and how it looks against jungle edges.
- About 3 % of floodplain points sit on slopes of 32 blocks per 16, and a few sit below sea level (noise heights, before carvers).
- "Away from mountains" losses are measured only on this seed's 4096×4096 area.
- Sedge is rare in the valley floodplain (25 blocks in the west region), because it grows only next to water.
