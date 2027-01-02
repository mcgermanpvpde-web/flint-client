"""Sucht Texte, die noch nicht in agent/src/main/resources/flint/en.txt stehen: python3 dev/sprache.py
Im Launcher alles, was durch Ü, Üf und {l:Ü} läuft, dazu Texte, die danach aussehen, als fehlte das Ü. Im Spiel alles, was nach Deutsch aussieht."""
import glob
import html
import os
import re
import sys

os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
EN = {z.split(' => ', 1)[0].strip() for z in open('agent/src/main/resources/flint/en.txt', encoding='utf8') if ' => ' in z and z[0] != '#'}
DEUTSCH = re.compile(r'[äöüßÄÖÜ„]|\b(und|nicht|ist|die|der|das|mit|für|von|zu|ein|eine|einen|hier|ohne|noch|dein|deine|wird|sind)\b')


def lits(t):
    """liefert (start,ende,art,key) je Literal, art s oder i (interpoliert); verschachtelte auch"""
    out=[]
    def code(i,end):
        depth=0
        while i<len(t):
            c=t[i]
            if end and depth==0 and c in end: return i
            if t.startswith('//',i): i=t.index('\n',i); continue
            if t.startswith('/*',i): i=t.index('*/',i)+2; continue
            if c in '([{': depth+=1
            elif c in ')]}': depth-=1
            if c=="'" :
                m=re.match(r"'(\\u[0-9a-fA-F]{4}|\\.|[^\\'])'",t[i:i+10]); i+=m.end() if m else 1; continue
            m=re.match(r'(\$*)(@?)(\$*)("""+|")',t[i:i+12])
            if c in '$@"' and m: i=lit(i,m); continue
            i+=1
        return i
    def lit(i,m):
        st=i; inter=bool(m[1] or m[3]); verb=bool(m[2]); q=m[4]; i+=m.end(); key='';n=0
        if q.startswith('"""'):
            if inter:
                # $""" mit {…}
                pass
            else:
                e=t.index(q,i); out.append((st,e+len(q),'r',t[i:e])); return e+len(q)
        if q=='""': pass
        while True:
            if q=='"' and not verb and t[i]=='\\':
                e=i+2
                if t[i+1]=='u': e=i+6
                key+=t[i:e]; i=e; continue
            if t.startswith(q,i):
                if verb and t.startswith('""',i): key+='""'; i+=2; continue
                i+=len(q); break
            if inter and t[i]=='{':
                if t.startswith('{{',i): key+='{{'; i+=2; continue
                e=code(i+1,'}:,'); fs=e
                if t[e]!='}':
                    e=t.index('}',e)
                key+='{'+str(n)+t[fs:e]+'}'; n+=1; i=e+1; continue
            if inter and t.startswith('}}',i): key+='}}'; i+=2; continue
            key+=t[i]; i+=1
        out.append((st,i,'i' if n else 's',key)); return i
    code(0,None); return sorted(out)
def dec(k): return re.sub(r'\\(u[0-9a-fA-F]{4}|.)',lambda m:{'n':'\n','t':'\t','r':'\r','"':'"','\\':'\\','0':'\0'}.get(m[1]) or (chr(int(m[1][1:],16)) if m[1][0]=='u' else m[0]),k)


fehlt = []
# Tests und was nie jemand im Fenster sieht
OHNE = {'AbsturzProben.cs', 'Program.cs', 'Glas.cs', 'Pixel.cs', 'Sprache.cs', 'Update.cs'}
for f in sorted(glob.glob('launcher/*.cs')):
    t = open(f, encoding='utf8', newline='').read().replace('\r\n', '\n')
    if os.path.basename(f) in OHNE: continue
    tests = [(m.start(), t.find('\n    }\n', m.end())) for m in re.finditer(r'(IEnumerable<string>|Task|void|string\?) \w*(Prüfe|Selbsttest)\w*\(', t)]
    for a, b, art, key in lits(t):
        if art == 'r' or any(x <= a <= y for x, y in tests): continue
        k = dec(key).strip(); drin = re.search(r'Üf?\($', t[max(0, a - 3):a])
        # Sätze ohne Ü: nur mit Leerzeichen, sonst wären es Dateinamen und Schlüssel
        if k not in EN and (drin or ' ' in k and DEUTSCH.search(k) and '<' not in k): fehlt.append((f, t.count('\n', 0, a) + 1, k))
for f in ['launcher/Hauptfenster.xaml', 'launcher/Setup.xaml']:
    t = open(f, encoding='utf8').read()
    for m in re.finditer(r"\{l:Ü '((?:[^'\\]|\\.)*)'\}", t):
        k = html.unescape(re.sub(r'\\(.)', r'\1', m[1])).strip()
        if k not in EN: fehlt.append((f, t.count('\n', 0, m.start()) + 1, k))
    for m in re.finditer(r'\b(Text|Content|ToolTip|AutomationProperties\.Name)="([^"{]*)"', t):
        if DEUTSCH.search(m[2]): fehlt.append((f, t.count('\n', 0, m.start()) + 1, m[2]))
for f in sorted(glob.glob('agent/src/main/java/flint/game/*.java')):
    if os.path.basename(f) in {'Game.java', 'Sprache.java'}: continue
    t = open(f, encoding='utf8', newline='').read().replace('\r\n', '\n')
    for a, b, art, key in lits(t):
        k = dec(key).strip()
        # Zusammengesetztes übersetzt Sprache.java in seinen Teilen, kurze Kürzel sind Schlüssel
        if len(k) < 6 or re.search(r'[%\n\t]|äöü|Höhle am Fluß', k): continue
        if k not in EN and DEUTSCH.search(k) and not re.search(r'(println|Exception|log)\([^;]*$', t[max(0, a - 120):a]): fehlt.append((f, t.count('\n', 0, a) + 1, k))
for f, z, k in fehlt: print(f'{f}:{z}: {k!r}')
print(f'{len(EN)} Texte, {len(fehlt)} fehlen')
sys.exit(bool(fehlt))
