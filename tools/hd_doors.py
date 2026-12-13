"""HD textures for the animated doors. The big faces (vault frame, cog face, hatch collar) are single large sprites
laid over the whole part, so they carry real detail instead of a repeated 16px tile."""
import numpy as np
import texlib as tl
from texlib import Tex
from hd_blocks1 import steel_base, concrete_base, trefoil

R = {}
NEW = {'vault_frame', 'door_lamp', 'door_track'}  # textures that did not exist before


def reg(name):
    def d(f):
        R[name] = f
        return f
    return d


DOOR = (108, 114, 120)


@reg('vault_frame')
def _(s=500):
    """The 5x5 face of the vault frame (the round seat in the middle is cut out by the geometry)."""
    n = 128
    t = Tex((122, 124, 122), n)
    t.metal[:] = 0.4
    t.a += (tl.pnoise(s, 18, n, 3) * 8)[..., None]
    t.h += tl.pnoise(s + 1, 20, n, 2) * 0.6
    c = n / 2
    # heavy steel plates bolted to the wall, one per block
    for i in range(5):
        for j in range(5):
            x0, y0 = i * n / 5, j * n / 5
            t.panel(x0 + 1, y0 + 1, x0 + n / 5 - 1, y0 + n / 5 - 1, 1.0, 2.0)
    d = np.hypot(t.xx - c, t.yy - c)
    # the seat: a raised ring with locking-bolt sockets and a warning band round the hole
    seat = ((d > 57) & (d < 63)).astype(float)
    t.lift(np.clip((63 - d) / 2, 0, 1) * np.clip((d - 57) / 2, 0, 1), 1.6)
    t.paint(seat, (96, 100, 104))
    band = ((d >= 63) & (d < 71)).astype(float)
    t.hazard(band, 6)
    for a in np.linspace(0, 2 * np.pi, 9)[:-1] + np.pi / 8:
        x, y = c + np.cos(a) * 60, c + np.sin(a) * 60
        t.paint(t.disc(x, y, 2.6), (20, 20, 22))
        t.lift(t.disc(x, y, 2.6, 1.5), -1.5)
    for a in np.linspace(0, 2 * np.pi, 33)[:-1]:
        t.bolt(c + np.cos(a) * 75, c + np.sin(a) * 75, 1.8)
    # corner gussets
    for (x, y) in ((10, 10), (n - 10, 10), (10, n - 10), (n - 10, n - 10)):
        t.bolt(x, y, 3.2)
    t.scratches(s, 30)
    t.grime(s, 0.2, 0.5)
    return t.image(wrap=False)


@reg('vault_door_face')
def _(s=501):
    n = 128
    t = Tex((132, 138, 146), n)
    t.metal[:] = 0.9
    t.brushed(s, 4)
    t.a += (tl.pnoise(s, 18, n, 3) * 6)[..., None]
    c = n / 2
    d = np.hypot(t.xx - c, t.yy - c)
    R0 = 59.5  # the disc; teeth beyond
    t.lift(np.clip((R0 - d) / 3, 0, 1), 1.5)
    # outer bolt ring
    for a in np.linspace(0, 2 * np.pi, 25)[:-1]:
        t.bolt(c + np.cos(a) * 54, c + np.sin(a) * 54, 1.7)
    t.groove(0, 0, 0, 0, 0.1, 0, 1)
    t.lift(((d > 48) & (d < 49.5)).astype(float), -1.0)
    t.mul(((d > 48) & (d < 49.5)).astype(float), 0.6)
    # painted yellow band with the vault number plate
    band = ((d > 30) & (d < 46)).astype(float)
    t.paint(band, (214, 172, 40), 0.92)
    t.metal *= 1 - band * 0.6
    for a in np.linspace(0, 2 * np.pi, 7)[:-1] + np.pi / 6:  # stiffening spokes through the band
        m = t.line(c + np.cos(a) * 30, c + np.sin(a) * 30, c + np.cos(a) * 46, c + np.sin(a) * 46, 4)
        t.paint(m, (120, 126, 132))
        t.lift(m, 1.2)
    # hub
    t.lift(np.clip((26 - d) / 3, 0, 1), 2.0)
    t.paint((d < 26).astype(float), (96, 100, 106))
    t.lift(((d > 18) & (d < 20)).astype(float), -1.0)
    for a in np.linspace(0, 2 * np.pi, 13)[:-1]:
        t.bolt(c + np.cos(a) * 22.5, c + np.sin(a) * 22.5, 1.4)
    t.paint((d < 9).astype(float), (60, 62, 66))
    t.lift(np.clip((9 - d) / 2, 0, 1), 1.0)
    # wear: scuffs on the paint, oil streaks under the hub
    t.scratches(s, 40, mask=band, bright=1.35)
    m = t.line(c - 4, c + 10, c - 5, c + 40, 3) * 0.4 + t.line(c + 6, c + 10, c + 7, c + 34, 2) * 0.3
    t.paint(m, (50, 46, 40), 0.8)
    t.grime(s, 0.18, 0.4)
    return t.image(wrap=False)


