# Sound sources and provenance - JonaCraft Atmosphere

Every `.ogg` shipped in `src/main/resources/assets/jonacraft_atmosphere/sounds/` is listed here. Two kinds exist:

- **Synthesized**: generated from scratch by a Python/numpy script written for JonaCraft (random noise, oscillators, envelopes, FFT filters). No recording, sample or third-party sound is involved; nothing is derived from Minecraft's own sounds. These files are original JonaCraft work under the repository's MIT licence.
- **Field recording**: a short excerpt of a recording that its Wikimedia Commons file page states to be **Public domain** (works of the U.S. National Park Service / U.S. Fish and Wildlife Service, or released by the author) or **CC0**. Only these two statuses were accepted; licences were read per file from the Commons API (`extmetadata.LicenseShortName`, `Artist`, `Credit`). Date accessed for all sources: **2026-12-18**.

Processing of the songbird, owl, raven and woodpecker excerpts (the same chain for all): decode with ffmpeg to mono 44.1 kHz, cut the stated time range, zero-phase band-pass to the stated band (removes rumble, wind and most background), a soft downward expander (reduces the background between notes), 20-40 ms fade-in and 150-300 ms fade-out, peak normalisation to about -7.5 dBFS, encode as OGG Vorbis (libvorbis, quality 3). No pitch shifting, no mixing with other material.

All files are 44.1 kHz OGG Vorbis; the two `*_loop` beds are stereo (non-positional), everything else is mono (positional). The loops are closed with a long equal-power crossfade (4-5 s) of the material following the loop end into the loop start.

