#!/usr/bin/env python3
"""Procedurally synthesises every CATACLYSM sound effect (original, MIT licensed with the mod).

Usage: python3 tools/gen_sounds.py   (needs numpy, scipy and ffmpeg with libvorbis)
Writes mono 44.1 kHz OGG files into src/main/resources/assets/cataclysmx/sounds/.
"""
import os, subprocess, tempfile, wave
import numpy as np
from scipy import signal

SR = 44100
OUT = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'cataclysmx', 'sounds')
rng = np.random.default_rng(1337)


def t(d):
    return np.arange(int(SR * d)) / SR


def noise(d):
    return rng.standard_normal(int(SR * d))


def lp(x, f, order=4):
    b, a = signal.butter(order, f / (SR / 2), 'low')
    return signal.lfilter(b, a, x)


def hp(x, f, order=2):
    b, a = signal.butter(order, f / (SR / 2), 'high')
    return signal.lfilter(b, a, x)


def bp(x, lo, hi, order=2):
    b, a = signal.butter(order, [lo / (SR / 2), hi / (SR / 2)], 'band')
    return signal.lfilter(b, a, x)


def env(d, attack, decay, curve=1.0):
    tt = t(d)
    e = np.minimum(1.0, tt / max(attack, 1e-4)) * np.exp(-tt / decay) ** curve
    return e


def pink(d):
    w = np.fft.rfft(noise(d))
    f = np.fft.rfftfreq(int(SR * d), 1 / SR)
    f[0] = 1
    return np.fft.irfft(w / np.sqrt(f), int(SR * d))


def norm(x, peak=0.89):
    x = x - np.mean(x)
    m = np.max(np.abs(x)) + 1e-9
    return x / m * peak


def fade_out(x, ms=40):
    n = int(SR * ms / 1000)
    x[-n:] *= np.linspace(1, 0, n)
    return x


def soft_clip(x, drive=1.5):
    return np.tanh(x * drive) / np.tanh(drive)


def write(name, x):
    x = fade_out(norm(x))
    path = os.path.join(OUT, name + '.ogg')
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with tempfile.NamedTemporaryFile(suffix='.wav', delete=False) as tmp:
        tmpname = tmp.name
    with wave.open(tmpname, 'wb') as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes((np.clip(x, -1, 1) * 32767).astype(np.int16).tobytes())
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', tmpname, '-c:a', 'libvorbis', '-q:a', '4', path], check=True)
    os.remove(tmpname)
    print('wrote', path)


def place(dst, src, at):
    i = int(at * SR)
    n = min(len(src), len(dst) - i)
    if n > 0:
        dst[i:i + n] += src[:n]


def explosion_near(seed):
    d = 4.0
    tt = t(d)
    crack = hp(noise(d), 1500) * env(d, 0.0005, 0.012)
    body = lp(noise(d), 900) * env(d, 0.003, 0.35)
    f0 = 55 + seed * 6
    sweep = np.sin(2 * np.pi * np.cumsum(f0 * np.exp(-tt / 0.6) + 28) / SR) * env(d, 0.004, 0.55)
    rumble = lp(pink(d), 220) * env(d, 0.04, 1.1)
    rumble = rumble / (np.max(np.abs(rumble)) + 1e-9)
    debris = np.zeros_like(tt)
    for _ in range(60 + seed * 10):
        at = 0.15 + rng.exponential(0.5)
        if at < d - 0.2:
            g = bp(noise(0.06), 600, 4000) * env(0.06, 0.001, 0.012) * rng.uniform(0.05, 0.3)
            place(debris, g, at)
    x = crack * 0.9 + body * 0.9 + sweep * 1.2 + rumble * 0.9 + debris * 0.5
    return soft_clip(norm(x), 2.2)


def explosion_far(seed):
    d = 5.0
    tt = t(d)
    thump = np.sin(2 * np.pi * np.cumsum(38 * np.exp(-tt / 0.9) + 22) / SR) * env(d, 0.06, 0.7)
    rumble = lp(pink(d), 150) * env(d, 0.12, 1.5)
    rumble /= np.max(np.abs(rumble)) + 1e-9
    x = thump * 1.0 + rumble * 0.9
    # echoes off terrain
    for k, (dl, g) in enumerate([(0.35, 0.4), (0.8, 0.28), (1.5, 0.18)]):
        e = np.zeros_like(x)
        place(e, x * g, dl + seed * 0.07)
        x = x + lp(e, 120)
    return soft_clip(norm(x), 1.6)


