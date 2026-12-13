"""HD (32x) item sprites and the hazmat armour layers (128x64)."""
import numpy as np
from PIL import Image
from scipy.ndimage import distance_transform_edt
import texlib as tl
from texlib import Tex
from hd_blocks1 import trefoil

R = {}


def reg(name):
    def d(f):
        R[name] = f
        return f
    return d


class Spr:
    """An item sprite: flat-coloured parts, then a bevel from the silhouette, lighting, and a dark outline."""

    def __init__(self):
        self.t = Tex((0, 0, 0), alpha=0.0)
        self.parts = np.zeros((32, 32))

    def fill(self, m, col, h=0.0, metal=0.0, emit=0.0):
        m = np.clip(m, 0, 1)
        self.t.paint(m, col)
        self.t.alpha = np.maximum(self.t.alpha, (m > 0.5).astype(float))
        if h:
            self.t.lift(m, h)
        if metal:
            self.t.metal = np.maximum(self.t.metal, m * metal)
        if emit:
            self.t.emit = np.maximum(self.t.emit, m * emit)
        return m

    def shade_poly(self, pts, col, k=1.0, **kw):
        return self.fill(self.t.poly(pts), np.array(col) * k, **kw)

    def done(self, seed=1, bevel=1.6, grain=5.0, outline=(22, 22, 26)):
        t = self.t
        solid = t.alpha > 0.5
        d = distance_transform_edt(solid)
        t.h += np.clip(d / bevel, 0, 1) * 1.2
        if grain:
            t.a += (tl.pnoise(seed, 10, 32, 2) * grain)[..., None] * (1 - t.emit[..., None])
        img = t.image(wrap=False, strength=1.1, ao=0.3, spec=0.5)
        return tl.outline(img, outline)


def P(*pts):
    return list(pts)


# ------------------------------------------------------------------ metals
def ingot(col, seed, stamp=None, glow=0.0):
    s = Spr()
    c = np.array(col, float)
    top = P((4, 15), (17, 9), (28, 13), (15, 19))
    left = P((4, 15), (15, 19), (15, 25), (4, 21))
    right = P((15, 19), (28, 13), (28, 19), (15, 25))
    s.shade_poly(left, c, 0.78, metal=0.8, emit=glow)
    s.shade_poly(right, c, 0.58, metal=0.8, emit=glow)
    s.shade_poly(top, c, 1.08, metal=1.0, emit=glow)
    # chamfer highlight along the top's front edges
    s.fill(s.t.line(4.5, 15, 15, 19, 0.9) + s.t.line(15, 19, 27.5, 13.2, 0.9), np.minimum(c * 1.35, 255), metal=1)
    if stamp is not None:
        s.fill(s.t.poly(P((12, 13), (17, 11), (21, 13), (16, 15))), c * 0.85)
    return s.done(seed, grain=4)


METALS = {
    'uranium_ingot': ((96, 190, 70), 0.25), 'u235_ingot': ((120, 230, 90), 0.45), 'u238_ingot': ((60, 110, 56), 0.0),
    'plutonium_ingot': ((90, 110, 140), 0.2), 'lead_ingot': ((88, 92, 116), 0.0), 'titanium_ingot': ((200, 204, 212), 0.0),
    'beryllium_ingot': ((190, 220, 204), 0.0), 'steel_ingot': ((150, 156, 164), 0.0),
}
for i, (k, (c, g)) in enumerate(METALS.items()):
    R[k] = (lambda c=c, g=g, i=i: (lambda: ingot(c, 300 + i, True, g)))()


def nugget(col, seed, glow=0.0):
    s = Spr()
    c = np.array(col, float)
    for (x, y, r) in ((13, 18, 5.2), (20, 14, 4.0), (19, 21, 3.4)):
        m = s.t.disc(x, y, r)
        s.fill(m, c, h=1.2, metal=0.8, emit=glow)
        s.fill(s.t.disc(x - r * 0.35, y - r * 0.35, r * 0.4), np.minimum(c * 1.4, 255), emit=glow)
    return s.done(seed, bevel=2.5)


for i, (k, c, g) in enumerate((('u235_nugget', (120, 230, 90), 0.45), ('u238_nugget', (60, 110, 56), 0.0), ('plutonium_nugget', (90, 110, 140), 0.2))):
    R[k] = (lambda c=c, g=g, i=i: (lambda: nugget(c, 320 + i, g)))()


def sheet(col, seed):
    s = Spr()
    c = np.array(col, float)
    face = P((3, 18), (19, 7), (29, 13), (13, 25))
    s.shade_poly(face, c, 1.0, metal=1.0)
    s.shade_poly(P((3, 18), (13, 25), (13, 27), (3, 20)), c, 0.6, metal=0.8)
    s.shade_poly(P((13, 25), (29, 13), (29, 15), (13, 27)), c, 0.45, metal=0.8)
    s.fill(s.t.line(8, 17, 21, 9, 0.8) * 0.6, np.minimum(c * 1.3, 255))  # brushed sheen
    s.fill(s.t.line(11, 20, 24, 12, 0.8) * 0.5, np.minimum(c * 1.25, 255))
    return s.done(seed, grain=3)


