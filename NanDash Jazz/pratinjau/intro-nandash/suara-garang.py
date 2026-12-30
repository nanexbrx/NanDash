"""Suara intro NanDash: mesin meraung, bukan nada kayu NanOS. Dibuat dari nol; waktunya mengikuti intro.js.
Jalankan: python suara.py  -> intro.wav (pratinjau) dan ../../assets/intro.pcm (48 kHz, 16 bit, stereo)"""
import numpy as np,wave
R=48000; N=int(R*4.7); dry=np.zeros((2,N)); wet=np.zeros((2,N)); rnd=np.random.default_rng(11)
tt=lambda d:np.arange(int(d*R))/R
def band(x,lo,hi,p=2):
    n=2*len(x); X=np.fft.rfft(x,n); q=np.fft.rfftfreq(n,1/R)+1e-6
    return np.fft.irfft(X/(1+(q/hi)**(2*p))/(1+(lo/q)**(2*p)),n)[:len(x)]
def add(x,t,g,w=.12,pan=0):
    p=np.linspace(*(pan if isinstance(pan,tuple) else (pan,pan)),len(x)); i=int(t*R); m=min(len(x),N-i)
    for ear,s in ((0,-1),(1,1)):
        y=x*g*np.sin((1+s*p*.9)*np.pi/4)*1.414; dry[ear,i:i+m]+=y[:m]; wet[ear,i:i+m]+=y[:m]*w
def fade(x,a=.004,b=.02): n,m=int(a*R),int(b*R); x=x.copy(); x[:n]*=np.linspace(0,1,n); x[-m:]*=np.linspace(1,0,m); return x
def engine(points,loud,drive,t,g,pan=0,w=.10):
    """points: (detik, frekuensi ledakan silinder). Tiap ledakan sedikit berbeda, lalu knalpotnya menggeram."""
    d=points[-1][0]; x=tt(d); f=np.interp(x,*zip(*points)); f=f*(1+.012*band(rnd.standard_normal(len(x)),1,25)*18)
    ph=np.cumsum(f)/R; k=np.floor(ph).astype(int); u=ph-k
    amp=np.array([1,.72,.93,.64])[k%4]*(1+.22*rnd.standard_normal(k.max()+2))[k]
    pulse=np.exp(-u*7)*np.sin(2*np.pi*np.minimum(1,u*1.6))*amp                       # semburan tekanan
    rasp=rnd.standard_normal(len(x))*np.exp(-u*5)*amp                                # serak di tiap semburan
    y=pulse+.30*band(rasp,250,4200)*1.6+.30*np.sin(np.pi*ph)*1
    y=band(y,28,170)*1.5+band(y,170,520)*2.0+band(y,520,1500)*1.7+band(y,1500,5200)*.9
    y=np.tanh(drive*y); y=band(y,30,6500,1)
    add(fade(y*np.interp(x,*zip(*loud))),t,g,w,pan)
def hit(t,g,f0=150,f1=36,d=.55):                                                     # pukulan dada
    x=tt(1.5); p=2*np.pi*np.cumsum(f1+(f0-f1)*np.exp(-x/.045))/R; y=np.tanh(3*np.sin(p)*np.exp(-x/d))
    c=band(rnd.standard_normal(len(x)),900,7000)*np.exp(-x/.018)*1.2+band(rnd.standard_normal(len(x)),80,420)*np.exp(-x/.11)*1.6
    add(fade(y+c,.001,.2),t,g,.35)
def growl(fs,t,d,g,rise,fall,drive,w=.45,cut=(250,2600,500)):                        # dinding suara rendah, tanpa nada manis
    x=tt(d); e=np.minimum(1,(x/rise)**1.5)*np.exp(-np.maximum(0,x-rise)/fall)
    for s in (-1,1):
        y=sum(sum(np.sin(2*np.pi*f*h*(1+s*.0035+.0015*j)*x+h*j+s)/h for h in range(1,16)) for j,f in enumerate(fs))/len(fs)
        n=len(x); a=np.interp(x,[0,rise,rise+fall*1.4],cut); o=np.zeros(n); B=2400          # saringan membuka lalu menutup
        parts={c:band(y,25,c) for c in (300,600,1200,2400)}
        ks=np.array(sorted(parts)); m=np.stack([parts[c] for c in ks]); q=np.clip(np.interp(np.log(a),np.log(ks),np.arange(4)),0,3); i=np.minimum(q.astype(int),2); r=q-i
        o=m[i,np.arange(n)]*(1-r)+m[i+1,np.arange(n)]*r
        add(fade(np.tanh(drive*o*e)*e**.3,.004,.25),t,g,w,s*.75)
def rush(t,d,g,lo,hi,peak,pan=0,w=.3):
    x=tt(d); n=rnd.standard_normal(len(x)); u=x/d; e=np.where(u<peak,(u/peak)**2,((1-u)/(1-peak))**1.3)
    y=band(n,lo,hi)*(1-u)+band(n,lo*2.4,hi*2.4)*u; add(fade(y*e),t,g,w,pan)
def pop(t,g,pan=0):                                                                  # letupan knalpot
    x=tt(.14); add(fade(np.tanh(4*(band(rnd.standard_normal(len(x)),130,2600)*np.exp(-x/.013)*2.2+np.sin(2*np.pi*95*x)*np.exp(-x/.03))),.0005,.03),t,g,.45,pan)

