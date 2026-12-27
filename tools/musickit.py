"""What the music of the mod is written and played with (the scores themselves are in gen_music.py).

A piece is a set of parts; a part is one instrument with its notes. The notes are played by FluidSynth on the MuseScore General sound
font (MIT, parts CC0 or public domain; Debian: `apt install libfluidsynth3 musescore-general-soundfont-lossless`), every part into a
channel of its own, and each part is then set to the loudness its role asks for (`db`), so that the balance is a number written in the
score and not whatever the font's samples happen to be. Drones, booms, wind and ticks are synthesised here; iron and wood are the
mod's own recordings (tools/recordings). A hall made of noise is laid over it all, and a loop's tail is folded back onto its beginning.
"""
import ctypes
import glob
import os
import re
import subprocess
import tempfile

import numpy as np
from scipy import signal
from scipy.io import wavfile

SR = 44100
FONT = os.environ.get('MUSIC_FONT', '/usr/share/sounds/sf2/MuseScore_General_Full.sf2')
BLOCK = 64

# name: (bank, program, pan -1..1, how much of the hall, whether loudness follows the breath controller)
INSTRUMENTS = {
    'violins': (21, 49, -0.35, 0.35, True), 'violins2': (26, 49, -0.15, 0.4, True), 'violas': (31, 49, 0.15, 0.35, True),
    'celli': (41, 49, 0.3, 0.3, True), 'basses': (51, 49, 0.35, 0.25, True),
    'violins_f': (20, 48, -0.35, 0.3, False), 'violas_f': (30, 48, 0.15, 0.3, False), 'celli_f': (40, 48, 0.3, 0.25, False), 'basses_f': (50, 48, 0.3, 0.2, False),
    'violins_t': (21, 44, -0.35, 0.4, True), 'violas_t': (31, 44, 0.15, 0.4, True), 'celli_t': (41, 44, 0.3, 0.3, True), 'basses_t': (51, 44, 0.3, 0.3, True),
    'violins_p': (20, 45, -0.3, 0.4, False), 'celli_p': (40, 45, 0.3, 0.35, False), 'basses_p': (50, 45, 0.3, 0.3, False),
    'violin': (18, 40, -0.15, 0.45, True), 'viola': (17, 41, 0.1, 0.45, True), 'cello': (17, 42, 0.15, 0.4, True), 'contrabass': (17, 43, 0.2, 0.3, True),
    'fiddle': (17, 110, -0.1, 0.35, True), 'choir': (17, 52, 0.0, 0.6, True), 'oohs': (17, 53, 0.0, 0.6, True), 'horns': (17, 60, -0.25, 0.45, True),
    'trumpet': (17, 56, 0.15, 0.4, True), 'trombone': (17, 57, 0.25, 0.35, True), 'tuba': (17, 58, 0.2, 0.3, True), 'brass': (17, 61, 0.1, 0.35, True),
    'oboe': (17, 68, 0.05, 0.45, True), 'ehorn': (17, 69, 0.1, 0.45, True), 'bassoon': (17, 70, 0.15, 0.35, True), 'clarinet': (17, 71, -0.1, 0.45, True),
    'flute': (17, 73, -0.1, 0.5, True), 'recorder': (17, 74, -0.1, 0.5, True), 'shakuhachi': (17, 77, -0.1, 0.55, True), 'shenai': (17, 111, 0.05, 0.35, True),
    'organ': (17, 19, 0.0, 0.5, True), 'organ2': (18, 19, 0.0, 0.5, True), 'reed': (17, 20, 0.0, 0.35, True), 'accordion': (17, 21, 0.1, 0.3, True),
    'glass': (17, 92, 0.0, 0.6, True), 'halo': (17, 94, 0.0, 0.6, True), 'warm': (17, 89, 0.0, 0.5, True),
    'harp': (0, 46, -0.3, 0.45, False), 'celesta': (0, 8, 0.3, 0.55, False), 'glock': (0, 9, 0.35, 0.5, False), 'musicbox': (0, 10, 0.2, 0.55, False),
    'vibes': (0, 11, 0.2, 0.55, False), 'dulcimer': (0, 15, -0.2, 0.45, False), 'harpsichord': (0, 6, -0.2, 0.35, False), 'piano': (8, 0, 0.0, 0.5, False),
    'tubular': (0, 14, 0.2, 0.6, False), 'bell': (8, 14, 0.1, 0.65, False), 'timpani': (0, 47, 0.2, 0.4, False), 'taiko': (0, 116, 0.0, 0.35, False),
    'bassdrum': (8, 116, 0.0, 0.4, False), 'woodblock': (0, 115, 0.3, 0.45, False), 'temple': (1, 115, -0.3, 0.45, False), 'kit': (128, 48, 0.0, 0.35, False),
    'snare': (128, 56, -0.1, 0.35, False), 'bagpipe': (0, 109, 0.0, 0.35, False), 'crystal': (0, 98, 0.0, 0.6, False), 'marimba': (0, 12, -0.2, 0.45, False),
}

