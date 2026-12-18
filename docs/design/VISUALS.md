# JonaCraft Visuals

Status: development prototype `0.1.0-alpha.1`. The owner ran it in a dev client and reported no
visible change; the analysis is in "First client report" below. Since then every hook logs one INFO
line the first time it really changes a frame, so the next client log proves whether it ran.

Module `visuals/`, mod id `jonacraft_visuals`, jar `jonacraft-visuals`, MIT. Client-only
(Fabric, Minecraft 1.21.1, Java 21, official Mojang mappings). It adds no content, no packets and
no assets.

## What it changes

1. **First-person held items.** Items listed in `held_items.ids` (default: shield and totem of
   undying) are drawn smaller and lower in first person, in either hand, so they cover less of the
   view. While the hand is actively blocking (item in use with the `BLOCK` use animation) only half
   of the reduction applies, so the raised shield stays recognisable.
2. **On-fire overlay.** The two flame quads of the burning overlay are shifted down so their top
   edge reaches about a third of the screen height instead of about 79 %, and they are drawn more
   transparent. With Fire Resistance both height and opacity are halved again, or the overlay is
   hidden completely if configured.

Unchanged: third-person and other players' items, GUI/inventory, item frames, dropped items, the
totem activation ("pop") animation, the underwater overlay and the in-block suffocation overlay.

## Vanilla methods targeted

Both are plain Mixin `@Inject`s (no MixinExtras, no redirects, no overwrites), declared in
`jonacraft_visuals.mixins.json` under `client` only.

| Class | Method and descriptor | Injection |
| --- | --- | --- |
| `net.minecraft.client.renderer.ItemInHandRenderer` | `private void renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V` | `@At(INVOKE)` before each call of `ItemInHandRenderer.renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V` (two call sites: crossbow branch, generic branch) |
| `net.minecraft.client.renderer.ScreenEffectRenderer` | `private static void renderFire(Lnet/minecraft/client/Minecraft;Lcom/mojang/blaze3d/vertex/PoseStack;)V` | `@At(HEAD)` (cancellable) and `@At(RETURN)` |

Why these points:

- `renderArmWithItem` is called only from `ItemInHandRenderer.renderHandsWithItems` (two call
  sites, one per hand), which is the first-person pass. Third person uses `ItemInHandLayer`, GUI,
  item frames and dropped items use `ItemRenderer` directly, so none of them pass through it.
- The hook runs after vanilla has placed the hand (equip/swing transforms) and directly before the
  item is drawn. Scaling at this point shrinks the item around its own anchor. Scaling at the start
  of the method would scale around the camera and change nothing visible. `renderArmWithItem`
  wraps its body in `pushPose`/`popPose`, so the change is discarded by vanilla itself.
- The totem activation animation is drawn by `GameRenderer.renderItemActivationAnimation`, a
  different path that is not touched.
- `renderScreenEffect` calls `renderTex` (suffocation), `renderWater` and `renderFire` separately;
  only `renderFire` is targeted. Inside it the quads are built with the passed `PoseStack` and
  drawn immediately (`BufferUploader.drawWithShader`) with `GameRenderer.getPositionTexColorShader`.
  That shader multiplies by `ColorModulator`, i.e. `RenderSystem.setShaderColor`, so HEAD pushes
  the pose, translates down and sets the alpha; RETURN resets the colour to 1,1,1,1 and pops.

### How the targets were verified

- `javap -p -s -c` on the Loom-mapped jar
  `~/.gradle/caches/fabric-loom/minecraftMaven/net/minecraft/minecraft-merged/1.21.1-loom.mappings.1_21_1.layered+hash.2198-v2/…jar`
  for `ItemInHandRenderer`, `ScreenEffectRenderer` and `GameRenderer`: method names, descriptors,
  the two `renderItem` call sites, the callers, the per-frame `new PoseStack` in
  `GameRenderer.renderItemInHand`, and `getFov(camera, partialTick, false)` for the hand projection.
- `position_tex_color.fsh` from the 1.21.1 client jar for the `ColorModulator` multiplication.
- Loom's Mixin annotation processor resolved every target at compile time; the generated
  `jonacraft_visuals.refmap.json` in the jar maps them to `class_759.method_3228`
  (`renderArmWithItem`), `class_759.method_3233` (`renderItem`) and `class_4603.method_23070`
  (`renderFire`). `defaultRequire` is 1, so a missing target fails loudly instead of silently
  doing nothing.
- The self-test checks that the mixin class files name exactly these targets.

## First client report: "shield, totem and fire look unchanged"

Evidence collected without starting Minecraft (bytecode of the Loom-mapped 1.21.1 jar, the owner's
`candidate/run/logs`, read only):

1. **The long play session did not contain the module.** `2026-12-18-5.log.gz` (21:53–22:36,
   the long session) and `2026-12-18-4.log.gz` list 63 mods without `jonacraft_visuals` and have no
   Visuals config line. Only the two short sessions after it (`-6`, 22:37–22:49, and `latest.log`,
   from 22:50) load the module. Anything observed in session 5 was plain vanilla.