**Second pass (wind and leaves).** The first, purely synthesized wind beds and leaf sounds were judged to sound like white noise and were replaced. The wind beds, rustle gusts, leaf falls, litter scuttles and leaf-litter crunches are now built on the CC0 recording *Leaves falling from the trees during autumn in the forest* (real forest air and real leaf contacts), combined where stated with a new synthesized wind (noise shaped in the short-time spectrum by slowly wandering resonant bands, low-frequency weighted, gusts with quiet gaps) and with granular arrangements of real leaf-contact grains cut from the same recording. The stretch after 58 s of that recording is about 6 dB louder with a steady band around 400 Hz of unknown origin; it is only used high-passed (250 Hz or higher) for short one-shots and grains, never for the beds.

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
| `ambient/maple_wood_loop.ogg` | Field recording + synthesis | CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [9.0-53.0 s, both channels, high-pass 120 Hz] as the base; mixed with synthesized wind (noise shaped by three wandering resonant bands 180-2600 Hz, 1/f weighted, gusts with quiet gaps) at -2 dB and real leaf-contact grains from the same recording scattered along the gusts at -8 dB; 40 s loop closed with a 4 s equal-power crossfade | 40.00 s | -15.8 dBFS | 875234 B |
| `ambient/old_growth_redwood_loop.ogg` | Field recording + synthesis | synthesized deep wind (noise shaped by four wandering resonant bands 90-2000 Hz, low-frequency weighted, low-pass 2.6 kHz, slow 9 s swells with quiet gaps) mixed with CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [12.0-61.0 s, time-reversed, band 150-2500 Hz] at -4 dB as a natural floor; 44 s loop closed with a 5 s equal-power crossfade | 44.00 s | -16.2 dBFS | 593362 B |
| `ambient/maple_wood_mood1.ogg` | Synthesized | three noise bands (90-380 Hz, 0.3-1.1 kHz, 1.5-5 kHz) with offset swell envelopes | 5.50 s | -8.2 dBFS | 44461 B |
| `ambient/maple_wood_mood2.ogg` | Synthesized | three noise bands (90-380 Hz, 0.3-1.1 kHz, 1.5-5 kHz) with offset swell envelopes | 6.50 s | -7.9 dBFS | 52109 B |
| `ambient/old_growth_redwood_mood1.ogg` | Synthesized | three low noise bands (38-150 Hz, 120-420 Hz, 350-950 Hz) with offset swell envelopes | 6.50 s | -8.2 dBFS | 50681 B |
| `ambient/old_growth_redwood_mood2.ogg` | Synthesized | three low noise bands (38-150 Hz, 120-420 Hz, 350-950 Hz) with offset swell envelopes | 7.50 s | -8.0 dBFS | 58250 B |
| `emitter/leaf_rustle1.ogg` | Field recording + synthesis | CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [5.6-9.0 s, mono, high-pass 250 Hz] shaped by a gust envelope, plus real leaf-contact grains from the same recording arranged granularly along the gust (about 55 onsets/s at the peak, random size and level) with a -4.5 dB/octave tilt, and a synthesized low whoosh (250-1600 Hz wandering bands) | 3.40 s | -7.5 dBFS | 37916 B |
| `emitter/leaf_rustle2.ogg` | Field recording + synthesis | CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [83.2-87.0 s, mono, high-pass 250 Hz] shaped by a gust envelope, plus real leaf-contact grains from the same recording arranged granularly along the gust (about 55 onsets/s at the peak, random size and level) with a -4.5 dB/octave tilt, and a synthesized low whoosh (250-1600 Hz wandering bands) | 3.80 s | -7.8 dBFS | 41339 B |
| `emitter/leaf_rustle3.ogg` | Field recording + synthesis | CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [104.2-107.8 s, mono, high-pass 250 Hz] shaped by a gust envelope, plus real leaf-contact grains from the same recording arranged granularly along the gust (about 55 onsets/s at the peak, random size and level) with a -4.5 dB/octave tilt, and a synthesized low whoosh (250-1600 Hz wandering bands) | 3.60 s | -7.0 dBFS | 38089 B |
| `emitter/leaf_rustle4.ogg` | Field recording + synthesis | CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [97.6-101.4 s, mono, high-pass 250 Hz] shaped by a gust envelope, plus real leaf-contact grains from the same recording arranged granularly along the gust (about 55 onsets/s at the peak, random size and level) with a -4.5 dB/octave tilt, and a synthesized low whoosh (250-1600 Hz wandering bands) | 3.80 s | -7.3 dBFS | 39186 B |
| `emitter/leaf_fall1.ogg` | Field recording | CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [16.49-17.79 s, mono, high-pass 600 Hz, fades]: one real leaf landing | 1.30 s | -7.8 dBFS | 14949 B |
| `emitter/leaf_fall2.ogg` | Field recording | CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [18.92-20.22 s, mono, high-pass 600 Hz, fades]: one real leaf landing | 1.30 s | -8.3 dBFS | 14782 B |
| `emitter/leaf_fall3.ogg` | Field recording | CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [30.57-31.87 s, mono, high-pass 600 Hz, fades]: one real leaf landing | 1.30 s | -7.4 dBFS | 14775 B |
| `emitter/litter_scuttle1.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), arranged in two or three short bursts (synthetic arrangement, real material) | 0.83 s | -7.9 dBFS | 8441 B |
| `emitter/drip1.ogg` | Synthesized | 1-3 drops: rising sine 'bloop' with fast exponential decay plus a noise click, synthetic reverb | 1.66 s | -8.0 dBFS | 12805 B |
| `emitter/litter_scuttle2.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), arranged in two or three short bursts (synthetic arrangement, real material) | 0.76 s | -7.5 dBFS | 7639 B |
| `emitter/drip2.ogg` | Synthesized | 1-3 drops: rising sine 'bloop' with fast exponential decay plus a noise click, synthetic reverb | 1.62 s | -8.3 dBFS | 13640 B |
| `emitter/litter_scuttle3.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), arranged in two or three short bursts (synthetic arrangement, real material) | 0.58 s | -8.2 dBFS | 6471 B |
| `emitter/drip3.ogg` | Synthesized | 1-3 drops: rising sine 'bloop' with fast exponential decay plus a noise click, synthetic reverb | 1.26 s | -8.3 dBFS | 10619 B |
| `emitter/litter_scuttle4.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), arranged in two or three short bursts (synthetic arrangement, real material) | 0.85 s | -7.7 dBFS | 8356 B |
| `emitter/drip4.ogg` | Synthesized | 1-3 drops: rising sine 'bloop' with fast exponential decay plus a noise click, synthetic reverb | 1.81 s | -7.9 dBFS | 14076 B |
| `emitter/trunk_creak1.ogg` | Synthesized | stick-slip pulse train with gliding irregular rate through four wood resonances, low groan noise, synthetic reverb | 3.47 s | -9.1 dBFS | 33484 B |
| `emitter/trunk_creak2.ogg` | Synthesized | stick-slip pulse train with gliding irregular rate through four wood resonances, low groan noise, synthetic reverb | 3.54 s | -9.1 dBFS | 34087 B |
| `emitter/trunk_creak3.ogg` | Synthesized | stick-slip pulse train with gliding irregular rate through four wood resonances, low groan noise, synthetic reverb | 3.19 s | -9.2 dBFS | 31498 B |
| `emitter/water_trickle1.ogg` | Synthesized | dense random stream of small drop 'bloops' over 0.7-5 kHz water noise | 4.00 s | -8.2 dBFS | 36863 B |
| `emitter/water_trickle2.ogg` | Synthesized | dense random stream of small drop 'bloops' over 0.7-5 kHz water noise | 4.60 s | -8.8 dBFS | 41941 B |
| `emitter/water_trickle3.ogg` | Synthesized | dense random stream of small drop 'bloops' over 0.7-5 kHz water noise | 3.60 s | -9.1 dBFS | 33709 B |
| `block/leaf_litter/crunch1.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), densely overlapped into one short crunch (synthetic arrangement, real material) | 0.17 s | -7.2 dBFS | 5271 B |
| `block/leaf_litter/crunch2.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), densely overlapped into one short crunch (synthetic arrangement, real material) | 0.21 s | -7.6 dBFS | 5163 B |
| `block/leaf_litter/crunch3.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), densely overlapped into one short crunch (synthetic arrangement, real material) | 0.25 s | -7.3 dBFS | 5841 B |
| `block/leaf_litter/crunch4.ogg` | Field-recording grains, arranged | real leaf-contact grains cut from the CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez), densely overlapped into one short crunch (synthetic arrangement, real material) | 0.21 s | -7.4 dBFS | 5088 B |
| `emitter/songbird1.ogg` | Field recording | [Hermit Thrush Yosemite National Park.ogg](https://commons.wikimedia.org/wiki/File:Hermit_Thrush_Yosemite_National_Park.ogg), National Park Service, Public domain; excerpt 1.08-2.52 s, band-pass 1500-9000 Hz | 1.44 s | -7.4 dBFS | 13126 B |
| `emitter/songbird2.ogg` | Field recording | [Hermit Thrush Yosemite National Park.ogg](https://commons.wikimedia.org/wiki/File:Hermit_Thrush_Yosemite_National_Park.ogg), National Park Service, Public domain; excerpt 4.82-6.36 s, band-pass 1500-9000 Hz | 1.54 s | -6.9 dBFS | 14255 B |
| `emitter/songbird3.ogg` | Field recording | [Yellowstone sound library - American Robin - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_American_Robin_-_001.mp3), NPS & MSU Acoustic Atlas / Jennifer Jerrett, Public domain; excerpt 7.92-9.52 s, band-pass 1400-8000 Hz | 1.60 s | -5.9 dBFS | 17032 B |
| `emitter/songbird4.ogg` | Field recording | [Yellowstone sound library - American Robin - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_American_Robin_-_001.mp3), NPS & MSU Acoustic Atlas / Jennifer Jerrett, Public domain; excerpt 18.14-19.82 s, band-pass 1400-8000 Hz | 1.68 s | -8.1 dBFS | 17752 B |
| `emitter/songbird5.ogg` | Field recording | [Yellowstone sound library - American Robin - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_American_Robin_-_001.mp3), NPS & MSU Acoustic Atlas / Jennifer Jerrett, Public domain; excerpt 20.42-23.16 s, band-pass 1400-8000 Hz | 2.74 s | -8.1 dBFS | 26397 B |
| `emitter/songbird6.ogg` | Field recording | [Yellowstone sound library - American Robin - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_American_Robin_-_001.mp3), NPS & MSU Acoustic Atlas / Jennifer Jerrett, Public domain; excerpt 29.20-30.34 s, band-pass 1400-8000 Hz | 1.14 s | -7.0 dBFS | 13120 B |
| `emitter/songbird7.ogg` | Field recording | [Yellowstone sound library - Lazuli Bunting - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_Lazuli_Bunting_-_001.mp3), NPS & MSU Acoustic Atlas / Jennifer Jerrett, Public domain; excerpt 1.72-4.82 s, band-pass 2200-10000 Hz | 3.10 s | -7.5 dBFS | 28291 B |
| `emitter/songbird8.ogg` | Field recording | [Yellowstone sound library - Lazuli Bunting - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_Lazuli_Bunting_-_001.mp3), NPS & MSU Acoustic Atlas / Jennifer Jerrett, Public domain; excerpt 9.18-12.24 s, band-pass 2200-10000 Hz | 3.06 s | -6.9 dBFS | 27093 B |
| `emitter/songbird9.ogg` | Field recording | [White-breasted Nuthatch.ogg](https://commons.wikimedia.org/wiki/File:White-breasted_Nuthatch.ogg), G. McGrane, Public domain; excerpt 21.64-23.42 s, band-pass 1200-6000 Hz | 1.78 s | -7.2 dBFS | 16574 B |
| `emitter/songbird10.ogg` | Field recording | [White-breasted Nuthatch.ogg](https://commons.wikimedia.org/wiki/File:White-breasted_Nuthatch.ogg), G. McGrane, Public domain; excerpt 30.96-32.88 s, band-pass 1200-6000 Hz | 1.92 s | -7.4 dBFS | 17507 B |
| `emitter/songbird11.ogg` | Field recording | [Black-capped Chickadee 201947598.wav](https://commons.wikimedia.org/wiki/File:Black-capped_Chickadee_201947598.wav), *ngoomie, CC0; excerpt 0.16-1.32 s, band-pass 2200-9500 Hz | 1.16 s | -8.3 dBFS | 13009 B |
| `emitter/songbird12.ogg` | Field recording | [Black-capped Chickadee 201947598.wav](https://commons.wikimedia.org/wiki/File:Black-capped_Chickadee_201947598.wav), *ngoomie, CC0; excerpt 6.34-7.24 s, band-pass 2200-9500 Hz | 0.92 s | -8.5 dBFS | 11273 B |
| `emitter/songbird13.ogg` | Field recording | [Waidachswald Oberschefflenz Abend 20250616 2005.ogg](https://commons.wikimedia.org/wiki/File:Waidachswald_Oberschefflenz_Abend_20250616_2005.ogg), Evillan, CC0; excerpt 21.50-24.48 s, band-pass 1500-8000 Hz | 2.98 s | -7.8 dBFS | 24985 B |
| `emitter/songbird14.ogg` | Field recording | [Waidachswald Oberschefflenz Abend 20250616 2005.ogg](https://commons.wikimedia.org/wiki/File:Waidachswald_Oberschefflenz_Abend_20250616_2005.ogg), Evillan, CC0; excerpt 46.00-48.80 s, band-pass 1500-8000 Hz | 2.80 s | -7.5 dBFS | 23402 B |
| `emitter/owl1.ogg` | Field recording | [Barred Owl, Yellowstone National Park.oga](https://commons.wikimedia.org/wiki/File:Barred_Owl,_Yellowstone_National_Park.oga), National Park Service, Public domain; excerpt 0.28-4.72 s, band-pass 250-2500 Hz | 4.44 s | -8.4 dBFS | 29586 B |
| `emitter/owl2.ogg` | Field recording | [Barred Owl, Yellowstone National Park.oga](https://commons.wikimedia.org/wiki/File:Barred_Owl,_Yellowstone_National_Park.oga), National Park Service, Public domain; excerpt 1.74-4.72 s, band-pass 250-2500 Hz | 2.98 s | -8.4 dBFS | 20082 B |
| `emitter/owl3.ogg` | Synthesized | soft sine hoots (about 300-365 Hz, weak harmonics, breath noise, vibrato), low-passed, synthetic reverb | 4.63 s | -9.0 dBFS | 29664 B |
| `emitter/raven1.ogg` | Field recording | [Yellowstone sound library - Common Raven - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_Common_Raven_-_001.mp3), NPS / David Restivo, Public domain; excerpt 3.78-6.10 s, band-pass 350-6000 Hz | 2.32 s | -7.3 dBFS | 22412 B |
| `emitter/raven2.ogg` | Field recording | [Yellowstone sound library - Common Raven - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_Common_Raven_-_001.mp3), NPS / David Restivo, Public domain; excerpt 6.48-8.90 s, band-pass 350-6000 Hz | 2.42 s | -7.5 dBFS | 23379 B |
| `emitter/raven3.ogg` | Field recording | [Yellowstone sound library - Common Raven - 001.mp3](https://commons.wikimedia.org/wiki/File:Yellowstone_sound_library_-_Common_Raven_-_001.mp3), NPS / David Restivo, Public domain; excerpt 10.22-11.78 s, band-pass 350-6000 Hz | 1.56 s | -10.4 dBFS | 15654 B |
| `emitter/woodpecker1.ogg` | Field recording | [Woodpecker tapping.ogg](https://commons.wikimedia.org/wiki/File:Woodpecker_tapping.ogg), U.S. Fish and Wildlife Service, Public domain; excerpt 8.54-10.50 s, band-pass 300-7000 Hz | 1.96 s | -7.7 dBFS | 19018 B |
| `emitter/woodpecker2.ogg` | Field recording | [Woodpecker tapping.ogg](https://commons.wikimedia.org/wiki/File:Woodpecker_tapping.ogg), U.S. Fish and Wildlife Service, Public domain; excerpt 20.92-24.32 s, band-pass 300-7000 Hz | 3.40 s | -7.3 dBFS | 29476 B |
| `emitter/woodpecker3.ogg` | Synthesized | 13-19 strikes at 17-22 Hz, each a sum of damped wood resonances plus a noise click, synthetic reverb | 2.60 s | -8.2 dBFS | 21478 B |
| `emitter/woodpecker4.ogg` | Synthesized | as woodpecker3, low-passed to 1.7 kHz with a longer reverb (far away) | 2.93 s | -10.3 dBFS | 20346 B |
| `emitter/leaf_fall4.ogg` | Field recording | CC0 recording '[Leaves falling from the trees during autumn in the forest.wav](https://commons.wikimedia.org/wiki/File:Leaves_falling_from_the_trees_during_autumn_in_the_forest.wav)' (Wilfredo Rodríguez) [35.43-36.73 s, mono, high-pass 600 Hz, fades]: one real leaf landing | 1.30 s | -7.6 dBFS | 15114 B |

Total: 56 files, 2700150 bytes.

## Loop seam measurements (decoded OGG)

| File | RMS first 50 ms | RMS last 50 ms | Difference | Wrap-around sample jump / typical sample step |
|---|---:|---:|---:|---:|
| `ambient/maple_wood_loop.ogg` | -33.15 dBFS | -33.98 dBFS | 0.83 dB | 0.97 |
| `ambient/old_growth_redwood_loop.ogg` | -26.96 dBFS | -27.38 dBFS | 0.42 dB | 1.8 |

## Objective check of the second pass (nobody could listen)

Measured on the decoded OGG (mono sum). *Flatness*: spectral flatness 0.1-10 kHz (1 = white noise). *Centroid*: spectral centre of gravity. *Crest*: peak over RMS. *Env 100 ms*: standard deviation / mean of the RMS envelope in 100 ms windows (0 = stationary). *Low share*: share of the 0.1-10 kHz energy that lies below 1 kHz. 'Old' is the replaced first-pass file.

| File | Flatness | Centroid | Crest | Env 100 ms | Low share |
|---|---:|---:|---:|---:|---:|
| reference: CC0 leaves recording 9-53 s (calm) | 0.146 | 754 Hz | 36.2 dB | 0.16 | 0.89 |
| reference: CC0 leaves recording 80-110 s (active) | 0.208 | 972 Hz | 32.8 dB | 0.19 | 0.84 |
| reference: white noise | 0.999 | 5045 Hz | 14.1 dB | 0.01 | 0.09 |
| old `ambient/maple_wood_loop.ogg` | 0.883 | 3791 Hz | 20.1 dB | 0.46 | 0.19 |
| new `ambient/maple_wood_loop.ogg` | 0.134 | 696 Hz | 17.3 dB | 0.35 | 0.90 |
| old `ambient/old_growth_redwood_loop.ogg` | 0.416 | 1667 Hz | 16.3 dB | 0.23 | 0.56 |
| new `ambient/old_growth_redwood_loop.ogg` | 0.005 | 387 Hz | 14.4 dB | 0.37 | 0.94 |
| old `emitter/leaf_rustle1.ogg` | 0.861 | 4367 Hz | 17.8 dB | 0.97 | 0.08 |
| new `emitter/leaf_rustle1.ogg` | 0.488 | 2025 Hz | 25.2 dB | 0.69 | 0.57 |
| old `emitter/leaf_rustle2.ogg` | 0.861 | 4354 Hz | 18.9 dB | 0.97 | 0.07 |
| new `emitter/leaf_rustle2.ogg` | 0.412 | 1949 Hz | 29.0 dB | 0.85 | 0.52 |
| old `emitter/leaf_rustle3.ogg` | 0.841 | 4143 Hz | 19.3 dB | 0.90 | 0.07 |
| new `emitter/leaf_rustle3.ogg` | 0.351 | 1590 Hz | 25.3 dB | 0.73 | 0.61 |
| old `emitter/leaf_rustle4.ogg` | 0.844 | 4209 Hz | 17.8 dB | 0.88 | 0.08 |
| new `emitter/leaf_rustle4.ogg` | 0.344 | 1579 Hz | 24.5 dB | 0.74 | 0.59 |
| old `emitter/leaf_fall1.ogg` | 0.656 | 4824 Hz | 29.7 dB | 1.52 | 0.01 |
| new `emitter/leaf_fall1.ogg` | 0.627 | 3421 Hz | 34.0 dB | 0.81 | 0.32 |
| old `emitter/leaf_fall2.ogg` | 0.681 | 4857 Hz | 29.1 dB | 1.40 | 0.01 |
| new `emitter/leaf_fall2.ogg` | 0.395 | 2045 Hz | 32.2 dB | 0.65 | 0.52 |
| old `emitter/leaf_fall3.ogg` | 0.640 | 5009 Hz | 29.3 dB | 1.44 | 0.00 |
| new `emitter/leaf_fall3.ogg` | 0.464 | 3488 Hz | 37.8 dB | 1.42 | 0.22 |
| old `emitter/litter_scuttle1.ogg` | 0.508 | 4703 Hz | 19.4 dB | 0.60 | 0.00 |
| new `emitter/litter_scuttle1.ogg` | 0.503 | 2806 Hz | 26.9 dB | 1.00 | 0.30 |
| old `emitter/litter_scuttle2.ogg` | 0.463 | 4406 Hz | 20.5 dB | 0.82 | 0.00 |
| new `emitter/litter_scuttle2.ogg` | 0.556 | 3064 Hz | 26.5 dB | 0.82 | 0.29 |
| old `emitter/litter_scuttle3.ogg` | 0.535 | 4876 Hz | 21.8 dB | 1.07 | 0.00 |
| new `emitter/litter_scuttle3.ogg` | 0.417 | 2241 Hz | 22.2 dB | 0.88 | 0.40 |
| old `emitter/litter_scuttle4.ogg` | 0.490 | 4685 Hz | 20.3 dB | 0.76 | 0.00 |
| new `emitter/litter_scuttle4.ogg` | 0.582 | 2920 Hz | 24.7 dB | 0.75 | 0.26 |
| old `block/leaf_litter/crunch1.ogg` | 0.305 | 4604 Hz | 16.9 dB | 0.00 | 0.01 |
| new `block/leaf_litter/crunch1.ogg` | 0.427 | 2598 Hz | 17.6 dB | 0.00 | 0.40 |
| old `block/leaf_litter/crunch2.ogg` | 0.374 | 4313 Hz | 16.5 dB | 0.70 | 0.00 |
| new `block/leaf_litter/crunch2.ogg` | 0.299 | 2437 Hz | 18.6 dB | 0.48 | 0.27 |
| old `block/leaf_litter/crunch3.ogg` | 0.430 | 4457 Hz | 16.3 dB | 0.57 | 0.01 |
| new `block/leaf_litter/crunch3.ogg` | 0.350 | 2169 Hz | 19.6 dB | 0.41 | 0.41 |
| old `block/leaf_litter/crunch4.ogg` | 0.401 | 4508 Hz | 16.1 dB | 0.00 | 0.00 |
| new `block/leaf_litter/crunch4.ogg` | 0.361 | 2640 Hz | 19.4 dB | 0.25 | 0.25 |
| new `emitter/leaf_fall4.ogg` | 0.611 | 4043 Hz | 30.7 dB | 0.77 | 0.33 |

## Downloaded but not used, and rejected

Downloaded (Public domain / CC0 on their Commons pages) but not shipped because the content was too noisy, too quiet or unclear without listening: `Woodpecker.ogg` (Rolypolyman), `Geräuschkulisse Liesner Wald, Stadtlohn-Büren 01/02.ogg` (Tetzemann), `Yellowstone sound library - Mountain Bluebird - 001.mp3`, `Yellowstone sound library - Ruffed Grouse - 001.mp3`, `Northern Flicker Yosemite National Park.ogg`, `Red breasted Nuthatch Yosemite National Park.ogg`, `American Robin Yellowstone National Park.ogg`, `Carolina Chickadee.ogg` (G. McGrane).

Not downloaded: `Light Rain Distant Thunder July 5th 2016.wav` (tagged CC0 on Commons but imported from freesound.org, a source excluded by the project rules); `Forest track*.ogg`, `Drip coffee maker dripping.ogg` and `Uneasy rustling ambience.ogg` (Public domain via pdsounds.org; unsuitable or unclear content). A second search (wind in trees, rustling leaves, aspen, walking on leaves, footsteps) found no further CC0/public-domain nature recording. Search results under CC BY, CC BY-SA or any other licence were never considered.
