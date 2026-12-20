# Settings screen (`jonacraft_core`)

One plain list of the settings that matter, reachable in game. It is a stop-gap: the project's own full interface is
planned for late, so this screen has no design effort. **The config files stay the source of truth**: everything
works without the screen (and without Mod Menu), which is how it works on Android.

## Where it opens

- `/jcsettings` (client command, Fabric client command API). Works on the desktop with or without Mod Menu.
  It has its own root on purpose. Fabric's client dispatcher (`ClientCommandInternals.executeCommand`) sends a line
  to the server only when the client dispatcher fails with "unknown command" or "parse exception"; any other syntax
  error is reported by the client and the line is *not* sent. A client command under the root `jonacraft` would make
  `/jonacraft diagnostics` fail in the client with a literal-mismatch error instead of reaching the server command.
  (Read from the Fabric API 0.116.7 sources; not run in a client.)
- Mod Menu, if installed: the config button of the JonaCraft Core entry. Mod Menu is **optional and not a
  dependency** (see below).
- Layout: title, scrolling list grouped by module, two notice lines, buttons Reset, Cancel, Done. `SettingsLayout`
  (pure Java, self-tested for every height from 0 to 600) keeps the regions from overlapping: at a scaled height of
  240 the buttons end 8 px above the bottom and the list shows six rows; on tiny screens the list and then the title
  space shrink.

## Done, Cancel, Escape

- **Done** saves. If saving fails (a file cannot be written) the screen stays open and shows which files were saved
  and which failed with the reason, **every time**. Done again retries only what failed (saved parts and persist
  callbacks are not run twice); Cancel gives up.
- **Cancel** and **Escape** discard: file-backed changes are forgotten (nothing was written), live settings are put
  back to the values they had when the screen opened. What an earlier Done already saved stays saved.
- **Reset to defaults** sets every row to its default (still needs Done).
- A row that depends on a switch that is off is greyed and says "off because <group> is off". A stored value the
  module cannot read is shown as the default with the note "unreadable, default in use".

## How a module registers settings

Without a compile dependency on Core. During initialisation the module appends plain maps (JDK types only) to a
`java.util.List` under the Fabric object-share key `jonacraft_core:settings`. If the share holds nothing yet it
creates a `CopyOnWriteArrayList` and stores it; if it holds something that is not a list, or adding fails, the module
logs one line and skips (it must never throw from its initialiser). `CombatSettings` is the shortest example. Core
reads the list when the screen opens; an entry that is not a valid map, or a key with the wrong type, drops only that
one descriptor with a log warning naming the module and the key.

| Key | Type | Meaning |
|---|---|---|
| `id` | String | unique, e.g. `combat.moves.kick` (a duplicate id, or a second descriptor on the same file and key, is ignored) |
| `module` | String | the mod id; the group header is the language key `<module>.settings.group` |
| `label` | String | language key of the row text (each module ships its own, en_us and de_de) |
| `type` | String | `boolean`, `int`, `choice` or `decimal` |
| `default` | String | normalised like any value |
| `min`, `max` | Number | `int` and `decimal` (decimal defaults to 0..1) |
| `choices` | List of String | `choice`: ids; row text of a value is `<label>.value.<id>` (falls back to the id) |
| `aliases` | Map String to String | `choice`: other spellings the module's reader also takes, mapped to a choice (profile `low` is `performance`, preset `easy` is `gentle`) |
| `auto` | Boolean | `int`: `auto`, blank and `profile` are valid (first slider position) |
| `lenient` | Boolean | `boolean`: the module's reader also takes `on/off/yes/no/1/0` |
| `dependsOn` | String | id of a boolean setting; while it is off this row is greyed ("off because ...") |
| `restart` | Boolean | the module reads the value only once (startup, renderer build, world load) |
| `file`, `key` | String | `.properties` file below the config directory and the key in it; used when there is no `set` |
| `get`, `set`, `persist` | Supplier, Function, Runnable | optional live hooks. `set` takes the normalised value and returns an error text or null (a throwing `set` is shown as an error). `persist` runs when Done is pressed and a setting changed; the **same Runnable instance is run once** however many settings share it, so publish one constant instance, not a method reference per row |

A setting needs `set` **or** `file` and `key`. Be honest with `restart`.

## The value rule: the screen shows what the game will use

