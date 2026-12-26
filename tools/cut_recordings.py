#!/usr/bin/env python3
"""Cuts the field recordings the mod's sounds are built on out of a library of FSD50K's CC0 recordings (the folders
fsd50k-dev and fsd50k-eval, as the sound-effects skill imports them) and writes them to tools/recordings/ with a list of where each came from.
Needed only to add or change a clip: gen_sounds.py reads the clips from the repository.
    python3 tools/cut_recordings.py LIBRARY"""
import json
import os
import shutil
import subprocess
import sys

import numpy as np
from scipy import signal
from scipy.io import wavfile

SR = 44100
OUT = 'tools/recordings'

# group: (recording, start, seconds, high-pass)
CLIPS = {
    # heavy iron: a beam on a beam, a sheet struck, a sledge
    'iron': [('340493', 0.80, 0.58, 60), ('340493', 1.39, 0.58, 60), ('340493', 2.58, 0.56, 60), ('340493', 3.14, 0.54, 60), ('340493', 4.24, 0.55, 60),
             ('340495', 0.15, 0.63, 50), ('340495', 0.78, 0.66, 50), ('340495', 1.44, 0.65, 50), ('319529', 0.0, 1.6, 60), ('386219', 0.0, 0.74, 60),
             ('329962', 0.0, 1.1, 80), ('104003', 0.21, 1.6, 60)],
    # iron that is held or lies on something: it knocks and hardly rings
    'dull': [('379007', 0.13, 0.35, 50), ('379007', 1.41, 0.5, 50), ('379007', 2.60, 0.3, 50), ('164573', 0.18, 0.9, 80), ('164578', 0.07, 0.7, 80), ('364775', 0.62, 0.6, 80)],
    # an anvil, a chisel's head: small hard steel
    'steel': [('386116', 0.0, 1.2, 150), ('386111', 0.0, 1.2, 150), ('321889', 2.53, 2.2, 200), ('321889', 5.22, 2.2, 200), ('176227', 1.27, 1.1, 200),
              ('176227', 6.09, 1.1, 200), ('176227', 9.73, 1.1, 200), ('420102', 1.66, 0.7, 200), ('434339', 5.73, 1.3, 200), ('386215', 0.0, 0.7, 200)],
    # an edge on an edge
    'blade': [('326802', 0.09, 0.19, 500), ('326802', 0.37, 0.9, 500), ('118799', 0.0, 1.5, 400), ('118795', 0.33, 1.0, 400), ('412430', 1.33, 0.9, 400)],
    # plates of a harness, one knock each
    'plate': [('59317', 0.32, 0.9, 200), ('59317', 3.18, 0.9, 200), ('59317', 4.48, 0.9, 200), ('59317', 7.93, 0.8, 200), ('59317', 8.75, 0.9, 200),
              ('59317', 9.74, 0.41, 200), ('386218', 0.0, 0.7, 200), ('329961', 0.0, 0.8, 150)],
    # loose iron stirred
    'harness': [('59318', 0.42, 1.9, 150), ('59318', 2.35, 2.2, 150), ('59318', 4.70, 2.0, 150), ('59318', 6.98, 2.2, 150)],
    'chain': [('147589', 0.90, 0.85, 300), ('147589', 1.75, 0.9, 300), ('147589', 2.66, 0.95, 300), ('147589', 3.63, 0.8, 300), ('340534', 0.12, 0.32, 150)],
    'keys': [('166007', 0.33, 2.2, 400), ('348956', 0.55, 1.3, 400)],
    'ratchet': [('386202', 1.38, 1.6, 200), ('353108', 0.26, 3.0, 300), ('414260', 0.30, 3.0, 300), ('376195', 0.42, 2.6, 300)],
    'tick': [('188033', 0.14, 0.3, 150), ('188033', 1.16, 0.3, 80), ('211203', 0.17, 0.3, 200), ('210571', 2.25, 0.3, 150)],
    # something thin through the air, and something that has weight
    'swish': [('395264', 0.0, 0.4, 200), ('395265', 0.0, 0.4, 200), ('402195', 0.05, 0.5, 200), ('402260', 0.05, 0.38, 250), ('425694', 0.05, 0.6, 250),
              ('352719', 0.05, 0.45, 220), ('72193', 0.0, 0.55, 180), ('402192', 0.04, 0.9, 200)],
    'swing': [('402194', 0.04, 0.8, 90), ('402243', 0.18, 0.7, 110), ('60002', 0.0, 0.41, 110), ('60003', 0.0, 0.43, 130), ('60004', 0.0, 0.37, 130),
              ('425704', 0.05, 0.6, 150), ('427823', 0.10, 0.5, 100), ('72189', 0.02, 0.5, 110)],
    # the hiss of an edge, to lie over any swing
    'hiss': [('402195', 0.05, 0.5, 600), ('402192', 0.04, 0.9, 600), ('425694', 0.05, 0.6, 800), ('402260', 0.05, 0.38, 800), ('395264', 0.0, 0.4, 700)],
    'lash': [('254871', 1.02, 0.6, 120), ('254871', 2.59, 0.6, 120), ('254871', 4.26, 0.6, 120), ('149897', 2.62, 0.7, 120)],
    'stab': [('259559', 0.20, 0.4, 150), ('259559', 1.05, 0.4, 150), ('259559', 1.84, 0.4, 150)],
    'wood': [('386224', 0.04, 0.55, 60), ('173941', 0.26, 0.6, 60), ('173941', 1.23, 0.6, 60), ('173941', 2.33, 0.6, 60), ('369710', 0.0, 0.6, 60),
             ('193838', 0.0, 0.9, 40), ('193867', 0.01, 1.0, 40)],
    'splash': [('164594', 0.02, 1.2, 60), ('404829', 0.02, 0.8, 60), ('212143', 0.0, 1.8, 40), ('417786', 0.20, 2.0, 50)],
    # bells: the pitch of the first is 300, of the second 310 (what church_bell counts from)
    'bell': [('341866', 2.10, 15.0, 80), ('347139', 0.86, 15.0, 80)],
    'handbell': [('200318', 3.74, 2.5, 500), ('200318', 1.03, 0.46, 500)],
}


