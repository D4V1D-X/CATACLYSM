"""Faces of elements that reach outside the 0..16 block space need explicit UVs: Minecraft otherwise derives them
from the element's position, they fall outside the sprite and the face shows whatever sits next to it in the atlas."""
import json, glob, sys

FULL = {'#screen', '#gauges', '#radar', '#front', '#back', '#top'}


def size(face, lo, hi):
    dx, dy, dz = hi[0] - lo[0], hi[1] - lo[1], hi[2] - lo[2]
    return {'north': (dx, dy), 'south': (dx, dy), 'east': (dz, dy), 'west': (dz, dy), 'up': (dx, dz), 'down': (dx, dz)}[face]


def fix(path):
    m = json.load(open(path))
    changed = False
    for e in m.get('elements', []):
        lo, hi = e['from'], e['to']
        if not any(v < 0 or v > 16 for v in lo + hi):
            continue
        for k, fc in e['faces'].items():
            if 'uv' in fc:
                continue
            w, h = size(k, lo, hi)
            big = fc['texture'] in FULL and w >= 8 and h >= 8
            fc['uv'] = [0, 0, 16, 16] if big else [0, 0, min(16, round(w, 3)), min(16, round(h, 3))]
            changed = True
    if changed:
        json.dump(m, open(path, 'w'), indent=2)
        print('fixed', path)


for p in sys.argv[1:] or glob.glob('src/main/resources/assets/cataclysmx/models/block/*.json'):
    fix(p)