# 0.15 lampu: sakelar berat dan dengung listrik
hit(.13,.34,110,40,.16); pop(.145,.16,.2)
# 0.24 starter, lalu mesin menyala meraung
for i,t in enumerate((.22,.275,.33)): x=tt(.05); add(fade(np.tanh(3*(np.sin(2*np.pi*(74+9*i)*x)+.6*band(rnd.standard_normal(len(x)),300,2400)))*np.sin(np.pi*x/.05)),t,.20,.1,.35)
engine([(0,42),(.13,168),(.24,120),(.36,78),(.44,92),(.60,150),(.88,262),(.90,186),(.99,214),(1.10,150),(1.28,64),(1.36,46)],
       [(0,.15),(.05,1),(.22,.72),(.38,.55),(.55,.9),(.86,1),(.90,.55),(.98,.85),(1.12,.55),(1.28,.35),(1.36,0)],2.4,.36,.46,(.5,-.1))
rush(.70,1.0,.30,260,1500,.62,(.7,-.1))
for t,g,p in ((1.335,.30,.25),(1.41,.22,-.1),(1.475,.26,.15),(1.56,.16,0)): pop(t,g,p)   # turun gigi
# rem: ban menggigit aspal, pendek
x=tt(.27); f=np.interp(x,[0,.27],[1180,820])*(1+.02*np.sin(2*np.pi*31*x)); p=2*np.pi*np.cumsum(f)/R
add(fade(np.tanh(2.2*(np.sin(p)+.5*np.sin(1.503*p)+.7*band(rnd.standard_normal(len(x)),700,2600)))*np.interp(x,[0,.05,.2,.27],[0,1,.8,0]),.01,.05),1.40,.085,.4,.1)
# 1.66 parkir jadi N: satu hantaman dan geraman panjang
hit(1.655,.80,190,33,.62); growl([36.7,55,73.4,110.3],1.66,1.9,.46,.05,.62,3.2)
pop(1.80,.20,-.2); pop(1.95,.20,-.2)                                                 # dua kedip lampu
engine([(0,60),(.16,176),(.34,96),(.60,52)],[(0,.1),(.08,.9),(.3,.5),(.6,0)],2.6,2.04,.30,(-.4,.5),.25)   # nama keluar: satu gas pendek
rush(2.04,.46,.18,300,1700,.4,(-.2,.9))
# 3.05 masuk lewat kaca depan: gas penuh, lalu hening
growl([49,73.4,98],2.78,.95,.26,.80,.08,2.6,.3,(280,2400,900))
engine([(0,84),(.30,178),(.62,318),(.66,300)],[(0,.1),(.25,.75),(.60,1),(.66,0)],2.5,2.98,.40,(0,0))
for s in (-1,1): rush(3.02,.66,.30,300,2300,.88,(s*.1,s))
hit(3.63,.62,170,36,.42)
# ruang: garasi beton
m=int(R*1.0); q=np.arange(m)/R; n=2**19; o=np.zeros((2,N))
for ear in (0,1):
    ir=band(rnd.standard_normal(m),90,3800)*np.exp(-q/.21)*np.minimum(1,q/.008); ir/=np.sqrt((ir**2).sum())
    o[ear]=dry[ear]+.75*np.fft.irfft(np.fft.rfft(wet[ear],n)*np.fft.rfft(ir,n),n)[:N]
mid,side=(o[0]+o[1])/2,(o[0]-o[1])/2; side=side-band(side,1,150); o=np.stack([mid+side,mid-side])   # bas tetap di tengah
o[:,-R//2:]*=np.linspace(1,0,R//2)
# Speaker mobil lemah di bawah 60 Hz: bas terdalam dikurangi, geraman tengahnya dinaikkan dan sedikit digerus.
o=np.stack([.42*band(x,20,62)+.95*band(x,62,230)+2.6*band(x,230,1100)+3.0*band(x,1100,5200) for x in o]); o/=np.abs(o).max(); o=.65*o+.35*np.tanh(3.2*o)
B=R//20; TOP=10**(-1.5/20)
def level(x): p=(x[:,:N//B*B].reshape(2,-1,B)**2).mean((0,2))+1e-9; return 10*np.log10(p[p>p[p>1e-6].mean()/10].mean())
def limit(x):
    k=int(R*.004); a=np.pad(np.abs(x).max(0),k); pk=np.max(np.lib.stride_tricks.sliding_window_view(a,2*k+1),axis=1)
    g=np.pad(np.minimum(1,TOP/np.maximum(pk,1e-9)),k,mode='edge'); return x*np.convolve(g,np.ones(2*k+1)/(2*k+1),'valid')
g=1/np.abs(o).max()
for _ in range(8): g*=10**((-14.5-level(limit(o*g)))/20)
o=np.clip(limit(o*g),-1,1); d=(o.T*32767).astype('<i2').tobytes()
w=wave.open('intro.wav','wb'); w.setnchannels(2); w.setsampwidth(2); w.setframerate(R); w.writeframes(d); w.close()
open('../../assets/intro.pcm','wb').write(d)
b=lambda x:np.sqrt((x[:,:N//4800*4800].reshape(2,-1,4800)**2).mean((0,2)))
print('tingkat %.1f dB, puncak %.1f dB, sampel terpotong %d'%(level(o),20*np.log10(np.abs(o).max()),(np.abs(o)>.999).sum()))
print('per 0,1 dtk:',' '.join('%.2f'%z for z in b(o)))
def info(f):
    v=wave.open(f); r=v.getframerate(); x=np.frombuffer(v.readframes(v.getnframes()),'<i2').reshape(-1,2).mean(1)/32768; S=np.abs(np.fft.rfft(x))**2; q=np.fft.rfftfreq(len(x),1/r); S/=S.sum()
    return ' '.join('%s %.0f%%'%(n,100*S[(q>=a)&(q<c)].sum()) for n,a,c in(('<60',0,60),('60-250',60,250),('250-1k',250,1000),('1-4k',1000,4000),('>4k',4000,24000)))
print('baru:',info('intro.wav')); print('lama:',info('intro-lama.wav'))