def main():
    lib = sys.argv[1]
    index = json.load(open(f'{lib}/index.json'))
    for group in CLIPS:
        shutil.rmtree(f'{OUT}/{group}', ignore_errors=True)                    # (levels.json, beside them, stays)
    rows = {}
    for group, clips in CLIPS.items():
        for i, (name, start, seconds, floor) in enumerate(clips):
            pack = next(p for p in ('fsd50k-dev', 'fsd50k-eval') if os.path.exists(f'{lib}/{p}/{name}.wav'))
            raw = subprocess.run(['ffmpeg', '-loglevel', 'error', '-i', f'{lib}/{pack}/{name}.wav', '-ac', '1', '-ar', str(SR), '-f', 'f32le', '-'],
                                 capture_output=True, check=True).stdout
            x = np.frombuffer(raw, np.float32).astype(float)
            x = signal.sosfiltfilt(signal.butter(2, floor, btype='high', fs=SR, output='sos'), x)
            x = x[int(start * SR):int((start + seconds) * SR)]
            x[:88] *= np.linspace(0, 1, 88)
            tail = min(len(x) // 4, int(0.25 * SR))
            x[-tail:] *= np.cos(np.linspace(0, np.pi / 2, tail)) ** 2
            x = x / np.max(np.abs(x)) * 0.95
            os.makedirs(f'{OUT}/{group}', exist_ok=True)
            tmp = f'{OUT}/cut.wav'
            wavfile.write(tmp, SR, (x * 32767).astype(np.int16))
            subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', tmp, '-compression_level', '12', '-map_metadata', '-1', f'{OUT}/{group}/{i:02d}.flac'], check=True)
            os.remove(tmp)
            rows.setdefault((pack, name), []).append(f'{group}/{i:02d}')
    with open(f'{OUT}/SOURCES.md', 'w') as fh:
        fh.write('# Where the recordings came from\n\nField recordings from FSD50K (Freesound), every one dedicated to the public domain by its author (CC0 1.0):\n'
                 'no credit is asked for, this list is kept so that the origin can be checked. Written by `tools/cut_recordings.py`.\n\n| Clips | Title | Author | Page |\n|---|---|---|---|\n')
        for (pack, name), used in rows.items():
            e = entry(index, pack, name)
            title, author = (str(e.get(k, '')).replace('|', '/') for k in ('title', 'author'))
            fh.write(f'| {", ".join(used)} | {title} | {author if "@" not in author else ""} | https://freesound.org/s/{name}/ |\n')


def entry(index, pack, name):
    return next(f for f in index['files'] if f['library'] == pack and f['file'] == name)


if __name__ == '__main__':
    main()
