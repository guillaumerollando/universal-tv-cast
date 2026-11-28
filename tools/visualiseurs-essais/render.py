# Essais de visualiseurs : même analyse du son que Spectrum.kt / Visualizer.kt, dessin approché avec PIL.
import math, cmath, colorsys, struct, subprocess, sys, wave
from PIL import Image, ImageDraw, ImageFont
W, H, FPS, N, n = 1280, 720, 25, 2048, 48
SEG0, SEGLEN = 10.0, 12.0
w = wave.open('music.wav'); RATE = w.getframerate(); raw = w.readframes(w.getnframes())
pcm = [s / 32768 for s in struct.unpack('<%dh' % (len(raw) // 2), raw)]
hann = [0.5 - 0.5 * math.cos(2 * math.pi * i / (N - 1)) for i in range(N)]
def fft(a):
    m = len(a)
    if m == 1: return a
    e, o = fft(a[0::2]), fft(a[1::2])
    t = [cmath.exp(-2j * math.pi * k / m) * o[k] for k in range(m // 2)]
    return [e[k] + t[k] for k in range(m // 2)] + [e[k] - t[k] for k in range(m // 2)]
lo, hi = math.log(40), math.log(min(16000, RATE / 2))
edges = [(max(1, int(math.exp(lo + (hi - lo) * b / n) * N / RATE)), ) for b in range(n + 1)]
# Spectre de chaque image (gain automatique comme dans l'appli).
specs = []; peak = 1e-3
for fi in range(int(SEGLEN * FPS)):
    end = int((SEG0 + fi / FPS) * RATE)
    X = fft([pcm[end - N + i] * hann[i] for i in range(N)])
    bands = []
    for b in range(n):
        i0 = edges[b][0]; i1 = max(i0 + 1, edges[b + 1][0])
        m = max(abs(X[i]) for i in range(i0, min(i1, N // 2)))
        bands.append(math.sqrt(m * (1 + 1.5 * b / n)))
    peak = max(max(bands), peak * 0.995 ** (43 / 25), 0.05)
    specs.append([min(1, v / peak) for v in bands])

FONT = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', 30)

class Viz:
    def __init__(s):
        s.smooth = [0] * n; s.bass = 0; s.phase = 0; s.pulse = 0; s.kick = 0; s.bassAvg = 0
        s.hue = 188; s.hueNow = 188; s.t = 0; s.soft = [0] * n
    def step(s, f, t):
        s.t = t
        for i in range(n):
            v = f[i]; sm = s.smooth[i]
            s.smooth[i] = sm + (v - sm) * 0.6 if v > sm else sm - (sm - v) * 0.18
        b = sum(s.smooth[:5]) / 5
        s.bass += (b - s.bass) * (0.5 if b > s.bass else 0.12)
        s.phase += 0.04 * (0.4 + s.bass * 2.5)
        r = sum(f[:5]) / 5; s.bassAvg += (r - s.bassAvg) * 0.04
        s.kick = max(s.kick * 0.86, min(1, max(0, (r - s.bassAvg * 1.18) * 4)))
        s.pulse += (s.kick - s.pulse) * (0.3 if s.kick > s.pulse else 0.08)
        num = sum(s.smooth[i] * i for i in range(n)); den = sum(s.smooth)
        cen = num / den / n if den > 0.01 else 0.5
        s.hue = (s.hue + 0.04 * 4 + s.kick * 1.2) % 360; s.hueNow = s.hue + (cen - 0.4) * 120
        for i in range(n):
            sm = wt = 0
            for j in range(-3, 4):
                k = i + j
                if 0 <= k < n: q = 4 - abs(j); sm += s.smooth[k] * q; wt += q
            s.soft[i] = sm / wt
    def pal(s, t, a=255, sat=0.72):
        r, g, b = colorsys.hsv_to_rgb(((s.hueNow + t * 140) % 360) / 360, sat, 1)
        return (int(r * 255), int(g * 255), int(b * 255), max(0, min(255, int(a))))
    def bg(s, d):
        d.rectangle([0, 0, W, H], fill=(7, 9, 16))
        c = s.pal(0)
        for k in range(10, 0, -1):
            rr = 520 * k / 10
            d.ellipse([W / 2 - rr, H * 0.46 - rr, W / 2 + rr, H * 0.46 + rr], fill=c[:3] + (int((4 + s.bass * 6)),))
    def glow(s, d, x, y, r, col):
        for k in range(8, 0, -1):
            rr = r * 1.6 * k / 8
            d.ellipse([x - rr, y - rr, x + rr, y + rr], fill=col[:3] + (int(col[3] * 0.18),))

def lerp_band(arr, pos):
    pos = min(n - 1, max(0, pos)); i0 = min(int(pos), n - 2); fr = pos - i0
    return arr[i0] * (1 - fr) + arr[i0 + 1] * fr

# ---------- Tunnels ----------
def tunnel_factory(kind):
    st = {'z': [i / 18 for i in range(18)], 'speed': 0.004}
    def draw(v, d):
        cx = W / 2 + math.sin(v.phase * 0.3) * 50; cy = H * 0.46 + math.cos(v.phase * 0.23) * 32
        target = (0.0035 + v.bass * 0.012 + v.pulse * 0.005) * (0.75 if kind == 2 else 1)
        st['speed'] += (target - st['speed']) * 0.08
        ff, ft = H * 0.42, W * 0.55
        zs = st['z']
        for k in sorted(range(len(zs)), key=lambda k: -zs[k]):
            zs[k] -= st['speed']
            if zs[k] <= 0.05: zs[k] += 1
            z = zs[k]; band = v.smooth[(k * 5) % n]
            r = (60 / z) * (1 + band * 0.18 * z)
            if r > ft: continue
            fade = min(1, (1 - z) / 0.25) * (1 - min(1, max(0, (r - ff) / (ft - ff)))) ** 2
            if fade <= 0.01: continue
            near = max(0, 1 - z)
            col = v.pal(z)
            if kind == 1:   # hexagones doux (la version actuelle)
                pts = [(cx + math.cos(i * math.pi / 3 + v.phase * 0.1 + k * 0.08) * r, cy + math.sin(i * math.pi / 3 + v.phase * 0.1 + k * 0.08) * r) for i in range(7)]
                d.line(pts, fill=col[:3] + (int((50 + near * 170) * fade),), width=int(2 + near * 6 + band * 3), joint='curve')
            elif kind == 2: # anneaux de lumière ronds, halo autour
                a = (50 + near * 170) * fade
                for wdt, al in ((int(10 + near * 18), a * 0.18), (int(2 + near * 4 + band * 2), a)):
                    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=col[:3] + (int(al),), width=wdt)
            else:           # vortex : carrés qui se tordent en spirale, traits fins
                rot = v.t * 0.35 + z * 2.6
                pts = [(cx + math.cos(i * math.pi / 2 + rot) * r, cy + math.sin(i * math.pi / 2 + rot) * r) for i in range(5)]
                d.line(pts, fill=col[:3] + (int((60 + near * 180) * fade),), width=int(2 + near * 4 + band * 2), joint='curve')
        v.glow(d, cx, cy, 30 + v.bass * 24 + v.pulse * 10, v.pal(0, 110))
    return draw

# ---------- Mandalas ----------
def mandala_factory(kind):
    st = {'turn': 0}
    sym, layers, steps = {1: (8, 5, 240), 2: (5, 6, 240), 3: (12, 9, 360)}[kind]
    def draw(v, d):
        t = v.t
        cx = W / 2 + math.sin(t * 0.21) * 18; cy = H * 0.46 + math.cos(t * 0.17) * 12
        st['turn'] += 0.04 * ((0.05 + v.bass * 0.12) if kind != 2 else (0.03 + v.bass * 0.07))
        breath = 1 + math.sin(t * 0.6) * 0.04 + v.pulse * 0.06
        for l in range(layers - 1, -1, -1):
            if kind == 1:
                base = (70 + l * 62) * breath; twist_amp = 0.22; sw = 8; swell_amp = 6 + l * 3
            elif kind == 2:
                base = (60 + l * 50) * breath; twist_amp = 0.6; sw = 22; swell_amp = 14 + l * 4
            else:
                base = (50 + l * 34) * breath; twist_amp = 0.35; sw = 5; swell_amp = 3 + l
            spin = st['turn'] * (1 if l % 2 == 0 else -0.8) * (1 + l * 0.15) + math.sin(t * 0.25 + l) * 0.12
            tw = math.sin(t * 0.33 + l * 0.9) * twist_amp
            pts = []
            for i in range(steps + 1):
                th = i * 2 * math.pi / steps
                u = (th * sym / (2 * math.pi)) % 1; u = (1 - u if u > 0.5 else u) * 2
                band = lerp_band(v.soft, (u * 0.8 + l * 0.05) * (n - 1))
                sway = math.sin(th * sym + t * (0.7 + l * 0.15) + l) * (sw + band * 14)
                ripple = math.sin(th * sym * 2 - t * 1.1 + l * 1.7) * (3 + band * 6)
                swell = math.sin(th * 3 + t * 0.4 + l * 2.1) * swell_amp
                rr = base * (1 + band * (0.5 + l * 0.05)) + sway + ripple + swell
                a = th + spin + tw * (rr / 300)
                pts.append((cx + math.cos(a) * rr, cy + math.sin(a) * rr))
            col = v.pal(l / (layers - 1) + math.sin(t * 0.2 + l) * 0.1)
            lite = tuple(int(c * 0.75 + 255 * 0.25) for c in col[:3])
            if kind == 1:
                d.polygon(pts, fill=col[:3] + (30 + int(v.bass * 30),))
                d.line(pts, fill=lite + (200,), width=int(3 + v.bass * 3), joint='curve')
            elif kind == 2:  # méduse : voiles très transparents, contour doux
                d.polygon(pts, fill=col[:3] + (22 + int(v.bass * 26),))
                d.line(pts, fill=col[:3] + (60,), width=10, joint='curve')
                d.line(pts, fill=lite + (170,), width=2, joint='curve')
            else:            # dentelle : traits fins seulement
                d.line(pts, fill=col[:3] + (60,), width=7, joint='curve')
                d.line(pts, fill=lite + (230,), width=2, joint='curve')
        v.glow(d, cx, cy, 36 + v.pulse * 26 + math.sin(t * 0.8) * 6, (255, 255, 255, 80 + v.bass * 110))
    return draw

def render(out, items):
    ff = subprocess.Popen(['ffmpeg', '-nostdin', '-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-s', f'{W}x{H}', '-r', str(FPS), '-i', '-',
                           '-ss', str(SEG0), '-i', 'music.wav', '-filter_complex', f'[1:a]atrim=0:{SEGLEN},asetpts=N/SR/TB,aloop=loop={len(items)-1}:size={int(SEGLEN*RATE)}[a]',
                           '-map', '0:v', '-map', '[a]', '-c:v', 'libx264', '-pix_fmt', 'yuv420p', '-crf', '23', '-preset', 'veryfast', '-c:a', 'aac', '-b:a', '128k', '-shortest', out], stdin=subprocess.PIPE)
    for label, fn in items:
        v = Viz()
        for fi in range(int(SEGLEN * FPS)):
            v.step(specs[fi], fi / FPS)
            im = Image.new('RGB', (W, H)); d = ImageDraw.Draw(im, 'RGBA')
            v.bg(d); fn(v, d)
            d.text((28, 22), label, font=FONT, fill=(255, 255, 255, 200))
            ff.stdin.write(im.tobytes())
    ff.stdin.close(); ff.wait()

if __name__ == '__main__':
  which = sys.argv[1]
  if which == 'tunnel':
    render('tunnel-essais.mp4', [('Tunnel · essai 1 : hexagones doux', tunnel_factory(1)), ('Tunnel · essai 2 : anneaux de lumière', tunnel_factory(2)), ('Tunnel · essai 3 : vortex', tunnel_factory(3))])
  else:
    render('mandala-essais.mp4', [('Mandala · essai 1 : fleur dans l’eau', mandala_factory(1)), ('Mandala · essai 2 : méduse', mandala_factory(2)), ('Mandala · essai 3 : dentelle', mandala_factory(3))])
