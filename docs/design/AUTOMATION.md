# Automation — storage, programmable computers and autonomous robots
Status: proposed design, not implemented. Companion to INDUSTRY. No vehicles, external execution or real computer access.

## Player experience
Begin with simple mechanical transport, physical storage and switches. Later connect inventories to storage networks, program in-game computers, dispatch tasks and operate automated agriculture or production. Players may choose built-in controller rules instead of coding. Build plans, resource budgets and job troubleshooting must be visible. All systems run offline, singleplayer integrated server. Robots are bounded creatures/devices, not human NPCs.

## Storage architecture
Physical containers retain actual item stacks and typed serializable payloads. Storage network maintains indexed count summaries and access capabilities; it is not a second copy of item inventories. Storage disks, if added, are bounded virtual containers with unique persistent IDs and enforce byte/type/count capacity. Use canonical stack identity including item ID and relevant data components; never collapse enchanted/damaged/named incompatible stacks. Index invalidates on inventory change, network topology revision or chunk unload. No whole-network inventory scan each tick.
- Physical: chests/crates, filtered inserters, conveyors and buffer inventories. Adjacent transfers with configurable throughput and direction.
- Digital: terminals, storage controllers, buses, access ports, pattern registry and order system. Terminals show paged snapshots sorted by item/quantity; authoritative server validates withdrawal, insertion and filtering.
- Topology: stable component identifiers, versioned membership, bounded rebuild queue. A storage network cannot access unloaded providers by default. Display offline capacity separately, never create item copies from summaries. Splits/merges invalidate reservations.
- Storage add/remove is simulate -> reserve -> commit/cancel with matching revision. Any player/inserter mutation either changes revision or respects active reservations. Prevent double extraction across terminals and concurrent machine jobs. On failure release reservation and retry with finite backoff. Partial moves are explicit; no negative counts, item voiding or silent duplication. Persist authoritative inventories, rebuild derived indices on load.

## Production order planner
Order states: queued, planning, waiting_resources, waiting_capacity, running, completed, failed, canceled. Each order has stable ID, requested recipe/output/quantity, remaining amount, ownership/access, parent/child IDs, reservations and failure reasons.
1. Validate order, quantity and permissions; expand recipe dependencies via bounded directed graph. Prefer known efficient route with stable tie-break; detect cycles (e.g. reversible conversions) and missing resources. Never recursively expand unlimited jobs.
2. Reserve material quantities and machine capacity in small batches. Use transaction IDs and stable lock ordering; release stale reservations on topology or job revision changes.
3. Dispatch steps only when dependencies committed; enforce maximum active jobs and fair player/order scheduling. Output terminal can be assigned; if full, stop/hold in explicit buffer.
4. Update counts based on committed outputs, not predicted yields. Handle imperfect/yield-random recipes as declared ranges or plan conservatively.
5. On reload reconcile authoritative reservations, inventories and machine job IDs, then resume/cancel safely. Job cancellation returns unconsumed reserved inputs; consumed work not magically reversed.
Give readable explanations: missing 12 copper plates, no powered crusher, output full, network disconnected, or job blocked by unavailable recipe. GUI includes recipe tree and estimated resource bill, clearly predictions.

## Virtual computer
Goal: programmable in-game computer with script language inspired by simple Python-like control syntax, not native Python/JVM execution. Prototype language: integer/fixed-point math, variables, arrays/tables with caps, conditionals, bounded functions, loops, sleep/yield, device API calls, events and logging. Parse into validated bytecode for a tiny interpreter or equivalent sandboxed state machine. Do not expose Java reflection, native code, arbitrary file paths, sockets, real shell, process execution, host JVM objects or unrestricted class loading. No remote downloads or internet requests. In-game virtual files are scoped to a computer/world and have quota/permissions.
ComputerDefinition: CPU instruction budget, RAM, virtual storage size, supported peripherals, energy use, client display limits.
ComputerState: version, computer ID, owner/access, program hash/version, files, bounded VM memory/state or restart policy, peripheral bindings, errors and sleep state.
- Compile time: max source length, AST depth and bytecode length; reject invalid instructions and unsupported imports. Validate jump targets; cap integer operations, string sizes and stack depth. No arbitrary host eval.
- Runtime: deterministic instruction/fuel budget per tick/computer and global budget, bounded allocation and event queue, max output per interval. Infinite loops consume budget and yield; repeated quota violations suspend with readable diagnostics. Long sleeps use game time rather than thread sleep. Avoid one operating-system thread per computer.
- Device APIs asynchronous intents (e.g. machine.status, machine.setEnabled, inventory.find, orders.request, sensors.read, robot.submit). Return bounded data snapshots with stable identifiers. Mutating API validates access, capabilities, quantities and rate limits on owning thread. No direct world reference or host objects. User-programmed devices cannot bypass resource costs or loaded-chunk constraints.
- Persistence policy for first version: retain program, virtual disk, settings, and explicit checkpoint data; restart VM at safe entry point on reload unless validated VM-state serialization exists. External job IDs are stable/idempotent so restarted programs do not resubmit duplicate jobs. Later save interpreter state with schema/version compatibility.
- Screen rendering: capped character grid or small pixel buffer updated when dirty at bounded rate; no full-resolution per-computer framebuffer each frame. In-world terminal models simple at distance.
- Energy: computers draw game power; low power suspends program execution safely. On recharge resumes/checkpoints according to versioned rules; diagnostics available.

