# Furniture: pressboard and flat-pack pieces

Development prototype. Module `furniture/`, mod id `jonacraft_furniture`, version 0.1.0-alpha.1, MIT. Depends on Fabric API and Minecraft 1.21.1 only; `jonacraft_industry` is suggested, not required, and there is no compile dependency on any other JonaCraft module. All items appear in the JonaCraft creative tab because their namespace starts with `jonacraft_`.

Purpose: more uses for the saw bench's sawdust. Sawdust is pressed into boards, the boards are laminated, and the laminate is cut into panels that become simple, light furniture.

## What exists

33 blocks. Each has a block item of the same id, except the wall oil lamp, which is placed with the oil lamp item (see "Oil lamp").

| Group | Ids |
|---|---|
| Raw material | `pressboard` |
| Building set, per finish | `<finish>_laminated_pressboard`, `…_stairs`, `…_slab`, `…_panel` |
| Furniture, per finish | `<finish>_shelf_unit`, `<finish>_side_table`, `<finish>_dining_table`, `<finish>_chair`, `<finish>_drawer_chest`, `<finish>_wall_shelf` |
| Light | `oil_lamp`, `wall_oil_lamp` |

Finishes: `white`, `birch` (a printed pale wood decor, named "Birch-Look" in game) and `charcoal`.

Also registered: the entity type `jonacraft_furniture:seat` (invisible helper for sitting), the block entity types `jonacraft_furniture:storage` and `jonacraft_furniture:oil_lamp`, the item tags `jonacraft_furniture:sawdust_fuel`, `jonacraft_furniture:laminate_panels` and `jonacraft_furniture:lamp_oil`, and the recipe load condition `jonacraft_furniture:feature_enabled`.

Behaviour:

