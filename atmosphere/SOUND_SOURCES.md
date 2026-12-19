# Sound sources and provenance - JonaCraft Atmosphere

Every `.ogg` shipped in `src/main/resources/assets/jonacraft_atmosphere/sounds/` is listed here. Two kinds exist:

- **Synthesized**: generated from scratch by a Python/numpy script written for JonaCraft (random noise, oscillators, envelopes, FFT filters). No recording, sample or third-party sound is involved; nothing is derived from Minecraft's own sounds. These files are original JonaCraft work under the repository's MIT licence.
- **Field recording**: a short excerpt of a recording that its Wikimedia Commons file page states to be **Public domain** (works of the U.S. National Park Service / U.S. Fish and Wildlife Service, or released by the author) or **CC0**. Only these two statuses were accepted; licences were read per file from the Commons API (`extmetadata.LicenseShortName`, `Artist`, `Credit`). Date accessed for all sources: **2026-12-18**.

Processing of the songbird, owl, raven and woodpecker excerpts (the same chain for all): decode with ffmpeg to mono 44.1 kHz, cut the stated time range to one compact phrase, steep zero-phase band-pass tightly around the call (removes rumble, wind, hiss and most background, and softens the top end), a strong downward expander (background between notes pushed far down), 20-30 ms fade-in and 120-250 ms fade-out, level-matching by integrated loudness (songbirds -24, owl -26, raven and woodpecker -27 LUFS), encode as OGG Vorbis (libvorbis, quality 3). No pitch shifting, no mixing with other material.

All files are 44.1 kHz OGG Vorbis; the two `*_loop` beds are stereo (non-positional), everything else is mono (positional). The loops are closed with a long equal-power crossfade (4-5 s) of the material following the loop end into the loop start.

**Wind and leaves.** The wind beds are a synthesized murmur (noise shaped in the short-time spectrum by slowly wandering resonant bands, low-frequency weighted, gentle gusts with pauses) with a little low-passed air from the CC0 recording *Leaves falling from the trees during autumn in the forest*. Rustle gusts, litter scuttles and leaf-litter crunches are granular arrangements of real leaf-contact grains cut from that recording; leaf falls are single real leaf landings. The stretch after 58 s of that recording is about 6 dB louder with a steady band around 400 Hz of unknown origin; it is only used high-passed (900 Hz or higher) as a source of short leaf-contact grains, never for the beds.

The generator, the downloaded originals and the review spectrograms are intentionally kept outside the repository. Limits: the author of these files could not listen to them; excerpts were chosen from signal analysis (event detection, spectrograms) only, so an excerpt may still contain a faint background sound that needs a human ear to notice.

## Sources