def explosion_tail(seed):
    d = 7.0
    tt = t(d)
    base = lp(pink(d), 120 + seed * 15)
    base /= np.max(np.abs(base)) + 1e-9
    am = 0.55 + 0.45 * lp(np.abs(noise(d)), 3)
    am /= np.max(am)
    return base * am * env(d, 0.6, 2.6)


def shockwave():
    d = 1.6
    tt = t(d)
    n = noise(d)
    out = np.zeros_like(tt)
    # band-pass sweeping down: a whoosh
    seg = 256
    for i in range(0, len(n) - seg, seg):
        frac = i / len(n)
        f = 3500 * (1 - frac) ** 2 + 180
        out[i:i + seg] = bp(n[i:i + seg], f * 0.6, min(f * 1.6, 20000))
    out *= env(d, 0.02, 0.45)
    thump = np.sin(2 * np.pi * 45 * tt) * env(d, 0.002, 0.12)
    return out + thump * 0.8


def impact(kind, seed):
    d = {'stone': 0.35, 'wood': 0.4, 'glass': 0.6, 'dirt': 0.3, 'metal': 0.9}[kind]
    tt = t(d)
    if kind == 'stone':
        x = bp(noise(d), 300, 3000) * env(d, 0.0005, 0.03) + np.sin(2 * np.pi * (110 + seed * 25) * tt) * env(d, 0.001, 0.05) * 0.6
    elif kind == 'wood':
        modes = [(380 + seed * 30, 0.06), (720 + seed * 40, 0.04), (1250, 0.025)]
        x = sum(np.sin(2 * np.pi * f * tt) * env(d, 0.0008, dc) for f, dc in modes) + bp(noise(d), 500, 2500) * env(d, 0.0005, 0.01) * 0.6
    elif kind == 'glass':
        x = np.zeros_like(tt)
        for _ in range(6 + seed):
            f = rng.uniform(2500, 7500)
            x += np.sin(2 * np.pi * f * tt + rng.uniform(0, 6)) * env(d, 0.0003, rng.uniform(0.05, 0.18)) * rng.uniform(0.3, 1)
        x += hp(noise(d), 3000) * env(d, 0.0003, 0.008)
    elif kind == 'dirt':
        x = lp(noise(d), 700) * env(d, 0.002, 0.05) + np.sin(2 * np.pi * 70 * tt) * env(d, 0.002, 0.05) * 0.5
    else:
        modes = [(523 + seed * 40, 0.4), (1311 + seed * 60, 0.25), (2240, 0.18), (3100, 0.1)]
        x = sum(np.sin(2 * np.pi * f * tt) * env(d, 0.0005, dc) * a for (f, dc), a in zip(modes, [1, 0.6, 0.4, 0.25]))
        x += bp(noise(d), 1000, 6000) * env(d, 0.0004, 0.01) * 0.5
    return x


def rubble(seed):
    d = 3.0
    out = lp(pink(d), 300) * env(d, 0.05, 0.8) * 0.4
    out /= np.max(np.abs(out)) + 1e-9
    out *= 0.4
    for _ in range(140 + seed * 30):
        at = rng.exponential(0.7)
        if at > d - 0.4:
            continue
        kind = rng.choice(['stone', 'stone', 'dirt', 'wood'])
        g = impact(kind, int(rng.integers(0, 3)))
        place(out, g * rng.uniform(0.1, 0.6) * np.exp(-at / 1.2), at)
    return out


def glass_shatter(seed):
    d = 1.4
    out = hp(noise(d), 2500) * env(d, 0.001, 0.08) * 0.8
    for _ in range(45 + seed * 10):
        at = rng.exponential(0.18)
        if at < d - 0.6:
            place(out, impact('glass', int(rng.integers(0, 4))) * rng.uniform(0.2, 0.8), at)
    return out


