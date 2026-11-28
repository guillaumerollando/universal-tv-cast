# Lampe à lave : des bulles de cire qui montent, fusionnent et se séparent ; elles gonflent avec la musique.
from base import *
from multiprocessing import Pool

GW, GH = 640, 360
BLOBS = [  # x relatif, amplitude x, vitesse, phase, rayon, partie du spectre
    (0.30, 0.05, 0.11, 0.0, 0.16, 0.05), (0.62, 0.06, 0.08, 1.7, 0.19, 0.15), (0.45, 0.07, 0.13, 3.1, 0.13, 0.3),
    (0.75, 0.04, 0.10, 4.4, 0.14, 0.45), (0.20, 0.05, 0.09, 5.3, 0.12, 0.6), (0.52, 0.08, 0.07, 2.4, 0.17, 0.1),
    (0.85, 0.03, 0.12, 0.9, 0.11, 0.75), (0.38, 0.06, 0.15, 4.0, 0.10, 0.9),
]


def frame(st):
    t = st.t
    bl = []
    for (bx, ax, sp, ph, r, bp) in BLOBS:
        x = (bx + ax * math.sin(t * 0.7 + ph * 1.3)) * GW / GH  # en unités de hauteur
        y = 0.5 - 0.46 * math.sin(t * sp * 6.2832 * 0.6 + ph)
        rr = r * 0.62 * (1 + band(st, bp) * 0.35 + st.pulse * 0.08)
        bl.append((x, y, rr * rr))
    out = bytearray(GW * GH * 3); o = 0
    for py in range(GH):
        y = py / GH
        # Fond : verre violet, plus chaud en bas (la lampe chauffe par le bas).
        bgt = y ** 1.6
        bg = (40 + 120 * bgt, 12 + 20 * bgt, 70 - 10 * bgt)
        pool = (0.045 / max(0.012, 1.02 - y)) ** 2
        for px in range(GW):
            x = px / GH
            f = pool
            for (bx, by, r2) in bl:
                dx = x - bx; dy = y - by
                f += r2 / (dx * dx + dy * dy + 1e-4)
            # Halo chaud autour des bulles (aussi sous le bord, pour un passage sans liseré).
            g = max(0.0, min(1.0, (f - 0.55) / 0.45)) ** 2 * 0.35
            base = (bg[0] + 120 * g, bg[1] + 30 * g, bg[2] + 10 * g)
            # Bord doux (anticrénelage) autour du seuil 1.
            a = min(1.0, max(0.0, (f - 0.93) / 0.14))
            if a > 0:
                # Cire : plus claire vers l'intérieur (doucement, sans taches) et vers le bas (la lampe éclaire par-dessous).
                k = max(0.0, 1 - 1 / max(f, 1.0)) ** 0.8 * 0.75 + y * 0.25
                wax = (228 + 27 * k, 62 + 118 * k, 48 + 22 * k)
                c = (base[0] * (1 - a) + wax[0] * a, base[1] * (1 - a) + wax[1] * a, base[2] * (1 - a) + wax[2] * a)
            else:
                c = base
            # Vignette (bords du verre plus sombres).
            vx = abs(px / GW - 0.5) * 2
            v = 1 - 0.45 * vx ** 3
            out[o] = int(min(255, c[0] * v)); out[o + 1] = int(min(255, c[1] * v)); out[o + 2] = int(min(255, c[2] * v)); o += 3
    return bytes(out)


if __name__ == '__main__':
    sts = states()
    with Pool() as pool:
        R = pool.map(frame, sts, chunksize=4)
    encode('styles/out/lava.mp4', (Image.frombytes('RGB', (GW, GH), b).resize((W, H), Image.BICUBIC) for b in R), 'Lampe à lave')
