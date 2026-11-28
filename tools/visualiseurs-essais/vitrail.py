# Vitrail : une rosace gothique ; chaque morceau de verre s'illumine avec sa partie de la musique, les anneaux
# tournent lentement en sens contraires, et la lumière qui traverse le verre bat avec les basses.
from base import *
from multiprocessing import Pool

GW, GH = 640, 360
JEWELS = [(196, 22, 52), (24, 64, 178), (12, 136, 84), (236, 156, 24), (126, 40, 158), (22, 156, 176), (210, 70, 20)]
# Anneaux de la rosace : (rayon, nombre de morceaux, sens et vitesse de rotation, décalage, couleurs)
RINGS = [(0.0, 1, 0.0, 0.0), (0.17, 8, 0.05, 0.0), (0.33, 8, -0.04, 0.5), (0.47, 16, 0.03, 0.0), (0.63, 16, -0.025, 0.5), (0.80, 24, 0.02, 0.0)]
R_WIN = 0.93
RING_COLS = [None, (JEWELS[0], JEWELS[3]), (JEWELS[1], JEWELS[5]), (JEWELS[2], JEWELS[4]), (JEWELS[6], JEWELS[1]), (JEWELS[4], JEWELS[3])]


def seeds(st):
    out = []
    k = 0
    for ri, (r, cnt, sp, off) in enumerate(RINGS):
        for i in range(cnt):
            a = (i + off) * 2 * math.pi / cnt + st.t * sp
            col = RING_COLS[ri][i % 2] if ri else (240, 200, 80)
            bp = (ri / (len(RINGS) - 1)) * 0.9 + (i % 4) * 0.02
            out.append((r * math.cos(a), r * math.sin(a), col, bp, ri))
            k += 1
    return out


def frame(st):
    sd = seeds(st)
    lum = [0.35 + 0.95 * band(st, s[3]) for s in sd]
    flash = 1 + st.kick * 0.25 + st.bass * 0.15
    out = bytearray(GW * GH * 3); o = 0
    for py in range(GH):
        y = (py - GH / 2) / (GH / 2)
        for px in range(GW):
            x = (px - GW / 2) / (GH / 2)
            r = math.hypot(x, y)
            if r > R_WIN + 0.035:
                # Mur de pierre, éclairé par la lumière colorée qui sort du vitrail.
                g = max(0.0, 1 - (r - R_WIN) / 1.2)
                c = (16 + 34 * g * flash, 14 + 22 * g * flash, 22 + 30 * g * flash)
            elif r > R_WIN:
                c = (22, 18, 26)  # cerclage de plomb et de pierre
            else:
                d1 = d2 = 9.0; i1 = 0
                for i, s in enumerate(sd):
                    dx = x - s[0]; dy = y - s[1]
                    dd = dx * dx + dy * dy
                    if dd < d1: d2 = d1; d1 = dd; i1 = i
                    elif dd < d2: d2 = dd
                d1 = math.sqrt(d1); d2 = math.sqrt(d2)
                edge = d2 - d1
                if edge < 0.018:
                    lead = 1 - edge / 0.018
                    c = (20 + 30 * (1 - lead), 18 + 26 * (1 - lead), 24 + 30 * (1 - lead))
                else:
                    col = sd[i1][2]
                    # Verre : plus lumineux au centre du morceau, et selon la musique.
                    k = lum[i1] * flash * (1.05 - 0.45 * min(1.0, d1 / 0.16))
                    k *= 0.85 + 0.15 * math.sin(px * 0.21 + py * 0.17) * math.sin(py * 0.13 - px * 0.07)  # verre bullé
                    c = (col[0] * k, col[1] * k, col[2] * k)
            out[o] = int(max(0, min(255, c[0]))); out[o + 1] = int(max(0, min(255, c[1]))); out[o + 2] = int(max(0, min(255, c[2]))); o += 3
    return bytes(out)


if __name__ == '__main__':
    sts = states()
    with Pool() as pool:
        R = pool.map(frame, sts, chunksize=2)
    from PIL import ImageChops
    def glow(b):
        im = Image.frombytes('RGB', (GW, GH), b).resize((W, H), Image.BICUBIC)
        bl = im.filter(ImageFilter.GaussianBlur(14)).point(lambda v: int(max(0, v - 60) * 0.6))
        return ImageChops.screen(im, bl)
    encode('styles/out/vitrail.mp4', (glow(b) for b in R), 'Vitrail')
