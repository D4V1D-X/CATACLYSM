"""HD (32x) textures for the large reactor (casing, glass, fuel assembly, controller) and the Field Manual item."""
import numpy as np
import texlib as tl
from texlib import Tex
from hd_blocks1 import steel_base, trefoil, YEL
from hd_blocks2 import LEAD
from hd_items import Spr, P

R = {}      # block textures
ITEMS = {}  # item sprites


def reg(name, table=R):
    def d(f):
        table[name] = f
        return f
    return d


CASE = (88, 94, 104)


@reg('reactor_casing')
def _(s=600):
    t = steel_base(s, CASE)
    t.panel(0.5, 0.5, 31.5, 31.5, 1.2, 1.8)
    # four heavy plates with a cross seam, bolted at the corners
    for (x0, y0) in ((2, 2), (16.5, 2), (2, 16.5), (16.5, 16.5)):
        t.panel(x0, y0, x0 + 13.5, y0 + 13.5, 0.5, 1.2)
        for (bx, by) in ((x0 + 2, y0 + 2), (x0 + 11.5, y0 + 2), (x0 + 2, y0 + 11.5), (x0 + 11.5, y0 + 11.5)):
            t.bolt(bx, by, 1.1)
    # lead-grey liner stripe and a little trefoil stencil
    t.paint(t.box(7, 7, 25, 25) - t.box(8, 8, 24, 24), LEAD, 0.6)
    t.scratches(s, 5)
    t.grime(s, 0.18)
    return t


@reg('reactor_glass')
def _(s=601):
    t = steel_base(s, CASE)
    frame = t.box(0, 0, 32, 32) - t.box(3, 3, 29, 29)
    t.panel(0.5, 0.5, 31.5, 31.5, 1.0, 1.4)
    for (x, y) in ((1.6, 1.6), (30.4, 1.6), (1.6, 30.4), (30.4, 30.4), (16, 1.6), (16, 30.4), (1.6, 16), (30.4, 16)):
        t.bolt(x, y, 0.9)
    pane = t.box(3, 3, 29, 29)
    # thick leaded glass: faint blue-grey tint, a couple of soft reflections, almost clear
    t.paint(pane, (150, 190, 210))
    streak = np.clip(1 - np.abs((t.xx + t.yy) - 20) / 2.2, 0, 1) + 0.6 * np.clip(1 - np.abs((t.xx + t.yy) - 27) / 1.2, 0, 1)
    t.paint(streak * pane, (235, 245, 255), 0.8)
    t.h = t.h * (1 - pane)
    t.metal = t.metal * (1 - pane)
    t.alpha = np.clip(frame + pane * (0.16 + 0.45 * streak), 0, 1)
    return t


@reg('fuel_assembly')
def _(s=602):
    """The assembly's top and bottom grid plates and corner posts."""
    t = steel_base(s, (150, 156, 162))
    t.panel(0.5, 0.5, 31.5, 31.5, 0.8, 1.2)
    for j in range(3):
        for i in range(3):
            cx, cy = 5 + i * 10 + 1, 5 + j * 10 + 1
            t.paint(t.disc(cx, cy, 2.6), (40, 44, 50))
            t.lift(t.disc(cx, cy, 2.6, 0.8), -1.2)
            t.lift(t.ring(cx, cy, 2.6, 3.4), 0.5)
    t.grime(s, 0.1)
    return t


def rod(seed, glow):
    t = Tex((176, 180, 176) if not glow else (200, 235, 255))
    t.brushed(seed, 6, vertical=True)
    t.h += np.cos((t.xx - 16) / 16 * np.pi) * 1.5
    if glow:
        c = np.clip(1 - np.abs(t.xx - 16) / 16, 0, 1)
        col = np.stack([80 + 150 * c, 170 + 80 * c, 255 * np.ones_like(c)], -1)
        t.a = col
        t.emit = np.ones_like(c)
    for y in (3, 29):  # spacer-grid bands
        t.paint(t.box(0, y - 1.5, 32, y + 1.5), (120, 124, 130) if not glow else (150, 200, 255))
        t.lift(t.box(0, y - 1.5, 32, y + 1.5), 0.6)
    t.metal = np.ones_like(t.h) * (0.6 if not glow else 0)
    return t


