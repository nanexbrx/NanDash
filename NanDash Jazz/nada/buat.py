"""Dering telepon GoldenDash: denting lembut Cmaj9 - Am9, 8 detik, mulus saat diulang."""
import numpy as np, wave
SR=44100; D=8.0; N=int(SR*D); L=np.zeros(N); R=np.zeros(N)
f=lambda m:440*2**((m-69)/12)
def denting(t0,m,v,pan,dur=3.2):
    n=int(SR*dur); t=np.arange(n)/SR; w=f(m)
    # nada dasar hangat, sedikit bel di awal, meredup alami
    s=np.sin(2*np.pi*w*t)*np.exp(-t*1.5)+.32*np.sin(2*np.pi*2*w*t)*np.exp(-t*2.8)+.10*np.sin(2*np.pi*4*w*t+.4)*np.exp(-t*7)
    s*=1-np.exp(-t*220); s*=np.minimum(1,(dur-t)/.25)
    i=(int(t0*SR)+np.arange(n))%N
    np.add.at(L,i,s*v*np.cos(pan)); np.add.at(R,i,s*v*np.sin(pan))
q=.25
for bar,(bas,nada) in enumerate([(48,[64,67,71,74,79,74,71]),(45,[60,64,67,71,76,71,67])]):
    b=bar*4.0
    denting(b,bas,.42,.785,3.8)
    for k,m in enumerate(nada): denting(b+k*q,m,.30+.06*(k==4),.785+.35*np.sin(k*1.3),3.0)
    denting(b+2.25,nada[4],.20,.6); denting(b+2.5,nada[2],.17,.95)
# gema ruang kecil
for d,g in((.083,.22),(.137,.17),(.211,.12),(.337,.08)):
    s=int(d*SR); a=np.roll(R,s)*g; b=np.roll(L,s)*g; L=L+a; R=R+b
x=np.stack([L,R],1); x=np.tanh(x/np.abs(x).max()*1.25); x*=.23/np.abs(x).max()
w=wave.open('nada/dering-elegan.wav','wb'); w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR); w.writeframes((x*32767).astype('<i2').tobytes()); w.close()
print('rms dB',20*np.log10(np.sqrt((x**2).mean())),'sambungan',np.abs(x[0]-x[-1]).max(),'puncak',np.abs(x).max())
