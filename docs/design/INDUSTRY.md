# Industry — mechanical, electrical and arcane engineering
Status: proposed design, not implemented. See MASTERPLAN, FOUNDATION and BACKLOG. All rates, voltages and thresholds are initial gameplay balancing hypotheses, not real engineering advice.

## Gameplay loop
Explore geological resources -> process raw materials -> construct machines -> distribute power -> automate production -> maintain and upgrade -> research more complex equipment. Industrial technology supports survival, agriculture, exploration and the RPG system without requiring straight-line mandatory quests. No vehicles. Machines use original models and animation, not existing mod assets. Each machine must provide distinct capability rather than cosmetic duplicates. Manual/basic alternatives remain available to prevent deadlocks.

## Progression and recipe graph
| Tier | Energy | Core unlock | Example products |
|---|---|---|---|
| Primitive | hand/heat | workbench, kiln, anvil | clay, charcoal, copper bloom, tools |
| Mechanical | torque + rotation | waterwheel, windmill, shaft, crank, mill | gears, stone powder, planks, pressed plates |
| Steam | heat + simplified pressure | boiler, turbine, heat exchanger, pump | alloys, pipes, improved parts |
| Electrical | tiered electricity | generator, wire, batteries, transformer | motors, circuit boards, refined materials |
| Digital | electricity + controllers | programmable controller, storage bus, assembler | processors, advanced robots, factory modules |
| Arcane | energy + magical catalysts | resonance transducer, advanced reactor | infused alloys and high-tier equipment |

Each tier supplies a small proof-of-progress recipe and several applications. Recipe dependencies form a directed unlock graph; reversible recycling loops are allowed but cannot generate net resources or energy. A validator checks missing inputs, unreachable first recipes, circular unlocks, duplicate IDs and invalid amounts. Essential first components require only readily available baseline materials. Rare materials have at least one alternative obtainable source once the appropriate tier exists.

## Resource taxonomy
Resources represented by namespaced IDs/tags: raw ore, concentrate, ingot, nugget, dust, plate, rod, wire, gear, fastener, polymer, lubricant, ceramic, glass, circuit, catalyst and assembly. Prefer shared material definitions generating only justified forms. Do not generate every material into every possible shape. Proposed initial materials: iron, copper, tin, carbon, steel, bronze, clay ceramic, silicon-like material, insulating resin. Extra materials only with explicit progression roles. Terra exposes ore/host-rock tags without requiring Industry to install. Industry supplies fallback routes for essential resources where Terra is absent, respecting world generation settings.

## Machine definition
```
MachineDefinition {
  id, tier, model, inventorySlots, fluidTanks,
  energyPortDefinitions, allowedRecipeTypes,
  maxWorkPerTick, heatCapacity, maintenanceProfile,
  upgradeSlots, animationStates, multiblockSchema?
}
MachineState {
  schemaVersion, facing, ownerOrAccessMode,
  inputInventory, outputInventory, fluids,
  energyBuffer, temperature, wear,
  progress, lockedRecipeId, enabled, jobId
}
```
Definitions are data-driven immutable descriptors; state is bounded versioned persistent data. Validate ranges, unknown recipes, slot sizes, quantities and resource types. Progress belongs to one transaction. Reserve inputs, work and output capacity; consuming input and inserting output is atomic at completion or uses explicit persisted reservation with recovery. No consumption when output is full except already reserved processing costs. On reload, verify reservations/jobs and do not duplicate or lose items silently. GUI commands are validated on authoritative server. Per-machine access modes and configurable behavior; avoid exposing the host environment.

## Mechanical network

### How power works
The numbers a player needs, in one place (current rules; the paragraph below is the long-term design):
- **Water wheel:** 4 power for one position with flowing water, +2 for each further position, up to four positions: 4 / 6 / 8 / 10. Still water (source blocks) does not count. Two wheels on one line add up.
- **A belt line costs a flat 1 power**, however many belts it has (up to the limit of 64 per line). It is served first; a line without machines runs fast when the supply covers twice that cost. If the supply cannot pay it, no belt runs and the machines share the whole supply. The cost is 1 per started `belt.belts_per_power` belts (default 64, range 1-64; 1 gives the old rule of 1 per belt).
- **Sources on one line add up**, motors included: two creative motors (or a motor and a wheel) feeding the same line give the sum, and two motors facing each other double the power.
- **Machines share what is left equally** (the odd remainder rotates between them). A gearbox only distributes; it adds nothing and takes nothing.
- **Hand mill and saw bench** run on any power above 0 (and can be cranked by hand).
- **Screw press:** 6 or more to run (slow speed), 8 or more for normal speed, 16 and above for fast speed (power / 4 steps per tick, at most 4). Below 6 it reports "Too slow" and cannot be cranked.
- **Reduction gear:** a 2:1 gear in a shaft line keeps the power and changes what a machine sees: behind one reduction the machine's *force* is twice the power (press: 6 / 8 / 16 are checked against force), its work rate stays what the real power gives, capped at 2 steps per tick (1 behind two gears, 2 is the most). The gear the other way round halves the force. See "Reduction gear" at the end.
- **Where to look:** right-click a water wheel (power, flowing positions, next step), a power gauge (power, shares, which need is unmet) or a machine (status with the numbers). The creative motor is a test source with a set power (4 / 8 / 16 / 32).
- Examples: a wheel at 8 with 20 belts and a press: the line costs 1, the press gets 7 and runs at slow speed. A wheel at 10 with 60 belts and a press: the press gets 9, normal speed. A wheel at 4 with 40 belts and a mill: the mill gets 3. A wheel at 4 with 3 belts and a press: the press gets 3 and needs 6: "Too slow: gets 3, needs 6 (line: 4 power, 3 belts using 1 power, 1 machine)". Fix: more flowing positions (4 -> 6 -> 8 -> 10), a second wheel, or fewer machines on the line.
Ports connect through facing and compatibility; shafts transmit abstract rotation and available torque/work. Represent mechanically connected segments as graphs with stable component IDs and cached topology. Gearbox changes speed/torque tradeoff with bounded efficiency; no energy creation. Direction, ratio and max speed are explicit. Detect inconsistent loops and disable only invalid segments with diagnostic reason. Consumers advertise target demand; supply allocation is deterministic and fair. Render animated shafts from shared network speed and phase seed, never a separate physics sim per cog. Unloaded chunk boundaries disconnect/idle rather than force-load. Topology changes enqueue local graph reconciliation; stale generations cannot commit.

## Electrical network
Use integer fixed-point game-energy units per tick; nominal voltage is a gameplay compatibility tier, not a complete electrical physics simulation. Proposed tiers LV 12–48, MV 120–240, industrial 400, HV 10k, transmission 110k game-volts. Exact current/power mappings are tuning values. Ports advertise direction, voltage tier, max transfer and reservation capacity. Transformers convert tiers, consume loss and have max throughput. Connect incompatible tiers only through transformer or protected rejection. Unsafe real-world electrical construction is not part of gameplay instructions.

A component contains generator ports, buffers, wires, converters and consumers. Each simulation step:
1. Reconcile dirty topology using bounded queue; increment component revision on split/merge.
2. Collect producer offers, storage state and consumer demand in immutable per-step snapshot. Compute available transfer and per-edge capacity.
3. Allocate deterministic bounded flow (priority groups + round-robin fairness) respecting throughput/loss. Avoid general expensive max-flow every tick; cached paths, localized allocation or per-component bus abstraction for normal case. If routes unavailable, fall back safely to reduced throughput.
4. Reserve transfer on both endpoints for the same revision; commit debit, delivery and loss atomically. Reject stale/disconnected endpoints.
5. Update temperature, buffers and visualization aggregates; report unmet demand, saturation and loss.
Conservation invariant each tick: energyBefore + production = energyAfter + deliveredWork + explicitLoss (with deterministic integer rounding). Never count energy traversing a transformer twice. Loss is monotonic/nonnegative. No negative buffers or over-capacity storage. Track whole-tick conservation diagnostics in dev tests.

## Multiblocks and lifecycle
A controller owns the multiblock's logical state and recipes; casing blocks do not simulate individually. Pattern definitions specify relative positions, tags/orientation, ports, controller, valid rotations and optional extensions. Validate on placement/neighbor changes using bounded pattern queues, not every tick. Invalid/missing part disables processing and releases network membership safely. During break, drop inventories exactly once, release reservations and persist meaningful state; handle simultaneous controller/part breaks without duplication. Chunk-edge layouts suspend while required parts are unloaded. Use cached block-to-controller membership; invalidate on changes. Never force-load chunks. One rendered moving model for nearby controller where viable; far casing static LOD.

## Heat, wear and maintenance
Temperature evolves through generated heat, cooling and ambient influence (optional season hook); bounded deterministic game model. Wear grows with operating hours, load above rated speed and adverse heat. Wear impacts efficiency, operation rate or maintenance requirement. Suggested baseline thresholds 0.6 worn, 0.85 service recommended, 1.0 shutdown; exact tuning after playtests. Planned service kits, lubrication, replaceable parts and clear UI warnings. Maintenance pauses/resumes processing without deleting materials. Avoid unavoidable catastrophic explosions in first release; default controlled shutdown and optional localized malfunction effects, adjustable world rule. Do not punish players with constant per-machine babysitting: group diagnosis via digital controllers, service interval measured in meaningful gameplay time.

## Machines catalog and vertical slice
| Machine | Tier | Input/output |
|---|---|---|
| hand crusher | primitive | ore -> coarse material |
| waterwheel | mechanical | monitored water flow -> rotation |
| shaft / gearbox | mechanical | rotation -> distribution/ratio |
| powered mill | mechanical | ore -> concentrate |
| press | mechanical | ingot -> plate |
| sawmill | mechanical | logs -> timber |
| washer | mechanical/steam | concentrate + water -> clean material |
| boiler | steam | fuel + water -> game steam |
| turbine | steam | steam -> rotation/electricity |
| furnace / alloy kiln | steam/electric | material + heat -> metal |
| generator | electric | rotational input -> game energy |
| battery | electric | game energy -> stored energy |
| transformer | electric | tier conversion |
| electric motor | electric | game energy -> rotation |
| refinery | electric | raw inputs -> processed materials |
| automated farm controller | digital | seeds/resources -> crop jobs |
| assembler | digital | parts -> assemblies |
| resonance transducer | arcane | energy + catalyst -> magic resource |
| advanced reactor | arcane | defined inputs -> high output under bounded rules |

First vertical slice: manual crank or waterwheel, shaft, powered mill, one ore recipe and original animated model. Verify build, interaction, save/load, item conservation and topology changes before more than one machine family is added. Then electrical prototype with generator/cable/motor/battery and simple tier validation. Large multiblock prototype after graphs and persistence pass.

## Integration contracts
Industry exposes narrow capability queries:
- EnergyPort: revision, tier, offer/demand, capacity, reserve/commit/cancel transfer.
- ItemPort: list summary, simulate insertion/extraction, reserve/commit/cancel.
- FluidPort: same reservation model with typed amounts.
- MachineStatus: read-only progress, enabled, heat, wear, state reason; validated commands through controller.
- WorkOrderProvider: declared recipe, requested quantities, required resources and job states.
Automation accesses capability interfaces, never internals. Ascension may unlock recipes or efficiency modifiers after validation; magic resource transfer has explicit accounting and cannot bypass ordinary capacity rules. Survival guidebook listens to achievements. Atmosphere season affects selected environmental production through bounded events.

## Performance
Graphs update on changes; normal processing work scales with active networks and machine jobs, not each wire segment per tick. Tiered per-network evaluation with demand changes promptly invalidating caches. Idle machines skip repeated checks and wake on input/energy/neighbor events. Use dirty bits, compact arrays/maps, bounded queues and topology revisions. Workers compute pure immutable graph candidates; owning thread applies validated changes. Cap background work and active jobs; no full global scans or quadratic machine pairing. Initial combined Industry+Automation average simulation aspiration ~2ms/tick in representative scene; stress test 250/1000 nodes. Track p95 tick time, active network count, dirty queue age, transfers, conservation errors, cache invalidations and dropped stale work. Adaptive visual LOD independent of authoritative throughput. No performance guarantee yet.

## Acceptance criteria
- Conservation on fixed-seed randomized networks; generators, storage, transformer and consumer transfer without loss duplication.
- Topology split/merge, powered-off state, incompatible ports, simultaneous block break and reload never duplicate or destroy resources silently.
- Recipe graph validator catches missing/unreachable inputs and resource-creation cycles; one complete manual-to-powered progression tested.
- Multiblock formation, orientation, invalidation, cross-chunk suspension and repair are deterministic; no inventory duplication.
- Maintenance decreases efficiency within bounds, services restore state, full output blocks processing safely.
- Optional Automation/Ascension capabilities absent or installed; client cannot set energy, item quantities or job progress directly.
- Stress and soak tests on reference hardware before scaling catalog; no persistent queue backlog or leaked network components. Measure 20 TPS and frame pacing with integrated simulation.

## Open choices
Initial resource recipes, visual style for machinery, exact voltage/energy scales, heat and maintenance severity, renewable output ratios, arcane reactor rules. Defaults: balanced crafting, controlled failures, tiered energy, meaningful service intervals, and no vehicle or horror content.

## Development prototype: hand mill
What exists (module `industry/`, mod id `jonacraft_industry`, 0.1.0-alpha.1): one block `jonacraft_industry:hand_mill` with a block entity, the item `jonacraft_industry:iron_concentrate`, a fixed recipe table (`minecraft:raw_iron` -> 2 iron concentrate in 40 work units; `minecraft:bone` -> 4 bone meal in 20), smelting/blasting of concentrate to iron ingots, a crafting recipe (planks, stick, cobblestone, stone), loot table, pickaxe tag, original model/textures and en_us/de_de names. The machine rules live in Minecraft-free classes (`industry.logic.MillState`, `MillRecipes`) and are covered by `IndustrySelfTest` (`./gradlew :industry:check`): one input is consumed in the same step that inserts its output batch, a full or foreign output pauses work without deleting anything, stored rotation is bounded (60 units, +20 per crank, 1 per working tick, 2 per idle tick), no rotation means no progress, and persisted values are sanitized on load. The same test checks that blockstate, model, texture, lang, loot and recipe files exist and are consistent.

Use in game (the main hand decides): right-click with an empty hand cranks, and the action bar shows input, output, progress, rotation and how to open the screen; sneak + right-click with both hands empty opens the screen; right-click with raw iron or bones quick-inserts the held stack (up to one stack inside); right-click with any other item opens the screen. Sneaking while holding an item never reaches the block, because vanilla uses the item instead. The block item's tooltip names the crank and open actions. Breaking the mill drops its contents and, with a pickaxe, the block. The former "sneak + empty hands takes the output" shortcut is gone: items are taken in the screen.

