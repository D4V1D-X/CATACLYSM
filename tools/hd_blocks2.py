"""HD (32x) block textures, part 2: ores, metal blocks, machines, launch pad and launcher, silo door, strike console."""
import numpy as np
import texlib as tl
from texlib import Tex
from hd_blocks1 import steel_base, concrete_base, trefoil, YEL

R = {}


def reg(name):
    def d(f):
        R[name] = f
        return f
    return d


# ------------------------------------------------------------------ stone and ores
def stone(seed, deep=False):
    if deep:
        t = Tex((76, 76, 82))
        t.grain(seed, 10, 5, 3)
        # deepslate's horizontal layering
        lay = np.sin(t.yy * 1.1 + tl.pnoise(seed + 1, 3, 32, 2) * 2.5)
        t.a += (lay * 7)[..., None]
        t.h += lay * 0.4
        for y in range(4, 32, 8):
            t.groove(0, y + tl.rng(seed + y).uniform(-1, 1), 32, y + tl.rng(seed + y + 1).uniform(-1, 1), 0.7, 0.5, 0.8)
    else:
        t = Tex((126, 126, 126))
        t.grain(seed, 7, 4, 3)
        t.grain(seed + 3, 3, 12, 1)
        cr = tl.pnoise(seed + 2, 5, 32, 2)
        t.mul(np.clip((np.abs(cr) < 0.06) * 1.0, 0, 1), 0.78)  # hairline fissures
    t.h += tl.pnoise(seed + 4, 4, 32, 3) * 1.2
    return t


def ore(seed, deep, col, hi, lo, kind='crystal', glow=0.0):
    t = stone(seed, deep)
    r = tl.rng(seed + 50)
    centres = [(6, 7), (22, 5), (14, 17), (5, 26), (25, 24)]
    for (cx, cy) in centres:
        cx += r.uniform(-1.5, 1.5)
        cy += r.uniform(-1.5, 1.5)
        for k in range(r.integers(3, 6)):
            x, y = cx + r.uniform(-3, 3), cy + r.uniform(-3, 3)
            if kind == 'crystal':
                s = r.uniform(1.3, 2.4)
                a = r.uniform(0, np.pi)
                pts = [(x + np.cos(a + q) * s * (1.0 if j % 2 == 0 else 0.55), y + np.sin(a + q) * s * (1.0 if j % 2 == 0 else 0.55))
                       for j, q in enumerate(np.linspace(0, 2 * np.pi, 7)[:-1])]
                m = t.poly(pts)
            else:  # rounded nodules / flakes
                m = t.disc(x, y, r.uniform(1.0, 2.0))
            t.paint(m, col)
            t.lift(m, 1.3)
            # facet highlight and shadow inside the crystal
            t.paint(m * (t.xx - x + t.yy - y < -0.6), hi, 0.8)
            t.paint(m * (t.xx - x + t.yy - y > 1.0), lo, 0.8)
            if glow:
                t.emit = np.maximum(t.emit, m * glow)
    return t


ORES = {
    'uranium': ((84, 190, 60), (190, 255, 130), (40, 110, 34), 'crystal', 0.55),
    'lead': ((70, 74, 96), (150, 156, 186), (40, 42, 56), 'nodule', 0.0),
    'titanium': ((196, 200, 208), (250, 252, 255), (128, 132, 140), 'crystal', 0.0),
    'beryllium': ((120, 200, 186), (210, 255, 240), (60, 130, 120), 'crystal', 0.0),
    'sulfur': ((226, 206, 60), (255, 246, 150), (160, 130, 30), 'nodule', 0.0),
}
for i, (k, v) in enumerate(ORES.items()):
    R[f'{k}_ore'] = (lambda v=v, i=i: (lambda s=100 + i: ore(s, False, *v)))()
    R[f'deepslate_{k}_ore'] = (lambda v=v, i=i: (lambda s=120 + i: ore(s, True, *v)))()


# ------------------------------------------------------------------ metal blocks
@reg('uranium_block')
def _(s=140):
    t = Tex((70, 150, 52))
    t.metal[:] = 0.5
    t.grain(s, 8, 6, 3, colour_var=3)
    for i in range(2):
        for j in range(2):
            m = t.panel(i * 16 + 1.5, j * 16 + 1.5, i * 16 + 14.5, j * 16 + 14.5, 1.0, 1.8)
    # glowing seams between the billets
    for k in (0.5, 16):
        t.glow(t.line(k, 0, k, 32, 1.0) + t.line(0, k, 32, k, 1.0), (170, 255, 110), 0.9)
    t.speckle(s, 0.04, (150, 230, 100), 1, 0.2)
    trefoil(t, 8, 8, 1.0, 4.5, (40, 80, 30))
    return t


