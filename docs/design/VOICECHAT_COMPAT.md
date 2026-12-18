# Voice chat compatibility (`jonacraft_voicechat`)

Status: development prototype, version 0.1.0-alpha.1. Built and self-tested; loaded on a headless server
**without** Simple Voice Chat. It has **not** yet been run together with Simple Voice Chat (see "Not verified").

## What it does

Module `voicechat/` is a small optional Fabric mod. When the third-party mod
[Simple Voice Chat](https://modrepo.de/minecraft/voicechat/overview) (henkelmax, mod id `voicechat`) is installed,
players who talk into their microphone make a noise that the monsters of `jonacraft_wildlife` can hear: the
bridge posts a noise at the speaker's position into the wildlife noise buffer
(`WildlifeRuntime.postNoise`, source kind `NoiseBuffer.Source.EXTERNAL`, source id = player UUID). Zombies then
react to it exactly as they do to sprinting or block breaking (they investigate the loudest audible noise).
Simple Voice Chat also runs its voice server on the integrated server, so this is meant to work in single-player
as well.

Without Simple Voice Chat the mod does nothing: it logs one line
(`Simple Voice Chat is not installed: the voice bridge stays inactive`) and no voice chat class is ever loaded.

Dependencies: `fabric-api`, `minecraft` 1.21.1, `java` >= 21, `jonacraft_wildlife` (required), `voicechat`
(only `suggests`).

## Third-party API

| | |
|---|---|
| Coordinates | `de.maxhenkel.voicechat:voicechat-api:2.5.27` |
| Repository | `https://maven.maxhenkel.de/repository/public` (restricted in Gradle with `exclusiveContent` to the group `de.maxhenkel.voicechat`) |
| Scope | `compileOnly` — not bundled, not copied, not on the runtime classpath, nothing of it is committed |
| Why 2.5.27 | Oldest API version in the repository metadata that matches a published Fabric 1.21.1 build of the mod (`fabric-1.21.1-2.5.27`, Modrinth). The mod line for 1.21.1 continues through 2.6.x; only long-standing API calls are used, so newer mod versions are expected to stay compatible (not tested). |
| Licence | **All rights reserved.** The upstream repository `henkelmax/simple-voice-chat` (branch `1.21.1`) has a `license` file reading "Copyright (c) Max Henkel - All Rights Reserved", and the mod's `fabric.mod.json` says `"license": "All Rights Reserved"`. The API jar and its POM carry no licence information of their own. Consequence: compile against it, never redistribute it. Players install Simple Voice Chat themselves. |

Checked on 2026-12-18 against the Maven metadata, the published POM, the upstream repository and the resolved jar
(SHA-1 `7cf92f376aac879e1ccb16d43391c3a6db683402`).

### Registration

The Fabric build of Simple Voice Chat discovers plugins through the Fabric entrypoint key `voicechat`
(upstream `FabricCommonCompatibilityManager.loadPlugins()` calls
`FabricLoader.getEntrypointContainers("voicechat", VoicechatPlugin.class)`). The `@ForgeVoicechatPlugin`
annotation is for (Neo)Forge only and is not used here. `fabric.mod.json` therefore declares

```json
"voicechat": ["io.github.codingjona.jonacraft.voicechat.plugin.WildlifeVoicechatPlugin"]
```

### API calls used (all confirmed with `javap` on the resolved jar)

- `VoicechatPlugin`: `getPluginId()`, `registerEvents(EventRegistration)`
- `EventRegistration.registerEvent(Class<T>, Consumer<T>)`
- `MicrophonePacketEvent` (via `PacketEvent`/`ServerEvent`): `getPacket()`, `getSenderConnection()`, `getVoicechat()`
- `MicrophonePacket`: `getOpusEncodedData()`, `isWhispering()`
- `VoicechatConnection.getPlayer()`, `Entity.getUuid()`
- `VoicechatApi.createDecoder()`; `OpusDecoder`: `decode(byte[])`, `isClosed()`, `close()`
- `PlayerDisconnectedEvent.getPlayerUuid()`, `VoicechatServerStoppedEvent`

Minecraft calls (confirmed with `javap` on the Mojang-mapped 1.21.1 jar): `MinecraftServer.execute`,
`getPlayerList`, `getTickCount`; `PlayerList.getPlayer(UUID)`; `ServerPlayer.serverLevel`, `isSpectator`,
`isCreative`; `Entity.isAlive`, `getX/getY/getZ`, `getUUID`; `ServerGamePacketListenerImpl.getPlayer`.

## How the loudness is derived

The API offers no ready-made audio level for a microphone packet (the packet exposes only the Opus bytes and the
whisper flag), so the second option is used:

1. Per speaker, only the first and then **every 5th** microphone packet is decoded with the API's own Opus decoder
   (one decoder per speaker, closed on disconnect, on voice server stop, or after 60 s of silence).
2. The decoded block (20 ms of 16-bit samples) is reduced to a single number at once: RMS as a fraction of full
   scale, mapped on a decibel scale from -50 dBFS (silence, 0) to -15 dBFS (shouting, 1). The samples are a local
   variable of that method and are not kept.
3. Within a window the loudest measured value wins. At most once per 500 ms per speaker the window is closed and
   its value handed to the server thread with `server.execute`.
4. On the server thread: the player is looked up by UUID; spectators, dead players and (by default) creative
   players are dropped; a second, tick-based limiter enforces at most one noise per player every 10 server ticks;
   the range is `min_range + (max_range - min_range) * loudness`; a window in which every packet was whispered
   gets half that range; a loudness of 0 posts nothing.
5. If decoding fails for a speaker (decoder unavailable or throwing), that speaker is treated as "speaking at a
   fixed moderate loudness" (0.5, i.e. the middle of the configured range) from then on.

Because only every 5th packet is decoded, the decoder sees a stream with gaps. That is good enough for a coarse
level but is not a faithful reconstruction; the decibel thresholds are first guesses and need tuning in play.

The arithmetic lives in pure classes without Minecraft or voice chat imports (`VoiceLogic`, `SpeakerState`,
`VoiceConfig`) and is covered by `VoicechatSelfTest` (task `:voicechat:voicechatSelfTest`, part of `check`).

## Limits and privacy

- Speech content is never interpreted: there is no speech recognition and no analysis beyond one loudness number.
- Nothing is recorded or stored: no audio and no loudness history is written to disk, logged or sent anywhere.
  In memory the bridge keeps, per speaker, a packet counter, one peak value for the current half second and a
  timestamp.
- Only the loudness number, the whisper flag and the player's position at the moment of posting are used.
- Packets are never modified or cancelled; other voice chat features are untouched.
- Talking in a voice chat *group* still counts as noise for monsters (the microphone event fires for it too).
- A muted or disconnected microphone sends no packets, hence no noise. With voice activation, what counts as
  speaking is decided by the player's Simple Voice Chat client settings.
- The noise is merged by the wildlife buffer with other `EXTERNAL` noises within 3 blocks and lives for 200
  ticks like every other noise there.

## Class loading safety

`WildlifeVoicechatPlugin` (package `...voicechat.plugin`) is the only class that references API types. It is
named only in `fabric.mod.json` under the `voicechat` entrypoint; Fabric Loader instantiates entrypoints lazily,
and only Simple Voice Chat asks for that key. The mod initializer (`JonaCraftVoicechat`) and `VoiceBridge` contain
no reference to API classes or to the plugin class (checked with `javap -c`: zero matches).

## Config

`config/jonacraft_voicechat.properties`, written with defaults on first start, read once at start:

| Key | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Master switch. |
| `min_range` | `4` | Hearing range in blocks of the quietest counted voice. Clamped to 1..48. |
| `max_range` | `24` | Hearing range of the loudest voice. Clamped to 1..48 and never below `min_range`. |
| `ignore_creative` | `false` | `true`: creative-mode players post nothing. Spectators never post. |

Unreadable values fall back to the defaults; an unreadable file logs a warning and uses the defaults.

**Changed defaults are not migrated.** A `config/jonacraft_voicechat.properties` written by an earlier build still
contains `ignore_creative=true` and `max_range=16` and keeps them. To get the new behaviour, edit those two lines
(`ignore_creative=false`, `max_range=24`) or delete the file, then restart the game. The start-up log line
`Simple Voice Chat found: ... (enabled=... min_range=... max_range=... ignore_creative=...)` shows the values in use.

`ignore_creative` is now off by default because the bridge is tested in creative mode: monsters walk to a creative
player's voice and search there, and vanilla still never attacks a creative player.

### Numbers

Loudness is `(dBFS + 50) / 35` clamped to 0..1, range is `min_range + (max_range - min_range) * loudness`, and a
zombie or skeleton reacts when `1 - distance / (range - 1 per solid block in between)` is at least 0.15.

| Voice (RMS of the loudest measured packet in 0.5 s) | Loudness | Range, old default 16 | Reacts within (open / one-block wall) | Range, default 24 | Reacts within (open / one-block wall) |
|---|---|---|---|---|---|
| quiet, -40 dBFS | 0.29 | 7.4 | 6.3 / 5.5 | 9.7 | 8.3 / 7.4 |
| normal, -30 dBFS | 0.57 | 10.9 | 9.2 / 8.4 | 15.4 | 13.1 / 12.3 |
| loud, -15 dBFS or more | 1.00 | 16.0 | 13.6 / 12.8 | 24.0 | 20.4 / 19.6 |

With the old default a normal voice was only heard within about 9 blocks, while the test instructions said to stand
8 to 12 blocks away; that is why `max_range` was raised. Whispering halves the range.

## Diagnostics in the log

All lines come from the logger `jonacraft_voicechat`:

- `First microphone packet of speaker <uuid> received from Simple Voice Chat (whispering=...)` — once per speaker:
  proves that Simple Voice Chat fires the microphone event for this player.
- `First voice noise of <name> posted to wildlife: loudness ..., range ... blocks, whisper=..., at x y z in <dimension> (creative=...)`
  — once per player and session.
- `Voice of <name> is NOT posted as wildlife noise: <reason> (...)` — once per reason, player and session. Reasons:
  `enabled=false`, `the player is dead`, `spectators never make voice noise`,
  `creative mode and ignore_creative=true`, `the measured loudness is silence`.
- `Voice bridge summary for <name> (last N ticks): posted=... suppressed=... last: loudness ..., range ... blocks, posted | gated by: <reason>`
  — at most every 200 ticks per speaker, only while voice samples keep arriving.
- `Microphone packets arrive, but the voice bridge is disabled (enabled=false)` — once.
- `Voice bridge could not decode a microphone packet; ... fixed normal speaking level 0.5 (logged once)` — once.

On the wildlife side `/jonacraft_wildlife noises` lists the posted noises (voice is `EXTERNAL` with the player's id)
and `/jonacraft_wildlife inspect` shows what the nearest monster hears.

## What the upstream code says about the event (read, not run)

`Server.onMicPacket` in the upstream 1.21.1 branch looks up the player, returns when the player state is missing,
force-muted or force-disabled, and then calls `PluginManager.instance().onMicPacket(...)` **before** any group
handling and before the lookup of listeners in range. So the event does not depend on somebody being in range;
a lone player is enough as long as the client sends microphone packets at all. It runs on the
`VoiceChatPacketProcessingThread`, which is why the bridge only measures there and hands a number to the server
thread with `server.execute` (the same call on an integrated server; tasks wait while a single-player game is paused).

## How to test in a client (by the owner / coordinator)

1. Build the jars (`./gradlew :wildlife:build :voicechat:build`) and put `jonacraft-wildlife` and
   `jonacraft-voicechat` from `build/libs` into a Fabric 1.21.1 instance together with Fabric API and an official
   Simple Voice Chat Fabric build for 1.21.1 (2.5.27 or newer), downloaded by yourself from Modrinth/CurseForge.
2. Start a world. Expected log lines: `Simple Voice Chat found: ...` and
   `Voice bridge registered with Simple Voice Chat (measuring every 5th packet)`.
3. At night or in a dark room, stand out of sight of a zombie or skeleton about 5 to 8 blocks away, behind a
   wall, and talk for a few seconds. Expected in the log: `First microphone packet of speaker ...`, then
   `First voice noise of ... posted to wildlife: loudness ..., range ...`. `/jonacraft_wildlife noises` lists an
   `EXTERNAL` noise at your position, `/jonacraft_wildlife inspect` (looking for the nearest monster) shows
   `hearing: ... hears=EXTERNAL loudness=... phase=TURN/INVESTIGATE`, and the monster walks around the wall to
   where you talked and searches there. Stay silent as a control. Without a microphone, `/jonacraft_wildlife noise 12`
   posts the same kind of noise at your position.
4. Whisper (Simple Voice Chat whisper key): the monster should only react from about half the distance.
5. Creative reacts too with the default config (the monster comes and searches but does not attack); spectator
   never does. With `ignore_creative=true` the log says `Voice of ... is NOT posted ...: creative mode and ignore_creative=true`.
6. Set `enabled=false` and restart: no reaction.

## Not verified

- No run with Simple Voice Chat installed has taken place: plugin discovery through the entrypoint, the event
  actually firing, the thread it fires on, the decoder working in this setup, and behaviour in single-player
  (integrated server) are derived from the API and upstream source, not observed.
- The loudness mapping (-50..-15 dBFS) and the default ranges have not been tuned with a real microphone.
- Compatibility with mod versions newer than the compiled API (2.6.x, 2.7 pre-releases) is assumed, not tested.
- Cost under many simultaneous speakers has not been measured (design bound: 10 Opus decodes per speaker and
  second on the voice thread, 2 server tasks per speaker and second).
- No client was started for this work.
