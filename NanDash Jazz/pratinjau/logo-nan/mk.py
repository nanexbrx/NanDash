"""Usulan logo app mobil di keluarga Nan. Kisi 48, tiang N dan kemiringan dari NanOS (docs/logo/final/mk.py). Jalankan: python mk.py"""
import re
N='D:/GlassTV/NanOS-0.5.0/docs/logo/'
BG,W,T='#2B2A5A','#FFFFFF','#B3B6FF'
bar=lambda x:f'M{x+2} 10H{x+6.6}A2 2 0 0 1 {x+8.6} 12V36A2 2 0 0 1 {x+6.6} 38H{x+2}A2 2 0 0 1 {x} 36V12A2 2 0 0 1 {x+2} 10Z'
STEMS=f'<path d="{bar(9.5)+bar(29.9)}" fill="{W}"/>'
def r(x,y,w,h,q,c): return f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{q}" fill="{c}"/>'
turn=lambda m,a=-41.6:f'<g transform="rotate({a} 24 24)">{m}</g>'
# Mobil dari atas: kap, kaca depan, atap, kaca belakang, spion
body='M20.6 4.4C22.6 3.5 25.4 3.5 27.4 4.4C29.2 5.2 29.9 6.8 29.9 9V39.6C29.9 42.4 28.6 43.7 26.2 43.9H21.8C19.4 43.7 18.1 42.4 18.1 39.6V9C18.1 6.8 18.8 5.2 20.6 4.4Z'
car=(f'<path d="{body}" fill="{BG}" stroke="{BG}" stroke-width="3.4"/><path d="{body}" fill="{T}"/>'
     f'<path d="M20.1 17.6C20 15.9 20.6 15 22 14.7C23.3 14.4 24.700 14.4 26 14.7C27.400 15 28 15.9 27.9 17.6L27.300 20.6H20.700Z" fill="{BG}"/>'
     f'<path d="M20.900 34H27.100L27.700 37.200C27.700 38.300 27 38.800 26 38.800H22C21 38.800 20.300 38.300 20.300 37.200Z" fill="{BG}"/>')
# Jalan: pita miring penuh dari tiang ke tiang, dengan garis putus-putus
ribbon='M10.5 11H19.6L37.5 37H28.4Z'
road=(f'<path d="{ribbon}" fill="{BG}" stroke="{BG}" stroke-width="5.4" stroke-linejoin="round"/><path d="{ribbon}" fill="{T}" stroke="{T}" stroke-width="2" stroke-linejoin="round"/>'
      f'<path d="M17 13.200L19.500 16.800M22.750 21.500L25.250 25.100M28.500 29.800L31 33.400" transform="translate(0 .7)" stroke="{BG}" stroke-width="2" stroke-linecap="round"/>')
# Jarum: poros di kaki kanan, ujung di kepala kiri
need='M23 5.200A1 1 0 0 1 25 5.200L29.900 37.500A6 6 0 1 1 18.100 37.500Z'
needle=(f'<path d="{need}" fill="{BG}" stroke="{BG}" stroke-width="3.4" stroke-linejoin="round"/><path d="{need}" fill="{T}"/><circle cx="24" cy="38.500" r="2.500" fill="{BG}"/>')
S={'A':('Mobil',STEMS+turn(car)),'B':('Jalan',STEMS+road),'C':('Jarum',STEMS+f'<path d="M10 7H21V20Z" fill="{BG}"/>'+turn(needle))}
wrap=lambda m,k='':f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="13" fill="{BG}"/>{m.replace(chr(34)+"q"+chr(34),chr(34)+"q"+k+chr(34)).replace("#q)","#q"+k+")")}</svg>'
split=open(N+'nansplit.svg').read(); nanos=open(N+'final/nanos.svg').read()
connect='<svg viewBox="0 0 48 48"><rect width="48" height="48" rx="13" fill="#060F15"/><g fill="none" stroke-width="5.2" stroke-linecap="round"><path d="M17.300 12.400A13.300 13.300 0 0 0 17.300 35.700" stroke="#F2F6F9"/><path d="M30.700 12.400A13.300 13.300 0 0 1 30.700 35.700" stroke="#22C7F0"/></g></svg>'
for k,(n,m) in S.items(): open(f'logo-{k.lower()}.svg','w').write(wrap(m))
def recolor(s,b,t): return s.replace(BG,b).replace(T,t)
i=lambda s,w:f'<i style="width:{w}px">{s}</i>'
fam=''.join(f'<div>{i(s,120)}<b>{k}</b></div>' for k,s in (('NanSplit',split),('NanOS',nanos),('NanConnect',connect)))
big=''.join(f'<div>{i(wrap(m,k),190)}<p>{i(wrap(m,k+"s"),64)}{i(wrap(m,k+"t"),32)}{i(wrap(m,k+"u"),20)}</p><b>{k} · {n}</b></div>' for k,(n,m) in S.items())
names=''.join(f'<div class=w>{i(wrap(S[k][1],k+n),92)}<span>{n}</span></div>' for k,n in (('A','NanDrive'),('B','NanDash'),('C','NanGo')))
cols=''.join(f'<div>{i(recolor(wrap(S["A"][1]),b,t),96)}<b>{n}</b></div>' for n,b,t in (('Nila',BG,T),('Merah RS','#5A1626','#FF9DA6'),('Biru malam','#16365C','#9CCBFF'),('Grafit','#2C2E33','#C9CED6')))
open('pilihan.html','w',encoding='utf-8').write(f'''<!doctype html><meta charset=utf-8><style>@font-face{{font-family:G;src:url(file:///D:/GlassTV/NanOS-0.5.0/assets/fonts/GoogleSansFlex.ttf);font-weight:100 900}}
body{{margin:0;font:500 20px G;width:1100px;background:#15171A;color:#fff}}section{{display:flex;gap:70px;padding:26px 44px;align-items:flex-end}}i{{display:inline-block}}svg{{display:block;width:100%}}p{{display:flex;gap:18px;align-items:flex-end;margin:20px 0 12px}}b{{display:block;font-weight:600;margin-top:12px}}
.l{{background:#F3F3F1;color:#17181A}}h2{{font:500 17px G;margin:0;padding:28px 44px 0;opacity:.65}}.w{{display:flex;align-items:center;gap:18px;font:600 50px G;letter-spacing:-.025em}}.w+.w{{margin-left:-20px}}</style>
<h2>Keluarga Nan sekarang</h2><section>{fam}</section><section class=l>{big}</section><h2>Nama</h2><section>{names}</section><h2>Warna lain (contoh di konsep A)</h2><section>{cols}</section>''')