for i, (k, c) in enumerate((('steel_sheet', (150, 156, 164)), ('titanium_sheet', (200, 204, 212)), ('lead_sheet', (88, 92, 116)))):
    R[k] = (lambda c=c, i=i: (lambda: sheet(c, 330 + i)))()


def raw_chunk(col, fleck, seed):
    s = Spr()
    r = tl.rng(seed)
    pts = [(16 + np.cos(a) * r.uniform(8, 11), 17 + np.sin(a) * r.uniform(7, 10)) for a in np.linspace(0, 2 * np.pi, 10)[:-1]]
    m = s.t.poly(pts)
    s.fill(m, col, h=0.5)
    s.t.h += tl.pnoise(seed, 5, 32, 2) * 1.4 * m
    for _ in range(7):
        x, y = r.uniform(9, 23), r.uniform(10, 24)
        s.fill(s.t.disc(x, y, r.uniform(1.0, 1.8)) * m, fleck, h=0.6, metal=0.6)
    return s.done(seed, bevel=3.0, grain=8)


@reg('raw_uranium')
def _():
    return raw_chunk((96, 92, 80), (120, 220, 80), 340)


@reg('raw_lead')
def _():
    return raw_chunk((96, 94, 92), (84, 88, 120), 341)


@reg('raw_titanium')
def _():
    return raw_chunk((110, 106, 100), (220, 224, 232), 342)


@reg('raw_beryllium')
def _():
    return raw_chunk((150, 150, 140), (130, 210, 190), 343)


@reg('sulfur')
def _():
    s = Spr()
    m = s.t.poly(P((5, 26), (9, 18), (14, 14), (19, 11), (24, 15), (28, 26)))
    s.fill(m, (226, 204, 56), h=0.6)
    s.t.h += tl.pnoise(350, 6, 32, 2) * 1.2 * m
    r = tl.rng(350)
    for _ in range(14):
        s.fill(s.t.disc(r.uniform(8, 25), r.uniform(15, 25), 1.0) * m, (255, 240, 140))
    return s.done(350, grain=8)


@reg('steel_blend')
def _():
    s = Spr()
    m = s.t.poly(P((4, 26), (10, 17), (16, 12), (22, 17), (28, 26)))
    s.fill(m, (78, 78, 82), h=0.5)
    s.t.h += tl.pnoise(351, 7, 32, 2) * 1.0 * m
    r = tl.rng(351)
    for _ in range(18):
        s.fill(s.t.disc(r.uniform(7, 25), r.uniform(15, 25), 0.8) * m, (160, 164, 170) if r.random() < 0.5 else (40, 40, 42))
    return s.done(351, grain=6)


@reg('solid_propellant')
def _():
    s = Spr()
    s.fill(s.t.box(9, 6, 23, 27), (150, 120, 96), h=0.4)
    s.fill(s.t.disc(16, 6.5, 7), (170, 140, 112))
    s.fill(s.t.poly(P((16, 3), (18.5, 6.5), (16, 10), (13.5, 6.5))), (60, 40, 30))  # star bore
    for y in (12, 18, 24):
        s.fill(s.t.line(9, y, 23, y, 0.8), (120, 92, 72))
    return s.done(352)


# ------------------------------------------------------------------ cores, rods and parts
def sphere(col, seed, glow=0.0, ring=None):
    s = Spr()
    t = s.t
    d = np.hypot(t.xx - 16, t.yy - 16)
    m = (d < 11).astype(float)
    nx, ny = (t.xx - 16) / 11, (t.yy - 16) / 11
    nz = np.sqrt(np.clip(1 - nx * nx - ny * ny, 0, 1))
    lam = np.clip(-0.5 * nx - 0.6 * ny + 0.62 * nz, 0, 1)
    c = np.array(col, float)
    shade = (0.35 + 0.85 * lam)[..., None] * c + (lam ** 20 * 200)[..., None]
    t.a = t.a * (1 - m[..., None]) + shade * m[..., None]
    t.alpha = np.maximum(t.alpha, m)
    t.emit = m * 1.0  # shading baked in
    if glow:
        t.paint(t.ring(16, 16, 10, 11.5), np.minimum(c * 1.5, 255), glow)
        t.alpha = np.maximum(t.alpha, t.ring(16, 16, 10, 11.5))
    if ring:
        t.paint(t.ring(16, 16, 10.2, 11.2), ring)
        for a in np.linspace(0, 2 * np.pi, 7)[:-1]:
            t.paint(t.disc(16 + np.cos(a) * 10.7, 16 + np.sin(a) * 10.7, 0.8), (210, 210, 210))
    return tl.outline(t.image(wrap=False))


