#!/usr/bin/env python3
"""Generator of the synthesized Highlands nature sounds of the Atmosphere module (provenance script).

Everything is made from seeded random numbers with numpy: shaped noise, decaying sine "bubbles", sine pulse
trains and envelopes. No recording, sample or third-party sound is read, and nothing is derived from
Minecraft's own sounds. Output: OGG Vorbis (ffmpeg + libvorbis), 44.1 kHz, mono for positional sounds and
stereo only for the non-positional wind bed.

Loops are synthesized on a circular time line: noise comes from one inverse FFT over the whole loop
(periodic by construction), filters are applied in the frequency domain of the whole loop (circular),
modulations have a whole number of cycles per loop and events that run past the end wrap around to the
start. The loop is therefore seamless before encoding; no crossfade is used.

Usage:
    python3 atmosphere/tools/nature_sounds.py generate [--out DIR]   # writes the .ogg files
    python3 atmosphere/tools/nature_sounds.py check [--out DIR]      # duration, peak, RMS, LUFS, seam, centroid

Needs python3 with numpy and an ffmpeg with libvorbis on the PATH. Deterministic: the same seeds give the
same samples (the encoder may differ slightly between ffmpeg builds).
"""
import argparse
import os
import re
import subprocess
import sys
import tempfile
import wave

import numpy as np

SR = 44100
DEFAULT_OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources',
                           'assets', 'jonacraft_atmosphere', 'sounds')


# ------------------------------------------------------------------ building blocks

def freqs(n):
    return np.fft.rfftfreq(n, 1.0 / SR)


def shaped_noise(n, magnitude, rng):
    """Periodic noise of length n whose amplitude spectrum is magnitude(f) (f in Hz, f > 0)."""
    f = freqs(n)
    f[0] = 1.0
    spectrum = magnitude(f) * np.exp(2j * np.pi * rng.random(len(f)))
    spectrum[0] = 0.0
    x = np.fft.irfft(spectrum, n)
    return x / (np.sqrt(np.mean(x * x)) + 1e-12)


def circular_filter(x, response):
    """Zero-phase filter applied over the whole (periodic) signal: keeps a loop seamless."""
    f = freqs(len(x))
    f[0] = 1e-3
    return np.fft.irfft(np.fft.rfft(x) * response(f), len(x))


def lowpass(fc, order=2):
    return lambda f: 1.0 / np.sqrt(1.0 + (f / fc) ** (2 * order))


def highpass(fc, order=2):
    return lambda f: 1.0 / np.sqrt(1.0 + (fc / f) ** (2 * order))


def lfo(n, cycles, rng):
    """Smooth periodic modulation in 0..1 built from sines with whole numbers of cycles per loop."""
    t = np.arange(n) / n
    x = np.zeros(n)
    for c in cycles:
        x += np.sin(2 * np.pi * (c * t + rng.random())) / np.sqrt(c)
    x -= x.min()
    return x / (x.max() + 1e-12)


def bubble(f0, tau, rise, amp):
    """One water bubble: a decaying sine whose pitch rises (Minnaert resonance of a shrinking bubble)."""
    length = int(SR * tau * 6)
    t = np.arange(length) / SR
    freq = f0 * (1.0 + rise * t / tau)
    phase = 2 * np.pi * np.cumsum(freq) / SR
    attack = np.minimum(1.0, t / 0.0012)
    return amp * np.sin(phase) * np.exp(-t / tau) * attack


def add_wrapped(buffer, start, event):
    """Adds an event to a circular buffer; the part running past the end continues at the start."""
    n = len(buffer)
    idx = (start + np.arange(len(event))) % n
    np.add.at(buffer, idx, event)


