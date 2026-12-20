# JonaCraft Building — objects on low and partial blocks

Module `building/`, mod id `jonacraft_building`, jar `jonacraft-building-0.1.0-alpha.1`, MIT, common side (server
and client). Depends on Fabric API, Minecraft 1.21.1, Java ≥ 21; no compile dependency on other JonaCraft modules.

Goal: lanterns, torches, candles, flower pots and floor heads can stand on slabs, stairs, carpets, closed trapdoors and the
JonaCraft side tables, and sit on the **real** top surface instead of floating or being refused.

## 1. Analysis (from the 1.21.1 bytecode, official Mojang names)

Who decides support:

| Object | Survival check | Popped when the support goes? |
|---|---|---|
| Lantern / soul lantern (standing) | `LanternBlock.canSurvive` → `Block.canSupportCenter(level, pos.below(), UP)` | yes (`updateShape` from the connected side) |
| Lantern (hanging) | same method, `canSupportCenter(level, pos.above(), DOWN)` | yes |
| Torch, soul torch, redstone torch (standing) | `BaseTorchBlock.canSurvive` → `canSupportCenter(level, pos.below(), UP)` | yes (`updateShape`, direction DOWN) |
| Candle (1–4) | `CandleBlock.canSurvive` → `canSupportCenter(level, pos.below(), UP)` | **no** — `CandleBlock.updateShape` only handles water and calls `AbstractCandleBlock.updateShape`; `canSurvive` only gates placement |
| Candle on cake | `CandleCakeBlock` (separate block) | untouched |
| Flower pot, potted plants | **no `canSurvive` override** (always true) | no — place anywhere, floats over low blocks |
| Skull / head (floor, `SkullBlock`: skeleton, wither skeleton, zombie, player, creeper, dragon, piglin) | **no `canSurvive` override** (neither `SkullBlock` nor `AbstractSkullBlock`) | no — floats over low blocks |
| End rod | directional, free-standing | — |
| Sea pickle | `BushBlock.mayPlaceOn`: non-empty collision face at the top boundary or sturdy face | not touched (would need a separate rule) |
| Amethyst cluster / buds | `isFaceSturdy(..., FULL)` on the attached face | not touched |
| Pressure plates | `canSupportRigidBlock || canSupportCenter` | not touched |
| Carpet | `!below.isAir()` | already goes anywhere |

`canSupportCenter(level, pos, UP)` = `isFaceSturdy(level, pos, UP, SupportType.CENTER)` = the support shape's face
**at the block boundary (y = 1)** must contain the 2×2 px centre column `box(7, 0, 7, 9, 10, 9)`.

What vanilla does on each support (lantern, torch, candle — all three use the same check):

| Support | Vanilla | With this module |
|---|---|---|
| full block | ✔ | ✔ (unchanged) |
| bottom slab (top y = 0.5) | ✘ refused | ✔, seated at 0.5 |
| top slab | ✔ | ✔ (unchanged) |
| stairs, bottom half | ✘ (the centre straddles the step edge at z = 8) | ✔, at y = 1, half the footprint on the upper step |
| stairs, upside down | ✔ | ✔ (unchanged) |
| fence post / wall post | ✔ (post reaches the boundary, centre covered) | ✔ (unchanged) |
| closed bottom trapdoor (top 3/16) | ✘ | ✔, seated at 3/16 |
| open trapdoor | ✘ | ✘ (no surface under the footprint) |
| carpet on a block (top 1/16) | ✘ | ✔, seated at 1/16 |
| `jonacraft_furniture:*_side_table` (top 14/16, 14×14 px) | ✘ | ✔, seated at 14/16 |
| `jonacraft_furniture:*_dining_table` (top at 16/16, full) | ✔ | ✔ (unchanged) |
| `jonacraft_furniture:*_wall_shelf` (board 7 px deep at one side) | ✘ | ✘ — see limits |
| brewing stand (rod is the highest point) | ✘ | ✘ for lantern/torch; candle (2×2 px) fits on the rod |

Flower pots and heads are never refused by vanilla; they float 0.5 above a bottom slab. For pots this module only
changes the seating.

## 2. Mechanism

### 2a. Support rule (`SupportMath`, pure Java)

Input: the supporting block's **outline shape** (`getShape`, what the player sees, so a fence counts with its 16 px
post, not its 24 px collision) as boxes, and the object's footprint (XZ bounds of its own shape). The footprint is
sampled on a 1/16 grid. For each sample the column top is the highest box top above it. The object rests on the
highest column top **H** under its footprint; **coverage** = fraction of samples whose column reaches H.

Supported ⇔ `0 < H ≤ 1` and `coverage ≥ low_support.min_top_coverage` (default 0.5). Seat offset = `H − 1` when
`H < 1`, otherwise 0.

Exclusions: the block below is air, in `#jonacraft_building:low_support_objects` (objects never support objects —
this also keeps the shape lookup free of recursion) or in `#jonacraft_building:never_support` (cake, candle cakes,
scaffolding, powder snow, fire, piston parts).