@reg('lead_block')
def _(s=141):
    t = Tex((78, 82, 98))
    t.metal[:] = 0.45
    t.grain(s, 6, 6, 3, colour_var=2)
    for j in range(4):
        off = 8 if j % 2 else 0
        for i in range(-1, 3):
            t.panel(i * 16 + off + 0.7, j * 8 + 0.7, i * 16 + off + 15.3, j * 8 + 7.3, 0.9, 1.6)
    r = tl.rng(s)
    for _ in range(7):
        t.lift(t.disc(r.uniform(0, 32), r.uniform(0, 32), r.uniform(1, 2.2), 2), -0.5)
    t.scratches(s, 6, bright=1.3)
    return t


@reg('titanium_block')
def _(s=142):
    t = Tex((182, 186, 194))
    t.metal[:] = 1
    t.brushed(s, 7, vertical=False)
    t.grain(s, 4)
    for i in range(2):
        for j in range(2):
            t.panel(i * 16 + 0.8, j * 16 + 0.8, i * 16 + 15.2, j * 16 + 15.2, 0.9, 1.4)
            for (x, y) in ((2.8, 2.8), (13.2, 2.8), (2.8, 13.2), (13.2, 13.2)):
                t.rivet(i * 16 + x, j * 16 + y, 0.9, (205, 208, 214))
            t.paint(t.box(i * 16 + 5, j * 16 + 6, i * 16 + 11, j * 16 + 10), (150, 160, 190), 0.25)  # anodised tint
    t.scratches(s, 5)
    return t


# ------------------------------------------------------------------ machines
MACH = (96, 102, 108)


def machine_side(seed, col=MACH, vents=True, label=None):
    t = steel_base(seed, col)
    t.panel(0.5, 0.5, 31.5, 31.5, 1.0, 1.6)
    t.panel(3, 3, 29, 29, 0.4, 1.0)
    if vents:
        for y in range(7, 26, 3):
            t.groove(7, y, 25, y, 1.4, 1.2, 0.35)
    for (x, y) in ((2.2, 2.2), (29.8, 2.2), (2.2, 29.8), (29.8, 29.8)):
        t.bolt(x, y, 1.4)
    t.hazard(t.box(0.5, 29.5, 31.5, 31.5), 3)
    t.grime(seed, 0.15)
    return t


def machine_top(seed, col=MACH):
    t = steel_base(seed, col)
    t.panel(0.5, 0.5, 31.5, 31.5, 1.0, 1.6)
    t.inset(5, 5, 27, 27, 0.6, 1.0)
    for (x, y) in ((2.2, 2.2), (29.8, 2.2), (2.2, 29.8), (29.8, 29.8)):
        t.bolt(x, y, 1.4)
    t.grime(seed, 0.12)
    return t


def generator_front(seed, on):
    t = machine_side(seed, (98, 92, 84), vents=False)
    # firebox door with a mica window
    t.panel(6, 7, 26, 25, 1.2, 1.4)
    win = t.box(10, 11, 22, 19)
    t.paint(win, (24, 20, 18))
    t.lift(t.box(10, 11, 22, 19, 1.0), -1.4)
    if on:
        fl = np.clip(1 - np.abs(t.xx - 16) / 7, 0, 1) * np.clip((t.yy - 11) / 8, 0, 1)
        nz = (tl.pnoise(seed + 9, 6, 32, 2) + 1) * 0.5
        col = np.stack([255 * np.ones_like(fl), 120 + 120 * fl * nz, 30 + 60 * fl * fl], -1)
        t.a = t.a * (1 - win[..., None]) + col * win[..., None]
        t.emit = np.maximum(t.emit, win)
    for x in (11.5, 16, 20.5):  # window bars
        m = t.line(x, 11, x, 19, 1.0)
        t.paint(m, (60, 58, 56))
        t.emit = t.emit * (1 - m)
        t.lift(m, 1.0)
    t.paint(t.box(23, 14, 26, 18), (30, 30, 30))  # latch
    t.lift(t.box(23, 14, 26, 18, 0.8), 1.2)
    lamp = t.disc(27.5, 4.5, 1.4)
    t.glow(lamp, (255, 140, 40) if on else (70, 40, 30))
    return t


