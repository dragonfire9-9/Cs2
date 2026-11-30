"""Synthesised sound design (mono, 44.1 kHz) encoded to Ogg Vorbis via ffmpeg."""
import numpy as np, subprocess, os, tempfile, wave

SR = 44100
R = np.random.default_rng(1234)

def t(sec): return np.arange(int(sec * SR)) / SR

def env(n, a=0.005, r=0.1, sustain=1.0):
    e = np.ones(n) * sustain
    na, nr = int(a * SR), int(r * SR)
    if na: e[:na] = np.linspace(0, sustain, na)
    if nr: e[-nr:] *= np.linspace(1, 0, nr)
    return e

def lowpass(x, cutoff):
    # one-pole low-pass, cutoff may be an array
    cutoff = np.broadcast_to(np.asarray(cutoff, dtype=float), x.shape)
    a = 1 - np.exp(-2 * np.pi * cutoff / SR)
    y = np.empty_like(x); acc = 0.0
    for i in range(len(x)):
        acc += a[i] * (x[i] - acc); y[i] = acc
    return y

def lp_fast(x, cutoff, passes=2):
    a = 1 - np.exp(-2 * np.pi * cutoff / SR)
    from scipy.signal import lfilter
    for _ in range(passes): x = lfilter([a], [1, -(1 - a)], x)
    return x

try:
    import scipy  # noqa
    LP = lp_fast
except Exception:
    def LP(x, cutoff, passes=2):
        for _ in range(passes): x = lowpass(x, cutoff)
        return x

def hp(x, cutoff): return x - LP(x, cutoff, 1)

def brown(n):
    w = R.standard_normal(n); b = np.cumsum(w); b -= LP(b, 2.0, 1); return b / (np.abs(b).max() + 1e-9)

def white(n): return R.standard_normal(n)

def slow_mod(n, rate, depth, seed=0):
    r = np.random.default_rng(seed)
    pts = r.random(int(n / SR * rate) + 3)
    x = np.interp(np.arange(n) / SR * rate, np.arange(len(pts)), pts)
    return 1 - depth + depth * x

def loopable(x, fade=0.4):
    """Crossfade the tail into the head so the sound loops seamlessly."""
    nf = int(fade * SR)
    head = x[:nf].copy(); tail = x[-nf:]
    w = np.linspace(0, 1, nf)
    x = x[nf:].copy()
    x[-nf:] = tail * (1 - w) + head * w
    return x

def norm(x, peak=0.89):
    return x / (np.abs(x).max() + 1e-9) * peak

