# Lucioles : une prairie la nuit ; les herbes ondulent avec les basses, les lucioles flottent et s'allument au
# rythme de la musique (chacune suit une partie du spectre). Le plus calme de la série.
from base import *
import random

S = 2
WW, HH = W * S, H * S
random.seed(17)
FLIES = [dict(x=random.uniform(0, 1), y=random.uniform(0.25, 0.9), ph=random.uniform(0, 6.28), sp=random.uniform(0.02, 0.06),
              bp=random.uniform(0, 1), sz=random.uniform(0.7, 1.4)) for _ in range(70)]
GRASS = [(random.uniform(-0.02, 1.02), random.uniform(0.10, 0.30), random.uniform(0, 6.28), random.choice([(18, 46, 40), (14, 36, 34), (24, 58, 46)])) for _ in range(260)]
TREES = [(random.uniform(0, 1), random.uniform(0.12, 0.22), random.uniform(0.05, 0.09)) for _ in range(9)]


def vgrad(w, h, c0, c1):
    im = Image.new('RGB', (1, h))
    for y in range(h):
        im.putpixel((0, y), mix(c0, c1, y / (h - 1)))
    return im.resize((w, h))


SKY = vgrad(WW, HH, (8, 12, 34), (26, 44, 60))


class Flies:
    def frame(self, st):
        t = st.t
        im = SKY.copy()
        d = ImageDraw.Draw(im, 'RGBA')
        # Lune et son halo.
        mx, my = WW * 0.18, HH * 0.18
        for k in range(10, 0, -1):
            rr = HH * 0.05 * (1 + k * 0.25)
            d.ellipse([mx - rr, my - rr, mx + rr, my + rr], fill=(220, 230, 255, 6))
        d.ellipse([mx - HH * 0.05, my - HH * 0.05, mx + HH * 0.05, my + HH * 0.05], fill=(240, 240, 225))
        # Lisière d'arbres au loin.
        hor = HH * 0.62
        for (x, h, w) in TREES:
            cx = x * WW
            d.ellipse([cx - w * WW, hor - h * HH, cx + w * WW, hor + h * HH * 0.3], fill=(12, 24, 30))
        d.rectangle([0, hor, WW, HH], fill=(12, 26, 28))
        # Lucioles (derrière les herbes de devant pour certaines).
        def flies(front):
            for f in FLIES:
                if (f['y'] > 0.7) != front: continue
                x = (f['x'] + math.sin(t * f['sp'] * 6 + f['ph']) * 0.04 + t * f['sp'] * 0.15) % 1.0 * WW
                y = (f['y'] + math.sin(t * f['sp'] * 9 + f['ph'] * 2) * 0.03) * HH
                b = band(st, f['bp'])
                glow = max(0.0, math.sin(t * 2.2 + f['ph'] * 5)) * 0.4 + b * 0.9 + st.kick * 0.3
                glow = min(1.0, glow)
                if glow < 0.05: continue
                r = 6 * f['sz'] * S
                for k in range(5, 0, -1):
                    rr = r * (1 + k * 1.1)
                    d.ellipse([x - rr, y - rr, x + rr, y + rr], fill=(200, 255, 120, int(10 * glow)))
                d.ellipse([x - r, y - r, x + r, y + r], fill=(240, 255, 170, int(240 * glow)))
        flies(False)
        # Herbes : de fines lames qui se courbent, plus fort sur les basses.
        for (x, h, ph, col) in GRASS:
            bx = x * WW; L = h * HH
            bend = (math.sin(t * 1.1 + ph + x * 3) * 0.5 + 0.5) * (0.15 + st.bass * 0.45) * L
            pts = []
            for k in range(7):
                s = k / 6
                pts.append((bx + bend * s * s, HH - s * L))
            d.line(pts, fill=col, width=int(6 * (1 - 0.0)), joint='curve')
        flies(True)
        return im.resize((W, H), Image.LANCZOS)


if __name__ == '__main__':
    sts = states(); s = Flies()
    encode('styles/out/lucioles.mp4', (s.frame(x) for x in sts), 'Lucioles')
