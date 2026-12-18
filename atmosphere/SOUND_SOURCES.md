# Sound sources and provenance - JonaCraft Atmosphere

Every `.ogg` shipped in `src/main/resources/assets/jonacraft_atmosphere/sounds/` is listed here. Two kinds exist:

- **Synthesized**: generated from scratch by a Python/numpy script written for JonaCraft (random noise, oscillators, envelopes, FFT filters). No recording, sample or third-party sound is involved; nothing is derived from Minecraft's own sounds. These files are original JonaCraft work under the repository's MIT licence.
- **Field recording**: a short excerpt of a recording that its Wikimedia Commons file page states to be **Public domain** (works of the U.S. National Park Service / U.S. Fish and Wildlife Service, or released by the author) or **CC0**. Only these two statuses were accepted; licences were read per file from the Commons API (`extmetadata.LicenseShortName`, `Artist`, `Credit`). Date accessed for all sources: **2026-12-18**.

Processing of every field-recording excerpt (the same chain for all): decode with ffmpeg to mono 44.1 kHz, cut the stated time range, zero-phase band-pass to the stated band (removes rumble, wind and most background), a soft downward expander (reduces the background between notes), 20-40 ms fade-in and 150-300 ms fade-out, peak normalisation to about -7.5 dBFS, encode as OGG Vorbis (libvorbis, quality 3). No pitch shifting, no mixing with other material.

