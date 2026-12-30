"""Suara intro NanDash: Honda Jazz. Mesin 1.5 empat silinder yang halus dan ringan, pintu ditutup, dua bunyi kunci.
Tanpa bas dalam: di bawah 90 Hz dibuang, supaya speaker pintu tidak pecah dan pintunya tidak bergetar.
Jalankan: python suara.py  -> intro.wav (pratinjau) dan ../../assets/intro.pcm (48 kHz, 16 bit, stereo)"""
import numpy as np,wave
R=48000; N=int(R*4.7); dry=np.zeros((2,N)); wet=np.zeros((2,N)); rnd=np.random.default_rng(16)
tt=lambda d:np.arange(int(d*R))/R
def band(x,lo,hi,p=2):
    n=2*len(x); X=np.fft.rfft(x,n); q=np.fft.rfftfreq(n,1/R)+1e-6
    return np.fft.irfft(X/(1+(q/hi)**(2*p))/(1+(lo/q)**(2*p)),n)[:len(x)]
def add(x,t,g,w=.12,pan=0):
    p=np.linspace(*(pan if isinstance(pan,tuple) else (pan,pan)),len(x)); i=int(t*R); m=min(len(x),N-i)
    for ear,s in ((0,-1),(1,1)):
        y=x*g*np.sin((1+s*p*.9)*np.pi/4)*1.414; dry[ear,i:i+m]+=y[:m]; wet[ear,i:i+m]+=y[:m]*w
def fade(x,a=.004,b=.02): n,m=int(a*R),int(b*R); x=x.copy(); x[:n]*=np.linspace(0,1,n); x[-m:]*=np.linspace(1,0,m); return x
def engine(points,loud,t,g,pan=0,w=.10):
    """points: (detik, rpm). Empat silinder: nada utamanya rpm/30, bersih dan rapat, makin cerah saat putaran naik."""
    x=tt(points[-1][0]); rpm=np.interp(x,*zip(*points)); k=int(R*.05); rpm=np.convolve(np.pad(rpm,k,mode='edge'),np.hanning(2*k+1)/np.hanning(2*k+1).sum(),'valid')
    f=rpm/30*(1+.004*band(rnd.standard_normal(len(x)),1,14)*20); p=2*np.pi*np.cumsum(f)/R; hot=np.clip((rpm-1500)/4500,0,1); y=np.zeros(len(x))
    # Kelipatan genap kuat (halus), sedikit setengah kelipatan untuk tekstur, dibentuk seperti pipa hisap kecil di 300-900 Hz.
    for h,a in ((.5,.10),(1,.55),(1.5,.10),(2,1),(2.5,.08),(3,.42),(4,.62),(5,.22),(6,.34),(8,.20),(10,.10),(12,.06)):
        fh=f*h; pipe=1/(1+((np.log2(fh/520))/1.25)**2); y+=a*pipe*(hot**(max(0,h-2)*.22))*np.sin(p*h+h*h)
    air=band(rnd.standard_normal(len(x)),500,2600)*(.10+.22*hot)*(1+.5*np.sin(p))
    add(fade((y/2+air)*np.interp(x,*zip(*loud)),.02,.05),t,g,w,pan)
def click(t,g,f=1500,pan=0,d=.012):
    x=tt(.09); add(fade(band(rnd.standard_normal(len(x)),f*.6,f*1.7)*np.exp(-x/d)*2+.35*np.sin(2*np.pi*f*.42*x)*np.exp(-x/(d*1.6)),.0005,.02),t,g,.25,pan)
def door(t,g):                                                                       # pintu tertutup rapat: pendek dan empuk
    x=tt(.42); y=np.sin(2*np.pi*(132*x+3.2*(1-np.exp(-x/.03))))*np.exp(-x/.055)+.45*np.sin(2*np.pi*236*x)*np.exp(-x/.035)
    y+=band(rnd.standard_normal(len(x)),260,1500)*np.exp(-x/.014)*1.0; add(fade(y,.002,.1),t,g,.30)
def chirp(t,g,pan):                                                                  # bunyi kunci: "tit", lembut
    x=tt(.085); e=np.minimum(1,x/.006)*np.minimum(1,(.085-x)/.022); add((np.sin(2*np.pi*1960*x)+.16*np.sin(2*np.pi*3920*x))*e,t,g,.30,pan)
