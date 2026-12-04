#!/usr/bin/env python3
"""
Faux téléphone pour essayer l'appli de la télé sans téléphone : même protocole que core/link (Wire, PhoneLink).
  python3 tools/test-tele/fakephone.py pair <hôte> <port> <code>      relie (garde la clé dans fakephone.key)
  python3 tools/test-tele/fakephone.py play <hôte> <port> <url> [titre]  envoie une vidéo à lire
  python3 tools/test-tele/fakephone.py sync <hôte> <port> <snap.json>   envoie des réglages (format Snapshot)
  python3 tools/test-tele/fakephone.py status <hôte> <port>             où en est la lecture sur la télé
  python3 tools/test-tele/fakephone.py ctl <hôte> <port> toggle|seek|stop [secondes]   pilote la lecture
Émulateur : `adb forward tcp:9555 tcp:<port>` (port lu dans `adb logcat -s TvCastLink`), puis hôte 127.0.0.1, port 9555.
Demande le paquet python « cryptography ».
"""
import base64, json, os, socket, struct, sys
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives import serialization, hashes, hmac
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

KEYFILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "fakephone.key")
PHONE_ID = "fakephone-pc"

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
    n = struct.unpack(">i", exact(4))[0]
    return json.loads(exact(n))

def seal(k, o):
    iv = os.urandom(12); return {"iv": b64(iv), "ct": b64(AESGCM(k).encrypt(iv, json.dumps(o).encode(), None))}

def opn(k, o): return json.loads(AESGCM(k).decrypt(unb64(o["iv"]), unb64(o["ct"]), None))

def pair(host, port, code):
    priv = ec.generate_private_key(ec.SECP256R1())
    pub = priv.public_key().public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo)
    s = socket.create_connection((host, port), 5)
    send(s, {"t": "hello", "id": PHONE_ID, "name": "Faux téléphone (PC)", "pub": b64(pub)})
    r = recv(s)
    secret = priv.exchange(ec.ECDH(), serialization.load_der_public_key(unb64(r["pub"])))
    key = mac(mac(bytes(32), secret), b"tvcast-link-v1" + b"\x01")
    send(s, {"proof": b64(mac(key, ("pair:" + code).encode()))})
    res = opn(key, recv(s))
    print("télé :", r.get("name"), "→", res)
    if res.get("ok"): open(KEYFILE, "w").write(b64(key))

def message(host, port, msg):
    key = unb64(open(KEYFILE).read())
    s = socket.create_connection((host, port), 5)
    o = seal(key, msg); o.update({"t": "msg", "id": PHONE_ID}); send(s, o)
    print("réponse :", opn(key, recv(s)))

if __name__ == "__main__":
    cmd, host, port = sys.argv[1], sys.argv[2], int(sys.argv[3])
    if cmd == "pair": pair(host, port, sys.argv[4])
    elif cmd == "play":
        message(host, port, {"t": "play", "media": {"url": sys.argv[4], "title": sys.argv[5] if len(sys.argv) > 5 else "Essai", "headers": {}, "subs": []}})
    elif cmd == "sync": message(host, port, {"t": "sync", "snap": json.load(open(sys.argv[4]))})
    elif cmd == "status": message(host, port, {"t": "status"})
    elif cmd == "ctl": message(host, port, {"t": "ctl", "a": sys.argv[4], "v": float(sys.argv[5]) if len(sys.argv) > 5 else 0})
