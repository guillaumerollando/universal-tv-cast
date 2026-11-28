# Néons : des enseignes au néon (cœur, éclair, note de musique, vague, étoile, onde) sur un mur de briques ;
# chacune s'allume avec sa partie de la musique et éclaire le mur ; l'une grésille de temps en temps.
from base import *
import random

S = 2
WW, HH = W * S, H * S
random.seed(77)


def bricks():
    im = Image.new('RGB', (WW, HH), (20, 16, 20))
    d = ImageDraw.Draw(im)
    bw, bh = 120, 46
    for row in range(HH // bh + 1):
        off = (bw // 2) if row % 2 else 0
        for col in range(-1, WW // bw + 2):
            x = col * bw + off; y = row * bh
            v = random.randint(-6, 6)
            d.rectangle([x + 4, y + 4, x + bw - 4, y + bh - 4], fill=(44 + v, 26 + v // 2, 30 + v // 2))
    return im


WALL = bricks()


def heart(cx, cy, s):
    return [(cx + s * 16 * math.sin(a) ** 3 / 16, cy - s * (13 * math.cos(a) - 5 * math.cos(2 * a) - 2 * math.cos(3 * a) - math.cos(4 * a)) / 16) for a in [i * 2 * math.pi / 80 for i in range(81)]]


def bolt(cx, cy, s):
    return [(cx + x * s, cy + y * s) for x, y in [(0.2, -1), (-0.45, 0.1), (0.05, 0.1), (-0.2, 1), (0.5, -0.2), (0.0, -0.2), (0.2, -1)]]


def star(cx, cy, s):
    return [(cx + math.cos(-math.pi / 2 + i * math.pi / 5) * s * (1 if i % 2 == 0 else 0.45), cy + math.sin(-math.pi / 2 + i * math.pi / 5) * s * (1 if i % 2 == 0 else 0.45)) for i in range(11)]


def wave(cx, cy, s, t):
    return [(cx + (i / 40 - 0.5) * s * 3, cy + math.sin(i / 40 * 4 * math.pi + t * 3) * s * 0.35) for i in range(41)]


SIGNS = [  # forme, position, taille, couleur, partie du spectre, grésille ?
    ('heart', 0.18, 0.32, 0.17, (255, 60, 150), 0.05, False), ('bolt', 0.42, 0.30, 0.16, (255, 220, 60), 0.25, True),
    ('note', 0.66, 0.33, 0.15, (60, 220, 255), 0.45, False), ('star', 0.86, 0.30, 0.13, (190, 90, 255), 0.65, False),
    ('wave', 0.30, 0.74, 0.13, (80, 255, 160), 0.15, False), ('ring', 0.72, 0.74, 0.12, (255, 130, 60), 0.85, False),
]


class Neons:
    def frame(self, st):
        t = st.t
        im = WALL.copy()
        d = ImageDraw.Draw(im, 'RGBA')
        for (kind, x, y, sz, col, bp, glitchy) in SIGNS:
            cx, cy, s = x * WW, y * HH, sz * HH
            b = band(st, bp)
            on = 0.25 + b * 0.85 + st.kick * 0.2
            if glitchy and math.sin(t * 13.7) * math.sin(t * 3.1) > 0.82: on *= 0.15  # néon fatigué qui grésille
            on = min(1.0, on)
            # Lueur sur le mur.
            for k in range(8, 0, -1):
                rr = s * (0.6 + k * 0.28)
                d.ellipse([cx - rr * 1.3, cy - rr, cx + rr * 1.3, cy + rr], fill=col + (int(7 * on),))
            if kind == 'heart': paths = [heart(cx, cy + s * 0.1, s * 0.95)]
            elif kind == 'bolt': paths = [bolt(cx, cy, s)]
            elif kind == 'star': paths = [star(cx, cy, s) + [star(cx, cy, s)[0]]]
            elif kind == 'wave': paths = [wave(cx, cy, s, t)]
            elif kind == 'ring':
                rr = s * (0.8 + b * 0.15)
                paths = [[(cx + math.cos(a) * rr, cy + math.sin(a) * rr) for a in [i * 2 * math.pi / 60 for i in range(61)]]]
            else:  # note de musique : deux têtes, deux hampes, une barre
                h = s
                paths = [[(cx - h * 0.45, cy + h * 0.55), (cx - h * 0.45, cy - h * 0.7), (cx + h * 0.55, cy - h * 0.9), (cx + h * 0.55, cy + h * 0.35)]]
                for hx, hy in ((cx - h * 0.62, cy + h * 0.6), (cx + h * 0.38, cy + h * 0.4)):
                    paths.append([(hx + math.cos(a) * h * 0.2, hy + math.sin(a) * h * 0.14) for a in [i * 2 * math.pi / 30 for i in range(31)]])
            for p in paths:
                d.line(p, fill=col + (int(40 * on),), width=40, joint='curve')
                d.line(p, fill=col + (int(110 * on),), width=18, joint='curve')
                core = tuple(int(c * (0.5 + 0.5 * on) + 255 * 0.5 * on) for c in col)
                d.line(p, fill=core + (int(120 + 135 * on),), width=7, joint='curve')
        return im.resize((W, H), Image.LANCZOS)


if __name__ == '__main__':
    sts = states(); s = Neons()
    encode('styles/out/neons.mp4', (s.frame(x) for x in sts), 'Néons')
