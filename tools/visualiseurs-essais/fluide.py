# Nuages de lumière fluides : du bruit « déformé par lui-même » (domain warping) donne des volutes qui
# s'enroulent comme de la fumée ou de l'encre dans l'eau. Le son pousse le courant (basses), fait briller le
# nuage (battements) et change ses couleurs (grave → chaud, aigu → froid).
#   nebuleuse : nuage coloré qui tourbillonne sur fond d'étoiles
#   encre     : volutes d'encre lumineuse qui se déploient lentement
#   coeur     : un cœur de lumière au centre, que les basses font pulser, entouré de volutes
from base import *
from multiprocessing import Pool
import random, sys

GW, GH = 384, 216
random.seed(3)
PERM = list(range(256)); random.shuffle(PERM); PERM += PERM
VAL = [random.random() for _ in range(256)]


def vnoise(x, y):
    xi = math.floor(x); yi = math.floor(y); xf = x - xi; yf = y - yi
    xi &= 255; yi &= 255
    u = xf * xf * (3 - 2 * xf); v = yf * yf * (3 - 2 * yf)
    a = VAL[PERM[PERM[xi] + yi]]; b = VAL[PERM[PERM[xi + 1] + yi]]
    c = VAL[PERM[PERM[xi] + yi + 1]]; d = VAL[PERM[PERM[xi + 1] + yi + 1]]
    top = a + (b - a) * u
    return top + ((c + (d - c) * u) - top) * v


def fbm(x, y):
    s = 0.0; a = 0.5
    for _ in range(4):
        s += a * vnoise(x, y)
        # rotation entre octaves (évite les motifs alignés)
        x, y = x * 1.6 + y * 1.2 + 3.1, -x * 1.2 + y * 1.6 + 1.7
        a *= 0.5
    return s


# Le courant avance d'autant plus vite que les basses sont fortes : on intègre le « temps du fluide » à part.
FLOW = []


def prep(sts, speed):
    tt = 0.0; out = []
    for st in sts:
        tt += (0.25 + st.bass * 1.1 + st.pulse * 0.4) * speed / FPS
        out.append(tt)
    return out


