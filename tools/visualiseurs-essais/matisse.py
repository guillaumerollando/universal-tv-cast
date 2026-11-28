# Papiers découpés (à la Matisse) : algues, étoiles et feuilles aux bords coupés aux ciseaux, sur des aplats de
# couleur. Les algues ondulent avec les basses, chaque forme respire avec sa partie de la musique.
from base import *
import random

S = 2
WW, HH = W * S, H * S
random.seed(21)
BLUE = (34, 62, 166); CORAL = (238, 108, 78); YELLOW = (250, 198, 56); WHITE = (246, 240, 228)
BLACK = (24, 22, 30); GREEN = (36, 140, 96); PINK = (236, 150, 170)
COLS = [WHITE, CORAL, YELLOW, BLACK, GREEN, PINK]


def jitter(n):
    return [random.uniform(-1, 1) for _ in range(n)]


SHAPES = []
for i in range(15):
    kind = ['algue', 'etoile', 'feuille'][(i * 2 + i // 5) % 3]
    SHAPES.append(dict(kind=kind, x=0.1 + (i % 5) * 0.2 + random.uniform(-0.05, 0.05), y=0.17 + (i // 5) * 0.33 + random.uniform(-0.06, 0.06),
                       size=(random.uniform(0.15, 0.2) if kind == 'algue' else random.uniform(0.1, 0.15)),
                       rot=random.uniform(0, 6.28), spin=random.uniform(-0.12, 0.12), col=COLS[i % len(COLS)], ph=random.uniform(0, 6.28),
                       drift=(random.uniform(-0.004, 0.004), random.uniform(-0.003, 0.003)), bp=random.uniform(0, 1), jit=jitter(160),
                       lobes=random.randint(5, 8)))


def poly_algue(sh, st, cx, cy, size, rot):
    """Algue : une tige qui ondule, bordée de lobes arrondis des deux côtés."""
    L = size * HH * 2.2
    left, right = [], []
    N = 40
    for k in range(N + 1):
        s = k / N
        sway = math.sin(s * 3 + st.t * 1.4 + sh['ph']) * s * L * (0.08 + st.bass * 0.18)
        w = size * HH * 0.42 * math.sin(math.pi * min(1, s * 1.05)) ** 0.7 * (0.55 + 0.45 * abs(math.sin(s * sh['lobes'] * math.pi)))
        w *= 1 + 0.04 * sh['jit'][k]
        px, py = sway, -s * L + L / 2
        left.append((px - w, py)); right.append((px + w, py))
    pts = left + right[::-1]
    c, s_ = math.cos(rot), math.sin(rot)
    return [(cx + x * c - y * s_, cy + x * s_ + y * c) for x, y in pts]


def poly_polar(sh, st, cx, cy, size, rot, fn):
    pts = []
    N = 120
    for k in range(N):
        th = k * 2 * math.pi / N
        r = size * HH * fn(th) * (1 + 0.025 * sh['jit'][k])
        pts.append((cx + math.cos(th + rot) * r, cy + math.sin(th + rot) * r))
    return pts


class Matisse:
    def frame(self, st):
        t = st.t
        im = Image.new('RGB', (WW, HH), BLUE)
        d = ImageDraw.Draw(im)
        # Grands aplats de fond (comme des feuilles de papier collées), qui glissent très lentement.
        d.rectangle([WW * (0.58 + 0.02 * math.sin(t * 0.1)), 0, WW, HH * 0.55], fill=CORAL)
        d.rectangle([0, HH * (0.68 + 0.02 * math.sin(t * 0.13)), WW * 0.36, HH], fill=YELLOW)
        for sh in SHAPES:
            b = band(st, sh['bp'])
            size = sh['size'] * (1 + b * 0.22 + st.pulse * 0.05)
            cx = ((sh['x'] + sh['drift'][0] * t) % 1.1 - 0.05) * WW
            cy = ((sh['y'] + sh['drift'][1] * t) % 1.1 - 0.05) * HH
            rot = sh['rot'] + sh['spin'] * t + math.sin(t * 0.8 + sh['ph']) * 0.15 * (0.5 + st.bass)
            if sh['kind'] == 'algue':
                pts = poly_algue(sh, st, cx, cy, size, rot)
            elif sh['kind'] == 'etoile':
                lob = sh['lobes']
                pts = poly_polar(sh, st, cx, cy, size * 0.8, rot, lambda th: 0.45 + 0.55 * abs(math.cos(th * lob / 2)) ** 1.6)
            else:
                lob = sh['lobes']; ph = sh['ph']
                pts = poly_polar(sh, st, cx, cy, size * 0.75, rot, lambda th: 0.75 + 0.22 * math.sin(th * 3 + ph) + 0.12 * math.sin(th * lob + t * 0.6))
            col = sh['col']
            # Le papier d'en dessous ne doit pas avoir la même couleur : l'algue blanche sur fond blanc s'efface.
            d.polygon(pts, fill=col)
        return im.resize((W, H), Image.LANCZOS)


if __name__ == '__main__':
    sts = states(); s = Matisse()
    encode('styles/out/matisse.mp4', (s.frame(x) for x in sts), 'Papiers découpés')
