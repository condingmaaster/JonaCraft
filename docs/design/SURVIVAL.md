# JonaCraft Survival — first package (design draft)

Status: draft for Jona's approval, nothing implemented.

Planned module `survival/`, mod id `jonacraft_survival`. Builds on MASTERPLAN ("challenging but fair survival";
module `survival`: survival rules, guidebook, optional quests). Every number below is a **proposal** to be tuned in
play; none has been tested. Existing systems referred to are those on the integration branch on 2026-12-19
(combat stamina in `CombatState`, Industry flour/dough/bread recipes, Highlands preset with streams, furniture seat
entity, Core `CapabilityRegistry`).

## 1. What survival should feel like

The world, not a timer, is the challenge. Water, cold and food matter because of *where* you are: a mountain stream is
a gift, a night on a Highlands summit in the rain is dangerous, a desert crossing needs bottles. Every danger is
announced early, grows slowly and can be answered with things the player already knows: a campfire, a roof, leather
clothes, a bottle, a varied meal. Nothing kills instantly or by surprise, each rule mirrors something vanilla players
already understand (the hunger bar, starvation by difficulty), and every mechanic can be switched off on its own.
The campfire becomes the small centre of early survival: it warms, boils water and is where you rest.

## 2. First package

Four mechanics, in build order. Thirst and temperature carry the package; food variety is mostly data; rest is
small and can be dropped (decision 1).

### 2.1 Thirst

Experience: a row of water drops above the hunger bar. You drink from streams, lakes and cauldrons with an empty
hand, or carry water bottles. Seawater must be boiled first; swamp water upsets your stomach a little.

Rules (proposal):
- Thirst 0–20 (shown as 10 drops), starts and respawns at 20. Persisted per player.
- Drain: 1 point per 2400 ticks (2 min) always, plus 1 point per 8.0 vanilla food exhaustion (vanilla: 4.0 = one food
  point, so thirst drains at half the activity rate of hunger). Hot zones multiply drain (see 2.2).
- Drinking from a water block: sneak + use with empty main hand on water within reach, 20-tick cooldown, vanilla
  drink sound. Source water +2, flowing (non-source) water +3, so streams are the best wild water.
- Water quality by biome tag at the water block, deterministic, no random illness:
  fresh (default) — as above; murky (`#jonacraft_survival:murky_water`: swamp, mangrove swamp) — +2 and vanilla
  Hunger effect 10 s; salty (`#jonacraft_survival:salty_water`: all oceans, beaches) — cannot be drunk, action-bar
  message "Salt water — boil it first". Cauldron water always counts as fresh (collected rain).
- Water bottle: +6. A bottle filled from murky/salty water gets a quality marker stored in vanilla
  `minecraft:custom_data` (not a custom component, so removing the mod never breaks the item); tooltip shows it.
  Unmarked bottles (old worlds, other mods, cauldrons) are fresh.
- Boiling: hold use with a marked bottle on a lit campfire for 60 ticks → marker removed. (Later: Industry kettle.)
- Other drinks from a datapack map `data/<ns>/jonacraft_survival/drinks/*.json` (item → thirst, quality). Defaults:
  milk bucket +6, honey bottle +2, beetroot/mushroom/rabbit stew +3, melon slice +1, potions +2.