Objects: tag `#jonacraft_building:low_support_objects` = lantern, soul lantern, torch, soul torch, redstone torch,
`#minecraft:candles`, `#minecraft:flower_pots` and the seven floor heads (`skeleton_skull`, `wither_skeleton_skull`,
`zombie_head`, `player_head`, `creeper_head`, `dragon_head`, `piglin_head`; no `*_wall_*` variant). Hanging lanterns
are always excluded. Furniture needs no ids: the rule
is shape based, so every block with a flat top surface works, including the JonaCraft side table.

### 2b. Survival / placement mixins

`@Inject(at = RETURN, cancellable)` on `canSurvive`; only a vanilla `false` is reconsidered, so everything vanilla
already allows is untouched. Placement (`BlockItem.canPlace` → `state.canSurvive`, lantern `getStateForPlacement`
loop) and survival (`updateShape` → `canSurvive`) use the same method, so 3c (pop off when the support goes) is the
vanilla path.

### 2c. Seating — options evaluated

1. New block states / offsets as properties: impossible for vanilla blocks without new states. Rejected.
2. `BlockStateBase.getOffset(BlockGetter, BlockPos)`: vanilla returns `offsetFunction.evaluate(...)` or `Vec3.ZERO`.
   `ModelBlockRenderer.tesselateBlock` does `poseStack.translate(offset.x, offset.y, offset.z)` — **Y is honoured**.
   The method receives the `BlockGetter` and position, so it can read the block below (on the client the
   `RenderChunkRegion` of the section being meshed). Block shapes do **not** use it automatically (only plants move
   their own shape by it), so `getShape` is moved by the same offset; lantern, candle and flower pot have no own
   `getCollisionShape`, so `BlockBehaviour.getCollisionShape` → `state.getShape(level, pos)` follows. Chosen.
   The offset is applied only when the block has no offset function of its own, the rule holds and vanilla
   `isFaceSturdy(below, UP, CENTER)` is false — i.e. never where vanilla already supports the object.
3. Block-entity-rendered objects (heads): `SkullBlockRenderer` draws from the block entity and never calls
   `getOffset`. Floor heads (`SkullBlock`, incl. player/dragon/piglin heads; `WallSkullBlock` is a different class and
   stays vanilla) are in the class pre-filter and the object tag, so their outline/collision follows the `getShape`
   path; the client-only `SkullBlockRendererMixin` pushes the pose and translates it by the seat offset right before
   the single `renderSkull(...)` call in `render(SkullBlockEntity, ...)` and pops it right after (only when the
   offset is not 0). Items and mobs wearing heads call the static `renderSkull` directly and are unaffected.
4. Flames: `TorchBlock.animateTick`/`RedstoneTorchBlock.animateTick` add `pos.getY() + 0.7` as argument 2 of
   `Level.addParticle(ParticleOptions, DDDDDD)`; `AbstractCandleBlock.animateTick` iterates `getParticleOffsets` with
   a lambda calling the private static `addParticlesAndSound(Level, Vec3, RandomSource)`. A HEAD hook on each
   `animateTick` computes the seat offset once (`LowSupport.beginFlames`, class pre-filter first; 0 for wall torches,
   candle cakes and everything not seated) into a static field (client render thread only, synchronous); a
   `@ModifyArg` (index 2) on `addParticle` and a `@ModifyVariable(HEAD, argsOnly)` on the Vec3 of
   `addParticlesAndSound` add it.

### 2d. Floor heads, end to end

Checked piece by piece against the 1.21.1 bytecode (`javap` on the Loom-mapped merged jar):

* **Tag**: all seven floor heads are in `low_support_objects`; the self-test asserts each id and that no wall variant
  (`*_wall_skull`, `*_wall_head`) is listed. `WallSkullBlock` is not a `SkullBlock`, so wall heads also fail the
  class pre-filter and stay vanilla whatever a data pack adds.
* **Survival / placement**: neither `SkullBlock` nor `AbstractSkullBlock` overrides `canSurvive`, so heads are already
  placeable on slabs, carpets, trapdoors and stairs and are never popped by neighbour or support updates. No survival
  mixin is needed or added; this module only seats them.
* **Seat offset**: footprint from the head's own shape, `SkullBlock.SHAPE` box(4, 0, 4, 12, 8, 12) and `PIGLIN_SHAPE`
  box(3, 0, 3, 13, 8, 13). Bottom slab −0.5, carpet −15/16, closed bottom trapdoor −13/16, side table −2/16, bottom
  stairs 0 (half the footprint on the upper step), wall shelf not supported (self-test, both footprints).
* **Outline / collision**: `SkullBlock` has no own `getCollisionShape`, so the `getShape` mixin moves outline, ray
  trace and collision together.
* **Rendering**: `SkullBlockRenderer.render(SkullBlockEntity, ...)` contains exactly one `invokestatic renderSkull`
  (bytecode offset 139); `client.SkullBlockRendererMixin` wraps it in push + translate(0, seatOffset, 0) / pop. It
  uses the same `LowSupport.seatOffset` as model and shape, so the config switches (`low_support.enabled`,
  `low_support.seating`, `low_support.head`) apply to the drawn head too. Cost per rendered floor head: a class check,
  the tag check and the two `SeatCache` map lookups; the pose push/pop only for heads that are actually seated.

### Mixin targets (all verified with `javap -p -s -c` on the Loom-mapped merged 1.21.1 jar)