Screen: `HandMillMenu` (common) has one input slot that accepts only plain millable items, one take-only output slot (whole stack per click, like a furnace result), the player inventory and four synced numbers (progress, work required, rotation, maximum rotation). Shift-click moves mill slots to the inventory and millable stacks to the input; other stacks move between inventory and hotbar. A crank button in the screen does the same as cranking the block, so grinding does not require closing it. `HandMillScreen` and the client entrypoint live in `industry.client`; the 256x256 texture `textures/gui/container/hand_mill.png` is original (stone panel with wooden trim, wooden work bench, progress arrow, rotation gauge with marks at each crank step, crank button). The menu type is a plain `MenuType`; no block position is sent to the client.

Storage stays in `MillState` (id + count). The block entity gives the menu a container view that holds no items: reads build stacks from the state, and writes go through `industry.logic.MillSlots`, which turns "the slot I saw as X should now be Y" into a validated removal and insertion of the difference. The output slot accepts nothing, stacks with custom components are refused, counts are clamped to 64, and anything refused is dropped at the block instead of deleted. `IndustrySelfTest` covers partial inserts and takes, swaps, the take-only output, writes made after the mill processed items, the 16-bit scaling of synced values, and a randomized ledger; it also checks the GUI texture size, the new lang keys in both languages with matching format arguments, and the declared client entrypoint.

Animation: the crank and the upper millstone (the "rotor") turn while rotation is stored and coast to a stop afterwards. The model is split into three files: `models/block/hand_mill.json` (static: plinth, base, bedstone, hopper; used by all four blockstate variants), `models/block/hand_mill_rotor.json` (runner stone and crank, not referenced by any blockstate) and `models/item/hand_mill.json` (all 20 elements, so the item icon stays complete). The rotor model is requested as an extra model through Fabric's `ModelLoadingPlugin` and drawn by `industry.client.HandMillRenderer`, a `BlockEntityRenderer` that unpacks the baked quads once per resource reload and each frame turns them around the vertical axis through the block centre (rest pose follows `FACING`, lighting from the block position, entity-style shading from the turned normals, no per-frame allocations; vanilla's 64-block block-entity render distance applies). The server sends no per-tick packets: the block entity's update tag (the saved `Mill` data plus the derived flag `Working`) is sent with `sendBlockUpdated` only on a crank, when work starts or stops, when the rotation runs out, or on an external data change. From those values the pure class `industry.logic.MillMotion` predicts the drain of the rotation exactly like `MillState` and integrates the angle: 12 degrees per tick while rotation is stored, eased spin-up (35 % of the missing speed per tick), spin-down by 12 % per tick with a minimum brake, angle wrapped to 0..360, interpolated between ticks, never changed by an arriving update. It is integrated lazily from the game time by the renderer, so mills that are not drawn cost nothing, and a mill at rest skips the trigonometry. A mill that cannot work (no input, output full) only swings for the half second its rotation lasts and then stands still. Sound: the grindstone sound on each crank as before, plus a quieter, lower one at most every 30 ticks while work progresses (server-side, reusing the vanilla event; no new audio). `IndustrySelfTest` covers spin-up, steady turning, spin-down, continuity across updates and frames, the pause with a full output, clock jumps, determinism and bounds, and checks that static plus rotor model equal the item model element for element and that the rotor clears the static parts at every angle. Verified on a headless dev server (processing and item conservation unchanged, `Working` visible in `data get block`); the rendering itself has not been seen in a client by its author.

Limits: this is a stand-in for the "manual crank + powered mill" slice, not the mechanical network. There are no shafts, waterwheel, gearbox or network graph, no ports or capabilities for automation beyond the published recipe table (hoppers cannot use the mill: the container view is only handed to the menu), no completion sound, no heat/wear, and recipes are hard-coded rather than data-driven. Items with custom components are refused because only id and count are stored. The slot limit is a fixed 64, which fits the current recipes but not items with a smaller stack size. The module compiles and its self-test passes, but it has never been launched in game by its author; rendering, the screen layout, click behaviour, interaction feel and balance are unverified.

## Development prototype: mechanical power
This section describes what exists after the mechanical-power work and replaces the statements under "Limits" above where they differ (there are shafts, a water wheel, datapack recipes and hopper access now). Blocks: `jonacraft_industry:shaft`, `jonacraft_industry:water_wheel`; items: `copper_concentrate`, `gold_concentrate`, `flour`. Not built yet: gearbox (the saw bench is described in the next section).

Power contract (`industry.logic`, pure Java): `RotationNetwork` knows three kinds of parts. A source offers power units per tick; shafts and other sources pass rotation on along their own axis only; consumers end a line and may restrict the axis they accept. `evaluate` walks outwards from one source over a lookup function, iteratively, each cell once, in a fixed order, holding at most 64 cells (`MAX_NODES`); whatever lies beyond is not reached. The source's supply (clamped to 0..64) is split evenly among the consumers reached, the indivisible remainder rotating with a turn counter; the shares always add up to exactly the supply, or to nothing without a consumer. Several sources on one line are evaluated separately and add up at the consumer. `RotationIntake` is the receiving side: sources grant leases ("n power per tick until game tick t", at most 40 ticks), at most six per receiver, and a lease that is not renewed simply runs out. 4 power units make one rotation unit of a machine (`POWER_PER_ROTATION`).

In the world (`RotationGrid`): a source evaluates its own line about once a second (`INTERVAL` 20 ticks, staggered by position) and grants leases of 30 ticks to the shafts and consumers it reached. One evaluation reads at most 66 block positions on the source's line; positions in unloaded chunks count as empty, so nothing is loaded and a line ends at the edge of the loaded world. There is no global graph and no world scan. Consequence: after a shaft is broken, what lies behind it stops within 1.5 seconds (lease expiry), and a machine then still uses up the rotation it had stored. Nothing of this is saved; after loading, leases are re-granted within a second.

How another machine connects: its block implements `RotationPart` (answers `RotationNetwork.Part.consumer(axis)` or `source(axis)`), its block entity implements `RotationReceiver` (hands out its `RotationIntake`) and calls `intake.draw(gameTime)` once per tick for the rotation units gained. A source calls `RotationGrid.transmit(level, pos, power)` on its interval. That is the whole contract.

Shaft: placed like a log, connects end to end along its axis, collision box 6x6 around the axis. The whole shaft is drawn by the block entity renderer and turns at a speed following the power it carries (`SpinMotion`, eased, client-predicted; the server sends an update only when the power changes).

