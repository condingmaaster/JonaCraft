"""Synthesizes the combat move sounds of JonaCraft Combat: kick swing and hit, heavy hit, tackle hit, throw whoosh
and landing thud.

numpy only (seeded noise, one-pole filters, decaying sines, envelopes); nothing is sampled and nothing is derived
from Minecraft's own sounds. Writes 16-bit mono WAVs, encodes them with ffmpeg (libvorbis, mono, 44.1 kHz, q4),
scales each to a target RMS taken from measured vanilla attack sounds and prints the measurements recorded in
combat/SOUND_SOURCES.md.

    python3 combat/tools/synth_combat_sounds.py <work dir for the WAVs>

Run from the repository root; ffmpeg must be on the PATH. Output goes to
combat/src/main/resources/assets/jonacraft_combat/sounds/move/.
"""
import math
import os
import subprocess
import sys
import wave

import numpy as np

RATE = 44100
OUT = 'combat/src/main/resources/assets/jonacraft_combat/sounds/move/'
rng = np.random.default_rng(20261220)


def t_axis(seconds):
    return np.arange(int(seconds * RATE)) / RATE


def noise(n):
    return rng.standard_normal(n)


def lowpass(x, fc):
    a = math.exp(-2 * math.pi * fc / RATE)
    y = np.empty_like(x)
    acc = 0.0
    for i, v in enumerate(x):
        acc = (1 - a) * v + a * acc
        y[i] = acc
    return y


def highpass(x, fc):
    return x - lowpass(x, fc)


def swept_noise(seconds, f0, f1, width=0.5):
    """Noise through a band whose centre sweeps f0 -> f1: a whoosh. Two one-pole stages around a moving centre."""
    n = int(seconds * RATE)
    x = noise(n)
    out = np.empty(n)
    lo = hi = 0.0
    for i in range(n):
        fc = f0 + (f1 - f0) * (i / n)
        a_hi = math.exp(-2 * math.pi * fc * (1 - width) / RATE)
        a_lo = math.exp(-2 * math.pi * fc * (1 + width) / RATE)
        lo = (1 - a_lo) * x[i] + a_lo * lo
        hi = (1 - a_hi) * lo + a_hi * hi
        out[i] = lo - hi
    return out


def decay_sine(seconds, f0, f1, tau, phase=0.0):
    """Sine gliding from f0 to f1 with an exponential decay (a thump)."""
    t = t_axis(seconds)
    f = f1 + (f0 - f1) * np.exp(-t / (tau * 0.6))
    ph = 2 * math.pi * np.cumsum(f) / RATE + phase
    return np.sin(ph) * np.exp(-t / tau)


def env(n, attack, decay_tau=None, fade=0.01):
    t = np.arange(n) / RATE
    e = np.minimum(1.0, t / max(attack, 1e-4))
    if decay_tau:
        e = e * np.exp(-np.maximum(0.0, t - attack) / decay_tau)
    f = int(fade * RATE)
    e[-f:] *= np.linspace(1, 0, f)
    return e


def pad(x, total):
    out = np.zeros(int(total * RATE))
    out[:min(len(x), len(out))] = x[:len(out)]
    return out


def mix(*parts):
    n = max(len(p) for p in parts)
    out = np.zeros(n)
    for p in parts:
        out[:len(p)] += p
    return out


def at(x, start, parts):
    """Adds `x` into `parts` array starting at `start` seconds (arrays grow as needed)."""
    s = int(start * RATE)
    n = max(len(parts), s + len(x))
    out = np.zeros(n)
    out[:len(parts)] += parts
    out[s:s + len(x)] += x
    return out


# --- the sounds ------------------------------------------------------------------------------------------------

def kick_swing():
    """Fast whoosh rising in pitch with a sharp snap at the end: the leg whipping out and stopping."""
    w = swept_noise(0.22, 500, 3200, 0.55) * env(int(0.22 * RATE), 0.07, 0.07)
    snap = highpass(noise(int(0.03 * RATE)), 2500) * env(int(0.03 * RATE), 0.001, 0.008)
    return at(snap * 0.9, 0.16, w)


def kick_hit(variant):
    """A hard knock: short low thump, a cloth/leather slap and a tiny click."""
    f0 = 150 if variant == 0 else 128
    thump = decay_sine(0.2, f0, f0 * 0.7, 0.04)
    slap = lowpass(noise(int(0.12 * RATE)), 2400) * env(int(0.12 * RATE), 0.001, 0.02) * 0.55
    click = highpass(noise(int(0.012 * RATE)), 3000) * env(int(0.012 * RATE), 0.0005, 0.003) * 0.4
    return mix(thump, slap, click)


