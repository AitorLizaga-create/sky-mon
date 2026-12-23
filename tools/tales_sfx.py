"""Sonidos de Tales: whoosh (carrera), link (cada emblema de la linea), special (ataque especial), crunch (golpe fuerte)."""
import numpy as np, wave, subprocess, os
SR = 44100
rng = np.random.default_rng(3)
out = 'app/src/main/res/raw/'

def save(name, x):
    x = np.clip(x / max(1e-6, np.abs(x).max()) * 0.85, -1, 1)
    tmp = '/tmp/%s.wav' % name
    with wave.open(tmp, 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((x * 32767).astype(np.int16).tobytes())
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', tmp, '-c:a', 'libvorbis', '-q:a', '4', out + name + '.ogg'], check=True)

def lowpass(x, cut):                      # filtro de un polo con corte variable (array)
    y = np.zeros_like(x); a = 0.0
    k = 1 - np.exp(-2 * np.pi * cut / SR)
    for i in range(len(x)):
        a += k[i] * (x[i] - a); y[i] = a
    return y

# whoosh: ruido filtrado que sube y baja, 0.32 s
n = int(SR * 0.32); t = np.arange(n) / SR
env = np.sin(np.pi * np.clip(t / 0.32, 0, 1)) ** 1.6
cut = 400 + 3800 * np.sin(np.pi * t / 0.32) ** 2
save('sfx_whoosh', lowpass(rng.standard_normal(n), cut) * env)

# link: blip brillante corto (se reproduce mas agudo en cada emblema), 0.09 s
n = int(SR * 0.09); t = np.arange(n) / SR
f = 880 + 500 * t / 0.09
ph = 2 * np.pi * np.cumsum(f) / SR
save('sfx_link', (np.sin(ph) + 0.35 * np.sin(2 * ph) + 0.15 * np.sign(np.sin(ph))) * np.exp(-t * 38))

# special: carga que sube + estallido, 0.9 s
n = int(SR * 0.9); t = np.arange(n) / SR
f = 180 + 900 * (t / 0.6) ** 2
ph = 2 * np.pi * np.cumsum(np.minimum(f, 1100)) / SR
rise = (np.sin(ph) + 0.5 * np.sign(np.sin(ph * 0.5))) * np.clip(t / 0.6, 0, 1) * (t < 0.6)
boom_t = np.clip(t - 0.6, 0, None)
boom = lowpass(rng.standard_normal(n), 300 + 2500 * np.exp(-boom_t * 12)) * np.exp(-boom_t * 7) * (t >= 0.6) * 2.2
save('sfx_special', rise * 0.6 + boom)

# crunch: golpe grave, 0.25 s
n = int(SR * 0.25); t = np.arange(n) / SR
thump = np.sin(2 * np.pi * np.cumsum(150 * np.exp(-t * 18) + 45) / SR) * np.exp(-t * 14)
noise = lowpass(rng.standard_normal(n), 1800 * np.exp(-t * 20) + 200) * np.exp(-t * 25)
save('sfx_crunch', thump + 0.8 * noise)
print('ok')
