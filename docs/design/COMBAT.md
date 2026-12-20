# JonaCraft Combat — player combat moves (design)

Module `combat/`, mod id `jonacraft_combat`, jar `jonacraft-combat-0.1.0-alpha.1`, MIT, common side (server and
client, strict split: everything under `client/` is client-only). Depends on Fabric API, Minecraft 1.21.1,
Java ≥ 21. No compile dependency on other JonaCraft modules (wildlife integration is optional and later).

Status: **prototype implemented** (0.1.0-alpha.1): server core, client input/HUD, first animations. Sections marked
*(next step)* are designed only. See §13 for what was built, deviations and the owner test checklist.
**Moves rework (branch `agent/combat-moves-rework`)**: kick, heavy, tackle and the hip throw now have distinct
signatures with visible mob reactions, see §3a, §14 (move comparison table) and §15 (evidence). Where §3 and §5
still show the old numbers, §14 and `moves.properties` are authoritative.

## 1. Goals and non-goals

Goals
- Player combat with readable, skill-based moves: dodge, parry with a counter window, charged heavy hit, light
  combos, kick/shove, weapon-specific heavy variants, and two unarmed styles (karate-style strikes and kicks,
  judo-style grab/throw/takedown).
- **Stamina** is the single limiting resource; every move costs stamina and has wind-up and recovery so nothing can
  be spammed.
- **Server-authoritative**: the client only asks for a move and plays animation. The server checks move enabled,
  phase, cooldown, stamina, weapon, reach, cone and line of sight, picks/re-validates the target and deals all damage.
- **It must look good**: third-person body poses (other players and the local player in F5) and first-person arm
  motion for every move, driven by the same synced move state.
- Every move switchable in `config/jonacraft_combat.properties`; timings/costs/multipliers tunable from a data file.
- Fair: no move is strictly better than a well-timed vanilla hit at equal stamina-free cost; spam clicking gains
  nothing; vanilla attack cooldown stays the core damage gate.

Non-goals (V1)
- No gore, no blood, no horror. Impacts are shown with vanilla crit/sweep/poof particles and vanilla sounds.
- No PvP tuning (PvP-relevant interactions are designed safely and default off, see §11).
- No animation library dependency, no new models, no new textures in V1; all poses are original keyframes in code.
- No real-world martial-arts brands or organisations; "karate-style" and "judo-style" are generic unarmed techniques.
- Mob combat tactics are designed here (§10) but implemented in the wildlife module later.

## 2. Inputs (default key bindings)

Vanilla 1.21.1 uses W A S D, Space, Shift, Ctrl, E, Q, F, T, /, Tab, L, P, C, X (the two creative hotbar keys), 1-9, F1-F3,
F5, F11 and the mouse buttons; Simple Voice Chat (shipped next to this module) uses G (groups), M (mute), N (disable),
H (hide icons), V (menu) and Caps Lock (push to talk); B is kept free as well. Our defaults avoid all of them. Every
binding is a normal `KeyMapping` in category "JonaCraft Combat" and can be rebound or unbound in Controls.

**Keyboard layout (acceptance fix).** GLFW (and so `KeyMapping`) binds a key by its *position* on a US keyboard, while
the Controls screen shows the *label of the player's own layout*. On a German QWERTZ keyboard the keys at the US
positions Z and Y carry swapped labels: a default "Z" is the key printed Y (bottom row, far left) and a default "Y" is
the key printed Z (top row). The first rework therefore showed the kick as "Y" and the grab as "Z" in the owner's
Controls screen, the opposite of this document. The defaults are now letters whose position and printed label agree
on QWERTY, QWERTZ and AZERTY and that nothing in vanilla 1.21.1 or Simple Voice Chat uses: **U** and **I**. Z and Y are
on the blocked list of the self-test for exactly this reason (a default there fails the build), next to the vanilla
and voice chat keys.

Why U and I and not something closer to WASD: every free key near the left hand is either vanilla (Q E R F T X C V B G
and the number row), Simple Voice Chat (G M N H V B, Caps Lock) or one of the two layout-dependent letters. What
remains that is free *and* layout-proof is on the right half of the keyboard: J K U I O (and the F-keys). J is
JourneyMap's map and K is Iris' shader menu, both very common, so they were not chosen; U and I are used by hardly
any mod, sit next to each other (kick and grab are pressed one after the other) and are reached by moving the right
hand off the mouse for a moment. That is a compromise; the best place for these two actions is a mouse side button
(button 4 for kick, button 5 for grab), but a laptop without a mouse and Android have none, so a side button cannot be
the default. The binding is a normal `KeyMapping`: set it to a side button in Controls if the mouse has them.
On Android there is no Alt key at all: the dodge needs a touch or Bluetooth-keyboard mapping (see the owner checklist).

| Action | Default | Input rule |
|---|---|---|
| Dodge / side step | **Left Alt** | press while holding a movement key -> dodge that way relative to the view; no movement key -> back-step |
| Kick / tackle | **U** | press; with a weapon in hand a quick snap kick, unarmed a roundhouse, **while sprinting (run-up of 10 ticks) a tackle**; while holding a grabbed mob -> takedown |
| Heavy attack | **R** (hold) | hold to charge, release to strike; weapon in main hand selects the variant |
| Grab / hip throw (unarmed) | **I** | first press grabs, second press (or the hold timeout after 6 ticks) throws the mob over the hip behind you |
| Light combo | vanilla attack (left click) | consecutive full-strength hits within the combo window |
| Parry | vanilla use with shield (right click) | raise the shield shortly before a melee hit lands |

Key conflict table (the self-test fails if a default is on the blocked list). Rows after the first block are from
memory and not verified against the mods' current versions; they only concern players who install those mods.