| Mixin | Target | Descriptor | Injection |
|---|---|---|---|
| `LanternBlockMixin` | `net.minecraft.world.level.block.LanternBlock#canSurvive` | `(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z` | RETURN; body is a single `invokestatic Block.canSupportCenter` + `ireturn` |
| `BaseTorchBlockMixin` | `net.minecraft.world.level.block.BaseTorchBlock#canSurvive` | same | RETURN; `canSupportCenter(level, pos.below(), UP)` |
| `CandleBlockMixin` | `net.minecraft.world.level.block.CandleBlock#canSurvive` | same | RETURN; `canSupportCenter(level, pos.below(), UP)` |
| `BlockStateBaseMixin` | `BlockBehaviour$BlockStateBase#getOffset` | `(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;` | RETURN |
| `BlockStateBaseMixin` | `BlockBehaviour$BlockStateBase#getShape` | `(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;` | RETURN |
| `TorchFlameMixin` | `TorchBlock#animateTick`, `RedstoneTorchBlock#animateTick` | `(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V` | HEAD inject + `@ModifyArg` index 2 on `Level.addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V` (torch: 2 calls, smoke + flame; redstone torch: 1) |
| `CandleFlameMixin` | `AbstractCandleBlock#animateTick` (same descriptor), `AbstractCandleBlock#addParticlesAndSound` | `(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/util/RandomSource;)V` (private static) | HEAD inject; `@ModifyVariable(HEAD, argsOnly)` on the Vec3 |
| `client.SkullBlockRendererMixin` (client list) | `SkullBlockRenderer#render` | `(Lnet/minecraft/world/level/block/entity/SkullBlockEntity;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V` | INVOKE `renderSkull(Lnet/minecraft/core/Direction;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/model/SkullModelBase;Lnet/minecraft/client/renderer/RenderType;)V` before (push + translate) and `shift = AFTER` (pop) |

All except the head renderer mixin are in the common `mixins` list (`environment: "*"`; `animateTick` carries no
`@Environment` annotation in the merged jar, and the dedicated server logs no mixin errors), `compatibilityLevel JAVA_21`, refmap
`jonacraft_building.refmap.json` written by Loom's annotation processor; `defaultRequire: 1`.

## 3. Config `config/jonacraft_building.properties`

Written with defaults on first start; unreadable or invalid values fall back, never crash.

```
low_support.enabled=true          # master switch; false = vanilla everywhere
low_support.seating=true          # shift objects down onto low surfaces
low_support.lantern=true
low_support.torch=true
low_support.candle=true
low_support.flower_pot=true
low_support.head=true             # floor heads (seating only; vanilla already lets them stand anywhere)
low_support.other=true            # blocks added to the tag by data packs
low_support.min_top_coverage=0.5  # 0.1..1; 0.5 lets centred objects stand on stairs
```

## 4. Verification

* `./gradlew --no-daemon :building:check :building:build` — `BuildingSelfTest passed: 1702 checks` (378 before the flush floor round) (shape analysis
  for full block, slabs, stairs both ways, fence post, wall post, trapdoor closed/open, carpet, side table, wall
  shelf, brewing stand × lantern/torch/candle/pot footprints; config parsing, clamping, round trip; tag JSON; mixin
  config lists existing classes, common side only).
* Headless dedicated server (run dir `candidate/run`, furniture on the runtime classpath via `-PwithFurniture`). An
  object is set on stone, then the support is swapped in with `setblock` (shape update from below → `canSurvive`),
  checked with `execute if block`, then the support is removed and checked again.

  | Support | lantern on / after removal | torch | vanilla (`enabled=false`) lantern / torch |
  |---|---|---|---|
  | bottom slab | passed / failed (popped) | passed / failed | failed / failed |
  | top slab | passed / failed | passed / failed | passed / passed |
  | stairs bottom | passed / failed | passed / failed | failed / failed |
  | stairs top | passed / failed | passed / failed | passed / passed |
  | fence | passed / failed | passed / failed | passed / passed |
  | carpet on stone | passed / failed | passed / failed | failed / failed |
  | closed trapdoor | passed / failed | passed / failed | failed / failed |
  | furniture side table | passed / failed | passed / failed | failed / failed |
  | open trapdoor (negative) | failed | failed | failed |
  | brewing stand (negative) | failed | failed | failed |

  Candle, flower pot and head stayed in every case including after the support was removed: vanilla never re-checks
  them (see analysis), so the server can not show their rule — candle placement is a client test.

  Seating, collision evidence (armor stand dropped on the object, `data get entity ... Pos[1]`):
  lantern on bottom slab at y 101 — vanilla `101.5625d`, with the module `101.0625d`; flower pot — vanilla `101.375d`,
  with the module `100.875d`; reference lantern on stone `101.5625d` in both runs.

