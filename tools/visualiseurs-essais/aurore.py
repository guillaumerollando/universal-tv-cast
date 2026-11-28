# Aurore boréale : des rideaux de lumière ondulent au-dessus des montagnes et se reflètent dans un lac ; ils
# s'allument avec la musique (chaque endroit du ciel suit une partie du spectre), le vert monte vers le violet.
from base import *
from multiprocessing import Pool

GW, GH = 640, 360
GREEN = (70, 255, 150); MAG = (190, 70, 220)
RIBBONS = [(0.50, 0.0, 0.75), (0.60, 2.1, 0.6), (0.42, 4.0, 0.45)]  # hauteur, phase, force


def mount(x):
    return 0.78 + 0.05 * math.sin(x * 2.3 + 1) + 0.03 * math.sin(x * 5.7) + 0.015 * math.sin(x * 13.1)


def sky(st, x, y, bands):
    """Couleur du ciel (sans montagnes) au point (x en largeur relative, y en hauteur relative)."""
    t = st.t
    r = 8 + 14 * y; g = 12 + 30 * y; b = 32 + 46 * y
    # Étoiles (fixes, qui scintillent).
    hsh = math.sin(x * 12.9898 * 640 + y * 78.233 * 360) * 43758.5453
    hsh -= math.floor(hsh)
    if hsh > 0.9965 and y < 0.7:
        tw = 0.5 + 0.5 * math.sin(t * 3 + hsh * 100)
        r += 180 * tw; g += 180 * tw; b += 200 * tw
    for (h, ph, k) in RIBBONS:
        base = h + 0.07 * math.sin(x * 4.1 + t * 0.22 + ph) + 0.035 * math.sin(x * 9.3 - t * 0.35 + ph * 2)
        dy = base - y  # > 0 : au-dessus de la base du rideau
        if dy > -0.03:
            bi = bands[min(len(bands) - 1, int(x * (len(bands) - 1)))]
            height = 0.12 + 0.16 * bi + st.bass * 0.05
            prof = math.exp(-dy / height) if dy > 0 else math.exp(dy / 0.008)
            rays = 0.35 + 0.65 * math.sin(x * 140 + 4 * math.sin(x * 11 + t * 0.6 + ph)) ** 2
            gaps = max(0.0, 0.5 + 0.7 * math.sin(x * 2.7 + st.t * 0.12 + ph * 1.7)) ** 1.5
            inten = k * prof * rays * gaps * (0.3 + 0.8 * bi + 0.2 * st.pulse)
            m = min(1.0, max(0.0, dy) / (height * 1.4))
            cr = GREEN[0] * (1 - m) + MAG[0] * m; cg = GREEN[1] * (1 - m) + MAG[1] * m; cb = GREEN[2] * (1 - m) + MAG[2] * m
            r += cr * inten; g += cg * inten; b += cb * inten
    return r, g, b


def frame(st):
    bands = [band(st, i / 31) for i in range(32)]
    out = bytearray(GW * GH * 3); o = 0
    LAKE = 0.88
    for py in range(GH):
        y = py / GH
        for px in range(GW):
            x = px / GW
            if y < LAKE:
                if y > mount(x):
                    c = (6, 8, 16)  # montagnes
                else:
                    c = sky(st, x, y, bands)
            else:
                # Lac : reflet du ciel, assombri et brouillé par de petites vagues.
                # (reflet stylisé : l'ombre des montagnes au bord, puis l'aurore)
                ry = 0.66 - (y - LAKE - 0.03) * 3.0
                rx = x + 0.004 * math.sin(y * 300 + st.t * 2)
                if y - LAKE < 0.03 + 0.01 * math.sin(x * 9):
                    c = (5, 7, 14)
                else:
                    sr, sg, sb = sky(st, rx, max(0.0, ry), bands)
                    c = (sr * 0.55 + 4, sg * 0.55 + 6, sb * 0.6 + 10)
            out[o] = int(min(255, c[0])); out[o + 1] = int(min(255, c[1])); out[o + 2] = int(min(255, c[2])); o += 3
    return bytes(out)


if __name__ == '__main__':
    sts = states()
    with Pool() as pool:
        R = pool.map(frame, sts, chunksize=2)
    from PIL import ImageChops
    def glow(b):
        im = Image.frombytes('RGB', (GW, GH), b).resize((W, H), Image.BICUBIC)
        bl = im.filter(ImageFilter.GaussianBlur(10)).point(lambda v: int(max(0, v - 40) * 0.5))
        return ImageChops.screen(im, bl)
    encode('styles/out/aurore.mp4', (glow(b) for b in R), 'Aurore boréale')