def fire_crackle(seed):
    d = 4.0
    roar = bp(pink(d), 80, 1200)
    roar /= np.max(np.abs(roar)) + 1e-9
    roar *= 0.25 * (0.7 + 0.3 * lp(np.abs(noise(d)), 2) / 1.5)
    out = roar.copy()
    for _ in range(90 + seed * 20):
        at = rng.uniform(0, d - 0.05)
        c = hp(noise(0.02), 1500) * env(0.02, 0.0002, rng.uniform(0.001, 0.005)) * rng.uniform(0.2, 1)
        place(out, c, at)
    n = int(SR * 0.3)
    out[:n] *= np.linspace(0, 1, n)
    return out


def steam():
    d = 2.2
    x = hp(noise(d), 2500) * env(d, 0.08, 0.8)
    return x * (0.8 + 0.2 * np.sin(2 * np.pi * 7 * t(d)))


def creak(seed):
    d = 2.2
    tt = t(d)
    f = 60 + 25 * np.sin(2 * np.pi * 0.6 * tt + seed) + 8 * lp(noise(d), 5) * 20
    saw = signal.sawtooth(2 * np.pi * np.cumsum(f) / SR)
    x = bp(saw, 150, 1400) * env(d, 0.25, 1.0)
    groan = lp(pink(d), 200) * env(d, 0.3, 1.2)
    groan /= np.max(np.abs(groan)) + 1e-9
    crack = np.zeros_like(tt)
    place(crack, bp(noise(0.08), 300, 4000) * env(0.08, 0.001, 0.02), 1.1 + seed * 0.2)
    return x * 0.7 + groan * 0.5 + crack * 0.8


def strike_incoming():
    # falling-round whistle: pitch sweeps down while it gets louder, ending in a rush of air
    d = 2.0
    tt = t(d)
    f = 1900 * np.exp(-tt / 1.6) + 420
    tone = np.sin(2 * np.pi * np.cumsum(f) / SR) * (0.6 + 0.4 * np.sin(2 * np.pi * 5.5 * tt) * 0.15)
    air = bp(noise(d), 800, 5000)
    air /= np.max(np.abs(air)) + 1e-9
    loud = (tt / d) ** 2.2
    x = (tone * 0.8 + air * 0.35) * (0.08 + loud)
    n = int(SR * 0.03)
    x[-n:] *= np.linspace(1, 0, n)
    return x


def strike_beep():
    d = 0.12
    tt = t(d)
    x = np.sin(2 * np.pi * 1320 * tt) * np.minimum(1, tt / 0.004) * np.exp(-tt / 0.06)
    return x


def gun_fire(seed):
    # 9mm pistol: supersonic crack + muzzle blast body + short room/terrain tail
    d = 1.1
    tt = t(d)
    crack = hp(noise(d), 2500) * env(d, 0.0002, 0.004 + seed * 0.0005)
    body = bp(noise(d), 150, 2500) * env(d, 0.0005, 0.035)
    thump = np.sin(2 * np.pi * (95 + seed * 8) * tt) * env(d, 0.001, 0.04)
    tail = lp(pink(d), 1200) * env(d, 0.02, 0.28)
    tail /= np.max(np.abs(tail)) + 1e-9
    x = crack * 1.0 + body * 1.2 + thump * 0.7 + tail * 0.22
    return soft_clip(norm(x), 2.5)


def gun_click(kind):
    d = {'dry': 0.15, 'out': 0.35, 'in': 0.35, 'slide': 0.45}[kind]
    tt = t(d)
    out = np.zeros_like(tt)
    def click(at, f, dec, amp):
        c = bp(noise(0.05), f * 0.6, min(f * 1.6, 18000)) * env(0.05, 0.0002, dec) * amp
        place(out, c, at)
    if kind == 'dry':
        click(0.0, 3500, 0.006, 1.0)
    elif kind == 'out':
        click(0.0, 2500, 0.008, 0.8); click(0.05, 1200, 0.03, 0.6)
        out += bp(noise(d), 300, 1500) * env(d, 0.06, 0.08) * 0.15
    elif kind == 'in':
        click(0.0, 1500, 0.02, 0.7); click(0.06, 3000, 0.008, 1.0)
    else:
        click(0.0, 2800, 0.01, 0.8)
        out += bp(noise(d), 1500, 6000) * np.clip((tt - 0.02) / 0.1, 0, 1) * env(d, 0.001, 0.08) * 0.25
        click(0.16, 2200, 0.012, 1.0)
    return out


