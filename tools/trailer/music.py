"""Original dark 'slowed + reverb' trailer score for CATACLYSM (composed procedurally, no samples).
Written at 87.5 BPM and slowed to 0.8x (70 BPM, pitched down) for the slowed character."""
import numpy as np
from scipy.signal import fftconvolve, butter, sosfilt
import soundfile as sf

SR = 44100
rng = np.random.default_rng(7)
BPM = 87.5
BEAT = 60 / BPM
BAR = 4 * BEAT
SLOW = 0.8
# section layout in bars (before slowing): intro 4, build 1, drop A 6, break 2, drop B 6, outro 3
SECTIONS = [("intro", 4), ("build", 1), ("A", 6), ("break", 2), ("B", 6), ("outro", 3)]
NBARS = sum(n for _, n in SECTIONS)
N = int((NBARS * BAR + 6) * SR)
L = np.zeros(N)
R = np.zeros(N)


def sec_start(name):
    t = 0
    for n, b in SECTIONS:
        if n == name:
            return t
        t += b
    raise KeyError(name)


def midi(m):
    return 440.0 * 2 ** ((m - 69) / 12)


def env_adsr(n, a, d, s, r):
    t = np.arange(n) / SR
    e = np.ones(n) * s
    ai = int(a * SR)
    di = int(d * SR)
    if ai > 0:
        e[:ai] = np.linspace(0, 1, ai)
    if di > 0:
        e[ai:ai + di] = np.linspace(1, s, min(di, max(0, n - ai)))[:max(0, min(di, n - ai))]
    ri = int(r * SR)
    if ri > 0 and ri < n:
        e[-ri:] *= np.linspace(1, 0, ri)
    return e


def add(sig, t0, gain=1.0, pan=0.0):
    i = int(t0 * SR)
    if i >= N:
        return
    n = min(len(sig), N - i)
    l = np.cos((pan + 1) * np.pi / 4)
    r = np.sin((pan + 1) * np.pi / 4)
    if sig.ndim == 2:
        L[i:i + n] += sig[0, :n] * gain
        R[i:i + n] += sig[1, :n] * gain
    else:
        L[i:i + n] += sig[:n] * gain * l * 1.41
        R[i:i + n] += sig[:n] * gain * r * 1.41


def lp(x, f, order=2):
    return sosfilt(butter(order, f / (SR / 2), 'low', output='sos'), x)


def hp(x, f, order=2):
    return sosfilt(butter(order, f / (SR / 2), 'high', output='sos'), x)


def bp(x, f0, f1, order=2):
    return sosfilt(butter(order, [f0 / (SR / 2), f1 / (SR / 2)], 'band', output='sos'), x)


# ------------------------------------------------------------------ instruments

def pad(freqs, dur):
    n = int(dur * SR)
    t = np.arange(n) / SR
    out = np.zeros((2, n))
    for f in freqs:
        for ch, det in ((0, -0.11), (1, 0.13)):
            for v in (-1, 0, 1):
                ff = f * 2 ** ((det * v + det * 0.3) / 12)
                ph = rng.uniform(0, 2 * np.pi)
                s = np.zeros(n)
                for h in range(1, 10):
                    s += np.sin(2 * np.pi * ff * h * t + ph * h) / h
                out[ch] += s
    e = env_adsr(n, dur * 0.35, 0.1, 1.0, dur * 0.4)
    out[0] = lp(out[0] * e, 900)
    out[1] = lp(out[1] * e, 900)
    return out / (len(freqs) * 6)


def bass808(f, dur):
    n = int(dur * SR)
    t = np.arange(n) / SR
    fr = f * (1 + 1.2 * np.exp(-t * 35))
    ph = 2 * np.pi * np.cumsum(fr) / SR
    s = np.sin(ph) * np.exp(-t / 1.4)
    s = np.tanh(2.2 * s) * 0.8
    return s * env_adsr(n, 0.004, 0, 1, 0.08)


def kick():
    n = int(0.5 * SR)
    t = np.arange(n) / SR
    fr = 45 + 110 * np.exp(-t * 40)
    s = np.sin(2 * np.pi * np.cumsum(fr) / SR) * np.exp(-t * 7)
    click = hp(rng.standard_normal(n), 2000) * np.exp(-t * 300) * 0.3
    return np.tanh(1.6 * (s + click))


