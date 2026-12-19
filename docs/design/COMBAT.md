# JonaCraft Combat — player combat moves (design)

Module `combat/`, mod id `jonacraft_combat`, jar `jonacraft-combat-0.1.0-alpha.1`, MIT, common side (server and
client, strict split: everything under `client/` is client-only). Depends on Fabric API, Minecraft 1.21.1,
Java ≥ 21. No compile dependency on other JonaCraft modules (wildlife integration is optional and later).

Status: **prototype implemented** (0.1.0-alpha.1): server core, client input/HUD, first animations. Sections marked
*(next step)* are designed only. See §13 for what was built, deviations and the owner test checklist.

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

| Action | Default | Input rule |
|---|---|---|
| Dodge / side step | **Left Alt** | press while holding a movement key -> dodge that way relative to the view; no movement key -> back-step |
| Kick / tackle | **Z** | press; with a weapon in hand a quick snap kick, unarmed a roundhouse, **while sprinting (run-up of 10 ticks) a tackle**; while holding a grabbed mob -> takedown |
| Heavy attack | **R** (hold) | hold to charge, release to strike; weapon in main hand selects the variant |
| Grab / hip throw (unarmed) | **Y** | first press grabs, second press (or the hold timeout after 6 ticks) throws the mob over the hip behind you |
| Light combo | vanilla attack (left click) | consecutive full-strength hits within the combo window |
| Parry | vanilla use with shield (right click) | raise the shield shortly before a melee hit lands |

Key conflict table (the self-test fails if a default is on the blocked list). Rows after the first block are from
memory and not verified against the mods' current versions; they only concern players who install those mods.

| Key | Used by | Combat default? |
|---|---|---|
| G, M, N, H, V, Caps Lock | Simple Voice Chat (default Controls entries) | no (the old grab G and kick V were moved away) |
| B | reserved next to the voice chat keys | no |
| X, C | vanilla: load / save hotbar activator | no (X was proposed for grab and rejected for this reason) |
| W A S D Space Shift Ctrl E Q F T / Tab L P 1-9 F1 F2 F3 F5 F11 | vanilla | no |
| Z | not used by vanilla; zoom mods (e.g. WI Zoom) and minimap zoom (Xaero) may use it | **kick / tackle** |
| Y | not used by vanilla; Xaero's minimap settings may use it | **grab / hip throw** |
| R | not used by vanilla in-game; JEI/REI use it only inside inventory screens, Iris may use it to reload shaders | **heavy (unchanged)** |
| Left Alt | not used by vanilla; free-look camera mods and some Linux window managers use it | **dodge (unchanged)** |
| J, K, U, I, O | JourneyMap, Iris, JEI/Xaero | not used by us |

Migration: `options.txt` stores the key of every binding once the game has run, so changed defaults would be
ignored by existing players. The kick and grab bindings therefore got new ids (`key.jonacraft_combat.kick2`,
`key.jonacraft_combat.grab2`); the old entries stay in `options.txt` unread. Nothing writes to `options.txt`. Dodge
and heavy keep their ids and therefore any rebinding the owner already made.

Decision: heavy attack uses a dedicated hold key instead of "hold left click", because re-interpreting the vanilla
attack key needs invasive client mixins on `Minecraft.startAttack`/`continueAttack` and would break mining feel.
"Hold attack to charge" stays an *(option for later)*.

## 3. Move catalogue (default values; data file `jonacraft_combat/moves.properties`)

