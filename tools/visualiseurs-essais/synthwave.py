# Synthwave : coucher de soleil néon des années 80. Montagnes = égaliseur, grille qui défile au tempo des basses.
from base import *
import random

S = 2
WW, HH = W * S, H * S
HOR = int(HH * 0.60)
random.seed(4)
STARS = [(random.uniform(0, WW), random.uniform(0, HOR * 0.85), random.uniform(1, 3.2), random.uniform(0, 6.28)) for _ in range(170)]
RIDGE_A = [random.uniform(0, 1) for _ in range(80)]
RIDGE_B = [random.uniform(0, 1) for _ in range(80)]


def vgrad(w, h, stops):
    im = Image.new('RGB', (1, h))
    px = im.load()
    for y in range(h):
        f = y / (h - 1)
        for i in range(len(stops) - 1):
            (p0, c0), (p1, c1) = stops[i], stops[i + 1]
            if p0 <= f <= p1:
                px[0, y] = mix(c0, c1, (f - p0) / max(1e-6, p1 - p0)); break
    return im.resize((w, h))


SKY = vgrad(WW, HOR, [(0, (14, 4, 34)), (0.55, (70, 16, 92)), (0.85, (170, 40, 120)), (1, (255, 110, 90))])
FLOOR = vgrad(WW, HH - HOR, [(0, (60, 10, 70)), (0.25, (22, 4, 40)), (1, (8, 2, 18))])
SUNR = int(HH * 0.27)
SUNG = vgrad(SUNR * 2, SUNR * 2, [(0, (255, 236, 110)), (0.45, (255, 150, 80)), (1, (255, 40, 140))])


def smooth_noise(arr, x):
    i = int(x) % len(arr); j = (i + 1) % len(arr); f = x - int(x)
    f = f * f * (3 - 2 * f)
    return arr[i] * (1 - f) + arr[j] * f


class Synth:
    def __init__(self):
        self.phase = 0.0

    def frame(self, st):
        im = Image.new('RGB', (WW, HH))
        im.paste(SKY, (0, 0)); im.paste(FLOOR, (0, HOR))
        d = ImageDraw.Draw(im, 'RGBA')
        # Étoiles qui scintillent.
        for (x, y, r, ph) in STARS:
            a = 90 + 120 * (0.5 + 0.5 * math.sin(st.t * 2.2 + ph)) * (0.6 + st.level)
            d.ellipse([x - r, y - r, x + r, y + r], fill=(255, 230, 255, int(min(255, a))))
        # Soleil : halo, dégradé, bandes qui descendent.
        R = SUNR * 0.9 * (1 + st.pulse * 0.035 + st.bass * 0.02)
        cx, cy = WW / 2, HOR - SUNR * 0.9 * 0.62
        for k in range(14, 0, -1):
            rr = R * (1 + k * 0.06)
            d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], fill=(255, 80, 150, int(6 + st.bass * 5)))
        mask = Image.new('L', (SUNR * 2, SUNR * 2), 0)
        md = ImageDraw.Draw(mask)
        md.ellipse([SUNR - R, SUNR - R, SUNR + R, SUNR + R], fill=255)
        sp = SUNR * 0.13
        off = (st.t * 0.35) % 1.0
        for k in range(-3, 9):
            yy = -SUNR * 0.25 + (k + off) * sp          # depuis un peu au-dessus du milieu, vers le bas
            th = max(0.0, (yy + SUNR * 0.3) / (SUNR * 1.2)) * sp * 0.72
            if th > 1:
                md.rectangle([0, SUNR + yy - th / 2, SUNR * 2, SUNR + yy + th / 2], fill=0)
        # Le soleil se couche derrière l'horizon : rien sous la ligne.
        md.rectangle([0, HOR - (cy - SUNR), SUNR * 2, SUNR * 2], fill=0)
        im.paste(SUNG, (int(cx - SUNR), int(cy - SUNR)), mask)
        # Montagnes : la crête suit le spectre (graves au centre, aigus sur les côtés).
        for layer, (ridge, base_h, amp, fill, edge) in enumerate((
                (RIDGE_A, 0.10, 0.11, (36, 8, 64, 255), (90, 230, 255)),
                (RIDGE_B, 0.045, 0.07, (20, 4, 40, 255), (255, 70, 200)))):
            pts = [(0, HOR)]
            for i in range(0, 65):
                x = i / 64 * WW
                pos = abs(x - WW / 2) / (WW / 2)
                b = band(st, pos * 0.9 + layer * 0.05)
                hgt = HH * (base_h * (0.35 + 0.65 * smooth_noise(ridge, i * 0.22 + layer * 7)) + amp * b * (1 - pos * 0.3))
                pts.append((x, HOR - hgt))
            pts.append((WW, HOR))
            d.polygon(pts, fill=fill)
            line = pts[1:-1]
            d.line(line, fill=edge + (60,), width=16, joint='curve')
            d.line(line, fill=edge + (230,), width=4, joint='curve')
        # Grille au sol : lignes de fuite et lignes qui arrivent vers soi (vitesse = basses).
        self.phase += (0.7 + st.bass * 2.2 + st.pulse * 0.8) / FPS
        glow = 0.55 + st.kick * 0.45
        col = (255, 60, 210)
        for i in range(-24, 25):
            x1 = WW / 2 + i * WW * 0.09
            d.line([(WW / 2 + i * 6, HOR), (x1 * 1.0 + (x1 - WW / 2) * 1.8, HH)], fill=col + (int(60 * glow),), width=12)
            d.line([(WW / 2 + i * 6, HOR), (x1 * 1.0 + (x1 - WW / 2) * 1.8, HH)], fill=col + (int(200 * glow),), width=3)
        f = self.phase % 1.0
        for k in range(1, 26):
            z = k - f
            if z <= 0.05: continue
            y = HOR + (HH - HOR) * (0.9 / z)
            if y > HH: continue
            a = min(1, (y - HOR) / (HH * 0.12))
            d.line([(0, y), (WW, y)], fill=col + (int(60 * glow * a),), width=14)
            d.line([(0, y), (WW, y)], fill=col + (int(220 * glow * a),), width=3)
        # Ligne d'horizon lumineuse.
        d.line([(0, HOR), (WW, HOR)], fill=(255, 180, 220, 200), width=5)
        return im.resize((W, H), Image.LANCZOS)


if __name__ == '__main__':
    sts = states(); s = Synth()
    encode('styles/out/synthwave.mp4', (s.frame(x) for x in sts), 'Synthwave')