def bubble_layer(n, rate, density_mod, f_median, f_spread, f_min, f_max, rng):
    """Poisson bubbles over the loop, density = rate * density_mod(t)."""
    out = np.zeros(n)
    expected = rate * n / SR
    count = rng.poisson(expected * 1.3)
    starts = rng.integers(0, n, count)
    keep = rng.random(count) < density_mod[starts] / 1.3 * 1.0
    for s in starts[keep]:
        f0 = float(np.clip(np.exp(rng.normal(np.log(f_median), f_spread)), f_min, f_max))
        tau = rng.uniform(2.5, 6.0) / f0 * 4.0          # a dozen cycles or so: short and soft
        rise = rng.uniform(0.05, 0.35)
        amp = np.exp(rng.normal(0.0, 0.5)) * (f_median / f0) ** 0.5
        add_wrapped(out, int(s), bubble(f0, tau, rise, amp))
    return out


def fade(x, fade_in, fade_out):
    n_in = int(SR * fade_in)
    n_out = int(SR * fade_out)
    y = x.copy()
    if n_in:
        y[:n_in] *= np.sin(0.5 * np.pi * np.arange(n_in) / n_in) ** 2
    if n_out:
        y[-n_out:] *= np.cos(0.5 * np.pi * np.arange(n_out) / n_out) ** 2
    return y


# ------------------------------------------------------------------ the sounds

def stream_babble(rng):
    """Soft babble of a small mountain stream: many small bubbles over a gentle gurgling noise bed."""
    n = SR * 12
    bed = shaped_noise(n, lambda f: highpass(180, 2)(f) * lowpass(1500, 2)(f) * f ** -0.35, rng)
    bed *= 0.7 + 0.3 * lfo(n, [5, 9, 17, 29], rng)
    density = 0.45 + 0.9 * lfo(n, [4, 7, 13, 23], rng)
    bubbles = bubble_layer(n, 95, density, 850, 0.45, 320, 2600, rng)
    bubbles /= np.sqrt(np.mean(bubbles ** 2)) + 1e-12
    x = 0.55 * bed + 1.0 * bubbles
    x = circular_filter(x, lambda f: highpass(110, 2)(f) * lowpass(3000, 2)(f))
    return x[:, None]


def stream_rush(rng):
    """Rush of a small waterfall: dense low-weighted noise with turbulence and a low bubble layer."""
    n = SR * 10
    body = shaped_noise(n, lambda f: highpass(55, 2)(f) * lowpass(2600, 2)(f) * f ** -0.55, rng)
    rumble = shaped_noise(n, lambda f: highpass(35, 2)(f) * lowpass(220, 2)(f), rng)
    body = body * (0.85 + 0.15 * lfo(n, [3, 5, 9], rng)) * (0.92 + 0.08 * lfo(n, [37, 53, 71], rng))
    density = 0.6 + 0.8 * lfo(n, [6, 11, 19], rng)
    bubbles = bubble_layer(n, 240, density, 520, 0.4, 220, 1500, rng)
    bubbles /= np.sqrt(np.mean(bubbles ** 2)) + 1e-12
    x = 1.0 * body + 0.45 * rumble + 0.35 * bubbles
    x = circular_filter(x, lambda f: highpass(45, 2)(f) * lowpass(3400, 2)(f))
    return x[:, None]


def mountain_wind(rng):
    """Stereo wind bed for ridges and peaks: gusts, lulls and a soft drifting howl, dark like vanilla beds."""
    n = SR * 40
    frame = 4096
    hop = frame // 4
    frames = n // hop
    window = np.hanning(frame + 1)[:-1]
    f = freqs(frame)
    f[0] = 1.0
    # Shared gust shape, the right channel slightly behind (width without a hole in the middle).
    gust_base = lfo(frames, [2, 3, 5, 8], rng) ** 1.6
    howl_base = lfo(frames, [1, 3, 4], rng)
    channels = []
    for shift in (0, 12):                                  # 12 frames = 0.28 s
        gust = np.roll(gust_base, shift)
        howl = np.roll(howl_base, shift)
        out = np.zeros(n)
        norm = np.zeros(n)
        for k in range(frames):
            g = gust[k]
            fc = 330.0 + 900.0 * g
            fr = 240.0 + 380.0 * howl[k]
            magnitude = (f ** -0.8) * highpass(45, 2)(f) * lowpass(fc, 2)(f)
            magnitude = magnitude * (1.0 + (0.5 + 1.3 * g) * np.exp(-((np.log(f) - np.log(fr)) / 0.13) ** 2))
            spectrum = magnitude * np.exp(2j * np.pi * rng.random(len(f)))
            spectrum[0] = 0.0
            grain = np.fft.irfft(spectrum, frame) * window * (0.22 + 0.78 * g)
            idx = (k * hop + np.arange(frame)) % n
            np.add.at(out, idx, grain)
            np.add.at(norm, idx, window ** 2)
        out /= np.maximum(norm, 1e-6) ** 0.5
        out = circular_filter(out, lambda fr_: highpass(50, 2)(fr_) * lowpass(2200, 2)(fr_))
        channels.append(out)
    return np.stack(channels, axis=1)