Ticks are game ticks (20 per second). Phases: **wind-up → active → recovery**. A move can be requested only in
phase `IDLE` (or, for combo steps and throw, in the move's chaining window). Cooldown starts when recovery ends.
`AD` = the player's `Attributes.ATTACK_DAMAGE` value (includes the held weapon), passed through
`EnchantmentHelper.modifyDamage` so Sharpness/Smite etc. apply. "Knockback" is the `strength` argument of
`LivingEntity.knockback(strength, x, z)` (vanilla plain hit ≈ 0.4, sprint hit ≈ 0.9).

| Move | Wind-up | Active | Recovery | Cooldown | Stamina | Damage | Knockback | Effect on mob |
|---|---|---|---|---|---|---|---|---|
| Dodge | 0 | 5 (i-frames) | 6 | 8 | 25 | – | – | – |
| Kick (shove) | 4 | 3 | 8 | 16 | 20 | 2.0 flat | 0.8 (+0.4 vanilla) | stagger 20 |
| Roundhouse (unarmed kick) | 6 | 3 | 10 | 20 | 30 | 3.0 flat | 1.0 (+0.4 vanilla) | stagger 30 |
| Heavy (charge 10–30) | charge | 3 | 14 | 10 | 30 | AD × (1.0 … 1.75 by charge) | 0.6 (+0.4 vanilla) | stagger 20 at full charge |
| Heavy – sword: sweep | charge | 3 | 14 | 10 | 35 | main ×1.0…1.75, others in 100° arc 50 % | +0.6 | – |
| Heavy – axe: guard breaker | charge | 3 | 16 | 10 | 35 | ×1.0…1.6 | +0.8 | shield disabled 100 t (players, PvP only) / guard break (blocking mobs, later) |
| Heavy – unarmed: hook | charge | 3 | 12 | 10 | 25 | AD × (1.0 … 2.0) | +1.2 | stagger 30 |
| Light combo step 1 / 2 | vanilla | – | – | – | 0 / 5 | vanilla × 1.0 / 1.10 | vanilla | – |
| Light finisher (step 3) | vanilla | – | – | – | 8 | vanilla × 1.25 | vanilla + 0.6 | stagger 10 |
| Unarmed jab / cross / hook | vanilla | – | – | – | 0 / 4 / 8 | ×1.0 / 1.15 / 1.35 | hook +0.8 | hook: stagger 20 |
| Parry | – | window 6 | – | lockout 10 | 0 (10 on whiff) | negates the hit | attacker 0.6 | attacker stagger 30, counter window 30 (+50 % on next hit) |
| Grab | 3 | hold ≤ 30 | 6 | 30 | 15 | – | – | target pinned in front of the player, slowed |
| Throw | 3 | 2 | 10 | 30 | 15 | 4.0 impact on landing | velocity 0.8 horizontal + 0.45 up | knockdown: stagger 40 |
| Takedown (kick while holding) | 3 | 2 | 12 | 30 | 20 | 3.0 | – | knockdown: stagger 60 |

Reach (eye to target bounding box): kick 2.5, roundhouse 2.8, heavy 3.0 (vanilla reach), grab 2.0. Cone: target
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

### Stagger
Verified mechanism without a mob mixin: a staggered mob gets `MobEffects.MOVEMENT_SLOWDOWN` (amplifier 3, no
particles) for the stagger duration, and the server keeps a "staggered until game time" map; in `ALLOW_DAMAGE`
the staggered mob's own **direct melee** blow is cancelled (`getDirectEntity() == getEntity()`, not an explosion,
not a projectile) — the swing happens but does nothing. An ignited creeper's explosion, arrows and other damage the
mob merely caused still land (`DamageRules.cancelStaggeredHit`). Knockdown =
long stagger plus (client, later) a tipped-over render pose.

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
not a player unless `unarmed.grab_players=true` **and** `pvp.enabled=true`:
- Grab (G): pins the target 1.2 blocks in front of the player at hand height ±0, the target is slowed and cannot
  attack (stagger) while held; max 30 ticks, then auto-throw.
- Throw (G again): launches in the look direction; on landing (first `onGround()` after ≥ 3 airborne ticks,
  timeout 60 ticks) the target takes 4.0 impact damage (`playerAttack` source) and is knocked down (stagger 40).
- Takedown (V while holding): brings the target to the ground in place: 3.0 damage, stagger 60.
- *(later)*: hip throw over the shoulder (behind the player), arm lock (hold a humanoid in place), break-fall
  (player takes less fall damage after being thrown/knocked back).

## 6. Fairness rules and config switches

`config/jonacraft_combat.properties` (written with defaults on first start; parse never throws):

