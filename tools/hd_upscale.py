import sys, numpy as np, cv2
from PIL import Image
def smart_up(im, k=4, s_shape=0.55, s_in=0.30):
    a=np.array(im.convert('RGBA')); H,W=a.shape[:2]
    key=(a[...,0].astype(np.int64)<<16)|(a[...,1].astype(np.int64)<<8)|a[...,2].astype(np.int64)
    key[a[...,3]<128]=-1
    lum=(0.3*a[...,0]+0.59*a[...,1]+0.11*a[...,2])
    best=np.full((H*k,W*k),-1.0,np.float32); lab=np.full((H*k,W*k),-1,np.int64)
    for cval in np.unique(key):
        m=(key==cval)
        dark = cval==-1 or lum[m].mean()<70          # contorno negro y transparente: definen la silueta
        up=cv2.resize(m.astype(np.float32),(W*k,H*k),interpolation=cv2.INTER_NEAREST)
        sm=cv2.GaussianBlur(up,(0,0),k*(s_shape if dark else s_in))
        if dark: sm*=1.03                              # la silueta gana empates: contorno continuo
        upd=sm>best; best[upd]=sm[upd]; lab[upd]=cval
    out=np.zeros((H*k,W*k,4),np.uint8); t=lab>=0
    out[...,0]=np.where(t,(lab>>16)&255,0); out[...,1]=np.where(t,(lab>>8)&255,0); out[...,2]=np.where(t,lab&255,0); out[...,3]=np.where(t,255,0)
    return Image.fromarray(out)
if __name__=='__main__':
    ims=[]
    for f in sys.argv[1:-1]:
        src=Image.open(f).convert('RGBA'); Z=6
        row=[src.resize((src.width*Z,src.height*Z),Image.NEAREST)]
        for (ss,si) in [(0.55,0.30),(0.45,0.22)]:
            u=smart_up(src,4,ss,si); row.append(u.resize((src.width*Z,src.height*Z),Image.LANCZOS if False else Image.NEAREST))
        ims.append(row)
    Wt=sum(r.width for r in ims[0])+40; Ht=sum(r[0].height for r in ims)
    im=Image.new('RGBA',(Wt,Ht),(30,42,68,255)); y=0
    for row in ims:
        x=0
        for r in row: im.alpha_composite(r,(x,y)); x+=r.width+20
        y+=row[0].height
    im.save(sys.argv[-1])
