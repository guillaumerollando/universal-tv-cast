#!/usr/bin/env python3
"""Fabrique les sons de l'interface de l'appli télé (Python seul, sans bibliothèque).

Ambiances douces et « éthérées » comme les dégradés de l'appli. Guillaume a choisi le souffle (notes feutrées dans un
voile d'air) ; variantes autour : feutre (une octave plus bas), accord (pas de mélodie), brise (plus bref).
Écartées : verre (cloches claires) et goutte (gouttes d'eau).
Chaque ambiance : `move` (passer d'une vignette à l'autre, très court et discret), `select` (OK : deux notes qui
montent), `back` (retour : deux notes qui descendent).

    python3 tools/sons/sons.py <dossier>        → <dossier>/<ambiance>/{move,select,back}.wav et demo-<ambiance>.wav
"""
import math, os, random, struct, sys, wave

RATE = 44100


def silence(sec):
    return [0.0] * int(sec * RATE)


def mix(dst, src, at=0.0, gain=1.0):
    i0 = int(at * RATE)
    if len(dst) < i0 + len(src):
        dst.extend([0.0] * (i0 + len(src) - len(dst)))
    for i, v in enumerate(src):
        dst[i0 + i] += v * gain
    return dst


def env(n, attack, decay):
    """Attaque douce (montée en sinus) puis décroissance exponentielle (decay : secondes pour perdre ~63 %)."""
    a = max(1, int(attack * RATE))
    out = []
    for i in range(n):
        e = math.sin(0.5 * math.pi * i / a) if i < a else 1.0
        out.append(e * math.exp(-(i / RATE) / decay))
    return out


def tone(freq, sec, partials, attack, decay, detune=0.0):
    """Une note : quelques harmoniques (rapport, gain, amortissement relatif), légèrement désaccordées."""
    n = int(sec * RATE)
    e = env(n, attack, decay)
    out = [0.0] * n
    for ratio, g, damp in partials:
        f = freq * ratio * (1 + detune * random.uniform(-1, 1))
        if f > 15000:  # au-delà, l'harmonique se replierait en sifflement parasite
            continue
        ph = random.random() * 2 * math.pi
        w = 2 * math.pi * f / RATE
        k = 1.0 / (RATE * decay * damp)
        for i in range(n):
            out[i] += g * math.sin(w * i + ph) * math.exp(-i * k) * e[i]
    return out


def air(sec, attack, decay, cutoff):
    """Un souffle : bruit doux, filtré deux fois (passe-bas), avec la même enveloppe : de l'air, pas un chuintement."""
    n = int(sec * RATE)
    e = env(n, attack, decay)
    a = math.exp(-2 * math.pi * cutoff / RATE)
    y1 = y2 = 0.0
    out = []
    for i in range(n):
        y1 = (1 - a) * random.uniform(-1, 1) + a * y1
        y2 = (1 - a) * y1 + a * y2
        out.append(y2 * e[i] * 5)
    return out


def reverb(x, size, mixw, damp=0.3):
    """Réverbération de Schroeder : 4 filtres en peigne (amortis) en parallèle, puis 2 passe-tout."""
    tail = int(size * 1.6 * RATE)
    x = x + [0.0] * tail
    combs = [(int(RATE * t * size), 0.84) for t in (0.0297, 0.0371, 0.0411, 0.0437)]
    wet = [0.0] * len(x)
    for d, fb in combs:
        buf = [0.0] * d
        lp = 0.0
        j = 0
        for i, v in enumerate(x):
            out = buf[j]
            lp = out * (1 - damp) + lp * damp
            buf[j] = v + lp * fb
            j = (j + 1) % d
            wet[i] += out * 0.25
    for d, g in ((int(RATE * 0.005), 0.7), (int(RATE * 0.0017), 0.7)):
        buf = [0.0] * d
        j = 0
        for i, v in enumerate(wet):
            b = buf[j]
            y = -g * v + b
            buf[j] = v + g * y
            wet[i] = y
            j = (j + 1) % d
    return [a * (1 - mixw) + b * mixw for a, b in zip(x, wet)]


def stereo_widen(x, delay=0.011):
    """Deux canaux un peu décalés : le son s'ouvre dans l'espace (sans bouger de place)."""
    d = int(delay * RATE)
    right = [0.0] * d + x
    left = x + [0.0] * d
    return list(zip(left, right))


def finish(x, peak, fade=0.08):
    m = max(1e-9, max(abs(v) for v in x))
    x = [v / m * peak for v in x]
    f = int(fade * RATE)
    for i in range(f):
        x[-1 - i] *= i / f
    # coupe le silence de queue
    k = len(x)
    while k > RATE // 10 and abs(x[k - 1]) < 1e-4:
        k -= 1
    return x[:k]


def write(path, x):
    st = stereo_widen(x)
    with wave.open(path, "wb") as w:
        w.setnchannels(2)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<hh", int(max(-1, min(1, l)) * 32767), int(max(-1, min(1, r)) * 32767)) for l, r in st))


def hz(note):
    """« E6 » → fréquence."""
    names = {"C": -9, "D": -7, "E": -5, "F": -4, "G": -2, "A": 0, "B": 2}
    n = names[note[0]] + (1 if "#" in note else 0)
    octave = int(note[-1])
    return 440.0 * 2 ** ((n + 12 * (octave - 4)) / 12)


# ------------------------------------------------------------------ les trois ambiances

GLASS = [(1, 1.0, 1.0), (2.76, 0.35, 0.45), (5.4, 0.12, 0.25), (8.93, 0.05, 0.15)]   # cloche de verre (inharmonique)
SOFT = [(1, 1.0, 1.0), (2, 0.18, 0.6), (3, 0.05, 0.4)]                                  # note feutrée
DROP = [(1, 1.0, 1.0), (2.0, 0.22, 0.35), (4.1, 0.06, 0.2)]                              # goutte (rond, court)


