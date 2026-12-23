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

## Development prototype: songbird, movement foundation, zombie and skeleton
State after the run of 2026-12-18 (branch `agent/wildlife-birds-deer`). Deer, woodpecker, owl and raven are **not** implemented as entities; only their pure tuning exists (see "Prepared, not applied").

### Songbird (`jonacraft_wildlife:songbird`)
- One entity class (`entity/BirdEntity`) driven by the pure state machine `BirdLogic`: FLYING to a perch, PERCHED, SINGING (plays `jonacraft_atmosphere:emitter.songbird` from its own position by id, unregistered variable-range event, so nothing happens without the atmosphere mod), ROOSTING at night and in rain, FLEEING from non-sneaking players inside 5 blocks (2.5 while roosting). After 10-35 s on a perch it moves to another one.
- Perches are canopy tops (leaves) or log tops found with 8 heightmap samples per search around a saved home position (radius 10, loaded columns only); no volume scans. Flight is steered through the vanilla `FlyingMoveControl` along an "up through open sky, across above the canopy, down" route computed from a few heightmap reads. The vanilla flying path search was tried first and left birds stuck under the foliage (its node budget is too small for canopy detours), so it is not used for flight.
- Category AMBIENT (does not count against the passive-animal cap; shares the ambient cap with bats; MISC is impossible because Fabric rejects biome spawns for MISC). Biome entry in the CREATURE list of `jonacraft_terra:maple_wood`, `old_growth_redwood`, `alpine_meadow` (weight 6, groups of 2-3) so birds arrive with chunk generation; custom placement on leaves, logs or solid ground. Birds persist. Local cap 6 per 24-block neighbourhood: checked in the spawn rule for live spawns, and wild birds beyond the cap remove themselves (stable UUID order, checked every 30 s).
- Original box model (body, head, two-part beak, wings, tail, legs) with flight, perched, singing, roosting and trunk-clinging poses; three texture variants (robin-like, tit-like, sparrow-like) chosen from the UUID. Spawn egg, feather loot (35 %), en_us/de_de.
- Limits: perches are always the top of the canopy, so in tall redwood stands birds sit very high; ground walking and trunk clinging exist in code for the later species but are unused by the songbird; no breeding, no nests; home is fixed at the spawn position.

### Movement foundation (`Locomotion`, `PathBudget`, `entity/SmoothMoveControl`)
- `SmoothMoveControl` replaces the plain vanilla `MoveControl` on wolves, zombies and skeletons (access widener for `Mob.moveControl`; mobs with any other control are left alone). Switched off it is exactly the vanilla control (tamed wolves). Switched on, vanilla still decides the wanted position and jumping; the control only replaces facing and speed: turn rate limited to 18 degrees per tick toward a look-ahead point blended from the next two path nodes, speed ramped (0.06 up / 0.12 down per tick of the speed modifier), eased down over the last 3 blocks of a path and in tight turns, optional slow lateral sway.
- Gaits (`WALK` 0.8, `TROT` 1.15, `SPRINT` 1.6 of the movement attribute; `HOP`/`GLIDE`/`FLAP` for birds) are chosen from action and urgency; the wolf adapter and the songbird use them.
- Simulation tiers ACTIVE (<=16 blocks to the nearest player) / NEAR (<=48) / FAR with 4 blocks of hysteresis; decisions every 10/20/40 ticks, steering every 1/2/4 ticks. Without any player everything is FAR.
- `PathBudget`: at most 6 new path requests per tick for wolf and monster goals, staggered by entity id (urgent requests skip the stagger), 20 refusals in a row make the goal give up and fall back to vanilla behaviour.
- The wolf adapter now uses gait speeds, the budget, the tier interval and the smooth control (wild wolves only).

### Zombie and skeleton (exactly `minecraft:zombie` and `minecraft:skeleton`)
Husk, drowned, zombie villager, zombified piglin, stray, bogged and wither skeleton are not touched by these goals (type check; drowned later got their own goals, see "Drowned and guardian"). One goal each; targeting, attacks, damage, health, equipment, burning and drops are vanilla.
- Zombie (`ZombieGoal`, priority 1): wandering is vanilla but 25 % slower with a slow sway; APPROACH walks to a deterministic spread slot around the target (fan of up to six angles among zombies chasing the same target within 10 blocks) and hands over to the vanilla melee goal inside 3.5 blocks; INVESTIGATE walks to the last seen position or the loudest recent noise for at most 8 s; SEEK_SHADE for a burning zombie without a target (vanilla zombies have no flee-sun goal).
- Skeleton (`SkeletonGoal`, priority 3, above the vanilla bow goal): RETREAT when the target is inside 4.5 blocks, REPOSITION to a sampled spot with a clear line when the target was unseen for 2 s; each move lasts at most 2.5 s and is followed by a 3 s pause in which only the vanilla bow goal acts. Vanilla already strafes and keeps a band while it sees the target; that is not replaced.
- Noise: `WildlifeRuntime.postNoise(level, x, y, z, range, source, uuid)` feeds a per-level `NoiseBuffer` (32 entries, 10 s lifetime, merge within 3 blocks). The only source so far is a player breaking a block (range 16). `PLAYER_SPRINT` is defined but not fed.
- Config `config/jonacraft_wildlife.properties`: `monsters.enabled`, `monsters.zombie`, `monsters.skeleton`, `monsters.hearing`, `monsters.roam` (default true; a key missing from an older file counts as true; unreadable values fall back to true; read at startup). Switched off, no goal is added and the move control is not replaced.
- `/jonacraft_wildlife inspect` reports the nearest wild wolf, bird or affected monster; `debug true|false` also tags affected monsters.

### Hearing, roaming and the skeleton retreat (supersedes the INVESTIGATE, wandering and RETREAT notes above)
- **Hearing** (`MonsterLogic.Hearing`, pure; adapter in `MonsterGoal.listen/actHearing`; switch `monsters.hearing`, default true). A zombie or skeleton **without a target** takes up the loudest noise newer than the last one it reacted to, if its loudness at the monster's head is at least 0.15. Sound passes through blocks: each solid block on the straight line (one ray of at most 24 samples, at most 6 blocks counted) costs 1 block of range. Phases: TURN (15 ticks, faces the sound) -> INVESTIGATE (budgeted path to the noise; if no complete path exists it first walks a partial path that gets clearly nearer, then tries 16 fixed alternative points on rings of 2 and 4 blocks around the noise, 10 ticks apart, 40 ticks after a full failed round) -> SEARCH on arriving within 2 blocks (120 ticks: look around, walk to up to 4 points 3 blocks around the place) -> idle. Every newer noise refreshes the 200-tick interest, moves the target when it is more than 2 blocks away and keeps a search going. While following a sound the monster thinks every 10 ticks whatever its tier. Sound never sets an attack target: a monster with a target ignores noises, and gaining or losing a target is noticed on the same tick. A zombie that loses sight of its target walks to the last seen place and searches there with the same machine. Creative players are investigated but, as in vanilla, never attacked.
- **Roaming** (zombies only, switch `monsters.roam`, default true). With nothing else to do the zombie walks legs of about 10 blocks along an individual heading that swings by up to 60 degrees per leg, pauses 2 to 5 s looking around, bends towards zombies within 12 blocks that are more than 6 blocks from the group centre and away from ones closer than 1.5 blocks (`Locomotion.groupVector`), never picks a spot under open sky by day, turns a quarter when no spot or path is found a dozen times and heads back beyond 24 blocks from where it started. A burning zombie still seeks shade first. While roaming our goal holds the MOVE and LOOK flags, so the vanilla stroll, look-at-player, move-through-village and turtle-egg goals of an idle zombie do not run. Switched off, idle zombies do the vanilla random stroll only (25 % slower).
- **Skeleton retreat**: speed 1.0 (was 1.2), glancing back at the target for 6 of every 30 ticks instead of staring at it. Bug fixed: the vanilla bow goal strafes by writing a sideways input (`xxa` = +-0.5) that nothing resets when our goal interrupts it, so the retreat added a diagonal slide. The input is now cleared when our goal starts and when the retreat path starts.
- Noise sources: block break (range 16), sprinting players (range 10, twice a second), EXTERNAL (voice bridge, test command).
- Commands (permission 2): `noises` lists the unexpired noises within 64 blocks of the executor (kind, position, range, age, source id, loudness at the executor without walls); `noise <range>` posts an EXTERNAL test noise at the executor's position; `trace <ticks>` logs position, real speed, movement heading, body and head yaw and mode of the nearest affected monster every 2 ticks; `inspect` on a monster has a `hearing:` line (what it hears now with loudness, walls and distance, the phase, what it follows, interest left, approach point).

#### Headless server evidence for this section (flat world, roofed dark stone boxes, no player, so every monster is in tier FAR)
- Hearing behind a one-block wall with a doorway 7 blocks to the side, EXTERNAL noise of range 12 posted every 3 s at 14.5 -60 3.5: zombie at 6.5 3.5 `hears=EXTERNAL loudness=0.27 (audible, range 12.0, 1 solid block(s) between, 8.0 blocks away) phase=TURN`, then INVESTIGATE at 9.4 7.8 -> 11.7 10.0 (through the doorway at 10 10..11) -> 14.0 5.3, `mode=SEARCH` 15 s after the first noise; the skeleton went 6.5 6.5 -> 8.9 4.1 (partial path to the wall, `approach=alternative 3`, `alternative 8`) -> 11.1 10.5 -> 16.1 6.6 -> SEARCH. 3 s after the last noise both were back to ROAM/VANILLA with `phase=IDLE`.
- Control with `monsters.hearing=false` (and `monsters.roam=false`): same noises, `hears=EXTERNAL loudness=0.27 (audible ...) phase=IDLE noisesHeard=0`, mode VANILLA throughout; neither monster approached the source.
- Target: two zombies attacking an iron golem kept `mode=APPROACH/VANILLA target=iron_golem ... hears=EXTERNAL loudness=0.59 (audible ...) phase=IDLE`; after the golem was removed they went INVESTIGATE -> SEARCH -> ROAM, and a later noise sent them INVESTIGATE -> SEARCH again.
- Roaming, three zombies in a 31x31 box over 65 s: 6 to 10 legs each, moving in 40 % of the trace samples at 0.078 blocks/tick, body yaw within 2 degrees of the movement heading. With `monsters.roam=false`: vanilla stroll, moving in 27 % of the samples at 0.063 blocks/tick.
- Skeleton retreat from an iron golem 2 blocks away, traced every 2 ticks. Before the fix: up to 0.252 blocks/tick, body on average 44 degrees (up to 103) off the movement heading. After: 0.135 blocks/tick steady (0.075, 0.116, 0.129, 0.133, 0.135 ... then easing to 0), body on average 3 degrees off, head turns from the target to straight ahead within 14 ticks. For comparison the vanilla bow strafe in the same trace moves at about 0.095 blocks/tick.
- Not possible without a player: tiers ACTIVE and NEAR, a monster gaining a player as target while investigating, the voice bridge itself, and everything visual.

### Verified on the headless dev server (no client, no player)
Mods load without errors; songbird can be summoned, flies to a canopy perch, sings (call counter rises), roosts after `time set 18000`, and sings again after a restart; one chunk-generation songbird (`Wild: 1b`) appeared in the 36 force-loaded chunks, within the cap; zombies and the skeleton carry exactly one goal; the ramped speed is visible in `inspect` (0.060 -> 0.750, easing to 0.45 before a stop); a skeleton next to an iron golem entered RETREAT and used one budgeted path; debug tags appear and disappear; with `monsters.zombie=false` a saved zombie is unaffected after the restart while the skeleton still is. Note: a server without players stops ticking entities after 15 s unless chunks are force-loaded.
**Not verified anywhere:** zombie APPROACH, INVESTIGATE and SEEK_SHADE (no target could be arranged without a player), skeleton REPOSITION, the flee reaction of birds, all tiers other than FAR, everything visual and audible.

### Only a client can show
Model proportions and pivots of the songbird, wing-beat and landing look, the singing pose, whether the song is heard from the bird, spawn egg colours; zombie gait and sway, whether a zombie group really arrives from several sides, the hand-over to the melee goal, skeleton spacing and whether its retreat feels fair.

### Prepared, not applied
Pure and tested only: `SpeciesProfile.deer()`, `HerdLogic`, `Locomotion.groupVector` (cohesion/separation), `Locomotion.idleAct` (idle scheduler), `MonsterLogic.strafeSide`, bird profiles for woodpecker, owl and raven (`BirdKind` lists them, nothing registers them). No deer entity, no herd movement, no idle life, no wolf pack cohesion, no leader-follow.

### Next run, in order
1. Check the songbird and the two monsters in a client; fix pivots, speeds and fairness from what is seen.
2. Deer entity on the foundation: grazing with head-down pose, alert posture, herd cohesion/separation and leader-follow when fleeing, idle scheduler.
3. Woodpecker, owl, raven on `BirdEntity` (own models and textures); lower perches inside the canopy for small birds.
4. Wolf pack cohesion and idle life; persistence of needs.
5. Remaining vanilla animals: cow, mooshroom, sheep, pig and chicken are done (see "Development prototype: farm animals"); fox and rabbit remain.
6. Further monsters in this order: creeper (approach and fuse positioning), spider (wall and flank approach), then husk/drowned/stray as variants of the existing two goals, each behind its own config switch.
7. More noise sources (`PLAYER_SPRINT`, doors, explosions), and optional Simple Voice Chat compatibility through its official plugin API (compileOnly, not bundled, only active when the mod is installed, switchable): the player's microphone level becomes an EXTERNAL noise event.

## Development prototype: deer, wolf idle life and pack spacing, review fixes
State after the second run of 2026-12-18. This section supersedes the "Prepared, not applied" list above for the items named here.

### Deer (`jonacraft_wildlife:deer`)
- `entity/DeerEntity` (Animal, category CREATURE, 12 health) with one behaviour goal `entity/DeerGoal`. The unchanged `AnimalMind`/`UtilitySelector` with `SpeciesProfile.deer()` chooses FORAGE, DRINK, REST, FLEE or IDLE from a bounded perception: nearest non-sneaking player within 12 blocks, untamed wolves within 10, at most 4 herd members from a fixed 24-block box, the grass block underfoot or 6 sampled columns, 6 sampled columns for water.
- FORAGE walks to grass and grazes 3 s with the head down (non-destructive: the block stays); DRINK the same at water; REST lies down, but only near the herd; FLEE sprints away. Speeds are the shared gaits (walk 0.8, trot 1.15, sprint 1.6) ramped by `SmoothMoveControl`; paths go through the budget; decisions follow the simulation tier.
- Herd: `Locomotion.groupVector` (cohesion radius 7, shrinking with sociability; separation 1.6) moves a calm straggler back once per idle slot. A deer that perceived a threat itself alarms herd members (threat 0.7); second-hand alarm is not passed on. Fleeing members follow the lowest-UUID fleeing neighbour's destination with an individual offset.
- Idle life: `Locomotion.idleAct` once per 3 s slot: glance left/right, look back with the alert posture, sniff with the head down, shift a few blocks, or stand.
- Needs (hunger, thirst, fatigue) are saved with the entity. No predation by wolves (vanilla wolf targeting does not include it). (Breeding, calves and sounds were added later, see "Development prototype: deer calves and deer sounds".)
- Spawns in `maple_wood` and `alpine_meadow` through the biome creature list (weight 6, groups of 2-4), vanilla animal placement rule plus a cap of 8 within 64 blocks for live spawns. Spawn egg, leather loot (0-2), en_us/de_de.
- Original model: 5x6x13 body, 9-pixel legs, 8-pixel neck, skull with snout, ears, short tail with a white underside that is raised in flight, light rump patch, antlers on 40 % of individuals (by UUID). Leg swing and body bob scale with the vanilla walk animation speed; graze, alert and lying poses are blended on the client.
- `/jonacraft_wildlife scare` (test aid) makes the nearest deer perceive a full threat at the command position for 3 s.

### Wild wolves
`WildWolfGoal` now also runs one idle act per slot while the mind is IDLE and vanilla is not already walking the wolf: closing up with up to four wild pack mates in a 16-block box (cohesion 8, separation 1.5) or a 1.5 s glance. Standing and sniffing slots leave the wolf to vanilla strolling; resting keeps the existing vanilla sitting pose. Tamed wolves are untouched. The goal now ticks every tick, because with the vanilla every-other-tick schedule half of all wolves could never hit their path-budget slot.

### Noise
Second source: sprinting players, sampled every 10 ticks (range 10). Not verified (needs a player).

### Review fixes
- `SmoothMoveControl` now has three modes (`Locomotion.smoothing`): OFF whenever the mob has an attack target and a vanilla goal is driving (zombie melee chase, skeleton bow goal, wolf combat) and for passengers, vehicles, leashed, baby and AI-less mobs; COMBAT (speed exactly as asked, turns capped only at 60 degrees per tick) during our own positioning moves with a target; FULL otherwise.
- Baby zombies no longer get the zombie goal.
- Birds clear a saved `NoGravity` on load, so a bird saved while clinging or flying cannot hover after a restart.
- Bird surplus check: named, leashed, persistent and non-wild birds neither count nor go, and per check only the highest-UUID bird of an over-full neighbourhood removes itself.

### Verified on the headless dev server (forceloaded chunks, no player, everything in tier FAR)
- Deer: natural herds present after chunk generation (4 deer in 36 chunks, 7 in 42 chunks). A deer set to hunger 0.9 grazed in place: hunger 0.900 -> 0.702 -> 0.502 -> 0.105, posture GRAZE, then REST with posture LIE. `scare` produced FLEE with the speed ramp 0.412 -> 1.037 -> 1.600; neighbours fled with `fleeLeader=<leader id>`; all were calm again within about 40 s. In one run the startled deer was 8.1 blocks from the herd centroid when it lay down (radius 7), its neighbour 2.6; a deer fleeing a wolf placed 5 blocks away had 4.5 and then 1.9 blocks to the centroid. Calm herds closed up over time (14.9 -> 10.5 blocks in 11 s). Idle acts LOOK_LEFT, LOOK_RIGHT, LOOK_BACK (ALERT), SNIFF (GRAZE) and SHIFT were all observed.
- Wolves: a wild wolf 12.6 blocks from its two pack mates walked back to 7.6 (`act=SHIFT active=true`); a glance was observed (`act=LOOK_LEFT active=true`).
- A baby zombie is not inspectable (no goal); an adult next to it is, with `mode=FULL` while wandering.
**Not verified:** flee from a player, the COMBAT/OFF smoothing modes in a real fight, the bird reload fix and the new cull rule in a live world, anything visual.

### Only a client can show
Deer proportions (the neck is long), pivots of neck/head when grazing, the lying pose (legs fold forward under the body), antler placement, tail flag, ear movement, how the trot and sprint look with the ramped speed, whether herds read as herds.

### Still open
Deer breeding/fawns and sounds; lying-down pose for wolves (only vanilla sitting exists); woodpecker, owl, raven; the remaining items of the "Next run" list above.

## Development prototype: woodpecker, owl, raven
State after the third run of 2026-12-18 (branch `agent/wildlife-more-birds`). Supersedes the deer model notes and the "woodpecker, owl, raven" entry under "Still open" above.

### Deer model rework
The deer no longer reads as a small giraffe: 9-pixel barrel behind a deeper 6-pixel chest with withers, a neck of about 5 visible pixels carried forward at 40 degrees, 8-pixel legs jointed at the knee (the lower leg is slightly thinner), a skull that tapers through a muzzle into a narrow nose, a compact 4-pixel antler with two tines. Grazing lowers the neck pivot by 1.5 pixels, tips the body 4 degrees about the hips and straddles the forelegs so the muzzle reaches the ground; lying folds the upper legs forward along the belly with the lower legs doubled back inside them. The texture is now 64x32; the hitbox is 0.8 x 1.3. `DeerModel.pose(...)` and `BirdModel.pose(...)` take plain numbers so the real baked models can be rendered off-screen for review.

### Shared bird base
- `BirdModel` takes a per-species `Shape` and the `BirdKind`; a body taller than deep is an upright sitter (owl) that levels out to fly. `BirdRenderer` can show a second "asleep" texture while roosting.
- A bird in state GROUND now walks under gravity with a ground move mode (hop up one block, take off if it ends in water) instead of skimming with the flying control.
- A search round that finds nothing falls back in this order: canopy top (clinging species), the ground (species with a ground share, e.g. a raven on a treeless meadow), the perch just left, the block the bird is standing on. A bird therefore no longer stands in state FLYING beating its wings.
- Landing puts the bird on the centre of the top of its perch block.