- Effects: thirst ≤ 6 — no natural health regeneration (added to vanilla's food ≥ 18 rule); thirst ≤ 2 — no sprinting;
  thirst 0 — 1 damage every 80 ticks, stopping at the same floor as vanilla starvation (Easy 10 HP, Normal 1 HP,
  Hard may kill). Peaceful: thirst refills like vanilla hunger, no damage.

Shares: vanilla exhaustion as activity measure; streams (Terra Highlands) and cauldrons as sources; campfire for
boiling; combat stamina regen ×0.5 at thirst ≤ 6 through the bridge (section 5).
HUD: 10 drops right side above hunger, shifted up while the air bubbles show; flashing at ≤ 6 like vanilla hunger shake.
Fair: three warnings (bar ≤ 6, ≤ 2, first damage) and a one-time hint toast at the first ≤ 6 explaining how to drink;
from full to first damage idle is 48 000 ticks (2 game days); damage floors match vanilla starvation.
Performance: one counter per player, updated every 20 ticks; drinking uses the existing hit result, no block scan.
Test headless: pure `ThirstRules` self-test (drain, caps, floors per difficulty, peaceful); Fabric GameTest with a mock
server player (`makeMockServerPlayerInLevel`) for drain over simulated ticks, bottle drink, death reset, save/reload;
biome-tag classification by a debug command at fixed positions. Drinking by hand needs Jona's client check.

### 2.2 Body temperature

Experience: a small thermometer next to the hotbar that stays grey while you are comfortable and turns blue or orange
as you get cold or hot. Mountains, night, rain and wet clothes make you cold; deserts make you hot; a fire, a roof and
leather clothes help.

Rules (proposal). Every 20 ticks (staggered per player) the server computes an environment target E, then moves body
temperature T toward it.
- Base: vanilla height-adjusted biome temperature t at the player: `E = clamp((t − 0.75) × 8, −10, 10)`
  (forest ≈ 0, taiga ≈ −4, snowy plains −6, frozen peaks −10, desert +10).
- Altitude (JonaCraft rule on top of vanilla's weak lapse): −1 per 25 blocks above y 100 (Highlands summit y 257 → −6).
- Night −2 if sky is visible. Rain on the player −2, thunder or snowfall −3. Wet (in water, or rain within the last
  600 ticks) −2.
- Shelter: no sky above the head → E is pulled halfway toward 0.
- Heat source, checked only when E < 0, every 40 ticks: lit campfire, fire or lava within 3 blocks horizontally and
  2 vertically → +5; lit furnace/smoker/blast furnace → +2; strongest counts.
- Clothing: each leather armour piece +1 against cold only; each metal armour piece −0.5 in heat (E > 0).
  Fire Resistance ignores heat. Standing in water caps E at 0.
- T moves toward E by 0.1 per second (0.2 while wet). Range −10…+10.

Zones and effects:
| \|T\| | Name | Cold side | Hot side |
|---|---|---|---|
| < 4 | Comfortable | none | none |
| 4–7 | Cold / Hot | food exhaustion +25 %; combat stamina regen ×0.8 (bridge) | thirst drain ×1.5 |
| 7–9 | Very cold / Very hot | movement −10 % | thirst drain ×2, no natural regeneration |
| ≥ 9 | Freezing / Overheating | 1 damage per 100 ticks (vanilla freeze damage type) | 1 damage per 100 ticks |

Damage stops at the starvation floors of 2.1. Temperature applies in the Overworld only (decision 6); Nether and End
stay vanilla.
Shares: vanilla biome temperature and weather; Terra Highlands height (no Terra code needed); Atmosphere seasons
later shift E through the Core calendar snapshot; campfire as heat source; combat bridge for the cold stamina penalty.
HUD: thermometer left of the hotbar with 5 colour steps and an arrow when T is moving; vanilla-style frost vignette
when Very cold, warm vignette when Very hot. Debug overlay via command shows E and each term.
Fair: from comfortable to damage takes at least 90 s at the fastest rate, with two visible zone changes first; the
target is always explained by the debug/tooltip breakdown; a one-time hint at the first Cold/Hot zone ("Find shelter,
light a campfire, wear leather").
Performance: per player every 20 ticks: one biome lookup, one heightmap sky check, one rain check. Heat source check
only when cold, every 40 ticks, at most 7×5×7 = 245 block-state reads in loaded chunks. Nothing per tick, nothing
per block in the world.
Test headless: pure `TemperatureModel` self-test (each term, clamps, rate, zone boundaries); `/jcsurvival probe x y z`
prints E and its terms at a position without a player → fixed positions on Highlands seed 12345 (summit near
−1080/257/8, river valley, a desert), with `/weather rain` on and off, with a campfire placed and under a roof;
mock-player GameTest for T convergence and damage floor.

### 2.3 Food variety

Experience: eating the same thing again and again feeds you less; a mixed diet (and the bread you made from your own
milled flour) gives a small "Well fed" bonus. Vanilla hunger stays as it is.

Rules (proposal):
- Each player remembers the last 8 foods eaten (item ids, persisted).
- An item already in that list k times gives nutrition and saturation × max(0.4, 1 − 0.2·k). Tooltip: "You are tired
  of this (60 %)".
- Food groups from the Fabric convention tags (`c:foods/fruit`, `c:foods/vegetable`, `c:foods/cooked_meat`,
  `c:foods/cooked_fish`, `c:foods/bread`, `c:foods/soup`, `c:foods/berry`, …) mapped to six groups: grain, meat, fish,
  fruit/vegetable, sweet, meal. Our own tag `jonacraft_survival:food_group/<group>` overrides.
- Well fed: last 8 foods cover ≥ 3 groups → +2 saturation on each meal. Prepared foods (`#jonacraft_survival:prepared`:
  bread, stews, pies, cake; later oil-fried foods from the oil press) count double toward the group check.
- Raw meat and spider eyes are never "Well fed" sources.
Shares: Industry hand mill → flour → dough → bread chain gets a real survival reason (tags only, no Industry code);
oil press adds fried foods later through the same tag. Vanilla `FoodData` stays the store.
HUD: none beyond tooltip and a small "Well fed" status icon.
Fair: never below 40 %, never negative; the reason is in the tooltip before you eat.
Performance: work only on eat events.
Test headless: pure `MealMemory` self-test (ring buffer, multipliers, groups); GameTest mock player eats 5 bread and
checks food level; tag resolution for vanilla foods via a debug command.

### 2.4 Rest (optional, small)

Experience: long days without sleep or a lot of hard work make you tired; tiredness never hurts you, it only slows your
combat stamina and mining a little. Sitting on a chair or by a campfire, or sleeping, helps.

Rules (proposal): Tiredness 0–100, +1 per 600 ticks awake (40 per game day), +1 per 4.0 food exhaustion. Sleeping
in a bed sets 0. Sitting (riding `jonacraft_furniture:seat`, identified by entity type id, no compile dependency)
−1 per 40 ticks, ×2 within 4 blocks of a lit campfire. ≥ 60 Tired: combat stamina regen ×0.8; ≥ 85 Exhausted:
combat stamina max ×0.8, mining speed ×0.9. No damage, ever. Survival adds no second stamina bar; combat stamina stays
the short-term bar and tiredness only modifies it.
HUD: hidden below 60, then a small moon icon. Test: pure self-test; mock-player GameTest for accumulation and bed reset.

### Config and presets (all mechanics)

Server file `config/jonacraft_survival.properties` (same pattern as combat/atmosphere: defaults written on first start,
parse never throws, out-of-range values clamped): `enabled`, `preset=standard`, `thirst.enabled`,
`temperature.enabled`, `food_variety.enabled`, `rest.enabled`, `hints.enabled`, plus per-rate overrides; client keys
`hud.thirst`, `hud.temperature`, `hud.vignette`. Debug command `/jcsurvival` (permission 2): show, set, probe.

| Preset | Drain rates | Damage | Murky water | Variety floor |
|---|---|---|---|---|
| Gentle | ×0.5 | none (effects stop at "Very" zones and thirst 0 just blocks regen) | harmless | 70 % |
| Standard | ×1.0 | starvation floors by difficulty | Hunger 10 s | 40 % |
| Harsh | ×1.5 | as Standard, temperature rate 0.15/s | Hunger 20 s | 40 % |

## 3. Deliberately not in the first package

- Seasons: Atmosphere owns the calendar and it does not exist yet; temperature gets a single seasonal offset term later.
- Food freshness/spoilage: needs timestamps on stacks, breaks stacking with other mods and is tedious; revisit after play.
- Diseases, injuries, broken bones: high frustration risk; not before the basics are tuned.
- Skills and RPG progression: belongs to `ascension`; survival only exposes values it can read later.
- Quests and guidebook: need stable content to describe; the one-time hint toasts are the stopgap.
- Custom clothing and early tools (flint knife, waterskin, kettle): first prove the rules with vanilla leather, bottles
  and campfires; Industry kettle and a waterskin are the first candidates afterwards.
- Wind chill from Atmosphere wind, body-heat from hot springs/volcanoes, Nether heat: later terms of the same model.

## 4. Interactions and risks

- Vanilla hunger/saturation: untouched as a store; variety scales the values passed to `FoodData.eat`. Food eaten
  outside the item path (cake block) is not counted. HUD mods that predict food (AppleSkin) will over-predict when
  variety reduces a meal.
- Natural regeneration: thirst/temperature add conditions in `FoodData.tick` (mixin). Risk of conflict with other mods
  that rewrite regeneration; keep the mixin a small injected check, not an overwrite.
- Combat stamina: combat has no Core dependency today and computes its own `regenFactor`/`maxFactor` in
  `CombatServer`. The bridge needs combat to optionally read a Core capability (decision 7). Without it each module
  works alone; only the stamina penalties are missing. Combat's own "food 0 → max 50 %" rule stays; survival penalties
  multiply on top, floor 0.5 for regen and 0.6 for max combined, so stamina never becomes useless.
- Mobs and animals: no change in v1. Deer drinking at streams already tells the player where fresh water is. Noise
  (Wildlife hearing): drinking and shivering make no noise in v1.
- Phantoms: vanilla insomnia stays; tiredness is separate. Possible later link (phantoms only when Exhausted).
- Existing worlds: player state comes from Fabric data attachments with defaults (full thirst, comfortable,
  no meals, rested), so an existing world starts cleanly; no world generation is involved. The Fabric attachment API is
  marked experimental in 1.21.1 — verify it before use or fall back to Core's `VersionedStateStore`. Removing the mod
  drops the player data with a log line; marked bottles stay ordinary water bottles (`custom_data`).
- Other mods' foods and drinks: convention tags plus our datapack maps; untagged foods only count for repetition.
  Modded water containers are fresh unless mapped.
- Multiplayer: server-authoritative; clients only receive a compact state payload when rounded values change
  (at most every 10 ticks).

## 5. Module layout and build order

```
survival/  (jonacraft_survival; depends on jonacraft_core + Fabric API only)
  logic/   pure rules: ThirstRules, WaterQuality, TemperatureModel, MealMemory, Tiredness, Presets (no Minecraft imports)
  state/   per-player attachment + codec, schema version 1
  rules/   server hooks: tick scheduler slot, drink interaction, bottle fill marker, campfire boiling, eat hook, mixins
  net/     S2C state payload
  client/  HUD, vignettes, hint toasts
  data/    biome tags, food group tags, drinks map, en_us/de_de
```
Optional hooks, all through Core `CapabilityRegistry` or data, never a compile dependency between content modules:
- Core: new versioned key `jonacraft:player_stamina_modifier` (interface `regenFactor(player)`, `maxFactor(player)`),
  registered by survival, read by combat if present.
- Industry, Terra, Furniture: tags and entity type ids only. Atmosphere (later): calendar snapshot key for seasons.

Slices, each ending with `./gradlew check build` green plus its acceptance check:
| # | Slice | Acceptance |
|---|---|---|
| S0 | Skeleton: module, config, presets, attachment, `/jcsurvival show` | headless server loads, prints config, no ERROR/Exception lines |
| S1 | Thirst: drain, bottle drink, effects, damage floors, HUD | self-test; mock-player GameTest drains and refills; floors per difficulty; Jona sees the bar |
| S2 | Water quality: tags, hand drinking, bottle marker, campfire boiling, drinks map | probe classifies ocean/swamp/forest water correctly; marked bottle survives restart; Jona drinks from a stream |
| S3 | Temperature target only: `/jcsurvival probe` | fixed Highlands positions give expected E with rain/roof/campfire variations |
| S4 | Body temperature, zones, leather, HUD, vignettes | self-test; GameTest convergence and floor; Jona spends a night on a summit |
| S5 | Food variety with convention tags | self-test; GameTest repeated bread; tooltip in client |
| S6 | Rest + Core stamina key + combat reading it (combat change in its own slice) | without survival combat unchanged; with it, Tired lowers regen in a GameTest |
| S7 | Hint toasts, preset balance pass | Jona plays a new world on Standard for one session and reports |

## 6. Decisions for Jona

1. **First package = thirst, temperature, food variety, rest?** Recommend: yes, rest last — it is the smallest and only
   matters with combat.
2. **Can thirst and cold kill on Hard?** Recommend: yes — it mirrors vanilla starvation, which players already accept.
3. **Murky water: fixed short Hunger effect instead of random sickness?** Recommend: fixed — predictable is fair.
4. **Default preset Standard (not Gentle)?** Recommend: Standard — the masterplan asks for challenging survival, and
   Gentle is one line away.
5. **Extra altitude cold (−1 per 25 blocks above y 100)?** Recommend: yes — otherwise the Highlands barely feel colder.
6. **Temperature in the Overworld only for now?** Recommend: yes — Nether heat needs its own answers (fire resistance,
   gear) and is not tested.
7. **Combat may optionally depend on Core to read survival's stamina modifiers?** Recommend: yes — it is the
   masterplan's capability pattern and keeps both modules independent.
8. **Settings in one global config file (not per world)?** Recommend: global file now — same as every other module;
   per-world game rules can follow.
