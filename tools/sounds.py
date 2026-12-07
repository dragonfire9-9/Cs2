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


# ----------------------------------------------------------------------------- cinematic layer

def reverb(x, decay=2.2, mix=0.35, pre=0.02, seed=40):
    """Convolution with a synthetic diffuse tail: gives one-shots a big outdoor 'space'."""
    from scipy.signal import fftconvolve
    r = np.random.default_rng(seed)
    n = int(decay * SR); tt = np.arange(n) / SR
    ir = r.standard_normal(n) * np.exp(-tt * 6.9 / decay)
    ir = LP(ir, 3500, 1)
    ir = np.concatenate([np.zeros(int(pre * SR)), ir]); ir /= np.abs(ir).sum() ** 0.5 * 4
    wet = fftconvolve(x, ir)[:len(x) + len(ir) - 1]
    dry = np.concatenate([x, np.zeros(len(wet) - len(x))])
    return dry * (1 - mix) + wet / (np.abs(wet).max() + 1e-9) * np.abs(x).max() * mix

def sweep_lp(x, cut, block=256):
    out = np.zeros_like(x)
    for i in range(0, len(x), block): out[i:i + block] = LP(x[i:i + block], float(cut[i]), 1)
    return out

def pad(x, sec): return np.concatenate([x, np.zeros(int(sec * SR))])

def sub_hit(f0=55, d=1.6, drop=0.5):
    tt = t(d); f = f0 * (1 + drop * np.exp(-tt * 12))
    return np.sin(np.cumsum(2 * np.pi * f / SR)) * np.exp(-tt * 2.6)

def braam(d=3.6, f0=43.65, bright=1.0):
    """Trailer-style brass blast: stacked detuned saws through a swelling low-pass, plus sub and impact."""
    tt = t(d); x = np.zeros(len(tt))
    for mul in (1, 2, 3, 1.5):
        for det in (-0.012, 0, 0.009):
            ph = np.cumsum(2 * np.pi * f0 * mul * (1 + det) * (1 + 0.004 * np.sin(2 * np.pi * 5.1 * tt)) / SR)
            x += ((ph / np.pi) % 2 - 1) / mul
    cut = 120 + 1600 * bright * (1 - np.exp(-tt * 9)) * np.exp(-tt * 0.55)
    out = np.zeros_like(x)
    for i in range(0, len(x), 256): out[i:i + 256] = LP(x[i:i + 256] + 0, cut[i], 1)
    out = LP(out, 2600, 1)
    out = np.tanh(out * 1.6) * env(len(tt), 0.03, 1.6)
    hit = pad(sub_hit(f0, 1.8), d)[:len(tt)] * 1.1 + pad(LP(white(int(0.3 * SR)), 1800) * np.exp(-t(0.3) * 14), d)[:len(tt)] * 0.6
    return out + hit

def riser(d=3.0):
    tt = t(d); k = tt / d
    w = white(len(tt)); noise = (w - sweep_lp(w, 300 + 5000 * k ** 2)) * k ** 2.5 * 0.7
    tones = np.zeros(len(tt))
    for base in (110, 165, 220):
        f = base * 2 ** (k * 1.5)
        tones += np.sin(np.cumsum(2 * np.pi * f / SR)) * 0.18
    pulse = (np.sin(2 * np.pi * (4 + 14 * k ** 2) * tt) > 0) * 0.5 + 0.5
    return (noise + tones * pulse * k) * env(len(tt), 0.2, 0.02)

def countdown_tick():
    tt = t(1.2)
    metal = sum(np.sin(2 * np.pi * f * tt) * np.exp(-tt * dk) * a for f, dk, a in [(1870, 22, 0.5), (2960, 30, 0.3), (4410, 40, 0.15)])
    click = hp(white(len(tt)), 2500) * np.exp(-tt * 120) * 0.5
    return reverb(sub_hit(48, 1.2, 1.5) * 1.2 + metal + click, 1.8, 0.4)

def countdown_go(): return reverb(pad(braam(4.0, 41.2), 0.5), 3.2, 0.4)

def arrival(): return reverb(pad(braam(3.0, 36.7, 0.6) * 0.8 + pad(LP(brown(int(2.5 * SR)), 150) * np.exp(-t(2.5) * 1.2), 0.5)[:int(3 * SR)], 0.6), 3.0, 0.45)

