"""Measures every take, cleans it and picks the best one of each line.

python pick.py TAKES_DIR OUT_DIR
Takes measured before are taken from the report. A take is judged by the words a recogniser hears (faster-whisper), by how far its pitch strays from the voice's own and by its end
(a hoarse voice or a whisper has no pitch to speak of and is not judged by it).
picks.txt overrules the numbers. Cleaning: the thin steady tones the model leaves at 9.6 and 12 kHz and above, the noise between words, phrases said too fast.
Writes OUT_DIR/<npc>__<topic.n>.flac and OUT_DIR/report.json.
"""
import sys, os, re, json, glob, subprocess, warnings
import numpy as np, soundfile as sf, librosa
from scipy.signal import iirnotch, tf2sos, sosfiltfilt, butter
from concurrent.futures import ProcessPoolExecutor
from voice_text import lines
warnings.filterwarnings('ignore')
SR = 48000
letters = lambda s: re.sub('[^а-я]', '', s.lower().replace('ё', 'е'))

def apart(a, b):
    p = list(range(len(b) + 1))
    for i, x in enumerate(a):
        q = [i + 1]
        for j, y in enumerate(b): q.append(min(p[j + 1] + 1, q[j] + 1, p[j] + (x != y)))
        p = q
    return p[-1] / max(1, len(b))

def clean(y):
    s = tf2sos(*iirnotch(9600, 90, SR)); y = sosfiltfilt(s, sosfiltfilt(s, y))
    y = sosfiltfilt(butter(16, 10700, fs=SR, output='sos'), y)
    h = 480; e = np.sqrt(np.convolve(y ** 2, np.ones(960) / 960, 'same'))[::h]; d = 20 * np.log10(e / e.max() + 1e-6)
    g = np.where(np.convolve(d > -31, np.ones(13), 'same') > 0, 1., .1); g = np.convolve(np.pad(g, 8, mode='edge'), np.ones(9) / 9, 'same')[8:-8]
    return y * np.interp(np.arange(len(y)), np.arange(len(g)) * h, g)

def slower(y, k):
    p = subprocess.run(['ffmpeg', '-v', 'error', '-f', 'f32le', '-ar', str(SR), '-ac', '1', '-i', '-', '-af', f'rubberband=tempo={1 / k:.4f}:transients=smooth:formant=preserved:pitchq=quality', '-f', 'f32le', '-'], input=y.astype('<f4').tobytes(), capture_output=True, check=True)
    return np.frombuffer(p.stdout, '<f4').astype(float)

def pace(y, words, target=5.9, most=1.2):
    iv = []
    for a, b in librosa.effects.split(y, top_db=38, frame_length=2048, hop_length=480):
        if iv and a - iv[-1][1] < .16 * SR: iv[-1][1] = b
        else: iv.append([a, b])
    out = []; p = 0; y = y.copy(); n = 480
    for a, b in iv:
        v = sum(len(re.findall('[аеёиоуыэюя]', w.lower())) for w, s, e in words if a / SR - .12 <= (s + e) / 2 < b / SR + .12)
        k = min(most, v / ((b - a) / SR) / target) if v >= 4 else 1
        part = y[a:b]
        if k > 1.1 and b - a > 3 * n:
            part = slower(part, k); part[:n] *= np.linspace(0, 1, n); part[-n:] *= np.linspace(1, 0, n)
        out += [y[p:a], part]; p = b
    return np.concatenate(out + [y[p:]])

