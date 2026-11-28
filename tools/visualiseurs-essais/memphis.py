# Memphis (design des années 80) : zigzags, triangles, ronds, demi-lunes et confettis cernés de noir sur des
# pastels ; tout saute sur les battements, les zigzags ondulent avec le spectre.
from base import *
import random

S = 2
WW, HH = W * S, H * S
random.seed(33)
MINT = (172, 228, 212); PINK = (247, 150, 186); YELLOW = (255, 214, 74); BLUE = (92, 140, 245)
LILAC = (190, 160, 245); CORAL = (255, 128, 96); INK = (22, 20, 28)
FILLS = [PINK, YELLOW, BLUE, LILAC, CORAL, MINT]
KINDS = ['zigzag', 'triangle', 'rond', 'demi', 'plus', 'vague', 'confetti', 'rond']
SHAPES = []
for i in range(20):
    SHAPES.append(dict(kind=KINDS[i % len(KINDS)], x=0.08 + (i % 5) * 0.21 + random.uniform(-0.05, 0.05), y=0.14 + (i // 5) * 0.24 + random.uniform(-0.05, 0.05),
                       size=random.uniform(0.06, 0.1), rot=random.uniform(0, 6.28), spin=random.uniform(-0.25, 0.25), col=[PINK, YELLOW, BLUE, CORAL, LILAC][(i * 2 + i // 5) % 5],
                       bp=random.uniform(0, 1), ph=random.uniform(0, 6.28)))


def rotp(pts, cx, cy, a):
    c, s = math.cos(a), math.sin(a)
    return [(cx + x * c - y * s, cy + x * s + y * c) for x, y in pts]


class Memphis:
    def frame(self, st):
        t = st.t
        im = Image.new('RGB', (WW, HH), MINT)
        d = ImageDraw.Draw(im)
        # Fond : grand disque rose, bande jaune, trame de points noirs.
        d.ellipse([WW * 0.58, -HH * 0.25, WW * 1.08, HH * 0.6], fill=PINK)
        d.polygon([(0, HH * 0.78), (WW * 0.45, HH * 0.62), (WW * 0.45, HH * 0.72), (0, HH * 0.9)], fill=YELLOW)
        for gy in range(0, int(HH * 0.45), 34):
            for gx in range(0, int(WW * 0.32), 34):
                d.ellipse([gx + 20 - 4, gy + 20 - 4, gx + 20 + 4, gy + 20 + 4], fill=INK)
        lw = 9
        for sh in SHAPES:
            b = band(st, sh['bp'])
            pop = 1 + st.kick * 0.22 + b * 0.12
            sz = sh['size'] * HH * pop
            cx = sh['x'] * WW + math.sin(t * 0.5 + sh['ph']) * 18
            cy = sh['y'] * HH + math.cos(t * 0.6 + sh['ph']) * 14 - st.kick * 18
            a = sh['rot'] + sh['spin'] * t
            k = sh['kind']
            if k == 'zigzag':
                n_ = 7; amp = sz * (0.35 + b * 0.5)
                pts = [((i / (n_ - 1) - 0.5) * sz * 3, (amp if i % 2 else -amp)) for i in range(n_)]
                d.line(rotp(pts, cx, cy, a), fill=INK, width=lw + 4, joint='curve')
            elif k == 'vague':
                amp = sz * (0.2 + b * 0.45)
                pts = [((i / 40 - 0.5) * sz * 3.2, math.sin(i / 40 * 4 * math.pi + t * 3) * amp) for i in range(41)]
                d.line(rotp(pts, cx, cy, a), fill=sh['col'], width=lw * 2, joint='curve')
            elif k == 'triangle':
                pts = rotp([(0, -sz), (sz * 0.9, sz * 0.6), (-sz * 0.9, sz * 0.6)], cx, cy, a)
                d.polygon(pts, fill=sh['col'], outline=INK, width=lw)
            elif k == 'rond':
                d.ellipse([cx - sz * 0.7, cy - sz * 0.7, cx + sz * 0.7, cy + sz * 0.7], fill=sh['col'], outline=INK, width=lw)
                d.ellipse([cx - sz * 0.18, cy - sz * 0.18, cx + sz * 0.18, cy + sz * 0.18], fill=INK)
            elif k == 'demi':
                deg = math.degrees(a)
                d.pieslice([cx - sz, cy - sz, cx + sz, cy + sz], deg, deg + 180, fill=sh['col'], outline=INK, width=lw)
            elif k == 'plus':
                for ang in (a, a + math.pi / 2):
                    pts = rotp([(-sz * 0.8, -sz * 0.18), (sz * 0.8, -sz * 0.18), (sz * 0.8, sz * 0.18), (-sz * 0.8, sz * 0.18)], cx, cy, ang)
                    d.polygon(pts, fill=sh['col'], outline=INK, width=lw)
            else:  # confettis : petits bâtonnets
                for j in range(5):
                    ang = a + j * 1.3
                    ox = math.cos(sh['ph'] + j * 2.1) * sz * 1.4; oy = math.sin(sh['ph'] * 1.3 + j * 1.7) * sz
                    pts = rotp([(-sz * 0.45, -sz * 0.12), (sz * 0.45, -sz * 0.12), (sz * 0.45, sz * 0.12), (-sz * 0.45, sz * 0.12)], cx + ox, cy + oy, ang)
                    d.polygon(pts, fill=FILLS[j % len(FILLS)], outline=INK, width=5)
        return im.resize((W, H), Image.LANCZOS)


if __name__ == '__main__':
    sts = states(); s = Memphis()
    encode('styles/out/memphis.mp4', (s.frame(x) for x in sts), 'Memphis')
