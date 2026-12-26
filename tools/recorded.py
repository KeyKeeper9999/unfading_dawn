"""Real iron, wood, water and air for gen_sounds.py: short field recordings (tools/recordings, CC0, cut by cut_recordings.py)
given the size and the length a sound asks for. Which clip a call gets follows from what it asks for, so a sound comes out
the same every time; `take(k)` turns the choice, for the second and third version of one sound."""
import functools
import glob
import os
import subprocess
import zlib

import numpy as np
from scipy import signal

SR = 44100
HERE = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'recordings')
_take = 0
used = False            # set by every clip played: gen_sounds.py asks it which sounds stand on recordings


def take(k):
    global _take
    _take = k


@functools.lru_cache(None)
def group(name):
    out = []
    for f in sorted(glob.glob(f'{HERE}/{name}/*.flac')):
        raw = subprocess.run(['ffmpeg', '-loglevel', 'error', '-i', f, '-f', 's16le', '-'], capture_output=True, check=True).stdout
        out.append(np.frombuffer(raw, np.int16) / 32768.0)
    assert out, name
    return out


@functools.lru_cache(None)
def centre(name, i):
    """The middle of a clip's brightness, in Hz: half of its strength lies under it."""
    x = group(name)[i]
    p = np.abs(np.fft.rfft(x)) ** 2
    return float(np.fft.rfftfreq(len(x), 1 / SR)[np.searchsorted(np.cumsum(p), p.sum() / 2)])


@functools.lru_cache(None)
def swell(name, i):
    """Of something passing: when it is loudest and how long it is heard (above a tenth of that), in seconds."""
    x = group(name)[i]
    e = np.sqrt(np.convolve(x ** 2, np.ones(1323) / 1323, 'same'))
    on = np.nonzero(e > e.max() * 0.1)[0]
    return e.argmax() / SR, (on[-1] - on[0]) / SR


def speed(x, by):
    """Played faster (higher, shorter) or slower (lower, longer), as a smaller or a larger thing would sound."""
    if abs(by - 1) < 0.01:
        return x.copy()
    if by > 1:
        x = signal.sosfiltfilt(signal.butter(4, min(0.98, 0.95 / by), output='sos'), x)
    return np.interp(np.arange(0, len(x) - 1, by), np.arange(len(x)), x)


def pick(name, *key):
    global used
    used = True
    n = len(group(name))
    return (zlib.crc32(repr((name,) + key).encode()) + _take * (1 if n < 4 else 3 if n % 3 else 5)) % n


def fit(x, dur, tail=0.35):
    """Cut to the length asked for, with the ring let down and not chopped."""
    n = int(SR * dur)
    out = np.zeros(n)
    x = x[:n].copy()
    k = max(1, int(len(x) * tail))
    x[-k:] *= np.cos(np.linspace(0, np.pi / 2, k)) ** 2
    out[:len(x)] = x
    return out


def hit(name, dur, freq=None, key=(), least=0.5, most=1.7, by=None):
    """One struck thing of a group; freq draws it towards a size (half the way: a clip keeps some of its own)."""
    i = pick(name, dur, freq, *key)
    if by is None:
        by = 1.0 if freq is None else float(np.clip((freq / centre(name, i)) ** 0.5, least, most))
    return fit(speed(group(name)[i], by), dur)


