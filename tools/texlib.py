"""
Tiny material renderer for 32x32 Minecraft textures.

A texture is a height field plus an albedo (and a few masks). Everything that gives a surface its shape (bevelled
panels, grooves, rivets, bolts, dents, scratches, aggregate) goes into the height field; shade() lights it from the
upper left, darkens crevices (ambient occlusion from the blurred height) and adds a little specular on metals. Noise is
built in the frequency domain, so it tiles seamlessly: block faces repeat without visible edges.
"""
import numpy as np
from PIL import Image

N = 32
LIGHT = np.array([-0.55, -0.7, 0.9])
LIGHT = LIGHT / np.linalg.norm(LIGHT)


def rng(seed):
    return np.random.default_rng(seed)


def pnoise(seed, scale=4.0, n=N, octaves=3, rough=0.5):
    """Periodic fractal noise in [-1, 1]: white noise shaped in the frequency domain (tiles perfectly)."""
    r = rng(seed)
    fy = np.fft.fftfreq(n)[:, None]
    fx = np.fft.fftfreq(n)[None, :]
    f = np.sqrt(fx * fx + fy * fy)
    out = np.zeros((n, n))
    amp = 1.0
    for o in range(octaves):
        s = scale * (2 ** o)
        w = r.standard_normal((n, n))
        spec = np.fft.fft2(w) * np.exp(-(f * n / s) ** 2 * 2.0)
        spec[0, 0] = 0
        layer = np.real(np.fft.ifft2(spec))
        layer /= (np.abs(layer).max() + 1e-9)
        out += layer * amp
        amp *= rough
    return out / (np.abs(out).max() + 1e-9)


def blur(a, k=1):
    """Periodic box blur (k passes of 3x3)."""
    for _ in range(k):
        a = (a + np.roll(a, 1, 0) + np.roll(a, -1, 0)) / 3.0
        a = (a + np.roll(a, 1, 1) + np.roll(a, -1, 1)) / 3.0
    return a


def hexc(s):
    s = s.lstrip('#')
    return np.array([int(s[i:i + 2], 16) for i in (0, 2, 4)], float)


