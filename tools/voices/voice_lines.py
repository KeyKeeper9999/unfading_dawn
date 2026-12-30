"""Voices the folk's lines with VoxCPM2 (Apache 2.0). Needs a video card with about 8 GB.

python voice_lines.py MODEL_DIR OUT_DIR [--takes 3] [--only npc or npc:topic.n ...]
Every line of talk.txt is acted on its own: the reference in refs/ gives the voice, the direction in brackets the acting.
Writes OUT_DIR/<npc>__<topic.n>_<take>.flac and skips the takes that are already there.
"""
import argparse, os, time, zlib, pathlib, torch, soundfile as sf
from voxcpm import VoxCPM

HERE = pathlib.Path(__file__).parent
BASE = {
    'keykeeper': 'very low deep voice, quiet',
    'candlewife': 'calm woman, soft low even voice, plain everyday speech, no sighing, no moaning',
    'debtor': 'nervous man, hushed voice',
    'carver': 'grumpy craftsman, low gravelly voice',
    'ferryman': 'easygoing man, low warm lazy voice',
    'hangman': 'gloomy man, very low deep voice, quiet',
    'cellarer': 'fussy sleepless monk, dry quiet low voice',
    'bellman': 'deaf old man, low hoarse voice, speaks loudly',
}

def lines():
    who = None
    for l in open(HERE / 'talk.txt', encoding='utf-8'):
        l = l.rstrip('\n')
        if l.startswith('@'): who = l[1:].split('|')[0].strip()
        elif l and l[0] != '#':
            k, text, how = l.split('|')
            yield who, k, text, how

if __name__ == '__main__':
    a = argparse.ArgumentParser()
    a.add_argument('model'); a.add_argument('out'); a.add_argument('--takes', type=int, default=3); a.add_argument('--only', nargs='*')
    a = a.parse_args()
    os.makedirs(a.out, exist_ok=True)
    m = VoxCPM.from_pretrained(a.model, load_denoiser=False, optimize=False)
    todo = [(t, *l) for t in range(a.takes) for l in lines() if not a.only or l[0] in a.only or f'{l[0]}:{l[1]}' in a.only]
    start = time.time(); said = 0
    for n, (t, who, k, text, how) in enumerate(todo):
        out = os.path.join(a.out, f'{who}__{k}_{t}.flac')
        if os.path.exists(out): continue
        torch.manual_seed(zlib.crc32(f'{who}{k}{t}'.encode()))
        y = m.generate(text=f'({BASE[who]}, {how}){text}', reference_wav_path=str(HERE / 'refs' / f'{who}.flac'), cfg_value=2.0, inference_timesteps=10)
        sf.write(out + '.part', y, m.tts_model.sample_rate, format='FLAC', subtype='PCM_16'); os.replace(out + '.part', out)
        said += len(y) / m.tts_model.sample_rate
        print(f'{n + 1}/{len(todo)} {who} {k} take {t} | {said:.0f} s of speech in {time.time() - start:.0f} s', flush=True)