def merge():
    n = int(2.2 * SR); sw = riser(2.2)
    rev = hp(white(n), 800)[::-1] * (np.arange(n) / n) ** 3 * 0.8   # reversed cymbal swell
    lead = sw + rev
    scream = np.sin(np.cumsum(2 * np.pi * (900 + 1400 * np.sin(np.linspace(0, 3, int(3 * SR)))) / SR)) * np.exp(-t(3) * 1.4) * 0.12
    blast = braam(4.5, 32.7, 1.3) + pad(explosion(3.0, 1100, 40) * 0.8, 1.5) + pad(scream, 1.5)
    return reverb(np.concatenate([lead, blast]), 3.8, 0.45)

def crash_hits(d, count, fmin, fmax, decay, noise_cut, seed):
    r = np.random.default_rng(seed); n = int(d * SR); x = np.zeros(n)
    for _ in range(count):
        off = int(r.uniform(0, d * 0.7) * SR); k = n - off; tt = np.arange(k) / SR
        body = sum(np.sin(2 * np.pi * r.uniform(fmin, fmax) * tt) for _ in range(3)) * np.exp(-tt * decay)
        x[off:] += (body * 0.3 + LP(white(k), noise_cut) * np.exp(-tt * decay * 0.7)) * r.uniform(0.4, 1)
    return x

def acc_tornado(): return reverb(crash_hits(2.5, 9, 120, 900, 9, 2500, 50) + LP(white(int(2.5 * SR)), 400) * slow_mod(int(2.5 * SR), 3, 0.8, 51) * 0.6, 1.5, 0.3)
def acc_thunder():
    tt = t(6); crack = hp(white(len(tt)), 900) * np.exp(-tt * 9) * 1.6
    zap = np.sin(np.cumsum(2 * np.pi * (3000 * np.exp(-tt * 40) + 80) / SR)) * np.exp(-tt * 25) * 0.4
    roll = LP(brown(len(tt)), 260) * np.exp(-tt * 0.55) * slow_mod(len(tt), 6, 0.8, 52) * 2.4
    return reverb(crack + zap + roll + sub_hit(40, 6) * 0.9, 3.5, 0.4)
def acc_gust():
    n = int(4 * SR); k = np.sin(np.pi * np.arange(n) / n) ** 1.5
    return sweep_lp(white(n), 300 + 1500 * k) * k * 2 + hp(white(n), 3500) * k * 0.15
def acc_wave():
    n = int(5 * SR); tt = np.arange(n) / SR
    build = sweep_lp(white(n), 200 + 900 * np.clip(tt / 1.5, 0, 1)) * np.clip(tt / 1.5, 0, 1) ** 2 * (tt < 1.6)
    smash = pad(np.zeros(int(1.5 * SR)), 0)[:0]
    hitn = n - int(1.5 * SR); ht = np.arange(hitn) / SR
    smash = np.concatenate([np.zeros(int(1.5 * SR)), (LP(white(hitn), 2500) * 2 + sub_hit(45, ht[-1] + 1 / SR)[:hitn] * 1.5) * np.exp(-ht * 1.1)])
    return reverb(build * 1.5 + smash + hp(white(n), 2000) * np.exp(-np.abs(tt - 2) * 1.5) * 0.25, 2.8, 0.35)
def acc_quake():
    tt = t(4); crack = sum(hp(white(len(tt)), 400) * np.exp(-np.maximum(0, tt - o) * 30) * (tt >= o) for o in (0, 0.12, 0.31, 0.5))
    return reverb(crack * 0.7 + sub_hit(30, 4, 0.3) * 1.8 + LP(brown(len(tt)), 120) * np.exp(-tt * 0.8) * 2, 2.5, 0.35)
def acc_rocks(): return reverb(crash_hits(3.5, 40, 300, 2400, 30, 1800, 53) + LP(brown(int(3.5 * SR)), 140) * env(int(3.5 * SR), 0.2, 1.5) * 1.5, 2.0, 0.3)
def acc_volcano():
    return reverb(explosion(6, 600, 30) * 1.3 + pad(crash_hits(4, 25, 200, 1500, 25, 1500, 54), 2)[:int(6 * SR)] * 0.5, 4.0, 0.45)
