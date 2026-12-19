# Furniture: pressboard and flat-pack pieces

Development prototype. Module `furniture/`, mod id `jonacraft_furniture`, version 0.1.0-alpha.1, MIT. Depends on Fabric API and Minecraft 1.21.1 only; `jonacraft_industry` is suggested, not required, and there is no compile dependency on any other JonaCraft module. All items appear in the JonaCraft creative tab because their namespace starts with `jonacraft_`.

Purpose: more uses for the saw bench's sawdust. Sawdust is pressed into boards, the boards are laminated, and the laminate is cut into panels that become simple, light furniture.

## What exists

31 blocks, each with a block item of the same id.

| Group | Ids |
|---|---|
| Raw material | `pressboard` |
| Building set, per finish | `<finish>_laminated_pressboard`, `…_stairs`, `…_slab`, `…_panel` |
| Furniture, per finish | `<finish>_shelf_unit`, `<finish>_side_table`, `<finish>_dining_table`, `<finish>_chair`, `<finish>_drawer_chest`, `<finish>_wall_shelf` |

Finishes: `white`, `birch` (a printed pale wood decor, named "Birch-Look" in game) and `charcoal`.

Also registered: the entity type `jonacraft_furniture:seat` (invisible helper for sitting), the block entity type `jonacraft_furniture:storage`, and the item tags `jonacraft_furniture:sawdust_fuel` and `jonacraft_furniture:laminate_panels`.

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

## To check in a client

Wall shelf: the five items on the board in all four facings (cubes alternating front/back, flat items leaning against the wall, nothing poking into the wall or off the front), items appearing and disappearing right after a change, the hopper screen and its title. Shelf and table update: item positions and sizes in the compartments (blocks as small cubes, flat items upright, the lower row in a stacked shelf), that items appear and disappear right after adding or taking them, the connected look of side-by-side and stacked shelves (one divider, no doubled boards), the shared screen of 2 to 6 connected shelves and its row order (top row first, left to right), the screen closing when a member is broken, long and large tables (legs only at outer corners, rails without gaps), and the already placed shelves and tables in the existing world.



No client was started. Everything visual is unverified in game: models, textures, the automatic UVs on thin faces, item icons (the chair has its own GUI transform), the stairs blockstate rotations (taken from the Terra wood family), and how the laminate reads next to vanilla blocks. Gameplay points to try: sitting height and camera on the chair, dismounting, sitting while another player sits, the two chest screens and their titles, table joining when placed by hand in both orientations, wall shelf placement on all four walls, panel placement on floors, ceilings and walls.

An offline preview (not in the repository; updated for the shelf and table changes with connected shelf groups, a 2x2 group filled with mock-up item boxes, an 8-long table, a 3x3 table and an L-shaped table) was rendered from the JSON models with a small software rasteriser: all textures at 10x and every furniture model in each finish, three joined tables, and the building set.