@reg('combustion_generator_front')
def _(s=150):
    return generator_front(s, False)


@reg('combustion_generator_front_on')
def _(s=150):
    return generator_front(s, True)


@reg('combustion_generator_side')
def _(s=151):
    return machine_side(s, (98, 92, 84))


@reg('combustion_generator_top')
def _(s=152):
    t = machine_top(s, (98, 92, 84))
    t.paint(t.disc(16, 16, 7), (40, 38, 36))
    t.lift(t.disc(16, 16, 7, 1.5), 1.4)
    t.paint(t.disc(16, 16, 5), (16, 14, 14))
    t.lift(t.disc(16, 16, 5, 1.0), -2.4)
    t.paint(t.ring(16, 16, 4.6, 7), (60, 50, 44), 0.6)  # soot
    return t


@reg('solar_panel_top')
def _(s=153):
    t = Tex((40, 44, 50))
    t.metal[:] = 0.4
    t.grain(s, 3)
    for j in range(4):
        for i in range(4):
            x0, y0 = 1 + i * 7.5, 1 + j * 7.5
            m = t.box(x0 + 0.4, y0 + 0.4, x0 + 7.1, y0 + 7.1)
            base = np.array([28, 52, 112])
            t.paint(m, base)
            t.a += (m * (8 * tl.pnoise(s + i + j * 4, 8, 32, 1)))[..., None]
            # busbars and the sky's reflection
            for k in (2.3, 4.7):
                t.paint(m * t.line(x0 + k + 0.4, y0, x0 + k + 0.4, y0 + 7.5, 0.5), (150, 160, 180), 0.6)
            t.paint(m * (t.xx + t.yy - (x0 + y0) < 4), (70, 100, 170), 0.35)
            t.metal = np.maximum(t.metal, m)
    t.lift(t.box(0, 0, 32, 32, 1.0) - t.box(1, 1, 31, 31), 1.0)
    t.paint(t.box(0, 0, 32, 32) - t.box(1, 1, 31, 31), (170, 176, 184))
    return t


@reg('solar_panel_side')
def _(s=154):
    # only the bottom 12px show (the panel is a 6px-high slab): glass edge over cells, then the aluminium rail
    t = steel_base(s, (176, 182, 190))
    t.paint(t.box(0, 20, 32, 23), (40, 60, 120))
    t.paint(t.box(0, 20, 32, 21), (150, 170, 210), 0.6)
    t.panel(0, 23, 32, 32, 0.8, 1.0)
    for x in (4, 16, 28):
        t.bolt(x, 27.5, 1.2)
    t.panel(0, 0, 32, 20, 0.6, 1.2)
    return t


@reg('battery_box_side')
def _(s=155):
    t = machine_side(s, (72, 84, 96), vents=False)
    # charge meter
    t.paint(t.box(8, 6, 24, 26), (20, 22, 24))
    t.lift(t.box(8, 6, 24, 26, 1), -1.0)
    for i, y in enumerate(range(22, 6, -3)):
        c = (60, 230, 90) if i < 4 else (40, 60, 44)
        t.glow(t.box(10, y, 22, y + 2), c)
    return t


@reg('battery_box_top')
def _(s=156):
    t = machine_top(s, (72, 84, 96))
    for cx, col, sign in ((10, (190, 40, 36), '+'), (22, (40, 40, 44), '-')):
        t.paint(t.disc(cx, 16, 4.5), col)
        t.lift(t.disc(cx, 16, 4.5, 1.2), 1.5)
        t.paint(t.disc(cx, 16, 2), (190, 160, 90))
        t.lift(t.disc(cx, 16, 2, 1), 1.0)
        t.metal = np.maximum(t.metal, t.disc(cx, 16, 2))
    t.paint(t.box(9, 8, 11, 10) + t.box(8, 8.5, 12, 9.5), (230, 230, 230))
    t.paint(t.box(20, 8.5, 24, 9.5), (230, 230, 230))
    return t


