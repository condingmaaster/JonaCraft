# Settings screen (`jonacraft_core`)

One plain list of the settings that matter, reachable in game. It is a stop-gap: the project's own full interface is
planned for late, so this screen has no design effort. **The config files stay the source of truth**: everything
works without the screen (and without Mod Menu), which is how it works on Android.

## Where it opens

- `/jonacraft settings` (client command, Fabric client command API). Works on the desktop with or without Mod Menu.
- Mod Menu, if installed: the config button of the JonaCraft Core entry. Mod Menu is **optional and not a
  dependency** (see below).
- Layout: title, scrolling list grouped by module, one notice line, buttons Reset to defaults and Done. It is laid
  out by `SettingsLayout` (pure Java, self-tested: at a scaled height of 240 the buttons end 8 px above the bottom
  and the list shows five rows).

## How a module registers settings

Without a compile dependency on Core. During initialisation the module appends plain maps (JDK types only) to a
`java.util.List` under the Fabric object-share key `jonacraft_core:settings`. If the share holds no list yet it
creates a `CopyOnWriteArrayList` and stores it (see `CombatSettings` for the shortest example). Core reads the
list when the screen opens and ignores, with a log warning, anything that is not a valid map.

| Key | Meaning |
|---|---|
| `id` | unique, e.g. `combat.moves.kick` (a duplicate is ignored) |
| `module` | the mod id; the group header is the language key `<module>.settings.group` |
| `label` | language key of the row text (each module ships its own, en_us and de_de) |
| `type` | `boolean`, `int`, `choice` or `decimal` |
| `default` | text; normalised like any value |
| `min`, `max` | `int` and `decimal` (decimal defaults to 0..1); values are clamped, never rejected |
| `choices` | `choice`: list of ids; row text of a value is `<label>.value.<id>` (falls back to the id) |
| `auto` | `int`: the text `auto` is also valid (first slider position; the module's profile/default decides) |
| `restart` | true when the module reads the value only once (startup, renderer build, world load) |
| `file`, `key` | file below the config directory and the key in it; used when there is no `set` |
| `get`, `set`, `persist` | optional live hooks: `Supplier<String>`, `Function<String,String>` (returns an error text or null), `Runnable` run once when the screen closes if the value changed |

A setting needs `set` **or** `file` and `key`. Be honest with `restart`: if the value is read once, say so. Today
only the atmosphere sounds are live; everything else is read at startup (wildlife: when a world loads).

## The file-writing rule (`PropertiesEditor`)

A change to a file-backed setting edits **only that key's line**:

- the line is replaced in place with its own line ending; a missing key is appended; a commented-out
  `#key=value` line is left alone and the real key appended;
- comments, blank lines, order, unknown keys and every other byte stay as they are;
- a file that does not exist, is not valid UTF-8, contains NUL, has a malformed `\u` escape, or is over 256 KiB is
  **refused**: nothing is written, the screen shows the reason, a second Done leaves anyway;
- the result is parsed again before it is written (temporary file, then atomic move); a file is never regenerated;
- all changes to one file of one screen close go in one read-modify-write, and writes to the same file are serialised
  in the JVM. Another process editing at the same time is not guarded against.

The atmosphere module is the one exception: its sounds are live and it owns its file (it rewrites it from its own
state, as it always did), so it publishes `get`/`set`/`persist` instead of `file`/`key`.

## What needs a restart

| Module | Settings | Restart |
|---|---|---|
| core | performance profile (performance / balanced / ultra) | yes |
| atmosphere | all volume sliders, the five feature switches | no, live |
| combat | master switch, moves dodge, kick, roundhouse, heavy, grab, throw, takedown, tackle, combo, parry | yes |
| survival | master switch, preset, thirst, temperature, food variety, rest | yes |
| industry | belt carrying, turntable, belts per power | yes |
| furniture | carried lamp light (auto/on/off), shelf item distance (8-128 or auto) | yes |
| building | four flush floor switches, eight low support switches, minimum top coverage | yes |
| visuals | master, held items, fire overlay, pass-through plants | yes |
| wildlife | 31 switches (monsters, villagers, farm animals, deer, wolves, water animals) | yes (read when a world loads) |

When a restart-marked setting differs from its value at opening, the screen shows a yellow notice. A profile value
written with an alias (`low`, `medium`, `high`) is shown as the default until it is changed.

## Mod Menu is optional

- `fabric.mod.json` of core names an entrypoint `modmenu`: `core.client.ModMenuEntry` implements
  `com.terraformersmc.modmenu.api.ModMenuApi` and returns the screen as a `ConfigScreenFactory`. Only Mod Menu
  itself loads that class; nothing else references it (a self-test scans the sources for that).
- It is compiled against a **signature stub** in its own source set, `core/src/modmenuStub`: the two interfaces
  `ModMenuApi` (only `getModConfigScreenFactory`) and `ConfigScreenFactory`. The stub is compile-only: it is not on
  the runtime classpath and not in any JAR (the real classes come from Mod Menu; shipping them would clash).
  `checkNoModMenuInJar` (part of `check`) fails if a `com/terraformersmc` class is in the built core JARs.
- Licence: Mod Menu 11.0.5 is MIT, "Copyright (c) 2018-2020 Prospector" (text in the JAR's `LICENSE`, and
  `"license": "MIT"` in its `fabric.mod.json`). Each stub file carries a header with the project, version and
  copyright line. Stubbing is allowed by the licence; unlike Simple Voice Chat (`VOICECHAT_COMPAT.md`, no stubs
  because of its licence) nothing is copied beyond two signatures.
- No third-party maven host is used.

### Updating the stub

When a newer Mod Menu changes those two signatures, edit the stub files and their version header, then run
`./gradlew :core:check -PmodmenuJar=/path/to/modmenu-<version>.jar`. `checkModMenuStub` runs `javap -public` on the
stub and on the real JAR (read only) and fails if a stub signature is missing there. The real JAR uses intermediary
names, so the check maps the one Minecraft type involved (`class_437` to `Screen`). Without the property the task is
skipped.

## Verification status

Pure logic (descriptors, clamping, choices, registry, editor, session, layout, Mod Menu isolation) is covered by
`SettingsSelfTest`. The writer and the registry were also run against the config files a headless server generated.
The screen itself, the command and the Mod Menu button were compiled but could **not** be clicked headless; they need
a person at a client (see the hand check list in the task report).