def write(path, x):
    x = norm(x)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as f: tmp = f.name
    with wave.open(tmp, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((x * 32767).astype(np.int16).tobytes())
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", tmp, "-c:a", "libvorbis", "-q:a", "4", path], check=True)
    os.remove(tmp)

# ----------------------------------------------------------------------------- sounds

def click():
    n = int(0.12 * SR); x = np.zeros(n)
    # two-stage mechanical click: plastic travel + metal dome snap
    for off, f, amp, dec in [(0, 3200, 0.5, 120), (int(0.018 * SR), 5200, 1.0, 260), (int(0.02 * SR), 1400, 0.6, 90)]:
        tt = np.arange(n - off) / SR
        x[off:] += amp * np.sin(2 * np.pi * f * tt) * np.exp(-tt * dec)
    a0 = int(0.018 * SR); x[a0:a0 + 176] += white(176) * 0.6
    return x

def release():
    n = int(0.09 * SR); tt = np.arange(n) / SR
    return 0.7 * np.sin(2 * np.pi * 2600 * tt) * np.exp(-tt * 200) + white(n) * np.exp(-tt * 400) * 0.25

def beep(f=1760, d=0.09):
    tt = t(d); return np.sin(2 * np.pi * f * tt) * env(len(tt), 0.004, 0.03) * 0.8 + np.sin(2 * np.pi * f * 2 * tt) * 0.1

def hover():
    tt = t(0.04); return np.sin(2 * np.pi * 2400 * tt) * np.exp(-tt * 90) * 0.5

def activate():
    tt = t(1.1)
    f = 400 + 1400 * (tt / tt[-1]) ** 2
    ph = np.cumsum(2 * np.pi * f / SR)
    x = np.sin(ph) * 0.5 + np.sign(np.sin(ph * 0.5)) * 0.15
    x *= env(len(tt), 0.02, 0.25)
    return x + np.concatenate([np.zeros(int(0.9 * SR)), beep(2200, 0.2)])[:len(tt)] * 0.8

def countdown(): return np.concatenate([beep(1320, 0.12), np.zeros(int(0.03 * SR)), beep(990, 0.08) * 0.5])

def denied(): return np.concatenate([beep(300, 0.14), np.zeros(int(0.04 * SR)), beep(240, 0.2)])

def pocket():
    n = int(0.55 * SR); tt = np.arange(n) / SR
    rustle = hp(white(n), 1500) * slow_mod(n, 30, 0.8, 3) * env(n, 0.05, 0.25)
    return rustle * 0.5

def siren():
    tt = t(4.0)
    f = 700 + 450 * (0.5 + 0.5 * np.sin(2 * np.pi * 0.5 * tt))
    ph = np.cumsum(2 * np.pi * f / SR)
    x = np.sin(ph) + 0.3 * np.sin(2 * ph) + 0.15 * np.sign(np.sin(ph))
    return x * env(len(tt), 0.2, 0.6) * 0.6

def tornado_roar():
    n = int(8 * SR)
    b = brown(n)
    low = LP(white(n), 180) * 3
    whistle = np.zeros(n)
    for f in (420, 610):
        mod = slow_mod(n, 0.6, 0.6, f)
        ph = np.cumsum(2 * np.pi * (f + 40 * np.sin(np.arange(n) / SR * 0.7)) / SR)
        whistle += np.sin(ph) * mod * 0.06
    rumble = (b * 0.9 + low) * slow_mod(n, 1.5, 0.45, 2)
    crackle = hp(white(n), 2000) * (R.random(n) < 0.002) * 2.0
    return loopable(rumble + whistle + LP(crackle, 3000))

def wind():
    n = int(8 * SR)
    w = white(n)
    gust = slow_mod(n, 0.4, 0.7, 5)
    body = LP(w, 500) * 2 * gust
    howl = np.zeros(n)
    for f, s in [(330, 6), (520, 7)]:
        ph = np.cumsum(2 * np.pi * (f + 60 * slow_mod(n, 0.3, 1.0, s)) / SR)
        howl += np.sin(ph) * gust ** 2 * 0.05
    hiss = hp(w, 3000) * 0.08 * gust
    return loopable(body + howl + hiss)

def rain():
    n = int(6 * SR)
    w = white(n)
    hiss = LP(hp(w, 800), 6000) * 0.6
    drops = np.zeros(n)
    idx = R.integers(0, n - 400, 9000)
    for i in idx:
        k = R.integers(60, 300); drops[i:i + k] += np.exp(-np.arange(k) / (k / 5)) * R.uniform(-1, 1)
    return loopable(hiss + LP(drops, 4500) * 0.6)

def quake():
    n = int(6 * SR)
    b = brown(n) * 2
    sub = np.sin(2 * np.pi * 38 * np.arange(n) / SR) * slow_mod(n, 2.5, 0.7, 9) * 0.5
    crunch = LP(white(n), 900) * (slow_mod(n, 6, 1.0, 10) ** 6) * 1.5
    return loopable(LP(b, 160) + sub + crunch)

def volcano_rumble():
    n = int(5 * SR)
    return LP(brown(n) * 2 + LP(white(n), 90) * 3, 200) * env(n, 0.3, 1.0)

def explosion(d=3.0, cutoff=900, boom_f=48):
    n = int(d * SR); tt = np.arange(n) / SR
    burst = LP(white(n), cutoff) * np.exp(-tt * 2.2)
    boom = np.sin(2 * np.pi * boom_f * tt * np.exp(-tt * 0.3)) * np.exp(-tt * 3) * 1.4
    crack = hp(white(n), 2000) * np.exp(-tt * 18) * 0.6
    tail = LP(brown(n), 250) * np.exp(-tt * 0.9) * 0.6
    return burst + boom + crack + tail

def fire():
    n = int(6 * SR)
    roar = LP(white(n), 400) * 1.5 * slow_mod(n, 1.0, 0.4, 11)
    pops = np.zeros(n)
    for i in R.integers(0, n - 2000, 700):
        k = R.integers(40, 400); pops[i:i + k] += np.exp(-np.arange(k) / (k / 6)) * R.uniform(-1, 1) * R.uniform(0.3, 1.2)
    return loopable(roar + hp(pops, 1200))

def blizzard():
    n = int(8 * SR)
    w = white(n); g = slow_mod(n, 0.5, 0.8, 13)
    return loopable(LP(w, 900) * 1.6 * g + hp(w, 4000) * 0.15 * g + np.sin(np.cumsum(2 * np.pi * (700 + 120 * g) / SR)) * 0.03 * g)

def sandstorm():
    n = int(8 * SR)
    w = white(n); g = slow_mod(n, 0.7, 0.6, 14)
    grit = hp(w, 2500) * (0.3 + 0.7 * (R.random(n) < 0.3)) * 0.25
    return loopable(LP(w, 700) * 1.4 * g + grit * g)

def meteor_whoosh():
    n = int(3 * SR); tt = np.arange(n) / SR
    sweep = 3000 * np.exp(-tt * 1.2) + 200
    x = np.zeros(n)
    w = white(n)
    for i in range(0, n, 512):
        x[i:i + 512] = LP(w[i:i + 512], sweep[i], 1)
    return x * np.sin(np.pi * tt / tt[-1]) ** 0.7 * 3 + LP(brown(n), 120) * np.sin(np.pi * tt / tt[-1]) * 0.6

def hail():
    n = int(0.25 * SR); tt = np.arange(n) / SR
    x = np.zeros(n)
    for k in range(5):
        off = int(R.uniform(0, 0.12) * SR); f = R.uniform(1800, 4200)
        x[off:] += np.sin(2 * np.pi * f * tt[:n - off]) * np.exp(-tt[:n - off] * 160) * R.uniform(0.4, 1)
    return x + hp(white(n), 3000) * np.exp(-tt * 60) * 0.3

def tsunami():
    n = int(8 * SR)
    w = white(n); g = slow_mod(n, 0.35, 0.5, 15)
    return loopable(LP(w, 350) * 2.5 * g + LP(brown(n), 120) * 1.2 + LP(hp(w, 1200), 5000) * 0.25 * g)

def flood():
    n = int(6 * SR)
    w = white(n)
    gurgle = np.zeros(n)
    for i in R.integers(0, n - 3000, 300):
        k = R.integers(800, 3000); f = R.uniform(150, 600)
        tt = np.arange(k) / SR
        gurgle[i:i + k] += np.sin(2 * np.pi * f * tt * (1 + tt * 3)) * np.exp(-tt * 12) * 0.4
    return loopable(LP(w, 600) * 1.2 * slow_mod(n, 0.8, 0.4, 16) + gurgle)

def landslide():
    n = int(5 * SR); tt = np.arange(n) / SR
    return (LP(brown(n), 200) * 2 + LP(white(n), 1200) * slow_mod(n, 8, 1, 17) ** 3) * env(n, 0.3, 1.5)

def drought():
    n = int(8 * SR)
    w = white(n)
    cic = np.sin(2 * np.pi * 4300 * np.arange(n) / SR) * (np.sin(2 * np.pi * 38 * np.arange(n) / SR) > 0.3) * slow_mod(n, 0.3, 0.9, 18) * 0.15
    return loopable(LP(w, 300) * 0.5 * slow_mod(n, 0.2, 0.6, 19) + cic)

def thunder():
    n = int(5 * SR); tt = np.arange(n) / SR
    crack = hp(white(n), 1500) * np.exp(-tt * 12) * 0.8
    roll = LP(brown(n), 300) * (np.exp(-tt * 0.8)) * slow_mod(n, 4, 0.7, 20) * 2
    return crack + roll

def creak():
    n = int(1.6 * SR); tt = np.arange(n) / SR
    f = 90 + 30 * np.sin(2 * np.pi * 1.3 * tt)
    ph = np.cumsum(2 * np.pi * f / SR)
    saw = (ph / np.pi) % 2 - 1
    return LP(saw, 1200) * (0.4 + 0.6 * slow_mod(n, 14, 1, 21)) * env(n, 0.1, 0.5)

SOUNDS = {
    "remote/click": click, "remote/release": release, "remote/beep": beep, "remote/hover": hover,
    "remote/activate": activate, "remote/countdown": countdown, "remote/pocket": pocket, "remote/denied": denied,
    "alert/siren": siren, "disaster/tornado": tornado_roar, "disaster/wind": wind, "disaster/rain": rain,
    "disaster/earthquake": quake, "disaster/volcano_rumble": volcano_rumble,
    "disaster/volcano_erupt": lambda: explosion(5.0, 700, 36), "disaster/fire": fire, "disaster/blizzard": blizzard,
    "disaster/sandstorm": sandstorm, "disaster/meteor_whoosh": meteor_whoosh,
    "disaster/meteor_impact": lambda: explosion(4.0, 1400, 55), "disaster/hail": hail, "disaster/tsunami": tsunami,
    "disaster/flood": flood, "disaster/landslide": landslide, "disaster/drought": drought, "disaster/thunder": thunder,
    "disaster/creak": creak,
}

def generate(root):
    for name, fn in SOUNDS.items():
        write(os.path.join(root, name + ".ogg"), fn())
