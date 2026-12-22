"""Muzyka i efekty filmu (synteza, numpy; bez sampli i licencji). Efekty interfejsu to oryginalne dźwięki Luny z luna.py.
python dzwiek.py <katalog wyjściowy>  →  muzyka.wav, efekty.wav (48 kHz stereo, 29 s)"""
import ast, math, random, sys, wave
from pathlib import Path
import numpy as np
HERE = Path(__file__).resolve().parent; OUT = Path(sys.argv[1] if len(sys.argv) > 1 else "."); OUT.mkdir(parents=True, exist_ok=True)
SR, DUR = 48000, 29.0; N = int(SR * DUR); rng = np.random.default_rng(7)

def luna_sounds():
    src = (HERE / "../../luna.py").read_text(encoding="utf-8"); ns = {"math": math, "random": random, "_SR": SR}
    for n in ast.parse(src).body:
        if isinstance(n, ast.FunctionDef) and n.name.startswith("_snd_"):
            exec(compile(ast.Module([n], []), "luna.py", "exec"), ns)
    return {k: np.array(v) for k, v in ns["_snd_defs"]().items()}

def put(buf, t, x, g=1.0, pan=0.0):
    i = int(t * SR)
    if i < 0: x = x[-i:]; i = 0
    x = x[: N - i] * g; a = (pan + 1) * math.pi / 4
    buf[i:i + len(x), 0] += x * math.cos(a) * 1.414; buf[i:i + len(x), 1] += x * math.sin(a) * 1.414

def tt(d): return np.arange(int(d * SR)) / SR
def filt(x, lo=0, hi=1e9, s=2):
    f = np.fft.rfftfreq(len(x), 1 / SR); H = 1 / (1 + (f / hi) ** (2 * s))
    if lo: H = H * (1 - 1 / (1 + (f / lo) ** (2 * s)))
    return np.fft.irfft(np.fft.rfft(x) * H, len(x))
def reverb(b, d=1.6, wet=.2):
    n = int(d * SR); t = np.arange(n) / SR; out = b.copy()
    for c in (0, 1):
        ir = filt(rng.normal(size=n) * np.exp(-t * 4.2 / d), 250, 5200); ir /= np.sqrt((ir ** 2).sum()); m = N + n
        out[:, c] += wet * np.fft.irfft(np.fft.rfft(b[:, c], m) * np.fft.rfft(ir, m), m)[:N]
    return out
def hz(m): return 440 * 2 ** ((m - 69) / 12)
def pluck(m, d=.5, br=6):
    t = tt(d); f = hz(m); x = sum(np.sin(2 * np.pi * f * k * t + k) / k * np.exp(-t * (5 + br * k * .55)) for k in range(1, 9)); return x * np.minimum(1, t / .003) * .5
def kick():
    t = tt(.34); return np.sin(2 * np.pi * (46 * t + 3.4 * (1 - np.exp(-t * 34)))) * np.exp(-t * 9.5) + .25 * rng.normal(size=len(t)) * np.exp(-t * 420)
def clap():
    t = tt(.22); e = sum(np.exp(-np.maximum(t - o, 0) * 55) * (t >= o) for o in (0, .011, .021)); return filt(rng.normal(size=len(t)), 900, 7000) * e * .5
def hat(d=.05): t = tt(d * 3); return filt(rng.normal(size=len(t)), 7500) * np.exp(-t / d * 2.2)
def whoosh(d=.7, f0=250, f1=3200, peak=.55):
    t = tt(d); x = t / d; w = rng.normal(size=len(t)); parts = np.geomspace(f0, f1, 7); out = np.zeros(len(t))
    pos = (x / peak).clip(0, 1) * 6 - ((x - peak) / (1 - peak)).clip(0, 1) * 3
    for i, f in enumerate(parts): out += filt(w, f * .6, f * 1.6) * np.exp(-((pos - i) ** 2)) / (1 + i * .12)
    return out * np.where(x < peak, (x / peak) ** 2.2, ((1 - x) / (1 - peak)).clip(0, 1) ** 1.7)
def boom(d=1.4): t = tt(d); return np.sin(2 * np.pi * (38 * t + 2.6 * (1 - np.exp(-t * 14)))) * np.exp(-t * 3.4)

# --- muzyka: 120 BPM, D-dur/h-moll (ta sama tonacja co dźwięki Luny) ---
mus = np.zeros((N, 2)); drums = np.zeros((N, 2)); duck = np.ones(N); B = .5
CH = [(38, [62, 66, 69, 73]), (35, [62, 66, 69, 71]), (31, [62, 66, 67, 71]), (33, [61, 64, 69, 71])]
for i in range(9):                                             # hook: przyspieszający puls + narastanie
    put(mus, i * .25, pluck(50, .3, 3), .30 + i * .03)
