"""Rakit pratinjau bar kaca HU (hu-kaca.html) dari ikon dan latar aplikasinya."""
import base64,os,re
os.chdir(os.path.dirname(os.path.abspath(__file__)))
R='../res/'
def ic(n):
    t=open(R+'drawable/ic_%s.xml'%n,encoding='utf-8').read();v=re.search(r'viewportWidth="([\d.]+)"',t).group(1);h=re.search(r'viewportHeight="([\d.]+)"',t).group(1);o=''
    for p in re.findall(r'<path(.*?)/>',t,re.S):
        g=lambda k:(re.search(r'android:%s="([^"]*)"'%k,p) or [0,''])[1]
        s=g('strokeWidth');f=g('fillColor');a=(' fill="currentColor"' if f and f!='#00000000' else ' fill="none"')+(' fill-rule="evenodd"' if g('fillType')=='evenOdd' else '')
        if s:a+=' stroke="currentColor" stroke-width="%s" stroke-linecap="%s" stroke-linejoin="%s"'%(s,g('strokeLineCap') or 'butt',g('strokeLineJoin') or 'miter')
        o+='<path d="%s"%s/>'%(g('pathData'),a)
    return '<svg viewBox="0 0 %s %s">%s</svg>'%(v,h,o)
bg=lambda n:'data:image/jpeg;base64,'+base64.b64encode(open(R+'drawable-nodpi/bg_%s.jpg'%n,'rb').read()).decode()
t=open('hu-kaca.src.html',encoding='utf-8').read()
t=re.sub(r'@ic:(\w+)@',lambda m:ic(m[1]),t).replace('@NIGHT@',bg('night')).replace('@DAY@',bg('day'))
open('hu-kaca.html','w',encoding='utf-8',newline='\n').write(t);print(len(t))
