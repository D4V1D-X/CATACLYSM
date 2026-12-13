"""HD (32x) block textures, part 1: concrete, steel, hazard and signs, lights, glass, bunker odds and ends."""
import numpy as np
import texlib as tl
from texlib import Tex

R = {}


def reg(name):
    def d(f):
        R[name] = f
        return f
    return d


# ------------------------------------------------------------------ concrete
CONC = (150, 148, 142)


def concrete_base(seed, col=CONC, aggregate=True):
    t = Tex(col)
    t.grain(seed, 9, 6, 3, colour_var=2)
    t.grain(seed + 1, 5, 14, 1)
    if aggregate:
        t.speckle(seed + 2, 0.035, (np.array(col) * 0.84).tolist(), 1, -0.2)
        t.speckle(seed + 3, 0.025, (np.array(col) * 1.08).tolist(), 1, 0.15)
    # form-work pits
    r = tl.rng(seed + 4)
    for _ in range(5):
        x, y = r.uniform(0, 32), r.uniform(0, 32)
        m = t.disc(x, y, r.uniform(0.6, 1.2))
        t.lift(m, -0.8)
        t.mul(m, 0.8)
    return t


@reg('bunker_concrete')
def _(s=1):
    t = concrete_base(s)
    t.grime(s, 0.12, 0.3)
    return t


def bricks(seed, col=CONC, rows=4, cracked=False, mossy=False):
    t = concrete_base(seed, col)
    bh = 32 // rows
    r = tl.rng(seed + 10)
    for row in range(rows):
        y0 = row * bh
        off = 8 if row % 2 else 0
        for bx in range(-16, 32, 16):
            x0 = bx + off
            m = t.panel(x0 + 0.5, y0 + 0.5, x0 + 16 - 0.5, y0 + bh - 0.5, height=0.9, bevel=1.4, seam=False)
            t.mul(m, 0.94 + 0.12 * r.random())
        # mortar
        t.groove(0, y0, 32, y0, 1.2, 0.7, 0.62)
        for bx in range(-16, 48, 16):
            x = bx + off
            t.groove(x, y0, x, y0 + bh, 1.2, 0.7, 0.62)
    if cracked:
        x, y = 6.0, 2.0
        for _ in range(9):
            nx, ny = x + r.uniform(-3, 4), y + r.uniform(2, 4)
            t.groove(x, y, nx, ny, 0.9, 1.0, 0.45)
            x, y = nx, ny
        t.groove(20, 12, 27, 20, 0.8, 1.0, 0.5)
        t.groove(27, 20, 25, 28, 0.8, 1.0, 0.5)
    if mossy:
        nz = tl.pnoise(seed + 30, 5, 32, 3)
        m = np.clip((nz + (t.yy / 32) * 0.6 - 0.55) * 3, 0, 1)
        t.paint(m, (78, 104, 52), 0.85)
        t.speckle(seed + 31, 0.05, (96, 128, 60), 1, 0.3, mask=m)
        t.lift(m, 0.3)
    t.grime(seed, 0.12, 0.4)
    return t


@reg('bunker_concrete_bricks')
def _(s=2):
    return bricks(s)


@reg('cracked_bunker_concrete_bricks')
def _(s=3):
    return bricks(s, cracked=True)


@reg('mossy_bunker_concrete_bricks')
def _(s=4):
    return bricks(s, mossy=True)


@reg('bunker_concrete_tiles')
def _(s=5):
    t = concrete_base(s, (158, 156, 150))
    for i in range(2):
        for j in range(2):
            t.panel(i * 16 + 0.6, j * 16 + 0.6, i * 16 + 15.4, j * 16 + 15.4, 0.7, 1.2, seam=False)
    for k in (0, 16):
        t.groove(k, 0, k, 32, 1.4, 0.9, 0.55)
        t.groove(0, k, 32, k, 1.4, 0.9, 0.55)
    t.scratches(s, 5)
    t.grime(s, 0.1)
    return t


@reg('chiseled_bunker_concrete')
def _(s=6):
    t = concrete_base(s)
    t.panel(2, 2, 30, 30, 1.0, 1.5)
    t.inset(7, 7, 25, 25, 1.4, 1.5)
    t.panel(11, 11, 21, 21, 1.2, 1.2)
    for (x, y) in ((4.5, 4.5), (27.5, 4.5), (4.5, 27.5), (27.5, 27.5)):
        t.rivet(x, y, 1.2, (120, 120, 116))
    t.grime(s, 0.12)
    return t


@reg('bunker_concrete_pillar_side')
def _(s=7):
    t = concrete_base(s)
    t.panel(3, 0, 29, 32, 1.0, 1.6)
    for x in (3, 29):
        t.groove(x, 0, x, 32, 1.2, 0.8, 0.55)
    for y in (8, 24):
        t.groove(3, y, 29, y, 0.8, 0.5, 0.75)
    t.grime(s, 0.12, 0.6)
    return t


