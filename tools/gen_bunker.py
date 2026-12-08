#!/usr/bin/env python3
"""Generates the bunker block set: textures, blockstates, models, loot tables, recipes, tags, lang and the Java
registration class. Run from the repo root: python3 tools/gen_bunker.py"""
import json, math, os, random
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "src/main/resources")
A = os.path.join(RES, "assets/cataclysmx")
D = os.path.join(RES, "data/cataclysmx")
MC = os.path.join(RES, "data/minecraft")
NS = "cataclysmx"
TEX = os.path.join(A, "textures/block")
ITEX = os.path.join(A, "textures/item")


def wjson(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)


# ------------------------------------------------------------------ textures

def clamp(v):
    return max(0, min(255, int(v)))


def img(w=16, h=16):
    return Image.new("RGBA", (w, h), (0, 0, 0, 0))


def noise_fill(im, col, amp, seed, speck=0.0, speck_col=None):
    r = random.Random(seed)
    w, h = im.size
    for y in range(h):
        for x in range(w):
            n = r.uniform(-amp, amp)
            c = (clamp(col[0] + n), clamp(col[1] + n), clamp(col[2] + n), 255)
            if speck and r.random() < speck:
                c = speck_col + (255,) if speck_col else (clamp(col[0] - 35), clamp(col[1] - 35), clamp(col[2] - 35), 255)
            im.putpixel((x, y), c)
    return im


def shade(im, x, y, k):
    if 0 <= x < im.size[0] and 0 <= y < im.size[1]:
        c = im.getpixel((x, y))
        im.putpixel((x, y), (clamp(c[0] * k), clamp(c[1] * k), clamp(c[2] * k), c[3]))


def put(im, x, y, c):
    if 0 <= x < im.size[0] and 0 <= y < im.size[1]:
        im.putpixel((x, y), c if len(c) == 4 else c + (255,))


def border(im, k_hi=1.18, k_lo=0.72):
    w, h = im.size
    for i in range(w):
        shade(im, i, 0, k_hi)
        shade(im, i, h - 1, k_lo)
    for j in range(h):
        shade(im, 0, j, k_hi)
        shade(im, w - 1, j, k_lo)


def bolts(im, pts, col=(185, 188, 192)):
    for (x, y) in pts:
        put(im, x, y, col)
        shade(im, x + 1, y + 1, 0.6)


def concrete(seed=1, col=(150, 150, 145)):
    im = noise_fill(img(), col, 9, seed, 0.05)
    # formwork seam and tie holes
    for x in range(16):
        shade(im, x, 7, 0.9)
    for (x, y) in [(3, 3), (12, 3), (3, 11), (12, 11)]:
        put(im, x, y, (95, 95, 92))
    return im


def bricks(seed, col=(140, 140, 136), crack=False, moss=False):
    im = noise_fill(img(), col, 8, seed, 0.03)
    for y in range(16):
        row = y // 4
        if y % 4 == 3:
            for x in range(16):
                put(im, x, y, (92, 92, 90))
            continue
        off = 4 if row % 2 else 0
        for x in range(16):
            if (x + off) % 8 == 7:
                put(im, x, y, (92, 92, 90))
            elif y % 4 == 0:
                shade(im, x, y, 1.1)
    r = random.Random(seed + 9)
    if crack:
        x, y = 3, 0
        while y < 16:
            put(im, x, y, (60, 60, 58))
            put(im, x + 1, y, (100, 100, 98))
            x = max(1, min(14, x + r.choice([-1, 0, 1, 1])))
            y += 1
    if moss:
        for _ in range(26):
            x, y = r.randrange(16), r.randrange(16)
            if y % 4 == 3 or r.random() < 0.5:
                put(im, x, y, (r.randrange(60, 90), r.randrange(100, 130), r.randrange(45, 65)))
    return im


def tiles(seed, col=(160, 160, 156)):
    im = noise_fill(img(), col, 7, seed, 0.02)
    for i in range(16):
        for j in (0, 8):
            put(im, i, j, (105, 105, 102))
            put(im, j, i, (105, 105, 102))
    for i in range(16):
        for j in (1, 9):
            shade(im, i, j, 1.12)
            shade(im, j, i, 1.12)
    return im


def chiseled(seed):
    im = concrete(seed, (150, 150, 146))
    for i in range(2, 14):
        for j in (2, 13):
            put(im, i, j, (110, 110, 107))
            put(im, j, i, (110, 110, 107))
    for i in range(3, 13):
        for j in range(3, 13):
            shade(im, i, j, 0.88)
    # chevron
    for i in range(4):
        put(im, 5 + i, 9 - i, (175, 175, 170))
        put(im, 10 - i, 9 - i, (175, 175, 170))
    return im


def pillar_side(seed, col=(150, 150, 146)):
    im = noise_fill(img(), col, 7, seed, 0.03)
    for y in range(16):
        for x in (0, 1, 14, 15):
            shade(im, x, y, 0.82)
        shade(im, 2, y, 1.15)
        shade(im, 13, y, 0.78)
    return im


def pillar_top(seed, col=(150, 150, 146)):
    im = noise_fill(img(), col, 7, seed, 0.03)
    for i in range(16):
        for j in (0, 15):
            shade(im, i, j, 0.8)
            shade(im, j, i, 0.8)
    for i in range(3, 13):
        for j in (3, 12):
            shade(im, i, j, 0.85)
            shade(im, j, i, 0.85)
    return im