@reg('u235_core')
def _():
    return sphere((110, 220, 80), 360, glow=0.6)


@reg('plutonium_core')
def _():
    return sphere((120, 130, 160), 361, glow=0.4, ring=(70, 74, 80))


@reg('neutron_reflector')
def _():
    s = Spr()
    t = s.t
    s.fill(t.disc(16, 16, 12), (170, 196, 186), h=1.0, metal=0.8)  # beryllium shell
    s.fill(t.disc(16, 16, 6), (40, 44, 48), h=-1.4)
    for a in np.linspace(0, 2 * np.pi, 9)[:-1]:
        s.fill(t.line(16 + np.cos(a) * 7, 16 + np.sin(a) * 7, 16 + np.cos(a) * 11.5, 16 + np.sin(a) * 11.5, 0.8), (130, 154, 146))
    return s.done(362, bevel=3)


def rod(seed, body, band, glow=0.0, cap=(150, 156, 164)):
    s = Spr()
    t = s.t
    s.fill(t.line(7, 25, 25, 7, 7.0), body, metal=0.8)
    s.fill(t.line(10, 22, 22, 10, 3.4), band, emit=glow)
    for (x, y) in ((6, 26), (26, 6)):
        s.fill(t.disc(x, y, 3.8), cap, h=0.8, metal=1)
    s.fill(t.line(9, 20, 20, 9, 0.9), (230, 236, 240), metal=1)  # highlight
    return s.done(seed, bevel=2.5)


@reg('empty_fuel_rod')
def _():
    return rod(370, (150, 156, 164), (110, 114, 120))


@reg('uranium_fuel_rod')
def _():
    return rod(371, (150, 156, 164), (110, 230, 80), 0.8)


@reg('depleted_fuel_rod')
def _():
    return rod(372, (110, 112, 116), (60, 70, 66), 0.0, cap=(100, 102, 106))


@reg('nuclear_waste')
def _():
    s = Spr()
    t = s.t
    s.fill(t.box(8, 6, 24, 28), (220, 180, 40), metal=0.4)
    for y in (6, 13, 20, 27):
        s.fill(t.box(7, y - 1, 25, y + 1), (180, 146, 30), h=0.8)
    s.fill(t.disc(16, 17, 4.5), (24, 24, 24))
    trefoil(t, 16, 17, 0.8, 4.2, (220, 180, 40))
    s.fill(t.poly(P((9, 6), (12, 3), (15, 6))), (110, 230, 80), emit=0.8)  # leaking ooze
    return s.done(373)


@reg('explosive_lens')
def _():
    s = Spr()
    t = s.t
    s.fill(t.poly(P((16, 4), (28, 12), (28, 22), (16, 28), (4, 22), (4, 12))), (176, 150, 96), h=0.6)
    s.fill(t.poly(P((16, 9), (23, 13), (23, 20), (16, 24), (9, 20), (9, 13))), (120, 100, 70), h=0.6)
    s.fill(t.disc(16, 16.5, 3), (60, 50, 40))
    for p in ((16, 4), (28, 12), (28, 22), (16, 28), (4, 22), (4, 12)):
        s.fill(t.line(16, 16.5, p[0], p[1], 0.6) * 0.5, (100, 84, 60))
    return s.done(374)


@reg('he_charge')
def _():
    s = Spr()
    t = s.t
    s.fill(t.box(6, 9, 26, 27), (90, 104, 70), h=0.4)
    s.fill(t.box(6, 9, 26, 13), (70, 82, 54))
    s.fill(t.box(9, 16, 23, 22), (226, 190, 60))
    s.fill(t.line(20, 9, 25, 3, 1.2), (180, 40, 40))  # det cord
    s.fill(t.line(13, 9, 9, 3, 1.2), (40, 40, 160))
    return s.done(375)


@reg('detonator')
def _():
    s = Spr()
    t = s.t
    s.fill(t.box(7, 12, 25, 27), (60, 62, 66), metal=0.4)
    s.fill(t.box(10, 15, 22, 21), (20, 30, 22))
    s.fill(t.box(11, 16, 21, 20), (60, 220, 90), emit=0.9)
    s.fill(t.disc(12, 24, 1.4), (200, 40, 40), emit=0.8)
    s.fill(t.line(10, 12, 7, 4, 1.4), (190, 40, 40))
    s.fill(t.line(22, 12, 25, 4, 1.4), (40, 60, 200))
    return s.done(376)


@reg('circuit_board')
def _():
    s = Spr()
    t = s.t
    s.fill(t.box(4, 6, 28, 26), (34, 110, 58))
    r = tl.rng(377)
    for _ in range(10):
        x, y = r.uniform(6, 26), r.uniform(8, 24)
        s.fill(t.line(x, y, x + r.choice([-6, 6]), y, 0.7) + t.line(x, y, x, y + r.choice([-5, 5]), 0.7), (200, 180, 90))
    s.fill(t.box(12, 11, 20, 19), (30, 30, 34), h=1.0)
    for k in range(12, 20, 2):
        s.fill(t.box(k, 9.5, k + 1, 11) + t.box(k, 19, k + 1, 20.5), (200, 200, 200))
    s.fill(t.box(6, 21, 9, 24), (160, 120, 40), h=0.8)
    return s.done(377, bevel=1.0)


