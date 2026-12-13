#!/usr/bin/env python3
"""Synthesises the Geiger clicks, the reactor alarm and the door sounds (vault, sliding blast door, hatch).

Usage: python3 tools/gen_nuclear_sounds.py   (needs numpy, scipy and ffmpeg with libvorbis)
"""
import os
import subprocess
import tempfile
import wave

import numpy as np
from scipy import signal

SR = 44100
OUT = "src/main/resources/assets/cataclysmx/sounds"
rng = np.random.default_rng(42)


def write(name, x, mono=True):
    x = np.asarray(x, dtype=np.float64)
    peak = np.max(np.abs(x)) or 1.0
    x = np.clip(x / peak * 0.89, -1, 1)
    path = f"{OUT}/{name}.ogg"
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as t:
        with wave.open(t.name, "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(SR)
            w.writeframes((x * 32767).astype(np.int16).tobytes())
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", t.name, "-c:a", "libvorbis", "-q:a", "5", path], check=True)
        os.unlink(t.name)


def env(n, attack, decay):
    t = np.arange(n) / SR
    return np.minimum(1, t / max(attack, 1e-4)) * np.exp(-t / decay)


def band(x, lo, hi, order=4):
    b, a = signal.butter(order, [lo / (SR / 2), hi / (SR / 2)], btype="band")
    return signal.lfilter(b, a, x)


def lowpass(x, hi, order=4):
    b, a = signal.butter(order, hi / (SR / 2), btype="low")
    return signal.lfilter(b, a, x)


def geiger(i):
    n = int(0.03 * SR)
    noise = rng.standard_normal(n)
    click = band(noise, 1800 + 400 * i, 7000) * env(n, 0.0002, 0.0018)
    click += 0.4 * np.sin(2 * np.pi * (3200 + 300 * i) * np.arange(n) / SR) * env(n, 0.0001, 0.001)
    return click


def alarm():
    # two-tone klaxon, 1.6 s
    t = np.arange(int(1.6 * SR)) / SR
    f = np.where((t * 2.5) % 1 < 0.5, 620, 480)
    ph = 2 * np.pi * np.cumsum(f) / SR
    x = signal.square(ph) * 0.5 + np.sin(ph) * 0.5
    x = lowpass(x, 3500)
    return x * np.minimum(1, t / 0.02) * np.minimum(1, (1.6 - t) / 0.08)


def rumble(seconds, lo, hi):
    n = int(seconds * SR)
    return band(rng.standard_normal(n), lo, hi, 2)


def vault():
    # a heavy door: hydraulic hiss, the gear grinding round, a deep clunk at each end
    n = int(4.5 * SR)
    t = np.arange(n) / SR
    hiss = band(rng.standard_normal(n), 2000, 9000) * env(n, 0.05, 0.6) * 0.5
    grind = rumble(4.5, 60, 400) * (0.6 + 0.4 * np.sin(2 * np.pi * 7 * t)) * np.clip((t - 0.6) / 0.3, 0, 1) * np.clip((4.2 - t) / 0.3, 0, 1)
    teeth = np.sin(2 * np.pi * 34 * t) * (np.sin(2 * np.pi * 9 * t) > 0.6) * 0.3 * np.clip((t - 0.6) / 0.3, 0, 1) * np.clip((4.2 - t) / 0.3, 0, 1)
    out = hiss + grind + teeth
    for at in (0.55, 4.25):
        k = int(at * SR)
        m = min(n - k, int(0.8 * SR))
        thud = lowpass(rng.standard_normal(m), 180) * env(m, 0.002, 0.18) * 3 + np.sin(2 * np.pi * 48 * np.arange(m) / SR) * env(m, 0.002, 0.25) * 1.5
        out[k:k + m] += thud
    return out


def slide():
    # two leaves rolling on rails: a low rumble with a clank to start and a slam to finish
    n = int(2.6 * SR)
    t = np.arange(n) / SR
    roll = rumble(2.6, 50, 600) * np.clip(t / 0.15, 0, 1) * np.clip((2.3 - t) / 0.2, 0, 1)
    out = roll * 0.8
    for at, k_ in ((0.05, 1.2), (2.3, 2.5)):
        k = int(at * SR)
        m = min(n - k, int(0.3 * SR))
        clank = band(rng.standard_normal(m), 400, 3000) * env(m, 0.001, 0.05) * k_
        clank += np.sin(2 * np.pi * 70 * np.arange(m) / SR) * env(m, 0.001, 0.12) * k_
        out[k:k + m] += clank
    return out


def hatch():
    n = int(1.4 * SR)
    t = np.arange(n) / SR
    creak = band(rng.standard_normal(n), 300, 1500) * (0.5 + 0.5 * np.sin(2 * np.pi * 3 * t)) * np.clip((1.0 - t) / 0.2, 0, 1) * 0.6
    k = int(1.0 * SR)
    m = n - k
    clang = band(rng.standard_normal(m), 200, 2500) * env(m, 0.001, 0.08) * 2 + np.sin(2 * np.pi * 90 * np.arange(m) / SR) * env(m, 0.001, 0.2)
    out = creak
    out[k:] += clang
    return out


if __name__ == "__main__":
    for i in range(1, 4):
        write(f"geiger/click{i}", geiger(i))
    write("reactor/alarm", alarm())
    write("door/vault", vault())
    write("door/slide", slide())
    write("door/hatch", hatch())
    print("nuclear sounds generated")
