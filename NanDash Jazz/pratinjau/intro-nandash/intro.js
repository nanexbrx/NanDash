// Intro NanDash sebagai fungsi waktu murni. src/com/goldendash/launcher/Intro.java adalah salinan Java dari berkas ini.
const BLACK='#07070F',BG='#2B2A5A',W='#FFFFFF',T='#B3B6FF',NIGHT='#16162E',BRAKE='#FF8A95', T_DIM='#3D3C78', W_DIM='#6E6DA8';
const K=7.33, OUT=3.05, EXIT=.6, TURN=-41.6*Math.PI/180, R=70, FAR=46;   // px per satuan logo; mulai keluar; lamanya; arah parkir; jari-jari belokan
const c01=x=>Math.max(0,Math.min(1,x)), seg=(t,a,b)=>c01((t-a)/(b-a)), lerp=(a,b,x)=>a+(b-a)*x;
const out=x=>1-Math.pow(1-x,3), inOut=x=>x<.5?4*x*x*x:1-Math.pow(-2*x+2,3)/2, hump=x=>Math.sin(Math.PI*c01(x));
const spring=(t,w,d)=>t<=0?0:1-Math.exp(-d*t)*Math.cos(w*t), ring=(t,w,d)=>t<=0?0:Math.exp(-d*t)*Math.sin(w*t);
// Mobil dari atas, titik tengah 0,0, moncong ke atas (kisi logo digeser 24)
const BODY=new Path2D('M-3.4 -19.6C-1.4 -20.5 1.4 -20.5 3.4 -19.6C5.2 -18.8 5.9 -17.2 5.9 -15L5.9 15.6C5.9 18.4 4.6 19.7 2.2 19.9L-2.2 19.9C-4.6 19.7 -5.9 18.4 -5.9 15.6L-5.9 -15C-5.9 -17.2 -5.2 -18.8 -3.4 -19.6Z');
const GLASS=new Path2D('M-3.9 -6.4C-4 -8.1 -3.4 -9 -2 -9.3C-.7 -9.6 .7 -9.6 2 -9.3C3.4 -9 4 -8.1 3.9 -6.4L3.3 -3.4L-3.3 -3.4Z');
const REAR=new Path2D('M-3.1 10L3.1 10L3.7 13.2C3.7 14.3 3 14.8 2 14.8L-2 14.8C-3 14.8 -3.7 14.3 -3.7 13.2Z');
const GLASS_Y=-6.4;
// nandash.png: tujuh huruf Google Sans Flex 600 (OFL), dibuat huruf.html, dua kali ukuran layar: letak, lebar, langkah
const CELL=[[0,248,99.68],[248,202,76.96],[450,210,80.78],[660,248,99.68],[908,202,76.96],[1110,180,65.79],[1290,210,80.78]].map(([x,w,adv])=>({x,w,adv}));
const mix=(a,b,x)=>{ const h=(s,i)=>parseInt(s.slice(i,i+2),16); return 'rgb('+[1,3,5].map(i=>Math.round(lerp(h(a,i),h(b,i),x)))+')'; }

function pose(t){
  const p={};
  p.lamp=t<.15?0:c01(spring(t-.15,30,11))*(1-hump(seg(t,.24,.31))*.7);          // lampu menyala, sekali berkedip
  p.world=inOut(seg(t,.20,.72));
  const u=seg(t,.72,1.66);
  p.left=FAR*(1-u*u*(3-2*u))+.45*hump(seg(t,.40,.72))-1.5*ring(t-1.66,15,7);     // sisa jalan; mesin hidup, lalu mengangguk saat berhenti
  p.shake=hump(seg(t,.36,.74))*Math.sin(t*150)*.16;
  p.brake=seg(t,1.26,1.36)*(1-seg(t,1.84,2.02));
  // dua kedip seperti mobil dikunci, lalu lampu padam
  p.beam=p.lamp*(1-hump(seg(t,1.80,1.91)))*(1-hump(seg(t,1.95,2.06)))*(1-seg(t,2.10,2.34));
  p.lines=[inOut(seg(t,.52,.90)),inOut(seg(t,.66,1.04))];
  p.halo=seg(t,1.34,1.66);
  p.slide=inOut(seg(t,2.02,2.52));
  p.letters=[.15,.125,.10,.075,.05,.025,0].map(d=>out(seg(t,2.08+d,2.50+d)));
  return p;
}

