# Iconos de la barra de abajo: pasa las imagenes pixel art (ampliadas y con fondo liso) a su resolucion nativa sin fondo.
# Tamano de pixel medido en cada imagen (lo que mas se repite entre bordes de color). Salida en /tmp/icons/nav_*.png -> assets/items/
import numpy as np, glob
from PIL import Image
from collections import deque
def phase(a, s, axis):
    d=np.abs(np.diff(a,axis=axis)).sum(-1)>60
    p=np.where(d)[1-axis if False else (1 if axis==1 else 0)]+1
    ang=np.angle(np.exp(2j*np.pi*(p % s)/s).mean())
    return (ang/(2*np.pi))*s % s
def flood(rgb, tol):
    H,W=rgb.shape[:2]; m=np.zeros((H,W),bool); q=deque()
    for x in range(W): q+=[(0,x),(H-1,x)]
    for y in range(H): q+=[(y,0),(y,W-1)]
    bg=rgb[0,0]
    while q:
        y,x=q.popleft()
        if not(0<=y<H and 0<=x<W) or m[y,x] or np.abs(rgb[y,x]-bg).sum()>tol: continue
        m[y,x]=True; q+=[(y+1,x),(y-1,x),(y,x+1),(y,x-1)]
    return m
for f,name,s,tol in [('1a045f1f','gear',8.58,30),('3013c665','book',7.36,30),('3506d18d','social',7.52,40),('54e121da','home',16.38,40)]:
    a=np.array(Image.open(glob.glob(f'/tmp/icons/{f}*.png')[0]).convert('RGB')).astype(int)
    ox=phase(a,s,1); oy=phase(a,s,0)
    xs=np.arange(ox+s/2, a.shape[1], s).astype(int); ys=np.arange(oy+s/2, a.shape[0], s).astype(int)
    xs=xs[xs<a.shape[1]]; ys=ys[ys<a.shape[0]]
    small=a[ys][:,xs]
    bg=flood(small,tol)
    al=~bg
    from scipy import ndimage
    lab,n=ndimage.label(al)
    if n>1:
        sizes=ndimage.sum(al,lab,range(1,n+1)); objs=ndimage.find_objects(lab); keep=[i+1 for i,v in enumerate(sizes) if v>=0.08*max(sizes) and v>0.25*(objs[i][0].stop-objs[i][0].start)*(objs[i][1].stop-objs[i][1].start)]; al=np.isin(lab,keep)
        al=ndimage.binary_fill_holes(al) & ~bg | (al)
    yy,xx=np.where(al); small=small[yy.min():yy.max()+1, xx.min():xx.max()+1]; al=al[yy.min():yy.max()+1, xx.min():xx.max()+1]
    img=np.dstack([small,np.where(al,255,0)]).astype(np.uint8)
    Image.fromarray(img).save(f'/tmp/icons/nav_{name}.png'); print(name, img.shape)
im=Image.new('RGBA',(4*200,200),(40,44,70,255))
for i,n in enumerate(['home','book','social','gear']):
    e=Image.open(f'/tmp/icons/nav_{n}.png'); k=max(1,min(180//e.width,180//e.height)); e=e.resize((e.width*k,e.height*k),Image.NEAREST); im.alpha_composite(e,(i*200+10,10))
im.save('/tmp/icons/nav.png')