@reg('vault_door_rim')
def _(s=502):
    t = steel_base(s, (112, 118, 124))
    for x in range(0, 32, 8):
        t.groove(x, 0, x, 32, 1.2, 0.8, 0.5)
    t.panel(0, 12, 32, 20, 0.8, 1.2)
    t.scratches(s, 6)
    t.grime(s, 0.15)
    return t


@reg('door_frame')
def _(s=503):
    t = steel_base(s, (110, 114, 116))
    t.metal[:] = 0.5
    t.panel(0.5, 0.5, 31.5, 31.5, 1.0, 1.8)
    t.inset(5, 5, 27, 27, 0.5, 1.2)
    for (x, y) in ((3, 3), (29, 3), (3, 29), (29, 29)):
        t.bolt(x, y, 1.6)
    t.scratches(s, 6)
    t.grime(s, 0.2, 0.5)
    return t


@reg('blast_door_leaf')
def _(s=504):
    t = steel_base(s, (98, 106, 96))
    t.metal[:] = 0.5
    t.panel(0.5, 0.5, 31.5, 31.5, 1.2, 2.0)
    t.panel(3, 13, 29, 19, 1.0, 1.0)  # horizontal stiffener
    for x in (5, 16, 27):
        t.rivet(x, 16, 1.3, (130, 136, 126))
    for (x, y) in ((3, 3), (29, 3), (3, 29), (29, 29)):
        t.bolt(x, y, 1.5)
    t.scratches(s, 8)
    t.grime(s, 0.22, 0.6)
    return t


@reg('blast_door_edge')
def _(s=505):
    t = steel_base(s, (98, 106, 96))
    t.hazard(t.box(0, 0, 32, 32), 5.33, worn=0.2, seed=s)
    t.panel(0, 0, 32, 32, 0.5, 1.5)
    t.grime(s, 0.15)
    return t


@reg('hatch_frame')
def _(s=506):
    """The 3x3 top of the hatch collar (the round opening is cut out by the geometry)."""
    n = 128
    t = Tex((112, 116, 118), n)
    t.metal[:] = 0.7
    t.a += (tl.pnoise(s, 18, n, 3) * 6)[..., None]
    # tread plate everywhere
    p = n / 18
    for j in range(18):
        for i in range(18):
            cx, cy = i * p + p / 2, j * p + p / 2
            m = t.line(cx - 1.6, cy + 1.6, cx + 1.6, cy - 1.6, 1.6) if (i + j) % 2 else t.line(cx - 1.6, cy - 1.6, cx + 1.6, cy + 1.6, 1.6)
            t.lift(m, 0.8)
    c = n / 2
    d = np.hypot(t.xx - c, t.yy - c)
    band = ((d > 55) & (d < 63)).astype(float)
    t.hazard(band, 6)
    t.lift(band, 0.6)
    edge = 1 - t.box(5, 5, n - 5, n - 5)
    t.hazard(edge, 6)
    for a in np.linspace(0, 2 * np.pi, 17)[:-1]:
        t.bolt(c + np.cos(a) * 59, c + np.sin(a) * 59, 1.8)
    t.scratches(s, 30)
    t.grime(s, 0.2, 0.2)
    return t.image(wrap=False)