t = tt(2.25); ris = filt(rng.normal(size=len(t)), 500, 9000) * (t / 2.25) ** 3 * .22; put(mus, 0, ris)
KICKS = [2.5 + i * B for i in range(int((25.5 - 2.5) / B))]; KICKS = [k for k in KICKS if not (22.4 < k < 22.9)]
for k in KICKS:
    put(drums, k, kick(), .62); i = int(k * SR); d = tt(.3); duck[i:i + len(d)] = np.minimum(duck[i:i + len(d)], 1 - .6 * np.exp(-d * 11))
for i in range(int((25.5 - 4.5) / .25)):
    p = 4.5 + i * .25
    if i % 2: put(drums, p, hat(.05), .15, .25)
    elif p >= 8.5: put(drums, p, hat(.022), .07, -.3)
for k in KICKS[1::2]:
    if k >= 6: put(drums, k, clap(), .30)
PAT = [0, .375, .75, 1.0, 1.375, 1.75]
for bar in range(12):
    t0 = 2.5 + bar * 2; root, ch = CH[bar % 4]
    if t0 > 25: break
    for j, o in enumerate(PAT):
        if t0 + o < 25.6: put(mus, t0 + o, pluck(ch[(j * 2 + bar) % 4] + (12 if j in (2, 5) else 0), .7), .20, .5 * (-1) ** j)
    d = tt(2.0); pad = sum(np.sin(2 * np.pi * hz(m) * d * (1 + e)) for m in ch for e in (-.0016, .0016)) * np.sin(np.pi * np.minimum(d / 2, 1)) ** .5; put(mus, t0, filt(pad, 200, 1800), .022)
    for o in (0, .75, 1.25, 1.5):
        if t0 + o < 25.5: d = tt(.3); put(mus, t0 + o, np.tanh(1.6 * np.sin(2 * np.pi * hz(root) * d)) * np.exp(-d * 6) * np.minimum(1, d / .004), .30)
mus *= duck[:, None]
for t0, ns, g in ((26.0, [38, 50, 62, 66, 69, 73, 76], .30), (27.05, [74, 78, 81], .16)):  # zakończenie
    for j, m in enumerate(ns): put(mus, t0 + j * .02, pluck(m, 2.6, 1.2), g, (j % 3 - 1) * .4)
mus = reverb(mus, 1.8, .22) + reverb(drums, .5, .06)

# --- efekty: zgrane co do klatki z film.js ---
L = luna_sounds(); fx = np.zeros((N, 2))
for i in range(18): put(fx, max(0, -.35 + i * .075), L["tick"], .30, -.5 if i % 2 == 0 else .5)
put(fx, 1.75, whoosh(.62, 3000, 300, .8), .5); put(fx, 2.36, boom(), .55); put(fx, 2.38, L["pop2"], .6)
for t0, d, g in ((3.45, 1.0, .42), (4.5, .9, .30), (5.85, .8, .26), (7.25, 1.0, .26), (10.2, .85, .42), (11.55, .8, .24), (13.9, .85, .34), (15.5, .75, .24), (17.15, .85, .30), (20.15, .85, .32), (22.55, .95, .46), (23.8, .6, .28), (24.65, .6, .28), (25.35, .6, .36)):
    put(fx, t0, whoosh(d), g, rng.uniform(-.25, .25))
for t0, n, g in ((4.42, "slide_in", .5), (6.6, "click", .8), (7.27, "pick", .9), (7.88, "hover", .8), (8.5, "drop", 1.1), (8.54, "slide_in", .8), (11.42, "click", .8), (11.46, "pop1", .5), (12.08, "block", 1.2), (14.5, "click", .8), (14.54, "panel_open", 1.4),
                 (15.72, "click", .8), (15.75, "switch", 1.0), (17.68, "drop", .6), (17.72, "pop3", .5), (20.2, "click", .9), (26.0, "chime", 1.1), (27.07, "pop4", .6)):
    put(fx, t0, L[n], g)
for j, k in enumerate((18.3, 18.46, 18.6, 18.76, 18.98, 19.14)): put(fx, k, L["tick"], .8, .15 * (-1) ** j)
put(fx, 26.0, boom(1.8), .5); fx = reverb(fx, .9, .10)

def save(name, x):
    x[-int(.35 * SR):] *= np.linspace(1, 0, int(.35 * SR))[:, None]
    with wave.open(str(OUT / name), "wb") as w:
        w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR); w.writeframes((np.tanh(x * .8) * 32000).astype("<i2").tobytes())
    print(name, "szczyt %.2f" % np.abs(x).max())
save("muzyka.wav", mus); save("efekty.wav", fx)
