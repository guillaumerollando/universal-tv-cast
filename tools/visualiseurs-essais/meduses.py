# Méduses : dans le bleu des profondeurs, des méduses lumineuses se contractent sur les basses et montent par à-coups,
# leurs filaments ondulent derrière elles ; rayons de lumière venus de la surface, bulles, plancton.
from base import *
import random

S = 2
WW, HH = W * S, H * S
random.seed(41)
JELLY = [dict(x=0.08 + i * 0.105 + random.uniform(-0.03, 0.03), y=random.uniform(0.15, 1.1), r=random.uniform(0.07, 0.14), col=random.choice([(255, 120, 220), (120, 220, 255), (190, 140, 255), (120, 255, 210)]),
              ph=random.uniform(0, 6.28), bp=random.uniform(0, 0.6), sp=random.uniform(0.012, 0.03)) for i in range(9)]
PLANK = [(random.uniform(0, 1), random.uniform(0, 1), random.uniform(0, 6.28)) for _ in range(120)]


def vgrad(w, h, c0, c1):
    im = Image.new('RGB', (1, h))
    for y in range(h):
        im.putpixel((0, y), mix(c0, c1, (y / (h - 1)) ** 0.8))
    return im.resize((w, h))


SEA = vgrad(WW, HH, (10, 60, 110), (2, 8, 26))


class Jelly:
    def __init__(self):
        self.ys = [j['y'] for j in JELLY]

    def frame(self, st):
        t = st.t
        im = SEA.copy()
        d = ImageDraw.Draw(im, 'RGBA')
        # Rayons de lumière depuis la surface.
        for k in range(6):
            x0 = WW * (0.1 + k * 0.17) + math.sin(t * 0.2 + k) * WW * 0.04
            w = WW * 0.03
            d.polygon([(x0 - w, 0), (x0 + w, 0), (x0 + w * 4 + WW * 0.1, HH), (x0 - w * 2 + WW * 0.1, HH)], fill=(150, 220, 255, 10))
        # Plancton qui scintille.
        for (x, y, ph) in PLANK:
            a = 60 + 120 * max(0.0, math.sin(t * 1.5 + ph * 7)) * (0.5 + st.level)
            px = (x + 0.01 * math.sin(t * 0.3 + ph)) * WW; py = ((y - t * 0.01) % 1.0) * HH
            d.ellipse([px - 3, py - 3, px + 3, py + 3], fill=(200, 255, 240, int(min(255, a))))
        for i, j in enumerate(JELLY):
            b = band(st, j['bp'])
            # Contraction (battement) : la cloche se serre et la méduse monte d'un coup.
            beat = 0.5 + 0.5 * math.sin(t * 2.4 + j['ph'])
            squeeze = beat * 0.18 + st.kick * 0.15 + b * 0.12
            self.ys[i] -= (j['sp'] * (0.4 + squeeze * 3)) / FPS
            if self.ys[i] < -0.3: self.ys[i] += 1.6
            cx = (j['x'] + 0.03 * math.sin(t * 0.4 + j['ph'])) * WW
            cy = self.ys[i] * HH
            R = j['r'] * HH
            rw = R * (1 - squeeze * 0.35); rh = R * (0.75 + squeeze * 0.25)
            col = j['col']
            glow = 0.55 + b * 0.6 + st.pulse * 0.2
            # Filaments : ondulent derrière (en dessous), plus vite quand elle nage.
            for k in range(7):
                ox = (k / 6 - 0.5) * rw * 1.5
                pts = []
                for s in range(16):
                    u = s / 15
                    pts.append((cx + ox + math.sin(u * 5 + t * 2.2 + k + j['ph']) * R * 0.18 * u, cy + rh * 0.2 + u * R * (2.2 + 0.4 * math.sin(t + k))))
                d.line(pts, fill=col + (int(110 * min(1, glow)),), width=4, joint='curve')
            # Halo, cloche translucide, bord brillant, cœur.
            for k in range(6, 0, -1):
                rr = 1 + k * 0.22
                d.ellipse([cx - rw * rr, cy - rh * rr, cx + rw * rr, cy + rh * 0.35 * rr], fill=col + (int(8 * glow),))
            d.chord([cx - rw, cy - rh, cx + rw, cy + rh], 180, 360, fill=col + (int(90 * min(1, glow)),))
            d.arc([cx - rw, cy - rh, cx + rw, cy + rh], 180, 360, fill=tuple(min(255, c + 60) for c in col) + (230,), width=6)
            d.ellipse([cx - rw * 0.35, cy - rh * 0.55, cx + rw * 0.35, cy - rh * 0.1], fill=(255, 255, 255, int(70 * min(1, glow))))
        # Bulles qui remontent.
        for k in range(18):
            bx = (k * 0.137 + 0.02 * math.sin(t + k)) % 1.0 * WW
            by = HH - ((t * (0.05 + k % 4 * 0.02) + k * 0.31) % 1.1) * HH
            r = 5 + (k % 3) * 4
            d.ellipse([bx - r, by - r, bx + r, by + r], outline=(200, 240, 255, 150), width=3)
        return im.resize((W, H), Image.LANCZOS)


if __name__ == '__main__':
    sts = states(); s = Jelly()
    encode('styles/out/meduses.mp4', (s.frame(x) for x in sts), 'Méduses')
