# Peintures qui se mélangent : trois essais.
#   coulee    : coulée de peinture acrylique (pour) — bandes de couleurs épaisses, brillantes, cellules, qui s'étirent
#   marbrure  : papier marbré (ebru) — rayures peignées en vagues et en tourbillons
#   aquarelle : pigments qui diffusent sur du papier humide, bords plus foncés, mélange soustractif
# Le courant avance plus vite sur les basses ; chaque battement donne une petite onde dans la peinture.
from base import *
from multiprocessing import Pool
from fluide import fbm, vnoise, prep, GW, GH
import sys

PALS = {
    'coulee': [(18, 52, 86), (244, 236, 220), (226, 165, 46), (19, 128, 128), (214, 90, 72), (18, 52, 86)],
    'marbrure': [(30, 50, 110), (240, 232, 214), (200, 60, 70), (240, 190, 60), (40, 130, 120)],
}


def lerp(a, b, k):
    return (a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k)


def coulee(st, ft, beat, x, y):
    pal = PALS['coulee']
    r = math.hypot(x, y)
    ripple = 0.06 * math.exp(-beat * 3) * math.sin(r * 30 - beat * 14)
    qx = fbm(x * 1.6 + ft * 0.08, y * 1.6 - ft * 0.05)
    qy = fbm(x * 1.6 + 5.2 - ft * 0.06, y * 1.6 + 1.3 + ft * 0.04)
    rx = fbm(x * 1.6 + 4.0 * qx + 1.7, y * 1.6 + 4.0 * qy + 9.2 - ft * 0.03)
    f = fbm(x * 1.3 + 4.5 * rx + ripple, y * 1.3 + 4.5 * qy + ripple)
    v = f * 12.0 + rx * 3.0 + ft * 0.03
    i = math.floor(v); k = v - i
    a = pal[int(i) % (len(pal) - 1)]; b = pal[(int(i) + 1) % (len(pal) - 1)]
    # Bord net mais doux entre deux couleurs (peinture épaisse), avec un liseré clair (le « lacing »).
    edge = min(1.0, max(0.0, (k - 0.88) / 0.12))
    col = lerp(a, b, edge * edge * (3 - 2 * edge))
    lace = max(0.0, 1 - abs(k - 0.9) / 0.03) * 0.5
    col = lerp(col, (250, 246, 236), lace)
    # Cellules : petits trous ronds dans la couleur sombre, qui laissent voir la couche claire.
    if int(i) % (len(pal) - 1) in (0, 3):
        cell = vnoise(x * 22 + rx * 6, y * 22 + qy * 6)
        if cell > 0.72:
            col = lerp(col, (236, 222, 196), min(1.0, (cell - 0.72) / 0.05))
    # Brillance : un reflet selon la pente de la peinture (vernis).
    e = 0.004
    fx = fbm(x * 1.3 + e * 1.3 + 4.5 * rx + ripple, y * 1.3 + 4.5 * qy + ripple) - f
    spec = max(0.0, fx / e * 0.35) ** 3 * (0.25 + st.bass * 0.25)
    return (col[0] + 255 * spec, col[1] + 255 * spec, col[2] + 255 * spec)


def marbrure(st, ft, beat, x, y):
    pal = PALS['marbrure']
    # Peigne : on part de rayures horizontales, déformées par des vagues (peignées), puis un tourbillon au centre.
    px, py = x, y
    # Tourbillons : trois centres qui se promènent, chacun enroule la peinture autour de lui.
    for n in range(3):
        cx = 0.45 * math.sin(ft * 0.11 + n * 2.1); cy = 0.3 * math.cos(ft * 0.09 + n * 1.7)
        dx, dy = px - cx, py - cy
        rr = math.hypot(dx, dy)
        ang = (2.2 + st.bass * 1.2) * math.exp(-rr * 5.0) * (1 if n % 2 == 0 else -1) * (0.6 + 0.4 * math.sin(ft * 0.2 + n))
        ca, sa = math.cos(ang), math.sin(ang)
        px, py = cx + dx * ca - dy * sa, cy + dx * sa + dy * ca
    amp = 0.07 + st.bass * 0.04 + 0.04 * math.exp(-beat * 3)
    py += amp * math.sin(px * 8 + ft * 0.4)
    px += 0.05 * math.sin(py * 14 - ft * 0.3)
    py += 0.03 * math.sin(px * 23 + ft * 0.7) + 0.04 * (fbm(px * 3, py * 3 + ft * 0.05) - 0.5)
    v = py * 16 + ft * 0.05
    i = math.floor(v); k = v - i
    c0 = pal[int(i) % len(pal)]; c1 = pal[(int(i) + 1) % len(pal)]
    edge = min(1.0, max(0.0, (k - 0.85) / 0.15))
    col = lerp(c0, c1, edge * edge * (3 - 2 * edge))
    # Veines fines plus foncées (encre qui s'écarte au peigne).
    vein = max(0.0, 1 - abs(k - 0.5) / 0.02) * 0.25
    col = lerp(col, (20, 20, 30), vein)
    paper = 0.94 + 0.06 * vnoise(x * 120, y * 120)
    return (col[0] * paper, col[1] * paper, col[2] * paper)


