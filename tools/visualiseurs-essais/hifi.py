# Hi-fi rétro : sur un meuble en bois, une platine dont le vinyle tourne, et un ampli des années 70 avec deux
# vu-mètres rétroéclairés (aiguilles sur les graves et les aigus) et un analyseur de spectre à diodes.
from base import *
import random

S = 2
WW, HH = W * S, H * S
random.seed(5)


def wood():
    im = Image.new('RGB', (WW, HH), (92, 54, 30))
    d = ImageDraw.Draw(im)
    for y in range(0, HH, 3):
        v = int(14 * math.sin(y * 0.031) + 8 * math.sin(y * 0.173 + 1) + random.randint(-4, 4))
        d.line([(0, y), (WW, y)], fill=(96 + v, 58 + v // 2, 32 + v // 3), width=3)
    return im


WOOD = wood()


class Hifi:
    def __init__(self):
        self.rot = 0.0
        self.needles = [0.0, 0.0]
        self.peaks = [0.0] * 16

    def vu(self, d, x0, y0, w, h, val, label):
        d.rounded_rectangle([x0 - 10, y0 - 10, x0 + w + 10, y0 + h + 10], radius=18, fill=(30, 26, 24))
        d.rounded_rectangle([x0, y0, x0 + w, y0 + h], radius=12, fill=(250, 214, 140))
        # Rétroéclairage ambré.
        for k in range(6, 0, -1):
            rr = k / 6
            d.ellipse([x0 + w / 2 - w * 0.5 * rr, y0 + h * 0.9 - h * 0.9 * rr, x0 + w / 2 + w * 0.5 * rr, y0 + h * 0.9 + h * 0.4 * rr], fill=(255, 236, 180, 30))
        cx, cy = x0 + w / 2, y0 + h * 1.05
        R = h * 0.82
        for i in range(21):
            a = math.radians(-145 + i * 5.5)
            r1 = R * (0.86 if i % 5 else 0.8)
            col = (200, 30, 30) if i > 14 else (40, 30, 24)
            d.line([(cx + math.cos(a) * r1, cy + math.sin(a) * r1), (cx + math.cos(a) * R, cy + math.sin(a) * R)], fill=col, width=5 if i % 5 == 0 else 3)
        d.arc([cx - R, cy - R, cx + R, cy + R], -145, -35, fill=(40, 30, 24), width=3)
        d.arc([cx - R, cy - R, cx + R, cy + R], -62, -35, fill=(200, 30, 30), width=9)
        d.text((x0 + w / 2 - 18, y0 + h * 0.55), label, font=SMALL, fill=(60, 44, 30))
        a = math.radians(-145 + 110 * val)
        d.line([(cx, cy), (cx + math.cos(a) * R * 0.98, cy + math.sin(a) * R * 0.98)], fill=(20, 16, 14), width=5)
        d.ellipse([cx - 16, cy - 16, cx + 16, cy + 16], fill=(30, 26, 24))

    def frame(self, st):
        t = st.t
        im = WOOD.copy()
        d = ImageDraw.Draw(im, 'RGBA')
        # Platine : socle, vinyle qui tourne (sillons, reflet fixe, étiquette qui tourne), bras.
        px, py, pr = WW * 0.25, HH * 0.52, HH * 0.36
        d.rounded_rectangle([px - pr * 1.25, py - pr * 1.2, px + pr * 1.35, py + pr * 1.2], radius=30, fill=(26, 24, 26))
        d.ellipse([px - pr * 1.04, py - pr * 1.04, px + pr * 1.04, py + pr * 1.04], fill=(70, 70, 74))
        d.ellipse([px - pr, py - pr, px + pr, py + pr], fill=(14, 14, 16))
        for k in range(28):
            rr = pr * (0.4 + 0.58 * k / 28)
            d.ellipse([px - rr, py - rr, px + rr, py + rr], outline=(34, 34, 38) if k % 2 else (22, 22, 26), width=3)
        d.pieslice([px - pr, py - pr, px + pr, py + pr], -60, -35, fill=(255, 255, 255, 22))
        d.pieslice([px - pr, py - pr, px + pr, py + pr], 120, 145, fill=(255, 255, 255, 22))
        self.rot += (33.3 / 60) * 2 * math.pi / FPS
        lr = pr * 0.34
        lab = hsv(st.hue, 0.6, 0.9)
        d.ellipse([px - lr, py - lr, px + lr, py + lr], fill=lab)
        for k in range(3):
            a = self.rot + k * 2.1
            d.arc([px - lr * 0.75, py - lr * 0.75, px + lr * 0.75, py + lr * 0.75], math.degrees(a), math.degrees(a) + 50, fill=(255, 255, 255, 180), width=8)
        d.ellipse([px - 10, py - 10, px + 10, py + 10], fill=(200, 200, 200))
        ax, ay = px + pr * 1.15, py - pr * 0.95
        d.ellipse([ax - 34, ay - 34, ax + 34, ay + 34], fill=(150, 150, 156))
        hx, hy = px + pr * 0.55, py + pr * 0.35
        d.line([(ax, ay), (ax + 10, ay + pr * 0.9), (hx, hy)], fill=(190, 190, 196), width=14, joint='curve')
        d.rectangle([hx - 24, hy - 14, hx + 18, hy + 22], fill=(60, 60, 66))
        # Ampli : façade aluminium.
        ax0, ay0, ax1, ay1 = WW * 0.52, HH * 0.14, WW * 0.97, HH * 0.86
        d.rounded_rectangle([ax0, ay0, ax1, ay1], radius=24, fill=(186, 188, 192))
        for y in range(int(ay0) + 10, int(ay1) - 10, 6):
            d.line([(ax0 + 10, y), (ax1 - 10, y)], fill=(176, 178, 184), width=2)
        # Vu-mètres : graves (gauche) et aigus (droite), aiguilles avec un peu d'inertie.
        lo = min(1.0, st.bass * 1.1 + st.pulse * 0.2)
        hi = min(1.0, sum(band(st, 0.5 + i * 0.05) for i in range(8)) / 8 * 1.2)
        for i, target in enumerate((lo, hi)):
            self.needles[i] += (target - self.needles[i]) * 0.25
        vw = (ax1 - ax0 - 120) / 2
        self.vu(d, ax0 + 40, ay0 + 40, vw, HH * 0.26, self.needles[0], 'VU')
        self.vu(d, ax0 + 80 + vw, ay0 + 40, vw, HH * 0.26, self.needles[1], 'VU')
        # Analyseur à diodes.
        bx0, by1 = ax0 + 40, ay1 - 50
        cols, segs = 16, 12
        cw = (ax1 - ax0 - 80) / cols
        sh = (HH * 0.30) / segs
        d.rectangle([bx0 - 10, by1 - sh * segs - 14, ax1 - 30, by1 + 10], fill=(20, 20, 24))
        for c in range(cols):
            v = band(st, c / (cols - 1))
            self.peaks[c] = max(v, self.peaks[c] - 0.015)
            for s in range(segs):
                lit = v >= (s + 1) / segs
                pk = abs(self.peaks[c] - (s + 1) / segs) < 0.5 / segs
                col = (60, 230, 90) if s < 8 else (250, 210, 50) if s < 10 else (250, 60, 50)
                k = 1.0 if lit or pk else 0.12
                x = bx0 + c * cw; y = by1 - (s + 1) * sh
                d.rectangle([x + 3, y + 3, x + cw - 3, y + sh - 3], fill=tuple(int(cc * k) for cc in col))
        return im.resize((W, H), Image.LANCZOS)


if __name__ == '__main__':
    sts = states(); s = Hifi()
    encode('styles/out/hifi.mp4', (s.frame(x) for x in sts), 'Hi-fi rétro')
