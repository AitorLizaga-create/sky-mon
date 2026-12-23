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

# beam: "chiuuum" grave: chispazo agudo ("chi") y un zumbido que cae hasta muy grave ("uuum"), 1.2 s
n = int(SR * 1.2); t = np.arange(n) / SR
chi = lowpass(rng.standard_normal(n), 6000 * np.ones(n)) * np.exp(-t * 30) * 0.7
f = 70 + 520 * np.exp(-t * 4.5)                                      # cae de ~590 Hz a 70 Hz
vib = 1 + 0.03 * np.sin(2 * np.pi * 7 * t)
ph = 2 * np.pi * np.cumsum(f * vib) / SR
saw = 2 * ((ph / (2 * np.pi)) % 1) - 1
body = lowpass(saw + 0.6 * np.sin(ph) + 0.5 * np.sin(ph * 0.5), 300 + 2600 * np.exp(-t * 3)) * np.clip(t / 0.04, 0, 1) * np.exp(-t * 1.6)
air = lowpass(rng.standard_normal(n), 900 + 2000 * np.exp(-t * 4)) * np.exp(-t * 2.2) * 0.35
save('sfx_beam', chi + body + air)

# bigboom: explosion grave y larga, 0.9 s
n = int(SR * 0.9); t = np.arange(n) / SR
sub = np.sin(2 * np.pi * np.cumsum(90 * np.exp(-t * 6) + 32) / SR) * np.exp(-t * 4.5)
rumble = lowpass(rng.standard_normal(n), 2500 * np.exp(-t * 9) + 120) * np.exp(-t * 3.5)
crack = rng.standard_normal(n) * np.exp(-t * 60) * 0.6
save('sfx_bigboom', 1.2 * sub + rumble + crack)
