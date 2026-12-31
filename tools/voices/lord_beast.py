"""What makes the lords' cries more than a man's. The human voice stays clean on top; under it goes something quiet of his own, louder in the
second phase; only the gravedigger is a beast through and through. No effect may sound electronic (Key's word): no ringing, no shifted choirs, and no
grains of noise laid over the voice: they sound like a radio.

The cries are voiced as voice_lines.py does it: lords.txt, the references refs/<who>.flac (for shouts of the chaplain, chaplain_shout.flac), the direction
before the text. Learnt: the reference gives the loudness and the height, so a shout needs a reference that shouts but is low (above 330 Hz a man
sounds like a woman); words drawn out with hyphens are read letter by letter; a dying man must be quieter than he shouted
(LOUD), and is the same man only if the reference of his last words is one of his own shouts, not a quiet reference.

python lord_beast.py TAKES OUT     TAKES/<who>__<topic.n>.wav -> OUT/<who>/<topic.n>.ogg
"""
import glob,os,subprocess,sys
import librosa
import numpy as np
from scipy.signal import butter,sosfiltfilt
import pick
from finish import loud
SR=48000
def ff(y,af):
  p=subprocess.run(['ffmpeg','-v','error','-f','f32le','-ar',str(SR),'-ac','1','-i','-','-af',af,'-f','f32le','-'],input=y.astype('<f4').tobytes(),capture_output=True,check=True);return np.frombuffer(p.stdout,'<f4').astype(float)
def fit(y,n): return y[:n] if len(y)>=n else np.pad(y,(0,n-len(y)))
def _rb(y,st,f): return fit(ff(y,f'rubberband=pitch={2**(st/12):.5f}:formant={f}:pitchq=quality:transients=smooth'),len(y))
def down(y,st,body=True,most=-3.):      # the voice lower by st; the throat itself grows by most semitones and no more, or no word is left
  f=max(st,most) if body and st<0 else 0
  if f: y=_rb(y,f,'shifted')
  return _rb(y,st-f,'preserved') if abs(st-f)>.05 else y