@reg('bunker_concrete_pillar_end')
def _(s=8):
    t = concrete_base(s)
    t.panel(2, 2, 30, 30, 1.0, 1.6)
    t.inset(8, 8, 24, 24, 0.8, 2.0)
    t.rivet(16, 16, 2.2, (130, 128, 124))
    t.grime(s, 0.1)
    return t


@reg('reinforced_concrete')
def _(s=9):
    t = concrete_base(s, (138, 138, 134))
    # rebar showing through spalled patches
    for y in (8, 24):
        m = t.line(0, y, 32, y, 1.6) * (tl.pnoise(s + 3, 4, 32, 2) > 0.25)
        t.paint(m, (96, 70, 52), 0.9)
        t.lift(m, 0.5)
    for x in (8, 24):
        m = t.line(x, 0, x, 32, 1.6) * (tl.pnoise(s + 4, 4, 32, 2) > 0.35)
        t.paint(m, (92, 66, 48), 0.9)
        t.lift(m, 0.5)
    t.panel(0.5, 0.5, 31.5, 31.5, 0.3, 2.0)
    t.grime(s, 0.18, 0.5)
    return t


@reg('military_green_concrete')
def _(s=10):
    t = concrete_base(s, (88, 98, 70))
    t.paint(tl.pnoise(s + 5, 3, 32, 2) > 0.45, (72, 80, 58), 0.6)
    t.grime(s, 0.15)
    return t


@reg('warning_line_concrete')
def _(s=11):
    t = concrete_base(s)
    m = t.box(0, 11, 32, 21)
    t.hazard(m, 4, 0, worn=0.25, seed=s)
    t.lift(m, 0.15)
    t.grime(s, 0.15)
    return t


@reg('green_concrete')
def _(s=12):
    return R['military_green_concrete'](s)


# ------------------------------------------------------------------ steel
STEEL = (124, 130, 136)


def steel_base(seed, col=STEEL, brushed=True):
    t = Tex(col)
    t.metal[:] = 1
    if brushed:
        t.brushed(seed, 5)
    t.grain(seed, 6, 10, 2, colour_var=1.5)
    return t


@reg('steel_plate')
def _(s=20):
    t = steel_base(s)
    t.panel(0.5, 0.5, 31.5, 31.5, 0.8, 1.5)
    t.scratches(s, 7)
    t.grime(s, 0.12)
    return t


@reg('steel_block')
def _(s=21):
    t = steel_base(s, (138, 144, 150))
    for i in range(2):
        for j in range(2):
            t.panel(i * 16 + 1, j * 16 + 1, i * 16 + 15, j * 16 + 15, 1.0, 1.6)
            for (x, y) in ((3, 3), (13, 3), (3, 13), (13, 13)):
                t.rivet(i * 16 + x, j * 16 + y, 1.0, (160, 166, 172))
    t.scratches(s, 6)
    t.grime(s, 0.08)
    return t


@reg('riveted_steel')
def _(s=22):
    t = steel_base(s, (116, 122, 128))
    t.panel(0.5, 0.5, 31.5, 15.5, 0.8, 1.2)
    t.panel(0.5, 16.5, 31.5, 31.5, 0.8, 1.2)
    for y in (3, 13, 19, 29):
        for x in range(3, 32, 6):
            t.rivet(x, y, 1.1, (148, 152, 158))
    t.scratches(s, 5)
    t.grime(s, 0.15)
    return t


@reg('rusty_steel_plate')
def _(s=23):
    t = steel_base(s, (112, 116, 120))
    t.panel(0.5, 0.5, 31.5, 31.5, 0.7, 1.5)
    for (x, y) in ((3, 3), (29, 3), (3, 29), (29, 29)):
        t.rivet(x, y, 1.3, (120, 110, 100))
    t.rust(s, 0.38, 4)
    # rust streaks running down
    r = tl.rng(s)
    for _ in range(4):
        x = r.uniform(2, 30)
        y = r.uniform(0, 14)
        m = t.line(x, y, x + r.uniform(-0.5, 0.5), y + r.uniform(8, 16), 1.4) * 0.5
        t.paint(m, (120, 64, 34), 0.6)
    t.grime(s, 0.2, 0.6)
    return t


@reg('tread_plate')
def _(s=24):
    t = steel_base(s, (132, 136, 140), brushed=False)
    p = 32 / 6
    for j in range(6):
        for i in range(6):
            cx, cy = i * p + p / 2, j * p + p / 2
            if (i + j) % 2:
                m = t.line(cx - 1.1, cy + 1.1, cx + 1.1, cy - 1.1, 1.3)
            else:
                m = t.line(cx - 1.1, cy - 1.1, cx + 1.1, cy + 1.1, 1.3)
            t.lift(m, 0.9)
            t.mul(m, 1.08)
    t.scratches(s, 8, bright=1.2)
    t.grime(s, 0.15)
    return t


