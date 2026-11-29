# Vitrail 2 : la rosace éclairée par derrière projette des faisceaux de lumière colorée dans une pièce brumeuse.
# Les faisceaux (flou radial de la rosace) bougent lentement, s'intensifient avec les basses et éclatent au battement ;
# poussières qui scintillent dans la lumière ; halo autour du verre.
from base import *
from multiprocessing import Pool
from PIL import ImageChops
import vitrail as V

GW, GH = V.GW, V.GH
# Angle et rayon de chaque point, une fois pour toutes (pour moduler les faisceaux).
ANG = Image.new('L', (GW, GH)); RAD = Image.new('L', (GW, GH))
pa = ANG.load(); pr = RAD.load()
for y in range(GH):
    for x in range(GW):
        dx = (x - GW / 2) / (GH / 2); dy = (y - GH / 2) / (GH / 2)
        pa[x, y] = int(((math.atan2(dy, dx) + math.pi) / (2 * math.pi)) * 255) % 256
        pr[x, y] = min(255, int(math.hypot(dx, dy) / 2.2 * 255))
WIN = RAD.point(lambda v: 255 if v / 255 * 2.2 < V.R_WIN * 0.62 else 0)


def frame(args):
    st, beat = args
    full = Image.frombytes('RGB', (GW, GH), V.frame(st))
    # Rosace plus petite (62 %) : la lumière a de la place pour remplir la pièce.
    sw, sh = int(GW * 0.62), int(GH * 0.62)
    glass = Image.new('RGB', (GW, GH)); glass.paste(full.resize((sw, sh), Image.LANCZOS), ((GW - sw) // 2, (GH - sh) // 2))
    # Lumière qui traverse : la rosace seule, plus vive.
    light = Image.composite(glass, Image.new('RGB', (GW, GH)), WIN).point(lambda v: min(255, int(v * 1.35)))
    # Faisceaux : copies agrandies depuis le centre (la lumière part vers l'extérieur), de plus en plus faibles.
    gain = 0.55 + st.bass * 0.7 + 0.9 * math.exp(-beat * 4.0)
    rays = Image.new('RGB', (GW, GH))
    for k in range(1, 30):
        s = 1 + 0.085 * k
        big = light.resize((int(GW * s), int(GH * s)), Image.BILINEAR)
        ox = (big.width - GW) // 2; oy = (big.height - GH) // 2
        big = big.crop((ox, oy, ox + GW, oy + GH))
        w = gain * 0.15 * (1 - k / 31) ** 1.2
        rays = ImageChops.add(rays, big.point(lambda v, w=w: int(v * w)))
    # Modulation : quelques grands faisceaux plus nets qui tournent lentement (la lumière passe par certaines vitres).
    t = st.t
    lut = []
    for a in range(256):
        ang = a / 255 * 2 * math.pi
        m = 0.3 + 0.7 * (0.5 + 0.5 * math.sin(ang * 5 + t * 0.25)) ** 2 + 0.3 * max(0.0, math.sin(ang * 9 - t * 0.4)) ** 4
        lut.append(int(min(255, m * 255)))
    mod = ANG.point(lut)
    rays = ImageChops.multiply(rays, Image.merge('RGB', (mod, mod, mod))).filter(ImageFilter.GaussianBlur(2.5))
    # Pièce brumeuse et sombre, un peu éclairée par la lumière colorée.
    room = Image.new('RGB', (GW, GH), (10, 8, 16))
    out = ImageChops.add(room, rays)
    # Poussières dans la lumière.
    d = ImageDraw.Draw(out)
    rnd = math.sin
    for i in range(90):
        x = (math.sin(i * 12.9898) * 43758.5453) % 1; y = (math.sin(i * 78.233) * 12345.678) % 1
        x = (x + 0.01 * rnd(t * 0.3 + i)) * GW; y = ((y - t * 0.006 * (1 + i % 3)) % 1) * GH
        px = out.getpixel((int(x) % GW, int(y) % GH))
        lum = sum(px) / 765
        if lum > 0.12:
            a = int(min(255, 255 * lum * 1.6))
            d.ellipse([x - 1, y - 1, x + 1, y + 1], fill=(min(255, px[0] + a // 2), min(255, px[1] + a // 2), min(255, px[2] + a // 2)))
    # La rosace par-dessus, avec son plomb.
    out.paste(glass.point(lambda v: min(255, int(v * 1.15))), (0, 0), WIN)
    return out.tobytes()


if __name__ == '__main__':
    sts = states()
    beats = []; age = 9.0; prev = 0.0
    for s in sts:
        age = 0.0 if (s.kick > 0.5 and prev <= 0.5) else age + 1 / FPS
        prev = s.kick; beats.append(age)
    with Pool() as pool:
        R = pool.map(frame, list(zip(sts, beats)), chunksize=2)
    def post(b):
        im = Image.frombytes('RGB', (GW, GH), b).resize((W, H), Image.BICUBIC)
        bl = im.filter(ImageFilter.GaussianBlur(10)).point(lambda v: int(max(0, v - 60) * 0.7))
        return ImageChops.screen(im, bl)
    encode('styles/out/vitrail2.mp4', (post(b) for b in R), 'Vitrail : faisceaux de lumière')