def rush(t,d,g,lo,hi,peak,pan=0,w=.3):
    x=tt(d); n=rnd.standard_normal(len(x)); u=x/d; e=np.where(u<peak,(u/peak)**2,((1-u)/(1-peak))**1.5)
    add(fade((band(n,lo,hi)*(1-u)+band(n,lo*2,hi*2)*u)*e),t,g,w,pan)

click(.14,.30,1300,.15)                                                              # sakelar lampu
for i in range(4): click(.215+.034*i,.10,900,.3,.008)                                # starter, sekejap
engine([(0,900),(.10,2300),(.24,1500),(.42,1900),(.92,5200),(1.04,4300),(1.22,2300),(1.42,1100)],
       [(0,.1),(.07,.8),(.22,.5),(.42,.6),(.92,1),(1.04,.62),(1.22,.34),(1.42,0)],.33,.42,(.45,-.05))
rush(.80,.9,.10,500,2000,.55,(.6,0))
door(1.655,.30)
chirp(1.80,.085,-.25); chirp(1.95,.085,.25)                                            # dua kedip lampu
click(2.10,.16,1700,-.3); click(2.36,.16,1300,.3)                                    # lampu sein: tik, tok
rush(2.06,.55,.11,600,2400,.4,(-.3,.8))
engine([(0,1300),(.30,2900),(.62,5600),(.80,5000)],[(0,0),(.25,.5),(.58,1),(.80,0)],2.92,.34,(0,0),.2)
for s in (-1,1): rush(3.00,.75,.12,500,2600,.75,(s*.1,s))
door(3.63,.13)
m=int(R*.6); q=np.arange(m)/R; n=2**19; o=np.zeros((2,N))                            # ruang: kabin kecil
for ear in (0,1):
    ir=band(rnd.standard_normal(m),250,5000)*np.exp(-q/.11)*np.minimum(1,q/.005); ir/=np.sqrt((ir**2).sum())
    o[ear]=dry[ear]+.6*np.fft.irfft(np.fft.rfft(wet[ear],n)*np.fft.rfft(ir,n),n)[:N]
o=np.stack([band(x,95,9000,4) for x in o]); o[:,-R//2:]*=np.linspace(1,0,R//2)
B=R//20
def level(x): p=(x[:,:N//B*B].reshape(2,-1,B)**2).mean((0,2))+1e-9; return 10*np.log10(p[p>p[p>1e-6].mean()/10].mean())
# Tanpa pembatas puncak: cukup dikecilkan, jadi bentuk gelombangnya utuh.
o*=min(10**((-20-level(o))/20),10**(-6/20)/np.abs(o).max())
d=(o.T*32767).astype('<i2').tobytes()
w=wave.open('intro.wav','wb'); w.setnchannels(2); w.setsampwidth(2); w.setframerate(R); w.writeframes(d); w.close()
open('../../assets/intro.pcm','wb').write(d)
def info(f):
    v=wave.open(f); r=v.getframerate(); x=np.frombuffer(v.readframes(v.getnframes()),'<i2').reshape(-1,2).mean(1)/32768; S=np.abs(np.fft.rfft(x))**2; q=np.fft.rfftfreq(len(x),1/r); e=S.sum()/len(x)**2*2
    low=band(x,1,120); return ' '.join('%s %.1f%%'%(n,100*S[(q>=a)&(q<c)].sum()/S.sum()) for n,a,c in(('<90',0,90),('90-250',90,250),('250-1k',250,1000),('1-4k',1000,4000),('>4k',4000,24000)))+' | rata %.1f dB, puncak %.1f dB, puncak bas %.1f dB'%(10*np.log10((x**2).mean()),20*np.log10(np.abs(x).max()),20*np.log10(np.abs(low).max()))
print('per 0,1 dtk:',' '.join('%.2f'%z for z in np.sqrt((o[:,:N//4800*4800].reshape(2,-1,4800)**2).mean((0,2)))))
print('jazz:  ',info('intro.wav')); print('garang:',info('intro-garang.wav'))
