"""Writes every HD (32x) texture over the 16x ones the older generators made. Run from the repo root after them:
    python3 tools/gen_hd_textures.py
Only textures that already exist are replaced, so this never adds files the models don't use."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from PIL import Image
import hd_blocks1, hd_blocks2, hd_items

ROOT = 'src/main/resources/assets/cataclysmx/textures'
recipes = {}
for mod in (hd_blocks1, hd_blocks2):
    recipes.update(mod.R)
import hd_doors
recipes.update(hd_doors.R)

n = 0
for name, fn in sorted(recipes.items()):
    path = f'{ROOT}/block/{name}.png'
    if not os.path.exists(path) and name not in hd_doors.NEW:
        continue
    t = fn()
    (t if isinstance(t, Image.Image) else t.image()).save(path)
    n += 1

# the launch pad's 5x5 top, painted as one picture and cut up
big = hd_blocks2.launch_pad_big()
for i in range(25):
    x, y = (i % 5) * 32, (i // 5) * 32
    big.crop((x, y, x + 32, y + 32)).save(f'{ROOT}/block/launch_pad_{i}.png')
    n += 1

for name, fn in sorted(hd_items.R.items()):
    path = f'{ROOT}/item/{name}.png'
    if os.path.exists(path):
        fn().save(path)
        n += 1

import hd_reactor  # new blocks: always written
for name, fn in sorted(hd_reactor.R.items()):
    t = fn()
    t.image().save(f'{ROOT}/block/{name}.png')
    n += 1
for name, fn in sorted(hd_reactor.ITEMS.items()):
    fn().save(f'{ROOT}/item/{name}.png')
    n += 1

l1, l2 = hd_items.hazmat_layers()
l1.save(f'{ROOT}/models/armor/hazmat_layer_1.png')
l2.save(f'{ROOT}/models/armor/hazmat_layer_2.png')
print(f'{n + 2} HD textures written')