2. **When loaded, both mixins were applied.** `debug.log` / `debug-1.log.gz`: "Mixing
   ItemInHandRendererMixin … into ItemInHandRenderer", the handler applied at both `renderItem`
   call sites, and at 22:51:14 "Mixing ScreenEffectRendererMixin" with both handlers; no
   `tweak disabled` warning (the hooks' failure path) in any log.
3. **The injection points are correct (bytecode).** In `renderArmWithItem` the PoseStack is local 8;
   `pushPose` at offset 46, `popPose` at 1482. All shield/totem cases end in the generic branch: the
   use-animation `tableswitch` (BLOCK case = `applyItemArmTransform` only) jumps to 1443, the idle
   case runs `applyItemArmTransform` (1430) and `applyItemArmAttackTransform` (1440), then
   `renderItem(…, aload 8, …)` at 1477. The hook sits directly before that INVOKE, so it mutates
   `poseStack.last()` of the very stack that is passed on. `renderItem` → `ItemRenderer.render`
   applies the display transform on that pose; the shield's `BlockEntityWithoutLevelRenderer` path
   only does `pushPose` + `scale(1,-1,-1)` on it — nothing resets the pose.
4. **The id check is right.** It reads the `ItemStack` method parameter (not the cached
   `mainHandItem`/`offHandItem` fields) and compares `BuiltInRegistries.ITEM.getKey(item).toString()`
   (`minecraft:shield`) with the parsed ids.
5. **The fire hook reaches the vertices.** `renderFire` builds its quads with
   `poseStack.last().pose()` (offset 205) on the PoseStack it is given — in
   `GameRenderer.renderItemInHand` an identity stack after `popPose` (offset 258) with the
   model-view stack popped, i.e. view space — sets `enableBlend` itself and draws with
   `BufferUploader.drawWithShader`; `ShaderInstance.setDefaultUniforms` copies
   `RenderSystem.getShaderColor()` into `ColorModulator`, and `position_tex_color.fsh` multiplies
   by it after the `alpha < 0.1` discard. The translate and the alpha both apply.
6. **The old values were not too subtle.** Projected (see "On-screen effect"), the format-1
   defaults 0.7 / -0.12 left the idle shield at ~31 % of its vanilla screen area (top edge 16 %
   instead of 36 % of the screen height) and moved the fire's top edge from 79 % to 33 %.

Conclusion: no defect was found in the code path. The most likely cause is (1): the observation was
made in a session where the module was not loaded. What was missing in the module was proof at
runtime — now added (see "Log lines"). Not covered by design and easy to confuse: the totem "pop"
animation (`GameRenderer.renderItemActivationAnimation`) and anything in third person.

## On-screen effect

`visuals/tools/first_person_coverage.py` (numpy, not part of the build) projects the shield model
(`ShieldModel` boxes, `shield.json` first-person display transforms, `ItemRenderer`'s
`translate(-0.5)`, the BEWLR `scale(1,-1,-1)`) and the totem sprite (`totem_of_undying.json`)
through `applyItemArmTransform` (idle, no swing) and the 70° hand projection at 16:9, with the
Visuals transform inserted where the hook is. Share of the screen covered / top edge as share of
the screen height (right hand; left within ±0.02):

| Transform | Shield area | Shield top | Totem area | Totem top |
| --- | --- | --- | --- | --- |
| vanilla | 14.8 % | 36 % | 14.0 % | 69 % |
| 0.7 / -0.12 (format 1) | 4.5 % (0.31×) | 16 % | 5.6 % (0.40×) | 26 % |
| **0.8 / -0.10 (default)** | 7.0 % (**0.48×**) | 21 % | 8.1 % (**0.58×**) | 37 % |
| 0.9 / -0.05 (default, blocking share) | 10.9 % (0.74×) | 28 % | 11.2 % (0.79×) | 52 % |

The target "idle shield covers about half of its vanilla area" is met by 0.8 / -0.10; stronger
values fall off quickly (0.6 / -0.2 leaves 6 %, the shield is practically gone). The blocking pose
uses a different vanilla transform, so its row is only indicative.

## Arithmetic

All numbers come from the pure classes `logic.VisualsConfig` and `logic.VisualsMath` (no Minecraft
imports, checked by the self-test).

- Held item, idle: `translate(0, offset_y, 0)` then uniform `scale(scale)`.
- Held item, blocking: `scale' = 1 - (1 - scale) * 0.5`, `offset_y' = offset_y * 0.5`.
- Fire: the vanilla quads span y = -0.8 … 0.2 at depth 0.5. The hand pass uses a fixed 70° vertical
  field of view, so half the visible height at that depth is `0.5 * tan(35°) ≈ 0.350` and the
  quads reach `(0.2 + 0.350) / 0.700 ≈ 0.79` of the screen. For a requested height `h` the quads
  are shifted by `min(0, 0.700 * h - 0.350 - 0.2)`; default `h = 0.33` gives about `-0.319`.
  Opacity is a factor on the vanilla vertex alpha (0.9).
- Fire Resistance: height and opacity are multiplied by 0.5; with
  `fire_overlay.hide_with_fire_resistance=true` the overlay is not drawn.
- Height 0 or opacity 0 hide the overlay. Height at or above 0.79 leaves the position vanilla.

## Config

`config/jonacraft_visuals.properties`, read once at client start (restart to apply changes). A
missing file is written with commented defaults. Malformed values fall back to the default, numbers
are clamped, nothing in the file can crash the game.

| Key | Default | Range / meaning |
| --- | --- | --- |
| `format` | `2` | File format, written by the mod; do not edit. |
| `enabled` | `true` | Master switch; `false` renders everything like vanilla. |
| `held_items.enabled` | `true` | Switch for the held-item tweak. |
| `held_items.scale` | `0.8` | 0.3 … 1.0, 1.0 = vanilla size. |
| `held_items.offset_y` | `-0.1` | -0.5 … 0.25, negative = lower, 0 = vanilla (roughly view-space units). |
| `held_items.ids` | `minecraft:shield,minecraft:totem_of_undying` | Comma separated item ids, at most 64; ids without namespace get `minecraft:`; invalid entries are dropped; empty = no item changed. |
| `fire_overlay.enabled` | `true` | Switch for the fire overlay tweak. |
| `fire_overlay.height` | `0.33` | 0 … 1, approximate share of the screen height the flame quads reach. |
| `fire_overlay.opacity` | `0.6` | 0 … 1, factor relative to vanilla. |
| `fire_overlay.hide_with_fire_resistance` | `false` | `true` hides the overlay while the player has Fire Resistance. |

Booleans accept `true/false`, `yes/no`, `on/off`, `1/0`. Decimal commas are accepted.

**Upgrade of older files.** A file without `format` (written by the first version) or with a
`format` below 2 is migrated once at client start: `held_items.scale` / `held_items.offset_y` that
still equal the old defaults `0.7` / `-0.12` get the new defaults, hand-edited values stay. The
file is then rewritten once with `format=2` and the raw values (unknown keys and comments are
dropped). A file with `format=2` keeps `0.7` if the player sets it deliberately.

## Log lines

At client start (as before): `JonaCraft Visuals: enabled=…, held items active=… (scale …, offset …,
ids […]), fire overlay active=… (height …, opacity …)`. After an upgrade additionally
`JonaCraft Visuals: config upgraded to format 2 (…)`.

During play, once per session (per item for held items):

- `JonaCraft Visuals: first-person item transform applied to minecraft:shield (off hand, scale 0.8, offset -0.1, blocking false)`
- `JonaCraft Visuals: fire overlay transformed (shift -0.319… view units, opacity factor 0.6, fire resistance false)`
  (or `fire overlay hidden (…)` when the configuration hides it)

If the startup line is present but these lines never appear while holding a shield in first person
or burning, the hook did not run; if they appear, the transform was applied to that frame.

## Dedicated server

Verified statically, not by running a server:

- `fabric.mod.json` has `"environment": "client"`, so Fabric Loader does not load the mod on a
  dedicated server at all.
- The only entrypoint is `client`; there is no `main` or `server` entrypoint.
- The mixin config is registered with `"environment": "client"` and lists its two classes under
  `client`; `mixins` and `server` are empty.
- The self-test asserts all of the above on the packaged resources.

## Self-test

`./gradlew :visuals:check` runs `VisualsSelfTest` (plain main class, no JUnit, never starts
Minecraft): defaults, lenient parsing, clamping, id list handling, file handling with broken
files, the format-2 migration (old defaults upgraded, edits kept, rewritten exactly once), held-item and fire arithmetic over the whole range, mod metadata (client-only, mixin classes
exist and name the documented targets) and purity of the logic package.

## Limits

- Defaults are derived from the projected vanilla geometry (idle pose); the owner's visual check
  is still pending.
- The vertical offset is applied in the item's local frame after the swing transform, so during an
  attack swing "down" is slightly tilted.
- `fire_overlay.height` is the top edge of the flame quads. The flame texture is partly
  transparent near its top, and the two quads are angled by ±10°, so the visible flames end a bit
  lower than the number says.
- Soul fire uses the same overlay and is affected the same way.
- Other mods that change the same render paths (first-person item or "low fire" mods, some
  shader/animation mods) may conflict or stack. If such a mod cancels `renderFire` after this
  mod's HEAD hook, the shader colour is only reset at the start of the next fire frame.
- The config is not reloadable in game and has no settings screen.
- Mixins are required: if a future Minecraft version moves these methods the client fails at start
  with a clear mixin error instead of running without the tweak. The mod is pinned to 1.21.1.