### Woodpecker (`jonacraft_wildlife:woodpecker`)
- Clings to the side of a log 3-8 blocks above the ground (`BirdLogic.clingHeight`), trunk at least 4 blocks clear. Trunks are single columns, so the search sweeps the 25x25 home square systematically, 48 columns per round along a fixed scattered permutation (`BirdLogic.sweepIndex`, every column exactly once in 14 rounds), and up to 3 trunks used before are offered again each round. Per column: one heightmap read and one block read; a trunk hit costs 4 more heightmap reads and at most 6 block reads.
- A cling spot under the canopy needs an open column within 6 blocks with free air to the spot (at most 54 heightmap reads plus a short line of block reads); the bird drops through that column, flies in below the leaves, and leaves the same way. Trunks without such a column are not used.
- Drums only while clinging: bursts of 3 rolls 2.5-4.5 s apart, 12-30 s between bursts (`BirdLogic.drumDelay`), each roll plays `jonacraft_atmosphere:emitter.woodpecker` from the bird and sends 4 block particles of the bark. Stays 25-60 s, then moves; flees at 6 blocks; roosts clinging at night. Without a trunk it rests 5 s on a canopy top and looks again.
- Model: 3x3x5 body, 3-pixel chisel beak, 4-pixel stiff tail, short legs, scale 0.85; clinging pose upright with the tail propped against the bark, hammering head. Texture: black with white ladder bars, white cheeks, black moustache, red crown and red vent. Spawns in `maple_wood` and `old_growth_redwood`, weight 4, singly, local cap 2.

### Owl (`jonacraft_wildlife:owl`)
- Nocturnal (awake 13000-22800, never in rain): roosts by day on a canopy top with the closed-eye texture, at night perches, hoots (`emitter.owl`, every 15-45 s) and changes perch every 30-90 s with a slow wing beat. Flees only inside 3 blocks (1.5 while roosting).
- While awake on a perch it watches the nearest player within 12 blocks: the body stays still (own body rotation control) and the head turns up to 135 degrees (`getMaxHeadYRot`).
- Model: upright 5x6x4 body, 6x5x5 head wider than the body, tiny hooked beak, broad wings, scale 1.0. Texture: mottled browns, pale facial disc, large dark eyes, streaked belly. Spawns only in `old_growth_redwood`, weight 2, singly, local cap 2.

### Raven (`jonacraft_wildlife:raven`)
- Perches on tree tops, caws (`emitter.raven`, every 20-60 s), spends about 35 % of its visits on the ground: 12-26 s of short walks with pauses (`BirdLogic.groundDuration`, `strollDelay`). Flees players at 10 blocks. On treeless ground it lives on the ground.
- Model: 4x4x7 body, heavy 2-pixel-wide beak, long wings, 5-pixel tail whose outer tip corners are cut out (wedge), tall legs, scale 1.0. Texture: near-black with blue-black sheen on mantle, shoulders and crown, brown eye. Spawns in all three JonaCraft biomes, weight 3, groups of 1-2, local cap 3.

All three have spawn eggs (spawn-egg tab), feather loot, en_us/de_de names and appear in `/jonacraft_wildlife inspect` (new fields: kind, noGravity, position, known trunks, ground visits, strolls, watching, head turn, time left on the perch).

### Handover to the atmosphere mod
The block-anchored emitters of the atmosphere mod for these voices can now be handed over to the entities, which play the same sound events from their own position: `jonacraft_wildlife:woodpecker` (`emitter.woodpecker`), `jonacraft_wildlife:owl` (`emitter.owl`), `jonacraft_wildlife:raven` (`emitter.raven`), as already done for `jonacraft_wildlife:songbird` (`emitter.songbird`). Note that natural owl and woodpecker density is low (see below); the emitters should stay until that is tuned.

### Verified
`:wildlife:check :wildlife:build` pass; WildlifeSelfTest 293127 checks (new: trunk-side scoring, cling height, sweep coverage, drum bursts over a game day, nocturnal schedule and transitions, watching, ground share and durations).

Headless dev server, seed 4242, forceloaded chunks, no player, summoned birds near natural trees at the origin (maple_wood):
- Woodpecker: canopy fallback for 20 s, then `state=DRUMMING ... clinging=true noGravity=true` with `perch=LOG_SIDE@-4, 68, -6 side=east height=5 ... pos=-2.81,68.25,-5.50`; the position was identical 25 s later (no drift); it re-clung at heights 5, 6 and 7 on that trunk about every 45 s, drummed in most 5 s samples, and at 18000 showed `state=ROOSTING awake=false clinging=true`.
- Owl: by day `state=ROOSTING awake=false ... perch=LEAVES@-15, 76, 14`; after `time set 18000`: `state=PERCHED awake=true` after 6 s and `state=SINGING` at 36 s. In an earlier run it changed perch at night (`perches=2`, `calls=2`).
- Raven: `state=PERCHED` on leaves with `calls` rising 0 -> 3, three different perches in 100 s, then `state=GROUND` with the position moving from `1.89,64.00,7.47` to `-9.32,63.00,2.57` within 10 s, back to a perch, `state=ROOSTING` at night. A second raven over open ground reached `groundVisits=5 strolls=21`.
- Restart: all four tagged birds were present after a restart. The woodpecker saved while clinging did not hover: it was flying to a canopy perch at the first look, roosted there (`clinging=false noGravity=false onGround=true`), and after `time set 1000` was back at `perch=LOG_SIDE@-4, 68, -6` drumming within 20 s. The owl resumed `state=ROOSTING` on the block it stood on within 6 s of the next restart.
- Natural spawns with chunk generation, 588 chunks around the origin: 1 woodpecker, 0 owls, 7 ravens (6 in alpine_meadow, 1 in old_growth_redwood), 22 songbirds, 22 deer; no bird had more same-species neighbours within 24 blocks than its cap (highest: ravens 2 of 3). An earlier 436-chunk run with weights 2/1/2 gave 0 wild woodpeckers, 0 owls and 3 ravens, which is why the weights were raised to 4/2/3.
- No errors or exceptions in any server log.

**Not verified:** a naturally spawned owl (none generated; the redwood share of the tested area is small) and a naturally spawned woodpecker on a trunk (the single wild one found no usable trunk within its home square in 26 rounds and lived on canopy tops); moving between two different trunks (only one usable trunk stood near the test bird); flee from a player and the owl's head turn towards a player (no player on a headless server); bark particles and sounds (client side); everything visual in the game itself.

### Only a client can show
The new deer silhouette in motion (knee bend, grazing straddle, lying fold), the woodpecker's distance to the bark and its hammering, the owl's 135 degree head turn and closed-eye roost, the raven's walk and its wedge tail, wing beats of the two big birds, sizes next to vanilla mobs. Off-screen renders of the real models and all textures are on the preview sheet (not a substitute for the game).

### Low flight and livelier birds (after the owner's client test: "birds fly too high", "raven looks stiff")
Supersedes "perches are always the top of the canopy" above.
- Perches (`BirdLogic.band`, `perchScoreLow`): each non-clinging species prefers heights above the ground in a band: songbird 1-6, raven 3-10 (plus its ground visits), owl 4-12. Per sampled column a short upward probe from the ground (`BirdEntity.lowAt`: at most 12 levels, two block reads each, six heightmap reads) takes the lowest leaf block, log, fence, wall or raised rock (`PerchKind.POST`) with free air above inside the band. In band +0.6, minus 0.12 per block outside; a perch open to the sky (canopy top) -0.5, only a fallback, except for the sleeping owl (+0.6, day roost). Woodpecker scoring is unchanged.
- Flight (`BirdEntity.lowRoute`): level flight at the target's height plus 0.3 and at least 1.5 above the ground there (`cruiseBase`), raised by the smallest step (at most 3 blocks, `cruiseRise`) that clears every sample point of the line (one per block, at most 14, two block reads per step; leaves count as blocked). The bird first climbs or drops in its own column to that height (column checked free), so it never cuts diagonally through foliage, and arrives from the side. If the direct line is blocked: side waypoints at +2.5, -2.5, +5, -5 blocks from the midpoint (`chooseRoute`), then the old over-the-canopy route, but only for targets open to the sky; an under-canopy target without a low way, or 2 s of pressing against a block or sitting in leaves, is given up; after two failures in a row one search uses the old canopy-top rule. Fleeing still uses the old route; afterwards the next perch is low again. Woodpecker routes (trunk entry columns) are unchanged.
- Songbirds make short ground forays (25 % of visits, 3-7 s of hopping, `wantsForage`, `forageDuration`); the raven's ground share is unchanged.
- `/jonacraft_wildlife inspect` shows `aboveGround`, `canopyTopAboveGround`, the last route (`direct`, `side+2.5` ... `canopy`), `cruiseAboveGround`, `foraging`, `inLeaves`; with `debug true` every landing is logged with the same numbers.
- Animation (`BirdModel`), all driven by the synced state, the synced head rotation, the distance actually walked and the world clock, so every viewer sees the same; no allocations per frame. Raven: a new glance about every second, turned to in 3 ticks, every third with a sideways head tilt, every fifth with a nod; two-footed hop on the ground (body bob and crouch per hop from the walked distance, feet together, wings and tail flick), pecks while standing; wing flick, slow one-sided wing stretch with tail fan; caw with body forward, head forward and down, neck stretched, beak wide, wings out (two to three caws per call pose). Songbird and owl share the take-off crouch and spring (6 ticks) and the landing flare (8 ticks, wings spread, body back, tail fanned); the songbird hops on the ground; the owl tilts its head now and then; day birds glance at a player within 8 blocks part of the time (look control). Woodpecker poses are unchanged.

#### Verified
`:wildlife:check :wildlife:build` pass; WildlifeSelfTest 320823 checks (new: band scoring vs canopy tops, owl roost exception, unchanged clinging and ground scores, cruise base, cruise rise, route fallback order, forage share and length). Off-screen renders of the new poses are on the preview sheet (raven strip: idle, head tilt, hop crouch/airborne/coming down, peck, caw, wing stretch, tail fan, take-off crouch and spring, flight, landing flare; songbird and owl strip).

Headless dev server, seed 4242, 36 forceloaded chunks around the origin (maple_wood, mostly maples 4-9 blocks tall with a few 18-28 block trees), 5 minutes, `debug true`, summoned 2 songbirds, 2 ravens, 1 woodpecker (plus one wild songbird). 51 landings:
- Songbirds (33): perches at 4-7 blocks above the ground in small maples (`perch=LEAVES(canopy) ... aboveGround=7.00 canopyTopAboveGround=7 route=direct cruiseAboveGround=7.30`), on rocks/raised blocks (`perch=POST`), and 16 ground landings (forays and a meadow bird); never on a tall tree top. Ravens (13): perches 7-9 above the ground, 6 ground visits, one fallback on a 19-block tree top (`aboveGround=19.00 canopyTopAboveGround=19`). Under the 18-28 block trees birds landed on the ground or low, not on those canopies (`raven ... state=GROUND ... canopyTopAboveGround=18`); one leg used a side waypoint (`route=side-2.5`).
- Raven ground phase: `state=GROUND` with `pos=-11.86,63.00,-11.62` then `-11.40,63.00,-7.69` then `-10.25,64.17,-9.33` (hopping up a block).
- Woodpecker: clung at 3.25-8.25 blocks on trunks whose canopy top was 18-28 blocks (`perch=LOG_SIDE@-10, 71, -4 side=east height=8`), `state=DRUMMING ... clinging=true` in 3 of 16 samples.
- `inLeaves=false` in every landing and every inspect sample; no errors or exceptions in the log.
- Before/after: the old rule always took the canopy top, i.e. `canopyTopAboveGround` of the spot (4-9 in small maples, 18-28 under the big trees). In this area the small maples' tops fall inside the bands, so there the numbers are the same; the difference is that the big trees' tops (18-28) are no longer used, cruise height is the target height (logged 0.3-9.3 above ground) instead of 2 blocks above the highest canopy on the line.

**Not verified / limits:** a dense tall forest (redwood) with real mid-height leaf ledges was not in the forceloaded area; a perch "under" a closed canopy needs a leaf or log with air above, which Minecraft trees rarely offer below the crown, so in tall forests birds mostly use the ground, rocks, stumps and crown edges; a songbird on an open meadow that finds no perch reuses its last ground spot and stays for a normal ground visit (12-26 s). Everything visual (hop rhythm, glances, take-off, flare, caw) only in a client.

### Still open
Owl and woodpecker density in generated forests; a woodpecker that finds no usable trunk should move its home towards one; owls could prefer a perch below the canopy top; bird breeding; the remaining items of the earlier lists.

## Development prototype: mob combat tactics
Tactics change **where and when** a monster moves (approach angle, timing of the step-in, a short back-off, a side-step, a lurk, an aborted approach). Damage, health, attack interval, equipment, drops, difficulty scaling, arrow aim, leap strength, creeper fuse, explosion radius and the swell/unswell rule are untouched; every attack is still made by the vanilla goal. Pure arithmetic lives in `TacticsLogic` (tested in `WildlifeSelfTest`); the adapters are `ZombieGoal`, `SkeletonGoal`, `SpiderGoal`, `CreeperGoal`. All existing limits apply: one goal per monster, budgeted paths (a starved monster falls back to vanilla), simulation tiers, fixed small samples, only loaded chunks.

