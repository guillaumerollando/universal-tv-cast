# Kaléidoscope : des perles de verre colorées glissent entre deux miroirs ; l'image se recompose sans cesse en
# rosace à 8 branches. Les perles grossissent avec leur partie de la musique, le tout tourne et respire sur les basses.
from base import *
from multiprocessing import Pool

GW, GH = 640, 360
SECT = 8
import random
random.seed(5)
_COLS = [(255, 90, 120), (255, 200, 60), (70, 190, 255), (140, 255, 170), (190, 110, 255), (255, 255, 255), (255, 140, 60), (80, 255, 230)]
BEADS = [(random.uniform(0.08, 1.75), random.uniform(-0.35, 0.35), random.uniform(0, 6.28), random.uniform(0.06, 0.2),
          _COLS[i % len(_COLS)], random.uniform(0, 1)) for i in range(22)]


def frame(st):
    t = st.t
    wedge = math.pi / SECT
    zoom = 1.0 - st.bass * 0.08 - st.pulse * 0.05
    rot = t * 0.12
    beads = []
    for (orb, sp, ph, sz, col, bp) in BEADS:
        a = ph + t * sp
        # Position dans le coin entre les miroirs (angle replié dans [0, wedge]).
        x = orb + 0.22 * math.sin(a * 0.7); y = (0.5 + 0.5 * math.sin(a)) * wedge * orb
        r = sz * (1 + band(st, bp) * 0.6)
        beads.append((x, y, r, col))
    out = bytearray(GW * GH * 3); o = 0
    for py in range(GH):
        yy = (py - GH / 2) / (GH / 2)
        for px in range(GW):
            xx = (px - GW / 2) / (GH / 2)
            r = math.hypot(xx, yy) * zoom
            a = math.atan2(yy, xx) + rot
            # Repli dans un secteur, en miroir.
            a = a % (2 * wedge)
            if a > wedge: a = 2 * wedge - a
            u = r * math.cos(a); v = r * math.sin(a)
            # Fond : dégradé sombre qui pulse.
            c = [18 + 30 * r, 10 + 12 * r, 40 + 40 * r]
            for (bx, by, br, col) in beads:
                dx = u - bx; dy = v - by
                dd = math.sqrt(dx * dx + dy * dy)
                if dd < br + 0.012:
                    edge = min(1.0, max(0.0, (br - dd) / 0.012))
                    # Verre : plus clair au centre, liseré sombre, petit reflet.
                    k = 0.65 + 0.45 * max(0.0, 1 - dd / br) ** 0.5
                    hl = max(0.0, 1 - math.hypot(dx + br * 0.35, dy + br * 0.35) / (br * 0.35)) * 0.6
                    rim = 1.0 if dd > br * 0.88 else 0.0
                    for i in range(3):
                        g = col[i] * k * (1 - 0.6 * rim) + 255 * hl
                        c[i] = c[i] * (1 - edge * 0.62) + g * edge * 0.62
            out[o] = int(min(255, c[0])); out[o + 1] = int(min(255, c[1])); out[o + 2] = int(min(255, c[2])); o += 3
    return bytes(out)


if __name__ == '__main__':
    sts = states()
    with Pool() as pool:
        R = pool.map(frame, sts, chunksize=2)
    from PIL import ImageChops
    def glow(b):
        im = Image.frombytes('RGB', (GW, GH), b).resize((W, H), Image.BICUBIC)
        bl = im.filter(ImageFilter.GaussianBlur(9)).point(lambda v: int(max(0, v - 70) * 0.5))
        return ImageChops.screen(im, bl)
    encode('styles/out/kaleido.mp4', (glow(b) for b in R), 'Kaléidoscope')