def heavy_hit(variant):
    """A heavy blow: deep boom, a crack and a short metallic clank (the armour giving way)."""
    f0 = 95 if variant == 0 else 80
    boom = decay_sine(0.3, f0, f0 * 0.72, 0.07)
    crack = highpass(noise(int(0.08 * RATE)), 1800) * env(int(0.08 * RATE), 0.001, 0.015) * 0.7
    t = t_axis(0.3)
    clank = (np.sin(2 * math.pi * 1180 * t) * 0.5 + np.sin(2 * math.pi * 1670 * t) * 0.35
             + np.sin(2 * math.pi * 2450 * t) * 0.2) * np.exp(-t / 0.055) * 0.35
    return mix(boom, crack, clank)


def tackle_hit():
    """A body slam: a dull low thud with a soft rustle of cloth on top."""
    thud = decay_sine(0.25, 105, 78, 0.06)
    rustle = lowpass(noise(int(0.25 * RATE)), 1500) * env(int(0.25 * RATE), 0.03, 0.07) * 0.5
    return mix(thud, rustle)


def throw_whoosh():
    """A long arc through the air: noise sweeping up and down, loudest in the middle."""
    n = int(0.6 * RATE)
    up = swept_noise(0.3, 350, 1700, 0.5)
    down = swept_noise(0.3, 1700, 600, 0.5)
    w = np.concatenate([up, down])[:n]
    t = np.arange(n) / RATE
    bell = np.sin(math.pi * np.clip(t / 0.6, 0, 1)) ** 2
    return w * bell


def land(variant):
    """The opponent hits the ground: a heavy dull thud and a puff of dust."""
    f0 = 78 if variant == 0 else 66
    thud = decay_sine(0.25, f0, f0 * 0.7, 0.055)
    dust = lowpass(noise(int(0.2 * RATE)), 900) * env(int(0.2 * RATE), 0.008, 0.05) * 0.6
    return mix(thud, dust)


# name -> (generator, target RMS dBFS, peak limit dBFS). Targets from the measured vanilla attack sounds (see
# SOUND_SOURCES.md): knockback -19.4, strong -16.0, sweep -12.5, fall small -19.1, fall big -21.4.
SOUNDS = [
    ('kick_swing', lambda: kick_swing(), -19.0),
    ('kick_hit1', lambda: kick_hit(0), -16.5),
    ('kick_hit2', lambda: kick_hit(1), -16.5),
    ('heavy_hit1', lambda: heavy_hit(0), -15.5),
    ('heavy_hit2', lambda: heavy_hit(1), -15.5),
    ('tackle_hit', lambda: tackle_hit(), -17.0),
    ('throw_whoosh', lambda: throw_whoosh(), -18.5),
    ('land1', lambda: land(0), -19.5),
    ('land2', lambda: land(1), -19.5),
]
PEAK_LIMIT = -1.0


def finish(x, target_rms):
    x = np.concatenate([np.zeros(int(0.005 * RATE)), x, np.zeros(int(0.04 * RATE))])
    limit = 10 ** (PEAK_LIMIT / 20)
    want = 10 ** (target_rms / 20)
    for _ in range(6):
        # scale to the target RMS, then soft-limit the peaks (tanh): spiky sounds get denser instead of quieter
        x = x * (want / math.sqrt(float(np.mean(x ** 2))))
        x = limit * np.tanh(x / limit)
    f = int(0.02 * RATE)
    x[-f:] *= np.linspace(1, 0, f)
    return x


def write_wav(path, x):
    pcm = np.clip(x, -1, 1)
    with wave.open(path, 'wb') as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes((pcm * 32767).astype('<i2').tobytes())


def measure(path):
    r = subprocess.run(['ffmpeg', '-nostats', '-i', path, '-af', 'astats=metadata=0', '-f', 'null', '-'],
                       capture_output=True, text=True)
    peak = rms = None
    for line in r.stderr.splitlines():
        if 'Peak level dB' in line and peak is None:
            peak = float(line.split(':')[-1])
        if 'RMS level dB' in line and rms is None:
            rms = float(line.split(':')[-1])
    return peak, rms


def main():
    work = sys.argv[1] if len(sys.argv) > 1 else '.'
    os.makedirs(work, exist_ok=True)
    os.makedirs(OUT, exist_ok=True)
    print('| File | Length | Peak | RMS | Size |')
    print('|---|---|---|---|---|')
    for name, gen, target in SOUNDS:
        x = finish(gen(), target)
        wav = os.path.join(work, name + '.wav')
        ogg = os.path.join(OUT, name + '.ogg')
        write_wav(wav, x)
        subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', wav, '-ac', '1', '-ar', '44100', '-c:a',
                        'libvorbis', '-q:a', '4', ogg], check=True)
        peak, rms = measure(ogg)
        print('| %s.ogg | %.2f s | %.1f dBFS | %.1f dB | %d B |' % (name, len(x) / RATE, peak, rms, os.path.getsize(ogg)))


if __name__ == '__main__':
    main()
