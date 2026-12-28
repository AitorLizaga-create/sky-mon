import json, sys
A='/home/claude/sky-mon/app/src/main/assets/data.json'
d=json.load(open(A)); D=d['digi']; N={g['id']:g['n'] for g in D}
n=0
for g in D:
    s=g['s']
    if s < 1: continue
    strong=[e for e in g['ev'] if e['c'][0]==0 and e['c'][4]>0]      # los fuertes: 0-2 errores y combates
    vals=[3,2] if s<=2 else [4,3]
    for k,e in enumerate(g['ev']):
        c=e['c'][:6]
        if e in strong[:2]:
            c.append(vals[strong.index(e)]); n+=1
        e['c']=c
        t=e['t'].split(', esfuerzo')[0]
        if len(c)>6: t+=f", esfuerzo {c[6]}+"
        e['t']=t
print('con esfuerzo:',n)
for i in [int(x) for x in sys.argv[1:] if x.isdigit()]:
    g=D[i]; print(g['n']); [print('  ->',N[e['to']],e['t']) for e in g['ev']]
if '--write' in sys.argv: json.dump(d,open(A,'w'),ensure_ascii=False,separators=(',',':')); print('guardado')