// e: seberapa jauh keluar lewat kaca depan, 0..1
function draw(c,t,e,atlas,home){
  const p=pose(t), S=.5, size=153, gap=50, half=14.9*K;
  const total=CELL.reduce((a,b)=>a+b.adv,0);
  c.setTransform(1,0,0,1,0,0); c.globalAlpha=1; c.globalCompositeOperation='source-over'; c.clearRect(0,0,1280,720);
  const cx=lerp(640,640-(2*half+gap+total)/2+half,p.slide), cy=360;
  // letak mobil di busur belokan, dalam satuan logo dari tempat parkirnya
  const a=TURN+p.left/R, mx=R*(Math.cos(a)-Math.cos(TURN))+p.shake, my=R*(Math.sin(a)-Math.sin(TURN));
  const px=cx+(mx-GLASS_Y*Math.sin(a))*K, py=cy+(my+GLASS_Y*Math.cos(a))*K;
  // kamera: dekat saat mobil masuk, mundur untuk nama, lalu ke kursi pengemudi
  const z=lerp(1.45,1,p.slide), m=inOut(c01(e*1.5)), s=z*Math.exp(Math.log(48)*Math.pow(e,1.7));
  const ox=lerp(640+(px-640)*z,640,m), oy=lerp(360+(py-360)*z,360,m), roll=-a*m;
  const scene=()=>{ c.setTransform(1,0,0,1,0,0); c.translate(ox,oy); c.rotate(roll); c.scale(s,s); c.translate(-px,-py); };
  const car=()=>{ scene(); c.translate(cx+mx*K,cy+my*K); c.rotate(a); c.scale(K,K); };
  c.fillStyle=p.world<1?BLACK:BG; c.fillRect(0,0,1280,720);
  if(p.world>0&&p.world<1){ c.fillStyle=BG; c.beginPath(); c.arc(ox,oy,p.world*900,0,7); c.fill(); }
  if(p.beam>0&&e<.35){ car();
    for(const q of [-1,1]){ const g=c.createLinearGradient(0,-18,0,-66); g.addColorStop(0,'rgba(214,216,255,.34)'); g.addColorStop(1,'rgba(214,216,255,0)');
      c.globalAlpha=p.beam; c.fillStyle=g; c.beginPath(); c.moveTo(q*3.4,-18.6); c.lineTo(q*4.8,-18.2); c.lineTo(q*19,-66); c.lineTo(q*-1,-66); c.closePath(); c.fill(); } c.globalAlpha=1; }
  if(e<.35&&p.letters[6]>0){ scene(); c.save(); c.beginPath(); c.rect(cx+14.9*K,-2000,9000,6000); c.clip();
    let x=cx+half+gap; CELL.forEach((q,i)=>{ c.drawImage(atlas,q.x,0,q.w,260,x-(1-p.letters[i])*(total+gap)-20*S,360-130*S,q.w*S,260*S); x+=q.adv; }); c.restore(); }
  // garis parkir dicat dari bawah ke atas; bersama mobil menjadi N
  const dim=c01(e*2);                          // meredup saat mendekat, supaya tidak menyilaukan di malam hari
  scene(); c.fillStyle=mix(W,W_DIM,dim);
  [-14.5,5.9].forEach((x,i)=>{ const h=28*p.lines[i]; if(h>0){ c.beginPath(); c.roundRect(cx+x*K,cy+(14-h)*K,8.6*K,h*K,2*K*Math.min(1,h/4)); c.fill(); } });
  car();
  if(p.halo>0){ c.strokeStyle=c.fillStyle=BG; c.lineWidth=3.4*p.halo; c.lineJoin='round'; c.stroke(BODY); }
  c.fillStyle=p.world<1?mix(NIGHT,T,p.world):dim>0?mix(T,T_DIM,dim):T; c.fill(BODY);
  c.fillStyle=p.world<1?mix(BLACK,BG,p.world):BG; c.fill(REAR); c.fill(GLASS);
  const dot=(x,y,w,h,col,al)=>{ if(al<=0)return; c.globalAlpha=al; c.fillStyle=col; c.beginPath(); c.roundRect(x-w/2,y-h/2,w,h,h/2); c.fill(); c.globalAlpha=1; };
  for(const q of [-1,1]){ dot(q*3.9,-18,2.1,1.3,W,p.beam); dot(q*3.9,18.2,2.3,1.1,BRAKE,p.brake); }
  // kaca depan membuka ke Home
  if(e>0){ c.globalCompositeOperation='destination-out'; c.globalAlpha=c01(e*5); c.fillStyle='#000'; c.fill(GLASS); c.globalAlpha=1; }
  if(home){ c.setTransform(1,0,0,1,0,0); c.globalCompositeOperation='destination-over'; c.drawImage(home,0,0,1280,720); }
  c.globalCompositeOperation='source-over';
}