def stretch(x, by, n=1024):
    """Longer or shorter at the same pitch (a phase vocoder): for a swing, which is all air and has no blow to smear."""
    if abs(by - 1) < 0.03:
        return x.copy()
    hop, win = n // 4, np.hanning(n)
    x = np.concatenate([np.zeros(n), x, np.zeros(2 * n)])
    frames = np.array([np.fft.rfft(win * x[i:i + n]) for i in range(0, len(x) - n, hop)])
    step = 2 * np.pi * hop * np.arange(n // 2 + 1) / n
    at = np.arange(0, len(frames) - 1.001, 1 / by)
    phase, out = np.angle(frames[0]), np.zeros(len(at) * hop + n)
    for k, a in enumerate(at):
        f, g = frames[int(a)], frames[int(a) + 1]
        m = abs(f) + (a % 1) * (abs(g) - abs(f))
        out[k * hop:k * hop + n] += win * np.fft.irfft(m * np.exp(1j * phase))
        turn = np.angle(g) - np.angle(f) - step
        phase = phase + step + turn - 2 * np.pi * np.round(turn / (2 * np.pi))
    return out[int(n * by):] / 1.5


def air(dur, hi, peak_at=0.5, key=()):
    """A swing: something thin (hi from 2000 up) or something with weight, as long as the blow lasts and loudest where asked.
    Two go by together: the body of the swing, and over it the hiss of the edge, a little ahead. Both keep near the pitch they
    were recorded at - slowed down, a swing is only a thud - and are drawn out in time instead."""
    thin = hi >= 2000
    out = np.zeros(int(SR * dur))
    body = float(np.clip(hi * 0.45, 420, 900)) if not thin else float(np.clip(hi * 0.42, 1000, 2400))
    for n, (name, gain, hz, early) in enumerate((('swish' if thin else 'swing', 1.0, body, 0.0), ('hiss', 0.7 if thin else 0.5, body * 3.2, 0.02))):
        i = pick(name, dur, hi, n, *key)
        by = float(np.clip(hz / centre(name, i), 0.62, 1.7))
        peak, wide = swell(name, i)
        longer = float(np.clip(0.55 * dur * by / wide, 0.7, 2.6))
        x = stretch(speed(group(name)[i], by), longer)
        e = np.sqrt(np.convolve(x ** 2, np.ones(1323) / 1323, 'same'))
        at = int(SR * (peak_at - early) * dur) - int(e.argmax())
        if at < 0:
            x, at = x[-at:].copy(), 0
            k = min(len(x), int(0.02 * SR))
            x[:k] *= np.linspace(0, 1, k)
        x = fit(x, max(0.02, (len(out) - at) / SR), 0.2)[:len(out) - at]
        out[at:at + len(x)] += x / (np.max(np.abs(x)) + 1e-9) * gain
    return out


def loose(dur, count, freq, seed=0):
    """Loose iron: knocks of plates scattered over the time, over a harness being stirred."""
    r = np.random.default_rng(4000 + seed + 97 * _take)
    out = np.zeros(int(SR * dur))
    i = pick('harness', dur, count, freq, seed)
    by = float(np.clip((freq / 1900) ** 0.5, 0.6, 1.6))
    out += fit(speed(group('harness')[i], by), dur) * min(0.8, 0.25 + 0.05 * count)
    for n in range(min(count, 14)):
        at = float(r.uniform(0, dur * 0.7))
        x = hit('plate', min(0.5, dur - at), freq * float(r.uniform(0.6, 1.5)), (seed, n)) * float(r.uniform(0.15, 0.5))
        j = int(at * SR)
        out[j:j + len(x)] += x[:len(out) - j]
    return out


def links(dur, count, seed=0, by=0.5):
    """A chain, let out or hauled: heavier than the one that was recorded."""
    r = np.random.default_rng(4300 + seed + 97 * _take)
    out = np.zeros(int(SR * dur))
    for n in range(max(1, min(5, round(count / 3)))):
        at = 0.0 if n == 0 else float(r.uniform(0, dur * 0.7))
        i = pick('chain', dur, count, seed, n)
        x = fit(speed(group('chain')[i], by * float(r.uniform(0.85, 1.15)) * (1.0 if len(group('chain')[i]) > SR * 0.5 else 1.6)), dur - at) * float(r.uniform(0.5, 1.0))
        j = int(at * SR)
        out[j:j + len(x)] += x[:len(out) - j]
    return out


def church(freq, dur, take_of=1):
    """A great bell. The clips ring at 300 and 310; one far lower keeps its strike by a second, an octave up and soon gone."""
    global used
    used = True
    x, own = group('bell')[take_of], (300.0, 310.0)[take_of]
    low = fit(speed(x, freq / own), dur, 0.5)
    high = fit(speed(x, 2 * freq / own), dur, 0.7) * np.exp(-np.arange(int(SR * dur)) / (SR * dur * 0.22))
    under = signal.sosfiltfilt(signal.butter(2, 1.6 * freq, fs=SR, output='sos'), low)     # (its own note first, and the colours over it after)
    return (low * 0.6 + under * 1.2 + 0.25 * high) * 2.0
