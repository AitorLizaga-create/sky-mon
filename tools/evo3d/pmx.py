import struct, numpy as np
class R:
    def __init__(s,b): s.b=b; s.o=0
    def u(s,f): v=struct.unpack_from(f,s.b,s.o); s.o+=struct.calcsize(f); return v if len(v)>1 else v[0]
    def text(s,enc):
        n=s.u('<i'); t=s.b[s.o:s.o+n]; s.o+=n
        return t.decode('utf-16-le' if enc==0 else 'utf-8','replace')
    def idx(s,size,signed=True):
        f={1:'b',2:'h',4:'i'}[size] if signed else {1:'B',2:'H',4:'i'}[size]
        return s.u('<'+f)
def load(path):
    r=R(open(path,'rb').read())
    assert r.b[:4]==b'PMX ', r.b[:4]
    r.o=4; ver=r.u('<f'); n=r.u('<B'); g=list(r.b[r.o:r.o+n]); r.o+=n
    enc,addUV,vis,tis,mis,bis,mois,ris=g[:8]
    name=r.text(enc); r.text(enc); r.text(enc); r.text(enc)
    nv=r.u('<i'); pos=np.zeros((nv,3),np.float32); uv=np.zeros((nv,2),np.float32); nrm=np.zeros((nv,3),np.float32)
    for i in range(nv):
        pos[i]=r.u('<3f'); nrm[i]=r.u('<3f'); uv[i]=r.u('<2f')
        for k in range(addUV): r.u('<4f')
        w=r.u('<B')
        if w==0: r.idx(bis)
        elif w==1: r.idx(bis); r.idx(bis); r.u('<f')
        elif w==2 or w==4: [r.idx(bis) for _ in range(4)]; r.u('<4f')
        elif w==3: r.idx(bis); r.idx(bis); r.u('<f'); r.u('<9f')
        r.u('<f')
    nf=r.u('<i'); faces=np.array([r.idx(vis,signed=False) for _ in range(nf)],np.int64).reshape(-1,3)
    nt=r.u('<i'); tex=[r.text(enc) for _ in range(nt)]
    nm=r.u('<i'); mats=[]
    for i in range(nm):
        mn=r.text(enc); r.text(enc)
        diff=r.u('<4f'); spec=r.u('<3f'); sp=r.u('<f'); amb=r.u('<3f'); flag=r.u('<B'); edge=r.u('<4f'); es=r.u('<f')
        ti=r.idx(tis); sti=r.idx(tis); smode=r.u('<B'); toonflag=r.u('<B')
        toon=r.idx(tis) if toonflag==0 else r.u('<B')
        memo=r.text(enc); fc=r.u('<i')
        mats.append(dict(name=mn,diff=diff,amb=amb,flag=flag,tex=ti,sphere=sti,smode=smode,fc=fc,memo=memo))
    return dict(name=name,pos=pos,uv=uv,nrm=nrm,faces=faces,tex=tex,mats=mats,ver=ver,enc=enc)
if __name__=='__main__':
    m=load('/mnt/user-data/uploads/0895e5e2-Evolution.pmx')
    print(m['name'],m['ver'],len(m['pos']),'verts',len(m['faces']),'faces')
    print('tex',m['tex'])
    f0=0
    for mt in m['mats']:
        fs=m['faces'][f0//3:(f0+mt['fc'])//3]; vs=np.unique(fs)
        p=m['pos'][vs]
        print(mt['name'], 'tex',mt['tex'], 'diff',[round(x,2) for x in mt['diff']], 'flag',mt['flag'],'faces',len(fs),'bbox',p.min(0).round(2),p.max(0).round(2))
        f0+=mt['fc']
