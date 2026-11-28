# Estampe japonaise : soleil rouge sur papier crème, mer d'écailles « seigaiha » en perspective dont la houle suit
# les basses ; l'anneau d'or des écailles scintille avec les aigus.
from base import *
import random

S = 2
WW, HH = W * S, H * S
HOR = int(HH * 0.42)
PAPER = (241, 232, 212)
INDIGO = (28, 44, 96)
BLUE = (64, 112, 172)
SKY_BLUE = (120, 160, 205)
GOLD = (214, 166, 64)
RED = (204, 52, 44)
random.seed(7)
CLOUDS = [(random.uniform(0, 1), random.uniform(0.08, 0.30), random.uniform(0.10, 0.22), random.uniform(0.004, 0.012)) for _ in range(5)]


class Sea:
    def frame(self, st):
        im = Image.new('RGB', (WW, HH), PAPER)
        d = ImageDraw.Draw(im, 'RGBA')
        t = st.t
        # Ciel : soleil rouge (gonfle doucement sur les basses), nuages en traits horizontaux qui glissent.
        sx, sy = WW * 0.72, HOR - HH * 0.15
        R = HH * 0.12 * (1 + st.bass * 0.05 + st.pulse * 0.04)
        for k in range(6, 0, -1):
            rr = R * (1 + k * 0.08)
            d.ellipse([sx - rr, sy - rr, sx + rr, sy + rr], fill=RED + (10,))
        d.ellipse([sx - R, sy - R, sx + R, sy + R], fill=RED)
        for (cx0, cy, ln, sp) in CLOUDS:
            cx = ((cx0 + t * sp) % 1.3 - 0.15) * WW
            for j in range(3):
                y = cy * HH + j * 22
                w = ln * WW * (1 - j * 0.22)
                d.rounded_rectangle([cx - w / 2 + j * 30, y - 7, cx + w / 2 + j * 30, y + 7], radius=7, fill=INDIGO + (200,))
        d.rectangle([0, HOR + 6, WW, HH], fill=INDIGO)
        # Mer : rangées d'écailles de l'horizon vers soi (perspective), chacune recouvre la précédente.
        N = 17
        for k in range(N + 1):
            z = (k + 1) / (N + 1)
            yb = HOR + (HH - HOR) * z ** 1.7
            Rk = 14 + 190 * z ** 1.7
            off = (Rk if k % 2 else 0)
            # Houle : les rangées ondulent, plus fort sur les basses (et plus près de soi).
            amp = (6 + 40 * z) * (0.4 + st.bass * 1.2 + st.pulse * 0.4)
            x = -2 * Rk + off - (t * 30 * z) % (2 * Rk)
            while x < WW + 2 * Rk:
                ph = x / WW * 6.0 - t * 1.6 + k * 0.45
                y = yb + amp * math.sin(ph)
                spark = band(st, 0.2 + 0.7 * (x / WW))
                rings = [INDIGO, PAPER, BLUE, PAPER, (GOLD if spark > 0.42 else SKY_BLUE), PAPER, INDIGO]
                for i, col in enumerate(rings):
                    rr = Rk * (1 - i / len(rings))
                    d.pieslice([x - rr, y - rr, x + rr, y + rr], 180, 360, fill=col)
                    if i == 0:
                        d.rectangle([x - rr, y, x + rr, y + Rk * 0.12], fill=col)
                x += 2 * Rk
        # Grain du papier.
        return im.resize((W, H), Image.LANCZOS)


if __name__ == '__main__':
    sts = states(); s = Sea()
    encode('styles/out/vagues.mp4', (s.frame(x) for x in sts), 'Mer japonaise')