def acc_fire():
    n = int(2.5 * SR); tt = np.arange(n) / SR
    whoosh = LP(white(n), 600) * np.sin(np.pi * np.clip(tt / 1.2, 0, 1)) * 1.4
    pops = np.zeros(n); r = np.random.default_rng(55)
    for i in r.integers(0, n - 3000, 120):
        k = r.integers(60, 600); pops[i:i + k] += np.exp(-np.arange(k) / (k / 5)) * r.uniform(-1.4, 1.4)
    return reverb(whoosh + hp(pops, 900) + crash_hits(2.5, 2, 90, 300, 6, 700, 56) * 0.6, 1.4, 0.3)
def acc_meteor():
    tt = t(4.5)
    nwave = lambda o: np.where((tt >= o) & (tt < o + 0.03), 1 - 2 * (tt - o) / 0.03, 0)
    boom = LP(nwave(0) + nwave(0.11), 900) * 6
    return reverb(boom + sub_hit(38, 4.5, 1) * 1.4 + LP(brown(len(tt)), 200) * np.exp(-tt * 1) * 1.5, 3.5, 0.45)
def acc_blizzard():
    n = int(3.5 * SR); tt = np.arange(n) / SR
    ice = sum(np.sin(2 * np.pi * f * tt) * np.exp(-tt * 18) for f in (2400, 3700, 5100)) * 0.4 + hp(white(n), 3000) * np.exp(-tt * 25)
    return reverb(ice + acc_gust()[:n] * 0.7, 2.2, 0.4)
def acc_flood():
    n = int(4 * SR); k = np.clip(np.arange(n) / SR / 0.8, 0, 1) * np.exp(-np.maximum(0, np.arange(n) / SR - 1.2) * 1.2)
    w = white(n); r = np.random.default_rng(57); gl = np.zeros(n)
    for i in r.integers(0, n - 4000, 120):
        kk = r.integers(1000, 4000); tt = np.arange(kk) / SR; f = r.uniform(120, 500)
        gl[i:i + kk] += np.sin(2 * np.pi * f * tt * (1 + tt * 4)) * np.exp(-tt * 10) * 0.5
    return reverb(LP(w, 900) * 2 * k + gl * k + LP(brown(n), 100) * k, 1.8, 0.3)
def acc_drought():
    n = int(2.5 * SR); r = np.random.default_rng(58); x = np.zeros(n)
    for i in sorted(r.integers(0, n - 2000, 30)):
        k = r.integers(200, 1500); x[i:i + k] += hp(white(k), 1500) * np.exp(-np.arange(k) / (k / 8)) * r.uniform(0.3, 1)
    tt = np.arange(n) / SR
    return reverb(x + np.sin(2 * np.pi * 55 * tt) * np.sin(np.pi * tt / tt[-1]) * 0.25, 1.6, 0.35)
def acc_hail():
    n = int(2.5 * SR); x = np.zeros(n); r = np.random.default_rng(59); tt = np.arange(n) / SR
    for i in r.integers(0, n - 4000, 260):
        k = 3000; f = r.uniform(1500, 5000); kt = np.arange(k) / SR
        x[i:i + k] += np.sin(2 * np.pi * f * kt) * np.exp(-kt * 150) * r.uniform(0.2, 1)
    return reverb(x * np.sin(np.pi * tt / tt[-1]) + LP(white(n), 500) * 0.4 * np.sin(np.pi * tt / tt[-1]), 1.4, 0.3)
def acc_sand():
    g = acc_gust(); n = len(g)
    return g + hp(white(n), 2800) * (np.random.default_rng(60).random(n) < 0.25) * np.sin(np.pi * np.arange(n) / n) * 0.6

SOUNDS.update({
    "ui/countdown_tick": countdown_tick, "ui/countdown_riser": riser, "ui/countdown_go": countdown_go,
    "event/arrival": arrival, "event/merge": merge,
    "accent/tornado": acc_tornado, "accent/thunder": acc_thunder, "accent/gust": acc_gust, "accent/wave": acc_wave,
    "accent/quake": acc_quake, "accent/rocks": acc_rocks, "accent/volcano": acc_volcano, "accent/fire": acc_fire,
    "accent/meteor": acc_meteor, "accent/blizzard": acc_blizzard, "accent/flood": acc_flood, "accent/drought": acc_drought,
    "accent/hail": acc_hail, "accent/sand": acc_sand,
})

ONLY = None

def generate(root, only=None):
    for name, fn in SOUNDS.items():
        if only and not any(name.startswith(o) for o in only): continue
        write(os.path.join(root, name + ".ogg"), fn())