```
enabled=true                  # master switch
moves.dodge=true              # per move: dodge, kick, roundhouse, heavy, combo, parry, grab, throw, takedown
moves.kick=true
...
stamina.max=100
stamina.regen_per_tick=0.6
stamina.regen_delay=20
pvp.enabled=false             # moves never hit players unless true
unarmed.grab_players=false    # needs pvp.enabled too
hud.stamina_bar=true          # client
animation.third_person=true   # client
animation.first_person=true   # client
move.<id>.<field>=<value>     # optional overrides of moves.properties (windup, active, recovery, cooldown, cost, ...)
```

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
- Not feasible without a library or new renderers in V1: real bone IK, body falling over (needs a renderer
  rotation on `LivingEntityRenderer.setupRotations`) — the "knockdown" pose for thrown mobs is *(next step)*.

## 9. Sounds and effects
Vanilla sound events only: `PLAYER_ATTACK_STRONG` (heavy), `PLAYER_ATTACK_KNOCKBACK` (kick), `PLAYER_ATTACK_SWEEP`
(sword sweep), `SHIELD_BLOCK` + `ANVIL_LAND` at low volume and high pitch (parry), `PLAYER_ATTACK_NODAMAGE`
(dodge whoosh). Particles: `CRIT` (parry/heavy), `SWEEP_ATTACK`, `POOF` (throw landing). No blood.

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
works against players, axe heavy disables shields (vanilla `Player.disableShield`). Server rules (gamerule pvp,
`Player.canHarmPlayer`) always apply.

## 12. Risks and open questions

- **Latency**: dodge motion is applied server-side and sent back; on a laggy server the dodge starts one RTT late.
  Single-player has no visible delay. Option: client-side prediction of the impulse.
- **Other mods** hooking `ALLOW_DAMAGE` may cancel first; order is not guaranteed.
- **Damage upgrade path**: combo multiplier via a transient attribute modifier must be removed reliably even if the
  attack is cancelled — removed at the `RETURN` of `Player.attack`, and at end of tick as a fallback.
- **Animation conflicts** with other model mods (e.g. emote mods) — our mixin only writes while a move is active.
- Open: should stamina replace part of the sprint mechanic? (V1: no.) Should parry also deflect arrows? (V1: no.)
- Open: knockdown render pose for mobs (needs a renderer hook) and break-fall for players.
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
- Client: 4 key mappings (Left Alt dodge, V kick, R heavy hold, G grab/throw), request sending, stamina bar under the
  crosshair (only when not full or after a refusal), move playback for every tracked player.
- Mixins (client only, `jonacraft_combat.client.mixins.json`, refmap generated and validated by the Mixin AP):
  - `HumanoidModel.setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V` @ `TAIL`
    (intermediary `class_572.method_17087`) — additive pose offsets; body twist re-places the shoulders with
    vanilla's `setupAttackAnimation` rule.
  - `ItemInHandRenderer.renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V`
    @ `INVOKE PoseStack.pushPose()V ordinal 0, shift AFTER` (intermediary `class_759.method_3228`).
  - Common (`jonacraft_combat.mixins.json`): `Player.attack(Lnet/minecraft/world/entity/Entity;)V` @ `RETURN`
    (intermediary `class_1657.method_7324`) — removes the combo damage modifier right after the hit.
- Debug command `/jonacraft_combat test <kick|roundhouse|throw|takedown|reject|dodge|heavy|stagger> <target>`
  (permission 2): runs the real request handler with a Fabric `FakePlayer` actor placed 1.6 blocks west of the
  target; `stagger` applies a 60-tick stagger directly.
- Languages: `en_us.json` and `de_de.json` (same key set, checked by the self-test).

### Deviations from the draft
- Dodge wind-up 0 (was 1): the impulse and i-frames start on the request tick — more responsive, same 5 i-frames.
- Parry lockout counts from the last *lowering* of the shield (not the last raise).
- Knockback tuned down after the headless test: kick 1.5→0.8, roundhouse 1.8→1.0, heavy extra 1.0→0.6, throw
  speed 1.1→0.8 (the `hurt()` call already adds vanilla's 0.4 knockback). With 1.5 a zombie flew ~8 blocks.
- Stagger and grab immunity share one tag, `jonacraft_combat:grab_immune` (bosses, golems, ravager, …).
- Not implemented yet: stamina regen reduction while charging is "no regen" (as designed) but there is no sprint
  cost; parry against projectiles; mob knockdown render pose; break-fall; client-side dodge prediction.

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