def centrifuge_front(seed, on):
    t = machine_side(seed, (150, 156, 162), vents=False)
    t.paint(t.disc(16, 15, 10), (80, 84, 90))
    t.lift(t.disc(16, 15, 10, 2), 1.5)
    for a in np.linspace(0, 2 * np.pi, 9)[:-1]:  # porthole bolts
        t.bolt(16 + np.cos(a) * 8.6, 15 + np.sin(a) * 8.6, 0.9)
    win = t.disc(16, 15, 6.8)
    t.paint(win, (20, 26, 30))
    t.lift(t.disc(16, 15, 6.8, 1), -1.6)
    if on:  # spinning rotor: a motion-blurred disc with a glow
        d = np.hypot(t.xx - 16, t.yy - 15)
        col = np.stack([80 + 60 * (d < 3), 200 + 30 * (d < 3), 120 + 60 * (d < 3)], -1) * np.clip(1.2 - d / 7, 0.3, 1)[..., None]
        t.a = t.a * (1 - win[..., None]) + col * win[..., None]
        t.emit = np.maximum(t.emit, win)
        for r in (2.6, 4.6):
            t.paint(t.ring(16, 15, r, r + 0.6) * win, (220, 255, 230), 0.5)
    else:
        for a in np.linspace(0, np.pi, 4)[:-1]:  # rotor arms behind the glass
            m = t.line(16 - np.cos(a) * 5.5, 15 - np.sin(a) * 5.5, 16 + np.cos(a) * 5.5, 15 + np.sin(a) * 5.5, 1.6) * win
            t.paint(m, (110, 116, 122), 0.8)
        t.paint(t.line(12, 12, 15, 10, 1.2) * win, (190, 210, 220), 0.5)  # glass glint
    # status lamps
    for i, x in enumerate((7, 11)):
        t.glow(t.disc(x, 27.5, 1.2), ((60, 230, 90) if on else (40, 60, 44)) if i == 0 else ((240, 180, 40) if on else (60, 50, 30)))
    return t


@reg('centrifuge_front')
def _(s=157):
    return centrifuge_front(s, False)


@reg('centrifuge_front_on')
def _(s=157):
    return centrifuge_front(s, True)


@reg('centrifuge_side')
def _(s=158):
    t = machine_side(s, (150, 156, 162))
    trefoil(t, 25, 7, 0.8, 3.4, (40, 40, 40))
    return t


@reg('centrifuge_top')
def _(s=159):
    t = machine_top(s, (150, 156, 162))
    t.paint(t.disc(16, 16, 11), (120, 126, 132))
    t.lift(t.disc(16, 16, 11, 2.2), 1.6)
    for a in np.linspace(0, 2 * np.pi, 11)[:-1]:
        t.bolt(16 + np.cos(a) * 9.2, 16 + np.sin(a) * 9.2, 0.9)
    t.paint(t.disc(16, 16, 3), (60, 64, 70))
    t.lift(t.disc(16, 16, 3, 1), 1.2)
    t.hazard(t.ring(16, 16, 5, 6.2), 2)
    return t


LEAD = (70, 74, 88)


def reactor_front(seed, on):
    t = machine_side(seed, LEAD, vents=False)
    t.panel(5, 4, 27, 28, 1.4, 1.6)
    # thick quartz viewport onto the core
    win = t.box(10, 8, 22, 20)
    t.paint(win, (14, 18, 24))
    t.lift(t.box(10, 8, 22, 20, 1.2), -2.0)
    if on:
        cy = np.clip(1 - np.abs(t.xx - 16) / 6, 0, 1)
        col = np.stack([40 + 90 * cy, 120 + 120 * cy, 255 * np.ones_like(cy)], -1)
        t.a = t.a * (1 - win[..., None]) + col * win[..., None]
        t.emit = np.maximum(t.emit, win)
    for x in (12.5, 16, 19.5):  # fuel channels
        m = t.line(x, 8, x, 20, 1.4) * win
        t.paint(m, (60, 70, 90) if not on else (200, 240, 255), 0.8)
    t.lift(t.box(9, 7, 23, 21, 1) - t.box(10, 8, 22, 20), 0.6)
    trefoil(t, 16, 24.5, 0.6, 2.6, YEL)
    for i, x in enumerate((8, 24)):
        t.glow(t.disc(x, 24.5, 1.3), ((60, 230, 90) if on else (40, 60, 44)) if i == 0 else ((230, 50, 40) if on else (60, 30, 30)))
    return t


