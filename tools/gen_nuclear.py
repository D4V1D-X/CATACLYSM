#!/usr/bin/env python3
"""Generates the art and data for the nuclear content: ores, metals, the fuel cycle, weapon parts, radiation gear,
power and machines. Textures, models, blockstates, loot tables, recipes, tags, ore generation and lang entries.

Run from the repository root: python3 tools/gen_nuclear.py
"""
import json
import math
import os
import random

from PIL import Image, ImageDraw

ROOT = "src/main/resources"
A = f"{ROOT}/assets/cataclysmx"
D = f"{ROOT}/data/cataclysmx"
TB, TI = f"{A}/textures/block", f"{A}/textures/item"
MB, MI, BS = f"{A}/models/block", f"{A}/models/item", f"{A}/blockstates"


def save_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)


def save_png(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)


def clamp(v):
    return max(0, min(255, int(round(v))))


def mul(c, k):
    return (clamp(c[0] * k), clamp(c[1] * k), clamp(c[2] * k), 255)


def mix(a, b, t):
    return (clamp(a[0] + (b[0] - a[0]) * t), clamp(a[1] + (b[1] - a[1]) * t), clamp(a[2] + (b[2] - a[2]) * t), 255)


# ---------------------------------------------------------------- palettes

METALS = {
    "uranium": (96, 178, 64), "lead": (92, 98, 124), "titanium": (186, 192, 204), "beryllium": (196, 214, 190),
    "steel": (148, 153, 160), "u235": (120, 230, 80), "u238": (70, 96, 62), "plutonium": (78, 74, 82),
    "sulfur": (226, 206, 58),
}

# ---------------------------------------------------------------- blocks