* Floor heads (branch `agent/furniture-wallshelf-heads`): `BuildingSelfTest passed: 1776 checks` (adds head and
  piglin-head footprints on every support, all seven floor head ids in the tag without wall variants, the renderer
  mixin's target descriptor and seat call). Headless `:candidate:runServer`, flat world, forceloaded, exact lines of
  `/jonacraft_building seat` after `setblock`:
  `player_head` on smooth stone slab `offset=-0.5`; `dragon_head` on red carpet `offset=-0.9375`; `piglin_head` on
  closed oak trapdoor `offset=-0.8125`; `skeleton_skull` on bottom oak stairs `offset=0.0`; `skeleton_wall_skull` over
  a slab `offset=0.0 analyses(first)=0` (never analysed); `zombie_head` on the ground `offset=0.0`; `creeper_head` on
  white carpet `offset=-0.9375`; `wither_skeleton_skull` on oak slab `offset=-0.5`; every second call
  `analyses(next 1000)=0` (cached). After neighbour updates (stone set and removed beside and above the heads) and
  swapping the supports (smooth stone slab → oak slab, red → blue carpet) all seven `execute if block` lines
  `Test passed`, offsets unchanged. Collision: an armor stand dropped on the head on the slab came to rest at
  `Pos[1]` `-59.0d` (vanilla would be −58.5), one on the reference head on the ground at `-58.5d`. (The reading for
  the head on carpet is not used: its selector, `distance=..3` without `sort`, could also match the slab's stand.) Restart with `low_support.head=false`: config line `head=false`, the same
  heads report `offset=0.0 analyses(first)=0`, still `Test passed`.

### What only a client can show

* The real right-click placement path (item use, `BlockPlaceContext`, client prediction).
* The visual seating of the models (chunk meshing with `getOffset`), the outline box, and Fabric's Indigo renderer
  path (assumed to honour `getOffset` like vanilla; not verified here).
* Seated torch/candle flames (particles are client-only) and seated heads (block-entity renderer); not verified
  in a client yet.

## 5. Limits

* Wall shelves: the board is only 7 px deep at one side, so a centred object hangs off; this needs an XZ shift as
  well and is not built.
* Hanging lanterns under top slabs/stairs are not handled (would need the mirrored rule with an upward offset).
* Candles and pots never pop off when the support is removed — vanilla behaviour, kept on purpose. When the support
  is gone the offset becomes 0 and they return to the vanilla position.
* Sea pickles, amethyst, pressure plates use other checks and are not changed.
* `getShape` and `getOffset` are hot; both mixins exit on the `mayBeSeated` class check (lantern, torch, candle,
  flower pot, floor skull) before any tag or config lookup. The flame hooks run per `animateTick` of a torch/candle
  only; the head hook once per rendered head.
* **Seat cache** (`LowSupport.SEATS`, `logic/SeatCache`): the seat offset of a seated object depends only on the
  object state, the support state, the config and the tags — as long as the support's outline does not depend on
  its position. So it is cached per (object state, support state) pair (block states are interned singletons:
  two map lookups, no allocation on a hit). Not cached: supports with a block entity (shulker box, moving piston,
  modded blocks that read their BE in `getShape`) or an offset function (`SeatCache.cacheable`); those are analysed
  every time as before. Bounded at 4096 pairs (cleared when full). Cleared when the config is set and on Fabric
  `CommonLifecycleEvents.TAGS_LOADED` (`onTagsLoaded(RegistryAccess, boolean)`, fires on server start, `/reload`
  and client tag sync). A cold lookup counts 2 analyses: the support itself and the nested footprint lookup
  (`object.getShape(EmptyBlockGetter, ZERO)` → our mixin → (object, air) pair), which is cached too.
  Server evidence (`/jonacraft_building seat <pos>` runs `seatOffset` once and then 1000 times):
  lantern on a bottom slab `offset=-0.5 analyses(first)=1 analyses(next 1000)=0`, second command
  `analyses(first)=0`; lantern on stone `offset=0.0 analyses(first)=1 analyses(next 1000)=0`; after a restart and
  after `/reload` `analyses(first)=2 analyses(next 1000)=0` (cache rebuilt, then hit).

## 6. Flush floor coverings ("covered block") — first version

Goal (owner's wish): a carpet or laminate panel on a floor becomes part of the floor. The block below is drawn
lowered by the covering's thickness, the covering sits on it, together exactly one full block — build on top as on
any full block.

### 6a. Design

* New block `jonacraft_building:covered_block` (`CoveredBlock extends BaseEntityBlock`, no item) with block entity
  `CoveredBlockEntity` storing the **original** full block state and the **covering** block state (thickness is
  derived from the covering's own shape). One block-state property `kind` = `carpet | moss | panel` so sound
  (wool / moss carpet / wood — what you walk on) and map colour need no block-entity lookup.
* Coverings: every block in `#minecraft:wool_carpets`, `minecraft:moss_carpet`, and
  `jonacraft_furniture:*laminated_pressboard_panel` recognised by id (no compile dependency; the panel's default state
  is the floor variant `facing=up`, 2 px). Thickness = shape top when the shape is a flat full-footprint layer
  starting at y = 0 and ≤ 1/4 block (`FlushRules.thickness`): carpet 1/16, panel 2/16. Wall-mounted panels are a
  different state and are never placed through this path (only the top face of a block is intercepted).
* **Eligibility (`FlushRules.decide`, decided and tested; widened in the "more blocks" round, table below)**: hard
  physical rules that no tag can waive, soft rules that only the allow tag waives, and a deny tag that beats
  everything.
  * Hard: not air, not already covered, no block entity, full collision cube (`isCollisionShapeFullBlock`), not
    unbreakable, not boss-immune, explosion resistance <= 6 (next paragraph), and not in
    `#jonacraft_building:never_cover` (bedrock, barrier, reinforced deepslate, GUI blocks without block entity such as
    crafting/cartography/fletching/smithing table and loom, note block, jukebox, redstone lamp/block, observer, target,
    TNT, pistons, respawn anchor, slime/honey/magma/soul sand/soul soil/sculk, `#minecraft:ice`, infested blocks,
    spawners, vault, crafter, dispenser/dropper, beehives, budding amethyst, end portal frame, command/structure/jigsaw
    blocks). Deny wins over allow, also when a datapack lists a block in both.
  * Soft (waived only by `#jonacraft_building:always_cover`): occluding (`canOcclude && isSolidRender`), not falling
    (`FallingBlock`), not randomly ticking. Without the tag these stay refused with `NOT_OCCLUDING`, `FALLING`,
    `RANDOM_TICKS`. Datapacks add blocks to either tag; the physical rules stay in code.
  **Blast and boss protection** (review fix): also refused are unbreakable originals (destroy speed < 0 →
  `UNBREAKABLE`), originals in `#minecraft:dragon_immune` or `#minecraft:wither_immune` (`BOSS_IMMUNE`: obsidian,
  crying obsidian, end stone, ...) and originals whose `Block.getExplosionResistance()` exceeds
  `FlushRules.MAX_BLAST_RESISTANCE` = 6, the covered block's own value (`TOO_BLAST_RESISTANT`: netherite block,
  ancient debris, ...). Delegating the resistance is not possible: vanilla's only path,
  `ExplosionDamageCalculator.getBlockExplosionResistance(Explosion, BlockGetter, BlockPos, BlockState, FluidState)`,
  calls `state.getBlock().getExplosionResistance()` without a position, and Fabric adds no hook. So the refusal is
  the fix; every eligible original is at most as blast resistant as the covered block (weaker originals such as
  dirt-like blocks become stronger when covered, never weaker).
* **No mob spawns** (review fix): `isValidSpawn` is always false, matching a vanilla carpet (whose collision blocks
  the spawn box). Server evidence: `info` on covered stone `zombieSpawnOnTop=false`, on plain stone next to it
  `zombieSpawnOnTop=true` (natural spawning itself needs a player nearby, so the block property is shown instead).
* **Eligibility table (what happens with a block class, and what the covered block does about it)**

  | Class of original | Allowed | Consequence while covered / when peeled or broken |
  |---|---|---|
  | stone, planks, bricks, concrete, terracotta, ores, wool, coarse dirt, rooted dirt, moss block, glowstone ... (full, opaque, inert) | yes (no tag needed) | as before; lights keep their light level |
  | grass block, mycelium, podzol, crimson/warped nylium (random tick: spreading, dying) | yes, `always_cover` | stored as the block it was; **does not spread and does not die** while covered; peeled or broken gives the grass block back (silk-touch rules of its own loot table) |
  | copper family: copper block, exposed/weathered/oxidized, cut copper, chiseled copper (random tick: ageing) | yes, `always_cover` | **stops ageing** while covered (accepted); waxed variants never needed the tag (no tick) |
  | sand, red sand, gravel, 16 concrete powders (falling) | yes, `always_cover` | **does not fall** while covered, also when the support below is removed; peeling puts the block back and `FlushFloor.uncover` schedules the fall check, so it falls at once when unsupported; concrete powder does not solidify next to water while covered |
  | glass, 16 stained glasses (full cube, not occluding) | yes, `always_cover` | uses the see-through twin block `covered_block_clear` (see below) |
  | tinted glass | no (`NOT_OCCLUDING`) | blocks light fully; the twin lets light through, so the original's rule would be broken |
  | leaves, ice (`#minecraft:ice`), budding amethyst, copper bulb/grate, farmland | no | leaves decay/waterlog, ice melts (deny tag), budding amethyst grows crystals, copper bulb is a redstone component, farmland/dirt path/mud are not full cubes (`NOT_FULL_COLLISION`) |
  | block entity or GUI (chest, furnace, suspicious sand/gravel, spawners ...) | no (`HAS_BLOCK_ENTITY`) | the covered block already owns the one block entity |
  | redstone components, pistons, TNT, slime/honey, soul sand/soil, magma, infested blocks, crafting/job blocks | no (`never_cover`) | behaviour or physics would be lost |
  | bedrock and other unbreakables, boss-immune blocks (obsidian, end stone), explosion resistance > 6 (netherite, ancient debris) | no (`UNBREAKABLE`, `BOSS_IMMUNE`, `TOO_BLAST_RESISTANT`) | documented blast/boss reason below stands |
  | slabs, stairs, other non-full shapes | no (`NOT_FULL_COLLISION`) | see "Slabs and stairs" below; a **double** slab is a full cube and qualifies |

  * Two tags (datapacks add to either): `#jonacraft_building:always_cover` waives the soft rules (occluding, falling,
    random tick) for the listed blocks (53 entries: grass block, mycelium, podzol, two nylium, 12 copper blocks, sand,
    red sand, gravel, 16 concrete powders, glass, 16 stained glasses); `#jonacraft_building:never_cover` is the deny
    list and **wins** over the allow tag. Neither tag can waive a hard rule (block entity, full cube, unbreakable,
    boss immunity, blast resistance).
  * **See-through twin** `jonacraft_building:covered_block_clear` (same class family, `CoveredBlock.Clear`): used when
    the original does not occlude. Differences: `noOcclusion`, skylight and light pass (`propagatesSkylightDown`,
    shade brightness 1), not a redstone conductor, does not suffocate, does not block the view. Without it a covered
    glass would cull its neighbours' faces and block all light, i.e. look like an invisible hole. Both blocks share one
    block-entity type, one model, one tint provider.
  * **Slabs and stairs** (investigated, not done): the covered block is by design one full block (full collision,
    full top face, lowered original + covering = height 1). A bottom slab with a carpet flush in its top face would
    be half a block high; a stair's flat top covers only half of the footprint. Doing that honestly needs a second
    block family (`covered_slab`, shape = slab shape, waterlogging, top/bottom types, the model clip height taken from
    the slab's top instead of 1 - t, and for stairs a per-shape rule and connected/corner handling), not a variation of
    this block; faking it with the full-block twin would turn a slab into a full block. Not built here. Double slabs
    already work.
* **Placement**: Fabric `UseBlockCallback` (fires on client and server). Covering item in hand, click on the **top
  face**, not sneaking, family enabled, `mayUseItemAt`/`mayInteract`, eligible → server replaces the block, stores
  the data, plays the covering's place sound and consumes one item (not in creative). The client computes the same
  decision from synced data (tags, states) and only answers SUCCESS (no prediction); the server's block update
  arrives. Every other case returns PASS → vanilla placement (carpet in the air block above).
  **Sneak while placing = vanilla carpet on top** (escape hatch for decoration).
* **Breaking (left click) = everything**, like a normal block: break speed is the original's
  (`getDestroyProgress` delegated to the stored state — tool tier, efficiency, haste); drops = the covering plus the
  original's own loot table with the same loot context (silk touch, fortune work). Players need the right tool for
  the original (vanilla gates that on the broken state, which here is the covered block, so `getDrops` re-checks
  `requiresCorrectToolForDrops` when `THIS_ENTITY` is a player); `/setblock ... destroy` and explosions drop like
  vanilla does for the original. Ore XP: `playerDestroy` (which still receives the block entity) calls the
  original's `spawnAfterBreak(ServerLevel, BlockPos, ItemStack, true)` when the tool is right; the original applies
  its own silk-touch rule. Break particles: `spawnDestroyParticles` sends level event 2001 with the ORIGINAL
  state's id, so the client's `ParticleEngine.destroy` uses the original block's sprite (and break sound).
* **Peeling = sneak + right-click with an empty hand** (`useWithoutItem`, both hands empty so vanilla calls it while
  sneaking): restores the original block and drops the covering on top (no drop in creative).
* Pistons: not pushable (block entity + `PushReaction.BLOCK`). Redstone/light: an opaque original gives the default
  full opaque block (conductor, blocks light) plus the original's **own light level** (block-state property `light`
  0-15, set when covering, so a covered glowstone or sea lantern keeps glowing). Pick block gives the original's item. Explosion resistance fixed at 6 (stone, see eligibility);
  hardness fields are unused because destroy progress is delegated.
* Persistence/sync: NBT `Original` / `Covering` via `NbtUtils.writeBlockState`/`readBlockState`; unknown ids
  (`readBlockState` returns air) fall back to stone / white carpet with a log warning; an original with a block
  entity or a non-covering is replaced by the fallback. `getUpdateTag` = `saveWithoutMetadata`, update packet
  `ClientboundBlockEntityDataPacket`. On the client `loadAdditional` calls `sendBlockUpdated` so the section is
  re-meshed. Upgrade-safe: only block ids/properties are stored, as for any block state in a chunk.

### 6b. Rendering — option (ii), chunk-meshed (chosen)

Verified from the jars of this Fabric API (renderer-api-v1 3.4.1, block-view-api-v2 1.0.11, model-loading-api-v1
2.1.0, rendering-v1 5.1.0):

* `ModelLoadingPlugin.register(ctx -> ctx.registerBlockStateResolver(block, BlockStateResolver))` assigns one
  `CoveredModel` (an `UnbakedModel` + `BakedModel` + `FabricBakedModel`, `isVanillaAdapter() = false`) to every
  state; no blockstate/model JSON.
* `FabricBakedModel.emitBlockQuads(BlockAndTintGetter, BlockState, BlockPos, Supplier<RandomSource>,
  RenderContext)` reads `FabricBlockView.getBlockEntityRenderData(pos)` (the `RenderDataBlockEntity.getRenderData()`
  snapshot record captured on the main thread when the section is meshed).
* Original: `context.pushTransform(QuadTransform)` + `context.bakedModelConsumer().accept(model, state)` emits the
  original block's real model (vanilla or FRAPI) through a transform that drops its UP quads (hidden under the
  covering), keeps DOWN quads, and clips every side quad to y = 1 − t; the texture coordinates of moved vertices are
  re-interpolated with an affine fit of (u, v) over the quad plane (`FlushRules.affineFit`), so the side texture is
  **cut**, not squashed, also for rotated UVs.
* Covering: its own model through a transform that moves it up by 1 − t, drops its DOWN quads and sets the UP
  face's cull face to UP (culled under a solid block like a normal top face).
* Tints: `ColorProviderRegistry.BLOCK` delegates the covered block's tint to `BlockColors.getColor(original, ...)`.
  Checked for the grass block (round "more blocks"): the grass side overlay quad has tint index 0 and Indigo
  colourises with `BlockColors.getColor(blockState of the COVERED block, ...)`, which is exactly the registered
  provider; it forwards to the vanilla grass provider of the stored original with the same level and position, so
  the biome grass colour reaches the lowered overlay. The top quad (the only one tinted in the grass model besides the
  overlay) is dropped under the covering anyway. Code evidence (source of Indigo 1.7.1: `BlockRenderInfo.blockColor`)
  and a self-test that the provider is registered for both blocks; the look itself needs a client.
* **Render layer of the stored blocks** (found in this round): Indigo and Sodium draw a quad in the render layer of the
  state being meshed (`BlockRenderInfo.defaultLayer`, here the covered block, i.e. solid) unless the quad's material
  sets a blend mode; the `state` argument of `bakedModelConsumer().accept(model, state)` only selects quads. A glass
  original would therefore have been drawn solid. `CoveredModel` now gives every quad of the original and of the
  covering the blend mode of its own block (`ItemBlockRenderTypes.getChunkRenderType` -> `BlendMode.fromRenderLayer`,
  material copied, only the blend mode changed): glass cutout/translucent, stained glass translucent, grass cutout
  mipped, carpets solid.
* Result: part of the static chunk mesh like any block — **no block-entity renderer, no per-frame cost**, AO and
  light as for a full block. Option (i) (block-entity renderer) was not needed.

### 6c. Config (`flush_floor.*` in `config/jonacraft_building.properties`)

```
flush_floor.enabled=true          # false = no NEW covered blocks; existing ones keep working (render, break, peel)
flush_floor.carpet=true
flush_floor.moss_carpet=true
flush_floor.laminate_panel=true
```
Older config files without these keys use the defaults (the file is only written when missing).

### 6d. Debug command (permission 2)

`/jonacraft_building cover <pos> <covering block id>` and `/jonacraft_building uncover <pos>` run the same
`FlushFloor.cover` / `FlushFloor.uncover` as placement and peeling, and print the outcome and eligibility verdict.

### 6e. Verification

* `./gradlew --no-daemon :building:check :building:build` — `BuildingSelfTest passed: 1702 checks` after the review fixes (675 before; 1000 of the new ones are the repeated cache lookups) (adds eligibility
  verdicts, families, thickness from carpet/panel/slab/standing/half/floating shapes, UV re-interpolation incl.
  rotated and degenerate quads, flush config parse/round trip/switches, `never_cover` tag JSON, lang, client entry
  point, client/common mixin lists).
* Headless dedicated server (`candidate/run`, flat world, chunks forceloaded), exact console lines:
  * `cover 1, 100, 1 minecraft:stone with minecraft:red_carpet: COVERED (OK)`;
    `data get block` → `{..., Covering: {Name: "minecraft:red_carpet"}, id: "jonacraft_building:covered_block",
    Original: {Name: "minecraft:stone"}}`; `setblock 1 101 1 minecraft:lantern` + `execute if block` → `Test passed`.
  * covered stone, `setblock ... air destroy` → item entities `"minecraft:red_carpet"` and `"minecraft:cobblestone"`;
    covered iron ore with white carpet → `"minecraft:white_carpet"` and `"minecraft:raw_iron"`.
  * `uncover 5, 100, 1: restored minecraft:stone, dropped minecraft:moss_carpet`; `execute if block ... stone` →
    `Test passed`; the dropped item entity is `"minecraft:moss_carpet"`.
  * refused: chest `INELIGIBLE (HAS_BLOCK_ENTITY)`, sand `INELIGIBLE (FALLING)`, smooth stone slab
    `INELIGIBLE (NOT_FULL_COLLISION)`, grass block `INELIGIBLE (RANDOM_TICKS)`, crafting table
    `INELIGIBLE (NEVER_COVER_TAG)`, covered block `INELIGIBLE (ALREADY_COVERED)`, stone as covering `NOT_A_COVERING`.
  * after a restart: same `data get block` line (data persisted), lantern on top still `Test passed`.
  * with `flush_floor.enabled=false`: `cover 5, 100, 3 minecraft:stone with minecraft:red_carpet: DISABLED (OK)`,
    while the existing covered block still uncovers (`restored minecraft:stone, dropped minecraft:red_carpet`).
  * No mixin errors in the server log (the flame mixins are in the common list and applied at bootstrap).
  * Review fixes: `cover ... minecraft:obsidian ...: INELIGIBLE (BOSS_IMMUNE)`, crying obsidian and end stone
    `INELIGIBLE (BOSS_IMMUNE)`, netherite block `INELIGIBLE (TOO_BLAST_RESISTANT)`; `info` on obsidian shows
    `blastResistance=1200.0`. Covered stone `zombieSpawnOnTop=false`, plain stone `zombieSpawnOnTop=true`; after a
    restart the covered block still reports `original=minecraft:stone covering=minecraft:red_carpet`.
* **Round "more blocks"** (branch `agent/building-flush-more-blocks`): `BuildingSelfTest passed: 2249 checks`
  (decision table for ~35 representative blocks incl. deny-beats-allow, the allow tag never waiving a hard rule, tag
  files valid / duplicate-free / disjoint, key ids present, forbidden ids absent). Headless dedicated server in a
  disposable run folder, flat world, both tags loaded without a single `ERROR`/`Exception` line (a missing id in a
  required tag would be logged at world load) in either session:
  * covered (`COVERED (OK)`): grass block, sand, gravel, glass, lime stained glass, copper block, oxidized cut copper,
    coarse dirt, mycelium, podzol, crimson nylium, rooted dirt, red sand, lime concrete powder, glowstone.
    `info`: grass/sand/copper/mycelium/glowstone -> `jonacraft_building:covered_block`; glass and stained glass ->
    `jonacraft_building:covered_block_clear`; glowstone `light=15`.
  * grass: `uncover` -> `restored minecraft:grass_block, dropped minecraft:red_carpet`, `execute if block ...
    grass_block` passes; covered grass broken with `setblock ... air destroy` drops white carpet and dirt (the
    original's loot table).
  * sand: covered, then the stone below removed -> after 3 s the covered block is still in place (does not fall);
    `uncover` over air -> the position is air 12 s later and `execute if block 5 -60 1 minecraft:sand` passes (fell
    onto the flat ground).
  * drops on break: gravel -> blue carpet + gravel; copper block -> red carpet + copper block; coarse dirt -> red
    carpet + coarse dirt; covered glass -> white carpet only (glass drops nothing without silk touch); stained glass
    -> moss carpet (checked after the restart).
  * refused: chest `HAS_BLOCK_ENTITY`, suspicious sand `HAS_BLOCK_ENTITY`, obsidian `BOSS_IMMUNE`, smooth stone slab,
    mud and farmland `NOT_FULL_COLLISION`, tinted glass and oak leaves `NOT_OCCLUDING`, copper bulb `RANDOM_TICKS`
    (not in the allow tag), ice, budding amethyst, bedrock, TNT, slime block `NEVER_COVER_TAG`.
  * restart: lime stained glass still `covered_block_clear` with its moss carpet, mycelium, glowstone (`light=15`) and
    oxidized cut copper keep their data; `data get block` shows `Covering`/`Original`.
* Languages: `en_us` and `de_de` (`Belegter Bodenblock`); the self-test requires identical key sets.

### 6f. What only a client can show (not verified here)

**Not shown (no client was started in the round "more blocks"; everything below is code- and source-checked only):**

* How the **lowered grass block** looks: side texture cut at 15/16 or 14/16, the overlay in the biome grass colour
  (tint path read in Indigo's source, not seen), no grey tint, under a carpet or a laminate panel; how the grass side
  seam meets the covering's edge.
* How **lowered sand/gravel/concrete powder** and **copper** look (plain cube models; expected to be the same cut as
  stone).
* How **glass and stained glass** look under a carpet: translucent or cutout layer through the material blend mode,
  see-through side faces next to opaque neighbours, light through the twin, whether the sorting of translucent quads in
  the chunk mesh is right next to normal glass. If the blend-mode override does not take effect in some renderer
  (Sodium version), glass would draw solid: then add `always_cover` entries only after a client check, or remove the
  glass entries from the tag.
* The **edges between different coverings** (a carpet next to a laminate panel on adjacent covered blocks, or next to a
  vanilla carpet): no connected textures, each block draws its own covering; the 1/16 vs 2/16 step at a shared edge and
  the seam where the lowered original of one block meets a different covering are not looked at.
* Light level change of a covered glowstone in the lighting engine of a client (server `info` shows `light=15`).

* The look: clipped original + covering in the chunk mesh, texture cut at 15/16 resp. 14/16, AO, tint, culling
  under a block placed on top; re-mesh after cover/uncover; Sodium (needs its FRAPI support) and Indigo.
* Placement by right-click on the top face, sneak escape hatch (vanilla carpet on top), peel with sneak + empty
  hand, break speed with different tools, step/break sounds, no ghost blocks in multiplayer.
* Seated flames and heads (Step 1 of this round).

### 6g. Limits

* Particles while mining (crack particles, `ParticleEngine.crack`) and when the block is removed by
  `Level.destroyBlock` (`/setblock ... destroy`) still use the model's stone sprite: `BakedModel.getParticleIcon()`
  has no position and this Fabric renderer API version has no position-aware particle sprite hook. The final break
  by a player uses the original's particles (see above).
* Explosion resistance is fixed (6); originals above that are refused. Map colour/sound follow the covering kind.
* Ore XP only on player breaks (explosions never drop XP in vanilla either).
* Connected textures between neighbouring coverings: none (each block draws the covering's own model).
* Client and server must agree on `flush_floor.*`; if they differ in multiplayer the client may briefly predict a
  vanilla carpet that the server corrects with its block updates.
* Only the top face is intercepted; bottom/top slabs, stairs and other non-full blocks keep vanilla carpets (see "Slabs and stairs").
* Falling and spreading originals are only paused: a covered grass block next to bare dirt does not spread, and the
  neighbour that would have spread onto it simply does not (the covered block is no dirt).
* Covered glass does not join faces with neighbouring glass (vanilla glass culls faces against the same block only):
  inner faces between a covered glass and a normal glass of the same kind are drawn.
* The covered block is not a redstone conductor only in its see-through form; an opaque covered glowstone/sea lantern
  conducts like a full block although the original does not.
* Datapack-added interactive full blocks without a block entity should be added to `never_cover`.
