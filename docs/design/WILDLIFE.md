# Wildlife — creature intelligence and ecology
Status: proposed design; not implemented. Masterplan constraints apply. Initial release excludes human NPC simulation and horror. Existing villagers remain functional.

## Experience
Creatures have recognizable behavior and independent lives, not merely random movement. A wolf searches for food and water, remembers a player, protects its group, takes shelter when exhausted, and chooses flight over unwinnable combat. Animals are not human NPCs. Neither cloud AI nor a language model is required. Wild animals remain compatible with familiar survival mechanics and can be configured independently. Provide opt-out for sensitive simulation features such as natural predation; no gore.

## Architecture
Keep existing navigation, entity lifecycle and combat integration where appropriate. Replace behavior goals incrementally and prevent duplicate or conflicting Vanilla goals. Species registry declares needs, perception ranges, diet, temperament distributions, group style, habitat, reproduction, animation sets and movement capabilities. Use shared decision logic instead of one independently implemented brain per species. Only species-specific strategies handle exceptional locomotion, hunting and reproduction.
```
SpeciesProfile -> IndividualState -> PerceptionSnapshot
                 -> MemoryStore / GroupContext
                 -> UtilitySelector -> ActionController
                 -> Navigation / Interaction / Animation
```
Authoritative server state; animation is client presentation derived from action and movement signals. Never use client animation as authoritative combat timing.

## Individual state
| Data | Provisional representation |
|---|---|
| Identity | Persistent UUID and species resource ID |
| Needs | bounded floats: hunger, thirst, fatigue, fear (0..1) |
| Personality | bounded immutable traits: curiosity, courage, sociability, territoriality |
| Health/life | vanilla health, age/life stage, reproduction cooldown |
| Affiliation | group ID, rank, optional trusted player identifiers |
| Memory | typed, bounded records with timestamp, confidence, coordinate/entity reference |
| Behavior | current action, phase, target, timeout/cooldown; reset unsafe transient states on reload |

Persist schema version. Store stable identity, needs, personality, memories and group membership; never serialize a live entity/pathfinder object. Sanitize NaN/out-of-range values and unknown IDs. Suggested cap: 32 recent and 16 durable memory records, 16 relationship entries per creature with importance-based eviction. Memory confidence decays using game time; some durable learned associations decay more slowly. Coordinates are dimension-local and used only when valid. No infinite player tracking.

## Needs and perceptions
Update needs using elapsed game ticks, species rates, current activity, biome/season assumptions and resource availability. Clamp values. Fatigue increases during movement, fear arises from observed threat and decays; hunger/thirst decrease through valid interactions. Add game-configurable rates; do not make busy unobserved animals deterministically die because of statistical catch-up alone.
Perception is budgeted: spatial index or bounded nearby query, directional distance/line-of-sight for critical targets, event-driven sound cues, limited sampled block searches. Use cached known feeding locations and home areas. Avoid scanning every block within a radius per tick. Threat events interrupt low-priority actions; uncertainty decays.

## Decision system
Utility AI with action preconditions and finite state machines; bounded planning for multi-step goals. Avoid expensive unconstrained GOAP. Example score (illustrative, tune through tests):
```
utility(action) =
  needPressure * urgency * speciesPreference * personalityModifier
  + contextualBenefit + groupBenefit
  - travelCost - threatCost - switchingPenalty
```
Apply feasibility gates first (target exists, reachable knowledge, valid actor, cooldown, resource). Emergency threats and imminent drowning override ordinary utilities with priority rules. Example actions: forage, drink, rest, seek shelter, investigate, socialize, guard, hunt, flee, defend, reproduce, build nest. Keep current action until completed, blocked, emergency preemption or meaningful score improvement; prevent per-tick oscillation. Every action has timeout, retry budget and failure memory. Use wall-clock profiling to calibrate operation budgets, deterministic game state for decisions.