@reg('nuclear_reactor_front')
def _(s=160):
    return reactor_front(s, False)


@reg('nuclear_reactor_front_on')
def _(s=160):
    return reactor_front(s, True)


@reg('nuclear_reactor_side')
def _(s=161):
    t = machine_side(s, LEAD, vents=False)
    t.paint(t.box(6, 6, 26, 26), YEL)
    t.lift(t.box(6, 6, 26, 26, 1), 0.4)
    trefoil(t, 16, 16, 1.6, 8.5, (24, 22, 20))
    t.scratches(s, 6)
    return t


@reg('nuclear_reactor_top')
def _(s=162):
    t = machine_top(s, LEAD)
    for j in range(3):  # control rod drive housings
        for i in range(3):
            cx, cy = 8 + i * 8, 8 + j * 8
            t.paint(t.disc(cx, cy, 3.2), (120, 126, 136))
            t.lift(t.disc(cx, cy, 3.2, 1.4), 1.8)
            t.paint(t.disc(cx, cy, 1.2), (40, 44, 50))
            t.metal = np.maximum(t.metal, t.disc(cx, cy, 3.2))
    return t


# ------------------------------------------------------------------ launch pad (one 160px picture cut into 5x5)
def launch_pad_big(seed=170):
    n = 160
    t = Tex((156, 156, 150), n)
    t.a += (tl.pnoise(seed, 14, n, 3) * 10)[..., None]
    t.h += tl.pnoise(seed + 1, 16, n, 2) * 0.8
    for k in range(0, n + 1, 32):  # slab joints
        t.groove(k, 0, k, n, 1.2, 0.8, 0.7)
        t.groove(0, k, n, k, 1.2, 0.8, 0.7)
    rim = t.box(0, 0, n, n) - t.box(9, 9, n - 9, n - 9)
    t.hazard(rim, 9, 0, worn=0.15, seed=seed)
    t.lift(rim, 0.5)
    c = n / 2
    d = np.hypot(t.xx - c, t.yy - c)
    t.mul(np.clip(1 - (d - 30) / 40, 0, 1) * 0.55, 0.45)  # scorch
    t.paint(((d > 55) & (d < 59)).astype(float), (226, 180, 30), 0.9)
    # flame deflector grate
    t.paint((d < 38).astype(float), (70, 72, 76))
    t.lift(np.clip((38 - d) / 3, 0, 1), 1.5)
    ang = np.arctan2(t.yy - c, t.xx - c)
    slots = ((np.sin(ang * 16) > 0.2) & (d > 9) & (d < 34)) | ((np.abs((d % 8) - 4) < 1.2) & (d < 34))
    t.paint(slots.astype(float), (16, 16, 18))
    t.lift(slots.astype(float), -2.0)
    t.paint((d < 8).astype(float), (90, 92, 96))
    t.lift(np.clip((8 - d) / 2, 0, 1), 1)
    for a in np.linspace(0, 2 * np.pi, 17)[:-1]:
        t.bolt(c + np.cos(a) * 36, c + np.sin(a) * 36, 1.6)
    t.metal = (d < 38).astype(float)
    for (x, y) in ((22, 22), (n - 22, 22), (22, n - 22), (n - 22, n - 22)):  # hold-down plates
        t.panel(x - 7, y - 7, x + 7, y + 7, 1.2, 1.5)
        t.paint(t.box(x - 7, y - 7, x + 7, y + 7), (80, 84, 90), 0.85)
        t.bolt(x, y, 2.6)
    t.grime(seed, 0.12)
    return t.image(wrap=False)


@reg('launch_pad_side')
def _(s=171):
    t = concrete_base(s, (150, 150, 144))
    t.hazard(t.box(0, 0, 32, 6), 4, worn=0.2, seed=s)
    t.panel(0, 6, 32, 32, 0.4, 1.0)
    t.grime(s, 0.2, 0.6)
    return t


@reg('launcher_side')
def _(s=172):
    t = steel_base(s, (92, 98, 92))
    t.panel(0.5, 0.5, 31.5, 31.5, 1.0, 1.5)
    t.hazard(t.box(0, 0, 32, 4) + t.box(0, 28, 32, 32), 4)
    t.panel(4, 7, 28, 25, 0.5, 1.0)
    for (x, y) in ((6, 9), (26, 9), (6, 23), (26, 23)):
        t.bolt(x, y, 1.3)
    t.grime(s, 0.2)
    return t