@reg('guidance_computer')
def _():
    s = Spr()
    t = s.t
    s.fill(t.box(5, 7, 27, 26), (70, 76, 84), metal=0.5)
    s.fill(t.box(8, 10, 24, 18), (16, 24, 18))
    s.fill(t.box(9, 11, 23, 17), (50, 170, 90), emit=0.8)
    s.fill(t.line(10, 15, 14, 12, 0.7) + t.line(14, 12, 18, 14, 0.7) + t.line(18, 14, 22, 12, 0.7), (200, 255, 210), emit=1)
    for i, x in enumerate((10, 14, 18, 22)):
        s.fill(t.disc(x, 22, 1.2), [(220, 60, 50), (240, 180, 40), (60, 230, 90), (200, 200, 200)][i], emit=0.6)
    return s.done(378)


@reg('missile_casing')
def _():
    s = Spr()
    t = s.t
    s.fill(t.line(8, 24, 24, 8, 8), (176, 180, 186), metal=0.8)
    s.fill(t.line(8, 24, 24, 8, 4.5) * 0, (0, 0, 0))
    for k in (12, 18):
        s.fill(t.line(k - 3.6, 32 - k - 3.6 + 0.0, k + 3.6, 32 - k + 3.6, 1.0) * 0.0, (0, 0, 0))
    s.fill(t.line(10.5, 21.5, 13.5, 24.5, 1.0) + t.line(17.5, 14.5, 20.5, 17.5, 1.0), (120, 124, 130))
    s.fill(t.disc(24.5, 7.5, 3), (60, 60, 64))  # open end
    s.fill(t.line(9, 19, 19, 9, 1.0), (230, 234, 240))
    return s.done(379, bevel=2.5)


@reg('rocket_motor')
def _():
    s = Spr()
    t = s.t
    s.fill(t.box(10, 3, 22, 19), (150, 154, 160), metal=0.8)
    s.fill(t.poly(P((11, 19), (21, 19), (25, 29), (7, 29))), (70, 70, 74), metal=0.8)
    s.fill(t.poly(P((12.5, 21), (19.5, 21), (22, 28), (10, 28))), (36, 34, 34))
    s.fill(t.box(10, 6, 22, 8) + t.box(10, 13, 22, 15), (200, 60, 40))
    s.fill(t.line(12, 4, 12, 18, 0.8), (220, 224, 230))
    return s.done(380)


@reg('he_warhead')
def _():
    s = Spr()
    t = s.t
    s.fill(t.poly(P((16, 2), (23, 12), (23, 28), (9, 28), (9, 12))), (110, 120, 86), metal=0.4)
    s.fill(t.box(9, 19, 23, 22), (226, 190, 60))
    s.fill(t.line(13, 6, 13, 26, 0.8), (150, 160, 120))
    return s.done(381)


def assembly(seed, core, shell):
    s = Spr()
    t = s.t
    s.fill(t.disc(16, 16, 12.5), shell, metal=0.7)
    for a in np.linspace(0, 2 * np.pi, 13)[:-1]:  # lens segments / bolts
        s.fill(t.line(16 + np.cos(a) * 7, 16 + np.sin(a) * 7, 16 + np.cos(a) * 12, 16 + np.sin(a) * 12, 0.7), np.array(shell) * 0.7)
    s.fill(t.disc(16, 16, 6.8), (60, 62, 66))
    s.fill(t.disc(16, 16, 4.6), core, emit=0.5)
    for a in np.linspace(0, 2 * np.pi, 7)[:-1]:
        s.fill(t.disc(16 + np.cos(a) * 10.5, 16 + np.sin(a) * 10.5, 0.9), (200, 200, 204), h=0.8)
    return s.done(seed, bevel=3)


@reg('implosion_assembly')
def _():
    return assembly(382, (120, 130, 170), (176, 150, 96))


@reg('gun_type_assembly')
def _():
    s = Spr()
    t = s.t
    s.fill(t.line(5, 27, 27, 5, 7.5), (96, 102, 108), metal=0.8)
    s.fill(t.line(6, 26, 12, 20, 7.5), (176, 150, 96))  # propellant breech
    s.fill(t.disc(21, 11, 3.6), (110, 220, 80), emit=0.6)  # target ring
    s.fill(t.line(8, 21, 23, 6, 0.8), (200, 206, 212))
    return s.done(383, bevel=2.5)


