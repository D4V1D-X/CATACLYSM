"""Generic 16x -> 32x upgrade for textures without a hand-made recipe: edge-preserving pixel-art scaling (Scale2x),
then relief where colours meet, fine material grain and the same lighting as the hand-made textures."""
import numpy as np
from PIL import Image
import texlib as tl


def scale2x(a):
    """EPX/Scale2x on an HxWxC array (wraps at the edges so tiling stays seamless)."""
    B = np.roll(a, 1, 0)
    H = np.roll(a, -1, 0)
    D = np.roll(a, 1, 1)
    F = np.roll(a, -1, 1)
    eq = lambda p, q: np.all(p == q, axis=-1)
    e0 = np.where((eq(D, B) & ~eq(D, H) & ~eq(B, F))[..., None], D, a)
    e1 = np.where((eq(B, F) & ~eq(B, D) & ~eq(F, H))[..., None], F, a)
    e2 = np.where((eq(D, H) & ~eq(D, B) & ~eq(H, F))[..., None], D, a)
    e3 = np.where((eq(H, F) & ~eq(D, H) & ~eq(B, F))[..., None], F, a)
    h, w, c = a.shape
    out = np.zeros((h * 2, w * 2, c), a.dtype)
    out[0::2, 0::2] = e0
    out[0::2, 1::2] = e1
    out[1::2, 0::2] = e2
    out[1::2, 1::2] = e3
    return out


def upgrade(src, seed=1, tile=True, relief=1.0, grain=5.0):
    im = Image.open(src).convert('RGBA')
    a = np.asarray(im).astype(np.int16)
    w, h = im.size
    frames = h // w if h > w else 1  # animated strips: upgrade each frame
    outs = []
    for f in range(frames):
        fr = a[f * w:(f + 1) * w] if frames > 1 else a
        up = scale2x(fr).astype(float)
        n = up.shape[0]
        t = tl.Tex((0, 0, 0), n)
        t.a = up[..., :3].copy()
        t.alpha = up[..., 3] / 255.0
        lum = up[..., :3] @ np.array([0.3, 0.59, 0.11])
        # relief: brighter regions sit a little higher; sharp colour changes become small steps
        t.h = tl.blur(lum / 255.0, 1) * 2.2 * relief
        # self-lit pixels (lamps, screens, glowing ore): saturated and bright
        mx, mn = up[..., :3].max(-1), up[..., :3].min(-1)
        sat = (mx - mn) / (mx + 1)
        t.emit = ((sat > 0.55) & (mx > 200)).astype(float) * 0.85
        # metallic look for neutral greys
        t.metal = ((sat < 0.12) & (mx > 90)).astype(float) * 0.6
        if grain:
            nz = tl.pnoise(seed + f, 10, n, 2)
            t.a += (nz * grain)[..., None] * (1 - t.emit[..., None])
        outs.append(t.image(strength=1.0, ao=0.35, spec=0.25, wrap=tile))
    if frames == 1:
        return outs[0]
    sheet = Image.new('RGBA', (outs[0].width, outs[0].height * frames))
    for i, o in enumerate(outs):
        sheet.paste(o, (0, i * o.height))
    return sheet