Water wheel: horizontal axle (placed along the player's view), source on both axle ends. Rule (`WaterWheelRule`): it looks at the eight positions around it in its plane; each one holding flowing, non-source water counts, up to four; power is 4 for one position and +2 for each further one (maximum 10). Still water gives nothing. A motion-blocking block in any of the eight positions, or one of them being unloaded, jams it. Footprint: the block is the hub with a collision box 12 wide along the axle; the drawn wheel is 44 pixels across and reaches 14 pixels into those eight positions, which stay free for water. This paragraph now only describes a hub without a body; see "Water wheel: body, water setup and carrying" below for the current rule.

### Water wheel: body, water setup and carrying
Added after the owner's first client test (small hitbox on a large wheel; wish to be carried along). Where it differs from the paragraph above, this is current.

Footprint: the wheel occupies 3x3 positions in its plane, one deep. The hub (`water_wheel`) is the middle; the eight positions around it hold `jonacraft_industry:water_wheel_part`, an invisible block without item, drops, recipe or block entity whose blockstate (`axis`, `side` 0..2, `up` 0..2) names its place relative to the hub. Each part's shape is the slice of the drawn disc (radius 22 pixels, 12 thick) in its position, made of two boxes (above, below, beside) or a five-step staircase (diagonals), from `WheelGeometry.slice`; outline and collision are the same shape. The top of the wheel is 14 pixels above the hub's block top and can be stood on. The disc is solid: the gaps between the spokes cannot be walked through. Chosen over the alternatives because the game looks up outline, collision, water flow and placement per block position, so only blocks in those positions make all four agree with the drawn wheel; one oversized shape on the hub or an entity as body would not stop water or other blocks from occupying the positions (reasoned from how vanilla multi-position blocks such as doors and beds are built, not tested). Parts are forced solid so water never washes them away, cannot be pushed by pistons, let light through and are not valid spawn or path positions.

Lifecycle: placing a wheel needs the eight positions free: air, anything replaceable (grass, snow layers) or water, which the body displaces. Otherwise placement is refused with the action-bar line "The wheel needs the eight blocks around it free". A placed hub forms its body at once (`WaterWheelBlock.onPlace`), also when set by a command. Removing any part by any means (player, explosion, command) destroys the hub, which drops one wheel item (none in creative mode) and removes the other parts; removing the hub removes all parts. A part whose hub is gone (possible only where the hub's removal met an unloaded chunk) removes itself on its next neighbour update. Pick-block on a part gives the wheel item. Nothing new is saved.

Existing worlds: a hub saved before the body existed has no parts. Every evaluation (once a second) it tries to form its body, which needs the eight positions free and dry. It never displaces water by itself, because for such a hub the water in those positions is what drives it; it keeps the old rule (previous paragraph) and the small hitbox until its positions are dry, or until the owner breaks and re-places it. Foreign blocks are never touched.

Power rule for a wheel with a body (`WaterWheelRule`, `WheelGeometry.ring`): it counts flowing, non-source water in the twelve positions straight out from the body: three below, three above and three on each side (not the four outer corners). Power is unchanged: 4 for one position, +2 for each further one up to four positions (maximum 10). Nothing can jam a wheel with a body. Water cannot flow through the body.

Water setups that work:
- Undershot (the tested one): a one-wide channel straight under the wheel, in the wheel's plane, with its water level in the row two below the hub, that is one block lower than before the body existed. Seen from the side, with the hub at height 0: rows +1, 0, -1 are the wheel; row -2 is flowing water at least under the three columns of the wheel; row -3 is the channel floor. Three flowing positions give power 8.
- Overshot: water arriving above the wheel (row +2) spreads over the top and falls down both sides, through the side positions. Not tested on the server.
- A fall beside the wheel (column two to the side of the hub). Not tested on the server.
A wheel re-placed into an old channel (water in row -1) dams it: dig the channel one deeper.

Carrying (`WheelGeometry.velocity` and `carry`, pure; applied in `WaterWheelPartBlock.entityInside`): everything whose box comes within one pixel of a part of a turning wheel is dragged along the turning direction: players, mobs, items, anything with physics except spectators, flying players and passengers. The target is 70 % of the wheel's own speed at that place (distance from the axle counted up to the rim), at most 0.1 blocks per tick; one tick changes the velocity by at most 0.05 blocks per tick, only in the turning direction, and not at all once the entity already moves that fast that way, so nothing is flung. With ground friction this settles at the target speed: 0.047 to 0.067 blocks per tick (about 0.9 to 1.3 blocks per second) on top of a wheel with power 4 to 10, enough to carry a standing player off the top within about two seconds and easy to walk against. The rising side pushes upwards with less than gravity, so it slows a fall but lifts nothing. A wheel at rest does nothing. `entityInside` is called by the game on both sides for every block position an entity's box reaches into, whatever the block's shape (`Entity.checkInsideBlocks`, checked in the bytecode), so the local player, whose movement the client decides, and all other entities, which the server moves, follow the same rule from the same synced `Power` value. Work is constant per entity and position; no entity search.

Turning direction is fixed (it does not follow the water's direction): the top of the wheel moves towards negative X for an axle along Z and towards negative Z for an axle along X.

Verification: `:industry:check` (1,335,899 checks, of which the geometry, drag and part resource tests are new) and headless server runs on a flat world, all with `axis=z`. A hub set at 4 -55 4 over a channel (source at 1 -57 4, `water[level=1..6]` at x 2..7) had all eight parts and `Power` 8; two shafts and a mill behind it turned 4 raw iron from a hopper into 8 iron concentrate; the channel water was still there afterwards. A second wheel without water had `Power` 0. An item, a pig and an armour stand summoned on top of each at x+0.5: on the turning wheel they were at x 3.80, 3.84, 3.83 after one second and 2.98, 3.17, 3.18 after two (then fell off the negative-X side); on the wheel at rest all three stayed at exactly x 12.5 for eight seconds. Removing a corner part by `setblock` removed hub and parts and left one `water_wheel` item; `setblock ... air destroy` on the hub did the same. A hub set next to a stone in a body position got no parts, left the stone alone and had `Power` 0. A hub with a cobweb in a body position and water through its bottom row (the old setup) had no parts and `Power` 8; with the cobweb gone it still had no parts and `Power` 8 and the water was untouched; with the water removed its parts appeared within three seconds. A dry hub with a cobweb got its parts within three seconds of the cobweb's removal. A piston powered against a part did not extend. After a restart the parts, `Power` 8 and the mill's 8 concentrate were unchanged. No errors logged. Not possible without a player and therefore not run: the refusal when placing the item (it uses the same `bodyFree` test as the cases above), breaking by hand in survival and creative, pick-block, and anything a client shows.

To check in a client: the outline when aiming at different places of the wheel (each of the nine positions shows its own slice, not one outline for the whole wheel); standing and walking on the rim; being carried as a player on top and against the sides, and whether 70 % feels right; breaking the wheel at the rim in survival (one item) and creative (none), where the invisible part shows no crack overlay while it is being broken, only wood particles; placing next to walls and the refusal message; that entities standing in a body position when a wheel is placed are not trapped (not prevented by the code); the overshot and side-fall setups.

Hand mill, completed:
- Recipes are datapack recipes of type `jonacraft_industry:milling`, synchronised to clients by the game like any recipe. A pack maker adds `data/<namespace>/recipe/<name>.json`: `{"type": "jonacraft_industry:milling", "ingredient": {"item": "..."} or {"tag": "..."}, "result": {"id": "...", "count": n}, "work": ticks (default 40), "secondary": {"id": "...", "count": n}, "secondary_chance": 0..1 (default 1)}`. `secondary` is optional. Entries for items of mods that may be absent carry `"fabric:load_conditions": [{"condition": "fabric:registry_contains", "registry": "minecraft:item", "values": ["mod:item"]}]` and are skipped silently. If two recipes claim the same item, the one with the alphabetically first id wins. Results are stored as id and count only (no components). `/reload` takes effect within five seconds. 41 recipes ship: raw iron/copper/gold to 2 concentrate (smelts and blasts to the ingot), wheat to flour (2 flour craft 1 bread), bone and bone block to bone meal, cobblestone to gravel, gravel to sand with 25 % flint, sandstone to sand, sugar cane, blaze rod, glowstone, quartz block, clay, snow block, bricks, amethyst block, prismarine, any wool to string, beetroot and all 19 vanilla dye flowers to dye with a bonus, and one optional entry for `jonacraft_terra:fallen_maple_leaves`. Deliberately left out: ore blocks (would stack with Fortune) and coal dust (no use yet).
- By-product slot (third slot, take-only). The roll is `MillState.roll(seed, index)`, a pure function; the seed comes from the block position, the index counts the rolls made, both are saved. Conservation: each completed operation removes one input item and adds exactly the output batch; by-products come only from rolls; work pauses while the output batch or a possible by-product would not fit.
- Automation without redstone: the block entity is a `WorldlyContainer` whose slots are a view of the conserved `MillState`. Vanilla hoppers use it directly; Fabric's `ItemStorage.SIDED` reaches it through its built-in fallback for container block entities, so pipes of other mods work too. Bottom face: extracts output and by-product. Every other face: inserts millable items into the input. Take-only slots accept an item back only as the return of something just taken (a hopper whose target was full, an aborted transfer).
- Power: shafts on the left and right face (the axis across the front) fill the same rotation store as the crank, with the same bound. Delivered power raises the speed: one work step per tick for each full rotation unit per tick, capped at 4 (`MillState.speedFor`). A water wheel with one flowing position grinds at 1x, with three or four at 2x; two strong wheels on one line reach 4x. The screen's rotation gauge tooltip shows the arriving power and the speed.
- Saved data: schema 2 adds `extraId`, `extraCount`, `seed`, `rolls`. Schema 1 data loads unchanged (the new fields start empty, the seed is derived from the position); tested in the self-test and on a server with a mill placed with schema 1 data.

Intentionally not there: redstone interaction of any kind (no comparator output, no redstone control), heat and wear, gear ratios and rotation direction (all power is unsigned), torque as a separate quantity from speed, and a persistent network graph. The Core capability `mill_recipes` still publishes only the small built-in table; the recipes a world actually uses are the datapack ones.

Verification of this state: `:industry:check` (self-test, 1.3 million checks, including randomized conservation of the network split and of hopper-style insert/extract/return during processing) and a headless dedicated server run: water wheel, three shafts and a mill built with `setblock`; 4 raw iron became 8 concentrate without cranking; removing the middle shaft stopped the mill and replacing it resumed it; a hopper above fed 16 raw copper and a hopper below collected exactly 32 copper concentrate with no item entity left over; contents survived a restart. In that playerless run vanilla water did not spread by itself in the force-loaded chunk, so the flowing water under the wheel was placed as `water[level=1..3]`. Not verified: everything visual (models, textures, animation, screen), which needs a client.

### Gearbox
Added later; it replaces "Not built yet: gearbox" and "along their own axis only" above where they differ.

`jonacraft_industry:gearbox` (crafted from 4 planks in the corners, 4 shafts on the edges and an iron nugget in the middle; mined with an axe) passes rotation to all six sides. It has no orientation, no blockstate properties and no settings: every face connects to a shaft lying on that face's axis, to a source's axle end, to another gearbox, or to a machine that accepts that axis.

Contract (`RotationNetwork`): a fourth part kind, `Part.GEARBOX`, transmits along all three axes; shafts and sources still only along their own. The walk is the same bounded breadth-first walk as before (at most 64 parts, each cell once, fixed order: axes X, Y, Z, negative before positive), so a loop of gearboxes and shafts is simply one network that is walked once and gives no more than a line would. Sharing is the existing rule and not per face: the supply of one source is split evenly among all machines its network reaches, the remainder rotating with the turn counter; shafts and gearboxes show the full supply. Two sources feeding one gearbox are evaluated separately (each passes the other's rotation through and is never fed) and their shares add up at the machines. One evaluation reads at most six positions per part reached.

In the world: the gearbox uses the shaft's block entity class with its own type id `gearbox` (a lease intake and the client-predicted `SpinMotion`; nothing new saved). The block model is the static frame (twelve beams and an iron core); the renderer draws one rotor model, an axle with a toothed gear near each end, three times, along X, Y and Z. All six gears always show and all turn when the gearbox carries power, the vertical axle against the other two; gears on unconnected faces are not hidden. Textures `gearbox_frame`, `gearbox_gear` and `gearbox_core` are generated from formulas by a script kept outside the repository; the axles reuse the shaft textures. Processing machines now write the arriving shaft power as `Power` into their block data for diagnosis (`/data get`); it is not read back.

Verification: `:industry:check` (1,343,786 checks; new: corner, refusals across a face, five-way branch with a fair rotating remainder, gearbox on a source, loop of four gearboxes, a solid 3x3x3 block of gearboxes, an endless field of gearboxes stopping at 64 parts, two sources into one gearbox, 300 random worlds with conservation, shares differing by at most one, and determinism). Headless server, flat world: wheel at 4 -55 4 (`Power` 8), shaft, gearbox at 4 -55 6, shaft and mill straight on: mill `Power` 8. With a shaft along X and a saw bench added on the gearbox's east face: mill `Power` 4 and saw bench `Power` 4, the gearbox and both shafts 8. In 40 seconds the mill turned 4 raw iron into 8 concentrate and the saw bench 4 oak logs into 24 planks and 4 sawdust. Three more gearboxes stacked above (not a closed loop in that build; loops are covered by the self-test only) left both at 4. Removing the first gearbox dropped both to 0 within four seconds. No errors logged. Not verified: model, textures and animation (client).

To check in a client: the look of frame, gears and core; whether the gears' corners visibly pass through each other or the frame while turning (computed clearance is small: 0.05 pixels); the item icon; shafts meeting the gearbox faces without a gap.

## Development prototype: saw bench and the shared processing machine
Added after the section above; where the two differ, this one is current (the saw bench exists now).

Shared base: the hand mill's block entity, menu and screen are now `ProcessingBlockEntity`, `ProcessingMenu` and `client/ProcessingScreen`, parameterised by a `Machine` (name, recipe family, sound). `ProcessingBlock` holds the interaction rule, facing and shaft faces; `HandMillBlock` and `SawBenchBlock` only add their shape. A further one-input machine needs: a `MachineRecipe.Kind`, a `Machine`, a block subclass, a rotor model with an aim function for `RotatingPartRenderer`, the language keys `<category>.jonacraft_industry.<name>.*` and `textures/gui/container/<name>.png`. Both machines share `MillState` (saved schema 2), so everything said about the mill's slots, by-product rolls, hopper faces (top and sides insert, bottom extracts), shaft faces (left and right), power-to-speed rule, persistence and conservation holds for the saw bench unchanged. The block entity ids `hand_mill` and `saw_bench` and the saved `Mill` tag are unchanged, so existing mills load as before.

Saw bench (`jonacraft_industry:saw_bench`, crafted from planks, an iron ingot, logs and a shaft): recipe type `jonacraft_industry:sawing`, same JSON schema as milling. 59 recipes ship: every vanilla log, wood, stripped log and stripped wood (stems and hyphae for the nether woods) gives 6 planks of its kind (crafting gives 4), bamboo blocks give 3 bamboo planks (crafting gives 2), any plank gives 3 sticks (crafting gives 2 per plank), and guarded optional entries do the same for Terra's maple, redwood, larch and alder. Each log has a 50 % chance of one `jonacraft_industry:sawdust` in the by-product slot; four sawdust craft one paper. Sound: `AXE_STRIP`, at most every 30 ticks while cutting. The blade (four thin steel squares turned against each other, on an arbor across the bench) is the rotor; it turns whenever the bench holds rotation, at three times the millstone's speed. The outline is the bench without the blade. The saw bench screen currently uses a copy of the mill's panel artwork.

Milling additions: guarded optional recipes for Terra's `gentian` (blue dye), `edelweiss` (white), `alpine_aster` (purple) and `mountain_heather` (pink), 2 dye each like the vanilla small flowers.

Verification: `:industry:check` (1.32 million checks) and a headless server run with all modules: water wheel, three shafts, saw bench, a hopper above with 16 oak logs and a hopper below. Result: 96 oak planks and 10 sawdust in the lower hopper, bench empty, 16 rolls made, no item entity at the rig; 2 maple logs gave 12 maple planks and 4 oak planks gave 12 sticks through the same hoppers; a mill took gentian from a hopper and refused dirt; an idle bench with input, output, by-product and progress read back identically after a restart; no errors logged.

To check in a client, because no client was run: all models, textures and animations; the blade passing through the table slot at every angle and facing; the screens; sounds. And one gameplay point: on the playerless test server vanilla water did not spread by itself in the force-loaded chunk, so the flowing water under the wheel was placed directly as `water[level=1..3]`. That a wheel is driven by water that flowed there naturally has therefore not been observed and should be tried first.

## Processing machines: stack sizes and by-product rolls
Stack sizes: every slot of a processing machine is limited to the stack size of the item in it (16 for snowballs or ender pearls, 1 for unstackable items), not to a flat 64. The recipe table carries the limits (`MillRecipes.maxStack`, filled from the item registry), so the pure state enforces them: insertion stops at the input item's stack size, and work pauses while the next output batch or a possible by-product batch would exceed the result's stack size, resuming once a hopper or player has made room for a whole batch. A recipe whose single batch is larger than its result's stack size (for example 2 of an unstackable item) can never complete; it is skipped when the table is built, with the log line `Ignoring <family> recipe <id>: a batch of N <item> exceeds its stack size of M`. Data saved before this limit could hold up to 64 of a 16-stack item (the shipped snow block recipe made that possible): on load the slot is clamped and the excess is dropped as items at the block on the next tick (kept in the `Spill` tag if the world is saved first), so nothing is deleted. Covered by the self-test (16-stack and unstackable results, hopper-style extraction and return, loading of over-full data); not re-run on a server.

By-product rolls, decision: the seed stays derived from the block position and the roll counter starts at 0 in a new block entity. Breaking a machine and placing it elsewhere (or at the same spot) therefore starts a sequence again. This is accepted as ordinary randomness and deliberately not "fixed": every roll still has exactly the recipe's chance, one roll still costs one input item and its work, and no item is created or lost by moving, so there is nothing to gain beyond what repeated rolling gives anyway. Carrying seed and counter in the dropped item would add item components and stacking rules for no gameplay value. What the seed is for is reproducibility: the same machine at the same position with the same history always yields the same by-products, which keeps tests and bug reports deterministic.

## Machine sounds
Style: soft and stylised like vanilla block sounds, explicitly not realistic recordings. All files are synthesized (noise, filters, envelopes; see `industry/SOUND_SOURCES.md`), mono OGG Vorbis 44.1 kHz. Events `jonacraft_industry:block.saw_bench.saw` (4 stroke variants, two ending in a small woody knock) and `jonacraft_industry:block.hand_mill.grind` (3 grinding variants with soft fades so repeats feel like a loop), with subtitles in en_us/de_de. Both play in the BLOCKS category at the existing rate limit (one sound per 30 ticks while work progresses), volume 0.55 (saw) / 0.5 (mill), pitch 0.92-1.08 random. The saw crank plays a saw stroke; the mill crank keeps the vanilla grindstone sound (a stone wheel turned by hand fits).

Loudness (ffmpeg `ebur128`, integrated LUFS / sample peak dBFS), vanilla measured read-only for reference:

| Sound | LUFS | Peak |
|---|---|---|
| vanilla dig/wood1, wood2 | -26.3, -28.2 | -1.9, -5.1 |
| vanilla step/wood1 | -27.5 | -6.5 |
| vanilla item/axe/strip1, strip2 | -27.7, -26.5 | -1.7, -4.5 |
| vanilla block/grindstone 1, 2 | -20.0, -21.9 | -7.0, -9.1 |
| vanilla dig/stone1 | -28.5 | -4.1 |
| ours saw 1-4 (before trim, peak-normalized to -10 dBFS) | -21.7 to -21.9 | -10 |
| ours saw 1-4 (shipped) | -24.2 to -24.4 | -11.9 to -12.6 |
| ours grind 1-3 (before trim) | -25.0 to -27.7 | -10 |
| ours grind 1-3 (shipped) | -25.3 to -25.8 | -8.1 to -10.4 |
| ours press 1-3 (shipped, trimmed -7.1 to -8.1 dB) | -24.6 to -25.1 | -9.2 to -10.2 |

## Flour and dough
One wheat mills into one flour. Flour is now a real baking ingredient; every vanilla recipe stays available.

| Product | Vanilla | With flour |
|---|---|---|
| Bread | 3 wheat → 1 bread (3 wheat per bread) | 2 flour → 1 bread (2 wheat per bread), or 4 flour + water bucket → 3 dough (bucket returned), each dough baked (furnace 200 t, smoker 100 t, campfire 600 t) → 1 bread: **1.33 wheat per bread** |
| Cake | 3 milk, 2 sugar, 1 egg, 3 wheat | 3 milk, 2 sugar, 1 egg, 2 flour (pattern `MMM / SES / _F_`) |
| Cookies | 2 wheat + 1 cocoa → 8 | 2 flour + 1 cocoa → **12** |
| Pumpkin pie | pumpkin, sugar, egg → 1 | pumpkin, sugar, egg, flour → **2** |

Water: the water bucket is used because its crafting remainder is the empty bucket (verified in 1.21.1 `Items`: `craftRemainder(BUCKET)`); a water bottle cannot be matched by a plain 1.21.1 ingredient (it is a potion with a component) and would not return the bottle. Dough is not edible raw. Not done: an extra `flatbread` food.

## Work debris
Particles: while the synced `Working` flag is set the client block entity ticker (no server packets) spawns about one particle every 3 ticks at the saw blade (sawdust item particles, every third one a chip of the log being cut, tossed up and falling over the table edge) and about one every 4 ticks at the millstone gap (a small puff of the item being ground, flour when empty). `Level.addParticle` applies the vanilla particle setting; particle options are cached (rebuilt only when the input item changes), so nothing is allocated per frame.

Sawdust piles: block `jonacraft_industry:sawdust_pile` (snow-layer shapes and support rule, layers 1-8, never melts, replaceable, not solid so flowing water washes it away, burns (60/100), pistons destroy it, shovel tag, no item). A working saw bench adds one layer per `debris.logs_per_layer` sawn logs (default 4) to one of its eight horizontal neighbours at the same height, round-robin, only where the spot is air and can carry the pile, or holds a pile below `debris.max_layers` (default 3, clamped 1-4: never higher than half a block, so the bench is never buried). Anything else (hoppers, shafts, any block, liquids, unsupported air, unloaded chunks) is skipped and never replaced; nothing spreads beyond the ring. Breaking a pile drops 1 sawdust per layer (any tool, shovel is fastest); the by-product slot is unchanged. Counter and cursor are saved in the block entity (`Dust` tag, sanitized; older data starts at zero). Cost: at most eight block reads and one write per placed layer. The mill only makes particles.

Config `config/jonacraft_industry.properties` (written with defaults if missing; nonsense values fall back to defaults or are clamped, never crash): `debris.accumulation=true`, `debris.max_layers=3`, `debris.logs_per_layer=4`. Changes apply on the next start.

Server evidence (flat world, saw bench at 5 -60 5 fed 64 oak logs by `data merge`, rotation refilled every second, hopper placed east, stone north-west, floor removed south, config `logs_per_layer=1`, `max_layers=3`): after 30 sawn logs the five valid neighbours each reported `[Server] pile N/NE/SE/SW/W layers=3` and growth stopped there (15 layers for 30 logs at one layer per log: the cap was reached and the other 15 logs added nothing); `E is still a hopper`, `NW is still stone`, `S (unsupported) is still air`; breaking the west pile dropped `{count: 3, id: "jonacraft_industry:sawdust"}`; a water source next to the north pile gave `N pile washed away by water` and sawdust item drops. With `debris.accumulation=false` 15 logs were sawn and no pile appeared. Particles and sounds need a client check.

## Press cake uses
The owner asked what press cake is good for (it was animal food for cows, sheep, goats and pigs, and compost at 65 %). Now:
- **Animal food:** the vanilla item tags `cow_food`, `sheep_food`, `goat_food`, `pig_food` and, new, `chicken_food` list it (data files in this module, `"replace": false`). Chickens take it like seeds.
- **Deer:** `DeerEntity.isDeerFood` now tests the item tag `jonacraft_wildlife:deer_food`; wildlife ships it with apple and sweet berries (`replace: false`, so today's food is unchanged), and this module adds press cake and animal feed with `"required": false`. Tags of several mods merge, so neither module needs the other.
- **Fuel:** 150 ticks (7.5 s) in a furnace, Fabric's `FuelRegistry`; a stick is 100. Constant `PressCakeUses.CAKE_FUEL_TICKS`.
- **Compost:** 65 % as before.
- **Animal feed** (`jonacraft_industry:animal_feed`, "Tierfutter"): shapeless recipe, one press cake and one flour give **2**, only while the press feature is on. It is in all five farm animal tags (cow, sheep, goat, pig, chicken), so one item feeds the whole farm; it is neither fuel nor compost. Item texture: original, script-made 16x16 burlap feed sack (`industry/tools/paint_animal_feed.py`): grey-tan burlap with a folded cuff, golden pellets heaped over it, a cream label with two printed lines and a stitched seam, so it differs in hue and shape from the dark round press cake. Redrawn in the art pass of 2026-12-20 and judged on an enlarged offline render only; acceptable, not yet seen in an inventory.
- **Not edible for players:** neither item has a food component.
- **Tooltip** on press cake (two lines: animals, compost, 7.5 s of fuel; not edible, with flour makes feed) and on animal feed, English and German (`TooltipItem`).
- **Self-test:** tags (never replace), deer entry optional, fuel 150 against the stick's 100, compost, recipe (type, ingredients, result 2, feature condition), texts in both languages including the words in the tooltip.
- **Server evidence:** `/jonacraft_industry isfood` (operator helper that asks `Animal.isFood`): press cake and animal feed are food for chicken, cow, sheep, goat and pig and not for a wolf; stone is food for none; wheat seeds only for the chicken. Furnaces with raw iron: press cake gave `BurnTime` 146 at first sight (tick 5) and was last seen lit at tick 148 (3 left); a stick 96 and 97 (4 left): 150 and 100 ticks.
- **Not shown:** the tooltip and the sack in a client, the crafting recipe in the recipe book (the data file is checked, not crafted), a real player feeding a chicken.

## Screw press, power gauge and machine status

### What was built
- **Screw press** (`jonacraft_industry:screw_press`, wood, axe, drops itself). It is driven by a shaft on its left or right side, like the saw bench. It cannot be cranked by hand: the crank button, tooltip and right-click crank are refused.
  - Seeds go in the input slot and glass bottles in a fourth slot, the vessel slot. One completed batch uses the recipe's seeds and **one bottle**. It gives one **seed oil** (a bottle item that returns its glass bottle when crafted, stacks to 16) plus **press cake**.
  - Hoppers: the top and sides insert seeds and bottles into the right slot. The bottom extracts oil and cake. Bottles are never extracted, because they are used up.
  - Animated rotor: the screw, pressing plate and gear turn about the vertical axis at half the shaft angle.
  - While pressing, the client drips honey-coloured particles at the spout.
  - Sound `block.screw_press.press`: 3 synthesized creak variants (see `industry/SOUND_SOURCES.md` and the loudness table above). Volume 0.5, the same 30-tick rate limit as the other machines.
- **Seed oil has two uses:**
  - Seed oil over a stick gives 4 torches, like coal. The bottle comes back.
  - Press cake, the by-product, has several uses (see "Press cake uses" below): animal food (cows, sheep, goats, pigs and chickens, through the vanilla `*_food` item tags), compost (65 %), a weak furnace fuel and, with flour, animal feed.
- **Power gauge** (`jonacraft_industry:power_gauge`, wood, axe, drops itself). It sits in a shaft line and passes rotation on like a shaft. The axle runs across its facing.
  - The dial shows 0..32 power over -60°..+60°. The scale is an arc of single pixels, not tick marks; its low part up to 8 is red (a press runs from 6, at normal speed from 8).
  - The needle eases toward the synced value on the client and never jumps.
  - Right-click with an empty hand shows the exact numbers in the action bar: power, rotation per tick, rpm, sources, machines and the share per machine.
  - It only reads the lease the line already grants it: power plus the consumer count that `RotationNetwork.evaluate` produces anyway. It never scans the line itself, and it sends a block update only when the numbers change.
- **Uniform machine status** (`MachineStatus`), the same for the hand mill, saw bench and press. In order: `NO_INPUT`, `NO_RECIPE`, `MORE_INPUT`, `NO_VESSEL`, `OUTPUT_FULL`, `RUNNING`, `TOO_SLOW`, `NO_ROTATION`, plus `DISABLED`.
  - The existing screen shows it right-aligned in the title row: green when running, red otherwise.
  - `TOO_SLOW` showed "Too slow (power/needed)" at the time; it now names the numbers (see "Power clarity").
  - It is also part of the right-click status line, and it is saved as the diagnostic `Status` tag.
- **Config switches** in `config/jonacraft_industry.properties`: `press.enabled=true` and `gauge.enabled=true`.
  - Switched off, the crafting recipes and the five pressing recipes are not loaded (Fabric load condition `jonacraft_industry:feature_enabled`), and the creative tab hides the block.
  - Blocks already placed stay: a disabled press keeps its items, does nothing, shows "Switched off" and is **no consumer** in the rotation grid, so it takes no share of a line's power. A disabled gauge still passes rotation and only refuses to read.
  - Only machines whose recipe family has a vessel slot (the press) accept vessels; a datapack recipe with a vessel for the mill or saw bench is ignored with a log line instead of opening an invisible slot.
  - The blocks stay registered, so worlds never lose blocks when a switch changes.
- **Recipes:**
  - Press: `LHL / I I / PPP` (log, shaft, iron ingot, planks).
  - Gauge: `PGP / HCH / PPP` (planks, glass pane, shaft, copper ingot).
- **Lang:** en_us and de_de. The self-test (`IndustrySelfTest`) covers the press recipes and recipe files (path checks normalise `\` to `/`), bottle conservation (randomised), thresholds and status, status texts, the gauge mapping, needle and reading (with a real network evaluation), and the feature switches.

### Numbers and why
| Value | Number | Why |
|---|---|---|
| Press minimum power | 6 per tick (changed from 8 after the owner's test, see "Power clarity") | One water wheel gives 4, 6, 8 or 10 for 1-4 flowing positions. So a press needs a wheel with at least two flowing positions to itself, three for normal speed. Two machines on one wheel split it, and the press stops below 6. Line layout matters without torque or gear ratios, which this network does not have. |
| Press speed | 1x at 6-7 power, 2x at 8-11, 3x at 12-15, 4x at 16+ | The same speed rule as the mill: power / 4, between 1 and 4. |
| Work per batch | 120 | 60 ticks (3 s) per bottle at normal speed (8 power), 120 ticks at the minimum (6). That is slower than the mill per item, but one bottle replaces several seeds. |
| Seeds per bottle | wheat 4, beetroot 4, melon 3, pumpkin 2; sunflower 1 (gives 2 cake) | Seeds are cheap and plentiful. Sunflowers are the dedicated oil crop. |
| Seed oil stack | 16 | Like honey bottles. |
| Torches per oil | 4 | Equal to coal. Oil costs a bottle cycle, a press and power, so it is a convenience, not a bargain. |
| Press cake compost chance | 65 % | Between seeds (30 %) and bread (85 %). |
| Gauge full scale | 32 | Three wheels at full flow fit; the press mark sits a quarter up. |
| rpm on the gauge | round(degrees per tick × 20 × 60 / 360) | 8 power gives 30 rpm. It is the shafts' drawn speed, not a physical quantity. |

### Server evidence (2026-12-19, headless candidate server, flat world, disposable `candidate/run`, deleted afterwards)
Line along Z at y = -58:
- water wheel at 0/0
- shafts at z 1, 2
- gauge at z 3 (facing east)
- shaft at z 4
- press at z 5 (facing east)

One water source at -3 -60 0 makes the three ring positions under the wheel flow, so the wheel gives 8. The press was filled with 64 wheat seeds and 16 bottles via `item replace`.

1. Running: after 15 s the press held `inputCount: 44, vesselCount: 11, outputCount: 5` seed oil, and `extraCount: 5` press cake: exactly 5 batches of 4 seeds + 1 bottle at 3 s each, status `running`, power 8. The gauge read `Power: 8, Sources: 1, Machines: 1`, matching the wheel's `Power: 8`.
2. Too slow: a second press placed on the wheel's other side gave both presses `Power: 4` and `Status: "too_slow"`. The gauge read `Power: 8, Machines: 2`. After the second press was removed, the first was back to `running`.
3. Output full: with the output at 16 seed oil (the stack size), the status was `output_full`, Working 0, still Driven, power 8.
4. Restart: after `stop` and a new start, the press and gauge reported the same numbers: input 40, vessels 10, oil 16, cake 6, progress 80, `output_full`, gauge 8/1/1.
5. After the restart: a hopper under the press pulled 15 oil out, and the press ran again on its own (`running`).
6. No rotation: cutting the shaft between gauge and press gave `no_rotation` and power 0 once the lease ran out. The gauge, still connected to the wheel, read `Machines: 0, Power: 8`.
7. With the shaft restored, the press resumed. Totals at the end: 44 seeds used, 11 bottles used, 11 cake. Nothing was lost or duplicated by the machine.

Side observation: `/item replace` on the output slot is applied relative to what the slot last handed out (the existing container design for hoppers). Without a prior read it adds instead of replacing, and refused items drop at the block. This was test scaffolding only; hoppers and players read first.

Second run (QA fixes, port 25613):
- Hoppers: a hopper on top with 20 wheat seeds and one on the east side with 5 bottles emptied completely into the press in 12 s (3 batches done, 8 seeds and 2 bottles waiting: 20 seeds and 5 bottles accounted for).
- `press.enabled=false` on restart: the server loaded 1499 recipes instead of 1506 (5 pressing recipes, the press and the torch recipe gone). The press showed `disabled` with its items intact (4 seeds, 1 bottle, 4 oil, 4 cake = the 20 seeds and 5 bottles of the first run). The gauge read `Machines: 0`. A hand mill put on the wheel's other side got the whole 8 power (`Machines: 1`) instead of half. A hopper with 8 seeds beside the disabled press kept all 8.

### Not shown
- Nothing was looked at in a client:
  - the rendering of the press and gauge models
  - the rotor animation
  - the needle direction and easing
  - the drip particles
  - the status text in the screen (layout, truncation, colours)
  - the vessel slot GUI texture
  - the sounds in game
- Textures and models are original and script-made (`industry/tools/paint_machine_art.py`, `industry/tools/build_machine_models.py`). This is the second art pass:
  - the press has its own frame and tub textures, an octagonal plate and a toothed gear without overlapping faces, and darker oil
  - the gauge has a brass-rimmed 1:1 dial plate
  - the items seed oil and press cake and the vessel-slot outline in the screen were redrawn
  - judged only on enlarged offline renders, not in a client
- Third pass, press only (same scripts, ids, blockstates and Java unchanged):
  - The screw is a 3 x 3 px iron spindle with a three-start thread: 30 bars of 3.5 px stand 0.6 px off its four faces, tilted 22.5° (the most a block model allows) and stepped 1.25 px per face, so each thread climbs once round per 5 px. The flat, darker spindle texture lets the bright bar crests carry the helix.
  - The follower plate is an oak octagon with a riveted iron hoop and an iron socket (`screw_press_plate`). The gear at the top is an oak wheel with an iron collar and 8 cogs (`screw_press_gear`), sitting under the crossbeam where the side shafts' drive enters. The old rotating nut is gone.
  - Limits: block-model elements cannot follow a true helix, so the thread is a stair of straight tilted bars; up close the steps show. No pinion is drawn meshing with the gear, because the rotor renderer turns one part about one axis only.
  - Judged only on enlarged offline renders; whether the thread seems to travel when the rotor spins is not shown.

## Item transport: wooden chute and conveyor belt

First step of physical item transport. No redstone of any kind, no filters or sorters yet. Switches: `chute.enabled` and `belt.enabled` in `config/jonacraft_industry.properties` (default true); off removes the recipes (feature load condition), the creative tab entries and all behaviour, items already inside stay where they are.

### Rules and numbers

- **Wooden chute** (`jonacraft_industry:chute`; 4 planks and a wooden slab make 2; axe). Pure gravity, no power. Every 16 ticks (0.8 s; a vanilla hopper moves one item every 8 ticks) it moves one item. It holds at most one item. It pulls from the inventory above (through that block's bottom face, so a machine gives only its output and by-product) or catches item entities lying in its basin, and passes the item to the block below, or, when placed against the side of a block, to the block one down and one towards that side. The target takes it through its top face: another chute, a machine's input, a belt (lands in the middle of the segment) or any vanilla container. Never up, never sideways on the same level, no filter. Idle chutes sleep 40 ticks (woken sooner by a neighbour change); a refused item is retried every 20 ticks.
- **Conveyor belt** (`jonacraft_industry:belt`; 3 leather, 2 planks and a shaft make 3; axe). Items travel away from the player who placed it and are handed to the block in front: the next belt (from behind: starts at the back edge; from the side: starts in the middle, which makes corners), a chute, a machine (side input) or a container. A refused front item stops there and the items behind close up; nothing is ever dropped. Up to 4 items per segment, one quarter of a block apart. Belts accept items from chutes, hoppers and droppers through the top, the back and the sides, never from the front or from below.
- **Power.** A belt is a small consumer in the rotation network that also passes rotation on along both horizontal axes, so one shaft or gearbox touching any belt drives the whole connected line (not upwards or downwards). The belt line runs as one: every belt gets the same power from a source, 1 unit (2 on a line without machines when the supply covers 2 for every belt), and the machines share the rest equally. When the supply is less than one unit per belt, the whole belt line stands still with the status "Too slow: the line needs N power, gets M" and the machines get the whole supply; no belt runs while another waits, and nothing flips from one evaluation to the next. Speed: power 0 stops, power 1 = 2.5 s per block, power 2 or more = 1.25 s per block. Several sources on one belt line are evaluated one by one: each must be able to feed every belt by itself, their shares then add up.
- **Limits.** One evaluation follows at most 64 parts other than belts (`MAX_NODES`) and, on a budget of its own, 64 belts (`MAX_BELTS`). More belts could never run from one source anyway: each takes at least one unit and a source offers at most 64. When either budget runs out, the whole belt line it reached stands still with the status "Line too long (more than 64 belts)"; a belt beyond the limit that the walk never reached shows the same when its status is read (it looks along the connected belts, at most 64 positions, for one that was told so). Machines on such a line keep their share.
- **Gauge.** The power gauge counts belts separately: "N machine(s) at about X each, B belt(s) at Y each", where X = (power - Y x belts) / machines. Doc case: power 8, one mill, three belts: mill 5, belts 1 each.
- **Status** (empty hand on the belt): items carried and disabled / no input / no rotation / too slow / line too long / output full / running, using the shared machine status.
- **Conservation.** An item is always in exactly one real inventory: a container, a chute's one slot, a belt's intake slot or its track (saved per item with its position), or a machine. Every move is one item and is simulated on the target before the source gives it up. Breaking a chute or belt drops everything on it; a damaged save entry that cannot go back on the track is dropped at the block instead of vanished (and kept in the save until then). Sync to clients only when the track changes (items added, removed, blocked or speed changed); clients move items by the same rules in between.
- **Performance.** A chute or belt looks only at its one source and its one target. Empty belts and idle chutes do no work per tick beyond a time check.

### Server evidence (headless, flat world, port 25614)

Line: chest with wheat -> chute -> hand mill on a water wheel (gearboxes and a vertical shaft carry the rotation down) -> chute under the mill -> 3 belts -> chest. Gauge (at the time of this run it still counted belts as machines): 1 source, power 8, machines 4 (mill and three belts); belts got 1 each, the mill 5.

| Moment | Wheat left | Flour, by place | Total |
|---|---|---|---|
| 14 s after 16 wheat in | 3 (mill input) | mill 1, lower chute 1, belts 3 + 2, end chest 6 | 3 + 13 = 16 |
| Right after stop and restart | 0 | belts 2 + 2 + 2, end chest 10 | 16 |
| 25 s after restart | 0 | end chest 16 | 16 |
| End chest filled with stone, 8 more wheat, 25 s | 0 | belt 2 and 3: 4 each, both "output full", 0 item entities | 8 |
| Middle belt broken (`setblock ... destroy`) | 0 | 4 flour + the belt as item entities, last belt still 4 | 8 |
| Chest emptied, belt replaced, 15 s | 0 | the last belt's 4 arrived in the end chest | 8 |

Side chute: a chute placed facing east above stone, fed by a hopper (3 sticks) and a dropped stack of 5 wheat, put exactly 3 sticks and 5 wheat into the chest one down and one east within 15 s; no item entities left. Logs of the three runs: zero ERROR or Exception lines.

### Not shown

- Nothing on a client: the item ride rendering, the chute and belt models and textures (second pass, original, judged only on offline renders), corner looks and the status message are unverified in a game window.
- No slopes; belts are flat only. Items standing on a belt are not pushed (entity pushing not built). (Both since added: see the next section.)
- No sounds for chute or belt. (Since added: see the next section.)
- The status of a belt beyond the 64-belt limit ("line too long" found by looking along the line) is only built when a player reads it, so it was not seen on the headless server; the belts that the walk reached showed it in their block data.

### Second server run (QA fixes, port 25615, one boot)

- **Chunks unloaded and loaded again while running** (line 1 at x = 200, away from the spawn chunks; the same layout as above with 32 wheat). Before `forceload remove`: chest 19 + upper chute 1 + mill 3 wheat, flour mill 1 + lower chute 1 + belts 1/2/2 + end chest 2: 23 + 9 = 32. Twelve seconds later the mill and the end chest reported "unloaded". Right after `forceload add`: 17 + 1 + 4 wheat, flour 1 + 1 + 1/2/3 + 2: 22 + 10 = 32. 30 s later: end chest 32 flour, everything else empty. The gauge read 1 source, power 8, 1 machine, 3 belts.
- **Belt into a machine:** a hopper with 6 wheat over the first of 2 belts leading east into a hand mill's side; the mill is driven through the belts (power 6 = 8 minus 1 per belt) and held 6 flour. **Diagonal chute into a machine:** a chest with 5 wheat over a chute facing east put all 5 into an unpowered mill one down and one east.
- **Too slow:** 12 belts on one wheel (power 8): every belt speed 0, status "too_slow", items held. With the 4 far belts removed (8 left) the line ran at power 1 each.
- **Line too long:** 65 belts on one wheel: the belts reached show "line_too_long", speed 0; the 65th stands still too.
- Zero ERROR or Exception lines.

## Item transport, second step: slopes, sounds, carrying, output hint

### Belt slopes

- A sloped belt climbs or descends one block over its one block of length (block state `slope=flat|up|down`, the same block and item). `up` climbs towards the front, `down` descends towards it.
- **Placement (rails-like auto-shaping, the scheme picked), only where a line really ends** (pure logic in `logic/BeltShape`): place belts as usual, all facing the same way. A belt becomes a climbing slope when a same-direction belt (flat or climbing) lies one up and ahead, nothing lies directly above it, and nothing in front of it on its own level would take its items. It becomes a descending slope when a same-direction belt (flat or descending) lies one up and behind, nothing directly above it would take that belt's items, and no same-direction belt lies behind it on its own level. When a belt is placed, the flat same-direction belts one down behind and ahead get the slope this rule now gives them, and a neighbouring slope that lost its reason goes back to flat (a belt placed in front of a climbing slope on its level, or behind a descending one). When a belt is removed, a slope whose high end it was goes back to flat. Only block states change, items stay. **Sneaking places a flat belt and changes nothing around it.** Two lines stacked one block apart never shape each other, in any building order (self-tested for all eight orders and three offsets). A ramp is built by laying the bottom belt, then each next one a block up and ahead, or the top run first and then the belts below and behind it.
- **Item path, the same geometry as rotation:** a climbing belt hands its front item to the block one up in front, any other belt to the block in front. A belt there takes it only when rotation joins the two (so a slope straight into an opposite slope, or a flat belt into the high end of a descending slope on its level, hands nothing on and reports output full). When the front cell is empty, a joining belt just below it (a descending slope) takes it. Items always enter at the back of the next segment, with the same one-item simulate-then-commit move; nothing else changed in the conservation rules.
- **Rotation:** a slope joins the belt or part at its low end (same level, behind its climb) and its high end (one up, ahead); slopes climbing the same way chain diagonally. Sideways and non-belt parts join a slope only along its climb axis on its own level. Belt power rule, budgets (64 belts) and statuses (too slow, line too long) are unchanged and count slopes as belts.
- **Collision:** four steps of 4 px rising towards the high side, following the ramp, so mobs and players walk up with the normal step height.

### Sounds

All synthesized by the committed generator `industry/tools/synth_transport.py` (stdlib Python plus ffmpeg for encoding and measuring); files, method, measurements and play rules in `industry/SOUND_SOURCES.md`. Category: BLOCKS.

- Belt: a seamless 2.0 s rumble loop with roller ticks, -30.0 LUFS integrated (5 LU under the press), played client side only, from every fourth belt of a line (by x + z), all starting together, at most 4 voices per client, within 12 blocks of the camera (a client hook), volume 0.45, attenuation 10; pitch 1.0 restarted every 40 ticks at slow speed, pitch 1.25 restarted every 32 ticks at fast speed (no gap). A standing line is silent.
- Chute: a short wooden slide and knock (3 variants, RMS -27 dBFS), once where an item leaves a run of chutes, not at every chute it falls through; volume 0.35, attenuation 12.
- Gauge: a small ratchet click (3 variants, RMS -29 dBFS) when read by hand; volume 0.5, attenuation 8.

### Carrying and the output hint

- A running belt carries mobs and players standing on it in its direction at the items' speed (0.02 or 0.04 blocks per tick; walking is about 0.22). It adds a small push each tick, capped so the ground drag settles at exactly that speed and someone walking along gets no boost; walking off in any direction always works. Never touched: item entities (a belt picks nothing up), anyone sneaking, flying or riding. Switch: `belt_carry.enabled` (default true), decided by the server: each belt sends it to clients with its data, so a player's own client (which moves the player) follows the server's setting.
- A machine whose output is full and that has no chute below adds to its status: "Output full - a chute below carries it off onto a belt or into a chest".

### Server evidence (headless, flat world, port 25616, disposable `candidate/run` deleted after each run)

Slope line: chest -> chute -> hand mill on a water wheel -> chute -> flat belt at y -60, two climbing slopes (1/-60, 2/-59), a flat belt on top (3/-58), a descending slope (4/-59), a flat belt (5/-59) -> chest at 6/-59. All placed with explicit `slope=` states. Gauge: 1 source, power 8, 1 machine, 6 belts; every belt power 1, the mill 2.

| Moment | Wheat left | Flour, by place | Total |
|---|---|---|---|
| 14 s after 16 wheat in, then stop | 10 (mill) | lower chute 1, flat 1, upper slope 2, top flat 1, descending slope 1 | 10 + 6 = 16 |
| Right after restart | 8 (mill) | chute 1, lower slope 1, upper slope 2, top flat 1, descending slope 2, end chest 1 | 8 + 8 = 16 |
| 30 s after restart | 0 | last belt 1, end chest 15 | 16 |
| End chest filled with stone, 8 more wheat, 30 s | 0 | descending slope 4 + last belt 4, both "output full", 0 item entities | 8 |
| Upper climbing slope broken (`setblock ... destroy`) | 0 | the slope itself as an item (it was empty: the items had queued below the full chest); gauge then 2 belts | 8 |
| Chest emptied, slope replaced, 20 s | 0 | end chest 8 | 8 |

Rerun after the QA fixes (same line, port 25616, two boots): 14 s after 16 wheat in: mill 10 wheat, chute 1, belts 1/2/1/1 = 16. After the restart: mill 8 wheat + 1 flour, belts 2/1/1/2, end chest 1 = 16. The upper climbing slope was then broken while it carried 1 flour: that flour and the belt dropped as item entities, the lower slope **went back to flat by itself and kept its 2 flour** (status output full: nothing joins it in front any more), the gauge dropped to 2 belts; total 8 wheat + chute 1 + belts 2/1/2 + chest 1 + 1 dropped = 16. The dropped flour was killed, both slopes were set again with `setblock`, and 30 s later the end chest held exactly 15. Full end chest plus 8 more wheat: descending slope 4 + last belt 4, both output full. Zero ERROR or Exception lines. `setblock` does not call the placement code, so the shaping on placement (including both stacked-line orders) is shown only by the self-test, which runs the same `BeltShape` logic against a map of cells; the server showed the flattening on removal (`onRemove`).

Carrying and hint (second run): on a running line of 6 flat belts (speed 20) an armor stand moved from x 1.85 to 3.85 in 5 s (exactly 0.02 blocks per tick), rode to the end and dropped off; a villager walked off the belt sideways on its own; a stick item entity on the belt stayed at x 4.5 the whole time. A hand mill with 64 flour output and nothing below showed `output_full` with the hint (then also written as a test-only `OutputHint` tag, since removed); 10 s after a chute and chest were put under it: mill 51 + chute 1 + chest 12 = 64 flour, no hint. The chute's drop-sound path ran there (server side). Zero ERROR or Exception lines in all three logs.

### Not shown

- Nothing in a client window:
  - the sloped belt model (tilted elements; the tilt direction per facing was reasoned, not seen)
  - items riding up and down a slope in the renderer (lift and 45 degree tilt)
  - the collision steps on a ramp
  - the auto-shaping on placement and sneaking for flat: it needs a player placing blocks, so on the server it was not exercised (explicit states via `setblock`); the decisions are self-tested, including two lines stacked one block apart in all building orders
  - carrying of a real player, including sneaking to stand still and walking off
  - all three sounds: none has been heard in game, levels are by measurement only; the gauge click needs a player
- The sloped model was rebuilt in the second art pass. It uses the belt textures with square texels (45 degrees, no rescaling), a leather band with cleats every 4 px, and iron-capped rails on legs. Its top meets a flat belt behind it (height 6) and one up ahead exactly, and chained slopes meet each other. This was checked only by geometry and offline renders, not in a client.

## Power clarity (owner test, 2026-12-20)
The owner's press showed "Too slow (1/8)" and he could not tell why. The cause was the rules, not a bug, but nothing said so. What changed:
- **Press threshold:** it runs from 6 (slow speed, one work step per tick: 120 ticks per bottle), from 8 at normal speed, from 16 at the fast speed. Below 6: "Too slow". Still impossible to crank. Constants `MachinePower.SCREW_PRESS_MIN` (6) and `SCREW_PRESS_NORMAL` (8). The dial texture was not repainted: its red zone still ends at 8 (it has 4-unit texels); the gauge tooltip says so.
- **The water wheel explains itself:** right-click any part with an empty hand. The action bar gives its power, how many of its positions have flowing water (n of 4 counted) and one next step (`WheelHint`): jammed (hub without body, something solid in the way); "Still water does not count: let it flow" when source blocks stand in the ring and fewer than four positions flow; "Add flowing water under or beside the wheel for more power"; "All four count: one wheel gives no more than this". The counts come from the wheel's own once-a-second evaluation (stored as `Flowing`, `Still`, `Blocked`), so a click scans nothing.
- **Machines say where the power went:** the lease the sources grant now carries a `Line` (total supply, machines, belts, belt cost, and the largest unmet minimum with what that machine gets). "Too slow: gets 3, needs 6 (line: 4 power, 40 belts using 1 power, 1 machine)" in the right-click line; the screen's title row shows the short form "Gets 3, needs 6" and the full text on hover. Block data of a machine shows `Needs`, `LineSupply`, `LineMachines`, `LineBelts`, `LineBeltCost`. The gauge adds "Not enough: a machine on this line needs 6 but gets 3" when a machine is below its minimum (`UnmetNeed`, `UnmetGets`).
- **Momentum, not rotation:** the machine's stored turning (`MillState.rotation`, cap 60) is called Momentum / Schwung and shown without a "/ 60" in the status sentence (the screen's bar tooltip still gives the exact number and says it is a buffer, not a goal). The reason the machine is not producing comes first: "Needs 4 Wheat Seeds, has 2", "Needs a bottle in the bottle slot" (also while the momentum is full), output full, too slow with the numbers, running.
- **Belts cost a flat 1 power per line** instead of 1 per belt (`RotationNetwork.lineCost`): 1 per started `belt.belts_per_power` belts, default 64. The belt limit per line stays 64 (raising it to 128 would double the cell arrays and the linear `find` of the walk, which is not free, so it was not done). A line is served first and its cost is charged once; a line without machines runs fast when the supply covers twice the cost, normal when it covers the cost once, otherwise the whole line stands still ("Too slow: the line needs N power, gets M", N is now the line cost). Machines share the rest equally, as before. Delivered power never exceeds the supply (self-test, randomised).
- **Config keys:** an existing `config/jonacraft_industry.properties` does not get new keys (such as `belt.belts_per_power`) automatically; the default applies until the line is added by hand.
- **Creative motor** (`jonacraft_industry:creative_motor`, "Creative Motor (test device)"): a rotation source with a set power, to try machines without a water channel. Right-click with an empty hand (creative-mode players only; others just read it) cycles 4 / 8 / 16 / 32 / off, sneaking cycles backwards; the value is in the action bar and in the block state (`setting` 0-4), which is saved. Connection: along one axis like a water wheel's axle (`axis`, from the face it is placed against, like a log); a source needs an axis in `RotationNetwork`, so it does not connect on all six faces. No recipe, no loot table (nothing drops in survival), listed in the Functional Blocks creative tab only. Plain iron case with a warning band, a test device and not a placeholder for a later engine.

### Verification
`:industry:check` (2.2 million checks; new: thresholds 6 / 8 / 16, a press really working at 6, status facts from a real network and the English and German texts, wheel hint decision for every flowing/still combination, motor cycle and files, momentum texts, belt line cost steps and the owner's examples). Headless server on a flat world (`candidate/run` in the worktree, driven through RCON because Gradle did not forward stdin to the server here); wheels over flowing water, belts by `fill`:

| Setup | Result |
|---|---|
| Motor at 8 next to a press | press `running`, `Power: 8`, progress advancing |
| Motor at 4 | press `too_slow`, `Power: 4`, `Needs: 6`, `LineSupply: 4` |
| Motor at 16 | `running`, `Power: 16` |
| Wheel, 3 flowing positions (8), gauge, 20 belts, press | wheel `Flowing: 3`, press `Power: 7`, `running`, `LineBeltCost: 1`; gauge `Power 8, Machines 1, Belts 20` |
| Wheel, 6 flowing found (4 count, 10), 60 belts, press | `Power: 9`, `running`; gauge `Power 10, Belts 60` |
| Wheel at 4, 40 belts, hand mill | mill `Power: 3`, `running` |
| Wheel at 4, 3 belts, press | press `too_slow`, `Power: 3`, `Needs: 6`; gauge `UnmetNeed: 6, UnmetGets: 3` |
| Wheel over a source block only | `Flowing: 0, Still: 1, Power: 0` (hint: still water) |
| Restart | motor setting 2 kept, press `Power: 16 running`, the other lines unchanged; no ERROR or Exception lines in either run |

### Not shown
- Everything a player sees: the action-bar lines and the screen (title row, hover text, momentum bar tooltip) were checked as translated text templates and decision functions in the self-test, not in a client. The server run has no player, so no click was made; the numbers behind the texts are the block data above.
- The motor's model and texture, and the gauge dial (its red zone was not repainted) were not looked at in game. The motor itself was redrawn in the art pass of 2026-12-20 (offline renders only): a panel with a lightning-bolt plate, the warning band and a vent slot, and a 2 px deep recess at each end with a brass coupling flange (`paint_creative_motor.py`); it is still a closed full block, so no face opens up.
- The motor's placement from a clicked face and the creative-tab entry need a player.

## How to automate the press
The owner's report: "glass bottles are used up all the time, I can only use one item for a hopper, and with two belts it was somehow stuck." Cause and change:
- **Bottles are used by design.** One glass bottle goes into every bottle of seed oil (the oil item is the bottled oil); the empty bottle comes back when the oil is used (torch recipe, lamps). The tooltip of the press and the empty bottle slot of its screen now say "Uses 1 glass bottle per seed oil" (en/de).
- **Which faces:** the press takes its shaft on the two faces on the axis across its front (a press facing north: west and east). Every face except the bottom takes items: the top, the front, the back and, if nothing else is there, the two shaft faces too. The bottom gives out the seed oil and the press cake (a hopper or a chute below; a belt cannot pull, so a chute below the press carries them on to a belt or chest). Seeds go to the input slot and bottles to the bottle slot whatever the face (`canPlaceItem` per slot kind; a vanilla hopper tries every slot it may insert into, so a hopper holding both kinds drains both). A belt touching a shaft face joins the rotation line of that belt (the press becomes one more machine on that line) and does not stop its items; a belt end on any other face is not part of the rotation, so **every belt line needs its own power** (a motor, shaft or gearbox on its line): an unpowered belt stands still with its bottle on it, and the press then reports "Needs a bottle in the bottle slot".
- **What "stuck" was**, reproduced on the headless server with creative motors (press on 8 power, fed from hoppers, belts and chutes above a flat world). Before the change:
  - one hopper with bottles in its first slot and seeds in the others: worked (6 oil from 6 bottles and 24 seeds). Two powered belts, seeds on one face and bottles on the other: worked (6 oil).
  - the same with the bottle belt on no rotation line: seeds in (24), no bottle ever arrives, `no_vessel`.
  - one mixed belt with more than 64 seeds before the first bottle (80 seeds then 20 bottles): the input slot fills to 64, the next seed waits at the head of the belt, the bottles behind it never arrive, the press says `no_vessel` for ever. The same with 80 bottles before 12 seeds (`no_input`, bottle slot full).
  - a chute under a chest holding 72 seeds and then 4 bottles: the chute took the 65th seed, held it for ever (its target refused), the bottles stayed in the chest. Likewise with 80 bottles and 12 seeds.
  - one mixed belt with a quantity that fits (24 seeds, 6 bottles): worked.
- **The fix (two rules, nothing else changed):**
  1. A belt whose front item the target refuses hands on the first item behind it that the target takes (`TransportRules.handOnIndex`, `BeltTrack.removeAt`): the front-most accepted item among the first `belt.bypass_items` items of the segment goes (config, 1-4, default 4 = every item of the segment; 1 = strict order; `TransportRules.handOnIndex(..., reach)`, `bypassReach`); the others keep their positions and order. (The night-fix pass first limited the reach to the head, the first two items; that made mixed belts stop sooner and was replaced by this setting.)
  2. A chute takes from the container above only an item its target would take right now (`ItemTransfer.extract` with a `wanted` test): a container with mixed items can no longer give it one that blocks everything behind.
- **After the change** (same builds, a restart in between): hopper 6 oil, two belts 6 oil, mixed belt that fits 6 oil; chute with 72 seeds and 4 bottles: 4 oil, 56 seeds left in the press (72 - 16 used), nothing held; chute with 80 bottles and 12 seeds: 3 oil, bottle slot 64, 13 bottles left in the chest (80 = 64 + 13 + 3 used), 0 seeds left. Items are accounted for in every case (self-test: randomised feeding with belts and chutes: everything is in the press, used, or still queued; stones the press never takes stay where they are).
- **The honest limit:** a mixed belt still stops when the segment at the press (four items) holds only the kind whose slot is full and the other kind is further back: 80 seeds then 20 bottles on one belt stops the same way (the 64-seed slot, then four seeds on the last belt, the bottles behind more seeds). A mixed belt works when the run of one kind is not longer than the slot plus the reach (four items by default); otherwise use two belts (one per kind) or a chest above a chute, which picks what the press takes. A press with a full output (16 oil in its slot, no chute or hopper below) says "Output full" and stops.
- **Not shown:** the belt-from-the-output-face idea (a belt cannot pull items out of a machine; a chute below does that), the new tooltip and the bottle-slot hover text in a client, and a hopper feeding a shaft face (the logic is the same as any other face).
## Belt curves
The owner asked whether belts go around corners. They did (a belt takes items from its sides, in the middle), but looked like two straight belts and items jumped. Now there is a real quarter-turn piece.
- **Shaping (`BeltShape.curveFor`, pure):** a belt is a curve when exactly one belt on its own level points into it from a side and none feeds it from behind (a belt on its level, or a climbing slope ending at it). Fed from its left side it is `curve_left`, from its right `curve_right`; with feeders on both sides (a T that merges, as before) or one behind, it stays straight. The rule depends only on which belts point into a cell, so the result does not depend on the build order (self-test: every order of L, S, T and a loop of four). After a belt is placed or removed the flat and curved belts on its four sides, the one in front of it on its level and the one in front one up (where a climbing slope ends) are reshaped by the same rule (`BeltShape.settle`; a belt that changed between level and sloping reshapes the curves in front of it too), so a curve straightens when its feeder is removed (its items stay, the cell does not change) or a belt is placed behind it, and comes back when that belt goes. Sneaking places a straight belt and changes nothing around; `setblock` skips all of this, like for slopes.
- **Curves and slopes do not combine:** a curve is always flat. Slope shaping has priority, so a belt that climbs or descends never curves, and a curve is never turned into a slope by a neighbour.
- **Rotation and hand-over agree:** a curve joins only the two neighbours it visually connects, its front and its feeding side (`RotationNetwork.Part.curve`, `beltsJoin`), and `BeltShape.frontTarget` hands items exactly where rotation joins (exhaustive self-test over all shapes, facings and offsets, plus symmetry). A belt that touches the outside of a curve is no part of the line. Line cost rules are unchanged (a curve is a belt).
- **Items follow the bend:** `BeltCurve` maps a track position (0 to 1000, unchanged `BeltTrack`, same gap rule, same conservation) to a quarter arc of radius half a block round the corner between feeder and front: it starts at the middle of the feeding edge heading the way the feeder travels and ends at the middle of the front edge heading along the belt, so the tangent is continuous with straight neighbours (tested). Items arriving from a curve's feeding side start at the back of its track (otherwise a side entry is in the middle, as before; that is the one rule that differs on a curve). The renderer draws items on the arc and turns them with it; entities standing on a curve are pushed along the tangent where they stand.
- **Model:** `belt_curve_left` / `belt_curve_right` (generated by `industry/tools/build_belt_curve.py`): the flat belt bent into a quarter circle from 1 px rows of boxes (rails 7 px, band 1..6 px), four facings times two turns in the blockstate (20 variants in all), collision as the flat belt.
- **Slope feet and tops (rule, `BeltShape.curveFor`/`climbs`/`descends`):** the shape of a belt depends only on the final layout, never on build order or direction. A belt that feeds a cell hands items to the cell in front of it on its own level (a level belt or a descending slope) or, when it climbs, to the cell one up in front. The belt in that cell is a curve exactly when one such feeder comes from a side and none from behind, whether the feeder is level, descending or climbing, so the belt at the foot of a descent or at the top of a climb turns like any other belt; a feeder behind it (also a slope) keeps it straight. A slope keeps its slope: a belt climbs when a level belt (flat, curved or climbing) lies one up in front and it travels the same way or across (the line turns at the top), and descends when a level or descending belt lies one up behind, so a curve may stand at the top of a descent or at the foot of a climb. Curves join slopes at the slope's two ends (`beltsJoin`, `frontTarget` use the same rule), so rotation and items pass there. Before this a descending or climbing feeder was not counted as a feeder, so a belt beside or behind a slope stayed straight although the items already went round the corner through the side entry; a belt that turned at the top of a climb was never reached by the climbing belt below it. Self-test `beltSlopeCurves`: nine slope/curve lines and two merges, each built in every order, in four directions and mirrored, with removal in build order, reverse and singly.
- **Slope curve server evidence (headless, port 25701, throwaway `candidate/run` deleted after):** two lines built with `place_belt`, each driven by a creative motor (8) and shaft, 40 wheat from a chest through a hopper into a chest at the end. Line A, built from the end backwards: two flat belts, a descending slope, a belt at its foot turning south (`curve_right`), two south belts; line B: two flat belts, a climbing slope, a belt at its top turning north (`curve_left`), two north belts, built top first. Both end chests held exactly 40 (start chests 0) within 25 s; the last belts showed Power 2, Speed 40. `setblock` is not used for the belts, so the placement path is the real one.
- **Verification:** self-test as above, plus a headless server run on a flat world: an L (3 east, curve, 3 south) and an S (east, curve right, curve left, 2 east) driven by creative motors, each fed 32 wheat from a chest through a hopper: end chests held exactly 32 each in the end; counted over start chest, hopper, belts and end chest the sum was 32 at every sample, also across a restart with items on the belts (L: 8 on belts, 24 in the chest after the restart; S: 2 on belts, 30 in the chest). A second batch of 16 on the L: 48 in the end chest. With the motor off and one wheat on the curve (`Pos: 700`), removing the feeder with `setblock ... air destroy` turned the curve `flat` and the same wheat was still on it (`execute if block` passed, `Items` unchanged); re-adding a feeder by `setblock` does not bring the curve back because `setblock` skips placement. One vanilla line `No key layers in MapLike[{}]` appeared once when the new flat world was created (the empty `generator-settings` of my throwaway `server.properties`); no other ERROR or Exception lines in any run.
- **Follow-up server evidence (headless, flat world, `candidate/run` deleted after):** press full of seeds (64) behind two powered belts, belt items seed 1000, seed 750, bottle 500, seed 250 (then with the bottle last): `belt.bypass_items=4` (default): after 200 ticks the belt was empty and the press had taken everything (the bottle was used, press 0 bottles left); `belt.bypass_items=1`: the belt still held all 4 items in both cases and the press 0 bottles. Deer: a summoned deer reported `isFood` true for apple, sweet berries, press cake and animal feed, false for wheat and carrot. No ERROR lines.
- **Operator test aid `IndustryDebug`:** `/jonacraft_industry place_belt <pos> <facing>` (placement as a player does it), `isfood <animals> <item>`, `motor_send <pos>` and `turntable_syncs <pos>`, permission level 2, used only for headless checks; nothing in play calls them.
- **Night-fix pass (2026-12-20):** a scan of the night's changes claimed that a curve directly ahead of a placed belt, or ahead of a removed belt, is not reshaped, and that the reshaping was untested. The first two were wrong for belts on one level (the four-sides pass covered the cell in front, and the old placement tests, plus the new removal tests below, pass on the old code too); the tests were partly there (every placement order of an L, S, T and a loop) but removal was not exercised. What was really missing: the belt in front one up, where a climbing slope ends (a slope that ends at a belt feeds it from behind; removing the slope left a stale straight belt where a side feeder wants a curve), and the curves in front of a belt that changed between level and sloping. Both are fixed in `BeltShape.settle`. New self-test `beltReshaping`: seven layouts (L, S, T, loop of four, a straight line through a former corner, two corners in a row, a plus) built in every order, each placement checked, then taken apart in every order (160,608 removals), after every step every belt has exactly the shape `curveFor` gives; the slope-end case fails on the old code.
- **Night-fix server evidence (headless, flat world, port 25701, throwaway `candidate/run` deleted after; operator helper `/jonacraft_industry place_belt` goes through `getStateForPlacement` and `setPlacedBy`, `setblock ... destroy` through `onRemove`):** motor 8, shaft, L of five belts (east, east, corner south, south, south), end chest, hopper under a chest of wheat. The corner came out `curve_right`. Counted over start chest, hopper, belts, end chest and wheat item entities the sum was 32 at every sample of batch 1 (end chest 32 at the end). Batch 2 (32 more): a belt placed behind the corner with items on the line turned it `flat` (sum 64 at every sample, end chest 38, 42, ... 62), removing that belt turned it `curve_right` again (64). Batch 3 (16 more, after removing the feeder with the line empty: corner `flat`; placing the feeder again: `curve_right`): end chest 80. With 8 more on the line, removing the feeder dropped its items as entities and the corner went `flat` (sum 88 = 80 + 8 including the dropped ones), placing it again gave `curve_right`, end chest 87 and 1 wheat entity (88). Head-only bypass: a screw press full of seeds (64) at the end of two powered belts; belt items seed 1000, seed 750, bottle 500, seed 250: after 200 ticks the press still had 0 bottles and the belt all 4 items (status `output_full`); with the bottle second (seed 1000, bottle 750): handed on within 100 ticks (press 1 bottle, belt 3 items). No ERROR line in the run; one WARN with a stack trace came from a deliberately malformed `leash` tag in a test summon.
- **Art pass (2026-12-20, offline renders only):** the first version mapped the straight belt's band texture onto each 1 px row with angle-derived uv, which smeared the cleats into fine stripes near the front edge and mixed in wood from the rail texture on the rail tops. The curve now has its own plan texture `belt_curve_top.png` (u = x, v = z of the block, painted by `build_belt_curve.py`): the band is the belt texture warped round the corner (the cleats are radial lines, three over the quarter turn, the same palette, no blended colours), the rails are the flat rail's iron cap with rivets about every 4 px along the arc. Every top face is a plain 1 texel per pixel lookup. Seen from above next to straight belts on both ends, the rails meet exactly (2 px at the front and feeding edges) and the cleat rows continue across the joints; the mirrored curve was rendered the same way. `industry/tools/render_model.py` is the offline renderer used (a software renderer for block-model JSON, also the geometric checker). Honest quality: good for a 16 px block; the circle of radius 16 is a staircase of whole pixels, and near the inner corner (radius under 4) the cleats are so compressed that they read as a dark wedge.
- **Not shown:** how the curve looks in a client (judged on enlarged offline renders only), how items and entities move on it, and the shaping on real placement (needs a player). The first server run could not place belts through the placement code, so the shape was set explicitly in the block states; the night-fix run below uses the operator command `/jonacraft_industry place_belt` (the state `getStateForPlacement` gives, then `setPlacedBy`, as a player does).

## Reduction gear
The owner asked for a ratio gearbox. Built as an inline 2:1 gear that changes what a machine *sees* without creating anything.

### Rules
- **One quantity, still:** the network keeps power per tick. A gear passes power through unchanged (`RotationNetwork.Result.power` of every node is the same as without it); the shares of the machines still add up to exactly the supply.
- **Gear stage `k` (-2..+2):** every walked cell carries a stage counted from the source (stage 0). Rotation that enters a gear at its small wheel and leaves at its big one gives `k + 1`, the other way round `k - 1`. Shafts, gearboxes and belts pass the stage on unchanged. A gear carries the stage of its small side.
- **Force:** a machine at stage `k` sees `force = power * 2^k` (halved, rounded down and at least 1, for negative `k`; `GearStage.force`). Its minimum is checked against the force: the press needs 6 (slow) / 8 (normal) / 16 (fast) of force.
- **Work rate stays what the real power gives** (`power / 4` steps per tick, 1..4), and behind a reduction (`k > 0`) the speed cap drops from 4 to `4 >> k` (2 at `k = 1`, 1 at `k = 2`; `GearStage.speedFor`). So a press behind one reduction starts on half the power and works at the rate its real power gives; nothing is created, and a reduction never makes any machine faster than at stage 0. A gear the other way round (`k < 0`) halves the force; the cap stays 4.
- **The limit, `|k| <= 2`:** a gear that would take the network past it carries no rotation (nothing behind it is reached, the gear gets no lease) and the gauge adds "Gear limit".
- **Conflicts:** if the walk reaches a cell it has already visited at a different stage (a ring with a gear in it, two paths to one machine), that evaluation delivers 0 to everything with the status "Gear conflict" (belts included, `BeltLine.GEAR_CONFLICT`). The check happens *before* the visited-cell skip, on every joined pair, so the result does not depend on the walk order (self-test: mirrored worlds, other start cells). The leases of a conflicting evaluation carry the flag and no power, so the machines and the gauge can say why (the short label "Gear conflict" in the cramped title row, the `.hint` text with the remedy in the status line, belts and the gauge). A machine holding live leases at different stages gets 0 as well and says "Gear conflict" (`RotationIntake.jammed`); a machine another source still drives is not jammed by it.
- **Belts ignore the stage** (their run level comes from the line as before); the hand crank is unaffected; the six-way gearbox is unchanged. No ratios other than 2:1, no losses, no rotation direction, no speeds above today's maximum. No redstone.
- **Where it shows:**
  - Gauge: the needle and the red mark show the *force* (so a press sees its 6..8 mark at half the power behind a reduction); right-click shows power, force and stage.
  - Machine: the too-slow explanation names the force when a gear is involved.
  - Shafts behind a gear turn at the changed speed (the synced stage scales their drawn speed by 1/2 per reduction, 2 per gear the other way, never above today's maximum), so a line visibly slows down behind a reduction.

### Block and files
- `jonacraft_industry:reduction_gear` (planks, shafts, iron ingot: `PSP / PIP / PSP`; axe; drops itself; creative tab; `reduction_gear.enabled`). Blockstate `facing` (all six directions) points to the big wheel; its axis is the shaft axis. Placed like the gauge (across the player's view, the big wheel to the player's right, upright when looking more than 70 degrees up or down). Sneak + right-click with an empty hand flips it; right-click with an empty hand says which side is which. Switched off, a placed gear is a plain shaft piece (rotation passes unchanged) and the recipe is not loaded.
- Block entity: the shaft's (`ShaftBlockEntity`, own type id), carrying power, stage and the client-predicted spin.
- Model: authored along Y with the big wheel up, laid by the blockstate (`GearPose`: x 0/180/90, y 0/90/180/270). Static: the gearbox's wooden frame (its twelve beams) and a wooden bulkhead between the halves. Rotor, drawn by `RotatingPartRenderer` twice: the small half (axle, iron collar, a brass pinion of 6 px across with 8 teeth) at the shaft's speed, the big half (`reduction_gear_rotor_big`: axle, collar, an iron wheel of 16 ring bars, four spokes, a hub boss and 16 teeth, tip radius 7.5 px) at half of it. Both wheels have the same tooth size and 16 to 8 teeth, so the picture shows the ratio, and the big, iron one is the side the drive leaves at. Nothing of a turning part comes nearer than 0.9 px to the frame's corner posts (checked with `render_model.rotor_clearance`). The small and the big half turn in the same direction, as an inline reduction does.
- Art: `industry/tools/paint_reduction_gear.py` paints `reduction_gear_wheel.png` (iron swatches) and `reduction_gear_pinion.png` (brass swatches; the same layout of plate, worn tooth faces, spokes and side rows, no light painted in because the parts turn) and `industry/tools/build_reduction_gear.py` writes the three models and the item model. Both are standard-library only, deterministic, and run from the repository root.

### Exact new texts
| Key | English | German |
|---|---|---|
| `block...reduction_gear` | Reduction Gear | Untersetzungsgetriebe |
| `status...gear_conflict` | Gear conflict | Getriebekonflikt |
| `status...gear_conflict.hint` | Gear conflict - two drives arrive here at different gear stages: put the same gears on both paths or separate the lines | Getriebekonflikt - zwei Antriebe kommen hier mit unterschiedlichen Getriebestufen an: gleiche Zahnräder auf beide Wege setzen oder die Linien trennen |
| `status...gear_limit` | Gear limit | Getriebegrenze |
| `status...too_slow.gear` | Too slow: force %s, needs %s (power %s at gear stage %s; line: %s power, %s, %s) | Zu langsam: Kraft %s, braucht %s (Leistung %s bei Getriebestufe %s; Strecke: %s Leistung, %s, %s) |
| `status...too_slow.gear.short` | Force %s, needs %s | Kraft %s, braucht %s |
| `message...power_gauge.reading.gear` | Power %s, force %s at gear stage %s (%s rotation/tick, %s rpm) - %s source(s), %s machine(s) at about %s each, %s belt(s) using %s power in total | Leistung %s, Kraft %s bei Getriebestufe %s (%s Drehung/Tick, %s U/min) - %s Quelle(n), %s Maschine(n) mit je etwa %s, %s Band/Bänder brauchen %s Leistung zusammen |
| `message...power_gauge.unmet.gear` | Not enough: a machine on this line needs force %s but gets force %s (gear stage %s) | Zu wenig: eine Maschine an dieser Strecke braucht Kraft %s, bekommt aber Kraft %s (Getriebestufe %s) |
| `message...reduction_gear.flipped` | Reduction gear flipped: the big wheel is on the other side now | Untersetzungsgetriebe umgedreht: Das große Rad liegt jetzt auf der anderen Seite |
| `message...reduction_gear.info` | Reduction gear 2:1: the big wheel side is slower and stronger. Sneak + right-click flips it | Untersetzung 2:1: Auf der Seite des großen Rades ist es langsamer und stärker. Schleichen + Rechtsklick dreht es um |
| `tooltip...reduction_gear` | Set into a shaft line: on the side of its big wheel the rotation is slower and stronger (twice the force for the same power); at most two in a row | In eine Wellenstrecke gesetzt: Auf der Seite des großen Rades dreht es langsamer und stärker (doppelte Kraft bei gleicher Leistung); höchstens zwei hintereinander |
| `tooltip...reduction_gear.flip` | Sneak + right-click with an empty hand flips it | Schleichen + Rechtsklick mit leerer Hand dreht es um |

Without a gear the old texts are used unchanged (the gauge's reading line and the machine's "Too slow: gets %s, needs %s ..."). The gauge's tooltip now says the needle shows the force behind a gear.

### Verification
- `:industry:industrySelfTest` (2,591,468 checks), new: stage arithmetic and the speed cap over every power and stage, part validation, the stage rules (up, flipped, down then up nets 0, entering at the big wheel, two gears the most and a third "Gear limit", gears do not join across, belts and gearboxes pass the stage on and belt run levels ignore it), rings with and without a gear and a machine reached on two paths (conflict from every start cell), a 6000-world fuzz with gears (delivered never above the supply, stages within the limit, every joined pair of visited cells agrees or the evaluation is a conflict delivering 0, determinism, mirrored worlds give the same conflict, limit and stages), leases (stage, two stages cancel, conflict lease, limit flag, expiry), the gauge reading (needle at the force, rpm halved), the press simulated at stages -2..2 and powers 4/8/16 with the owner's numbers, the blockstate against `GearPose`, texts in both languages with their placeholder counts, recipe and switch.
- Headless server, flat world, creative motors, a throwaway `candidate/run` (RCON on a local port, `data get block` for the numbers):

  | Build | Result |
  |---|---|
  | motor 4, shafts, press | `too_slow`, `Power 4`, `Force 4`, `Needs 6` |
  | motor 4, gauge, gear (big wheel east), gauge, shaft, press | press `running`, `Power 4`, `Force 8`, `Gear 1`; gauge before: `Power 4, Gear 0`; gauge after: `Power 4, Gear 1`; shaft behind: `Stage 1`; the gear itself `Stage 0`; 5 bottles of oil in 600 ticks (120 work per bottle, one step per tick) |
  | the same, gear flipped (big wheel west) | press `too_slow`, `Power 4`, `Force 2`, `Gear -1`; gauge after: `Gear -1`; shaft behind `Stage -1` |
  | the same, flipped, then motor 8; motor off; gear east and motor 4 again | `too_slow` with `Power 8`, `Force 4`; motor off: `no_rotation`, gauge `Power 0`; back: `running`, `Force 8` |
  | motor 8, six-way gearbox, mill on its side, shaft, gear, shaft, press | mill `running`, `Power 4`, `Force 4`; press `running`, `Power 4`, `Force 8`, `Gear 1`; `LineSupply 8`; shaft before the gear `Stage 0`, behind `Stage 1`; press 5 bottles in 600 ticks, mill 15 raw iron in the same time |
  | ring of four gearboxes with one gear in it, mill beside it | mill `gear_conflict`, `Power 0`; the shaft in the ring `Power 0` |
  | gauge, three gears in a row, shaft, press | gauge `Limit: 1b`, `Power 4`, `Machines 0`; the shaft behind the third gear `Power 0`; the press `no_rotation` |
  | stop and start again | every press and mill kept its items and progress and the statuses and the gauges came back within seconds; no ERROR or Exception lines in either run |

### Not shown
- Everything visual in a client: the gear's model, its wheels and teeth, how the two halves look turning at 1:2, the item icon, the dial's needle at force values, the visibly changed speed of the shafts behind a gear, and the flip and placement by a player (no player in a headless run). The models and textures were redrawn in the art pass of 2026-12-20 and judged on enlarged offline renders (front, top, isometric, and the rotors turned by 0, 20 and 40 degrees) and the clearance check, not in a client; the self-test validates bounds, uv ranges and no culling on rotor faces.
- The action-bar and screen texts were checked as templates and with the numbers behind them (`data get`), not displayed.
- How the placement feels (big wheel to the right of the player, upright from 70 degrees) and whether the flip needs a hint.

### Decisions the owner might reverse
- Two gears in a row at most (`|k| <= 2`); a third carries nothing instead of giving a smaller effect.
- A conflict stops the whole evaluation (all machines, belts and shafts of that source), not only the conflicting part.
- Two sources reaching one machine through different stages cancel each other ("Gear conflict"), even where one of them would have been enough.
- The cap `4 >> k` means a strong source behind a reduction is slower than without it (16 power: 4 steps without a gear, 2 behind one, 1 behind two); the reduction only helps weak sources.
- The recipe `PSP / PIP / PSP`.
- The gauge text names stage and force only behind a gear, not at stage 0.

## Turntable (hand mill)
In the owner's live test a skeleton that walked onto a running hand mill spun round wildly; a mob spawned on it and the owner himself did not. He liked it. First the cause, then the feature built on purpose.

### Why the skeleton spun (found, reproduced, removed)
- **Not the mill's motion, not the wildlife module.** Industry has no code that touches an entity on a mill (only the belt and the chute do). The same spin happens with the mill's motor off, and with a vanilla mob that the wildlife module does not touch (a zombified piglin; skeletons and zombies carry a `SmoothMoveControl` on top of the same vanilla steering, which was only read, not changed).
- **Cause:** vanilla route planning for ground mobs lets a path run through any cell that is not a full block (`isPathfindable(LAND)` is `!full collision`). The hand mill's collision is a stepped stack, not a full block, so a route "through" the mill is planned, with a node at the centre of the mill's own cell at ground level. The mob can climb the mill's three steps (plinth 5/16, stone 11/16, hopper 16/16, each step under the 0.6 a mob steps up), so it reaches the top and stands there, but never the node: its feet stay exactly one block above it, and the path only moves on when that distance is *less than* one block. So the node is never reached and the mob keeps steering at the exact centre of the cell. It overshoots by a few centimetres on every step, the direction to the centre flips, and vanilla's move control (turn at most 90 degrees per tick) turns it a quarter turn every tick. A mob summoned on the mill has no such route; a player has no route at all.
- **Reproduced** on the headless server (flat world, mill driven by a creative motor, villager target 12 blocks beyond, angry zombified piglin starting 8 blocks before it, yaw sampled every game tick over RCON):
  | Case | Result |
  |---|---|
  | piglin walks to the mill, motor power 4 (mill turning) | climbs the mill, stands at y -59.0 within 0.056 block of the centre, body yaw changes by exactly +90.0 degrees every tick for the 100 sampled ticks, position circles the centre in four ticks |
  | the same, motor off | the same: +90 degrees per tick (an arrival transient apart) |
  | piglin summoned on the top of the mill, same anger | walks straight off to the east, yaw constant at 270, no spin |
  | zombie and skeleton, idle, summoned on top | no spin (no route) |
- **Removed:** `HandMillBlock.isPathfindable` refuses the LAND route through the mill's cell. Routes over its top (a node in the cell above, one block up) remain possible and then continue as usual. After the change, in a corridor that leaves only the way over the mill, the same piglin climbs on, crosses the top in about 6 ticks (yaw wobbles by at most 9 degrees), drops off the far side and walks on; no whirl. Only the hand mill has this (the saw bench's top is 10/16, below the one-block distance; the press has posts too tall to climb).
- So after this change there is no accidental spin: a mob that walks over the top and one placed on it are carried by the same rule below.

### Rules
- **Who:** mobs (every `LivingEntity` but players; not leashed mobs, not sleeping ones), armor stands and item entities, standing on the top of a *turning* hand mill: its feet between 0.5875 and 1.1 blocks above the block's floor (the stone's top at 11/16, the hopper's top at 1, a tolerance of 0.1), within 0.375 block (half the 12-pixel stone) of the axis, on the ground, not riding, not sneaking, not flying (gliding, or a player's flight), not a spectator. At most 16 entities per mill and tick.
- **How:** every tick the entity is moved round the block's axis, clockwise seen from above like the drawn rotor, and its yaw (body, head and look) grows by the same angle. The height does not change, nothing is damaged or pushed, a step that would put the body into a block or another solid entity is not taken (the entity then just stands).
- **How fast:** the angle follows the mill's current speed step (power / 4, 1..4, behind a reduction gear capped): 4.5 degrees per tick at step 1 (one turn in 4 s = 80 ticks), 9 at step 2 (2 s), and no faster above that (`TurntableRule.MAX_STEP = 2`, so a full turn takes 2 s at most).
- **When:** while the mill is turning: stored momentum above 0, or a shaft delivering power (the same condition as the drawn rotor turning). A mill that stops, or whose momentum runs out, carries nothing.
- **Mobs:** position and yaw follow; their AI keeps running and may walk off or turn them back (a hunting mob keeps facing its target, so its yaw follows only partly; its position is carried exactly).
- **Players** move on their own client, so the server does not carry them: the client applies the same step to the local player (`client/TurntableClient`, start of each client tick, using the mill's synced speed step). Position and body follow; the camera is not forced unless `turntable.rotate_player_view=true` (default false), a switch the server syncs with the mill (like `belt_carry`'s sync: the block entity tag carries `Turntable {On, View, Step}`). The body turns within vanilla's neck limit of 75 degrees against an unforced camera. Sneaking players, flying and gliding players, riders and spectators are not carried.
- **Items** lying on the stone are carried round with it (every second tick by twice the angle: the same speed with half the position updates); they are not picked up, nothing about the chute changes (conservation untouched: a count in is the count out, checked below).
- **Sync (night fix):** the block entity tag carries the speed step capped at 2 (`TurntableRule.shownStep`: nothing turns faster, so a shaft whose power wobbles between 4 and 8 or more sends nothing) and a change between step 1 and 2 is sent at most once per 10 ticks (`TurntableRule.syncNow`); starting and stopping are sent at once. The scan's worry was a block update per tick with fluctuating power; the old code did send one whenever the raw step (1..4) changed.
- **Config:** `turntable.enabled` (default true) for the whole effect; `turntable.rotate_player_view` (default false). No redstone.
- **Saw bench:** left out on purpose. Its table is a static 10/16-high board; only the blade turns, about a horizontal axis, and no entity can stand on it. Belts and the water wheel carry on their own and are untouched.
- **Code:** pure `logic/TurntableRule` (rate, band, eligibility, the carry), world side `Turntable` (server query and step, shared with the client), `ProcessingBlockEntity.turntable` (once per tick of a turning hand mill, and the synced values), `HandMillBlock.isPathfindable`.

### Exact new texts
| Key | English | German |
|---|---|---|
| `tooltip...hand_mill.turntable` | A running mill carries what stands on top of it round its axis (mobs, items and you), one turn in 4 seconds; sneak to stay put | Eine laufende Mühle trägt alles, was oben darauf steht, um ihre Achse (Mobs, Gegenstände und dich), eine Umdrehung in 4 Sekunden; schleiche, um stehen zu bleiben |
Config keys written to the default file: `turntable.enabled=true`, `turntable.rotate_player_view=false`.

### Verification
- `:industry:industrySelfTest` (2,684,690 checks), new: rates (4.5 / 9 degrees, 80 / 40 ticks, the cap, nonsense steps), direction (east goes to south), a full turn in 80 ticks at step 1 and 40 at step 2 back at the start with the yaw grown by 360, the axis staying put, the radius (inside, on it, just outside, the corner), nonsense inputs (zero, negative, NaN, infinite), 20,000 random carries keeping their distance to the axis with two steps equal to one of the sum, the height band at the plinth, both tops and the tolerance, all 32 combinations of the eligibility flags, the switches and their defaults, the tooltip in both languages.
- Headless server, flat world, creative motor, mill with 8 raw iron, entities sampled once per tick over RCON:
  | Entity on the top, at 0.2 block from the axis | Motor power 4 (step 1) | 8 (step 2) | 16 (step 4, capped) |
  |---|---|---|---|
  | armor stand | 4.500 degrees per tick (80 ticks per turn), yaw 4.5, radius 0.2000 (spread 0.0000), y -59.0 exactly | 9.000, yaw 9.0 | 9.000, yaw 9.0 |
  | zombie, AI on (slowed so it cannot walk away) | 4.500, yaw 4.0 (its AI turns it back a little) | stayed in one run (9.0), left the mill in two batch runs (see below) | 9.000, yaw 5.6 and 8.4 (two runs) |
  | skeleton, AI on (slowed) | 4.500, yaw 4.5 | left the mill in the batch run | 9.000, yaw 1.1 (the bow goal turns it back) |
  - A zombified piglin that walked onto the mill and was then stopped on top (hunting switched off, slowed): position 4.500 degrees per tick about the axis, so a mob that walks on and one that is placed on are carried the same way.
  - Raw iron x5 and sticks x3 lying on the top: both orbit at 4.500 degrees per tick, counts 5 and 3 afterwards. An unchanged chute with a chest under it: 5 raw iron dropped into its basin end as 5 in the chest and the entity is gone.
  - Motor switched off: the stand stood still 2 ticks later (no momentum left to turn it).
  - No ERROR or Exception lines in either server run.
- **Honest notes:** at motor power 8 the two AI mobs ended up off the mill in the batch runs (radius about 1 block, y -60) although they were slowed; in a separate single run the same zombie stayed on and was carried at 9.0 degrees per tick. I did not find out what moved them at the time (found later, see the night-fix pass: the slowness given by NBT did not slow them). The yaw of an AI mob is not controlled by the mill: only its position is exact.

### Night-fix pass (2026-12-20)
- **Leashed and sleeping mobs are not carried** (`Turntable.carryOne`): a leash would drag its holder or snap. Item entities move every second tick by twice the angle. Sync: see Rules.
- **The open issue (mobs "slowed" at motor power 8 ended up off the mill): found, a test artefact.** A mob summoned with `active_effects:[{id:"minecraft:slowness",...}]` in its NBT does not get the speed modifier (the attribute stays 0.23 for the zombie and 0.25 for the skeleton), so it simply walks off at about 1.5 blocks per second (radius per second 0.20, 0.20, 0.20, 0.69, 2.16, 3.71 ... ). With the effect applied by `effect give` (movement speed 0.0) and slowness 10, zombie and skeleton stood 15 s at radius 0.20 at power 8 and at 16, carried the whole time. Ruled out: the turntable (a mob outside the 0.375 radius is not carried at all, and the radius of a carried mob never grew), the step cap, the power.
- **A second artefact to know about:** a mob summoned at once after another one was killed in the same place (the dying body stays for 20 ticks) drifted off the mill in a deterministic way; with a 40-tick pause it did not. Not a mill bug.
- **`HandMillBlock.isPathfindable` (scan point 9):** the LAND refusal makes the mill's cell count like a full block for route planning, so a mob next to the mill reaches a player on top the way it reaches one on a stone block (the goal node is the cell above, reached by the same one-block step up). Checked by reading the path evaluator, not run: a headless server has no player target.
- **Server evidence (flat world, creative motor 8, `/jonacraft_industry` operator helpers):** a cow with movement speed 0 (so it cannot walk) at 0.2 block from the axis circled the axis at radius 0.20 (x,z 2.66/40.62, 2.38/40.66, 2.34/40.38 ... every 10 ticks); the same cow leashed to a fence knot stood at exactly 2.700 / 40.500 for 40 sampled ticks (motion only gravity). Fluctuating power (setting 8, 16, 32, 16 changed every tick for 200 ticks, each sent at once): 20 turntable block updates, the old rule would have sent one per change of the raw step.

### Not shown
- Everything a player would see or feel: the carried player (the client code has not been run at all, no client was started), how the circle and the body turn look, the camera option, the speed of a 2 s turn, whether it makes a player dizzy or the mill's top too small to stand on (the hopper top is 8 pixels wide, a player stands on its edge half the time), step sounds and particles, and how a carried mob looks.
- The server never carried a player, so a multiplayer server sees the carried player only through that player's own movement packets (the carry is at most 0.1 block per tick).
- Sneaking, flying and riding were checked as rules (all flag combinations in the self-test), not with a real player.

### Decisions the owner might reverse
- The rate: 4 s per turn at step 1, capped at 2 s (step 2 and above). A faster cap is one constant.
- Only the hand mill; the stone radius 0.375 and the height band; entities on the plinth edge are not carried.
- The mill's cell is no longer walkable in mob route planning (mobs route around it or over its top instead of "through" it).
- A running AI can turn a mob back, so yaw is only followed while it does not steer; position always follows.
- Players are carried on their own client only, camera off by default.

## Metal plates and the wind rotor (solo shift 2026-12-22/23)
Both are development prototypes; the evidence and what was not seen is in `docs/DEVELOPMENT_STATUS.md` (section "Solo shift").

**Metal plates.** `iron_plate`, `copper_plate`, `gold_plate` are plain items. The screw press makes them from ingots with datapack `pressing` recipes (2 ingots give 3 plates, work 240, no vessel, no by-product), switched off with the rest of the press (`press.enabled`). Plate crafting recipes use the vanilla ingot counts, so a player with a press saves a third of the metal: bucket, hopper, cauldron, rail, shears (iron), lightning rod and spyglass (copper), powered rail and clock (gold). Plates are also the entry price of the wind rotor. The 3-for-2 ratio and the recipe list are balance guesses kept in data files.

**Wind rotor** (`jonacraft_industry:wind_rotor`). A rotation source on a horizontal axis, like the creative motor's axle: shafts and machine faces at its two ends connect. The pure `WindRule` gives the power: wind = 1 + one per 32 blocks above y 48 (0 below y 48 and without open sky), +1 in rain, +2 in a storm, gust -1/0/+1 changing about every 100 s and differing per position; the wind is scaled by the free share of the 5x5 plane across the axis (centre excluded, 24 cells; under 12 free the rotor stands still) and capped at 12. The block entity measures once a second (at most 24 block reads) and updates clients only when the numbers change; the blades turn through the shared `RotatingPartRenderer` and `SpinMotion`. In the Highlands a hill gives power 2-3 (hand mill, saw bench), a high ridge 6 and more (screw press). Limits: one fixed axis per rotor, no wind direction, no noise or sound, no wear; blade model and texture are placeholders drawn from code.
