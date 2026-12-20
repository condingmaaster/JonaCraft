"""Synthesizes the transport sounds of JonaCraft Industry: the belt loop, the chute drop and the gauge click.

Standard library only (seeded noise, one-pole and biquad filters, envelopes, sine tones); nothing is sampled.
Writes 16-bit mono WAVs, encodes them with ffmpeg (libvorbis, mono, 44.1 kHz, q4) trimmed to a target
loudness, and prints the measurements recorded in industry/SOUND_SOURCES.md.

    python3 industry/tools/synth_transport.py <work dir for the WAVs>

Run from the repository root; ffmpeg must be on the PATH. Output goes to
industry/src/main/resources/assets/jonacraft_industry/sounds/{belt,chute,gauge}/.
"""
import math
import os
import random
import re
import subprocess
import sys
import wave

RATE = 44100
ASSETS = 'industry/src/main/resources/assets/jonacraft_industry/sounds/'
# The belt loop: a 2.0 s seamless core, played every 40 ticks; the file carries 0.1 s more (a copy of the
# core's start) that fades out while the next play fades in over the same 0.1 s, so the two sum to the core.
LOOP = 2.0
OVERLAP = 0.1


def biquad_bandpass(signal, f0, q):
    w0 = 2 * math.pi * f0 / RATE
    alpha = math.sin(w0) / (2 * q)
    b0, b2 = alpha, -alpha
    a0, a1, a2 = 1 + alpha, -2 * math.cos(w0), 1 - alpha
    out = []
    x1 = x2 = y1 = y2 = 0.0
    for x in signal:
        y = (b0 * x + b2 * x2 - a1 * y1 - a2 * y2) / a0
        x2, x1, y2, y1 = x1, x, y1, y
        out.append(y)
    return out


def lowpass(signal, cutoff):
    a = math.exp(-2 * math.pi * cutoff / RATE)
    y = 0.0
    out = []
    for x in signal:
        y = (1 - a) * x + a * y
        out.append(y)
    return out


def highpass(signal, cutoff):
    low = lowpass(signal, cutoff)
    return [x - l for x, l in zip(signal, low)]


def brown(rng, n, leak=0.985):
    y = 0.0
    out = []
    for _ in range(n):
        y = leak * y + rng.uniform(-1, 1) * 0.15
        out.append(y)
    return out


def normalise(samples, peak=0.8):
    top = max(abs(v) for v in samples) or 1.0
    return [v / top * peak for v in samples]


def belt_loop(seed):
    """Soft rolling rumble with a woody roller tick every 0.25 s and a faint strap flutter, seamless at 2.0 s."""
    rng = random.Random(seed)
    n = int(LOOP * RATE)
    fade = int(0.25 * RATE)               # crossfade that closes the noise into a circle
    warm = int(0.2 * RATE)                # filter warm-up, thrown away
    total = warm + n + fade
    rumble = lowpass(lowpass(brown(rng, total), 260), 260)
    hiss = biquad_bandpass([rng.uniform(-1, 1) for _ in range(total)], 1500, 0.9)
    raw = [rumble[i] * 2.4 + hiss[i] * 0.05 for i in range(total)][warm:]
    core = raw[:n]
    for i in range(fade):                 # equal-power: the tail past n runs into the start
        t = i / fade
        core[i] = raw[n + i] * math.cos(t * math.pi / 2) + raw[i] * math.sin(t * math.pi / 2)
    # strap flutter: amplitude swell at 4 Hz (8 whole cycles in the loop, so it is periodic too)
    core = [v * (0.85 + 0.15 * math.sin(2 * math.pi * 4 * i / RATE)) for i, v in enumerate(core)]
    # roller ticks: 8 per loop at exact positions, a tiny click through a wooden band, wrapped round
    clicks = [0.0] * n
    for k in range(8):
        start = int((k * 0.25 + 0.03) * RATE)
        amp = 0.7 + 0.3 * rng.random()
        for j in range(600):
            clicks[(start + j) % n] += amp * math.exp(-j / 70.0) * (1 if j % 2 == 0 else -0.7)
    wood = biquad_bandpass(clicks + clicks, 820, 5.0)[n:]      # second lap: the filter is settled and periodic
    core = [c + w * 0.12 for c, w in zip(core, wood)]
    core = normalise(core, 0.8)
    o = int(OVERLAP * RATE)
    out = core + core[:o]
    for i in range(o):                    # linear fades: tail out + next head in = the core exactly
        out[i] *= i / o
        out[n + i] *= 1 - i / o
    return out, core