def verre(kind):
    if kind == "move":
        x = tone(hz("E7"), 0.5, GLASS, 0.003, 0.09, 0.002)
        return finish(reverb(x, 1.2, 0.45), 0.22)
    notes = ("E6", "B6") if kind == "select" else ("B6", "E6")
    x = silence(0.0)
    mix(x, tone(hz(notes[0]), 1.4, GLASS, 0.004, 0.35, 0.002), 0.0, 0.8)
    mix(x, tone(hz(notes[1]), 1.6, GLASS, 0.004, 0.45, 0.002), 0.075, 1.0)
    return finish(reverb(x, 1.5, 0.5), 0.42 if kind == "select" else 0.32)


def souffle(kind):
    if kind == "move":
        x = tone(hz("A5"), 0.5, SOFT, 0.012, 0.08)
        mix(x, air(0.4, 0.02, 0.07, 1400), 0.0, 0.06)
        return finish(reverb(x, 1.4, 0.55, 0.5), 0.2)
    notes = ("D5", "A5") if kind == "select" else ("A5", "D5")
    x = silence(0.0)
    mix(x, tone(hz(notes[0]), 1.6, SOFT, 0.03, 0.4), 0.0, 0.7)
    mix(x, tone(hz(notes[1]), 1.8, SOFT, 0.03, 0.5), 0.09, 1.0)
    mix(x, tone(hz(notes[1]) * 2, 1.8, SOFT, 0.05, 0.35), 0.09, 0.18)      # un reflet à l'octave
    mix(x, air(1.2, 0.08, 0.3, 1100), 0.0, 0.07)
    return finish(reverb(x, 1.8, 0.6, 0.5), 0.42 if kind == "select" else 0.32)


def feutre(kind):
    """Le souffle une octave plus bas, sans reflet aigu, attaques plus lentes : plus chaud, moins « tintant »."""
    if kind == "move":
        x = tone(hz("A4"), 0.5, SOFT, 0.02, 0.08)
        mix(x, air(0.4, 0.02, 0.07, 1000), 0.0, 0.08)
        return finish(reverb(x, 1.4, 0.55, 0.55), 0.2)
    notes = ("D4", "A4") if kind == "select" else ("A4", "D4")
    x = silence(0.0)
    mix(x, tone(hz(notes[0]), 1.6, SOFT, 0.05, 0.35), 0.0, 0.7)
    mix(x, tone(hz(notes[1]), 1.8, SOFT, 0.05, 0.45), 0.09, 1.0)
    mix(x, air(1.2, 0.08, 0.3, 900), 0.0, 0.08)
    return finish(reverb(x, 1.8, 0.6, 0.55), 0.42 if kind == "select" else 0.32)


def accord(kind):
    """Choix de Guillaume (2026-12-04). Pas de mélodie : OK fait éclore un accord doux (deux notes ensemble) ; Retour,
    le même, plus bas et plus court. Sans voile d'air (il faisait bruit parasite) : les notes et leur écho seulement."""
    if kind == "move":
        x = tone(hz("A4"), 0.5, SOFT, 0.015, 0.07)   # plus grave (Guillaume : trop aigu en fa dièse 5)
        return finish(reverb(x, 1.4, 0.55, 0.55), 0.18)
    root = hz("D5") if kind == "select" else hz("A4")
    x = silence(0.0)
    for ratio, g in ((1, 1.0), (1.5, 0.7), (2, 0.18)):
        mix(x, tone(root * ratio, 1.8, SOFT, 0.06, 0.45 if kind == "select" else 0.3), 0.0, g)
    return finish(reverb(x, 1.8, 0.6, 0.55), 0.4 if kind == "select" else 0.3)


def brise(kind):
    """Le souffle en plus bref : intervalle plus petit (une quarte), notes presque ensemble, traîne plus courte."""
    if kind == "move":
        x = tone(hz("G5"), 0.4, SOFT, 0.015, 0.06)
        mix(x, air(0.3, 0.02, 0.06, 1200), 0.0, 0.08)
        return finish(reverb(x, 1.1, 0.45, 0.5), 0.18)
    notes = ("D5", "G5") if kind == "select" else ("G5", "D5")
    x = silence(0.0)
    mix(x, tone(hz(notes[0]), 1.0, SOFT, 0.03, 0.25), 0.0, 0.75)
    mix(x, tone(hz(notes[1]), 1.1, SOFT, 0.03, 0.3), 0.045, 1.0)
    mix(x, air(0.8, 0.06, 0.2, 1000), 0.0, 0.07)
    return finish(reverb(x, 1.3, 0.5, 0.5), 0.38 if kind == "select" else 0.28)


# Choix de Guillaume (2026-12-04) : accord (dans l'appli) ; variantes autour du souffle (verre et goutte écartés, laissés pour mémoire).
STYLES = {"souffle": souffle, "feutre": feutre, "accord": accord, "brise": brise}


def main(out):
    random.seed(7)
    for name, make in STYLES.items():
        d = os.path.join(out, name)
        os.makedirs(d, exist_ok=True)
        snd = {k: make(k) for k in ("move", "select", "back")}
        for k, x in snd.items():
            write(os.path.join(d, k + ".wav"), x)
        # Démo : quatre déplacements, OK, puis retour.
        demo = silence(0.3)
        t = 0.3
        for _ in range(4):
            mix(demo, snd["move"], t); t += 0.32
        t += 0.25
        mix(demo, snd["select"], t); t += 1.5
        mix(demo, snd["back"], t)
        write(os.path.join(out, f"demo-{name}.wav"), demo + silence(0.3))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "sons")
