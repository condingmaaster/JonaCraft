# JonaCraft Inventory — carrying, clothing and a free quick draw

Status: draft for Jona's approval, nothing implemented.

Planned module `inventory/`, mod id `jonacraft_inventory`, depending on `jonacraft_core` and Fabric API only (a new
module needs one line in the shared `settings.gradle`; the coordinator owns that file). Answers the owner wish
"customisable inventory: slots from bags, belt and clothing instead of a fixed 36, free quick bar, sorting; more
real-life features and character freedom" (BACKLOG, owner wishes). The mod's own menus and HUD replacing vanilla are
the last step of the project (BACKLOG, priority 3, module `interface`), so everything here is built on vanilla
screens plus plain stand-ins that the interface module can replace. Every number is a **proposal**; none has been
played. Vanilla facts were checked in the 1.21.1 jar with `javap`; what could not be checked is marked "to verify".

## 1. What carrying should feel like

At the start you carry what your hands and pockets hold: a handful of things, not a warehouse. Clothes with pockets, a
belt pouch and above all a backpack make room, so every piece of kit changes how long you can stay away from home, and
a full set of gear gives exactly the 36 slots vanilla gives for free. A tool belt lets you draw your pick or sword
with one key without hunting through the hotbar, and a flask on the belt can be drunk from without taking it into
your hand. Nothing you own is ever deleted or dropped behind your back: gear you take off leaves your items where they
are, the screen just stops letting you put more into the slots you can no longer use. Weight is a separate, optional
layer that is off by default and never stops you, it only slows you after a warning.

## 2. Options and recommendation

### 2.1 How to get "different numbers of slots" — judged

Verified in 1.21.1: `Inventory.INVENTORY_SIZE = 36` (`items`, hotbar = indices 0–8), `armor` (4), `offhand`
(`SLOT_OFFHAND = 40`); `InventoryMenu` hard-codes menu slots: 0 result, 1–4 crafting grid, 5–8 armour, 9–35 main,
36–44 hotbar, 45 off hand. The menu and its slot indices are synced to the client by index, and other mods and screens
(chests, shift-click, creative tab, hoppers via `Inventory`) assume them.

| Option | Compatibility | Save safety | Effort | Feel |
|---|---|---|---|---|
| (a) Keep the 36 slots, **lock** slots without equipment | Best: no index changes anywhere; every vanilla and modded screen keeps working | Best: items stay in the vanilla list; removing the mod leaves everything in place | Small: two mixins + sweep, client greying | Familiar; capacity visible as greyed slots; less "real" than separate bags |
| (b) Own secondary container per player (attachment, own screen) | Good: vanilla untouched; other mods cannot reach it, so no auto-pickup, no hopper, no shift-click | Medium: items live in mod data; dropped on removal of the mod unless a loader step returns them | Medium: screen, menu, transfer rules, death/respawn copy | Real "second bag", but a second place to look |
| (c) Wearable container items (own item with a data component; bundle-like) | Good: stacks are ordinary items | Medium: nested stacks in a component; item destroyed = contents gone | Medium–large: tooltip, insert/extract rules, dupe tests | Most real: a bag you can hand over or lose |
| (d) Replace the inventory menu | Worst: breaks every mod that assumes the layout | Risky: slot-index migration | Large | Whatever the interface step designs |

Bundles: `Items.BUNDLE`, `BundleItem` and the component `DataComponents.BUNDLE_CONTENTS` exist in the jar, but the
item sits behind `FeatureFlags.BUNDLE`, which is not in `VANILLA_SET`; its recipe lives in the experimental datapack
`data/minecraft/datapacks/bundle` (rabbit hide + string). A default world does not have bundles (not run; default
flag set is to verify). A bundle-based pouch would therefore need either that datapack or our own item; the vanilla
tooltip and click handling are a good model, but the weight rule (a bundle holds 64 "units": 1 for a 64-stack, 64 for
a tool) does not fit our slot idea. Verdict: (c) is the right idea for much later, as own items, not for the first
package.