def bullet_impact(seed):
    d = 0.4
    tt = t(d)
    x = bp(noise(d), 600, 6000) * env(d, 0.0003, 0.02) + np.sin(2 * np.pi * (180 + seed * 40) * tt) * env(d, 0.001, 0.03) * 0.5
    if seed == 3:  # ricochet whine
        f = 3200 * np.exp(-tt / 0.25) + 900
        x += np.sin(2 * np.pi * np.cumsum(f) / SR) * env(d, 0.01, 0.12) * 0.35
    return x


def gun_handling(kind, seed=1):
    # foley for weapon handling: fire-selector clicks, draw from holster, aim cloth rustle, inspect, melee swing
    d = {'select': 0.25, 'draw': 0.6, 'aim': 0.3, 'inspect': 1.6, 'melee': 0.45}[kind]
    tt = t(d)
    out = np.zeros_like(tt)
    def click(at, f, dec, amp):
        c = bp(noise(0.05), f * 0.6, min(f * 1.6, 18000)) * env(0.05, 0.0002, dec) * amp
        place(out, c, at)
    def rustle(at, dur, amp, lo=400, hi=4000):
        r = bp(noise(dur), lo, hi) * np.sin(np.pi * np.clip(t(dur) / dur, 0, 1)) ** 2 * amp
        r *= 0.6 + 0.4 * np.abs(lp(noise(dur), 30))
        place(out, r, at)
    if kind == 'select':
        click(0.0, 4200, 0.004, 0.9); click(0.07, 2600, 0.008, 0.7)
    elif kind == 'draw':
        rustle(0.0, 0.32, 0.5, 300, 3000)
        click(0.26, 2400, 0.012, 0.6); click(0.34, 4000, 0.006, 0.45)
    elif kind == 'aim':
        rustle(0.0, 0.22, 0.6, 500, 5000)
        click(0.17, 1800, 0.01, 0.15)
    elif kind == 'inspect':
        rustle(0.0, 0.45, 0.45); rustle(0.75, 0.4, 0.4)
        click(0.42, 3000, 0.008, 0.5); click(1.05, 2600, 0.01, 0.55)
        click(1.18, 3400, 0.006, 0.45); rustle(1.2, 0.35, 0.3)
    else:
        f = 900 + 500 * np.sin(np.pi * np.clip(tt / 0.25, 0, 1))
        sw = bp(noise(d), 250, 2200) * np.sin(np.pi * np.clip(tt / 0.28, 0, 1)) ** 3
        out += sw * 0.8 + np.sin(2 * np.pi * np.cumsum(f) / SR) * 0.02 * np.sin(np.pi * np.clip(tt / 0.28, 0, 1)) ** 3
    return out


def rocket_roar(d, seed=3):
    # turbulent rocket exhaust: low rumble, mid roar and crackle bursts
    rng = np.random.default_rng(seed)
    tt = t(d)
    rumble = lp(noise(d), 120) * 2.5
    roar = bp(noise(d), 200, 2500) * 0.9
    crack = hp(noise(d), 1500) * (rng.random(len(tt)) < 0.004) * 6
    crack = lp(crack, 6000)
    mod = 0.75 + 0.25 * lp(noise(d), 8) * 4
    return (rumble + roar + crack * 0.5) * mod