def frame(args):
    kind, st, ft = args
    hue = st.hue
    warm = sum(st.soft[:12]) / 12; cool = sum(st.soft[24:]) / 24
    bright = 0.75 + st.pulse * 0.5 + st.kick * 0.25
    out = bytearray(GW * GH * 3); o = 0
    for py in range(GH):
        y = (py - GH / 2) / GH
        for px in range(GW):
            x = (px - GW / 2) / GH
            if kind == 'coeur':
                r = math.hypot(x, y)
                a = math.atan2(y, x)
                # Volutes qui tournent autour du centre.
                # (coordonnées sans couture : on tourne autour du centre avec cos/sin, pas avec l'angle)
                ca, sa = math.cos(a + ft * 0.25), math.sin(a + ft * 0.25)
                qx = fbm(ca * 1.4 + r * 2 + ft * 0.3, sa * 1.4 + r * 3 - ft * 0.6)
                qy = fbm(ca * 1.4 - r * 2 + 5.2, sa * 1.4 + r * 3 + 1.3 - ft * 0.5)
                f = fbm(ca * 1.2 + qx * 2.2 + r * 2 - ft * 0.7, sa * 1.2 + qy * 2.2)
                core = max(0.0, 1 - r / (0.12 + st.bass * 0.08 + st.pulse * 0.05)) ** 2
                dens = max(0.0, f * 1.8 - 0.45) * 1.3 * max(0.0, 1 - r * 1.25) + core * 1.4
                mixk = min(1.0, r * 2.2 + qx * 0.5)
            else:
                sc = 2.2 if kind == 'nebuleuse' else 1.6
                qx = fbm(x * sc + ft * 0.15, y * sc - ft * 0.1)
                qy = fbm(x * sc + 5.2 - ft * 0.12, y * sc + 1.3 + ft * 0.08)
                rx = fbm(x * sc + 4 * qx + 1.7 + ft * 0.2, y * sc + 4 * qy + 9.2)
                ry = fbm(x * sc + 4 * qx + 8.3, y * sc + 4 * qy + 2.8 - ft * 0.15)
                f = fbm(x * sc + 4 * rx, y * sc + 4 * ry)
                # Un nuage, pas un tapis : la lumière se concentre vers le centre et s'éteint vers les bords.
                fall = max(0.0, 1 - math.hypot(x * 0.75, y) / 0.62) ** 1.3
                if kind == 'nebuleuse':
                    dens = max(0.0, f * 2.0 - 0.75) * 2.2 * fall
                else:  # encre : filaments contrastés, plus étalés
                    fall = max(0.0, 1 - math.hypot(x * 0.6, y * 0.9) / 0.75)
                    dens = max(0.0, f * 2.4 - 1.05) ** 0.8 * 2.4 * fall
                mixk = min(1.0, max(0.0, rx * 1.4 - 0.2))
            # Couleurs : deux teintes de la palette vivante, qui penchent vers le chaud/froid selon le son.
            h1 = hue + (warm - cool) * 40
            h2 = hue + 75 + (cool - warm) * 40
            c1 = colorsys_rgb(h1, 0.85, 1.0); c2 = colorsys_rgb(h2, 0.8, 1.0)
            cc = (c1[0] * (1 - mixk) + c2[0] * mixk, c1[1] * (1 - mixk) + c2[1] * mixk, c1[2] * (1 - mixk) + c2[2] * mixk)
            k = dens * bright
            # Les zones denses deviennent blanches (lumière qui sature), les fines restent colorées.
            wht = max(0.0, k - 1.1) * 0.35
            bg = (4, 4, 12) if kind != 'encre' else (6, 8, 18)
            r_ = bg[0] + cc[0] * min(k, 1.2) + 255 * wht
            g_ = bg[1] + cc[1] * min(k, 1.2) + 255 * wht
            b_ = bg[2] + cc[2] * min(k, 1.2) + 255 * wht
            out[o] = int(min(255, r_)); out[o + 1] = int(min(255, g_)); out[o + 2] = int(min(255, b_)); o += 3
    return bytes(out)


def colorsys_rgb(h, s, v):
    import colorsys
    r, g, b = colorsys.hsv_to_rgb((h % 360) / 360, s, v)
    return (r * 200, g * 200, b * 200)


if __name__ == '__main__':
    kind = sys.argv[1]
    sts = states()
    fts = prep(sts, {'nebuleuse': 1.0, 'encre': 0.7, 'coeur': 1.2}[kind])
    with Pool() as pool:
        R = pool.map(frame, [(kind, s, f) for s, f in zip(sts, fts)], chunksize=2)
    random.seed(1)
    stars = [(random.uniform(0, W), random.uniform(0, H), random.uniform(0, 6.28)) for _ in range(120)] if kind == 'nebuleuse' else []
    from PIL import ImageChops
    def post(b, st):
        im = Image.frombytes('RGB', (GW, GH), b).resize((W, H), Image.BICUBIC)
        bl = im.filter(ImageFilter.GaussianBlur(14)).point(lambda v: int(max(0, v - 40) * 0.55))
        im = ImageChops.screen(im, bl)
        if stars:
            d = ImageDraw.Draw(im, 'RGBA')
            for (x, y, ph) in stars:
                a = 80 + 120 * max(0.0, math.sin(st.t * 2 + ph * 5))
                d.ellipse([x - 1.5, y - 1.5, x + 1.5, y + 1.5], fill=(255, 255, 255, int(a)))
        return im
    label = {'nebuleuse': 'Nébuleuse', 'encre': 'Encre de lumière', 'coeur': 'Cœur lumineux'}[kind]
    encode(f'styles/out/fluide-{kind}.mp4', (post(b, s) for b, s in zip(R, sts)), label)
