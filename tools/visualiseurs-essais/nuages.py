# Nuages barbe à papa : des nuages tout ronds et moelleux, roses et lilas, glissent sur un ciel pastel ;
# ils gonflent avec la musique et rebondissent sur les battements ; des paillettes scintillent.
from base import *
import random

random.seed(12)
SKYTOP, SKYMID, SKYBOT = (255, 196, 222), (214, 190, 255), (255, 222, 196)


def make_cloud(r):
    puffs = []
    n = r.randint(6, 9)
    for i in range(n):
        u = i / (n - 1) - 0.5
        puffs.append((u * 2.2 + r.uniform(-0.15, 0.15), -abs(math.cos(u * 2.6)) * 0.55 + r.uniform(-0.1, 0.1), r.uniform(0.45, 0.8)))
    return puffs


CLOUDS = []
for layer in range(3):
    for k in range(4):
        r = random.Random(layer * 10 + k)
        CLOUDS.append(dict(layer=layer, x=random.uniform(0, 1.3), y=0.22 + layer * 0.24 + random.uniform(-0.06, 0.06), size=(0.05 + layer * 0.03) * random.uniform(0.85, 1.2),
                           puffs=make_cloud(r), tint=random.choice([(255, 255, 255), (255, 236, 246), (246, 238, 255)]), bp=random.uniform(0, 0.8), ph=random.uniform(0, 6.28)))
SPARK = [(random.uniform(0, 1), random.uniform(0, 1), random.uniform(0, 6.28)) for _ in range(40)]


def vgrad():
    im = Image.new('RGB', (1, H))
    for y in range(H):
        f = y / (H - 1)
        im.putpixel((0, y), mix(SKYTOP, SKYMID, f / 0.55) if f < 0.55 else mix(SKYMID, SKYBOT, (f - 0.55) / 0.45))
    return im.resize((W, H))


SKY = vgrad()


class Clouds:
    def frame(self, st):
        t = st.t
        im = SKY.copy()
        # Arc-en-ciel pâle.
        d = ImageDraw.Draw(im, 'RGBA')
        for i, c in enumerate([(255, 150, 150), (255, 210, 140), (255, 250, 160), (170, 240, 170), (160, 200, 255), (200, 170, 255)]):
            rr = H * (0.95 - i * 0.035)
            d.arc([W * 0.7 - rr, H * 1.05 - rr, W * 0.7 + rr, H * 1.05 + rr], 200, 330, fill=c + (70,), width=int(H * 0.035))
        for layer in range(3):
            lay = Image.new('RGBA', (W, H), (236, 214, 246, 0))
            ld = ImageDraw.Draw(lay)
            hl = Image.new('RGBA', (W, H), (255, 255, 255, 0))
            hd = ImageDraw.Draw(hl)
            for c in CLOUDS:
                if c['layer'] != layer: continue
                b = band(st, c['bp'])
                x = ((c['x'] + t * (0.008 + layer * 0.01)) % 1.4 - 0.2) * W
                bounce = -st.kick * 14 * (layer + 1) * 0.5 - math.sin(t * 1.3 + c['ph']) * 6
                y = c['y'] * H + bounce
                s = c['size'] * H * (1 + b * 0.25 + st.pulse * 0.06) * 1.6
                # Ombre lilas sous les boules, puis les boules, puis un reflet clair en haut.
                for (px, py, pr) in c['puffs']:
                    r = pr * s
                    ld.ellipse([x + px * s - r, y + py * s - r + r * 0.18, x + px * s + r, y + py * s + r + r * 0.18], fill=(206, 170, 230, 255))
                for (px, py, pr) in c['puffs']:
                    r = pr * s
                    ld.ellipse([x + px * s - r, y + py * s - r, x + px * s + r, y + py * s + r * 0.92], fill=c['tint'] + (255,))
                for (px, py, pr) in c['puffs']:
                    r = pr * s * 0.55
                    hd.ellipse([x + px * s - r - pr * s * 0.2, y + py * s - r - pr * s * 0.25, x + px * s + r - pr * s * 0.2, y + py * s + r - pr * s * 0.25], fill=(255, 255, 255, 150))
            lay = Image.alpha_composite(lay, hl.filter(ImageFilter.GaussianBlur(6)))
            lay = lay.filter(ImageFilter.GaussianBlur(3 + (2 - layer) * 2))
            im.paste(lay, (0, 0), lay)
        d = ImageDraw.Draw(im, 'RGBA')
        for (x, y, ph) in SPARK:
            a = max(0.0, math.sin(t * 2.5 + ph * 4)) * (0.4 + st.level)
            if a < 0.1: continue
            cx, cy, r = x * W, y * H * 0.9, 4 + 6 * a
            d.line([(cx - r, cy), (cx + r, cy)], fill=(255, 255, 255, int(220 * min(1, a))), width=2)
            d.line([(cx, cy - r), (cx, cy + r)], fill=(255, 255, 255, int(220 * min(1, a))), width=2)
        return im


if __name__ == '__main__':
    sts = states(); s = Clouds()
    encode('styles/out/nuages.mp4', (s.frame(x) for x in sts), 'Nuages barbe à papa')
