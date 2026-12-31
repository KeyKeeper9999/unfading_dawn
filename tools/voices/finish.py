"""The last touch on the picked lines: a little room, an even loudness, mono files.

python finish.py PICKED_DIR OUT_DIR [ogg|mp3]
ogg is what the game plays: OUT_DIR (the mod's sounds/voice)/<npc>/<topic.n>.ogg, at 32 kHz, since nothing is left above 10.7.
"""
import sys, os, glob, subprocess
import numpy as np, soundfile as sf
from concurrent.futures import ThreadPoolExecutor
SR = 48000

def room(y, t=.35, wet=.05):
    n = int(SR * t); ir = np.random.default_rng(7).standard_normal(n) * np.exp(-6.9 * np.arange(n) / n)
    ir = np.convolve(np.convolve(ir, np.ones(12) / 12, 'same'), np.hanning(40) / 20, 'same'); ir[:int(.012 * SR)] = 0; ir /= np.sqrt((ir ** 2).sum())
    k = len(y) + n; return np.pad(y, (0, n)) + wet * 2 * np.fft.irfft(np.fft.rfft(y, k) * np.fft.rfft(ir, k), k)

def even(y):
    r = np.sqrt((y[:len(y) // 2400 * 2400].reshape(-1, 2400) ** 2).mean(1)); y = y * (.11 / r[r > r.max() * .15].mean())
    return np.tanh(y / .95) * .95 if abs(y).max() > .95 else y

def loud(y, db):
    """Louder by db on the whole, the peaks held under .88 by a limiter that hears them coming: the game plays nothing above 1, so a voice can be louder only in its file."""
    from scipy.ndimage import maximum_filter1d, uniform_filter1d
    was = np.sqrt((y ** 2).mean()); drive = db
    while True:
        z = y * 10 ** (drive / 20); g = np.minimum(1, .88 / np.maximum(maximum_filter1d(abs(z), 481), 1e-9))
        z = z * uniform_filter1d(uniform_filter1d(-maximum_filter1d(-g, 961), 481), 481)   # (kept down a little after the peak, then let go smoothly)
        if drive >= db + 14 or np.sqrt((z ** 2).mean()) >= was * 10 ** (db / 20): return np.clip(z, -.93, .93)
        drive += 1                                                              # (what the limiter took is given back)

FOLK_DB = 7                                                                     # the owner asked: half again to twice as loud as an even voice was

def finish(f):
    y, _ = sf.read(f); y = loud(even(room(np.pad(y, (2400, 4800)))), FOLK_DB)
    codec = ['-ar', '32000', '-c:a', 'libvorbis', '-q:a', '3'] if kind == 'ogg' else ['-b:a', '80k']
    name = os.path.basename(f)[:-5]
    if kind == 'ogg': name = name.replace('__', '/'); os.makedirs(os.path.join(out, os.path.dirname(name)), exist_ok=True)
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'f32le', '-ar', str(SR), '-ac', '1', '-i', '-', *codec, os.path.join(out, name + '.' + kind)], input=y.astype('<f4').tobytes(), check=True)

if __name__ == '__main__':
    src, out = sys.argv[1:3]; kind = (sys.argv + ['ogg'])[3]; os.makedirs(out, exist_ok=True)
    with ThreadPoolExecutor(3) as ex: list(ex.map(finish, glob.glob(os.path.join(src, '*.flac'))))