### Example action: Drink
1. Trigger from thirst and no immediate threat.
2. Select a nearby valid water source or remembered location; bounded candidate search.
3. Request path via central queue; choose another candidate if unreachable, then cooldown.
4. Approach, validate water is still present and access safe, enter drinking animation.
5. Apply need reduction server-side after animation-independent action duration; record location and set action complete.
Failure if source invalid, path blocked, threat detected, timeout or target unloaded; cancel appropriately.
### Example action: Hunt
Predators prefer suitable prey based on species, size, health, distance, group support and hunger. Observe and stalk using bounded states (locate, approach, pursue, attack, disengage); no endless chasing across chunks. Prey may flee or bunch together. Hunting is ordinary game combat with no gore and optional difficulty settings. Predation rates capped; ecosystem recovers via habitat support and controlled spawn/reproduction.

## Social behavior, group leadership and trust
Group state maintained by region/world manager using member IDs, leader ID, home territory, recent shared threats and goals. Leader election after inactivity/death uses species-specific priority (maturity, courage, health) and stable tie-break; no rapid rank churn. Group members may share coarse locations, never full memory copies. Keep maximum membership configurable. Leader proposes group goal; individual needs and emergency overrides remain valid. Prevent group pathfinding floods through staggered requests, leader route hints and local avoidance.
Individual trust associations respond to explicit interaction (feeding, safe proximity, injury). Positive interactions raise trust with cooldown/diminishing returns; harm reduces it. Never assume trust equals taming. Keep vanilla owner/tame state separate and compatible. Trust influences approach, flight and assistance only for eligible species.

## Home building
Nests and simple dens are bounded templates assembled from allowed materials in loaded chunks; entities select a stable candidate anchor and perform incremental actions. Place only on replaceable natural blocks, not inventories, claimed/protected areas, player structures or occupied space. Use conservative replaceable-tag rules and configurable max mutations per day. Where ownership cannot be reliably determined, do not modify existing blocks; place non-destructive nest props instead. Record home coordinates and construction progress. No uncontrolled terrain alteration.

## Simulation tiers and budgets
Provisional distances within active simulation radius:
| Tier | Distance | Decision frequency |
|---|---|---|
| Active | 0–16 blocks | every 5–10 ticks (emergency events immediate) |
| Near | 16–48 | every 10–20 ticks |
| Far | 48–96 | every 20–60 ticks |
| Summary | beyond active region | no precise pathfinding; coarse population events only |
Animation interpolation may run every rendered frame, but logical decisions are separate. Update tiers from player position with hysteresis and deterministic scheduling offsets. Per-tick caps for pathfinding requests and expensive sensing (start conservatively, e.g. 4–8 new path jobs per tick; profile). Reuse cached paths only with valid targets/terrain. No unbounded global list scans, no forced chunk loads. Avoid starving animals under load: fair queue, fallback idle/safe behavior, bounded retry and emergency priority. Initial target custom Wildlife work ~3ms mean per tick in representative active scene; test and revise.
Unloaded territory summary tracks species population ranges, habitat carrying capacity and elapsed epoch. Apply bounded catch-up when loaded; never simultaneously count a persisted animal and generated replacement as the same individual. Existing saved entities take precedence. Prevent spawn bursts and cross-border duplicate groups with stable region IDs and deterministic event accounting. Do not materialize more than cap or spawn in player view without safe placement.

## Animation
Shared state graph: idle, walk, run, turn, eat, drink, sleep, threat, attack, injured, swim, social, build. Species-specific skeleton, blend transitions, animation cues and event metadata. Use GeckoLib if compatibility prototype passes, otherwise evaluate simpler models. Far animation may use lower detail or rate; prevent animation changes from affecting hit timing. Original meshes/textures; no third-party asset copying. Validate bounding boxes and collision separate from visual bone positions.

## Species vertical slice and scaling
First animal: wolf (existing entity integration), with forage/drink/rest/flee, memory of food/water and player interaction, trust, and idle/movement/drink/rest animations. Second: deer as original neutral herd creature; later introduce controlled predator-prey interaction. Then add grouped hunting, shelters and region ecology. Extend Vanilla animals and hostile mob combat with explicit adapters and regression tests (taming, breeding, farming, redstone-triggered vanilla behavior where applicable). New species candidates: bear, fox variants, wild boar, lynx, mountain goat, eagle, raven, owl, otter, beaver, shark, peaceful miniature dragons and crystal creatures. Fantasy species remain neutral/peaceful unless attacked.

