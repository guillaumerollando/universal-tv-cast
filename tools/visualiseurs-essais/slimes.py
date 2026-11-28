# Slimes : 1) des petits slimes gélatineux (comme dans les jeux) qui rebondissent sur les battements, s'écrasent et
#             tremblent, brillants et translucides ;
#          2) un slime fluo qui dégouline du haut de l'écran : les gouttes s'étirent, tombent et forment une flaque
#             qui monte et ondule avec la musique.
from base import *
from multiprocessing import Pool
import random, sys

S = 2
WW, HH = W * S, H * S


# ---------------------------------------------------------------- 1. slimes qui rebondissent
random.seed(31)
SLCOL = [(110, 230, 120), (90, 200, 255), (255, 120, 200), (255, 200, 70), (180, 130, 255)]
SLIMES = [dict(x=WW * (0.12 + i * 0.19), r=HH * random.uniform(0.11, 0.15), col=SLCOL[i], y=0.0, vy=0.0, sq=0.0, wob=0.0, wv=0.0, delay=i * 0.05, bp=0.1 + i * 0.18) for i in range(5)]


def vgrad(c0, c1):
    im = Image.new('RGB', (1, HH))
    for y in range(HH):
        im.putpixel((0, y), mix(c0, c1, y / (HH - 1)))
    return im.resize((WW, HH))


MEADOW = vgrad((150, 210, 255), (220, 240, 255))


class Bouncy:
    def __init__(self):
        self.prev = 0.0; self.pending = []

    def frame(self, st):
        t = st.t
        im = MEADOW.copy()
        d = ImageDraw.Draw(im, 'RGBA')
        floor = HH * 0.80
        # Collines et herbe.
        d.ellipse([-WW * 0.2, HH * 0.62, WW * 0.6, HH * 1.3], fill=(130, 210, 120))
        d.ellipse([WW * 0.4, HH * 0.6, WW * 1.2, HH * 1.3], fill=(110, 196, 110))
        d.rectangle([0, floor, WW, HH], fill=(96, 180, 96))
        if st.kick > 0.45 and self.prev <= 0.45:
            for p in SLIMES:
                self.pending.append([p, p['delay'], 0.8 + st.bass * 1.5])
        self.prev = st.kick
        for item in list(self.pending):
            item[1] -= 1 / FPS
            if item[1] <= 0:
                if item[0]['y'] <= 0.001:
                    item[0]['vy'] = item[2] * HH; item[0]['sq'] = -0.25  # s'étire en partant
                self.pending.remove(item)
        for p in SLIMES:
            p['vy'] -= HH * 3.4 / FPS
            p['y'] += p['vy'] / FPS
            if p['y'] < 0:
                if p['vy'] < -HH * 0.2:
                    p['sq'] = min(0.45, -p['vy'] / HH * 0.18); p['wv'] += 0.9
                p['y'] = 0; p['vy'] = 0
            # Ressort gélatineux : l'écrasement oscille et s'amortit.
            p['wv'] += (-p['sq'] * 60 - p['wv'] * 6) / FPS
            p['sq'] += p['wv'] / FPS
            b = band(st, p['bp'])
            jig = math.sin(t * 14 + p['x']) * 0.02 * b
            sx = 1 + p['sq'] * 0.8 + jig; sy = 1 - p['sq'] - jig
            r = p['r']
            cx = p['x']; base = floor - p['y']
            hgt = r * 1.5 * sy; wid = r * 1.2 * sx
            shw = max(0.3, 1 - p['y'] / (HH * 0.4))
            d.ellipse([cx - wid * shw, floor - 10 * shw, cx + wid * shw, floor + 10 * shw], fill=(40, 100, 40, int(110 * shw)))
            # Corps en goutte : base large et plate, sommet arrondi.
            pts = []
            for k in range(60):
                a = k / 60 * 2 * math.pi
                ca, sa = math.cos(a), math.sin(a)
                rr = 1 + 0.08 * math.sin(a * 3 + t * 4) * b
                if sa > 0:  # moitié basse : aplatie
                    px = ca * wid * rr * (1 + 0.1 * sa); py = base - hgt * 0.32 + sa * hgt * 0.32
                else:
                    px = ca * wid * rr * (1 - 0.12 * (-sa) ** 2); py = base - hgt * 0.32 + sa * hgt * 0.68 * rr
                pts.append((cx + px, py))
            col = p['col']
            dark = tuple(int(c * 0.7) for c in col)
            d.polygon(pts, fill=col + (215,), outline=dark + (255,), width=6)
            # Reflets (gros et petit) : brillant gélatineux.
            hx, hy = cx - wid * 0.38, base - hgt * 0.7
            d.ellipse([hx - wid * 0.18, hy - hgt * 0.12, hx + wid * 0.18, hy + hgt * 0.12], fill=(255, 255, 255, 190))
            d.ellipse([hx + wid * 0.22, hy - hgt * 0.05, hx + wid * 0.3, hy + hgt * 0.03], fill=(255, 255, 255, 170))
            # Visage.
            ey = base - hgt * 0.42
            for ex in (cx - wid * 0.25, cx + wid * 0.25):
                d.ellipse([ex - r * 0.08, ey - r * 0.13, ex + r * 0.08, ey + r * 0.13], fill=(30, 30, 40))
                d.ellipse([ex - r * 0.05, ey - r * 0.1, ex, ey - r * 0.04], fill=(255, 255, 255))
            smile = 10 + 30 * min(1.0, st.level * 2)
            d.arc([cx - r * 0.18, ey + r * 0.02, cx + r * 0.18, ey + r * 0.24], 20, 160, fill=(30, 30, 40), width=6)
        return im.resize((W, H), Image.LANCZOS)