**Recommendation for the first package: (a) plus a small gear screen, with no (b), (c) or (d).** (a) cannot lose a
stack, keeps every vanilla and modded screen working, is switchable to "all 36 open" with one setting, and costs the
least. The only gear storage is 7 stacks of gear items themselves (section 4.2), shown in a stand-in screen.

### 2.2 Slots from equipment

Open slots = hotbar (indices 0–8, always open) plus the first N of the 27 main slots (9–35). N is the sum of the
carrying values of the worn gear plus a base that depends on the preset. Locking is contiguous from the top, so shift-click and
pickup fill open slots first with no special handling.

| Gear (worn in gear slot) | Proposal | Slots added |
|---|---|---|
| Naked base ("hands and pockets") | preset | Gentle 6, Standard 3, Harsh 0 (plus the always-open hotbar: 15 / 12 / 9) |
| Work trousers (legs) | 6 wool | +2 |
| Jacket (body) | 8 wool + 2 string | +4 |
| Belt pouch (belt) | 3 leather + 1 string | +3, 1 flask loop |
| Tool belt (belt) | 3 leather + 2 string + 2 iron nugget | +1, 2 holsters, 1 flask loop |
| Backpack (back) | 6 leather + 2 string + 1 iron nugget | +9 |
| Large backpack (back) | 1 backpack + 4 leather + 4 string + 2 iron ingot (upgrade) | +15 |

Maximum N = 2 + 4 + 3 + 15 = 24 plus Standard base 3 = 27: full kit equals vanilla's 36 exactly (Gentle and Harsh
cap at 27). A naked Standard character has 12 slots, a first-day character with a belt pouch and a backpack 24.
The belt slot holds one belt (pouch or tool belt), not both, so the tool belt trades 2 slots for the holsters.
Quiver (arrows only, drawn by the bow before the main inventory): not in the first package (section 5).
"Armour separate": the four vanilla armour slots and the off hand are untouched; clothing and armour are worn
together.

### 2.3 Lock semantics (the important rule)

A **locked slot refuses new items** (placing by hand, shift-click, pickup, `Inventory.add`, hoppers into the player do not
exist). **Items already inside a locked slot stay and can be taken out.** Nothing is moved or dropped automatically.
This one rule covers: taking off a backpack (items stay put, you cannot add more until you free slots), creative
mode and switching back to survival, other mods' or commands' items, and old worlds (section 6). It cannot dupe or
lose items. A message tells the player once per change: "Pack off: 11 slots locked, 5 still hold items."

### 2.4 Free quick bar

Rebinding which slots the hotbar keys address (a permutation of 9 positions) means changing client key handling,
`ServerboundSetCarriedItemPacket` validation and every mod that reads `inventory.selected`: high risk, low gain.
Recommended instead: **quick draw by swap**.
- Tool belt: 2 holsters (A, B) in the gear attachment. Accept items from an item tag (`#jonacraft_inventory:holsterable`:
  vanilla tools, swords, axes, bows and crossbows; data-pack extensible), never stacks above 1.
- Key "Draw A" / "Draw B" (proposal: `H` and `J`; the combat keys are Left Alt, U, R, I, and voice chat has its own):
  swap main-hand item with that holster on the server; repeating the key swaps back. Empty holster + empty hand = no
  action. Swapping costs no stamina.
  Combat unarmed moves need an empty hand (COMBAT section 3): with a tool in the holster the player can holster it
  (one key) and fight unarmed, which is the "freedom" gain.
- Flask loop (belt pouch or tool belt): 1 slot accepting water bottles and the future waterskin
  (`#jonacraft_inventory:flask`). Key "Drink from flask" (`N`, proposal) calls survival's drink rule on the stack
  through an optional Core capability (section 4.5); without survival the key says "Nothing to drink".
- No remapping of keys 1–9, so touch controls and other mods are unaffected.

### 2.5 Sorting, stacking, quick move