def chute_drop(seed, length, sweep_hi, sweep_lo, thunk_hz):
    """An item sliding down a wooden chute and landing: a falling noise band, then a small dull knock."""
    rng = random.Random(seed)
    n = int(length * RATE)
    noise = [rng.uniform(-1, 1) for _ in range(n)]
    slide = []
    block = 256
    for b in range(0, n, block):           # band-pass whose centre falls block by block
        t = b / n
        f0 = sweep_hi + (sweep_lo - sweep_hi) * min(1.0, t / 0.55)
        slide += biquad_bandpass(noise[max(0, b - 512):b + block], f0, 2.2)[min(512, b):]
    slide = slide[:n]
    knock_at = 0.55 * length
    out = []
    for i in range(n):
        s = i / RATE
        env = min(1.0, s / 0.02) * max(0.0, 1 - s / knock_at) ** 0.8 if s < knock_at else 0.0
        v = slide[i] * env * 0.5
        d = s - knock_at
        if d >= 0:
            f = thunk_hz * (1 - 0.25 * min(1.0, d / 0.08))
            v += 0.9 * math.sin(2 * math.pi * f * d) * math.exp(-d / 0.035)
            v += 0.25 * rng.uniform(-1, 1) * math.exp(-d / 0.006)
        out.append(v)
    out = lowpass(out, 3800)
    tail = int(0.01 * RATE)
    for i in range(tail):
        out[n - 1 - i] *= i / tail
    return normalise(out)


def gauge_click(seed, first_hz, second_hz, gap):
    """A small ratchet click of the gauge needle: two short metal ticks and a faint ring."""
    rng = random.Random(seed)
    n = int(0.16 * RATE)
    pulses = [0.0] * n
    for at, amp in ((0.005, 1.0), (0.005 + gap, 0.7)):
        i = int(at * RATE)
        for j in range(120):
            pulses[i + j] += amp * math.exp(-j / 18.0) * rng.uniform(0.6, 1.0) * (1 if j % 2 == 0 else -1)
    a = biquad_bandpass(pulses, first_hz, 7.0)
    b = biquad_bandpass(pulses, second_hz, 9.0)
    out = []
    for i in range(n):
        s = i / RATE
        ring = 0.05 * math.sin(2 * math.pi * 380 * s) * math.exp(-s / 0.03) if s > 0.005 else 0.0
        out.append(a[i] + 0.6 * b[i] + ring)
    out = highpass(out, 300)
    tail = int(0.02 * RATE)
    for i in range(tail):
        out[n - 1 - i] *= i / tail
    return normalise(out)


def save(path, samples):
    with wave.open(path, 'wb') as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b''.join(int(max(-1.0, min(1.0, v)) * 32767).to_bytes(2, 'little', signed=True)
                               for v in samples))


def lufs(path):
    text = subprocess.run(['ffmpeg', '-hide_banner', '-nostats', '-i', path, '-af', 'ebur128=peak=true', '-f', 'null',
                           '-'], capture_output=True, text=True).stderr
    integrated = float(re.findall(r'^\s+I:\s+(-?[\d.]+) LUFS', text, re.M)[-1])
    peak = float(re.findall(r'^\s+Peak:\s+(-?[\d.inf]+) dBFS', text, re.M)[-1])
    return integrated, peak


