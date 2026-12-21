from PIL import Image
import numpy as np, cv2, json, os, shutil
im=np.array(Image.open('sheet.jpg').convert('RGB')).astype(int)
bg=np.array([15,140,98])
# cada pixel al color mas cercano de la paleta del sprite (o al fondo): limpia el ruido y el halo del JPG
PAL=np.array([[5,6,4],[128,124,130],[78,72,75],[12,4,33],[50,49,47],[111,108,106],[73,16,104],[38,7,73],[98,34,145],
              [240,244,241],[101,8,25],[239,140,149],[175,129,16],[172,163,170],[236,241,26]])
TO=np.vstack([PAL,[[5,6,4],[5,6,4]]])                 # el verde muy oscuro del borde cuenta como contorno negro
REF=np.vstack([PAL,[[7,30,20],[20,60,45]]])
cand=np.vstack([REF,[bg],[[40,120,95]],[[70,170,130]]])  # fondo y medios tonos del fondo (halo)
dist=((im[...,None,:]-cand[None,None])**2).sum(-1)
near=dist.argmin(-1)
mask=(near<len(REF)).astype(np.uint8)
mask[1130:,:]=0
clean=np.zeros_like(im); clean[mask>0]=TO[np.minimum(near[mask>0],len(TO)-1)]
clean=clean.astype(np.uint8)
ROWS=[5,59,112,173,250,309,375,426,485,541,597,646,724,783,833,892,942,989,1040,1096]
def frames(row, pick=None):
    y=ROWS[row]; y0=max(0,y-10); y1=y+50
    m=mask[y0:y1]
    n,lab,st,cen=cv2.connectedComponentsWithStats(m,8)
    comps=sorted([tuple(s) for s in st[1:] if s[4]>6],key=lambda s:s[0])
    # junta trozos que se tocan en horizontal (rabo, efectos)
    groups=[]
    for s in comps:
        if s[4]<25 and groups: pass
        if groups and s[0] <= groups[-1][2] + 1 and max(groups[-1][2], s[0] + s[2]) - groups[-1][0] <= 46:
            gx0,gy0,gx1,gy1,a=groups[-1]; groups[-1]=[min(gx0,s[0]),min(gy0,s[1]),max(gx1,s[0]+s[2]),max(gy1,s[1]+s[3]),a+s[4]]
        else: groups.append([s[0],s[1],s[0]+s[2],s[1]+s[3],s[4]])
    groups=[g_ for g_ in groups if g_[4]>120]
    out=[]
    for x0,yy0,x1,yy1,_ in groups:
        sub=clean[y0+yy0:y0+yy1, x0:x1]; a=mask[y0+yy0:y0+yy1, x0:x1]*255
        out.append(Image.fromarray(np.dstack([sub,a]).astype(np.uint8),'RGBA'))
    if pick is not None: out=[out[i] for i in pick if i < len(out)]
    return out
anims={
 'idle':(frames(0),120), 'walk':(frames(1),130), 'attack':(frames(4),80), 'win':(frames(3,range(0,10)),100),
 'eat':(frames(19),110), 'faint':(frames(13,range(0,10)),90),
}
lying=frames(13,[7,8,9,8])
anims['sleep']=(lying,600)
for k,(fs,ms) in anims.items(): print(k,len(fs),[f.size for f in fs[:3]])
# lienzo comun para todo (pies abajo, centrado)
W=max(f.width for fs,_ in anims.values() for f in fs)+4; H=max(f.height for fs,_ in anims.values() for f in fs)+2
OUT='/home/claude/sky-mon/app/src/main/assets/sprites/135'
shutil.rmtree(OUT,ignore_errors=True); os.makedirs(OUT)
entry={}
for k,(fs,ms) in anims.items():
    for i,f in enumerate(fs):
        c=Image.new('RGBA',(W,H),(0,0,0,0)); c.alpha_composite(f,((W-f.width)//2,H-1-f.height))
        c.save(f'{OUT}/{k}_{i}.png',optimize=True)
    entry[k]=[ms]*len(fs)
entry['src']='bt'
p='/home/claude/sky-mon/app/src/main/assets/sprites/index.json'
idx=json.load(open(p)); idx['135']=entry; json.dump(idx,open(p,'w'),separators=(',',':'))
# vista previa
rows=[]
for k,(fs,ms) in anims.items():
    r=Image.new('RGBA',(len(fs)*(W*4+6),H*4),(30,42,68,255))
    for i in range(len(fs)):
        f=Image.open(f'{OUT}/{k}_{i}.png'); r.alpha_composite(f.resize((W*4,H*4),Image.NEAREST),(i*(W*4+6),0))
    rows.append(r)
sheet=Image.new('RGBA',(max(r.width for r in rows),sum(r.height+6 for r in rows)),(20,26,40,255)); y=0
for r in rows: sheet.alpha_composite(r,(0,y)); y+=r.height+6
sheet.save('/tmp/bt_preview.png'); print(W,H)
