# Ville en pixels (8 bits) : les immeubles font égaliseur, leurs fenêtres s'allument avec la musique, une étoile
# filante passe sur les battements, des voitures filent en bas.
from base import *
import random

PW, PH = 320, 180
random.seed(9)
SKY = [(14, 12, 40), (22, 18, 60), (36, 24, 84), (60, 32, 104), (96, 44, 120), (140, 60, 128)]
STARS = [(random.randrange(PW), random.randrange(int(PH * 0.55)), random.random()) for _ in range(70)]


def make_buildings(n, seed, wmin, wmax):
    r = random.Random(seed)
    out = []; x = -4
    while x < PW + 4:
        w = r.randint(wmin, wmax)
        out.append((x, w, r.uniform(0.3, 1.0), r.random(), r.randint(0, 3)))
        x += w + r.randint(0, 2)
    return out


FAR = make_buildings(0, 3, 10, 18)
NEAR = make_buildings(0, 8, 14, 26)
WIN = [(255, 214, 102), (255, 170, 80), (130, 220, 255), (255, 120, 200)]


class Pixel:
    def __init__(self):
        self.shoot = None

    def frame(self, st):
        t = st.t
        im = Image.new('RGB', (PW, PH))
        d = ImageDraw.Draw(im)
        # Ciel en bandes (comme une vieille console).
        bh = int(PH * 0.75 / len(SKY)) + 1
        for i, c in enumerate(SKY):
            d.rectangle([0, i * bh, PW, (i + 1) * bh], fill=c)
        for (x, y, ph) in STARS:
            if math.sin(t * 3 + ph * 30) > -0.3:
                d.point((x, y), fill=(255, 255, 220))
        # Lune.
        d.ellipse([250, 18, 272, 40], fill=(250, 240, 200)); d.ellipse([244, 14, 266, 36], fill=SKY[1])
        # Étoile filante sur un battement fort.
        if self.shoot is None and st.kick > 0.6:
            self.shoot = [random.randint(40, 220), random.randint(5, 40), 0]
        if self.shoot:
            sx, sy, k = self.shoot
            for j in range(10):
                d.point((sx + k * 4 - j, sy + k * 2 - j // 2), fill=(255, 255, 255) if j < 3 else (180, 180, 255))
            self.shoot[2] += 1
            if k > 22: self.shoot = None
        ground = PH - 22
        # Immeubles : loin (sombres), puis près ; leur hauteur suit le spectre (égaliseur).
        for layer, (bl, col, amp, base) in enumerate(((FAR, (34, 26, 70), 30, 38), (NEAR, (16, 14, 34), 44, 24))):
            for (x, w, hgt, seed, roof) in bl:
                pos = min(1.0, max(0.0, (x + w / 2) / PW))
                b = band(st, abs(pos - 0.5) * 1.8 if layer else pos)
                h = int(base + hgt * amp + b * (26 if layer else 18))
                top = ground - h
                d.rectangle([x, top, x + w, ground], fill=col)
                if roof == 1: d.rectangle([x + w // 2 - 1, top - 6, x + w // 2, top], fill=col)
                if roof == 2: d.polygon([(x, top), (x + w // 2, top - 5), (x + w, top)], fill=col)
                # Fenêtres : allumées selon le niveau de la musique à cet endroit.
                wc = WIN[int(seed * 4) % 4]
                for wy in range(top + 3, ground - 3, 4):
                    for wx in range(x + 2, x + w - 2, 3):
                        hsh = (math.sin(wx * 12.9 + wy * 78.2 + seed * 100) * 43758.5) % 1
                        lit = hsh < 0.25 + b * 0.75 and (math.sin(t * 0.7 + hsh * 50) > -0.6)
                        if lit:
                            cc = wc if layer else tuple(int(v * 0.6) for v in wc)
                            d.rectangle([wx, wy, wx + 1, wy + 1], fill=cc)
        # Route et voitures (phares et feux arrière).
        d.rectangle([0, ground, PW, PH], fill=(24, 22, 30))
        for x in range(0, PW, 12):
            d.rectangle([(x - int(t * 40)) % PW, ground + 10, (x - int(t * 40)) % PW + 5, ground + 10], fill=(200, 190, 120))
        for k in range(4):
            cx = (k * 97 + t * (60 + 25 * k) * (1 + st.bass)) % (PW + 40) - 20
            d.rectangle([cx, ground + 4, cx + 10, ground + 7], fill=(90, 90, 140))
            d.point((cx + 10, ground + 5), fill=(255, 255, 200)); d.point((cx, ground + 5), fill=(255, 60, 60))
        for k in range(3):
            cx = PW - ((k * 131 + t * (50 + 30 * k) * (1 + st.bass)) % (PW + 40) - 20)
            d.rectangle([cx, ground + 13, cx + 10, ground + 16], fill=(140, 60, 90))
            d.point((cx, ground + 14), fill=(255, 255, 200)); d.point((cx + 10, ground + 14), fill=(255, 60, 60))
        return im.resize((W, H), Image.NEAREST)


if __name__ == '__main__':
    sts = states(); s = Pixel()
    encode('styles/out/pixel.mp4', (s.frame(x) for x in sts), 'Ville en pixels')
