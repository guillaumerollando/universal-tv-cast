# Flammes : 1) un feu de camp dont les flammes montent plus haut sur les basses, braises qui s'envolent ;
#           2) un mur de flammes magiques (violet, rose, bleu) dont chaque colonne suit le spectre (égaliseur).
from base import *
from multiprocessing import Pool
import random, sys

GW, GH = 480, 270
random.seed(3)
PERM = list(range(256)); random.shuffle(PERM); PERM += PERM
VAL = [random.random() for _ in range(256)]


def vnoise(x, y):
    xi = math.floor(x); yi = math.floor(y); xf = x - xi; yf = y - yi
    xi &= 255; yi &= 255
    u = xf * xf * (3 - 2 * xf); v = yf * yf * (3 - 2 * yf)
    a = VAL[PERM[PERM[xi] + yi]]; b = VAL[PERM[PERM[xi + 1] + yi]]
    c = VAL[PERM[PERM[xi] + yi + 1]]; d = VAL[PERM[PERM[xi + 1] + yi + 1]]
    return (a + (b - a) * u) + ((c + (d - c) * u) - (a + (b - a) * u)) * v


def fbm(x, y):
    return (vnoise(x, y) * 0.5 + vnoise(x * 2.03, y * 2.03) * 0.25 + vnoise(x * 4.1, y * 4.1) * 0.15 + vnoise(x * 8.3, y * 8.3) * 0.1)


FIRE = [(0.0, (0, 0, 0)), (0.12, (120, 12, 6)), (0.35, (220, 60, 10)), (0.6, (255, 160, 30)), (0.82, (255, 225, 110)), (1.0, (255, 250, 220))]
MAGIC = [(0.0, (0, 0, 0)), (0.12, (50, 0, 110)), (0.35, (150, 30, 220)), (0.6, (240, 80, 210)), (0.82, (120, 220, 255)), (1.0, (240, 250, 255))]


def ramp(pal, f):
    f = max(0.0, min(1.0, f))
    for i in range(len(pal) - 1):
        (p0, c0), (p1, c1) = pal[i], pal[i + 1]
        if f <= p1:
            k = (f - p0) / (p1 - p0)
            return (c0[0] + (c1[0] - c0[0]) * k, c0[1] + (c1[1] - c0[1]) * k, c0[2] + (c1[2] - c0[2]) * k)
    return pal[-1][1]


def campfire(st):
    t = st.t
    hmax = 0.42 + st.bass * 0.22 + st.pulse * 0.08
    out = bytearray(GW * GH * 3); o = 0
    base = GH * 0.80
    for py in range(GH):
        v = (base - py) / GH
        for px in range(GW):
            u = (px - GW / 2) / GH
            # Fond : nuit, lueur chaude autour du feu.
            gl = max(0.0, 1 - math.hypot(u * 0.8, (py / GH - 0.75) * 1.4) / 0.8) ** 2 * (0.55 + st.bass * 0.3)
            bg = (10 + 120 * gl, 8 + 50 * gl, 16 + 14 * gl)
            if v < -0.02 or v > hmax * 1.4 or abs(u) > 0.45:
                c = bg
            else:
                n = fbm(u * 6, v * 5 - t * 3.2)
                vv = max(0.0, v)
                width = 0.20 * max(0.0, 1 - vv / hmax) ** 0.6 + 0.02
                side = max(0.0, 1 - abs(u + (n - 0.5) * 0.12 * vv * 3) / width)
                f = side * max(0.0, 1 - vv / hmax) * 1.5 + (n - 0.5) * 0.9 * side
                f -= max(0.0, vv / hmax - 0.6) * 0.8
                f = max(0.0, f)
                col = ramp(FIRE, f)
                a = min(1.0, f * 4)
                c = (bg[0] * (1 - a) + col[0] * a, bg[1] * (1 - a) + col[1] * a, bg[2] * (1 - a) + col[2] * a)
            out[o] = int(min(255, c[0])); out[o + 1] = int(min(255, c[1])); out[o + 2] = int(min(255, c[2])); o += 3
    return bytes(out)