@reg('hatch_lid')
def _(s=507):
    n = 64
    t = Tex((104, 110, 100), n)
    t.metal[:] = 0.6
    t.a += (tl.pnoise(s, 12, n, 3) * 6)[..., None]
    c = n / 2
    d = np.hypot(t.xx - c, t.yy - c)
    t.lift(np.clip((29 - d) / 2, 0, 1), 1.2)
    for a in np.linspace(0, 2 * np.pi, 9)[:-1]:  # radial stiffeners
        m = t.line(c + np.cos(a) * 9, c + np.sin(a) * 9, c + np.cos(a) * 26, c + np.sin(a) * 26, 2.6)
        t.lift(m, 1.2)
        t.mul(m, 1.1)
    t.hazard(((d > 26) & (d < 30)).astype(float), 4)
    for a in np.linspace(0, 2 * np.pi, 17)[:-1]:
        t.bolt(c + np.cos(a) * 24, c + np.sin(a) * 24, 1.1)
    t.paint((d < 8).astype(float), (90, 94, 88))
    t.lift(np.clip((8 - d) / 2, 0, 1), 1.0)
    t.scratches(s, 20)
    t.grime(s, 0.2, 0.2)
    return t.image(wrap=False)


@reg('door_recess')
def _(s=508):
    t = Tex((34, 36, 38))
    t.metal[:] = 0.3
    t.grain(s, 4)
    for y in range(0, 32, 8):
        t.groove(0, y, 32, y, 1.0, 0.6, 0.7)
    t.grime(s, 0.2, 0.5)
    return t


@reg('door_ram')
def _(s=509):
    t = Tex((70, 76, 70))
    t.metal[:] = 0.6
    t.grain(s, 4)
    prof = np.clip(1 - ((t.yy - 16) / 16) ** 2, 0, 1)
    t.h += np.sqrt(prof) * 3
    for x in (4, 28):
        t.panel(x - 2, 0, x + 2, 32, 0.8, 0.8)
    t.paint(t.box(10, 0, 22, 32) * 0, (0, 0, 0))
    t.grime(s, 0.2)
    return t


@reg('door_rod')
def _(s=510):
    t = Tex((206, 212, 218))
    t.metal[:] = 1
    t.brushed(s, 4)
    prof = np.clip(1 - ((t.yy - 16) / 16) ** 2, 0, 1)
    t.h += np.sqrt(prof) * 3
    t.paint(t.line(0, 11, 32, 11, 2) * 0.5, (255, 255, 255))
    return t


@reg('door_lamp')
def _(s=511):
    t = Tex((255, 170, 40))
    core = np.clip(1 - np.hypot(t.xx - 16, t.yy - 16) / 18, 0, 1)
    t.a = np.stack([255 * np.ones_like(core), 130 + 110 * core, 20 + 120 * core ** 2], -1)
    for y in range(4, 32, 6):
        t.mul(t.line(0, y, 32, y, 1.0), 0.85)
    t.emit[:] = 1
    return t


@reg('door_track')
def _(s=512):
    t = steel_base(s, (84, 88, 92))
    t.panel(0, 0.5, 32, 6, 1.0, 1.0)
    t.panel(0, 26, 32, 31.5, 1.0, 1.0)
    t.inset(0, 6, 32, 26, 0.6, 1.0)
    for x in range(4, 32, 8):
        t.rivet(x, 3.2, 1.0)
        t.rivet(x, 28.8, 1.0)
    t.hazard(t.box(0, 13, 32, 19), 4)
    t.grime(s, 0.2)
    return t