def band(y,a,b): return sosfiltfilt(butter(2,[a,b],'band',fs=SR,output='sos'),y)
def low(y,f): return sosfiltfilt(butter(2,f,fs=SR,output='sos'),y)
def high(y,f): return sosfiltfilt(butter(2,f,'high',fs=SR,output='sos'),y)
def env(y,ms=15): return np.sqrt(np.maximum(0,low(y*y,1000/ms/2)))
def drive(y,g): y=y/(abs(y).max()+1e-9); return np.tanh(y*g)/np.tanh(g)
def later(y,ms): d=int(SR*ms/1000);return np.pad(y,(d,0))[:len(y)]
def growl(y,f,depth,rng,wander=.25):      # the false cords: loudness beating at f, never quite even
  n=len(y);w=np.interp(np.arange(n),np.linspace(0,n,max(4,n//2400)),rng.normal(0,wander,max(4,n//2400)));ph=2*np.pi*np.cumsum(f*(1+w))/SR
  return y*(1-depth+depth*np.clip(np.sin(ph)+.3,0,1.3)/1.3*1.8)
def breath(y,rng,a,b): return band(rng.standard_normal(len(y)),a,b)*env(y,30)
def hall(y,t,wet,dark,rng,pre=.02):
  n=int(SR*t);ir=rng.standard_normal(n)*np.exp(-6.9*np.arange(n)/n);ir=low(ir,dark);ir[:int(pre*SR)]=0;ir/=np.sqrt((ir**2).sum())
  k=len(y)+n;return np.pad(y,(0,n))+wet*np.fft.irfft(np.fft.rfft(y,k)*np.fft.rfft(ir,k),k)
def unit(y): return y/(np.sqrt((y**2).mean())+1e-9)
def mix(*p): return sum(g*unit(x) for g,x in p)
def tape(y,r):       # played slower, as a tape: the voice, the throat and the time all grow, and the words stay
  import librosa
  return librosa.resample(y,orig_sr=int(SR*r),target_sr=SR)
P=dict(gravedigger=(.74,1.6,30,.22,.4,.42,.6,0,(.10,60,500),.5,(.9,.10,1400)),
 overseer=(.86,2.8,56,.32,.5,.24,.8,0,(.06,600,3000),.1,(.4,.08,2500)),
 chaplain=(.80,1.5,22,.12,.4,.34,.3,45,(.10,900,5000),.2,(2.,.20,2200)),
 taskmaster=(.82,2.2,42,.34,.7,.28,.8,0,(.20,300,2500),.2,(.6,.10,2400)),
 elder=(.84,1.8,25,.42,.6,.24,.8,85,(.30,700,4500),.1,(1.2,.14,1800)),
 helmsman=(.78,1.8,15,.36,.7,.36,.7,0,(.10,100,900),.4,(1.4,.18,1800)))
LOW=dict(gravedigger=135,overseer=200,chaplain=185,taskmaster=180,elder=200,helmsman=180)
def pitch(y):
  import pyworld as pw,librosa
  p,_=pw.harvest(librosa.resample(y,orig_sr=SR,target_sr=16000),16000,f0_floor=50,f0_ceil=700);p=p[p>0];return float(np.median(p)) if len(p) else 0
def beast_through(y,who):
  r,g,f,d,w,s,sd,lag,b,dark,h=P[who];rng=np.random.default_rng(5);y=y/(abs(y).max()+1e-9);y=np.pad(y,(2400,4800));q=pitch(y) or 200;r=float(np.clip(LOW[who]/q,.68,r));r=max(r,min(.94,90/q));y=tape(y,r)
  sub=low(growl(down(y,-12,False),f*.7,sd,rng,w),900);z=mix((1,growl(drive(y,g),f,d,rng,w)),(s,later(sub,lag) if lag else sub),(b[0],breath(y,rng,b[1],b[2])))
  z=dark*low(z,3200)+(1-dark)*z;z=hall(z,h[0],h[1],h[2],rng);c=fit(high(y,2200),len(z));return unit(z)+.2*unit(c)

def millstone(y,m):       # nobody human left: the throat is a millstone and turns with every word, a second one under it; not a grain of noise
  rng=np.random.default_rng(9);y=np.pad(y/(abs(y).max()+1e-9),(2400,4800));y=tape(y,.78-.04*m)
  a=growl(drive(y,1.5+.4*m),27,.4+.08*m,rng,.5);sub=band(growl(down(y,-12,False),17,.85,rng,.6),45,900);under=later(down(y,-5,False),28)
  z=hall(unit(a)+(.5+.12*m)*unit(sub)+(.36+.1*m)*unit(under),.8,.08,1800,rng);return unit(z)+.12*unit(fit(high(y,2200),len(z)))
def beast(y,who,m=0):
  if who=='taskmaster': return millstone(y,m)
  if who=='gravedigger': return beast_through(y,who)          # he alone is a beast through and through
  rng=np.random.default_rng(5);y=np.pad(y/(abs(y).max()+1e-9),(2400,4800))
  if who=='chaplain':          # someone very low repeats after him, under the vault, and grows closer
    y=tape(y,.96-.06*m);b=later(low(growl(down(y,-12,False),19,.35,rng,.4),1100),70);u=.17+.22*m
    return hall(unit(y)+u*unit(b),1.8,.13+.05*m,2600,rng)
  if who=='overseer':          # a chained dog behind his teeth: tight, close, no room at all
    y=tape(y,.97-.04*m);b=band(growl(drive(y,5),52,.8,rng,.5),160,1500);return unit(drive(y,1.6+m))+(.17+.22*m)*unit(b)
  if who=='elder':             # a chest that hardly draws air, and something dry that creaks in it, late
    y=tape(y,.97-.05*m);b=later(band(growl(down(y,-12,False),13,.9,rng,.9),120,1400),110)
    return hall(unit(y)+(.15+.2*m)*unit(b)+(.10+.06*m)*unit(breath(y,rng,700,4500)),1.1,.08,2000,rng)
  if who=='helmsman':          # water in the lungs: the low body of the voice chokes and rolls
    y=tape(y,.95-.06*m);b=low(growl(down(y,-12,False)+.6*low(y,500),8.5,.95,rng,.8),900)
    return hall(unit(y)+(.22+.22*m)*unit(b),1.5,.12+.04*m,1700,rng)
LORD_DB=11                                       # the owner heard nothing of them in a fight: at least twice as loud (10 dB) over iron and music, which stays as it is
LOUD=dict(fight=0.,phase=0.,meet=-3.,kill=-3.,death=-11.)      # dB: a dying man does not talk as loud as he shouted
def level(y,k,who=''):
  if who=='taskmaster' and k[0]=='d': return level(y,k)*.6      # (he growls even dying: quieter still, or it is not heard as quiet)
  if who=='helmsman' and k[0]=='d': k='fight.0'       # he alone dies shouting
  r=np.sqrt((y[:len(y)//2400*2400].reshape(-1,2400)**2).mean(1));y=y*(.13*10**(LOUD[k.split('.')[0]]/20)/np.sqrt((np.sort(r)[-len(r)//4:]**2).mean()));return np.tanh(y/.95)*.95 if abs(y).max()>.9 else y

if __name__=='__main__':
  for f in sorted(glob.glob(sys.argv[1]+'/*__*.wav')):
    w,k=os.path.basename(f)[:-4].split('__');y,_=librosa.load(f,sr=SR)
    if (w,k)==('elder','fight.0'): y=ff(y,'atempo=1.55')          # (he took thirteen seconds over it)
    y,_=librosa.effects.trim(pick.clean(y.astype(float)),top_db=42);z=level(beast(y,w,1 if k[0]=='p' or (w,k) in (('overseer','death.0'),('taskmaster','death.0')) else 0),k,w)*1.22;z=np.tanh(z/.95)*.95
    z,_=librosa.effects.trim(z,top_db=48);z=loud(np.pad(z,(600,2400)),10 if k[0]=='d' and w!='helmsman' else LORD_DB);os.makedirs(f'{sys.argv[2]}/{w}',exist_ok=True)
    subprocess.run(['ffmpeg','-v','error','-y','-f','f32le','-ar',str(SR),'-ac','1','-i','-','-ar','32000','-c:a','libvorbis','-q:a','3',f'{sys.argv[2]}/{w}/{k}.ogg'],input=z.astype('<f4').tobytes(),check=True)