@reg('geiger_counter')
def _():
    s = Spr()
    t = s.t
    s.fill(t.box(6, 10, 22, 28), (226, 186, 40), metal=0.3)
    s.fill(t.box(8, 12, 20, 19), (24, 24, 24))
    s.fill(t.box(9, 13, 19, 18), (226, 222, 200), emit=0.8)
    s.fill(t.line(14, 18, 17.5, 14, 0.8), (200, 30, 30), emit=0.8)
    s.fill(t.disc(10, 24, 1.6) + t.disc(16, 24, 1.6), (40, 40, 40))
    s.fill(t.line(22, 14, 27, 6, 3.0), (60, 60, 64), metal=0.8)  # probe
    s.fill(t.line(14, 10, 22, 6, 1.0), (30, 30, 30))
    return s.done(384)


@reg('rad_x')
def _():
    s = Spr()
    t = s.t
    s.fill(t.box(9, 9, 23, 28), (232, 120, 30), h=0.4)
    s.fill(t.box(8, 4, 24, 9), (236, 236, 232), h=0.8)
    s.fill(t.box(11, 14, 21, 22), (240, 236, 220))
    s.fill(t.box(15, 15, 17, 21) + t.box(13, 17, 19, 19), (200, 40, 40))
    s.fill(t.line(11, 11, 11, 26, 0.8), (255, 170, 90))
    return s.done(385)


@reg('radaway')
def _():
    s = Spr()
    t = s.t
    s.fill(t.poly(P((8, 5), (24, 5), (25, 22), (16, 25), (7, 22))), (196, 110, 70), h=0.6)  # IV bag
    s.fill(t.box(11, 9, 21, 18), (240, 232, 220))
    trefoil(t, 16, 13.5, 0.7, 3.6, (200, 40, 30))
    s.fill(t.line(16, 25, 16, 30, 1.4), (210, 210, 214))
    s.fill(t.line(10, 7, 10, 20, 0.8), (240, 170, 140))
    return s.done(386)


@reg('pistol_ammo')
def _():
    s = Spr()
    t = s.t
    for i, x in enumerate((9, 16, 23)):
        s.fill(t.box(x - 2.5, 12, x + 2.5, 27), (200, 160, 70), metal=0.9)
        s.fill(t.poly(P((x - 2.5, 12), (x + 2.5, 12), (x + 1.5, 7), (x, 5), (x - 1.5, 7))), (176, 110, 70), metal=0.9)
        s.fill(t.box(x - 2.8, 25, x + 2.8, 27), (170, 130, 56))
        s.fill(t.line(x - 1.2, 13, x - 1.2, 24, 0.7), (250, 220, 140))
    return s.done(387)


@reg('link')
def _():
    s = Spr()
    t = s.t
    s.fill(t.line(8, 24, 22, 10, 5), (70, 74, 80), metal=0.6)
    s.fill(t.disc(24, 8, 3.6), (40, 120, 200), emit=0.7)
    s.fill(t.box(11, 17, 15, 21), (220, 200, 60))
    s.fill(t.line(5, 27, 9, 23, 2), (40, 40, 44))
    return s.done(388)


@reg('strike_designator')
def _():
    s = Spr()
    t = s.t
    s.fill(t.poly(P((5, 20), (20, 10), (26, 13), (12, 24))), (60, 66, 60), metal=0.5)
    s.fill(t.box(9, 20, 13, 28), (44, 46, 44))
    s.fill(t.disc(24, 11, 3), (30, 30, 30))
    s.fill(t.disc(24, 11, 1.8), (230, 40, 40), emit=0.9)
    s.fill(t.line(26, 10, 30, 8, 0.8), (255, 60, 60), emit=1)
    return s.done(389)


# ------------------------------------------------------------------ missiles
def missile(seed, band, nose=(200, 204, 210), body=(214, 218, 222), extra=None):
    s = Spr()
    t = s.t
    s.fill(t.line(7, 25, 23, 9, 6.4), body, metal=0.6)
    s.fill(t.poly(P((21, 7.5), (24.5, 11), (29, 3))), nose, metal=0.6)
    s.fill(t.line(19, 13, 22.5, 9.5, 6.4), band)
    for f in (P((4, 22), (10, 24), (6, 28)), P((10, 28), (8, 22), (4, 26))):  # fins
        s.fill(t.poly(f), np.array(body) * 0.7, metal=0.5)
    s.fill(t.poly(P((3, 23), (9, 23), (9, 29), (3, 29))) * 0.0, (0, 0, 0))
    s.fill(t.line(9, 20, 19, 10, 0.9), (250, 252, 255))
    s.fill(t.disc(5.5, 26.5, 1.8), (255, 160, 60), emit=0.6)  # nozzle glow
    if extra:
        extra(s, t)
    return s.done(seed, bevel=2.0)


@reg('missile')
def _():
    return missile(390, (60, 66, 60))


@reg('nuclear_missile')
def _():
    def ex(s, t):
        trefoil(t, 14, 18, 0.5, 2.6, (24, 24, 24))
    return missile(391, (230, 186, 30), extra=ex)


@reg('tactical_nuke')
def _():
    return missile(392, (230, 186, 30), body=(110, 120, 90))


