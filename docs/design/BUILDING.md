# JonaCraft Building — objects on low and partial blocks

Module `building/`, mod id `jonacraft_building`, jar `jonacraft-building-0.1.0-alpha.1`, MIT, common side (server
and client). Depends on Fabric API, Minecraft 1.21.1, Java ≥ 21; no compile dependency on other JonaCraft modules.

Goal: lanterns, torches, candles and flower pots can stand on slabs, stairs, carpets, closed trapdoors and the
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
| Skull / head (floor) | **no `canSurvive` override** | no — floats over low blocks |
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
`#minecraft:candles`, `#minecraft:flower_pots`. Hanging lanterns are always excluded. Furniture needs no ids: the rule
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
   `getOffset`. Not seated; they stay vanilla (allowed everywhere, float over low surfaces). Documented limit.

### Mixin targets (all verified with `javap -p -s -c` on the Loom-mapped merged 1.21.1 jar)

| Mixin | Target | Descriptor | Injection |
|---|---|---|---|
| `LanternBlockMixin` | `net.minecraft.world.level.block.LanternBlock#canSurvive` | `(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z` | RETURN; body is a single `invokestatic Block.canSupportCenter` + `ireturn` |
| `BaseTorchBlockMixin` | `net.minecraft.world.level.block.BaseTorchBlock#canSurvive` | same | RETURN; `canSupportCenter(level, pos.below(), UP)` |
| `CandleBlockMixin` | `net.minecraft.world.level.block.CandleBlock#canSurvive` | same | RETURN; `canSupportCenter(level, pos.below(), UP)` |
| `BlockStateBaseMixin` | `BlockBehaviour$BlockStateBase#getOffset` | `(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;` | RETURN |
| `BlockStateBaseMixin` | `BlockBehaviour$BlockStateBase#getShape` | `(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;` | RETURN |

All in the common `mixins` list (`environment: "*"`), `compatibilityLevel JAVA_21`, refmap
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
low_support.other=true            # blocks added to the tag by data packs
low_support.min_top_coverage=0.5  # 0.1..1; 0.5 lets centred objects stand on stairs
```

## 4. Verification

* `./gradlew --no-daemon :building:check :building:build` — `BuildingSelfTest passed: 378 checks` (shape analysis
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

### What only a client can show

* The real right-click placement path (item use, `BlockPlaceContext`, client prediction).
* The visual seating of the models (chunk meshing with `getOffset`), the outline box, and Fabric's Indigo renderer
  path (assumed to honour `getOffset` like vanilla; not verified here).
* Known visual limit: torch and candle **flame particles** use fixed offsets from the block position in
  `animateTick` and therefore appear above a seated torch/candle (0.5 too high on a bottom slab). Not yet fixed.

## 5. Limits

* Heads are not seated (block-entity renderer); they keep vanilla behaviour.
* Wall shelves: the board is only 7 px deep at one side, so a centred object hangs off; this needs an XZ shift as
  well and is not built.
* Hanging lanterns under top slabs/stairs are not handled (would need the mirrored rule with an upward offset).
* Candles and pots never pop off when the support is removed — vanilla behaviour, kept on purpose. When the support
  is gone the offset becomes 0 and they return to the vanilla position.
* Sea pickles, amethyst, pressure plates use other checks and are not changed.
* `getShape` is hot; the mixin returns after a config read and one tag lookup for all other blocks.

## 6. Next step (not built): flush floor coverings

Laminate panels and carpets should become part of the floor instead of a 1/16 block on top of it. Plan: a
"covered block" (`jonacraft_building:covered_block` with a block entity) replaces the block below when a covering is
applied. It remembers the original block state and the covering (laminate panel, carpet colour), renders the
original model with the covering's top face slightly inset, uses the original's shape and support behaviour so
objects stand at y = 1 as usual, and drops the covering (restoring the original block) when broken or when the
covering is removed with a tool. Open questions: block-entity cost per floor block, connected textures between
neighbours, and how to keep redstone/sturdiness of the original block.