class Tex:
    def __init__(self, base=(128, 128, 128), n=N, alpha=1.0):
        self.n = n
        self.h = np.zeros((n, n))
        self.a = np.zeros((n, n, 3))
        self.a[:] = np.array(base, float)
        self.alpha = np.full((n, n), float(alpha))
        self.metal = np.zeros((n, n))      # specular amount
        self.emit = np.zeros((n, n))       # 1 = lit from within: not shaded
        yy, xx = np.mgrid[0:n, 0:n]
        self.xx, self.yy = xx + 0.5, yy + 0.5

    # ---------- masks
    def box(self, x0, y0, x1, y1, soft=0.0):
        """Mask of the rectangle [x0,x1) x [y0,y1) with an optional linear falloff (bevel) inside its edge."""
        d = np.minimum.reduce([self.xx - x0, x1 - self.xx, self.yy - y0, y1 - self.yy])
        if soft <= 0:
            return (d > 0).astype(float)
        return np.clip(d / soft, 0, 1)

    def disc(self, cx, cy, r, soft=0.0):
        d = r - np.hypot(self.xx - cx, self.yy - cy)
        if soft <= 0:
            return (d > 0).astype(float)
        return np.clip(d / soft, 0, 1)

    def ring(self, cx, cy, r0, r1):
        d = np.hypot(self.xx - cx, self.yy - cy)
        return ((d >= r0) & (d < r1)).astype(float)

    def line(self, x0, y0, x1, y1, w=1.0):
        px, py = self.xx - x0, self.yy - y0
        dx, dy = x1 - x0, y1 - y0
        L2 = dx * dx + dy * dy + 1e-9
        t = np.clip((px * dx + py * dy) / L2, 0, 1)
        d = np.hypot(px - t * dx, py - t * dy)
        return np.clip(w * 0.5 + 0.5 - d, 0, 1)

    def poly(self, pts):
        from PIL import ImageDraw
        im = Image.new('L', (self.n * 4, self.n * 4), 0)
        ImageDraw.Draw(im).polygon([(x * 4, y * 4) for x, y in pts], fill=255)
        return np.asarray(im.resize((self.n, self.n), Image.BOX), float) / 255.0

    # ---------- painting
    def paint(self, mask, col, k=1.0):
        col = np.array(col, float)
        m = (np.clip(mask, 0, 1) * k)[..., None]
        self.a = self.a * (1 - m) + col * m

    def mul(self, mask, f):
        m = np.clip(mask, 0, 1)[..., None]
        self.a = self.a * (1 - m + m * f)

    def lift(self, mask, dh):
        self.h += np.clip(mask, 0, 1) * dh

    # ---------- surfaces
    def grain(self, seed, amt=10.0, scale=8.0, octaves=3, colour_var=0.0):
        """Fine material noise in the albedo (and a whisper of it in the height)."""
        nz = pnoise(seed, scale, self.n, octaves)
        self.a += (nz * amt)[..., None]
        if colour_var:
            c = pnoise(seed + 77, scale * 0.5, self.n, 2)
            self.a[..., 0] += c * colour_var
            self.a[..., 2] -= c * colour_var
        self.h += nz * 0.15

    def speckle(self, seed, density, col, size=1, hdelta=0.25, mask=None):
        r = rng(seed)
        cnt = int(density * self.n * self.n)
        for _ in range(cnt):
            x, y = r.integers(0, self.n), r.integers(0, self.n)
            if mask is not None and mask[y, x] < 0.5:
                continue
            c = np.array(col, float) * (0.85 + 0.3 * r.random())
            for dx in range(size):
                for dy in range(size):
                    xx, yy = (x + dx) % self.n, (y + dy) % self.n
                    self.a[yy, xx] = c
                    self.h[yy, xx] += hdelta

    def panel(self, x0, y0, x1, y1, height=1.0, bevel=1.5, seam=True):
        """A raised plate with bevelled edges and a dark seam round it."""
        m = self.box(x0, y0, x1, y1, bevel)
        self.lift(m, height)
        if seam:
            edge = self.box(x0 - 0.5, y0 - 0.5, x1 + 0.5, y1 + 0.5) - self.box(x0, y0, x1, y1)
            self.mul(np.clip(edge, 0, 1), 0.55)
            self.lift(np.clip(edge, 0, 1), -0.6)
        return m

    def inset(self, x0, y0, x1, y1, depth=1.0, bevel=1.0):
        m = self.box(x0, y0, x1, y1, bevel)
        self.lift(m, -depth)
        return m

    def groove(self, x0, y0, x1, y1, w=1.0, depth=0.8, dark=0.6):
        m = self.line(x0, y0, x1, y1, w)
        self.lift(m, -depth)
        self.mul(m, dark)

    def rivet(self, cx, cy, r=1.3, col=None, h=0.9):
        m = self.disc(cx, cy, r, soft=r)
        self.lift(m, h)
        if col is not None:
            self.paint(self.disc(cx, cy, r), col, 0.85)

    def bolt(self, cx, cy, r=1.8, col=(150, 152, 156)):
        pts = [(cx + r * np.cos(a), cy + r * np.sin(a)) for a in np.linspace(0, 2 * np.pi, 7)[:-1] + np.pi / 6]
        m = self.poly(pts)
        self.paint(m, col)
        self.lift(m, 0.9)
        self.lift(self.disc(cx, cy, r * 0.45, soft=0.6), 0.25)

    def hazard(self, mask, width=4.0, phase=0.0, a=(232, 182, 26), b=(28, 28, 30), worn=0.0, seed=1):
        """Diagonal black/yellow warning stripes inside mask."""
        s = ((self.xx + self.yy + phase) / width) % 2.0 < 1.0
        col = np.where(s[..., None], np.array(a, float), np.array(b, float))
        m = np.clip(mask, 0, 1)[..., None]
        self.a = self.a * (1 - m) + col * m
        if worn:
            w = pnoise(seed, 10, self.n, 2) > (1 - worn * 2)
            self.paint(w * mask, (95, 92, 85), 0.6)

    def rust(self, seed, amount=0.3, scale=5.0):
        nz = pnoise(seed, scale, self.n, 3)
        m = np.clip((nz - (1 - amount * 2)) * 3, 0, 1)
        col = np.stack([np.full((self.n, self.n), 128.0), np.full((self.n, self.n), 66.0), np.full((self.n, self.n), 34.0)], -1)
        col += (pnoise(seed + 5, 12, self.n, 2) * 22)[..., None]
        mm = m[..., None]
        self.a = self.a * (1 - mm) + col * mm
        self.h += m * pnoise(seed + 9, 14, self.n, 1) * 0.4
        self.metal *= (1 - m)
        return m

    def grime(self, seed, amount=0.25, bottom=0.5):
        """Dirt settling into crevices and towards the bottom."""
        nz = (pnoise(seed, 6, self.n, 3) + 1) * 0.5
        grad = (self.yy / self.n) ** 2 * bottom
        cav = np.clip(blur(self.h, 2) - self.h, 0, 2)
        g = np.clip(nz * amount + grad * amount + cav * 0.4, 0, 0.7)
        self.a *= (1 - g * 0.6)[..., None]

    def scratches(self, seed, count=6, mask=None, bright=1.25):
        r = rng(seed)
        for _ in range(count):
            x, y = r.uniform(0, self.n), r.uniform(0, self.n)
            ang = r.uniform(0, np.pi)
            L = r.uniform(2, 6)
            m = self.line(x, y, x + np.cos(ang) * L, y + np.sin(ang) * L, 0.6) * 0.6
            if mask is not None:
                m = m * mask
            self.mul(m, bright)

    def brushed(self, seed, amt=8.0, vertical=False):
        r = rng(seed)
        streak = r.standard_normal(self.n)
        streak = np.convolve(np.concatenate([streak, streak[:3]]), np.ones(3) / 3, 'valid')[:self.n]
        st = streak[None, :] if vertical else streak[:, None]
        self.a += (np.broadcast_to(st, (self.n, self.n)) * amt)[..., None]

    def glow(self, mask, col, k=1.0):
        """Self-lit pixels: painted and excluded from shading."""
        self.paint(mask, col, k)
        self.emit = np.maximum(self.emit, np.clip(mask, 0, 1) * k)

    # ---------- render
    def shade(self, strength=1.0, ao=0.6, spec=0.35, wrap=True):
        h = self.h
        if wrap:
            gx = (np.roll(h, -1, 1) - np.roll(h, 1, 1)) * 0.5
            gy = (np.roll(h, -1, 0) - np.roll(h, 1, 0)) * 0.5
        else:
            gx = np.gradient(h, axis=1)
            gy = np.gradient(h, axis=0)
        nrm = np.stack([-gx * strength, -gy * strength, np.ones_like(h)], -1)
        nrm /= np.linalg.norm(nrm, axis=-1, keepdims=True)
        diff = np.clip(nrm @ LIGHT, 0, 1)
        lit = 0.42 + 0.72 * diff
        occl = np.clip(1 - np.clip(blur(h, 2) - h, 0, 3) * ao, 0.35, 1)
        r = 2 * (nrm @ LIGHT)[..., None] * nrm - LIGHT
        sp = np.clip(r[..., 2], 0, 1) ** 12 * spec * self.metal * 255
        col = self.a * (lit * occl)[..., None] + sp[..., None]
        e = self.emit[..., None]
        col = col * (1 - e) + self.a * e
        return col

    def image(self, **kw):
        col = np.clip(self.shade(**kw), 0, 255)
        rgba = np.dstack([col, np.clip(self.alpha, 0, 1) * 255]).astype(np.uint8)
        return Image.fromarray(rgba, 'RGBA')


# ---------------- item helpers: shapes with a dark outline, rounded relief and a rim light
def item(shape_mask, col, seed=1, relief=2.5, grain=6.0, metal=0.0, outline=(22, 22, 26), n=N):
    t = Tex(col, n, alpha=0.0)
    m = (shape_mask > 0.5).astype(float)
    t.alpha = m.copy()
    # relief: distance to the edge, capped (bevelled slab)
    d = m.copy()
    acc = m.copy()
    for _ in range(int(relief * 2)):
        d = d * (np.roll(d, 1, 0) * np.roll(d, -1, 0) * np.roll(d, 1, 1) * np.roll(d, -1, 1))
        acc += d
    t.h = acc / max(1.0, relief * 2) * relief
    t.metal = m * metal
    if grain:
        t.grain(seed, grain, 10, 2)
    return t


def outline(img, col=(24, 24, 28)):
    """1px dark outline round the opaque pixels of an item sprite."""
    a = np.asarray(img).copy()
    al = a[..., 3] > 0
    grow = al.copy()
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        grow |= np.roll(np.roll(al, dy, 0), dx, 1)
    edge = grow & ~al
    a[edge] = (*col, 255)
    return Image.fromarray(a, 'RGBA')


def save(img, path):
    img.save(path)