### Zombie (`minecraft:zombie`, switch `monsters.tactics.zombie`)
- **Flank slots relative to the target's facing.** Among the zombies chasing the same target within 10 blocks, the one whose bearing is nearest the target's look direction keeps the front slot and attack order 0; every other one (in order of increasing bearing) takes the free slot nearest its own bearing from front / +-90 / 180 / +-135 (`assignFlankSlots`, deterministic, max six; extra zombies reuse slots).
- **Final approach.** Beyond 9 blocks every zombie walks straight in. Inside, the front zombie hands over to the vanilla melee goal at 3.5-5 blocks exactly as before. Flankers circle to their slot on a 3.2-block ring (waypoints of at most 60 degrees, 3.7 blocks out while circling, never through the 30-degree cone in front of the target's face), WAIT there and **step in after `order x 15` ticks** (front first, then one after another). After 100 ticks of flanking/waiting a zombie steps in regardless.
- **Back-off.** A zombie hit by its target walks 2.5 blocks out and 50 degrees round (25 ticks), then comes again from a slot shifted by 60 degrees. At most once per 80 ticks; never when it is the only zombie on that target and already within 2.5 blocks (a lone zombie keeps hitting like a zombie).
- **Shield.** A blocking target with the zombie inside +-70 degrees of its facing: the zombie side-steps to +-110 degrees at 2 blocks for up to 40 ticks, on the side it already leans to, only if a complete path exists; otherwise it keeps pressing. At most once per 60 ticks.
- **Low health.** Zombies are mindless and never flee. Below 30 % health they become reckless: no back-off and no shield side-step (flanking stays).
- Hook pause: while a stagger or parry hesitation (below) is active the zombie stands (STAGGERED) and, because our goal holds MOVE and LOOK, the vanilla melee goal cannot attack.
- Modes: APPROACH, FLANK, WAIT, BACK_OFF, SIDESTEP, STAGGERED (+ the existing VANILLA, INVESTIGATE, SEARCH, SEEK_SHADE, ROAM). With the switch off the zombie runs exactly the previous code (spread slots, hand-over at 3.5 blocks).

### Skeleton (`minecraft:skeleton`, switch `monsters.tactics.skeleton`)
- A shot is detected as the bow being released while the vanilla bow goal is in charge.
- **Shift** (40 ticks max, speed 1.0, xxa cleared, looking at the target): after 3 shots from one spot, or after being hit by its target, to the best of 8 fixed lateral/backward candidate cells (2-4 blocks sideways, up to 2 back, never towards the target, at least 4.5 blocks from the target). A candidate needs a clear ray to the target's eyes; it scores higher with **cover** = a neighbouring standing cell from which the ray is blocked (a solid block to step behind). At most 8 + 32 ray tests per shift.
- **Hide while reloading** (20 ticks): right after a shot, when the target is within 8 blocks, has closed in by more than 1 block since the previous shot and a cover cell is next to the skeleton, it steps behind the cover (turning away like the retreat, glancing back). At most once per 80 ticks.
- **Distance band and retreat** unchanged and checked first; when no spot exists (cornered, open field) it simply keeps shooting.
- **Low health** (< 35 %): candidates need cover or (by day) shade and prefer both; in the open it shifts after every shot. It never stops attacking: the vanilla bow goal keeps shooting between the moves.
- **Aim: vanilla, no lead.** `AbstractSkeleton.performRangedAttack` (javap) aims at the target's current position (`getX`, `getY(0.3333)`, `getZ` plus a drop term) and never reads the target's motion. Adding lead would mean changing the arrow, which is outside positioning; left vanilla on purpose.
- Note: our moves interrupt the vanilla bow goal (as the existing retreat already did), so a shift or a hide delays the next shot by about the length of the move; arrow damage and the vanilla attack interval are unchanged.

### Spider (`minecraft:spider` only, switch `monsters.tactics.spider`)
- Cave spiders are deliberately left vanilla (narrow caves plus poison would make a ceiling ambush hard to read). The move control is not replaced.
- With a target 3-16 blocks away and on the ground, the spider samples 8 cells on rings of 2.5 and 4 blocks round the target for a standing cell next to a wall at least 4 blocks high. Found: TO_WALL (budgeted path), CLIMB (it presses into the wall, which is how vanilla spiders climb) until it is 0.5 blocks above the target's eye line, LURK while the target does not look at it (outside +-30 degrees of its facing or no line of sight; at most 20 ticks), then POUNCE with exactly the vanilla `LeapAtTargetGoal` impulse (0.4 towards the target plus 0.2 x current motion, 0.4 up) when within 4 blocks horizontally. A watched spider pounces at once. No wall, out of reach or more than 120 ticks on the way: vanilla, retry after 50-100 ticks. Daylight neutrality, targeting and damage stay vanilla.

### Creeper (`minecraft:creeper`, charged or not, switch `monsters.tactics.creeper`)
- Goal priority 3: the vanilla swell goal (2) always wins inside its range; the vanilla melee approach (4) takes over inside 4.5 blocks. The goal never engages while swelling or ignited, and never near a cat or ocelot (vanilla flight from cats shares priority 3).
- Beyond 4.5 blocks: CIRCLE round to the target's back (same front-avoiding waypoints as the zombie, ring 4.5-6 blocks), SNEAK at speed 0.6 while inside the target's 60-degree half-cone at up to 12 blocks, hand over to vanilla once behind or beside the target (bearing >= 110 degrees).
- **Spotted** = the target looks within 15 degrees of it, 5-16 blocks away, with a clear line of sight: ABORT (walk away, 40 ticks), HOLD still for 60 ticks, then try again from the other side. At most 3 aborts per target, then plain vanilla. The counter for the player: keep looking at it.
- Fuse time, explosion radius, ignition distance and swell/unswell are never touched; it never ignites from further away.

### Config and diagnostics
- `monsters.tactics` (master) plus `monsters.tactics.zombie`, `.skeleton`, `.spider`, `.creeper`, all default true; a tactic is on only when `monsters.enabled`, `monsters.tactics` and its own key are on (missing keys in an older file count as true). Off: zombie/skeleton run the previous code; spiders and creepers get no goal at all (pure vanilla).
- `inspect` shows the tactic state of all four (`tactics(slot=.. order=.. bearing=.. delay=.. steppedIn=.. reckless=.. shield=.. backOffs=..)`, skeleton `shots/shifts/hides/pick=<cell> cover=..`, spider `climbing/aboveEye/walls/pounces/last`, creeper `bearing/sight/aborts/side/powered/swell`); `debug true` shows the mode in the name tag and logs every combat mode change as `tactic <type> <id> t=<tick> <from> -> <to> dist=.. <numbers>`.
- Test aids (permission 2): `stagger <ticks>` posts a stagger to the nearest affected monster; `target` makes the nearest affected monster target the nearest non-monster (a villager), because a headless server has no player.

### Hook for the player-combat module (no compile dependency)
- `WildlifeRuntime.postStagger(Entity mob, int ticks)`: the mob pauses its tactics and its attack (clamped to 40 ticks). Zombies honour it now (mode STAGGERED); skeletons, spiders and creepers ignore it so far.
- `WildlifeRuntime.postPlayerAction(Entity player, WildlifeRuntime.PlayerAction.PARRY)`: zombies whose target is that player hesitate for 15 ticks.
- Both are server-thread only, keep weak references (removed entities are dropped) and are cleared on server stop. A combat module can call them by reflection or a soft dependency; wildlife never calls the combat module.

### Headless server evidence (flat world, forceloaded, night, `debug true`; no player, so every monster is in tier FAR and thinks only every few ticks)
- **Zombie flank and stagger** (NoAI iron golem at 0 -60 0 facing south, three zombies 13 blocks in front): `t=161 APPROACH -> FLANK dist=5.3 slot=-90 order=1`, `t=165 APPROACH -> FLANK dist=5.1 slot=90 order=2`, `t=200 APPROACH -> VANILLA dist=1.3 slot=0 order=0` (front zombie engages), `t=201 FLANK -> WAIT dist=3.0 slot=-90 bearing=-62`, `t=205 FLANK -> WAIT dist=3.1 slot=90 bearing=64`, `t=241 WAIT -> VANILLA` and `t=245 WAIT -> VANILLA` (flankers step in 41 and 45 ticks after the front one). `inspect`: `tactics(slot=-90deg order=1 bearing=-79deg ... steppedIn=true ... stepIns=1)` and `tactics(slot=90deg order=2 bearing=79deg ...)`. Caveat: the attack order is recomputed from the bearings at every decision; two flankers with mirrored bearings swap orders, so in this run they stepped in 4 ticks apart instead of 15. The first run also showed flankers stuck one block short of their slot (vanilla path accuracy); fixed with the 1.6-block arrival radius.
- **Zombie back-off** (`damage <nearest zombie> 2 minecraft:mob_attack by <golem>`): `t=325 VANILLA -> BACK_OFF dist=2.7 slot=90 order=2 bearing=79 shift=0`, `t=365 BACK_OFF -> WAIT dist=3.5 bearing=41 shift=-60`, `t=405 WAIT -> VANILLA` (re-approached from a slot shifted by 60 degrees).
- **Stagger hook** (`stagger 30`): `Posted stagger 30t to zombie 67bf5c72.`, `t=400 VANILLA -> STAGGERED dist=1.0`, `t=440 STAGGERED -> VANILLA`.
- **Skeleton** (bow in hand, NoAI golem 15 blocks north, pillars at z=11): `t=2235 VANILLA -> SHIFT dist=12.3 shots=3 ... pick=54,-60,10 cover=false`, `t=2275 SHIFT -> VANILLA`, `t=2435 VANILLA -> SHIFT dist=11.5 shots=6 shifts=2 pick=63,-60,4 cover=false`; `inspect` `shots=7 shotsHere=1 shifts=2 ... holdingBow=true band=HOLD distance=12.8`. **Not shown:** a pick with `cover=true` and the HIDE move; the pillar layout did not give a candidate a covered neighbour, and there was no second iteration. (Note: `summon` with NBT skips `finalizeSpawn`, so a summoned skeleton needs `HandItems` to carry a bow.)
- **Spider** (NoAI golem at -50 -60 0, wall 5 high at x=-54): `t=2513 VANILLA -> TO_WALL dist=12.0 ... last=wall -53, -60, 0`, `t=2583 TO_WALL -> CLIMB dist=2.9 aboveEye=-2.3`, `t=2613 CLIMB -> LURK dist=4.2 climbing=true aboveEye=0.9`, `t=2633 LURK -> VANILLA ... pounces=1 last=pounce (unseen)`; after the cooldown a second cycle `t=2775 -> TO_WALL`, `t=2815 -> CLIMB`, `t=2855 -> LURK aboveEye=1.6`, `t=2865 LURK -> CLIMB aboveEye=0.3` (slid down, pressed again), `t=2875 CLIMB -> VANILLA pounces=2`. The first run found no wall because every sample hit the wall block itself; fixed by stepping one block towards the target.
- **Creeper from the side/behind** (NoAI iron golem facing south, creeper 10 blocks east, `target`; villagers vanished right after `summon` in this candidate, so a golem stood in): `t=2931 VANILLA -> CIRCLE dist=10.4 bearing=-88`, `t=2971 CIRCLE -> VANILLA dist=7.6 bearing=-113` (handed over once beside/behind), `t=3001 CIRCLE -> VANILLA dist=4.7 bearing=-113`.
- **Creeper spotted** (golem turned with `tp ... facing entity <creeper>`, creeper 10 blocks in front): `t=3301 VANILLA -> ABORT dist=9.0 bearing=-0 sight=true`, `t=3341 ABORT -> HOLD dist=11.8`, `t=3401 HOLD -> SNEAK dist=11.9 bearing=-23 side=1` (second try from the other side, slowly, while still inside the view cone); `inspect` 5.4 blocks away still `mode=SNEAK bearing=-55`. That run counted two aborts for one sighting (the first one found no retreat spot); fixed afterwards so that a cornered creeper HOLDs in sight instead. The fix was not re-run on the server.
- **Switches off** (`monsters.tactics.zombie/.skeleton/.spider/.creeper=false`): log `tactics(zombie=false skeleton=false spider=false creeper=false)`; zombies only `VANILLA -> APPROACH` and `APPROACH -> VANILLA dist=1.3/1.8/1.9 tactics=off`, no FLANK/WAIT, no BACK_OFF after the same `damage` command; skeleton `tactics=off band=HOLD`, no SHIFT; spider and creeper `No wild wolf, bird, deer or affected monster within 32 blocks.` (no goal attached).

### Only a real player fight can show
How it feels and whether it is fair: whether flanking zombies are readable (you see them circle) and the stagger gives room to fight back; the shield side-step (needs a blocking player); whether a lone zombie still feels like a zombie; skeleton shifting and hiding against a player who rushes it (tier ACTIVE thinks much faster than the FAR tier above); the spider climb/lurk/pounce look and whether the pounce is dodgeable; whether "being spotted" by a creeper is noticeable and the retreat a clear counter; mob-vs-player targeting (all evidence above used golems and the `target` test aid).

### Client checklist for the owner (in priority order)
1. Three or four zombies at night on open ground: do they spread round you and come in one after another? Turn around while they circle: do they re-slot sensibly? Hit one: does it back off and come again from elsewhere?
2. Same with a shield raised: do zombies in front go round the side, and press on in a corridor?
3. A creeper approaching from behind; turn and look straight at it at 5-15 blocks: does it back off out of sight and come again from another side? Nothing may change once it hisses.
4. A spider near a wall or cliff: wall approach, lurk above your eye line, pounce; can you dodge it?
5. A skeleton next to trees or pillars: shifts every few shots, steps behind cover when you rush it; still shoots steadily.
6. Each `monsters.tactics.*` switch off: identical to before.

### Still open (tactics)
Stable attack order per group (freeze it at arrival); skeleton cover/hide evidence; stagger and parry for skeleton, spider and creeper; a combat module calling the hooks.

## Development prototype: farm animals
Branch `agent/wildlife-farm-animals` (base `agent/core-dev-candidate-3`). Exactly `minecraft:cow`, `minecraft:mooshroom`, `minecraft:sheep`, `minecraft:pig` and `minecraft:chicken` get one goal each (`entity/FarmAnimalGoal`); the decisions are pure (`FarmLogic`, tested in `WildlifeSelfTest`).

**Mooshroom: included on purpose.** `MushroomCow` extends `Cow` and registers no goals of its own (javap), so its goal set is identical; it herds only with mooshrooms (same entity type), uses the cow tuning and the `animals.cow` switch. Shearing and stew milking are interactions and stay vanilla.

### What the animals do
- **Herd cohesion.** Once per idle slot (cow 4 s, sheep 3.5 s, pig 3 s, chicken 1.5 s, staggered by entity id) a bounded neighbour query (same entity type, fixed 12-block box, chickens 8, at most the 4 nearest) feeds `Locomotion.groupVector`: beyond the cohesion radius (cow/pig 6, sheep 5, chicken 4) the animal walks back to about half the radius (at most 6 blocks); closer than the separation radius (1.8 / 1.6 / 1.6 / 0.9) it takes a 1.5-block step away, so they do not stack.
- **Group shift.** Only the herd leader (lowest entity id among itself and its neighbours) shifts now and then (on average every 5th slot, pig 4th, chicken 6th; a lone animal half as often), 3-5 blocks (chicken 2-3); the others follow by cohesion. Followers never wander off alone.
- **Idle life** (`FarmLogic.idleAct`, deterministic per animal and slot, no glance twice in a row): GRAZE (head down to the grass in front through the vanilla look-control pitch; chickens peck in 6-tick bobs), glance left/right/back, look at a player within 8 blocks, plain pause. Weights per species (cow 45 % graze, chicken 60 % peck). Sheep keep the vanilla `EatBlockGoal` (it outranks our goal), so they still eat grass and regrow wool.
- **Smooth gait.** Our own walks use walk speed 0.8 (step aside 1.15) through `SmoothMoveControl` (ramp, arrival easing, turn limit, look-ahead). New rule `Locomotion.smoothing(..., ownMoveOnly)`: for farm animals the control is OFF (plain `MoveControl.tick`) whenever our goal is not the one moving, i.e. during panic, tempt, breed, follow-parent, eat-grass, leash pulls and a vanilla stroll. Babies, leashed, ridden animals and passengers are exempt anyway.
- **Mild wariness** (`animals.wariness`): every 5 ticks the nearest player within 8 blocks is sampled; if they sprint, are within 5 blocks and close in at >= 0.12 blocks/tick, the animal steps 2-2.5 blocks sideways (preferred side per individual, never toward the player), at most once per 3 s. Never when that player holds the animal's breeding item, never on a lead. Up to four candidate cells, each needs standing room and a complete path of at most 6 nodes; if none (a small pen) it does nothing. It never flees.
- **Pens / no path.** Every move of ours needs a complete (`Path.canReach`) path of at most 16 nodes to a cell with standing room; otherwise it is given up quietly and the next move waits 1, 2, 4, then 8 slots (`FarmLogic.retrySlots`). A penned animal whose herd mates stand outside asks at most about once per 8 slots and never presses against the fence. Paths go through the shared `PathBudget`.

### Vanilla farming compatibility (how it is guaranteed)
- **Priority.** The goal is added at the priority of the animal's own `WaterAvoidingRandomStrollGoal`, read at runtime (javap of `registerGoals`: cow/chicken 5, sheep/pig 6; sheep eat-grass 5). Float, panic, breed, tempt (also the pig's carrot-on-a-stick tempt), follow-parent and the sheep's eat-grass have lower numbers and interrupt our goal at once; a vanilla stroll that is already running is never interrupted. While our goal runs it holds MOVE and LOOK and so stands in for the stroll and `LookAtPlayerGoal`/`RandomLookAroundGoal`. No stroll goal found: nothing is attached.
- **Yield list** (goal neither starts nor continues; vanilla is in charge): no AI, leashed, passenger, carrying a rider (saddled pig), in love (`isInLove`), the exact `PanicGoal` condition (`getLastHurtByMob() != null`, on fire, freezing), in water, tempted (a non-spectator within 10 blocks holding a breeding item in either hand, the `TemptGoal` rule, checked every 10 ticks).
- Untouched: breeding items and love mode, baby growth, follow-parent, leads and fence knots, shearing and wool regrowth, milking, egg laying (`Chicken.aiStep`), saddles and riding, panic, persistence and despawn, spawn eggs, drops. Nothing is written to the entity's NBT.
- **Switch off** (`animals.enabled=false` or the species key): no goal is attached and the move control is not replaced; the animal is 100 % vanilla. `inspect` then reports `no wildlife goal attached (switch off), completely VANILLA; move control MoveControl`.

### Config
`animals.enabled`, `animals.cow` (also mooshroom), `animals.sheep`, `animals.pig`, `animals.chicken`, `animals.wariness`; all default true, a key missing in an older file counts as true; read at server start.

### Diagnostics
`/jonacraft_wildlife inspect` on a farm animal: `farm <SPECIES>: mode=IDLE act=<act> | DRIFT | SHIFT | STEP_ASIDE | YIELD(<reason>) vanilla in charge | VANILLA (a vanilla goal of equal or higher priority is running)`, `herd: mates distanceToCentroid cohesion leader failures retryAfterSlot`, `goal: attachedGoals idleActs drifts shifts stepAsides stepAsideBlocked pathRequests rejected refused budget(...)` and the movement line. `/jonacraft_wildlife trace <ticks>` also accepts farm animals and logs mode, mates, centroid distance, the ramped speed and, for a baby, `parentDist`.

### Evidence
- `:wildlife:check :wildlife:build` pass; WildlifeSelfTest 356628 checks (new: smoothing with `ownMoveOnly` equals the old rule when off and is OFF for every vanilla-driven move; idle schedule per species; drift toward the herd, no move when spaced, separation step, bounded neighbours; leader and shift frequency; wariness trigger incl. food, lead, walking, distance; step-aside cells sideways and never toward the player; a pen with no free cell does nothing; bounded cell tests; path acceptance; the retry back-off bounds a penned animal's requests; config switches).
- **Headless server: blocked, no behaviour evidence.** On the dev candidate (flat world with explicit layers, 36 forceloaded chunks, no player) every summoned cow and sheep disappeared within about a second, also with `animals.enabled=false` (log `animals(cow=false sheep=false pig=false chicken=false wariness=false)`), with and without NBT, with `PersistenceRequired:1b` and with a custom name (no death message). While present it was not ticked: `Cow has the following entity data: [0.5d, -60.0d, 0.5d]` with Motion `[0.0d, 0.0d, 0.0d]` repeated, then `execute as @e ...` returned nothing. An iron golem summoned in the same chunk moved (`[7.01d, -60.0d, 0.89d]`) and stayed. The tactics run above saw villagers vanish the same way. Since it also happens with the switch off, the farm goal is not the cause; the cause was not found in this run. Herd drift, idle acts, the speed ramp, baby follow, the love-mode and leash yields and the pen numbers are therefore **not verified in a running game**.
- Prepared scenario for the next run (after fixing the vanishing; try a normal world, an explicit difficulty, the candidate without other modules): four of each kind 10-14 blocks apart (centroid distance over time from `data get ... Pos` and `trace`), a baby cow 6 blocks from an adult (`parentDist`), a cow with `{InLove:600}` (expect `YIELD(inLove)`), a cow with `{leash:[I;x,y,z]}` to an oak fence (NBT format checked with javap of `Leashable.readLeashData`; expect `YIELD(leashed)`), three sheep in a 5x5 fenced pen with two herd mates outside (expect `rejected` growing slowly, `retryAfterSlot` up to 8 slots ahead, `refused` near 0), and the same with `animals.enabled=false`. Breeding itself cannot be triggered without a player (feeding is a player interaction); the yield is shown with the `InLove` NBT instead.

### Client checklist for the owner
1. A field of cows, sheep, pigs, chickens: do they keep loosely together, graze/peck with head-down pauses, glance around, look at you now and then, move a few blocks as a group? Any jitter or stacking?
2. Walk slowly at them: nothing. Sprint straight at one from close range: it steps aside a couple of blocks, never runs off. Hold wheat/seeds/carrots: no stepping aside, they follow you as in vanilla.
3. Breeding: feed two, they breed, the baby follows its parent and grows up. Leads: lead one, tie it to a fence, it stands. Saddled pig with a carrot on a stick rides as before.
4. A 5x5 pen with some animals inside and others outside: the penned ones stay calm, no pressing against the fence.
5. Shear a sheep (wool regrows after eating grass), milk a cow, get stew from a mooshroom, chickens lay eggs.
6. Hit one: vanilla panic. Then `animals.enabled=false`: everything exactly vanilla.

### Remaining mobs, prioritised
1. Fox and rabbit (own goal sets with sleep/pounce and hop; same foundation, own switches).
2. Horse, donkey, llama, camel (herd cohesion for untamed ones only; tamed/saddled stay vanilla).
3. Goat; cat/ocelot (wild only); parrot; bee last (its own flight AI).
4. Husk, stray as variants of the zombie/skeleton goals (villager, pillager, vindicator, witch, enderman: done, see below; drowned: own hearing and trident range goals, see "Drowned and guardian").
5. Water mobs: prototype for cod, salmon, tropical fish, pufferfish, dolphin, squid, glow squid, drowned and guardian, see "Development prototype: water mobs" (own 3D logic, not `groupVector`). Elder guardian, turtle, axolotl, frog: not touched.

## Development prototype: villagers, illagers, witch, enderman
Branch `agent/wildlife-more-mobs` (base `agent/core-dev-candidate-3`). Exactly `minecraft:villager`, `minecraft:pillager`, `minecraft:vindicator`, `minecraft:witch` and `minecraft:enderman`; one goal each, decisions pure (`VillagerLogic`, `RaiderLogic`, `EndermanLogic`, tested in `WildlifeSelfTest`). Every goal yields to vanilla for everything that matters; with its switch off nothing is attached and the mob is 100 % vanilla.

### Villager (switches `villagers.enabled`, `villagers.hearing`, `villagers.hide`, `villagers.gait`)
- **The Brain is not replaced or edited.** A flagless goal (priority 0, never blocks a vanilla goal; villagers run their AI through the Brain anyway) only writes two memories the vanilla Brain already understands: `LOOK_TARGET` (a `BlockPosTracker` at the noise, 50 ticks; the vanilla `LookAtTargetSink` turns the head) and, for loud noises, `HEARD_BELL_TIME = now`, exactly what a ringing bell writes. The vanilla behaviours `ReactToBell` (core) / `LocateHidingPlace` / `SetHiddenState` (hide package) then switch to the HIDE activity and end it 300 ticks later; vanilla does the hiding, also its "no raid here" check.
- **Never stuck in HIDE (QA finding, verified in bytecode).** `ReactToBell` re-sets HIDE every tick while `HEARD_BELL_TIME` exists, and only `SetHiddenState` erases it, which needs `HIDING_PLACE`; `LocateHidingPlace(32, ...)` only finds one from a home (bed) POI within 32 blocks or the `HOME` memory. A villager without a bed (trading hall) would hide until the chunk reloads. So: (1) the bell memory is only written when the villager has a `HOME` memory or a home POI within 32 blocks, otherwise it only looks (`noShelter` counter); (2) safety net: if our own value is still in the brain after 400 ticks (vanilla 300 + 100), we erase it and `HIDING_PLACE` and put the brain back on its schedule, as `SetHiddenState` does (`released` counter; a newer value from a real bell is left to vanilla); (3) a villager that hid is not sent again for 3600 ticks (3 min: at least 2.5 min of normal work), however much noise machines or voice chat make.
- **Hearing** every 10 ticks (staggered): loudest noise since the last check (walls attenuate). LOOK at loudness >= 0.15; HIDE for a fight (new noise source `FIGHT`, posted by `AFTER_DAMAGE` when a monster hits or is hit, range 12) at >= 0.3 and for any other noise at >= 0.6, at most once per 3 minutes. A fight is only posted when a villager is within its 12-block range, and fight noises hold at most 6 of the 32 noise-buffer slots and only replace other fight noises or free slots, so they can never push out the block-break/sprint noises monsters hear.
- **Busy = ignored** (counted `ignoredBusy`): sleeping, trading, passenger, no AI, a raid at its position, or activity panic/raid/pre_raid/hide/celebrate.
- **Gait.** Our smooth move control is installed (villagers use the plain `MoveControl`) and is FULL only while the villager is not busy; in panic, raid, hide etc. it is OFF (plain vanilla tick).
- Monsters do not hear `FIGHT` (mask `NoiseBuffer.MONSTER_MASK`), so the zombie/skeleton hearing is unchanged.

### Pillager (switch `monsters.tactics.pillager`)
`RangedCrossbowAttackGoal.stop()` clears the attack target and empties a charged crossbow (javap), so it must never be interrupted. The pillager goal therefore holds **no flags** and never touches navigation; it only adds `MoveControl.strafe` input (the vanilla bow-goal mechanism, which refuses to strafe off ledges) while the crossbow goal itself is running (found once in the goal selector; the crossbow goal does not set the aggressive flag in 1.21.1), has no path, sees the target and is within 8 blocks: BACK_OFF (target inside 5 blocks, until 6.5), SPREAD sideways away from a raider closer than 2.5 blocks (until 3.5). The side is chosen once per move. A patrol member held by `HoldGroundAttackGoal` (priority 2) is not touched, because the crossbow goal is not running then. Targets that are raiders: nothing.

### Vindicator (switch `monsters.tactics.vindicator`)
Priority 3 (above melee 4, equal to the raider hold-ground goal, and patrol members are excluded via `isPatrolling`, made accessible by the access widener). With two or more vindicators on one target (searched in a fixed 26-block box), the one nearest the target's facing charges straight in (vanilla); the others circle to side/rear slots on a 3-block ring (never across the target's face), budgeted paths every 10 ticks, and hand over to vanilla melee on arrival (within 25 degrees), after 60 ticks, inside 3.5 blocks, on target change, when starved, with no ground, or as soon as a granted path request finds no path (no retry storm on the shared budget). One flank per 5 s. The vindicator's melee goal is the plain `MeleeAttackGoal` in 1.21.1 (not a vindicator subclass); its `stop()` lowers the axe (`setAggressive(false)`) and its `start()` resets the attack cooldown to 0. So the flank keeps the vindicator aggressive, and a flank only starts when it has not hit for the 20-tick vanilla cooldown: the first hit after a flank is never earlier than vanilla's. Door breaking, raids, attacks, targeting stay vanilla. The smooth control shapes only our own moves (`setOwnMoveOnly`).

### Witch (switch `monsters.tactics.witch`)
Priority 1 above the vanilla ranged attack (2), whose `stop()` only resets its own timers. Short, time-boxed moves followed by a 40-tick vanilla-only pause: BACK_OFF from a target inside 4.5 blocks (about 7 blocks away), RECOVER below half health with the target inside 10 blocks (turn away, walk about 12 blocks, glance back, at most once per 15 s; a BACK_OFF switches straight into it), REPOSITION to a spot with a clear line 6-10 blocks from the target after 2 s without sight. A move whose granted path request finds no path ends at once with the usual pause (`noPath` counter) instead of re-pathfinding every tick. Potions (the healing drink is vanilla `aiStep`), aim, damage, targeting stay vanilla; a target that is a raider (healing allies in a raid) means nothing happens.

### Enderman (switch `monsters.enderman`)
Priority 7 (its vanilla stroll); freeze-when-looked-at (1), melee (2) and every target goal outrank it, and it does nothing while it has a target. A calm enderman that hears a noise of at least 0.25 (walls counted, fights not heard) turns toward it, drifts at speed 0.7 on budgeted paths, stops 6 blocks short (re-checked every tick) and lingers 3 s looking at the place. Sound never makes it hostile. Calm walking, also the vanilla stroll, goes through the smooth control. Staring, teleporting, block carrying, water and daylight stay vanilla.