@reg('lead_plating')
def _(s=25):
    t = Tex((86, 90, 104))
    t.metal[:] = 0.5
    t.grain(s, 6, 6, 3, colour_var=2)
    for y in range(0, 32, 8):
        t.panel(0.5, y + 0.5, 31.5, y + 7.5, 0.6, 1.2)
        for x in (3, 29):
            t.rivet(x, y + 4, 1.1, (110, 114, 126))
    # soft lead dents
    r = tl.rng(s)
    for _ in range(6):
        m = t.disc(r.uniform(0, 32), r.uniform(0, 32), r.uniform(1, 2.5), 2)
        t.lift(m, -0.5)
    t.grime(s, 0.1)
    return t


@reg('steel_beam_side')
def _(s=26):
    t = steel_base(s, (104, 92, 74))  # red-oxide primer
    t.metal[:] = 0.4
    t.panel(0, 0.5, 32, 5, 1.0, 1.0)
    t.panel(0, 27, 32, 31.5, 1.0, 1.0)
    t.inset(0, 5, 32, 27, 0.6, 1.0)
    t.panel(0, 13.5, 32, 18.5, 0.4, 1.0, seam=False)
    for x in range(4, 32, 8):
        t.rivet(x, 2.8, 1.0, (122, 108, 88))
        t.rivet(x, 29.2, 1.0, (122, 108, 88))
    t.rust(s, 0.2)
    t.grime(s, 0.15)
    return t


@reg('steel_beam_end')
def _(s=27):
    t = Tex((70, 66, 60))
    t.grain(s, 5)
    m = t.box(4, 3, 28, 8) + t.box(4, 24, 28, 29) + t.box(13.5, 8, 18.5, 24)
    t.paint(np.clip(m, 0, 1), (120, 106, 86))
    t.lift(np.clip(m, 0, 1), 1.2)
    t.metal = np.clip(m, 0, 1) * 0.5
    t.scratches(s, 4, mask=np.clip(m, 0, 1))
    return t


def grate(seed, col=(110, 114, 118), pitch=4, bar=1.6, dark=(30, 32, 34)):
    t = Tex(dark)
    t.h[:] = -1.5
    for k in range(0, 32, pitch):
        for m in (t.line(k + pitch / 2, -1, k + pitch / 2, 33, bar), t.line(-1, k + pitch / 2, 33, k + pitch / 2, bar)):
            t.paint(m, col)
            t.lift(m, 1.7)
            t.metal = np.maximum(t.metal, m)
    t.grain(seed, 5)
    return t


@reg('steel_grate')
def _(s=28):
    t = grate(s)
    t.grime(s, 0.12)
    return t


@reg('steel_catwalk')
def _(s=29):
    t = Tex((26, 28, 30), alpha=1.0)
    t.h[:] = -1.5
    # diamond expanded metal
    for k in range(-32, 64, 6):
        for m in (t.line(k, 0, k + 32, 32, 1.4), t.line(k + 32, 0, k, 32, 1.4)):
            t.paint(m, (120, 124, 128))
            t.lift(m, 1.5)
            t.metal = np.maximum(t.metal, m)
    for edge in (t.box(0, 0, 32, 2.5), t.box(0, 29.5, 32, 32)):
        t.paint(edge, (128, 132, 136))
        t.lift(edge, 2.0)
    t.grain(s, 5)
    holes = (t.a.mean(-1) < 40) & (t.yy > 2.5) & (t.yy < 29.5)
    t.alpha = np.where(holes, 0.0, 1.0)
    return t


@reg('steel_bars_pane')
def _(s=30):
    t = Tex((96, 100, 106), alpha=0.0)
    for x in (3, 11, 19, 27):
        m = t.box(x, 0, x + 2.6, 32)
        t.alpha = np.maximum(t.alpha, m)
        t.lift(t.box(x, 0, x + 2.6, 32, 1.2), 1.0)
    for y in (2, 29):
        m = t.box(0, y, 32, y + 2)
        t.alpha = np.maximum(t.alpha, m)
        t.lift(m, 1.3)
    t.metal[:] = 1
    t.grain(s, 6)
    t.rust(s, 0.12)
    return t


@reg('steel_bars_edge')
def _(s=31):
    t = Tex((96, 100, 106), alpha=0.0)
    m = t.box(14.7, 0, 17.3, 32)
    t.alpha = m
    t.lift(t.box(14.7, 0, 17.3, 32, 1.2), 1.0)
    t.metal[:] = 1
    t.grain(s, 6)
    return t