def snare():
    n = int(0.6 * SR)
    t = np.arange(n) / SR
    noise = bp(rng.standard_normal(n), 900, 7000) * np.exp(-t * 12)
    body = np.sin(2 * np.pi * 185 * t) * np.exp(-t * 25)
    clap = np.zeros(n)
    for k, d in enumerate((0, 0.011, 0.022)):
        i = int(d * SR)
        clap[i:] += bp(rng.standard_normal(n - i), 1000, 3000) * np.exp(-np.arange(n - i) / SR * 60) * 0.6
    return (noise * 0.7 + body * 0.5 + clap) * 0.8


def hat(open_=False):
    n = int((0.25 if open_ else 0.05) * SR)
    t = np.arange(n) / SR
    return hp(rng.standard_normal(n), 7000) * np.exp(-t * (14 if open_ else 90)) * 0.35


def bell(f, dur=2.5):
    n = int(dur * SR)
    t = np.arange(n) / SR
    mod = np.sin(2 * np.pi * f * 3.5 * t) * 2.2 * np.exp(-t * 3)
    s = np.sin(2 * np.pi * f * t + mod) * np.exp(-t * 1.6)
    s += 0.3 * np.sin(2 * np.pi * f * 2.0 * t) * np.exp(-t * 3)
    return s * 0.5


def cowbell(f):
    n = int(0.45 * SR)
    t = np.arange(n) / SR
    s = (np.sign(np.sin(2 * np.pi * f * t)) + np.sign(np.sin(2 * np.pi * f * 1.48 * t))) * 0.5
    s = bp(s, 500, 4000) * np.exp(-t * 9)
    return s * 0.35


def riser(dur):
    n = int(dur * SR)
    t = np.arange(n) / SR
    x = rng.standard_normal(n)
    out = np.zeros(n)
    seg = 2048
    for i in range(0, n, seg):
        f = 300 + 6000 * (i / n) ** 2
        out[i:i + seg] = bp(x[i:i + seg], f, min(f * 1.6, 18000))
    tone = np.sin(2 * np.pi * np.cumsum(80 + 600 * (t / dur) ** 2) / SR) * 0.3
    return (out * 0.8 + tone) * (t / dur) ** 2


def impact(dur=5.0):
    n = int(dur * SR)
    t = np.arange(n) / SR
    sub = np.sin(2 * np.pi * np.cumsum(32 + 60 * np.exp(-t * 6)) / SR) * np.exp(-t / 1.6)
    crash = lp(rng.standard_normal(n), 1800) * np.exp(-t / 0.9) * 0.6
    return np.tanh(1.8 * (sub + crash)) * 0.9


def reverb(x, secs=3.2, wet=0.35, damp=4000):
    n = int(secs * SR)
    t = np.arange(n) / SR
    irl = rng.standard_normal(n) * np.exp(-t / (secs / 5))
    irr = rng.standard_normal(n) * np.exp(-t / (secs / 5))
    irl = lp(irl, damp)
    irr = lp(irr, damp)
    irl /= np.sqrt(np.sum(irl ** 2))
    irr /= np.sqrt(np.sum(irr ** 2))
    if x.ndim == 1:
        x = np.vstack([x, x])
    yl = fftconvolve(x[0], irl)[:x.shape[1]]
    yr = fftconvolve(x[1], irr)[:x.shape[1]]
    return np.vstack([x[0] * (1 - wet) + yl * wet * 3, x[1] * (1 - wet) + yr * wet * 3])


# ------------------------------------------------------------------ score
# key: C# minor (slowed down to ~A minor). chords per bar: C#m, A, E, B  (i - VI - III - VII), darker voicings
ROOT = 49  # C#3
CHORDS = [[49, 52, 56, 61], [45, 52, 57, 61], [52, 56, 59, 64], [47, 54, 59, 63]]
BASS = [37, 33, 40, 35]
MEL = [73, 76, 75, 71, 68, 71, 73, 80, 76, 75, 73, 71]

drums = np.zeros((2, N))
music = np.zeros((2, N))


def put(buf, sig, t0, gain=1.0, pan=0.0):
    i = int(t0 * SR)
    if i >= N:
        return
    if sig.ndim == 1:
        lgain = np.cos((pan + 1) * np.pi / 4) * 1.41
        rgain = np.sin((pan + 1) * np.pi / 4) * 1.41
        sig = np.vstack([sig * lgain, sig * rgain])
    n = min(sig.shape[1], N - i)
    buf[:, i:i + n] += sig[:, :n] * gain