def decode(path):
    raw = subprocess.run(['ffmpeg', '-hide_banner', '-loglevel', 'error', '-i', path, '-f', 's16le', '-ac', '1', '-ar',
                          str(RATE), '-'], capture_output=True).stdout
    return [int.from_bytes(raw[i:i + 2], 'little', signed=True) / 32768 for i in range(0, len(raw) - 1, 2)]


def rms_db(samples):
    return 20 * math.log10(math.sqrt(sum(v * v for v in samples) / len(samples)) or 1e-9)


def encode(wav, ogg, target):
    """Two passes: measure the untrimmed encode, then encode again with the gain that reaches the target."""
    os.makedirs(os.path.dirname(ogg), exist_ok=True)
    base = ['ffmpeg', '-hide_banner', '-loglevel', 'error', '-y', '-i', wav]
    tail = ['-c:a', 'libvorbis', '-q:a', '4', '-ac', '1', '-ar', str(RATE), ogg]
    subprocess.run(base + tail, check=True)
    if target is None:
        return
    level, _ = lufs(ogg)
    subprocess.run(base + ['-af', 'volume=%.1fdB' % (target - level)] + tail, check=True)


def seam(core):
    """Largest sample step across the loop wrap, against the 99.9th percentile step inside the loop."""
    steps = sorted(abs(core[i + 1] - core[i]) for i in range(len(core) - 1))
    wrap = abs(core[0] - core[-1])
    return wrap, steps[int(len(steps) * 0.999)]


def main():
    work = sys.argv[1]
    os.makedirs(work, exist_ok=True)
    jobs = []
    belt, core = belt_loop(7101)
    jobs.append(('belt/run', belt, -30.0))
    chute = [chute_drop(7201, 0.32, 1500, 650, 150), chute_drop(7202, 0.36, 1350, 600, 135),
             chute_drop(7203, 0.28, 1650, 720, 165)]
    jobs += [('chute/%d' % (i + 1), s, None) for i, s in enumerate(chute)]
    gauge = [gauge_click(7301, 2300, 1650, 0.035), gauge_click(7302, 2100, 1500, 0.042),
             gauge_click(7303, 2500, 1800, 0.030)]
    jobs += [('gauge/%d' % (i + 1), s, None) for i, s in enumerate(gauge)]
    # Short sounds are too short for an integrated loudness: they are trimmed by RMS to a fixed level.
    rms_target = {'chute': -27.0, 'gauge': -29.0}
    for name, samples, target in jobs:
        kind = name.split('/')[0]
        if target is None:
            samples = [v * 10 ** ((rms_target[kind] - rms_db(samples)) / 20) for v in samples]
        wav = os.path.join(work, name.replace('/', '_') + '.wav')
        save(wav, samples)
        ogg = ASSETS + name + '.ogg'
        encode(wav, ogg, target)
        decoded = decode(ogg)
        level, peak = lufs(ogg)
        print('%-10s %.2f s  peak %6.1f dBFS  RMS %6.1f dBFS  %s' % (
            name, len(decoded) / RATE, peak, rms_db(decoded),
            'I %.1f LUFS' % level if target is not None else '(too short for integrated LUFS)'))
    wrap, typical = seam(core)
    print('belt loop seam (WAV core): wrap step %.4f, 99.9th percentile step inside %.4f' % (wrap, typical))
    loop = decode(ASSETS + 'belt/run.ogg')
    n, o = int(LOOP * RATE), int(OVERLAP * RATE)
    joined = [loop[n + i] + loop[i] for i in range(o)]
    print('belt loop seam (decoded): RMS of the 0.1 s before the seam %.1f dBFS, tail + next head over the overlap'
          ' %.1f dBFS, the 0.1 s after %.1f dBFS' % (rms_db(loop[n - o:n]), rms_db(joined), rms_db(loop[o:2 * o])))
    windows = [rms_db(loop[k * o:(k + 1) * o]) for k in range(1, n // o)]
    print('belt loop: 0.1 s windows inside the loop range %.1f .. %.1f dBFS (the seam should fall in this range)'
          % (min(windows), max(windows)))


main()