@reg('steel_ladder')
def _(s=32):
    t = Tex((100, 104, 110), alpha=0.0)
    rails = t.box(3, 0, 6, 32) + t.box(26, 0, 29, 32)
    rungs = sum(t.box(6, y, 26, y + 2.2) for y in (3, 11, 19, 27))
    m = np.clip(rails + rungs, 0, 1)
    t.alpha = m
    t.lift(t.box(3, 0, 6, 32, 1.2) + t.box(26, 0, 29, 32, 1.2), 1.2)
    for y in (3, 11, 19, 27):
        t.lift(t.box(6, y, 26, y + 2.2, 0.9), 0.9)
        t.paint(t.box(6, y, 26, y + 1), (130, 134, 140), 0.5)
    t.metal = m
    t.grain(s, 5)
    t.rust(s, 0.1)
    return t


@reg('steel_pipes_side')
def _(s=33):
    t = Tex((40, 42, 44))
    cols = [(140, 46, 40), (226, 180, 40), (120, 124, 130), (60, 110, 160)]
    for i, c in enumerate(cols):
        x0 = 1 + i * 8
        m = t.box(x0, 0, x0 + 6.5, 32)
        prof = np.clip(1 - ((t.xx - (x0 + 3.25)) / 3.25) ** 2, 0, 1)
        t.paint(m, c)
        t.lift(m * np.sqrt(prof), 2.5)
        t.metal = np.maximum(t.metal, m * 0.7)
        for y in (6, 22):  # clamps
            cm = t.box(x0 - 0.5, y, x0 + 7, y + 2.2)
            t.paint(cm, (80, 84, 88))
            t.lift(cm, 0.6)
    t.grain(s, 5)
    t.grime(s, 0.15)
    return t