PIG = [((0.05, 0.62, 0.25), 0.0), ((0.72, 0.32, 0.04), 2.1), ((0.03, 0.12, 0.72), 4.3)]  # absorption R,G,B ; phase


def aquarelle(st, ft, beat, x, y):
    # Papier : blanc cassé avec du grain.
    grain = 0.97 + 0.03 * vnoise(x * 60, y * 60)
    rgb = [0.97 * grain, 0.95 * grain, 0.90 * grain]
    for n, (ab, ph) in enumerate(PIG):
        b = band(st, 0.15 + n * 0.3)
        qx = fbm(x * 1.5 + ph + ft * 0.06, y * 1.5 - ft * 0.05)
        qy = fbm(x * 1.5 + ph * 2 - ft * 0.04, y * 1.5 + 3.1 + ft * 0.05)
        f = fbm(x * 1.3 + 2.4 * qx + ph, y * 1.3 + 2.4 * qy)
        th = 0.52 - b * 0.08 - 0.03 * math.exp(-beat * 3)
        if f > th - 0.012:
            soft = min(1.0, (f - th + 0.012) / 0.024)
            d = min(1.0, max(0.0, f - th) / 0.18)
            # Bord plus foncé : le pigment s'accumule au bord de la tache (effet aquarelle).
            rim = max(0.0, 1 - abs(f - th) / 0.035) * 0.45
            dens = (0.3 + 0.3 * d + rim) * soft
            for c in range(3):
                rgb[c] *= 1 - ab[c] * dens
    return (rgb[0] * 255, rgb[1] * 255, rgb[2] * 255)


FN = {'coulee': coulee, 'marbrure': marbrure, 'aquarelle': aquarelle}


def frame(args):
    kind, st, ft, beat = args
    fn = FN[kind]
    out = bytearray(GW * GH * 3); o = 0
    for py in range(GH):
        y = (py - GH / 2) / GH
        for px in range(GW):
            x = (px - GW / 2) / GH
            c = fn(st, ft, beat, x, y)
            out[o] = int(max(0, min(255, c[0]))); out[o + 1] = int(max(0, min(255, c[1]))); out[o + 2] = int(max(0, min(255, c[2]))); o += 3
    return bytes(out)


if __name__ == '__main__':
    kind = sys.argv[1]
    sts = states()
    fts = prep(sts, {'coulee': 0.8, 'marbrure': 1.0, 'aquarelle': 0.6}[kind])
    beats = []; age = 9.0; prev = 0.0
    for s in sts:
        age = 0.0 if (s.kick > 0.5 and prev <= 0.5) else age + 1 / FPS
        prev = s.kick; beats.append(age)
    with Pool() as pool:
        R = pool.map(frame, [(kind, s, f, b) for s, f, b in zip(sts, fts, beats)], chunksize=2)
    label = {'coulee': 'Peinture · essai 1 : coulée acrylique', 'marbrure': 'Peinture · essai 2 : papier marbré', 'aquarelle': 'Peinture · essai 3 : aquarelle'}[kind]
    encode(f'styles/out/peinture-{kind}.mp4', (Image.frombytes('RGB', (GW, GH), b).resize((W, H), Image.BICUBIC) for b in R), label)