@reg('incendiary_missile')
def _():
    return missile(393, (220, 90, 30))


@reg('cluster_missile')
def _():
    return missile(394, (60, 120, 200))


@reg('thermobaric_missile')
def _():
    return missile(395, (190, 40, 40), body=(80, 84, 88))


@reg('smoke_missile')
def _():
    return missile(396, (210, 210, 214), body=(120, 160, 110))


@reg('bunker_buster')
def _():
    return missile(397, (90, 90, 96), nose=(60, 62, 66), body=(150, 150, 154))


# ------------------------------------------------------------------ block-like icons
def icon_door(seed, kind):
    s = Spr()
    t = s.t
    if kind == 'vault':
        s.fill(t.disc(16, 16, 13.5), (110, 116, 122), metal=0.8)
        for a in np.linspace(0, 2 * np.pi, 13)[:-1]:
            s.fill(t.disc(16 + np.cos(a) * 13.5, 16 + np.sin(a) * 13.5, 2.0), (96, 100, 106), metal=0.8)
        s.fill(t.ring(16, 16, 9, 10.5), (226, 186, 40))
        s.fill(t.disc(16, 16, 5), (70, 74, 80), h=1)
        for a in np.linspace(0, np.pi, 4)[:-1]:
            s.fill(t.line(16 - np.cos(a) * 4.5, 16 - np.sin(a) * 4.5, 16 + np.cos(a) * 4.5, 16 + np.sin(a) * 4.5, 1.2), (180, 40, 40))
    elif kind == 'sliding':
        s.fill(t.box(4, 3, 28, 29), (60, 64, 70))
        s.fill(t.box(6, 5, 15.6, 29), (116, 122, 128), metal=0.7)
        s.fill(t.box(16.4, 5, 26, 29), (116, 122, 128), metal=0.7)
        s.t.hazard(t.box(6, 5, 26, 9), 3)
    elif kind == 'hatch':
        s.fill(t.box(4, 4, 28, 28), (90, 94, 88))
        s.fill(t.disc(16, 16, 10), (120, 126, 118), metal=0.6, h=1)
        s.fill(t.ring(16, 16, 4, 5.4), (180, 40, 40))
        s.t.hazard(t.box(4, 4, 28, 28) - t.box(6, 6, 26, 26), 3)
    elif kind == 'silo':
        s.fill(t.box(2, 8, 30, 24), (104, 110, 100), metal=0.5)
        s.fill(t.line(16, 8, 16, 24, 1.0), (40, 40, 40))
        s.t.hazard(t.box(2, 14, 30, 18), 3)
    elif kind == 'bunker_door':
        s.fill(t.box(9, 2, 23, 30), (96, 104, 92), metal=0.4)
        s.fill(t.box(12, 5, 20, 11), (26, 30, 32))
        s.fill(t.box(20, 15, 22, 19), (40, 40, 40))
        s.t.hazard(t.box(9, 26, 23, 30), 3)
    elif kind == 'bunker_hatch':
        s.fill(t.poly(P((3, 18), (16, 11), (29, 18), (16, 25))), (96, 104, 92), metal=0.4)
        s.fill(t.ring(16, 18, 2.5, 3.8) * t.poly(P((3, 18), (16, 11), (29, 18), (16, 25))), (40, 40, 40))
    return s.done(seed, bevel=2.0)


for i, (k, kind) in enumerate((('vault_door', 'vault'), ('sliding_blast_door', 'sliding'), ('bunker_hatch', 'hatch'),
                                ('silo_blast_door', 'silo'), ('bunker_door', 'bunker_door'))):
    R[k] = (lambda kind=kind, i=i: (lambda: icon_door(400 + i, kind)))()


@reg('cargo_elevator')
def _():
    s = Spr()
    t = s.t
    s.fill(t.box(5, 3, 27, 29), (70, 74, 80), metal=0.6)
    s.fill(t.box(8, 6, 24, 26), (130, 136, 142), metal=0.6)
    s.t.hazard(t.box(8, 22, 24, 26), 3)
    s.fill(t.poly(P((16, 8), (20, 13), (12, 13))), (60, 230, 90), emit=0.8)
    s.fill(t.poly(P((16, 20), (20, 15), (12, 15))), (230, 60, 50), emit=0.8)
    return s.done(410)


@reg('launch_pad')
def _():
    s = Spr()
    t = s.t
    m = t.poly(P((2, 18), (16, 10), (30, 18), (16, 26)))
    s.fill(m, (156, 156, 150))
    s.t.hazard(m - t.poly(P((5, 18), (16, 12), (27, 18), (16, 24))), 2.5)
    s.fill(t.poly(P((10, 18), (16, 15), (22, 18), (16, 21))), (50, 52, 56))
    s.fill(t.poly(P((2, 18), (16, 26), (16, 29), (2, 21))), (110, 110, 106))
    s.fill(t.poly(P((16, 26), (30, 18), (30, 21), (16, 29))), (90, 90, 86))
    return s.done(411)