### Water mobs: not done, on purpose (superseded by "Development prototype: water mobs" at the end)
The land foundation does not apply: cod/salmon/tropical fish use `FishMoveControl`, dolphins `SmoothSwimmingMoveControl`, drowned `DrownedMoveControl`, guardians `GuardianMoveControl`, squid have no move control (javap). `SmoothMoveControl.install` only replaces a plain `MoveControl`, and `PathBudget`/`Locomotion` are 2D ground logic. Schooling needs its own 3D steering on top of those controls; nothing was changed for water mobs.

### Config and diagnostics
New keys (default true, missing = true, read at server start): `monsters.tactics.pillager`, `monsters.tactics.vindicator`, `monsters.tactics.witch`, `monsters.enderman`, `villagers.enabled`, `villagers.hearing`, `villagers.hide`, `villagers.gait`. Startup log: `Wildlife config: tactics(pillager=.. vindicator=.. witch=..) monsters.enderman=.. villagers(hearing=.. hide=.. gait=..)`. `inspect` covers all five (villager: activity, busy reason, `brain untouched (lookTarget=.. heardBell=..)`, hearing counters, movement line; the others: mode, tactic counters, hearing, movement, goal budget). `debug true` adds name tags and logs `villager <id> LOOK|HIDE <SOURCE> loudness=..` and `tactic <species> <id> t=.. A -> B ...`. Nothing visible to players was added (commands and debug tags are developer English), so no lang entries.

### Evidence (headless server in the worktree, flat world, night, forceloaded, `debug true`, no player; all mobs therefore in tier FAR)
- `./gradlew --no-daemon check build` green; WildlifeSelfTest 359400 checks after the QA fixes (359058 before).
- Villager LOOK: `villager d3ac00bd LOOK EXTERNAL loudness=0.25 at 1010,-60,1000 t=416`, afterwards `inspect` `brain untouched (lookTarget=true heardBell=-)`.
- Villager FIGHT noise and busy: zombie vs. iron golem, `villager d3ac00bd LOOK FIGHT loudness=0.16 at 1011,-60,1007 t=976`; another villager `last=ignored FIGHT 0.26 (activity:panic)`.
- Villager HIDE via the vanilla Brain (first version): `villager aeeecd0a HIDE EXTERNAL loudness=0.98 at 2498,-60,1996 t=418`, then `villager: activity=hide busy=activity:hide ... brain untouched (lookTarget=true heardBell=418)`, still `activity=hide` 12 s later. That villager had no bed: this was the stuck-in-HIDE bug QA found, fixed afterwards (below).
- Pillager: `tactic pillager 5bf0b704 t=253 VANILLA -> BACK_OFF dist=3.0 ... inRange=true`, `tactic pillager 9a8d1f4e t=249 VANILLA -> SPREAD dist=6.3 ... ally=1.0`, back to `HOLD` at 7.0-7.4 blocks with `strafeTicks=46..76`; crossbows kept charging (`charged=true` / `false` alternating), target kept (`target=iron_golem`).
- Vindicator: `tactic vindicator a5e97483 t=317 VANILLA -> FLANK dist=4.3 group=2 slot=90 order=1`, `FLANK -> VANILLA dist=3.2 ... lastEnd=arrived`; a second one `flanks=2 arrivals=1`; one flank ended `lastEnd=close`.
- Witch: `tactic witch 343e1571 t=373 VANILLA -> BACK_OFF dist=3.0`, after `damage ... 15`: `BACK_OFF -> RECOVER dist=5.0 ... health=42%`, `RECOVER -> VANILLA dist=6.6 ... health=73%` (vanilla healing potion drunk meanwhile).
- Enderman: hears `EXTERNAL loudness=0.37 ... 15.1 blocks away` -> `step=DRIFT`, then `step=LINGER lingerLeft=45 stops=1` at `6.0 blocks away`, later `IDLE`; never targeted anything.
- After the QA fixes (noon, one villager 3 blocks from a placed bed, one 400 blocks away without bed, same loud test noise for both):
  - without bed: `villager 26e92793 LOOK EXTERNAL loudness=0.98 at 4395,-60,3994 t=398`, `activity=idle ... heardBell=-`, `noShelter=1 ... home=false`, still `activity=idle` 23 s later;
  - with bed: `villager 48e8c13b HIDE EXTERNAL loudness=0.98 at 4000,-60,4000 t=399`, 3 s later `activity=hide ... heardBell=399 ... hideCooldownLeft=3544 home=true`, 23 s later `activity=idle ... heardBell=-` (vanilla ended the hiding); the same loud noise again: `villager 48e8c13b LOOK EXTERNAL loudness=0.98 ... t=859` with `hideCooldownLeft=3084`;
  - zombie killed by an iron golem 90 blocks from any villager: `noises` lists `0 noise(s) within 64 blocks` (no fight noise posted);
  - vindicators: three flanks (`lastEnd=close`, `arrived`, and `no path` from the new NO_PATH end), afterwards `aggressive=true` while fighting.
- Fixed from the run: pillager strafe never fired (relied on the aggressive flag), witch flee spot often null (`noSpot=8`, land fallback added), vindicator group box smaller than flank range (rear-slot fallback); the vindicator box fix was not re-run.

### Not shown / not verified
- Nothing with a real player (stare, player-triggered targeting, damage feel, smoothness to the eye); all mobs ran in tier FAR.
- Raids and patrols: not observed in this run; see "Raids and patrols: observed" below for the later headless run.
- Witch REPOSITION (lost sight) not triggered; witch healing raid allies not observed.
- Enderman with a carried block, in water or daylight, or after a player stare not tested.
- Villager gait smoothness and trading/sleeping yields only from code and the counters; villagers had no beds/workstations (activity `rest`).
- Vindicator flank with three or more at once: only two flanked in the same fight; slot spread among four not seen.
- QA fixes: the bell safety net (`released`) never fired in a run (with the hiding-place check it only covers corner cases, e.g. a bed POI the brain cannot path to); it is covered by the self-test only. `aggressive=true` was not caught by an inspect during a running flank (only after it), and the flank-timing rule (no flank within 20 ticks of a hit) was not observed separately. A fight noise posted near a villager was not re-run after the villager-range gate (shown before the gate). The witch NO_PATH end and the `noPath` counters were not triggered in a run.

### Client checklist for the owner
1. Village at night: make noise (break blocks) near villagers: they look over; fight a zombie near them: some hide (bell behaviour), then come back.
2. Pillager patrol / outpost: crossbows keep firing; when you rush one it backs off a bit; they do not stand inside each other. A raid runs as before (waves, banner, celebration).
3. Two or three vindicators: one charges, others come around your sides/back.
4. Witch: she backs off when you get close, retreats while drinking when hurt.
5. Enderman: noise makes it turn and wander a little closer, never right up to you; staring, teleporting and block carrying as in vanilla.
6. Switch each key off: exactly vanilla.

### Raids and patrols: observed
Headless test server (flat world, Normal, 1.21.1), same scenario once with the mod set (`monsters.tactics.pillager/vindicator/witch=true`, `villagers.enabled=true`) and once with the vanilla set (those four keys `false`); fresh world each time, `tick sprint` for speed.

**Method.** Debug probe `entity/RaidDebug` (registered with the wildlife command):
- `jonacraft_wildlife raid start` starts or extends a raid at the command position for a Fabric `FakePlayer`, so no real player and no Bad Omen are needed: 5 waves on Normal.
- `raid status` logs the raid state, raiders by type, still-standing raiders (moved at most 1 block for 10 s or more, with target, sight, mode and running goals), villager brain activities, the path budget and counters since `raid reset`.
- The counters are pillager shots and hits, vindicator hits, witch potions on allies (healing/regeneration) and on enemies, hits on villagers and golems, and deaths by type.

Scenarios:
- Two villages, each with 8 villagers, 8 beds, 8 workstations and a bell. The villagers claimed their POIs for 2400 ticks before the raid.
  - Village A is open, with 4 normal iron golems.
  - Village B has its villagers in a closed glass hall, with 6 iron golems of 300 HP outside, so the raid can be won and the villagers survive it.
- Mass: 40 summoned raiders (24 pillagers with crossbows, 12 vindicators with iron axes, 4 witches) around 4 NoAI golems with 1000 HP, 1200 ticks.
- Patrols: two summoned patrols (`PatrolLeader`/`Patrolling`/`patrol_target`, leader plus 3, crossbows) with the target 200 blocks away; the second meets a NoAI golem after 60 blocks.
- Hit rate: 3 repetitions of 12 vindicators and 6 pillagers around 4 NoAI golems, 1200 ticks each.

| | Mod | Vanilla |
|---|---|---|
| Village A (open): result, waves, ticks active | loss, 5/5, 5517 | loss, 5/5, 5689 |
| Village B (defended): result, waves, ticks active | victory, 5/5, 11214 | victory, 5/5, 8928 |
| Raid (both villages): pillager shots / hits | 287 / 225 | 186 / 157 |
| Raid: vindicator hits; witch potions on allies | 51; 54 | 41; 54 |
| Mass (1200 ticks): pillager shots / vindicator hits | 558 / 102 | 514 / 104 |
| Hit-rate test, 3 reps: vindicator hits | 301 / 293 / 284 | 301 / 300 / 295 |
| Hit-rate test, 3 reps: pillager shots (hits) | 126 (78) / 125 (67) / 125 (70) | 120 (71) / 122 (63) / 122 (54) |
| Patrol, free run: leader x after 1600 ticks (start 1000) | 1156, members within 3 blocks | 1155, members within 3 blocks |
| Patrol facing a golem: held at | x ≈ 1025-1030 (31-36 blocks off) | x ≈ 1025 (same) |

How the table reads:
- Raid times are single samples. An earlier pair with village B still open gave mod loss 4/5 in 4351 and loss 5/5 in 7043, vanilla loss 5/5 in 4970 and 4718. The spread between runs is as large as the difference between mod and vanilla.
- The longer mod victory at B (11214 against 8928) comes from one sample. No raider at B stood still for 10 s or more in any sample.

Observed in both configs:
- Raiders reach the village and attack golems and villagers. Waves advance, a raid ends in a loss when the last villagers die (village A) or in a victory (village B), and it is `stopped` after the end phase.
- After a loss, the remaining raiders loiter in the empty village with no target and run vanilla goals (`mode=VANILLA`). This is the same in vanilla.
- Village B villagers (mod): activity `pre_raid`/`raid` throughout the raid, `idle=8` in every sample after the victory. Village A villagers (mod): `pre_raid`, `raid` and `panic`, as in vanilla.
- Patrol members follow the leader and the group moves to the target. Facing a golem, both configs hold at range (vanilla `HoldGroundAttackGoal`), and the pillagers keep their patrolling flag.
- Path budget with about 40 raiders (mod): 36-160 path requests per 200-tick window, 2-10 granted without a path, 0 starved, 0 refused by the shared budget (6 per tick).
- An early run showed raiders frozen for 390 s. They had crossed into a chunk outside the forceloaded area, which is not entity-ticking: a test artifact, fixed by forceloading ±136 blocks.

**No mod defect found**; nothing was changed in the raider or villager goals.

Not shown:
- No real player: no Bad Omen or Raid Omen bonus wave, no hero effect, no player-triggered targeting; all mobs in tier FAR.
- Villagers ringing the bell and the `celebrate` activity were not counted or seen in the samples (sampled every 1000 ticks).
- Witch REPOSITION/back-off during a raid was not counted separately.
- Vindicator door breaking (Hard only) not tested; the villages had no houses or doors.
- Flank-path starvation under the budget was never reached (the budget refused nothing). 30-50 raiders all needing new paths in the same tick was not forced.
- Raid outcomes and timing are one or two samples per config; patrols one sample each.
- Patrols spawned naturally (`doPatrolSpawning`) and outposts not tested; the patrols were summoned with NBT.

## Development prototype: deer calves and deer sounds
Pure rules in `DeerLogic` (checked in `WildlifeSelfTest.deerFamily`); adapter in `entity/DeerEntity` and `entity/DeerGoal`.