- **Sort** (key `Y` proposal + `/jcinv sort`): server-side, merges partial stacks, sorts open main slots by tag
  group (tools, weapons, building, food, materials, other), then item id, then count descending. Never touches the
  hotbar unless `sort.include_hotbar=true`, never touches locked slots, never moves items between locked and open.
  Also sorts an open container if the key is pressed while one is open (container under the screen is
  `player.containerMenu` with its non-player slots; to verify).
- **Quick-stack to container** (move all matching items into the open chest): later, needs a screen button.
- **Quick move**: nothing to rebuild; `InventoryMenu.quickMoveStack` and `moveItemStackTo` call `Slot.mayPlace`, so a
  mixin on `Slot.mayPlace` (vanilla returns `true`, verified) respects locks everywhere the player's `Inventory` is
  shown, including chest screens.
- Locked slots are drawn dimmed by one small client mixin; a server-only fallback (no dimming) is possible, then the
  action bar says "Carrying 12/36" when a stack bounces.

### 2.6 Weight or bulk (optional, off by default)

"Load" in kilograms. Per item class by tag (data pack, default normal): `light` 0.05 kg (string, feather, seeds),
`normal` 0.2 kg (default, tools, food), `heavy` 0.6 kg (stone, ore, ingots, logs), `dense` 1.5 kg (metal blocks,
machines). Armour worn counts 50 %. Load = Σ stack count × class weight over all 36 inventory slots and gear.
Capacity = 20 kg + 8 kg per 10 slots open (full 36 open = 49 kg; naked Standard ≈ 29 kg).

