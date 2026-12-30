"""Suara intro NanDash, dibuat dari nol; waktunya mengikuti intro.js. Nada D-A sama dengan NanSplit dan NanOS.
Jalankan: python suara.py intro.wav, lalu salin ke assets/intro.wav"""
import numpy as np,sys,wave
R=32000; N=int(R*4.6); dry=np.zeros((2,N)); wet=np.zeros((2,N)); rnd=np.random.default_rng(5)
tt=lambda d:np.arange(int(d*R))/R
def low(x,f): X=np.fft.rfft(x,2*len(x)); q=np.fft.rfftfreq(2*len(x),1/R); return np.fft.irfft(X/(1+(q/f)**2),2*len(x))[:len(x)]
def add(x,t,g,w=.15,pan=0):                                 # pan -1..1, boleh (dari, ke)
    p=np.linspace(*(pan if isinstance(pan,tuple) else (pan,pan)),len(x)); i=int(t*R); m=min(len(x),N-i)
    for ear,s in ((0,-1),(1,1)):
        y=x*g*np.sin((1+s*p*.9)*np.pi/4)*1.414; dry[ear,i:i+m]+=y[:m]; wet[ear,i:i+m]+=y[:m]*w
env=lambda t,a,d:np.minimum(1,t/a)*np.exp(-t/d)
def tok(f,t,g,d=.03,pan=0,w=.2): x=tt(.25); add(np.sin(2*np.pi*f*x*(1+.25*np.exp(-x/.006)))*env(x,.001,d),t,g,w,pan)
def mallet(f,t,g,d=.5,w=.5,pan=0):
    x=tt(d*4); add((np.sin(2*np.pi*f*x)*env(x,.002,d)+.35*np.sin(2*np.pi*f*3.93*x)*env(x,.001,d*.16))*np.minimum(1,(x[-1]-x)/.05),t,g,w,pan)
def boom(t,g,f=55,d=.35):
    x=tt(1.6); p=2*np.pi*np.cumsum(f*(1+.8*np.exp(-x/.03)))/R; add(np.tanh(2*np.sin(p))*env(x,.004,d)+.4*np.sin(2*p)*env(x,.004,d*.6),t,g,.3)
def air(t,d,g,a,b,peak=.7,pan=0,w=.35):
    x=tt(d); n=rnd.standard_normal(len(x)); y=np.zeros(len(x)); lo=bp=0.
    for i in range(len(x)): k=2*np.sin(np.pi*(a*(b/a)**(i/len(x)))/R); lo+=k*bp; bp+=k*(n[i]-lo-.9*bp); y[i]=bp
    u=x/d; add(y*np.where(u<peak,(u/peak)**1.6,((1-u)/(1-peak))**1.2),t,g,w,pan)
def bloom(fs,t,d,g):
    x=tt(d); e=np.minimum(1,x/.12)*np.exp(-x/(d*.3))*np.minimum(1,(d-x)/.1)
    for i,f in enumerate(fs):
        for s in (-1,1): add(np.sin(2*np.pi*f*(1+.003*s)*x+i)*e/len(fs),t,g,.6,s*(.4+.15*i))
D3,A3,D4,FS4,A4,D5,A5=146.83,220,293.66,369.99,440,587.33,880
tok(1400,.14,.16,.010,.2); tok(520,.145,.20,.03,.2,.4); tok(1400,.27,.06,.008,.2)     # relai lampu
# mesin: rendah dan halus, naik saat melaju, turun saat mengerem
x=tt(1.50); f=np.interp(x,[0,.10,.32,.85,1.32,1.5],[34,62,50,104,58,44]); p=2*np.pi*np.cumsum(f)/R
v=sum(np.sin(k*p+k*k)/k**1.1 for k in (1,2,3,4,6)); v=low(np.tanh(.9*v)*(1+.12*np.sin(p/2)),900)
add(v*np.interp(x,[0,.08,.32,.85,1.30,1.5],[0,.8,.5,1,.45,0]),.34,.20,.15,(.55,0))
bloom([D3,A3],.40,1.4,.10)
air(.50,.42,.10,900,2600,.75,-.6); air(.64,.42,.10,900,2600,.75,.35); tok(700,.90,.08,.02,-.6); tok(840,1.04,.08,.02,.35)   # garis dicat
air(.78,1.0,.24,350,1500,.62,(.7,0))                        # mobil lewat
air(1.40,.26,.07,2600,1500,.4)                              # rem
boom(1.66,.40); tok(210,1.66,.30,.05); mallet(D5,1.68,.30,.6,.6,-.25)                 # pas di tempatnya
for t in (1.80,1.95): tok(1760,t,.07,.03,-.15,.5); tok(2349,t+.012,.04,.03,-.15,.5)  # dikunci, dua kedip
mallet(A5,2.10,.30,.7,.8,.25); bloom([D4,FS4,A4,D5],2.04,2.0,.13); boom(2.10,.16,73.4,.4)
air(2.10,.40,.11,600,1900,.35,(0,.8))                       # nama keluar
for s in (-1,1): air(3.02,.66,.30,220,2600,.84,(s*.1,s))    # masuk lewat kaca depan
boom(3.62,.22,49,.4); mallet(D5,3.66,.12,.5,.9,-.4); mallet(A5,3.72,.08,.4,.9,.4)
m=int(R*1.2); q=np.arange(m)/R; n=2**18; o=np.zeros((2,N))
for ear in (0,1):
    ir=low(rnd.standard_normal(m),4800)*np.exp(-q/.28)*np.minimum(1,q/.012); ir/=np.sqrt((ir**2).sum())
    o[ear]=dry[ear]+.6*np.fft.irfft(np.fft.rfft(wet[ear],n)*np.fft.rfft(ir,n),n)[:N]
o[:,-R//2:]*=np.linspace(1,0,R//2)
B=R//20
def level(x): p=(x[:,:N//B*B].reshape(2,-1,B)**2).mean((0,2))+1e-9; return 10*np.log10(p[p>p[p>1e-6].mean()/10].mean())
for _ in range(10): o*=10**((-18-level(o))/20); o=np.tanh(o/.8)*.8     # sedikit di bawah lagu Spotify
w=wave.open(sys.argv[1],'wb'); w.setnchannels(2); w.setsampwidth(2); w.setframerate(R); w.writeframes((o.T*32767).astype('<i2').tobytes())
pk=np.abs(o).max(); print('tingkat %.1f dB, puncak %.1f dB'%(level(o),20*np.log10(pk)))
b=np.sqrt((o[:,:N//(R//10)*(R//10)].reshape(2,-1,R//10)**2).mean((0,2))); print(' '.join('%.2f'%z for z in b))