- Panel: a 2 pixel thin board lying against the surface it was placed on (six directions). It does not open, needs no support and is not waterloggable.
- Shelf unit: open shelving with 9 slots. Stored items are drawn in the two compartments (see "Shelf units" below). Shelf units of the same finish and facing that touch side by side or on top of each other connect into one shelf and share one screen.
- Chest of drawers: 27 slots (vanilla three-row chest screen).
- All three storage pieces drop their contents when broken. No comparator output, no redstone, no hopper side rules beyond what any vanilla container gives.
- Side table: single block.
- Dining table: tables of the same finish join with every horizontal neighbour of the same finish, so rows of any length (there is no maximum; each block only looks at its four neighbours) and large surfaces (L shapes, 3x3, ...) form. Legs stand only in corners where both adjacent sides are open; the 2 pixel rail under an open edge continues without gaps across joined blocks.
- Chair: right-click with an empty main hand (not sneaking) to sit; sneak to stand up. One sitter per chair.
- Wall shelf: board on two steel brackets against the wall it was placed on. It has collision, so items and players can rest on it. It does not need the wall to stay. It holds 5 slots (right-click opens the vanilla hopper screen with the shelf's name), and the items stand on the board in the world (see "Wall shelf contents" below).
- All blocks: axe-mineable, wood sound, flammable (burn 5, spread 20), drop themselves. Stairs and slabs are in the vanilla `stairs` and `slabs` tags (not the wooden ones, so they are neither plank substitutes nor fuel).
- Sawdust burns for 100 ticks in a furnace (half an item per sawdust). This is done through the tag `jonacraft_furniture:sawdust_fuel`, which lists `jonacraft_industry:sawdust` as an optional entry, and `FuelRegistry.INSTANCE.add(tag, 100)`. The brief suggested looking the item up by id at init; the tag was chosen because it does not depend on mod load order and is simply empty without Industry.

## Shelf units

Item display (client, `client/ShelfUnitRenderer`, a block entity renderer registered from the client entrypoint with Fabric's `BlockEntityRendererRegistry`, which is marked deprecated in this Fabric API version but is the available registration path):

- Slots 0-3 stand on the middle shelf, slots 4-8 on the bottom board, each row from left to right as seen from the front (positions in `logic/ShelfLayout`, authored for a north-facing shelf and turned with `facing`). A shelf connected to one below has no base of its own; its lower row stands on the lower shelf's top board.
- Block items are 3.5 pixel cubes in the middle of the board; flat items stand upright, 5 pixels high, leaning 8 degrees against the back, staggered in depth (neighbouring flat items overlap by about 1.5 pixels). Each slot has a small fixed turn (up to 14 degrees for blocks, 7 for flat items) derived from position and slot, so a shelf always looks the same. Display context `FIXED`; block or flat is the item model's `isGui3d()`.
- Light is the packed light the dispatcher passes for the shelf's position; default block entity view distance; empty shelves and chests of drawers return at once; the renderer allocates nothing per frame itself (one reused quaternion).
- Sync: shelf units send a block entity data packet whose tag holds only `Items` (empty slots omitted, an emptied shelf sends `Items: []`). It goes out from `setChanged()` (slot changes, not every tick) through `sendBlockUpdated`; the chunk holder sends at most one per position and tick. Chests of drawers still send nothing.

### Wall shelf contents

The wall shelf (`WallShelfBlock`, a `StorageBlock` with 5 slots and wall-mounted placement) uses the same block entity type (`jonacraft_furniture:storage`, `Items` format), the same sync and the same renderer as the shelf unit; nothing is duplicated. `StorageBlock` now carries the slot count (5, 9 or 27) and whether the contents are shown; `StorageBlockEntity` takes both from the block and opens the hopper menu for 5 slots.

- Positions (`logic/ShelfLayout`, `WALL_SLOTS`, `wallX`, `wallZ`, `WALL_BOARD_TOP`; authored for a north-facing shelf whose wall is at z = 16, turned with `facing` exactly like the shelf unit): slots 0-4 left to right as seen from the front at x 14, 11, 8, 5, 2 on the board top (y 10). Block items alternate between a front (z 11) and a back (z 14) position, so neighbouring cubes stand in different rows; flat items lean against the wall at z 13.8 / 13.0. Sizes, lean and per-slot turn are the shelf unit's.
- Sync: like the shelf unit, only `Items` on slot changes.
- Saved worlds: wall shelves placed before this change had no block entity; one is created the first time the server asks for it (opening the shelf, a hopper, `data`), so old shelves start empty and work without being replaced. Hoppers see the 5 slots like any container.

Connections: properties `left`, `right`, `up`, `down` (as seen from the front; right = `facing` turned counter-clockwise), true when the neighbour is a shelf unit of the same block (finish) and facing. They are recomputed in `updateShape` on every neighbour change. The model is multipart (7 parts per facing): a shelf connected to the right drops its right wall and extends its boards by one pixel, so the neighbour's left wall is the single divider; a shelf connected below drops its plinth and bottom board, so the lower shelf's top board is the single divider. `left` and `up` do not change the model. Different finishes and different facings never connect. The outline and collision stay the full single-shelf shape.

Shared screen: opening a shelf opens a `ShelfGroupContainer`, a view over the member block entities like vanilla's double chest view: every slot reads and writes its member, each block keeps its own 9 slots as the only copy, and breaking one drops only its own 9 slots. The view is valid only while every member is still the block entity at its position (`isRemoved` and the vanilla distance check), so the screen closes and clicks are refused as soon as a member is removed. Vanilla menu types `generic_9x1` ... `generic_9x6`, one shelf per screen row; a single shelf opens its own one-row screen as before.

Group and window rule (`logic/ShelfGroups`, pure and tested): the group is found breadth first from the clicked shelf, without recursion, only in loaded chunks, and stops at 64 members. Its bounding box (as seen from the front) is cut into tiles aligned to the top-left corner; a tile is `min(height, 6)` shelves high and `max(1, 6 / tileHeight)` wide: a row opens 6 at a time, two rows 3x2, three rows 2x3, four to six rows one column, taller stacks 6 at a time from the top. The clicked shelf opens the members of its tile, top row first, left to right. Every member of a tile opens the same screen; a group of up to six that fits one tile is one screen (2x3, 3x2, 6x1, ...). For groups over 64 members the tiles depend on which 64 were found from the clicked shelf.

Saved worlds: shelves saved before this change load with the four properties false (their default); a one-shot server tick per loaded shelf block entity (an unsaved flag) recomputes the connections, so already placed shelves connect without being touched. Contents are unchanged (same block entity type and `Items` format).

## Recipes and yields

Binder: **wheat** (a flour paste). It is vanilla, renewable and available on the first day.

| Result | Recipe | Notes |
|---|---|---|
| 2 pressboard | 4 sawdust + 1 wheat, shapeless | only when `jonacraft_industry:sawdust` exists (`fabric:registry_contains`) |
| 1 pressboard | 4 sticks + 1 wheat, shapeless | fallback, only when Industry is **not** loaded (`fabric:not` of `fabric:all_mods_loaded`) |
| 4 laminated pressboard | 4 pressboard + 1 paper + coating, shapeless | coating: white dye (white), birch planks (birch), charcoal (charcoal) |
| 4 stairs | 6 laminated pressboard, stair shape | |
| 6 slabs | 3 laminated pressboard in a row | |
| 8 panels | 2 laminated pressboard side by side | 4 per block |
| 6 panels | saw bench: 1 laminated pressboard | 50 % more than crafting |
| 3 panels | saw bench: 1 laminated slab | |
| 1 shelf unit | `PSP / PPP / PSP` | P panel, S stick |
| 1 side table | `PP / SS` | |
| 1 dining table | `PPP / S S / S S` | |
| 1 chair | `P· / PP / SS` | |
| 1 chest of drawers | `PPP / PNP / PPP` | N iron nugget |
| 3 wall shelves | `PPP / N N` | |
| 1 wall shelf | saw bench: 1 panel | no nuggets needed |

The three saw bench recipes per finish are datapack recipes of Industry's type `jonacraft_industry:sawing` under `recipe/sawing/`, each guarded with `fabric:all_mods_loaded: ["jonacraft_industry"]`. Without Industry they are skipped before parsing, so the unknown recipe type causes no error. Every piece also has a plain crafting recipe, so nothing depends on the saw bench.

Not included: recipe-book unlock advancements, stonecutter recipes.

## Design notes

- Construction is drawn the way flat-pack furniture is built: every carcass is made of separate 1 pixel panels (two sides, top, bottom, shelf, thin back), the chest of drawers has three separate drawer fronts with steel bar handles, the tables and the chair stand on solid beech legs, the wall shelf on steel brackets.
- Textures (15 files, all 16x16, generated by a script kept outside the repository): `pressboard` (flat tan ground with hand-placed flakes), and per finish `laminate` (seamless surface), `laminate_side` (block side with a light top line and a dark edge-band seam), `laminate_edge` (edge band for thin faces with a dowel dot every eight pixels) and `laminate_fitted` (side panel with a bevel and three rows of cam-lock caps where the shelves sit); shared `beech_leg` and `steel_fitting`. Five tones per finish, light from the top left.
- Models are templates (`models/block/template_*.json`) with texture variables; each finish only supplies textures. Faces use the automatic UV of their position, so a board's broad faces show the surface and its narrow faces the edge band.
- Outline and collision come from box lists in `logic/Boxes` that mirror the models (the self-test compares their bounds); the chair is 20 pixels high.
- Flat-pack box item: **not built**. A box item per piece would have meant 18 more items or a component-carrying item with its own placement code; recipes give the furniture directly.
- Seat entity: registered with `noSave`, so it is never written to disk. It removes itself when nobody rides it (after its first tick) or when the block at its position is no longer a chair; the chair also removes its seat when it is replaced. The client registers vanilla's `NoopRenderer` for it. Client classes (entrypoint and `ShelfUnitRenderer`) live only in the `client` package behind the client entrypoint.
- Dining table state: `axis`, `neg`, `pos` are kept from the first version and `left`, `right` were added (default false), all relative to `axis` (axis x: neg west, pos east, left north, right south; axis z: neg north, pos south, left east, right west). A table saved before loads with exactly its old meaning (joined along its axis only); a sideways join to a parallel table appears with the next neighbour change there. Model parts (`_top`, `_rail`, `_rail_end_a`, `_rail_end_b`, `_leg`) are authored for the north side and turned per side in the multipart blockstate (33 entries); the outline uses the same rules (`Boxes.table`). A free-standing table now has four equal rails between its legs instead of long-side aprons and short end rails.
- Saved data: the storage block entity takes its size from the block (9 or 27), never from the save; stacks saved for slots the block does not have are ignored on load.

## Limits

- No waterlogging on any piece. No redstone interaction. Wall shelves do not connect to each other and have no shared screen.
- Shelf screens show at most six connected shelves (see the window rule). Hoppers still see each shelf's own 9 slots only.
- `setblock`-placed tables default to the x axis (this only changes how the properties are named, not the look).
- A sitter who leaves the chair is put on top of it (vanilla default dismount position).
- A mob that a command put on a seat is not saved with the chunk, because its vehicle is not saved (observed: a pig riding a seat was gone after a restart). Normal play cannot put mobs on chairs; players are saved separately and are not affected.
- Fire can burn the furniture, including stored items' container (contents drop).
- Sawdust fuel only exists with Industry.

## Verification

`./gradlew --no-daemon :furniture:check :furniture:build`: build successful, `FurnitureSelfTest passed: 9749 checks`. The self-test covers box rotation and mirroring, table end mapping, and for every block id: blockstate (with expected variants), all referenced models, parent chains ending in a vanilla parent, element bounds, texture variables resolving to existing 16x16 RGBA PNGs of this module, no unused texture, item model, loot table dropping the block, a crafting recipe, both language files with equal keys, tags naming only existing ids, load conditions on every recipe that names another mod's item or recipe type, and a deny-list of furniture retailer and product-line names over all translations and ids.

Headless dedicated server (dev runtime, flat world, no player), three runs on one world:

1. Without Industry: mod loaded (`JonaCraft Furniture ready: 31 blocks, seat entity, storage block entity.`); `Loaded 1321 recipes` (1290 vanilla + 31: the 10 Industry-dependent recipes skipped, the stick fallback present), no recipe error logged. All 31 blocks placed with `setblock`. Three tables in a row reported `neg=false,pos=true` / `neg=true,pos=true` / `neg=true,pos=false`; a table of another finish next to them stayed unjoined. A chest of drawers given items in slots 0, 26 and 40 kept 0 and 26 only; a shelf unit given slots 8 and 9 kept 8 only. Seats summoned with a pig as passenger over three chairs and one seat with neither chair nor rider: 3 seats remained (`Test passed, count: 3`), the pig sat at y + 0.625 (the seat surface). Removing one chair left 2 seats and the pig alive. Loot: chair, chest of drawers, table (mined with an axe) dropped themselves, a double slab dropped 2.
2. Restart: 0 seat entities; both inventories read back identically; table states kept. Breaking the two storage blocks produced exactly 5 item entities: 5 diamonds, 3 sticks, 7 books and the two blocks. Removing an end table changed its neighbour to `pos=false`.
3. With Core and Industry on the runtime classpath (`-PwithIndustry`): `Loaded 1425 recipes` (1290 + 40 of this module, the stick fallback now absent, + 95 of Industry). A furnace with 2 sawdust as fuel and cobblestone reported `BurnTime` 81 one second after placing and had consumed both sawdust eight seconds later.

Killed rider: in the first run the count was taken one second after `kill`, while the pig was still in its death animation, and showed 2 seats; a repeat of run 1 on a fresh world with a three second wait showed `Test passed, count: 1`, so the seat goes once the rider is really gone.

Not shown by these runs: the saw bench recipes were verified as loaded (recipe count), not by actually sawing a board in a powered bench. Sitting as a player, the storage screens and placement by hand need a client.

### Shelves and tables update (branch `agent/furniture-shelves`)

`./gradlew --no-daemon :furniture:check :furniture:build`: build successful, `FurnitureSelfTest passed: 11750 checks` (new: shelf layout inside the compartments, group discovery bounded, window rule for 2x3, a row of 10 and a 4x4 block partitioned into tiles, slot mapping bijective, item conservation over 20000 random moves through the compound slot mapping on integer counts (not on real `ItemStack`s, which need a bootstrapped game), free-standing shelf parts equal the old single model, table legs and rails for a row of 12 and a 3x3 surface, all new models and blockstates).

Headless dedicated server (`:candidate:runServer`, flat world, forceloaded, no player), two runs on one world:

1. Old code (commit `0f60e84`): a 2 wide x 3 high wall of white shelf units at x 0..1, y -60..-58 facing north, a birch shelf unit at x 5, items put in with `item replace`, two parallel rows of three white dining tables (z 5 and z 6). The middle old table reported `axis=x,neg=true,pos=true` (`Test passed`).
2. New code on the same world: the old shelves had connected on their own (`execute if block` with `[left=true,right=false,up=true,down=false]` for (0,-60,0), `[left=false,right=true,up=true,down=true]` for (1,-59,0), `[left=true,right=false,up=false,down=true]` for (0,-58,0): all `Test passed`); the lone birch shelf all false. Contents unchanged per member, e.g. `0, -60, 0 has the following block data: [{count: 5, Slot: 0b, id: "minecraft:diamond"}]`, `0, -59, 0 ... [{count: 3, Slot: 0b, id: "minecraft:stick"}, {count: 9, Slot: 8b, id: "minecraft:oak_planks"}]`, `5, -60, 0 ... [{count: 1, Slot: 0b, id: "minecraft:stone"}, {count: 16, Slot: 5b, id: "minecraft:paper"}]`. Old tables loaded as `[axis=x,neg=true,pos=true,left=false,right=false]`; placing a table at (3,-60,6) gave its neighbour (2,-60,6) `left=true` (joined sideways to the row in front). A 12-long charcoal row (`fill`) reported `neg=false,pos=true` at x 0, `neg=true,pos=false` at x 11 and `neg=true,pos=true` at x 1, 5, 10, all with `left=false,right=false`, i.e. legs only at the two ends. A white shelf next to the birch one, and a south-facing one next to that, stayed unconnected. Breaking the shelf at (0,-59,0) with `setblock ... destroy` produced exactly three item entities: the shelf, `{count: 3, id: "minecraft:stick"}` and `{count: 9, id: "minecraft:oak_planks"}`; afterwards (0,-60,0) reported `up=false`, (0,-58,0) `down=false`, (1,-59,0) `right=false` and still held its apple. 18 tests, none failed.

Not shown by the server: the update tag going to a client (no client; the code sends only `Items`) and the shared screen, which needs a player to open a menu.

### Wall shelf contents (branch `agent/furniture-wallshelf-heads`)

`./gradlew --no-daemon check build`: build successful, `FurnitureSelfTest passed: 11814 checks` (new: the five wall slots stand on the board top, inside the board and clear of the wall for blocks and leaning flat items, left to right, neighbouring cubes in different depth rows, same-row cubes apart even at the largest turn; shared accessors; the wall shelf is registered as a storage block).

Headless `:candidate:runServer` (flat world, forceloaded, no player), exact lines: wall shelves placed facing north, east, south and west (`execute if block ...[facing=...]`: 4 x `Test passed`); `item replace` into slots 0 and 4 → `0, -59, 4 has the following block data: [{count: 3, Slot: 0b, id: "minecraft:diamond"}, {count: 9, Slot: 4b, id: "minecraft:oak_planks"}]`; slot 5 → `The target does not have slot 5`; the east, south and west shelves read back `book` in slot 2, `apple` in slot 1 and (via `data merge`) `lantern` in slot 3; clearing slot 0 left `[{count: 9, Slot: 4b, id: "minecraft:oak_planks"}]`; `setblock ... air destroy` → `Test passed, count: 2` item entities, `{count: 9, id: "minecraft:oak_planks"}` and `{count: 1, id: "jonacraft_furniture:white_wall_shelf"}`. After a restart the three remaining shelves read back the same `Items`.

Not shown by the server: the items drawn on the board (renderer), the update packet reaching a client, and the hopper screen (needs a player).

## Oil lamp (branch `agent/furniture-oil-lamp`)

A home use for Industry's seed oil. Furniture has no compile or hard runtime dependency on Industry: the fuel is the item tag `jonacraft_furniture:lamp_oil`, whose only entry is `{"id": "jonacraft_industry:seed_oil", "required": false}`. Without Industry the tag is empty: the lamp exists, can be crafted and placed, but there is nothing to fill it with. No vanilla fallback fuel was added on purpose: honey, potions or coal are not oils, and a fallback would make the press pointless for light. A data pack can add other oils to the tag; the lamp gives back whatever the item's crafting remainder is (seed oil: the glass bottle).

### What exists

- `oil_lamp`: a table lamp (iron foot and stem, glass font with the oil inside, iron burner collar, wick, glass chimney), 6x6 px footprint, 13 px high. It is a subclass of the vanilla `LanternBlock`, so it needs exactly a lantern's support (vanilla centre support; pops off when the support goes). With JonaCraft Building installed it is an optional entry of `jonacraft_building:low_support_objects` and uses that module's lantern rule and seating (switch `low_support.lantern`): bottom slabs, carpets, closed trapdoors, side tables. The inherited `hanging` property is never set by placement; a hanging state set by command draws the standing model.
- `wall_oil_lamp`: the same lamp standing on an arm from a small wall plate (lamp 3 px higher and 2 px towards the wall). Like the wall shelf it does not need the wall to stay. It has no item: the `oil_lamp` item is a `StandingAndWallBlockItem` (like torches): on a top face it places the standing lamp, on the side of a block the wall lamp. Both drop the `oil_lamp` item.
- Block entity type `jonacraft_furniture:oil_lamp` on both blocks: `Fuel` (ticks of light), `Burning`, `LastBurn`.
- Block states: `lit`, `oil` 0..3 (visible level), `waterlogged`; the wall lamp also `facing`, the standing lamp also the inherited `hanging`.
- Recipe (shaped, brass-free): glass pane over string over iron nugget, glass bottle, iron nugget → 1 oil lamp. Loot tables (survives explosion), `minecraft:mineable/pickaxe` (both lamps; like a lantern they need a pickaxe to drop, strength 2, lantern sound, broken by pistons), not flammable, English and German names and messages, creative tab (automatic, `jonacraft_` namespace).
- Config `config/jonacraft_furniture.properties` (new, written with defaults on first start): `oil_lamp.enabled=true`. Off: the recipe is not loaded (load condition `jonacraft_furniture:feature_enabled`, feature `oil_lamp`), lamps cannot be filled or lit, lit lamps go out at their next check and keep their oil. The blocks stay registered so worlds keep loading.

### Rules and numbers

| What | Value |
|---|---|
| One bottle | 24000 ticks = 20 minutes of light |
| Tank | 4 bottles = 80 minutes |
| Filling | right-click with a `lamp_oil` item; accepted only if the whole bottle fits (so a lamp holding more than 3 bottles refuses one), the bottle comes back (creative: item kept). Works lit or unlit. |
| Lighting | flint and steel (1 durability) or a fire charge (used up), like vanilla candles and campfires; refused with an action-bar message when empty, under water or switched off |
| Putting out | right-click with an empty main hand (like candles); on an unlit lamp the same click shows "Light it with flint and steel or a fire charge" |
| Light | 14 while lit, 0 otherwise |
| Visible levels | `oil` 0 = empty, 1 = up to a third, 2 = up to two thirds, 3 = more (thirds rounded up): 1, 2, 3 bottles show 1, 2, 3 |
| Water | a waterlogged lamp cannot be lit; water poured into a lit lamp puts it out (oil kept). Rain does nothing. |
| Empty | goes out by itself at the check that uses the last tick |

The empty-hand rule was chosen over "empty hand toggles both ways" because it is what vanilla candles do; flint and steel on a lit lamp is swallowed (no fire is placed next to it). On an unlit lamp an empty main hand passes the click on (as vanilla candles do), so oil or flint in the off hand fills or lights it; only with both hands empty does the hint appear. On a lit lamp an empty main hand puts it out, so the off hand cannot refill a burning lamp: hold the bottle in the main hand.

Cost: no block entity ticker. A lit lamp has one scheduled block tick, every 200 ticks (10 s), or earlier when less oil than that is left. Each check charges `min(now − LastBurn, 200)` game ticks, so the tank lasts exactly 80 minutes of lit time (480 checks per tank, run through in the self-test). Scheduled ticks are saved with the chunk and pause while it is unloaded; game time does not, so the cap means a check after a reload charges at most one interval: time unloaded is never charged, and putting a lamp out right after a reload can over-charge by less than one interval (≤ 10 s). Unlit lamps are never scheduled. The game keeps only one scheduled tick per position and block, so lighting a lamp (or changing it with the data command) first removes a check still pending from an earlier burn and then schedules one for the next tick; otherwise a relit lamp with little oil would burn on past its fuel until the old check (up to 10 s). A lit lamp placed by world generation would never get a check and would burn for ever; nothing generates lamps today, and a structure that does must place them unlit. State changes: `lit` only on lighting or going out (the only light updates), `oil` at most three times per tank (sent to clients only, no neighbour updates, light unchanged). The client gets no block entity data; the model shows the level from the block state.

Not built: flame particles and an ambient sound (the module has no particle or ambient-sound pattern to follow), redstone, hanging lamps, comparator output. (Breaking a lamp used to lose its oil; since the lamp in the hand the oil stays in the item, see below.)

### Textures and model

Five new 16x16 RGBA textures in the module's flat style (few tones, light from the top left): `oil_lamp_iron` (blackened iron bands), `oil_lamp_glass` (translucent, faint blue-green with diagonal highlights and a denser rim), `oil_lamp_oil` (amber, darker downwards), `oil_lamp_flame` (a 2x3 flame with a pale tip, yellow body and orange root, mapped one texel per pixel onto a 2x3x2 px flame box, unshaded) and `oil_lamp_wick` (cotton with a charred tip, one texel per face of the 1 px wick). The lamps use the translucent render layer (client entrypoint). Models are multipart: body, one oil part per level inside the glass font, the flame when lit; for the wall lamp per facing (y rotation). Checked as enlarged texture previews and flat front/side projections from a script outside the repository, not in a client. Second art pass (script outside the repository, as before): the iron is mottled and hammered with lit and shadowed band edges, the oil is a clean amber without speckle, the glass glints are fainter, and the wick and flame no longer mix resolutions. Judged on enlarged offline renders only, not in a client. Honest quality: iron, oil, wick and flame are acceptable for the style. How the translucent glass reads in game (sorting against the oil, how dark the faint tint looks) is unknown. The flame cannot glow: plain block-model JSON in 1.21.1 has no per-face light, so it is only unshaded (`shade: false`), and how it reads at night is unknown.

Glowing flame (third pass, branch `agent/art-press-lamp`): the flame left the block model and is drawn by a block entity renderer, `OilLampFlameRenderer` (registered in the client entrypoint only; a dedicated server never loads it, and the headless server start was clean). One quad of 3 x 4.2 px stands on the wick, turned about the vertical towards the camera, drawn with `entityTranslucent` on the block atlas at full-bright light. It is skipped for unlit lamps and beyond 48 blocks, allocates nothing per frame, and flickers gently (two sines of game time, phase offset per position; height up, width slightly down). The flame texture is redrawn as a teardrop: an almost white core low in the body, warm yellow round it, a partly transparent orange rim that thins to the tip and a faint blue root. It is 5 x 7 texels on a 3 x 4.2 px quad (0.6 px per texel): a deliberate mixed resolution, because three texels across could only draw a rectangle. The lit block-model part is now only the glowing wick tip (a 1.1 x 0.55 x 1.1 px ember, unshaded), which is all that shows beyond 48 blocks. The wick was sunk 0.5 px into the collar: its bottom face lay in the same plane as the chimney's bottom (y=8, wall lamp y=11) and could flicker. Not shown, since no client was started: the flame in game, its sorting against the chimney glass (the glass is drawn later and should lie over it), Fabulous graphics, shader packs, and the flicker. The lamp body is already lit by its own light 14, so full-bright mainly makes the flame itself brighter at night; the gain is modest by day.

### Verification

`./gradlew --no-daemon check build`: build successful, `FurnitureSelfTest passed: 44361 checks` (after the review fixes; also pins the 200-tick interval and checks every crafting recipe's category), `BuildingSelfTest passed: 1811 checks`. New self-test parts: fuel constants, level mapping (0 only when empty, thirds, monotone, clamped), filling (4 bottles fit, a 5th and a partly fitting one are refused and change nothing), charging (never negative or backwards, at most one interval across a game-time gap), a full tank lit through the scheduled checks burns exactly 96000 ticks, conservation over 20000 random fill/light/out/time/unload steps (poured = left + burnt, always 0..capacity), config parse/fallback/round trip, both lamp multiparts (parts, levels, flame, wall rotations), body models = outline boxes, oil parts inside the glass font and rising, flame above the font, pickaxe tag = the lamps and axe tag without them, the wall lamp without item model and recipe dropping the oil lamp, the recipe's feature switch, every message key the code sends, the optional seed oil entry, and (from Furniture's side) the optional lamp entry in Building's tag. Building's self-test now accepts optional object entries in its tag and requires every non-vanilla entry to be optional.

Headless dedicated server, `:candidate:runServer` (all modules) in a git-ignored `candidate/run`, flat world, forceloaded, driven through stdin. Lamps lit and put out with `setblock ...[lit=true]` / `[lit=false]` (the block entity is kept) and filled with `data merge ... {Fuel:...}`: **the right-click paths (filling from a bottle, flint and steel, empty hand) are not shown** — there is no debug command in this module and none was added.

Run 1 (new world), exact console lines:
- Placed: `execute if block 0 -60 0 jonacraft_furniture:oil_lamp[lit=false,oil=0,hanging=false,waterlogged=false]` → `Test passed`; data `{LastBurn: 0L, Fuel: 0, ..., Burning: 0b}`. Lit while empty → at the first check `[lit=false,oil=0]` `Test passed`.
- Levels: `{Fuel:24000}` → `[oil=1]`, `{Fuel:48000}` → `[oil=2]`, `{Fuel:96000}` → `[oil=3]`, each `Test passed`; `{Fuel:999999}` reads back `96000`, `{Fuel:-5}` reads back `0` and `[oil=0]` `Test passed`.
- Seed oil in the tag at runtime: chest slot with 3 `jonacraft_industry:seed_oil` → `execute if items block 0 -60 2 container.0 #jonacraft_furniture:lamp_oil` → `Test passed, count: 3`.
- Burn down from `Fuel:300`: lit → `{LastBurn: 803L, Fuel: 299, ..., Burning: 1b}`, 10 s later `{LastBurn: 1003L, Fuel: 99, ...}`, 6 s later `{LastBurn: 1102L, Fuel: 0, ..., Burning: 0b}` and `[lit=false,oil=0]` `Test passed` (an intermediate `[lit=true]` test at ~16 s failed because it had just gone out).
- Wall lamp facing north, `Fuel:96000`, lit: `[facing=north,lit=true,oil=3,waterlogged=false]` `Test passed`, `Fuel: 95999`; 2000 game ticks later `{LastBurn: 3343L, Fuel: 93999}`: exactly the elapsed time.
- Light in a closed dirt cavity: before `lamptest:dark` (predicate light 0) `Test passed`; unlit lamp with oil still dark `Test passed`; lit → light 13 one block above and 12 two blocks away `Test passed` (14 at the lamp); put out → dark again `Test passed`, `Fuel: 23900`, `Burning: 0b`.
- Under water: `[waterlogged=true,lit=true]` set by command → at the first check `[waterlogged=true,lit=false,oil=1]` `Test passed`, oil kept (`Fuel: 23999`).
- Bottom slab with Building: lamp placed, `jonacraft_building seat 8, -59, 0 jonacraft_furniture:oil_lamp offset=-0.5`; slab removed → the lamp popped off (`execute if block` → `Test failed`).
- Unloaded chunk: lamp at 300 -60 300 lit with `Fuel:24000` → `{LastBurn: 2283L, Fuel: 23999}`; `forceload remove`, 920 game ticks later (`The time is 2382` → `3302`) `forceload add`: still `{LastBurn: 2283L, Fuel: 23999}` and lit. In run 2 it read `Fuel: 23599` at game time 3644 and `23399` at 3844: about 440 loaded lit ticks charged 400 + 1, the 920 unloaded ticks not at all.

Run 2 (restart, same world): wall lamp `{LastBurn: 3343L, Fuel: 93999, Burning: 1b}` exactly as saved, still `[facing=north,lit=true,oil=3]`; the cavity lamp `Fuel: 23900`, unlit, cavity dark; the burnt-out lamp `Fuel: 0`, `[lit=false,oil=0]`. 380 ticks later the wall lamp had been charged again (`Fuel: 93599`): the scheduled check survived the restart.

Run 3 (`oil_lamp.enabled=false`): `oil_lamp.enabled=false` in the ready line, `Loaded 1528 recipes` (1529 before: the lamp recipe skipped); the lit wall lamp went out at its next check (`[lit=false,oil=3]` `Test passed`) and kept its oil (`Fuel: 93199`).

Run 4 (`:furniture:runServer`, Furniture without Industry and Building, new world): `Loaded 1322 recipes`, lamp placed, filled by command, lit and burning (`Fuel: 23999, Burning: 1b`), wall lamp facing east placed. `setblock` keeps a lamp on a bottom slab even without Building (the command ignores survival), so vanilla refusal on a slab is not shown.

Run 5 (after the review, new world): a check pending from an earlier burn no longer delays going out. A: lamp lit with a full tank at about game time 158, fuel cut to 100 by `data merge` at 198: out at 259 (`{LastBurn: 259L, Fuel: 0, Burning: 0b}`; the 40 ticks since the last check are charged to the new value), not at the old check near 359. B: lit with a full tank, put out, fuel set to 100 and relit at 518: still lit at 518 (`Fuel: 99`), out at exactly 618 (`{LastBurn: 618L, Fuel: 0}`, `[lit=false,oil=0]` `Test passed`), not at the old check near 679. No `ERROR` line.

All four runs: no `ERROR` or `Exception` line from any mod. Run 1 has one vanilla line `[main/ERROR] (Minecraft) No key layers in MapLike[{}]` from the empty `generator-settings` of the flat test world (run 4 used explicit layers and has none); run 4 warns `Missing data pack jonacraft_*` for the modules that were not loaded.

### Not shown

- The click paths: filling from a seed oil bottle (and the bottle coming back), flint and steel, fire charge, putting out by hand, and their action-bar messages.
- Placing by hand with the item: standing on a top face, wall lamp on a side face, refusal on an unsupported spot, Building's low-support placement check (only survival and seating were shown).
- Water flowing in or poured from a bucket into a lit lamp (`placeLiquid`); only a waterlogged state set by command was shown.
- Everything visual: model, textures, translucent glass, fill levels on the model, flame (the full-bright renderer, its 48-block cut-off, sorting behind the glass and the flicker), item icon and in-hand model, seated drawing on a slab.
- A real player's day: whether 20 minutes per bottle feels right.

### Decisions the owner might reverse

- Lighting needs flint and steel or a fire charge (candle rule) instead of an empty hand toggling both ways.
- No vanilla fallback fuel: without Industry the lamp cannot be lit.
- Breaking a lamp keeps its oil in the item (changed with the lamp in the hand).
- 20 minutes per bottle, 4 bottles, 3 visible levels, check every 10 s.
- The standing lamp is a `LanternBlock` subclass (to share Building's lantern rule and switch) and carries an unused `hanging` property.
- The wall lamp does not need its wall, like the wall shelf (vanilla wall torches pop off).
- Lamps need a pickaxe to drop, like lanterns.

## Lamp in the hand (branch `agent/furniture-handheld-lamp`)

The oil lamp item can be carried lit, gives light while the owner walks, and keeps its oil when placed or broken. The placed lamp's burn accounting is unchanged (no burning while unloaded, the `OilLamps.onPlace` ordering is untouched).

### Rules

Right-click **into the air** with the lamp in one hand (right-click on a block still places it, as before). The hand rules apply only when **no block is targeted** (the same ray the game uses, reach and all, fluids ignored): aiming at a block, the lamp's use passes, so the other hand's item keeps its own use (flint and steel lights the block, not the lamp). Decided by `logic/HeldLamp.decide`, first match wins:

| Other hand | Lamp | Result |
|---|---|---|
| a `lamp_oil` item | any | fill one bottle if the whole bottle fits, bottle comes back; otherwise "no room" |
| flint and steel or fire charge | unlit, has oil, eyes not under water | light (1 durability / the charge is used up) |
| flint and steel or fire charge | lit | nothing happens (the click is swallowed, it does not put the lamp out) |
| flint and steel or fire charge | no oil / eyes under water | refused with an action-bar message |
| anything else or empty | lit | put out (oil kept) |
| anything else or empty | unlit | hint in the action bar |

In creative mode filling uses no oil and hands out no bottle, both here and at a placed lamp (the oil is `consume`d, which creative skips; the bottle used to be added to the creative inventory). All of it is off when `oil_lamp.enabled` or `handheld.enabled` is false (message "switched off"). A stack of several plain lamps gives one lamp out of the stack when it is filled or lit (a charged lamp does not stack).

### The item state

Own data component `jonacraft_furniture:lamp_charge` `{fuel, lit, since}` with codec and stream codec (not `custom_data`): `fuel` in ticks of light (0..96000), `lit`, `since` the game time of the last charge. `since` is the only addition to the planned `{fuel, lit}`: it lets the burn be charged exactly (no up to 199 ticks of rounding either way) from a 200-tick step.

- **Stacking rule:** a lamp with oil or flame carries `max_stack_size = 1`; a lamp with no oil that is not lit carries neither component, so it stacks to 64 with every plain lamp. Lamps already in the owner's world have no component and are unaffected; a lamp that is emptied by hand-burn goes back to plain and restacks.
- **Burning:** `OilLampItem.inventoryTick` (server only). While the lamp is the main or the off hand item of a player, one step of 200 ticks (the same interval as the placed lamp) is charged when 200 ticks have passed since `since`; nothing is written in between. In any other slot a lit lamp goes out at its next tick, keeps its oil and is charged the time since the last charge (at most 200). Eyes under water put it out. **A lamp leaving the hands is always unlit:** when it becomes an item entity (thrown, dropped, death drop, chunk load of an old one; `ServerEntityEvents.ENTITY_LOAD`) it is replaced by an unlit copy with its oil, and what it burnt since its last charge (under 10 s) is not charged. In an item frame, on an armour stand or in a container nothing ticks it: no burning, no model flame. A lamp that sat lit somewhere nothing ticks it (a chest, the cursor) and is found in a hand or slot more than two intervals (400 ticks) after its last charge goes out at its next tick with its oil and **no charge for that time** (`HeldLamp.stale`); nothing is ever charged for time outside the hands. The clock `since` of a lit lamp is clamped to 0 or more when read (a hand-edited value near the minimum would make `now - since` overflow and the lamp never burn), a clock in the future charges nothing and is reset to now, and the placed lamp's charge (`LampFuel.charge`) reads an overflowing difference as one interval. Game time (`level.getGameTime()`) is the clock used everywhere; `/time set` changes the day time only, so it cannot move it, and a jump in either direction costs at most one interval and cannot freeze the lamp.
- **No re-equip animation:** `allowComponentsUpdateAnimation` returns false (a vanilla `Item` method), so the fuel update every 10 seconds does not replay the raising of the hand.
- **Bar:** the durability bar shows the oil (13 px, amber `#E8A21C`), visible while there is oil. Tooltip: minutes of light left, "Lit", a one-line hint; English and German.
- **Pick block and sync:** the placed lamp's block entity sends its oil to clients (`getUpdateTag` = the saved data, `getUpdatePacket`, sent with `sendBlockUpdated` whenever the oil changes: filling, lighting, going out and each check of a burning lamp, so about one small packet per lit lamp every 10 s). Before, the client's copy had no oil and a creative pick block (which builds the item on the client from the client's block entity) gave an empty lamp. The oil level is now synced to clients, so the picked lamp has the oil and is unlit, and the model and the item agree. The picked copy also carries the block entity data (`Burning`, `LastBurn`); placing it resets that accounting so breaking it at once loses nothing. **Placing:** a lit lamp places a lit block with the same oil (the block entity applies the component, `OilLamps.onPlace` is unchanged: the first scheduled check starts the accounting); not lit when the spot is waterlogged. **Breaking:** both lamp blocks' loot tables `copy_components` from the block entity; the lamp always drops **unlit** with the oil left (charged up to the moment of breaking if it burned), as a stack of one; an empty lamp drops as a plain lamp.

### Light while carried (server side, no other mod needed)

One invisible block `jonacraft_furniture:held_lamp_light` per player carrying a lit lamp:

- no shape, no collision, no occlusion, replaceable, destroyed by pistons, no drop, no item, no loot table, lets skylight through. Deliberately **not** an air block (`isAir()` false): the vanilla light block does the same kind of thing, but code that treats air specially (growth, fire, spawning checks) then never meets it by accident. It can be replaced by anything, also by water.
- placed only into **air** at the eye block, otherwise at the feet block; never replaces another block; nothing in water (eye and feet in water: no light); nothing in solid blocks.
- **moved** only when the player is 2 or more blocks (squared distance >= 4) from it, and checked at most every **10 ticks** (**20** when the performance profile is `performance`/`low`, read from the object share key `jonacraft_core:performance_profile` once per server start, like the shelf distance). The per-tick cost for a player without a lit lamp is two item checks.
- **self-cleaning:** on placement the block schedules a tick 20 ticks later. Each tick it keeps itself (and schedules the next) only when a tracked player holds a lit lamp **and** has this block as his light **and** is within 5 blocks; otherwise it removes itself. (The planned radius was 2 blocks, but the light may legitimately trail up to about 3 to 5 blocks behind a sprinting player between two checks, so 2 would remove it too early and flicker.) Scheduled ticks are saved with the chunk, so this also cleans up after a crash, logout, death, dimension change and chunk unload. A disconnect removes the light at once.
- never forces a chunk to load: positions in unloaded chunks are skipped.

Config in `config/jonacraft_furniture.properties` (keys are added to the file's defaults; an existing file keeps working and uses the defaults for the new keys):

| Key | Default | Meaning |
|---|---|---|
| `handheld.enabled` | `true` | the whole feature: use in the air, burning in the hand, server light. Off: lamps can only be placed and lit lamp items go out |
| `handheld.server_light` | `auto` | `auto`: on, except when the mod `lambdynlights` is loaded in the same JVM (it lights the lamp itself); `on`; `off` |
| `handheld.light_level` | `13` | 1-15; the block's light, read at start (needs a restart) |

**Config is read per side:** `OilLampItem.enabled()` and `OilLamps` read the config of the JVM they run in. On a dedicated server that is the server's file, which decides burning, light and the hand rules; a client only uses its own copy for the cosmetic arm swing prediction, so a client with different settings can see a swing the server then refuses (and the other way round). The block entity's synced oil is plain data and does not depend on it.

**Known effect:** the carried light is real light, so hostile mobs spawn less in its area (light 13 near the player), exactly as with a torch placed next to him. Other players see it as real light, and it follows with a delay of up to the check interval.

LambDynamicLights: the plan was to also ship a resource file that makes the lit lamp a dynamic light source for that mod. It is **left out**: the mod's documentation (the item file `assets/<namespace>/dynamiclights/item/<name>.json` with `match.items` and `luminance`) could be read, but it does not say how to match a data component value (`lit: true`), and it is the v4 documentation, whose Minecraft 1.21.1 support could not be confirmed. A file matching the item only would light unlit lamps too.

### Client

Two item predicates are registered by the client (`jonacraft_furniture:oil`, thirds 0..1, and `jonacraft_furniture:lit`, 1 only when the stack is rendered for an entity that holds it in its main or off hand and it is lit; a lamp in an open container screen, which is rendered for the local player, shows no flame). `models/item/oil_lamp.json` has six overrides: three oil levels and three lit variants. The variants are generated models (body, oil box, and for lit ones the glowing wick tip and two crossed flame planes, unshaded) so the hand model shows the level and the flame; there is no custom item renderer. The flame planes use `block/oil_lamp_flame_held`, an animated strip (4 frames of 16 x 16, the 5 x 7 texel flame of the block lamp in the same place; frame sequence 0,1,0,2,0,3,2,1 at 3 ticks, `.mcmeta`): a taller and a shorter frame and a slight sway give the flicker. Item model JSON cannot make a face self-lit, so the flame is not full-bright in the hand (only the block lamp's renderer does that). `ItemProperties.register` is deprecated in this Fabric version (compiles with a note); it still works.

Honest quality (art pass of 2026-12-20, `furniture/tools/paint_oil_lamp_held.py`, enlarged offline strips and renders only): frame 0 is exactly the placed lamp's flame (the script checks it); the body, the white core and the blue root are identical in all four frames and only the upper three rows move: frame 1 leans right, frame 2 leans left, frame 3 is a short, bright flare with the core one row higher. The sequence is twelve entries at 2 ticks each, irregular. It reads as a flame bending in a draught rather than the earlier one-texel tip shift; whether the flicker is lively enough is unknown. The lamp is 6 px wide and 13 px tall, so the six item variants and the base model now carry their own display transforms (the slot fills with a one pixel margin at scale 0.95; ground, item frame and hand are larger than a cube's defaults; the hand rotations are the vanilla block ones, which keep the lamp upright). Those numbers were computed from the model's projection, not tried in a client, so how the lamp sits in the first-person and third-person hand is still unknown.

### Verification

`FurnitureSelfTest` (check counters; paths normalise `\` to `/`): the full hand rule table (every other-hand kind x fuel x lit x water, plus explicit rows so the table cannot drift with the code), charge record, fill, stepping (nothing before 200, exactly 200 after, no negative fuel, out at zero, clock reset, a long gap costs one interval, other slot, water, switched off; a full tank lasts exactly 96000 ticks through the steps; 300 random sequences conserve oil), bar and tooltip numbers, both lamp loot tables copy the block entity components and still drop the lamp, the light block's data (blockstate, empty model, no item, no loot table, names), the item model overrides (six, registered predicates only, thresholds selecting levels 1 to 3, flame faces only in lit variants, textures exist), the animated flame (16 wide, whole frames, valid frame indices), the config keys (defaults, fallbacks, auto switch, clamps, interval per profile, file round trip), and the language keys.

Headless dedicated server (`:candidate:runServer`, all modules, git-ignored `candidate/run`, flat world, port 25711, driven through stdin, zero `ERROR`/`Exception` lines) with the op-level-2 command `/jonacraft_furniture_debug <heldlamp|placebreak|carrylight>`, which drives the real item and block code with a Fabric `FakePlayer` and logs `TEST PASS|FAIL`:

- `heldlamp` (15 checks): plain lamps stack to 64, a charged one does not, a drained one is plain again and equal to a new lamp; filling from `jonacraft_industry:seed_oil` in the off hand gives exactly 24000 fuel, one oil used and the glass bottle returned; flint and steel in the off hand lights (clock = game time, 1 durability); no charge before 200 ticks; after 200 ticks exactly -200 (23800) and the clock moves; the off hand burns too; moved to another slot it goes out with the oil minus the 50 partial ticks and still stacks to 1; an empty other hand puts it out; bar 13 / 7 / 1 / hidden, colour `e8a21c`; no re-equip animation; a stack of 3 lamps gives one filled lamp and leaves 2 plain ones.
- `placebreak` (5 checks): a lit held lamp with 30000 placed on stone gives a lit block, `oil=1`, block entity fuel 30000; an unlit lamp with 50000 on the east face of stone gives an unlit east wall lamp with `oil=2` and fuel 50000; 60 ticks later, broken with a pickaxe, the standing lamp drops unlit with 29940 (60 burnt) as a stack of one, the wall lamp with exactly 50000, an empty lamp as a plain lamp without component.
- `carrylight` (12 checks, the 12th is new: lit lamps in both hands give exactly one light block and one tracked entry): a FakePlayer holding a lit lamp gets exactly one light block at the eye block, block light 13 measured there; moving 1 block keeps it, moving 7 blocks moves it (one light, old place air); a light placed by hand with no holder is gone by 25 ticks; with eye and feet in stone no light and the stone untouched; in water none; back in air the light returns; lamp out: gone within 2 ticks; lit again: back; the disconnect handler removes it at once. The fake player is not in the player list, so the test calls `HeldLight.update` itself each tick, exactly as the server tick does for real players.

### Lamp fixes (branch `agent/furniture-lamp-fixes`)

Rules that changed: a lamp that leaves the hands is **always unlit** (item entity: put out on entry; stale lit lamp from a chest or the cursor: out without charge); the hand rule runs **only when no block is targeted**; the lamp's oil is **synced** to clients (update tag and packet); creative filling uses no oil and gives no bottle; a lit lamp's clock cannot overflow or freeze it; `FurnitureSelfTest` now also checks the flame strip (16 x 64, frames 0..3 of 4, so the `.mcmeta` and the image agree). The debug commands refuse unless their box is air, restore it (and the fake player, its inventory, creative flag and light entry) when they end or abort, and `heldlamp`/`lampfixes` wait until the world is 600 ticks old (they set clocks up to 300 ticks back, and a lit clock below 0 is clamped).

Headless run (`:furniture:runServer -PwithIndustry`, git-ignored `candidate/run`, flat world, port 25711, stdin; zero `ERROR`/`Exception` lines):

- `lampfixes` (16 checks): `since=Long.MIN_VALUE` read through the real codec is 0; an item with that clock goes out with its 5000 oil (stale) instead of freezing; a clock 300 old charges exactly 200 and moves to now; a clock 1,000,000 ticks in the future charges nothing and is reset to now; a lamp that sat 5000 ticks lit goes out with 5000 oil; a lit lamp dropped by the fake player is an item entity with `lit=false`, fuel 5000, stack of 1, and picked up 260 ticks later it is still unlit with 5000 (nothing charged for the time on the ground); flint in the off hand with the crosshair on the ground: hit is a block, `use` returns PASS, the lamp stays unlit, flint at 0 damage, and the flint's own `useOn` on that same hit puts fire above the block (1 durability); with the crosshair in the air (hit MISS) the lamp is lit with the clock at game time (flint 2 durability); creative fill in the hand and at a placed lamp: 24000 in, oil still 2, no glass bottle; the lamp's update tag is `{Burning:0b,Fuel:48000,LastBurn:0L}`, a block entity that reads it (as the client does) gives a lamp with 48000, unlit, stack 1, and the same for a burning lamp; a pick-block copy with stale `Burning`/`LastBurn` data placed and broken at once drops all 4000; a placed lit lamp with `LastBurn=Long.MIN_VALUE` is charged exactly one interval (4800) at its next check and keeps burning.
- `lightblock` (7 checks): the light block has an empty outline and collision shape, is replaceable, `DESTROY` on a piston push, not air, invisible, no item (nothing to pick); a ray through it hits the stone behind it; a zombie finds a path through a closed corridor with light blocks across it and reaches the target, and with stone there it does not; the block is pathfindable for land and air; a piston pushing into one destroys it (the moved block is the piston head); water above one in a closed cell takes its place (flowing water, no light left); no light block remains in the box.
- `heldlamp` 15, `placebreak` 5, `carrylight` 12 checks: all pass unchanged in meaning.

### Not shown

- **Everything on the client**: the flicker, the animated flame in the hand and its look, the oil levels on the hand model, the bar and tooltip drawing, whether the hand model's position is good (it has its own display transforms since the art pass, computed offline), the raise animation really not replaying on fuel updates (the override is verified, the render is not), the swing on a click.
- How smoothly the light follows a walking player (up to the check interval plus the 2-block threshold behind), and flicker of the light when it moves.
- Frame rate while walking on a weak GPU and on a phone (a moving light makes the lighting engine and the chunk meshes near the player update every move).
- Behaviour next to LambDynamicLights (`auto` switches off, but it was not run with that mod), and any other mod that adds a light block of its own.
- A real player (network, the disconnect event, a death, a dimension change, chunk unload and the saved scheduled tick after a restart); the cleanup by the block's own tick was shown with a light placed by hand.
- The click paths of a real client (the arm swing, `use` through the real input packet): the use code was called directly.
- Right-click on a block with oil/flint in the other hand: the lamp places (or passes, and then the other hand's item has its own use); fill/light never happen while a block is targeted. An unlit lamp in a stack of several was shown only through the debug command.
- **The synced oil on a real client**: the update tag is built and read back by a block entity in the same JVM, the way the client's handler does; the packet on the wire, the client's own pick-block key (`Minecraft.pickBlock`) and the lamp model after a pick were not run. `sendBlockUpdated` after each change was not observed as a packet.
- Dropping through a real inventory screen, death drops and hoppers: the drop is shown with the fake player's `drop`, which uses the same item entity entry (`ENTITY_LOAD`) every route goes through; the lit-lamp tooltip of a lamp left lit in a chest still says "Lit" until it is next ticked in an inventory.
- A negative control of the stale pick-block data: it is shown that the drop has all 4000, not that without the reset it would have 3800 (reasoned from `burn`).
- The aiming rule uses the same ray as vanilla's `getPlayerPOVHitResult`; a real client's targeted block and the packet order of `useItemOn` then `use` were not run.
- Saving and loading the component through a world save (the codec is the same one the stream codec and the debug stacks used in memory; a restart with a lamp item in a chest was not run).

### Decisions the owner might reverse

- The component carries a third field `since` (the clock), and a lamp with no oil and no flame carries no component, so old stacks keep stacking.
- Fire on a lit lamp does nothing (it does not put it out); only a non-fire other hand (or empty) puts it out.
- Putting out by hand needs a click into the air; a lit lamp in the other slot (not a hand) goes out by itself at the next tick.
- Using the lamp on a block always places it; the hand rules apply only in the air.
- Light radius for self-cleaning is 5 blocks (planned 2), default light level 13, check every 10 ticks (20 on performance).
- The light block is not an air block.
- Breaking now keeps the oil and drops the lamp unlit (the old behaviour lost it).
- The carried light also reduces mob spawning near the owner.

## To check in a client

Wall shelf: the five items on the board in all four facings (cubes alternating front/back, flat items leaning against the wall, nothing poking into the wall or off the front), items appearing and disappearing right after a change, the hopper screen and its title. Shelf and table update: item positions and sizes in the compartments (blocks as small cubes, flat items upright, the lower row in a stacked shelf), that items appear and disappear right after adding or taking them, the connected look of side-by-side and stacked shelves (one divider, no doubled boards), the shared screen of 2 to 6 connected shelves and its row order (top row first, left to right), the screen closing when a member is broken, long and large tables (legs only at outer corners, rails without gaps), and the already placed shelves and tables in the existing world.



No client was started. Everything visual is unverified in game: models, textures, the automatic UVs on thin faces, item icons (the chair has its own GUI transform), the stairs blockstate rotations (taken from the Terra wood family), and how the laminate reads next to vanilla blocks. Gameplay points to try: sitting height and camera on the chair, dismounting, sitting while another player sits, the two chest screens and their titles, table joining when placed by hand in both orientations, wall shelf placement on all four walls, panel placement on floors, ceilings and walls.

An offline preview (not in the repository; updated for the shelf and table changes with connected shelf groups, a 2x2 group filled with mock-up item boxes, an 8-long table, a 3x3 table and an L-shaped table) was rendered from the JSON models with a small software rasteriser: all textures at 10x and every furniture model in each finish, three joined tables, and the building set.