@reg('launcher_top')
def _(s=173):
    t = steel_base(s, (92, 98, 92))
    t.panel(0.5, 0.5, 31.5, 31.5, 1.0, 1.5)
    t.paint(t.disc(16, 16, 10), (40, 42, 44))
    t.lift(t.disc(16, 16, 10, 2), -1.2)
    t.hazard(t.ring(16, 16, 10, 12.5), 3)
    for a in np.linspace(0, 2 * np.pi, 9)[:-1]:
        t.bolt(16 + np.cos(a) * 13.8, 16 + np.sin(a) * 13.8, 1.0)
    t.mul(t.disc(16, 16, 8, 6), 0.6)
    return t


@reg('launcher_bottom')
def _(s=174):
    t = steel_base(s, (60, 62, 64))
    t.panel(0.5, 0.5, 31.5, 31.5, 0.8, 1.5)
    for k in (8, 16, 24):
        t.groove(k, 1, k, 31, 1.4, 1.0, 0.5)
        t.groove(1, k, 31, k, 1.4, 1.0, 0.5)
    return t


@reg('launcher_grate')
def _(s=175):
    from hd_blocks1 import grate
    t = grate(s, (96, 100, 104), 4, 1.4)
    t.mul(np.clip(1 - np.hypot(t.xx - 16, t.yy - 16) / 22, 0, 1), 0.6)  # scorched
    return t


@reg('launcher_post')
def _(s=176):
    t = steel_base(s, (92, 98, 92))
    t.hazard(t.box(0, 0, 32, 32), 6, worn=0.2, seed=s)
    t.panel(0.5, 0.5, 31.5, 31.5, 0.8, 1.5)
    t.grime(s, 0.15)
    return t


# ------------------------------------------------------------------ silo blast door and hatch
@reg('silo_blast_door_leaf')
def _(s=180):
    t = steel_base(s, (104, 110, 100))
    t.metal[:] = 0.5
    for y in (0, 16):
        t.panel(0.5, y + 0.5, 31.5, y + 15.5, 1.2, 1.8)
    for y in (4, 12, 20, 28):
        for x in (3, 29):
            t.bolt(x, y, 1.4)
    t.hazard(t.box(6, 13, 26, 19), 4, worn=0.2, seed=s)
    t.scratches(s, 8)
    t.grime(s, 0.2)
    return t


@reg('silo_blast_door_edge')
def _(s=181):
    t = steel_base(s, (88, 92, 86))
    t.hazard(t.box(0, 0, 32, 32), 5)
    t.panel(0, 0, 32, 32, 0.6, 1.5)
    t.grime(s, 0.15)
    return t


@reg('silo_blast_door_under')
def _(s=182):
    t = steel_base(s, (70, 72, 70))
    for k in (8, 24):  # stiffening ribs
        t.panel(k - 2, 0, k + 2, 32, 1.4, 1.2)
    t.panel(0, 14, 32, 18, 1.4, 1.2)
    t.rust(s, 0.2)
    t.grime(s, 0.3)
    return t


@reg('silo_hatch')
def _(s=183):
    t = steel_base(s, (104, 110, 100))
    t.panel(0.5, 0.5, 31.5, 31.5, 1.0, 1.6)
    t.hazard(t.box(0.5, 0.5, 31.5, 4) + t.box(0.5, 28, 31.5, 31.5), 4)
    t.panel(5, 7, 27, 25, 0.8, 1.2)
    t.paint(t.disc(16, 16, 5), (60, 60, 64))
    t.lift(t.ring(16, 16, 3.6, 5.2), 1.6)  # hand wheel
    for a in np.linspace(0, np.pi, 4)[:-1]:
        t.lift(t.line(16 - np.cos(a) * 4, 16 - np.sin(a) * 4, 16 + np.cos(a) * 4, 16 + np.sin(a) * 4, 1.0), 1.2)
    t.grime(s, 0.2)
    return t


# ------------------------------------------------------------------ strike console
CON = (88, 92, 98)


@reg('strike_control_side')
def _(s=190):
    t = steel_base(s, CON)
    t.panel(0.5, 0.5, 31.5, 31.5, 0.8, 1.4)
    t.inset(5, 5, 27, 20, 0.5, 1.0)
    for y in range(8, 19, 3):
        t.groove(8, y, 24, y, 1.2, 1.0, 0.4)
    t.hazard(t.box(0.5, 25, 31.5, 31.5), 4, worn=0.15, seed=s)
    t.grime(s, 0.15)
    return t


