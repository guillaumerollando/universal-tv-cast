import pathlib
D = pathlib.Path(__file__).parent
I = "../img/"
P = {  # icônes (chemins Material simplifiés)
 "home":"M12 3 2 12h3v8h5v-6h4v6h5v-8h3z",
 "search":"M15.5 14h-.8l-.3-.3A6.5 6.5 0 1 0 9.5 16c1.6 0 3.1-.6 4.2-1.6l.3.3v.8l5 5 1.5-1.5zm-6 0a4.5 4.5 0 1 1 0-9 4.5 4.5 0 0 1 0 9z",
 "nas":"M4 4h16v6H4zm0 10h16v6H4zm3-8v2h2V6zm0 10v2h2v-2z",
 "tv":"M21 3H3v14h7v2H8v2h8v-2h-2v-2h7zm-2 12H5V5h14z",
 "film":"M18 4l2 4h-3l-2-4h-2l2 4h-3l-2-4H8l2 4H7L5 4H4a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V4z",
 "photo":"M21 19V5a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2zM8.5 13.5l2.5 3 3.5-4.5 4.5 6H5z",
 "spark":"M12 2l2.4 6.6L21 11l-6.6 2.4L12 20l-2.4-6.6L3 11l6.6-2.4z",
 "gear":"M19.4 13a7.6 7.6 0 0 0 0-2l2.1-1.6-2-3.5-2.5 1a7.7 7.7 0 0 0-1.7-1L15 3h-4l-.4 2.9a7.7 7.7 0 0 0-1.7 1l-2.5-1-2 3.5L6.6 11a7.6 7.6 0 0 0 0 2l-2.1 1.6 2 3.5 2.5-1c.5.4 1.1.7 1.7 1L11 21h4l.4-2.9c.6-.3 1.2-.6 1.7-1l2.5 1 2-3.5zM13 15.5a3.5 3.5 0 1 1 0-7 3.5 3.5 0 0 1 0 7z",
 "play":"M8 5v14l11-7z","pause":"M6 19h4V5H6zm8-14v14h4V5z",
 "r10":"M12 5V1L7 6l5 5V7a6 6 0 1 1-6 6H4a8 8 0 1 0 8-8z","f10":"M12 5V1l5 5-5 5V7a6 6 0 1 0 6 6h2a8 8 0 1 1-8-8z",
 "cc":"M19 4H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h14a2 2 0 0 0 2-2V6a2 2 0 0 0-2-2zM11 11H9.5v-.5h-2v3h2V13H11v1a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1zm7 0h-1.5v-.5h-2v3h2V13H18v1a1 1 0 0 1-1 1h-3a1 1 0 0 1-1-1v-4a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1z",
 "phone":"M17 1H7a2 2 0 0 0-2 2v18a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V3a2 2 0 0 0-2-2zm0 18H7V5h10z",
 "lock":"M18 8h-1V6A5 5 0 0 0 7 6v2H6a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V10a2 2 0 0 0-2-2zM9 6a3 3 0 0 1 6 0v2H9z",
 "cast":"M1 18v3h3a3 3 0 0 0-3-3zm0-4v2a5 5 0 0 1 5 5h2a7 7 0 0 0-7-7zm0-4v2a9 9 0 0 1 9 9h2A11 11 0 0 0 1 10zm20-7H3a2 2 0 0 0-2 2v3h2V5h18v14h-7v2h7a2 2 0 0 0 2-2V5a2 2 0 0 0-2-2z",
}
def ic(n, s=34, c=""): return f'<svg class="ic" style="width:{s}px;height:{s}px;{c}" viewBox="0 0 24 24"><path d="{P[n]}"/></svg>'
MENU = [("home","Accueil"),("search","Rechercher"),("tv","Chaînes"),("spark","Ambiance"),("gear","Réglages")]
def side(on=0, open_=False):
    if not open_:
        return '<div class="side">' + "".join(f'<div class="it{" on" if i==on else ""}">{ic(n)}</div>' for i,(n,_) in enumerate(MENU)) + '</div>'
    items = "".join(
        f'<div style="display:flex;align-items:center;gap:22px;padding:16px 26px;border-radius:18px;font-size:27px;font-weight:600;'
        + ('background:var(--amber);color:#3A2000;box-shadow:0 0 50px rgba(255,184,107,.55);transform:scale(1.04)' if i==on else 'color:var(--muted)')
        + f'">{ic(n)}{t}</div>' for i,(n,t) in enumerate(MENU))
    return ('<div style="position:absolute;left:0;top:0;bottom:0;width:430px;background:#0B0D10;box-shadow:30px 0 80px rgba(0,0,0,.6);z-index:6;padding:56px 34px;display:flex;flex-direction:column;gap:8px">'
            '<div style="margin:0 0 40px 26px"><small style="color:var(--amber);letter-spacing:.35em;font-size:17px;font-weight:600">UNIVERSAL</small><div class="h" style="font-size:40px">TV Cast</div></div>'
            + items + '<div style="margin-top:auto;padding:0 26px;color:var(--muted);font-size:19px;display:flex;align-items:center;gap:12px">' + ic("phone",24) + 'Téléphone relié · Pack soutien</div></div>')