for bar in range(NBARS):
    t0 = bar * BAR
    sec = None
    acc = 0
    for name, nb in SECTIONS:
        if acc <= bar < acc + nb:
            sec = name
            local = bar - acc
        acc += nb
    ch = CHORDS[bar % 4]
    # pads everywhere (quieter in the drops)
    pg = {"intro": 0.9, "build": 0.9, "A": 0.55, "break": 1.0, "B": 0.6, "outro": 1.0}[sec]
    put(music, pad([midi(m) for m in ch], BAR + 1.5), t0, pg)
    if sec in ("intro", "break", "outro"):
        # sparse bell motif
        for k in range(0, 4, 2 if sec != "outro" else 4):
            put(music, bell(midi(MEL[(bar * 2 + k) % len(MEL)])), t0 + k * BEAT, 0.35, pan=(-0.4 if k % 4 == 0 else 0.4))
    if sec in ("A", "B"):
        # half-time trap beat
        for b in range(4):
            tb = t0 + b * BEAT
            if b in (0,) or (b == 2 and local % 2 == 1):
                put(drums, kick(), tb, 0.9)
            if b == 2:
                put(drums, snare(), tb, 0.55)
            # hats: 8ths with triplet rolls at bar ends
            if b == 3 and local % 2 == 1:
                for k in range(6):
                    put(drums, hat(), tb + k * BEAT / 6, 0.5, pan=0.2)
            else:
                put(drums, hat(), tb, 0.5, pan=0.2)
                put(drums, hat(), tb + BEAT / 2, 0.35, pan=-0.2)
        # 808 bass with a slide into the next root
        root = BASS[bar % 4]
        put(music, bass808(midi(root), BEAT * 2.6), t0, 0.85)
        put(music, bass808(midi(root), BEAT * 1.2), t0 + BEAT * 2.75, 0.6)
        # phonk cowbell melody in B
        if sec == "B":
            for k in range(8):
                m = MEL[(bar * 8 + k) % len(MEL)] + (12 if k % 4 == 3 else 0)
                if (k + bar) % 3 != 2:
                    put(music, cowbell(midi(m)), t0 + k * BEAT / 2, 0.5, pan=(-0.3 if k % 2 else 0.3))
        else:
            for k in (0, 1.5, 2.5):
                put(music, bell(midi(MEL[(bar + int(k * 2)) % len(MEL)] + 12), 1.5), t0 + k * BEAT, 0.22, pan=0.3)
    if sec == "build":
        put(music, riser(BAR), t0, 0.6)
        for k in range(16):
            put(drums, snare(), t0 + BAR * 0.5 + k * BAR / 32, 0.1 + 0.25 * k / 16)
    if sec == "break" and local == 1:
        put(music, riser(BAR), t0, 0.7)
        # heartbeat
        for b in range(4):
            put(drums, kick(), t0 + b * BEAT, 0.5)
            put(drums, kick(), t0 + b * BEAT + 0.16, 0.3)
    if sec == "intro":
        put(drums, kick(), t0, 0.25 if local < 2 else 0.4)

# impacts on the drops and at the title
for name in ("A", "B"):
    put(music, impact(), sec_start(name) * BAR, 0.9)
put(music, impact(7.0), sec_start("outro") * BAR, 0.7)

# vinyl crackle + tape hiss
hiss = lp(rng.standard_normal(N), 3000) * 0.012
crack = np.zeros(N)
idx = rng.integers(0, N, size=int(N / SR * 25))
crack[idx] = rng.uniform(0.05, 0.25, size=len(idx)) * rng.choice([-1, 1], size=len(idx))
crack = bp(crack, 1000, 8000)

music = reverb(music, 3.6, 0.4, 3500)
drums = reverb(drums, 2.2, 0.22, 6000)
mix = music + drums
mix[0] += hiss + crack * 0.5
mix[1] += hiss + crack * 0.5
# slowed: resample by 1/SLOW (longer and lower)
from scipy.signal import resample_poly
mix = np.vstack([resample_poly(mix[0], 5, 4), resample_poly(mix[1], 5, 4)])  # 0.8x speed
mix = np.vstack([lp(mix[0], 9000), lp(mix[1], 9000)])
mix = np.tanh(mix * 1.4 / np.max(np.abs(mix)) * 1.3)
mix /= np.max(np.abs(mix)) * 1.12
# fade out tail
n = mix.shape[1]
fade = int(4 * SR)
mix[:, -fade:] *= np.linspace(1, 0, fade)
sf.write("/home/claude/trailer/score.wav", mix.T, SR, subtype="PCM_16")
slowed_bar = BAR / SLOW
print("length", n / SR, "bar", slowed_bar)
acc = 0
for name, nb in SECTIONS:
    print(name, round(acc * slowed_bar, 2))
    acc += nb
