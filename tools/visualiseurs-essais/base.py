# Base commune des essais de styles : analyse du son (comme l'appli), états image par image, encodage vidéo.
import math, colorsys, subprocess, sys, os
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
os.chdir(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from render import W, H, FPS, SEG0, SEGLEN, RATE, specs, Viz, FONT, lerp_band, n  # noqa
from PIL import Image, ImageDraw, ImageFilter, ImageFont  # noqa

NF = int(SEGLEN * FPS)
SMALL = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', 26)


class State:
    """Ce que le dessin d'une image connaît du son : temps, basses, battement, spectre adouci, teinte vivante."""
    __slots__ = ('t', 'bass', 'pulse', 'kick', 'level', 'hue', 'soft', 'smooth', 'fi')


def states():
    out = []
    v = Viz()
    lev = 0.0
    for fi in range(NF):
        v.step(specs[fi], fi / FPS)
        s = State()
        s.t = v.t; s.bass = v.bass; s.pulse = v.pulse; s.kick = v.kick
        lev += (sum(specs[fi]) / n - lev) * 0.2
        s.level = lev; s.hue = v.hueNow; s.soft = list(v.soft); s.smooth = list(v.smooth); s.fi = fi
        out.append(s)
    return out


def band(st, pos):
    """Spectre adouci à la position 0..1 (grave → aigu)."""
    return lerp_band(st.soft, max(0.0, min(1.0, pos)) * 0.85 * (n - 1))


def hsv(h, s, v, a=255):
    r, g, b = colorsys.hsv_to_rgb((h % 360) / 360, max(0, min(1, s)), max(0, min(1, v)))
    return (int(r * 255), int(g * 255), int(b * 255), int(max(0, min(255, a))))


def mix(a, b, t):
    return tuple(int(a[i] * (1 - t) + b[i] * t) for i in range(3))


def encode(path, frames_iter, label):
    """Écrit une vidéo de NF images (1280×720) avec l'extrait de musique, et l'étiquette du style en haut à gauche."""
    ff = subprocess.Popen(['ffmpeg', '-nostdin', '-v', 'error', '-y', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-s', f'{W}x{H}', '-r', str(FPS), '-i', '-',
                           '-ss', str(SEG0), '-t', str(SEGLEN), '-i', 'music.wav', '-map', '0:v', '-map', '1:a',
                           '-c:v', 'libx264', '-pix_fmt', 'yuv420p', '-crf', '24', '-preset', 'medium', '-c:a', 'aac', '-b:a', '128k', '-shortest', path],
                          stdin=subprocess.PIPE)
    for im in frames_iter:
        im = im.convert('RGB')
        if label:
            ImageDraw.Draw(im).text((26, 20), label, font=SMALL, fill=(255, 255, 255), stroke_width=3, stroke_fill=(0, 0, 0))
        ff.stdin.write(im.tobytes())
    ff.stdin.close(); ff.wait()