def stone_base(deep, seed):
    r = random.Random(seed)
    im = Image.new("RGBA", (16, 16))
    px = im.load()
    for y in range(16):
        for x in range(16):
            if deep:
                v = 62 + r.randint(-7, 7) + (4 if (y + (x // 5)) % 5 == 0 else 0)
                px[x, y] = (v, v, v + 4, 255)
            else:
                v = 124 + r.randint(-12, 12)
                px[x, y] = (v, v, v, 255)
    # darker pebbles
    for _ in range(6):
        cx, cy = r.randint(0, 15), r.randint(0, 15)
        for dx in range(-1, 1):
            for dy in range(-1, 1):
                x, y = (cx + dx) % 16, (cy + dy) % 16
                c = px[x, y]
                px[x, y] = mul(c, 0.82)
    return im


def ore(name, color, deep, seed):
    im = stone_base(deep, seed)
    px = im.load()
    r = random.Random(seed * 7 + 3)
    spots = [(3, 3), (10, 2), (6, 8), (12, 10), (2, 12), (9, 13)]
    for (cx, cy) in spots:
        cx += r.randint(-1, 1)
        cy += r.randint(-1, 1)
        blob = [(0, 0), (1, 0), (0, 1), (1, 1)] + ([(2, 1), (1, 2)] if r.random() < 0.6 else [])
        for (dx, dy) in blob:
            x, y = (cx + dx) % 16, (cy + dy) % 16
            k = 1.15 if (dx, dy) == (0, 0) else 0.95 if dy == 0 else 0.75
            px[x, y] = mul(color, k)
        hx, hy = cx % 16, cy % 16
        px[hx, hy] = mix(color, (255, 255, 255), 0.45)
    save_png(im, f"{TB}/{name}.png")


def metal_block(name, color):
    im = Image.new("RGBA", (16, 16))
    px = im.load()
    r = random.Random(hash(name) & 0xffff)
    for y in range(16):
        for x in range(16):
            k = 1.0 + r.uniform(-0.04, 0.04)
            if x == 0 or y == 0:
                k = 1.22
            elif x == 15 or y == 15:
                k = 0.7
            elif x in (1, 14) or y in (1, 14):
                k = 0.95
            # a raised centre panel
            if 3 <= x <= 12 and 3 <= y <= 12:
                k *= 1.06
                if x == 3 or y == 3:
                    k = 0.85
                if x == 12 or y == 12:
                    k = 1.15
            px[x, y] = mul(color, k)
    for (x, y) in [(1, 1), (14, 1), (1, 14), (14, 14)]:
        px[x, y] = mul(color, 1.35)
    if name == "uranium_block":
        # a faint radiation trefoil
        for (x, y) in trefoil_pixels(8, 8, 3.2):
            px[x, y] = mix(px[x, y], (30, 40, 20), 0.55)
    save_png(im, f"{TB}/{name}.png")


def trefoil_pixels(cx, cy, R):
    out = []
    for y in range(16):
        for x in range(16):
            dx, dy = x + 0.5 - cx, y + 0.5 - cy
            d = math.hypot(dx, dy)
            a = (math.degrees(math.atan2(dy, dx)) + 360) % 360
            if d < R * 0.33 or (R * 0.5 < d < R * 1.15 and int((a + 30) // 60) % 2 == 0):
                out.append((x, y))
    return out


def panel(color, seed, vents=False, rivets=True):
    """16x16 riveted steel panel."""
    r = random.Random(seed)
    im = Image.new("RGBA", (16, 16))
    px = im.load()
    for y in range(16):
        for x in range(16):
            k = 1 + r.uniform(-0.035, 0.035)
            if x == 0 or y == 0:
                k = 1.2
            elif x == 15 or y == 15:
                k = 0.68
            px[x, y] = mul(color, k)
    if rivets:
        for (x, y) in [(2, 2), (13, 2), (2, 13), (13, 13)]:
            px[x, y] = mul(color, 1.35)
            px[x + 1, y + 1] = mul(color, 0.7)
    if vents:
        for y in (5, 7, 9, 11):
            for x in range(4, 12):
                px[x, y] = (28, 30, 32, 255)
                px[x, y + 1 if y < 15 else y] = mul(color, 1.12)
    return im


def machine_textures():
    STEEL = (122, 128, 136)
    DARK = (70, 74, 80)
    # combustion generator
    side = panel(STEEL, 1, vents=True)
    save_png(side, f"{TB}/combustion_generator_side.png")
    top = panel(STEEL, 2)
    d = ImageDraw.Draw(top)
    d.ellipse([5, 5, 10, 10], fill=(40, 40, 42, 255), outline=(90, 94, 100, 255))
    save_png(top, f"{TB}/combustion_generator_top.png")
    for lit in (False, True):
        f = panel(STEEL, 3)
        px = f.load()
        for y in range(6, 13):
            for x in range(3, 13):
                px[x, y] = (24, 24, 26, 255)
        for x in range(3, 13):
            for y in (6, 9, 12):
                px[x, y] = (88, 92, 98, 255)
        if lit:
            r = random.Random(5)
            for y in range(7, 12):
                for x in range(4, 12):
                    if y in (9,):
                        continue
                    t = (y - 7) / 5
                    px[x, y] = mix((255, 220, 90), (230, 80, 20), 1 - t + r.uniform(-0.2, 0.2))
        for x in range(5, 11):
            px[x, 3] = (230, 184, 28, 255) if x % 2 else (30, 30, 30, 255)
        save_png(f, f"{TB}/combustion_generator_front{'_on' if lit else ''}.png")
    # solar panel
    t = Image.new("RGBA", (16, 16), (150, 155, 162, 255))
    px = t.load()
    for y in range(1, 15):
        for x in range(1, 15):
            c = (26, 44, 96) if (x % 5 != 0 and y % 5 != 0) else (170, 178, 190)
            sh = 1 + 0.25 * ((x + y) / 28 - 0.5)
            px[x, y] = mul(c, sh)
    for i in range(2, 6):
        px[i, i - 1] = (120, 150, 220, 255)
    save_png(t, f"{TB}/solar_panel_top.png")
    save_png(panel(STEEL, 6, rivets=False), f"{TB}/solar_panel_side.png")
    # battery box
    b = panel(DARK, 7)
    px = b.load()
    for y in range(3, 13):
        for x in range(5, 11):
            px[x, y] = (30, 32, 34, 255)
    for y in range(4, 12):
        lvl = (y - 4) / 8
        for x in range(6, 10):
            px[x, y] = mix((60, 230, 80), (230, 60, 40), lvl) if y > 5 else (40, 42, 44, 255)
    px[7, 2] = px[8, 2] = (200, 60, 50, 255)
    save_png(b, f"{TB}/battery_box_side.png")
    bt = panel(DARK, 8)
    d = ImageDraw.Draw(bt)
    d.rectangle([3, 6, 5, 9], fill=(200, 60, 50, 255))
    d.rectangle([10, 6, 12, 9], fill=(40, 40, 44, 255))
    save_png(bt, f"{TB}/battery_box_top.png")
    # centrifuge
    cs = panel((168, 172, 178), 9)
    px = cs.load()
    for y in range(2, 14):
        px[7, y] = px[8, y] = (110, 114, 120, 255)
    save_png(cs, f"{TB}/centrifuge_side.png")
    ct = panel((168, 172, 178), 10)
    d = ImageDraw.Draw(ct)
    d.ellipse([2, 2, 13, 13], fill=(96, 100, 106, 255), outline=(60, 62, 66, 255))
    d.ellipse([6, 6, 9, 9], fill=(220, 180, 40, 255))
    save_png(ct, f"{TB}/centrifuge_top.png")
    for on in (False, True):
        cf = panel((168, 172, 178), 11)
        px = cf.load()
        for y in range(3, 11):
            for x in range(4, 12):
                px[x, y] = (24, 30, 36, 255)
        if on:
            for x in range(4, 12):
                for y in range(3, 11):
                    if (x + y) % 3 == 0:
                        px[x, y] = (80, 200, 255, 255)
        else:
            for x in range(4, 12):
                px[x, 6] = (60, 70, 80, 255)
        for x in range(4, 12):
            px[x, 12] = (230, 184, 28, 255) if x % 2 else (30, 30, 30, 255)
        px[12, 13] = (60, 230, 80, 255) if on else (40, 80, 40, 255)
        save_png(cf, f"{TB}/centrifuge_front{'_on' if on else ''}.png")
    # nuclear reactor
    LEAD = (84, 90, 104)
    rs = panel(LEAD, 12)
    px = rs.load()
    for y in range(16):
        if y % 4 == 0:
            for x in range(1, 15):
                px[x, y] = mul(LEAD, 0.8)
    save_png(rs, f"{TB}/nuclear_reactor_side.png")
    rt = panel(LEAD, 13)
    d = ImageDraw.Draw(rt)
    for (x, y) in [(4, 4), (10, 4), (4, 10), (10, 10)]:
        d.ellipse([x - 2, y - 2, x + 1, y + 1], fill=(40, 42, 48, 255), outline=(150, 156, 166, 255))
    save_png(rt, f"{TB}/nuclear_reactor_top.png")
    for on in (False, True):
        rf = Image.new("RGBA", (16, 16), (232, 184, 28, 255))
        px = rf.load()
        for y in range(16):
            for x in range(16):
                if x in (0, 15) or y in (0, 15):
                    px[x, y] = mul(LEAD, 0.9)
                elif ((x + y) // 2) % 2 == 0 and (x < 2 or x > 13 or y < 2 or y > 13):
                    px[x, y] = (26, 26, 26, 255)
        for (x, y) in trefoil_pixels(8, 8, 5.2):
            if 2 <= x <= 13 and 2 <= y <= 13:
                px[x, y] = (24, 24, 24, 255)
        if on:
            for (x, y) in [(7, 7), (8, 7), (7, 8), (8, 8)]:
                px[x, y] = (110, 200, 255, 255)
        save_png(rf, f"{TB}/nuclear_reactor_front{'_on' if on else ''}.png")
    # power cable
    cb = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = cb.load()
    for y in range(16):
        for x in range(16):
            v = 34 + (6 if (x + y) % 4 == 0 else 0)
            px[x, y] = (v, v, v + 2, 255)
    for x in range(16):
        px[x, 0] = px[x, 15] = (190, 110, 60, 255)
    save_png(cb, f"{TB}/power_cable.png")


# ---------------------------------------------------------------- items

def item_canvas():
    return Image.new("RGBA", (16, 16), (0, 0, 0, 0))


def outline(im, col=(24, 24, 24, 255)):
    px = im.load()
    out = im.copy()
    op = out.load()
    for y in range(16):
        for x in range(16):
            if px[x, y][3] == 0:
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < 16 and 0 <= ny < 16 and px[nx, ny][3] > 0:
                        op[x, y] = col
                        break
    return out


def ingot(color, glow=False):
    im = item_canvas()
    px = im.load()
    # classic slanted ingot
    rows = {6: (5, 12), 7: (4, 12), 8: (3, 12), 9: (2, 12), 10: (2, 11), 11: (2, 10)}
    for y, (a, b) in rows.items():
        for x in range(a, b + 1):
            top = y <= 7
            k = 1.3 if top and x > a + 1 else 1.0
            if x >= b - (1 if y > 8 else 0):
                k = 0.7
            if y == 11:
                k = 0.75
            px[x, y] = mul(color, k)
    px[6, 6] = px[7, 6] = mix(color, (255, 255, 255), 0.6)
    if glow:
        px[9, 9] = mix(color, (255, 255, 255), 0.4)
    return outline(im)


def nugget(color):
    im = item_canvas()
    px = im.load()
    for (x, y, k) in [(6, 7, 1.25), (7, 7, 1.1), (8, 7, 1.0), (5, 8, 1.1), (6, 8, 1.0), (7, 8, 0.95), (8, 8, 0.85), (9, 8, 0.75),
                      (6, 9, 0.85), (7, 9, 0.8), (8, 9, 0.7), (10, 10, 0.9), (11, 10, 0.75), (10, 11, 0.7)]:
        px[x, y] = mul(color, k)
    px[6, 7] = mix(color, (255, 255, 255), 0.5)
    return outline(im)


def raw(color, seed):
    im = item_canvas()
    px = im.load()
    r = random.Random(seed)
    for y in range(4, 13):
        for x in range(3, 13):
            if math.hypot((x - 7.7) / 4.8, (y - 8.2) / 4.0) < 1.0 - r.uniform(0, 0.15):
                k = 1.15 - 0.06 * (y - 4) + r.uniform(-0.1, 0.1)
                px[x, y] = mul(color, k) if r.random() > 0.2 else mul((118, 112, 104), k)
    return outline(im)


def sheet(color):
    im = item_canvas()
    px = im.load()
    for y in range(4, 12):
        for x in range(2 + (11 - y) // 3, 13 - (y - 4) // 3):
            k = 1.15 if y == 4 else 0.75 if y == 11 else 1.0 - 0.02 * (y - 4)
            px[x, y] = mul(color, k)
    for (x, y) in [(4, 6), (10, 6), (5, 10), (10, 10)]:
        if px[x, y][3]:
            px[x, y] = mul(color, 1.4)
    return outline(im)


def dust(color):
    im = item_canvas()
    px = im.load()
    r = random.Random(3)
    for y in range(7, 13):
        w = (y - 6) * 1.3
        for x in range(int(8 - w), int(8 + w) + 1):
            if 0 <= x < 16:
                px[x, y] = mul(color, 1.2 - 0.08 * (y - 7) + r.uniform(-0.1, 0.1))
    return outline(im)


def rod(fill, band):
    im = item_canvas()
    px = im.load()
    for i in range(2, 14):
        for w in range(-1, 2):
            x, y = i + w, 15 - i
            if 0 <= x < 16 and 0 <= y < 16:
                k = 1.25 if w == -1 else 0.75 if w == 1 else 1.0
                px[x, y] = mul((150, 155, 162), k)
    for i in range(5, 11):
        for w in range(-1, 2):
            x, y = i + w, 15 - i
            px[x, y] = mul(band, 1.2 if w == -1 else 0.8 if w == 1 else 1.0) if fill else (40, 44, 48, 255)
    return outline(im)


def sphere(color, ring=None, shine=True):
    im = item_canvas()
    px = im.load()
    for y in range(16):
        for x in range(16):
            d = math.hypot(x + 0.5 - 8, y + 0.5 - 8)
            if d <= 5.6:
                l = max(0.0, ((7.5 - x) * 0.4 + (7.5 - y) * 0.5) / 6)
                px[x, y] = mul(color, 0.6 + 0.7 * l + (0.3 if d < 2 and shine else 0))
                if ring and abs(d - 4.2) < 0.7:
                    px[x, y] = ring
    return outline(im)


def box_icon(color, accent, label=None):
    im = item_canvas()
    d = ImageDraw.Draw(im)
    d.rectangle([3, 5, 12, 12], fill=color + (255,))
    d.rectangle([3, 5, 12, 5], fill=mul(color, 1.3))
    d.rectangle([12, 5, 12, 12], fill=mul(color, 0.7))
    if label:
        d.rectangle([5, 8, 10, 10], fill=accent + (255,))
    return outline(im)


def items():
    M = METALS
    save_png(raw(M["uranium"], 1), f"{TI}/raw_uranium.png")
    save_png(raw(M["lead"], 2), f"{TI}/raw_lead.png")
    save_png(raw(M["titanium"], 3), f"{TI}/raw_titanium.png")
    save_png(raw(M["beryllium"], 4), f"{TI}/raw_beryllium.png")
    save_png(dust(M["sulfur"]), f"{TI}/sulfur.png")
    for n in ("uranium", "lead", "titanium", "beryllium", "steel", "u235", "u238", "plutonium"):
        save_png(ingot(M[n], glow=n in ("uranium", "u235", "plutonium")), f"{TI}/{n}_ingot.png")
    save_png(dust((96, 92, 88)), f"{TI}/steel_blend.png")
    for n in ("steel", "titanium", "lead"):
        save_png(sheet(M[n]), f"{TI}/{n}_sheet.png")
    for n in ("u235", "u238", "plutonium"):
        save_png(nugget(M[n]), f"{TI}/{n}_nugget.png")
    save_png(rod(False, (0, 0, 0)), f"{TI}/empty_fuel_rod.png")
    save_png(rod(True, (110, 200, 70)), f"{TI}/uranium_fuel_rod.png")
    save_png(rod(True, (90, 70, 60)), f"{TI}/depleted_fuel_rod.png")
    # nuclear waste: a yellow drum with a trefoil
    w = item_canvas()
    d = ImageDraw.Draw(w)
    d.rectangle([4, 3, 11, 13], fill=(214, 186, 40, 255))
    d.rectangle([4, 3, 11, 3], fill=(240, 214, 80, 255))
    d.rectangle([4, 7, 11, 7], fill=(150, 130, 30, 255))
    d.rectangle([5, 9, 10, 11], fill=(30, 30, 30, 255))
    d.point([(7, 10), (8, 10)], fill=(214, 186, 40, 255))
    save_png(outline(w), f"{TI}/nuclear_waste.png")
    # propellant: grains in a small sack
    p = item_canvas()
    d = ImageDraw.Draw(p)
    d.ellipse([3, 5, 12, 13], fill=(150, 140, 120, 255))
    d.rectangle([6, 3, 9, 5], fill=(120, 110, 90, 255))
    for (x, y) in [(5, 8), (8, 9), (10, 10), (6, 11), (9, 7)]:
        d.point((x, y), fill=(60, 56, 50, 255))
    save_png(outline(p), f"{TI}/solid_propellant.png")
    # HE charge: an olive block with a fuse well
    h = box_icon((110, 120, 70), (230, 184, 28), True)
    save_png(h, f"{TI}/he_charge.png")
    # explosive lens: a hexagonal wedge
    l = item_canvas()
    d = ImageDraw.Draw(l)
    d.polygon([(8, 2), (13, 5), (13, 11), (8, 14), (3, 11), (3, 5)], fill=(176, 160, 110, 255))
    d.polygon([(8, 5), (11, 7), (11, 10), (8, 12), (5, 10), (5, 7)], fill=(120, 108, 74, 255))
    d.line([(8, 2), (8, 5)], fill=(210, 196, 150, 255))
    save_png(outline(l), f"{TI}/explosive_lens.png")
    # detonator
    dt = box_icon((80, 84, 90), (200, 40, 30), True)
    d = ImageDraw.Draw(dt)
    d.line([(6, 4), (5, 1)], fill=(200, 40, 30, 255))
    d.line([(9, 4), (11, 1)], fill=(40, 80, 200, 255))
    save_png(dt, f"{TI}/detonator.png")
    # circuit board
    c = item_canvas()
    d = ImageDraw.Draw(c)
    d.rectangle([2, 3, 13, 12], fill=(30, 110, 50, 255))
    for (x0, y0, x1, y1) in [(3, 5, 8, 5), (8, 5, 8, 9), (8, 9, 12, 9), (4, 11, 10, 11), (11, 4, 11, 7)]:
        d.line([(x0, y0), (x1, y1)], fill=(210, 170, 70, 255))
    d.rectangle([5, 7, 7, 9], fill=(30, 30, 34, 255))
    save_png(outline(c), f"{TI}/circuit_board.png")
    # guidance computer: a grey box with a green screen
    g = box_icon((150, 156, 164), (60, 220, 90), True)
    save_png(g, f"{TI}/guidance_computer.png")
    # missile casing: a long white tube
    mc = item_canvas()
    px = mc.load()
    for i in range(2, 14):
        for w in range(-2, 3):
            x, y = i + w, 15 - i
            if 0 <= x < 16 and 0 <= y < 16:
                k = 1.2 if w <= -1 else 0.75 if w >= 2 else 1.0
                px[x, y] = mul((220, 222, 226), k)
    save_png(outline(mc), f"{TI}/missile_casing.png")
    # rocket motor: a nozzle
    rm = item_canvas()
    d = ImageDraw.Draw(rm)
    d.rectangle([5, 2, 10, 9], fill=(150, 155, 162, 255))
    d.polygon([(5, 9), (10, 9), (13, 14), (2, 14)], fill=(70, 72, 78, 255))
    d.line([(5, 2), (5, 9)], fill=(190, 195, 200, 255))
    save_png(outline(rm), f"{TI}/rocket_motor.png")
    # HE warhead: a cone
    hw = item_canvas()
    d = ImageDraw.Draw(hw)
    d.polygon([(8, 1), (12, 10), (12, 14), (4, 14), (4, 10)], fill=(110, 120, 70, 255))
    d.line([(8, 1), (5, 10)], fill=(150, 160, 100, 255))
    d.rectangle([4, 11, 12, 11], fill=(230, 184, 28, 255))
    save_png(outline(hw), f"{TI}/he_warhead.png")
    save_png(sphere((176, 190, 176), ring=(120, 132, 120, 255)), f"{TI}/neutron_reflector.png")
    save_png(sphere(M["u235"]), f"{TI}/u235_core.png")
    save_png(sphere((96, 90, 100), ring=(180, 70, 60, 255)), f"{TI}/plutonium_core.png")
    # gun-type assembly: a tube with a green core
    gt = item_canvas()
    px = gt.load()
    for i in range(1, 15):
        for w in range(-2, 3):
            x, y = i + w, 15 - i
            if 0 <= x < 16 and 0 <= y < 16:
                k = 1.2 if w <= -1 else 0.7 if w >= 2 else 1.0
                px[x, y] = mul((120, 124, 130), k)
    for i in range(9, 13):
        px[i, 15 - i] = mul(M["u235"], 1.1)
    save_png(outline(gt), f"{TI}/gun_type_assembly.png")
    # implosion assembly: a sphere tiled with lenses
    ia = sphere((176, 160, 110), shine=False)
    px = ia.load()
    for y in range(16):
        for x in range(16):
            if px[x, y][3] and px[x, y] != (24, 24, 24, 255) and ((x // 3 + y // 3) % 2 == 0):
                px[x, y] = mul(px[x, y], 0.75)
    px[7, 7] = px[8, 8] = (110, 108, 116, 255)
    save_png(ia, f"{TI}/implosion_assembly.png")
    # geiger counter
    gc = item_canvas()
    d = ImageDraw.Draw(gc)
    d.rectangle([3, 4, 12, 13], fill=(214, 186, 40, 255))
    d.rectangle([5, 6, 10, 9], fill=(230, 230, 210, 255))
    d.line([(7, 9), (9, 6)], fill=(200, 30, 30, 255))
    d.line([(12, 6), (15, 3)], fill=(60, 60, 60, 255))
    d.ellipse([4, 10, 6, 12], fill=(40, 40, 40, 255))
    save_png(outline(gc), f"{TI}/geiger_counter.png")
    # hazmat pieces
    Y, G, B = (220, 190, 40), (40, 44, 48), (70, 140, 200)
    hm = item_canvas()
    d = ImageDraw.Draw(hm)
    d.ellipse([3, 2, 12, 12], fill=Y + (255,))
    d.rectangle([5, 5, 10, 8], fill=B + (255,))
    d.rectangle([6, 11, 9, 13], fill=G + (255,))
    save_png(outline(hm), f"{TI}/hazmat_helmet.png")
    hs = item_canvas()
    d = ImageDraw.Draw(hs)
    d.polygon([(2, 3), (6, 2), (10, 2), (14, 3), (14, 7), (12, 7), (12, 14), (4, 14), (4, 7), (2, 7)], fill=Y + (255,))
    d.line([(8, 3), (8, 13)], fill=mul(Y, 0.7))
    save_png(outline(hs), f"{TI}/hazmat_suit.png")
    hl = item_canvas()
    d = ImageDraw.Draw(hl)
    d.polygon([(4, 2), (12, 2), (12, 14), (9, 14), (8, 6), (7, 14), (4, 14)], fill=Y + (255,))
    save_png(outline(hl), f"{TI}/hazmat_leggings.png")
    hb = item_canvas()
    d = ImageDraw.Draw(hb)
    d.rectangle([2, 8, 6, 13], fill=G + (255,))
    d.rectangle([9, 8, 13, 13], fill=G + (255,))
    d.rectangle([2, 8, 6, 9], fill=Y + (255,))
    d.rectangle([9, 8, 13, 9], fill=Y + (255,))
    save_png(outline(hb), f"{TI}/hazmat_boots.png")
    # Rad-X: a pill bottle; RadAway: an IV bag
    rx = item_canvas()
    d = ImageDraw.Draw(rx)
    d.rectangle([5, 4, 10, 13], fill=(210, 120, 40, 255))
    d.rectangle([4, 2, 11, 4], fill=(240, 240, 240, 255))
    d.rectangle([5, 7, 10, 10], fill=(240, 240, 240, 255))
    save_png(outline(rx), f"{TI}/rad_x.png")
    ra = item_canvas()
    d = ImageDraw.Draw(ra)
    d.rounded_rectangle([4, 3, 11, 12], 2, fill=(200, 90, 40, 220))
    d.rectangle([6, 5, 9, 7], fill=(250, 250, 250, 255))
    d.line([(8, 12), (8, 15)], fill=(220, 220, 220, 255))
    save_png(outline(ra), f"{TI}/radaway.png")


def armor_layers():
    """64x32 armour layers for the hazmat suit (yellow rubber, dark seams, blue visor)."""
    Y, S, V = (218, 188, 42), (150, 128, 24), (70, 140, 200)
    for layer in (1, 2):
        im = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
        px = im.load()
        r = random.Random(layer)

        def rect(x0, y0, w, h, c):
            for y in range(y0, y0 + h):
                for x in range(x0, x0 + w):
                    k = 1 + r.uniform(-0.05, 0.05)
                    px[x, y] = mul(c, k)

        if layer == 1:
            rect(0, 0, 32, 16, Y)        # head
            rect(32, 0, 32, 16, Y)       # hat layer
            rect(8, 8, 8, 8, Y)
            rect(9, 10, 6, 3, V)         # visor (front of the head)
            rect(16, 16, 24, 16, Y)      # body
            rect(40, 16, 16, 16, Y)      # arms
            rect(0, 16, 16, 16, (40, 44, 48))  # boots
            for x in range(16, 40):
                px[x, 20] = S + (255,)
        else:
            rect(16, 16, 24, 16, Y)      # waist
            rect(0, 16, 16, 16, Y)       # legs
            for y in range(16, 32):
                px[4, y] = S + (255,)
        save_png(im, f"{A}/textures/models/armor/hazmat_layer_{layer}.png")


# ---------------------------------------------------------------- models and blockstates

ORES = ["uranium_ore", "deepslate_uranium_ore", "lead_ore", "deepslate_lead_ore", "titanium_ore", "deepslate_titanium_ore",
        "beryllium_ore", "deepslate_beryllium_ore", "sulfur_ore", "deepslate_sulfur_ore"]
STORAGE = {"uranium_block": "uranium", "lead_block": "lead", "titanium_block": "titanium", "steel_block": "steel"}
MACHINES = ["combustion_generator", "battery_box", "centrifuge", "nuclear_reactor"]
ITEMS = ["raw_uranium", "raw_lead", "raw_titanium", "raw_beryllium", "sulfur", "uranium_ingot", "lead_ingot", "titanium_ingot",
         "beryllium_ingot", "steel_blend", "steel_ingot", "steel_sheet", "titanium_sheet", "lead_sheet", "u235_nugget", "u238_nugget",
         "plutonium_nugget", "u235_ingot", "u238_ingot", "plutonium_ingot", "empty_fuel_rod", "uranium_fuel_rod", "depleted_fuel_rod",
         "nuclear_waste", "solid_propellant", "he_charge", "explosive_lens", "detonator", "circuit_board", "guidance_computer",
         "missile_casing", "rocket_motor", "he_warhead", "neutron_reflector", "u235_core", "plutonium_core", "gun_type_assembly",
         "implosion_assembly", "geiger_counter", "hazmat_helmet", "hazmat_suit", "hazmat_leggings", "hazmat_boots", "rad_x", "radaway"]


def models():
    for b in ORES + list(STORAGE):
        save_json(f"{MB}/{b}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": f"cataclysmx:block/{b}"}})
        save_json(f"{BS}/{b}.json", {"variants": {"": {"model": f"cataclysmx:block/{b}"}}})
        save_json(f"{MI}/{b}.json", {"parent": f"cataclysmx:block/{b}"})
    for m in MACHINES:
        top = f"cataclysmx:block/{m}_top"
        side = f"cataclysmx:block/{m}_side"
        front = f"cataclysmx:block/{m}_front" if m != "battery_box" else side
        for on in (False, True):
            fr = front + ("_on" if on and m != "battery_box" else "")
            save_json(f"{MB}/{m}{'_on' if on else ''}.json", {"parent": "minecraft:block/orientable",
                                                               "textures": {"top": top, "front": fr, "side": side}})
        variants = {}
        for face, rot in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
            for on in ("false", "true"):
                v = {"model": f"cataclysmx:block/{m}{'_on' if on == 'true' else ''}"}
                if rot:
                    v["y"] = rot
                variants[f"active={on},facing={face}"] = v
        save_json(f"{BS}/{m}.json", {"variants": variants})
        save_json(f"{MI}/{m}.json", {"parent": f"cataclysmx:block/{m}"})
    # solar panel: a 6-pixel slab
    save_json(f"{MB}/solar_panel.json", {"parent": "minecraft:block/block", "textures": {
        "top": "cataclysmx:block/solar_panel_top", "side": "cataclysmx:block/solar_panel_side", "particle": "cataclysmx:block/solar_panel_side"},
        "elements": [{"from": [0, 0, 0], "to": [16, 6, 16], "faces": {
            "up": {"texture": "#top"}, "down": {"texture": "#side", "cullface": "down"},
            "north": {"texture": "#side", "uv": [0, 10, 16, 16]}, "south": {"texture": "#side", "uv": [0, 10, 16, 16]},
            "east": {"texture": "#side", "uv": [0, 10, 16, 16]}, "west": {"texture": "#side", "uv": [0, 10, 16, 16]}}}]})
    save_json(f"{BS}/solar_panel.json", {"variants": {f"active={a},facing={f}": {"model": "cataclysmx:block/solar_panel"}
                                                       for a in ("false", "true") for f in ("north", "east", "south", "west")}})
    save_json(f"{MI}/solar_panel.json", {"parent": "cataclysmx:block/solar_panel"})
    # power cable: a core and six arms (multipart)
    tex = {"cable": "cataclysmx:block/power_cable", "particle": "cataclysmx:block/power_cable"}
    save_json(f"{MB}/power_cable_core.json", {"textures": tex, "elements": [
        {"from": [5.5, 5.5, 5.5], "to": [10.5, 10.5, 10.5], "faces": {d: {"texture": "#cable"} for d in ("north", "south", "east", "west", "up", "down")}}]})
    save_json(f"{MB}/power_cable_arm.json", {"textures": tex, "elements": [
        {"from": [5.5, 5.5, 0], "to": [10.5, 10.5, 5.5], "faces": {
            "north": {"texture": "#cable", "cullface": "north"}, "east": {"texture": "#cable", "uv": [0, 5, 6, 10]},
            "west": {"texture": "#cable", "uv": [0, 5, 6, 10]}, "up": {"texture": "#cable", "uv": [5, 0, 10, 6]},
            "down": {"texture": "#cable", "uv": [5, 0, 10, 6]}}}]})
    parts = [{"apply": {"model": "cataclysmx:block/power_cable_core"}}]
    rots = {"north": {}, "south": {"y": 180}, "east": {"y": 90}, "west": {"y": 270}, "up": {"x": 270}, "down": {"x": 90}}
    for side, r in rots.items():
        parts.append({"when": {side: "true"}, "apply": dict({"model": "cataclysmx:block/power_cable_arm"}, **r)})
    save_json(f"{BS}/power_cable.json", {"multipart": parts})
    save_json(f"{MI}/power_cable.json", {"parent": "minecraft:item/generated", "textures": {"layer0": "cataclysmx:block/power_cable"}})
    for i in ITEMS:
        save_json(f"{MI}/{i}.json", {"parent": "minecraft:item/handheld" if i == "geiger_counter" else "minecraft:item/generated",
                                     "textures": {"layer0": f"cataclysmx:item/{i}"}})


# ---------------------------------------------------------------- loot, tags, worldgen

DROPS = {"uranium": "raw_uranium", "lead": "raw_lead", "titanium": "raw_titanium", "beryllium": "raw_beryllium", "sulfur": "sulfur"}


def loot():
    for b in ORES:
        metal = b.replace("deepslate_", "").replace("_ore", "")
        drop = DROPS[metal]
        count = {"type": "minecraft:uniform", "min": 2, "max": 4} if metal == "sulfur" else None
        entry_drop = {"type": "minecraft:item", "name": f"cataclysmx:{drop}", "functions": (
            [{"function": "minecraft:set_count", "count": count}] if count else []) + [
            {"function": "minecraft:apply_bonus", "enchantment": "minecraft:fortune", "formula": "minecraft:ore_drops"},
            {"function": "minecraft:explosion_decay"}]}
        save_json(f"{D}/loot_tables/blocks/{b}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{
            "type": "minecraft:alternatives", "children": [
                {"type": "minecraft:item", "name": f"cataclysmx:{b}", "conditions": [{"condition": "minecraft:match_tool", "predicate": {
                    "enchantments": [{"enchantment": "minecraft:silk_touch", "levels": {"min": 1}}]}}]},
                entry_drop]}]}]})
    for b in list(STORAGE) + MACHINES + ["solar_panel", "power_cable"]:
        save_json(f"{D}/loot_tables/blocks/{b}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [
            {"type": "minecraft:item", "name": f"cataclysmx:{b}"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})


def merge_tag(path, values):
    vals = []
    if os.path.exists(path):
        with open(path) as f:
            vals = json.load(f).get("values", [])
    for v in values:
        if v not in vals:
            vals.append(v)
    save_json(path, {"replace": False, "values": vals})


def tags():
    blocks = [f"cataclysmx:{b}" for b in ORES + list(STORAGE) + MACHINES + ["solar_panel"]]
    merge_tag(f"{ROOT}/data/minecraft/tags/blocks/mineable/pickaxe.json", blocks + ["cataclysmx:power_cable"])
    iron = [f"cataclysmx:{b}" for b in ORES if "uranium" in b or "titanium" in b or "beryllium" in b] + \
           [f"cataclysmx:{b}" for b in STORAGE] + [f"cataclysmx:{m}" for m in MACHINES]
    stone = [f"cataclysmx:{b}" for b in ORES if "lead" in b or "sulfur" in b] + ["cataclysmx:solar_panel"]
    merge_tag(f"{ROOT}/data/minecraft/tags/blocks/needs_iron_tool.json", iron)
    merge_tag(f"{ROOT}/data/minecraft/tags/blocks/needs_stone_tool.json", stone)
    F = f"{ROOT}/data/forge/tags"
    for metal in ("uranium", "lead", "titanium", "beryllium", "sulfur"):
        ores = [f"cataclysmx:{metal}_ore", f"cataclysmx:deepslate_{metal}_ore"]
        merge_tag(f"{F}/blocks/ores/{metal}.json", ores)
        merge_tag(f"{F}/items/ores/{metal}.json", ores)
        merge_tag(f"{F}/blocks/ores.json", [f"#forge:ores/{metal}"])
        merge_tag(f"{F}/items/ores.json", [f"#forge:ores/{metal}"])
    for metal in ("uranium", "lead", "titanium", "beryllium", "steel"):
        merge_tag(f"{F}/items/ingots/{metal}.json", [f"cataclysmx:{metal}_ingot"])
        merge_tag(f"{F}/items/ingots.json", [f"#forge:ingots/{metal}"])
    for metal in ("uranium", "lead", "titanium", "beryllium"):
        merge_tag(f"{F}/items/raw_materials/{metal}.json", [f"cataclysmx:raw_{metal}"])
    for metal in ("steel", "titanium", "lead"):
        merge_tag(f"{F}/items/plates/{metal}.json", [f"cataclysmx:{metal}_sheet"])
    merge_tag(f"{F}/items/dusts/sulfur.json", ["cataclysmx:sulfur"])
    for b, metal in STORAGE.items():
        merge_tag(f"{F}/blocks/storage_blocks/{metal}.json", [f"cataclysmx:{b}"])
        merge_tag(f"{F}/items/storage_blocks/{metal}.json", [f"cataclysmx:{b}"])
    merge_tag(f"{ROOT}/data/minecraft/tags/items/trimmable_armor.json",
              ["cataclysmx:hazmat_helmet", "cataclysmx:hazmat_suit", "cataclysmx:hazmat_leggings", "cataclysmx:hazmat_boots"])


# (ore, size, veins per chunk, min y, max y, deepslate variant, trapezoid?)
VEINS = {
    "uranium": (6, 4, -48, 40, True),
    "lead": (9, 7, -32, 72, True),
    "titanium": (6, 5, -64, 24, True),
    "beryllium": (4, 3, -64, 8, True),
    "sulfur": (10, 5, -64, -8, False),
}


def worldgen():
    names = []
    for metal, (size, count, lo, hi, tri) in VEINS.items():
        cf = f"{D}/worldgen/configured_feature/ore_{metal}.json"
        save_json(cf, {"type": "minecraft:ore", "config": {"size": size, "discard_chance_on_air_exposure": 0.0, "targets": [
            {"target": {"predicate_type": "minecraft:tag_match", "tag": "minecraft:stone_ore_replaceables"},
             "state": {"Name": f"cataclysmx:{metal}_ore"}},
            {"target": {"predicate_type": "minecraft:tag_match", "tag": "minecraft:deepslate_ore_replaceables"},
             "state": {"Name": f"cataclysmx:deepslate_{metal}_ore"}}]}})
        height = {"type": "minecraft:trapezoid" if tri else "minecraft:uniform",
                  "min_inclusive": {"absolute": lo}, "max_inclusive": {"absolute": hi}}
        save_json(f"{D}/worldgen/placed_feature/ore_{metal}.json", {"feature": f"cataclysmx:ore_{metal}", "placement": [
            {"type": "minecraft:count", "count": count}, {"type": "minecraft:in_square"},
            {"type": "minecraft:height_range", "height": height}, {"type": "minecraft:biome"}]})
        names.append(f"cataclysmx:ore_{metal}")
    save_json(f"{D}/forge/biome_modifier/add_ores.json", {"type": "forge:add_features", "biomes": "#minecraft:is_overworld",
                                                           "features": names, "step": "underground_ores"})
    save_json(f"{D}/damage_type/radiation.json", {"message_id": "cataclysmx.radiation", "exhaustion": 0.0, "scaling": "never"})
    merge_tag(f"{ROOT}/data/minecraft/tags/damage_type/bypasses_armor.json", ["cataclysmx:radiation"])


# ---------------------------------------------------------------- recipes

def key(**k):
    out = {}
    for c, v in k.items():
        out[c] = {"tag": v[1:]} if v.startswith("#") else {"item": v if ":" in v else f"cataclysmx:{v}"}
    return out


def shaped(name, pattern, keys, result, count=1, cat="misc"):
    save_json(f"{D}/recipes/{name}.json", {"type": "minecraft:crafting_shaped", "category": cat, "pattern": pattern,
                                           "key": key(**keys), "result": {"item": result if ":" in result else f"cataclysmx:{result}", "count": count}})


def shapeless(name, ingredients, result, count=1, cat="misc"):
    ing = [{"tag": i[1:]} if i.startswith("#") else {"item": i if ":" in i else f"cataclysmx:{i}"} for i in ingredients]
    save_json(f"{D}/recipes/{name}.json", {"type": "minecraft:crafting_shapeless", "category": cat, "ingredients": ing,
                                           "result": {"item": f"cataclysmx:{result}", "count": count}})


def cook(name, ingredient, result, xp=0.7, blast=True, smelt=True, time=200):
    ing = {"tag": ingredient[1:]} if ingredient.startswith("#") else {"item": ingredient if ":" in ingredient else f"cataclysmx:{ingredient}"}
    if smelt:
        save_json(f"{D}/recipes/{name}_from_smelting.json", {"type": "minecraft:smelting", "category": "misc", "ingredient": ing,
                                                             "result": f"cataclysmx:{result}", "experience": xp, "cookingtime": time})
    if blast:
        save_json(f"{D}/recipes/{name}_from_blasting.json", {"type": "minecraft:blasting", "category": "misc", "ingredient": ing,
                                                             "result": f"cataclysmx:{result}", "experience": xp, "cookingtime": time // 2})


def recipes():
    for metal in ("uranium", "lead", "titanium", "beryllium"):
        cook(f"{metal}_ingot_from_raw", f"raw_{metal}", f"{metal}_ingot")
        cook(f"{metal}_ingot_from_ore", f"#forge:ores/{metal}", f"{metal}_ingot")
    cook("steel_ingot", "steel_blend", "steel_ingot", xp=0.5, smelt=True, time=300)
    shapeless("steel_blend", ["minecraft:iron_ingot", "minecraft:coal", "minecraft:coal"], "steel_blend")
    shapeless("steel_blend_charcoal", ["minecraft:iron_ingot", "minecraft:charcoal", "minecraft:charcoal"], "steel_blend")
    for b, metal in STORAGE.items():
        shaped(b, ["III", "III", "III"], {"I": f"{metal}_ingot"}, b, cat="building")
        shapeless(f"{metal}_ingot_from_block", [b], f"{metal}_ingot", 9)
    for metal in ("u235", "u238", "plutonium"):
        shaped(f"{metal}_ingot", ["NNN", "NNN", "NNN"], {"N": f"{metal}_nugget"}, f"{metal}_ingot")
        shapeless(f"{metal}_nugget_from_ingot", [f"{metal}_ingot"], f"{metal}_nugget", 9)
    for metal in ("steel", "titanium", "lead"):
        shaped(f"{metal}_sheet", ["II", "II"], {"I": f"{metal}_ingot"}, f"{metal}_sheet", 3)
    # the fuel cycle
    shaped("empty_fuel_rod", ["S", "G", "S"], {"S": "steel_sheet", "G": "minecraft:glass"}, "empty_fuel_rod", 2)
    shapeless("uranium_fuel_rod", ["empty_fuel_rod", "uranium_ingot", "uranium_ingot", "uranium_ingot"], "uranium_fuel_rod")
    # parts
    shapeless("solid_propellant", ["minecraft:gunpowder", "minecraft:gunpowder", "sulfur", "minecraft:coal"], "solid_propellant", 2)
    shapeless("he_charge", ["minecraft:tnt", "sulfur", "minecraft:gunpowder"], "he_charge", 2)
    shaped("explosive_lens", [" H ", "HLH", " H "], {"H": "he_charge", "L": "lead_sheet"}, "explosive_lens")
    shaped("detonator", ["CRC", " I "], {"C": "minecraft:copper_ingot", "R": "minecraft:redstone", "I": "minecraft:iron_ingot"}, "detonator", 2)
    shaped("circuit_board", ["CRC", "GQG", "CRC"], {"C": "minecraft:copper_ingot", "R": "minecraft:redstone",
                                                     "G": "minecraft:gold_nugget", "Q": "minecraft:quartz"}, "circuit_board", 2)
    shaped("guidance_computer", ["TCT", "CPC", "TCT"], {"T": "titanium_sheet", "C": "circuit_board", "P": "minecraft:compass"}, "guidance_computer")
    shaped("missile_casing", ["T", "T", "T"], {"T": "titanium_sheet"}, "missile_casing")
    shaped("rocket_motor", [" S ", "SPS", "S S"], {"S": "steel_sheet", "P": "solid_propellant"}, "rocket_motor")
    shaped("he_warhead", [" S ", "SHS", "SHS"], {"S": "steel_sheet", "H": "he_charge"}, "he_warhead")
    shaped("neutron_reflector", ["BB", "BB"], {"B": "beryllium_ingot"}, "neutron_reflector")
    shaped("u235_core", [" U ", "ULU", " U "], {"U": "u235_ingot", "L": "lead_sheet"}, "u235_core")
    shaped("plutonium_core", [" P ", "PBP", " P "], {"P": "plutonium_ingot", "B": "beryllium_ingot"}, "plutonium_core")
    shaped("gun_type_assembly", ["SHS", "SCS", "SDS"], {"S": "steel_sheet", "H": "he_charge", "C": "u235_core", "D": "detonator"}, "gun_type_assembly")
    shaped("implosion_assembly", ["LRL", "LCL", "LDL"], {"L": "explosive_lens", "R": "neutron_reflector", "C": "plutonium_core",
                                                          "D": "detonator"}, "implosion_assembly")
    # missiles (replacing the old vanilla-only recipes)
    shaped("missile", [" W ", "BGB", " M "], {"W": "he_warhead", "B": "missile_casing", "G": "guidance_computer", "M": "rocket_motor"},
           "missile", cat="combat")
    shaped("tactical_nuke", [" W ", "BGB", "BMB"], {"W": "gun_type_assembly", "B": "missile_casing", "G": "guidance_computer",
                                                    "M": "rocket_motor"}, "tactical_nuke", cat="combat")
    shaped("nuclear_missile", ["BWB", "BGB", "MBM"], {"W": "implosion_assembly", "B": "missile_casing", "G": "guidance_computer",
                                                      "M": "rocket_motor"}, "nuclear_missile", cat="combat")
    # launch infrastructure that had no recipe yet
    shaped("launch_pad", ["HSH", "SBS", "HSH"], {"H": "hazard_block", "S": "steel_sheet", "B": "steel_block"}, "launch_pad", cat="building")
    shaped("strike_control", ["CCC", "SGS", "SRS"], {"C": "circuit_board", "S": "steel_sheet", "G": "minecraft:glass_pane",
                                                     "R": "minecraft:redstone_block"}, "strike_control")
    shapeless("link", ["circuit_board", "minecraft:redstone", "minecraft:iron_ingot"], "link")
    # radiation gear
    shaped("geiger_counter", [" G ", "SCS", "SRS"], {"G": "minecraft:glass_pane", "S": "steel_sheet", "C": "circuit_board",
                                                     "R": "minecraft:redstone"}, "geiger_counter", cat="equipment")
    shaped("hazmat_helmet", ["LWL", "WGW"], {"L": "lead_sheet", "W": "minecraft:yellow_wool", "G": "minecraft:glass_pane"}, "hazmat_helmet", cat="equipment")
    shaped("hazmat_suit", ["W W", "LWL", "WLW"], {"L": "lead_sheet", "W": "minecraft:yellow_wool"}, "hazmat_suit", cat="equipment")
    shaped("hazmat_leggings", ["WLW", "W W", "W W"], {"L": "lead_sheet", "W": "minecraft:yellow_wool"}, "hazmat_leggings", cat="equipment")
    shaped("hazmat_boots", ["W W", "L L"], {"L": "lead_sheet", "W": "minecraft:black_wool"}, "hazmat_boots", cat="equipment")
    shapeless("rad_x", ["minecraft:dried_kelp", "minecraft:sugar", "minecraft:lapis_lazuli"], "rad_x", 2)
    shapeless("radaway", ["minecraft:glass_bottle", "minecraft:honey_bottle", "minecraft:glowstone_dust", "minecraft:dried_kelp"], "radaway")
    # power and machines
    shaped("combustion_generator", ["SSS", "SFS", "SRS"], {"S": "steel_sheet", "F": "minecraft:furnace", "R": "minecraft:redstone"},
           "combustion_generator")
    shaped("solar_panel", ["GGG", "LCL", "SSS"], {"G": "minecraft:glass", "L": "minecraft:lapis_lazuli", "C": "circuit_board",
                                                  "S": "steel_sheet"}, "solar_panel")
    shaped("battery_box", ["SRS", "RCR", "SRS"], {"S": "steel_sheet", "R": "minecraft:redstone_block", "C": "circuit_board"}, "battery_box")
    shaped("power_cable", ["KKK", "CCC", "KKK"], {"K": "minecraft:dried_kelp", "C": "minecraft:copper_ingot"}, "power_cable", 12)
    shaped("centrifuge", ["SCS", "TPT", "SRS"], {"S": "steel_sheet", "C": "circuit_board", "T": "titanium_sheet", "P": "minecraft:piston",
                                                 "R": "minecraft:redstone_block"}, "centrifuge")
    shaped("nuclear_reactor", ["LSL", "SCS", "LSL"], {"L": "lead_block", "S": "steel_sheet", "C": "circuit_board"}, "nuclear_reactor")


# ---------------------------------------------------------------- language

LANG = {
    "itemGroup.cataclysmx_nuclear": "CATACLYSM: Nuclear",
    "block.cataclysmx.uranium_ore": "Uranium Ore", "block.cataclysmx.deepslate_uranium_ore": "Deepslate Uranium Ore",
    "block.cataclysmx.lead_ore": "Lead Ore", "block.cataclysmx.deepslate_lead_ore": "Deepslate Lead Ore",
    "block.cataclysmx.titanium_ore": "Titanium Ore", "block.cataclysmx.deepslate_titanium_ore": "Deepslate Titanium Ore",
    "block.cataclysmx.beryllium_ore": "Beryllium Ore", "block.cataclysmx.deepslate_beryllium_ore": "Deepslate Beryllium Ore",
    "block.cataclysmx.sulfur_ore": "Sulfur Ore", "block.cataclysmx.deepslate_sulfur_ore": "Deepslate Sulfur Ore",
    "block.cataclysmx.uranium_block": "Block of Uranium", "block.cataclysmx.lead_block": "Block of Lead",
    "block.cataclysmx.titanium_block": "Block of Titanium", "block.cataclysmx.steel_block": "Block of Steel",
    "block.cataclysmx.combustion_generator": "Combustion Generator", "block.cataclysmx.solar_panel": "Solar Panel",
    "block.cataclysmx.battery_box": "Battery Box", "block.cataclysmx.power_cable": "Power Cable",
    "block.cataclysmx.centrifuge": "Gas Centrifuge", "block.cataclysmx.nuclear_reactor": "Nuclear Reactor",
    "item.cataclysmx.raw_uranium": "Raw Uranium", "item.cataclysmx.raw_lead": "Raw Lead", "item.cataclysmx.raw_titanium": "Raw Titanium",
    "item.cataclysmx.raw_beryllium": "Raw Beryllium", "item.cataclysmx.sulfur": "Sulfur",
    "item.cataclysmx.uranium_ingot": "Uranium Ingot", "item.cataclysmx.lead_ingot": "Lead Ingot",
    "item.cataclysmx.titanium_ingot": "Titanium Ingot", "item.cataclysmx.beryllium_ingot": "Beryllium Ingot",
    "item.cataclysmx.steel_blend": "Steel Blend", "item.cataclysmx.steel_ingot": "Steel Ingot",
    "item.cataclysmx.steel_sheet": "Steel Sheet", "item.cataclysmx.titanium_sheet": "Titanium Sheet", "item.cataclysmx.lead_sheet": "Lead Sheet",
    "item.cataclysmx.u235_nugget": "Uranium-235 Nugget", "item.cataclysmx.u238_nugget": "Uranium-238 Nugget",
    "item.cataclysmx.plutonium_nugget": "Plutonium-239 Nugget", "item.cataclysmx.u235_ingot": "Uranium-235 Ingot",
    "item.cataclysmx.u238_ingot": "Uranium-238 Ingot", "item.cataclysmx.plutonium_ingot": "Plutonium-239 Ingot",
    "item.cataclysmx.empty_fuel_rod": "Empty Fuel Rod", "item.cataclysmx.uranium_fuel_rod": "Uranium Fuel Rod",
    "item.cataclysmx.depleted_fuel_rod": "Depleted Fuel Rod", "item.cataclysmx.nuclear_waste": "Nuclear Waste",
    "item.cataclysmx.solid_propellant": "Solid Propellant", "item.cataclysmx.he_charge": "High-Explosive Charge",
    "item.cataclysmx.explosive_lens": "Explosive Lens", "item.cataclysmx.detonator": "Detonator",
    "item.cataclysmx.circuit_board": "Circuit Board", "item.cataclysmx.guidance_computer": "Guidance Computer",
    "item.cataclysmx.missile_casing": "Missile Casing", "item.cataclysmx.rocket_motor": "Rocket Motor",
    "item.cataclysmx.he_warhead": "HE Warhead", "item.cataclysmx.neutron_reflector": "Neutron Reflector",
    "item.cataclysmx.u235_core": "Uranium-235 Core", "item.cataclysmx.plutonium_core": "Plutonium Core",
    "item.cataclysmx.gun_type_assembly": "Gun-Type Assembly", "item.cataclysmx.implosion_assembly": "Implosion Assembly",
    "item.cataclysmx.geiger_counter": "Geiger Counter", "item.cataclysmx.hazmat_helmet": "Hazmat Helmet",
    "item.cataclysmx.hazmat_suit": "Hazmat Suit", "item.cataclysmx.hazmat_leggings": "Hazmat Leggings",
    "item.cataclysmx.hazmat_boots": "Hazmat Boots", "item.cataclysmx.rad_x": "Rad-X", "item.cataclysmx.radaway": "RadAway",
    "tooltip.cataclysmx.radioactive": "☢ Radioactive: %s RAD/s",
    "tooltip.cataclysmx.fuel_left": "Fuel left: %s%%",
    "tooltip.cataclysmx.hazmat": "Keeps out radiation (full suit: 97%)",
    "tooltip.cataclysmx.rad_x": "Halves radiation taken for 5 minutes",
    "tooltip.cataclysmx.radaway": "Flushes 250 RAD out of your body",
    "tooltip.cataclysmx.geiger": "Hold to hear and read radiation",
    "tooltip.cataclysmx.generator": "Burns furnace fuel: 60 FE/t",
    "tooltip.cataclysmx.solar": "15 FE/t in daylight under open sky",
    "tooltip.cataclysmx.battery": "Stores 2,000,000 FE",
    "tooltip.cataclysmx.centrifuge": "Enriches uranium, reprocesses spent fuel. 60 FE/t",
    "tooltip.cataclysmx.reactor": "Up to 150 FE/t per fuel rod. Keep it cool with water!",
    "tooltip.cataclysmx.cable": "Carries 2000 FE/t",
    "message.cataclysmx.geiger": "☢ %s RAD/s  |  Dose: %s RAD",
    "message.cataclysmx.energy": "Energy: %s / %s FE",
    "message.cataclysmx.solar": "Making %s FE/t  |  %s / %s FE",
    "message.cataclysmx.reactor": "Heat %s  |  Control rods %s/10  |  %s FE/t",
    "message.cataclysmx.meltdown": "☢ A nuclear reactor melted down at %s %s %s!",
    "death.attack.cataclysmx.radiation": "%1$s died of radiation poisoning",
    "death.attack.cataclysmx.radiation.player": "%1$s died of radiation poisoning",
    "gui.cataclysmx.rods_out": "Withdraw control rods (more power, more heat)",
    "gui.cataclysmx.rods_in": "Insert control rods (less power, less heat)",
    "gui.cataclysmx.scram": "SCRAM",
    "gui.cataclysmx.making": "+%s FE/t",
    "gui.cataclysmx.using": "-%s FE/t",
    "gui.cataclysmx.heat": "Heat %s%%",
    "gui.cataclysmx.heat_tip": "Core heat: %s%% (meltdown at 100%%). Water around the reactor: %s sides",
    "gui.cataclysmx.rods": "Control rods: %s%% inserted",
    "gui.cataclysmx.energy": "%s FE stored",
    "subtitles.cataclysmx.geiger": "Geiger counter clicks",
    "subtitles.cataclysmx.reactor_alarm": "Reactor alarm",
    "subtitles.cataclysmx.door_vault": "Vault door rumbles",
    "subtitles.cataclysmx.door_slide": "Blast door slides",
    "subtitles.cataclysmx.door_hatch": "Hatch swings",
}


def lang():
    path = f"{A}/lang/en_us.json"
    with open(path) as f:
        d = json.load(f)
    d.update(LANG)
    save_json(path, d)


def sounds_json():
    path = f"{A}/sounds.json"
    with open(path) as f:
        d = json.load(f)
    for name, sub in (("geiger.click", "geiger"), ("reactor.alarm", "reactor_alarm"), ("door.vault", "door_vault"),
                      ("door.slide", "door_slide"), ("door.hatch", "door_hatch")):
        files = [f"cataclysmx:{name.replace('.', '/')}"] if name != "geiger.click" else [f"cataclysmx:geiger/click{i}" for i in range(1, 4)]
        d[name] = {"subtitle": f"subtitles.cataclysmx.{sub}", "sounds": [{"name": n, "stream": name.startswith("door")} for n in files]}
    save_json(path, d)


# ---------------------------------------------------------------- doors

def door_textures():
    STEEL = (118, 124, 132)
    # frame: heavy dark steel with rivets and a hazard bevel
    fr = panel((92, 96, 104), 31)
    px = fr.load()
    for i in range(16):
        if (i // 2) % 2 == 0:
            px[i, 1] = (232, 184, 28, 255)
    save_png(fr, f"{TB}/door_frame.png")
    save_png(panel((70, 74, 80), 32, rivets=False), f"{TB}/door_recess.png")
    # vault face (64x64): a round steel door with rings, bolts and a big painted number
    S = 64
    vf = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    vp = vf.load()
    r = random.Random(33)
    for y in range(S):
        for x in range(S):
            d = math.hypot(x + 0.5 - S / 2, y + 0.5 - S / 2) / (S / 2)
            base = (150, 156, 166)
            k = 1 + r.uniform(-0.04, 0.04)
            if 0.86 < d <= 1.0:
                k *= 0.82          # outer bevel
            elif 0.58 < d <= 0.64 or 0.3 < d <= 0.34:
                k *= 0.7           # rings
            elif d <= 0.3:
                base = (176, 180, 186)
            light = 1.0 + 0.18 * ((S / 2 - x) + (S / 2 - y)) / S
            vp[x, y] = mul(base, k * light)
    for i in range(12):
        a = i * math.pi / 6
        bx, by = S / 2 + math.cos(a) * S * 0.37, S / 2 + math.sin(a) * S * 0.37
        for dy in range(-1, 2):
            for dx in range(-1, 2):
                vp[int(bx) + dx, int(by) + dy] = (90, 94, 100, 255) if abs(dx) + abs(dy) == 2 else (196, 200, 206, 255)
    # yellow and black hazard band round the hub
    for y in range(S):
        for x in range(S):
            d = math.hypot(x + 0.5 - S / 2, y + 0.5 - S / 2) / (S / 2)
            if 0.66 < d <= 0.78:
                a = math.atan2(y - S / 2, x - S / 2)
                vp[x, y] = (232, 184, 28, 255) if int((a + math.pi) / (math.pi / 10)) % 2 == 0 else (30, 30, 30, 255)
    d = ImageDraw.Draw(vf)
    # painted "CX" on the hub
    for (x0, y0, x1, y1) in [(24, 25, 26, 39), (24, 25, 31, 27), (24, 37, 31, 39)]:
        d.rectangle([x0, y0, x1, y1], fill=(232, 184, 28, 255))
    for i in range(15):
        d.point([(33 + i // 2, 25 + i), (40 - i // 2, 25 + i)], fill=(232, 184, 28, 255))
    save_png(vf, f"{TB}/vault_door_face.png")
    rim = Image.new("RGBA", (16, 16))
    rp = rim.load()
    for y in range(16):
        for x in range(16):
            rp[x, y] = mul(STEEL, 0.85 + 0.15 * (1 if y % 4 < 2 else 0) + r.uniform(-0.03, 0.03))
    save_png(rim, f"{TB}/vault_door_rim.png")
    # sliding leaf: grey steel, ribbed, hazard stripes along the meeting edge
    lf = panel((128, 134, 140), 34)
    px = lf.load()
    for y in (4, 11):
        for x in range(1, 15):
            px[x, y] = (96, 100, 108, 255)
            px[x, y + 1] = (160, 166, 172, 255)
    for y in range(16):
        for x in (14, 15):
            px[x, y] = (232, 184, 28, 255) if ((y + x) // 2) % 2 == 0 else (30, 30, 30, 255)
    save_png(lf, f"{TB}/blast_door_leaf.png")
    save_png(panel((100, 104, 112), 35, rivets=False), f"{TB}/blast_door_edge.png")
    # hatch lid (32x32 round) and collar
    hl = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    hp = hl.load()
    for y in range(32):
        for x in range(32):
            dd = math.hypot(x + 0.5 - 16, y + 0.5 - 16) / 16
            k = 0.8 if 0.85 < dd else 1.0
            if abs(x - 16) < 2 or abs(y - 16) < 2:
                k *= 1.15
            hp[x, y] = mul((112, 118, 98), k * (1 + r.uniform(-0.04, 0.04)))
    d = ImageDraw.Draw(hl)
    d.ellipse([11, 11, 20, 20], outline=(200, 200, 190, 255), width=2)
    save_png(hl, f"{TB}/hatch_lid.png")
    hf = panel((96, 100, 92), 36)
    save_png(hf, f"{TB}/hatch_frame.png")
    # hydraulic rams for the silo doors
    ram = Image.new("RGBA", (16, 16))
    rp = ram.load()
    for y in range(16):
        for x in range(16):
            rp[x, y] = mul((60, 64, 70), 0.85 + 0.3 * abs(math.sin(y / 15 * math.pi)))
    save_png(ram, f"{TB}/door_ram.png")
    rod = Image.new("RGBA", (16, 16))
    rp = rod.load()
    for y in range(16):
        for x in range(16):
            rp[x, y] = mul((210, 214, 220), 0.75 + 0.4 * abs(math.sin(y / 15 * math.pi)))
    save_png(rod, f"{TB}/door_rod.png")
    # item icons
    vi = vf.resize((16, 16), Image.LANCZOS)
    save_png(vi, f"{TI}/vault_door.png")
    si = item_canvas()
    dr = ImageDraw.Draw(si)
    dr.rectangle([1, 2, 14, 14], fill=(92, 96, 104, 255))
    dr.rectangle([3, 4, 7, 14], fill=(128, 134, 140, 255))
    dr.rectangle([8, 4, 12, 14], fill=(128, 134, 140, 255))
    for y in range(4, 15, 2):
        dr.point([(7, y), (8, y + 1)], fill=(232, 184, 28, 255))
    save_png(outline(si), f"{TI}/sliding_blast_door.png")
    save_png(hl.resize((16, 16), Image.LANCZOS), f"{TI}/bunker_hatch.png")


def door_data():
    for b in ("vault_door", "sliding_blast_door", "bunker_hatch"):
        save_json(f"{MB}/{b}.json", {"textures": {"particle": "cataclysmx:block/door_frame"}})
        save_json(f"{BS}/{b}.json", {"variants": {"": {"model": f"cataclysmx:block/{b}"}}})
        save_json(f"{MI}/{b}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"cataclysmx:item/{b}"}})
    merge_tag(f"{ROOT}/data/minecraft/tags/blocks/mineable/pickaxe.json", ["cataclysmx:vault_door", "cataclysmx:sliding_blast_door", "cataclysmx:bunker_hatch"])
    merge_tag(f"{ROOT}/data/minecraft/tags/blocks/needs_iron_tool.json", ["cataclysmx:vault_door", "cataclysmx:sliding_blast_door", "cataclysmx:bunker_hatch"])
    shaped("vault_door", ["SBS", "BCB", "SBS"], {"S": "steel_sheet", "B": "steel_block", "C": "circuit_board"}, "vault_door", cat="building")
    shaped("sliding_blast_door", ["SSS", "SCS", "SPS"], {"S": "steel_sheet", "C": "circuit_board", "P": "minecraft:piston"}, "sliding_blast_door", cat="building")
    shaped("bunker_hatch", [" S ", "STS", " S "], {"S": "steel_sheet", "T": "minecraft:iron_trapdoor"}, "bunker_hatch", cat="building")
    LANG.update({
        "block.cataclysmx.vault_door": "Vault Door", "block.cataclysmx.sliding_blast_door": "Sliding Blast Door",
        "block.cataclysmx.bunker_hatch": "Bunker Hatch",
        "tooltip.cataclysmx.door_vault": "5x5 cog door: pulls out and rolls aside. Hand or redstone.",
        "tooltip.cataclysmx.door_sliding": "5x4 door: two leaves slide into the wall. Hand or redstone.",
        "tooltip.cataclysmx.door_hatch": "3x3 floor hatch with a round lid. Hand or redstone.",
        "message.cataclysmx.door_blocked": "Not enough room for this door",
    })


if __name__ == "__main__":
    ore_cols = {"uranium": METALS["uranium"], "lead": (70, 76, 110), "titanium": (210, 214, 226), "beryllium": (170, 230, 180),
                "sulfur": METALS["sulfur"]}
    for i, (metal, col) in enumerate(ore_cols.items()):
        ore(f"{metal}_ore", col, False, 10 + i)
        ore(f"deepslate_{metal}_ore", col, True, 20 + i)
    for b, metal in STORAGE.items():
        metal_block(b, METALS[metal])
    machine_textures()
    items()
    armor_layers()
    models()
    loot()
    tags()
    worldgen()
    recipes()
    door_textures()
    door_data()
    lang()
    sounds_json()
    print("nuclear assets generated")