def cricket(rng, variant):
    """A few field-cricket chirps: pulse trains of a pure tone around 4.3 kHz, soft edges, dry."""
    carrier = 4300.0 * (1.0 + 0.04 * (variant - 1.5))
    chirps = 2 + variant % 2
    gap = rng.uniform(0.42, 0.58)
    pulses = 3 + (variant // 2)
    pulse_len = 0.016
    period = 0.034
    total = 0.05 + chirps * gap + 0.25
    n = int(SR * total)
    x = np.zeros(n)
    for c in range(chirps):
        chirp_level = 1.0 - 0.15 * c + rng.uniform(-0.05, 0.05)
        for p in range(pulses):
            start = int(SR * (0.05 + c * gap + p * period))
            m = int(SR * pulse_len)
            t = np.arange(m) / SR
            env = np.sin(np.pi * np.arange(m) / m) ** 2
            tone = np.sin(2 * np.pi * carrier * (1.0 - 0.01 * p) * t) + 0.08 * np.sin(4 * np.pi * carrier * t)
            x[start:start + m] += chirp_level * (1.0 - 0.12 * p) * env * tone
    x = circular_filter(np.pad(x, (0, SR // 4)), lambda f: highpass(1500, 2)(f) * lowpass(7000, 2)(f))[:n]
    return fade(x, 0.005, 0.08)[:, None]


def grasshopper(rng, variant):
    """A soft grasshopper phrase: a swelling train of short rasping noise pulses (3-8 kHz), dry."""
    duration = 1.0 + 0.3 * variant
    rate = 18.0 + 4.0 * variant + rng.uniform(-1, 1)
    n = int(SR * (duration + 0.2))
    x = np.zeros(n)
    t = 0.05
    while t < duration:
        m = int(SR * rng.uniform(0.012, 0.02))
        burst = rng.standard_normal(m) * np.sin(np.pi * np.arange(m) / m) ** 2
        phase = (t - 0.05) / (duration - 0.05)
        swell = np.sin(np.pi * min(1.0, phase)) ** 0.7
        start = int(SR * t)
        x[start:start + m] += swell * rng.uniform(0.7, 1.0) * burst[:len(x[start:start + m])]
        t += 1.0 / rate * rng.uniform(0.9, 1.1)
    x = circular_filter(x, lambda f: highpass(3000, 2)(f) * lowpass(7500, 2)(f))
    return fade(x, 0.005, 0.1)[:, None]


# name -> (function, loudness target in LUFS, is_loop)
SOUNDS = {
    'loop/stream_babble': (lambda: stream_babble(np.random.default_rng(1101)), -32.0, True),
    'loop/stream_rush': (lambda: stream_rush(np.random.default_rng(1202)), -29.0, True),
    'ambient/mountain_wind_loop': (lambda: mountain_wind(np.random.default_rng(1303)), -32.0, True),
}
for _i in range(4):
    SOUNDS[f'emitter/cricket{_i + 1}'] = (lambda i=_i: cricket(np.random.default_rng(1400 + i), i), -32.0, False)
for _i in range(3):
    SOUNDS[f'emitter/grasshopper{_i + 1}'] = (lambda i=_i: grasshopper(np.random.default_rng(1500 + i), i), -34.0, False)


# ------------------------------------------------------------------ io and measurement

def write_wav(path, x):
    pcm = np.clip(x, -1.0, 1.0)
    data = (pcm * 32767.0).round().astype('<i2')
    with wave.open(path, 'wb') as w:
        w.setnchannels(x.shape[1])
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(data.tobytes())


def loudness(path, looped=False):
    """Integrated loudness (EBU R128) with ffmpeg; short files are looped so the gate has enough material."""
    args = ['ffmpeg', '-hide_banner', '-nostats']
    if looped:
        args += ['-stream_loop', '5']
    args += ['-i', path, '-af', 'ebur128', '-f', 'null', '-']
    out = subprocess.run(args, capture_output=True, text=True).stderr
    values = re.findall(r'^\s+I:\s+(-?[\d.]+) LUFS', out, re.M)
    return float(values[-1])


def decode(path):
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', path, '-f', 'f32le', '-ac', '2', '-'],
                         capture_output=True).stdout
    return np.frombuffer(raw, dtype='<f4').reshape(-1, 2)


def generate(out_dir):
    with tempfile.TemporaryDirectory() as tmp:
        for name, (make, target, loop) in SOUNDS.items():
            x = make()
            x = x / (np.max(np.abs(x)) + 1e-12) * 0.5
            wav = os.path.join(tmp, 'a.wav')
            write_wav(wav, x)
            gain = 10 ** ((target - loudness(wav, looped=not loop)) / 20.0)
            x = x * gain
            peak = np.max(np.abs(x))
            if peak > 0.89:                                 # -1 dBFS ceiling
                x *= 0.89 / peak
            write_wav(wav, x)
            path = os.path.join(out_dir, name + '.ogg')
            os.makedirs(os.path.dirname(path), exist_ok=True)
            subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', wav, '-c:a', 'libvorbis', '-q:a', '3',
                            '-map_metadata', '-1', path], check=True)
            print(f'wrote {name}.ogg')


def check(out_dir):
    print('| File | Ch | Length | Peak | RMS | LUFS | Centroid | > 4 kHz | Seam jump / median step |')
    print('|---|---:|---:|---:|---:|---:|---:|---:|---:|')
    for name, (_, _, loop) in SOUNDS.items():
        path = os.path.join(out_dir, name + '.ogg')
        info = subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'stream=channels', '-of', 'csv=p=0', path],
                              capture_output=True, text=True).stdout.strip()
        x = decode(path)
        mono = x.mean(axis=1)
        peak = 20 * np.log10(np.max(np.abs(x)) + 1e-12)
        rms = 20 * np.log10(np.sqrt(np.mean(x * x)) + 1e-12)
        spectrum = np.abs(np.fft.rfft(mono)) ** 2
        f = np.fft.rfftfreq(len(mono), 1.0 / SR)
        band = (f >= 100) & (f <= 12000)
        centroid = np.sum(f[band] * spectrum[band]) / np.sum(spectrum[band])
        high = np.sum(spectrum[band & (f > 4000)]) / np.sum(spectrum[band])
        seam = '-'
        if loop:
            steps = np.abs(np.diff(x, axis=0)).max(axis=1)
            jump = np.abs(x[0] - x[-1]).max()
            seam = f'{jump / (np.median(steps) + 1e-12):.2f}'
        size = os.path.getsize(path)
        print(f'| `{name}.ogg` | {info} | {len(x) / SR:.2f} s | {peak:.1f} dBFS | {rms:.1f} dBFS | '
              f'{loudness(path, looped=not loop):.1f} | {centroid:.0f} Hz | {high:.2f} | {seam} | {size} B')


def main():
    parser = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    parser.add_argument('action', choices=['generate', 'check'])
    parser.add_argument('--out', default=DEFAULT_OUT)
    args = parser.parse_args()
    if args.action == 'generate':
        generate(os.path.abspath(args.out))
    else:
        check(os.path.abspath(args.out))


if __name__ == '__main__':
    sys.exit(main())
