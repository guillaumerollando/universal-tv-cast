# Pompons : des boules de poils pastel sautent sur les battements (écrasées à l'atterrissage, étirées en l'air) ;
# leurs poils frémissent avec les aigus. Tout doux.
from base import *
import random

S = 2
WW, HH = W * S, H * S
random.seed(23)
FLOOR = HH * 0.80
POMS = []
cols = [(255, 170, 200), (170, 230, 210), (200, 180, 255), (255, 220, 140), (160, 210, 255), (255, 190, 160)]
for i in range(6):
    POMS.append(dict(x=WW * (0.1 + i * 0.16), r=HH * random.uniform(0.09, 0.13), col=cols[i], y=0.0, vy=0.0, sq=0.0,
                     strands=[(random.uniform(0, 2 * math.pi), random.uniform(0.7, 1.08), random.uniform(-0.6, 0.6), random.uniform(0, 6.28)) for _ in range(900)],
                     bp=random.uniform(0.3, 1.0), delay=i * 0.07))


def vgrad(c0, c1):
    im = Image.new('RGB', (1, HH))
    for y in range(HH):
        im.putpixel((0, y), mix(c0, c1, y / (HH - 1)))
    return im.resize((WW, HH))


BG = vgrad((255, 236, 244), (236, 226, 255))


class Poms:
    def __init__(self):
        self.prev_kick = 0.0
        self.pending = []

    def frame(self, st):
        t = st.t
        im = BG.copy()
        d = ImageDraw.Draw(im, 'RGBA')
        d.rectangle([0, FLOOR, WW, HH], fill=(244, 214, 232))
        # Un battement fait sauter les pompons, l'un après l'autre (petite vague).
        if st.kick > 0.45 and self.prev_kick <= 0.45:
            for p in POMS:
                self.pending.append([p, p['delay'], 0.9 + st.bass * 1.4])
        self.prev_kick = st.kick
        for item in list(self.pending):
            item[1] -= 1 / FPS
            if item[1] <= 0:
                p = item[0]
                if p['y'] <= 0.001: p['vy'] = item[2] * HH * 0.9
                self.pending.remove(item)
        eyes = []
        for p in POMS:
            # Physique : gravité, rebond amorti, écrasement à l'atterrissage.
            p['vy'] -= HH * 3.2 / FPS
            p['y'] += p['vy'] / FPS
            if p['y'] < 0:
                if p['vy'] < -HH * 0.2: p['sq'] = min(0.35, -p['vy'] / HH * 0.12)
                p['y'] = 0; p['vy'] = 0
            p['sq'] *= 0.82
            stretch = min(0.18, abs(p['vy']) / HH * 0.06)
            sx = 1 + p['sq'] - stretch * 0.5; sy = 1 - p['sq'] + stretch
            r = p['r']
            cx = p['x']; cy = FLOOR - r * sy - p['y']
            # Ombre au sol (plus petite quand il saute).
            sh = max(0.3, 1 - p['y'] / (HH * 0.4))
            d.ellipse([cx - r * sh, FLOOR - r * 0.12 * sh, cx + r * sh, FLOOR + r * 0.12 * sh], fill=(200, 150, 190, int(90 * sh)))
            b = band(st, p['bp'])
            col = p['col']
            dark = tuple(int(c * 0.78) for c in col)
            d.ellipse([cx - r * sx * 0.8, cy - r * sy * 0.8, cx + r * sx * 0.8, cy + r * sy * 0.8], fill=tuple(int(c * 0.92) for c in col))
            # Poils : de courts traits depuis l'intérieur vers l'extérieur, qui frémissent.
            for (a, ln, tw, ph) in p['strands']:
                wig = math.sin(t * 9 + ph) * 0.06 * (0.3 + b)
                aa = a + tw * 0.2 + wig
                r0 = r * 0.15; r1 = r * ln * (1 + 0.08 * b)
                x0 = cx + math.cos(a) * r0 * sx; y0 = cy + math.sin(a) * r0 * sy
                x1 = cx + math.cos(aa) * r1 * sx; y1 = cy + math.sin(aa) * r1 * sy
                light = 0.85 + 0.3 * (-math.sin(a) * 0.6 - math.cos(a) * 0.3 + 0.4) + (ln - 1) * 0.6
                c = tuple(int(min(255, cc * light + 30)) for cc in col)
                d.line([(x0, y0), (x1, y1)], fill=c + (150,), width=7)
            eyes.append((cx, cy, r, sx, sy))
        im = im.filter(ImageFilter.GaussianBlur(2.2))
        d = ImageDraw.Draw(im, 'RGBA')
        for (cx, cy, r, sx, sy) in eyes:
            # Petits yeux brillants.
            ey = cy - r * 0.1 * sy
            for ex in (cx - r * 0.25 * sx, cx + r * 0.25 * sx):
                d.ellipse([ex - r * 0.09, ey - r * 0.13, ex + r * 0.09, ey + r * 0.13], fill=(40, 30, 50))
                d.ellipse([ex - r * 0.03 - r * 0.02, ey - r * 0.08, ex + r * 0.03 - r * 0.02, ey - r * 0.02], fill=(255, 255, 255))
        return im.resize((W, H), Image.LANCZOS)


if __name__ == '__main__':
    sts = states(); s = Poms()
    encode('styles/out/pompons.mp4', (s.frame(x) for x in sts), 'Pompons')