BRAND = f'<div class="brand">{ic("cast",44,"color:var(--amber)")}<div><small>UNIVERSAL</small><b>TV Cast</b></div></div><div class="clock">20:30</div>'
def page(body, extra=""):
    return f'<!doctype html><html><head><meta charset="utf-8"><link rel="stylesheet" href="style.css"><style>{extra}</style></head><body>{body}</body></html>'
def wide(img, title, sub, p, focus=False, w=520, h=292):
    return (f'<div style="width:{w}px;flex:none"><div class="card{" focus" if focus else ""}" style="width:{w}px;height:{h}px"><img src="{I}{img}">'
            f'<div class="prog"><i style="width:{p}%"></i></div></div><div class="lbl" style="margin-top:{34 if focus else 22}px">{title}</div><div class="sub">{sub}</div></div>')
def poster(img, focus=False, w=220, h=330):
    return f'<div class="card{" focus" if focus else ""}" style="width:{w}px;height:{h}px"><img src="{I}{img}"></div>'

# 1. Accueil : le même que le téléphone (Reprendre, Favoris, Chaînes, puis les films)
def fav(icon, label, c1, c2, focus=False):
    return (f'<div class="tile{" focus" if focus else ""}" style="width:250px;height:140px;background:linear-gradient(135deg,{c1},{c2})">'
            f'{ic(icon,44)}<span style="font-size:24px">{label}</span></div>')
def chan(name, c1, c2):
    return (f'<div class="tile" style="width:250px;height:140px;background:linear-gradient(135deg,{c1},{c2});font-family:InterD;font-size:34px;letter-spacing:-.01em">{name}</div>')
home_rows = (
  '<div class="row" style="top:128px"><h2 style="margin-bottom:18px">Reprendre</h2><div class="cards">'
  + wide("w-tears.jpg","Tears of Steel","NAS du salon · encore 54 min",40,True,440,248)
  + wide("w-bbb.jpg","Big Buck Bunny","Films libres · encore 6 min",62,False,440,248)
  + wide("w-sintel.jpg","Sintel","Vidéo d'un site · encore 9 min",35,False,440,248)
  + '</div></div>'
  + '<div class="row" style="top:585px"><h2 style="margin-bottom:18px">Mes favoris</h2><div class="cards" style="gap:26px">'
  + fav("film","Films","#6D3FD8","#3E2A8F") + fav("nas","Séries du NAS","#1D8A62","#0F5A45")
  + fav("spark","Soirée lo-fi","#8E5BD6","#4B2C86") + fav("photo","Photos vacances","#C2457A","#7A2550")
  + fav("tv","Infos","#2E5FB8","#1B3A73") + fav("cast","Musée","#B8862F","#6E4F16")
  + '</div></div>'
  + '<div class="row" style="top:830px"><h2 style="margin-bottom:18px">Chaînes</h2><div class="cards" style="gap:26px">'
  + chan("arte","#2B2B2B","#111") + chan("TV5MONDE","#0E5C9E","#08355C") + chan("France 24","#1C64B0","#0D3970")
  + chan("euronews","#123A6B","#0A2140") + chan("NASA","#0B3D91","#061F4A") + chan("RTS","#B3121D","#6B0A11")
  + '</div></div>'
)
pages = {}
pages["1-accueil"] = page('<div class="top"></div>' + side(0) + BRAND + home_rows)

# 2. Menu ouvert
pages["2-menu"] = page('<div class="top"></div>' + BRAND + home_rows
  + '<div style="position:absolute;inset:0;background:rgba(15,17,21,.55);z-index:4"></div>' + side(0, True))

# 3. NAS
grid = "".join(poster(x, x=="sintel.jpg", 250, 375) for x in ["bbb.jpg","cosmos.jpg","elephants.jpg","sintel.jpg","spring.jpg","sprite.jpg","tears.jpg"])
pages["3-reseau"] = page('<div class="top"></div>' + side(0) + BRAND
  + '<div class="row" style="top:150px"><div class="h" style="font-size:54px">Films</div>'
    '<div style="font-size:24px;color:var(--amber);margin-top:6px">Mes favoris › <span style="color:var(--muted)">Films (NAS du salon)</span></div>'
    '<div style="display:flex;gap:18px;margin-top:30px"><span class="pill">Au hasard</span><span class="pill">Trier : récents</span></div>'
    f'<div class="cards" style="margin-top:44px;gap:34px">{grid}</div>'
    '<div style="margin-top:34px"><div class="lbl" style="font-size:30px">Sintel</div><div class="sub">2010 · 15 min · Animation · Sous-titres français</div></div>'
  '<h2 style="font-family:InterD;font-size:36px;margin:56px 0 22px">Séries</h2><div class="cards" style="gap:34px">' + ''.join(poster(x,False,250,375) for x in ['spring.jpg','elephants.jpg','sprite.jpg','cosmos.jpg','tears.jpg','bbb.jpg','sintel.jpg']) + '</div></div>')

