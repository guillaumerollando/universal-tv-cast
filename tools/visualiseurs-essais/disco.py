# Boule disco : la boule tourne, ses reflets balaient la pièce et flashent sur les battements ; deux projecteurs
# se balancent ; la piste de danse s'allume case par case avec la musique.
from base import *
import random

S = 2
WW, HH = W * S, H * S
random.seed(11)
SPOTS = [(random.uniform(-1.2, 0.75), random.uniform(0, 2 * math.pi), random.choice([(255, 255, 255), (255, 200, 240), (180, 230, 255), (255, 230, 160)]), random.uniform(0.6, 1.4)) for _ in range(260)]
FLOOR_COLS = [(255, 70, 170), (60, 200, 255), (255, 210, 60), (150, 90, 255), (60, 230, 150)]
BALL_Y = HH * 0.20
BALL_R = HH * 0.115


class Disco:
    def __init__(self):
        self.rot = 0.0

    def frame(self, st):
        t = st.t
        self.rot += (0.35 + st.bass * 0.4) / FPS
        im = Image.new('RGB', (WW, HH), (14, 10, 28))
        d = ImageDraw.Draw(im, 'RGBA')
        # Lueur du fond de la salle.
        for k in range(10, 0, -1):
            rr = HH * 0.9 * k / 10
            d.ellipse([WW / 2 - rr * 1.6, HH * 0.45 - rr, WW / 2 + rr * 1.6, HH * 0.45 + rr], fill=(60, 20, 90, 8))
        floor_y = HH * 0.70
        # Projecteurs qui se balancent depuis les coins du bas, vers la boule.
        for side, col in ((-1, (255, 60, 180)), (1, (60, 180, 255))):
            sx = WW / 2 + side * WW * 0.52
            sw = math.sin(t * 0.9 + side) * WW * 0.18 + side * -WW * 0.05
            tx = WW / 2 + sw
            spread = WW * (0.07 + st.bass * 0.04)
            a = int(28 + st.kick * 40)
            d.polygon([(sx, HH), (tx - spread, -HH * 0.1), (tx + spread, -HH * 0.1)], fill=col + (a,))
            d.polygon([(sx, HH), (tx - spread * 0.4, -HH * 0.1), (tx + spread * 0.4, -HH * 0.1)], fill=col + (a,))
        # Reflets de la boule sur les murs : ils tournent avec elle et flashent sur les battements.
        flash = 0.55 + st.kick * 0.6 + st.bass * 0.2
        for (lat, lon, col, sz) in SPOTS:
            a = lon + self.rot
            c = math.cos(a)
            if c < 0.05: continue
            x = WW / 2 + math.sin(a) * WW * 0.62 / (0.35 + 0.65 * c)
            y = BALL_Y + (lat + 0.6) * HH * 0.55
            if y > floor_y or x < -50 or x > WW + 50: continue
            r = (8 + 14 * (1 - c)) * sz * S
            al = min(1.0, flash) * (0.35 + 0.65 * c)
            d.ellipse([x - r * 2.4, y - r * 2.4, x + r * 2.4, y + r * 2.4], fill=col + (int(40 * al),))
            d.ellipse([x - r, y - r, x + r, y + r], fill=col + (int(235 * al),))
        # Piste de danse en perspective : les cases s'allument selon le spectre.
        d.rectangle([0, floor_y, WW, HH], fill=(10, 8, 20))
        rows, cols = 6, 10
        for i in range(rows):
            z0 = i / rows; z1 = (i + 1) / rows
            y0 = floor_y + (HH - floor_y) * z0 ** 1.5; y1 = floor_y + (HH - floor_y) * z1 ** 1.5
            w0 = WW * (0.55 + 0.9 * z0 ** 1.5); w1 = WW * (0.55 + 0.9 * z1 ** 1.5)
            for j in range(cols):
                u0 = j / cols - 0.5; u1 = (j + 1) / cols - 0.5
                b = band(st, min(1.0, abs(u0 + 0.05) * 1.6 + (rows - 1 - i) / rows * 0.35))
                on = b > 0.28 + 0.3 * ((i * 7 + j * 3 + int(t * 2)) % 5) / 5
                col = FLOOR_COLS[(i + j + int(t * 1.5)) % len(FLOOR_COLS)]
                k = (0.25 + 0.75 * b) if on else 0.12
                quad = [(WW / 2 + u0 * w0, y0), (WW / 2 + u1 * w0, y0), (WW / 2 + u1 * w1, y1), (WW / 2 + u0 * w1, y1)]
                d.polygon(quad, fill=tuple(int(cc * k) for cc in col), outline=(30, 20, 50), width=4)
        # Fil et boule : facettes qui tournent, éclairées par le haut à gauche, avec des éclats.
        d.line([(WW / 2, 0), (WW / 2, BALL_Y - BALL_R)], fill=(120, 120, 140), width=4)
        for k in range(8, 0, -1):
            rr = BALL_R * (1 + k * 0.1)
            d.ellipse([WW / 2 - rr, BALL_Y - rr, WW / 2 + rr, BALL_Y + rr], fill=(200, 200, 255, int(6 + st.kick * 10)))
        d.ellipse([WW / 2 - BALL_R, BALL_Y - BALL_R, WW / 2 + BALL_R, BALL_Y + BALL_R], fill=(40, 40, 60))
        NL, NO = 12, 24
        for i in range(NL):
            th0 = -math.pi / 2 + i * math.pi / NL; th1 = th0 + math.pi / NL
            for j in range(NO):
                ph0 = j * 2 * math.pi / NO + self.rot; ph1 = ph0 + 2 * math.pi / NO
                if math.cos((ph0 + ph1) / 2) <= 0: continue
                pts = []
                for (th, ph) in ((th0, ph0), (th0, ph1), (th1, ph1), (th1, ph0)):
                    pts.append((WW / 2 + BALL_R * math.cos(th) * math.sin(ph), BALL_Y + BALL_R * math.sin(th)))
                thm = (th0 + th1) / 2; phm = (ph0 + ph1) / 2
                nx, ny, nz = math.cos(thm) * math.sin(phm), math.sin(thm), math.cos(thm) * math.cos(phm)
                lit = max(0.0, -0.5 * nx - 0.6 * ny + 0.62 * nz)
                sparkle = 1.0 if ((i * 31 + j * 17 + int(t * 8)) % 23 == 0 and st.level > 0.2) else 0.0
                v = int(min(255, 70 + 160 * lit + 120 * sparkle))
                d.polygon(pts, fill=(v, v, min(255, v + 15)), outline=(30, 30, 45))
        return im.resize((W, H), Image.LANCZOS)


if __name__ == '__main__':
    sts = states(); s = Disco()
    encode('styles/out/disco.mp4', (s.frame(x) for x in sts), 'Boule disco')
