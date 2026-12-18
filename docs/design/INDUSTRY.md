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
