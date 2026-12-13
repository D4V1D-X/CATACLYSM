#!/usr/bin/env python3
"""Generates the art, models and blockstates for the Launch Pad, the Strike Control console and the Link.

Run from the repository root: python3 tools/gen_strike.py
"""
import json
import math
import os
import random

from PIL import Image

ROOT = "src/main/resources/assets/cataclysmx"
TB = f"{ROOT}/textures/block"
TI = f"{ROOT}/textures/item"
MB = f"{ROOT}/models/block"
MI = f"{ROOT}/models/item"
BS = f"{ROOT}/blockstates"
rng = random.Random(7)


def save_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)


def clamp(v):
    return max(0, min(255, int(v)))


def noisy(img, amt, seed=1):
    r = random.Random(seed)
    px = img.load()
    for y in range(img.height):
        for x in range(img.width):
            c = px[x, y]
            if c[3] == 0:
                continue
            n = r.uniform(-amt, amt)
            px[x, y] = (clamp(c[0] + n), clamp(c[1] + n), clamp(c[2] + n), c[3])
    return img


def shade(c, k):
    return (clamp(c[0] * k), clamp(c[1] * k), clamp(c[2] * k), 255)


# ---------------------------------------------------------------- launch pad (80x80, cut into 25 tiles)

def launch_pad():
    S = 80
    im = Image.new("RGBA", (S, S), (168, 168, 162, 255))
    px = im.load()
    c = (S - 1) / 2.0
    YEL, BLK = (232, 184, 28, 255), (26, 26, 26, 255)
    for y in range(S):
        for x in range(S):
            base = (168, 168, 162, 255)
            # slab joints every 16 px (the tile edges)
            if x % 16 == 0 or y % 16 == 0:
                base = shade(base, 0.82)
            d = math.hypot(x - c, y - c)
            # soot around the deflector
            if 21 < d < 34:
                k = 1.0 - 0.45 * max(0.0, 1 - (d - 21) / 13) * (0.75 + 0.25 * math.sin(x * 0.9 + y * 0.4))
                base = shade(base, k)
            # painted landing ring
            if 30.0 <= d <= 32.0:
                base = YEL
            # hazard border
            edge = min(x, y, S - 1 - x, S - 1 - y)
            if edge < 5:
                base = YEL if ((x + y) // 4) % 2 == 0 else BLK
                if edge == 0:
                    base = shade(base, 0.7)
            px[x, y] = base
    # flame deflector: bolted rim and a dark radial grate
    for y in range(S):
        for x in range(S):
            d = math.hypot(x - c, y - c)
            a = math.atan2(y - c, x - c)
            if d <= 18.5:
                slot = (int((a + math.pi) / (2 * math.pi) * 24) % 2 == 0) and d > 5
                ring = int(d) % 4 == 0
                col = (52, 54, 58, 255) if (slot or ring) else (30, 31, 34, 255)
                if d < 4:
                    col = (74, 76, 80, 255)
                px[x, y] = col
            elif d <= 21.5:
                col = (118, 120, 124, 255)
                if d > 20.8:
                    col = (84, 86, 90, 255)
                if abs(d - 20) < 0.8 and int((a + math.pi) / (2 * math.pi) * 16 + 0.5) % 1 == 0 and \
                        abs(((a + math.pi) / (2 * math.pi) * 16) % 1 - 0.5) < 0.12:
                    col = (60, 62, 66, 255)
                px[x, y] = col
    # tie-down plates near the corners
    for (cx, cy) in [(11, 11), (68, 11), (11, 68), (68, 68)]:
        for y in range(cy - 3, cy + 4):
            for x in range(cx - 3, cx + 4):
                px[x, y] = (96, 98, 102, 255) if max(abs(x - cx), abs(y - cy)) < 3 else (64, 66, 70, 255)
        px[cx, cy] = (40, 40, 44, 255)
    noisy(im, 7, 3)
    for i in range(25):
        tx, ty = (i % 5) * 16, (i // 5) * 16
        im.crop((tx, ty, tx + 16, ty + 16)).save(f"{TB}/launch_pad_{i}.png")
    # side: steel lip over concrete (the pad is half a block tall: the lower half of the texture is used)
    side = Image.new("RGBA", (16, 16), (160, 160, 154, 255))
    sp = side.load()
    for y in range(16):
        for x in range(16):
            if y in (8, 9):
                sp[x, y] = (88, 90, 94, 255) if y == 8 else (64, 66, 70, 255)
            elif y < 8:
                sp[x, y] = (150, 150, 144, 255)
            if x % 16 == 0:
                sp[x, y] = shade(sp[x, y], 0.85)
    noisy(side, 6, 4).save(f"{TB}/launch_pad_side.png")
    # item icon: the pad from above
    icon = im.resize((16, 16), Image.BOX)
    ip = icon.load()
    for y in range(16):
        for x in range(16):
            r, g, b, a = ip[x, y]
            ip[x, y] = (clamp((r - 128) * 1.25 + 128), clamp((g - 128) * 1.25 + 128), clamp((b - 128) * 1.25 + 128), 255)
    icon.save(f"{TI}/launch_pad.png")

    for i in range(25):
        save_json(f"{MB}/launch_pad_{i}.json", {
            "parent": "block/block",
            "textures": {"particle": "cataclysmx:block/launch_pad_side", "top": f"cataclysmx:block/launch_pad_{i}",
                         "side": "cataclysmx:block/launch_pad_side"},
            "elements": [{
                "from": [0, 0, 0], "to": [16, 8, 16],
                "faces": {
                    "down": {"texture": "#side", "cullface": "down"},
                    "up": {"texture": "#top"},
                    "north": {"uv": [0, 8, 16, 16], "texture": "#side", "cullface": "north"},
                    "south": {"uv": [0, 8, 16, 16], "texture": "#side", "cullface": "south"},
                    "west": {"uv": [0, 8, 16, 16], "texture": "#side", "cullface": "west"},
                    "east": {"uv": [0, 8, 16, 16], "texture": "#side", "cullface": "east"},
                }}],
        })
    variants = {}
    for i in range(25):
        for p in ("false", "true"):
            variants[f"part={i},powered={p}"] = {"model": f"cataclysmx:block/launch_pad_{i}"}
    save_json(f"{BS}/launch_pad.json", {"variants": variants})
    save_json(f"{MI}/launch_pad.json", {"parent": "item/generated", "textures": {"layer0": "cataclysmx:item/launch_pad"}})


# ---------------------------------------------------------------- strike control

STEEL = (72, 78, 74, 255)
PANEL = (92, 98, 102, 255)
DARK = (28, 30, 32, 255)


def tex(name, fill=STEEL):
    im = Image.new("RGBA", (16, 16), fill)
    return im, im.load()


def bevel(p, base):
    for i in range(16):
        p[i, 0] = shade(base, 1.25)
        p[0, i] = shade(base, 1.18)
        p[i, 15] = shade(base, 0.6)
        p[15, i] = shade(base, 0.66)


def strike_control():
    im, p = tex("side")
    bevel(p, STEEL)
    for (x, y) in [(2, 2), (13, 2), (2, 13), (13, 13)]:
        p[x, y] = (40, 42, 44, 255)
    noisy(im, 5, 11).save(f"{TB}/strike_control_side.png")

    im, p = tex("back")
    bevel(p, STEEL)
    for y in range(3, 13, 2):
        for x in range(3, 13):
            p[x, y] = (34, 36, 38, 255)
    noisy(im, 5, 12).save(f"{TB}/strike_control_back.png")

    im, p = tex("front")
    bevel(p, STEEL)
    for y in (4, 6):
        for x in range(3, 13):
            p[x, y] = (38, 40, 42, 255)
    for x in range(16):
        for y in (13, 14):
            p[x, y] = (232, 184, 28, 255) if ((x + y) // 2) % 2 == 0 else (26, 26, 26, 255)
    noisy(im, 5, 13).save(f"{TB}/strike_control_front.png")

    # top, left: toggle switches with status lamps
    im, p = tex("top_left", PANEL)
    bevel(p, PANEL)
    for row in range(3):
        for col in range(4):
            x, y = 2 + col * 3, 2 + row * 4
            p[x, y + 2] = DARK
            p[x + 1, y + 2] = DARK
            p[x, y] = (210, 210, 205, 255)
            p[x, y + 1] = (160, 160, 156, 255)
            p[x + 1, y] = [(60, 220, 80, 255), (230, 60, 50, 255), (240, 200, 40, 255)][(row + col) % 3]
    noisy(im, 4, 14).save(f"{TB}/strike_control_top_left.png")

    # top, middle: keyboard and the guarded launch button
    im, p = tex("top_center", PANEL)
    bevel(p, PANEL)
    for y in range(9, 14):
        for x in range(2, 14):
            p[x, y] = DARK
    for ky in (9, 11, 13):
        for kx in range(2, 14, 2):
            p[kx, ky] = (186, 188, 186, 255)
    for y in range(2, 8):
        for x in range(5, 11):
            edge = x in (5, 10) or y in (2, 7)
            p[x, y] = ((232, 184, 28, 255) if (x + y) % 2 == 0 else (26, 26, 26, 255)) if edge else (200, 30, 26, 255)
    p[7, 4] = (255, 120, 110, 255)
    noisy(im, 4, 15).save(f"{TB}/strike_control_top_center.png")

    # top, right: dials and a key switch
    im, p = tex("top_right", PANEL)
    bevel(p, PANEL)
    for (cx, cy) in [(4, 4), (11, 4), (4, 11)]:
        for y in range(cy - 2, cy + 3):
            for x in range(cx - 2, cx + 3):
                if (x - cx) ** 2 + (y - cy) ** 2 <= 5:
                    p[x, y] = DARK
        p[cx, cy] = (200, 200, 196, 255)
        p[cx + 1, cy - 1] = (200, 200, 196, 255)
    for y in range(9, 14):
        for x in range(9, 14):
            p[x, y] = (176, 150, 60, 255) if (x, y) == (11, 11) else (52, 54, 58, 255)
    noisy(im, 4, 16).save(f"{TB}/strike_control_top_right.png")

    # the big screen: a green tactical map with a red target
    im, p = tex("screen", DARK)
    for y in range(1, 15):
        for x in range(1, 15):
            v = math.sin(x * 0.7) + math.cos(y * 0.55 + x * 0.2)
            g = 70 + int(30 * v)
            col = (12, clamp(g), 30, 255)
            if x % 4 == 0 or y % 4 == 0:
                col = (20, clamp(g + 30), 40, 255)
            p[x, y] = col
    for i in range(5, 12):
        p[i, 8] = (255, 60, 50, 255)
        p[8, i] = (255, 60, 50, 255)
    for (x, y) in [(3, 3), (12, 12), (4, 12)]:
        p[x, y] = (230, 230, 120, 255)
    for i in range(16):
        p[i, 0] = p[i, 15] = p[0, i] = p[15, i] = (44, 46, 48, 255)
    im.save(f"{TB}/strike_control_screen.png")

    # gauges (left) and radar scope (right)
    im, p = tex("gauges", (48, 52, 50, 255))
    bevel(p, (48, 52, 50, 255))
    for (cx, cy) in [(4.5, 7.5), (11.5, 7.5)]:
        for y in range(16):
            for x in range(16):
                d = math.hypot(x - cx, y - cy)
                if d <= 3.2:
                    p[x, y] = (226, 224, 214, 255)
                elif d <= 3.9:
                    p[x, y] = (24, 24, 26, 255)
        p[int(cx), int(cy)] = (200, 30, 26, 255)
        p[int(cx) + 1, int(cy) - 1] = (200, 30, 26, 255)
    p[3, 13] = (60, 220, 80, 255)
    p[12, 13] = (230, 60, 50, 255)
    noisy(im, 3, 17).save(f"{TB}/strike_control_gauges.png")

    im, p = tex("radar", (48, 52, 50, 255))
    bevel(p, (48, 52, 50, 255))
    for y in range(16):
        for x in range(16):
            d = math.hypot(x - 7.5, y - 7.5)
            if d <= 6.2:
                a = math.atan2(y - 7.5, x - 7.5)
                sweep = max(0.0, 1 - ((a + 2.2) % (2 * math.pi)) / 1.4)
                p[x, y] = (10, clamp(60 + 150 * sweep), 24, 255)
                if abs(d - 3.2) < 0.45 or abs(d - 6.0) < 0.45:
                    p[x, y] = (30, 150, 50, 255)
            elif d <= 7.0:
                p[x, y] = (24, 24, 26, 255)
    p[10, 5] = (230, 240, 120, 255)
    im.save(f"{TB}/strike_control_radar.png")

    def face(t, cull=None, uv=None):
        f = {"texture": t}
        if uv:
            f["uv"] = uv
        if cull:
            f["cullface"] = cull
        return f

    desk = {"from": [0, 0, 2], "to": [16, 10, 16], "faces": {
        "down": face("#side", "down"), "up": face("#top"), "north": face("#front", uv=[0, 6, 16, 16]),
        "south": face("#back", "south", [0, 6, 16, 16]), "west": face("#side", "west", [2, 6, 16, 16]),
        "east": face("#side", "east", [0, 6, 14, 16])}}
    for part, top, extra in [
        ("left", "strike_control_top_left", {"from": [1, 10, 12], "to": [15, 18, 15], "tex": "#gauges"}),
        ("center", "strike_control_top_center", {"from": [0, 10, 11], "to": [16, 24, 15], "tex": "#screen"}),
        ("right", "strike_control_top_right", {"from": [1, 10, 12], "to": [15, 18, 15], "tex": "#radar"}),
    ]:
        panel = {"from": extra["from"], "to": extra["to"],
                 "rotation": {"origin": [8, 10, 15], "axis": "x", "angle": 22.5},
                 "faces": {"north": face(extra["tex"]), "south": face("#back"), "west": face("#side"),
                           "east": face("#side"), "up": face("#side"), "down": face("#side")}}
        save_json(f"{MB}/strike_control_{part}.json", {
            "parent": "block/block",
            "textures": {"particle": "cataclysmx:block/strike_control_side", "side": "cataclysmx:block/strike_control_side",
                         "back": "cataclysmx:block/strike_control_back", "front": "cataclysmx:block/strike_control_front",
                         "top": f"cataclysmx:block/{top}", "screen": "cataclysmx:block/strike_control_screen",
                         "gauges": "cataclysmx:block/strike_control_gauges", "radar": "cataclysmx:block/strike_control_radar"},
            "elements": [desk, panel],
        })
    variants = {}
    for facing, y in [("north", 0), ("east", 90), ("south", 180), ("west", 270)]:
        for part in ("left", "center", "right"):
            v = {"model": f"cataclysmx:block/strike_control_{part}"}
            if y:
                v["y"] = y
            variants[f"facing={facing},part={part}"] = v
    save_json(f"{BS}/strike_control.json", {"variants": variants})

    # item icon: the console seen from the front
    icon = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    ip = icon.load()
    for y in range(9, 15):
        for x in range(0, 16):
            ip[x, y] = shade(STEEL, 1.1 if y == 9 else 0.95)
    for x in range(16):
        ip[x, 15] = (232, 184, 28, 255) if x % 2 == 0 else (26, 26, 26, 255)
    for y in range(2, 9):
        for x in range(4, 12):
            ip[x, y] = DARK if (x in (4, 11) or y in (2, 8)) else (14, 90 + (x * 7 + y * 5) % 40, 34, 255)
    ip[7, 5] = ip[8, 5] = (255, 60, 50, 255)
    for x in (1, 2, 13, 14):
        ip[x, 7] = (48, 52, 50, 255)
        ip[x, 8] = (48, 52, 50, 255)
    ip[1, 7] = (226, 224, 214, 255)
    ip[14, 7] = (40, 200, 70, 255)
    for x in range(2, 14, 2):
        ip[x, 11] = (190, 190, 186, 255)
    ip[8, 10] = (210, 30, 26, 255)
    icon.save(f"{TI}/strike_control.png")
    save_json(f"{MI}/strike_control.json", {"parent": "item/generated", "textures": {"layer0": "cataclysmx:item/strike_control"}})


# ---------------------------------------------------------------- link

def link():
    icon = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    p = icon.load()
    body = (52, 56, 60, 255)
    # diagonal handset, antenna to the top right, a cable plug trailing at the bottom left
    for i in range(9):
        for w in range(-2, 3):
            x, y = 3 + i + w // 2, 12 - i + (w + 1) // 2
            if 0 <= x < 16 and 0 <= y < 16:
                p[x, y] = shade(body, 1.25 if w == -2 else 0.7 if w == 2 else 1.0)
    for i in range(4):
        p[12 + i // 2 if 12 + i // 2 < 16 else 15, 3 - i if 3 - i >= 0 else 0] = (180, 182, 186, 255)
    p[13, 1] = (60, 230, 255, 255)
    p[14, 0] = (60, 230, 255, 255)
    p[7, 8] = (60, 230, 255, 255)
    p[8, 7] = (60, 230, 255, 255)
    p[5, 10] = (232, 184, 28, 255)
    p[6, 9] = (232, 184, 28, 255)
    for i in range(3):
        p[1 + i, 14 - i] = (200, 140, 40, 255)
    p[0, 15] = (200, 140, 40, 255)
    icon.save(f"{TI}/link.png")
    save_json(f"{MI}/link.json", {"parent": "item/handheld", "textures": {"layer0": "cataclysmx:item/link"}})


if __name__ == "__main__":
    os.makedirs(TB, exist_ok=True)
    os.makedirs(TI, exist_ok=True)
    launch_pad()
    strike_control()
    link()
    print("strike assets written")

# elements reaching outside the block need explicit UVs (see fix_model_uvs.py)
import runpy as _rp, os as _os
_rp.run_path(_os.path.join(_os.path.dirname(_os.path.abspath(__file__)), "fix_model_uvs.py"), run_name="__main__")
