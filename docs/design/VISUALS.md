# JonaCraft Visuals

Status: development prototype `0.1.0-alpha.1`. **Not yet seen in a running client by its author.**
Everything below was verified statically (bytecode, annotation processor, self-test); how it looks
in game still has to be judged by a person.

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
| `enabled` | `true` | Master switch; `false` renders everything like vanilla. |
| `held_items.enabled` | `true` | Switch for the held-item tweak. |
| `held_items.scale` | `0.7` | 0.3 … 1.0, 1.0 = vanilla size. |
| `held_items.offset_y` | `-0.12` | -0.5 … 0.25, negative = lower, 0 = vanilla. |
| `held_items.ids` | `minecraft:shield,minecraft:totem_of_undying` | Comma separated item ids, at most 64; ids without namespace get `minecraft:`; invalid entries are dropped; empty = no item changed. |
| `fire_overlay.enabled` | `true` | Switch for the fire overlay tweak. |
| `fire_overlay.height` | `0.33` | 0 … 1, approximate share of the screen height the flame quads reach. |
| `fire_overlay.opacity` | `0.6` | 0 … 1, factor relative to vanilla. |
| `fire_overlay.hide_with_fire_resistance` | `false` | `true` hides the overlay while the player has Fire Resistance. |

Booleans accept `true/false`, `yes/no`, `on/off`, `1/0`. Decimal commas are accepted.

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
files, held-item and fire arithmetic over the whole range, mod metadata (client-only, mixin classes
exist and name the documented targets) and purity of the logic package.

## Limits

- Not seen in a client by the author. Default scale, offset, height and opacity are reasoned from
  the vanilla geometry and need a visual check and probably tuning.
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
