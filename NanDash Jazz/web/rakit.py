import re,json
"""Rakit halaman NanDash Connect: web/ip.html + ikon, logo, suara, dan bentuk mobil -> assets/ip/index.html."""
import os;os.chdir(os.path.dirname(os.path.abspath(__file__)));R='../';t=open('ip.html',encoding='utf-8').read()
def ic(n):
    x=open(R+f'res/drawable/ic_{n}.xml',encoding='utf-8').read();return '<svg viewBox="0 0 24 24" aria-hidden="true">'+''.join(f'<path d="{d}"/>' for d in re.findall(r'pathData="([^"]*)"',x))+'</svg>'
car='<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M18.9 6c-.2-.6-.8-1-1.4-1h-11c-.7 0-1.200.4-1.400 1L3 12v8a1 1 0 0 0 1 1h1a1 1 0 0 0 1-1v-1h12v1a1 1 0 0 0 1 1h1a1 1 0 0 0 1-1v-8ZM6.500 16a1.500 1.500 0 1 1 0-3 1.500 1.500 0 0 1 0 3Zm11 0a1.500 1.500 0 1 1 0-3 1.500 1.500 0 0 1 0 3ZM5 11l1.500-4.500h11L19 11Z"/></svg>'
key='<svg viewBox="0 0 24 24" aria-hidden="true"><path fill-rule="evenodd" d="M4 5h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2ZM5 8v2h2V8Zm3 0v2h2V8Zm3 0v2h2V8Zm3 0v2h2V8Zm3 0v2h2V8ZM5 11v2h2v-2Zm3 0v2h2v-2Zm3 0v2h2v-2Zm3 0v2h2v-2Zm3 0v2h2v-2ZM8 14.500v2h8v-2Z"/></svg>'
for n in ['shuffle','prev','next','volume','search','music','pin','home','list','close']:t=t.replace('@'+n,ic(n))
t=t.replace('>@car<','>'+car+'<').replace('>@key<','>'+key+'<')
t=t.replace('@ICONS',json.dumps({n:ic(n) for n in['play','pause','pin','music']})).replace('@LOGO','data:image/png;base64,'+__import__('base64').b64encode(open(R+'res/drawable-nodpi/nandash.png','rb').read()).decode()).replace('@WAV',__import__('base64').b64encode(open('intro24.pcm','rb').read()).decode()).replace('@MESH',open('mesh.json').read())
os.makedirs(R+'assets/ip',exist_ok=True);open(R+'assets/ip/index.html','w',encoding='utf-8',newline='\n').write(t);print(len(t),re.findall(r'>@\w+',t))