@reg('steel_pipes_end')
def _(s=34):
    t = Tex((54, 56, 60))
    t.grain(s, 5)
    cols = [(140, 46, 40), (226, 180, 40), (120, 124, 130), (60, 110, 160)]
    for i, c in enumerate(cols):
        cx, cy = 8 + (i % 2) * 16, 8 + (i // 2) * 16
        t.paint(t.disc(cx, cy, 6.5), c)
        t.lift(t.disc(cx, cy, 6.5, 1.5), 1.5)
        t.paint(t.disc(cx, cy, 4.2), (24, 24, 26))
        t.lift(t.disc(cx, cy, 4.2, 1.5), -2.2)
        t.metal = np.maximum(t.metal, t.disc(cx, cy, 6.5) * 0.7)
    return t


@reg('steel_trapdoor')
def _(s=35):
    t = steel_base(s, (108, 114, 120))
    t.alpha = np.ones((32, 32))
    t.panel(1, 1, 31, 31, 1.0, 1.5)
    t.panel(4, 4, 28, 28, 0.6, 1.2)
    t.groove(4, 4, 28, 28, 1.6, 0.8, 0.7)
    t.groove(28, 4, 4, 28, 1.6, 0.8, 0.7)
    for (x, y) in ((3, 3), (29, 3), (3, 29), (29, 29)):
        t.bolt(x, y, 1.6)
    hole = t.disc(16, 16, 2.2)
    t.alpha = 1 - hole
    t.grime(s, 0.12)
    return t


@reg('ventilation_grille')
def _(s=36):
    t = steel_base(s, (112, 118, 124))
    t.panel(0.5, 0.5, 31.5, 31.5, 0.8, 1.5)
    for y in range(5, 28, 4):
        m = t.box(4, y, 28, y + 2.2)
        t.paint(m, (22, 24, 26))
        t.lift(t.box(4, y, 28, y + 2.2, 1.0), -1.6)
        t.lift(t.box(4, y - 1.2, 28, y), 0.7)  # louvre lip catches the light
    for (x, y) in ((2.5, 2.5), (29.5, 2.5), (2.5, 29.5), (29.5, 29.5)):
        t.rivet(x, y, 1.0)
    t.grime(s, 0.18, 0.7)
    return t


def crate(seed, col=(86, 96, 66), end=False):
    t = Tex(col)
    t.metal[:] = 0.25
    t.grain(seed, 7, 8, 3, colour_var=2)
    t.panel(0.5, 0.5, 31.5, 31.5, 0.8, 1.5)
    t.panel(2.5, 2.5, 29.5, 29.5, 0.3, 1.0, seam=False)
    if end:
        t.inset(7, 7, 25, 25, 0.6, 1.2)
        for (x, y) in ((4, 4), (28, 4), (4, 28), (28, 28)):
            t.rivet(x, y, 1.2, (110, 116, 92))
    else:
        for k in (10.5, 21.5):  # ribs
            t.panel(k - 1.5, 2.5, k + 1.5, 29.5, 0.8, 1.0)
        t.paint(t.box(13, 13, 19, 19), (210, 200, 150), 0.6)  # stencil patch
    t.scratches(seed, 6)
    t.grime(seed, 0.2)
    return t


@reg('steel_crate_side')
def _(s=37):
    return crate(s, (118, 124, 130))


@reg('steel_crate_end')
def _(s=38):
    return crate(s, (118, 124, 130), end=True)


@reg('ammo_crate_side')
def _(s=39):
    t = crate(s)
    t.paint(t.box(5, 22, 27, 25), (226, 190, 60), 0.85)
    return t


@reg('ammo_crate_front')
def _(s=40):
    t = crate(s)
    for x in range(6, 26, 3):  # stencil "rounds"
        t.paint(t.box(x, 9, x + 1.6, 19), (220, 196, 110), 0.85)
        t.paint(t.box(x, 9, x + 1.6, 11), (190, 110, 50), 0.9)
    t.paint(t.box(5, 22, 27, 25), (226, 190, 60), 0.85)
    for (x, y) in ((8, 3.5), (24, 3.5)):  # latches
        t.paint(t.box(x - 2, y - 1.5, x + 2, y + 1.5), (60, 64, 60))
        t.lift(t.box(x - 2, y - 1.5, x + 2, y + 1.5, 0.8), 0.9)
    return t


@reg('ammo_crate_top')
def _(s=41):
    t = crate(s, end=True)
    t.paint(t.box(10, 14, 22, 18), (30, 30, 30), 0.9)  # carry handle
    t.lift(t.box(10, 14, 22, 18, 1.2), 1.3)
    return t


@reg('insulation_panel')
def _(s=42):
    t = Tex((214, 206, 180))
    t.grain(s, 8, 4, 3, colour_var=3)
    for y in range(0, 32, 8):  # quilted
        for x in range(0, 32, 8):
            ox = 4 if (y // 8) % 2 else 0
            t.lift(t.disc(x + ox + 4, y + 4, 4.5, 4.5), 1.0)
    for y in range(0, 32, 8):
        t.groove(0, y, 32, y, 0.8, 0.3, 0.85)
    t.grime(s, 0.15)
    return t


@reg('rubber_floor')
def _(s=43):
    t = Tex((44, 46, 48))
    t.grain(s, 4, 12, 2)
    for j in range(4):
        for i in range(4):
            cx, cy = i * 8 + 4, j * 8 + 4
            t.lift(t.disc(cx, cy, 2.4, 1.2), 0.9)
            t.mul(t.disc(cx, cy, 2.4), 1.12)
    t.grime(s, 0.1, 0.1)
    return t


# ------------------------------------------------------------------ hazard and signs
YEL = (230, 182, 28)


@reg('hazard_block')
def _(s=50):
    t = Tex(YEL)
    t.metal[:] = 0.2
    t.hazard(t.box(0, 0, 32, 32), 5.33, 0, worn=0.2, seed=s)
    t.panel(0.5, 0.5, 31.5, 31.5, 0.6, 1.5)
    t.grain(s, 6)
    t.scratches(s, 8)
    t.grime(s, 0.18)
    return t


@reg('caution_tape')
def _(s=51):
    t = Tex((0, 0, 0), alpha=0.0)
    m = t.box(0, 10, 32, 22)
    t.alpha = m
    t.hazard(m, 4, 0)
    t.lift(m * tl.pnoise(s, 3, 32, 1) * 0.6, 1)  # crumpled
    t.grain(s, 6)
    return t


@reg('caution_tape_edge')
def _(s=52):
    t = Tex((0, 0, 0), alpha=0.0)
    m = t.box(13, 0, 19, 32)
    t.alpha = m
    t.hazard(m, 4, 0)
    return t


@reg('warning_line')
def _(s=53):
    return R['warning_line_concrete'](s)


def sign_plate(seed, bg):
    t = Tex(bg)
    t.grain(seed, 5)
    t.panel(1, 1, 31, 31, 0.6, 1.2)
    for (x, y) in ((3, 3), (29, 3), (3, 29), (29, 29)):
        t.rivet(x, y, 1.0, (190, 190, 190))
    return t


def trefoil(t, cx, cy, r0, r1, col):
    ang = np.degrees(np.arctan2(t.yy - cy, t.xx - cx)) % 360
    d = np.hypot(t.xx - cx, t.yy - cy)
    blades = (((ang - 30) % 120) < 60) & (d > r0 * 1.5) & (d < r1)
    m = blades.astype(float) + t.disc(cx, cy, r0)
    t.paint(np.clip(m, 0, 1), col)
    t.lift(np.clip(m, 0, 1), 0.3)


@reg('radiation_sign')
def _(s=54):
    t = sign_plate(s, YEL)
    trefoil(t, 16, 16.5, 2.3, 11, (24, 22, 20))
    t.scratches(s, 6)
    t.grime(s, 0.12)
    return t


@reg('danger_sign')
def _(s=55):
    t = sign_plate(s, (236, 234, 226))
    t.paint(t.box(2, 2, 30, 11), (196, 32, 30))
    t.paint(t.box(14.5, 14, 17.5, 24), (24, 24, 24))
    t.paint(t.box(14.5, 25.5, 17.5, 28.5), (24, 24, 24))
    t.scratches(s, 5)
    t.grime(s, 0.1)
    return t


@reg('exit_sign')
def _(s=56):
    t = Tex((24, 120, 60))
    t.glow(t.box(2, 2, 30, 30), (36, 170, 84))
    m = t.box(6, 14.5, 22, 17.5) + t.poly([(20, 9), (27, 16), (20, 23)])
    t.glow(np.clip(m, 0, 1), (236, 255, 240))
    # a little running man
    t.glow(t.disc(9, 9, 1.8), (236, 255, 240))
    t.panel(0, 0, 32, 32, 0.4, 1.5)
    return t


# ------------------------------------------------------------------ lights
@reg('bunker_lamp')
def _(s=60):
    t = Tex((60, 62, 66))
    t.metal[:] = 0.6
    t.grain(s, 5)
    t.panel(0.5, 0.5, 31.5, 31.5, 0.8, 1.5)
    glass = t.box(5, 5, 27, 27)
    core = np.clip(1 - np.hypot(t.xx - 16, t.yy - 16) / 15, 0, 1)
    col = np.array([255, 228, 160]) * (0.7 + 0.3 * core)[..., None]
    t.a = t.a * (1 - glass[..., None]) + col * glass[..., None]
    t.emit = glass
    for k in (10.5, 16, 21.5):  # cage
        for m in (t.line(k, 4, k, 28, 1.4), t.line(4, k, 28, k, 1.4)):
            t.paint(m, (54, 56, 60))
            t.emit = t.emit * (1 - m)
            t.lift(m, 1.2)
    return t


@reg('emergency_light')
def _(s=61):
    t = Tex((60, 30, 26))
    core = np.clip(1 - np.hypot(t.xx - 16, t.yy - 16) / 18, 0, 1)
    t.glow(t.box(3, 3, 29, 29), (210, 40, 30))
    t.a += (core * 70)[..., None] * t.box(3, 3, 29, 29)[..., None]
    for y in range(6, 28, 5):  # fresnel lens rings
        t.mul(t.line(3, y, 29, y, 0.8), 0.85)
    t.panel(0, 0, 32, 32, 0.6, 2.5)
    return t


@reg('fluorescent_light')
def _(s=62):
    t = Tex((200, 202, 204))
    t.metal[:] = 0.4
    t.grain(s, 3)
    t.panel(0.5, 0.5, 31.5, 31.5, 0.5, 1.5)
    for x in (7, 19):
        tube = t.box(x, 2, x + 6, 30)
        prof = np.clip(1 - ((t.xx - (x + 3)) / 3) ** 2, 0, 1)
        t.glow(tube, (250, 252, 255))
        t.a -= ((1 - prof) * 25)[..., None] * tube[..., None]
    return t


# ------------------------------------------------------------------ glass
@reg('blast_glass')
def _(s=63):
    t = Tex((150, 180, 190), alpha=0.35)
    frame = 1 - t.box(3, 3, 29, 29)
    t.paint(frame, (92, 98, 104))
    t.alpha = np.where(frame > 0, 1.0, 0.32)
    t.lift(t.box(0, 0, 32, 32, 2) - t.box(3, 3, 29, 29, 1), 1)
    t.metal = frame
    for (x, y) in ((1.5, 1.5), (30.5, 1.5), (1.5, 30.5), (30.5, 30.5), (16, 1.5), (16, 30.5), (1.5, 16), (30.5, 16)):
        t.rivet(x, y, 0.9, (130, 134, 140))
    # wired glass and a highlight streak
    for k in range(5, 29, 6):
        for m in (t.line(k, 3, k, 29, 0.5), t.line(3, k, 29, k, 0.5)):
            t.paint(m * (1 - frame), (120, 130, 132), 0.6)
            t.alpha = np.maximum(t.alpha, m * (1 - frame) * 0.5)
    hl = t.line(8, 26, 24, 6, 2.2) * (1 - frame)
    t.paint(hl, (240, 250, 255), 0.5)
    t.alpha = np.maximum(t.alpha, hl * 0.6)
    t.grain(s, 3)
    return t


@reg('blast_glass_pane_edge')
def _(s=64):
    t = Tex((92, 98, 104))
    t.metal[:] = 1
    t.grain(s, 5)
    t.lift(t.box(12, 0, 20, 32, 1.5), 1)
    return t


# ------------------------------------------------------------------ odds and ends
@reg('sandbags')
def _(s=70):
    t = Tex((176, 154, 108))
    t.grain(s, 8, 10, 2, colour_var=3)
    # weave
    t.a += (((t.xx.astype(int) + t.yy.astype(int)) % 2) * 6 - 3)[..., None]
    for row in range(4):
        off = 8 if row % 2 else 0
        for b in range(-1, 3):
            x0, y0 = b * 16 + off, row * 8
            cx, cy = x0 + 8, y0 + 4
            m = np.clip(1 - ((t.xx - cx) / 8) ** 2 - ((t.yy - cy) / 4.2) ** 2, 0, 1)
            t.lift(np.sqrt(m), 2.4)
            t.mul((m > 0) & (m < 0.12), 0.7)
    t.grime(s, 0.25, 0.5)
    return t


@reg('barbed_wire')
def _(s=71):
    t = Tex((104, 106, 110), alpha=0.0)
    m = np.zeros((32, 32))
    for k in range(3):
        y0 = 6 + k * 10
        xs = np.linspace(-2, 34, 40)
        ys = y0 + np.sin(xs * 0.6 + k) * 2.5
        for i in range(len(xs) - 1):
            m = np.maximum(m, t.line(xs[i], ys[i], xs[i + 1], ys[i + 1], 1.1))
        for bx in range(3, 32, 8):  # barbs
            by = y0 + np.sin(bx * 0.6 + k) * 2.5
            m = np.maximum(m, t.line(bx - 1.6, by - 1.6, bx + 1.6, by + 1.6, 0.9))
            m = np.maximum(m, t.line(bx + 1.6, by - 1.6, bx - 1.6, by + 1.6, 0.9))
    t.alpha = (m > 0.3).astype(float)
    t.h = m
    t.metal = m
    t.rust(s, 0.2)
    return t


@reg('tank_trap')
def _(s=72):
    t = Tex((80, 76, 70), alpha=0.0)
    m = np.clip(t.line(3, 3, 29, 29, 5) + t.line(29, 3, 3, 29, 5), 0, 1)
    t.alpha = (m > 0.3).astype(float)
    t.h = m * 1.5
    t.metal = m * 0.6
    t.grain(s, 8)
    t.rust(s, 0.35)
    return t


@reg('server_rack_front')
def _(s=73):
    t = Tex((34, 36, 40))
    t.metal[:] = 0.4
    t.grain(s, 4)
    t.panel(0.5, 0.5, 31.5, 31.5, 0.6, 1.0)
    r = tl.rng(s)
    for y in range(2, 30, 4):
        t.panel(2, y, 30, y + 3.4, 0.5, 0.8)
        t.paint(t.box(4, y + 1.2, 18, y + 2.2), (18, 18, 20))  # vents
        for i in range(3):
            c = [(60, 230, 90), (240, 180, 40), (60, 230, 90), (60, 140, 255)][r.integers(0, 4)]
            if r.random() < 0.8:
                t.glow(t.box(21 + i * 3, y + 1.1, 22.6 + i * 3, y + 2.3), c)
    return t


@reg('server_rack_side')
def _(s=74):
    t = Tex((44, 46, 50))
    t.metal[:] = 0.5
    t.grain(s, 4)
    t.panel(0.5, 0.5, 31.5, 31.5, 0.6, 1.0)
    for y in range(4, 30, 3):
        t.groove(5, y, 27, y, 1.0, 0.8, 0.6)
    return t


@reg('server_rack_top')
def _(s=75):
    t = R['server_rack_side'](s)
    for cx in (10, 22):
        t.paint(t.disc(cx, 16, 5), (24, 24, 26))
        for a in range(0, 180, 30):
            ca, sa = np.cos(np.radians(a)), np.sin(np.radians(a))
            t.paint(t.line(cx - ca * 4.5, 16 - sa * 4.5, cx + ca * 4.5, 16 + sa * 4.5, 0.8), (70, 72, 76))
    return t


@reg('control_panel_front')
def _(s=76):
    t = Tex((96, 104, 96))
    t.metal[:] = 0.3
    t.grain(s, 5)
    t.panel(0.5, 0.5, 31.5, 31.5, 0.7, 1.2)
    # gauges
    for cx in (9, 23):
        t.paint(t.disc(cx, 9, 5.2), (30, 30, 30))
        t.glow(t.disc(cx, 9, 4.2), (232, 228, 206))
        t.paint(t.line(cx, 9, cx + 2.6, 6.4, 0.8), (190, 30, 30))
        t.lift(t.ring(cx, 9, 4.2, 5.4), 0.8)
    # switch row and lamps
    for i, x in enumerate(range(5, 29, 6)):
        t.paint(t.box(x - 1.5, 18, x + 1.5, 24), (40, 40, 42))
        t.lift(t.box(x - 0.6, 16 + (i % 2) * 4, x + 0.6, 21 + (i % 2) * 4, 0.5), 1.4)
        t.paint(t.box(x - 0.6, 16 + (i % 2) * 4, x + 0.6, 21 + (i % 2) * 4), (200, 202, 206))
        t.glow(t.disc(x, 27.5, 1.3), [(60, 230, 90), (240, 60, 40), (240, 190, 40), (60, 230, 90)][i])
    return t


@reg('control_panel_side')
def _(s=77):
    t = Tex((96, 104, 96))
    t.metal[:] = 0.3
    t.grain(s, 5)
    t.panel(0.5, 0.5, 31.5, 31.5, 0.7, 1.2)
    t.inset(4, 4, 28, 28, 0.5, 1.0)
    for (x, y) in ((2.5, 2.5), (29.5, 2.5), (2.5, 29.5), (29.5, 29.5)):
        t.rivet(x, y, 1.0)
    t.grime(s, 0.12)
    return t


@reg('control_panel_top')
def _(s=78):
    t = R['control_panel_side'](s)
    t.paint(t.box(6, 10, 26, 22), (20, 40, 26))
    t.glow(t.box(7, 11, 25, 21), (40, 120, 60))
    for y in range(12, 21, 2):
        t.glow(t.box(8, y, 8 + (y * 7) % 15, y + 1), (150, 255, 170))
    return t


@reg('elevator_call_panel')
def _(s=79):
    t = steel_base(s, (150, 154, 160))
    t.panel(6, 3, 26, 29, 0.8, 1.2)
    t.paint(t.disc(16, 11, 4.2), (40, 40, 44))
    t.glow(t.poly([(16, 8), (19, 13), (13, 13)]), (90, 230, 110))
    t.paint(t.disc(16, 21, 4.2), (40, 40, 44))
    t.glow(t.poly([(16, 24), (19, 19), (13, 19)]), (230, 70, 60))
    t.lift(t.disc(16, 11, 4.2, 1.2) + t.disc(16, 21, 4.2, 1.2), 0.8)
    return t


@reg('elevator_rail_side')
def _(s=80):
    t = Tex((70, 74, 80))
    t.metal[:] = 1
    t.grain(s, 5)
    t.panel(10, 0, 22, 32, 1.4, 1.2)
    t.paint(t.box(14, 0, 18, 32), (150, 156, 162))
    t.lift(t.box(14, 0, 18, 32, 1.0), 0.8)
    for y in (6, 22):
        t.bolt(12, y, 1.4)
        t.bolt(20, y, 1.4)
    t.hazard(t.box(0, 0, 4, 32) + t.box(28, 0, 32, 32), 4, 0)
    return t


@reg('elevator_rail_end')
def _(s=81):
    t = Tex((70, 74, 80))
    t.metal[:] = 1
    t.grain(s, 5)
    m = t.box(8, 10, 24, 14) + t.box(14, 14, 18, 26)
    t.paint(np.clip(m, 0, 1), (150, 156, 162))
    t.lift(np.clip(m, 0, 1), 1.2)
    return t


def bunker_door(seed, top):
    t = steel_base(seed, (96, 104, 92))
    t.metal[:] = 0.4
    t.panel(1, 0 if not top else 1, 31, 32 if top else 31, 0.8, 1.4)
    if top:
        t.paint(t.box(9, 6, 23, 16), (20, 24, 26))
        t.lift(t.box(9, 6, 23, 16, 1), -1.2)
        t.paint(t.line(10, 15, 22, 7, 1.4), (170, 190, 196), 0.6)
        t.panel(7, 4, 25, 6, 0.6, 0.8)
        t.panel(7, 16, 25, 18, 0.6, 0.8)
        t.hazard(t.box(1, 24, 31, 28), 4)
    else:
        t.panel(4, 4, 28, 28, 0.5, 1.2)
        t.paint(t.box(24, 12, 27, 18), (40, 40, 40))  # handle
        t.lift(t.box(24, 12, 27, 18, 0.8), 1.6)
        t.hazard(t.box(1, 28, 31, 31), 4)
    for y in (4, 28) if not top else (4,):
        for x in (3.5, 28.5):
            t.rivet(x, y, 1.0)
    t.scratches(seed, 6)
    t.grime(seed, 0.2)
    return t


@reg('bunker_door_top')
def _(s=82):
    return bunker_door(s, True)


@reg('bunker_door_bottom')
def _(s=83):
    return bunker_door(s, False)


@reg('power_cable')
def _(s=84):
    t = Tex((30, 30, 32))
    t.grain(s, 3)
    # braided insulation with a copper core showing at the ends and yellow trace
    for y in range(0, 32, 3):
        t.groove(0, y, 32, y + 1.5, 0.7, 0.4, 0.8)
    t.paint(t.box(0, 14, 32, 18), (200, 160, 40), 0.85)
    t.lift(t.box(0, 10, 32, 22, 2), 1.4)
    return t