NAMES = {'C': 0, 'D': 2, 'E': 4, 'F': 5, 'G': 7, 'A': 9, 'B': 11}
QUALITIES = {'': (0, 4, 7), 'm': (0, 3, 7), '7': (0, 4, 7, 10), 'm7': (0, 3, 7, 10), 'maj7': (0, 4, 7, 11), 'dim': (0, 3, 6), 'sus': (0, 5, 7), 'sus2': (0, 2, 7),
             '5': (0, 7), 'm9': (0, 3, 7, 14), 'add9': (0, 4, 7, 14), 'mM': (0, 3, 7, 11), '+': (0, 4, 8)}


def pitch(name):
    m = re.fullmatch(r'([A-G])([#b]?)(-?\d)', name)
    return NAMES[m[1]] + {'#': 1, 'b': -1, '': 0}[m[2]] + 12 * (int(m[3]) + 1)


def hz(p):
    return 440.0 * 2 ** ((p - 69) / 12)


def chord(name):
    """(root's pitch class, its notes as steps over the root, the bass's pitch class)"""
    m = re.fullmatch(r'([A-G][#b]?)([a-zM0-9+]*)(?:/([A-G][#b]?))?', name)
    root = pitch(m[1] + '0') % 12
    return root, QUALITIES[m[2]], pitch(m[3] + '0') % 12 if m[3] else root


def melody(text, beats):
    """'D4:3 F4:1 | -:2 E4:2' -> [(beat, pitch or None, length)]; every bar is counted, so that a slip of the pen does not shift the rest."""
    out, at = [], 0.0
    for n, bar in enumerate(text.split('|')):
        start = at
        for token in bar.split():
            name, length = token.split(':')
            out.append((at, None if name == '-' else pitch(name), float(length)))
            at += float(length)
        full = at - start
        assert abs(full / beats - round(full / beats)) < 1e-6 and full > 0, f'bar {n + 1} of "{text[:40]}..." holds {full} beats, not {beats}'
    return out