@reg('fuel_rod')
def _(s=603):
    return rod(s, False)


@reg('fuel_rod_glow')
def _(s=604):
    return rod(s, True)


def controller(seed, on):
    t = steel_base(seed, CASE)
    t.panel(0.5, 0.5, 31.5, 31.5, 1.2, 1.8)
    t.panel(3, 3, 29, 29, 0.5, 1.0)
    # screen
    scr = t.box(6, 5, 26, 16)
    t.paint(scr, (10, 14, 20))
    t.lift(t.box(6, 5, 26, 16, 1), -1.4)
    if on:
        # core map: 3x3 assemblies glowing blue, a power trace underneath
        for j in range(3):
            for i in range(3):
                t.glow(t.box(9 + i * 5, 6.5 + j * 2.8, 12 + i * 5, 8.6 + j * 2.8), (70, 150, 255))
        t.glow(t.line(7, 15, 25, 15, 0.6), (60, 230, 120), 0.9)
    else:
        for j in range(3):
            for i in range(3):
                t.paint(t.box(9 + i * 5, 6.5 + j * 2.8, 12 + i * 5, 8.6 + j * 2.8), (26, 32, 40))
    # rod drive buttons and the SCRAM mushroom
    for x in (8, 13):
        t.paint(t.box(x, 19, x + 3, 22), (150, 154, 160))
        t.lift(t.box(x, 19, x + 3, 22, 0.6), 0.8)
    t.paint(t.disc(22, 21.5, 2.8), (200, 30, 26))
    t.lift(t.disc(22, 21.5, 2.8, 1.2), 1.6)
    t.paint(t.ring(22, 21.5, 2.8, 3.8), YEL)
    # status lamps
    for i, (x, c_on) in enumerate(((8, (60, 230, 90)), (13, (90, 160, 255)))):
        m = t.disc(x + 1.5, 25.5, 1.2)
        if on:
            t.glow(m, c_on)
        else:
            t.paint(m, (36, 44, 40))
    trefoil(t, 22, 26.5, 0.4, 1.8, YEL)
    t.hazard(t.box(0.5, 29.5, 31.5, 31.5), 3)
    t.grime(seed, 0.12)
    return t


@reg('large_reactor_front')
def _(s=605):
    return controller(s, False)


@reg('large_reactor_front_on')
def _(s=605):
    return controller(s, True)


@reg('field_manual', ITEMS)
def _():
    s = Spr()
    t = s.t
    s.fill(t.box(7, 4, 26, 29), (232, 228, 214))                         # page block
    s.fill(t.box(6, 3, 25, 28), (56, 70, 44), h=0.5)                     # olive cover
    s.fill(t.box(6, 3, 9, 28), (40, 50, 32))                             # spine
    s.fill(t.box(11, 7, 23, 9), (220, 190, 60))                          # title bar
    s.fill(t.box(11, 23, 23, 24.2), (220, 190, 60))
    s.fill(t.disc(17, 16, 5.2), (226, 186, 40))                          # radiation badge
    c = np.hypot(t.xx - 17, t.yy - 16)
    ang = np.arctan2(t.yy - 16, t.xx - 17)
    blades = ((np.cos(3 * (ang + np.pi / 2)) > 0.5) & (c > 1.6) & (c < 4.6)) | (c < 1.0)
    s.fill(blades.astype(float), (24, 22, 20))
    s.fill(t.line(14, 27.5, 14, 31, 1.2), (190, 40, 36))                 # bookmark ribbon
    return s.done(606)