### Script examples (design sketch, not running code)
```
while true:
    if inventory.count("industry:iron_plate") < 64:
        orders.ensure("plate-stock", "industry:iron_plate", 128)
    if machine.state("crusher").wear > 85:
        machine.set_enabled("crusher", false)
        log("crusher needs service")
    sleep(20)
```
orders.ensure uses a stable order key rather than blindly submitting every loop. No real-world computer or device access.

## Autonomous robots
Robot profile: id, energy buffer, cargo slots, locomotion limits, task capabilities, tool state, controller/network connection, home dock. Persist stable ID, current job/reservations, inventory, battery and wear. One robot is an entity/device with capped simulation cost, not a player automation agent.
Robot jobs: mine approved blocks, gather items, transport cargo, place approved blueprint blocks, plant/harvest crops, inspect machinery, deliver maintenance kits. Initial jobs: transfer items between two known loaded endpoints and return to dock. Mining/building later, after block safety and inventory accounting gates.
State machine:
IDLE -> CLAIM_JOB -> PLAN -> NAVIGATE -> VALIDATE_TARGET -> EXECUTE -> REPORT -> RETURN/CHARGE -> IDLE; failures -> RETRY_BACKOFF or BLOCKED.
- Job targets are in a configured work region anchored to controller. Limited per-job reach, loaded chunks only. Paths share Wildlife/Core scheduler where appropriate but do not require Wildlife. No forced loading; suspend/return when target unloads.
- Reserve destination capacity and required cargo before departure; target may change, validate again immediately before operation. Atomic transfer at endpoints; cargo remains real inventory. If path fails, back off and release reservation after timeout.
- Mining/building obey permissions, explicit region/job and material/tool/energy costs. Never modify arbitrary nearby blocks. A conservative non-destructive default disallows replacing nonreplaceable blocks; user-defined explicit jobs may break allowed blocks with clear impact, protected/essential areas excluded. No autonomous irreversible large-scale terrain edits without an approved plan. Prevent item duplication using block break/drop and inventory commit ordering and recovery.
- Blueprint consists of stable relative coordinates, block states and material bill; cap plan size and batch execution. Preview placement and conflict count. Skip or report obstacles rather than silently deleting structures.
- Recharge requires compatible energy interface/dock; no free generated energy. Low battery cancels nonessential jobs and returns home if safe.
- Jobs deterministic priority + fair queue; cap simultaneous jobs/robots/paths/work zone. Groups don't repeatedly claim same job. A controller health/status screen displays alive/blocked/charging and reasons. Animation from logical job/movement state, no separate physics per robot.

## Industrial agriculture
Controller manages bounded plots explicitly marked by player, reads crop age/moisture and storage state, queues harvesting and planting jobs. Require appropriate seed, tool, energy and output capacity. Use event/dirty region plus sparse scheduled checks rather than scanning every crop each tick. Season and water affect output using authoritative world data. Greenhouse machinery may modify suitable plot conditions in-game but cannot bypass resource/energy costs. Access rules and user-configurable plot boundaries; no automatic griefing of natural or unassigned farms.

## Data and networking
Interfaces consume Industry capabilities plus Core scheduler/persistence. Stable IDs and versions for controllers, jobs, ports and devices; client terminal receives paged summaries; server validates changes. No circular dependency: Industry can work without Automation. Storage, recipe planner and robot modules expose separate settings/features. Shared immutable snapshots, revision checks and bounded work queues. Save world data atomically where possible; recovery must preserve inventories first. Tests cover partial save and corrupt job record. No leaking user-created scripts into public repository unless explicitly shared.