# ---------------------------------------------------------------- 2. slime qui dégouline (métaboules)
GW, GH = 480, 270
DR = random.Random(8)
DRIPS = [dict(x=DR.uniform(0.04, 0.96), ph=DR.uniform(0, 1), per=DR.uniform(3.0, 6.0), w=DR.uniform(0.025, 0.05), bp=DR.uniform(0, 1)) for _ in range(11)]


def drip_frame(st):
    t = st.t
    # Les gouttes : une « tige » qui s'étire depuis le haut, puis une boule qui se détache et tombe.
    balls = []; stems = []
    for dp in DRIPS:
        b = band(st, dp['bp'])
        ph = ((t / dp['per'] + dp['ph']) % 1.0)
        x = dp['x'] * GW / GH
        w = dp['w'] * (1 + b * 0.5)
        if ph < 0.6:
            ln = 0.08 + (ph / 0.6) ** 1.6 * 0.38
            stems.append((x, ln, w))
            balls.append((x, ln, w * 1.5))
        else:
            k = (ph - 0.6) / 0.4
            stems.append((x, 0.08 + (1 - k) * 0.1, w))
            balls.append((x, 0.46 + k * k * 1.0, w * 1.4))
    pool = 0.88 - 0.05 - st.bass * 0.06
    out = bytearray(GW * GH * 3); o = 0
    for py in range(GH):
        y = py / GH
        for px in range(GW):
            x = px / GH
            # Champ : bord du haut + tiges + boules + flaque qui ondule.
            f = (0.06 / max(0.005, y)) ** 2
            for (sx, ln, w) in stems:
                # Tige : s'amincit doucement vers le bas (pas de coupure nette).
                k = 1 - y / ln
                if k > 0:
                    dx = x - sx
                    ww = w * (0.45 + 0.55 * k)
                    f += (ww * ww) / (dx * dx + 1e-4) * 0.5 * min(1.0, k * 4)
            for (bx, by, r) in balls:
                dx = x - bx; dy = y - by
                f += (r * r) / (dx * dx + dy * dy + 1e-4)
            surf = pool + 0.015 * math.sin(x * 14 + t * 2.5) + 0.01 * math.sin(x * 31 - t * 3.3) - st.pulse * 0.02
            dpool = y - surf
            f += max(0.0, (dpool + 0.04) / 0.04) ** 2 if dpool < 0.02 else 10.0
            bg = (32 + 30 * y, 18 + 10 * y, 52 + 30 * y)
            a = min(1.0, max(0.0, (f - 0.92) / 0.16))
            if a > 0:
                # Slime fluo : vert acide, plus clair au cœur, reflet brillant sur le bord.
                core = min(1.0, max(0.0, (f - 1) / 3))
                if y > surf + 0.02:  # dans la flaque : vert plus profond vers le bas, bulles
                    core = max(0.0, 0.9 - (y - surf) * 4)
                    bub = 0.5 + 0.5 * math.sin(x * 60 + math.sin(y * 40 - t * 2) * 3)
                    f = 1.5 + 0.4 * bub
                rim = max(0.0, 1 - abs(f - 1.25) / 0.3)
                c = (60 + 80 * core + 120 * rim, 220 + 30 * core + 30 * rim, 70 + 40 * core + 140 * rim)
                c = (bg[0] * (1 - a) + c[0] * a, bg[1] * (1 - a) + c[1] * a, bg[2] * (1 - a) + c[2] * a)
            else:
                g = max(0.0, (f - 0.5) / 0.42) ** 2 * 0.3
                c = (bg[0] + 40 * g, bg[1] + 120 * g, bg[2] + 50 * g)
            out[o] = int(min(255, c[0])); out[o + 1] = int(min(255, c[1])); out[o + 2] = int(min(255, c[2])); o += 3
    return bytes(out)


if __name__ == '__main__':
    sts = states()
    if sys.argv[1] == 'bounce':
        s = Bouncy()
        encode('styles/out/slimes.mp4', (s.frame(x) for x in sts), 'Slimes rebondissants')
    else:
        with Pool() as pool:
            R = pool.map(drip_frame, sts, chunksize=2)
        from PIL import ImageChops
        def post(b):
            im = Image.frombytes('RGB', (GW, GH), b).resize((W, H), Image.BICUBIC)
            bl = im.filter(ImageFilter.GaussianBlur(10)).point(lambda v: int(max(0, v - 90) * 0.4))
            return ImageChops.screen(im, bl)
        encode('styles/out/slime-degouline.mp4', (post(b) for b in R), 'Slime qui dégouline')