@reg('strike_control_front')
def _(s=191):
    t = R['strike_control_side'](s)
    t.paint(t.box(9, 8, 23, 11), (220, 220, 210), 0.5)  # stencil plate
    return t


@reg('strike_control_back')
def _(s=192):
    t = steel_base(s, (64, 68, 72))
    t.panel(0.5, 0.5, 31.5, 31.5, 0.8, 1.4)
    for y in range(5, 28, 3):
        t.groove(5, y, 27, y, 1.2, 1.0, 0.45)
    for (x, y) in ((2.5, 2.5), (29.5, 2.5), (2.5, 29.5), (29.5, 29.5)):
        t.rivet(x, y, 1.0)
    t.grime(s, 0.15)
    return t


def bezel(t, x0, y0, x1, y1):
    t.paint(t.box(x0, y0, x1, y1), (36, 38, 42))
    t.lift(t.box(x0, y0, x1, y1, 1.2), 0.8)
    t.lift(t.box(x0 + 2, y0 + 2, x1 - 2, y1 - 2, 1), -1.4)


@reg('strike_control_screen')
def _(s=193):
    t = Tex((30, 32, 36))
    bezel(t, 0, 0, 32, 32)
    scr = t.box(2.5, 2.5, 29.5, 29.5)
    col = np.array([18, 70, 34]) + (tl.pnoise(s, 6, 32, 2) * 10)[..., None]
    t.a = t.a * (1 - scr[..., None]) + col * scr[..., None]
    for k in range(4, 29, 4):  # map grid
        t.a += (scr * (t.line(k + 0.5, 2.5, k + 0.5, 29.5, 0.5) + t.line(2.5, k + 0.5, 29.5, k + 0.5, 0.5)))[..., None] * np.array([10, 40, 18])
    coast = np.abs(tl.pnoise(s + 3, 3, 32, 3)) < 0.08
    t.paint(coast * scr, (90, 220, 120), 0.8)
    t.paint(scr * (t.line(16, 8, 16, 24, 1.2) + t.line(8, 16, 24, 16, 1.2)), (240, 60, 50))
    t.paint(scr * t.ring(16, 16, 4, 5), (240, 60, 50))
    for (x, y) in ((8, 9), (23, 22), (25, 7)):
        t.paint(t.disc(x, y, 1.1) * scr, (250, 220, 90))
    t.a += (scr * ((t.yy.astype(int) % 2) * -6))[..., None]  # scanlines
    t.emit = scr
    return t


@reg('strike_control_radar')
def _(s=194):
    t = Tex((30, 32, 36))
    bezel(t, 0, 0, 32, 32)
    d = np.hypot(t.xx - 16, t.yy - 16)
    scr = (d < 12.5).astype(float)
    ang = (np.arctan2(t.yy - 16, t.xx - 16) + np.pi) / (2 * np.pi)
    sweep = (1 - ang) ** 3
    col = np.stack([10 + 40 * sweep, 50 + 190 * sweep, 24 + 80 * sweep], -1)
    t.a = t.a * (1 - scr[..., None]) + col * scr[..., None]
    for r in (4, 8, 12):
        t.paint(t.ring(16, 16, r - 0.5, r), (60, 160, 90), 0.7)
    t.paint(scr * (t.line(16, 3, 16, 29, 0.5) + t.line(3, 16, 29, 16, 0.5)), (60, 160, 90), 0.6)
    for (x, y) in ((11, 9), (21, 19), (9, 21)):
        t.paint(t.disc(x, y, 1.0), (200, 255, 200))
    t.emit = scr
    t.lift(t.ring(16, 16, 12.5, 14), 1.0)
    return t


