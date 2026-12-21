import sys,math,os; sys.path.insert(0,'/home/claude/pmx')
import render as R, numpy as np
from PIL import Image
from concurrent.futures import ProcessPoolExecutor
N=64; OUT='/home/claude/sky-mon/app/src/main/assets/evo3d'
def spin_for(t):
    def spin(gi,rad):
        if rad<30: return -t*2*math.pi/5.1            # la helice: una vuelta de su dibujo por ciclo
        return (1 if gi%2 else -1)*t*2*math.pi/15.1    # los anillos de texto, alternando sentido
    return spin
def job(i):
    t=i/N
    im=R.render(960,1708,(0,14,-34),(0,9,0),68,t,spin_for(t))
    Image.fromarray((im*255).astype(np.uint8)).resize((480,854),Image.LANCZOS).save(f'{OUT}/f{i:02d}.jpg',quality=80,optimize=True)
    return i
with ProcessPoolExecutor(2) as ex: list(ex.map(job,range(N)))
print('ok', sum(os.path.getsize(os.path.join(OUT,f)) for f in os.listdir(OUT))//1024,'KB')