# 4. Lecteur
pages["4-lecteur"] = page(
  f'<img src="{I}w-tears.jpg" style="position:absolute;inset:0;width:100%;height:100%;object-fit:cover;filter:blur(3px);transform:scale(1.03)">'
  '<div style="position:absolute;inset:0;background:linear-gradient(180deg,rgba(0,0,0,.35) 0%,rgba(0,0,0,0) 30%,rgba(0,0,0,0) 45%,rgba(10,12,15,.92) 100%)"></div>'
  '<div style="position:absolute;left:96px;top:60px;font-size:24px;color:#fff;opacity:.85">Films (NAS du salon)</div>'
  '<div style="position:absolute;left:96px;right:96px;bottom:70px">'
  '<div style="display:flex;align-items:flex-end;justify-content:space-between"><div class="h" style="font-size:64px">Tears of Steel</div>'
  '<span class="pill f" style="margin-bottom:6px">Passer le générique</span></div>'
  '<div style="display:flex;align-items:center;gap:22px;margin-top:36px;font-size:24px;font-weight:600"><span>35:43</span>'
  '<div style="flex:1;height:10px;border-radius:5px;background:rgba(255,255,255,.25);position:relative"><div style="width:40%;height:100%;border-radius:5px;background:var(--amber)"></div>'
  '<div style="position:absolute;left:40%;top:-9px;width:28px;height:28px;margin-left:-14px;border-radius:50%;background:var(--amber);box-shadow:0 0 30px rgba(255,184,107,.8)"></div></div><span>1:30:00</span></div>'
  '<div style="display:flex;align-items:center;gap:26px;margin-top:40px">'
  f'<span class="pill">{ic("r10",30)}</span><span class="pill" style="padding:20px 34px">{ic("pause",36)}</span><span class="pill">{ic("f10",30)}</span>'
  f'<span style="width:40px"></span><span class="pill">{ic("cc",30)}Sous-titres : Français</span><span class="pill">Audio : Anglais</span></div></div>'
  )

# 5. Liaison
digits = "".join(f'<div style="width:150px;height:190px;border-radius:28px;background:var(--card2);display:flex;align-items:center;justify-content:center;font-family:InterD;font-size:110px;box-shadow:inset 0 0 0 3px rgba(255,184,107,.5)">{d}</div>' for d in "4729")
pages["5-liaison"] = page('<div class="top" style="height:1080px;background:radial-gradient(ellipse at 30% 20%,#164944 0%,#0F1115 65%)"></div>' + BRAND
  + '<div style="position:absolute;left:150px;top:250px;width:900px">'
    '<div class="h" style="font-size:72px;line-height:1.05">Relie ton téléphone</div>'
    '<div style="font-size:30px;color:var(--muted);margin-top:26px;line-height:1.45">Tes sources, tes favoris, ton NAS et tes ambiances arrivent sur la télé. Rien à taper ici.</div>'
    '<div style="margin-top:56px;font-size:28px;line-height:2">'
    '<div><b style="color:var(--amber)">1.</b> Ouvre Universal TV Cast sur ton téléphone, sur le même Wi-Fi</div>'
    '<div><b style="color:var(--amber)">2.</b> Touche « Relier une télé »</div>'
    '<div><b style="color:var(--amber)">3.</b> Tape ce code</div></div></div>'
  + f'<div style="position:absolute;right:170px;top:330px;display:flex;gap:26px">{digits}</div>'
  + f'<div style="position:absolute;right:170px;top:570px;width:678px;text-align:center;font-size:24px;color:var(--muted)">{ic("lock",24)} Liaison chiffrée, sans compte ni serveur</div>'
  + '<div style="position:absolute;left:150px;bottom:90px"><span class="pill f">Plus tard</span></div>')

# 6. Erreur de reprise
pages["6-erreur"] = page(
  f'<img src="{I}w-sintel.jpg" style="position:absolute;inset:0;width:100%;height:100%;object-fit:cover;filter:blur(18px) brightness(.4);transform:scale(1.1)">'
  '<div style="position:absolute;left:50%;top:50%;transform:translate(-50%,-50%);width:1000px;background:rgba(26,29,35,.96);border-radius:36px;padding:70px 80px;box-shadow:0 40px 120px rgba(0,0,0,.6)">'
  f'<div style="color:var(--amber)">{ic("phone",56)}</div>'
  '<div class="h" style="font-size:52px;margin-top:22px;line-height:1.1">Je n’arrive pas à reprendre cette vidéo ici</div>'
  '<div style="font-size:28px;color:var(--muted);margin-top:22px;line-height:1.5">Ce site ne se laisse pas lire depuis la télé cette fois-ci. Essaie depuis ton téléphone : il te la renverra au même endroit.</div>'
  '<div style="display:flex;gap:24px;margin-top:50px"><span class="pill f">Réessayer</span><span class="pill">Retour</span></div></div>')

for k,v in pages.items(): (D/f"{k}.html").write_text(v)
print(list(pages))