@reg('strike_control')
def _():
    s = Spr()
    t = s.t
    s.fill(t.box(2, 15, 30, 27), (88, 92, 98), metal=0.4)
    s.t.hazard(t.box(2, 24, 30, 27), 2.5)
    for i, x in enumerate((3, 12, 21)):
        s.fill(t.poly(P((x, 15), (x + 8, 15), (x + 9, 5), (x + 1, 5))), (40, 42, 46))
        s.fill(t.poly(P((x + 1.2, 13.5), (x + 6.8, 13.5), (x + 7.6, 6.5), (x + 2, 6.5))), [(220, 220, 200), (40, 170, 80), (40, 170, 80)][i], emit=0.8)
    s.fill(t.disc(16, 19.5, 1.8), (200, 30, 30))
    return s.done(412)


# ------------------------------------------------------------------ hazmat suit (items and armour layers)
HZ = (226, 186, 36)
HZD = (176, 140, 24)
RUB = (40, 42, 44)


@reg('hazmat_helmet')
def _():
    s = Spr()
    t = s.t
    s.fill(t.poly(P((7, 26), (5, 14), (9, 6), (16, 4), (23, 6), (27, 14), (25, 26))), HZ)
    s.fill(t.poly(P((9, 11), (23, 11), (22, 19), (10, 19))), (90, 150, 190), emit=0.3)
    s.fill(t.line(11, 12.5, 15, 12.5, 1.0), (220, 240, 255))
    s.fill(t.disc(16, 23, 3.6), RUB, h=1)  # respirator
    s.fill(t.disc(10, 23, 2.2) + t.disc(22, 23, 2.2), (60, 62, 64), h=0.8)
    return s.done(420)


@reg('hazmat_suit')
def _():
    s = Spr()
    t = s.t
    s.fill(t.poly(P((9, 4), (23, 4), (29, 9), (27, 18), (24, 16), (24, 29), (8, 29), (8, 16), (5, 18), (3, 9))), HZ)
    s.fill(t.box(4, 14, 7, 19) + t.box(25, 14, 28, 19), RUB)  # gloves
    s.fill(t.line(16, 6, 16, 28, 1.0), HZD)  # zip
    s.fill(t.box(10, 9, 15, 13), (240, 240, 236))
    trefoil(t, 12.5, 11, 0.4, 1.9, (30, 30, 30))
    s.fill(t.box(8, 25, 24, 27), HZD)
    return s.done(421)


@reg('hazmat_leggings')
def _():
    s = Spr()
    t = s.t
    s.fill(t.poly(P((8, 4), (24, 4), (25, 28), (18, 28), (16, 12), (14, 28), (7, 28))), HZ)
    s.fill(t.box(8, 4, 24, 7), HZD)
    s.fill(t.box(7, 24, 14, 28) + t.box(18, 24, 25, 28), (60, 62, 64))
    return s.done(422)


@reg('hazmat_boots')
def _():
    s = Spr()
    t = s.t
    for x in (6, 18):
        s.fill(t.poly(P((x, 10), (x + 7, 10), (x + 7, 22), (x + 10, 24), (x + 10, 28), (x, 28))), RUB)
        s.fill(t.box(x, 10, x + 7, 14), HZ)
        s.fill(t.box(x, 26, x + 10, 28), (24, 24, 24))
    return s.done(423)