@reg('strike_control_gauges')
def _(s=195):
    t = Tex((52, 56, 60))
    t.metal[:] = 0.4
    t.grain(s, 4)
    t.panel(0.5, 0.5, 31.5, 31.5, 0.8, 1.4)
    for cx in (9, 23):
        t.paint(t.disc(cx, 13, 6.5), (24, 24, 26))
        t.lift(t.ring(cx, 13, 5.2, 6.6), 1.2)
        t.glow(t.disc(cx, 13, 5.2), (236, 232, 214))
        for a in np.linspace(np.pi * 0.8, np.pi * 2.2, 9):
            t.paint(t.line(cx + np.cos(a) * 3.8, 13 + np.sin(a) * 3.8, cx + np.cos(a) * 4.8, 13 + np.sin(a) * 4.8, 0.6), (40, 40, 40))
        t.paint(t.disc(cx, 13, 5.2) * (np.arctan2(t.yy - 13, t.xx - cx) > 0.3) * (np.hypot(t.xx - cx, t.yy - 13) > 3), (220, 60, 50), 0.6)
        t.paint(t.line(cx, 13, cx + 3, 9.5, 0.9), (200, 30, 30))
    for i, x in enumerate((6, 12, 20, 26)):
        t.glow(t.disc(x, 26, 1.4), [(60, 230, 90), (240, 180, 40), (60, 230, 90), (230, 50, 40)][i])
    return t


def console_top(seed):
    t = steel_base(seed, (104, 108, 114))
    t.panel(0.5, 0.5, 31.5, 31.5, 0.8, 1.4)
    return t


@reg('strike_control_top_left')
def _(s=196):
    t = console_top(s)
    r = tl.rng(s)
    for j in range(3):  # toggle switches with lamps
        for i in range(4):
            x, y = 5 + i * 7.3, 6 + j * 9
            t.paint(t.box(x - 2.2, y - 2, x + 2.2, y + 4), (40, 42, 46))
            t.lift(t.box(x - 2.2, y - 2, x + 2.2, y + 4, 0.8), 0.5)
            up = r.random() < 0.5
            m = t.box(x - 0.6, y - 1.6 if up else y + 1, x + 0.6, y + 1.2 if up else y + 3.6, 0.5)
            t.paint(np.clip(m * 3, 0, 1), (210, 212, 216))
            t.lift(m, 1.6)
            t.glow(t.disc(x + 2.8, y - 1, 0.9), [(60, 230, 90), (240, 180, 40), (230, 50, 40)][r.integers(0, 3)])
    return t


@reg('strike_control_top_center')
def _(s=197):
    t = console_top(s)
    # the big red button under a hazard-striped guard
    t.hazard(t.box(9, 3, 23, 15), 2.5)
    t.lift(t.box(9, 3, 23, 15, 1), 0.6)
    t.paint(t.disc(16, 9, 4.4), (180, 20, 20))
    t.lift(t.disc(16, 9, 4.4, 2.4), 2.2)
    t.paint(t.disc(15, 8, 1.6), (255, 120, 110), 0.6)
    # keyboard
    for j in range(3):
        for i in range(8):
            x, y = 3.3 + i * 3.3, 18 + j * 3.8
            m = t.box(x, y, x + 2.6, y + 3)
            t.paint(m, (214, 214, 210))
            t.lift(t.box(x, y, x + 2.6, y + 3, 0.7), 0.9)
    t.paint(t.box(3.3, 18, 29.6, 29.6) * 0, (0, 0, 0))
    return t


@reg('strike_control_top_right')
def _(s=198):
    t = console_top(s)
    for (cx, cy) in ((9, 9), (23, 9), (9, 23)):  # rotary knobs with skirts
        t.paint(t.disc(cx, cy, 5), (40, 42, 46))
        t.lift(t.disc(cx, cy, 5, 1.5), 1.0)
        t.paint(t.disc(cx, cy, 3.2), (24, 24, 26))
        t.lift(t.disc(cx, cy, 3.2, 1.5), 1.6)
        t.paint(t.line(cx, cy, cx + 2.4, cy - 2.4, 0.9), (230, 230, 230))
        for a in np.linspace(0, 2 * np.pi, 9)[:-1]:
            t.paint(t.disc(cx + np.cos(a) * 4.3, cy + np.sin(a) * 4.3, 0.4), (220, 220, 220))
    t.paint(t.box(18, 18, 28, 28), (20, 26, 22))  # key switch
    t.lift(t.box(18, 18, 28, 28, 1), -0.8)
    t.paint(t.disc(23, 23, 2.2), (190, 170, 90))
    t.lift(t.disc(23, 23, 2.2, 1), 1.0)
    t.paint(t.box(22.6, 21.5, 23.4, 24.5), (40, 40, 40))
    return t