| Load / capacity | State | Effect |
|---|---|---|
| ≤ 100 % | light | none |
| 100–130 % | Burdened | warning once; walking speed −5 %; combat stamina regen ×0.85 (clamped by combat's own floor) |
| > 130 % | Overloaded | walking speed −15 %, no sprint; items can still be picked up, with a warning per 30 s |

Tie to tiredness (survival rest): exhaustion + 10 % while Burdened (only through survival's optional capability).
Never a hard stop, never damage, creative and spectator untouched. Off in all presets except a new fourth preset
"Realistic". Cost: one scan of ≤ 36 stacks every 20 ticks per player, staggered, only when `load.enabled`.

### 2.7 Death, removal, creative, other mods

- **Death**: vanilla `dropAll` drops the 36 slots and armour as usual. Gear items worn in the gear attachment are
  dropped at the death point too unless `keepInventory`; with `keepInventory` the gear is kept (copied to the new
  player). Because the 27 main slots drop in full, nothing needs special treatment.
- **Removing a pack with items in it**: items stay (rule 2.3). A pack can always be taken off.
- **Creative**: no locks, no load, gear screen usable; items placed in locked slots stay when going back to survival.
- **Other mods' items and containers**: items are just stacks; their screens use `Slot(Inventory, …)`, so locks apply;
  curios-like mods add their own slots and are independent.
- **Wearing wrong things**: gear slots accept only items with the gear tag/component for that slot.

### 2.8 Recipes

Leather, wool, string, iron nuggets and ingots only (table above). No new materials in the first package; Industry
could later offer sewn leather, buckles and waxed cloth through the same tags. Cloth is vanilla wool for now
(clothing is dyeable by crafting with dye as a later hook for the interface step).

The state exposes `gearStack(slot)` so the interface step can later draw the pack, belt tools and flask on the character; the first package draws nothing there.

## 3. Character freedom

Kept to what makes sense before the interface exists.

**In the first package: clothing as real items.** Work trousers and jacket are worn in two gear slots, separate from
armour, and carry two values in an item component (`jonacraft_inventory:clothing`: `pockets`, `warmth`):
- pockets: slots (table 2.2);
- warmth: survival's temperature currently counts leather armour pieces (each cancels up to 1 cold point, total
  cap 4) and metal armour in heat. Clothing adds `warmth` (trousers 0.5, jacket 1.0 — proposal) against cold only,
  counted in the **same cap 4** so clothing is never mandatory but never wasted. The bridge is an optional Core
  capability `jonacraft:player_warmth_bonus`, registered by inventory and read by survival if present (same pattern
  as survival's `jonacraft:player_stamina_modifier`). Without inventory, survival is unchanged.
- No new slot for hats, gloves or shoes: those are the armour slots.

**Later ideas, not in the first package (interface/visual step or after):** skin, hair and build choices; dye colours
and patterns; visible backpack, belt tools and flask on the model; hand-carrying one heavy block or sack with both
hands (slows, no fighting); sitting or lying on the ground; crawl and vault over fence-high obstacles; a quiver on the
hip or back; a second bag on the front (satchel); simple "outfit" presets. None of these needs the first package to be
different; each is listed so it is not forgotten.

## 4. First package in detail

Nothing below exists. The package is: gear slots with lock rules, six gear items, a plain gear screen, status line,
sort, quick draw, flask drinking and the warmth bridge. Weight is an optional later slice.

### 4.1 Rules (proposals)

1. Open slots: hotbar 0–8 always; main slots 9 … 9 + N − 1 with N from 2.2 (min 0, max 27).
2. `Slot.mayPlace` and the free-slot search refuse locked slots (2.3); taking out stays allowed.
3. Gear slots (7 stacks, size 1): 0 back, 1 belt, 2 body, 3 legs, 4 holster A, 5 holster B, 6 flask. Holsters and the
   flask accept items only while the worn belt provides them (belt pouch: flask; tool belt: A, B, flask). Removing a
   belt with items in holsters/flask is refused, message "Empty the belt holsters first" (these are single stacks, so
   this cannot trap the player).
4. Gear is worn by use: right-click a gear item in hand puts it on (swaps with the worn one, which goes to the hand
   stack or main inventory, or drops at the feet if nothing fits). The gear screen (key `K` proposal; also
   sneak + use with an empty main hand and off hand when survival's water drinking does not apply, as a touch fallback;
   to verify that `UseItemCallback` fires for an empty hand) shows the 7 slots.
5. Quick draw: swaps main hand with holster A/B; a stack with more than 1 item is not holsterable. Rate limit: one swap per
   4 ticks. Works only when the player is not dead, sleeping, spectating, or using a gear screen.
6. Flask: drinking is survival's rule applied to the flask stack (+6 thirst for a water bottle, same quality marker),
   result bottle goes back into the flask slot; 20-tick cooldown shared with hand drinking.
7. Sort: as 2.5; 20-tick cooldown; works on up to 27 + 9 stacks.
8. Locked-slot messages: at most one per 5 s per player.

### 4.2 Data model

- **Player attachment** `jonacraft_inventory:player`, persistent, schema version 1, via Fabric `AttachmentRegistry`
  (the same API survival uses; marked experimental in 1.21.1). Content: `{v:1, gear:[7 × ItemStack-or-absent],
  hints:int, cooldown fields are transient}`. Stacks are written with the item codec so data components survive;
  whether Fabric's attachment codec has registry access for stacks with component values that need dynamic
  registries is **to verify** (our gear items use only plain components, so item ids and simple components are
  safe); fallback is Core's `VersionedStateStore`.
- **Death and respawn**: not `copyOnDeath` (that would duplicate gear dropped on death). A handler on
  `ServerPlayerEvents.COPY_FROM` copies gear when `alive` (end return) or `keepInventory`; death without keepInventory
  drops gear stacks at the death position (`ServerPlayer.restoreFrom` exists; the drop hook is a small mixin on
  `Player.dropEquipment` tail or `ServerLivingEntityEvents.AFTER_DEATH`, to verify the order against grave mods).
- **Item components**: own `jonacraft_inventory:carry` on gear items (`slots`, `holsters`, `flask`, `cold_warmth`),
  declared in item registration so recipes and data packs can retune them; not `custom_data`, because these are our
  own items (nothing outside the mod needs them).
- **Derived, transient**: `openMain` int and `locked` flag per slot, recomputed when gear changes, a gear stack
  changes or the preset changes; stored on the player object (not saved).
- **Synced** to the owner only: `S2C jonacraft_inventory:state { byte openMain, byte holsterMask, byte flaskPresent }`
  on change (≤ once per tick); the gear stacks travel through the gear menu when it is open. No other player sees it
  in the first package.
- Schema bump rule: unknown newer version → read what is known, log, never crash; bad values sanitised (as survival).

### 4.3 Plain stand-in display

- Locked slots drawn dimmed in every screen that shows the player's inventory (one mixin on slot rendering, flagged by
  `openMain`); falls back to the action bar line if the mixin is switched off.
- One action-bar line while the inventory or gear screen opens and on every lock change: "Carrying 12/36 · pack off".
- Gear screen: vanilla `MenuType.GENERIC_9x1` with a server-only custom menu (seven slots + two blank positions that
  accept nothing), the vanilla client draws it as a one-row chest; to verify that a custom `AbstractContainerMenu`
  can use a vanilla menu type with its own slot restrictions (`Slot.mayPlace` returns `true`, so restrictions must be
  server-side `Slot` subclasses; the client just resyncs rejected moves).
- Tooltips on gear items list slots, holsters and warmth in plain text.
- All client code in `client/InventoryOverlay` and `client/GearKeys`, replaceable.

### 4.4 Config and presets (style of SURVIVAL.md)

`config/jonacraft_inventory.properties`, defaults written on first start, parse never throws, out-of-range clamped:
`enabled`, `preset=gentle`, `gear_slots.enabled`, `quick_draw.enabled`, `flask.enabled`, `sort.enabled`,
`sort.include_hotbar=false`, `load.enabled=false`, `existing_items.keep=true`, `hints.enabled=true`, client keys
`hud.status_line`, `hud.lock_overlay`. Master `enabled=false`: no mixins applied, no handlers, no commands, all 36
slots open (log line says so). Debug command `/jcinv` (permission 2): `show [player]`, `set <player> gear <slot> <item>`,
`clear <player>`, `sort`, `fake` runs.

| Preset | Naked base (main slots) | Hotbar | Load | Lock rule |
|---|---|---|---|---|
| Vanilla | 27 (all 36 open) | 9 | off | no locks, gear still wearable for warmth and holsters |
| Gentle (default) | 6 | 9 | off | as 2.3 |
| Standard | 3 | 9 | off | as 2.3 |
| Harsh | 0 | 9 | off | as 2.3; sort never touches the hotbar |
| Realistic | 3 | 9 | on (2.6) | as 2.3 |

An explicit whole-number knob wins over the preset (same rule as survival's presets).

### 4.5 Fairness

- No item is deleted, dropped or moved without the player acting (2.3). Death follows the gamerule.
- Full kit equals vanilla capacity; early cost is a few leather, wool and string; Gentle starts with 15 slots.
- The first lock bounce shows a hint explaining gear; gear can always be taken off; nothing needs a bench.
- Peaceful, creative, spectator: no locks, no load.
- Warmth never stacks above survival's cap of 4.

### 4.6 Performance and phone

- Per player: recompute `openMain` only on gear change (≤ 7 reads); mixins read a cached int (O(1)); the free-slot
  search stays ≤ 36 steps.
- Sort: one run per request, ≤ 36 stack moves, 20-tick cooldown.
- Network: ≤ one 3-byte payload per change; nothing per tick.
- Client: ≤ 27 translucent rectangles while an inventory screen is open; nothing otherwise. No new textures beyond six
  placeholder item icons (labelled placeholders until the asset pass).
- Android launcher: all actions have a non-key path (use-to-wear, gear screen via sneak + use, commands); no new
  gestures. Whether the launcher maps `K`, `H`, `J`, `N`, `Y` to touch buttons is **to verify with Jona**.

### 4.7 Headless tests (Fabric `FakePlayer`)

| Rule | Test |
|---|---|
| Capacity from gear | pure `CarryRules` self-test: all gear combinations, caps 0 and 27, presets, monotonic |
| Locks | FakePlayer with Standard, no gear: `inventory.add` 40 stacks of cobblestone → 12 slots filled, the rest returned or dropped; slots 12–35 empty |
| Shift-click and menu | `inventoryMenu.clicked(9+n, QUICK_MOVE)` and cursor placement into locked slot are refused |
| Gear removal | fill 24 slots with backpack, take it off: items still there, new adds refused, taking out works |
| Death | `keepInventory` on/off: gear and slots as in 2.7; no duplicate between drop and new body |
| Codec | write/read schema v1, bad values, unknown version, missing stack |
| Quick draw | swap with holster A twice returns the original state; refused for 2-stack and when holster absent |
| Sort | order, merge, locked untouched, hotbar untouched, idempotent |
| Flask (needs survival) | drink from flask stack raises thirst by 6 and returns the empty bottle |
| Master off | no mixin applied (log), `/jcinv` unknown, 36 slots open |

Persistence across a real client restart and the dimmed slots need Jona's client; the headless runs prove the rules
and the codec, not the screen.

## 5. Not in the first package

- **Own replacement of the inventory menu (d)**: belongs to the interface module at the end.
- **Own secondary container (b) and wearable bags with contents (c)**: second storage place, dupe surface, mod
  incompatibility; revisit after the lock model has been played.
- **Free remapping of the hotbar keys**: client key handling and packet changes; quick draw covers the need.
- **Quiver**: arrow selection is read by vanilla `Player.getProjectile` and by other mods; needs a safe hook.
- **Weight and bulk**: slice 8, off by default, after the slots are tuned.
- **Quick-stack to chests, auto-sort buttons, favourites**: need screen buttons; later.
- **Body, hair and skin choices, dyeing, visible gear, carrying with both hands**: interface/visual step.
- **Gear durability, repair, weather soaking of clothes**: survival has "wet"; do not invent a second system now.

## 6. Interactions and risks

- **Vanilla screens and shift-click**: all go through `Slot.mayPlace` or `Inventory.add`/`getFreeSlot` (to verify the
  complete list of paths: `add`, `getSlotWithRemainingSpace`, `ServerPlayer` pickup, `placeItemBackInInventory`).
  Risk: a path that bypasses the mixins puts an item in a locked slot; harmless by rule 2.3 (the item is just there).
- **Creative inventory** writes slots by index: allowed (no locks in creative); on return the items stay.
- **Hoppers and dispensers**: hoppers do not push into player inventories. A dispenser equips only `Equipable`/armour
  items; gear items do not implement `Equipable`, so they are ejected as items. No equipping through them.
- **keepInventory**: gear is kept together with the 36 slots (4.2). A mod that keeps only parts of the inventory
  could duplicate or lose gear; documented.
- **Curios-like / trinkets mods**: independent; they would show their own slots next to ours. Backpack mods stack a
  second backpack; allowed, the player decides. Not tested.
- **Other mods that move the player's items by index** (autosort, replenish): they obey locks through `mayPlace`; if
  not, rule 2.3 still holds.
- **Mixin load order**: the three mixins are small injections, none an overwrite; survival's mixins touch `FoodData`,
  combat's touch rendering and attack code; no overlap known.
- **Android launcher**: key bindings unknown (4.6). The first lock bounce hint must not need a keypress.
- **Existing worlds**: the mod promises new worlds, but a player with 36 items simply keeps all of them in locked
  slots (rule 2.3), can take them out and cannot add new ones until slots free up; a one-time hint explains it.
  `existing_items.keep=true` is the only mode; there is no "drop surplus" mode. Removing the mod: gear stacks in the
  attachment are lost with a log line unless an optional pre-removal command `/jcinv give-back` (planned, small) hands
  them over; items in the 36 slots are untouched.
- **Network and sync**: if a lock mixin rejects a move the client has already predicted, the vanilla resync fixes it;
  a very laggy client may see a one-frame flicker.
- **Balance**: Gentle's 15 slots may feel generous, Harsh's 9 slots punishing; presets exist for this.

## 7. Build order

Each slice ends with `./gradlew check build` green plus its acceptance; none started.

| # | Slice | Acceptance |
|---|---|---|
| I0 | Module skeleton: config, presets, `/jcinv show`, master switch | headless `runServer` loads, prints config, no ERROR lines; master off logs the switch-off line |
| I1 | Pure `CarryRules` + attachment + codec, schema 1 | self-test passes (capacity table, caps, codec round-trip with bad input) |
| I2 | Locks: `Slot.mayPlace` and free-slot mixins, derived `openMain` | FakePlayer test: Standard naked takes 12 slots of 40 offered stacks; quick-move and cursor placement refused |
| I3 | Gear items (six), registry, tags, recipes, use-to-wear, gear menu, status line | FakePlayer wears gear by use: capacity changes as in 2.2; recipe count increases by 6, unknown-item check passes |
| I4 | Gear removal, death, `keepInventory`, creative, sync payload, dimmed slots | removal test keeps items; death tests with both gamerule values; payload only on change |
| I5 | Quick draw and sort | holster swap round trip, refusals; sort is idempotent, hotbar and locked slots untouched |
| I6 | Flask and survival bridge (`drink_item`), warmth bonus capability | with survival: flask drink +6 thirst; temperature test shows jacket reduces cold within the cap; without survival the mod runs |
| I7 | Preset and balance pass, hint toasts | Jona plays a new world on Gentle for one session and reports |
| I8 | Optional load (Realistic preset) | pure test of the weight table and states; FakePlayer speed attribute changes at 100/130 %; off by default |
| I9 | Later: quiver, quick-stack, visible gear | separate design review |

## 8. Decisions for Jona

Answer with one word each.

1. **Lock slots by gear instead of a fixed 36?** Recommend **yes**: no index changes, no lost items, switchable off.
2. **Naked starting capacity?** Recommend **gentle** (15 slots; standard 12, harsh 9): nobody has played it, same as survival's default.
3. **Weight on?** Recommend **off**: it is a second pressure on top of thirst, cold and stamina and needs its own tuning.
4. **Quick draw by swap keys or remapping the hotbar?** Recommend **swap**: remapping breaks touch controls and other mods.
5. **Clothing warmth in the first package?** Recommend **yes**: it gives clothing real meaning with survival's existing temperature.
6. **Gear dropped on death?** Recommend **drop** (follows the keepInventory gamerule): the same rule as the rest of the inventory.
7. **Quiver in the first package?** Recommend **no**: arrow selection is read by vanilla and by other mods; later.
8. **New `inventory` module or inside survival?** Recommend **new**: it needs its own config, tests and mixins and
   survival must stay usable alone.

## 9. Decisions taken for now (by Claude, Jona can change them)

Nothing is built yet. These defaults let slice I0 to I3 start without waiting; each is a config value or a one-file
change.

1. Gear locks on (`gear_slots.enabled=true`), items already in locked slots stay.
2. Preset `gentle`: naked 15 slots (hotbar 9 + 6), jackets, trousers, belt and packs add as in 2.2.
3. Load off (`load.enabled=false`); the fourth preset "Realistic" exists for slice I8.
4. Quick draw by swap keys `H`, `J`, flask `N`, gear screen `K`, sort `Y`; remapping rejected.
5. Clothing warmth through the optional Core capability, inside survival's cap of 4.
6. Gear drops on death unless `keepInventory`.
7. No quiver in the first package.
8. New module `inventory` (mod id `jonacraft_inventory`), no dependency on survival, combat or furniture.
9. Stand-in display: dimmed slots, one action-bar line, vanilla one-row menu for gear; replaceable by the interface
   module; six placeholder item icons labelled as placeholders.
10. Existing worlds: no migration; items stay in locked slots; no "drop surplus" mode.
