import numpy as np, sys, math
from PIL import Image
from pmx import load
M=load('/mnt/user-data/uploads/0895e5e2-Evolution.pmx')
TEX={}
def tex(name):
    if name not in TEX: TEX[name]=np.array(Image.open('tex/'+name).convert('RGBA')).astype(np.float32)/255
    return TEX[name]
# blending por material
MODE={'evolution_bg_07':'opaque','evolution_bg_01':'add','special_bg_01':'add','evolution_bg_11':'add','evolution_bg_08':'alpha',
      'evolution_bg_09':'skip','evolution_bg_10':'skip','surfaceShader14':'skip'}
GAIN={'evolution_bg_01':0.75,'special_bg_01':1.1,'evolution_bg_11':0.6,'evolution_bg_08':1.15,'evolution_bg_07':0.16}
# grupos de bg_08 (anillos de texto y helice) para girarlos por separado
def components(fs):
    par=list(range(len(M['pos'])))
    def find(x):
        while par[x]!=x: par[x]=par[par[x]]; x=par[x]
        return x
    for a,b,c in fs:
        ra,rb,rc=find(a),find(b),find(c); par[rb]=ra; par[rc]=ra
    lab=np.array([find(t[0]) for t in fs]); return lab
mats=[]; f0=0
for mt in M['mats']:
    fs=M['faces'][f0//3:(f0+mt['fc'])//3]; f0+=mt['fc']
    mats.append((mt,fs))
def look(eye,tgt):
    f=np.array(tgt,float)-eye; f/=np.linalg.norm(f); r=np.cross([0,1,0],f); r/=np.linalg.norm(r); u=np.cross(f,r)
    return r,u,f
def render(W,H,eye,tgt,fov,t,spin):
    eye=np.array(eye,float); r,u,f=look(eye,tgt)
    fy=1/math.tan(math.radians(fov)/2); fx=fy*H/W
    img=np.zeros((H,W,3),np.float32); zb=np.full((H,W),1e9,np.float32)
    trans=[]
    for mt,fs in mats:
        name=mt['name']; mode=MODE.get(name,'skip')
        if mode=='skip': continue
        T=tex(M['tex'][mt['tex']]) if mt['tex']>=0 else None
        P=M['pos'].copy(); UV=M['uv'].copy()
        if name=='evolution_bg_08':      # cada anillo gira a su ritmo
            lab=components(fs); groups=np.unique(lab)
            for gi,g in enumerate(groups):
                vs=np.unique(fs[lab==g]); rad=float(np.sqrt(P[vs,0]**2+P[vs,2]**2).mean()); ang=spin(gi,rad)
                c,s=math.cos(ang),math.sin(ang); x,z=P[vs,0].copy(),P[vs,2].copy()
                P[vs,0]=c*x-s*z; P[vs,2]=s*x+c*z
        if name=='evolution_bg_01': UV[:,1]-=t     # las lineas de luz suben por la pared
        if name=='special_bg_01': UV[:,0]+=t        # los destellos de colores corren
        if name=='evolution_bg_11': UV[:,0]+=t
        rel=P-eye; cx=rel@r; cy=rel@u; cz=rel@f
        dmid=-eye[2] if abs(f[2])>0.5 else 30
        for tri in fs:
            z=cz[tri]
            if (z<0.5).any(): continue
            if name=='evolution_bg_08' and P[tri][:,1].max()<8 and (P[tri][:,2]<-2).all(): continue   # helice: solo la mitad de atras
            sx=(cx[tri]*fx/z*0.5+0.5)*W; sy=(0.5-cy[tri]*fy/z*0.5)*H
            x0,x1=int(max(0,np.floor(sx.min()))),int(min(W-1,np.ceil(sx.max()))); y0,y1=int(max(0,np.floor(sy.min()))),int(min(H-1,np.ceil(sy.max())))
            if x0>x1 or y0>y1: continue
            item=(z.mean(),mode,name,T,sx,sy,z,UV[tri],x0,x1,y0,y1)
            if mode=='opaque': raster(img,zb,item,True)
            else: trans.append(item)
    trans.sort(key=lambda it:-it[0])
    for it in trans: raster(img,zb,it,False)
    return np.clip(img,0,1)
def raster(img,zb,it,opaque):
    _,mode,name,T,sx,sy,z,uv,x0,x1,y0,y1=it
    xs,ys=np.meshgrid(np.arange(x0,x1+1)+0.5,np.arange(y0,y1+1)+0.5)
    (ax,bx,cx),(ay,by,cy)=sx,sy
    den=(by-cy)*(ax-cx)+(cx-bx)*(ay-cy)
    if abs(den)<1e-9: return
    w0=((by-cy)*(xs-cx)+(cx-bx)*(ys-cy))/den; w1=((cy-ay)*(xs-cx)+(ax-cx)*(ys-cy))/den; w2=1-w0-w1
    m=(w0>=-1e-4)&(w1>=-1e-4)&(w2>=-1e-4)
    if not m.any(): return
    iz=w0/z[0]+w1/z[1]+w2/z[2]; zz=1/iz
    u=(w0*uv[0,0]/z[0]+w1*uv[1,0]/z[1]+w2*uv[2,0]/z[2])*zz; v=(w0*uv[0,1]/z[0]+w1*uv[1,1]/z[1]+w2*uv[2,1]/z[2])*zz
    th,tw=T.shape[:2]
    tx=((u%1)*tw).astype(int)%tw; ty=((v%1)*th).astype(int)%th
    col=T[ty,tx]
    sl=(slice(y0,y1+1),slice(x0,x1+1))
    reg=img[sl]; zr=zb[sl]
    vis=m&(zz<zr)
    g=GAIN.get(name,1)
    if opaque:
        reg[vis]=col[vis,:3]*g; zr[vis]=zz[vis]
    elif mode=='add':
        reg[vis]+=col[vis,:3]*col[vis,3:4]*g
    else:
        a=col[vis,3:4]; reg[vis]=reg[vis]*(1-a)+col[vis,:3]*a*g
if __name__=='__main__':
    W,H=int(sys.argv[1]),int(sys.argv[2])
    im=render(W,H,(0,13,-40),(0,13,0),float(sys.argv[3]),0.0,lambda g:0)
    Image.fromarray((im*255).astype(np.uint8)).save('/tmp/evo3d_test.png')
