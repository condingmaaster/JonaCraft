# Sound sources and provenance - JonaCraft Combat

Every `.ogg` shipped in `src/main/resources/assets/jonacraft_combat/sounds/move/` is listed here.

## All files are synthesized

Generated from scratch by `combat/tools/synth_combat_sounds.py` (Python, numpy and ffmpeg; committed, run from the repository root as `python3 combat/tools/synth_combat_sounds.py <work dir>`). No recording, sample or third-party sound is involved and nothing is derived from Minecraft's own sounds. They are original JonaCraft work under the repository's MIT licence.

**How they were made.** Noise (seeded, so the files can be rebuilt bit for bit up to the encoder), one-pole low and high-pass filters, a band-pass whose centre sweeps (the whooshes) and exponentially decaying sines that glide down in pitch (the thumps):
- `kick_swing`: a 0.2 s whoosh whose band rises from 0.5 to 3.2 kHz, then a 30 ms high-passed noise snap (the leg stopping).
- `kick_hit1/2`: a short low thump (150 -> 105 Hz, 128 -> 90 Hz, 40 ms decay), a low-passed slap and a tiny click.
- `heavy_hit1/2`: a short boom (95 -> 68 Hz, 80 -> 58 Hz, 70 ms decay), a high-passed crack and a short inharmonic clank (1.18, 1.67 and 2.45 kHz) that stands for the armour giving way.
- `tackle_hit`: a dull body thud (105 -> 78 Hz, 60 ms decay) with a soft low-passed rustle on top.
- `throw_whoosh`: noise sweeping up (0.35 -> 1.7 kHz) and down (1.7 -> 0.6 kHz) under a bell-shaped envelope, 0.6 s.
- `land1/2`: a thud (78 -> 55 Hz, 66 -> 46 Hz, 55 ms decay) and a short puff of low-passed dust noise.

**Format and levels.** Mono 44.1 kHz OGG Vorbis (libvorbis, quality 4), padded with 5 ms of silence before and 40 ms after, 20 ms fade-out. Each file is scaled to an RMS target taken from measured vanilla attack sounds (measured only, nothing copied) and soft-limited with `tanh` at -1 dBFS, so spiky sounds get denser instead of quieter. Short sounds fall below the 400 ms window of loudness (EBU R128) measurement, which is why RMS is used.

| Vanilla reference (measured) | Length | Peak | RMS |
|---|---|---|---|
| player attack knockback | 0.54 s | -0.8 dBFS | -19.4 dB |
| player attack strong | 0.18 s | -0.3 dBFS | -16.0 dB |
| player attack sweep | 0.23 s | +0.7 dBFS | -12.5 dB |
| player attack crit | 0.50 s | +0.7 dBFS | -14.8 dB |
| fall small | 0.25 s | +0.3 dBFS | -19.1 dB |
| fall big | 0.25 s | -0.2 dBFS | -21.4 dB |

Targets: kick swing -19, kick hit -16.5, heavy hit -15.5, tackle hit -17, throw whoosh -18.5, landing -19.5 dB RMS. In game the server plays them in the PLAYERS category ("Players" volume slider) at volume 0.8-1.0 with a small pitch variation per move.

**No voices at a mob's position.** The module plays four of these at the position of the *target mob* (kick hit, heavy hit, tackle hit, landing thud); the swing and the throw whoosh play at the player. A mob must never get a creature voice it does not have, so every sound played at a target is an impact, cloth or thud sound. The first version had the landing thud and the heavy boom as 0.4-0.5 s decaying tones gliding down to 40-42 Hz; with the limiter's harmonics that can be heard as a groan or growl (the owner reported a skeleton "growling" during a fight, see `docs/design/COMBAT.md` §15). They are now short (0.25-0.34 s), fast-decaying and glide by only 30 %, which reads as a knock, not as a falling voice. There is no grunt or breath sound for the player either. Every other sound a mob makes during a fight is vanilla (its own hurt sound from `hurt()`) or from another module.

**Limits.** The author of these files could not listen to them. They were checked only by measurement (length, peak, RMS). Whether they read as a kick, a heavy blow or a thud and sit well next to vanilla sounds is **not verified** and needs a human ear. If one sounds wrong, change the matching function in the script and rebuild, or map the event to a vanilla sound in `CombatSounds`/`sounds.json` (the vanilla attack sounds were the previous mapping).

## Shipped files

Path prefix: `src/main/resources/assets/jonacraft_combat/sounds/move/`. Kind is "synthesized" for every file.

| File | Event | What it is | Length | Peak | RMS | Size |
|---|---|---|---|---|---|---|
| kick_swing.ogg | move.kick_swing | whoosh with a snap at the end | 0.26 s | -4.9 dBFS | -19.9 dB | 5963 B |
| kick_hit1.ogg | move.kick_hit | knock: thump, slap, click | 0.24 s | -6.0 dBFS | -16.9 dB | 5451 B |
| kick_hit2.ogg | move.kick_hit | knock, lower thump | 0.24 s | -5.7 dBFS | -17.3 dB | 5650 B |
| heavy_hit1.ogg | move.heavy_hit | boom, crack and armour clank | 0.34 s | -3.8 dBFS | -16.2 dB | 5704 B |
| heavy_hit2.ogg | move.heavy_hit | boom, crack and armour clank, lower | 0.34 s | -3.1 dBFS | -16.2 dB | 5758 B |
| tackle_hit.ogg | move.tackle_hit | body thud with cloth rustle | 0.29 s | -7.5 dBFS | -17.7 dB | 6345 B |
| throw_whoosh.ogg | move.throw_whoosh | long arc through the air | 0.64 s | -5.4 dBFS | -19.0 dB | 9231 B |
| land1.ogg | move.land | thud and dust | 0.29 s | -8.4 dBFS | -19.7 dB | 6070 B |
| land2.ogg | move.land | thud and dust, lower | 0.29 s | -8.2 dBFS | -19.7 dB | 6137 B |
