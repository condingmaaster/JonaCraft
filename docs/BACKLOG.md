# Development backlog

Planning backlog. Items are not marked done until validated. The masterplan and foundation are authoritative.

## Priority 0 — planning and compatibility
| ID | Deliverable | Acceptance |
|---|---|---|
| P-01 | Technical platform decision | Compare Fabric/NeoForge against target libraries, APIs, mod compatibility, build smoke tests and reference performance; record evidence and pin versions |
| P-02 | Core architecture | Module boundaries, interfaces, registry naming, persistence/config and scheduler contracts documented |
| P-03 | World generation design | Deterministic terrain, regional climate, drainage, biome and structure catalog, workload limits and visual seed tests |
| P-04 | Creature intelligence design | Needs, utility scoring, memory, population, tiered update policy, AI test scenarios and budgets |
| P-05 | Industry/automation design | Resource taxonomy, progression DAG, energy and machine models, recipe rules, computer sandbox, robotics |
| P-06 | Art direction and asset production | Original style guide, palette, 32/64 rules, texture/model naming and asset provenance, render optimization |
| P-07 | Character and survival design | Player progression, quests, equipment, magic/technology synergy, balancing and accessible UI |
| P-08 | Integrated test & release plan | Reproducible benchmarks, automated tests, packaging and install instructions |
| P-09 | Review open decisions | Collect user-critical unresolved choices, propose reversible defaults, check against all 60 requirements |

## Priority 1 — 0.0.1 foundation (in progress)
| ID | Deliverable | Acceptance |
|---|---|---|
| F-01 | Build root and dependency versions | Clean clone builds using wrapper/JDK; no global dev setup needed |
| F-02 | Core and sample module | Launches and registers independently with correct metadata |
| F-03 | Configuration, persistence | Defaults, invalid input, versioned data save/reload and migrations tested |
| F-04 | Scheduler and performance metrics | Bounded queues, priorities, fairness, stale work cancellation, per-module timing |
| F-05 | CI | Compile/tests, artifacts generated and versioned, failure visible |
| F-06 | Compatibility | Fabric API, selected GeckoLib and optional optimization mods tested |
| F-07 | Verification | Reference baseline, at least one smoke-tested local build; limitations documented |

## Priority 2 — first vertical slice
| ID | Deliverable | Acceptance |
|---|---|---|
| V-01 | Terrain suite | Test seeds show seamless generated mountain-valley region with navigable slopes |
| V-02 | Forest biome | Species-appropriate tree distributions, texture variants and placements |
| V-03 | Atmosphere | One performant weather/wind effect with quality toggle |
| V-04 | Animal | One existing or original animal with needs, bounded decisions, memory, animations and save/reload |
| V-05 | Machine | One mechanical production machine with inventory and basic energy/rotation contract |
| V-06 | In-game guide | Shows how to find the test biome, interact with animal and use machine |
| V-07 | Integration | Repeat playthrough, save/load, benchmarks and regression tests pass provisional gates |

## Priority 3 — content production
Order set by the owner on 2026-12-19: the interface module (own menus, HUD and inventory replacing vanilla entirely) comes as nearly the last step, after the gameplay modules that add displays. Until then every new display (for example thirst and temperature) stays plain and functional, drawn by one small replaceable class.

Scale only after vertical slice is validated: Terra biomes/geology, full graphics overhaul, wildlife species and ecology, industrial progression, automation, skill trees/magic, survival and UI. Add or refine backlog tasks in the corresponding design document and preserve acceptance criteria.

## Working rules
- Choose the next highest-priority incomplete task; read current files and CI first.
- Keep scope and constraints unchanged; document open design decisions instead of silently shifting project requirements.
- Commit substantive coherent artifacts, verify writes, report exact paths and outstanding issues. Avoid duplicating files or marking speculative work as tested.
- Implementation was explicitly authorized on 2026-12-18. Preserve design constraints; do not mark acceptance gates done until verified. See DEVELOPMENT_STATUS for observed results.


## Owner wishes from the live test on 2026-12-19/20 (status as of 2026-12-20, 01:00 local)
Kept here so nothing gets lost between shifts. "Built" means merged into the integration branch with a green build; none of it is accepted by the owner until he has seen it in a client.

| Wish | Status |
|---|---|
| Combat moves that feel different: hip throw landing behind the player, tackle, stumbling kick, heavy attack; visible reactions and animations; keys that do not collide with voice chat | built; bug-hunt findings (15) waiting for a worker; adviser acceptance open |
| Screw press reachable with one wheel; wheel and machines explain their power; "momentum" instead of "rotation x/60"; creative motor for testing | built; bug hunt running |
| A belt line must not eat the power: one wheel drives a whole line | built (flat 1 power per line of up to 64 belts) |
| Belt corner piece with a real curve | in work |
| Ratio gearbox (reduction gear, 2:1, trades speed for force) | planned by the adviser; in work after the corner piece |
| Oil lamp carried in the hand, giving light | in work |
| Mod Menu with an own JonaCraft settings page (profile, sound sliders, main switches) | Mod Menu installed locally; settings page planned by the adviser, not started |
| Chunk generation on several cores | measured: already multi-threaded; C2ME installed locally at the owner's word; cheaper Highlands decoration still open |
| About 30 FPS in the Highlands | open; a scan found no single cause; needs measurements in the owner's client |
| Survival basics (thirst, temperature, food variety, rest) | built, default preset Gentle; polish list open (mixins must not block startup, doc mismatches, cauldron) |
| Animal needs visible (drinking at streams, sleeping, home range) | in work |
| Press cake with more uses (deer and chickens, weak fuel, animal feed bread) | proposed to the owner, not started |
| Flat floor coverings flush with the floor | built on 2026-12-18 (BUILDING.md section 6); confirmed by the owner for laminate on stone |
| Flush coverings on many more blocks (grass, dirt variants, sand, gravel, clay, glass, netherrack; slabs and stairs if feasible), allowed blocks as a data pack tag | queued, next free worker |
| Running hand mill as a turntable that carries and turns mobs and players (the owner liked the accidental skeleton spin) | queued for the industry worker after the corner piece and the gear |
| Customisable inventory: slots from bags, belt and clothing instead of a fixed 36, free quick bar, sorting; more real-life features and character freedom | design draft `docs/design/INVENTORY.md` first, not started |
| Animals in combat must not get voices they do not have (a skeleton was heard growling) | being checked by the combat worker |
| Combat moves against players (multiplayer): today off (`pvp.enabled=false`); wanted later: follows the server's PvP rule, a thrown or grabbed player can break free (jump, move or counter-grab within 1.5 s), no forced camera, protection against being locked down, creative and spectator never targets | draft only, not started; single-player comes first |
| Interface replacing vanilla completely | by the owner's order nearly the last step |
| Voice chat module buildable in the cloud | blocked: upstream API is All Rights Reserved; stubs kept local, not published |