| Original file (Wikimedia Commons) | Author / agency | Licence stated on the file page | Credit / origin |
|---|---|---|---|
| [Hermit Thrush Yosemite National Park.ogg](https://commons.wikimedia.org/wiki/File:Hermit_Thrush_Yosemite_National_Park.ogg) | National Park Service | Public domain | NPS, Explore Natural Sounds: Hermit Thrush |
| [Yellowstone sound library - American Robin - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_American_Robin_-_001.mp3) | NPS & MSU Acoustic Atlas / Jennifer Jerrett | Public domain | https://www.nps.gov/yell/learn/photosmultimedia/sounds-americanrobins.htm |
| [Yellowstone sound library - Lazuli Bunting - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_Lazuli_Bunting_-_001.mp3) | NPS & MSU Acoustic Atlas / Jennifer Jerrett | Public domain | https://www.nps.gov/yell/learn/photosmultimedia/lazulibunting.htm |
| [White-breasted Nuthatch.ogg](https://commons.wikimedia.org/wiki/File:White-breasted_Nuthatch.ogg) | G. McGrane | Public domain | own work, released by the author |
| [Black-capped Chickadee 201947598.wav](https://commons.wikimedia.org/wiki/File:Black-capped_Chickadee_201947598.wav) | *ngoomie | CC0 | own work |
| [Waidachswald Oberschefflenz Abend 20250616 2005.ogg](https://commons.wikimedia.org/wiki/File:Waidachswald_Oberschefflenz_Abend_20250616_2005.ogg) | Evillan | CC0 | own work |
| [Barred Owl, Yellowstone National Park.oga](https://commons.wikimedia.org/wiki/File:Barred_Owl,_Yellowstone_National_Park.oga) | National Park Service | Public domain | NPS, Explore Natural Sounds |
| [Yellowstone sound library - Common Raven - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_Common_Raven_-_001.mp3) | NPS / David Restivo | Public domain | https://www.nps.gov/yell/learn/photosmultimedia/sounds-raven.htm |
| [Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav) | Wilfredo Rodríguez (Wilfredor) | CC0 | own work |
| [Woodpecker tapping.ogg](https://commons.wikimedia.org/wiki/File:Woodpecker_tapping.ogg) | U.S. Fish and Wildlife Service | Public domain | USFWS |

## Shipped files

| File | Kind | Source and processing | Length | Peak | Size |
|---|---|---|---:|---:|---:|
| `ambient/maple_wood_loop.ogg` | Synthesis + field-recording texture | mostly synthesized soft wind murmur (noise shaped by three slowly wandering resonant bands 140-1400 Hz, low-frequency weighted, low-pass about 2 kHz, gentle 8 s gusts with pauses over a quiet floor); the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [9.0-54.0 s, band 150-1500 Hz] is mixed in at -10 dB as low organic texture only (no leaf detail); 40 s loop closed with a 5 s equal-power crossfade; level-matched to -37 LUFS | 40.00 s | -18.2 dBFS | 496311 B |
| `ambient/old_growth_redwood_loop.ogg` | Synthesis + field-recording texture | mostly synthesized deep, distant wind murmur (three slowly wandering resonant bands 90-850 Hz, low-pass about 1.3 kHz, slow 11 s swells with pauses over a quiet floor); the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [12.0-61.0 s, time-reversed, band 150-1000 Hz] is mixed in at -11 dB as low texture; 44 s loop closed with a 5 s equal-power crossfade; level-matched to -37 LUFS | 44.00 s | -19.5 dBFS | 537406 B |
| `ambient/maple_wood_mood1.ogg` | Synthesized | three noise bands (90-380 Hz, 0.3-1.1 kHz, 1.5-5 kHz) with offset swell envelopes | 5.50 s | -8.2 dBFS | 44461 B |
| `ambient/maple_wood_mood2.ogg` | Synthesized | three noise bands (90-380 Hz, 0.3-1.1 kHz, 1.5-5 kHz) with offset swell envelopes | 6.50 s | -7.9 dBFS | 52109 B |
| `ambient/old_growth_redwood_mood1.ogg` | Synthesized | three low noise bands (38-150 Hz, 120-420 Hz, 350-950 Hz) with offset swell envelopes | 6.50 s | -8.2 dBFS | 50681 B |
| `ambient/old_growth_redwood_mood2.ogg` | Synthesized | three low noise bands (38-150 Hz, 120-420 Hz, 350-950 Hz) with offset swell envelopes | 7.50 s | -8.0 dBFS | 58250 B |
| `emitter/leaf_rustle1.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), arranged granularly along one short gust (about 70 onsets/s at the peak, random size and level), with a faint synthesized low whoosh; shortened and softened; level-matched to -32 LUFS | 2.20 s | -9.2 dBFS | 20447 B |
| `emitter/leaf_rustle2.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), arranged granularly along one short gust (about 70 onsets/s at the peak, random size and level), with a faint synthesized low whoosh; shortened and softened; level-matched to -32 LUFS | 2.60 s | -9.5 dBFS | 25566 B |
| `emitter/leaf_rustle3.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), arranged granularly along one short gust (about 70 onsets/s at the peak, random size and level), with a faint synthesized low whoosh; shortened and softened; level-matched to -32 LUFS | 1.90 s | -9.3 dBFS | 18810 B |
| `emitter/leaf_rustle4.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), arranged granularly along one short gust (about 70 onsets/s at the peak, random size and level), with a faint synthesized low whoosh; shortened and softened; level-matched to -32 LUFS | 2.40 s | -10.0 dBFS | 21186 B |
| `emitter/leaf_fall1.ogg` | Field recording | CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [16.62-17.37 s, mono, band 900-9000 Hz, fades]: one real leaf landing, shortened; level-matched to -36 LUFS | 0.75 s | -10.2 dBFS | 10112 B |
| `emitter/leaf_fall2.ogg` | Field recording | CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [19.05-19.80 s, mono, band 900-9000 Hz, fades]: one real leaf landing, shortened; level-matched to -36 LUFS | 0.75 s | -8.7 dBFS | 9869 B |
| `emitter/leaf_fall3.ogg` | Field recording | CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [30.70-31.45 s, mono, band 900-9000 Hz, fades]: one real leaf landing, shortened; level-matched to -36 LUFS | 0.77 s | -10.0 dBFS | 9604 B |
| `emitter/litter_scuttle1.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), arranged in two or three short bursts (synthetic arrangement, real material); level-matched to -33 LUFS | 0.66 s | -9.4 dBFS | 6695 B |
| `emitter/drip1.ogg` | Synthesized | 1-3 drops: rising sine 'bloop' with fast exponential decay plus a noise click, synthetic reverb | 1.66 s | -8.0 dBFS | 12805 B |
| `emitter/litter_scuttle2.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), arranged in two or three short bursts (synthetic arrangement, real material); level-matched to -33 LUFS | 0.59 s | -8.8 dBFS | 5559 B |
| `emitter/drip2.ogg` | Synthesized | 1-3 drops: rising sine 'bloop' with fast exponential decay plus a noise click, synthetic reverb | 1.62 s | -8.3 dBFS | 13640 B |
| `emitter/litter_scuttle3.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), arranged in two or three short bursts (synthetic arrangement, real material); level-matched to -33 LUFS | 0.53 s | -9.7 dBFS | 6134 B |
| `emitter/drip3.ogg` | Synthesized | 1-3 drops: rising sine 'bloop' with fast exponential decay plus a noise click, synthetic reverb | 1.26 s | -8.3 dBFS | 10619 B |
| `emitter/litter_scuttle4.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), arranged in two or three short bursts (synthetic arrangement, real material); level-matched to -33 LUFS | 0.60 s | -12.2 dBFS | 6297 B |
| `emitter/drip4.ogg` | Synthesized | 1-3 drops: rising sine 'bloop' with fast exponential decay plus a noise click, synthetic reverb | 1.81 s | -7.9 dBFS | 14076 B |
| `emitter/trunk_creak1.ogg` | Synthesized | stick-slip pulse train with gliding irregular rate through four wood resonances, low groan noise, synthetic reverb | 3.47 s | -9.1 dBFS | 33484 B |
| `emitter/trunk_creak2.ogg` | Synthesized | stick-slip pulse train with gliding irregular rate through four wood resonances, low groan noise, synthetic reverb | 3.54 s | -9.1 dBFS | 34087 B |
| `emitter/trunk_creak3.ogg` | Synthesized | stick-slip pulse train with gliding irregular rate through four wood resonances, low groan noise, synthetic reverb | 3.19 s | -9.2 dBFS | 31498 B |
| `emitter/water_trickle1.ogg` | Synthesized | dense random stream of small drop 'bloops' over 0.7-5 kHz water noise | 4.00 s | -8.2 dBFS | 36863 B |
| `emitter/water_trickle2.ogg` | Synthesized | dense random stream of small drop 'bloops' over 0.7-5 kHz water noise | 4.60 s | -8.8 dBFS | 41941 B |
| `emitter/water_trickle3.ogg` | Synthesized | dense random stream of small drop 'bloops' over 0.7-5 kHz water noise | 3.60 s | -9.1 dBFS | 33709 B |
| `block/leaf_litter/crunch1.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), densely overlapped into one short crunch (synthetic arrangement, real material); brightness and level matched to vanilla leaf block sounds (-31 LUFS) | 0.16 s | -11.5 dBFS | 4871 B |
| `block/leaf_litter/crunch2.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), densely overlapped into one short crunch (synthetic arrangement, real material); brightness and level matched to vanilla leaf block sounds (-31 LUFS) | 0.20 s | -13.2 dBFS | 5406 B |
| `block/leaf_litter/crunch3.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), densely overlapped into one short crunch (synthetic arrangement, real material); brightness and level matched to vanilla leaf block sounds (-31 LUFS) | 0.23 s | -13.6 dBFS | 5420 B |
| `block/leaf_litter/crunch4.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), densely overlapped into one short crunch (synthetic arrangement, real material); brightness and level matched to vanilla leaf block sounds (-31 LUFS) | 0.18 s | -13.5 dBFS | 4887 B |
| `emitter/songbird1.ogg` | Field recording | [Hermit Thrush Yosemite National Park.ogg](https://commons.wikimedia.org/wiki/File:Hermit_Thrush_Yosemite_National_Park.ogg), National Park Service, Public domain; excerpt 1.10-2.48 s, band-pass 1800-6500 Hz; compact stylised cut, level-matched to -24 LUFS | 1.38 s | -16.5 dBFS | 11407 B |
| `emitter/songbird2.ogg` | Field recording | [Hermit Thrush Yosemite National Park.ogg](https://commons.wikimedia.org/wiki/File:Hermit_Thrush_Yosemite_National_Park.ogg), National Park Service, Public domain; excerpt 4.84-6.32 s, band-pass 1800-6500 Hz; compact stylised cut, level-matched to -24 LUFS | 1.48 s | -14.6 dBFS | 12201 B |
| `emitter/songbird3.ogg` | Field recording | [Yellowstone sound library - American Robin - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_American_Robin_-_001.mp3), NPS & MSU Acoustic Atlas / Jennifer Jerrett, Public domain; excerpt 7.94-9.50 s, band-pass 1700-6000 Hz; compact stylised cut, level-matched to -24 LUFS | 1.56 s | -10.7 dBFS | 15571 B |
| `emitter/songbird4.ogg` | Field recording | [Yellowstone sound library - American Robin - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_American_Robin_-_001.mp3), NPS & MSU Acoustic Atlas / Jennifer Jerrett, Public domain; excerpt 18.16-19.80 s, band-pass 1700-6000 Hz; compact stylised cut, level-matched to -24 LUFS | 1.64 s | -10.5 dBFS | 16240 B |
| `emitter/songbird5.ogg` | Field recording | [Yellowstone sound library - American Robin - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_American_Robin_-_001.mp3), NPS & MSU Acoustic Atlas / Jennifer Jerrett, Public domain; excerpt 20.44-22.00 s, band-pass 1700-6000 Hz; compact stylised cut, level-matched to -24 LUFS | 1.56 s | -9.8 dBFS | 15547 B |
| `emitter/songbird6.ogg` | Field recording | [Yellowstone sound library - American Robin - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_American_Robin_-_001.mp3), NPS & MSU Acoustic Atlas / Jennifer Jerrett, Public domain; excerpt 29.22-30.32 s, band-pass 1700-6000 Hz; compact stylised cut, level-matched to -24 LUFS | 1.10 s | -11.9 dBFS | 12010 B |
| `emitter/songbird7.ogg` | Field recording | [Yellowstone sound library - Lazuli Bunting - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_Lazuli_Bunting_-_001.mp3), NPS & MSU Acoustic Atlas / Jennifer Jerrett, Public domain; excerpt 1.74-3.50 s, band-pass 2500-7000 Hz; compact stylised cut, level-matched to -24 LUFS | 1.76 s | -12.3 dBFS | 14946 B |
| `emitter/songbird8.ogg` | Field recording | [Yellowstone sound library - Lazuli Bunting - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_Lazuli_Bunting_-_001.mp3), NPS & MSU Acoustic Atlas / Jennifer Jerrett, Public domain; excerpt 9.20-11.00 s, band-pass 2500-7000 Hz; compact stylised cut, level-matched to -24 LUFS | 1.80 s | -12.7 dBFS | 14950 B |
| `emitter/songbird9.ogg` | Field recording | [White-breasted Nuthatch.ogg](https://commons.wikimedia.org/wiki/File:White-breasted_Nuthatch.ogg), G. McGrane, Public domain; excerpt 21.66-23.40 s, band-pass 1400-5000 Hz; compact stylised cut, level-matched to -24 LUFS | 1.74 s | -15.0 dBFS | 15548 B |
| `emitter/songbird10.ogg` | Field recording | [White-breasted Nuthatch.ogg](https://commons.wikimedia.org/wiki/File:White-breasted_Nuthatch.ogg), G. McGrane, Public domain; excerpt 30.98-32.86 s, band-pass 1400-5000 Hz; compact stylised cut, level-matched to -24 LUFS | 1.88 s | -15.7 dBFS | 16281 B |
| `emitter/songbird11.ogg` | Field recording | [Black-capped Chickadee 201947598.wav](https://commons.wikimedia.org/wiki/File:Black-capped_Chickadee_201947598.wav), *ngoomie, CC0; excerpt 0.18-1.30 s, band-pass 2500-7000 Hz; compact stylised cut, level-matched to -24 LUFS | 1.12 s | -8.6 dBFS | 11952 B |
| `emitter/songbird12.ogg` | Field recording | [Black-capped Chickadee 201947598.wav](https://commons.wikimedia.org/wiki/File:Black-capped_Chickadee_201947598.wav), *ngoomie, CC0; excerpt 6.36-7.22 s, band-pass 2500-7000 Hz; compact stylised cut, level-matched to -25 LUFS | 0.86 s | -7.9 dBFS | 10187 B |
| `emitter/songbird13.ogg` | Field recording | [Waidachswald Oberschefflenz Abend 20250616 2005.ogg](https://commons.wikimedia.org/wiki/File:Waidachswald_Oberschefflenz_Abend_20250616_2005.ogg), Evillan, CC0; excerpt 21.52-23.30 s, band-pass 1800-6500 Hz; compact stylised cut, level-matched to -24 LUFS | 1.78 s | -9.4 dBFS | 15164 B |
| `emitter/songbird14.ogg` | Field recording | [Waidachswald Oberschefflenz Abend 20250616 2005.ogg](https://commons.wikimedia.org/wiki/File:Waidachswald_Oberschefflenz_Abend_20250616_2005.ogg), Evillan, CC0; excerpt 46.02-47.80 s, band-pass 1800-6500 Hz; compact stylised cut, level-matched to -24 LUFS | 1.78 s | -10.9 dBFS | 15220 B |
| `emitter/owl1.ogg` | Field recording | [Barred Owl, Yellowstone National Park.oga](https://commons.wikimedia.org/wiki/File:Barred_Owl,_Yellowstone_National_Park.oga), National Park Service, Public domain; excerpt 0.30-3.00 s, band-pass 300-1800 Hz; compact stylised cut, level-matched to -26 LUFS | 2.70 s | -12.0 dBFS | 19852 B |
| `emitter/owl2.ogg` | Field recording | [Barred Owl, Yellowstone National Park.oga](https://commons.wikimedia.org/wiki/File:Barred_Owl,_Yellowstone_National_Park.oga), National Park Service, Public domain; excerpt 1.76-4.60 s, band-pass 300-1800 Hz; compact stylised cut, level-matched to -26 LUFS | 2.84 s | -12.8 dBFS | 20582 B |
| `emitter/owl3.ogg` | Synthesized | soft sine hoots (about 300-365 Hz, weak harmonics, breath noise, vibrato), low-passed, synthetic reverb | 4.63 s | -9.0 dBFS | 29664 B |
| `emitter/raven1.ogg` | Field recording | [Yellowstone sound library - Common Raven - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_Common_Raven_-_001.mp3), NPS / David Restivo, Public domain; excerpt 3.80-5.50 s, band-pass 450-4500 Hz; compact stylised cut, level-matched to -27 LUFS | 1.70 s | -11.9 dBFS | 16238 B |
| `emitter/raven2.ogg` | Field recording | [Yellowstone sound library - Common Raven - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_Common_Raven_-_001.mp3), NPS / David Restivo, Public domain; excerpt 6.50-7.78 s, band-pass 450-4500 Hz; compact stylised cut, level-matched to -27 LUFS | 1.28 s | -10.9 dBFS | 13166 B |
| `emitter/raven3.ogg` | Field recording | [Yellowstone sound library - Common Raven - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_Common_Raven_-_001.mp3), NPS / David Restivo, Public domain; excerpt 7.86-8.86 s, band-pass 450-4500 Hz; compact stylised cut, level-matched to -27 LUFS | 1.00 s | -9.9 dBFS | 11306 B |
| `emitter/woodpecker1.ogg` | Field recording | [Woodpecker tapping.ogg](https://commons.wikimedia.org/wiki/File:Woodpecker_tapping.ogg), U.S. Fish and Wildlife Service, Public domain; excerpt 8.56-10.44 s, band-pass 350-5000 Hz; compact stylised cut, level-matched to -28 LUFS | 1.88 s | -8.1 dBFS | 17865 B |
| `emitter/woodpecker2.ogg` | Field recording | [Woodpecker tapping.ogg](https://commons.wikimedia.org/wiki/File:Woodpecker_tapping.ogg), U.S. Fish and Wildlife Service, Public domain; excerpt 20.94-22.00 s, band-pass 350-5000 Hz; compact stylised cut, level-matched to -27 LUFS | 1.06 s | -8.4 dBFS | 11371 B |
| `emitter/woodpecker3.ogg` | Synthesized | 13-19 strikes at 17-22 Hz, each a sum of damped wood resonances plus a noise click, synthetic reverb | 2.60 s | -8.2 dBFS | 21478 B |
| `emitter/woodpecker4.ogg` | Synthesized | as woodpecker3, low-passed to 1.7 kHz with a longer reverb (far away) | 2.93 s | -10.3 dBFS | 20346 B |
| `emitter/leaf_fall4.ogg` | Field recording | CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [35.56-36.31 s, mono, band 900-9000 Hz, fades]: one real leaf landing, shortened; level-matched to -36 LUFS | 0.75 s | -8.9 dBFS | 9672 B |

Total: 56 files, 2051567 bytes.

## Loop seam measurements (decoded OGG)

| File | RMS first 50 ms | RMS last 50 ms | Difference | Wrap-around sample jump / typical sample step |
|---|---:|---:|---:|---:|
| `ambient/maple_wood_loop.ogg` | -41.05 dBFS | -40.78 dBFS | 0.27 dB | 1.28 |
| `ambient/old_growth_redwood_loop.ogg` | -34.89 dBFS | -37.32 dBFS | 2.44 dB | 3.2 |

## Loudness and brightness against vanilla Minecraft (third pass)

After an in-game listening test the wind was too loud and everything too realistic for Minecraft's sound world. Vanilla sound files from the local assets cache were therefore **measured only** (decoded read-only with ffmpeg; nothing was copied, resampled or mixed into these files) and our files were rebuilt towards them: the wind beds as a quiet, dark, mostly synthesized murmur at the level of vanilla's ambient loops; leaf sounds shorter, softer and as bright as vanilla leaf blocks; bird, owl, raven and woodpecker excerpts shorter, more tightly band-passed and gated, and quieter.

Integrated loudness (EBU R128, files shorter than 3 s looped for the measurement), median per group; centroid and the share of energy above 4 kHz in 0.1-12 kHz. 'Before' is the second pass. In-game level also depends on `volume` in `sounds.json`, on distance and on the sliders.

| Vanilla reference group | Files | LUFS | Centroid | > 4 kHz |
|---|---:|---:|---:|---:|
| ambient loops (nether x5, underwater) | 6 | -40.0 | 278 Hz | 0.00 |
| weather rain | 8 | -25.2 | 2566 Hz | 0.22 |
| cave mood | 23 | -21.5 | 374 Hz | 0.00 |
| block cherry_leaves step | 5 | -30.4 | 5841 Hz | 0.71 |
| block cherry_leaves break | 5 | -33.2 | 5290 Hz | 0.62 |
| block azalea_leaves step | 5 | -32.1 | 5862 Hz | 0.69 |
| step grass | 6 | -38.5 | 7607 Hz | 0.89 |
| dig grass | 4 | -22.5 | 2875 Hz | 0.28 |
| block moss step | 6 | -35.3 | 4276 Hz | 0.51 |
| liquid water | 1 | -43.0 | 1890 Hz | 0.10 |
| mob parrot idle | 6 | -20.5 | 2165 Hz | 0.00 |
| mob wolf bark | 3 | -16.1 | 718 Hz | 0.00 |
| mob fox idle | 6 | -36.8 | 3012 Hz | 0.28 |
| mob chicken say | 3 | -27.2 | 821 Hz | 0.00 |
| mob bat idle | 4 | -5.8 | 6740 Hz | 1.00 |

| Our group | Compared with vanilla | LUFS before | LUFS after | Centroid before | Centroid after | > 4 kHz after |
|---|---|---:|---:|---:|---:|---:|
| `ambient/maple_wood_loop` | ambient loops | -30.1 | -37.2 | 749 Hz | 250 Hz | 0.00 |
| `ambient/maple_wood_mood` | (unchanged, unused) | -23.0 | -23.0 | 489 Hz | 489 Hz | 0.01 |
| `ambient/old_growth_redwood_loop` | ambient loops | -27.8 | -37.0 | 387 Hz | 203 Hz | 0.00 |
| `ambient/old_growth_redwood_mood` | (unchanged, unused) | -23.8 | -23.8 | 287 Hz | 287 Hz | 0.00 |
| `block/leaf_litter/crunch` | cherry_leaves step | -24.6 | -31.0 | 2566 Hz | 5056 Hz | 0.62 |
| `emitter/drip` | liquid water (unchanged file, volume lowered to 0.4) | -25.5 | -25.5 | 1297 Hz | 1297 Hz | 0.00 |
| `emitter/leaf_fall` | grass / moss step | -38.6 | -39.0 | 3812 Hz | 4299 Hz | 0.53 |
| `emitter/leaf_rustle` | cherry_leaves step | -30.1 | -35.3 | 1911 Hz | 3861 Hz | 0.41 |
| `emitter/litter_scuttle` | cherry_leaves break | -31.1 | -34.5 | 2956 Hz | 4769 Hz | 0.53 |
| `emitter/owl` | parrot idle / chicken | -22.1 | -26.0 | 595 Hz | 595 Hz | 0.00 |
| `emitter/raven` | parrot idle / chicken | -25.3 | -27.1 | 1273 Hz | 1263 Hz | 0.01 |
| `emitter/songbird` | parrot idle | -20.0 | -24.0 | 2934 Hz | 2926 Hz | 0.02 |
| `emitter/trunk_creak` | (unchanged) | -32.6 | -32.6 | 917 Hz | 917 Hz | 0.00 |
| `emitter/water_trickle` | liquid water (unchanged file, volume lowered to 0.3) | -26.3 | -26.3 | 2152 Hz | 2152 Hz | 0.07 |
| `emitter/woodpecker` | parrot idle | -25.9 | -26.2 | 1283 Hz | 1237 Hz | 0.01 |

## Second pass, for the record

The first purely synthesized wind and leaf sounds were spectrally close to white noise (spectral flatness 0.84-0.88, centroid about 4 kHz; white noise 1.0, the CC0 forest recording 0.15-0.21 and 750-970 Hz). The second pass brought the beds to 0.13 / 0.005 and the rustle to 0.34-0.49 by building on the CC0 recording; the third pass above keeps that material but makes it quieter, darker and more stylised.


## Downloaded but not used, and rejected

Downloaded (Public domain / CC0 on their Commons pages) but not shipped because the content was too noisy, too quiet or unclear without listening: `Woodpecker.ogg` (Rolypolyman), `Geräuschkulisse Liesner Wald, Stadtlohn-Büren 01/02.ogg` (Tetzemann), `Yellowstone sound library - Mountain Bluebird - 001.mp3`, `Yellowstone sound library - Ruffed Grouse - 001.mp3`, `Northern Flicker Yosemite National Park.ogg`, `Red breasted Nuthatch Yosemite National Park.ogg`, `American Robin Yellowstone National Park.ogg`, `Carolina Chickadee.ogg` (G. McGrane).

Not downloaded: `Light Rain Distant Thunder July 5th 2016.wav` (tagged CC0 on Commons but imported from freesound.org, a source excluded by the project rules); `Forest track*.ogg`, `Drip coffee maker dripping.ogg` and `Uneasy rustling ambience.ogg` (Public domain via pdsounds.org; unsuitable or unclear content). A second search (wind in trees, rustling leaves, aspen, walking on leaves, footsteps) found no further CC0/public-domain nature recording. Search results under CC BY, CC BY-SA or any other licence were never considered.

## Highlands nature sounds (synthesized, generator in the repository)

Streams, waterfalls, mountain wind, crickets and grasshoppers are **synthesized** from seeded random numbers by `tools/nature_sounds.py` (numpy only). No recording, sample or third-party sound and nothing from Minecraft is involved; original JonaCraft work under the repository's MIT licence. Unlike the older files above, this generator is committed: `python3 atmosphere/tools/nature_sounds.py generate` rewrites all ten files deterministically, `... check` prints the table below (needs numpy and an ffmpeg with libvorbis). The self-test fails if a file of these events is not named in the generator.

**Nobody has listened to these files.** Everything below comes from measurements and from looking at spectrograms; whether they sound pleasant, natural or annoying needs a human ear.

Recipes, in short:

- `loop/stream_babble.ogg`: a low, slowly breathing noise bed (pink-ish, 150 Hz - 2 kHz) plus three layers of decaying "bubble" sines with a small upward chirp (median 450 / 750 / 1100 Hz, densities modulated by slow LFOs).
- `loop/stream_rush.ogg`: dense low-weighted noise (most energy 100-900 Hz) with a slow amplitude swell and a thin layer of fast, small bubbles on top.
- `ambient/mountain_wind_loop.ogg`: stereo; noise shaped frame by frame (overlap-add) by a gust envelope with pauses, plus a faint howl (two wandering resonant bands at 300-600 Hz); the right channel follows the gusts 0.28 s later for width.
- `emitter/cricket1.ogg` - `emitter/cricket4.ogg`: 2-3 chirps of 3-4 pulses of a pure tone (carriers 3990 / 4167 / 4343 / 4490 Hz measured), soft pulse edges, band-passed 1.5-7 kHz, dry.
- `emitter/grasshopper1.ogg` - `emitter/grasshopper3.ogg`: a swelling train of 12-20 ms noise bursts at 18-30 per second, band-passed 3-7.5 kHz, dry.

The three loops are built circularly (all filtering in the FFT domain on the whole period, events wrap around the end), so they repeat without a seam and without a crossfade. Positional sounds are mono; the wind bed is stereo and non-positional. 44.1 kHz, OGG Vorbis quality 3. Loudness was set with ffmpeg `ebur128` (short files measured looped), with a sample-peak ceiling of -1 dBFS.

Measured on the decoded OGG files (seam: the jump across the loop point divided by the median sample-to-sample step inside the file; about 1-3 means the wrap is indistinguishable from any other sample step, a click would be 50+):

| File | Ch | Length | Peak | RMS | LUFS | Centroid | > 4 kHz | Seam | Size |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `loop/stream_babble.ogg` | 1 | 12.00 s | -16.3 dBFS | -35.0 dBFS | -32.2 | 713 Hz | 0.00 | 1.83 | 90 KB |
| `loop/stream_rush.ogg` | 1 | 10.00 s | -18.6 dBFS | -31.6 dBFS | -29.2 | 578 Hz | 0.00 | 1.70 | 79 KB |
| `ambient/mountain_wind_loop.ogg` | 2 | 40.00 s | -17.0 dBFS | -33.8 dBFS | -32.1 | 332 Hz | 0.00 | 2.51 | 455 KB |
| `emitter/cricket1.ogg` | 1 | 1.25 s | -19.3 dBFS | -39.7 dBFS | -32.3 | 4020 Hz | 0.54 | - | 5 KB |
| `emitter/cricket2.ogg` | 1 | 1.92 s | -18.7 dBFS | -39.8 dBFS | -32.2 | 4190 Hz | 1.00 | - | 6 KB |
| `emitter/cricket3.ogg` | 1 | 1.29 s | -20.5 dBFS | -39.7 dBFS | -32.3 | 4346 Hz | 1.00 | - | 6 KB |
| `emitter/cricket4.ogg` | 1 | 1.75 s | -19.3 dBFS | -39.2 dBFS | -32.3 | 4516 Hz | 1.00 | - | 7 KB |
| `emitter/grasshopper1.ogg` | 1 | 1.20 s | -16.9 dBFS | -41.1 dBFS | -34.4 | 6063 Hz | 0.77 | - | 9 KB |
| `emitter/grasshopper2.ogg` | 1 | 1.50 s | -18.0 dBFS | -41.2 dBFS | -34.3 | 6034 Hz | 0.80 | - | 12 KB |
| `emitter/grasshopper3.ogg` | 1 | 1.80 s | -20.0 dBFS | -41.2 dBFS | -34.4 | 6098 Hz | 0.78 | - | 16 KB |

Against vanilla (measured the same way on the 1.21.1 client assets; "played" = file loudness plus the playback volume in vanilla code or our `sounds.json`, at full in-game level and distance 0):

| Sound | File LUFS | Playback volume | Played, about |
|---|---:|---:|---:|
| vanilla `liquid/water` (block water ambient) | -43.0 | 0.75-1.0 | -44 |
| vanilla `ambient/underwater/underwater_ambience` | -41.3 | 0.65 | -45 |
| vanilla `ambient/weather/rain1` | -25.2 | about 0.2 | -39 |
| vanilla `ambient/cave/cave1` (mood one-shot) | -26.0 | not checked | -26 or lower |
| vanilla `mob/bee/loop1` | -21.7 | 0.6 | -26 |
| `loop/stream_babble.ogg` | -32.2 | 0.4 x voice level (sum of voices capped at 1.6) | -40 |
| `loop/stream_rush.ogg` | -29.2 | 0.5 x voice level | -35 |
| `ambient/mountain_wind_loop.ogg` | -32.1 | 0.5 x wind level | -38 |
| `emitter/cricket*.ogg` | -32.3 | 0.25 x 0.8 | -46 |
| `emitter/grasshopper*.ogg` | -34.4 | 0.25 x 0.8 | -48 |

So a nearby stream sits a little above vanilla's water ambience and below rain, a waterfall near rain level, the wind at full strength (only on exposed peaks) about at rain level, and insects well below everything else. Spectrograms were looked at for every file: babble shows separate bubble chirps between 300 and 1200 Hz over a soft bed, the rush is a steady low band, the wind shows gusts with pauses and a slowly drifting howl, no file shows a vertical line (click) at the loop point or a tone above 8 kHz.