## Diagnostics and configuration
Display per-creature current action and reason, needs, memory counts, group ID/rank, decision age (debug only). Overlay global counts by tier, queued paths, failures, cache hits, action switches, average decision cost, p95 time. Log sampled events, avoid per-tick logs. Configurable AI rewrite, predation, nest building, memory caps, species population caps, difficulty and diagnostic visibility. World rules are authoritative; client model quality independent.

## Acceptance criteria
- Fixed-seed, injected perception unit tests: hungry safe animal seeks food; thirst overrides low hunger; fear triggers flee; unreachable target leads to controlled retry; rest reduces fatigue; no rapid action oscillations.
- Save/reload preserves identity, needs, trust, durable memories and group membership; invalid data sanitized; active path canceled.
- Group leadership loss leads to stable replacement; group split/merge does not duplicate members; emergency flight works independently.
- Predator cannot endlessly pursue unloaded prey; no forced chunk loads, no path request storms; nests never overwrite protected/nonreplaceable blocks.
- Controlled 100-creature test in active region records p95 MSPT, path requests, behavior queue and memory usage; 60-minute soak tests population stability; compare Vanilla baseline with same scene. Target 20 TPS with no growing queues or memory leak. Performance outcome remains unmeasured until reference test.
- Distance tier transitions and reload do not produce duplicate animals, mass deaths, inventory duplication or invisible combat. Visual animations match action state.
- All existing behavior changes are documented; if conflicts with optional optimization mods arise, isolate targeted adapters and validate.

## Open choices
Which species and variants to prioritize after the wolf/deer slice, breeding difficulty, exact population caps, trust milestones/rewards, whether non-destructive den construction should be default. Proposed initial defaults: ordinary survival-compatible breeding, bounded group sizes, non-destructive nests, predation on but configurable, no lore-heavy fantasy creatures until the ecology baseline passes.

## Development prototype: wolf entity adapter
`wildlife/` is now a Fabric mod (`jonacraft_wildlife`, 0.1.0-alpha.1). On entity load every vanilla wolf receives one extra goal (`entity/WildWolfGoal`, priority 6, via an access widener for `Mob.goalSelector`) that only activates for wild wolves: untamed, adult, not leashed and without an attack target. Tamed wolves keep vanilla behaviour. Every 10 ticks (staggered by entity id) the goal updates needs from elapsed game time, builds a bounded perception (nearest player within 10 blocks as distance-scaled threat unless sneaking, spectating or holding a bone/wolf food; nearest dropped wolf-food item within 8 blocks; at most 6 sampled columns for surface water; rest spot = no threat, on ground, not in water) and lets the pure `UtilitySelector` choose. FORAGE walks to the item and eats one; DRINK walks to the water and stays about 3 s; REST stands still in the sitting pose; FLEE runs away from the last seen threat; IDLE leaves vanilla strolling alone. Path failures and vanished targets are reported as BLOCKED. Personality and starting needs derive deterministically from the wolf UUID.
Observe in game (permission level 2): `/jonacraft_wildlife inspect` prints action, reason, needs and memory counts of the nearest wild wolf within 32 blocks; `/jonacraft_wildlife debug true|false` shows the current action as a name tag prefixed `[jc-wildlife] ` (only unnamed wolves; player-given names are never replaced; switched off or after a restart the tags are removed again). Dropping meat near a wolf or approaching without sneaking triggers visible behaviour.
Limits: no persistence (needs, memory and selector restart fresh after reload), no groups, trust, hunting integration, custom animations or simulation tiers; wild wolves now avoid non-sneaking players, which changes vanilla feel. Compiled and covered by pure self-tests only; never launched in game by the author, so in-game behaviour is unverified.
