#!/usr/bin/env python3
"""Fiche App Store de Universal TV Cast par l'API App Store Connect (clé dans ~/Dev/Utils/apple/).

  python3 tools/appstore_fiche.py textes      # store/metadata/ios/<langue>/ → nom, sous-titre, description, mots-clés…
  python3 tools/appstore_fiche.py reglages    # version, catégories, copyright, classification, prix gratuit, pays
  python3 tools/appstore_fiche.py etat        # ce qui est rempli

Les fichiers texte suivent le format de fastlane deliver : name, subtitle, promotional_text, description, keywords.
"""
import json, os, sys, time, urllib.error, urllib.request

import jwt  # PyJWT

APP_ID = "6844310720"
VERSION = "1.0.0"
ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
META = os.path.join(ROOT, "store", "metadata", "ios")
SITE = "https://rollandostudio.com/universal-tv-cast/"
PRIVACY = {"fr-FR": SITE + "confidentialite"}

env = {}
for line in open(os.path.expanduser("~/Dev/Utils/apple/app-store-connect-api.env")):
    if "=" in line and not line.startswith("#"):
        k, v = line.strip().split("=", 1)
        env[k] = v
KEY = open(os.path.expanduser(env["ASC_KEY_PATH"])).read()


def call(method, path, body=None):
    now = int(time.time())
    tok = jwt.encode({"iss": env["ASC_ISSUER_ID"], "iat": now, "exp": now + 600, "aud": "appstoreconnect-v1"},
                     KEY, algorithm="ES256", headers={"kid": env["ASC_KEY_ID"], "typ": "JWT"})
    req = urllib.request.Request("https://api.appstoreconnect.apple.com" + path, method=method,
                                 data=json.dumps(body).encode() if body is not None else None,
                                 headers={"Authorization": "Bearer " + tok, "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            return json.loads(r.read() or b"{}")
    except urllib.error.HTTPError as e:
        detail = e.read().decode()
        raise SystemExit(f"{method} {path} → {e.code}\n{detail[:1500]}")


def read(loc, name):
    p = os.path.join(META, loc, name)
    return open(p, encoding="utf-8").read().strip() if os.path.exists(p) else None


def app_info():
    return call("GET", f"/v1/apps/{APP_ID}/appInfos")["data"][0]["id"]


def version():
    vs = call("GET", f"/v1/apps/{APP_ID}/appStoreVersions?filter[platform]=IOS")["data"]
    editable = [v for v in vs if v["attributes"]["appStoreState"] in ("PREPARE_FOR_SUBMISSION", "DEVELOPER_REJECTED", "REJECTED", "METADATA_REJECTED")]
    return editable[0]


def textes():
    info = app_info()
    v = version()
    have_info = {l["attributes"]["locale"]: l["id"] for l in call("GET", f"/v1/appInfos/{info}/appInfoLocalizations")["data"]}
    have_ver = {l["attributes"]["locale"]: l["id"] for l in call("GET", f"/v1/appStoreVersions/{v['id']}/appStoreVersionLocalizations")["data"]}
    for loc in sorted(os.listdir(META)):
        a = {"name": read(loc, "name.txt"), "subtitle": read(loc, "subtitle.txt"),
             "privacyPolicyUrl": PRIVACY.get(loc, SITE + "privacy")}
        if loc in have_info:
            call("PATCH", f"/v1/appInfoLocalizations/{have_info[loc]}",
                 {"data": {"type": "appInfoLocalizations", "id": have_info[loc], "attributes": a}})
        else:
            call("POST", "/v1/appInfoLocalizations", {"data": {"type": "appInfoLocalizations",
                 "attributes": dict(a, locale=loc),
                 "relationships": {"appInfo": {"data": {"type": "appInfos", "id": info}}}}})
        # Une nouvelle langue de l'appli crée aussi celle de la version : on relit.
        if loc not in have_ver:
            have_ver = {l["attributes"]["locale"]: l["id"] for l in call("GET", f"/v1/appStoreVersions/{v['id']}/appStoreVersionLocalizations")["data"]}
        b = {"description": read(loc, "description.txt"), "keywords": read(loc, "keywords.txt"),
             "promotionalText": read(loc, "promotional_text.txt"), "supportUrl": SITE, "marketingUrl": SITE}
        if read(loc, "release_notes.txt") and v["attributes"]["versionString"] != "1.0.0":
            b["whatsNew"] = read(loc, "release_notes.txt")
        if loc in have_ver:
            call("PATCH", f"/v1/appStoreVersionLocalizations/{have_ver[loc]}",
                 {"data": {"type": "appStoreVersionLocalizations", "id": have_ver[loc], "attributes": b}})
        else:
            call("POST", "/v1/appStoreVersionLocalizations", {"data": {"type": "appStoreVersionLocalizations",
                 "attributes": dict(b, locale=loc),
                 "relationships": {"appStoreVersion": {"data": {"type": "appStoreVersions", "id": v["id"]}}}}})
        print("textes", loc, "ok")


def reglages():
    info = app_info()
    v = version()
    call("PATCH", f"/v1/appStoreVersions/{v['id']}", {"data": {"type": "appStoreVersions", "id": v["id"],
         "attributes": {"versionString": VERSION, "copyright": "2026 Rollando Studio"}}})
    call("PATCH", f"/v1/appInfos/{info}", {"data": {"type": "appInfos", "id": info, "relationships": {
        "primaryCategory": {"data": {"type": "appCategories", "id": "PHOTO_AND_VIDEO"}},
        "secondaryCategory": {"data": {"type": "appCategories", "id": "ENTERTAINMENT"}}}}})
    print("version", VERSION, "catégories, copyright ok")


def etat():
    info = app_info()
    v = version()
    print("version", v["attributes"]["versionString"], v["attributes"]["appStoreState"])
    for l in call("GET", f"/v1/appInfos/{info}/appInfoLocalizations")["data"]:
        a = l["attributes"]
        print(" info", a["locale"], "|", a["name"], "|", a["subtitle"], "|", a["privacyPolicyUrl"])
    for l in call("GET", f"/v1/appStoreVersions/{v['id']}/appStoreVersionLocalizations")["data"]:
        a = l["attributes"]
        print(" version", a["locale"], len(a["description"] or ""), "car.,", a["keywords"])


if __name__ == "__main__":
    {"textes": textes, "reglages": reglages, "etat": etat}[sys.argv[1] if len(sys.argv) > 1 else "etat"]()
