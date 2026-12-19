# Industry sound sources

Every sound in `src/main/resources/assets/jonacraft_industry/sounds/` is **synthesized** for JonaCraft
from scratch with a small Python script (standard library only: seeded white/brown noise, band-pass and
one-pole filters, envelopes, sine tones), then encoded with ffmpeg (`libvorbis`, mono, 44.1 kHz, q4)
after a loudness trim. No recording, vanilla or third-party audio was sampled, resampled, traced or
mixed in. Vanilla sounds were only *measured* (EBU R128 integrated loudness) to match their level.
The generator scripts are kept outside the repository.

Style: soft and stylised to sit next to vanilla block sounds, not realistic recordings.

| File | Event | How it was made |
|---|---|---|
| `sounds/saw/1.ogg` | `block.saw_bench.saw` | 0.55 s white noise through a band-pass sweeping 1150 → 1750 Hz, amplitude-modulated by a 58 → 72 Hz "tooth" rasp, raised-cosine envelope, 3.8 kHz low-pass. |
| `sounds/saw/2.ogg` | `block.saw_bench.saw` | 0.62 s stroke, band-pass 1300 → 1900 Hz, rasp 64 → 80 Hz, ending in a small knock (decaying 165 → 105 Hz sine plus a low-passed noise click). |
| `sounds/saw/3.ogg` | `block.saw_bench.saw` | 0.48 s return stroke, band-pass falling 1750 → 1200 Hz, rasp 72 → 60 Hz. |
| `sounds/saw/4.ogg` | `block.saw_bench.saw` | 0.70 s slow stroke, band-pass 1050 → 1600 Hz, rasp 54 → 70 Hz, ending in the small woody knock. |
| `sounds/grind/1.ogg` | `block.hand_mill.grind` | 1.0 s brown noise through a 380 Hz band-pass, granular "crunch" of random 10-28 ms bursts, 3 Hz swell, faint 68 Hz hum, soft fade in/out so repeats blend like a loop. |
| `sounds/grind/2.ogg` | `block.hand_mill.grind` | Same method, 1.15 s, 330 Hz band, different seed. |
| `sounds/grind/3.ogg` | `block.hand_mill.grind` | Same method, 0.9 s, 430 Hz band, different seed. |
| `sounds/press/1.ogg` | `block.screw_press.press` | 1.0 s creak: a stick-slip train of tiny clicks (rate wandering 38 → 70 per second) through three wooden band-passes (520, 750, 980 Hz), a brown-noise "squelch" band-pass at 240 Hz swelling at 1.6 Hz, a small drip (falling 1300 → 650 Hz sine, 60 ms) at 0.62 s, 4.5 kHz low-pass. |
| `sounds/press/2.ogg` | `block.screw_press.press` | Same method, 1.15 s, wood bands 460-900 Hz, clicks 32 → 60 per second, squelch 210 Hz, drip at 0.80 s, different seed. |
| `sounds/press/3.ogg` | `block.screw_press.press` | Same method, 0.9 s, wood bands 600-1100 Hz, clicks 45 → 80 per second, squelch 270 Hz, drip at 0.48 s, different seed. |

The hand mill's crank click still uses the vanilla grindstone sound by reference (it is a stone wheel
turned by hand); the saw bench's crank plays one of its own saw strokes.