class Piece:
    def __init__(self, name, bpm, beats, loop=True, seed=1, hall=2.6, wet=1.0, lufs=-17.0, tail=7.0, shift=0):
        self.name, self.bpm, self.beats, self.loop, self.hall, self.wet, self.lufs, self.tail = name, bpm, beats, loop, hall, wet, lufs, tail
        self.rng = np.random.default_rng(seed)
        self.parts = {}                   # key -> dict(inst, db, notes, breath)
        self.layers = []                  # (at in seconds, array (n) or (n, 2), gain, pan, send)
        self.shift = shift                # semitones the whole piece is played higher
        self.bars = 0

    def sec(self, bar, beat=0.0):
        return (bar * self.beats + beat) * 60.0 / self.bpm

    # ------------------------------------------------------------ notes
    def part(self, key, inst=None, db=-24.0):
        if key not in self.parts:
            self.parts[key] = dict(inst=inst or key, db=db, notes=[], breath=[])
        return self.parts[key]

    def note(self, part, bar, beat, p, length, vel, loose=0.007, fixed=False):
        at = max(0.0, self.sec(bar, beat) + self.rng.normal(0, loose))
        part['notes'].append((at, p + (0 if fixed else self.shift), self.sec(0, length), int(np.clip(vel + self.rng.normal(0, 3), 8, 127))))
        self.bars = max(self.bars, int(bar + beat / self.beats + 1e-6) + 1)          # (what rings on past the last bar is the tail's)

    def breathe(self, part, bar, beat, length, a, b, c, peak=0.45):
        """The loudness of a held note: from a to b at its peak, down to c."""
        part['breath'].append((self.sec(bar, beat), self.sec(0, length), a, b, c, peak))

    def mel(self, key, bar, text, inst=None, db=-20.0, vel=88, octave=0, gate=0.98, shape=(0.72, 1.0, 0.7), up=0):
        part = self.part(key, inst, db)
        for at, p, length in melody(text, self.beats):
            if p is None:
                continue
            strong = 1.06 if at % self.beats < 1e-6 else 1.0
            self.note(part, bar, at, p + 12 * octave + up, length * gate, vel * strong, 0.009)
            if length >= 0.75:
                self.breathe(part, bar, at, length, shape[0], shape[1], shape[2], 0.35)
            else:
                self.breathe(part, bar, at, length, 0.92, 0.92, 0.88)

    def pad(self, key, bar, chords, inst=None, db=-25.0, low='G3', vel=80, voices=3, each=1.0, shape=(0.55, 0.85, 0.55), drop_root=False):
        """Held chords, every voice going to the nearest note of the next."""
        part = self.part(key, inst, db)
        lo = pitch(low)
        last = None
        for i, name in enumerate(chords.split() if isinstance(chords, str) else chords):
            root, steps, _ = chord(name)
            classes = [(root + s) % 12 for s in steps][1 if drop_root else 0:]
            pool = [p for p in range(lo, lo + 24) if p % 12 in classes]
            if last is None:
                notes = pool[:voices]
            else:
                notes, left = [], list(pool)
                for v in last:
                    if left:
                        n = min(left, key=lambda q: (abs(q - v) + (4 if q % 12 in {x % 12 for x in notes} else 0), q))
                        notes.append(n)
                        left.remove(n)
                notes.sort()
                if sum(notes) / len(notes) > lo + 15:           # (voices that have climbed are taken back down)
                    notes = pool[:voices]
            for n in notes:
                self.note(part, bar + i * each, 0, n, each * self.beats * 1.0, vel, 0.012)
            self.breathe(part, bar + i * each, 0, each * self.beats, *shape)
            last = notes

    def ost(self, key, bar, chords, pattern, inst=None, db=-23.0, low='D2', step=0.5, vel=84, gate=0.6, each=1):
        """A figure over the harmony: steps of the chord (1 3 5 7 8 10), or semitones over its root (+1), '.' a rest, '!' an accent."""
        part = self.part(key, inst, db)
        lo = pitch(low)
        tokens = pattern.split()
        for i, name in enumerate(chords.split() if isinstance(chords, str) else chords):
            root, steps, bass = chord(name)
            base = lo + (root - lo) % 12
            count = int(round(each * self.beats / step))
            for k in range(count):
                token = tokens[(i * count + k) % len(tokens)] if len(tokens) > count else tokens[k % len(tokens)]
                if token == '.':
                    continue
                hard = token.endswith('!')
                token = token.rstrip('!')
                if token[0] in '+-':
                    p = base + int(token)
                else:
                    d = int(token)
                    p = base + {1: 0, 3: steps[1] if len(steps) > 2 else 7, 5: steps[2] if len(steps) > 2 else 7, 7: steps[3] if len(steps) > 3 and steps[3] < 12 else 10,
                                8: 12, 10: 12 + (steps[1] if len(steps) > 2 else 7), 12: 12 + (steps[2] if len(steps) > 2 else 7), 15: 24}[d]
                self.note(part, bar + i * each, k * step, p, step * gate, vel * (1.18 if hard else 0.92 if k * step % 1 else 1.0), 0.005)
                if INSTRUMENTS[part['inst']][4]:
                    self.breathe(part, bar + i * each, k * step, step, 0.95, 0.95, 0.9)

    def bass(self, key, bar, chords, inst='basses', db=-22.0, low='E1', pattern=None, step=0.5, vel=86, each=1, shape=(0.85, 0.9, 0.7)):
        part = self.part(key, inst, db)
        lo = pitch(low)
        for i, name in enumerate(chords.split() if isinstance(chords, str) else chords):
            _, _, b = chord(name)
            p = lo + (b - lo) % 12
            if pattern is None:
                self.note(part, bar + i * each, 0, p, each * self.beats * 0.99, vel)
                self.breathe(part, bar + i * each, 0, each * self.beats, *shape)
            else:
                for k, c in enumerate(pattern):
                    if c in 'xXo':
                        q = p + (12 if c == 'o' else 0)
                        self.note(part, bar + i * each, k * step, q, step * 0.85, vel * (1.15 if c == 'X' else 1.0), 0.005)
                        self.breathe(part, bar + i * each, k * step, step, 0.95, 0.95, 0.85)

    def drum(self, key, bar, bars, pattern, inst=None, note='C3', db=-22.0, step=0.5, vel=92, ring=1.0, fixed=True):
        """X hard, x middling, . nothing, - soft; the pattern may be several bars long."""
        part = self.part(key, inst, db)
        p = note if isinstance(note, int) else pitch(note)
        per = int(round(self.beats / step))
        for b in range(bars):
            for k in range(per):
                c = pattern[(b * per + k) % len(pattern)]
                if c in 'Xx-':
                    self.note(part, bar + b, k * step, p, ring, vel * {'X': 1.18, 'x': 0.92, '-': 0.6}[c], 0.004, fixed)

    def roll(self, key, bar, beat, length, inst='timpani', note='D2', db=-24.0, a=30, b=110, step=0.125, fixed=False):
        """A roll that grows."""
        part = self.part(key, inst, db)
        n = int(length / step)
        for k in range(n):
            self.note(part, bar, beat + k * step, pitch(note), step * 2, a + (b - a) * (k / max(1, n - 1)) ** 1.6, 0.003, fixed)

    def arp(self, key, bar, chords, order, inst='harp', db=-24.0, low='D3', step=0.5, vel=70, ring=3.0, each=1):
        """Broken chords that ring on: the order counts the chord's notes upward from the low note."""
        part = self.part(key, inst, db)
        lo = pitch(low)
        for i, name in enumerate(chords.split() if isinstance(chords, str) else chords):
            root, steps, _ = chord(name)
            classes = {(root + s) % 12 for s in steps}
            first = next(p for p in range(lo, lo + 12) if p % 12 == root)
            pool = [p for p in range(first, first + 48) if p % 12 in classes]
            for k in range(int(round(each * self.beats / step))):
                token = order[k % len(order)]
                if token != '.':
                    self.note(part, bar + i * each, k * step, pool[int(token, 16)], ring, vel * (1.0 if k else 1.12), 0.012)

    # ------------------------------------------------------------ what no instrument plays
    def lay(self, bar, beat, x, gain, pan=0.0, send=0.4):
        self.layers.append((self.sec(bar, beat), x, gain, pan, send))

    def drone(self, bar, bars, notes, gain=0.05, bright=500.0, send=0.4, swell=0.5):
        """A held chord of detuned saws, dark, moving slowly and never twice the same way in the two ears."""
        n = int(self.sec(bars) * SR)
        t = np.arange(n) / SR
        out = np.zeros((n, 2))
        for name in notes.split():
            f = hz(pitch(name) + self.shift)
            for side in (0, 1):
                for detune in (-0.0035, 0.0, 0.0041):
                    phase = self.rng.random()
                    wander = 1 + detune + 0.0012 * np.sin(2 * np.pi * (0.05 + 0.07 * self.rng.random()) * t + 6 * self.rng.random())
                    out[:, side] += 2 * ((np.cumsum(f * wander) / SR + phase) % 1.0) - 1
        slow = 0.5 + 0.5 * np.sin(2 * np.pi * t / max(8.0, self.sec(bars) / 3) - np.pi / 2)
        dark = signal.sosfilt(signal.butter(4, bright * 0.45, fs=SR, output='sos'), out, axis=0)
        light = signal.sosfilt(signal.butter(3, bright * 1.6, fs=SR, output='sos'), out, axis=0)
        out = dark * (1 - swell * slow)[:, None] + light * (swell * slow)[:, None] * 0.7
        edge = min(n // 3, int(2.5 * SR))
        env = np.ones(n)
        env[:edge] = np.sin(np.linspace(0, np.pi / 2, edge)) ** 2
        env[-edge:] *= np.cos(np.linspace(0, np.pi / 2, edge)) ** 2
        self.lay(bar, 0, out * env[:, None] / (np.sqrt(np.mean(out ** 2)) + 1e-9), gain, 0.0, send)
        self.bars = max(self.bars, bar + bars)

    def wind(self, bar, bars, gain=0.02, centre=500.0, depth=0.6, rate=0.09, send=0.3):
        n = int(self.sec(bars) * SR)
        t = np.arange(n) / SR
        out = np.zeros((n, 2))
        for side in (0, 1):
            x = self.rng.normal(0, 1, n)
            low = signal.sosfilt(signal.butter(2, [centre * 0.5, centre], 'band', fs=SR, output='sos'), x)
            high = signal.sosfilt(signal.butter(2, [centre, centre * 2.4], 'band', fs=SR, output='sos'), x)
            m = 0.5 + 0.5 * np.sin(2 * np.pi * rate * t + side * 0.9 + 5 * self.rng.random()) * np.sin(2 * np.pi * rate * 0.37 * t + 2)
            out[:, side] = low * (1 - depth * m) + high * depth * m * 0.8
        edge = min(n // 3, int(3 * SR))
        env = np.ones(n)
        env[:edge] = np.linspace(0, 1, edge)
        env[-edge:] *= np.linspace(1, 0, edge)
        self.lay(bar, 0, out * env[:, None] / (np.sqrt(np.mean(out ** 2)) + 1e-9), gain, 0.0, send)

    def boom(self, bar, beat=0.0, gain=0.35, f=48.0, length=2.2):
        t = np.arange(int(length * SR)) / SR
        x = np.sin(2 * np.pi * np.cumsum(f * (1 + 1.4 * np.exp(-t * 26))) / SR) * np.exp(-t * 3.2 / length * 1.6)
        x += signal.sosfilt(signal.butter(2, 320, fs=SR, output='sos'), self.rng.normal(0, 1, len(t))) * np.exp(-t * 30) * 0.9
        x[:40] *= np.linspace(0, 1, 40)
        self.lay(bar, beat, x, gain, 0.0, 0.35)

    def clip(self, bar, beat, group, k, gain=0.25, pan=0.0, send=0.5, rate=1.0, length=None):
        """One of the mod's recordings (iron, steel, wood...), played at another speed if asked."""
        files = sorted(glob.glob(f'{os.path.dirname(os.path.abspath(__file__))}/recordings/{group}/*'))
        x = decode(files[k % len(files)])
        if rate != 1.0:
            x = np.interp(np.arange(0, len(x) - 1, rate), np.arange(len(x)), x)
        if length:
            x = x[:int(length * SR)] * np.linspace(1, 0, min(len(x), int(length * SR))) ** 0.7
        self.lay(bar, beat, x / (np.max(np.abs(x)) + 1e-9), gain, pan, send)

    def hits(self, bar, bars, pattern, group, ks, gain=0.2, step=0.5, pan=0.0, send=0.5, rate=1.0, length=None):
        per = int(round(self.beats / step))
        n = 0
        for b in range(bars):
            for k in range(per):
                c = pattern[(b * per + k) % len(pattern)]
                if c in 'Xx-':
                    self.clip(bar + b, k * step, group, ks[n % len(ks)], gain * {'X': 1.0, 'x': 0.65, '-': 0.35}[c], pan, send, rate * (1 + self.rng.normal(0, 0.01)), length)
                    n += 1

    # ------------------------------------------------------------ playing
    def render(self):
        bars = int(np.ceil(self.bars - 1e-3))
        body = int(self.sec(bars) * SR)
        total = body + int(self.tail * SR)
        stems = play(self.parts, total)
        dry, wet = np.zeros((total, 2)), np.zeros((total, 2))
        self.report = []
        for key, part in self.parts.items():
            x = stems[key]
            _, _, pan, send, _ = INSTRUMENTS[part['inst']]
            loud = active(x)
            gain = 10 ** ((part['db'] - loud) / 20)
            x = pan_to(x * gain, pan)
            dry += x * (1 - send * 0.35)
            wet += x * send
            self.report.append((key, loud, part['db']))
        for at, x, gain, pan, send in self.layers:
            j = int(at * SR)
            x = x if x.ndim == 2 else np.repeat(x[:, None], 2, 1)
            x = pan_to(x[:total - j] * gain, pan)
            dry[j:j + len(x)] += x * (1 - send * 0.35)
            wet[j:j + len(x)] += x * send
        out = dry + hall(wet, self.hall) * self.wet
        if self.loop:
            out[:total - body] += out[body:]
            out = out[:body]
        else:
            fade = int(2.5 * SR)
            out[-fade:] *= np.cos(np.linspace(0, np.pi / 2, fade))[:, None] ** 2
        return master(out, self.lufs, self.loop)


_clips = {}


def decode(path):
    if path not in _clips:
        raw = subprocess.run(['ffmpeg', '-loglevel', 'error', '-i', path, '-ac', '1', '-ar', str(SR), '-f', 'f32le', '-'], stdout=subprocess.PIPE, check=True).stdout
        _clips[path] = np.frombuffer(raw, np.float32).astype(float)
    return _clips[path].copy()


def pan_to(x, pan):
    a = (pan + 1) * np.pi / 4
    return np.stack([x[:, 0] * np.cos(a), x[:, 1] * np.sin(a)], 1) * np.sqrt(2)


# ---------------------------------------------------------------- the synthesiser
_lib = None


def _fluid():
    global _lib
    if _lib is None:
        lib = ctypes.CDLL('libfluidsynth.so.3')
        lib.new_fluid_settings.restype = lib.new_fluid_synth.restype = ctypes.c_void_p
        lib.new_fluid_synth.argtypes = [ctypes.c_void_p]
        lib.fluid_settings_setint.argtypes = [ctypes.c_void_p, ctypes.c_char_p, ctypes.c_int]
        lib.fluid_settings_setnum.argtypes = [ctypes.c_void_p, ctypes.c_char_p, ctypes.c_double]
        lib.fluid_synth_sfload.argtypes = [ctypes.c_void_p, ctypes.c_char_p, ctypes.c_int]
        lib.fluid_synth_program_select.argtypes = [ctypes.c_void_p] + [ctypes.c_int] * 4
        lib.fluid_synth_noteon.argtypes = lib.fluid_synth_cc.argtypes = [ctypes.c_void_p] + [ctypes.c_int] * 3
        lib.fluid_synth_noteoff.argtypes = [ctypes.c_void_p] + [ctypes.c_int] * 2
        lib.fluid_synth_nwrite_float.argtypes = [ctypes.c_void_p, ctypes.c_int] + [ctypes.c_void_p] * 4
        lib.delete_fluid_synth.argtypes = lib.delete_fluid_settings.argtypes = [ctypes.c_void_p]
        lib.fluid_set_log_function.argtypes = [ctypes.c_int, ctypes.c_void_p, ctypes.c_void_p]
        lib.fluid_set_log_function.restype = ctypes.c_void_p
        lib.fluid_set_log_function(2, None, None)
        _lib = lib
    return _lib


def play(parts, total):
    """Every part in a channel and an output of its own: {key: (samples, 2)}."""
    lib = _fluid()
    count = len(parts)
    channels = max(16, -(-count // 16) * 16)
    settings = lib.new_fluid_settings()
    lib.fluid_settings_setint(settings, b'synth.midi-channels', channels)
    lib.fluid_settings_setint(settings, b'synth.audio-channels', channels)
    lib.fluid_settings_setint(settings, b'synth.audio-groups', channels)
    lib.fluid_settings_setint(settings, b'synth.reverb.active', 0)
    lib.fluid_settings_setint(settings, b'synth.chorus.active', 0)
    lib.fluid_settings_setint(settings, b'synth.polyphony', 400)
    lib.fluid_settings_setint(settings, b'synth.dynamic-sample-loading', 1)
    lib.fluid_settings_setnum(settings, b'synth.gain', 0.4)
    lib.fluid_settings_setnum(settings, b'synth.sample-rate', float(SR))
    synth = lib.new_fluid_synth(settings)
    font = lib.fluid_synth_sfload(synth, FONT.encode(), 1)
    assert font >= 0, f'no sound font at {FONT}'
    events = []
    for c, part in enumerate(parts.values()):
        bank, program, _, _, breath = INSTRUMENTS[part['inst']]
        assert lib.fluid_synth_program_select(synth, c, font, bank, program) == 0, part['inst']
        notes = sorted(part['notes'])
        for i, (at, p, length, vel) in enumerate(notes):
            end = at + length
            for later in notes[i + 1:]:                  # the same key struck again: the first is let go before it
                if later[0] >= end:
                    break
                if later[1] == p and later[0] > at:
                    end = later[0] - 0.005
            events += [(at, 2, c, p, vel), (end, 0, c, p, 0)]
        if breath:
            for at, length, a, b, z, peak in part['breath']:
                for k in range(max(2, int(length / 0.045))):
                    u = k / max(2, int(length / 0.045))
                    v = a + (b - a) * np.sin(np.pi / 2 * u / peak) if u < peak else b + (z - b) * (1 - np.cos(np.pi / 2 * (u - peak) / (1 - peak)))
                    events.append((max(0.0, at - 0.012) + u * length, 1, c, 2, int(np.clip(v * 118, 1, 127))))
    events.sort(key=lambda e: (e[0], e[1]))
    left = np.zeros((channels, total + BLOCK), np.float32)
    right = np.zeros((channels, total + BLOCK), np.float32)
    pointers = ctypes.c_void_p * channels
    fx = np.zeros((channels, 65536), np.float32)
    at = i = 0
    while at < total:
        while i < len(events) and events[i][0] * SR <= at:
            _, kind, c, a, b = events[i]
            (lib.fluid_synth_noteon if kind == 2 else lib.fluid_synth_cc)(synth, c, a, b) if kind else lib.fluid_synth_noteoff(synth, c, a)
            i += 1
        until = total if i == len(events) else min(total, int(events[i][0] * SR) + 1)
        n = min(65536 // BLOCK, max(1, -(-(until - at) // BLOCK))) * BLOCK
        n = min(n, left.shape[1] - at)
        l = pointers(*[left.ctypes.data + (ch * left.shape[1] + at) * 4 for ch in range(channels)])
        r = pointers(*[right.ctypes.data + (ch * left.shape[1] + at) * 4 for ch in range(channels)])
        f = pointers(*[fx.ctypes.data + ch * 65536 * 4 for ch in range(channels)])
        lib.fluid_synth_nwrite_float(synth, n, l, r, f, f)
        at += n
    lib.delete_fluid_synth(synth)
    lib.delete_fluid_settings(settings)
    return {key: np.stack([left[c, :total], right[c, :total]], 1).astype(float) for c, key in enumerate(parts)}


# ---------------------------------------------------------------- the hall, loudness, the last touch
def hall(x, seconds):
    """A big stone room: noise dying away, the high end sooner than the low, a little later than the sound itself."""
    rng = np.random.default_rng(7)
    n = int(seconds * 1.25 * SR)
    t = np.arange(n) / SR
    ir = np.zeros((n, 2))
    for lo, hi, share, level in ((60, 250, 1.15, 0.9), (250, 1000, 1.0, 1.0), (1000, 3500, 0.72, 0.8), (3500, 9000, 0.4, 0.45)):
        band = signal.sosfilt(signal.butter(2, [lo, hi], 'band', fs=SR, output='sos'), rng.normal(0, 1, (n, 2)), axis=0)
        ir += band / np.sqrt(np.mean(band ** 2)) * np.exp(-6.9 * t / (seconds * share))[:, None] * level
    build = int(0.03 * SR)
    ir[:build] *= np.linspace(0.2, 1, build)[:, None]
    ir = np.concatenate([np.zeros((int(0.022 * SR), 2)), ir])
    ir /= np.sqrt(np.sum(ir ** 2, 0))
    return np.stack([signal.fftconvolve(x[:, c], ir[:, c])[:len(x)] for c in (0, 1)], 1)


def weigh(x):
    """The ear's weighting of loudness (ITU-R BS.1770), as filters at 48 kHz are for 44.1."""
    b, a = [1.5308412300, -2.6509799951, 1.1690790799], [1.0, -1.6636551132, 0.7125954280]
    x = signal.lfilter(b, a, x, axis=0)
    return signal.lfilter([1.0, -2.0, 1.0], [1.0, -1.9891696736, 0.9891990357], x, axis=0)


def blocks(x):
    y = weigh(x) ** 2
    n, hop = int(0.4 * SR), int(0.1 * SR)
    c = np.concatenate([[0], np.cumsum(np.sum(y, 1))])
    starts = np.arange(0, max(1, len(x) - n), hop)
    return (c[np.minimum(starts + n, len(x))] - c[starts]) / n


def loudness(x):
    p = blocks(x)
    p = p[p > 10 ** ((-70 + 0.691) / 10)]
    if not len(p):
        return -99.0
    p = p[p > np.mean(p) * 0.1]
    return -0.691 + 10 * np.log10(np.mean(p))


def active(x):
    """How loud a part is while it plays."""
    p = blocks(x)
    top = np.max(p)
    if top < 1e-10:
        return 0.0
    return -0.691 + 10 * np.log10(np.mean(p[p > top * 0.03]))


def shelf(f, db):
    """A high shelf, as the cookbook has it."""
    A, w = 10 ** (db / 40), 2 * np.pi * f / SR
    c, k = np.cos(w), np.sin(w) / np.sqrt(2) * 2 * np.sqrt(A)
    b = [A * ((A + 1) + (A - 1) * c + k), -2 * A * ((A - 1) + (A + 1) * c), A * ((A + 1) + (A - 1) * c - k)]
    a = [(A + 1) - (A - 1) * c + k, 2 * ((A - 1) - (A + 1) * c), (A + 1) - (A - 1) * c - k]
    return np.array(b) / a[0], np.array(a) / a[0]


def master(x, lufs, loop):
    if loop:                                                             # (filters start as if the loop had already been round)
        pre = int(0.5 * SR)
        x = np.concatenate([x[-pre:], x])
    x = signal.sosfilt(signal.butter(2, 32, 'high', fs=SR, output='sos'), x, axis=0)
    x = signal.sosfilt(signal.butter(2, 15000, fs=SR, output='sos'), x, axis=0)
    b, a = shelf(2600.0, 3.5)
    x = signal.lfilter(b, a, x, axis=0)                                  # (the font is dark, and the hall darker)
    if loop:
        x = x[pre:]
    middle, side = x.mean(1, keepdims=True), (x[:, :1] - x[:, 1:]) / 2
    x = middle + side * np.array([[0.65, -0.65]])                        # (its samples are recorded very wide: in headphones too wide)
    for _ in range(2):
        x = x * 10 ** ((lufs - loudness(x)) / 20)
        # a limiter that looks ahead: the gain is let down before a peak and comes back slowly
        peak = np.max(np.abs(x), 1)
        need = np.minimum(1.0, 0.84 / np.maximum(peak, 1e-9))
        look = int(0.006 * SR)
        from scipy.ndimage import minimum_filter1d, uniform_filter1d
        mode = 'wrap' if loop else 'nearest'
        g = uniform_filter1d(minimum_filter1d(need, look * 2 + 1, mode=mode), look, mode=mode)
        slow = uniform_filter1d(minimum_filter1d(need, int(0.12 * SR), mode=mode), int(0.12 * SR), mode=mode)
        x = x * np.minimum(g, slow)[:, None]
    return np.clip(x, -0.98, 0.98)


def write(x, path, quality=1):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    wav = tempfile.mktemp(suffix='.wav')
    wavfile.write(wav, SR, (x * 32767).astype(np.int16))
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', wav, '-map_metadata', '-1', '-c:a', 'libvorbis', '-q:a', str(quality), path], check=True)
    os.remove(wav)