### Calves
- **Breeding food: apples and sweet berries** (fruit that deer browse in the wild; both are easy to get early; wheat is left out so a player with wheat does not lead cows and deer at once; sweet berries also tempt foxes, as in vanilla). Vanilla `BreedGoal` and `TemptGoal` (priority 2/3, under the panic goal): two fed adults make a calf, a fed calf grows faster, a player holding either fruit is followed and is not counted as a threat by the deer's own perception.
- **Mother**: the parent without antlers when exactly one of the two has antlers, otherwise the first-fed parent (`DeerLogic.chooseMother`). Saved as the UUID tag `Mother` (read only while the deer is a baby); cleared when the calf grows up.
- **Spawn egg on a deer** (vanilla route `SpawnEggItem.spawnOffspringFromSpawnEgg` -> `getBreedOffspring`): on an adult the calf's mother is that adult; on a calf the new calf gets the same mother (a sibling).
- **Growth**: vanilla age, -24000 to 0 (one in-game day). The server syncs the growth in whole percent every 2 s (`DATA_GROWTH`), the client scales the fawn model from 0.5 (newborn) to 0.72 (just before adult); hitbox 0.6 of the adult. At age 0 the deer switches to the adult model and texture (antlers appear for the 40 % of individuals with antlers, by UUID).
- **Natural calves**: for natural and chunk-generation spawns the herd shares one group data object; vanilla's random babies are off for deer, instead each member after the first is a calf with chance 0.35 if a doe of the herd is still without a calf, aged -24000..-6000, and that doe is its mother. Commands and spawn eggs never create natural calves.
- **Calf behaviour** (`DeerLogic.calfMode`): STAY within 3.5 blocks (copies its mother's grazing, glances around, looks at her), FOLLOW when farther (walk; trot beyond 8 blocks; hysteresis: stops at 1.8), LIE_BY when the mother lies within 4 blocks, RUN_TO_MOTHER (sprint, urgent path) when she flees or the calf itself perceives a threat. A calf more than 8 blocks from its calm mother bleats (at most every 4 s); she answers by turning to it and walks back to it in her next idle slot (`motherReturns`, beyond 8 blocks).
- **Herd protects calves** (`fleeStep`): in a flight each adult looks at its own calves and every calf of the herd within 10 blocks; a calf counts as lagging only if it is on the threat side of the adult. Lag over 3 blocks: the adult slows to a trot; over 7: it stops, turns to the calf in the alert posture and waits, unless the threat is within 4 blocks (then it trots on).
- **Orphans**: a calf without a loaded living mother for 5 s adopts the nearest doe within 24 blocks, else the nearest adult.
- **Model** (`DeerModel.createFawnLayer`, texture `deer_fawn.png`, original, 64x32): its own build, not the adult scaled down: shorter 7-pixel barrel, relatively larger 5x4x5 skull, big ears, short muzzle, long thin legs (9 pixels against a 5-pixel-tall body), no antlers; rufous coat with a darker dorsal line and rows of cream spots along the back and flanks, pale throat, belly and tail underside, same hoof and nose colours as the adult. Graze, alert, flight and lying poses use the same pose code with fawn-specific constants.
### Sounds (`entity/WildlifeSounds`, files and provenance in `wildlife/SOUND_SOURCES.md`)
- All 18 files are original syntheses, labelled as such. No CC0/PD deer recording was found: Commons deer recordings are CC BY-SA only, and the only PD hit is an elk bugle. The files are mono OGG, level-matched to measured vanilla animal loudness.
- Events, each with an en_us/de_de subtitle:

  | Event | Files | Subtitle (en_us / de_de) |
  |---|---|---|
  | `entity.deer.ambient` | 3 | "Deer grunts" / "Hirsch brummt" |
  | `entity.deer.alarm` | 2 snorts, 1 bark | "Deer snorts in alarm" / "Hirsch schreckt" |
  | `entity.deer.hurt` | 3 | "Deer hurts" / "Hirsch nimmt Schaden" |
  | `entity.deer.death` | 2 | "Deer dies" / "Hirsch stirbt" |
  | `entity.deer.calf` | 3 | "Fawn bleats" / "Kitz fiept" |
  | `entity.deer.step` | 4 | vanilla "Footsteps" |
- When each sound plays:
  - The vanilla ambient timer is set to an average of 20 s (deer are quiet). Calves use the calf bleat for ambient and hurt.
  - The alarm snort plays when an adult that saw the threat itself starts to flee, at most every 10 s.
  - A calf bleats when it calls for its mother, and the mother answers with a contact grunt, at most every 4 s.
  - A dying calf is pitched up.
  - Step volume is 0.15 for adults and 0.1 for calves (calves also at pitch 1.3).
- Category NEUTRAL, like vanilla animals. The atmosphere mod's `volume.animals` slider only scales its own emitters, not entity sounds, so it does not apply here.
- `inspect` (adult) counts `alarms=`.

### Diagnostics
- `inspect` shows a `family:` line, for a calf `family: calf age=.. growth=.. mother=<uuid8> motherLoaded=.. motherDist=.. mode=.. calls=.. adoptions=..`, for an adult `family: adult age=.. inLove=.. calves=.. nearestCalf=.. calfLag=.. fleeStep=.. waits=.. slowed=.. returns=.. answers=.. alarms=..`.

### Evidence (headless server in the worktree, flat world, forceloaded, no player; all deer in tier FAR)
- `./gradlew --no-daemon check build` green; WildlifeSelfTest 369131 checks (including `deerFamily`).
- **Follow, call and answer.** The calf was summoned 12 blocks from its mother:
  - `family: calf age=-23981 growth=0.00 mother=00000011 motherLoaded=true motherDist=12.0 mode=FOLLOW calls=1`. The mother at the same time shows `answers=1`.
  - 3 s later: `motherDist=7.1 mode=FOLLOW`.
  - 15 s later: `motherDist=2.5 mode=LIE_BY`, with `posture=LIE`.
  - `data get ... Mother` gives `[I; 17, 0, 0, 1]`.
- **Breeding.** Both adults had `data merge ... {InLove:600}`. Afterwards there was a new deer with `Age -23759` and `Mother [I; 17, 0, 0, 1]`, and the parents had `Age 5758` (vanilla breeding cooldown).
- **Herd waits for a calf.** A NoAI wolf stood 6 blocks from a doe, and her calf was frozen with NoAI 9 blocks behind her on the wolf's side.
  - The doe: `action=FLEE ... posture=ALERT` and `family: adult ... calves=1 nearestCalf=9.0 calfLag=9.0 fleeStep=WAIT waits=1 ... alarms=1`. A nearby antlered adult with no calf in range fled at `fleeStep=RUN` with `alarms=1`.
  - After the calf was released: calf `mode=RUN_TO_MOTHER motherDist=9.0`, then the doe `calfLag=4.6 fleeStep=SLOW slowed=1`, then `calfLag=1.3 fleeStep=RUN`. The calf reached `motherDist=1.5`.
- **Second-hand alarm gives no snort.** A calf startled with `scare` ran to its mother (`mode=RUN_TO_MOTHER motherDist=1.0`). She fled from the herd alarm with `alarms=0`.
- **Orphan.** After `kill` of the mother, the calf showed 10 s later `mother=00000023 ... adoptions=1 calls=3`, and `data get ... Mother` gave `[I; 35, 0, 0, 1]`.
- **Growing up.** After `data merge ... {Age:-60}`: `family: calf age=-60 growth=1.00`. 6 s later: `Age 0`, `Found no elements matching Mother`, `family: adult ... calves=0`.
- In one run, a doe with only a weak wolf threat (9.5 blocks) did not flee when her calf fled first-hand. She went to `posture=ALERT` and stayed IDLE. This comes from the existing herd-alarm and mind thresholds, which were not changed here.

### Not verified
- **Everything visual.** The fawn model, texture and proportions in the game, the scaling with growth, the poses and the shadow were only checked in an offline preview renderer that mirrors the model code. Whether the model switch at age 0 looks clean is also unverified.
- **Every sound.** The files were checked only by measurement and spectrograms; nobody has listened to them. Whether they read as "deer", how loud they are next to vanilla animals in the game, and whether the subtitles show up are all unverified. That the alarm, call and answer sounds are actually emitted is shown only through the counters, not on a client.
- **Spawn egg on an adult or a calf.** This needs a player. Only the vanilla code path was read with javap.
- **Natural calves in herds.** The flat world has none of the deer biomes, so no natural or chunk-generation herd was observed. Only the pure rule was tested.
- **Feeding.** A player feeding apples or berries, tempting, and feeding a calf to speed its growth all need a player and were not tested. Breeding was started with the `InLove` tag instead.
- **The mother walking back to a far calf in an idle slot.** The `returns=` counter was never seen above 0: in the run the calf always came to her first.
- **Calves with mothers in unloaded chunks.** These adopt after 5 s, which is by design but was not observed across a chunk border.
- **Real-player behaviour.** All deer ran in tier FAR, and nothing was tested with a real player nearby (tier NEAR, smoothness to the eye).

### Client checklist for the owner
1. Spawn egg on a deer: a spotted fawn appears and keeps close to that deer, and lies down beside her when she rests.
2. Feed two deer apples or sweet berries: hearts, then a fawn. Holding the fruit makes deer follow you instead of fleeing.
3. Walk away with the mother on a lead (or push the calf away): the fawn bleats ("Kitz fiept") and the doe grunts back and comes.
4. Sprint at a herd with a fawn behind: the first deer snorts, the adults run, and the doe holds back or trots until the fawn catches up.
5. Listen: are the ambient grunt, snort and bark, hurt, death, fawn bleat and steps believable, not too loud and not too quiet next to cows and goats? Are the steps audible but soft?
6. Look: is the fawn readable as a young deer (head, ears, legs, spots)? Does it grow smoothly, and does the switch to the adult look acceptable?

### Review fixes (these replace the "Herd protects calves" and "Orphans" bullets above)
- **Holding back for a calf** (`DeerLogic.fleeStep`, re-evaluated every tick of a flight):
  - Only the calf's own mother stops and waits, and only for at most 60 ticks in total (`WAIT_CAP_TICKS`). After any hold that ends while the calf is still behind, a 200-tick cooldown follows (`HOLD_COOLDOWN_TICKS`), during which she does not hold again.
  - Other adults never stop for someone else's calf. They only trot, for at most 40 ticks.
  - A calf that is leashed, riding, or not getting at least 0.5 blocks nearer per 20 ticks holds nobody (`CALF_HELD`).
  - Every tick, the threat entity's position and the calf's lag are read again. The hold ends in a full run in any of these cases:
    - the threat is within 4 blocks (`THREAT_CLOSE`)
    - the threat has come 1.5 blocks closer since the hold began (`CLOSING`)
    - the adult, the calf, or a herd member within guard range took damage during this flight (`HURT`)
- **Orphan calls**: a calf without a mother calls only 3 times (`ORPHAN_CALLS`), with gaps of 80, 160 and 320 ticks. After that it makes only its normal ambient sound. The count resets when it has a mother again.
- **When a calf adopts** (`DeerLogic.shouldAdopt`):
  - After 100 ticks, if its mother is known dead or it never had one. "Known dead" means the calf saw her dying, or saw her removed as KILLED. This is saved as `MotherDead`.
  - After 6000 ticks (5 minutes), if she is only out of reach (unloaded, or in another dimension).
  - After such a late adoption, the real mother is remembered as `BirthMother`. As soon as she is loaded and alive again, the calf goes back to her.
  - A failed search for a foster mother is retried every 100 ticks.
- **Which foster mother** (`DeerLogic.pickFoster`): all adults within 24 blocks are considered, in any order. The calf prefers, in this order:
  1. the nearest doe without a calf of her own
  2. the nearest doe
  3. the nearest adult without a calf
  4. the nearest adult
  
  Whether a doe has a calf is worked out from the `Mother` tags of the calves in the same (slightly wider) entity query.
- **Fawn shadow**: `MobRenderer.getShadowRadius` already multiplies by `getAgeScale()` (checked with javap). `DeerRenderer` now overrides `getShadowRadius` and returns the drawn size, so the shadow is no longer scaled twice.
- **inspect** has new fields:
  - adult: `lagCalf=own|other|- hold=<reason> holdEnd=<reason> waited=..t cooldowns=..`
  - calf: `motherDead= motherLost=..t birthMother= orphanCalls= reunions=`

#### Evidence (headless server in the worktree, flat world, forceloaded, no player)
- WildlifeSelfTest covers:
  - the hold rules: the cap, the limit for others' calves, held calf, hurt, cooldown, close and closing threat, and a stuck-calf sequence
  - orphan call decay
  - adoption timing
  - foster choice, including 20 unsorted candidates
- **NoAI calf** 9 blocks behind its mother, on the side of a NoAI wolf that stood 6 blocks from her:
  - The mother first showed `fleeStep=WAIT hold=WAITING waited=15t`.
  - About 0.5 s later: `fleeStep=RUN hold=COOLDOWN holdEnd=CALF_HELD waited=20t cooldowns=1`.
  - She then kept running: `calfLag` rose from 9.2 to 19.9 over 4 s.
- **Leashed calf** (with AI, tied to a fence) behind a wolf: its mother showed `fleeStep=RUN hold=CALF_HELD waits=0` from the first inspect on, and `calfLag` rose from 7.6 to 21.9. The calf showed `mode=RUN_TO_MOTHER motherDist=19.1`.
- **Mother killed**:
  - The calf showed `motherDead=true` 7 ticks after `kill`.
  - It adopted after more than 107 ticks: `mother=00000078 adoptions=1`. That is the free doe 12 blocks away. It did not pick the stag 2 blocks away, or the doe 4 blocks away that has her own calf.
- **Mother out of reach** (her UUID was not loaded anywhere; a doe stood 3 blocks away): at `motherLost=830t` the calf still had `adoptions=0` and `orphanCalls=3`, and it made no further call between `motherLost=630t` (third call already made) and `830t`.
- **Returning birth mother**: a calf with `Mother`=00000092 and `BirthMother`=00000091 was observed. 3 s after 00000091 was summoned it showed `mother=00000091 reunions=1`, then `motherDist=1.9 mode=LIE_BY`.

#### Not shown on the server
- **Herd members slowing for another adult's calf.** The only other adult in the NoAI scene stood just over 10 blocks from that calf and showed `hold=NO_CALF`. The 40-tick limit is covered only by the self-test.
- **The `HURT` and `CLOSING` exits**: covered by the self-test only.
- **A real 6000-tick absence ending in adoption, and a mother that is unloaded across a chunk border** (not a missing UUID). Neither was observed.
- **The fostered calf in the "mother killed" scene stayed FOLLOW at about 10.6 blocks for 30 s** and did not reach its foster doe. Several NoAI deer stood in a line between the two. The cause was not investigated: it may be those blocking entities, or a follow-path problem. In the reunion scene the calf did walk to its mother.


## Development prototype: water mobs
Branch `agent/wildlife-water-mobs` (base `agent/core-dev-candidate-3`). Exact vanilla types only. The pure maths is in `SchoolLogic` and is tested in `WildlifeSelfTest`; the entity glue is in `entity/FishSchoolGoal` and `entity/FlockGate`. Each species has its own switch (default on). With the switch off, nothing is attached or replaced and the mob is completely vanilla.

### Fish schools (`minecraft:cod`, `minecraft:salmon`, `minecraft:tropical_fish`; `minecraft:pufferfish` separately)
- **How vanilla fish move (javap).**
  - `AbstractFish` goals, by priority:
    - 0: panic.
    - 2: flee from players within 8 blocks.
    - 4: random swim (`canRandomSwim() = !isFollower()`).
  - Schooling fish add `FollowFlockLeaderGoal` at 5. It has no flags. It recruits followers within 8 blocks, and its tick paths each follower straight at the leader every 10 ticks.
  - `FishMoveControl` only moves along a path (`MOVE_TO` with navigation not done). Otherwise it sets speed 0 and adds +0.005 lift per tick while the eye is in water.
  - In water, `travel` damps the velocity by 0.9 per tick and adds -0.005 when there is no target.
- **School goal.**
  - Runs at priority 3 with the MOVE flag. That puts it above the random swim; panic and fleeing from players still interrupt it, exactly as before.
  - It does not pathfind. It sets the velocity directly each steering tick, minus the 0.005 lift, and turns body and head toward the movement, at most 14° per tick.
  - Every think it reads:
    - neighbours: one `getEntities` pass whose predicate keeps the nearest 6 of the same type itself (no list, no sort; see "QA fixes" below);
    - predators: axolotl, dolphin, drowned, guardian, elder guardian;
    - the nearest player within 12 blocks;
    - about 8 blocks: 5 probes 2 blocks ahead (forward, ±45°, up and down 35°), plus water 1 and 2 blocks above and 1 below. A probe counts as free when the block is loaded, the fluid is water and the block does not block motion.
  - It allocates nothing per tick: preallocated arrays, a reused input object and a mutable block position.
- **Boids, in `SchoolLogic.steer`.** The desired velocity is the sum of:
  - **Cohesion:** a pull to the centroid of the neighbours, only beyond a comfort distance.
  - **Separation:** a push out of personal space. Two fish in exactly the same spot still separate.
  - **Alignment:** with the neighbours' velocities. It fades out for a fish far from the others, so a straggler closes up first instead of swimming parallel forever.
  - **Leader pull:** weak, toward the vanilla leader.
  - **Shared wander heading:** computed from the vanilla leader's UUID and the game time, so every fish of a school gets the same heading at the same tick and the school turns together without messages. At most about 2.5° of heading change per tick.
  - **Avoidance:** pushes away from blocked probes and pulls toward the first free one; with everything blocked, it turns back. Weighted 2.5×, so a wall always wins.
  - **Depth:** surface right above pushes down hard, near the surface gently; the bottom pushes up.
  - **Flee vector.**

  Then:
  - The climb angle is capped.
  - The speed is the species' cruise speed (cod 0.060, salmon 0.068, tropical 0.050 b/t). It is raised when the others are ahead and lowered to as little as 55 % when they are behind (that is what merges two half-schools), and set to the burst speed when fleeing.
  - `velocityStep` limits the turn (8 to 12° per tick by species) and the acceleration (0.012 b/t per tick).
  - On top of that: with the surface right above, the velocity never points up; with the bottom right below, never down.
- **Search radius.** Twice the social radius (10 blocks for cod and salmon, 8 for tropical fish), and 3.2× while regrouping, so split-off fish see the school again. The nearest 6 are used either way.
- **Scatter and regroup.**
  - Triggers:
    - a predator within 5 blocks;
    - a player within 4 blocks;
    - a player within 12 blocks who closed in by at least 0.05 blocks per tick since the last think;
    - a neighbour of the same type that saw the threat itself (one-hop alarm; the alarm is not passed on further).
  - 30 ticks of burst away from the threat. Fish split sideways by their side of the threat–school line, like a fountain; a fish exactly on the line picks a side from its seed. The leader pull is off during this.
  - Then 160 ticks of REGROUP: doubled cohesion and the wider search.
  - Most players within 8 blocks trigger the vanilla flee goal first (priority 2), which then simply takes over.
- **FlockGate (vanilla school bookkeeping unchanged).**
  - The vanilla `FollowFlockLeaderGoal` instance is removed and re-added at its own priority inside a wrapper.
  - The wrapper passes `canUse`, `canContinueToUse`, `start` and `stop` straight through, so vanilla keeps recruiting followers, picking leaders and counting `schoolSize`.
  - Only the tick (the path to the leader) is skipped, and only while the school goal is steering. In every other state it runs as before.
  - The access widener opens `AbstractSchoolingFish.leader` and `schoolSize` for reading.
- **Tiers.**
  - Every 20 ticks the goal measures the nearest player: ACTIVE ≤ 16 blocks, NEAR ≤ 48, else FAR, with the usual hysteresis.
  - ACTIVE thinks every 5 ticks and steers every tick. NEAR thinks every 10 and steers every 2nd tick, staggered by entity id.
  - In FAR the goal does not run at all, so the fish is pure vanilla.
  - Because a headless server has no player, `fishtier <auto|active|near|far>` forces the tier (test aid).
- **Yields to vanilla when:**
  - the fish is out of water (vanilla flopping);
  - it is a passenger, leashed, or has a target;
  - the tier is FAR or the switch is off;
  - a pufferfish is puffed.
- **Buckets and despawning.** Nothing is saved and no name tag is set. A name tag would stop despawning, so the debug name tags are deliberately not used for fish. `FromBucket` and `requiresCustomPersistence` stay purely vanilla, and a bucketed fish (new entity on release) simply gets a fresh goal.
- **Pufferfish (`water.pufferfish`).** Solitary: they only keep their distance (separation, 2 blocks) and drift slowly at 0.025 b/t with their own wander, avoidance and depth. They never scatter, because puffing (vanilla, priority 1, flagless) is their defence, and the goal yields while they are puffed.

### Config and diagnostics
- **Keys.** New keys, default true; a missing key also counts as true:
  - `water.enabled` (master switch);
  - `water.cod`, `water.salmon`, `water.tropical_fish`, `water.pufferfish`.

  They are independent of `monsters.*` and `animals.*`. Startup log: `Wildlife config: water(cod=.. salmon=.. tropical_fish=.. pufferfish=..)`.
- **`inspect`** covers the four fish:
  - species, tier (marked `(forced)` when forced), mode (SCHOOL/LEAD/SOLO/SCATTER/REGROUP/YIELD/VANILLA), running, yield reason;
  - neighbours and the vanilla school role (`follows <id> at d`, `leads n`, `alone`);
  - surface and bottom flags, blocked probes, escape probe;
  - velocity and cruise speed, threat with distance and approach speed, scatter and regroup time left, alarm hop, side, scatter count;
  - `fromBucket` and persistence.
- **`school`** prints and logs one line per species within 48 blocks: n, inWater, running, mode counts, centroid, spread (mean distance to the centroid), maxSpread, mean nearest-neighbour distance, and minimum water above a fish (capped at 4).
- **`debug true`** logs `fish <type> <id> scatters from <threat> at d blocks (hop h)`.
- No lang entries, because nothing is visible to players: commands and log lines are developer English.

### Evidence, fish (headless server in this worktree, flat world, forceloaded, no player, tier forced)
- **Setup.**
  - A 24×10×24 water tank, `fill 1 -59 1 24 -50 24 water` inside a hollow glass box. The top is open, so the water surface is at -50.
  - Fish summoned at scattered positions: 10 cod, 6 salmon, 6 tropical fish, 3 pufferfish, plus 1 cod with `{FromBucket:1b}`.
  - The `school` command was run at intervals.
- **Run 3** (the final code of this group), spread = mean distance to the centroid:
  - **Baseline, `fishtier far`, pure vanilla, 15 s after summoning:** `school COD n=11 ... modes={YIELD=11} spread=7.17 maxSpread=12.10 nearestNeighbour=3.13`, `SALMON ... spread=6.63`.
  - **`fishtier active`:**
    - after 10 s: COD `spread=5.11`, SALMON `3.35`;
    - after 20 s: COD `spread=1.58 maxSpread=2.14 nearestNeighbour=1.03`, SALMON `1.37`;
    - after 50 s: COD `spread=1.49`, SALMON `1.15`, TROPICAL `1.44`.

    The tropical fish formed two vanilla schools of 3 (`LEAD=2`). Each school was tight early on (nearest neighbour 0.74 at 20 s), but the two stayed about 18 blocks apart (spread 8.93) until they met and merged (`spread=0.57` at 35 s). Pufferfish stayed `SOLO`, at a mean nearest-neighbour distance of 4.7–7.3 blocks.

    Every fish was `inWater` the whole time, and `minWaterAbove` was ≥ 2 for cod and salmon in every sample after the start, i.e. at least two blocks of water above every fish.
  - **Predator: a NoAI axolotl summoned at a random cod.**
    - Log: `fish salmon f6a98bf6 scatters from axolotl at 4.9 blocks (hop 0)`, then `fish salmon c5fd9ded scatters from alarm:axolotl at 3.9 blocks (hop 1)` and four more alarm hops.
    - COD after 3 s: `modes={SCATTER=11} spread=2.89 maxSpread=4.29` (before: 1.49).
    - After the axolotl was killed: REGROUP `spread=3.17`, then SCHOOL `2.62`, and 30 s later `1.46`.
  - **`fishtier near`:** schools stay together, with COD `spread=1.46` and `running=11`. **Back to `fishtier far`:** `running=0 modes={YIELD=11}`.
  - **Counts unchanged at the end:** `Test passed, count: 11` (cod), `6`, `6`, `3`.
  - **Bucket fish:** `Cod has the following entity data: 1b`, and inspect shows `fromBucket=true persistent=true`. It had joined a vanilla school (`vanilla=follows 24b946f4`), so buckets and despawn protection are untouched.
- **Runs 1 and 2** found two faults, both fixed and covered by self-tests:
  - After a scatter, cod split into two groups about 20 blocks apart and stayed apart (spread 7–10, maxSpread 16–18), because the search radius (5) was smaller than the gap. Fixed by the wider search and the regroup factor.
  - A straggler kept swimming parallel to its school. Fixed by fading alignment with distance and by the catch-up speed.
- **Self-tests** (`fishSchools()`):
  - unit checks of every rule;
  - a pure 1600-tick simulation of 10 fish per species with 3 seeds each, in the same 24×10×24 tank, with solid walls and the adapter's think and steer cadence. Mean spread over the last 300 ticks before the scatter is 1.0–1.5 (start 6.8–8.8); the scatter opens it more than 1.5×; mean spread over the last 200 ticks is below 2.5; no fish ever leaves the water, none ends in the top half block, and no NaN;
  - a straggler 7.5 blocks out rejoins;
  - pufferfish space out.

  WildlifeSelfTest: 1110348 checks.

### Not shown (fish)
- **Anything a player sees.** Smooth turning on screen, the look of a school turning together, whether the velocity sync looks jerky on the client (vanilla sends fish motion only with the position updates). No client was started.
- **A real player swimming at a school.** The approach trigger and the "player within 4" trigger only ran in self-tests. On the server only the predator path was triggered.
- **Natural oceans and rivers:** waves, kelp, slopes, currents, many schools at once, performance with hundreds of fish. Only the glass tank was tested.
- **Fish touching a wall or the surface.** Not measured directly; only via `minWaterAbove` and `inWater` counts.
- **Bucketing or releasing a fish by hand.** Only `FromBucket` set by command was checked.

### Client checklist for the owner (fish)
1. In an ocean, dive near a cod or salmon school: do the fish swim as one group that turns together, without jitter, and keep off the surface and the shore?
2. Swim fast straight at them: they burst apart sideways and come back together within a few seconds.
3. Catch a fish in a bucket and release it: it behaves like the others and does not despawn.
4. Tropical fish around a reef: smaller, tighter groups; pufferfish drift alone and still puff when you come close.
5. Set `water.cod=false`: cod behave exactly like vanilla again.


### Dolphin, squid and glow squid (careful additions)
- **Dolphin pod return (`water.dolphin`, `entity/DolphinPodGoal`, priority 3, MOVE).** A dolphin that has strayed more than 10 blocks from the centre of the other dolphins within 24 blocks (up to 4 nearest, at least one mate) swims back towards that centre plus a small personal offset (1.5–3 blocks), at 1.2× speed, via the dolphin's own path navigation and its vanilla `SmoothSwimmingMoveControl`. It stops when it is within 5 blocks, after 100 ticks, or when anything vanilla wants to act, then waits 200 ticks.
  - It only starts when no vanilla MOVE goal other than random swimming is running. Breathing (priority 0), treasure (1) and swimming with a player (2) outrank it anyway.
  - Further start conditions: no target, empty mouth (item play stays vanilla), air at least 1200 (breathing stays vanilla), no guardian within 10 blocks, not FAR.
  - Item play, boat following and fighting are not touched. Paths are shared with the land budget (`PathBudget`).
  - Known cost: the vanilla jump goal (priority 5, MOVE+JUMP) cannot start while a return runs (at most 5 s, then a 10 s cooldown). Jumps are delayed, not changed.
- **Squid and glow squid drift (`water.squid`, `water.glow_squid`, `entity/SquidDriftGoal`, priority 2, flagless).**
  - A squid with a player within 6 blocks (3 while the player sneaks; spectators ignored) or a guardian, elder guardian, drowned or axolotl within 8 blocks drifts away at 0.12 b/t, gentler than vanilla's own random swim (0.2).
  - If the water 2 blocks ahead is blocked, it tries turning 60° either way.
  - It only writes the same movement vector that vanilla's random movement writes. Ink, flee after a hit, tentacles and stranding stay vanilla.
  - It steps back completely for 100 ticks after being hurt (vanilla flee), out of water, as a passenger or leashed, and in the FAR tier.
- **Pure rules** live in `WaterLogic` (straggler test, pod progress, pod offset, squid threat radius, drift vector) and are covered in `dolphinsAndSquid()`.
- **Inspect** shows `pod:` (tier, state, running, yield reason, mates, centre distance, cooldown, air, returns/arrivals/giveUps/budgetRefusals) and `drift:` (tier, drifting, reason, threat and distance, vector, counts). The startup log line includes `dolphin=.. squid=.. glow_squid=..`.

### Evidence, dolphin and squid (headless server, flat world, two glass water tanks, no player, tier forced active)
- **Dolphin pod:** three dolphins together, one straggler in the far corner.
  - Straggler after 3 s: `state=return running=true ... mates=3 centreDistance=9.2 ... returns=1`.
  - 4 s later: `state=arrived ... arrivals=1`.
  - At 30 s it had drifted out to 10.0 again and started a second return (`returns=2`). Budget refusals stayed at 2–3.
  - `data get entity @s Air` read 4140 for all four dolphins: breathing is vanilla.
  - Afterwards the dolphins idle near the bottom: vanilla random swimming stops after 100 ticks without a player close by (`noActionTime`), so pod returns are rare on a headless server.
- **Squid vs a NoAI drowned 2 blocks away:**
  - `drift: ... drifting=true reason=drifting (turned 0) threat=drowned dist=2.7`;
  - x went 49.1 → 46.1 (4 s) → 43.2 (9 s), and the distance reached 7.9.
  - After `damage ... minecraft:mob_attack by` the drowned: `reason=hurt: vanilla flee`.
- **Glow squid vs a NoAI axolotl:** x 49.5 → 52.3 → 55.3, then `reason=calm` once out of range.
- **Counts unchanged:** 4 dolphins, 1 squid, 1 glow squid.
- WildlifeSelfTest: 1111379 checks.

### Not shown (dolphin, squid)
- **A real player.** Swimming with a dolphin, feeding it fish, the treasure hunt and squid reacting to a swimming player were not tested; no client was started.
- **Pod returns in a natural ocean** with players around (the case where vanilla dolphins actually wander), and many pods at once.
- **The look on the client:** whether the squid drift looks smooth (vanilla rotates the body from the movement vector) and whether dolphins visibly rejoin their pod.
- **Guardian and elder guardian near squid in a real monument.** Only drowned and axolotl were used as threats.

### Client checklist for the owner (dolphin, squid)
1. In a warm ocean, watch a dolphin pod for a minute: a dolphin that wanders off comes back to the group; jumping, swimming alongside you (Dolphin's Grace) and treasure leading after feeding raw cod still work.
2. Drop an item near dolphins: they still play with it.
3. Swim slowly towards a squid: it drifts away before you reach it; sneaking lets you get closer; hit it and it still inks and flees.
4. Set `water.dolphin=false` / `water.squid=false`: completely vanilla again.

### Drowned and guardian
- **Drowned hearing (`monsters.drowned`, `entity/DrownedGoal`, priority 7 = the vanilla random stroll, MOVE+LOOK).** Exactly `minecraft:drowned`. A drowned without a target walks to a noise it hears and searches there, using the zombie's hearing code (`MonsterGoal.listen`/`actHearing`; the global `monsters.hearing` switch also applies).
  - At night it takes up any audible noise. By day it takes one up only while it is in water and the noise is in water too (`WaterLogic.drownedHears`).
  - Go to water by day (1), trident and melee attacks (2), go to the beach at night (5) and swim up (6) all outrank it. Its move control stays the vanilla `DrownedMoveControl`, so hearing never fights the day/night water logic.
  - Thinking is tiered by the nearest player's distance (shared water tier, `fishtier` forces it).
- **Trident range (`monsters.tactics.drowned`, `entity/DrownedRangeGoal`, flagless).** The trident goal's `stop()` ends the throw charge, so this goal holds no flags and never touches navigation. It only acts while the vanilla trident goal is running and standing: trident in hand, path stopped, target within its 10-block radius and in sight.
  - Target inside 4 blocks: it backs off until 6.5.
  - On land it backs off with the vanilla strafe input (the move control will not step off ledges).
  - While swimming the vanilla swim control ignores strafing, so it gets a horizontal push of 0.012 b/t away from the target (about 0.11 b/t at the drag limit), only into free water.
  - Aiming, charging, throwing, melee drowned and targeting stay vanilla.
- **Guardian (`monsters.guardian`, `entity/GuardianGoal`, priority 7 = the vanilla random stroll).** Exactly `minecraft:guardian`. **The elder guardian is completely untouched** (no goal attached).
  - The laser goal (4) outranks it, and the goal does nothing while there is a target. The laser, its charge-up, the thorns spikes and targeting are never touched; the laser code was not changed at all.
  - A calm guardian in water hears a noise in water (at least 0.25 loud, inside its home restriction if it has one). It turns, drifts closer at 0.7 on budgeted paths, stops 8 blocks short, brakes to 30 % of its speed and lingers 3 s looking at the place.
  - Sound never sets a target.
- **Pure rules** in `WaterLogic` (`drownedHears`, `drownedBackOff` with hysteresis, `drownedNudge`, `guardianInterested`, `guardianMayFollow`, `guardianStep`), covered in `drownedAndGuardian()`.
- **Inspect** shows mode, tier, reason (including day refusals), inWater/swimming, trident, and the range line (`backing`, distance, backOffs, strafeTicks, swimTicks, blocked) for drowned. For guardians it shows step, reason, linger time, stops, refused noises, restriction and `laser=vanilla`. Startup log: `Wildlife config: monsters.drowned=.. tactics.drowned=.. monsters.guardian=..`.

### Evidence, drowned and guardian (headless server, flat world, glass water tanks, no player, tier forced active)
- **Drowned hearing by day.**
  - Noise on land 11 blocks away (audible, loudness 0.48): not taken up, `dayRefusals=1`, stays `VANILLA`.
  - Noise in water 17 blocks away: `mode=TURN reason=following noise in water (day)`, then `INVESTIGATE ... walking=true`.
  - It moved only about 3 blocks closer in 13 s, from (3.5, 1.9) to (5.9, 3.9), before its interest ran out. Without a target a drowned is not in swim mode, so it walks along the bottom at vanilla's slow in-water walking pace.
- **Trident drowned in water vs an invulnerable NoAI iron golem summoned 3 blocks away.**
  - `range: backing=false distance=7.2 backOffs=1 swimTicks=39 blocked=0`: it pushed itself back from 3 to 7.2 blocks, against the tank wall.
  - It kept throwing: the trident entities on the ground grew from 10 to 12 to 16, and it still held `"minecraft:trident"`.
- **Trident drowned on land at night, same set-up.**
  - At 3 s: `backing=true distance=5.6 strafeTicks=52`.
  - At 8 s: `backing=false distance=6.6`; x went from 45 to 41.9.
- **Guardian, noise 22.6 blocks away (rerun with the brake).**
  - At 2 s: `DRIFT`. At 4 s: 11.3 blocks. At 6 s: `LINGER reason=stand-off reached` at 8.1 blocks. Then `VANILLA`.
  - A second noise behind it: lingered at 7.7 blocks.
  - In the first run, before the brake, it overshot to about 5.3–6.2 blocks.
- **Elder guardian:** inspect at the elder found only the normal guardian 10.4 blocks away, so no goal is attached to the elder.
- **Counts at the end:** 2 drowned, 1 guardian, 1 elder guardian.
- WildlifeSelfTest: 1111918 checks.

### Not shown (drowned, guardian)
- **A real player.** A drowned spotting, chasing and throwing at a swimming player; the guardian laser at a player. No client was started. Only the golem target and test noises from the command (`EXTERNAL`) were used, not mining or sprinting.
- **An ocean monument:** restriction, many guardians, elder guardians, mining fatigue. No monument was generated.
- **Drowned hearing on land at night,** and in a real river or ocean. Underwater the walk is slow (vanilla physics), so hearing there is weak.
- **The backing drowned against a slope or a ledge on land.** The vanilla strafe ledge check was not tested.
- **The look on the client:** the drowned's swim back-pedal and the guardian's turn and drift.

### Client checklist for the owner (drowned, guardian)
1. Night, near a river with drowned: break a block on the shore; a drowned without a target comes looking.
2. Swim at a trident drowned: it backs off a little when you get close and keeps throwing; melee drowned charge as before.
3. Ocean monument: mine near a guardian without being seen; it turns, drifts closer and stops some blocks away. Once it spots you, the laser works exactly as before. Elder guardians behave exactly as before.
4. `monsters.drowned=false`, `monsters.tactics.drowned=false`, `monsters.guardian=false`: completely vanilla again.

### Second-opinion bug hunt and final combined run (water mobs)
- **An independent scan by a smaller model found three real faults.** Each was checked against the code before it was fixed.
  - The static goal maps (`WeakHashMap`) of fish, dolphins and squid held the goal strongly. The goal points back at its entity, so removed mobs were never collected. Fixed with weak values.
  - The capped neighbour query counted every living entity, so a big school or other mobs could crowd a predator or a pod mate out of the 24 (or 8 or 16) slots. Fixed:
    - fish query their own species, and predators in a separate small query;
    - dolphins only count dolphins inside the pod sphere;
    - squid only count possible threats.
  - The dolphin javadoc claimed jumps stay vanilla, but the jump goal cannot start during a return. This is now documented as a known cost.
- **Final combined run (all of it in one world, after the fixes):**
  - 12 cod: `spread=1.48` after 20 s. A NoAI axolotl among them gave `modes={SCATTER=5, REGROUP=7} spread=6.67`, and 25 s after it was removed `spread=2.14`.
  - Straggler dolphin: `returns=1 arrivals=1 centreDistance=4.8`.
  - Trident drowned: backed off from 3 to 7.2 blocks (`swimTicks=39`).
  - Squid: `drifting=true threat=drowned`.
  - Guardian: `VANILLA` without noises.
  - Counts unchanged: 12 cod, 4 dolphins, 1 squid, 2 drowned, 1 guardian.

### QA fixes (water mobs)
- **Fish think stagger.** When a goal starts, its first think is staggered by entity id (`AdapterMath.firstDecisionTick`), and so is the first tier refresh. Before, every fish of a freshly loaded chunk thought on the same tick from then on. Self-test: consecutive ids cover every tick of one interval.
- **Dolphin budget back-off.** A refused path budget now retries on the dolphin's next own stagger slot (`PathBudget.nextSlot`, 1–4 ticks ahead). Before, it retried every tick, and each retry reran the goal scan, the guardian search and the pod measurement.
- **Squid hit check every tick.** The "hit by a mob within 100 ticks" check (`WaterLogic.squidYieldsToFlee`) now runs every tick before the drift writes its vector. Before, it ran only at think time, so the drift could overwrite vanilla's flee vector for up to 10–20 ticks after a hit.
- **Drowned stay in the water by day.**
  - A noise now only counts as "in water" when its block or the block above it holds water. Before, a block that only touched water at its side counted.
  - By day, every hearing approach point, search point and path end must be under water as well (`WaterLogic.drownedWaypoint`, the new `MonsterGoal.waypointAllowed` hook). Refused points show as `dryWaypoints` in inspect.
  - Not covered: a path whose middle crosses a dry block (only its end is checked).
- **Unbiased neighbour scan.** The fish neighbour query no longer stops after the first 24 candidates. Entity storage visits sections lowest x first, so in a dense school that cap saw only the western part and pulled the school west.
  - The query predicate now keeps the 6 nearest itself (`SchoolLogic.offerNearest`, sorted insertion into two fixed arrays) and always returns false, so nothing is collected or sorted.
  - Everything within the social radius is always considered. Past 64 candidates in the previous scan, farther ones are sampled at 64/N by a hash of candidate id and tick (`SchoolLogic.scanTakes`), not by visiting order, so the work stays bounded and the thinning is even in every direction.
  - `school` prints `neighbourBias` (mean x/z offset of the chosen neighbours, near 0 when balanced); inspect shows `scanned`.
  - Self-test: brute-force comparison on random sets, and a 20×15 grid visited in x order gives a mean offset under 0.5 (the old first-24 cap: about −9.6 in x).
- **Fish rest in tanks and small pools.** At each tier refresh the goal measures the free water through the fish's block along x and z (up to 4 blocks each side, 16 block lookups at most). Confined water yields to vanilla idling with reason `confined water (vanilla idle)` (`SchoolLogic.confined`):
  - Enter: one side at most 2 wide, or both at most 4.
  - Leave: only once the narrow side is at least 4 and the long side at least 6 (hysteresis).
  - So 2×2, 3×3 and 4×4 tanks and 2-wide canals are vanilla; a 3-wide river and anything 5×5 or larger still school.
  - Before, the steering never went below 0.55× cruise, and in a 2×2×2 tank every probe hit glass, so fish never rested.
  - Inspect has a `water:` line (extent, confined, `avgSpeed`, `avgTurn`: running averages of the real speed and yaw change, whoever moves the fish). `school` prints `confined`, `avgSpeed` and `avgTurn` per species.
- **Fish drift with water currents.** Vanilla adds the current push (normalized flow × 0.014) before the goals run, and the steering used to overwrite the whole velocity, so steered fish swam unmoved through flowing water.
  - At think time the goal now reads the flow at the fish (flowing water only; a source block has none) with `SchoolLogic.currentPush`.
  - Each steering step advances a drift exactly like the push accumulates on a free fish (`SchoolLogic.carry`: ×0.9 drag plus push, terminal 0.14 b/t), and writes command + drift. The resync check compares against the same sum.
  - The heading still follows the fish's own command, so a fish faces where it swims while the water carries it.
  - Inspect's `water:` line shows `current` and `drift`.
- **Headless evidence (QA fixes).** Flat world at noon, water mob tier forced ACTIVE, no player:
  - **Dense school:** 48 cod placed as an 8×6 grid in a 24×24×10 tank. `school` gave `neighbourBias=0.14 -0.13` at 8 s, `0.30 -0.01` at 25 s and `0.09 0.03` at 45 s. The centroid moved 10.7 → 16.1 → 12.8 in x, so there is no steady drift west.
  - **Tanks (confined):**
    - 2×2×2 tank, 2 tropical fish: `confined=2`, `reason=confined water (vanilla idle)`, `extent=2x2`. `avgSpeed` 0.003–0.004 b/t, `avgTurn` 0.0–0.1 deg/t at 25 and 45 s.
    - 3×3×3 tank, 3 salmon: `confined=3`, `extent=3x3`, `avgSpeed` 0.011–0.018, `avgTurn` 0.8–1.5.
    - All fish were still inside their tanks at 45 s (`Test passed, count: 2` and `3`).
    - Vanilla baseline: the same tanks 30 s after `fishtier far` showed `avgSpeed` 0.010 (tropical) and 0.046 (salmon). So in tanks the fish now behave like vanilla, and vanilla salmon also keep moving in a 3×3×3 tank.
  - **Current:** cod placed in a 7-wide flowing channel stayed in mode SCHOOL with `current=0.014 0.000 0.000` and `drift` 0.119 → 0.137. They were carried from x 201.5 to 203.7 (1 s) and 207.4 (2 s) into the deep basin downstream, and kept schooling there (all 4 cod in the channel/basin at 45 s).
  - **Squid:** while drifting from a NoAI drowned (`drifting=true`), `damage … by` the drowned gave `drifting=false reason=hurt: vanilla flee` one second later.
  - **Drowned by day:**
    - Setup: a noise in 1-deep water one block from a dry stone shore, repeated every 4–6 s.
    - The drowned went INVESTIGATE → SEARCH. `dryWaypoints` went 0 → 1 → 2 as search points on the shore were refused, and it stayed in the pool at x ≤ 315.9 (`Test passed, count: 1` at 12, 18 and 24 s).
  - **Not shown:**
    - a real player in the world (the tier was forced);
    - a natural river or ocean current (built channel only);
    - a drowned path whose middle crosses land;
    - a pre-fix control run for the tanks and the dense school (the old behaviour follows from the code: speed ≥ 0.55× cruise, first-24 cap).
  - **Seen, not investigated:** a drowned summoned 2 blocks from a fresh noise did not take it up, and its goal thought only once in 16 s; from 5 blocks away it worked.

## Open observations investigated

### Drowned ignored a noise next to it (cause: the tied random stroll; fixed in `MonsterGoal`)
- **Cause.** The hearing goals of the drowned, the enderman and the guardian sit at priority 7, the same priority as the vanilla random stroll. Vanilla's goal selector only asks `canUse` of a goal whose flags are free or held by a goal with a worse priority, and a tie does not count as worse. While the stroll ran, our goal was not asked at all: it did not think and did not hear. All thinking happens inside `canUse`/`tick`, so `thoughts` stood still. On land a stroll is short, so the miss looked random. Under water a stroll along the bottom takes very long, so a drowned could stay deaf for its whole length ("thought only once in 16 s"). The distance (2 against 5 blocks) played no part; it was chance whether the stroll was running.
- **Fix (shared, so it covers all hearing monsters).** A `MonsterGoal` holds no flags while it is idle. It takes MOVE/LOOK only when it decides to engage, in `canUse`. Before that it applies the vanilla rule itself (`AdapterMath.goalBlocks`): a running goal that shares a flag blocks it when that goal's priority is better or equal. The one exception is a vanilla idle stroll (`RandomStrollGoal` and its subclasses) at the same priority, which now yields. A mob steered by a riding mob is still blocked. Higher priorities (trident/melee 2, go to beach 5, guardian laser 4, enderman melee 2) still win, and so do other goals at the same priority. Example: the skeleton's goal (3) still ties with flee-sun and avoid-wolf (3) exactly as before.
- **Who was affected.** Drowned (7), enderman (7, `WaterAvoidingRandomStrollGoal` 7) and guardian (7). Zombie (1) and skeleton (3, stroll at 5) were not affected: their goals already outrank the stroll. The flagless goals (pillager) are unchanged.
- Inspect's `goal:` line now ends with `running=` (the running goals as `Name@priority`).
- Self-test `goalTies`: the tie rule, plus an exhaustive comparison with vanilla's rule for priorities 0..9.
- **Evidence** (headless, flat world, night, forceloaded, water tier forced ACTIVE, no player). There were 6 drowned on land, 6 endermen, 6 drowned on the floor of a glass water tank and 6 guardians in a second tank. Each got its own EXTERNAL noise (2, 3, 2 and 5 blocks away), 4 times, 15 s apart. Inspect ran just before each noise and 2 s after it. The count is "noise taken up within 2 s, when a stroll was running at the moment of the noise":
  - Before the fix: drowned in water **1/8**, endermen 4/7, drowned on land 3/3, guardians 3/3. Example: `before: running=DrownedSwimUpGoal@6,RandomStrollGoal@7 thoughts=2 | after 2s: mode=VANILLA heard 0->0 thoughts=2`. Another drowned in water stayed at `thoughts=67` through a whole cycle. In the first run, a drowned on land with `running=RandomStrollGoal@7 thoughts=3` showed `hears=EXTERNAL loudness=0.77 (audible ...) phase=IDLE noisesHeard=0`.
  - After the fix: drowned in water **12/12**, endermen 6/6, drowned on land 4/4, guardians 4/4. Example: `before: running=DrownedSwimUpGoal@6,RandomStrollGoal@7 thoughts=12 | after 2s: mode=INVESTIGATE heard 0->1 thoughts=18 running=DrownedSwimUpGoal@6,DrownedGoal@7`.
  - With no stroll running, the takeup was about the same before and after (drowned 21/21 and 20/20, guardians 20/21 and 20/20). The misses were mobs that had wandered out of range (`hears=nothing`).
- **Not shown:** by day, with the water rule (the cause and the fix do not depend on it); a real player; zombies and skeletons on the server (they are unaffected by construction, which was checked from their priorities only).

### Fostered fawn kept its distance (cause: a straight follow path into a deer that does not give way; fixed in `DeerGoal`)
- **Cause.** A calf follows its mother with a vanilla ground path straight to her, re-asked every 20 ticks. Vanilla paths ignore mobs. In the "mother killed" scene the deer between the calf and its foster were NoAI, and a NoAI mob cannot be pushed, so the calf pressed against one of them for ever: `navDone=false`, a fresh path every second, no movement. Re-asking the path every 20 ticks also resets vanilla's own stuck check (`moveTo` restarts it), so nothing ever ended the walk. The foster mattered only indirectly: a foster with AI walked back to within 8 blocks (`returns`) and then stood there too. When the obstacles have AI, the calf does not stall: it shoves the standing deer ahead of it. In the control run, a standing stag was pushed from x 12.5 to 19.6 in 30 s. So the frozen calf came from the test set-up (NoAI deer as walls). The missing reaction to "no progress" is a real code gap, though: the same happens behind a boat, a minecart or any mob without AI, and the shoving happens with ordinary herd members.
- **Fix.** While following (or running to its mother), the calf tracks its progress (`DeerLogic.calfStuck`). It counts as stuck if, within 40 ticks, it has neither come 0.5 blocks closer nor moved 1 block itself. The second condition keeps a calf trailing a walking mother from counting. A stuck calf walks to a sidestep point 2 blocks to one side and 1 block ahead (`DeerLogic.sidestep`), for at most 40 ticks, and then heads for her again. It keeps its side while that works and switches sides when no path leads there.
- Inspect, calf line: new `paths=`, `noPath=`, `sidesteps=` and `navDone=`.
- Self-test `calfSidestep`: the stuck rule (pinned, shoving, real progress, trailing a walking mother, invalid input) and the sidestep geometry over 500 random headings.
- **Evidence** (headless, flat world, day, forceloaded, no player). There were 4 scenes, 60 blocks apart. In each, the calf's mother (NoAI) was killed. The foster doe stood 12 blocks away in line, with a stag at +2, a doe at +4 and that doe's calf at +6 in between:
  - Before the fix:
    - NoAI foster, NoAI line (the original scene): `motherDist=8.6 mode=FOLLOW paths=30 noPath=0 navDone=false` for 25 s at x 13.8. The calf was pressed against the NoAI doe at x 14.5; the stag stayed at `[12.5d, -60.0d, 120.5d]`.
    - Foster with AI, NoAI line: `motherDist=4.3 mode=FOLLOW paths=30` for 25 s. The foster had come back to 4 blocks, behind the line.
    - Calf offset 0.3 from the line: also stuck, at 8.6.
    - Obstacles with AI: the calf reached its foster only after shoving the stag 7 blocks along.
  - After the fix, same scenes: `sidesteps=1`, then `motherDist=1.7 mode=STAY` (NoAI line) or `LIE_BY` within about 10 s. With AI obstacles: `sidesteps=1`, `mode=STAY` at 2.1, and the stag stopped at x 16.1 instead of being pushed on.
  - In an earlier run with the scenes only 20 blocks apart, calves adopted does of the neighbouring scene. That run is not counted.
- **Not shown:** a calf behind a boat or a minecart; a real herd in a natural biome; a sidestep along a wall or a slope (if the sidestep point has no path, the side switches and the next stuck check tries again); the look on a client.
- **Test set-up note:** `spawn-animals=false` in `server.properties` makes the server discard every animal within seconds, deer included. Deer tests need `spawn-animals=true` with `doMobSpawning false`.

## Needs in behaviour: water, daily rhythm, home range

Thirst, fatigue and a home range now change what deer, wild wolves and farm animals do. Everything is in the wildlife module: pure logic in `WaterSearch`, `RhythmLogic` and `HomeRange` (plus `UtilitySelector`, `FarmLogic` and `DeerLogic`), and the adapters in `DeerGoal`, `WildWolfGoal`, `FarmAnimalGoal` and `entity/WaterProbe`.

### What was built
- **Water search (`WaterSearch`).**
  - A sweep of rings around the animal (radius 1, 2, 4, ... 32, probes about 4 blocks apart, 448 columns in all). Each decision checks at most 24 columns and spends at most 160 block reads (heightmap 1, fluid 1, standability 3; the neighbour tests of a water hit count too, and the sweep stops before a column that could pass the cap, so it is a hard bound; the old worst case was 24 x 22 = 528). Columns in unloaded chunks are skipped; nothing loads a chunk, `WaterProbe.surface` included.
  - Drinking spot rule: a walkable cell next to water whose surface is at most one block below the feet, and at most 8 blocks above or below the animal.
  - Path rule: one path per attempt through `PathBudget`. A complete path is walked. If the water lies beyond the mob's path range (follow range: deer 24, wolf vanilla) and the partial path ends at least 6 blocks closer, that path is walked as a leg and a new path is asked for at its end (at most 4 legs). Any other partial path counts as unreachable.
  - An unreachable spot is never offered again by that sweep (up to 4 per sweep). Before the water counts as failed, a deer tries up to 3 other walkable bank cells of the same water (columns within 3 blocks of the water block, found once per water with at most 160 reads, nearest to the animal first, one budgeted path each). A spot a herd member led the deer to is marked failed like its own (before, it was offered again at every decision). Further attempts back off: 200 ticks doubling to 4800. A sweep that found nothing waits 1200 ticks.
  - Known water: up to 3 records per deer and wolf, saved with the entity, sanitised on load, forgotten when a path fails or the water is gone. A memory is used only from confidence 0.3 up.
  - Herd sharing is coarse: a deer drinking makes its spot the herd's target, and herd members can use a neighbour's best memory.
- **Drinking.**
  - Deer drink until thirst is quenched (0.05) or for at most 200 ticks, in posture DRINK. Members joining a herd drink may stop within 3 blocks when water is beside them.
  - A calf drinks beside its drinking mother. If it missed her drink and its thirst is 0.4 or more, it walks to her known water itself, but only while she is within 16 blocks.
  - Wolves use the same sweep and path rules.
  - Farm animals look for water within 12 blocks, take only complete paths of at most 24 nodes and give up after 200 ticks. They never press against a fence. Their thirst is transient (not saved): after a reload it restarts at a value between 0 and 0.2 taken from the animal's UUID, so a herd does not get thirsty together. They also keep a soft home point (see the fixes below).
- **Selector.** Thirst beats mild hunger (urgent from 0.4). While any threat is perceived at 0.2 or more (fear or a seen threat; the flee threshold is 0.6 to 0.9), DRINK, REST/sleep and the walk to water are not chosen and are interrupted; below the flee threshold the animal may stand alert instead of fleeing. A started drink is held down to 0.05. The social drink gate was raised to 0.08 so that an animal does not drink again straight after quenching. REST needs fatigue 0.1 or a sleep drive of 0.3; its score is (fatigue + 0.5 × drive) × rest preference − threat.
- **Daily rhythm (`RhythmLogic`).**
  - Deer are crepuscular: drive 0.5 around midday and 1.0 from 14500 to 21500.
  - Wolves rest by day (drive 0.6 by day, 0.25 at night).
  - Farm animals sleep from 13000 to 23000.
  - A sleeping deer decides every 80 ticks at least and checks for waking every 10 ticks. It wakes on: being hurt; a noise at least 0.15 loud (`NoiseBuffer`) newer than its rest; a fleeing herd member; a non-creative player within 8 blocks. A noise from 0.5 also startles it. After waking, a hold of 600 ticks keeps it awake. A tier change triggers an immediate decision.
  - One sentinel per group of at most 8 adults: all adults of the herd box are sorted by UUID (at most 64), split into balanced groups of at most 8 by sorted order, and each group picks its sentinel by rendezvous hashing, rotating every 2400 ticks. The sentinel stands ALERT and glances around.
  - A deer that lay down inside its sleep window gets up when the window ends: night sleep after 22200, midday doze after 7900, plus an individual margin of 0 to 300 ticks, so by 22500 / 8200 at the latest. It stays lying only while fatigue is 0.5 or more.
  - A short walk under leaves before night sleep: 6 samples within 8 blocks, at most 100 ticks.
  - Farm animals sleep in place and wake in the morning, on noise, or for a non-sneaking player within 6 blocks.
- **Home range (`HomeRange`).**
  - An anchor (x, y, z, set-at tick): deer radius 40, wolf radius 64. It is saved with the dimension id, sanitised, dropped when more than 512 blocks away, and ignored when it was saved in another dimension (saves without the key count as this one). Herd members take over the newest anchor of a neighbour that lies within their own range, so a herd keeps one range when a stuck member moves its anchor.
  - Calves take their mother's anchor and herd members a neighbour's (wolves a pack mate's).
  - Walking back starts beyond the radius and ends inside 0.6 × radius, in legs of 12 blocks. After 6 legs that really started without at least 2 blocks of progress, the anchor moves to the animal (a refused path or a failed `moveTo` is no leg).
  - Idle shifts lean homewards beyond 0.7 × radius. Water may lie up to 16 blocks outside the radius. Fleeing ignores the range.
- **Herd alarm fix.** A fleeing deer spreads alarm only within 100 ticks of perceiving the threat itself (`DeerLogic.firstHandAlarm`).
  - Before the fix, a herd that a noise had woken and startled all at once kept every member "first-hand" for the whole flight. They held each other at fear 0.70 for minutes (seen in the first server run).
- **Calf grazing.** A calf that copies its mother's grazing now eats (activity EATING). Before, the pose was copied but hunger kept rising.
- **Config.** All keys default to true: `animals.water`, `animals.sleep`, `deer.water`, `deer.sleep`, `deer.home`, `wolves.water`, `wolves.sleep`, `wolves.home`. No performance-profile knob was added: the measured cost below gives no reason for one.
- **Debug.** `/jonacraft_wildlife needs <hunger> <thirst> <fatigue> [radius]` and `/jonacraft_wildlife herd [radius]` (totals line plus one line per animal). Inspect has a `water: … | sleep: … | home: …` line.
- **Self-test.** WildlifeSelfTest covers:
  - search geometry, the sweep, unreachable water and back-off;
  - path legs: the verdict table, plus termination over 2000 random runs;
  - herd alarm ending;
  - selector decisions, the rhythm, the home range and stuck legs;
  - a two-day drink/pasture oscillation check (no quick returns);
  - persistence and sanitising.

### Server evidence (headless, no client, no player, everything FAR tier)
All numbers come from `herd` and `inspect` lines in the server log. There were 0 ERROR/Exception lines in every run.
- **Herd to water** (flat world, morning, day cycle off).
  - Set-up: 5 deer and a calf 25 to 30 blocks east of a 6×7 pond, set to thirst 0.70.
  - Mean thirst: 0.700 (t 643) → 0.646 (t 1143) → 0.242 (t 1383) → 0.046 (t 1503) → 0.011 (t 1623). That took 10 water paths, 0 unreachable and 8 drinks; the calf drank too (thirst 0.051).
  - Afterwards IDLE/GRAZE beside the pond, thirst creeping up (0.059 at t 2484).
  - Two cows 11 to 13 blocks from the pond each drank twice (0.70 → 0.000).
  - Before the leg rule, the same scene showed 13 of the first 14 paths "unreachable": the pond lay beyond the deer's 24-block path range. The herd only drank after drifting closer.
- **Wolves.** Two wild wolves 20 blocks from a pond: 4 paths, 0 unreachable, 2 drinks by t 2604 and 10 by t 15703. Thirst stayed at 0.01 to 0.15. Before the leg rule they had 5 paths and 5 unreachable, and never drank.
- **Water behind an obstacle.** A pond inside a closed, 4-high glass ring with a grass rim inside, so the drinking spots exist but cannot be reached. 4 deer at thirst 0.70:
  - t 2604: 16 paths, 12 unreachable.
  - t 15703 (about 15000 ticks, 7200 of them in `tick sprint`): 26 paths, 22 unreachable, thirst 1.000, no drinking.
  - Inspect: `sweep=448/448 failures=2 backoff=1187t`. The probe reads stay bounded (7704 for 4 deer over about 15000 ticks).
- **Night, sentinel, rotation, noise.** Day time 18000, `tick sprint 2400` between polls.
  - Every poll had exactly 1 sentinel: `3ac0b3e5` (t 3824 and 3984), `8815da4e` (t 7011), `3a2702c6` (t 9891), `3ac0b3e5` (t 12783). The others were asleep (4 to 5 of 6) or drinking.
  - A test noise (range 24) posted at the herd at t 12783: asleep 4 → 0, wakes=4, `lastWake=noise`. All fled at fear 0.70 to 0.87.
  - After the alarm fix, fear fell to 0 within about 8 s once the flight ended.
- **Home drift.** One deer was startled, then the whole herd was teleported to x 86 (about 54 blocks from the anchor, standing in for a long flight).
  - Fear 0.43 to 0.57 → 0 within about 8 s, then `returning=5`.
  - The deer walked back in legs: a sample deer went 43.0 → 33.9 → 28.4 → 25.2 → 23.4 from the anchor. `returning` went 5 → 4 → 3 → 1 → 0 by t 15043, about 1300 ticks after the teleport. The herd then grazed or rested at 16 to 25 blocks from the anchor (under 0.6 × 40 = 24 for most).
- **Restart.** `save-all flush`, `stop`, start again.
  - Before the stop, deer `3ac0b3e5` had `t=0.129 h=0.19 f=0.30 home=23.4 water=1`. After the start it had `t=0.133 h=0.20 f=0.30 home=23.4 water=1`, and inspect showed `best=8,-60,13` (the pond).
  - Wolves kept `water=1`, `home=21.1/18.0` and their thirst.
  - The run counters (drinks, paths) and the sweep back-off are not saved, by design. So the obstacle herd tried 3 paths again right after the restart.
- **Highlands** (`jonacraft_terra:highlands`, seed 12345, stream region near −1000/−80). 8 deer were summoned onto the surface, set to thirst 0.80.
  - 5 drank real terrain water. In a first run, spots at −998,151,−70 and about −980,104,−91. In the second run, the 4 deer of the group at −1020/−100 drank twice each (thirst 0.80 → 0.01 to 0.06).
  - 3 of the other group stayed thirsty (0.98): their found spots were unreachable down the slopes (2 to 5 unreachable of 5 to 8 paths), and they kept retrying with back-off.
  - All 12 deer in the area ended at full health (12.0).
  - A valley group near −1500/140 found no water within the 32-block sweep (448 probes, `found=0`).
  - Test set-up note: deer summoned at y 200 and moved with `spreadplayers` take fall damage. In the first Highlands run, 2 of 4 died and the other 2 were left at 1 HP, which has nothing to do with the needs code. Summon with `execute positioned over motion_blocking_no_leaves`.
- **AI cost** (perf hooks on, flat world, `/jonacraft perf`, 30 s windows, balanced profile). Two server runs:
  - `land100` as in PERFORMANCE.md: wildlife 0.636 / 0.321 and 0.293 / 0.315 ms/t. The 0.636 window had a whole-server MSPT of 5.37 (2.9 in the next window; other builds were running on the PC), so it is noise. The other windows are at the top of the documented 0.27 (0.24–0.32).
  - The same arena with a pond, all animals thirsty, by day: 0.246 / 0.215 and 0.457 / 0.308 (the 0.457 window again had MSPT 5.21).
  - The same arena at night after drinking (sleep, sentinel): 0.187 / 0.214 and 0.176 / 0.150.
  - No measurable extra cost beyond the run-to-run spread, so no profile knob.

### Numbers and rules worth knowing
- Deer thirst rises by about 1/18000 per tick, and one drink removes 0.15 to 0.7. In the pure two-day check that gives 2 to 24 drink episodes (10 seen) with no quick returns. On the server, each deer of a herd camping next to water drank about once per 7000 to 8000 ticks.
- Wolves rest by day by rhythm, but on the server they stood IDLE by their pond. Rest also needs fatigue, and theirs stayed low.
- Thirst 1.0 does no damage (there is no dehydration damage); the obstacle herd simply stayed thirsty.

### Fixes after the needs scan (branch agent/wildlife-needs-fixes)

A mechanical scan of the needs change listed 14 findings. Each was checked against the code first; none was wrong.

| # | Finding | What was done |
|---|---|---|
| 1 | Idle ticks without a started leg counted as stuck legs | `HomeRange.LegCounter`: only started legs count (deer, wolf) |
| 2 | Anchor and water kept through a portal | `Dim` saved with anchor and water (one key covers both: they are saved together); other dimension: ignored, new anchor at the next decision; old saves = current dimension. Deer, wolf (attachment), farm home |
| 3 | Herd member's spot re-asked every decision | marked failed on UNREACHABLE (the failed list stops the offer; a back-off check was not added so a deer can still join a drink at another reachable place) |
| 4 | Block reads on the target without loaded test | `isLoaded` guard in deer and wolf consume phase; `WaterProbe.surface` guarded |
| 5 | Resting wolf ignored hurt and fire | wakeCheck: `hurtTime`, burning, freezing; wake hold 600; `safeRest` false while burning |
| 6 | Fear vs thirst | `UtilitySelector.NEEDS_THREAT_FLOOR` 0.2 (see Selector); search also stops |
| 7 | Deer slept on after dawn | window end wake, numbers above |
| 8 | Doc said farm thirst starts at 0 | doc corrected (0 to 0.2 from the UUID) |
| 9 | Farm animals without a pen | soft home point where first seen (saved attachment, same dimension rule): water accepted within 24 of it, walk back in 8-block legs beyond 24 until inside 14.4; 6 legs without progress or 3 rejected paths move the point; an animal led, tempted or ridden elsewhere takes the new place as home. No pen detection |
| 10 | 24 column probes were not the read bound | hard cap 160 reads per decision, counted in `WaterSearch` (see Water search) |
| 11 | Sentinel from unsorted box query | sorted groups of at most 8, one sentinel each |
| 12 | Stuck deer split the herd | stamped anchors, newest wins |
| 13 | `surface()` without loaded check | guarded |
| 14 | Missing tests | `WildlifeSelfTest.needsFixes`: Sweep.succeeded, FAILED_CAP eviction, RESET_DISTANCE, MAX_VERTICAL, validXZ, stuck-leg budget case, and one test per fix |

Water that is hard to reach (from the Highlands run):
- **Other bank cells** (see Water search).
- **Dry area, downhill legs.** A deer (adult, thirst 0.3 or more) whose full sweep found nothing walks up to 4 legs of 14 blocks towards lower ground (`WaterSearch.downhillDirection`: of 8 directions the one whose ground 42 blocks away is lowest, at least 2 below, the leg's end inside the home range, 16 surface reads). After each leg a short sweep (radius 16) looks around. At the lowest point, after 4 legs or when a drink happens it stops; a new episode starts once the next full sweep has run dry again. Between legs it grazes and idles as usual. Herd members follow by cohesion.
- **Permanently thirsty animal.** The selector offers DRINK only with a target, a failed target leaves the memory, and failures back off 200 to 4800 ticks. A two-day pure simulation with water that is never reachable gives at most 30 path attempts, never two DRINK decisions in a row, and 97 % or more of the decisions grazing, idling or resting.

Combat pause: every `MonsterGoal` (spider, skeleton, creeper, pillager, vindicator, witch, enderman, drowned, guardian) and the deer, wild wolf and farm goals now switch off while `WildlifeRuntime.postStagger` pauses a mob (`canUse` and `canContinueToUse` false; a running goal stops cleanly: navigation stopped, flags released). Only the zombie keeps its own STAGGERED mode, which holds MOVE/LOOK on purpose so the vanilla melee goal stays out. `TacticsLogic.mayAct` is the tested rule.

Debug: inspect shows `taken=`, anchor `@stamp` and a `search:` line (reads last/peak, alternative banks used/found, drift legs, dry, watch group); herd lines end with `grp=g/k reads=peak`.

#### Server evidence (headless, no player, day cycle as stated, zero ERROR/Exception lines in 4 server runs)
- **Highlands, seed 12345, 12 deer on the streams (3 groups of 4 at -1020/-100, -1000/-80, -985/-55) at thirst 0.80, fixed UUIDs, count of deer that drank at least once.** 5 runs of each version.
  - Before: after 1000 ticks 5, 4, 3, 2, 2 (mean 3.2); after 6000 ticks 9, 6, 7, 8, 7 (mean 7.4).
  - After: after 1000 ticks 9, 6, 4, 4, 3 (mean 5.2); after 6000 ticks 9, 7, 11, 9, 9 (mean 9.0).
  - Run-to-run spread is large (the same version gave 6 to 9, and 7 to 11); the gain is about 1.6 deer of 12 at 6000 ticks and 2 at 1000. Some deer stay thirsty in both versions (a spot at the foot of a cliff, a deer that never moved).
- **Valley group at -1500/140 (4 deer): 0 of 4 before and after, in all 5 runs.** A scan of the surface for water found none within 80 blocks (8-block grid) nor within 192 (16-block grid), so there was nothing to find; the deer did drift (one leg of 14 blocks seen, then the sweep ran dry again) and stayed alive and calm.
- **Built slope (synthetic): ground descends 1 block per 8 from x -1300, a pond 38 to 44 blocks from the herd's start (outside the 32-block sweep), 6 deer at thirst 0.9.** Before: 0 of 6 drank in 9000 ticks, the herd stood at its start. After: 0 of 6 at 3000, 6 of 6 at 4000 ticks (6 legs in all), thirst 0.06.
- **Resting wolf wakes** (platform, day, fatigue 0.8, in REST): damage 1 -> next inspect `action=IDLE wakes=1 lastWake=hurt` within 30 ticks; set on fire with fire resistance (no damage) -> `lastWake=fire`. Both stayed up for the next 300 ticks (hold 600).
- **Deer rise at dawn and one sentinel per group, 12 deer, day cycle on, fatigue 0.3.** 20 polls from day tick 14826 to 20578 plus 10 around dawn, every poll: 10 asleep and `{group 1: 6 members, 1 sentinel; group 2: 6 members, 1 sentinel}`. Dawn: day 22134 asleep 9, 22237 asleep 2, 22340 asleep 1, 22547 asleep 0 (every one was up before 22520 + margin + decision interval).
- **Threat then drink** (thirst 0.9, one deer 25 blocks from a pond; a no-AI wolf on an island in the pond gives threat 0.4 and above within 6 blocks): control without a wolf: thirst 0.92 -> 0.01 and `drinks=1` within 800 ticks. With the wolf: the deer set off, got to 7.7 blocks, took one short drink at the edge of the wolf's range (thirst 0.94 -> 0.46, `drinks=1`), then FLEE/DRINK alternated and stayed at 6.3 blocks or more with thirst 0.46 to 0.54 for 2400 ticks (`DRINK` never completed). 300 ticks after the wolf was removed: `drinks=2`, thirst 0.05. Not shown as a clean "zero drinks": the first drink began before the threat was in range.
- **Dimension** (deer, invulnerable, no gravity, home -1275/251/368, water known, saved `Dim` overworld): `execute as <deer> in minecraft:the_nether run tp` to the same x/z. After 200 ticks: water known 0, home -1270/100/370 (new, where it stands), saved `Dim` the_nether. The old rule (512 blocks) would have kept the overworld anchor 150 blocks away.
- **Farm home**: a cow first seen at -1290/370 saved `{Dim, Home [x, y, z, stamp]}` in its attachment; teleported 51 blocks away it walked back in 8 legs of about 5.3 blocks per 100 ticks (49.1, 43.7, 38.4, 32.9, 27.5, 22.0, 16.7, 11.3 blocks).
- **Restart** (`save-all flush`, stop, start): the deer kept `home -1275,251,368@171295` (same stamp), the water memory `-1257,251,365` and `Dim`; the cow kept its saved home.
- **Combat pause**: skeleton in INVESTIGATE (SkeletonGoal@3 running, thoughts 1): after `jonacraft_combat test stagger` `running=-` for 40 ticks, thoughts unchanged and the skeleton stood still, then SkeletonGoal@3 again at +50 and walking. Creeper in SNEAK (CreeperGoal@3, thoughts 13, moving): after `jonacraft_wildlife stagger 40` the goal was off for 30 ticks (thoughts 13, vanilla MeleeAttackGoal in charge), CreeperGoal back at +40 (thoughts 14, 15, ...).
- **AI cost** (perf hooks on, Highlands world, a forceloaded flat platform, 30 deer at thirst 0.6 with a pond 40 blocks away, 24 cows, 24 sheep, 11 pigs, 11 chickens, day, `jonacraft perf` 30 s windows, 2 runs of 4 windows each per version): wildlife layer, old 0.62, 0.70, 0.54, 0.50, 0.54, 0.48, 0.50, 0.53 ms/t (mean 0.55); new 0.81, 0.66, 0.54, 0.54, 0.54, 0.67, 0.75, 0.73 ms/t (mean 0.66). Path cost 0.02 to 0.05 ms/t both. This is above the documented 0.24 to 0.32 (land100 has 5 deer, 52 monsters and 43 farm animals; here 30 thirsty deer), and the difference old to new is inside the spread of single windows (0.48 to 0.81). A scene with 4 wolves (deer flee from them all the time) read old 0.57 to 0.86 and new 0.70 to 1.01 ms/t with the same caveat; no profile knob added.

#### Not shown in the fixes
- A real player; ACTIVE/NEAR tiers.
- The wolf dimension and wolf downhill/bank code on a server (the wolf got the dimension key, fear gate and leg counter, not alternative banks or downhill legs); a farm animal led away by a player (re-anchoring); the farm water radius 24 against a real pond.
- A spider pounce during a pause (no engaged spider could be produced; the spider shares `MonsterGoal.canUse`); the other monster types by server (by construction and the pure rule only).
- Drinking at an alternative bank cell on the server (`alts=` stayed 0/0 in the runs seen; the logic is shown by the pure test only).
- Night sleep cost; the herd anchor handover by a real stuck deer (pure test only).
- Valley water: there is none within 190 blocks of that valley.

### Not shown
- Anything a client shows: the drinking, lying and alert poses, glances, the walk under leaves, how a sleeping herd and the sentinel look. Animation is untested.
- A real player: waking by a player nearby, the ACTIVE/NEAR tiers, and the immediate decision on a tier change.
- Sleeping under leaves (the flat world has no trees; `shelters=0`).
- Farm animals waking on a player or a noise at night. Only the night sleep itself (`asleep=2`) and drinking were seen.
- Wolves resting by day, and wolves adopting a pack mate's anchor in a real pack.
- Valley water in the Highlands, and water further than 32 blocks.
- Calves going hungry while their mother does not graze (they eat only while copying her grazing).
- A laptop benchmark.

## Tactics check against the owner's wish list (branch `agent/wildlife-tactics-check`)
The wish: flanking and feints, skeletons taking cover and repositioning, lurking spiders, sneaking creepers, mobs reacting to a raised shield, fleeing at low health, all fair. This section checks every monster goal against it, records what was added (all behind the existing `monsters.tactics.<mob>` switches; no new keys) and what was seen on a headless server.

### Stock-taking (state after this run; "new" = added in this run, everything else was there before)
"Shown" = seen in a headless server run (logged tactic lines or `inspect` counters), with a golem as stand-in target, never a real player.

| Mob (class) | Approach / flank | Feint / hesitate | Cover / reposition | Lurk / sneak | Raised shield | Low health | After a combat reaction; pack | Hearing |
|---|---|---|---|---|---|---|---|---|
| Zombie (`ZombieGoal`) | yes: facing-relative slots, 3.2 ring, step-in order x 15 ticks (`TacticsLogic.assignFlankSlots`). Shown. | no real feint (gap). Waits at its slot, backs off after a hit, hesitates 15 ticks after a parry (hook). | n/a | no | before: one side-step (40 ticks), else hammer it. New: hold within 3.4 blocks until it drops (`GuardLogic.Shield`), commit after 5 s. Shown (side-step, hold, commit). | never flees (mindless; reckless below 30 %: no back-off, no shield rule) | new: recover beat 25 ticks (step back and round, then flank from a shifted slot); hesitates 12 ticks when a pack mate within 6 blocks goes down. Shown. | yes |
| Skeleton (`SkeletonGoal`) | band keeping (retreat, reposition) | no | yes: shift after 3 shots or a hit, hide behind cover while reloading (hide never shown) | no | new: bow down 30 ticks, one try at another angle, then shoot. Shown. | new: below 30 % retreats while the target is within 10 blocks (instead of 4.5), towards allies if any; ends when an ally is within 5, health above 45 %, or the budget cap. Shown (retreat). | new: recover beat, steps to a firing spot for 25 ticks. Shown. No pack hesitation (the vanilla bow goal cannot be held without interrupting it). | yes |
| Spider (`SpiderGoal`, not cave spiders) | wall approach | no | n/a | lurk above eye line, pounce unseen. Shown. | no (gap; COMBAT.md wants a jump over it) | no (not asked, it is fast) | new: a pause drops the wall approach, with a cooldown, so it cannot pounce the tick it gets up. Shown (with the wildlife pause aid). | no |
| Creeper (`CreeperGoal`) | circle to the back | no | n/a | sneak at 0.6 in the target's cone, abort when stared at. Shown. | no (a parry does nothing by design) | never flees (by design) | no | no |
| Pillager (`PillagerGoal`) | no (crossbow goal vanilla) | no | back off inside 5 blocks, spread from allies. Shown. | no | no | new: below 40 % keeps the far edge of its crossbow range (backs off inside 7 until 7.8). Shown. It cannot walk to allies: stopping the vanilla crossbow goal clears its target and empties the crossbow. | no | no |
| Vindicator (`VindicatorGoal`) | yes: group flank, slots, 3 ring. Shown. | no | n/a | no | new: side-step else hold, commit after 5 s. Shown (hold, commit; the side-step only for the zombie). | new: alone and below 35 %: walks away 12 blocks or towards a raider within 24, returns when an ally is within 5, after 120 ticks, at the cap or when cornered (2.5 blocks for 1.5 s). Shown (away). Never in a group. | new: recover beat, hesitation. Shown. | no |
| Witch (`WitchGoal`) | no (vanilla range) | no | back off inside 4.5, reposition after losing sight | no | no | before: RECOVER below 50 %, walks 12 blocks away | no | no |
| Enderman (`EndermanGoal`) | no (vanilla) | no | no | calm only: drifts to a noise, stops 6 short | no | no | no | yes (calm only) |
| Drowned (`DrownedGoal`, `DrownedRangeGoal`) | no | no | trident drowned keeps 4 to 6.5 blocks | no | no | no | no | yes (water rules) |
| Guardian (`GuardianGoal`) | no | no | no | calm only: drifts to a noise, stops 8 short | no | no | no | yes (calm only) |

Gaps left, plainly: feints (no mob starts a blow and holds it back), spider and creeper shield reaction, skeleton pack hesitation, pillager shield (it only shoots), anything for drowned, guardian and enderman in a fight (vanilla there on purpose).

### What was added
Pure rules are in `GuardLogic` (tested in `WildlifeSelfTest.guardLogic()`, injected perception at 5, 10 and 40 tick decision rates); the goals only walk.
- **Fairness cap (`GuardLogic.Budget`).** Everything a mob does instead of attacking (holding at a shield, side-stepping, disengaging, the skeleton's hold and hurt retreat) is added up per mob. At 100 ticks it must commit for 80 ticks (no avoiding at all), then the count starts again; 200 ticks without avoiding forget it. Against a shield that never drops that is about 58 % avoiding, in runs of at most about 110 ticks. The player's stamina was only read: a stalemate costs the player nothing and ends by itself.
- **Shield, melee (zombie, vindicator).** Shield raised in front (within 70 degrees of the target's facing) and the mob within 6 blocks: side-step to 110 degrees at 2 blocks when a complete path exists (40 ticks, retry cooldown 60 counted from the attempt), else HOLD within 3.4 blocks (stands, looks at it, no blow) until the shield drops or turns away, then the vanilla melee goal strikes at once. Reckless zombies (below 30 %) press on. "No frontal blow for the stated time" is the HOLD run in `guardLogic()`.
- **Shield, skeleton.** HOLD_FIRE for 30 ticks (bow down), then one SHIFT to a spot at least 10 degrees further round the shield, then it shoots; a shield lowered for 10 ticks counts as a new raising. Only inside the distance band (4.5 to 24).
- **Low health.** Skeleton below 30 %, vindicator alone below 35 %, pillager below 40 % (counts as recovered above +15 %). Zombies never (undead, reckless), creepers never (the explosion is their only attack), spiders not asked, witch already had RECOVER. Each ends at the cap at the latest.
- **After a reaction.** `WildlifeRuntime.postStagger` now keeps an episode per mob; once one single pause of 15 ticks or more has been posted (stun, knockdown, a grab hold; see the fixes section below) a beat of 25 ticks opens after it (`recoverWindowEnd`, handed out once through `MonsterGoal.takeBeat`; a decision is forced at that moment because the FAR tier thinks only every 40 ticks). Zombie and vindicator step back and round (2.5 blocks, 25 ticks), then flank from a shifted slot; the skeleton goes to a firing spot. When an episode becomes that long, pack mates of the same type within 6 blocks hesitate 12 ticks (`hesitateUntil`; zombie and vindicator). Pause plus beat is at most 40 + 25 ticks. Spiders: `resumed()` drops a half-done wall approach.
- **Test aids.** `jonacraft_wildlife shield <true|false>`: non-monster living entities within 32 blocks count as raising a shield for the monsters' reading (a FakePlayer cannot hold one up because it is not ticked; no damage changes, so the golem is still hit). `jonacraft_wildlife debuglog <true|false>`: tactic log lines without name tags (a tagged mob counts as name-tagged and the combat module protects it from its moves).

### Server evidence (flat world, night, forceloaded, 1000-health NoAI golem stand-ins, no player, all mobs FAR tier)
- Zombie, sealed room (no way round), shield up: `t=328 VANILLA -> HOLD dist=1.4 shield=hold avoided=40`, `t=448 HOLD -> VANILLA shield=commit commitLeft=40`, `t=488 VANILLA -> HOLD`, `t=608 HOLD -> VANILLA commit` (hold about 120 ticks, commit, hold again; `inspect`: `holds=2 commits=1`). Open ground: `t=308 APPROACH -> SIDESTEP dist=1.4 shield=sidestep`, `t=348 SIDESTEP -> VANILLA bearing=111` (it went round).
- Vindicator, sealed room: `t=314 VANILLA -> HOLD dist=1.6 shield=hold`, `t=434 HOLD -> VANILLA shield=commit`, `t=474 -> HOLD`, `t=594 -> VANILLA commit`; lowering the shield ended the hold (`lastEnd=shield gone`).
- Skeleton with a bow, golem turned to face it each second, shield up: `t=859 VANILLA -> HOLD_FIRE dist=6.4 holdFires=1`, `t=890 HOLD_FIRE -> VANILLA`, `t=931 VANILLA -> SHIFT shield=angle angles=1 avoided=80`, then shooting (`shots` 10 -> 11).
- Low health: lone vindicator with 3 of 24 health: `t=269 VANILLA -> DISENGAGE dist=10.0 disengages=1(away)`, `t=389 DISENGAGE -> VANILLA dist=11.7 lastEnd=disengage capped`, back at the golem and disengaging again only after the 300 tick cooldown (`t=789`). Skeleton with 5 of 20: `t=300 VANILLA -> RETREAT dist=5.9 hurt=true hurtRetreats=1`, `t=380 RETREAT -> VANILLA dist=14.0`. Pillager with 8 of 24: `t=274 VANILLA -> BACK_OFF dist=5.5 hurt=true`, released at `dist=8.0`; a healthy pillager: `BACK_OFF` at 4.7, released at 7.4.
- Thrown zombie (`jonacraft_combat test throw`, real FakePlayer grab and throw): pack mate `t=337 VANILLA -> HESITATE dist=1.1`, `t=349 HESITATE -> VANILLA` (12 ticks); the thrown one `t=350 VANILLA -> STAGGERED`, `t=366 STAGGERED -> RECOVER`, `t=392 RECOVER -> FLANK shift=-60` (26 ticks, then another angle). Vindicator: `t=438 VANILLA -> HESITATE`, `t=449 -> VANILLA`; thrown one `t=467 VANILLA -> RECOVER`, `t=492 RECOVER -> VANILLA lastEnd=recovered`. Skeleton: `VANILLA -> RECOVER` then `RECOVER -> VANILLA` 40 ticks later, `recoverBeats=1`.
- Spider with a 5-high wall and a golem: `TO_WALL -> CLIMB -> LURK -> VANILLA pounces=1 last=pounce (unseen)`. With `stagger 40` posted during CLIMB: `mode=VANILLA ... last=paused: approach dropped pounces=0 cooldownLeft=81`, a new approach only after the cooldown (`t=1137 VANILLA -> TO_WALL walls=3`). Caveat: that aid posts only the wildlife pause, not the combat module's disabled goal flags, so "a knocked-down spider does nothing" is shown for our goal (no pounce, no new approach), not for the vanilla leap goal; the real `heavy` hit never connected while the spider was on the wall. The earlier engaged-state problem was the golem blocking the spider's path to the wall; the spider now starts north of the wall.
- No `ERROR`/`Exception` line from JonaCraft in any run; the one `ERROR` per start (`No key layers in MapLike`) is vanilla datapack loading in the main thread.

### AI cost, same scene before and after
`land100` (100 mixed mobs, no targets) and `fight100` (the same plus five 1000-health NoAI golems as targets); two 30 s windows each, `diagnostics.hooks=true`, no player. Before = this branch's base commit, after = this change.

| Scene | before: wildlife ms/t (goal) | after: wildlife ms/t (goal) |
|---|---|---|
| land100, window 1 / 2 | 0.274 (0.192) / 0.184 (0.120) | 0.274 (0.197) / 0.217 (0.146) |
| fight100, window 1 / 2 | 0.226 (0.151) / 0.151 (0.082) | 0.225 (0.138) / 0.109 (0.055) |

Window 1 includes warm-up; runs on this machine differ by about +-10 %, so a change below that can neither be claimed nor excluded (one run each). New per-tick work: one map lookup for the recover window per monster goal call (skipped while no reaction exists), a hesitation check for zombie and vindicator that returns at once unless a mob went down in the last 12 ticks, an ally box query only while a skeleton or vindicator is badly hurt.

### Not shown
- Everything a real player feels: whether HOLD and the side-step read as intent, whether 5 s of avoiding feels fair or like a stalemate, the axe of a holding vindicator (the goal keeps it aggressive), skeleton HOLD_FIRE against a real shield, whether the recover beat is long enough to read.
- A real raised shield: the test aid fakes the flag; blows and arrows were still applied to the golem.
- Vindicator side-step (only the zombie's), skeleton hide with cover, a "towards ally" disengage, pillager hurt back-off with an ally, hesitation of three or more pack mates.
- The vanilla leap and melee goals of a spider under the combat module's disabled flags.
- Laptop frame rate.

### Decisions the owner might reverse
Zombies hold and never flee; avoid cap 100 ticks then 80 ticks commit (`GuardLogic.AVOID_CAP_TICKS`, `COMMIT_TICKS`); thresholds 30/35/40 %; the pillager only keeps range; no feint; recover beat only after a stun, knockdown or hold (one pause of 15 ticks or more), never after stumbles; hesitation 12 ticks.

### Fixes after a mechanical scan (branch `agent/wildlife-tactics-fixes`; this section supersedes the wording above where it differs)
- **Recover beat by kind.** The hook only carries ticks, so the kind is read from the pause: a single pause of 15 ticks or more (stun 15, knockdown 30, a hold's pauses) makes a reaction big; a stumble (12) never does, also when stumbles chain (a sum of 12 + 12 + ... no longer counts). Only a big reaction gives the recover beat and makes pack mates hesitate. Pure logic: `GuardLogic.Episodes`.
- **Avoid budget.** The count is forgotten 200 ticks after the last avoiding decision (that tick is tracked), so short avoids less than 200 ticks apart still add up to a commit, further apart never do.
- **Skeleton low-health retreat.** At most 100 ticks (hops of 30 ticks, 40 ticks pause between), then 200 ticks cooldown (`GuardLogic.HurtRetreat`), also ended by recovery or an ally within 5 blocks. It cannot shoot while it hops: our goal (priority 3) outranks the vanilla bow goal (4), takes MOVE and LOOK and stops it, and the bow goal cancels any path every tick while it sees its target, so a flagless retreat would be undone at once; the bow shoots in the pauses between hops.
- **Vindicator.** A disengaging vindicator hit by its target ends the disengage at once, commits and fights back. Walk requests use `walk()`: a refused budget slot is retried a few ticks later, a granted attempt without a path ends the move (recover beat or disengage, the latter with its cooldown) instead of asking every tick. The ally box query comes after the cheap checks (health, cooldown, budget).
- **Pillager.** Its wider back-off below 40 % charges the shared avoid budget; during the commit window it backs off only as far as a healthy one (5 blocks).
- **Raids.** A raider in an active raid (`hasActiveRaid()`) never uses the low-health disengage (vindicator) or the wider back-off (pillager). The witch's older RECOVER is unchanged.
- **Switches off.** With `monsters.tactics.skeleton=false` the skeleton no longer reacts to a pause end, nor does the recover beat force any decision of a goal whose tactics are off; the zombie, vindicator, pillager and spider goals exist only with their switch on, or gate on it.
- **Archer reset.** The archer's raising state is cleared after an unseen gap, a target change, no target and a dropped bow.
- **Test aids.** `shield <bool>` never marks players (the operator included), says so in its answer, uses weak flags (dropped when the entity is removed) that are cleared when the server stops. `debuglog` no longer switches on the birds', fish's and villagers' debug logging (those keep `debug true`); it only logs the monsters' tactic changes without name tags. New `shieldfake <bool>`: a Fabric FakePlayer really uses a shield item (`startUsingItem`), a probe counts its use time down once per server tick through the private `useItemRemaining` field (a fake player is never ticked), and the monsters read the vanilla `isBlocking()`.
- **Shield, how vanilla decides (javap of the mapped 1.21.1 jar).** `isBlocking()` is: using an item, whose animation is BLOCK, and use duration minus remaining use time at least 5 (a five tick warm-up). `isDamageSourceBlocked` blocks when the shield is blocking and the attacker is in front: the vector from the attacker's position to the defender with y set to 0, normalised, has a negative dot product with the defender's head view vector, i.e. within 90 degrees either side of where the head looks (projectiles with pierce level are not blocked, nor damage tagged as bypassing shields). The wildlife rule uses `isBlocking()` itself, `getYHeadRot` for the facing, and a stricter 70 degrees so the mob never holds at a spot where the shield would still let the blow through; between 70 and 90 degrees it attacks even though vanilla would still block it (that is the margin a side-step aims past: 110).
- **Evidence (headless, no client).** FakePlayer shield: `fake shield age=3t isBlocking=false`, `age=4t isBlocking=true` (the warm-up), a vindicator in a sealed room: `t=242 VANILLA -> HOLD dist=1.2 shield=hold`, `t=402 HOLD -> VANILLA shield=commit`, `t=442 -> HOLD`, `t=522 HOLD -> VANILLA` after the fake player lowered its shield. The fake player's health stayed 20.0 during the commit blows; whether the fake player is invulnerable or the shield took them was not separated. Raid (glass hall with 8 beds, 8 villagers, 6 golems of 1000 health, 5 waves, pillagers set to 4 health each 2500 ticks): `status=victory ticksActive=6307 waves=5/5`, then `stopped`; no `hurt=true` and no `DISENGAGE` line in the whole log. Vindicators at 3 health were not present at the moments they were hurt (only pillagers were hit), so the vindicator side of the raid gate is shown by the code and not by a run.
- **Not shown.** The player exclusion of the `shield` command with a real player online (no player could connect; the rule is a pure function with a test); path refusal and NO_PATH ends on a server (pure `pathReaction` test only); the 100/200 tick skeleton retreat window on a server (pure test); the archer reset on a server (pure test).

## Trust of wild wolves and deer (solo shift 2026-12-23)
Design line "Individual trust associations respond to explicit interaction" in its first form (`TrustBook`, `TrustHooks`). Each wild wolf (not tamed) and each deer remembers at most 4 players with a trust of 0-100, saved as an entity attachment.
- **Gain:** feeding a wild wolf its meat (any item its `isFood` accepts, one item used up; bones still tame as in vanilla) or a deer its fruit (the deer's own feeding keeps breeding as before): +10 below 40 trust, +6 below 70, +3 above; at most one gain per 10 seconds, hearts (green sparkles) show it.
- **Effect:** the distance at which the animal starts to flee from that player shrinks by up to 80 % (full trust keeps a fifth of the usual 10 blocks), through `TrustHooks.radiusFactor` in `WolfPerception.threatLevel` and `DeerGoal.perceive`. Sneaking still halves nothing more: a sneaking player was already no threat.
- **Fade and harm:** -1 trust per game day without contact; hurting the animal sets trust to 0 and refuses any gain for three days (angry particles and a message instead).
- **Not trust:** no following, no sitting, no ownership, no sharing between animals or generations. Wolves of a pack do not talk about the player.
- **Evidence:** `WildlifeSelfTest` (gains, cooldown, fading, harm and lock, caps, save and load, corrupt data), and a gametest with a mock player feeding a wolf meat three times in the API (one gain, one item used, factor 0.92, harm resets and locks). Not seen in a client: whether the shortened flight distance is noticeable, the particles.