## Performance
Combined Industry/Automation initial average simulation aspiration ~2 ms per tick in representative workload, calibrate after baseline. Separate quotas: VM instructions, robot paths, inventory queries, graph recomputation, production expansions and job mutations. Coalesce sensor updates, pause idle VMs unless events/timers due, stagger robot updates, maintain indexed storage revisions. Use worker threads only for pure snapshots; validate result ownership/revision on apply. Diagnostics: active VMs, instructions/tick, fault counters, event queues, job backlog, reservations, item index invalidations, robot path requests and p95 component time. Stress tests: 250/1000 network nodes, 10/50 active VMs, 10/50 robots as exploratory loads rather than guaranteed support; representative target chosen after benchmark. No unbounded catch-up when chunks load.

## Acceptance criteria
- Two terminals/inserters concurrently attempt withdrawal; deterministic valid result, no duplication/negative counts. Full storage blocks insertion safely. Unload/split/merge/reload preserves authoritative stacks.
- Recipe planner terminates on cycles, missing resources, huge quantities and cancellation; valid multi-step order produces exact expected outputs, one reservation consumed once.
- VM rejects invalid opcodes, jump targets, excessive memory, attempted host API, malformed source; infinite loop yields or suspends without holding tick. Malicious/unbounded programs cannot access real files, commands or the internet. Power loss and restart cannot duplicate orders.
- Robot transfer completes one consistent job, returns/recharges, preserves cargo on unload and restart, handles broken endpoint/path/battery without unbounded retry. No unauthorized or out-of-region block edits.
- Agriculture harvest/plant only assigned plots, respects seeds/capacity and season, survives reload without duplication.
- Build stage: physical item transfer, then digital index, then interpreter with a read-only sensor, then one validated write API, then robot transfer jobs. Add more only after conservation and quotas pass.
- Test optional dependency combinations, save migrations, 60-minute integrated soak and reference frame/tick measurements. No claims of implementation or tested performance until evidence exists.

## Open choices
Language syntax (Python-like vs Lua-like or compact custom DSL), first robot form factor, recipe planner batch size/priority UX, storage disk capacities, allowed blueprint edit policy. Provisional recommendation: simple custom sandboxed DSL, small ground robot, bounded batches, conservative blueprint placement, no host access, and sufficient built-in controller presets for non-programmers.

## Development prototype: programmable controller (solo shift 2026-12-23)
First slice of "Virtual computer": module `automation` (mod id `jonacraft_automation`), one block, `controller`, and the sandboxed script language it runs (`logic/Script`).
- **Programming:** use a book and quill (or a written book) on the block; the pages are joined into one script, compiled, and refused with a line number if wrong (the old script keeps running). Empty-hand use shows the steps used by the last run, the error if any and up to four log lines.
- **Running:** every 10 ticks one scan of the script from top to bottom, like a PLC cycle. Persistent variables start with `$` (at most 16, saved with the block); others live for one run.
- **Language:** integers only (saturating at 1,000,000), `let`/assignment, `if ... then ... else ... end`, `while ... do ... end`, `out(dir, 0..15)` redstone output per side, `move(from, to, "item", n)` between the containers next to the block (at most 64 per call, 128 per run), `log(...)`, and the functions `in(dir)`, `count(dir, "item")`, `time()`, `rain()`, `abs`, `min`, `max`; directions are north, south, east, west, up, down; operators `+ - * / %`, comparisons, `and or not`; comments with `#` or `//`.
- **Sandbox:** no file, network, reflection or class access (the language has none of it), at most 6000 characters and 200 lines, blocks nested at most 12 deep, expressions at most 40 deep, 400 steps per run (every statement and every expression node costs one), division by zero ends the run with an error, a thrown host error is caught. A step budget, not a timer, so behaviour is the same on every machine.
- **Evidence:** `AutomationSelfTest` (30090 checks: operator rules, persistence, limits, 20 malformed sources with their lines, and 30000 random or mutated sources that must end in a compile error or a bounded run); two gametests: a book and quill programs a controller through the real block use, a lever on its east side lights a lamp on its north side through its redstone output, and wheat moves from the chest below to the chest above in batches of 8; a bad script is refused and the old one stays.
- **Not done:** a screen to edit scripts (a book is the editor until the interface module exists), a script library or example book, wiring to the electric network (energy readings), robots, storage network, production orders, per-player permissions, a second controller reading the first (they can only talk through redstone), and any look in a client.
