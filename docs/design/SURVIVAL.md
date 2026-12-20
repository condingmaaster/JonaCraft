# JonaCraft Survival — first package

Status (2026-12-20, polish pass on branch `agent/survival-polish`, see "Polish pass" at the end of section 6; first
implementation on branch `agent/survival-basics`): all four mechanics implemented in module `survival/`
(`jonacraft_survival`, part of the dev candidate). Verified by `SurvivalSelfTest` and by fake-player runs on a
headless Highlands server; **not yet played in a client**. The decisions in section 6 were made by Claude and are
config values. Sections 1–5 are the original draft; section 6 lists where the implementation differs.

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
- Drinking from a water block: sneak + use with both hands empty on water within reach, 20-tick cooldown, vanilla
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
  milk bucket +6, honey bottle +2, beetroot/mushroom/rabbit stew +3, melon slice +1, harmless potions +2 (potions with a harmful effect give none).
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
- Food groups are decided only by our item tags `jonacraft_survival:food_group/<group>` (grain, meat, fish, plant,
  sweet, meal). The Fabric convention tags (`c:foods/cooked_meat`, `c:foods/soup`, …) take part only as optional
  entries inside those files, so other mods' foods join through them; there is no separate override order. An item in
  several groups counts for the first match in the order grain, meat, fish, plant, sweet, meal.
- Well fed: each group present among the last 8 foods scores 1, or 2 if a prepared food (`#jonacraft_survival:prepared`:
  bread, stews, pies, cake; later oil-fried foods) of that group is there; a total of at least 3 → +2 saturation on
  each meal. So prepared food counts double for its own group, a single food never counts twice. Excluded foods (raw
  meat and fish) score nothing.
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
parse never throws, out-of-range values clamped): `enabled`, `preset=gentle` (the default; section 6), `thirst.enabled`,
`temperature.enabled`, `food_variety.enabled`, `rest.enabled`, `hints.enabled`, plus per-rate overrides; client keys
`hud.thirst`, `hud.temperature`, `hud.status` (no vignette exists). The comments in the written default config file are
English only; all player-visible messages and command feedback are lang keys (en_us, de_de). Debug command `/jcsurvival` (permission 2): show, set, probe.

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
  multiply on top. Survival's own share never goes below 0.5 for regeneration and 0.6 for the maximum (stated in
  `SurvivalStep`, and combat clamps the same way). The true worst case, with combat's own factors on top: sprint,
  shield and food ≤ 6 give 0.5 × 0.5 × 0.5 = 1/8, times survival's 0.5 = **1/16 regeneration**; the maximum is 0.5
  (food 0) × 0.6 = **0.3**. Stamina still regenerates and is still usable, but it is slow in that corner: the earlier
  sentence "stamina never becomes useless" was too strong. Combat's factors are not changed here.
- Mobs and animals: no change in v1. Deer drinking at streams already tells the player where fresh water is. Noise
  (Wildlife hearing): drinking and shivering make no noise in v1.
- Phantoms: vanilla insomnia stays; tiredness is separate. Possible later link (phantoms only when Exhausted).
- Existing worlds: player state comes from Fabric data attachments with defaults (full thirst, comfortable,
  no meals, rested), so an existing world starts cleanly; no world generation is involved. The Fabric attachment API is
  marked experimental in 1.21.1 — verify it before use or fall back to Core's `VersionedStateStore`. Removing the mod
  drops the player data with a log line; marked bottles stay ordinary water bottles (`custom_data`).
- Other mods' foods and drinks: convention tags plus our datapack maps; untagged foods only count for repetition.
  Modded water containers are fresh unless mapped.
- Multiplayer: server-authoritative; clients only receive a compact state payload when rounded values change: once per
  sample (every 20 ticks by default) and immediately after drinking, eating, joining and respawning.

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

## 6. Implementation (2026-12-20)

### Decisions (by Claude, Jona can change them)

Each decision is a config value in `config/jonacraft_survival.properties`.

1. **Package = thirst, temperature, food variety, rest** (`thirst.enabled`, `temperature.enabled`,
   `food_variety.enabled`, `rest.enabled`) — rest is small and only matters with combat, so it came last.
2. **Thirst and cold kill only on Hard** (`damage.can_kill_on_hard=true`) — the exact vanilla starvation floors
   (Easy stops at 10 HP, Normal at 1 HP, Peaceful never), which players already accept; `false` makes Hard stop at 1 HP.
