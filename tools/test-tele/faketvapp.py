#!/usr/bin/env python3
"""
Fausse appli de télé (côté télé de core/link) pour essayer le téléphone sans télé Android : affiche le code de
liaison, accepte les recopies de réglages, « lit » les vidéos envoyées (horloge simulée) et obéit aux commandes.
  python3 tools/test-tele/faketvapp.py [port]          (port 9666 par défaut)
Téléphone sur émulateur (version de débogage) :
  adb shell am start -n com.rollandostudio.universaltvcast/.MainActivity --es linktv "10.0.2.2:9666:faketv:Fausse télé"
puis Réglages > Relier une télé > Fausse télé, et le code affiché ici. Demande le paquet python « cryptography ».
"""
import base64, json, os, random, socket, struct, sys, threading, time
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives import serialization, hashes, hmac
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 9666
peers = {}  # id téléphone -> clé
code = f"{random.randint(1000, 9999)}"
play = {"title": None, "pos": 0.0, "dur": 600.0, "playing": False, "t0": 0.0}

def b64(b): return base64.b64encode(b).decode()
def unb64(s): return base64.b64decode(s)
def mac(k, d):
    h = hmac.HMAC(k, hashes.SHA256()); h.update(d); return h.finalize()
def send(s, o):
    b = json.dumps(o).encode(); s.sendall(struct.pack(">i", len(b)) + b)
def recv(s):
    def exact(n):
        out = b""
        while len(out) < n:
            c = s.recv(n - len(out))
            if not c: raise EOFError
            out += c
        return out
    return json.loads(exact(struct.unpack(">i", exact(4))[0]))
def seal(k, o):
    iv = os.urandom(12); return {"iv": b64(iv), "ct": b64(AESGCM(k).encrypt(iv, json.dumps(o).encode(), None))}
def opn(k, o): return json.loads(AESGCM(k).decrypt(unb64(o["iv"]), unb64(o["ct"]), None))

def now():
    if play["playing"]: return min(play["dur"], play["pos"] + time.time() - play["t0"])
    return play["pos"]

def handle(c):
    with c:
        first = recv(c)
        if first.get("t") == "hello":
            priv = ec.generate_private_key(ec.SECP256R1())
            pub = priv.public_key().public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo)
            send(c, {"pub": b64(pub), "id": "faketv", "name": "Fausse télé"})
            key = mac(mac(bytes(32), priv.exchange(ec.ECDH(), serialization.load_der_public_key(unb64(first["pub"])))), b"tvcast-link-v1\x01")
            ok = recv(c).get("proof") == b64(mac(key, ("pair:" + code).encode()))
            if ok: peers[first["id"]] = key
            print("liaison", first.get("name"), "→", "OK" if ok else "mauvais code")
            send(c, seal(key, {"ok": ok, "name": "Fausse télé"} if ok else {"ok": False, "why": "code"}))
            return
        key = peers.get(first.get("id"))
        if key is None: send(c, {"ok": False, "why": "unknown"}); return
        m = opn(key, first); t = m.get("t"); reply = {"ok": True, "name": "Fausse télé"}
        if t == "sync": print("réglages reçus :", ", ".join(k for k in m["snap"] if m["snap"][k]))
        elif t == "play":
            md = m["media"]; play.update(title=md.get("title"), pos=md.get("startSec", 0.0), playing=True, t0=time.time())
            print("lecture :", md.get("title"), md.get("url"))
        elif t == "ctl":
            a = m.get("a"); print("commande :", a, m.get("v"))
            if a == "toggle": play.update(pos=now(), playing=not play["playing"], t0=time.time())
            elif a == "seek": play.update(pos=float(m.get("v", 0)), t0=time.time())
            elif a == "stop": play.update(title=None, playing=False)
        elif t == "status":
            reply.update(active=play["title"] is not None, playing=play["playing"], pos=now(), dur=play["dur"], live=False)
        send(c, seal(key, reply))

srv = socket.socket(); srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); srv.bind(("0.0.0.0", PORT)); srv.listen()
import builtins, functools
print = functools.partial(builtins.print, flush=True)
print(f"Fausse télé sur le port {PORT} — code de liaison : {code}")
while True:
    c, _ = srv.accept(); threading.Thread(target=handle, args=(c,), daemon=True).start()
