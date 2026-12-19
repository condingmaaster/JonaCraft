# Sound sources and provenance - JonaCraft Wildlife

Every `.ogg` shipped in `src/main/resources/assets/jonacraft_wildlife/sounds/` is listed here. (The bird voices played by the wildlife birds are atmosphere-mod sounds, see `atmosphere/SOUND_SOURCES.md`.)

## Deer: all synthesized

All 18 deer files are **synthesized**: generated from scratch by a Python/numpy script written for JonaCraft. No recording, sample or third-party sound is involved, and nothing is derived from Minecraft's own sounds. They are original JonaCraft work under the repository's MIT licence.

**Why not recordings.** A search of Wikimedia Commons (2026-12-18/19, licence read per file from the Commons API) found deer recordings only under CC BY-SA: roe deer bark and growl, red deer, fallow deer, sika and muntjac. CC BY-SA is not accepted for this project. The only Public-domain hit was an elk bugle, which is the wrong animal and the wrong call. The NPS/Yellowstone public-domain sound library has no deer. So nothing was usable and all sounds were synthesized.

**How they were made.**
- **Voices** (ambient, hurt, death, calf) use an additive voiced source. Each harmonic of a moving pitch contour is weighted by a fixed formant envelope: low first formant and nasal mid band for the doe, higher and thinner for the fawn, more open for pain. On top come small random pitch jitter and amplitude shimmer, an optional subharmonic roughness (strained voice), and a little breath noise shaped by the same envelope.
- **Alarm** has two kinds. The snorts are band-shaped noise bursts (about 1.3-1.6 kHz centre) with a 30-38 Hz nostril flutter and a fast attack and decay. The bark is a short rough voiced burst mixed with noise.
- **Steps** are a soft low thump (100-125 Hz decaying sine), low-passed noise and a little high grit. They make a hoof on soil.

The voices are anchored to the real animal but kept short and slightly simplified in the vanilla style. Real anchors are the roe/white-tailed doe's soft nasal contact grunt, the alarm snort and bark, and the high fawn bleat. They have no reverb or background and no field-recording character.

**Format and levels.** Every file is mono 44.1 kHz OGG Vorbis (libvorbis, quality 4), padded with 10 ms of silence before and 60 ms after, with a 12-35 ms cosine fade-out. Each file is level-matched by integrated loudness (EBU R128, ffmpeg `ebur128`) to a target taken from measured vanilla animal sounds (measured only, nothing copied):

| Event | Target | Vanilla references measured |
|---|---|---|
| ambient | -26 LUFS | goat idle -18.5, horse idle -27.3, fox idle -28.3, sheep say -30.1 |
| alarm | -20 LUFS | goat hurt -21.0, fox hurt -19.1 |
| hurt | -21 LUFS | goat hurt -21.0 |
| death | -22 LUFS | goat death -19.9 |
| calf | -25 LUFS | between ambient and hurt |
| step | -28 LUFS | sheep step -22.7, llama step -24.7, camel step -25.9, goat step -35.8 |

The peak is limited to -1 dBFS, so the snorts end 0.9-2.1 dB under their target. In game the entity also scales the volume, to 0.8 for adults and 0.7 for calves, and steps to 0.15 or 0.1.

The generator script and the review spectrograms are intentionally kept outside the repository.

**Limits.** The author of these files could not listen to them. They were checked only by measurement (loudness, peak, spectral centroid, spectrograms for clicks and clean endings). They need a human ear: whether they read as "deer" and sit well next to vanilla animals is **not verified**.

## Shipped files

Path prefix: `src/main/resources/assets/jonacraft_wildlife/sounds/entity/deer/`. Kind is "synthesized" for every file.

| File | Event | What it is | Length | Peak | LUFS | Size |
|---|---|---|---|---|---|---|
| ambient1.ogg | entity.deer.ambient | soft nasal contact grunt, 150 -> 120 Hz | 0.39 s | -11.7 dBFS | -26.0 | 5975 B |
| ambient2.ogg | entity.deer.ambient | short nasal mew, 330-360 -> 250 Hz | 0.51 s | -14.3 dBFS | -26.0 | 6296 B |
| ambient3.ogg | entity.deer.ambient | double grunt | 0.56 s | -11.1 dBFS | -26.1 | 6748 B |
| alarm1.ogg | entity.deer.alarm | single nasal snort (blow) | 0.52 s | -1.1 dBFS | -21.6 | 7670 B |
| alarm2.ogg | entity.deer.alarm | short + long snort | 0.65 s | -1.2 dBFS | -20.9 | 8819 B |
| alarm3.ogg | entity.deer.alarm | rough alarm bark, 290 -> 180 Hz | 0.31 s | -1.0 dBFS | -22.1 | 5721 B |
| hurt1.ogg | entity.deer.hurt | strained bleat, 470-560 -> 400 Hz | 0.33 s | -6.3 dBFS | -20.9 | 5427 B |
| hurt2.ogg | entity.deer.hurt | strained bleat, 520-600 -> 450 Hz | 0.29 s | -7.5 dBFS | -21.0 | 5153 B |
| hurt3.ogg | entity.deer.hurt | strained bleat, 430-520 -> 360 Hz | 0.37 s | -8.0 dBFS | -21.0 | 5674 B |
| death1.ogg | entity.deer.death | long falling bleat with slight vibrato | 0.82 s | -10.0 dBFS | -22.0 | 8662 B |
| death2.ogg | entity.deer.death | falling bleat, last breath out | 0.92 s | -8.2 dBFS | -22.0 | 9944 B |
| calf1.ogg | entity.deer.calf (also calf hurt) | high fawn bleat, 820-900 -> 700 Hz | 0.35 s | -15.3 dBFS | -25.0 | 5614 B |
| calf2.ogg | entity.deer.calf (also calf hurt) | high fawn bleat, 760-880 -> 640 Hz | 0.41 s | -15.1 dBFS | -25.0 | 6082 B |
| calf3.ogg | entity.deer.calf (also calf hurt) | short peep, 900-960 -> 780 Hz | 0.29 s | -13.7 dBFS | -24.9 | 5253 B |
| step1.ogg | entity.deer.step | hoof on soil | 0.16 s | -6.0 dBFS | -28.0 | 4589 B |
| step2.ogg | entity.deer.step | hoof on soil | 0.15 s | -6.4 dBFS | -28.0 | 4544 B |
| step3.ogg | entity.deer.step | hoof on soil | 0.17 s | -6.9 dBFS | -28.0 | 4712 B |
| step4.ogg | entity.deer.step | hoof on soil | 0.15 s | -6.8 dBFS | -28.0 | 4555 B |

**Category.** The sounds play in the NEUTRAL category ("Friendly Creatures"), like every vanilla animal. The atmosphere mod's `volume.animals` slider only scales that mod's own emitter playback, not entity sounds, so it does not cover these.