def missile_sound(kind):
    if kind == 'launch':
        d = 7.0
        tt = t(d)
        x = rocket_roar(d, 5)
        e = np.clip(tt / 2.2, 0, 1) ** 1.5 * np.exp(-np.clip(tt - 4.0, 0, None) / 1.2)
        ign = bp(noise(d), 300, 3000) * env(d, 0.01, 0.25) * 0.8  # igniter pop
        return soft_clip((x * e + ign) * 1.2)
    if kind == 'flight':
        d = 4.0
        x = rocket_roar(d, 9)
        # loop-friendly: crossfade the ends
        n = int(0.3 * SR)
        x[:n] = x[:n] * np.linspace(0, 1, n) + x[-n:] * np.linspace(1, 0, n)
        return x[:-n]
    if kind == 'incoming':
        d = 3.2
        tt = t(d)
        f = 2400 - 1500 * (tt / d) ** 1.4
        ph = 2 * np.pi * np.cumsum(f) / SR
        whistle = np.sin(ph) * 0.35 + bp(noise(d), 600, 3500) * 0.5
        return whistle * np.clip(tt / 2.6, 0, 1) ** 2 * (tt < 3.1)
    raise ValueError(kind)


def nuke_blast(src_path):
    import subprocess as sp, tempfile as tf
    d = 12.0
    out = np.zeros(int(d * SR))
    # the user's huge blast recording, slowed and deepened
    try:
        with tf.NamedTemporaryFile(suffix='.raw', delete=False) as tmp:
            name = tmp.name
        sp.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', src_path, '-f', 's16le', '-ac', '1', '-ar', str(SR), name], check=True)
        rec = np.fromfile(name, dtype=np.int16).astype(np.float64) / 32768.0
        os.remove(name)
        slow = 0.62
        idx = np.arange(0, len(rec) - 1, slow)
        rec = np.interp(idx, np.arange(len(rec)), rec)
        place(out, rec[:len(out)] * 1.0, 0.0)
    except Exception as ex:
        print('no recording', ex)
    tt = t(d)
    crack = hp(noise(d), 800) * env(d, 0.002, 0.08) * 1.4
    boom = lp(noise(d), 60) * env(d, 0.03, 2.5) * 6.0
    roll = lp(noise(d), 180) * env(d, 0.8, 4.5) * 2.2 * (0.7 + 0.3 * np.sin(tt * 1.3))
    return soft_clip(out * 0.8 + crack + boom + roll, 1.3)


if __name__ == '__main__':
    import sys
    if len(sys.argv) > 1 and sys.argv[1] == 'missile':
        for k in ['launch', 'flight', 'incoming']: write(f'missile/{k}1', missile_sound(k))
        write('nuke/blast1', nuke_blast(os.path.join(OUT, 'user', 'blast_huge.ogg')))
        sys.exit(0)
    if len(sys.argv) > 1 and sys.argv[1] == 'handling':
        for k in ['select', 'draw', 'aim', 'inspect', 'melee']: write(f'gun/{k}1', gun_handling(k))
        sys.exit(0)
    if len(sys.argv) > 1 and sys.argv[1] == 'gun':
        for i in range(1, 4): write(f'gun/fire{i}', gun_fire(i))
        for k in ['dry', 'out', 'in', 'slide']: write(f'gun/{k}1', gun_click(k))
        for i in range(1, 4): write(f'gun/impact{i}', bullet_impact(i))
        sys.exit(0)
    if len(sys.argv) > 1 and sys.argv[1] == 'strike':
        write('strike/incoming1', strike_incoming())
        write('strike/beep1', strike_beep())
        sys.exit(0)
    for i in range(1, 4):
        write(f'explosion/near{i}', explosion_near(i))
    for i in range(1, 3):
        write(f'explosion/far{i}', explosion_far(i))
        write(f'explosion/tail{i}', explosion_tail(i))
    write('explosion/shockwave1', shockwave())
    for kind, n in [('stone', 4), ('wood', 3), ('glass', 3), ('dirt', 3), ('metal', 2)]:
        for i in range(1, n + 1):
            write(f'debris/{kind}{i}', impact(kind, i))
    for i in range(1, 4):
        write(f'debris/rubble{i}', rubble(i))
    for i in range(1, 3):
        write(f'glass/shatter{i}', glass_shatter(i))
    for i in range(1, 4):
        write(f'fire/crackle{i}', fire_crackle(i))
    write('steam/hiss1', steam())
    for i in range(1, 3):
        write(f'structure/creak{i}', creak(i))
    write('strike/incoming1', strike_incoming())
    write('strike/beep1', strike_beep())