3. **Murky water = fixed short Hunger effect** (`water.murky_hunger_ticks`) — predictable is fair; no random sickness.
4. **Default preset Gentle** (`preset=gentle`; deviates from the draft's Standard) — nobody has played it yet, so a new
   world should not be able to hurt anyone through untuned numbers; Standard/Harsh are one line away.
5. **Altitude cold above y 100** (`temperature.altitude_cold`, `altitude_start_y=100`,
   `altitude_blocks_per_degree=25`) — otherwise the Highlands barely feel colder than the valleys.
6. **Overworld only** (`temperature.overworld_only=true`) — Nether heat needs its own answers and is untested.
7. **Combat reads survival's stamina modifier only through an optional Core capability** (`rest.stamina_bridge`) —
   Core has the key `jonacraft:player_stamina_modifier`; combat looks it up by reflection at server start, so it has no
   compile dependency and behaves exactly as before without Core or survival; survival works without combat.
8. **One global config file** — same as every other module; per-world rules can follow.

### Presets

A preset picks the defaults; any knob set to a whole number is explicit and clamped to its range; missing, `auto` or
text follows the preset. Independent of the preset: `enabled` (master switch: off means no mixins, no tick handler,
no hooks, no commands, no HUD, no effects; one log line says so), one switch per mechanic, `hints.enabled`, the
`hud.*` client switches.

| | Gentle (default) | Standard | Harsh |
|---|---|---|---|
| Thirst drain (`thirst.drain_percent`) | 50 % — full to empty idle in 4 game days | 100 % — 2 game days | 150 % — 1.3 game days |
| Damage from thirst/heat/cold (`damage.enabled`) | none: thirst 0 only blocks regeneration, zones only slow/block regen | 1 HP per 4 s (thirst) / 5 s (Freezing, Overheating) above the floor | as Standard |
| Murky water Hunger (`water.murky_hunger_ticks`) | 5 s | 10 s | 20 s |
| Body temperature rate (`temperature.rate_hundredths_per_second`) | 0.08 /s | 0.10 /s | 0.15 /s (wet doubles it) |
| Food variety floor (`food_variety.floor_percent`) | 70 % | 40 % | 40 % |
| Tiredness while awake (`rest.awake_ticks_per_point`) | 27 per game day | 40 per game day | 53 per game day |

Fixed for all presets: hints at thirst 6 (no regeneration) and 2 (no sprint), zones at |T| 4/7/9, variety −20 % per
repeat in the last 8 meals, Well fed +2 saturation from a group score of 3 (each group scores 1, 2 with a prepared food), sitting on a seat
lowers tiredness (twice as fast with a lit campfire in the heat box).

### What exists

- **Thirst**: 0–20, drains with time and with the same exhaustion that drains hunger (8 exhaustion = 1 point),
  ×1.5 Hot, ×2 Very hot. Drinking: sneak + both hands empty + use on water (source +2, flowing/stream +3), water bottles
  +6, sneak on a water cauldron +2 (see "Polish pass": only a sip that gains thirst takes a level), other drinks from the data map
  `data/*/jonacraft_survival/drinks/*.json` (milk 6, stews 3, honey 2, harmless potions and stews 2/3, melon 1). Water quality comes from
  biome tags: `murky_water` (swamps), `salty_water` (oceans, beaches). Bottles filled there are marked; a marked
  bottle is boiled by holding use on a lit campfire for 3 s; a salt-water bottle is refused instead of drunk.
  Peaceful refills thirst like vanilla hunger.
- **Body temperature**: T moves toward a target E at the preset rate (wet ×2). E = biome + altitude + night (sky
  visible) + rain −2 / snow or thunder −3 + wet −2, capped at ±10, then leather (cancels up to 4 points of cold, never
  warms above 0) or metal armour (+0.5 each in heat), a roof (halfway to 0), heat sources (lit campfire/fire/lava +5,
  furnaces +2, never above +2). Fire Resistance and standing in water stop warming above 0. Effects: Cold = +25 % food
  exhaustion, Very cold = −10 % speed, Very hot = no natural regeneration, Freezing (vanilla freeze damage) / Overheating
  damage only with `damage` on. Reads per sample and player: 1 biome lookup, 2 sky-light reads, 1 heightmap read, 2
  fluid reads, 4 armour slots; the heat scan (7×5×7 box, at most 245 block reads, only loaded chunks) runs at most
  every 40 ticks and only when cold or sitting. Samples every 20 ticks (`sample_interval_ticks`, 20–40), staggered per
  player; O(players).
- **Food variety**: classified by item tags `food_group/{grain,meat,fish,plant,sweet,meal}` (with optional `c:foods/*`
  entries), `prepared`, `no_well_fed` (raw meat and fish). Nutrition and saturation are scaled before `Player.eat`,
  never below the floor and never below 1 nutrition; vanilla food numbers are untouched. Tooltip shows "tired of this".
- **Rest**: tiredness 0–100 from awake time and exhaustion; Tired (60) slows stamina regeneration, Exhausted (85) caps
  stamina at 80 % and slows mining by 10 %. Sleeping through a night (the server skips to morning) resets it to 0, being woken early does not; a furniture seat counts through
  the optional entity tag `seats` (`jonacraft_furniture:seat`, no compile dependency).
- **Stamina bridge** (combat): thirst ≤ 6 ×0.5, cold ×0.8, tired ×0.8 on regeneration and exhausted ×0.8 on the
  maximum, clamped by combat to at least 0.5 (regen) / 0.6 (max), multiplied onto combat's own factors.
- **Fairness**: every damage is announced first (HUD plus a one-time hint per mechanic per player, stored with the
  player); first hit one interval after entering the zone; no instant deaths; creative/spectator untouched; Peaceful
  pauses damage, penalties and hints (thirst refills, tiredness does not build) but body temperature keeps moving.
- **Persistence**: Fabric data attachment on the player, schema version 1, saved with the player (relog, restart),
  bad values sanitised. **Death resets** thirst (full), temperature (0), wetness, tiredness and the meal memory;
  the shown hints are kept.
- **HUD (stand-in)**: one plain text line in the top-left corner ("Water 14 · Cold · Tired · Well fed"; hidden under
  the F3 screen), all drawing in `client/SurvivalHud`, so the later interface module can replace it. No textures, no vignettes.
- **Commands** (op level 2): `/jcsurvival config | show [player] | inspect [player] | set <player>
  <thirst|temperature|tiredness> <value> | hints reset <player> | probe <pos>`, and fake-player debug runs `debug sim
  <pos> <seconds> [keep]`, `debug drink <pos>`, `debug floor <pos> <health>`, `debug fake <value> <n>`.

### Server evidence (headless, Highlands seed 12345, preset Standard unless noted)

| Situation | E (target) | Result |
|---|---|---|
| Valley floodplain (-1440 88 152), day, clear | −1.29 | comfortable; thirst 20 → 17.50 in 300 s |
| Savanna plateau (-1036 182 -100), day | +5.74 (base 9.02, altitude −3.28) | Hot; thirst 20 → 12.67 in 600 s (×1.5) |
| Same valley spot in rain | −5.29 (rain −2, wet −2) | Cold within seconds, hint `cold`, no damage |
| Frozen peak (190 216 -200), night, clear | −10 (base −10, altitude −4.64, night −2) | Freezing after 100 s; 19 hits stop at 1 HP (Normal) |
| Same peak, night, snowing | −10 (snow −3) | T −2/20 s; hint `freezing` before the first hit |
| Same peak with a lit campfire, night, snowing | −5 (heat +5, 130 block reads) | stays Cold, 0 damage; a body at −9.5 warms to −5 in 60 s |
| Stream drinking (-988 97 -108 / -972 80 -132) | | flowing fresh +3 (5 → 8), source fresh +2 (8 → 10) |
| Same water repainted swamp / ocean (`fillbiome`) | | murky +2 with Hunger; salty +0 |
| Thirst 0 from 20 HP: Easy / Normal / Hard / Peaceful | | 10 HP / 1 HP / 0 HP (would die) / no damage, thirst refills |
| Master switch off | | log "master switch off", mixins not applied, `/jcsurvival` unknown, combat stamina bridge off |

Zero ERROR/Exception lines in all three server runs; with survival on, combat logs "stamina bridge on".

### Polish pass (branch `agent/survival-polish`)

- **Mixins never stop the game.** Both configs are `required: false`, `defaultRequire 0`, every injection has
  `require = 0`. `SurvivalMixinPlugin` checks after each mixin whether the hook is really in the target class (the
  target calls the handler; for the biome accessor, the target defines the method) and publishes the verdict;
  `HookCheck` reads it at server start (client hooks at client start; target classes not loaded yet are loaded
  without initialising), logs one line per missing hook ("X not applied: mechanic 'Y' is off (...)") and switches the
  mechanic off through `HookStatus` (read by `SurvivalConfig.thirstOn/temperatureOn/foodVarietyOn/regenBlockOn` and
  the water-quality code), so HUD flags, hints and effects follow. Mapping: `LivingEntity.completeUsingItem` → thirst;
  `Biome` accessor → temperature; `Player.eat` → food variety; `BottleItem.use` → water quality (all water fresh, no
  marking or boiling); `FoodData.tick` → regeneration block; `Player.causeFoodExhaustion` → activity measure (thirst
  and tiredness follow time only); client `Minecraft.startUseItem` → drinking by hand (thirst hint then names only
  bottles; a dedicated server cannot know a client's hook, so this one is only logged on the client); client
  `LocalPlayer.hasEnoughFoodToStartSprinting` → client sprint prediction only. With all hooks present one line says so.
  `/jcsurvival hooks` shows the verdicts.
- **Sprint block is enforced on the server**: every tick a sprinting player whose state forbids sprinting (thirst ≤ 2,
  not riding, not able to fly) is stopped (`SurvivalServer.enforceSprint`). The client prediction stays for feel.
- **Cauldron**: a level is taken only when the sip can give thirst (thirst below 20 and the 20-tick cooldown over),
  otherwise the use falls through to vanilla (`PASS`, no `SUCCESS` without a drink). When the gain is clamped (thirst
  19 + 2 → 20) the level is still taken.
- **Potions**: the drinks map has `harmless_only` (default false); `minecraft:potion` and `minecraft:suspicious_stew`
  set it. Such an item gives no thirst if its potion, stew or food effects contain any effect of the harmful category
  (poison, instant damage, weakness, slowness, wither, hunger, blindness, nausea...). The water bottle is separate
  and always gives thirst; potions without effects (awkward, mundane, thick) count as harmless (+2).
- **Brewing**: the quality marker lives in `custom_data` of the bottle. A brewing stand builds a new item for a recipe
  and drops it, so the result is an ordinary potion (+2 thirst, not a water bottle); a bottle that no recipe changes
  keeps it. Brewing can therefore "clean" a murky or salt bottle at the price of an ingredient; accepted.
- **HUD** moved to the top-left corner, where vanilla draws nothing (bubbles, armour, mount health and item name are
  all above the hotbar); still plain text in `client/SurvivalHud`.
- **Command feedback** is lang keys (`command.jonacraft_survival.*`, en_us and de_de) with the English text as
  fallback. New debug commands: `hooks`, `debug item <item>` (drink on the fake player), `debug cauldron <pos>`,
  `debug sprint`. Dead code `clearModifiers` and `copyFrom` removed.

### Not shown (needs a client)

The HUD line, clicking water with an empty hand (client intercept), drinking bottles, boiling on a campfire, eating
(variety scaling, tooltips), sleeping and sitting, the sprint block at thirst 2, the hint chat/action-bar messages.

### Differences from the draft, limits and placeholders

- Default preset Gentle instead of Standard (decision 4).
- Dehydration damage: 1 HP per 4 s at thirst 0 (draft did not fix it); the draft's "≥ 90 s from comfortable to
  freezing damage" holds when dry (0.10/s), wet it is about 45 s.
- The environment is capped at ±10 before clothing, roof and heat, so a campfire always helps by its full amount.
- Rest's "near a campfire" uses the 7×5×7 heat box, not the draft's 4 blocks.
- The HUD is a text stand-in; vignettes and hint toasts are not built (hints use chat plus the action bar).
- Placeholders: all numbers are untested in play; English and German texts only; no own textures or sounds
  (vanilla drink and brewing sounds).
- Limits: the cake block is not counted for variety; drinking from water needs both hands empty (an item in the off hand keeps its own use), and a block under the crosshair keeps its own use unless open water lies in front of it;
  HUD food prediction mods over-predict reduced meals.