W = None
def measure(job):
    global W
    f, text, how = job
    if W is None:
        from faster_whisper import WhisperModel
        W = WhisperModel('small', device='cpu', compute_type='int8', cpu_threads=1)
    y, _ = librosa.load(f, sr=SR); y = y.astype(float); low = librosa.resample(y, orig_sr=SR, target_sr=16000).astype('f4')
    words = [(w.word, w.start, w.end) for s in W.transcribe(low, language='ru', word_timestamps=True)[0] for w in s.words]
    f0, voiced, _ = librosa.pyin(low, fmin=55, fmax=500, sr=16000, frame_length=1024, hop_length=320); v = f0[voiced]
    e = librosa.feature.rms(y=low, frame_length=1024, hop_length=320)[0]
    held = 0; run = 0
    for i in range(1, len(f0)):      # the longest vowel drawn out on a gliding pitch: what a moan is made of
        run = run + 1 if voiced[i] and voiced[i - 1] and abs(12 * np.log2(f0[i] / f0[i - 1])) < .6 and e[min(i, len(e) - 1)] > e.max() * .1 else 0
        held = max(held, run * .02)
    loud = e > e.max() * .1; n = min(len(voiced), len(loud))
    heard = ''.join(w[0] for w in words).strip()
    return dict(file=os.path.basename(f), heard=heard, wrong=round(apart(letters(heard), letters(text)), 3), pitch=round(float(np.median(v))) if len(v) else 0,
                high=round(float(np.percentile(v, 90))) if len(v) else 0, held=round(held, 2), voiced=round(float(voiced[:n][loud[:n]].mean()), 2), sec=round(len(y) / SR, 1), rate=round(len(re.findall('[аеёиоуыэюя]', text.lower())) / (len(y) / SR), 1),
                cut=round(float(e[-4:].max() / e.max()), 2), words=words)

if __name__ == '__main__':
    src, out = sys.argv[1:3]; os.makedirs(out, exist_ok=True); T = {(w, k): (t, h) for w, k, t, h in lines()}
    old = os.path.join(out, 'report.json'); before = json.load(open(old))['lines'] if os.path.exists(old) else {}
    best = {l: t[0]['file'] for l, t in before.items()}; known = {m['file']: m for t in before.values() for m in t}
    jobs = []
    for f in sorted(glob.glob(os.path.join(src, '*.flac'))):
        if os.path.basename(f) in known: continue
        w, k = os.path.basename(f)[:-5].rsplit('_', 1)[0].split('__'); jobs.append((f, *T[w, k]))
    with ProcessPoolExecutor(4) as ex: M = list(known.values()) + list(ex.map(measure, jobs, chunksize=4))
    usual = {}
    for m in M: usual.setdefault(m['file'].split('__')[0], []).append(m['pitch'])
    usual = {w: float(np.median(p)) for w, p in usual.items()}
    R = {}
    for m in M:
        w = m['file'].split('__')[0]; m['off'] = round(12 * np.log2(max(m['pitch'], 1) / usual[w]), 1)
        m['bad'] = round(6 * m['wrong'] + (max(0, abs(m['off']) - 2) * .25 if m.get('voiced', 1) > .3 else 0) + (1 if m['cut'] > .25 else 0) + max(0, 1.6 - m['rate']) + max(0, m['held'] - .7) * (2 if w == 'candlewife' else .7), 2)
        R.setdefault(m['file'][:-5].rsplit('_', 1)[0], []).append(m)
    hand = dict(l.split() for l in open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'picks.txt')) if l[0] != '#')
    for line, t in R.items(): t.sort(key=lambda m: (not m['file'].endswith(f'_{hand.get(line)}.flac'), m['bad']))
    json.dump(dict(usual=usual, lines=R), open(os.path.join(out, 'report.json'), 'w'), ensure_ascii=False, indent=1)
    for line, t in R.items():
        if best.get(line) == t[0]['file'] and os.path.exists(os.path.join(out, line + '.flac')): continue
        y, _ = librosa.load(os.path.join(src, t[0]['file']), sr=SR); y = y.astype(float) if t[0]['file'].endswith('_9.flac') else pace(clean(y.astype(float)), t[0]['words'])
        y, _ = librosa.effects.trim(y, top_db=45); sf.write(os.path.join(out, line + '.flac'), y / max(1, abs(y).max()), SR, subtype='PCM_16')
    print(usual); print('lines', len(R))