All files are 44.1 kHz OGG Vorbis; the two `*_loop` beds are stereo (non-positional), everything else is mono (positional). The loops are synthesized to be exactly periodic over their length (noise shaped in the frequency domain, envelopes built from whole-number harmonics of the loop length, events placed with wrap-around), so head and tail join without a crossfade.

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
| [Woodpecker tapping.ogg](https://commons.wikimedia.org/wiki/File:Woodpecker_tapping.ogg) | U.S. Fish and Wildlife Service | Public domain | USFWS |

## Shipped files

| File | Kind | Source and processing | Length | Peak | Size |
|---|---|---|---:|---:|---:|
| `ambient/maple_wood_loop.ogg` | Synthesized | band-limited noise beds (140-750 Hz wind, 0.5-2.4 kHz air) under a periodic gust envelope plus dry-leaf grain texture (Poisson impulse trains convolved with 2-9 ms noise grains, soft-limited); stereo from two decorrelated channels | 32.00 s | -14.9 dBFS | 443762 B |
| `ambient/old_growth_redwood_loop.ogg` | Synthesized | canopy wind 220-1300 Hz, faint needle hiss 1.5-4.2 kHz, body 70-260 Hz and rumble 28-85 Hz noise under slow periodic swells; nine quiet synthesized drips placed with wrap-around; stereo | 36.00 s | -14.8 dBFS | 449868 B |
| `ambient/maple_wood_mood1.ogg` | Synthesized | three noise bands (90-380 Hz, 0.3-1.1 kHz, 1.5-5 kHz) with offset swell envelopes | 5.50 s | -8.2 dBFS | 44461 B |
| `ambient/maple_wood_mood2.ogg` | Synthesized | three noise bands (90-380 Hz, 0.3-1.1 kHz, 1.5-5 kHz) with offset swell envelopes | 6.50 s | -7.9 dBFS | 52109 B |
| `ambient/old_growth_redwood_mood1.ogg` | Synthesized | three low noise bands (38-150 Hz, 120-420 Hz, 350-950 Hz) with offset swell envelopes | 6.50 s | -8.2 dBFS | 50681 B |
| `ambient/old_growth_redwood_mood2.ogg` | Synthesized | three low noise bands (38-150 Hz, 120-420 Hz, 350-950 Hz) with offset swell envelopes | 7.50 s | -8.0 dBFS | 58250 B |
| `emitter/leaf_rustle1.ogg` | Synthesized | dry-leaf grain texture and 0.2-1.2 kHz wind noise under one irregular gust envelope | 3.20 s | -5.8 dBFS | 29284 B |
| `emitter/leaf_rustle2.ogg` | Synthesized | dry-leaf grain texture and 0.2-1.2 kHz wind noise under one irregular gust envelope | 4.10 s | -5.8 dBFS | 36537 B |
| `emitter/leaf_rustle3.ogg` | Synthesized | dry-leaf grain texture and 0.2-1.2 kHz wind noise under one irregular gust envelope | 2.60 s | -5.7 dBFS | 24177 B |
| `emitter/leaf_rustle4.ogg` | Synthesized | dry-leaf grain texture and 0.2-1.2 kHz wind noise under one irregular gust envelope | 3.60 s | -6.4 dBFS | 32970 B |
| `emitter/leaf_fall1.ogg` | Synthesized | 4-7 short band-passed noise ticks with tiny scrapes and a soft litter landing, light synthetic reverb | 1.83 s | -6.5 dBFS | 12069 B |
| `emitter/leaf_fall2.ogg` | Synthesized | 4-7 short band-passed noise ticks with tiny scrapes and a soft litter landing, light synthetic reverb | 2.13 s | -6.0 dBFS | 14877 B |
| `emitter/leaf_fall3.ogg` | Synthesized | 4-7 short band-passed noise ticks with tiny scrapes and a soft litter landing, light synthetic reverb | 1.63 s | -6.3 dBFS | 12258 B |
| `emitter/litter_scuttle1.ogg` | Synthesized | two or three short bursts of the dry-leaf grain texture | 0.65 s | -8.3 dBFS | 6721 B |
| `emitter/drip1.ogg` | Synthesized | 1-3 drops: rising sine 'bloop' with fast exponential decay plus a noise click, synthetic reverb | 1.66 s | -8.0 dBFS | 12805 B |
| `emitter/litter_scuttle2.ogg` | Synthesized | two or three short bursts of the dry-leaf grain texture | 0.52 s | -8.5 dBFS | 5749 B |
| `emitter/drip2.ogg` | Synthesized | 1-3 drops: rising sine 'bloop' with fast exponential decay plus a noise click, synthetic reverb | 1.62 s | -8.3 dBFS | 13640 B |
| `emitter/litter_scuttle3.ogg` | Synthesized | two or three short bursts of the dry-leaf grain texture | 0.86 s | -7.1 dBFS | 6506 B |
| `emitter/drip3.ogg` | Synthesized | 1-3 drops: rising sine 'bloop' with fast exponential decay plus a noise click, synthetic reverb | 1.26 s | -8.3 dBFS | 10619 B |
| `emitter/litter_scuttle4.ogg` | Synthesized | two or three short bursts of the dry-leaf grain texture | 0.63 s | -8.2 dBFS | 6680 B |
| `emitter/drip4.ogg` | Synthesized | 1-3 drops: rising sine 'bloop' with fast exponential decay plus a noise click, synthetic reverb | 1.81 s | -7.9 dBFS | 14076 B |
| `emitter/trunk_creak1.ogg` | Synthesized | stick-slip pulse train with gliding irregular rate through four wood resonances, low groan noise, synthetic reverb | 3.47 s | -9.1 dBFS | 33484 B |
| `emitter/trunk_creak2.ogg` | Synthesized | stick-slip pulse train with gliding irregular rate through four wood resonances, low groan noise, synthetic reverb | 3.54 s | -9.1 dBFS | 34087 B |
| `emitter/trunk_creak3.ogg` | Synthesized | stick-slip pulse train with gliding irregular rate through four wood resonances, low groan noise, synthetic reverb | 3.19 s | -9.2 dBFS | 31498 B |
| `emitter/water_trickle1.ogg` | Synthesized | dense random stream of small drop 'bloops' over 0.7-5 kHz water noise | 4.00 s | -8.2 dBFS | 36863 B |
| `emitter/water_trickle2.ogg` | Synthesized | dense random stream of small drop 'bloops' over 0.7-5 kHz water noise | 4.60 s | -8.8 dBFS | 41941 B |
| `emitter/water_trickle3.ogg` | Synthesized | dense random stream of small drop 'bloops' over 0.7-5 kHz water noise | 3.60 s | -9.1 dBFS | 33709 B |
| `block/leaf_litter/crunch1.ogg` | Synthesized | single short burst of the dry-leaf grain texture | 0.16 s | -7.4 dBFS | 4719 B |
| `block/leaf_litter/crunch2.ogg` | Synthesized | single short burst of the dry-leaf grain texture | 0.22 s | -8.2 dBFS | 5050 B |
| `block/leaf_litter/crunch3.ogg` | Synthesized | single short burst of the dry-leaf grain texture | 0.26 s | -8.2 dBFS | 5284 B |
| `block/leaf_litter/crunch4.ogg` | Synthesized | single short burst of the dry-leaf grain texture | 0.18 s | -6.5 dBFS | 4972 B |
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

Total: 55 files, 2064617 bytes.

## Loop seam measurements (decoded OGG)

| File | RMS first 50 ms | RMS last 50 ms | Difference | Wrap-around sample jump / typical sample step |
|---|---:|---:|---:|---:|
| `ambient/maple_wood_loop.ogg` | -29.26 dBFS | -27.43 dBFS | 1.83 dB | 2.28 |
| `ambient/old_growth_redwood_loop.ogg` | -30.89 dBFS | -31.24 dBFS | 0.35 dB | 2.5 |

## Downloaded but not used, and rejected

Downloaded (Public domain / CC0 on their Commons pages) but not shipped because the content was too noisy, too quiet or unclear without listening: `Woodpecker.ogg` (Rolypolyman), `Geräuschkulisse Liesner Wald, Stadtlohn-Büren 01/02.ogg` (Tetzemann), `Yellowstone sound library - Mountain Bluebird - 001.mp3`, `Yellowstone sound library - Ruffed Grouse - 001.mp3`, `Northern Flicker Yosemite National Park.ogg`, `Red breasted Nuthatch Yosemite National Park.ogg`, `American Robin Yellowstone National Park.ogg`, `Carolina Chickadee.ogg` (G. McGrane).

Not downloaded: `Light Rain Distant Thunder July 5th 2016.wav` (tagged CC0 on Commons but imported from freesound.org, a source excluded by the project rules); `Forest track*.ogg` and `Drip coffee maker dripping.ogg` (Public domain via pdsounds.org; unsuitable or unclear content); `Leaves falling from the trees during autumn in the forest.wav` (CC0, 121 MB, over the download budget). Search results under CC BY, CC BY-SA or any other licence were never considered.