def hazmat_layers():
    """Armour textures at 2x vanilla (128x64), laid out on the vanilla 64x32 armour UV map."""
    S = 2
    L1 = Image.new('RGBA', (64 * S, 32 * S), (0, 0, 0, 0))
    L2 = Image.new('RGBA', (64 * S, 32 * S), (0, 0, 0, 0))

    def suit_tex(w, h, seed, base=HZ):
        t = Tex(base, n=max(w, h) * S)
        t.grain(seed, 7, 8, 3)
        # rubberised fabric: soft folds
        t.h += tl.pnoise(seed + 1, 3, t.n, 2) * 1.2
        return t

    def put(img, ox, oy, w, h, d, faces):
        """Fill a box's UV unwrap (vanilla layout) with face images from faces(name, fw, fh)."""
        lay = {'top': (ox + d, oy, w, d), 'bottom': (ox + d + w, oy, w, d), 'right': (ox, oy + d, d, h),
               'front': (ox + d, oy + d, w, h), 'left': (ox + d + w, oy + d, d, h), 'back': (ox + d + w + d, oy + d, w, h)}
        for name, (x, y, fw, fh) in lay.items():
            f = faces(name, fw, fh)
            if f is not None:
                img.paste(f, (x * S, y * S), f)

    def face(seed, fw, fh, draw=None, base=HZ):
        t = Tex(base, n=max(fw, fh) * S)
        t.grain(seed, 7, 8, 3)
        t.h += tl.pnoise(seed + 1, 3, t.n, 2) * 1.0
        if draw:
            draw(t, fw * S, fh * S)
        img = t.image(wrap=False, strength=0.8, ao=0.3, spec=0.1)
        return img.crop((0, 0, fw * S, fh * S))

    # helmet (head 8x8x8 at 0,0): hood with a big visor and a respirator
    def helmet(name, fw, fh):
        def dr(t, W, H):
            t.panel(0.5, 0.5, W - 0.5, H - 0.5, 0.6, 1.5, seam=False)
            if name == 'front':
                t.paint(t.box(2, 3, W - 2, 10), (70, 120, 160))
                t.emit = t.box(2, 3, W - 2, 10) * 0.3
                t.lift(t.box(2, 3, W - 2, 10, 1), 0.6)
                t.paint(t.line(3.5, 4.5, 7, 4.5, 1.0), (220, 240, 255))
                t.paint(t.disc(W / 2, 12.5, 3), RUB)
                t.lift(t.disc(W / 2, 12.5, 3, 1.5), 1.6)
                for cx in (3.2, W - 3.2):
                    t.paint(t.disc(cx, 13, 2.2), (60, 62, 64))
                    t.lift(t.disc(cx, 13, 2.2, 1), 1.2)
            if name in ('left', 'right'):
                t.paint(t.disc(W / 2, H / 2 + 2, 2.4), HZD)
            if name == 'back':
                t.paint(t.box(3, 5, W - 3, 11), (240, 240, 236))
                trefoil(t, W / 2, 8, 0.6, 2.8, (30, 30, 30))
        return face(430 + sum(map(ord, name)) % 50, fw, fh, dr)

    put(L1, 0, 0, 8, 8, 8, helmet)

    # chestplate (body 8x12x4 at 16,16 and arms 4x12x4 at 40,16)
    def body(name, fw, fh):
        def dr(t, W, H):
            if name == 'front':
                t.paint(t.line(W / 2, 0, W / 2, H, 1.2), HZD)
                t.lift(t.line(W / 2, 0, W / 2, H, 1.2), 0.6)
                t.paint(t.box(2, 4, 7, 9), (240, 240, 236))
                trefoil(t, 4.5, 6.5, 0.4, 2.0, (30, 30, 30))
            if name in ('front', 'back', 'left', 'right'):
                t.paint(t.box(0, H - 5, W, H - 3), HZD)  # belt
            if name == 'back':
                t.paint(t.box(3, 3, W - 3, 12), (70, 74, 70))  # air tank
                t.lift(t.box(3, 3, W - 3, 12, 2), 1.4)
        return face(440 + sum(map(ord, name)) % 50, fw, fh, dr)

    put(L1, 16, 16, 8, 12, 4, body)

    def arm(name, fw, fh):
        def dr(t, W, H):
            t.paint(t.box(0, H - 8, W, H), RUB)  # rubber gloves
            t.paint(t.box(0, H - 9, W, H - 8), HZD)
        return face(450 + sum(map(ord, name)) % 50, fw, fh, dr)

    put(L1, 40, 16, 4, 12, 4, arm)

    # boots (leg 4x12x4 at 0,16 in layer 1): rubber boots on the lower third
    def boots(name, fw, fh):
        if name == 'top':
            return None
        def dr(t, W, H):
            t.paint(t.box(0, 0, W, H), RUB)
            t.paint(t.box(0, H - 2, W, H), (20, 20, 22))
            t.paint(t.box(0, 0, W, 2), HZD)
        img = face(460 + sum(map(ord, name)) % 50, fw, fh, dr, base=RUB)
        if name in ('front', 'back', 'left', 'right'):
            a = np.asarray(img).copy()
            a[: int(fh * S * 0.55), :, 3] = 0  # only the lower part of the leg
            img = Image.fromarray(a, 'RGBA')
        return img

    put(L1, 0, 16, 4, 12, 4, boots)

    # leggings (layer 2): waist on the body box, legs on the leg box
    def waist(name, fw, fh):
        if name == 'top':
            return None
        def dr(t, W, H):
            t.paint(t.box(0, H - 8, W, H - 6), HZD)
        img = face(470 + sum(map(ord, name)) % 50, fw, fh, dr)
        if name in ('front', 'back', 'left', 'right'):
            a = np.asarray(img).copy()
            a[: int(fh * S * 0.55), :, 3] = 0
            img = Image.fromarray(a, 'RGBA')
        return img

    put(L2, 16, 16, 8, 12, 4, waist)

    def legs(name, fw, fh):
        def dr(t, W, H):
            t.paint(t.box(0, H * 0.45, W, H * 0.45 + 1.5), HZD)  # knee pads
            t.lift(t.box(0.5, H * 0.38, W - 0.5, H * 0.52, 1), 0.8)
        return face(480 + sum(map(ord, name)) % 50, fw, fh, dr)

    put(L2, 0, 16, 4, 12, 4, legs)
    return L1, L2