| Key | Used by | Combat default? |
|---|---|---|
| G, M, N, H, V, Caps Lock | Simple Voice Chat (default Controls entries) | no (the old grab G and kick V were moved away) |
| B | reserved next to the voice chat keys | no |
| X, C | vanilla: load / save hotbar activator | no (X was proposed for grab and rejected for this reason) |
| Z, Y | keyboard layout: the two keys swap labels on QWERTZ (and Z/W/A/Q/M move on AZERTY) | no (they were the defaults of the first rework and read as Y and Z on the owner's German keyboard) |
| W A S D Space Shift Ctrl E Q F T / Tab L P 1-9 F1 F2 F3 F5 F11 | vanilla | no |
| U | not used by vanilla; hardly used by common mods | **kick / tackle** |
| I | not used by vanilla; hardly used by common mods | **grab / hip throw** |
| R | not used by vanilla in-game; JEI/REI use it only inside inventory screens, Iris may use it to reload shaders | **heavy (unchanged)** |
| Left Alt | not used by vanilla; free-look camera mods and some Linux window managers use it | **dodge (unchanged)** |
| J, K | JourneyMap (map), Iris (shader menu) | no, too common among mods |
| O | free in vanilla; some minimap and replay mods | not used by us |

Migration: `options.txt` stores the key of every binding once the game has run, so changed defaults would be
ignored by existing players. The kick and grab bindings therefore got new ids once more (`key.jonacraft_combat.kick3`,
`key.jonacraft_combat.grab3`; before: `kick`/`grab`, then `kick2`/`grab2`), so the new defaults apply for the owner;
the old entries stay in `options.txt` unread. Nothing writes to `options.txt`. Dodge
and heavy keep their ids and therefore any rebinding the owner already made.

Decision: heavy attack uses a dedicated hold key instead of "hold left click", because re-interpreting the vanilla
attack key needs invasive client mixins on `Minecraft.startAttack`/`continueAttack` and would break mining feel.
"Hold attack to charge" stays an *(option for later)*.

### Keys after the owner's second test (2026-12-20): in reach of W A S D, fitted to the owner's layout
U and I were free of conflicts but out of reach: the owner had to let go of the mouse or of the movement keys to
press them. Rule from now on: every combat default lies where the left hand reaches it from W A S D
(`KeyDefaults.inReach`, checked by the self-test), and the defaults follow the owner's own key layout because he
makes the mod. Read from his `options.txt` (read only): X and the key left of it are hotbar slots 4 and 3, Tab is
slot 8, the mouse side buttons and the middle button are slots 5 to 7, F swaps hands, and Simple Voice Chat's group
and menu keys were moved by him to other keys. Current defaults: **kick / tackle V, grab / hip throw G, heavy attack
R (hold), dodge Left Alt.** Minecraft hands a key press to one binding only, so a default must never share a key
with a vanilla binding: grab on C (vanilla's creative-only "save hotbar" activator) did nothing in the owner's test and
was moved to G within the hour; the self-test now rejects every vanilla key. The only overlaps left
(`KeyDefaults.tolerated`) are Simple Voice Chat's default menu key V and group key G; players using that mod with its
defaults rebind one side. The ids are `key.jonacraft_combat.kick4` and `grab5`, so the new defaults apply at once;
nothing writes `options.txt`.

## 3. Move catalogue (default values; data file `jonacraft_combat/moves.properties`)

Ticks are game ticks (20 per second). Phases: **wind-up → active → recovery**. A move can be requested only in
phase `IDLE` (or, for combo steps and throw, in the move's chaining window). Cooldown starts when recovery ends.
`AD` = the player's `Attributes.ATTACK_DAMAGE` value (includes the held weapon), passed through
`EnchantmentHelper.modifyDamage` so Sharpness/Smite etc. apply. "Knockback" is the `strength` argument of
`LivingEntity.knockback(strength, x, z)` (vanilla plain hit ≈ 0.4, sprint hit ≈ 0.9).

| Move | Wind-up | Active | Recovery | Cooldown | Stamina | Damage | Knockback | Effect on mob |
|---|---|---|---|---|---|---|---|---|
| Dodge | 0 | 5 (i-frames) | 6 | 8 | 25 | – | – | – |
| Kick (snap kick) | 2 | 2 | 2 | 10 | 15 | 2.0 flat | 0.1 total | stumble 12, turned 140° away *(rework, §14)* |
| Roundhouse (unarmed kick) | 4 | 2 | 6 | 20 | 30 | 3.0 flat | 0.15 total | stumble 15, turned 155° away *(rework)* |
| Heavy (charge 10–30) | charge | 3 | 14 | 10 | 30 | AD × (1.0 … 1.75 by charge) | 0.5 total | stun 15 at full charge, armour −50 % for 100 ticks *(rework)* |
| Tackle (kick key while sprinting) | 0 | 2 | 14 | 40 | 35 | 1.0 flat | 0.5 forward + 0.25 up | knockdown 30 *(rework)* |
| Heavy – sword: sweep | charge | 3 | 14 | 10 | 35 | main ×1.0…1.75, others in 100° arc 50 % | +0.6 | – |
| Heavy – axe: guard breaker | charge | 3 | 16 | 10 | 35 | ×1.0…1.6 | +0.8 | shield disabled 100 t (players, PvP only) / guard break (blocking mobs, later) |
| Heavy – unarmed: hook | charge | 3 | 12 | 10 | 25 | AD × (1.0 … 2.0) | +1.2 | stagger 30 |
| Light combo step 1 / 2 | vanilla | – | – | – | 0 / 5 | vanilla × 1.0 / 1.10 | vanilla | – |
| Light finisher (step 3) | vanilla | – | – | – | 8 | vanilla × 1.25 | vanilla + 0.6 | stagger 10 |
| Unarmed jab / cross / hook | vanilla | – | – | – | 0 / 4 / 8 | ×1.0 / 1.15 / 1.35 | hook +0.8 | hook: stagger 20 |
| Parry | – | window 6 | – | lockout 10 | 0 (10 on whiff) | negates the hit | attacker 0.6 | attacker stagger 30, counter window 30 (+50 % on next hit) |
| Grab | 2 | hold 6 | 4 | 30 | 15 | – | – | target pinned in front of the player (stun while held) |
| Hip throw | 4 | 2 | 10 | 30 | 15 | 4.0 impact on landing | arc over the hip, lands 2 blocks behind | stun in the air, knockdown 30 on landing |
| Takedown (kick while holding) | 3 | 2 | 12 | 30 | 20 | 3.0 | slam down in place | knockdown 30 |

Reach (eye to target bounding box): kick 2.5, roundhouse 2.8, heavy 3.0 (vanilla reach), tackle 2.4, grab 2.0. Cone: target
centre within 60° of the look vector, and `LivingEntity.hasLineOfSight(target)`.

Hunger: each move calls `Player.causeFoodExhaustion` — dodge 0.3, kick 0.2, roundhouse 0.3, heavy 0.3, grab 0.1,
throw 0.3, takedown 0.3 (vanilla attack = 0.1, sprint jump = 0.2). Creative mode: no stamina, no exhaustion.

### Dodge details
- Direction: the client sends the pressed movement keys as a direction code (forward/back/left/right/diagonals);
  the server converts it relative to the player's current yaw (never trusts a world vector). Speed 0.9 blocks/tick
  horizontal + 0.1 up, applied with `setDeltaMovement` and `hurtMarked = true` (vanilla then sends
  `ClientboundSetEntityMotionPacket` to the owner via `ServerEntity`). Not while flying with elytra, riding, or
  swimming; on ground or within 1 tick of leaving it.
- **I-frames**: active ticks 1–5 after the request was accepted. During them damage whose source has an attacker
  entity (melee or projectile: `DamageSource.getEntity() != null`) is cancelled in
  `ServerLivingEntityEvents.ALLOW_DAMAGE`. Fall, fire, lava, drowning, explosions without attacker, `/kill`,
  void and magic damage are **never** dodged.

### Parry details
- The vanilla shield blocks only when `getUseDuration − useItemRemaining ≥ 5` (`LivingEntity.isBlocking`, checked
  in bytecode). We read `getTicksUsingItem()` (raw ticks since raising) in `ALLOW_DAMAGE`, which in
  `LivingEntity.hurt` runs **before** `isDamageSourceBlocked`/`blockUsingShield`.
- Perfect parry = shield in use (`getUseItem()` is a shield / `UseAnim.BLOCK`) and `getTicksUsingItem() ≤ 6`, the
  attacker is a `LivingEntity` within 4 blocks, the source is direct melee (`getDirectEntity() == getEntity()`), not
  an explosion (`DamageTypeTags.IS_EXPLOSION`), not a projectile, not `BYPASSES_SHIELD`, and it comes from the front
  half — the vanilla `isDamageSourceBlocked` rule (bytecode): horizontal `sourcePos → defender` vector, normalised,
  dotted with the defender's view vector at head yaw must be `< 0` (`DamageRules.frontal`).
  This deliberately covers ticks 0–4 where vanilla would **not** block yet — that is the "perfect timing" reward.
- Effect: damage cancelled entirely (no shield durability loss), attacker knocked back 0.6 and staggered 30 ticks,
  the player gets a 30-tick counter window: the next melee hit (light, heavy or kick) gets +50 % damage.
- Anti-spam: one parry per shield raise; lowering and re-raising within 10 ticks of the last raise gives no
  window ("lockout"); a whiffed window (raised but no hit) costs 10 stamina when lowered within 10 ticks.
- Projectiles: not parried in V1 (vanilla shield handles them).

### Light combo details
- Observed via `AttackEntityCallback` (fires at the HEAD of `ServerPlayer.attack`, before vanilla computes
  damage). A hit counts as a combo step only if `getAttackStrengthScale(0.5f) ≥ 0.9` at that moment — so spam
  clicking (low attack strength) resets the combo instead of ramping it.
- Window: the next step must land within 25 ticks of the previous one; otherwise the combo resets to step 1.
- The multiplier is applied as a transient `AttributeModifier` on `ATTACK_DAMAGE`
  (`ADD_MULTIPLIED_TOTAL`, id `jonacraft_combat:combo`) added in the callback and removed at the `RETURN` of
  `Player.attack` (common mixin), i.e. right after the hit resolved; the end-of-tick removal stays as a fallback.
  Vanilla's own damage pipeline (crits, enchantments, sweeping) stays intact.
- Unarmed (empty main hand): steps are named jab, cross, hook and use the unarmed multipliers.

### Heavy attack details
- Key down → client sends `CHARGE_START`; the server enters `CHARGING` (counts ticks itself; the client's charge
  value is ignored). Key up → `RELEASE`. Charge < 10 ticks → cancelled without cost. Charge is capped at 30.
- On release the server requires `getAttackStrengthScale(0.5f) ≥ 0.9`, then calls `resetAttackStrengthTicker()`
  after the hit, so heavy and light hits share vanilla's cooldown budget.
- Movement while charging: slowed (client shows the pose; server applies a transient −40 % `MOVEMENT_SPEED`
  modifier while charging).

### Stagger (older moves: parry, combo finisher, hook)
Verified mechanism without a mob mixin: a staggered mob gets `MobEffects.MOVEMENT_SLOWDOWN` (amplifier 3, no
particles) for the stagger duration, and the server keeps a "staggered until game time" map; in `ALLOW_DAMAGE`
the staggered mob's own **direct melee** blow is cancelled (`getDirectEntity() == getEntity()`, not an explosion,
not a projectile) — the swing happens but does nothing. An ignited creeper's explosion, arrows and other damage the
mob merely caused still land (`DamageRules.cancelStaggeredHit`). Knockdown =
long stagger plus (client, later) a tipped-over render pose.

### 3a. Reactions: stumble, stun, knockdown (rework)

`logic/Reaction` (pure) with priority knockdown > stun > stumble; durations from `moves.properties`
(`reaction.<id>.ticks`: stumble 12, stun 15, knockdown 30; `reaction.<id>.slow`: speed removed). A move names its
reaction with `<move>.react=` and its duration with `<move>.stagger`. All three: the mob cannot move or look,
stumble may still jump; its own melee blows are cancelled (same map as the stagger) and the wildlife pause is posted
through the bridge. Knockdown additionally lies the model down on the client.

Server implementation (`Reactions`), **no `setNoAi`** (that is saved to the entity's NBT; a crash would leave the mob
frozen for good):
- `mob.goalSelector.disableControlFlag(MOVE / LOOK / JUMP)` as the kind requires, `getNavigation().stop()`, a
  transient movement-speed modifier (never saved), and while the mob is grounded its horizontal velocity is zeroed
  from 3 ticks after the hit (the hit's own motion plays out first; held and airborne mobs are exempt).
- **Verified in the 1.21.1 bytecode: `Mob.tick` calls `updateControlFlags()` every 5th tick, after the goal
  selector ran, which re-enables the flags.** They are therefore disabled again at the end of every server tick for as
  long as the reaction runs.
- Everything is undone when the reaction ends (checked every tick against its end tick), the mob dies or unloads
  (`ServerEntityEvents.ENTITY_UNLOAD`), and on server stopping/stopped. A sweep on `ENTITY_LOAD` removes a leftover
  speed or armour modifier that no running reaction owns. The longest reaction is capped at 200 ticks.
- Players (PvP on) only get the plain stagger; bosses and `grab_immune` types ignore reactions (rule 6).
- Config: `reactions.stumble|stun|knockdown=false` makes a move use the plain stagger instead; `animation.reactions`
  (client) switches the lying-down render off.

**Brain-based mobs (acceptance fix) and what a reaction cannot stop.** Piglins, hoglins, goats, breezes, allays, frogs,
camels and the like run on a `Brain` and ignore the goal control flags. They are held by the other measures (navigation
stopped every tick, speed -90 %, melee cancelled, horizontal velocity zeroed). What was still firing, and what is done:
- **Projectiles and fangs**: every shot a mob fires (crossbow bolt, arrow, wind charge, potion, trident, fireball,
  evoker fangs) reaches the world through `ServerLevel.addFreshEntity`. A small mixin (`ProjectileSpawnMixin`,
  `require = 0`) asks `CombatServer.refuseSpawn`: if the owner is a mob that is staggered, stunned or knocked down right
  now, the spawn is refused and the entity never exists (no packet, no flicker). The shot is simply lost, the mob's
  brain thinks it fired.
- **Own velocity** (goat and breeze long jumps, anything that calls `setDeltaMovement`): from 3 ticks after the hit the
  horizontal velocity of a stunned or knocked-down mob is zeroed **in the air as well as on the ground**; the vertical
  part is left alone so it falls normally. Exempt: the mob that is held in a grab, the mob in a throw's arc, and for 12
  ticks the push a move itself gave it (so a heavy hit's knockback and the tackle's flight still play out).
- **Goat ram** is not velocity at all (verified in `RamTarget`): it sets a walk target with a speed multiplier and then
  damages whatever is next to it with a direct mob attack. The walk target is crawled at -90 % speed and the damage is a
  cancelled melee blow; the knockback call that follows the damage in `RamTarget` is not cancelled (not provoked, not tested).
- **Still gets through**: the vex summon of an evoker (the vexes are new mobs owned by it, not projectiles), the
  illusioner's blindness and invisibility spells, a creeper's explosion, a guardian's beam and anything that happens
  as a pure side effect (sounds, particles). The spell cast animation also still plays.
- **Not reproduced headless**: a breeze shooting at a player (it only targets players, none can connect to the test
  server), so its wind charge was tested through the same spawn hook with the breeze as owner; a piglin shooting at a
  wither skeleton was shown for real.

**Immunity after a knockdown (acceptance fix).** When a knockdown ends the same mob refuses a new stun or knockdown for
`reaction.knockdown.immunity` (40) ticks; a stumble is still allowed and the damage of the move still lands. It cannot
be grabbed inside the window either (grab would need the stun). A knockdown that is hit again while it still runs is
extended as before (that is not a new knockdown). The window ends with the mob (death, unload) and with the server.
The wildlife pause is renewed whenever a reaction is extended (re-hit: with the remaining time; grab hold: ahead of the
end, about every 8 ticks instead of every tick, with a 6-tick overhang after the hold).

**What the wildlife goals declare (read-only look at `wildlife/`).** `MonsterGoal` (zombie, skeleton, … subclasses
such as `ZombieGoal`) declares MOVE and LOOK but, by design, holds them only while it runs and is flagless while
idle (see its `setFlags`/`canUse`). The goal selector's stop pass therefore does stop a running one when MOVE/LOOK
are disabled, but a flagless idle goal is asked `canUse` again the next evaluation and can restart for a tick; the
debug command shows it as "running" during a reaction. It does not matter in practice because the mob stays put
anyway (navigation stopped every tick, speed modifier, velocity zeroed) and the wildlife module pauses its own
tactics through `postStagger`, which the combat module posts for every reaction. Every `MonsterGoal` (not only the
zombie's) and the deer, wild wolf and farm goals switch off for the length of that pause (`canUse` and
`canContinueToUse` are false; a running goal stops cleanly) and resume afterwards; only the zombie keeps its own
STAGGERED mode, which holds MOVE/LOOK so the vanilla melee goal stays out. `FarmAnimalGoal`, `DeerGoal` and
`WildWolfGoal` declare MOVE|LOOK normally. `SquidDriftGoal`, `PillagerGoal`, `DrownedRangeGoal`, `VillagerGoal` declare
no flags at all, so the flags do not stop them; they rely on the same navigation/velocity measures.

## 4. Stamina model

- Max 100, start full. Regeneration 0.6 per tick (12/s) after a 20-tick delay since the last spend.
- Sprinting: regeneration ×0.5. Shield raised: ×0.5. Charging heavy: no regeneration.
- Hunger: food level ≤ 6 (vanilla can no longer sprint) → regeneration ×0.5; food level 0 → max effectively 50.
- Never negative, never above max: a move is refused if stamina < cost (no partial spend). Values are floats on
  the server; the owner gets a `StaminaPayload` whenever the rounded value changes (at most every 2 ticks).
- Reset to full on death/respawn and on dimension change; not persisted (V1).

## 5. Unarmed style trees

Karate-style (strikes) — empty main hand:
- Light: jab → cross → hook (finisher) through the light combo window.
- Kick key: roundhouse kick (higher, slower, stronger than the shove).
- Heavy: charged hook/uppercut ("fist hook", ×2.0 at full charge).
- *(later, skill tree in ascension)*: front kick that interrupts wind-ups, spinning back kick, guard stance.

Judo-style (grapples) — empty main hand, only on mobs with bounding box width ≤ 1.0 and height ≤ 2.0, not in
tag `jonacraft_combat:grab_immune` (bosses, golems, ravager, warden, ghast, slimes > size 1, etc.), not riding,
not a player unless `unarmed.grab_players=true` **and** `pvp.enabled=true`, **not flying or swimming-only**
(`isNoGravity`, flying navigation or move control, `FlyingMob`, `FlyingAnimal`, bats, water animals, guardians: bees,
phantoms, vexes, allays, fish, squids; they have no ground to be thrown onto, but they can still be kicked), and not
inside the post-knockdown immunity of section 3a:
- Grab (I): pins the target 1.2 blocks in front of the player, stunned (no moving, looking or attacking) while held;
  the hold lasts 6 ticks, then the throw happens by itself.
- **Hip throw** (I again, or the end of the hold): during the 4 wind-up ticks the target is hoisted up beside the
  shoulder (velocity only: no teleport, no passenger), then launched in an arc over the hip. The pure `ThrowArc`
  derives the launch from vanilla's air rules (per tick: move, then horizontal ×0.91, vertical `(v − 0.08) × 0.98`):
  vertical speed 0.55 (apex about 2 blocks, 14–16 ticks in the air), horizontal speed from the air time so that the
  target lands 2 blocks **behind** the player (about 0.3–0.4 per tick, capped at 0.6). Before launching, 6 points of
  the arc are sampled with `level.noCollision(entity, box)`, the landing chunk is checked with `hasChunkAt` and the
  world border; if anything blocks (a low ceiling, a wall, an unloaded chunk) the target is slammed down in place
  instead (the takedown numbers). On landing (first `onGround()` after ≥ 4 ticks, timeout 60): impact damage 4.0, the
  velocity is reset (`hurt()` would push it again), knockdown 30 ticks, dust and thud.
- Takedown (kick key while holding): brings the target to the ground in place: 3.0 damage, knockdown 30.
- *(later)*: arm lock (hold a humanoid in place), break-fall (less fall damage after being thrown), throwing players,
  mobs throwing the player.

## 6. Fairness rules and config switches

`config/jonacraft_combat.properties` (written with defaults on first start; parse never throws):

```
enabled=true                  # master switch
moves.dodge=true              # per move: dodge, kick, roundhouse, heavy, combo, parry, grab, throw, takedown, tackle
moves.kick=true
...
reactions.stumble=true        # per reaction: stumble, stun, knockdown (false = plain stagger)
stamina.max=100
stamina.regen_per_tick=0.6
stamina.regen_delay=20        # ticks after the last spend before stamina regenerates
combo.window=25               # ticks allowed between two light combo hits
parry.window=6                # perfect parry: shield raised for at most this many ticks
parry.lockout=10
parry.counter_window=30
parry.counter_bonus=0.5
heavy.min_charge=10
heavy.max_charge=30
heavy.unarmed_mult_max=2.0
heavy.sweep_fraction=0.5
attack.min_strength=0.9       # vanilla attack strength needed for combo steps and heavy release
pvp.enabled=false             # moves never hit players unless true
unarmed.grab_players=false    # needs pvp.enabled too
unarmed.grab_max_width=1.0
unarmed.grab_max_height=2.0
targets.protect_friendly=true # tamed animals, villagers, traders, allays, trusting foxes, name-tagged mobs, leashed mobs, armour stands are never targets
hud.stamina_bar=true          # client
animation.third_person=true   # client
animation.first_person=true   # client
animation.reactions=true      # client: lay knocked-down mobs down, sway stumble/stun
move.<id>.<field>=<value>     # optional overrides of moves.properties (windup, active, recovery, cooldown, cost, ...)
```

Friendly targets (`targets.protect_friendly`, default on): kick, heavy (also its sweep), tackle, grab and every
reaction skip tamed animals (wolves, cats, parrots, tamed horses), villagers and wandering traders, allays, foxes that
trust a player, **name-tagged mobs** (any mob with a custom name, hostile ones included: a named zombie is somebody's
pet project), leashed mobs and armour stands. Other hostile mobs, wild animals and (PvP on) players are targets as before.

Fairness rules
1. Every move costs stamina and has recovery; recovery blocks every other move.
2. Vanilla attack cooldown gates both combo ramp and heavy release.
3. I-frames only against attacker-caused damage, only 5 ticks, 25 stamina → at most 4 dodges from full.
4. Parry window 6 ticks, one per raise, lockout on re-raise.
5. Staggered mobs only lose attacks; they are not frozen (they still move slowly and can be hit by others).
6. Bosses and large mobs: immune to grab/throw/takedown and to stagger (knockback still applies normally).
7. Server rejects instead of correcting: a refused request has no effect and the owner gets a reject reason for the
   HUD (`NO_STAMINA`, `BUSY`, `COOLDOWN`, `WRONG_WEAPON`, `NO_TARGET`, `DISABLED`).

## 7. Networking and validation

Fabric 1.21.1 payload API (`CustomPacketPayload` + `CustomPacketPayload.Type` + `StreamCodec`,
`PayloadTypeRegistry.playC2S()/playS2C()`, `ServerPlayNetworking.registerGlobalReceiver`,
`ClientPlayNetworking.registerGlobalReceiver`/`send` — all verified with javap).

| Payload | Dir | Fields |
|---|---|---|
| `jonacraft_combat:move_request` | C2S | action byte (DODGE, KICK, HEAVY_START, HEAVY_RELEASE, GRAB), arg byte (dodge direction), target hint varint (entity id or −1) |
| `jonacraft_combat:move_state` | S2C | entity id, move id byte, total ticks varint, variant byte — sent to the actor and every player tracking it (`PlayerLookup.tracking`) |
| `jonacraft_combat:stamina` | S2C | stamina float, max float, last reject byte — owner only |

Validation on the server thread (the payload handler is run on the server thread by Fabric 1.21.1): player alive,
not spectator, not sleeping; module and move enabled; state machine accepts (phase, cooldown, stamina); weapon
class matches; target hint used only if it is a living, non-removed entity in the same level, within reach, inside
the cone and in line of sight — otherwise the server picks the nearest valid entity in the cone itself. Rate limit:
at most 4 requests per tick per player (more are dropped). Client-sent damage, positions or charge values do not
exist in the protocol.

## 8. Animation approach (no animation library)

Verified hooks (Mojang names, 1.21.1):
- Third person: `HumanoidModel.setupAnim(LivingEntity,FFFFF)V`, inject at `TAIL`. `PlayerModel.setupAnim` calls
  `super.setupAnim` first and then `copyFrom`s sleeves/pants/jacket from arms/legs/body, so changes made at the
  tail of the humanoid method are inherited by the outer layers. Filter: entity is a player with an active synced
  move. Parts written: `body.xRot/yRot`, `rightArm/leftArm` x/y/zRot, `rightLeg/leftLeg` x/zRot, head unchanged
  (the player keeps looking where they look).
- First person: `ItemInHandRenderer.renderArmWithItem(...)`, inject right after its first `PoseStack.pushPose()`,
  so the transform is discarded by the method's own `popPose()`. Applies to the item and to the bare arm
  (`renderPlayerArm` is called inside the same push/pop). Transforms are small translations/rotations (pull-back for
  the heavy charge, quick forward punch, a short dip for kicks, a sideways sway for dodges).
- Poses are keyframes in a pure class (`logic/PoseLibrary`): each animation is a list of (time 0..1, pose) with
  smoothstep interpolation; every animation starts and ends at the neutral pose (all offsets 0) so blending back
  to vanilla is seamless. Progress = (client ticks since the `move_state` arrived + partial tick) / total ticks.
- Rework: `LivingEntityRenderer.setupRotations(LivingEntity, PoseStack, float, float, float, float)` @ `TAIL`
  (intermediary `class_922.method_4058`, verified with javap in the mapped jar, `require = 0`) does two things:
  the **player's root channels** `ROOT_YAW` / `ROOT_PITCH` of the pose library turn and tilt the whole model around
  the hips (the model parts alone cannot turn the legs, so these cannot live in the `HumanoidModel` mixin), and the
  **mob reaction rotation** lays a knocked-down mob on its back around its feet (85°, ease in 4 ticks, hold, ease out
  6 ticks; stumble and stun sway ±7° / ±4°). The hitbox does not change. In that frame the entity's front is -Z, a
  positive rotation about X tips the head backwards, a forward lean is negative. The signs are derived, not seen.
- First person: the existing mixin can only transform the main-hand arm (vanilla renders no bare arm for an empty
  off-hand), so the grab and the throw are clear main-hand motions (reach, pull across and down), not both arms.
- Not feasible without a library or new renderers in V1: real bone IK, ragdoll.

## 9. Sounds and effects
Rework: own synthesized sounds for the new moves (`jonacraft_combat:move.*`, files and measurements in
`combat/SOUND_SOURCES.md`, generator `combat/tools/synth_combat_sounds.py`): kick swing, kick hit, heavy hit,
tackle hit, throw whoosh, landing thud. Vanilla sound events stay for the rest: `PLAYER_ATTACK_STRONG` (slam),
`PLAYER_ATTACK_SWEEP` (sword sweep), `SHIELD_BLOCK` at high pitch (parry), `PLAYER_ATTACK_NODAMAGE` (dodge whoosh),
`PLAYER_ATTACK_WEAK` (grab). Particles (vanilla types, at most 16 per burst): `SWEEP_ATTACK` arc in front of the
kick, `CRIT` sparks at the heavy hit (8 + 8 × charge), `POOF` at tackle contact and slam, block dust of the ground
under a knockdown landing. No blood. The sounds were never listened to (see SOUND_SOURCES.md).

## 10. Mob tactics *(next step, implemented in wildlife/)*

Common: mobs read a tiny public "combat posture" of the player — dodging (i-frames), shield raised, charging heavy,
recovery — through a soft API (`CombatPosture.of(player)`, absent → vanilla behaviour). Low-health fleeing uses the
existing wildlife `MonsterGoal` priority with hysteresis.

| Mob | Melee/ranged pattern | vs. dodge | vs. shield / parry | Low health |
|---|---|---|---|---|
| Zombie | groups flank: the 2nd and 3rd zombie path to points 90° left/right of the player instead of the straight line; feint = start the arm-raise, wait 6–10 ticks, then strike (baits early parries) | after a whiffed hit during i-frames, pause 10 ticks (punishable) | if parried, stagger 30 (this module); a shield held > 40 ticks makes them circle to the side | < 25 % HP and alone: back off 6 blocks, regroup with others (no fleeing in groups) |
| Skeleton | keeps 8–12 blocks, strafes, re-positions after 2 shots | aims at the dodge end point only on hard difficulty (lead by velocity), otherwise at the current position | shield raised → holds the draw and waits up to 30 ticks for the shield to drop, then shoots; targets an unshielded side if strafing gives an angle | < 30 % HP: retreat to 16 blocks and seek cover/darkness |
| Spider | jump attack from 3–5 blocks, climbs walls to approach from above | after being dodged, retreats up a wall 2 s | shield → tries to jump over and attack from behind/side | < 25 % HP: flees up the nearest wall or into the dark |
| Creeper | approaches from behind cover, prefers the player's back | a dodge during swell lets the swell continue (the explosion is the tell) | kick/shove interrupts swell (resets fuse) — the fair answer; parry does nothing | never flees (but kicked creepers lose their fuse) |

Shield blocking for mobs (guard break by axe heavy) is reserved for later humanoid mobs (e.g. pillagers with shields).

## 11. Multiplayer / PvP stance

V1 is single-player-first: all moves work in multiplayer (state is per player, synced to trackers) but
`pvp.enabled=false` makes kick/heavy/grab ignore player targets, and stagger/dodge i-frames never affect another
player's damage. With `pvp.enabled=true`, the moves hit players with the same numbers (not tuned for PvP), parry
works against players, **any** heavy hit disables a raised shield (`disableShield`; the rework dropped the axe-only rule). Server rules (gamerule pvp,
`Player.canHarmPlayer`) always apply.

## 12. Risks and open questions

- **Latency**: dodge motion is applied server-side and sent back; on a laggy server the dodge starts one RTT late.
  Single-player has no visible delay. Option: client-side prediction of the impulse.
- **Other mods** hooking `ALLOW_DAMAGE` may cancel first; order is not guaranteed.
- **Damage upgrade path**: combo multiplier via a transient attribute modifier must be removed reliably even if the
  attack is cancelled — removed at the `RETURN` of `Player.attack`, and at end of tick as a fallback.
- **Animation conflicts** with other model mods (e.g. emote mods) — our mixin only writes while a move is active.
- Open: should stamina replace part of the sprint mechanic? (V1: no.) Should parry also deflect arrows? (V1: no.)
- Open: break-fall for players. (The knockdown render pose for mobs is done, see §8 and §14.)
- Open: owner decision on default keys (Left Alt may be used by OS window managers on Linux).

## 13. Implementation status (0.1.0-alpha.1)

### Built
- `logic/` (pure, no Minecraft imports): `CombatState` (stamina, phases, cooldown groups, combo, parry/lockout,
  counter window, dodge i-frames, grab→throw/takedown chaining with auto-throw at the end of the hold),
  `MoveCatalog` (data file `jonacraft_combat/moves.properties` + `move.<id>.<field>` overrides), `CombatConfig`,
  `CombatMath` (dodge vector, cone, reach), `PoseLibrary` (keyframes).
- Server (`CombatServer`): request handling with rate limit (4/tick), re-validated targets (reach to bounding box,
  60° cone, line of sight, PvP and grab rules), dodge impulse, kick/roundhouse, heavy (incl. sword sweep, axe shield
  disable in PvP only, unarmed hook ×2.0), light combo via `AttackEntityCallback` + transient `ATTACK_DAMAGE`
  modifier removed at end of tick, perfect parry and dodge i-frames in `ServerLivingEntityEvents.ALLOW_DAMAGE`,
  stagger (slowness + attacks of the staggered mob cancelled in `ALLOW_DAMAGE`), grab hold / throw with landing impact
  / takedown, reset on respawn and dimension change, stamina sync.
- Client: 4 key mappings (Left Alt dodge, U kick/tackle, R heavy hold, I grab/throw; first prototype: V and G, first rework: Z and Y), request sending, stamina bar under the
  crosshair (only when not full or after a refusal), move playback for every tracked player.
- Mixins (client only, `jonacraft_combat.client.mixins.json`, refmap generated and validated by the Mixin AP):
  - `HumanoidModel.setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V` @ `TAIL`
    (intermediary `class_572.method_17087`) — additive pose offsets; body twist re-places the shoulders with
    vanilla's `setupAttackAnimation` rule.
  - `ItemInHandRenderer.renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V`
    @ `INVOKE PoseStack.pushPose()V ordinal 0, shift AFTER` (intermediary `class_759.method_3228`).
  - Common (`jonacraft_combat.mixins.json`): `Player.attack(Lnet/minecraft/world/entity/Entity;)V` @ `RETURN`
    (intermediary `class_1657.method_7324`) — removes the combo damage modifier right after the hit.
- Debug command `/jonacraft_combat test <kick|roundhouse|heavy|tackle|tacklemiss|lockout|throw|throwceiling|throwpane|
  throwledge|takedown|reject|dodge|stagger|stumble|stun|knockdown|hold6|rehit> <target>` (permission 2): runs the real
  request handler with a Fabric `FakePlayer` actor placed 1.6 blocks west of the target; `stagger` and the three
  reaction names apply directly, `hold6` and `rehit` count the reaction messages, `throwpane`/`throwledge` build a
  glass-pane wall or a 4-block platform and restore the blocks afterwards.
- Languages: `en_us.json` and `de_de.json` (same key set, checked by the self-test).

### Deviations from the draft
- Dodge wind-up 0 (was 1): the impulse and i-frames start on the request tick — more responsive, same 5 i-frames.
- Parry lockout counts from the last *lowering* of the shield (not the last raise).
- Knockback tuned down after the headless test: kick 1.5→0.8, roundhouse 1.8→1.0, heavy extra 1.0→0.6, throw
  speed 1.1→0.8 (the `hurt()` call already adds vanilla's 0.4 knockback). With 1.5 a zombie flew ~8 blocks.
- Stagger and grab immunity share one tag, `jonacraft_combat:grab_immune` (bosses, golems, ravager, …).
- Not implemented yet: stamina regen reduction while charging is "no regen" (as designed) but there is no sprint
  cost; parry against projectiles; break-fall; client-side dodge prediction.

### Evidence
- `./gradlew --no-daemon :combat:check :combat:build`: BUILD SUCCESSFUL, `CombatSelfTest passed: 138056 checks`
  (state machine timelines of every phased move, stamina bounds, combo window/timeout/spam reset, parry window
  0..12 ticks, exact 5 dodge i-frames, switches, config round-trip, geometry, resources, client/common separation,
  pose sampler: continuity ≤ 0.1 rad per 1/20 tick, ≤ 1.0 rad per tick, neutral end, chained starts).
- Headless dedicated server (`:combat:runServer`, flat world, forceloaded, FakePlayer actor), tuned values:
  - kick (stick): zombie x 8.88 → 11.08 (+8 t) → 13.14 (+25 t), health 15.1 → 13.2, slowness + staggered present
    at +8, gone at +25 (stagger 20).
  - roundhouse (empty hand): zombie moved 5.5 blocks, health −3.0, staggered at +25 (stagger 30).
  - throw on a pig: x 14.70 → 22.11, health 6.0 → 2.0 (4.0 landing impact), staggered after landing.
  - takedown on a pig: health 7.0 → 4.0, staggered.
  - reject: second kick in the same tick → BUSY, dodge during kick → BUSY; stamina 5 → kick and dodge NO_STAMINA,
    stamina unchanged, phase IDLE.
  - dodge (LEFT, facing east): velocity (0, 0.1, −0.9); `allowDamage(mob attack)` false on ticks +0..+4, true from
    +5; fall damage never blocked. (Called directly: Fabric's `FakePlayer` is invulnerable, so `hurt()` would not
    reach the event.)
  - heavy: refused with COOLDOWN because the fake actor is never ticked (attack strength 0.1) — the gate works,
    the hit itself needs a real player.
  - No client classes were loaded on the dedicated server (client mixin config is `environment: client`).

### Review fixes and integration hooks (follow-up)
Independent review of the merged module; every finding verified against the code, all were real:
1. **Staggered-attacker cancel too broad** (any damage whose `getEntity()` was staggered, incl. a creeper's own
   explosion and arrows): now only direct melee, see *Stagger* above (`DamageRules.cancelStaggeredHit`).
2. **First-person arm cleared the pose**: `PlayerRenderer.renderHand` calls `setupAnim(player, 0,0,0,0,0)`; the old
   lookup saw elapsed < −1 and deleted the entry every frame. Playback moved to the pure `logic/PosePlayback`: a
   lookup with age ≤ 0 returns no pose and keeps the entry, negative elapsed never deletes; first person keeps using
   the entity clock (`tickCount + partialTick`) in `renderArmWithItem`.
3. **Heavy sword sweep through walls**: sweep victims now need reach to their bounding box, |Δy| ≤ 1 and line of
   sight, besides the 50° horizontal cone (`DamageRules.sweepHits`).
4. **Charge pose stuck for viewers**: the server broadcasts `NONE` when a charge ends without release (timeout,
   death/spectator/disabled — the tick cancels the charge, since `handle()` refuses a dead player's release) and in
   `reset()` (respawn, dimension change) when a pose was active. Client entries have a hard expiry on a client tick
   counter: a move after `total + 20` ticks, a charge after `CHARGE_TIMEOUT + 20 + 20` ticks.
5. **Parry without facing check**: frontal rule and exclusions as in *Parry details* (`DamageRules.parryable`).
6. **Actor map**: the damage hook uses `get` (no insertion while `tick()` iterates the map — the CME path) and
   skips unknown players; FakePlayers are never kept as actors unless registered by the debug command, removed
   players are pruned; other mods' FakePlayers do not drive combos.
7. **Combo modifier lived until next tick**: removed at `RETURN` of `Player.attack` (common mixin).
8. **German**: `assets/jonacraft_combat/lang/de_de.json`; self-test asserts identical key sets with `en_us`.
9. **Wildlife bridge** (`WildlifeBridge`): only when mod `jonacraft_wildlife` is loaded, resolved once at init by
   reflection + `MethodHandles.publicLookup()` (no compile dependency, no edits in `wildlife/`) to
   `WildlifeRuntime.postStagger(Entity, int)` and `postPlayerAction(Entity, PlayerAction.PARRY)`. Called on every
   stagger applied to a non-player and on every perfect parry. If the class, a method or `PARRY` is missing, or a
   call ever throws, one warning is logged and the bridge switches itself off (all fallback paths unit-tested
   against stand-in classes in `BridgeSelfTest`).

Evidence (`:candidate:runServer`, all modules, flat world, port 25590, FakePlayer actor):
- Startup log: `wildlife bridge on`.
- Zombie before the kick: wildlife `inspect` → `mode=ROAM`. Kick (stagger 20): health 20.0 → 18.1, staggered; about
  one second later `inspect` → `mode=STAGGERED target=player`, ~3 s later `mode=APPROACH` (pause over). Bridge
  call counter 2 after kick + a direct `test stagger` (`inspect` again `mode=STAGGERED`).
- Creeper `{Fuse:30s, ignited:1b}` next to a NoAI iron golem, staggered with `test stagger` (slowness, staggered
  true): it still exploded and the golem went 100.0 → 77.56 health — the explosion is no longer cancelled.
- `./gradlew --no-daemon :combat:check :combat:build`: BUILD SUCCESSFUL, `CombatSelfTest passed: 138144 checks`.

### Owner test checklist (needs a real client, priority order)
*(Written for the first prototype: the kick key is now U and the grab key I, see §2; the rework checklist is in §15 and the acceptance checklist in §16.)*
1. Keys appear under Controls → "JonaCraft Combat"; Left Alt is not grabbed by your desktop.
2. Kick (V) a zombie with a sword in hand: knockback distance feels fair (~4 blocks), zombie cannot hit you for 1 s.
3. Dodge (Left Alt + A/D/S): moves ~2–3 blocks, a zombie/skeleton hit during the dodge does nothing; 4 dodges from
   full stamina, the bar under the crosshair appears and refills after 1 s.
4. Parry: raise the shield just before a zombie hit (≤ 6 ticks) → shield sound with high pitch, zombie pushed and
   staggered; next hit within 1.5 s is stronger. Holding the shield early = normal vanilla block.
5. Heavy (hold R, release): charge pose visible in F5, strike animation, more damage at full charge; sword sweeps.
6. Light combo: three full-strength hits within 1.25 s; spam clicking must not ramp.
7. Unarmed: jab/cross/hook visible in F5; G on a pig grabs (arms forward), G again throws, V instead takes it down.
8. Animations: watch in F5 and on a second player (LAN) — limbs must not snap or stay bent; first-person arm
   motion must play through (not just one frame) and must not cover the crosshair; a second player who dies or
   changes dimension while charging must not keep the charge pose.
9. HUD: bar hidden when full, red flash on "no stamina".
10. Config: set `moves.dodge=false` etc. and confirm the move is refused.

## 14. Move comparison (rework)

All numbers are in `jonacraft_combat/moves.properties`; every move has its `moves.<id>` switch. Ticks are
wind-up / active / recovery (the active tick is when the hit lands).

| Move | Input | Timing | Damage | Knockback | Reaction on the mob | What the mob visibly does | What the player visibly does | Sound |
|---|---|---|---|---|---|---|---|---|
| Kick (weapon in hand) | U | 2 / 2 / 2, cooldown 10 (own group), shared 12-tick lockout with roundhouse and tackle | 2.0 | 0.1 (the 0.4 of `hurt()` is cancelled) | stumble 12 | is turned 140° away (body, head, yaw), sways, hardly moves (0.2 blocks) | snap kick: knee chamber, lean back at the hips, leg whips out and back; first person: short dip | swing + knock, sweep arc |
| Roundhouse (empty hand) | U | 4 / 2 / 6, cooldown 20 | 3.0 | 0.15 | stumble 15 | turned 155° away, sways | torso winds, leg swings out and around | same, lower pitch |
| Heavy | R hold, release | charge 10-30, 0 / 3 / 14, cooldown 10 | AD × 1.0-1.75 (unarmed ×2.0) | 0.5 total | stun 15 at full charge (unarmed hook 20 always); armour -50 % for 100 ticks, armour pieces take 2.4-6 extra durability damage | stands dazed and sways; armour value halves for 5 s | body wound up while charging, unwinds through the hit (hips turn, lean in) | heavy hit (boom, crack, clank), crit sparks scaled with the charge |
| Tackle | U while sprinting for 10 ticks | 0 / 2 / 14, cooldown 40, 12-tick lockout shared with the kicks; a tackle that hits nothing keeps only a third of its stamina cost and has no self-slow | 1.0 | 0.5 forward + 0.25 up | knockdown 30 | is thrown about 3 blocks, lies on its back for 1.5 s, dust when it lands | leans in at the hips with both arms forward, loses sprint, 50 % slower for the 14 recovery ticks | tackle hit, landing thud |
| Grab | I (empty hand) | 2 / 6 / 4, cooldown 30 | - | pulls the mob in front | stun while held | pinned in front of the player | arms forward, torso leaning in | vanilla weak hit |
| Hip throw | I again or hold timeout | 4 / 2 / 10 | 4.0 on landing | arc: up 0.55, lands 2 blocks behind the player | stun in the air, knockdown 30 on landing | hoisted beside the shoulder, flies over the hip, lands behind and lies there; blocked arc: slammed down in place | hips pivot towards the opponent, deep bend at the launch tick, pulling arms; first person: pull across and down | throw whoosh, landing thud |
| Takedown | U while holding | 3 / 2 / 12 | 3.0 | slammed down in place | knockdown 30 | goes down where it stands | bends forward over the opponent | slam, landing thud |

## 15. Evidence of the rework (headless, not a client)

`./gradlew --no-daemon :combat:check`: self-tests include the key table against the blocked list, reaction priority
and expiry bookkeeping, the throw arc for 25 facings × 9 opponent positions (landing always behind), the angle
curves and playback expiry, config switches, sound files and subtitles, pose continuity of the new animations.

Headless dedicated server (`:candidate:runServer`, flat world, forceloaded, zombie target, Fabric `FakePlayer` actor
1.6 blocks west, debug command `/jonacraft_combat test <kick|roundhouse|heavy|tackle|throw|throwceiling|takedown|
stumble|stun|knockdown> <target>`), zero `ERROR`/`Exception` lines:
- kick: target speed max 0.100 blocks/tick over 14 ticks (limit 0.2), yaw change 140.0°, moved 0.20 blocks,
  stumble with MOVE and LOOK disabled and back to normal 12 ticks later. Roundhouse: 0.150 blocks/tick, 155.0°.
- heavy (full charge, iron chestplate): armour value 8.0 → 4.0 right after the hit, still 4.0 at +98 ticks, 8.0 at
  +106; stun 15 with MOVE, LOOK, JUMP disabled; the unarmored vanilla hit pipeline is kept (the fake actor has no
  weapon attribute because it is never ticked, so the damage number itself is not meaningful there).
- tackle: request accepted (kick key while sprinting), target thrown 2.95 blocks (8.50 → 11.45) with 0.46 / 0.17
  velocity after one tick, knockdown 30, sprint off after the move; the mob (pathing towards the actor before the hit)
  stays put during the knockdown and walks again at +50.
- hip throw: ARC with launch (-0.299, 0.550, 0.000), 16 air ticks, apex 2.03, predicted landing = actual landing
  (2.00 blocks behind the player, dot product with the facing -2.00). Under a barrier ceiling two blocks above the
  floor: `SLAM (blocked at flight tick 2 of 15)`, target stays in place, knockdown applied.
- reactions: the debug output shows state, disabled flags, navigation, speed modifier and running goals during the
  reaction and all restored after it; `data get entity ... NoAI` finds no NoAI tag; payload counters
  (`composed` = messages built, `sent` = packets to tracking players, always 0 here because no client is connected).

**Not verified (needs a real client, ears and eyes):** every animation (player and mob), the lying-down render and its
direction, the mixin injection at runtime (compiled and mapped only), all sounds and particles, key defaults in the
Controls screen, whether the zombie reads the turn-away as intended in real fights, first-person motions, balance.

### Owner test checklist for the rework (priority order)
1. Controls kick U, grab I (first rework: Z and Y, see §2), heavy R, dodge Left Alt; no red conflicts; the old V/G entries are gone from the combat
   category (they stay in `options.txt` unread).
2. Kick a zombie with a stick: it spins away over its shoulder and stumbles, barely moves; you can follow up.
3. Sprint at a zombie and press U: tackle, the zombie flies a few blocks and lies on its back for 1.5 s, you slow down.
4. Hold R for 1.5 s on an armoured zombie: it is dazed, the armour bar drops for 5 s, armour pieces lose durability.
5. Empty hand, I next to a pig/zombie, I again: it is lifted, flies over your hip and lands behind you, lying down;
   under a low ceiling it is slammed down in front of you instead.
6. F5: look at the hip pivot and the tackle lean; check legs and arms do not snap; second player on LAN if possible.
7. Sounds: kick, heavy, tackle and thud fit next to vanilla loudness (or say which to rework).

### Follow-up fixes (branch `agent/combat-moves-fixes`)
- Reaction messages are sent only when a reaction starts or is replaced, and carry the *remaining* ticks; a reaction
  that is only extended (a knocked-down mob hit again) sends one message with the new remaining time and the client
  lengthens the running curve instead of restarting its ease-in. The grab hold refreshes its stun quietly (no packet,
  no wildlife call per tick). A player who starts tracking a mob mid-reaction gets the state with the remaining time.
- Heavy sword sweeps use the quiet hurt (no extra 0.4 knockback). A blocked hip throw slams with the takedown's damage
  (3.0), not the throw's (4.0). The throw arc is also checked along its whole path in steps of at most half the
  entity's width, and needs ground within 3 blocks below the landing spot, otherwise it is a slam.
- Static lists (thrown, finishers, staggered, actors, held) are emptied when the server stops; held bookkeeping is
  released on grab end, reset, forget and unload.
- Sound at mobs (owner report: a skeleton "growled"): the module plays only four sounds at a target mob's position
  (kick hit, heavy hit, tackle hit, landing thud) plus vanilla hurt sounds from `hurt()`; nothing else is voiced and
  wildlife plays no monster sound (it only plays `GENERIC_EAT` for wolves). The likeliest culprits were the first
  versions of the landing thud and the heavy boom, 0.4-0.5 s tones gliding down to 40 Hz with limiter harmonics, which
  can read as a groan. They are now 0.25-0.34 s knocks with a 30 % glide (see `combat/SOUND_SOURCES.md`). Not verified
  by ear.


Headless evidence of the follow-up (flat world, FakePlayer actor, zombie unless noted; no client, so `sent` stays 0):
- Held for 6 ticks: 1 message composed (`STUN 4 ticks`) and 1 wildlife stagger call (before: one of each per tick);
  a second knockdown on a lying mob (`rehit`): outcome EXTENDED, one message with the remaining time (30 ticks left at
  +10), a stumble during the knockdown sends nothing.
- Tamed wolf (`protectedTarget=true`): kick accepted but moved 0.000 blocks, no reaction; villager: grab -> NO_TARGET;
  zombie: kicked as before.
- Throw arc: glass-pane wall with only one sample point -> `SLAM (swept path blocked between flight ticks 2 and 3 of
  16)`; 4-block platform edge -> `SLAM (no ground within 3 blocks below the landing spot)`.
- Tackle that hits nothing: stamina 100 -> 88.33 (a third of 35 stays spent), sprint off, no self-slow; a hit tackle
  keeps the self-slow.
- Lockout: after a snap kick, +6 roundhouse -> COOLDOWN, tackle -> COOLDOWN, dodge -> OK; +17 roundhouse -> COOLDOWN;
  +18 tackle -> OK.
- Not shown: the packet on start-tracking (needs a connected player), the client side of the extended curve (pure
  test only), static lists after a real world switch.


## 16. Acceptance fixes (branch `agent/combat-acceptance-fixes`)

The acceptance review of the rework said "accept after fixes". Each finding was checked against the code first.

| # | Finding | Verdict | Change |
|---|---|---|---|
| 2 | `Reactions.apply` EXTENDED/quiet: wildlife pause not renewed | **right for the grab hold, half wrong for the re-hit.** The re-hit branch already called `cancelAttacks` (which posts the pause), but with the *requested* ticks, so a short re-hit could shorten the pause. The hold branch posted one 4-tick pause and never renewed it, so a long grab ran out. | Both branches post the *remaining* time; the hold renews ahead of its end (`wildlifePauseLeft` in the debug output). |
| 3 | `ClientReactions` used `ageInTicks`, chickens/wolves never lie down | **right** (`ChickenRenderer`, `WolfRenderer`, `ParrotRenderer` override `getBob`, checked with javap) | Uses `entity.tickCount + partialTick`, the clock the playback starts with. |
| 4 | Keys read differently on QWERTZ | **right in effect, wrong in cause**: the key is not mislabelled, it is a different letter than the document says (the kick at GLFW Z is the key printed Y). | Kick U, grab I, ids `kick3` / `grab3`, Z and Y blocked, see §2. |
| brain | Piglin crossbow, breeze, goat ram, evoker spells still fire | **right for shots and fangs and long jumps, wrong for the goat ram** (a walk target, not velocity) | See §3a: spawn refusal and airborne velocity zeroing; limits listed. |
| later | immunity, fluids, flyers, fall damage, protection, upside-down | all right | Done, below. |

Changes beyond the table:
- **Post-knockdown immunity**, 40 ticks, in `moves.properties` (`reaction.knockdown.immunity`), §3a.
- **Throw landing**: the landing box and the first ground below it (every column of the mob's footprint, down to
  3 blocks) are scanned. Lava, fire, a campfire, magma, cactus, powder snow, sweet berry bush, wither rose or no ground at
  all (the void, a high ledge) turn the throw into a slam in place (`SLAM (landing on lava)`). Water counts as ground, also
  deep water; a thrown mob that enters water lands there (impact and knockdown as on land).
- **Flying and swimming-only mobs cannot be grabbed**; kicks, heavy and tackle still work on them.
- **Fall damage of a thrown mob is cancelled** from the launch until 3 ticks after the landing (`ALLOW_DAMAGE`, fall
  damage tag); the impact damage of the throw is the damage. Other fall damage is untouched.
- **Protection** now also covers allays, foxes that trust a player, and any name-tagged mob (same switch).
- **Upside-down names** ("Dinnerbone"): the knockdown tilt is skipped for entities the renderer draws upside down (the
  sway stays); not seen on a client.

### Evidence (headless dedicated server, `:candidate:runServer`, flat world, FakePlayer actor, zero `ERROR`/`Exception` lines)
- Grab hold of 25 ticks on a zombie: wildlife calls 2 at +3, 2 at +10, 3 at +20, 4 at +26 (before: one per hold, never
  renewed); `wildlifePauseLeft` stays 2-10 ticks ahead of the hold. Re-hit of a knockdown at +10: `wildlifePauseLeft`
  is 30 right after the re-hit (it would have been 20), i.e. the pause end moved to +40.
- Immunity: knockdown 10 ticks, at +12 (over): new knockdown IGNORED, new stun IGNORED (`refused so far=2`), a stumble
  STARTED, `immuneLeft=38`; at +30 `immuneLeft=20`, `grabbable by actor=false`; at +52 a new knockdown STARTED,
  `grabbable now=true`.
- Piglin with a crossbow shooting at a wither skeleton: control run fires (first arrow at +35, two by +120). Knocked down
  for 120 ticks: no new arrow, `spawns refused=2 (arrow of piglin)`; the arrow already in flight when the knockdown began is
  the one projectile counted. Spawn hook with the breeze and the evoker as owners (wind charge, arrow, evoker fangs):
  added in the control, REFUSED during the knockdown, added again 24 ticks later.
- Stunned zombie that sets its own velocity (0.45, 0.5, 0) in the air at +6: moved 0.45 blocks (the first tick), then 0.00
  more; it falls straight. The tackle still throws as before (exempt).
- Throw toward lava (floor behind the actor replaced): `SLAM (landing on lava)`, pig stays in place, 3.0 damage.
  Throw toward water: `ARC`, lands 2.00 blocks behind in the water, 4.0 damage, knockdown. Throw off a 3-block ledge: ARC, lands
  3 blocks lower, health 10.0 -> 6.0 (only the 4.0 impact), `fallDamageCancelled=1`.
- Bee and phantom (no AI): grab -> `NO_TARGET`; kick on the bee -> stumble. Allay: `protectedTarget=true`, kick accepted
  but no reaction; zombie named "Bob": protected, reaction NONE; zombie without a name: stumble; fox with a trusted
  UUID: protected, grab -> `NO_TARGET`.
- `./gradlew --no-daemon check build`: green, `CombatSelfTest passed` (immunity bookkeeping, keys, ids, catalogue).

**Not shown**: any client behaviour (chicken and wolf lying down, the tilt skip for upside-down names, key labels,
Controls conflicts), a breeze shooting at a player, a goat ram or long jump (no goat provoked), an illusioner or vex
summon, the allay and fox cases in a real fight, Android.

### Owner checklist (client needed)
1. Controls: kick U, grab I, heavy R, dodge Left Alt; the labels on a German keyboard read U and I; no red conflicts;
   try a mouse side button on kick or grab if the mouse has them.
2. Chicken and wolf (a wild one): kick or tackle them; they must lie down and sway, not stand stiff.
3. Spider, skeleton and piglin (with a crossbow, nether): tackle or heavy-hit each; they lie on their back / sway, the
   skeleton and the piglin do not shoot while down, the spider does not climb off.
4. Knock a zombie down, wait for it to stand, hit it again at once: it only stumbles (about 2 seconds of immunity), and
   cannot be grabbed in that time.
5. Throw something with its back to a lake and to a lava pool (creative, a safe test world): water is a landing, lava
   turns the throw into a slam in front of you; a throw off a 3-block ledge costs only the impact.
6. Try to grab a bee and a bat: refused. Kick one: works.
7. An allay, a fox that trusts you, and a mob with a name tag: no move touches them.
8. A mob named "Dinnerbone": a knockdown must not sink it into the floor.
9. Android: there is no Alt key, so the dodge needs a touch button or a keyboard; the kick and grab need two touch buttons
   mapped to U and I (or any other keys) until a touch layout exists.
