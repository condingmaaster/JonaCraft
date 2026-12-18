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

Water wheel: horizontal axle (placed along the player's view), source on both axle ends. Rule (`WaterWheelRule`): it looks at the eight positions around it in its plane; each one holding flowing, non-source water counts, up to four; power is 4 for one position and +2 for each further one (maximum 10). Still water gives nothing. A motion-blocking block in any of the eight positions, or one of them being unloaded, jams it. Footprint: the block is the hub with a collision box 12 wide along the axle; the drawn wheel is 44 pixels across and reaches 14 pixels into those eight positions, which stay free for water.

Hand mill, completed:
- Recipes are datapack recipes of type `jonacraft_industry:milling`, synchronised to clients by the game like any recipe. A pack maker adds `data/<namespace>/recipe/<name>.json`: `{"type": "jonacraft_industry:milling", "ingredient": {"item": "..."} or {"tag": "..."}, "result": {"id": "...", "count": n}, "work": ticks (default 40), "secondary": {"id": "...", "count": n}, "secondary_chance": 0..1 (default 1)}`. `secondary` is optional. Entries for items of mods that may be absent carry `"fabric:load_conditions": [{"condition": "fabric:registry_contains", "registry": "minecraft:item", "values": ["mod:item"]}]` and are skipped silently. If two recipes claim the same item, the one with the alphabetically first id wins. Results are stored as id and count only (no components). `/reload` takes effect within five seconds. 41 recipes ship: raw iron/copper/gold to 2 concentrate (smelts and blasts to the ingot), wheat to flour (2 flour craft 1 bread), bone and bone block to bone meal, cobblestone to gravel, gravel to sand with 25 % flint, sandstone to sand, sugar cane, blaze rod, glowstone, quartz block, clay, snow block, bricks, amethyst block, prismarine, any wool to string, beetroot and all 19 vanilla dye flowers to dye with a bonus, and one optional entry for `jonacraft_terra:fallen_maple_leaves`. Deliberately left out: ore blocks (would stack with Fortune) and coal dust (no use yet).
- By-product slot (third slot, take-only). The roll is `MillState.roll(seed, index)`, a pure function; the seed comes from the block position, the index counts the rolls made, both are saved. Conservation: each completed operation removes one input item and adds exactly the output batch; by-products come only from rolls; work pauses while the output batch or a possible by-product would not fit.
- Automation without redstone: the block entity is a `WorldlyContainer` whose slots are a view of the conserved `MillState`. Vanilla hoppers use it directly; Fabric's `ItemStorage.SIDED` reaches it through its built-in fallback for container block entities, so pipes of other mods work too. Bottom face: extracts output and by-product. Every other face: inserts millable items into the input. Take-only slots accept an item back only as the return of something just taken (a hopper whose target was full, an aborted transfer).
- Power: shafts on the left and right face (the axis across the front) fill the same rotation store as the crank, with the same bound. Delivered power raises the speed: one work step per tick for each full rotation unit per tick, capped at 4 (`MillState.speedFor`). A water wheel with one flowing position grinds at 1x, with three or four at 2x; two strong wheels on one line reach 4x. The screen's rotation gauge tooltip shows the arriving power and the speed.
- Saved data: schema 2 adds `extraId`, `extraCount`, `seed`, `rolls`. Schema 1 data loads unchanged (the new fields start empty, the seed is derived from the position); tested in the self-test and on a server with a mill placed with schema 1 data.

Intentionally not there: redstone interaction of any kind (no comparator output, no redstone control), heat and wear, gear ratios and rotation direction (all power is unsigned), torque as a separate quantity from speed, and a persistent network graph. The Core capability `mill_recipes` still publishes only the small built-in table; the recipes a world actually uses are the datapack ones.

Verification of this state: `:industry:check` (self-test, 1.3 million checks, including randomized conservation of the network split and of hopper-style insert/extract/return during processing) and a headless dedicated server run: water wheel, three shafts and a mill built with `setblock`; 4 raw iron became 8 concentrate without cranking; removing the middle shaft stopped the mill and replacing it resumed it; a hopper above fed 16 raw copper and a hopper below collected exactly 32 copper concentrate with no item entity left over; contents survived a restart. In that playerless run vanilla water did not spread by itself in the force-loaded chunk, so the flowing water under the wheel was placed as `water[level=1..3]`. Not verified: everything visual (models, textures, animation, screen), which needs a client.

## Development prototype: saw bench and the shared processing machine
Added after the section above; where the two differ, this one is current (the saw bench exists now).

Shared base: the hand mill's block entity, menu and screen are now `ProcessingBlockEntity`, `ProcessingMenu` and `client/ProcessingScreen`, parameterised by a `Machine` (name, recipe family, sound). `ProcessingBlock` holds the interaction rule, facing and shaft faces; `HandMillBlock` and `SawBenchBlock` only add their shape. A further one-input machine needs: a `MachineRecipe.Kind`, a `Machine`, a block subclass, a rotor model with an aim function for `RotatingPartRenderer`, the language keys `<category>.jonacraft_industry.<name>.*` and `textures/gui/container/<name>.png`. Both machines share `MillState` (saved schema 2), so everything said about the mill's slots, by-product rolls, hopper faces (top and sides insert, bottom extracts), shaft faces (left and right), power-to-speed rule, persistence and conservation holds for the saw bench unchanged. The block entity ids `hand_mill` and `saw_bench` and the saved `Mill` tag are unchanged, so existing mills load as before.

Saw bench (`jonacraft_industry:saw_bench`, crafted from planks, an iron ingot, logs and a shaft): recipe type `jonacraft_industry:sawing`, same JSON schema as milling. 55 recipes ship: every vanilla log, wood, stripped log and stripped wood (stems and hyphae for the nether woods) gives 6 planks of its kind (crafting gives 4), bamboo blocks give 3 bamboo planks (crafting gives 2), any plank gives 3 sticks (crafting gives 2 per plank), and guarded optional entries do the same for Terra's maple, redwood and larch. Each log has a 50 % chance of one `jonacraft_industry:sawdust` in the by-product slot; four sawdust craft one paper. Sound: `AXE_STRIP`, at most every 30 ticks while cutting. The blade (four thin steel squares turned against each other, on an arbor across the bench) is the rotor; it turns whenever the bench holds rotation, at three times the millstone's speed. The outline is the bench without the blade. The saw bench screen currently uses a copy of the mill's panel artwork.

Milling additions: guarded optional recipes for Terra's `gentian` (blue dye), `edelweiss` (white), `alpine_aster` (purple) and `mountain_heather` (pink), 2 dye each like the vanilla small flowers.

Verification: `:industry:check` (1.32 million checks) and a headless server run with all modules: water wheel, three shafts, saw bench, a hopper above with 16 oak logs and a hopper below. Result: 96 oak planks and 10 sawdust in the lower hopper, bench empty, 16 rolls made, no item entity at the rig; 2 maple logs gave 12 maple planks and 4 oak planks gave 12 sticks through the same hoppers; a mill took gentian from a hopper and refused dirt; an idle bench with input, output, by-product and progress read back identically after a restart; no errors logged.

To check in a client, because no client was run: all models, textures and animations; the blade passing through the table slot at every angle and facing; the screens; sounds. And one gameplay point: on the playerless test server vanilla water did not spread by itself in the force-loaded chunk, so the flowing water under the wheel was placed directly as `water[level=1..3]`. That a wheel is driven by water that flowed there naturally has therefore not been observed and should be tried first.