def warning_line(seed):
    im = concrete(seed)
    for y in range(6, 10):
        for x in range(16):
            put(im, x, y, (235, 185, 30) if ((x + y) // 2) % 2 == 0 else (30, 30, 30))
    return im


def steel(seed, col=(118, 124, 130), amp=6):
    im = noise_fill(img(), col, amp, seed)
    for y in range(16):
        k = 1.06 - y * 0.008
        for x in range(16):
            shade(im, x, y, k)
    border(im)
    return im


def riveted(seed):
    im = steel(seed)
    bolts(im, [(2, 2), (6, 2), (9, 2), (13, 2), (2, 13), (6, 13), (9, 13), (13, 13), (2, 6), (2, 9), (13, 6), (13, 9)])
    for x in range(16):
        shade(im, x, 7, 0.82)
        shade(im, x, 8, 1.1)
    return im


def rusty(seed):
    im = steel(seed, (112, 116, 120))
    r = random.Random(seed)
    for _ in range(5):
        cx, cy, rad = r.randrange(16), r.randrange(16), r.uniform(1.5, 4)
        for y in range(16):
            for x in range(16):
                d = math.hypot(x - cx, y - cy)
                if d < rad and r.random() < 0.9 - d / rad * 0.5:
                    put(im, x, y, (r.randrange(120, 160), r.randrange(60, 85), r.randrange(30, 45)))
    return im


def tread(seed):
    im = steel(seed, (132, 136, 140), 4)
    for y in range(0, 16, 4):
        for x in range(0, 16, 4):
            ox = 2 if (y // 4) % 2 else 0
            a, b = (x + ox) % 16, y
            put(im, a, b + 1, (180, 184, 188))
            put(im, (a + 1) % 16, b, (180, 184, 188))
            put(im, (a + 1) % 16, b + 2, (80, 84, 88))
            put(im, (a + 2) % 16, b + 1, (80, 84, 88))
    return im


def beam_side(seed):
    im = noise_fill(img(), (96, 100, 106), 5, seed)
    for y in range(16):
        for x in range(0, 3):
            put(im, x, y, (128, 132, 138))
        for x in range(13, 16):
            put(im, x, y, (128, 132, 138))
        shade(im, 3, y, 0.6)
        shade(im, 12, y, 0.6)
    bolts(im, [(1, 3), (1, 12), (14, 3), (14, 12)])
    return im


def beam_top(seed):
    im = img()
    for y in range(16):
        for x in range(16):
            fl = y < 3 or y > 12
            web = 6 <= x <= 9
            if fl or web:
                put(im, x, y, (128, 132, 138))
            else:
                put(im, x, y, (40, 42, 45))
    border(im)
    return im


def grate(seed, col=(110, 114, 118)):
    im = img()
    for y in range(16):
        for x in range(16):
            if x % 4 == 0 or y % 4 == 0:
                c = col if (x % 4 == 0) else (clamp(col[0] + 20), clamp(col[1] + 20), clamp(col[2] + 20))
                put(im, x, y, c)
    for i in range(16):
        put(im, i, 15, (80, 84, 88))
        put(im, 15, i, (80, 84, 88))
    return im


def bars(seed):
    im = img()
    for y in range(16):
        for x in (1, 5, 9, 13):
            put(im, x, y, (140, 144, 150))
            put(im, x + 1, y, (95, 99, 105))
    for x in range(16):
        for y in (2, 13):
            put(im, x, y, (125, 129, 135))
    return im


def bars_edge():
    im = img()
    for y in range(16):
        for x in range(7, 9):
            put(im, x, y, (120, 124, 130))
    return im


def ladder(seed):
    im = img()
    for y in range(16):
        for x in (2, 13):
            put(im, x, y, (140, 144, 150))
            put(im, x + 1, y, (95, 99, 105))
    for y in (2, 6, 10, 14):
        for x in range(3, 13):
            put(im, x, y, (128, 132, 138))
            put(im, x, y + 1, (80, 84, 90))
    return im


def pipes_side(seed):
    im = noise_fill(img(), (60, 62, 66), 3, seed)
    cols = [(150, 60, 50), (190, 160, 60), (120, 125, 132)]
    for k, cx in enumerate((3, 8, 13)):
        c = cols[k]
        for y in range(16):
            for dx in (-2, -1, 0, 1):
                kk = [0.7, 1.15, 1.0, 0.75][dx + 2]
                put(im, cx + dx, y, (clamp(c[0] * kk), clamp(c[1] * kk), clamp(c[2] * kk)))
        for y in (4, 12):
            for dx in (-2, -1, 0, 1):
                put(im, cx + dx, y, (170, 172, 176))
    return im


def pipes_top(seed):
    im = noise_fill(img(), (60, 62, 66), 3, seed)
    cols = [(150, 60, 50), (190, 160, 60), (120, 125, 132)]
    for k, cx in enumerate((3, 8, 13)):
        for y in range(16):
            for x in range(16):
                d = math.hypot(x - cx + 0.5, y - 8 + 0.5)
                if d < 2.4:
                    put(im, x, y, cols[k] if d > 1.2 else (25, 25, 25))
    return im


def vent(seed):
    im = steel(seed, (108, 112, 118))
    for y in range(3, 14, 2):
        for x in range(2, 14):
            put(im, x, y, (28, 30, 33))
            shade(im, x, y + 1, 1.2)
    return im


def lead(seed):
    im = steel(seed, (72, 75, 84), 4)
    for x in range(16):
        shade(im, x, 8, 0.7)
    for y in range(8):
        shade(im, 8, y, 0.7)
    for y in range(8, 16):
        shade(im, 4, y, 0.7)
    bolts(im, [(2, 2), (13, 2), (2, 13), (13, 13)], (120, 124, 134))
    return im


def door_tex(top, seed):
    im = steel(seed, (104, 110, 104), 5)
    for y in range(16):
        shade(im, 0, y, 0.7)
        shade(im, 15, y, 0.7)
    if top:
        for y in range(3, 9):
            for x in range(5, 11):
                put(im, x, y, (60, 80, 90) if (x + y) % 5 else (120, 150, 160))
        for x in range(4, 12):
            put(im, x, 2, (70, 72, 70))
            put(im, x, 9, (150, 154, 150))
        bolts(im, [(2, 2), (13, 2), (2, 13), (13, 13)])
    else:
        # wheel handle + hazard foot
        for a in range(0, 360, 20):
            put(im, int(11 + 2.4 * math.cos(math.radians(a))), int(4 + 2.4 * math.sin(math.radians(a))), (180, 60, 40))
        put(im, 11, 4, (200, 200, 200))
        for y in range(12, 16):
            for x in range(16):
                put(im, x, y, (235, 185, 30) if ((x + y) // 2) % 2 == 0 else (30, 30, 30))
        bolts(im, [(2, 2), (2, 9), (6, 2)])
    return im


def trapdoor_tex(seed):
    im = steel(seed, (110, 116, 120))
    for i in range(16):
        put(im, i, i, (150, 154, 158))
        put(im, 15 - i, i, (150, 154, 158))
    border(im, 1.25, 0.6)
    bolts(im, [(1, 1), (14, 1), (1, 14), (14, 14)])
    return im


def crate_side(seed):
    im = steel(seed, (95, 102, 92))
    for i in range(16):
        put(im, i, i, (130, 138, 126))
        put(im, 15 - i, i, (130, 138, 126))
    for i in range(16):
        for j in (0, 1, 14, 15):
            put(im, i, j, (70, 76, 68))
            put(im, j, i, (70, 76, 68))
    return im


def crate_top(seed):
    im = steel(seed, (95, 102, 92))
    for i in range(16):
        for j in (0, 1, 14, 15):
            put(im, i, j, (70, 76, 68))
            put(im, j, i, (70, 76, 68))
    for x in range(3, 13):
        put(im, x, 7, (60, 64, 58))
        put(im, x, 8, (130, 138, 126))
    return im


def lamp(seed, glow=(255, 236, 170), cage=(60, 62, 66)):
    im = img()
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            k = max(0.55, 1.0 - d / 14)
            put(im, x, y, (clamp(glow[0] * k), clamp(glow[1] * k), clamp(glow[2] * k)))
    for i in range(16):
        for j in (0, 15):
            put(im, i, j, cage)
            put(im, j, i, cage)
        for j in (5, 10):
            put(im, i, j, cage)
            put(im, j, i, cage)
    return im


def fluorescent(seed):
    im = noise_fill(img(), (200, 202, 205), 3, seed)
    for i in range(16):
        for j in (0, 15):
            put(im, i, j, (120, 122, 126))
            put(im, j, i, (120, 122, 126))
    for y in (4, 5, 10, 11):
        for x in range(2, 14):
            put(im, x, y, (255, 255, 250))
    return im


def blast_glass(seed):
    im = img()
    for y in range(16):
        for x in range(16):
            put(im, x, y, (170, 205, 215, 70))
    for i in range(16):
        for j in (0, 15):
            put(im, i, j, (110, 114, 120, 255))
            put(im, j, i, (110, 114, 120, 255))
    for i in range(16):
        put(im, i, 7, (140, 150, 160, 150))
        put(im, 7, i, (140, 150, 160, 150))
    for i in range(3, 6):
        put(im, i + 1, 13 - i, (235, 245, 250, 170))
    return im


def glass_edge():
    im = img()
    for y in range(16):
        for x in range(7, 9):
            put(im, x, y, (110, 114, 120))
    return im


def sandbags(seed):
    im = noise_fill(img(), (170, 150, 105), 8, seed)
    for y in range(16):
        row = y // 5
        off = 4 if row % 2 else 0
        if y % 5 == 4:
            for x in range(16):
                put(im, x, y, (110, 95, 65))
        else:
            for x in range(16):
                if (x + off) % 8 == 7:
                    put(im, x, y, (125, 108, 75))
                if y % 5 == 0:
                    shade(im, x, y, 1.12)
    return im


def barbed(seed):
    im = img()
    for x in range(16):
        y = int(7.5 + 5.5 * math.sin(x * 0.75))
        put(im, x, y, (150, 152, 156))
        y2 = int(7.5 + 5.5 * math.sin(x * 0.75 + 3.14))
        put(im, x, y2, (120, 122, 126))
    for x in range(1, 16, 4):
        for d in (-1, 1):
            put(im, x + d, 7 + d, (170, 172, 176))
            put(im, x - d, 7 + d, (170, 172, 176))
        put(im, x, 7, (90, 92, 96))
    return im


def tank_trap(seed):
    im = img()
    for i in range(16):
        for w in (0, 1):
            put(im, min(15, i + w), i, (70, 72, 76))
            put(im, max(0, 15 - i - w), i, (60, 62, 66))
    for x in range(16):
        put(im, x, 15, (55, 57, 60))
        put(im, x, 14, (75, 78, 82))
    return im


def sign_radiation():
    im = noise_fill(img(), (235, 195, 35), 4, 7)
    border(im, 0.8, 0.6)
    cx, cy = 7.5, 7.5
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - cx, y - cy)
            a = (math.degrees(math.atan2(y - cy, x - cx)) + 360 + 90) % 120
            if d < 1.6 or (2.6 < d < 6.2 and a < 60):
                put(im, x, y, (25, 25, 25))
    return im


def sign_danger():
    im = noise_fill(img(), (235, 235, 230), 4, 8)
    for x in range(16):
        for y in range(0, 5):
            put(im, x, y, (190, 30, 30))
    border(im, 0.85, 0.6)
    for y in range(6, 12):
        put(im, 7, y, (25, 25, 25))
        put(im, 8, y, (25, 25, 25))
    put(im, 7, 13, (25, 25, 25))
    put(im, 8, 13, (25, 25, 25))
    return im


def sign_exit():
    im = noise_fill(img(), (30, 150, 70), 4, 9)
    border(im, 1.1, 0.6)
    for x in range(3, 12):
        put(im, x, 8, (240, 255, 240))
    for d in range(4):
        put(im, 11 - d, 8 - d, (240, 255, 240))
        put(im, 11 - d, 8 + d, (240, 255, 240))
    return im


def rack_front(seed):
    im = noise_fill(img(), (35, 37, 40), 3, seed)
    for y in range(1, 16, 3):
        for x in range(1, 15):
            put(im, x, y, (60, 63, 68))
        put(im, 12, y + 1, (60, 230, 90) if y % 2 else (240, 170, 40))
        put(im, 13, y + 1, (60, 230, 90))
    border(im, 1.3, 0.8)
    return im


def rack_side(seed):
    im = noise_fill(img(), (45, 47, 51), 3, seed)
    for y in range(2, 14, 2):
        for x in range(3, 13):
            put(im, x, y, (25, 26, 28))
    border(im, 1.3, 0.8)
    return im


def panel_front(seed):
    im = steel(seed, (120, 126, 120))
    for y in range(2, 7):
        for x in range(2, 14):
            put(im, x, y, (20, 60, 40) if (x + y) % 3 else (60, 200, 120))
    cols = [(220, 40, 40), (240, 200, 40), (40, 160, 220), (60, 210, 90)]
    for i, x in enumerate((3, 6, 9, 12)):
        put(im, x, 10, cols[i])
        put(im, x + 1, 10, cols[i])
        shade(im, x, 11, 0.6)
    for x in range(3, 13):
        put(im, x, 13, (70, 72, 70))
    return im


def ammo_front(seed):
    im = noise_fill(img(), (85, 98, 60), 6, seed)
    for y in (0, 15):
        for x in range(16):
            put(im, x, y, (60, 70, 42))
    for x in range(3, 13):
        put(im, x, 7, (220, 200, 60))
    for x in (4, 11):
        put(im, x, 3, (150, 150, 150))
        put(im, x, 4, (100, 100, 100))
    return im


def ammo_side(seed):
    im = noise_fill(img(), (85, 98, 60), 6, seed)
    for y in (0, 5, 10, 15):
        for x in range(16):
            put(im, x, y, (60, 70, 42))
    return im


def rubber(seed):
    im = noise_fill(img(), (52, 52, 55), 3, seed)
    for y in range(1, 16, 4):
        for x in range(1, 16, 4):
            put(im, x, y, (72, 72, 76))
            put(im, x + 1, y + 1, (36, 36, 38))
    return im


def insulation(seed):
    im = noise_fill(img(), (222, 218, 205), 5, seed)
    for i in range(16):
        for j in (0, 8):
            shade(im, i, j, 0.85)
            shade(im, j, i, 0.85)
    for (x, y) in [(4, 4), (12, 4), (4, 12), (12, 12)]:
        shade(im, x, y, 0.75)
    return im


def green_concrete(seed):
    im = noise_fill(img(), (88, 98, 74), 7, seed, 0.03)
    for x in range(16):
        shade(im, x, 12, 0.85)
        put(im, x, 13, (60, 66, 50))
    return im


def item_icon_door():
    im = img()
    d = door_tex(True, 3).resize((8, 8))
    d2 = door_tex(False, 4).resize((8, 8))
    im.paste(d, (4, 0))
    im.paste(d2, (4, 8))
    return im


def leaf_tex(seed):
    """Top of one leaf of the big silo door: 32 x 64 (3.5 x 7 blocks), hazard stripes along the meeting edge."""
    w, h = 32, 64
    im = noise_fill(img(w, h), (108, 114, 118), 5, seed)
    for y in range(h):
        for x in range(w):
            if y % 18 == 0 or x % 16 == 0:
                shade(im, x, y, 0.75)
            elif y % 18 == 1 or x % 16 == 1:
                shade(im, x, y, 1.12)
    for y in range(h):
        for x in range(w - 6, w):
            put(im, x, y, (235, 185, 30) if ((x + y) // 4) % 2 == 0 else (28, 28, 28))
        shade(im, w - 7, y, 0.6)
    r = random.Random(seed)
    for y in range(4, h, 9):
        for x in (3, 13, 19):
            put(im, x, y, (170, 174, 178))
            shade(im, x + 1, y + 1, 0.6)
    # stencil arrow
    for i in range(6):
        put(im, 9 + i, 32 - i, (225, 225, 220))
        put(im, 9 + i, 32 + i, (225, 225, 220))
    border(im, 1.2, 0.65)
    return im


def leaf_under(seed):
    """Underside of a blast door leaf: a grid of stiffening girders over dark plate, 32 x 64."""
    w, h = 32, 64
    im = noise_fill(img(w, h), (70, 74, 78), 4, seed)
    for y in range(h):
        for x in range(w):
            if x % 8 in (0, 1) or y % 8 in (0, 1):
                put(im, x, y, (112, 117, 122) if (x % 8 == 0 or y % 8 == 0) else (88, 92, 97))
    for y in range(4, h, 8):
        for x in range(4, w, 8):
            put(im, x, y, (150, 154, 158))
    # hydraulic ram mounts near the hinge
    for y in (14, 15, 16, 46, 47, 48):
        for x in range(1, 6):
            put(im, x, y, (190, 160, 40))
    border(im, 1.2, 0.6)
    return im


def rail_side(seed):
    im = noise_fill(img(), (90, 94, 100), 4, seed)
    for y in range(16):
        for x in range(5, 11):
            put(im, x, y, (150, 154, 160) if x in (5, 10) else (125, 129, 135))
        for x in (0, 1, 14, 15):
            put(im, x, y, (235, 185, 30) if ((x + y) // 2) % 2 == 0 else (28, 28, 28))
    return im


def call_panel(seed):
    im = steel(seed, (130, 134, 138))
    for y in range(3, 7):
        for x in range(5, 11):
            d = math.hypot(x - 7.5, y - 5)
            if y - 3 >= abs(x - 7.5) - 0.5:
                put(im, x, y, (60, 210, 90))
    for y in range(9, 13):
        for x in range(5, 11):
            if 12 - y >= abs(x - 7.5) - 0.5:
                put(im, x, y, (230, 60, 50))
    border(im, 1.2, 0.6)
    return im


def elevator_icon():
    im = img()
    t = tread(5).resize((14, 6))
    im.paste(t, (1, 9))
    for y in range(1, 15):
        for x in (1, 14):
            put(im, x, y, (235, 185, 30) if y % 4 < 2 else (28, 28, 28))
    for x in range(1, 15):
        put(im, x, 1, (90, 94, 100))
    return im


def blast_door_icon():
    im = img()
    leaf = leaf_tex(11)
    a = leaf.resize((7, 14))
    b = a.transpose(Image.FLIP_LEFT_RIGHT)
    im.paste(a, (1, 1))
    im.paste(b, (8, 1))
    return im


# ------------------------------------------------------------------ spec

# id, kind, name, material, textures {key: generator}, extra
B = []


def add(id, kind, name, mat, tex, **kw):
    B.append(dict(id=id, kind=kind, name=name, mat=mat, tex=tex, **kw))


def cube(id, name, mat, gen, **kw):
    add(id, "cube", name, mat, {"all": gen}, **kw)


def family(base, name, mat, gen, slab=False, stairs=False, wall=False, cut_from=None):
    cube(base, name, mat, gen, cut_from=cut_from)
    if slab:
        add(base + "_slab", "slab", name + " Slab", mat, {}, base=base, cut_from=base)
    if stairs:
        add(base + "_stairs", "stairs", name + " Stairs", mat, {}, base=base, cut_from=base)
    if wall:
        add(base + "_wall", "wall", name + " Wall", mat, {}, base=base, cut_from=base)


family("bunker_concrete", "Bunker Concrete", "CONCRETE", lambda: concrete(1), slab=True, stairs=True, wall=True)
family("bunker_concrete_bricks", "Bunker Concrete Bricks", "CONCRETE", lambda: bricks(2), slab=True, stairs=True, wall=True, cut_from="bunker_concrete")
cube("cracked_bunker_concrete_bricks", "Cracked Bunker Concrete Bricks", "CONCRETE", lambda: bricks(3, crack=True), cut_from="bunker_concrete")
cube("mossy_bunker_concrete_bricks", "Mossy Bunker Concrete Bricks", "CONCRETE", lambda: bricks(4, moss=True))
family("bunker_concrete_tiles", "Bunker Concrete Tiles", "CONCRETE", lambda: tiles(5), slab=True, cut_from="bunker_concrete")
cube("chiseled_bunker_concrete", "Chiseled Bunker Concrete", "CONCRETE", lambda: chiseled(6), cut_from="bunker_concrete")
add("bunker_concrete_pillar", "pillar", "Bunker Concrete Pillar", "CONCRETE", {"side": lambda: pillar_side(7), "end": lambda: pillar_top(7)}, cut_from="bunker_concrete")
cube("warning_line_concrete", "Warning Line Concrete", "CONCRETE", lambda: warning_line(8), cut_from="bunker_concrete")
family("military_green_concrete", "Military Green Concrete", "CONCRETE", lambda: green_concrete(9), slab=True, stairs=True)
for v, k in (("slab", "Slab"), ("stairs", "Stairs"), ("wall", "Wall")):
    add("reinforced_concrete_" + v, v, "Reinforced Concrete " + k, "REINFORCED", {}, base="reinforced_concrete", cut_from="reinforced_concrete", external_base=True)

family("steel_plate", "Steel Plate", "STEEL", lambda: steel(10), slab=True, stairs=True)
cube("riveted_steel", "Riveted Steel", "STEEL", lambda: riveted(11), cut_from="steel_plate")
cube("rusty_steel_plate", "Rusty Steel Plate", "STEEL", lambda: rusty(12), cut_from="steel_plate")
family("tread_plate", "Tread Plate", "STEEL", lambda: tread(13), slab=True, cut_from="steel_plate")
add("steel_beam", "pillar", "Steel I-Beam", "STEEL", {"side": lambda: beam_side(14), "end": lambda: beam_top(14)}, cut_from="steel_plate")
add("steel_pipes", "pillar", "Pipework", "STEEL", {"side": lambda: pipes_side(15), "end": lambda: pipes_top(15)}, cut_from="steel_plate")
cube("ventilation_grille", "Ventilation Grille", "STEEL", lambda: vent(16), cut_from="steel_plate")
cube("lead_plating", "Lead-Lined Plating", "STEEL", lambda: lead(17), cut_from="steel_plate")
add("steel_crate", "column", "Steel Crate", "STEEL", {"side": lambda: crate_side(18), "end": lambda: crate_top(18)}, cut_from="steel_plate")
add("steel_grate", "grate", "Steel Grate", "LIGHT_STEEL", {"all": lambda: grate(19)})
add("steel_catwalk", "catwalk", "Steel Catwalk", "LIGHT_STEEL", {"all": lambda: grate(20, (120, 124, 128))})
add("steel_bars", "pane", "Steel Bars", "LIGHT_STEEL", {"pane": lambda: bars(21), "edge": bars_edge})
add("steel_ladder", "ladder", "Steel Ladder", "LIGHT_STEEL", {"all": lambda: ladder(22)})
add("bunker_door", "door", "Bunker Door", "STEEL", {"top": lambda: door_tex(True, 23), "bottom": lambda: door_tex(False, 24)}, icon=item_icon_door)
add("steel_trapdoor", "trapdoor", "Steel Trapdoor", "STEEL", {"all": lambda: trapdoor_tex(25)})

cube("bunker_lamp", "Bunker Lamp", "LAMP", lambda: lamp(26), light=15)
cube("emergency_light", "Emergency Light", "LAMP", lambda: lamp(27, (255, 70, 50), (50, 30, 30)), light=10)
cube("fluorescent_light", "Fluorescent Light Panel", "LAMP", lambda: fluorescent(28), light=15)
add("blast_glass", "glass", "Blast Glass", "GLASS", {"all": lambda: blast_glass(29)})
add("blast_glass_pane", "pane", "Blast Glass Pane", "GLASS", {"pane": lambda: blast_glass(29), "edge": glass_edge}, translucent=True, tex_alias={"pane": "blast_glass"})

family("sandbags", "Sandbags", "SAND", lambda: sandbags(30), slab=True)
add("barbed_wire", "cross_hurt", "Barbed Wire", "LIGHT_STEEL", {"all": lambda: barbed(31)})
add("tank_trap", "cross_solid", "Tank Trap", "STEEL", {"all": lambda: tank_trap(32)})
add("radiation_sign", "plate", "Radiation Sign", "LIGHT_STEEL", {"all": sign_radiation})
add("danger_sign", "plate", "Danger Sign", "LIGHT_STEEL", {"all": sign_danger})
add("exit_sign", "plate", "Exit Sign", "LIGHT_STEEL", {"all": sign_exit}, light=8)
add("server_rack", "facing", "Server Rack", "STEEL", {"front": lambda: rack_front(33), "side": lambda: rack_side(33), "top": lambda: rack_side(34)})
add("control_panel", "facing", "Control Panel", "STEEL", {"front": lambda: panel_front(35), "side": lambda: steel(36), "top": lambda: steel(37)}, light=5)
add("ammo_crate", "facing", "Ammo Crate", "WOOD", {"front": lambda: ammo_front(38), "side": lambda: ammo_side(38), "top": lambda: ammo_side(39)})
family("rubber_floor", "Rubber Floor", "RUBBER", lambda: rubber(40), slab=True)
cube("insulation_panel", "Insulation Panel", "WOOL", lambda: insulation(41))
add("concrete_barrier", "barrier", "Concrete Barrier", "CONCRETE", {}, tex_ref="bunker_concrete", stripe="warning_line_concrete", cut_from="bunker_concrete")
add("elevator_rail", "pillar", "Elevator Guide Rail", "STEEL", {"side": lambda: rail_side(42), "end": lambda: beam_top(42)}, cut_from="steel_plate")

# textures used by the special blocks (silo blast door, elevator)
EXTRA_TEX = {
    "silo_blast_door_leaf": lambda: leaf_tex(11),
    "silo_blast_door_edge": lambda: steel(43, (100, 106, 110)),
    "silo_blast_door_under": lambda: leaf_under(45),
    "elevator_call_panel": lambda: call_panel(44),
}
EXTRA_ITEM_TEX = {
    "silo_blast_door": blast_door_icon,
    "cargo_elevator": elevator_icon,
}

MAT = {
    "CONCRETE": ("STONE", "15f, 600f", "STONE", True, "pickaxe"),
    "REINFORCED": ("STONE", "25f, 1200f", "STONE", True, "pickaxe"),
    "STEEL": ("METAL", "8f, 300f", "NETHERITE_BLOCK", True, "pickaxe"),
    "LIGHT_STEEL": ("METAL", "4f, 120f", "METAL", True, "pickaxe"),
    "LAMP": ("METAL", "3f, 60f", "GLASS", True, "pickaxe"),
    "GLASS": ("NONE", "10f, 1200f", "GLASS", True, "pickaxe"),
    "SAND": ("SAND", "2f, 80f", "SAND", False, "shovel"),
    "WOOD": ("WOOD", "2.5f, 6f", "WOOD", False, "axe"),
    "RUBBER": ("COLOR_BLACK", "2f, 30f", "WOOL", False, "pickaxe"),
    "WOOL": ("WOOL", "1f, 5f", "WOOL", False, "axe"),
}


def tex_name(b, key):
    """Texture resource name for a block texture key."""
    if b.get("tex_alias") and key in b["tex_alias"]:
        return b["tex_alias"][key]
    if b["kind"] in ("cube", "grate", "catwalk", "glass", "ladder", "trapdoor", "cross_hurt", "cross_solid", "plate") and key == "all":
        return b["id"]
    return b["id"] + "_" + key


def tref(name):
    return f"{NS}:block/{name}"


# ------------------------------------------------------------------ writers

ROT4 = {"north": 0, "east": 90, "south": 180, "west": 270}
lang = {}
pickaxe, shovel, axe, needs_iron, walls, slabs, stairs, climbable, doors, trapdoors = ([] for _ in range(10))


def item_model(id, parent=None, layer=None):
    if layer:
        wjson(f"{A}/models/item/{id}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": layer}})
    else:
        wjson(f"{A}/models/item/{id}.json", {"parent": parent})


def loot(id, kind="self"):
    entry = {"type": "minecraft:item", "name": f"{NS}:{id}"}
    cond = [{"condition": "minecraft:survives_explosion"}]
    if kind == "slab":
        entry["functions"] = [{"function": "minecraft:set_count", "count": 2, "add": False,
                               "conditions": [{"condition": "minecraft:block_state_property", "block": f"{NS}:{id}", "properties": {"type": "double"}}]},
                              {"function": "minecraft:explosion_decay"}]
        cond = []
    if kind == "door":
        cond = [{"condition": "minecraft:survives_explosion"},
                {"condition": "minecraft:block_state_property", "block": f"{NS}:{id}", "properties": {"half": "lower"}}]
    pool = {"rolls": 1, "entries": [entry]}
    if cond:
        pool["conditions"] = cond
    wjson(f"{D}/loot_tables/blocks/{id}.json", {"type": "minecraft:block", "pools": [pool]})


def bm(name, parent, textures, rt=None, extra=None):
    m = {"parent": parent, "textures": textures}
    if rt:
        m["render_type"] = rt
    if extra:
        m.update(extra)
    wjson(f"{A}/models/block/{name}.json", m)


def base_model_ref(b):
    base = b["base"]
    return f"{NS}:block/{base}"


def base_tex(b):
    base = b["base"]
    if b.get("external_base"):
        return tref(base)
    bb = next(x for x in B if x["id"] == base)
    return tref(tex_name(bb, "all"))


def write_block(b):
    id, kind = b["id"], b["kind"]
    rt = None
    if kind == "cube":
        bm(id, "minecraft:block/cube_all", {"all": tref(tex_name(b, "all"))})
        wjson(f"{A}/blockstates/{id}.json", {"variants": {"": {"model": f"{NS}:block/{id}"}}})
        item_model(id, f"{NS}:block/{id}")
    elif kind in ("grate", "glass"):
        rt = "minecraft:cutout" if kind == "grate" else "minecraft:translucent"
        bm(id, "minecraft:block/cube_all", {"all": tref(tex_name(b, "all"))}, rt)
        wjson(f"{A}/blockstates/{id}.json", {"variants": {"": {"model": f"{NS}:block/{id}"}}})
        item_model(id, f"{NS}:block/{id}")
    elif kind in ("pillar", "column"):
        tx = {"end": tref(tex_name(b, "end")), "side": tref(tex_name(b, "side"))}
        bm(id, "minecraft:block/cube_column", tx)
        if kind == "pillar":
            bm(id + "_horizontal", "minecraft:block/cube_column_horizontal", tx)
            wjson(f"{A}/blockstates/{id}.json", {"variants": {
                "axis=y": {"model": f"{NS}:block/{id}"},
                "axis=z": {"model": f"{NS}:block/{id}_horizontal", "x": 90},
                "axis=x": {"model": f"{NS}:block/{id}_horizontal", "x": 90, "y": 90}}})
        else:
            wjson(f"{A}/blockstates/{id}.json", {"variants": {"": {"model": f"{NS}:block/{id}"}}})
        item_model(id, f"{NS}:block/{id}")
    elif kind in ("slab", "catwalk"):
        t = base_tex(b) if kind == "slab" else tref(tex_name(b, "all"))
        rt = "minecraft:cutout" if kind == "catwalk" else None
        tx = {"bottom": t, "top": t, "side": t}
        bm(id, "minecraft:block/slab", tx, rt)
        bm(id + "_top", "minecraft:block/slab_top", tx, rt)
        dbl = base_model_ref(b) if kind == "slab" else f"{NS}:block/{id}_double"
        if kind == "catwalk":
            bm(id + "_double", "minecraft:block/cube_all", {"all": t}, rt)
        wjson(f"{A}/blockstates/{id}.json", {"variants": {
            "type=bottom": {"model": f"{NS}:block/{id}"},
            "type=top": {"model": f"{NS}:block/{id}_top"},
            "type=double": {"model": dbl}}})
        item_model(id, f"{NS}:block/{id}")
        slabs.append(id)
    elif kind == "stairs":
        t = base_tex(b)
        tx = {"bottom": t, "top": t, "side": t}
        bm(id, "minecraft:block/stairs", tx)
        bm(id + "_inner", "minecraft:block/inner_stairs", tx)
        bm(id + "_outer", "minecraft:block/outer_stairs", tx)
        base_y = {"east": 0, "south": 90, "west": 180, "north": 270}
        v = {}
        for f, by in base_y.items():
            for half in ("bottom", "top"):
                for shape in ("straight", "inner_left", "inner_right", "outer_left", "outer_right"):
                    model = id if shape == "straight" else id + ("_inner" if shape.startswith("inner") else "_outer")
                    if half == "bottom":
                        y = by + (270 if shape.endswith("left") else 0)
                    else:
                        y = by + (90 if shape.endswith("right") else 0)
                    e = {"model": f"{NS}:block/{model}"}
                    y %= 360
                    if y:
                        e["y"] = y
                    if half == "top":
                        e["x"] = 180
                    if y or half == "top":
                        e["uvlock"] = True
                    v[f"facing={f},half={half},shape={shape}"] = e
        wjson(f"{A}/blockstates/{id}.json", {"variants": v})
        item_model(id, f"{NS}:block/{id}")
        stairs.append(id)
    elif kind == "wall":
        t = base_tex(b)
        bm(id + "_post", "minecraft:block/template_wall_post", {"wall": t})
        bm(id + "_side", "minecraft:block/template_wall_side", {"wall": t})
        bm(id + "_side_tall", "minecraft:block/template_wall_side_tall", {"wall": t})
        bm(id + "_inventory", "minecraft:block/wall_inventory", {"wall": t})
        mp = [{"when": {"up": "true"}, "apply": {"model": f"{NS}:block/{id}_post"}}]
        for f, y in ROT4.items():
            for h, m in (("low", "_side"), ("tall", "_side_tall")):
                a = {"model": f"{NS}:block/{id}{m}", "uvlock": True}
                if y:
                    a["y"] = y
                mp.append({"when": {f: h}, "apply": a})
        wjson(f"{A}/blockstates/{id}.json", {"multipart": mp})
        item_model(id, f"{NS}:block/{id}_inventory")
        walls.append(id)
    elif kind == "pane":
        rt = "minecraft:translucent" if b.get("translucent") else "minecraft:cutout"
        tx = {"pane": tref(tex_name(b, "pane")), "edge": tref(tex_name(b, "edge"))}
        for part in ("post", "side", "side_alt", "noside", "noside_alt"):
            bm(f"{id}_{part}", f"minecraft:block/template_glass_pane_{part}", tx, rt)
        M = lambda p: f"{NS}:block/{id}_{p}"
        mp = [{"apply": {"model": M("post")}},
              {"when": {"north": "true"}, "apply": {"model": M("side")}},
              {"when": {"east": "true"}, "apply": {"model": M("side"), "y": 90}},
              {"when": {"south": "true"}, "apply": {"model": M("side_alt")}},
              {"when": {"west": "true"}, "apply": {"model": M("side_alt"), "y": 90}},
              {"when": {"north": "false"}, "apply": {"model": M("noside")}},
              {"when": {"east": "false"}, "apply": {"model": M("noside_alt")}},
              {"when": {"south": "false"}, "apply": {"model": M("noside_alt"), "y": 90}},
              {"when": {"west": "false"}, "apply": {"model": M("noside"), "y": 270}}]
        wjson(f"{A}/blockstates/{id}.json", {"multipart": mp})
        item_model(id, layer=tref(tex_name(b, "pane")))
    elif kind == "ladder":
        bm(id, "minecraft:block/ladder", {"texture": tref(id), "particle": tref(id)}, "minecraft:cutout")
        v = {f"facing={f}": ({"model": f"{NS}:block/{id}", "y": y} if y else {"model": f"{NS}:block/{id}"}) for f, y in ROT4.items()}
        wjson(f"{A}/blockstates/{id}.json", {"variants": v})
        item_model(id, layer=tref(id))
        climbable.append(id)
    elif kind == "door":
        tx = {"top": tref(id + "_top"), "bottom": tref(id + "_bottom")}
        for half in ("bottom", "top"):
            for hinge in ("left", "right"):
                for op in ("", "_open"):
                    bm(f"{id}_{half}_{hinge}{op}", f"minecraft:block/door_{half}_{hinge}{op}", tx, "minecraft:cutout")
        base_y = {"east": 0, "south": 90, "west": 180, "north": 270}
        v = {}
        for f, by in base_y.items():
            for half, hm in (("lower", "bottom"), ("upper", "top")):
                for hinge in ("left", "right"):
                    for op in (False, True):
                        y = by + ((90 if hinge == "left" else 270) if op else 0)
                        e = {"model": f"{NS}:block/{id}_{hm}_{hinge}{'_open' if op else ''}"}
                        if y % 360:
                            e["y"] = y % 360
                        v[f"facing={f},half={half},hinge={hinge},open={'true' if op else 'false'}"] = e
        wjson(f"{A}/blockstates/{id}.json", {"variants": v})
        item_model(id, layer=f"{NS}:item/{id}")
        doors.append(id)
    elif kind == "trapdoor":
        tx = {"texture": tref(id)}
        for p in ("bottom", "top", "open"):
            bm(f"{id}_{p}", f"minecraft:block/template_orientable_trapdoor_{p}", tx, "minecraft:cutout")
        v = {}
        for f, y in ROT4.items():
            for half in ("bottom", "top"):
                for op in (False, True):
                    if op:
                        e = {"model": f"{NS}:block/{id}_open"}
                        yy = y if half == "bottom" else (y + 180) % 360
                        if half == "top":
                            e["x"] = 180
                    else:
                        e = {"model": f"{NS}:block/{id}_{half}"}
                        yy = y
                    if yy:
                        e["y"] = yy
                    v[f"facing={f},half={half},open={'true' if op else 'false'}"] = e
        wjson(f"{A}/blockstates/{id}.json", {"variants": v})
        item_model(id, f"{NS}:block/{id}_bottom")
        trapdoors.append(id)
    elif kind in ("cross_hurt", "cross_solid"):
        bm(id, "minecraft:block/cross", {"cross": tref(id)}, "minecraft:cutout")
        wjson(f"{A}/blockstates/{id}.json", {"variants": {"": {"model": f"{NS}:block/{id}"}}})
        item_model(id, layer=tref(id))
    elif kind == "plate":
        t = tref(id)
        m = {"parent": "minecraft:block/block", "render_type": "minecraft:cutout",
             "textures": {"face": t, "back": tref("steel_plate"), "particle": t},
             "elements": [{"from": [1, 1, 15], "to": [15, 15, 16], "faces": {
                 "north": {"uv": [0, 0, 16, 16], "texture": "#face"},
                 "south": {"uv": [1, 1, 15, 15], "texture": "#back", "cullface": "south"},
                 "east": {"uv": [0, 1, 1, 15], "texture": "#back"}, "west": {"uv": [15, 1, 16, 15], "texture": "#back"},
                 "up": {"uv": [1, 15, 15, 16], "texture": "#back"}, "down": {"uv": [1, 0, 15, 1], "texture": "#back"}}}]}
        wjson(f"{A}/models/block/{id}.json", m)
        v = {f"facing={f}": ({"model": f"{NS}:block/{id}", "y": y} if y else {"model": f"{NS}:block/{id}"}) for f, y in ROT4.items()}
        wjson(f"{A}/blockstates/{id}.json", {"variants": v})
        item_model(id, layer=t)
    elif kind == "facing":
        bm(id, "minecraft:block/orientable", {"top": tref(id + "_top"), "front": tref(id + "_front"), "side": tref(id + "_side")})
        v = {f"facing={f}": ({"model": f"{NS}:block/{id}", "y": y} if y else {"model": f"{NS}:block/{id}"}) for f, y in ROT4.items()}
        wjson(f"{A}/blockstates/{id}.json", {"variants": v})
        item_model(id, f"{NS}:block/{id}")
    elif kind == "barrier":
        t, s = tref(b["tex_ref"]), tref(b["stripe"])
        def box(fr, to, side_tex="#t"):
            return {"from": fr, "to": to, "faces": {
                "north": {"texture": side_tex}, "south": {"texture": side_tex},
                "east": {"texture": "#t"}, "west": {"texture": "#t"},
                "up": {"texture": "#t"}, "down": {"texture": "#t", "cullface": "down"}}}
        m = {"parent": "minecraft:block/block", "textures": {"t": t, "s": s, "particle": t},
             "elements": [box([0, 0, 2], [16, 3, 14]), box([0, 3, 4], [16, 8, 12], "#s"), box([0, 8, 6], [16, 16, 10])]}
        wjson(f"{A}/models/block/{id}.json", m)
        v = {f"facing={f}": ({"model": f"{NS}:block/{id}", "y": y} if y else {"model": f"{NS}:block/{id}"}) for f, y in ROT4.items()}
        wjson(f"{A}/blockstates/{id}.json", {"variants": v})
        item_model(id, f"{NS}:block/{id}")
    else:
        raise SystemExit("unknown kind " + kind)

    loot(id, "slab" if kind in ("slab", "catwalk") else "door" if kind == "door" else "self")
    lang[f"block.{NS}.{id}"] = b["name"]
    mm = MAT[b["mat"]]
    {"pickaxe": pickaxe, "shovel": shovel, "axe": axe}[mm[4]].append(id)
    if mm[3]:
        needs_iron.append(id)


def write_textures():
    os.makedirs(TEX, exist_ok=True)
    os.makedirs(ITEX, exist_ok=True)
    for b in B:
        for key, gen in b["tex"].items():
            name = tex_name(b, key)
            gen().save(os.path.join(TEX, name + ".png"))
        if b.get("icon"):
            b["icon"]().save(os.path.join(ITEX, b["id"] + ".png"))
    for name, gen in EXTRA_TEX.items():
        gen().save(os.path.join(TEX, name + ".png"))
    for name, gen in EXTRA_ITEM_TEX.items():
        gen().save(os.path.join(ITEX, name + ".png"))


# ------------------------------------------------------------------ recipes

def shaped(id, pattern, key, count=1):
    k = {c: ({"tag": v[1:]} if v.startswith("#") else {"item": v}) for c, v in key.items()}
    wjson(f"{D}/recipes/{id}.json", {"type": "minecraft:crafting_shaped", "pattern": pattern, "key": k, "result": {"item": f"{NS}:{id}", "count": count}})


def shapeless(id, items, count=1, name=None):
    wjson(f"{D}/recipes/{name or id}.json", {"type": "minecraft:crafting_shapeless",
                                             "ingredients": [({"tag": i[1:]} if i.startswith("#") else {"item": i}) for i in items],
                                             "result": {"item": f"{NS}:{id}", "count": count}})


def cut(id, src, count=1):
    wjson(f"{D}/recipes/{id}_from_{src}_stonecutting.json", {"type": "minecraft:stonecutting", "ingredient": {"item": f"{NS}:{src}"},
                                                              "result": f"{NS}:{id}", "count": count})


def recipes():
    C = lambda i: f"{NS}:{i}"
    shaped("bunker_concrete", ["SGS", "GIG", "SGS"], {"S": "minecraft:stone", "G": "minecraft:gravel", "I": "minecraft:iron_nugget"}, 8)
    shaped("steel_plate", ["II", "II"], {"I": "minecraft:iron_ingot"}, 4)
    shaped("military_green_concrete", ["CCC", "CDC", "CCC"], {"C": C("bunker_concrete"), "D": "minecraft:green_dye"}, 8)
    shapeless("mossy_bunker_concrete_bricks", [C("bunker_concrete_bricks"), "minecraft:vine"])
    shaped("steel_grate", ["BB", "BB"], {"B": "minecraft:iron_bars"}, 4)
    shaped("steel_catwalk", ["GGG"], {"G": C("steel_grate")}, 6)
    shaped("steel_bars", ["III", "III"], {"I": C("steel_plate")}, 16)
    shaped("steel_ladder", ["I I", "III", "I I"], {"I": "minecraft:iron_ingot"}, 4)
    shaped("bunker_door", ["SS", "SS", "SS"], {"S": C("steel_plate")}, 3)
    shaped("steel_trapdoor", ["SS", "SS"], {"S": C("steel_plate")}, 2)
    shaped("bunker_lamp", [" I ", "IGI", " I "], {"I": "minecraft:iron_ingot", "G": "minecraft:glowstone"}, 4)
    shapeless("emergency_light", [C("bunker_lamp"), "minecraft:red_dye"])
    shapeless("fluorescent_light", [C("bunker_lamp"), "minecraft:quartz"])
    shaped("blast_glass", ["NGN", "GOG", "NGN"], {"N": "minecraft:iron_nugget", "G": "minecraft:glass", "O": "minecraft:obsidian"}, 4)
    shaped("blast_glass_pane", ["GGG", "GGG"], {"G": C("blast_glass")}, 16)
    shapeless("sandbags", ["minecraft:sand", "minecraft:sand", "minecraft:sand", "minecraft:sand", "minecraft:string"], 2)
    shaped("sandbags_slab", ["SSS"], {"S": C("sandbags")}, 6)
    shaped("barbed_wire", ["N N", " N ", "N N"], {"N": "minecraft:iron_nugget"}, 3)
    shaped("tank_trap", ["I I", " I ", "I I"], {"I": "minecraft:iron_ingot"}, 1)
    shapeless("radiation_sign", [C("steel_plate"), "minecraft:yellow_dye", "minecraft:black_dye"], 4)
    shapeless("danger_sign", [C("steel_plate"), "minecraft:red_dye", "minecraft:white_dye"], 4)
    shapeless("exit_sign", [C("steel_plate"), "minecraft:green_dye", "minecraft:glowstone_dust"], 4)
    shaped("server_rack", ["SRS", "SRS", "SRS"], {"S": C("steel_plate"), "R": "minecraft:redstone"}, 1)
    shaped("control_panel", ["BRB", "SSS"], {"B": "minecraft:stone_button", "R": "minecraft:redstone", "S": C("steel_plate")}, 1)
    shaped("ammo_crate", ["PPP", "PIP", "PPP"], {"P": "#minecraft:planks", "I": "minecraft:iron_ingot"}, 1)
    shapeless("rubber_floor", ["minecraft:dried_kelp_block", "minecraft:black_dye"], 4)
    shaped("rubber_floor_slab", ["SSS"], {"S": C("rubber_floor")}, 6)
    shapeless("insulation_panel", ["minecraft:white_wool", "minecraft:paper"], 4)
    shaped("concrete_barrier", [" C ", "CCC"], {"C": C("bunker_concrete")}, 2)
    for b in B:
        if b.get("cut_from"):
            n = 2 if b["kind"] == "slab" else 1
            cut(b["id"], b["cut_from"], n)
    # specials
    shaped("silo_blast_door", ["RHR", "HPH", "RHR"], {"R": C("reinforced_concrete"), "H": C("silo_hatch"), "P": "minecraft:piston"}, 1)
    shaped("cargo_elevator", ["TTT", "PRP", "SCS"], {"T": C("tread_plate"), "P": "minecraft:piston", "R": "minecraft:redstone_block",
                                                    "S": C("steel_plate"), "C": "minecraft:chain"}, 1)
    shaped("elevator_call_panel", ["S", "B", "R"], {"S": C("steel_plate"), "B": "minecraft:stone_button", "R": "minecraft:redstone"}, 2)


# ------------------------------------------------------------------ tags and lang

def merge_tag(path, ids):
    old = []
    if os.path.exists(path):
        old = json.load(open(path)).get("values", [])
    vals = list(dict.fromkeys(old + [f"{NS}:{i}" for i in ids]))
    wjson(path, {"replace": False, "values": vals})


def tags():
    T = f"{MC}/tags/blocks"
    merge_tag(f"{T}/mineable/pickaxe.json", pickaxe + ["silo_blast_door", "elevator_call_panel"])
    merge_tag(f"{T}/mineable/shovel.json", shovel)
    merge_tag(f"{T}/mineable/axe.json", axe)
    merge_tag(f"{T}/needs_iron_tool.json", needs_iron + ["silo_blast_door"])
    merge_tag(f"{T}/walls.json", walls)
    merge_tag(f"{T}/slabs.json", slabs)
    merge_tag(f"{T}/stairs.json", stairs)
    merge_tag(f"{T}/climbable.json", climbable)
    merge_tag(f"{T}/doors.json", doors)
    merge_tag(f"{T}/trapdoors.json", trapdoors)
    I = f"{MC}/tags/items"
    merge_tag(f"{I}/walls.json", walls)
    merge_tag(f"{I}/slabs.json", slabs)
    merge_tag(f"{I}/stairs.json", stairs)
    merge_tag(f"{I}/doors.json", doors)
    merge_tag(f"{I}/trapdoors.json", trapdoors)


def write_lang():
    p = f"{A}/lang/en_us.json"
    d = json.load(open(p))
    d.update(lang)
    d.update({
        "itemGroup.cataclysmx_bunker": "CATACLYSM: Bunker",
        "block.cataclysmx.silo_blast_door": "Silo Blast Door",
        "block.cataclysmx.elevator_call_panel": "Elevator Call Panel",
        "item.cataclysmx.cargo_elevator": "Cargo Elevator",
        "entity.cataclysmx.cargo_elevator": "Cargo Elevator",
        "message.cataclysmx.blast_door_blocked": "Not enough room: the blast door needs a clear 7x7 area.",
        "message.cataclysmx.elevator_no_floor": "No floor that way (place Elevator Call Panels at each stop).",
        "message.cataclysmx.elevator_no_car": "No cargo elevator in this shaft.",
        "tooltip.cataclysmx.silo_blast_door": "7x7 armoured silo door. Opens with redstone or by hand, and by itself when a missile launches below.",
        "tooltip.cataclysmx.cargo_elevator": "Place in a shaft. Ride it and use it looking up or down, or call it with Elevator Call Panels.",
    })
    wjson(p, d)


# ------------------------------------------------------------------ java

JAVA_CTOR = {
    "cube": "new Block({p})",
    "pillar": "new RotatedPillarBlock({p})",
    "column": "new Block({p})",
    "slab": "new SlabBlock({p})",
    "catwalk": "new SlabBlock({p}.noOcclusion())",
    "stairs": "new StairBlock(() -> {base}.get().defaultBlockState(), {p})",
    "wall": "new WallBlock({p}.forceSolidOn())",
    "pane": "new IronBarsBlock({p}.noOcclusion())",
    "grate": "new GlassBlock({p}.noOcclusion().isValidSpawn(BunkerBlocks::never).isRedstoneConductor(BunkerBlocks::never).isSuffocating(BunkerBlocks::never).isViewBlocking(BunkerBlocks::never))",
    "glass": "new GlassBlock({p}.noOcclusion().isValidSpawn(BunkerBlocks::never).isRedstoneConductor(BunkerBlocks::never).isSuffocating(BunkerBlocks::never).isViewBlocking(BunkerBlocks::never))",
    "ladder": "new LadderBlock({p}.noOcclusion())",
    "door": "new DoorBlock({p}.noOcclusion(), BUNKER_SET)",
    "trapdoor": "new TrapDoorBlock({p}.noOcclusion(), BUNKER_SET)",
    "cross_hurt": "new BarbedWireBlock({p}.noCollission().noOcclusion())",
    "cross_solid": "new TankTrapBlock({p}.noOcclusion())",
    "plate": "new WallPlateBlock({p}.noCollission().noOcclusion())",
    "facing": "new FacingBlock({p})",
    "barrier": "new ConcreteBarrierBlock({p}.noOcclusion())",
}


def java_name(id):
    return id.upper()


def write_java():
    lines = []
    for b in B:
        mc, st, snd, req, _ = MAT[b["mat"]]
        p = f"props(MapColor.{mc}, {st}, SoundType.{snd}, {'true' if req else 'false'})"
        if b.get("light"):
            p += f".lightLevel(s -> {b['light']})"
        base = ""
        if b.get("base"):
            base = "com.d4v1dx.cataclysm.registry.ModBlocks.REINFORCED_CONCRETE" if b.get("external_base") else java_name(b["base"])
        ctor = JAVA_CTOR[b["kind"]].format(p=p, base=base)
        lines.append(f'    public static final RegistryObject<Block> {java_name(b["id"])} = block("{b["id"]}", () -> {ctor});')
    items = []
    for b in B:
        if b["kind"] == "door":
            items.append(f'        door({java_name(b["id"])});')
        else:
            items.append(f'        item({java_name(b["id"])});')
    src = f'''package com.d4v1dx.cataclysm.registry;

import com.d4v1dx.cataclysm.block.bunker.*;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** The bunker building set. GENERATED by tools/gen_bunker.py: edit the generator, not this file. */
public final class BunkerBlocks {{
    /** Heavy steel doors and hatches that open by hand (unlike iron doors). */
    public static final BlockSetType BUNKER_SET = new BlockSetType("cataclysmx_bunker", true, SoundType.NETHERITE_BLOCK,
            SoundEvents.IRON_DOOR_CLOSE, SoundEvents.IRON_DOOR_OPEN, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundEvents.IRON_TRAPDOOR_OPEN,
            SoundEvents.METAL_PRESSURE_PLATE_CLICK_OFF, SoundEvents.METAL_PRESSURE_PLATE_CLICK_ON,
            SoundEvents.STONE_BUTTON_CLICK_OFF, SoundEvents.STONE_BUTTON_CLICK_ON);

    /** Every bunker item, in creative-tab order. */
    public static final List<RegistryObject<Item>> ITEMS = new ArrayList<>();

{chr(10).join(lines)}

    static {{
{chr(10).join(items)}
    }}

    private static RegistryObject<Block> block(String id, Supplier<Block> s) {{
        return ModBlocks.BLOCKS.register(id, s);
    }}

    private static void item(RegistryObject<Block> b) {{
        ITEMS.add(ModItems.ITEMS.register(b.getId().getPath(), () -> new BlockItem(b.get(), new Item.Properties())));
    }}

    private static void door(RegistryObject<Block> b) {{
        ITEMS.add(ModItems.ITEMS.register(b.getId().getPath(), () -> new DoubleHighBlockItem(b.get(), new Item.Properties())));
    }}

    private static BlockBehaviour.Properties props(MapColor color, float hardness, float resistance, SoundType sound, boolean tool) {{
        BlockBehaviour.Properties p = BlockBehaviour.Properties.of().mapColor(color).strength(hardness, resistance).sound(sound);
        return tool ? p.requiresCorrectToolForDrops() : p;
    }}

    private static boolean never(BlockState s, BlockGetter l, BlockPos p) {{
        return false;
    }}

    private static boolean never(BlockState s, BlockGetter l, BlockPos p, EntityType<?> e) {{
        return false;
    }}

    /** Forces class loading so every block and item is registered before the registry events fire. */
    public static void init() {{
    }}

    private BunkerBlocks() {{
    }}
}}
'''
    path = os.path.join(ROOT, "src/main/java/com/d4v1dx/cataclysm/registry/BunkerBlocks.java")
    with open(path, "w") as f:
        f.write(src)


if __name__ == "__main__":
    write_textures()
    for b in B:
        write_block(b)
    recipes()
    tags()
    write_lang()
    write_java()
    print(len(B), "bunker blocks")