def wall(st):
    t = st.t
    bands = [band(st, i / 47) for i in range(48)]
    out = bytearray(GW * GH * 3); o = 0
    for py in range(GH):
        v = (GH - py) / GH
        for px in range(GW):
            x = px / GW
            q = x * 47; i0 = min(46, int(q)); fr = q - i0
            fr = fr * fr * (3 - 2 * fr)
            bi = bands[i0] * (1 - fr) + bands[i0 + 1] * fr
            h = 0.16 + 0.6 * bi + st.pulse * 0.06
            bg = (8 + 10 * v, 4, 18 + 20 * (1 - v))
            if v > h * 1.6:
                c = bg
            else:
                n = fbm(x * 22, v * 3.2 - t * 3.0)
                n2 = fbm(x * 7 + 10, v * 2 - t * 1.6)
                tongue = 0.5 + 0.5 * math.sin(x * 70 + (n2 - 0.5) * 8)
                f = (1 - v / (h * (0.75 + 0.5 * tongue))) * 1.0 + (n - 0.5) * 0.8
                f = max(0.0, f)
                col = ramp(MAGIC, f)
                a = min(1.0, f * 4)
                c = (bg[0] * (1 - a) + col[0] * a, bg[1] * (1 - a) + col[1] * a, bg[2] * (1 - a) + col[2] * a)
            out[o] = int(min(255, c[0])); out[o + 1] = int(min(255, c[1])); out[o + 2] = int(min(255, c[2])); o += 3
    return bytes(out)


class Embers:
    """Braises qui s'envolent (feu de camp) ou étincelles (mur de flammes), et bûches."""
    def __init__(self, kind):
        self.kind = kind; self.p = []; self.rng = random.Random(9)

    def over(self, im, st):
        d = ImageDraw.Draw(im, 'RGBA')
        r = self.rng
        n_new = int(2 + st.bass * 6 + st.kick * 10)
        for _ in range(n_new):
            if self.kind == 'camp':
                self.p.append([W / 2 + r.uniform(-90, 90), H * 0.78, r.uniform(-30, 30), r.uniform(-260, -120), r.uniform(1.0, 2.6)])
            else:
                self.p.append([r.uniform(0, W), H, r.uniform(-20, 20), r.uniform(-320, -160), r.uniform(0.8, 1.8)])
        for e in self.p:
            e[0] += e[2] / FPS + math.sin(st.t * 3 + e[1] * 0.05) * 0.8
            e[1] += e[3] / FPS
            e[4] -= 1 / FPS
        self.p = [e for e in self.p if e[4] > 0 and e[1] > -10]
        for (x, y, vx, vy, life) in self.p:
            a = min(1.0, life)
            col = (255, 190, 80) if self.kind == 'camp' else (200, 160, 255)
            d.ellipse([x - 2.5, y - 2.5, x + 2.5, y + 2.5], fill=col + (int(230 * a),))
        if self.kind == 'camp':
            for (x0, y0, x1, y1) in ((W / 2 - 150, H * 0.84, W / 2 + 130, H * 0.76), (W / 2 - 130, H * 0.76, W / 2 + 150, H * 0.84)):
                d.line([(x0, y0), (x1, y1)], fill=(58, 34, 24), width=34)
                d.line([(x0, y0 - 6), (x1, y1 - 6)], fill=(90, 54, 34), width=10)
            d.ellipse([W / 2 - 60, H * 0.79, W / 2 + 60, H * 0.83], fill=(255, 120, 30, int(120 + st.bass * 100)))
        return im


if __name__ == '__main__':
    which = sys.argv[1]
    sts = states()
    fn = campfire if which == 'camp' else wall
    with Pool() as pool:
        R = pool.map(fn, sts, chunksize=2)
    em = Embers(which)
    from PIL import ImageChops
    def post(b, st):
        im = Image.frombytes('RGB', (GW, GH), b).resize((W, H), Image.BICUBIC)
        bl = im.filter(ImageFilter.GaussianBlur(12)).point(lambda v: int(max(0, v - 50) * 0.6))
        return em.over(ImageChops.screen(im, bl), st)
    name, label = ('feu-de-camp', 'Feu de camp') if which == 'camp' else ('mur-de-flammes', 'Flammes magiques')
    encode(f'styles/out/{name}.mp4', (post(b, s) for b, s in zip(R, sts)), label)
