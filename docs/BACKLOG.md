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