`SettingDescriptor.normalize` accepts exactly what the module's own reader accepts, nothing more:

- boolean: `true`/`false` (case and spaces ignored); `on/off/yes/no/1/0` only if the descriptor says `lenient`
  (visuals and wildlife readers take them, the others do not);
- whole number: digits only (no fraction); clamped into `min..max`; `auto`/blank/`profile` only with `auto`;
- decimal: a decimal point only (a comma is not a value, as in the readers); clamped into `min..max`, infinity clamps,
  NaN is not a value; written as plain digits with at most two decimals, whatever the JVM locale;
- choice: one of the choices or an alias, case ignored.

So input that is out of range is **clamped**, input that is not a value at all (text, NaN, a comma, an unknown
choice) is **rejected** when typed, and when found in a file it is *unreadable*: the module falls back to its default,
so the screen shows the default with a note instead of its own guess.

## The file-writing rule (`PropertiesEditor`)

A change to a file-backed setting edits **only that key's line**:

- the line is replaced in place with its own line ending; a missing key is appended; a commented-out
  `#key=value` line is left alone and the real key appended; comments, blank lines, order, unknown keys and every
  other byte stay as they are;
- the file name must end in `.properties`, be relative, contain no `..`, and resolve inside the config directory
  (checked when a descriptor is published and again before every read or write);
- **Charset:** valid UTF-8 is UTF-8, anything else is ISO-8859-1; the file is written back in the same one. A UTF-8
  byte order mark is kept and is not part of the first key. (The game's own readers use UTF-8, so a file that is only
  valid as ISO-8859-1 is already read as defaults by the modules; the editor still does not damage it.)
- **Symlinks:** the link is followed and the real file is replaced; the link stays a link. (Decision: write through,
  because a user who links a config to a shared folder wants the edit there.)
- **Writing:** a temporary file next to the real file gets the original permissions, is written and fsynced, then
  moved over the file atomically; it is deleted again on any failure. A read-only file is refused (the user made it
  read-only for a reason), as is a file in a directory that does not allow a temporary file.
- **Refused, file untouched:** missing file (never regenerated), not a regular file, over 256 KiB, NUL bytes (so
  UTF-16), a malformed `\u` escape.
- All changes to one file of one Done go in one read-modify-write; writes to the same real file are serialised in the
  JVM (also through a link). Another process editing at the same moment is not guarded against.

The atmosphere module is the one exception: its sounds are live and it owns its file (it rewrites it from its own
state, as it always did), so it publishes `get`/`set`/`persist` instead of `file`/`key`.

## What needs a restart

| Module | Settings | Restart |
|---|---|---|
| core | performance profile (performance / balanced / ultra; `low`/`medium`/`default`/`high` read as the profile they mean) | yes |
| atmosphere | all volume sliders, the five feature switches (three depend on the master) | no, live |
| combat | master switch, moves dodge, kick, roundhouse, heavy, grab, throw, takedown, tackle, combo, parry (depend on the master) | yes |
| survival | master switch, preset (`easy`/`normal`/`default`/`hard` are aliases), thirst, temperature, food variety, rest | yes |
| industry | belt carrying, turntable, belts per power | yes |
| furniture | carried lamp light (auto/on/off), shelf item distance (8-128 or auto) | yes |
| building | four flush floor switches, eight low support switches, minimum top coverage (depend on their group switch) | yes |
| visuals | master, held items, fire overlay, pass-through plants | yes |
| wildlife | 31 switches; monster, farm animal and water animal switches depend on their group switch; deer, wolf and villager switches do not | yes (read when a world loads) |

When a restart-marked setting differs from its value at opening, the screen shows a yellow notice. An integer range
wider than 1000 steps gets a text box instead of a slider (none is published today).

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

Pure logic (descriptors, parity cases, wrongly typed maps, aliases, dependencies, registry, editor with symlinks,
permissions, read-only files, BOM and ISO-8859-1 files, session with throwing setters, cancel and retry, layout, Mod
Menu isolation) is covered by `SettingsSelfTest`. The module publishers' handling of a foreign object-share value
is code-reviewed only (it needs the Fabric loader). The editor and registry were also run against the config files a
headless server generated. The screen itself, the command and the Mod Menu button were compiled but could **not** be
clicked headless; they need a person at a client.
