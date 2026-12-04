# Journal — Universal TV Cast (anciennement « Universal TV Cast »)

## 2026-11-24 — Création
**Fait**
- Appli complète en Kotlin + Jetpack Compose : accueil, navigateur avec détection de vidéos et blocage des pubs,
  écran de lecture (télécommande, sous-titres, mode HLS), choix de la télé, réglages, notification.
- Moteur : découverte SSDP, commandes SOAP, relais HTTP (en-têtes, HLS continu avec AES-128, HLS réécrit,
  fichiers locaux), conversion des sous-titres.
- 7 langues ; vérification de l'affichage en de et nl par captures.
- 9 tests unitaires (HLS, sous-titres, fausse télé SOAP) ; test de bout en bout sur émulateur avec un faux site
  qui exige un Referer et un flux HLS chiffré : le flux servi à la télé est lisible (vérifié par ffprobe), en debug
  et en release.

**Pas fait / à faire**
- Essai réel avec la télé Philips Titan OS du testeur (télé en veille pendant le développement).
- Vérifier si cette télé affiche les sous-titres envoyés en DLNA.
- Clé de signature du studio, fiche Play Store, pages légales (si publication).

## 2026-11-24 — La télé n'était pas trouvée
**Constat** (télé Philips 55OLED760/12, Titan OS, en Ethernet) : son récepteur DLNA
(`:49152/description.xml`, AVTransport + RenderingControl + ConnectionManager) **ne répond à aucune recherche SSDP**,
ni multicast ni unicast ; la télé n'annonce qu'un service maison `urn:schemas-tpv-org:service:PhotoFrame:1`.
Elle n'accepte pas `video/mp2t` (mais `video/mpeg`) ni le HLS. Elle a aussi Google Cast (8008/8009) et AirPlay (7000).

**Fait**
- Recherche en trois volets : SSDP, écoute des annonces NOTIFY, sondage direct du /24 (ports 49152-49155, 9197, 2869,
  8080 et chemins de description habituels). Les télés trouvées sont mémorisées et revérifiées en premier.
- Ajout manuel d'une télé par adresse IP.
- Le format envoyé s'adapte à la liste de la télé (GetProtocolInfo) : `video/mp2t` → `video/mpeg`, mkv → `video/x-mkv`…
  Une télé qui ne lit pas le HLS reçoit toujours le flux continu.
- Vérifié depuis le PC avec le vrai code contre la télé : trouvée en 47 ms, 23 formats lus, `video/mpeg` choisi.

**Pas fait** : lecture réelle sur la télé depuis le téléphone (à faire par le testeur).

## 2026-11-24 — « Fichier non pris en charge » sur la télé
**Constat** (essais depuis le PC vers la télé, lecteur GStreamer de Titan OS) : la télé lit MP4 et MPEG-TS
(`video/mpeg`) s'ils ont une taille annoncée, ou s'ils sont envoyés **par blocs (chunked)**. Un flux sans taille
ni blocs (fermeture de connexion), ce qu'envoyait le flux continu de Universal TV Cast, la bloque. Elle sonde aussi la fin
du fichier (`Range: bytes=<fin>-`) avant de lire.

**Fait**
- Flux continu HLS envoyé en `Transfer-Encoding: chunked` ; réponse immédiate aux requêtes HEAD.
- Relais direct envoyé par blocs quand le site n'annonce pas de taille.
- Vérifié de bout en bout : téléphone → Universal TV Cast → télé, flux HLS chiffré protégé par Referer : lu jusqu'au bout.

**Pas fait** : essai par le testeur sur ses vraies sources ; sous-titres sur cette télé.

## 2026-11-24 — Avance qui échoue, télé qui part sur HDMI 1, télé qui plante
**Constat** (journaux du téléphone, source Stremio) : les commandes « changer de vidéo » restaient sans réponse
(la télé interroge la vidéo avant de répondre, et le relais réinterrogeait Stremio à chaque fois) ; Universal TV Cast
continuait à questionner la télé deux fois par seconde et laissait relancer l'envoi : la télé a fini par planter.
Avancer loin dans un torrent : le morceau met plus de 10 s à venir, le lecteur de la télé abandonne et la télé
repart sur la dernière source (HDMI 1). La télé refuse aussi un déplacement pendant le précédent (710) et un
changement de vidéo pendant la lecture (« Transport locked ») mais l'accepte en pause.

**Fait**
- Relais : taille et type de la vidéo mémorisés, réponses immédiates aux questions de la télé ; attente de la
  source jusqu'à 2 min ; journal `CastorProxy` de tout ce que demande la télé.
- Une seule commande à la fois vers la télé ; interrogation toutes les 2 s, en pause pendant une commande et
  ralentie si la télé ne répond plus ; message « la télé ne répond pas ».
- Appuis ±10 s regroupés ; attente que la télé soit prête avant de la déplacer.
- **Préchargement** : avant de déplacer la télé, Universal TV Cast fait venir le morceau de la source et attend qu'il soit là.
- Changement de vidéo par pause au lieu de Stop.
- **Reprise automatique** (2 fois max.) si la télé quitte la lecture en plein milieu.
- Fausse télé et faux site lent (`tools/test-tele/`) : tout vérifié sur émulateur sans toucher la vraie télé.

**Pas fait** : essai par le testeur sur la vraie télé avec Stremio. Le bouton Arrêter et la fin de vidéo
renvoient toujours sur la dernière source (choix de la télé).

## 2026-11-24 — Retour arrière : c'était pire
**Retour du testeur** : avance qui n'avance plus, appli qui mouline, télé relancée de force 3 fois quand il quittait
le lecteur (impression de piratage). La reprise automatique ne distinguait pas une panne d'un départ volontaire,
et le préchargement bloquait toutes les commandes jusqu'à 60 s.

**Vraie cause** (journaux du téléphone) : MIUI met **Stremio** en veille (`SmartPower … background→idle`) 3 s après
qu'on le quitte, et le tue parfois. Son serveur de torrent (127.0.0.1:11470) ne répond alors plus aux demandes
de la télé pour un nouveau morceau : la télé attend, continue l'ancien tampon, puis abandonne → HDMI 1.
Même cause pour l'erreur vue dans Web Video Cast.

**Fait**
- Reprise automatique et préchargement **retirés**.
- Universal TV Cast retient l'appli qui envoie la vidéo ; si la télé attend plus de 15 s une vidéo servie par le téléphone,
  message « … Android l'a sans doute mis en veille » + bouton vers les réglages de l'appli source.
- Vérifié sur émulateur + fausse télé : message affiché ; quand la télé abandonne, Universal TV Cast ne relance rien.

**Pas fait** : vérifier avec Stremio réglé sur « Aucune restriction » (batterie) chez le testeur.

## 2026-11-25 — « Ça fonctionne du feu de Dieu » ; sous-titres et écran de la télé
**Retour du testeur** : avance instantanée (saut à 1h05 direct), mieux que Web Video Cast sur sa Philips.
Restent : pas de sous-titres depuis Stremio ; la télé affiche des infos techniques peu jolies (AAC, 24 Hz, BT 709…).

**Fait**
- Journal `CastorIntake` : tout ce qu'une appli transmet à Universal TV Cast (pour savoir si et comment Stremio passe ses
  sous-titres).
- Sous-titres repérés dans tout extra dont le nom évoque des sous-titres (en plus des conventions MX Player/VLC).
- Affiche 640×360 (logo + titre) envoyée à la télé (`upnp:albumArtURI`), durée annoncée quand elle est connue,
  `dc:creator` Universal TV Cast. Vérifié sur émulateur + fausse télé.

**À vérifier chez le testeur** : ce que Stremio transmet (lire `CastorIntake` après un envoi) ; si la Philips
affiche l'affiche/le titre à la place des infos techniques ; si elle affiche des sous-titres envoyés en DLNA.

## 2026-11-25 — Conseils préventifs « mise en veille »
**Fait**
- `data/Background.kt` : détecte si Android peut endormir une appli (liste blanche batterie) et les marques
  connues pour être agressives (Xiaomi, Samsung, Huawei, Oppo…) ; mots exacts du réglage selon la marque.
- Carte dans l'onglet Lecture, avant que le problème n'arrive : d'abord pour l'appli qui envoie la vidéo
  (Stremio…), sinon pour Universal TV Cast pendant une diffusion ; bouton vers ses réglages et « Ne plus afficher ».
- Rubrique « Dépannage » dans les réglages : télé introuvable, vidéo figée en avançant, format non pris en charge,
  sous-titres, changement de source à la fin, arrêt quand l'écran s'éteint. 7 langues. Vu sur émulateur.

## 2026-11-25 — Aide à la place du dépannage dans les réglages
**Fait** : bouton « ? » en haut, panneau Aide (problèmes courants + « Signaler un problème » qui ouvre l'appli
e-mail vers rollandostudio@gmail.com avec modèle du téléphone et de la télé, version, dernier message), lien
« Aide » dans les messages d'erreur, secouer le téléphone ouvre l'aide (réglage pour le couper). Vérifié sur
émulateur (secousse simulée).

## 2026-11-25 — Design avec un peu de personnalité, carte orange moins insistante
**Retours** : carte orange affichée alors que tout était bien réglé ; « Universal TV Cast » coupé sur deux lignes ; design
trop neutre ; avance parfois un peu « hésitante » mais qui se corrige ; toujours pas de sous-titres depuis Stremio.

**Fait**
- Carte de conseil seulement si Android peut vraiment endormir l'appli (vérifié : Stremio et Universal TV Cast sont sur la
  liste blanche du téléphone du testeur, la carte ne s'y affichera plus).
- Barre du haut maison : « Universal TV Cast » toujours sur une ligne, le nom de la télé se raccourcit.
- Police Fredoka (celle des jeux du studio) pour titres et boutons ; ondes animées autour de la télé pendant la
  lecture (immobiles si les animations sont coupées) ; arcs de diffusion dans la carte d'accueil.

**En cours** : capture du journal pendant un envoi depuis Stremio pour voir comment il transmet les sous-titres.

## 2026-11-25 — Police marquante et barre d'onglets à nous
**Fait** : Lilita One (police de Jimmy's Blackout) pour le nom Universal TV Cast et les grands titres ; barre d'onglets en
pilule flottante (onglet actif en capsule ambrée avec son nom, les autres en icône, nom lu par les lecteurs
d'écran, point ambré sur Lecture pendant une diffusion). Vérifié en thème sombre et clair sur émulateur.

## 2026-11-25 — Police : Inter Display / Inter
Lilita One jugée « comics », pas pro. Planche de comparaison (Inter Display, Figtree, Fredoka) : choix retenu = **Inter Display** (titres extra-gras, lettres resserrées) + **Inter** (reste). Lilita et Fredoka
retirées ; 3 graisses seulement (appli à 2,1 Mo). Pilule, ondes et arcs conservés. Vérifié sur émulateur.

## 2026-11-25 — Flashs en avançant, sous-titres Stremio, reprise à la bonne position
**Constats** (capture du journal pendant un essai du testeur) :
- Stremio transmet seulement l'URL (avec le nom du fichier), `position`/`startfrom` (ms) et `return_result` :
  **aucun sous-titre**. Universal TV Cast ignorait la position : il démarrait au début.
- Flashs en avançant depuis 2 versions : la seule nouveauté côté télé était l'affiche (`albumArtURI`) et la durée
  dans le DIDL ; la Philips affiche très probablement l'affiche pendant chaque chargement.

**Fait**
- DIDL revenu à la version qui marchait (sans affiche ni durée).
- Démarrage à la position envoyée par l'appli source.
- Sous-titres automatiques (`subs/SubtitleFinder.kt`) : nom du fichier → titre/année/épisode → Cinemeta (identifiant
  IMDb) → OpenSubtitles v3 de Stremio (sans compte). Langue du téléphone puis anglais choisies d'office ; toutes les
  langues au choix. Recherche avant le premier envoi (5 s max). Vérifié : Spider-Man (81), Breaking Bad S03E07 (64).
- Le relais sert aussi `video.srt` (et .ass, .smi…) à côté de la vidéo, pour les télés qui cherchent un fichier de
  sous-titres du même nom ; journalisé.
- Titre propre (nom Cinemeta) au lieu du nom de fichier. Ondes depuis le bord de la télé. Carte du volume retirée.

**À vérifier sur la vraie télé** : plus de flashs ; la Philips affiche-t-elle les sous-titres (CaptionInfo.sec,
DIDL, ou fichier .srt voisin) ?

## 2026-11-25 — Barre d'onglets : taille fixe, indicateur qui glisse
La pilule qui changeait de largeur faisait un effet « gluant ». Remplacée par une barre flottante de largeur fixe,
trois emplacements égaux (icône + nom toujours visibles) et un indicateur ambré qui glisse en 0,22 s sans rebond.

## 2026-11-25 — Images du film
**Fait** : l'identification du film (Cinemeta, déjà faite pour les sous-titres) fournit aussi affiche, image de fond
et logo du titre (metahub ; image de l'épisode pour une série). Onglet Lecture : grande image du film avec logo
(ou titre) et état de la lecture en surimpression, ambiance floutée en fond (Android 12+) ; petites affiches dans
« Lu récemment » ; affiche dans la notification. Chargeur d'images maison (cache 24 Mo, réduction), aucune
bibliothèque. Rien n'est envoyé à la télé. Vérifié sur émulateur (Spider-Man, Breaking Bad S03E07).

## 2026-11-25 — Animation « en cours de lecture » sur l'en-tête du film
Badge télé avec ondes (en haut à droite) et barres d'égaliseur à côté de l'état ; immobiles en pause ou sans animations.

## 2026-11-25 — Google Cast (pour les sous-titres et toutes les télés Cast)
**Constat** : la Philips ne demande jamais les sous-titres en DLNA (ni CaptionInfo.sec, ni fichier .srt voisin) ;
son lecteur DLNA ne lit que les pistes intégrées au fichier. Web Video Cast ouvrait un autre lecteur sur cette télé :
très probablement Google Cast (la télé l'intègre, ports 8008/8009).

**Fait**
- SDK Google Cast officiel (`play-services-cast-framework`) + MediaRouter ; lecteur standard de Google.
- Les appareils Cast apparaissent dans « Choisir une télé » à côté du DLNA (« Google Cast · sous-titres » / « DLNA »).
- Lecture Cast : vidéo par le relais (MP4/fichiers directs, HLS réécrit), titre et affiche, **sous-titres en piste
  WebVTT** ; commandes pause, avance, arrêt, volume ; reprise à la position de Stremio ; erreur de format signalée.
- Relais : CORS complet + réponse aux requêtes OPTIONS ; sous-titres servis en WebVTT (`subtitles.vtt`).
- DLNA inchangé. Vérifié sur émulateur (démarrage, DLNA, WebVTT, CORS) ; l'émulateur ne voit pas les appareils Cast.

**À vérifier sur la vraie télé** : l'entrée Cast de la Philips apparaît ; la vidéo Stremio et ses sous-titres
s'affichent dans le lecteur Cast ; avance ; arrêt.

## 2026-11-25 (nuit) — Cast automatique, album photo, accueil, reprise après sous-titres
**Constats** : l'essai Cast n'a rien changé car Universal TV Cast a réutilisé l'entrée DLNA mémorisée (aucune connexion Cast
dans le journal). Changer de sous-titres repartait à 0 (déplacement demandé trop tôt, refusé en silence). Vidéos
du téléphone : fonctionnent sur émulateur ; sur Xiaomi, sélecteur MIUI ou vidéos HEVC probablement en cause.

**Fait**
- Une seule entrée par télé : Cast + DLNA d'une même adresse fusionnés, **Cast choisi d'office**, DLNA en secours
  automatique (échec de connexion ou format refusé, au même endroit). Journal `CastorCast`.
- Reprise fiable après changement de sous-titres (attendre la lecture, puis se placer, 3 essais). Vérifié : 1:55.
- Fichiers du téléphone : sélecteur photos/vidéos d'Android ; ouverture en 3 méthodes de secours.
- **Album photo** : sélection multiple, photos préparées (1920 px, orientation, HEIC→JPEG), envoi Cast/DLNA,
  précédente/suivante, diaporama 6 s, vignettes. Vérifié sur émulateur + fausse télé.
- Accueil : grille de 4 tuiles (Sites web, Vidéos, Photos, Lien), carrousel « Reprendre » avec affiches,
  favoris toujours visibles (explication si vide), lien « Parcourir les fichiers ».

## 2026-11-25 (nuit) — Sous-titres intégrés au MP4 pour les télés DLNA
**Fait** : `proxy/Mp4Subtitler.kt` ajoute une piste de texte tx3g (mov_text) à un MP4 **sans le recopier ni le
réencoder** : l'index moov est lu une fois, réécrit (piste en plus, stco→co64 décalés), et la télé reçoit un fichier
virtuel (morceaux de l'original + index et sous-titres en mémoire), plages d'octets comprises. MP4 classiques
(moov au début ou à la fin) ; fragmentés refusés → envoi habituel. Utilisé pour les télés DLNA quand des sous-titres
sont choisis et que la vidéo est un MP4 (réglage « Sous-titres intégrés », activé par défaut).
**Vérifié** : test unitaire avec ffmpeg (moov début et fin : 3 pistes, sous-titres relus à l'identique, décodage sans
erreur) ; émulateur + fausse télé avec Breaking Bad et sous-titres français réels : fichier servi valide, lecture par
plages identique au fichier complet ; **GStreamer (le moteur de la Philips) voit la piste « subtitles : Timed Text, fr »**.
**À vérifier** : affichage sur la vraie Philips.

## 2026-11-25 (nuit) — Navigateur
**Fait**
- Bloqueur renforcé : régies de pub vidéo (IMA SDK de Google, FreeWheel, SpotX, Teads…) et motifs d'adresses
  (/pagead/, /pubads, /vast…). Les pubs ne sont plus proposées comme « vidéos de la page ».
- HLS : une liste principale masque ses variantes ; affichage « Auto · 5 qualités · 1080p ».
- Barre d'adresse : la toucher sélectionne l'adresse, taper la remplace (avant, le texte s'ajoutait à l'ancienne
  adresse — défaut révélé par les tests).
- Testé : Internet Archive (MP4 repéré et lu par la fausse télé via le relais), démo hls.js (HLS repéré et
  regroupé). YouTube : pubs servies par ses propres serveurs, non filtrables sans casser la vidéo (et ses
  vidéos ne sont pas « castables » depuis une page web : flux protégés).
- Aide mise à jour (sous-titres automatiques / Cast / intégrés ; vidéos HEVC du téléphone).

**À tester par le testeur (télé allumée)**
1. Universal TV Cast choisit Cast d'office pour la Philips : le lecteur de la télé doit changer ; sous-titres affichés ?
2. Si Cast refuse la vidéo, bascule automatique en DLNA, avec **sous-titres intégrés** au MP4 : affichés ?
3. Changer de sous-titres en cours de lecture : reprise au même endroit.
4. Album photo et diaporama.
5. Vidéos du téléphone (nouveau sélecteur) ; si échec, regarder `CastorProxy` (méthode d'ouverture, format).
6. Navigateur : sélection de l'adresse au toucher, regroupement des qualités, moins de pubs.

**Idée en attente** : parcourir les serveurs du réseau (NAS, Plex, Jellyfin en DLNA) — fonction de LocalCast et
BubbleUPnP, demandée par une minorité ; faisable car Universal TV Cast parle déjà UPnP.

## 2026-11-25 — Nouveau nom « Universal TV Cast », licence GPL-3.0
**Fait**
- Nom public **Universal TV Cast** (référencement) : nom de l'appli, tous les textes des 7 langues, aide,
  notification, e-mail de signalement, `dc:creator` et en-têtes réseau, README, docs, journal. Inchangés car
  invisibles : `applicationId` `studio.rollando.castor`, packages Kotlin, dossier, étiquettes du journal
  (`CastorProxy`…).
- En-tête : nom en deux étages (« UNIVERSAL » en petites capitales ambrées au-dessus de « TV Cast »), lu
  « Universal TV Cast » par TalkBack ; le bouton « Choisir une télé » garde sa place. Vérifié sur émulateur.
- Dépôt `guillaumerollando/universal-tv-cast`. Licence **GPL-3.0** : fichier `LICENSE` (texte officiel) et
  section Licence du README.
- Données personnelles retirées des fichiers suivis : IP du réseau local, chemins personnels (fausse télé :
  `ADB` lu dans l'environnement ; test MP4 : dossier `EMB_DIR`), nom de la pièce, prénom du testeur.
  **Attention** : l'historique git contient encore ces éléments dans les anciens commits (IP locale de la télé
  et du téléphone, chemin `/home/…`). Rien de secret, mais à savoir avant de rendre le dépôt public.
- Lint : 16 erreurs corrigées (vérification d'API pour les photos, type MIME en minuscules pour les listes
  HLS, BOM écrits en `﻿`, `app_name` non traduisible, faux positif `dispatchKeyEvent`). Lint passe.
- Tests : 15/15. APK release 3,1 Mo.

**Reste à tester sur la télé** : Cast choisi d'office avec sous-titres, sous-titres intégrés en DLNA, reprise
après changement de sous-titres, photos, vidéos du téléphone.

## 2026-11-25 (après-midi) — Retours du premier vrai essai : finitions
**Retour du testeur** : « bluffant », marche du premier coup avec Stremio, sous-titres FR/EN, reprise à la bonne
minute. À reprendre : sous-titres décalés, photos lentes (1-2 s), retour sur HDMI 1 à la fin d'une vidéo ou du
diaporama, aide trop « texte ».

**Fait**
- **Décalage des sous-titres** : − / + par pas de 0,5 s (± 60 s), remise à 0. Les appuis rapprochés sont
  regroupés (1,3 s) : la télé ne recharge qu'une fois, à la seconde près (position exacte lue sur le lecteur Cast).
  Marche en Cast (WebVTT) et en DLNA (externe ou intégré au MP4). Test unitaire du décalage.
- **Écran d'attente sur la télé** (image 1920 × 1080 aux couleurs de l'appli, dessinée sur le téléphone, texte
  traduit) au lieu de laisser la télé repartir sur HDMI : à la fin d'une vidéo (Cast : fin signalée tout de suite
  par le lecteur ; DLNA : arrêt près de la fin), et sur le bouton Arrêter (vidéo ou album). « Se déconnecter »
  reste le moyen de libérer la télé. Vérifié sur la fausse télé : fin → écran d'attente, Arrêter → écran d'attente,
  plus aucun « Stop ».
- **Photos plus rapides** : les photos voisines (suivante, précédente, celle d'après) sont préparées pendant
  l'affichage ; le délai restant est celui de la télé. (Idée d'un flux vidéo continu écartée : une télé met 2 à 5 s
  à démarrer un flux en direct, plus lent qu'une photo, et ça coûte en batterie.)
- **Album photos + vidéos** : la tuile « Album » prend photos et vidéos ; une vidéo est lue jusqu'au bout puis
  l'album passe à la suite (diaporama ou non), barre d'avancement et lecture/pause, pastille ▶ sur les vignettes,
  état du diaporama écrit sous les boutons. Vérifié : photo → photo (6 s) → vidéo 25 s → photo → boucle.
- **Sous-titres repliés** : une ligne « Sous-titres · Français » qui se déplie au toucher.
- **Aide** : plus aucun nom d'appli tierce. Le panneau s'ouvre en grand (déplier une réponse ne le fait plus
  redescendre). Chaque problème montre l'état réel et les bons boutons : Wi-Fi et adresse, télés trouvées,
  relancer la recherche, ajouter par IP ; mise en veille de notre appli et de l'appli vidéo avec bouton vers leurs
  réglages ; vidéo en cours (format, Cast ou DLNA), renvoyer, essayer en DLNA, flux continu ; type de télé et
  sous-titres disponibles, réglage « sous-titres intégrés » ; se déconnecter.
- Fausse télé : simule maintenant la fin d'une vidéo.
- Tests : 16/16, lint propre.

**À vérifier sur la vraie télé (Cast)** : écran d'attente à la fin d'une vidéo et sur Arrêter (le lecteur Cast de
Titan OS reste-t-il ouvert ?) ; vitesse des photos ; décalage des sous-titres.
**Plus tard** : listes IPTV (M3U) — un lien de chaîne passe déjà par « Coller un lien ».

## 2026-11-25 (soir) — Diaporama en flux vidéo, pause pendant le réglage des sous-titres
**Retour du testeur** : à chaque photo, la télé met environ 2 s d'écran noir, comme si elle changeait de fichier.
Il propose d'envoyer le diaporama comme un flux vidéo continu. Le sens du décalage des sous-titres n'est pas
clair (il s'est trompé). Il veut aussi que la vidéo se mette en pause pendant le réglage des sous-titres, car
régler pendant la lecture puis mettre pause fait beaucoup d'actions d'un coup.

**Fait**
- **Diaporama fluide** (réglage, activé par défaut) : le téléphone dessine la photo 25 fois par seconde dans
  l'encodeur H.264 matériel (1920 × 1080, 6 Mb/s, une image clé par seconde). Le passage d'une photo à l'autre se
  fait par un fondu de 0,45 s, puis le flux est mis en MPEG-TS par un multiplexeur maison (`TsMuxer`, PAT/PMT,
  PTS/PCR). La télé ouvre son lecteur une seule fois par album :
  - Cast : HLS en direct, segments d'une seconde, 4 en ligne ;
  - DLNA : MPEG-TS continu envoyé par blocs (`video/mpeg`).
  Changer de photo ne demande plus rien à la télé. Si la télé refuse le flux (erreur au chargement, ou erreur
  Cast dans les 7 s), l'appli revient toute seule aux photos une par une. Les vidéos de l'album se lisent
  toujours en direct ; le flux reprend sur la photo suivante. L'écran d'attente et l'arrêt coupent le flux.
  Les photos sont gardées en 16 bits pour ménager la mémoire.
  Vérifié :
  - fausse télé DLNA : le flux est lu ;
  - ffprobe : H.264 1920 × 1080 ;
  - ffmpeg : flux continu et HLS décodés, segments de 25 images sans erreur, bande d'images photo 1 → photo 2 ;
  - test unitaire : aller-retour du multiplexeur pour des tailles d'image de 1 à 70 000 octets.
  Une erreur de décodage isolée est apparue au moment d'un fondu, avec l'encodeur logiciel de l'émulateur ;
  à surveiller avec l'encodeur matériel du téléphone.
- **Sous-titres** : phrase claire (« Les sous-titres arrivent avant la voix ? Appuie sur +. Après la voix ?
  Appuie sur −. ») sur toute la largeur.
- **Pause pendant le réglage** : déplier les sous-titres met d'abord la vidéo en pause. Les changements (piste,
  décalage) rechargent au même endroit en restant en pause (Cast : chargement sans lecture automatique ;
  DLNA : pause après la reprise). Replier relance la lecture, si c'est l'appli qui l'avait mise en pause.
  Vérifié sur la fausse télé : Pause → (+0,5 s) rechargement, déplacement à 7 s, Pause → repli → Play.
- Tests : 17/17, lint propre.

**À vérifier sur la vraie télé** :
- Cast : le lecteur accepte-t-il le HLS en direct sans piste son ?
- Délai entre l'appui et la photo affichée (le flux en direct a un peu de retard, mais plus d'écran noir).
- Batterie pendant un long diaporama.

## 2026-11-25 (soir, 2) — Diaporama en flux : moins bien sur la Philips, retour au mode photo par photo
**Retour du testeur** : avec le flux, l'album est plus lent qu'avant et pas fluide.
**Constats** (journal du téléphone et réseau, en lecture seule) :
- Le flux est passé par le **DLNA**. Le téléphone ne trouve **aucun appareil Google Cast**, alors que la télé
  s'annonce bien en Cast sur le réseau (réponse mDNS `_googlecast._tcp`, ports 8008/8009, `eureka_info` lisible).
  Les services Google publient une route, mais pas pour le lecteur standard de Google (`CC1AD845`) que
  l'appli demande. Le Cast de cette Philips ne semble donc pas proposer ce lecteur.
  Conséquence : chez le testeur, tout passe en DLNA, y compris les sous-titres (intégrés au MP4).
- Le lecteur DLNA de la Philips met beaucoup de vidéo en réserve avant d'afficher un flux en direct, d'où le
  retard. Sa liste de commandes (`avt.xml`) n'a pas `SetNextAVTransportURI` : impossible de lui faire préparer
  la photo suivante à l'avance.

**Fait**
- « Diaporama fluide » est désactivé par défaut et marqué expérimental. On revient au mode photo par photo, et
  on change de photo par une seule commande quand la télé l'accepte (avant : pause puis attente).
- Tests 17/17, lint propre.
**Piste** : le noir entre deux photos vient de la télé en DLNA. On ne pourra l'enlever qu'avec un lecteur à
nous sur la télé : un récepteur Cast personnalisé (si le Cast de la Philips en accepte un) ou une appli Titan OS.
**Décision** (testeur, 25/11) : pas de partie côté télé. Pas d'accès aux stores Philips, et ce serait hors du
principe « Universal » (faire au mieux avec ce que chaque télé offre déjà). Le mode photo par photo suffit.

## 2026-11-25 (soir, 3) — Se déconnecter libère vraiment la télé
**Retour du testeur** : après « Se déconnecter », la télé garde l'écran d'attente. Il veut qu'elle revienne comme
avant. Il trouve le mode photo par photo d'avant satisfaisant (gardé par défaut).
**Fait** : « Se déconnecter » envoie maintenant « Stop » à la télé en DLNA (en Cast, la session est fermée) : la
télé quitte notre écran et revient à sa dernière source. L'écran d'attente affiche « by Rollando Studio ».
Tests 17/17, lint propre.

## 2026-11-25 (soir, 4) — Album : écran noir après une vidéo, appuis qui s'empilent
**Retour du testeur** : deux vidéos se sont bien enchaînées, puis écran noir à la place de la photo suivante ;
en changeant de photo, « tout a planté ».
**Journal du téléphone** :
- 14:10:12, photo après la vidéo : la télé a fait `HEAD` sans jamais `GET`. Elle n'a pas lu la photo : son lecteur
  se rouvrait (fin de vidéo) et la commande Play s'est perdue.
- 14:10:28, photo suivante : la télé n'a pas répondu à `SetAVTransportURI`. L'appli a attendu 25 s, délai prévu
  pour les vidéos, et les appuis suivants se sont empilés derrière.
**Fait**
- Photo en DLNA : commandes à délai court (7 s), et vérification que la télé télécharge vraiment la photo
  (`GET` reçu par le relais). Sinon, nouvel envoi au bout de 4 s, une fois.
- Appuis rapprochés (suivante, précédente, vignettes) regroupés : le téléphone affiche tout de suite, la télé ne
  reçoit que le dernier choix.
- Fausse télé : `FAKE_REOPEN=1` perd la première commande Play après une fin de vidéo, comme la Philips.
  Vérifié : photo renvoyée et affichée ; 5 appuis rapides → 2 commandes au lieu de 5.
- Tests 17/17, lint propre.

## 2026-11-25 (soir, 5) — Pourquoi Twitch caste sur la Philips et pas nous
Essai demandé par le testeur, sur son téléphone : un live Twitch casté vers la télé.
- Twitch lance **son propre lecteur Cast**, `B3DCF968` « Twitch Chromecast Player » (journal des services
  Google : `launchApplicationWithOptions: B3DCF968`).
- Question posée à la télé en Cast v2, en lecture seule (`GET_APP_AVAILABILITY` sur le port 8009, rien n'est
  lancé) :
  - `B3DCF968` (Twitch) : `APP_AVAILABLE` ;
  - `CC1AD845` (lecteur standard de Google, celui de l'appli) : `APP_UNAVAILABLE` ;
  - deux autres identifiants testés : `APP_UNAVAILABLE`.
**Conclusion** : le Cast de Titan OS n'accepte qu'une liste d'applis partenaires (YouTube, Twitch…). Ni le
lecteur standard de Google ni un lecteur personnalisé ne seraient acceptés : sur cette télé, le DLNA est la
bonne voie, et l'appli la prend déjà d'office (aucune route Cast proposée). Il ne manque rien côté appli. Sur
les autres télés Cast (Chromecast, Google TV, Sony, TCL…), le lecteur standard est disponible et l'appli
l'utilise.

## 2026-11-25 (soir, 6) — Album : la diffusion s'arrêtait à la fin d'une vidéo
**Retour du testeur** : diaporama lancé sur une vidéo ; à la fin de la vidéo, la diffusion s'est arrêtée au lieu
de passer à la suite (l'appli, elle, est restée ouverte).
**Journal** : vidéo lue à 14:22:01, aucune « fin de lecture » ensuite. La fin n'était reconnue que si la télé
annonçait la durée de la vidéo (et la position atteinte) ; sinon l'appli croyait à un arrêt et coupait tout.
**Fait** : une vidéo est terminée dès que la télé s'arrête après l'avoir vraiment lue : toujours dans un album,
et pour une vidéo seule si sa durée est inconnue ou presque atteinte. Fausse télé : `FAKE_NODUR=1` (pas de
durée annoncée). Vérifié : vidéo → fin reconnue → photo, renvoyée une fois, affichée. Tests 17/17, lint propre.
**Précision du testeur** : c'est la télé qui a quitté la diffusion pour repartir sur HDMI, comme à chaque fin de
vidéo en DLNA sur la Philips.
**En plus** : en DLNA, quand la durée est connue, l'appli passe à la suite 2,5 s avant la fin : la télé
ne ferme pas son lecteur et ne repasse pas par HDMI. Sans durée connue, la télé passe par HDMI puis revient dès
que l'appli envoie la suite. Vérifié sur la fausse télé : passage à la photo à 24 s sur 25, sans « LECTEUR FERMÉ ».

## 2026-11-25 (soir, 7) — Sous-titres des animés ; pourquoi la déconnexion repart sur HDMI
**Retour du testeur** : sur un animé (« Yomi no Tsugai »), aucun sous-titre trouvé ; sur les films, impeccable.
Le journal du téléphone avait déjà effacé la séance : MIUI le remplit en 25 min environ.
**Cause** : les animés sont nommés « [Groupe] Titre - 05 (1080p) », sans SxxEyy. L'appli croyait à un film et
cherchait au mauvais endroit. Les sous-titres existent bien : `tt37532356:1:5` → 13 pistes, dont l'anglais.
**Fait** : reconnaissance des formats d'animés (« - 05 », « 2nd Season - 05 », « S2 - 03 », « Episode 7 », « 12v2 »,
numéros absolus « One Piece - 1120 »), sans confondre « Film - 2019 » ni les tirets d'un titre. Recherche de
secours : l'autre type (film/série), puis l'annuaire des animés Kitsu (titres japonais → IMDb). Journal clair
quand le titre est introuvable. Tests : 6 formats d'animés + 2 cas « pas un épisode ».

**Déconnexion → HDMI 1** : le « Stop » DLNA ferme le lecteur de la Philips, qui repart sur sa dernière source.
Les applis Cast partenaires (YouTube, Twitch) reviennent à l'accueil, parce que c'est la fermeture d'une appli
de la télé. Ce que la télé offre en lecture seule : l'API JointSpace v6.1 (ports 1925/1926) avec la touche
« Home », mais protégée par un appairage (`digest_auth_pairing` : code PIN affiché une fois sur la télé).
Toutes les commandes répondent 403 sans appairage. Rien n'a été envoyé à la télé.
**Décision** (testeur) : pas d'appairage par code PIN, trop lourd pour ce seul gain. Le retour sur HDMI après
« Se déconnecter » reste tel quel (comportement de la Philips en DLNA).

## 2026-11-25 (soir, 8) — Animé « Yomi no Tsugai » : pas d'épisode, pas de sous-titres ; pause trop tôt
**Journal** : fichier transmis par Stremio : `[Judas] Yomi no Tsugai - S01E01v2.mkv`.
- Le « v2 » collé à l'épisode cassait la lecture de « S01E01 ». L'appli l'a pris pour un film : pas de numéro
  d'épisode dans le titre, et la recherche de sous-titres a renvoyé 0 résultat (`tt37532356` en film).
- « 701 Transition not available » : Play envoyé pendant que la télé chargeait encore → erreur affichée.
- Ce MKV contenait ses propres sous-titres, que le testeur a choisis avec la télécommande. Les sous-titres de
  l'appli faisaient donc doublon (et la Philips ignore de toute façon les sous-titres externes en DLNA).
**Fait**
- « S01E01v2 » reconnu (test ajouté). Titre : « Daemons of the Shadow Realm S01E01 », sur la télé comme dans
  l'appli.
- Play : sur une erreur 7xx, on attend que la télé soit prête et on réessaie (3 fois).
- Pause : plus au dépliage des sous-titres, seulement au premier changement (piste, décalage, fichier).
  Replier relance la lecture.
- Télé DLNA + vidéo non MP4 : la ligne indique « Avec la télécommande » et une note explique que la vidéo a
  souvent ses propres sous-titres, à choisir dans le menu de la télé. Le décalage est masqué (sans effet).
- Tests 17/17, lint propre. Vérif émulateur de la pause interrompue : l'émulateur ne joignait plus la fausse
  télé (réseau interne de l'émulateur).
- Pause pour réglage : seulement si la vidéo joue (pas pendant le chargement, où la télé répond 701 — vu par le testeur en dépliant les sous-titres pendant le chargement).

## 2026-11-25 (soir, 9) — Épisode visible, sous-titres « déjà dans la vidéo », vrai lecteur dans les notifications
**Retours du testeur** : le numéro d'épisode apparaît sur la télé mais pas sur le téléphone (le logo de la série
remplace le titre). Le MKV de Stremio avait ses propres sous-titres, bien meilleurs et réglables sur la télé ;
le texte de l'appli était un pavé illisible. Il voudrait un vrai petit lecteur dans les notifications.
**Fait**
- Téléphone : « Saison 1 · Épisode 1 » sous le logo de la série (saison et épisode gardés dans `Media`).
- Repérage des sous-titres d'un MKV/WebM : lecture du premier 1,5 Mo (`MkvProbe` : élément Tracks, en ignorant sa
  mention dans l'index SeekHead). Si la vidéo en a, la ligne affiche « Déjà dans la vidéo (Français, Anglais) »
  avec une phrase : « Choisis-les avec la télécommande de la télé. ». L'appli n'en superpose pas d'autres. Le
  pavé est supprimé. Tests sur deux MKV fabriqués avec ffmpeg (avec et sans sous-titres).
- Notification = lecteur du système (`MediaSession` + `MediaStyle`) : image du film, titre, télé, lecture/pause,
  −10 s / +10 s, barre de progression, arrêt ; aussi sur l'écran verrouillé. Dans un album : photo précédente /
  suivante, et lecture/pause = diaporama. Vérifié sur émulateur : pause et +10 s depuis le lecteur système
  arrivent bien à la télé.
- Tests 20/20, lint propre.
- Vidéo avec ses propres sous-titres : plus de choix de piste ni d'ajout de fichier (les nôtres ne s'afficheraient pas par-dessus) ; seulement « Déjà dans la vidéo » et la phrase sur la télécommande (souhait du testeur).

## 2026-11-25 (soir, 10) — Finitions visuelles
**Retour du testeur** : lecteur des notifications « aussi bien que YouTube, voire mieux » (rendu HyperOS sur son
Xiaomi). À peaufiner : la liste des langues coupée (« Déjà dans la vidéo (Ann… ») et illisible même dépliée ; la
surbrillance du dépliage qui ne couvre pas toute la carte ; un en-tête plus moderne qu'un aplat noir.
**Fait**
- Ligne repliée : « Déjà dans la vidéo » seulement ; dépliée : les langues en entier (« Français, Anglais »),
  puis la phrase sur la télécommande.
- Le dépliage réagit sur toute la largeur de la carte, surbrillance comprise.
- Ambiance derrière la barre d'état et l'en-tête, façon YouTube : l'image du film très floutée sur l'écran
  Lecture, sinon un dégradé vert sombre ; fondu vers le fond, sans bord net, avec un fondu enchaîné quand la
  vidéo change. Couleurs du texte de l'en-tête corrigées (fond transparent).
- Vérifié sur émulateur : accueil, et un MKV nommé comme l'animé du testeur → « Daemons of the Shadow Realm »,
  « Saison 1 · Épisode 1 », sous-titres « Déjà dans la vidéo » (français, anglais). Tests 20/20, lint propre.

## 2026-11-25 (soir, 11) — Barre d'onglets « verre fumé »
Trois propositions montrées au testeur en sombre et en clair (A verre fumé, B fondu, C teinté). Choix : **A**.
La pilule est translucide (72 %), avec un liseré clair et un reflet. Les écrans défilent dessous et finissent
au-dessus (`LocalBottomInset`), sauf le navigateur. Les variantes B et C sont retirées du code.
Mode clair : le testeur ne le trouve pas beau ; recommandation : passer en sombre uniquement (identité ambre sur
noir, usage le soir devant la télé, un seul thème à soigner). En attente de sa décision.
**Décision** (testeur) : thème sombre uniquement. Le thème clair est supprimé ; les icônes des barres système
restent claires même si le téléphone est en mode clair (vérifié sur émulateur). Opacité de la barre portée à 84 %
pour que les noms des onglets restent lisibles au-dessus d'une affiche.

## 2026-11-25 (soir, 12) — Navigateur : la bonne vidéo, sa durée, l'en-tête qui se cache, les séries
**Retour du testeur** : sur un site de streaming pris au hasard, l'épisode (25 min) n'était pas proposé, seulement
3 vidéos de 12 s. Il voudrait voir la durée, un en-tête qui se cache en descendant, et de l'aide pour les séries
(changer d'épisode, savoir où on en est). Le journal du téléphone n'avait plus la séance.
**Causes probables** : seules les adresses en .mp4/.m3u8… étaient proposées (beaucoup de lecteurs servent sans
extension), et le script de repérage ne tournait que dans la page, pas dans le cadre du lecteur intégré.
**Fait**
- Adresse sans extension demandée « à partir de l'octet 0 » (ou qui ressemble à une vidéo) : on lit 1 Ko pour
  vérifier (#EXTM3U, ftyp MP4, MKV, type vidéo) avant de la proposer (60 vérifications max par site).
- Script de repérage injecté dans tous les cadres dès leur ouverture (`addDocumentStartJavaScript`).
- Durée : HLS (somme des segments, « Direct » sans fin), MP4 (boîte mvhd), lecteur de la page. Liste triée par
  durée. **Moins d'une minute : pas proposée du tout** (souhait du testeur). Sans nom de fichier, la vidéo prend
  le titre de la page.
- En-tête de l'appli et barre d'adresse cachés quand on descend dans la page, réaffichés en remontant.
- Séries : bouton « Épisode 13 → » quand l'adresse contient un numéro d'épisode (episode-12, ep-07-vostfr, ?ep=3,
  …/saison-1/5). Caster depuis un site retient la page : le favori de ce site affiche « · Ép. 12 » et y reprend.
  Les vidéos « Reprendre » venues d'un site rouvrent leur page (les liens de streaming expirent).
- Vérifié sur émulateur avec un faux site (lecteur dans un cadre d'un autre domaine, vidéo /get?id=… sans
  extension, pub de 12 s) : 1 vidéo, « 25 min », titre de la page, pub masquée, bouton Épisode 13, en-tête caché
  au défilement. Tests : 22 (dont les formes d'adresses d'épisodes), lint propre.
**Essai sur le vrai site du testeur (émulateur, nouvelle version)** : la page d'épisode sert la vidéo en HLS
par des adresses opaques « /v/<jeton> » (sans extension ni mot-clé, chargées par le lecteur sans « Range »).
Les 3 vidéos de 12 s vues par le testeur étaient des clips d'aperçu du site (« …/clips/…-1080.mp4 »).
- Ajout : vérification des adresses « jeton » (/x/<24+ caractères>), sauf /api/. Les morceaux d'un flux déjà
  trouvé (listes de variantes, fragments fMP4) et les fichiers de moins de 8 Mo ne sont pas proposés ; après
  4 réponses non vidéo, on cesse de vérifier ce préfixe.
- Résultat : une seule vidéo proposée, « Regarder maintenant : Black Clover Season 2 », HLS, « 23 min ». Le flux
  s'ouvre dans l'appli (23:50, pas de protection). Pas casté (pas de télé sur l'émulateur).

## 2026-11-25 (soir, 13) — otakubinge : « fichier non pris en charge », puis 403
**Journal du téléphone** : 1er essai lu par la télé puis refusé (« fichier non pris en charge ») ; 2e essai, le site
répond 403 sur le flux.
**Analyse (émulateur, PC)** :
- Le site sert l'image et le son **séparément** (deux listes HLS, morceaux MPEG-TS chiffrés AES-128). La liste
  choisie au 1er essai était le **son seul** (AAC, vérifié en déchiffrant un morceau) : la télé ne l'a pas lu.
- L'adresse principale de chaque épisode (`/w/<jeton>`, donnée par `/api/media/content/…`) renvoie 403 hors du
  lecteur du site (Cloudflare, session). Les listes `/v/<jeton>` ne se relisent pas : redemandées par l'appli,
  elles renvoient 403. **Ce site protège ses vidéos : seul son lecteur peut les lire.** Aucune appli de cast ne
  peut les relire.
**Fait**
- `HlsKind` : on lit le début du premier morceau (déchiffré si AES-128) et on regarde ses pistes (PMT). Une liste
  **son seul n'est plus jamais proposée** ; une image sans son est signalée « Image seule, sans le son ».
- `TsMerge` : quand un site sert image et son à part (sans protection), le relais les **fusionne** en un seul
  MPEG-TS (pistes renumérotées, PMT commune, entrelacement par horodatage). La liste du son est associée à l'image
  dans le navigateur ; dans ce cas on passe par le flux continu (DLNA). Test : MPEG-TS image + MPEG-TS son
  fabriqués avec ffmpeg → un flux à 2 pistes lu par ffprobe.
- Site qui refuse la vidéo à la télé (403/401) : message clair « Ce site protège ses vidéos… » au lieu d'un échec
  muet. Retrait des vérifications en double (pour ne pas consommer les jetons du lecteur du site).
- Tests 23/23, lint propre.

## 2026-11-25 (soir, 14) — Navigateur : plus d'en-tête d'appli, barre d'adresse fluide
**Retour du testeur** : la barre qui se rétracte est brutale (la page monte tout en haut puis redescend) ; il
propose de retirer l'en-tête « Universal TV Cast » de l'onglet Navigateur (la barre d'onglets suffit pour en sortir).
**Fait** : pas d'en-tête d'appli dans le Navigateur. La marge de la barre d'état reste fixe, et seule la barre
d'adresse glisse (260 ms, avec fondu) : plus de saut. Le clavier se ferme quand on valide une adresse, et le
fermer libère le champ (sinon la barre restait affichée). Vérifié sur émulateur (otakubinge) : en haut → on
descend, la barre disparaît → on remonte, elle revient. Tests 23/23, lint propre.

## 2026-11-25 (soir, 15) — Pause pendant le chargement, liste qui suivait l'ancienne page
**Retour du testeur** : sur otakubinge, ça marche (mieux que le lecteur du site), mais l'appli s'est « bloquée »
(il a dû la quitter) ; et après avoir changé d'animé, la liste proposait encore Black Clover.
**Journal** : `Dlna.pause` → « 701 Transition not available » à répétition (pause demandée pendant que la télé
chargeait), avec un message d'erreur à chaque appui.
**Fait**
- Pause pendant un chargement : on attend la télé (5 s) ; si elle charge encore, la pause est mise de côté,
  affichée tout de suite, et appliquée dès que la télé lit. Rappuyer l'annule. Play passe aussi par l'attente.
- La liste des vidéos se vide à chaque nouvelle page, y compris quand un site « une seule page » change d'adresse
  sans recharger (on ignore l'ancre et les paramètres de position ?t=…). Avant : seulement en changeant de site.
- Tests 23/23, lint propre.
- Titre des vidéos trouvées sur un site nettoyé (`PageTitle`) : sans le nom du site ni les accroches (« Regarder maintenant : Black Clover Season 2 · Otakubinge » → « Black Clover Season 2 »). Tests 24/24.

## 2026-11-25 (soir, 16) — Favoris = marque-pages de séries, logos, accueil du navigateur
**Demande du testeur** : favoris plus jolis (nom du site, logo) ; surtout, des favoris qui servent de
marque-pages pour suivre plusieurs séries (comme ses light novels : le favori avance là où il en est) ;
accueil et accueil du navigateur qui répondent vite à cet usage.
**Fait**
- Favori = marque-page : clé de série (adresse sans le numéro d'épisode : `Episodes.seriesKey`). Caster un épisode
  d'une série suivie, ou ouvrir un épisode plus loin, fait avancer le favori (adresse, n° d'épisode) et le remonte
  en tête. Plusieurs séries d'un même site sont suivies séparément. Étoile pleine sur tous les épisodes d'une
  série suivie. Titre du favori : la série seule (« Mon Anime – Épisode 12 » → « Mon Anime »).
- Logos des sites : donnés par le navigateur lui-même (`onReceivedIcon`), gardés sur le téléphone (aucun service
  extérieur). Sinon, première lettre sur une pastille.
- Cartes de favoris (logo, site, titre, « Ép. 13 » / « Reprendre » / « Ouvrir », ✕) : en premier sur l'accueil,
  et en tête de l'accueil du navigateur. Bouton maison dans la barre du navigateur pour y revenir.
- Barre d'adresse : le toucher plaçait le curseur au milieu et le texte tapé s'insérait dans l'ancienne adresse ;
  la sélection complète est refaite juste après le toucher. Plus d'« about:blank » affiché.
- Vérifié sur émulateur : favori otakubinge (logo) ; favori « Mon Anime » ép. 12 → bouton Épisode 13 → la carte
  affiche « Ép. 13 ». Tests 26/26 (clé de série, nom de série), lint propre.

## 2026-11-25 (soir, 17) — Favoris : site ≠ série, images, prévenir l'utilisateur
**Demande du testeur** : ne jamais transformer un favori de site en favori de série ; ne rien perdre en allant
sur l'accueil d'un site ; une iconographie par type, avec une image ; prévenir l'utilisateur de ce que l'appli
fait toute seule.
**Fait**
- Deux sortes de favoris : **site** (page d'accueil du site : `key` = domaine) — ne bouge jamais ; **série / film**
  (toute autre page). Seul un favori de série avance, et seulement vers un épisode de la **même** série (même
  clé) : aller sur l'accueil, une autre série ou un film ne touche à rien. Retrait de l'ancienne reprise par site.
- Image de la page (og:image / twitter:image / affiche du lecteur, lue par le script dans la page principale),
  gardée avec le favori et mise à jour quand il avance.
- Cartes : **série/film** = grande image, pastille « Ép. 13 » (signet) ou « Ouvrir », titre, logo + site ;
  **site** = grand logo, nom, étiquette « Site ». Séries d'abord, sites ensuite, sur l'accueil et l'accueil
  du navigateur.
- Messages (4,5 s, lus par TalkBack) : « « Mon Anime » suivie : le marque-page avancera tout seul à chaque épisode
  regardé », « Mon Anime : marque-page avancé à l'épisode 13 », « « X » ajouté aux favoris ».
- Vérifié sur émulateur (faux site sans lecteur : la vidéo intégrée faisait planter l'émulateur côté PC).
  Tests 26/26, lint propre.

## 2026-11-25 (soir, 18) — « Reprendre » par série, accueil des habitués

- « Reprendre » : une seule carte par série (adresse de la page sans le numéro d'épisode ; pour Stremio, nom de la série + saison), avec la pastille de l'épisode (« Ép. 5 », « S2 · Ép. 5 ») et l'image de la page, comme les favoris. Les anciennes listes sont regroupées à la lecture.
- Les séries en favori sont dans « Reprendre » (étoile) et y restent : le favori, c'est « reprendre plus tard ». La rangée de l'accueil ne garde que les sites (« Mes sites »).
- Appui long sur une carte (reprendre, favoris, sites) : menu « Garder ici (favori) » / « Retirer des favoris » / « Retirer de « Reprendre » » ; les croix disparaissent. Actions d'accessibilité équivalentes.
- Accueil : dès qu'il y a de l'historique ou des favoris, plus de grand bandeau ni de carte « Depuis une autre appli » ; « Reprendre » en premier, les quatre façons de caster en une rangée compacte. Le nouveau venu garde l'accueil complet.
- Vérifié sur l'émulateur avec des données d'exemple (3 épisodes → 1 carte, The Office S2E4/E5 → 1 carte, film, retrait, mise en favori).
- L'image de la page (celle des favoris) sert partout : en-tête « film » et fond flouté du lecteur, carte « Reprendre », notification et écran de la télé (Cast). Si elle arrive après le lancement, le lecteur et « Reprendre » la prennent au vol. « Reprendre » garde l'image large (fond) plutôt que l'affiche verticale.

## 2026-11-25 (soir, 19) — Retours sur « Reprendre » et « Mes sites »

- « Mes sites » propose aussi les sites déjà utilisés pour caster (pas seulement les favoris) ; appui long : « Garder ici (favori) » / « Ne plus proposer ». Les sites en favori ont une étoile et passent devant.
- « Reprendre » : seulement les épisodes (page de site avec numéro d'épisode) ou les vidéos des autres applis ; plus les pages d'accueil ou sans épisode, dont le titre ne voulait rien dire.
- Avancement noté toutes les 15 s (et la fin de lecture) : un film fini ou à moins de 5 min de la fin disparaît ; un épisode fini (≈ 8 % de la fin) propose l'épisode suivant (« Ép. 6 », adresse suivante).
- Cartes allégées : titre seul, sans le nom du site.
- « Tout voir → » à côté de « Reprendre » (dès 3 cartes) : grille de tout ce qui est à reprendre, retour par la flèche ou le geste retour.

## 2026-11-25 (soir, 20) — Sites compacts, partout

- Un favori posé sur une page sans numéro d'épisode (accueil d'un site, catalogue…) n'est plus une « série » : il va dans « Mes sites » (cas d'Otakubinge qui restait dans « Reprendre »). « Reprendre » ne montre que les séries à épisode.
- « Mes sites » en petites tuiles (logo + nom court), « Tout voir » au-delà de 4 ; sites où l'on a casté ou suivi une série ajoutés d'office.
- Accueil du navigateur : « Mes sites » en grille, puis les séries suivies.
- Barre d'avancement (fine, couleur d'accent) au bas de l'image des cartes « Reprendre » commencées et pas finies.
- Reprise au bon endroit : la carte (vidéo d'une autre appli) ou un nouveau cast depuis la même page d'épisode repart 5 s avant l'arrêt (s'il a dépassé 30 s). Même mécanisme que la reprise Stremio (DLNA : placement après le début de lecture ; flux continu : ?start=).
- Sites dont l'adresse ne contient pas le numéro d'épisode (un identifiant par vidéo, ex. /watch/a8Kz93) : l'épisode est lu dans le titre de la page (« Frieren – Épisode 8 »), et la série regroupée par site + nom. Une page sans épisode (film) reste dans « Reprendre », sauf l'accueil d'un site et les vidéos de moins de 10 min. Tests PageTitle.episode.
- Favori posé sur un épisode d'un site sans numéro dans l'adresse : reconnu comme série (épisode lu dans le titre), rangé dans « Reprendre » et fusionné avec la carte de la série (même nom sur le même site) au lieu de « Mes sites ». Seuls les sites et leurs pages d'accueil restent dans « Mes sites ». « Retirer de Reprendre » retire aussi ce favori.

## 2026-11-25 (soir, 21) — Navigateur : plus d'écran noir muet

- Retour de Guillaume : un site restait tout noir, sans barre d'adresse (capture). Journaux sans indice sur le site.
- Erreurs de chargement de la page principale (pas d'Internet, site introuvable, trop lent, certificat invalide — jamais de passe-droit SSL) : écran clair avec « Réessayer », « Ouvrir dans le navigateur du téléphone », « Retour à l'accueil du navigateur ».
- Page chargée mais vide (ni texte, ni image, ni lecteur après 4 s, ou en revenant sur l'onglet) : « La page reste vide » + « Réessayer sans bloqueur de pubs » (pour ce site, le temps de la visite) et ouverture dans le navigateur du téléphone ; code HTTP affiché s'il y en a un.
- La barre d'adresse est toujours visible en cas de problème et en revenant sur l'onglet Navigateur.
- Vérifié sur l'émulateur : page noire servie par le PC, domaine inexistant.
- kool.to (bloqué par le fournisseur d'accès : faux certificat « localhost » en HTTPS) reproduit sur l'émulateur. Cause de l'écran noir *complet* : la vue web en échec se dessinait par-dessus la barre d'adresse. Elle est maintenant masquée (et coupée à ses limites) tant qu'un problème est affiché ; la barre montre l'adresse demandée ; l'écran « Connexion non sécurisée » ajoute que c'est souvent le fournisseur d'accès qui bloque le site.

## 2026-11-25 (soir, 22) — Réglages : poignée et signature du studio

- Les panneaux du bas (réglages, télés, aide) s'arrêtent sous la barre d'état : la poignée ne passe plus derrière la caméra quand on les remonte tout en haut.
- Bas des réglages : carte « Fait avec soin par » + vrai logo Rollando Studio (vitrine/logo, version sur fond sombre, PNG 900 px) + « Découvrir nos autres applis » ; toute la carte ouvre rollandostudio.com. « Fait avec soin par Rollando Studio » retiré du texte « À propos » (doublon). « Qualité en guise de promo. »
- Écran d'attente de la télé : signature « by » + logo du studio, petite (logo 180 px sur 1920) et semi-transparente, en bas au centre. Rendu jugé sur une maquette à l'échelle (pas de télé joignable depuis l'émulateur).

## 2026-11-25 (soir, 23) — Regarder sur le téléphone

- « Regarder sur le téléphone » (onglet Lecture) : lecteur plein écran Media3/ExoPlayer 1.6.1 (+0,8 Mo). Même vidéo que pour la télé : en-têtes du site (Referer, User-Agent de la WebView), son séparé fusionné (MergingMediaSource), HLS chiffré AES, sous-titres choisis dans l'appli avec leur décalage (SRT), sinon pistes intégrées dans la langue du téléphone. Paysage/portrait selon la vidéo, plein écran, ±10 s.
- Bascule : la télé se met en pause et le téléphone reprend au même endroit ; « Envoyer sur la télé » renvoie la vidéo à l'endroit atteint (sans télé choisie : recherche + « Choisis une télé »). L'avancement (toutes les 15 s, à la sortie, à la fin) nourrit « Reprendre ».
- Barre d'adresse touchée : boutons Copier le lien / Partager (à la place de l'étoile et du rechargement).
- Correctif ancien : une adresse générique (« index.m3u8 »…) ou un direct déclenchait une recherche de sous-titres qui trouvait un film « Index » (sous-titres anglais appliqués à Arte en direct). Plus de recherche dans ces cas, et titre « Direct » / « Vidéo » au lieu du nom de fichier.
- Vérifié sur l'émulateur avec le direct officiel d'Arte (liste Free-TV/IPTV) : lecture, bascule retour à 29:28.
- IPTV légales pour tester plus tard : github.com/Free-TV/IPTV (chaînes gratuites, flux officiels : Arte, TV5Monde, franceinfo…).
- Retour de Guillaume : passer sur le téléphone pendant que la télé démarre laissait les deux lire en même temps, à des endroits différents (la pause n'était envoyée que si la télé jouait déjà). Maintenant une seule lecture à la fois : la télé s'arrête sur l'écran d'attente quel que soit son état (chargement, lecture, pause) et un cast en attente est annulé. Vérifié avec la fausse télé : écran d'attente envoyé au toucher, puis « Envoyer sur la télé » → vidéo reprise à 32 s.
- Trouvés pendant ce test : « film.mp4 » identifié comme un vrai film (affiche et logo d'un film d'horreur) → noms génériques élargis (film, movie, episode, sample, test, trailer…). Carte « Garde Universal TV Cast actif » : le bouton « Ne plus afficher » écrasé une lettre par ligne sur écran étroit → boutons l'un sous l'autre.

## 2026-11-25 (soir, 24) — Le direct, traité comme du direct

- Retours de Guillaume : sur le téléphone, le direct d'Arte partait n'importe où dans la fenêtre de 30 min (on y reprenait la position de la télé) ; pause / retour au direct pas clairs ; dans « Reprendre », la chaîne apparaissait en « A », sans nom ni distinction d'un programme.
- Direct reconnu (liste HLS sans fin) : `CastState.live`. Onglet Lecture : badge « EN DIRECT » à la place de la barre de temps, ±10 s désactivés ; en pause, « En pause · Lecture reprend au direct » et Lecture renvoie le flux (télé au direct, pas là où l'image s'était figée).
- Téléphone : un direct démarre au direct ; badge rouge « EN DIRECT », qui devient « Revenir au direct » en pause ou quand on a pris du retard (au-delà de la cible du lecteur + 15 s) et y ramène. Pas d'avancement noté pour un direct ; retour vers la télé au direct.
- Chaînes : rangée « Chaînes » sur l'accueil (plus dans « Reprendre ») ; nom reconnu (Arte, France 24, TV5Monde, franceinfo, BFMTV… ~35 chaînes, avec leur couleur), sinon titre, sinon site ; tuile à la couleur de la chaîne + « ● En direct » ; appui long : Renommer (nom gardé) / Retirer la chaîne. Titre du lecteur : « Arte » au lieu de « Direct ».
- Vérifié sur l'émulateur avec la fausse télé et le direct officiel d'Arte : pause → Pause, lecture → flux renvoyé ; téléphone au direct, badge rouge → « Revenir au direct » après pause ; rangée Chaînes, renommer.
- Téléphone, direct : plus de « 29:22 · 30:00 » (fenêtre du flux, sans sens) ; le retard s'affiche dans le badge : « −1:24 · Revenir au direct ». Vérifié sur l'émulateur.

## 2026-11-25 (soir, 25) — Direct sur la télé, version propre

- Retour de Guillaume : depuis la version précédente, Lecture après une pause renvoyait au direct (moins fluide qu'avant), ±10 s désactivés, pas de retard affiché, « index.m3u8 » comme titre.
- Pause → Lecture : simple Play, la télé reprend là où elle s'était figée (comme avant) ; le retard pris s'ajoute (« −0:10 »).
- ±10 s actifs sur un direct (appli et notification) en flux continu : le flux est renvoyé avec le retard voulu (`/ts/…?start=N` = N secondes de retard ; le relais remonte d'autant de morceaux dans ce que garde la liste), dans la limite de la fenêtre du flux moins 30 s. +10 s seulement si on est en retard.
- Badge : rouge « EN DIRECT » au direct, sinon « −m:ss » + bouton « Revenir au direct ». Le téléphone transmet son retard en renvoyant vers la télé.
- En-tête de l'onglet Lecture pour un direct : à la couleur de la chaîne, son nom en grand, l'état, et une ligne lue dans le flux lui-même (liste maître : définition, images/s, codec, langues audio et sous-titres s'il y en a plusieurs) — « 720p · 25 i/s · H.264 » pour Arte. Même ligne sous le titre des autres vidéos HLS.
- Titre d'un direct ouvert par son lien : nom de la chaîne reconnue (sinon « Direct »), aussi depuis « Coller un lien ».
- Vérifié avec la fausse télé et le direct d'Arte : Pause puis Play (pas de renvoi), −0:10 affiché, −10 s → start=20, Revenir au direct → start=0 et badge rouge.
- Retiré à la demande de Guillaume : la ligne d'infos techniques du flux (720p · 25 i/s · H.264…), qu'on ne peut pas changer et qui encombre (« il met son lien, il envoie, ça marche »). Code de lecture de ces infos supprimé aussi.
- Chaînes légales vérifiées (liste + morceaux vidéo téléchargés depuis la France, 25/11) pour ses tests : Arte, TV5Monde Info, TV5Monde FBS, ICI RDI, ICI Montréal, Savoir Média, TV Monaco, MonacoInfo, BX1. Écartées : rediffusions sur IP brutes (France 3, Gulli…), CGTN, RTL, TVM3 (pas de vidéo).

## 2026-11-25 (soir, 26) — Notification et direct arrêté par la télé

- Retour de Guillaume : plus moyen de lancer sur la télé (« tourne dans le vide »). Journaux du téléphone : la télé demande le flux continu, puis ~3 s après l'appli bascule sur l'écran d'attente (fin de vidéo détectée : un direct n'a pas de durée, donc tout arrêt après lecture = « fin ») ; les essais suivants : 716 Invalid CurrentURI. Chaîne en cause non identifiée dans les journaux ; pas reproduit avec la fausse télé (TV5Monde et Arte passent). Essai sur la vraie télé à faire avec son accord.
- Défense : un direct arrêté par la télé est renvoyé une fois (même retard) ; s'il est encore arrêté, message clair « La télé a arrêté ce direct. Réessaie, ou regarde-le sur le téléphone. » au lieu de l'écran d'attente silencieux.
- Notification (capture de Guillaume) : double logo (icône de l'appli en grand + icône de diffusion) et fond bleu au hasard. Sans affiche, image générée à la couleur de la chaîne (connue, sinon tirée du titre) avec son nom → fond orange pour Arte, plus de double logo. Direct : position inconnue → plus de « 00:00 … 00:00 ».
- Essai sur la vraie télé (avec l'accord de Guillaume), Arte : la Philips demande le flux, le lâche au bout de 5 s sans jamais lire (appli : « Arrêté ») ; relancé à la main une minute plus tard → lecture immédiate. Flux du relais capturé depuis le PC : identique octet pour octet aux morceaux d'Arte (H.264 High 720p + AAC, image clé en tête) → pas un défaut du relais. Interrogation de la télé (GetTransportInfo, lecture seule) : PLAYING sur /ts/r1 après la relance.
- Cause : la Philips rate parfois le premier envoi (vu en quittant l'écran d'attente). Correctif : si la télé n'a jamais lu et est arrêtée après le délai de grâce (12 s), la vidéo est renvoyée une fois, à la même position (vidéo ou direct). Fausse télé : option FAKE_DROPFIRST=1 qui reproduit ça ; vérifié (abandon à 21:27:02, renvoi à 21:27:14, lecture).
- Chaînes connues : de ~35 à ~150 (TNT, jeunesse, musique, sport, Belgique, Suisse, Québec, Luxembourg, Monaco, Afrique francophone, info internationale), dans `data/Channels.kt`. Reconnaissance sans accents, « France 2 » / « france-2 » / « france2 » (mots collés deux ou trois à la suite), « Canal+ ». Mots-clés trop courants resserrés (histoiretv, museumtv, tracetv…). Noms et couleurs utilisés seulement pour un direct (notification comprise). ChannelsTest (adresses réelles des flux testés, titres, faux positifs).
- Public international (demande de Guillaume) : chaînes du monde ajoutées (Royaume-Uni, Irlande, États-Unis, Allemagne, Autriche, Espagne, Italie, Portugal, Brésil, Pays-Bas, nordiques, Europe de l'Est, Grèce, Turquie, monde arabe, Asie, Océanie, Amérique latine, Afrique, info/sport internationaux). Mots-clés ambigus resserrés (nos, hr, tn, welt, record, history…) ; noms précis avant les généraux (ABC News avant ABC). Tests élargis (BBC One, Das Erste, Rai News 24, Antena 3, NHK World, CNN en Español… et faux positifs).

## 2026-11-25 (nuit) — Listes de chaînes (IPTV)
- Import d'une liste M3U par adresse (y compris collée dans « Lien ») ou par fichier ; Free-TV proposée pour essayer.
- Écran « Listes de chaînes » : recherche sans accents, filtres par groupe (pays du téléphone d'abord), logos.
- Les liens YouTube/Twitch des listes sont écartés ; User-Agent/Referer de la liste repris.
- Une chaîne regardée apparaît dans « Chaînes » avec son logo. Listes en ligne remises à jour une fois par jour.

## 2026-11-25 (nuit, 2) — Barre d'onglets floutée, barre de lecture du direct
- Barre d'onglets : flou de ce qui défile dessous (Haze 1.6.4), teinte vert fumé ; teinte presque opaque avant Android 12.
- Direct : la même barre que les vidéos, en rouge. Pleine au direct ; on peut la tirer pour remonter dans la fenêtre du flux
  (Castor.seekLive → castAt(retard)). Badge EN DIRECT / −m:ss et « Revenir au direct » dessous.
- Un direct n'est jamais considéré comme fini d'après la durée annoncée par la télé (la fausse télé en annonçait une).

## 2026-11-25 (nuit, 3) — Logos des chaînes, bien intégrés
- Un seul visuel de chaîne (ui/ChannelArt.kt) pour l'accueil, les listes, l'écran de lecture et la notification.
- Logo : celui fourni, sinon celui de la même chaîne (même flux, sinon même nom) dans une liste importée. Aucune autre source.
- Fond : la couleur qui domine sur le bord du logo (logo « en carré » prolongé), marges transparentes retirées ;
  logo détouré : couleur de la chaîne si elle contraste, sinon fond neutre clair ou sombre.

## 2026-11-25 (nuit, 4) — La télé ne se relance plus toute seule
- Rouverte depuis les applis récentes, l'appli recevait de nouveau le lien d'origine (Stremio, partage…) et le relançait
  sur la télé : on ignore désormais un lien marqué FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY. Vérifié sur l'émulateur (fausse télé).
- Envoi en attente d'une télé (aucune trouvée au moment de l'envoi) : valable 2 minutes seulement, au lieu de partir dès que
  la télé réapparaît, même des heures plus tard. Pareil pour les photos.

## 2026-11-25 (nuit, 5) — Source fermée, bouton Annuler
- Journal du téléphone : film Stremio repris à 2773 s alors que Stremio était fermé (127.0.0.1:11470 refusé) → la télé
  tentait, échouait, on renvoyait, sans erreur. Désormais, vidéo servie par une appli du téléphone : on vérifie qu'elle
  répond avant d'envoyer ; sinon « Stremio ne répond plus : l'appli a sans doute été fermée… », rien n'est envoyé.
- Chargement / envoi : les boutons de lecture (inutiles) sont remplacés par « Annuler ». L'écran revient tout de suite à
  l'arrêt ; la commande en cours est annulée, la télé passe ensuite sur l'écran d'attente. Vérifié sur l'émulateur.

## 2026-11-25 (nuit, 6) — Contrôle du direct, chaînes récentes
- Cause des soucis du direct sur la vraie télé : beaucoup de chaînes ne gardent que 30 s à 1 min en ligne. En pause, le
  relais ne téléchargeait plus ; à la reprise, les morceaux suivants avaient disparu → saut près du direct, retard
  recalculé à 0 (barre pleine, pas de « −x », pas de « Revenir au direct » en lecture).
- proxy/LiveBuffer.kt : le téléphone enregistre le direct en continu dans son cache (45 min / 1 Go max, effacé à l'arrêt),
  la télé lit à son rythme. Retard réel et plage disponible remontés à l'appli chaque seconde (journal « direct : … »).
  Test émulateur (Africa 24 English, fenêtre de 3 morceaux) : pause 60 s → reprise à la suite, retard 76 s.
- Barre du direct : déplaçable dès qu'il y a de quoi remonter ; sinon pas de barre. « Revenir au direct » dès 8 s de
  retard, en lecture comme en pause.
- Listes de chaînes : « Regardées récemment » en tête (sans recherche ni filtre). Historique porté à 60 éléments.

## 2026-11-25 (nuit, 7) — Mosaïque de chaînes, masquer
- Listes de chaînes en mosaïque de logos (4 colonnes sur téléphone), nom dessous, sans catégorie.
- Appui long : « Masquer cette chaîne » (lien mort…), avec « Annuler » quelques secondes ; « Réafficher les chaînes
  masquées (N) » à côté du nombre de chaînes. Sur une récente : « Retirer des récentes » (elle revient si on la regarde).

## 2026-11-25 (nuit, 8) — Source qui refuse : on s'arrête
- Journal du téléphone : une chaîne répondait 403 ; la télé échouait, l'appli renvoyait automatiquement (allers-retours).
- Le relais signale désormais tout refus net de la source (401, 403, 404, 410) quand la télé demande la vidéo :
  l'appli arrête (écran d'attente), sans renvoi, et l'explique. Pour une chaîne : « Cette chaîne ne répond pas
  (erreur 403) : lien mort ou réservée à son pays. Appui long dans la liste pour la masquer. » Vérifié sur l'émulateur
  (faux site qui passe en 403).

## 2026-11-25 (nuit, 9) — Vérifier la source avant d'envoyer
- castAt : avant tout envoi à la télé, petite demande à la source (début du fichier, ou un morceau du flux HLS :
  le dernier pour un direct). Refus net (401/403/404/410/451) ou serveur injoignable → rien n'est envoyé, message
  (« La vidéo ne répond pas : … hors ligne », refus avec code, appli source fermée). Source lente (> 8 s) : on envoie
  quand même, comme avant. Vérification gardée 60 s (déplacements dans la vidéo sans délai).
- Émulateur (fausse télé) : injoignable 0 envoi + message ; 403 0 envoi + message ; lente → envoyée ; Arte 1 envoi, lecture.

## 2026-11-25 (nuit, 10) — Zapper depuis l'écran de lecture
- Direct : plus de carte « Sous-titres » ni de « Mode de lecture » (ce dernier retiré de l'écran de lecture partout ;
  il reste dans les Réglages). À la place, « Zapper » : chaînes proches (même catégorie de la même liste, à partir de la
  chaîne en cours, récentes d'abord), « Une chaîne au hasard », « Toutes les chaînes → ».
- Accueil : le lien « Listes de chaînes » du bas n'apparaît plus quand la rangée « Chaînes » (qui l'a déjà) est là.

## 2026-11-25 (nuit, 11) — Chaînes : tout ensemble, écran épuré
- Accueil : tuiles de chaînes sans point rouge ni nom (le logo suffit ; nom lu par le lecteur d'écran) ; lien « Toutes les chaînes ».
- Écran « Chaînes » : toutes les chaînes de toutes les listes en une seule mosaïque (doublons fusionnés par flux ou nom,
  logo préféré), plus celles regardées par leur lien (Arte…). Plus de boutons de listes ni de « iptv-org · France · 230 ».
- ⋮ : « Mes listes de chaînes » (nombre, mettre à jour, supprimer, ajouter) et « Chaînes masquées (N) » (réafficher
  une à une, ou tout). Le zapping puise aussi dans toutes les chaînes.

## 2026-11-26 — Page Chaînes : écran de détail au style de l'appli, tuiles unifiées
- Page « Chaînes » plein écran (pas d'en-tête d'appli ni de barre d'onglets : on y vient de l'accueil comme de la lecture),
  avec le fond de l'appli (lueur verte en haut). Recherche et catégories en verre fumé, qui s'effacent en descendant et
  reviennent en remontant ; catégories en pilules ambrées comme les onglets.
- ChannelTiles (ChannelArt.kt) : un seul format de tuile (96 dp, écart 4 dp, coins 12 dp, marge du logo 9 dp) pour
  l'accueil, la mosaïque, les récentes et le zapping.
- Récentes de la page Chaînes : retrouvées aussi par le nom (chaîne présente dans deux listes).

## 2026-11-26 — Direct : retard compté à l'horloge
- Le retard était déduit de ce que le relais avait envoyé à la télé ; la télé garde une réserve d'avance remplie par
  à-coups → chiffre instable, pause qui ne comptait pas, retour à « direct » après la reprise.
- Désormais (LiveClock) : retard = retard demandé à l'envoi + temps passé sans lecture (pause, chargement). ±10 s et la
  barre visent le moment du programme vu à l'instant de l'appui (le temps de l'attente est rattrapé).
- LiveBuffer : « direct » = 3 morceaux avant le plus récent, pour startFor comme pour la plage disponible (cohérents).
- Émulateur (fausse télé, Africa 24 English) : pause 10 s → −0:11 ; reprise stable −0:15 ; −10 → −0:27 stable, flux demandé start=26.

## 2026-11-26 — Un seul écran de lecture, télé ou téléphone
- PhonePlayerActivity supprimée. cast/PhoneEngine.kt : un ExoPlayer pour l'appli ; CastState.onPhone. castAt() bascule sur
  phonePlay() quand onPhone : reprise, déplacements du direct, chaîne suivante, zapping passent tous par le même chemin.
- Direct sur téléphone : lu depuis l'enregistrement du relais (/ts/…/stream.ts?start=N, ProgressiveMediaSource) →
  pause, ±10 s, barre, « Revenir au direct » identiques à la télé (même LiveClock). Vidéo : lue à sa source (en-têtes,
  son séparé, sous-titres de l'appli).
- Écran de lecture : la vidéo à la place du grand cadre, bouton plein écran ; téléphone tourné → plein écran (commandes
  habituelles en surimpression, un appui les montre/cache). « Regarder sur le téléphone » ↔ « Regarder sur la télé »,
  au même endroit (le passage télé → téléphone garde l'enregistrement du direct). L'appli cachée → pause.
- Émulateur : Africa 24 English sur téléphone : pause 10 s → −0:12 ; −10 → −0:26 (start=26) ; plein écran OK ;
  retour télé → start=26, −0:27.

## 2026-11-26 — Lecteur téléphone : rotation, plein écran standard
- Écran noir / image figée au retour en portrait : la vidéo restait accrochée à l'affichage plein écran. Un seul
  affichage la tient à la fois (le cadre se désactive en paysage et est recréé au retour). Émulateur : portrait →
  paysage → portrait → paysage → portrait, vidéo qui bouge à chaque étape.
- Plein écran : −10 / lecture-pause (ambrée) / +10 au centre, plus petits ; barre en bas avec la sortie du plein écran en
  bas à droite ; titre en haut. Double-tap gauche/droite = −10 / +10 s (plein écran et cadre), rond au milieu de la moitié.

## 2026-11-26 — Plus d'envoi à la télé sans choix
- Castor.playOnTv (session) : null au lancement → ouvrir une vidéo/chaîne ne l'envoie nulle part ; l'écran de lecture
  propose « Lire sur <télé> » ou « Regarder sur le téléphone ». Le choix est retenu jusqu'à la fermeture (zapping au même
  endroit). « Choisir une télé » depuis l'écran de lecture lance dès la télé choisie.
- Exception : une autre appli qui nous envoie une vidéo (« Caster sur la télé ») = télé explicite (open(toTv = true)).
- Émulateur : appli relancée, appui sur une chaîne → 0 envoi ; choix téléphone puis « chaîne au hasard » → téléphone, 0 envoi.

## 2026-11-26 — Programme en cours (guide déclaré par les listes)
- Vérifié : les flux en direct ne portent pas le nom du programme (Arte, TV5, NHK, DW, Africa 24, Rai News : pas d'EIT/SDT,
  ID3 sans titre). Source retenue avec Guillaume : les guides XMLTV que déclare la liste importée (x-tvg-url / url-tvg).
- data/Epg.kt : seulement le guide du pays de la chaîne (tvg-country, ou suffixe du tvg-id, sinon pays du téléphone ;
  fichiers « _FR1.xml.gz »…), jamais « ALL_SOURCES ». Téléchargé au plus toutes les 12 h, lu en flux, résumé gardé en
  cache (programmes de −6 h à +30 h). Correspondance par le nom de la chaîne (les tvg-id des listes ≠ ceux des guides).
- Écran de lecture : « En ce moment » + progression + « Ensuite · 01:32 … » (sous l'en-tête télé ; à côté du logo sur
  téléphone ; titre seul à côté du logo en plein écran). Émulateur : guide FR (4 Mo) lu en 2,7 s ; Arte : 50 programmes.

## 2026-11-26 — Guides : serveurs Xtream et adresse à la main
- Iptv.xtreamGuide : liste « …/get.php?username=…&password=… » → guide « …/xmltv.php?… » (déduit, rien à saisir).
- « Mes listes » ⋮ › Guide des programmes : adresse facultative par liste (Playlist.guide).
- IptvStore.Guide(url, byCountry) : une liste qui déclare beaucoup de guides (Free-TV) = collection par pays → seulement
  celui du pays ; guide unique, Xtream ou saisi → toujours lu. Correspondance par identifiant de guide (tvg-id) puis par nom ;
  toutes les fiches de la chaîne (plusieurs listes) essayées. Guide injoignable : nouvel essai au bout d'1 h.
- Émulateur, faux fournisseur Xtream (get.php sans guide en tête, xmltv.php « Émission de test ») : programme affiché
  via l'identifiant (le guide nommait la chaîne autrement). Test unitaire IptvTest.findsXtreamGuideAndHeaderGuides.

## 2026-11-26 — Télé éteinte (veille réseau)
- Constaté (lecture seule) : la Philips éteinte répond sur le réseau (description 200, port ouvert) et, après un envoi,
  reste « TRANSITIONING », RelTime 0:00:00. Impossible de savoir d'avance qu'elle est éteinte.
- Pastille de la télé : verte seulement quand une vidéo y passe (choisie ≠ allumée).
- 20 s sans démarrer (DLNA) : « La télé ne démarre pas la lecture. Est-elle allumée ? … » + bouton Annuler (sans rien couper).
- LiveClock : le retard ne grandit qu'une fois la lecture vraiment partie (avant : retard demandé) — fini le « −15 » sans image.
- Fausse télé : FAKE_STANDBY=1 (accepte, reste en transition). Émulateur : message à 20 s, Annuler, retard stable.

## 2026-11-26 — Chaîne qui échoue, vidéo fixe, vignette
- Une chaîne (media.channel) garde l'écran de chaîne, le programme et la section Zapper même si son flux ne répond pas
  (avant : plus « en direct » → écran de vidéo, plus de zapping).
- Téléphone : la vidéo reste en haut de l'écran de lecture, le reste défile dessous.
- MiniPlayer : lecture sur le téléphone, ailleurs que sur l'écran de lecture (accueil, chaînes…) → vignette 192×108 en bas
  à droite (au-dessus de la barre d'onglets) ; un appui ramène à l'écran de lecture. Un seul affichage tient la vidéo.

## 2026-11-26 — Retard du direct à la seconde
- Seuil 1 s (au lieu de 8) : dès 1 s de retard, ou en pause, « −0:01 » et « Revenir au direct ».
- LiveClock : le direct se mesure depuis le vrai départ de la lecture (le temps de chargement ne compte plus ; sinon
  « Revenir au direct » afficherait −0:05). Avant le départ : retard demandé, figé.
- Émulateur (téléphone) : direct → pause 3 s « −0:03 » → reprise stable → Revenir au direct « EN DIRECT ».

## 2026-11-26 — Guide absent chez Guillaume, lueur autour de la vidéo
- Diagnostic (version de diagnostic installée un instant, données lues puis version normale réinstallée) : son téléphone
  n'a que la liste « iptv-org · France », qui ne déclare aucun guide → rien à afficher. « Essayer une liste gratuite »
  (Free-TV) est maintenant aussi dans « Ajouter une liste » tant qu'elle n'est pas importée.
- Journal : « direct : morceau… » toutes les 30 morceaux (le journal du Xiaomi ne garde qu'1–2 min).
- Lueur (mode ambiant) autour de la vidéo du téléphone : PixelCopy d'une vignette 32×18 toutes les 1,5 s pendant la
  lecture, couleur moyenne ravivée (S ×1,6, V 0,45–0,85), halo radial animé (1,4 s) derrière la vidéo.

## 2026-11-26 — Navigateur qui clignotait
- Cause : le flou de la barre d'onglets (Haze, hazeSource sur le contenu) capturait la WebView en continu → la page
  disparaissait une image sur deux. hazeSource retiré sur l'onglet Navigateur (la page ne passe pas sous la barre).
- Émulateur (Wikipédia) : avant, luminosité des captures 205–223 qui alterne ; après, 205,6 stable au repos et au défilement.

## 2026-11-26 — Lueur jusque dans l'en-tête, récentes en mosaïque
- Lueur de la vidéo (téléphone) : couleur partagée (PhoneEngine.glow) et dessinée dans l'éclairage de fond de l'appli
  (CastorApp, sous l'Ambient), centrée sur la vidéo → elle éclaire aussi l'en-tête. Plus dessinée dans PlayerScreen.
- Page Chaînes : « Regardées récemment » en mosaïque (mêmes cases que « Toutes les chaînes »), plus en rangée.
- Non vérifié sur émulateur (arrêté après la surcharge mémoire) ; installé sur le téléphone de Guillaume.

## 2026-11-26 — « Pour commencer » (contenus gratuits et légaux)
- Accueil des nouveaux venus : section « Pour commencer » (ui/Starter.kt) : carte « Chaînes TV gratuites » (un appui importe
  Free-TV et ouvre les chaînes) + 3 sites gratuits et légaux à essayer. Accueil du navigateur : les 3 sites tant qu'aucun site.
- Sites retenus après essai dans le navigateur de l'appli (vidéo détectée) : Internet Archive (films du domaine public,
  monde entier), Arte.tv (Europe, plusieurs langues), NASA+ (monde entier). Icônes : celles publiées par les sites.
- Mosaïque : chaînes du pays du téléphone d'abord (sans recherche ni catégorie). Logo supprimé chez Imgur (redirection
  « removed ») = absent → nom de la chaîne sur sa couleur.
- Émulateur : planté côté GPU, relancé en -gpu swiftshader_indirect.

## 2026-11-26 — Lueur plus réactive
- Lecture de la couleur toutes les 0,4 s (au lieu de 1,5 s), transition 0,45 s (au lieu de 1,4 s) : jusqu'à ~3 s de
  retard avant, < 1 s maintenant. Pixels lus en une fois (getPixels). Copie 32×18 par la carte graphique : coût négligeable.
- Non revérifié à l'écran (navigation de l'émulateur ratée) ; installé sur le téléphone.

## 2026-11-26 — Chaînes gratuites : apprendre à coller le lien
- Carte « Chaînes TV gratuites » : le lien Free-TV affiché (sélectionnable), « Copier le lien » (→ « Lien copié ») et
  « Coller un lien » (ouvre la case habituelle) ; explique que ça marche avec toute liste M3U. Plus d'import en un appui.
- Tuile « Coller un lien » : « Vidéo, direct ou liste de chaînes ». Case : titre « Colle un lien », bouton « Ouvrir ».
- Émulateur (appli remise à zéro) : copier → Coller un lien → suggestion du clavier → valider → page Chaînes ouverte.

## 2026-11-26 — Problème de son après le navigateur
- Rapporté : plus de son correct après une lecture lancée depuis le navigateur ; réglé en relançant l'appli. Journal du
  téléphone trop court pour voir la cause.
- Suspect : le lecteur du site continuait dans la WebView (rien ne le mettait en pause) → deux lecteurs pour le son.
  BrowserController.pauseMedia() (JS : pause de toutes les vidéos/sons, iframes de même origine comprises), appelé par
  Castor.castAt avant chaque envoi (télé ou téléphone).
- PhoneEngine journalise : interruption par le système (focus audio perdu, casque débranché), volume, session audio.
- Non vérifié : l'émulateur plante (GPU) en lançant la vidéo du site.

## 2026-11-26 — Épisode suivant repéré sur la page, fondus
- Cas Guillaume (historique lu via version de diagnostic) : otakubinge « …/anime/<série>/watch », titre sans numéro →
  aucun moyen de déduire la suite par l'adresse.
- Script de page : repère un lien « épisode suivant » (rel=next, ou texte/aria-label « Épisode suivant », « Next episode »,
  « Suivant ›»…, même site). Media.nextUrl / Recent.nextUrl (« next » dans l'historique) ; « Reprendre » s'en sert pour
  un épisode fini ; bouton « Épisode suivant » sur l'écran de lecture (ouvre la page dans le navigateur). Limite : un
  bouton sans lien (site qui change d'épisode en JavaScript) n'est pas vu.
- Test local (page sans numéro, lien « Épisode suivant › ») : bouton affiché, watch2.html ouverte.
- Fondu court (18 dp) en haut des zones qui défilent : accueil, écran de lecture (sous l'en-tête ou la vidéo).
- Fondus retirés à la demande de Guillaume (« c'était plus propre avant ») : ui/Fade.kt supprimé, accueil et écran de
  lecture comme avant. En-tête inchangé (il ne se cache pas au défilement).
- Navigateur : la vignette de la vidéo en cours se tient au-dessus du bouton « N vidéos » (+72 dp), qu'elle cachait
  (bouton qui lance l'épisode suivant). Non revérifié à l'écran.
- Vignette remontée seulement quand le bouton « N vidéos » est affiché (Nav.browserVideoButton).

## 2026-11-26 — Parcours de départ, fausse « page vide »
- Internet Archive signalé « page vide » à tort : page faite de composants web (shadow DOM), invisibles pour innerText et
  querySelectorAll. Le contrôle compte maintenant tout élément à shadowRoot comme du contenu. Vérifié sur l'émulateur.
- Carte « Chaînes TV gratuites » repliée par défaut (une ligne), dépliée d'un appui.
- Son « Coller un lien » : remonte jusqu'à la tuile « Coller un lien » et l'entoure d'un contour ambré qui pulse ~3 s
  (on apprend où elle est). Vérifié sur l'émulateur (appli remise à zéro).

## 2026-11-26 — Arte : plantage et « 20 milliards de vidéos »
- Plantage (journal du téléphone, 02:51) : IllegalArgumentException « Key … » = même adresse deux fois dans la liste
  « Vidéos de la page » (clé de liste dupliquée). Ajout à la liste synchronisé et sans doublon, au plus 15 ; clé de liste unique.
- Fausses vidéos : « .m3u8 » cherché dans toute l'adresse (paramètres des mesures d'audience d'Arte inclus) → seulement
  un chemin qui finit par .m3u8.
- Liste maîtresse : ses pistes #EXT-X-MEDIA (aud_VF, aud_VO…), les éléments du même dossier, et les fichiers à son nom
  (« 127960-000-A_v1080… ») sont masqués ; la vidéo « Auto · N qualités » passe en tête.
- Émulateur, Arte « Flow » : avant 7 entrées (son seul, morceaux) ; après « 1 vidéo » = 127960-000-A.m3u8, 1 h 21, 6 qualités.
  Accueil Arte : plus de fausses vidéos. Aucun plantage.

## 2026-11-26 — En-tête qui se cache, lueur de « Coller un lien »
- En-tête de l'appli (accueil, lecture) : se cache en défilant vers le bas (sa hauteur suit le doigt, il s'efface) et
  revient dès qu'on remonte ; réaffiché en changeant d'onglet. NestedScrollConnection sur la zone de contenu.
- Surbrillance de la tuile « Coller un lien » : halo radial ambré qui déborde et respire (650 ms), ombre lumineuse ambrée,
  fond légèrement ambré, fin liseré. Vérifié sur l'émulateur (deux phases de la pulsation).

## 2026-11-26 — Chaînes gratuites : iptv-org par pays ; ondes ; +10 s
- Free-TV testée depuis le réseau de Guillaume : France 10/33 chaînes répondent (403, serveurs morts, pages YouTube/sites).
  iptv-org France : ~170/231. « Chaînes TV gratuites » et « Essayer une liste gratuite » proposent maintenant
  iptv-org/countries/<pays du téléphone>.m3u (gb → uk ; sans pays : languages/<langue>.m3u). Pas de guide des programmes
  dans ces listes (Free-TV en déclarait).
- Ondes de diffusion (CastWaves) remises sur l'en-tête de chaîne pendant la lecture sur la télé (perdues avec les logos).
- +10 s au direct : actif seulement à partir d'1 s de retard (avant : > 0, d'où le bouton actif et clignotant au direct).

## 2026-11-26 (nuit) — Programmes pour toutes les chaînes ; découverte pas à pas
- Sources gratuites vérifiées : les guides d'iptv-org/epg (GUIDES.md) sont tous hors service ; epgshare01 (déclaré par
  Free-TV, liste open source) couvre 83/231 chaînes iptv-org France, epg.pw 76/231. Repli retenu : epgshare01 du pays de
  la chaîne (Epg.fallbackGuide), utilisé seulement si aucun guide déclaré ne la connaît (12 h de cache, 1 h si absent).
- Émulateur, appli neuve + iptv-org France seule : France 3 → « En ce moment » + « Ensuite · 03:15 … » (guide FR en 2,2 s).
- Accueil habitué : « Pour commencer » garde ce qui n'a pas été essayé (liste de chaînes si aucune, sites si aucun site).

## 2026-11-26 (nuit) — Économie d'énergie, 23 langues
- data/Power.kt : économie d'énergie = réglage (Réglages) OU économie d'énergie du téléphone. Coupe : lueur de la vidéo
  (plus de copie d'image), flou Haze (barre d'onglets, en-tête Chaînes → fond plein), animations décoratives
  (animationsOff), suivi du direct 2 s au lieu d'1 s. Vidéo inchangée.
- Traductions : tools/i18n/<qualificatif>.json (source.json = référence en/fr), lus par tools/strings.py ; 16 langues
  ajoutées par 4 traducteurs en parallèle (ja, ko, zh-rCN, zh-rTW, ru, uk, pl, cs, ar, tr, hi, in, sv, ro, vi, th), toutes
  vérifiées (clés, placeholders, pluriels CLDR). localeFilters étendu (sinon écartées !), generateLocaleConfig +
  res/resources.properties : langue choisie par appli dans Android 13+. Vérifié : japonais, arabe (miroir RTL).
- Nouveaux textes à traduire désormais aussi dans tools/i18n (sinon repli sur l'anglais).
- Arte (émulateur, journal « vidéos proposées ») : épisode de série, 3 films, film en allemand, concert → 1 seule vidéo
  (liste maîtresse) à chaque fois, aucun plantage. NASA+ et Internet Archive : 1 vidéo (tests précédents).

## 2026-11-26 (nuit) — Rangement du code
- Code mort retiré : IptvStore.locate, LiveBuffer.nextSeq, PlayerScreen.Volume/ModeCard, CastorApp.Hidden,
  Castor.clockText ; 22 textes inutilisés retirés (source + 16 traductions).
- Compilateur : 0 avertissement (Locale.forLanguageTag/Builder, resumeWith, presse-papiers Android, @param:StringRes).
- Lint : 0 erreur (LocalActivity, StateFlow lu via collectAsState, BOM littéral → ﻿), pluriels « many » fr/es/it/pt,
  états primitifs (mutableIntStateOf…), offset lambda (pas de recomposition à chaque image de l'indicateur d'onglet).
- Test général émulateur : accueil, Chaînes, lecture téléphone + programme, plein écran, navigateur, 0 plantage.

## 2026-11-26 (nuit) — Télé éteinte : pas « connectée », lecture sur le téléphone
- Mesuré (lecture seule) : Philips éteinte = répond en HTTP (description 200), mais PAS à la recherche SSDP (la box répond).
- Renderer.awake : vrai seulement si l'appareil a répondu à la recherche (M-SEARCH) ou s'annonce (NOTIFY alive).
  Choix automatique de la télé seulement parmi les allumées ; la télé en cours est lâchée si elle ne répond plus (sauf
  lecture en cours ou choisie à la main). Liste : « Ne répond pas : éteinte ? ». Nouvelle recherche au retour dans l'appli.
- Vidéo/chaîne ouverte sans télé allumée → lecture directe sur le téléphone à la fin de la recherche (pendingAuto).
- Émulateur (fausse télé = comme en veille) : pastille « Choisir une télé », chaîne lancée sur le téléphone, 0 envoi.
- À vérifier télé allumée : la Philips doit répondre à la recherche (sinon elle serait vue « éteinte ? »).
- Épisodes : « prisonniere-951-1-4 » lu comme épisode 951 (le « e » final de « prisonniere » pris pour « e951 ») →
  le mot doit commencer là ; « -1-4/ » et « (1/4) » = partie 1 sur 4 (dernière partie : pas de suite). Le lien
  « épisode suivant » repéré sur la page passe avant celui déduit de l'adresse. Tests ajoutés.
- Arte « 5 vidéos » reproduit (accueil → « Reprendre la lecture ») : les pistes (aud_VF, aud_VO…) arrivaient avant la liste
  maîtresse → 1, 2, … 5 puis retour à 1. Désormais une piste au nom d'une liste HLS déjà vue n'est jamais ajoutée, et la
  liste maîtresse qui arrive après retire ses pistes aussitôt. Journal : « vidéos proposées : 1 » du début à la fin.
- Noms : titre de la page (sans « – Regarder le film complet ») au lieu d'un nom de fichier technique.
- Sites gratuits suggérés (accueil et accueil du navigateur) tant qu'il y a moins de 6 sites, sans ceux déjà dans « Mes sites ».

## 2026-11-26 (nuit) — Langues et sous-titres de la vidéo
- Hls.tracks : pistes son (#EXT-X-MEDIA AUDIO : nom, langue, défaut) et sous-titres en un seul WebVTT (Arte), hors « forcés ».
- Carte « Langue » sur l'écran de lecture (≥ 2 pistes). Téléphone : TrackSelectionOverride (nom puis langue), réappliqué
  quand les pistes arrivent. Télé : le relais ne garde que la piste choisie dans la liste maîtresse servie (audioChoice) ;
  changement → renvoi au même endroit. Non vérifié sur la vraie télé (la fausse reçoit le flux continu, sans ce choix).
- Sous-titres de la vidéo ajoutés à la carte « Sous-titres » (français, allemand, sourds et malentendants…).
- Bugs trouvés en route : setPageImage écrasait la vidéo par une copie ancienne (sous-titres et titre perdus) → mise à
  jour sur l'état courant ; identify() ne cherche plus de film pour un nom technique (« 130430-001-A ») ; titre affiché
  sans « – Regarder la série » (PageTitle.display).
- Émulateur, Arte « Prisonnière 951 (1/4) » sur téléphone : 6 langues, VO appliquée, sous-titres français affichés.
- Internet Archive (Chaplin) : 1 vidéo (1 h 17), lecture sur téléphone OK ; titre sans « : Free Download, Borrow… ».
  Nom de fichier à tirets bas = technique → titre de la page. NASA+ : 1 vidéo (test précédent) ; non relu cette nuit,
  l'émulateur plante (GPU) dès qu'une vidéo tourne longtemps.

## 2026-11-26 (matin) — Castor.kt découpé (sans changement de comportement)
- Castor.kt (1 757 lignes) → 1 319 lignes + fichiers par sujet, dans `cast/` :
  `CastState.kt` (état, phases, erreurs), `Album.kt` (photos, diaporama, vidéos de l'album),
  `LiveClock.kt` (retard sur le direct), `MediaProbe.kt` (HLS ? sous-titres MKV ?), `TvSteps.kt` (gestes DLNA prudents).
- Castor garde la façade publique (openPhotos, photoAt…) ; Album utilise les membres `internal` de Castor.
- Vérifié : compilation sans avertissement, tests unitaires, lint 0 erreur ; émulateur + fausse télé : vidéo envoyée et lue,
  album 2 photos (flux diaporama), photo suivante, diaporama, arrêt.

## 2026-11-26 (soir) — Logos gardés, programmes recalés, téléphone direct sans télé
- Logos et images : gardés sur le téléphone (cache/images, WebP, 30 Mo au plus, ménage au démarrage), réduits
  à la taille utile (logos 256 px) ; en mémoire, cache limité (20 Mo) au lieu d'une liste sans fin de bitmaps 400 px.
  Logo déjà prêt : affiché tout de suite (plus de nom puis logo à chaque retour sur l'écran).
- Programmes faux : le guide gratuit France (epgshare01) mélange plusieurs sources ; France Télévisions y est
  décalée d'1 h (« Journal 20h00 » annoncé à 19 h). Epg mesure le décalage de chaque source d'après les heures
  écrites dans les titres (« Le 6h info »…), à l'heure du pays de la chaîne, et la recale (majorité nette, ≥ 8 titres).
  Piège : un fuseau ICU inconnu de java.util donnait GMT (−2 h mesuré) → fuseau du téléphone s'il est du pays.
  « En ce moment » = programme commencé le plus récemment ; « Ensuite » = premier qui commence après maintenant
  (sources qui se chevauchent). Affichage remis à zéro à chaque changement de chaîne. Cache du guide : .v4.tsv.
- Écran de lecture : sans télé allumée, plus de « Choisir une télé » : la vidéo part sur le téléphone (vidéo
  ouverte « pour la télé » comprise) ; « Regarder sur la télé » caché sans télé. Lecture auto sur le téléphone
  faute de télé : ne compte pas comme un choix (la question revient quand une télé est là).
- Vérifié émulateur (sans télé) : 6ter lue direct sur le téléphone, « The Rookie » = l'image, « Ensuite 23:50 » ;
  journal « source www.francetv.fr décalée de -1 h : corrigée ». Tests EpgShiftTest/EpgPickTest, lint 0 erreur.

## 2026-11-26 (nuit) — Suggestions gratuites qu'on peut écarter
- « Pour commencer » (accueil et navigateur) : appui long sur un site suggéré ou sur la carte des chaînes gratuites →
  « Ne plus proposer » (aussi action d'accessibilité). Gardé dans Library (`starters_dismissed`), même liste pour
  l'accueil et le navigateur.
- Texte « Appui long sur une carte pour la retirer ou la garder en favori » supprimé (mal placé, sans effet sur
  les suggestions) ; clé remplacée par `start_dismiss` dans les 23 langues.
- Vérifié émulateur : NASA+ écarté → disparu de l'accueil et du navigateur, et le reste après redémarrage.

## 2026-11-27 (nuit) — Sites libres et ouverts : tests et « universel »
Vision de Guillaume : ne suggérer que du gratuit ET libre/ouvert (domaine public, PeerTube, Blender, Wikimedia, télé
publique) ; pas de services gratuits avec pub (Pluto, Tubi, Plex). Quelques suggestions, jamais un catalogue.
- Suggestions « Pour commencer » (rangée qui défile) : Internet Archive, Arte, PeerTube (Sepia Search), Blender Studio
  (video.blender.org, films libres), Wikimedia Commons (vidéos de qualité), NASA+. Descriptions dans les 23 langues.
- Testé sur émulateur (détection, nom, lecture téléphone ; envoi fausse télé pour HLS PeerTube et WebM Commons) :
  Blender ✓, Sepia → PeerTube ✓, Commons ✓ (1080p, sous-titres), Internet Archive ✓, NASA+ ✓, Arte ✓ (Flow),
  Vimeo ✓, Dailymotion ✓ (après « Continuer sans accepter »). Library of Congress : vérification anti-robot
  (Cloudflare), non testée. Europeana : vidéo intégrée Vimeo derrière un consentement, non chargée.
- Corrections générales (tous sites) :
  - liens « nouvel onglet » (target=_blank) : s'ouvrent ici après un vrai toucher (avant : rien) ;
  - qualités d'une même vidéo regroupées (stemOf / fileScore : ≤ 1080p, MP4 d'abord), et montée auto en 1080p/720p
    quand le nom de fichier porte sa qualité (« .480p. ») ;
  - ignorés : manifestes DASH (.mpd), morceaux DASH/MSE (init-…, chunk-…), « -fragmented.mp4 » de PeerTube,
    la page elle-même, le « #… » final des adresses ; même liste HLS sur un autre serveur du site = une seule ;
  - og:video / twitter:player:stream lus : vidéo proposée avant même la lecture (Internet Archive) ;
  - og:site_name retiré des titres (« – Maternelle Éducatif ») ; titre suivi s'il arrive après la vidéo ;
    nom de fichier = identifiant de la page (« xjfs17.m3u8 ») → titre de la page ; « File:… .webm » nettoyé ;
  - sous-titres <track> de la page proposés avec la vidéo (langue du téléphone d'abord) : Commons ✓ ;
  - relais : HLS en plages d'octets (EXT-X-BYTERANGE, EXT-X-MAP BYTERANGE) → PeerTube part sur la télé
    (avant : rien n'arrivait) ;
  - « Mes sites » : nom court sans sous-domaine générique (video.blender.org → Blender).
- Émulateur : -gpu host plante avec la vidéo ; swiftshader_indirect -memory 4096 tient (plante parfois en lecture longue).
- Suite : Blender pointe sur la chaîne triée par vues (les films d'abord) ; Wikimedia sur sa recherche vidéo (grille)
  au lieu des pages de texte « Featured » ; Ogg Theora (.ogv) et versions archivées (« 20120806…! ») ignorés.
- Navigation interne d'un site (PeerTube, sans rechargement) : la vidéo d'avant est oubliée, la nouvelle proposée seule ✓.
- Faux problème écarté : clavier qui revenait après le chargement = artefact des touches simulées par adb (mode non
  tactile) ; avec le clavier à l'écran, rien.

## 2026-11-27 (nuit, suite) — Télé en veille, double appui, lecteur automatique, épisode suivant en arrière-plan
- Télé éteinte proposée : la Philips en veille continue d'annoncer « urn:schemas-tpv-org:service:PhotoFrame:1 »
  (NOTIFY ssdp:alive) sans répondre à aucune recherche (MediaRenderer, AVTransport, ssdp:all). Désormais seuls les
  messages SSDP qui parlent de lecture (MediaRenderer, AVTransport, RenderingControl) la marquent allumée
  (Dlna.isRendererMessage, AwakeTest). À vérifier télé allumée : elle doit répondre à la recherche.
- Double appui ±10 s : vague en arc du côté touché, onde depuis le doigt, trois flèches qui s'allument, « 10 secondes »
  (23 langues) ; les appuis suivants s'ajoutent (« 20 secondes »…).
- Navigateur : une vidéo lancée par l'utilisateur dans la page (vrai geste, son non coupé, > 1 min) → l'appli passe
  seule à son lecteur, une seule fois par page (revenu sur la page, on peut y regarder sans être renvoyé : pas de
  boucle). Attend 1 s que la meilleure version arrive ; « -480.mp4 » (PeerTube) monte en 720p.
- « Épisode suivant » dans le lecteur : la page est chargée en arrière-plan (lecture lancée son coupé si besoin),
  sa vidéo part toute seule ; le bouton affiche « Recherche de l'épisode suivant… » ; 25 s sans vidéo → la page
  s'affiche. Arte : le n° de partie est aussi dans l'identifiant (130430-001-A → 130430-002-A).
- Plantage corrigé : « handler » dans le bloc de la WebView = View.getHandler(), nul quand la page n'est pas à
  l'écran → champ renommé mainHandler.
- Vérifié émulateur : Blender (lecture dans la page → lecteur, pas de boucle), Arte 1/4 → 2/4 → 3/4 sans quitter
  la lecture, animation ±10 s / cumul 20 s.

## 2026-11-27 — Version libre (F-Droid), « En ce moment », grille d'une chaîne
- Licence : exception GPL article 7 pour Google Play Services (README « Licence »). Deux versions du même dépôt
  (product flavors) : `play` (inchangée, DLNA + Google Cast) et `libre` (aucune bibliothèque non libre, DLNA seul ;
  `app/src/libre/…/CastControl.kt` vide). Commandes : `assemblePlayRelease`, `assembleLibreRelease`.
- Chaînes : pilule « En ce moment » en tête des catégories (se combine avec elles et la recherche) : logo, programme
  en cours, progression, la suite ; appui = regarder ; icône à droite (ou appui long) = grille de la chaîne.
  Au plus 3 pays de guides chargés.
- Lecteur : un appui sur le programme en cours ouvre la grille de la chaîne (d'hier soir à demain, jours titrés,
  passé estompé, en cours mis en avant). Les blocs « soirée » qui recouvrent leurs émissions sont retirés (Epg.withoutBlocks).
- Corrigé (retour de Guillaume) : sans télé, chaque changement de chaîne relançait une recherche des télés (~5 s)
  avant de repartir sur le téléphone. Désormais : déjà sur le téléphone → on zappe sur place ; aucune télé
  choisie → téléphone tout de suite (la recherche tourne en fond, une télé trouvée se propose par le bouton).
  Vérifié émulateur : 13e Rue → AB1 → Arte en ~3 s chacune (Arte : 403 de la chaîne, sans rapport).
- Lecteur : coins arrondis retirés autour du programme en cours (ils rognaient le texte).
- Erreur d'une chaîne : bouton « Masquer cette chaîne » dans le message (puis « Chaîne masquée · Annuler ») ;
  la phrase « Appui long dans la liste pour la masquer » retirée du message (23 langues). Vérifié émulateur (Arte, 403).
- Bug LCI (téléphone de Guillaume) : « LCI HD » (151.80.18.177:86) ne répond plus ; pendant les 15 s d'attente,
  l'ancienne chaîne continuait sous le nom de la nouvelle avec une barre « 0:25 / 0:25 » (une « vidéo de 9 s »),
  puis « Problème de réseau ». Corrigé : sur le téléphone l'ancienne lecture s'arrête dès le changement (et ses
  derniers états sont ignorés pendant le chargement) ; liste HLS : 6 s pour se connecter au lieu de 15 ; serveur
  muet avec Wi-Fi présent → « La vidéo ne répond pas… » + « Masquer cette chaîne ». Vérifié émulateur.
- Bug CNews (lien Dailymotion, son à part de l'image, fMP4) : chargement sans fin et sans erreur sur le téléphone.
  L'enregistrement du direct (pause) ne prend que l'image ; le lecteur attendait le son. Désormais, son séparé →
  le lecteur d'Android lit la liste lui-même (pas de remontée longue pour ces chaînes-là). Vérifié émulateur :
  image + son AAC en ~2 s. À faire un jour : enregistrer aussi le son séparé pour garder la pause longue.
- Boutons ±10 s animés (page de lecture et plein écran) : le bouton s'enfonce et rebondit, la flèche pivote, une onde
  part du bouton, « +10 » / « −10 » monte en s'effaçant ; appuis rapides cumulés (« −20 »). Pas coupés par
  l'économie d'énergie (moins d'une seconde, sur appui).
- Position après ±10 s : plus d'allers-retours (50:33 → 50:43 → 50:33). Le moment visé reste affiché tant que le
  lecteur (téléphone, télé, Cast) ne l'a pas rejoint, 6 s au plus (Castor.shownPosition).
- Mini-vidéo (lecture sur le téléphone, hors écran de lecture) : se déplace du doigt et se range dans le coin le plus
  proche (avec l'élan), coin gardé d'un écran à l'autre ; jetée hors de l'écran par un côté (plus de la moitié
  dehors, ou lancée vite) → s'efface et la lecture s'arrête. Action d'accessibilité « Arrêter ». Vérifié émulateur.

## 2026-11-27 — Lancement automatique, double appui, sous-titres en un appui
**Fait**
- Internet Archive (Chaplin) : la vidéo lancée dans la page ne passait pas au lecteur. Son lecteur est rangé dans
  un « shadow DOM », d'où l'événement de lecture ne remonte pas : le script écoute maintenant chaque racine cachée
  (`attachShadow` enveloppé). Vérifié sur émulateur, aussi après une chaîne (CNews).
- Page déjà envoyée une fois : elle repart seule au lecteur si autre chose a joué depuis (une chaîne…). On ne
  s'abstient que si sa vidéo est encore dans le lecteur (pas de boucle).
- Lien de page web reçu d'une autre appli (Partager, Ouvrir avec) : ouvert dans le navigateur de l'appli (type
  `text/html` vérifié) au lieu d'être lu comme une vidéo.
- Double appui en plein écran : même animation que les boutons ±10 s (`SkipBurst`, mouvements mis en commun avec
  `AnimatedSkip`), à la place des trois flèches.
- Sous-titres : un appui ouvre la liste directement ; appui long : « Ajouter un fichier » (aussi dans la liste
  quand il n'y a rien à choisir). Sous-titre choisi : petit bouton « Décalage » qui déplie le réglage.

**Pas fait**
- Le premier cas signalé (vidéo d'un site de streaming non lancée seule après une chaîne) n'a pas été reproduit
  tel quel : site inconnu. Les deux causes probables sont corrigées ; à revoir si ça recommence (nom du site).
- Choix d'un sous-titre réel (Arte) non refait sur émulateur après la refonte.

## 2026-11-27 — Partager l'appli
**Fait**
- Réglages : ligne « Partager l'appli » (feuille de partage d'Android, phrase + lien), en 23 langues. Lien par
  variante : fiche Play Store (`play`), dépôt GitHub (`libre`) via `BuildConfig.SHARE_URL`.
- Standard commun à toutes les applis : `~/Dev/Gestion de projet/standard-incontournables.md` (partager, signaler, signature), cité dans `~/Dev/CLAUDE.md`.

**Pas fait**
- Le lien Play Store ne mène nulle part tant que l'appli n'est pas publiée.
- Les autres applis et jeux n'ont pas encore le bouton (à faire dans chacune, par sa session).

## 2026-11-27 — Reprendre en un appui, widget
**Fait**
- « Reprendre » sur l'accueil : la page de l'épisode est rouverte en arrière-plan (même mécanisme que l'épisode
  suivant), sa vidéo repérée et lancée là où on s'était arrêté, sans afficher le site. Un rond de chargement tourne
  sur la carte ; si la vidéo reste introuvable (25 s), le navigateur montre la page. Vérifié sur émulateur (~2 s).
- Widget d'écran d'accueil (`ui/HomeWidget.kt`, RemoteViews, sans dépendance) : la vidéo à reprendre (affiche,
  titre, épisode, avancement, bouton lecture) et les 4 dernières chaînes avec leur logo. Redessiné quand
  l'historique change (au plus toutes les 2 s). Appuis vérifiés sur émulateur (reprise Chaplin, CNews).
- Signalement : sujet `[Bug] Universal TV Cast <version>` fixe ; sans appli de mail, l'adresse est copiée.
- Standard des 3 incontournables (`~/Dev/Gestion de projet/standard-incontournables.md`) appliqué à 7 autres
  projets (commits locaux, non poussés).

**Pas fait**
- Aperçu du widget dans la liste des widgets : simple (logo blanc), pas une vraie capture.

## 2026-11-27 — Famille de widgets
**Fait** (`ui/Widgets.kt`, un fichier pour tous ; `WidgetKit` dessine, `WidgetListService` remplit les listes)
- « Reprendre + chaînes » (4×2, le premier), « Reprendre + sites » (4×2, sites favoris avec leur icône),
  « Mes vidéos en cours » (3×3, cartes à faire glisser : StackView), « Mes chaînes » (4×1, grille qui grandit avec
  le widget), « Reprendre » (2×2, affiche en grand).
- Aperçus soignés dans la liste des widgets (affiche imaginaire en dégradé, chaînes en couleurs, textes traduits).
- Vérifié sur émulateur : chaque widget affiché avec les vraies données sauf le petit « Reprendre » (même carte que
  « Mes vidéos en cours », vérifiée) ; glisser une carte puis l'ouvrir relance la vidéo ; sites et chaînes s'ouvrent.

**Pas fait**
- Le petit « Reprendre » n'a pas été posé sur l'écran de l'émulateur (seulement son aperçu).

## 2026-11-27 — Widget Photos et vidéos ; « Mes vidéos en cours » en grille
**Fait**
- Widget « Photos et vidéos » (4×1) : « Album » ouvre tout de suite le sélecteur de photos d'Android (diaporama),
  « Vidéos » celui des vidéos du téléphone (`Nav.pick`). Vérifié sur émulateur.
- « Mes vidéos en cours » : les cartes à faire glisser (StackView) ne glissaient pas sur le téléphone de Guillaume ;
  remplacées par une grille de petites affiches (titre, avancement), qui défile. Vérifié sur émulateur : défilement,
  appui → l'épisode Arte repart où on en était.

**Pas fait**
- Le widget à cartes déjà posé sur un téléphone se transforme seul en grille (même widget) : à vérifier sur le sien.

## 2026-11-27 — Sites proposés selon le pays
**Fait**
- `ui/Starter.kt` : chaque site proposé peut avoir une liste de pays (`countries`). Le pays vient, sans autorisation,
  de la SIM, du réseau mobile et des réglages de langue (un des trois suffit). La télé du pays passe en tête.
- Ajoutés : ARD Mediathek (DE, AT, CH, LU, LI), ZDF (DE, AT, CH), RTVE Play (ES, AD), DW en direct (partout).
  Arte réservée à l'Europe (35 pays).
- Essais dans l'appli sur émulateur (en France) : ARD ✅ (vidéo trouvée et lue en 2 s ; certaines avant-premières
  demandent un compte) ; ZDF ✅ détection (bande-annonce), mais la plupart des émissions sont bloquées hors
  DE/AT/CH, d'où la restriction ; RTVE ✅ direct 24h, replays bloqués hors d'Espagne ; DW ✅ direct, partout.

**Pas fait**
- Non retenus faute d'essai concluant : RTP Play (PT, bandeau cookies), ONF/NFB (CA, bandeau sans refus possible),
  ORF ON (AT, l'émulateur s'est arrêté pendant l'essai), SRF Play (CH), TV5MONDEplus (refuse les robots).
  À essayer : NHK World (JP), ABC iview (AU, bloqué hors Australie), CBC Gem (CA), Rai Play (IT), NPO (NL),
  VRT MAX / Auvio (BE), Globoplay (BR, payant en grande partie), PBS (US).
- Pas revu à l'écran après ce changement (émulateur arrêté).

## 2026-11-27 — « Reprendre » : une carte par série
**Fait**
- Cause des 3 cartes Arte : la clé de série gardait l'identifiant du programme (« 130430-003-A »), qui change à
  chaque partie. `Episodes.seriesKey` le neutralise désormais (test `arteMemeSerie`).
- Filet de sécurité : `Recent.sameSeriesAs` (même site, même nom de série, épisode connu des deux côtés), utilisé à
  l'ajout dans l'historique et à l'affichage de « Reprendre » (une carte par série, l'épisode le plus récent). Les
  doublons déjà enregistrés se regroupent à l'affichage.
- Épisode fini : « Reprendre » propose le suivant, depuis le début (inchangé). Suite introuvable : l'épisode reste
  au lieu de disparaître ; appui long → « Série terminée » (23 langues) pour le retirer.

## 2026-11-27 — Reconnaître plus de vidéos
**Fait**
- Listes HLS chargées en coulisse sans « .m3u8 » dans l'adresse (« /manifest », « /playlist?id=… ») : le script
  enveloppe `fetch` et `XMLHttpRequest` et signale toute réponse qui commence par `#EXTM3U` ou dont le type est
  « mpegurl » (`CastorBridge.hls`). Vérifié sur émulateur avec une page de test locale (fetch de /manifest) :
  repérée (10 min, 5 qualités, 1080p) et lue.
- Requêtes des « service workers » des sites : inspectées (vidéos) et filtrées (pubs) comme les autres
  (`ServiceWorkerControllerCompat`). Pas de site d'essai sous la main : non vérifié en vrai.

**Pas fait / limites**
- DASH (.mpd) seul, sans HLS : ni les télés DLNA ni le relais ne le gèrent ; le téléphone le pourrait (module DASH
  d'ExoPlayer) si un site utile n'a que ça.
- Vidéos protégées (DRM : Netflix, Disney+, une partie de Canal+…) et lecteurs à morceaux sans liste (YouTube) :
  impossible, voulu par les sites.

## 2026-11-27 — Jamais bloqué : vidéo pas repérée
**Fait**
- Vidéo lancée dans la page et rien de repéré au bout de 15 s (8 s avant ; ZDF met parfois 16 s) : message
  « Vidéo pas encore repérée » avec « Chercher encore » (l'appli démarre elle-même le lecteur du site, son coupé)
  et « Signaler ce site » (mail `[Site] <site>` avec l'adresse de la page, pour le rendre compatible).
  Vérifié sur émulateur avec une page piège (vidéo en blob) : le message apparaît, « Signaler » ouvre le mail.
- Vidéo protégée (DRM) : repérée par `requestMediaKeySystemAccess` ; le message dit franchement qu'elle ne se
  regarde que dans le site ou son appli (pas de « Chercher encore » inutile).
- Appui long dans le navigateur : sur un lien → « Lancer la vidéo de ce lien » (ouverte en coulisse, comme
  l'épisode suivant) ; ailleurs (lecteur, image) → « Trouver la vidéo de cette page ». Texte et champs gardent leur
  appui long (sélection, coller).
- Les 3 incontournables : 7 projets poussés ; règle ajoutée à l'Atelier (AGENTS.md, étape 3 de la publication),
  enregistrée mais pas poussée (dépôt Atelier hors de l'accord donné).

**Pas fait**
- Appui long et « Chercher encore » pas vus à l'écran : l'émulateur a été fermé de l'extérieur trois fois
  (une autre session ?). « DRM » non vérifié sur un vrai site.

## 2026-11-27 — Appui long moins envahissant
**Fait**
- Retour de Guillaume : l'appui long empêchait de sélectionner du texte. Il n'agit plus que sur un lien, et seulement
  si la page n'a encore aucune vidéo repérée (« Lancer la vidéo de ce lien »). Ailleurs, appui long d'origine.
  « Trouver la vidéo » reste dans le message « Vidéo pas encore repérée ».

## 2026-11-27 — Appui long sur une vidéo ; essais du logo de chaîne
**Fait**
- Appui long sur une vidéo de la page (élément <video>, ou ce qui la recouvre) : « Lancer cette vidéo » (celle déjà
  repérée part tout de suite, sinon recherche). Signalé par la page elle-même (événement `contextmenu`), donc le
  texte garde sa sélection. Vérifié sur émulateur (page de test : menu ; ARD avant lecture : sélection du texte).
- Widget : tuile claire derrière les logos en partie noirs (`Logos.darkShare` > 18 %), pour France 5 et pareils.
  Pas revu à l'écran.
- Logo de chaîne dans le lecteur : 4 présentations à l'essai (`LogoStyle` : tuile, détouré, liseré blanc, verre
  dépoli), réglables depuis l'ordinateur (`--es castor_logo_style STICKER`). Planche : `docs/design/logos-variantes.png`.
  Par défaut : la tuile, en attendant le choix de Guillaume.

## 2026-11-27 — Logo de chaîne : liseré adaptatif, halo doux
**Fait**
- Liseré (option C) adaptatif : blanc autour d'un logo sombre, gris très foncé autour d'un logo surtout blanc
  (`Logos.edgeColor`, part de pixels très clairs > 50 %). Nouvelle option E « halo doux » (`LogoStyle.GLOW`) : masque
  du logo flouté, même couleur adaptative. B (détouré seul) et D (verre dépoli) écartés par Guillaume.
- Planche `docs/design/logos-variantes-2.png` : A, C, E sur France 5, Antenne Réunion, Novo 19, Paris Première, 6ter,
  BFM TV, BFM Alsace (portrait et plein écran). Les logos qui ont leur propre fond (BFM TV, Antenne Réunion,
  Paris Première en partie) restent des blocs dans toutes les options.
- Par défaut : la tuile (A), en attendant le choix.

## 2026-11-27 — Logo de chaîne : on garde la tuile
**Décision de Guillaume** : la tuile (bloc coloré) reste partout ; plus professionnelle, elle met le logo en valeur.
Liseré et halo « font bidouille ». Code d'essai retiré (`LogoStyle`, liseré, halo, réglage caché) ; les planches
restent dans `docs/design/` pour mémoire. Gardé : tuile claire du widget pour les logos sombres (`Logos.darkShare`).

## 2026-11-27 — Nettoyage du code
**Fait** (aucun changement de comportement)
- Navigateur séparé en deux : logique `browser/BrowserController.kt` (≈ 500 lignes) et écran `browser/BrowserScreen.kt`
  (≈ 530 lignes), au lieu d'un fichier de 1 000 lignes.
- `cast/Castor.kt` : vérification de la source sortie dans `cast/SourceCheck.kt` ; repères de sections ajoutés
  (sous-titres, déplacement et direct, langue) ; commentaire « Arrêter » remis au-dessus de `stop()`. Le cœur
  (télé ou téléphone, envoi) reste groupé : trop imbriqué pour être coupé sans risque.
- Recherche de code mort : aucune fonction inutilisée (hors tests et rappels d'Android). Analyse Android :
  0 erreur (traductions d'ARD, ZDF, RTVE ajoutées dans 15 langues ; aperçu de widget aplati ; fuites de contexte
  documentées : ce sont des contextes d'application).
- README réécrit (fonctions actuelles, 23 langues, Google Cast, carte du code « Où est quoi »).
- Planches de design sorties du dépôt : `~/Dev/Gestion de projet/Universal TV Cast/design/` (les mentions
  `docs/design/` plus haut désignent désormais ce dossier).
- Essai sur émulateur après coup : vidéo Archive repérée et reprise, chaîne France 5 lue.

**Pas fait**
- Suggestions de style de l'analyse (UseKtx…) et mises à jour de bibliothèques : sans effet, ou à faire à part.

## 2026-11-27 — Fin du nom « Castor » dans le code
**Fait**
- Paquet du code `studio.rollando.castor` → `studio.rollando.tvcast` (dossiers main, play, libre, test) ;
  `Castor` → `TvCast` (objet central, `TvCastApp`, `TvCastApplication`, `TvCastTheme`, `Theme.TvCast`, pont
  JavaScript `TvCastBridge`) ; étiquettes du journal Android `TvCast…` ; verrous et fils `tvcast-…`.
- Gardé exprès : l'**identifiant de l'appli** `studio.rollando.castor` (applicationId). Le changer en ferait une
  autre appli pour Android et le Play Store : désinstallation, historique perdu, nouvelle fiche. Invisible pour
  les utilisateurs. Les fichiers de données (library, iptv, epg…) n'avaient pas le nom : rien à migrer.
- Vérifié sur émulateur (installation par-dessus l'ancienne : historique gardé, vidéo repérée et reprise).
- Note : les journaux plus haut citent encore `Castor.kt`, `CastorApp.kt`, `castor/…` : ce sont désormais
  `TvCast.kt`, `TvCastApp.kt`, `tvcast/…`.

## 2026-11-27 — Identifiant de l'appli : com.rollandostudio.universaltvcast
**Fait**
- applicationId et namespace `studio.rollando.castor` → `com.rollandostudio.universaltvcast`, selon la convention du
  studio (`~/Administratif/Rollando Studio/play-console/convention-identifiants.md`, ligne ajoutée). Code rangé sous
  le même nom : `app/src/*/java/com/rollandostudio/universaltvcast/` (au lieu de `studio/rollando/tvcast`).
  Lien de partage (Play Store) mis à jour. Possible sans dégât car rien n'est publié.
- Vérifié sur émulateur : installation neuve, vidéo repérée et lue.
- Pour Android c'est une nouvelle appli : sur le téléphone de Guillaume, l'ancienne (`studio.rollando.castor`) reste
  installée à côté, avec son historique ; à désinstaller par lui quand il veut.

## 2026-11-27 — Repère de la tuile « Lien » plus doux
- Fait : la tuile « Coller un lien » (montrée depuis les chaînes gratuites) n'a plus de contour orange ; la lueur
  s'allume en fondu (0,45 s) et s'éteint en fondu (1,1 s) au lieu de disparaître d'un coup. Installé sur le téléphone.
- Pas fait : rien.

## 2026-11-27 — Réseau (NAS, ordinateurs) et album intelligent
- Fait :
  - Accueil : Sites web, Album, **Réseau**, Coller un lien (la tuile Vidéos disparaît, l'Album fait les deux).
  - Album : une vidéo seule se lit comme une vidéo ; plusieurs éléments lancent le diaporama.
  - Réseau : serveurs multimédias DLNA trouvés tout seuls (recherche SSDP), dossiers partagés SMB (sondage du port
    445 + nom NetBIOS), ajout à la main (« 192.168.1.40 », « \\PC\Films », « nas:8200 »), connexion avec
    identifiant retenu (mot de passe chiffré par le Keystore), oublier un appareil (appui long), aide Windows / Mac / NAS.
  - Fichiers SMB lus par `SmbProvider` (adresse `content://`, lecture à la demande, rien n'est copié) : relais vers la
    télé, lecteur du téléphone et sous-titres marchent sans changement.
  - jcifs-ng 2.1.10 (SMB 1 à 3.0.2 ; la 3.1.1 échouait à vérifier la signature). Appli : 4,9 → 6,6 Mo (Play).
  - Ménage : les enregistrements de direct laissés par une appli fermée de force sont effacés au démarrage.
  - Textes en 23 langues ; tests `LanTest`.
  - Vérifié sur émulateur : faux NAS DLNA (Browse, ordre naturel, lecture), faux partage SMB protégé (connexion,
    dossiers, lecture sur le téléphone, envoi à la fausse télé, mot de passe retenu après redémarrage).
- Pas fait / pas vérifié :
  - Vrai Windows, vrai Mac, vrai NAS, vraie recherche sur le Wi-Fi (l'émulateur ne voit pas la diffusion du réseau).
  - Liste des partages sur un port autre que 445 (jcifs-ng passe toujours par 445 pour la demander) : donner le
    partage à la main dans ce cas.
  - Photos d'un serveur DLNA (masquées) ; vidéos du réseau absentes de « Reprendre » (comme les vidéos du téléphone).

## 2026-11-27 — Notifications demandées au bon moment
- Fait : plus de demande d'autorisation des notifications à l'ouverture de l'appli. Pendant une lecture, une carte
  « Ta télécommande dans les notifications » explique à quoi elles servent (pause, ±10 s, arrêt dans les
  notifications et sur l'écran verrouillé ; jamais de pub ni de message), avec « Afficher la télécommande »
  (demande d'Android) ou « Non merci ». Un refus est respecté : la carte ne revient plus. Une carte à la fois
  (la carte batterie vient après). Textes en 23 langues. Vérifié sur émulateur (installation neuve).
- Pas fait : rien.

## 2026-11-27 — Aide Réseau dépliable, Linux ajouté
- Fait : dans « Regarder les vidéos de ton ordinateur », Windows, Mac, Linux et NAS sont des blocs repliés qu'on
  déplie au besoin. Nouveau bloc Linux (partage multimédia GNOME, ou partage réseau local + smbpasswd), 23 langues.
  Vérifié sur émulateur.
- Pas fait : rien.

## 2026-11-27 — Dossiers du réseau en favoris
- Fait : ★ dans un dossier ouvert du Réseau (NAS, ordinateur) ; les dossiers étoilés ressortent sur l'accueil dans
  « Mes favoris » (avant les sites ; la rangée garde « Mes sites » tant qu'aucun dossier n'est en favori), ouverts
  d'un appui directement dans le dossier, retirés par appui long. 30 au plus, gardés dans `LanStore`.
  Titre « Mes favoris » en 23 langues. Vérifié sur émulateur avec le faux NAS du PC.
- Pas fait : rien.

## 2026-11-27 — Favoris réseau : appareil entier, retour, fil d'Ariane
- Fait : ★ aussi sur l'appareil entier (NAS, ordinateur ; tuile avec son icône). Arrivé par un favori, « retour »
  au premier niveau ramène à l'accueil. Fil d'Ariane sous le titre (« NAS › Séries › Saison 1 »), chaque étape
  touchable pour y remonter, y compris jusqu'à l'appareil quand on est entré par un dossier favori. Vérifié sur émulateur.
- Pas fait : rien.

## 2026-11-27 — Vidéothèque du réseau
- Fait :
  - Mosaïque d'affiches : dossiers d'abord (affiche de la série ou du film quand le nom est reconnu), puis les films.
    Dossier d'épisodes → série : affiche et titre, saisons, épisodes avec image et vrai titre (« 1. Pilot »).
  - Informations dans l'ordre demandé par Guillaume : balises du fichier (titre, année, jaquette intégrée, lues par
    Android sans tout télécharger), images posées à côté (poster.jpg, Film.jpg…), nom du fichier, puis l'annuaire de
    Stremio en complément (réglage « Affiches des films », éteint = rien ne part et le cache est vidé).
  - Tri (nom, ajoutés récemment, année) et « masquer les vus », retenus ; coche « vu » et barre d'avancement.
  - Vidéos du réseau dans « Reprendre » (épisode suivant proposé quand le précédent est fini), « Épisode suivant »
    dans l'ordre du dossier, reprise à la bonne position. Avant de relancer : vraie demande à l'appareil ; éteint →
    « NAS … ne répond pas. Vérifie qu'il est allumé et sur le même Wi-Fi. » (23 langues).
  - Mémoire bornée : réponses de l'annuaire 600, balises 600, vidéos retenues 300, « vu » 800, jaquettes 25 Mo.
  - Vérifié sur émulateur avec de vrais noms (Dune, Matrix, Amélie, Oppenheimer, Interstellar, Breaking Bad, The Office).
- Pas fait / pas vérifié : jaquettes intégrées et balises sur de vrais fichiers (les fichiers de test n'en ont pas) ;
  vrai NAS Synology / Plex / Jellyfin ; photos d'un serveur DLNA toujours masquées.

## 2026-11-27 — Essai avec les vrais films du disque T5 et un fichier à balises
- Fait : les 4 films du disque Samsung T5 (noms bruités « …MULTi.VFQ.2160p…Wawacity… ») sont reconnus avec affiche
  et année. Un fichier au nom illisible (VID_…mp4) avec titre, année et jaquette intégrés s'affiche par ses balises.
  Corrigé : le titre écrit dans le fichier passe avant celui de l'annuaire ; « Épisode suivant » seulement entre
  épisodes (plus entre deux films d'un même dossier).
- Pas fait : rien.

## 2026-11-27 — Vidéothèque : sens du tri, genres, note, « Au hasard »
- Fait : tri comme l'explorateur Windows (flèche ↓ croissant / ↑ décroissant à côté du tri choisi ; retoucher le
  tri inverse ; nouveau tri dans son sens naturel : nom A→Z, ajout / année / note les plus récents ou mieux notés
  d'abord ; sans valeur toujours à la fin). Nouveau tri « Note ». Note ★ IMDb sous chaque affiche. Puces de genres
  (traduits, 21 genres en 23 langues, tirés de la fiche du film, gardée) pour filtrer, et « Au hasard » (un film
  pas encore vu parmi ceux affichés). Vérifié sur émulateur.
- Pas fait : rien.

## 2026-11-27 — Vue série dans le dossier de la série
- Fait : un dossier de série (« Breaking Bad » avec « Saison 1 », « Saison 2 ») s'affiche en vue série : affiche et
  titre, puis chaque saison en bloc dépliable (nombre d'épisodes, combien sont vus) avec ses épisodes. La première
  saison qui reste à voir est ouverte d'office. « Épisode suivant » passe d'une saison à l'autre (vérifié S01E03 →
  S02E01). Pluriel « épisodes » en 23 langues. Vérifié sur émulateur.
- Pas fait : rien.

## 2026-11-27 — Télé allumée vue « éteinte ? », sous-titres intégrés sur le téléphone
- Fait :
  - La Philips 55OLED760 (192.168.1.66) ne répond jamais à la recherche SSDP, même allumée : elle restait « Ne répond
    pas : éteinte ? ». Désormais : une télé trouvée qui lit ou est en pause (GetTransportInfo PLAYING /
    PAUSED_PLAYBACK) est marquée allumée ; la télé où la vidéo passe n'est jamais marquée « éteinte ? » ; ouvrir la
    liste des télés relance la recherche (l'état n'est plus celui d'avant l'allumage).
  - Sous-titres intégrés à la vidéo (MKV, MP4) lus sur le téléphone : la carte Sous-titres liste les pistes (langue,
    nom) et « Aucun », au lieu de « choisissez-les sur la télé ». Vérifié sur émulateur avec un MKV fr + en.
- Pas fait / pas vérifié : la correction « allumée » sur la vraie télé (Guillaume) ; une télé allumée mais à l'arrêt
  (rien en lecture) reste vue par la recherche seule.

## 2026-11-27 — Guidage « Coller un lien » aussi pour un habitué
- Fait : sur l'accueil d'un habitué (Reprendre, favoris…), « Coller un lien » de la carte Chaînes TV gratuites ne
  saute plus directement à la fenêtre : l'accueil amène la tuile « Lien » à l'écran et la fait briller (même lueur en
  fondu que la grande tuile du nouveau venu). Vérifié sur émulateur.
- Pas fait : rien.

## 2026-11-27 — Flow (Arte) figé sur la télé après quelques secondes
- Cause (journaux du téléphone + flux relayé analysé avec ffprobe) : Arte sert désormais ses vidéos en MP4 par
  morceaux (CMAF) avec le son à part, et propose du HEVC. La Philips ne lit pas le HLS, donc flux continu : le relais
  choisissait la variante HEVC (1080p) et ne recollait pas le son (fusion faite seulement pour le TS). La télé
  affichait quelques secondes puis se figeait (compteur qui avance, 1,3 Mo en attente sur la connexion).
- Fait : choix de variante H.264 d'abord (HEVC seulement s'il n'y a rien d'autre) ; nouveau `Fmp4Merge` qui recolle
  le son au MP4 fragmenté (en-tête à deux pistes, fragments renumérotés, son calé dans le temps comme pour le TS, ce
  qui absorbe l'écart 5,991 / 6,000 s des morceaux d'Arte). Vérifié sur les vrais morceaux de Flow à 2682 s :
  H.264 + AAC, mêmes horodatages, décodage complet sans erreur (test `Fmp4MergeTest`, avec FMP4_SAMPLES).
- Pas vérifié : la lecture sur la vraie télé (attendre l'essai de Guillaume).

## 2026-11-27 — Audit des formats : DASH, coupures pub, sous-titres des diffuseurs, IPTV, chaînes en favoris
- Fait :
  - Coupures HLS (#EXT-X-DISCONTINUITY : pubs insérées, pré-roll) : `TsClock` (PTS/DTS/PCR) et `Fmp4Clock` (tfdt)
    recalent l'horloge du flux continu et de l'enregistrement des directs. Testé : morceau à 5000 s recollé à la suite.
  - DASH sans DRM (`Dash`) traduit en liste interne : SegmentTemplate (Number, Time, SegmentTimeline), SegmentList,
    SegmentBase, index dans le fichier (sidx simple et à plusieurs niveaux). Télé : flux continu MP4 image + son
    (`Fmp4Merge`) ; téléphone : module DASH de Media3 ; pistes son du MPD ; directs DASH sur le téléphone seulement.
    Testé sur 7 manifestes publics (Akamai, DASH-IF Netflix/Sony, Shaka, Unified Streaming) et sur émulateur
    (lecture téléphone, 5 langues, sous-titres, envoi à la fausse télé).
  - Sous-titres : TTML / EBU-TT-D / IMSC → SRT ; WebVTT HLS découpé recollé (X-TIMESTAMP-MAP) ; sous-titres DASH en
    fichier ou en MP4 (wvtt, stpp, `Mp4Text`), répliques coupées refusionnées. Sur le téléphone, seuls les sous-titres
    choisis dans la carte s'affichent (le lecteur n'en impose plus d'autres).
  - IPTV : listes acceptant UDP / RTP multicast (relayés en HTTP par le téléphone, à la télé et à son lecteur) et
    RTSP / RTMP (téléphone seulement, message « Ce flux se lit sur le téléphone »). Modules RTSP et RTMP de Media3.
  - Chaînes en favoris (★, appui long sur une chaîne de l'accueil ou de la mosaïque) dans « Mes favoris ».
  - Nom technique « dash.mpd » plus pris pour un titre de film. Appli Play : 6,7 → 7,2 Mo.
- Pas vérifié : multicast UDP/RTP (l'émulateur ne reçoit pas le multicast du PC), RTSP / RTMP (pas de serveur de
  test), coupures pub sur une vraie chaîne, étoile sur les chaînes à l'écran (compilé, pas essayé).

## 2026-11-27 — « Passer l'intro / le récap / le générique »
- Fait : `Skips` cherche les passages dans cet ordre : chapitres du fichier MKV (« Opening », « OP », « Ending »,
  « Générique »…, `MkvProbe.chapters`), TheIntroDB (séries, par IMDb + saison + épisode, gratuit sans clé), AniSkip
  (animés, MyAnimeList trouvé par Kitsu ; écarté si la durée de l'épisode ne concorde pas). Bouton ambré au-dessus
  de la barre (et en plein écran) pendant le passage : « Passer l'intro », « Passer le récap », « Passer le
  générique », ou « Épisode suivant » pendant le générique de fin quand le suivant est connu. Même bouton que l'on
  regarde sur le téléphone ou sur la télé (déplacement de la lecture). Textes en 23 langues.
  Vérifié en vrai : Breaking Bad S01E02 (intro 5:14–5:31), Frieren ép. 1 et Jujutsu Kaisen S2E3 (OP/ED), MKV à
  chapitres sur émulateur (bouton affiché, saut 3 s → 9 s).
- Corrigé en route : l'annuaire renvoyait n'importe quel titre (« Mon Anime » → « I Love You, Man ») : un mot
  important en commun est maintenant exigé (cache des titres renouvelé) ; un titre sans extension (DLNA,
  « Mon.Anime.S01E01 ») perdait son « S01E01 » ; lecture des chapitres tolérante à un serveur qui coupe tôt.
- Pas vérifié : le bouton « Épisode suivant » pendant le générique de fin à l'écran (même code) ; sur la vraie télé.

## 2026-11-27 — Idée notée : pub discrète + premium
- Noté dans `~/Dev/Gestion de projet/Universal TV Cast/idees-plus-tard.md` : si un jour Guillaume veut un revenu,
  une seule bannière non bloquante (accueil), achat unique pour l'enlever, version libre sans pub. Pas d'actualité.

## 2026-11-27 — Noter l'appli (nouvel incontournable du studio)
- Fait : ligne « Noter l'appli » dans les réglages, juste après « Partager » (ouvre la fiche Play), et fenêtre
  officielle d'avis de Google (`review-ktx`, version Play seulement) proposée au calme : en revenant à l'accueil,
  rien en lecture, après 3 vidéos regardées 10 min ou plus sur 2 jours, appli installée depuis 3 jours ; 3 fois au
  plus, espacées de 4 mois (`data/ReviewPrompt.kt`). Aucune question avant, aucune récompense (règles Google).
  Version libre : ni ligne ni fenêtre. Textes en 23 langues.
  Standard du studio passé à 4 incontournables (`standard-incontournables.md` § 4, tableau, `~/Dev/CLAUDE.md`).
- Pas vérifié : la fenêtre de Google elle-même (elle n'apparaît que pour une appli installée depuis le Play Store).

## 2026-11-27 — Image dans l'image (gratuit) et pack soutien (cosmétique)
- Image dans l'image (commit précédent) : vidéo du téléphone en petite fenêtre en quittant l'appli, ±10 s et pause.
  Gratuit pour tout le monde (décision de Guillaume).
- Pack soutien : achat unique sur Google Play (`billing-ktx` 9.1.0, produit `pack_soutien`, confirmé auprès de
  Google, revérifié à chaque ouverture, retiré si remboursé). Version libre : tout ouvert, sans bibliothèque de
  paiement. Version de débogage : ouvert. Seule source de revenu : Google Play (pas de Ko-fi, etc.).
- Il ouvre « Personnalisation » (en tête des réglages, visible par tous, grisé sans le pack avec le bouton
  « Soutenir · prix ») : 6 couleurs d'accent (thème de toute l'appli), noir intégral OLED, écran d'attente de la télé
  au choix (classique coloré, photo du téléphone en plein écran avec heure, grande horloge avec date), message perso,
  « écran vivant » (l'image est renvoyée à la télé chaque minute : heure à jour, photos qui défilent), 5 icônes
  d'appli (alias du lanceur, posées en quittant l'appli : Android ferme la tâche lancée par l'ancienne icône),
  bouton « Voir sur la télé ». Photos copiées réduites (1920 px, 12 au plus) dans l'appli. Textes en 23 langues.
- Vérifié sur émulateur (débogage) : couleurs et OLED appliqués à toute l'appli, aperçu horloge + message, photo
  choisie dans le sélecteur d'Android et aperçu, changement d'icône sans fermer l'appli puis relance par la
  nouvelle icône.
- Pas vérifié : l'achat réel (le produit `pack_soutien` est à créer par Guillaume dans la Play Console, avec un prix ;
  les testeurs de licence l'achètent gratuitement), l'écran d'attente vivant sur la vraie télé.
- À faire avant publication : la politique de confidentialité doit mentionner l'achat via Google Play.

## 2026-11-27 — Films Dolby Vision refusés par la télé (Babylon)
- Constat : Babylon (MKV 4K HEVC, Dolby Vision profil 8.1 + HDR10+, son E-AC-3 / Atmos) : la Philips lit le début
  du fichier puis s'arrête (durée 0:00:00) ; l'appli renvoyait la vidéo en boucle. Sur le téléphone, beaucoup
  d'images sautées et le son jeté par le décodeur.
- Essais depuis le PC vers la télé (extraits de 90 s) : MKV d'origine, MKV une seule piste audio, MKV son AAC
  → refusés ; MKV sans Dolby Vision, TS (avec ou sans Dolby Vision), MP4 → lus. Puis : même MKV d'origine dont
  seule la déclaration Dolby Vision de l'en-tête (BlockAdditionMapping dvvC, 66 octets) est remplacée par un
  élément vide de même taille → lu, deux fois sur deux. C'est donc cette déclaration qui fait refuser le fichier.
- Fait : le relais masque cette déclaration au passage pour les télés DLNA (`MkvProbe.dolbyVisionMask`,
  `ProxyServer.patched`), même longueur, donc plages et avance rapide intactes ; image en HDR10 (couche de base).
  Pas pour le profil 5 (sans couche de base lisible), ni pour Google Cast. Tests `DolbyVisionMaskTest`, dont un
  sur le vrai film : flux corrigé identique au fichier accepté par la télé.
- Pas vérifié : la lecture du film entier depuis le téléphone (à relancer par Guillaume) ; l'image et le son à
  l'écran (seul l'état « lecture » de la télé a été relevé). Pas fait : message clair quand une télé refuse un
  fichier, au lieu de le renvoyer.

## 2026-11-27 — Télé allumée mais pas proposée
- Constat : la Philips ne répond jamais à la recherche réseau ; au repos (allumée, rien en lecture) l'appli la
  croyait éteinte. Le bouton « Regarder sur la télé » n'apparaissait qu'avec une télé « allumée » ; et même la
  télé demandée à la main, la recherche finie sans télé « allumée », la vidéo repartait seule sur le téléphone.
- Fait : toute télé déjà vue sur le Wi-Fi est proposée (bouton « Regarder sur la télé » sur l'écran de lecture,
  même pendant la lecture sur le téléphone, qui ouvre le choix de la télé) ; le téléphone reste le choix par défaut
  à l'ouverture d'une vidéo sans télé repérée allumée, mais plus jamais après que l'utilisateur a demandé la télé.
- Relevé pour plus tard (télé allumée, au repos) : Cast `:8008/setup/eureka_info` répond, JointSpace
  `:1925/6/system` répond (`/6/powerstate` exige l'appairage), AirPlay `:7000/info` statusFlags=580. À comparer
  avec la télé en veille pour savoir la reconnaître allumée sans qu'elle lise. Le téléphone ne voit pas non plus
  la télé en Google Cast (« appareils Cast : aucun ») alors qu'elle l'a : à creuser.

## 2026-11-28 — Reconnaître la Philips allumée ou en veille
- Relevé (télé allumée au repos, puis en veille à la télécommande) : en veille, le récepteur DLNA, AirPlay,
  l'interface Philips (1925) et le ping répondent toujours, et le DLNA accepte même une vidéo sans rien montrer.
  Seul le service Google Cast (`:8008/setup/eureka_info`) se ferme (connexion refusée, 4 fois sur 4).
- Fait : une télé au repos dont le service Cast est ouvert est reconnue allumée (choisie d'office comme les
  autres) ; l'appli retient les télés où elle l'a déjà vu ouvert (`Library.castHosts`) et, s'il est fermé au moment
  d'envoyer, n'envoie rien et dit « … est en veille. Allume-la avec sa télécommande, puis réessaie. » (23 langues).
- Essai : un paquet Wake-on-LAN envoyé du PC (adresse matérielle lue dans la table ARP du PC) a été suivi du
  retour du service Cast 9 s plus tard (à confirmer : télé rallumée par le paquet ou par Guillaume ?). Une appli
  Android ne peut pas lire l'adresse matérielle (table ARP interdite) et la télé ne la donne nulle part (DLNA,
  Cast, AirPlay, JointSpace, DIAL) : pas d'« Allumer la télé » pour l'instant.
- Pas vérifié sur le téléphone : télé allumée choisie d'office, message de veille.

## 2026-11-28 — Seules les télés allumées sont proposées (comme YouTube)
- Fait : la liste des télés, le bouton « Regarder sur la télé » et la télé choisie ne montrent plus que les
  appareils allumés : Google Cast (Chromecast, Google TV, Android TV) tels que les annonce le réseau ; télés DLNA
  qui répondent à la recherche, ou (Philips Titan OS) qui lisent ou ont leur service Cast ouvert. Une télé éteinte
  disparaît et n'est plus affichée comme connectée ; pendant que l'appli est ouverte, une Philips qui s'éteint ou
  s'allume est revue toutes les 15 s ; au retour dans l'appli, la recherche est relancée même sans télé connue.
  Remplace le correctif de la veille (« toute télé déjà vue proposée »).
- Constat : la Philips a le service Google Cast (8008/8009) mais ne s'annonce pas en mDNS (`_googlecast._tcp`
  sans réponse, AirPlay oui) : Android ne peut pas la voir en Cast ; elle passe donc par le DLNA.
- Retiré avant commit : un journal de l'appli par `logcat` sur le téléphone (Android 13+ affiche une fenêtre
  « autoriser l'accès aux journaux ») ; à refaire en écrivant soi-même ses lignes dans un fichier.
- Vérifié sur le téléphone : télé en veille → aucune télé proposée. Pas vérifié : la télé qui apparaît à
  l'allumage pendant que l'appli est ouverte ; Fire TV (sans Cast ni DLNA d'origine, voir README).

## 2026-11-28 — Voix des MKV au choix ; double appui plus discret
- Constat : Babylon a deux voix (« French VFQ » par défaut, « English », E-AC-3 5.1) ; l'appli ne proposait le
  choix de la langue que pour le HLS / DASH.
- Fait : les voix d'un MKV sont lues dans son en-tête (`MkvProbe.audioTracks`) et proposées dans la carte
  « Langue ». Sur le téléphone, ExoPlayer change de piste. Sur la télé (DLNA, qui lit toujours la première voix) :
  le relais transforme au passage, dans l'en-tête, les autres pistes son en pistes de « métadonnées » que la télé
  ignore (1 octet par piste, rien ne bouge dans le fichier ; `MkvProbe.keepOnlyAudio`), cumulé avec le masquage
  Dolby Vision. Vérifié : sur l'extrait de Babylon, ffprobe ne voit plus que la voix anglaise et la décode ; sur
  émulateur (MKV léger à deux voix), menu « Langue » affiché et voix anglaise choisie par le lecteur.
- Double appui sur la vidéo : plus d'icône ±10 au milieu (doublon des boutons), seulement l'onde sous le doigt et
  le « +10 » qui en sort et s'additionne. Vérifié par captures sur émulateur.
- Pas vérifié : la voix anglaise à l'oreille sur la Philips (télé éteinte pendant les essais).

## 2026-11-28 — Langue au choix pour tous les formats
- Constat : le correctif MKV précédent (piste écartée déclassée en « métadonnées ») ne suffit pas : GStreamer (le
  lecteur des Philips Titan OS) reconnaît la piste son à son codec et voyait encore les deux voix.
- Fait, côté télé DLNA (`proxy/Voices.kt`, `MkvProbe.keepOnlyAudio`, `ProxyServer.patched`) :
  - MKV / WebM : la déclaration (TrackEntry) des voix écartées est remplacée par un élément vide de même longueur ;
    GStreamer ne voit plus qu'une voix (vérifié avec gst-discoverer sur l'extrait de Babylon).
  - MP4 / MOV : la boîte « trak » des voix écartées devient « free » (4 octets), « moov » au début ou à la fin.
  - TS : la PMT (répétée dans tout le fichier) est réécrite sans les voix écartées (CRC recalculé) et leurs paquets
    deviennent des paquets vides (PID 0x1FFF), filtre en continu qui tolère un départ au milieu d'un paquet.
  - HLS et DASH : déjà au choix (pistes de la liste / du manifeste).
- Côté téléphone : voix lues à l'ouverture (MKV, MP4, TS) ou, pour les autres formats, signalées par le lecteur ;
  choix par nom, puis langue (codes courts ou longs), puis rang.
- Corrigé en route : avec un envoi « par blocs » (sans taille annoncée), la correction du relais s'appliquait après
  le découpage en blocs au lieu du contenu.
- Vérifié : tests `VoicesTest` / `MkvAudioTest` sur fichiers réels (ffprobe / ffmpeg : seule la voix anglaise reste et
  se décode, image intacte) ; émulateur : voix proposées pour MP4 et TS servis par le réseau, voix anglaise choisie
  sur le téléphone. Pas vérifié : à l'oreille sur la Philips (télé éteinte), le démuxeur TS de GStreamer (absent du PC).

## 2026-11-28 — Cartes « Langue » et « Sous-titres » identiques
- Fait : une seule ligne commune (`OptionRow`) : icône, titre, choix en cours, un appui ouvre la liste ; même fond,
  même forme, même hauteur. La flèche des sous-titres est retirée ; le bouton « Décalage » reste en bout de ligne
  une fois un sous-titre choisi. Vérifié par capture sur émulateur.

## 2026-11-28 — Voix d'un fichier sur la télé : choisies avec la télécommande
- Constat (Guillaume) : changer de voix depuis le téléphone pendant la lecture sur la télé bloquait la Philips :
  elle reprenait à l'endroit voulu puis cessait de lire (en-tête MKV dont une voix était effacée). Et la télé
  propose elle-même les voix du fichier, comme les sous-titres intégrés.
- Fait : plus aucune retouche des voix par le relais (retirée pour MKV, MP4, TS ; seul le masquage Dolby Vision
  reste). Sur la télé, la carte « Langue » d'un fichier liste ses voix et, au toucher, dit « Choisis-la avec la
  télécommande de la télé » (23 langues). Sur le téléphone, le choix reste comme avant. HLS / DASH : inchangés
  (choix depuis le téléphone, la télé ne voit qu'un flux).

## 2026-11-28 — À tester sur un appareil Google Cast (Chromecast, Google TV)
- Tous les essais télé sont faits sur la Philips Titan OS (le cas le plus difficile : pas d'annonce Cast, DLNA
  capricieux). À vérifier sur un vrai appareil Cast, dès que Guillaume en a un sous la main : apparition / disparition
  selon allumé ou éteint, lecture des MKV / MP4 (Dolby Vision, Atmos), sous-titres, et surtout la langue d'un
  fichier : la carte « Langue » renvoie à la télécommande, ce qui ne marche sans doute pas sur Cast (piloter la voix
  par Cast, ou dire « voix d'origine »).

## 2026-11-28 — Retouches visuelles : accueil, lecture, vidéothèque
- Accueil : « Mes favoris » juste sous « Reprendre », les chaînes ensuite ; chaque titre de rubrique collé à son
  contenu (même élément de liste, lien « Tout voir » compact), écart plus grand entre rubriques pour la hiérarchie.
- Écran de lecture : éléments resserrés (12 dp au lieu de 16), « Langue » et « Sous-titres » rapprochés (8 dp).
- Vidéothèque du réseau : affiches seules par défaut, comme les applis de streaming (le titre n'est écrit que sur
  une jaquette sans image, et sous un dossier « Saison ») ; badge en haut à droite de l'affiche avec l'année (tri
  par année) ou la note (tri par note), la coche « vu » passe alors à gauche ; option « Titres sous les affiches »
  dans le menu de tri pour revoir titre, année et note (23 langues). « Reprendre » garde ses titres (les images
  des épisodes en cours ne les montrent pas toujours). Vérifié par captures sur émulateur.

## 2026-11-28 — Favoris du réseau personnalisables
- Fait : un dossier ou un appareil du réseau en favori peut recevoir un nom, une icône (dossier, films, séries,
  vidéos, enfants, musique, photos, sport, étoile) et une couleur (celle de l'appli ou 8 autres). Proposé à l'ajout
  (fenêtre « Ajouté aux favoris », « Garder tel quel » ou « Enregistrer », nom du dossier par défaut) et à l'appui
  long sur le favori de l'accueil (« Personnaliser » / « Retirer des favoris »). Enregistré avec le favori
  (`LanStore.customizeFolder`). Fenêtre défilable, clavier refermé par « OK ». Textes en 23 langues.
- Vérifié sur émulateur : « Films » devenu « Cinema », icône clap orange sur l'accueil ; fenêtre à l'ajout.

## 2026-11-28 — Accueil plus « pro » (entre Netflix et Canal+)
- D'après les captures de Netflix et Canal+ envoyées par Guillaume : titres de rubrique en gras, plus grands
  (20 sp), collés à leur contenu, « Tout voir » en simple lien coloré ; même titre partout (`SectionTitle`).
- Carte « Reprendre » : image 16:9 arrondie au premier plan, sans cadre autour ni pastille, barre d'avancement
  dans l'image, titre en gras puis l'épisode (ou « Reprendre ») en gris dessous.
- Liens « Listes de chaînes » / « Parcourir les fichiers » resserrés (zone tactile 40 dp).
- Favori : à l'ajout, seul « Enregistrer » (« Garder tel quel » retiré) ; champ du nom au style de l'appli (fond
  plein arrondi, sans contour).

## 2026-11-28 — « Mes favoris » : seulement ce que l'utilisateur y met, dans son ordre
- Un site d'où vient une vidéo (Blender…) n'entre plus tout seul dans les favoris (accueil, navigateur, widget) :
  seuls les sites mis en favori par l'utilisateur. Plus d'étoile sur les tuiles de site.
- Ordre commun aux dossiers du réseau, chaînes et sites (`Library.favOrder`) : le dernier ajouté à gauche ;
  « Déplacer à gauche / à droite » à l'appui long. Premier affichage : l'ordre d'avant, enregistré.
- « Renommer » un site ou une chaîne en favori (nom gardé à part du titre de la page) ; les dossiers ont déjà
  « Personnaliser ».
- « Reprendre » : plus de mise en favori ni d'étoile ; l'appui long ne propose que « Retirer ».
- Pas fait (idée de Guillaume, facultative) : proposer d'ajouter le site source en favori à la fin d'un épisode.
- Vérifié sur émulateur : « Déplacer à gauche » sur le NAS.

## 2026-11-28 — « Mes favoris » en tuiles
- Une seule tuile pour les trois sortes de favoris (`FavTileFrame`) : rectangle arrondi (176 × 64 dp) au fond
  des tuiles de l'accueil, image à gauche (icône du dossier à sa couleur, logo de la chaîne, icône du site), nom en
  gras et ce que c'est dessous (appareil du dossier ou « Réseau », « Chaîne TV », adresse du site). Appui long :
  personnaliser / renommer, déplacer, retirer. Vérifié sur émulateur avec un site (Arte, ajouté à gauche) et le NAS.
- Pas vérifié à l'écran : une chaîne en favori (pas de liste de chaînes sur l'émulateur).

## 2026-11-28 — Ondes de diffusion et zapper
- Cadre par défaut (vidéo sans vignette) : les ondes étaient dessinées dans une boîte plus petite qu'elles (un mince
  anneau écrasé). Elles ont maintenant leur taille propre et s'étendent sur tout le cadre (coupées par ses bords),
  avec un halo ; la télé est posée dans un disque.
- Chaîne en lecture sur la télé : les ondes passent derrière le logo (ou le nom), sur le fond de la chaîne
  (`ChannelArt(underlay)`), sombres sur un fond clair, claires sinon.
- Zapper : la rangée de chaînes déborde de la marge de l'écran et défile bord à bord (plus de coupure nette).
- Vérifié sur émulateur avec la fausse télé : cadre par défaut et en-tête de chaîne (sans logo). Pas vu : un vrai
  logo détouré dessus, le zapper rempli (pas de liste de chaînes sur l'émulateur).
- Corrigé dans la foulée (retour de Guillaume : tuiles trop larges, 2 favoris visibles) : les favoris prennent le
  format exact des tuiles de chaînes (16:10, 96 dp, même rangée serrée) : une chaîne garde son logo tel quel ; un
  dossier ou un site a un fond en dégradé à sa couleur (choisie, ou tirée du nom du site), son icône et son nom en
  blanc. Quatre tuiles visibles sur la largeur.

## 2026-11-28 — Ondes revenues ; accueil encore resserré
- Plus d'ondes sur le téléphone de Guillaume : il est en économie de batterie (Android), et l'appli figeait alors ses
  animations décoratives ; figées, les ondes étaient presque transparentes. Elles restent maintenant animées en
  économie d'énergie (plus lentes, 4,2 s au lieu de 2,6 s) — c'est le seul signe que « ça passe » — et ne s'arrêtent
  que si les animations sont coupées dans Android (accessibilité), où elles restent alors bien visibles.
- Accueil : écart entre rubriques 14 dp (au lieu de 22), titre → contenu 4 dp, tuiles « Caster autre chose » 70 dp
  de haut, favoris sans marge verticale. Favoris, chaînes et « Caster autre chose » tiennent sur un écran.

## 2026-11-28 — Favoris : « Tout voir » et déplacements animés
- Plus de 4 favoris : « Tout voir » ouvre tous les favoris en grille (mêmes tuiles, mêmes menus), retour par la
  flèche ou le bouton retour.
- « Déplacer à gauche / à droite » : la tuile glisse à sa nouvelle place (rangée et grille, `animateItem`). Vérifié
  par captures en plein mouvement sur émulateur. Pas vu : la grille « Tout voir » (3 favoris seulement sur l'émulateur).

## 2026-11-28 — Ondes façon goutte d'eau
- Retour de Guillaume : les ondes semblaient surgir de nulle part (chaque anneau apparaissait d'un coup, déjà grand
  et visible). Maintenant chaque onde naît minuscule au centre (sous le logo), apparaît en fondu, s'élargit vite
  puis ralentit (courbe cubique) et s'efface en s'éloignant ; trait plus épais au départ. Vérifié par une série de
  captures sur émulateur (fausse télé, chaîne d'essai).

## 2026-11-28 — Rangées de l'accueil : 8 éléments puis « Tout voir »
- Idée de Guillaume (comme Netflix, Canal+) : plus de bouton « Tout voir » à droite des titres. Chaque rangée montre
  8 éléments au plus, puis une tuile « Tout voir » à son format (carte 16:9 pour « Reprendre », tuile 16:10 pour
  « Mes favoris » et « Chaînes ») ; « Chaînes » la garde toujours (elle mène à toutes les chaînes des listes).
- Tous les titres de rubrique ont la même hauteur de ligne (`SECTION_TITLE_HEIGHT`), « Pour commencer » compris :
  même écart titre → contenu partout (l'écart variait selon qu'un bouton à droite agrandissait la ligne ou non).
- Pas encore fait : les propositions d'animation de diffusion à comparer (interrompu, à reprendre si Guillaume veut).

## 2026-11-28 — Animation de diffusion « A » partout (halo qui respire + liseré)
- Trois propositions montrées à Guillaume sur une page (halo qui respire, onde unique, aurore) ; il a choisi la A.
- Fait (`ui/Waves.kt` : `CastHalo`, `CastRim` ; les anciennes ondes sont retirées), pendant la lecture sur la télé :
  - chaîne : halo qui respire derrière le logo (sur son fond, clair ou sombre selon le fond) + liseré blanc qui fait
    le tour du cadre ;
  - vidéo sans vignette : halo à la couleur d'accent derrière la télé + liseré à la couleur d'accent ;
  - film, série, vidéo d'un site (image) : le liseré seul, à la couleur d'accent.
  Halo : 1,8 s par souffle ; liseré : un tour en 5,5 s ; plus lents en économie d'énergie, immobiles (bien visibles)
  si les animations sont coupées dans Android.
- Vérifié sur émulateur (fausse télé) : chaîne et cadre par défaut, par captures. Pas vu : un film avec image.
- Corrigé (retour de Guillaume) : rien ne se voyait sur ses chaînes, dont les logos sont sur fond blanc (Ciné Nanar,
  TV3V, Nova, France 2) : le liseré y était blanc, le halo gris. Halo et liseré sont maintenant à la couleur d'accent
  partout. Une seule ligne d'état sous les trois cadres (`CastStatus`) : barres qui dansent (immobiles en pause) puis
  « En lecture · nom de la télé » ; « Lecture sur la télé » devient « En lecture » (23 langues).
- Toujours invisible sur fond blanc (retour de Guillaume) : la lueur et le liseré passent à l'extérieur du cadre,
  sur le fond sombre de l'appli, façon Ambilight (`Modifier.castAura` : lueur qui respire en contours dégradés,
  liseré qui tourne juste au bord extérieur). Le halo intérieur ne reste que derrière un logo sur fond sombre (et
  derrière la télé du cadre par défaut) ; sur un fond clair il n'en reste rien. Vérifié sur émulateur (chaîne violette,
  cadre par défaut). Pas vu : une vraie chaîne à fond blanc.
- Barres « En lecture » figées chez Guillaume (retour) : même cause, l'économie de batterie. Elles suivent maintenant
  la règle du halo (plus lentes en économie d'énergie, figées seulement en pause ou animations coupées dans Android).
  Vérifié sur émulateur en économie de batterie : barres différentes entre deux captures à 0,3 s.
- Finalement (retour de Guillaume, « un peu too much ») : la lueur et le liseré autour du cadre sont retirés. Restent
  le halo qui respire (derrière un logo sur fond sombre, et derrière la télé du cadre par défaut) et les barres de
  « En lecture », qui suffisent aussi sur un logo à fond blanc.

## 2026-11-28 — Accueil uniformisé (tuiles, marges, couleurs)
- Toutes les rangées partent à 16 dp, alignées sur les titres (les favoris et les chaînes partaient à 10 dp).
- « Caster autre chose » : une rangée de tuiles au format des favoris, une couleur par action (`ActionColors` :
  sites web bleu, album rose, réseau vert, lien ambre, listes TV lavande, fichiers gris-bleu) ; les liens texte
  « Listes de chaînes » / « Parcourir les fichiers » deviennent des tuiles. La tuile « Lien » garde sa lueur « c'est ici ».
- « Pour commencer » : une rangée de tuiles (« TV gratuite », puis les sites suggérés à leur couleur) ; l'explication
  des chaînes gratuites s'ouvre dans une fenêtre (lien, copier, coller) ; appui long : « Ne plus proposer ». Le
  navigateur montre les mêmes tuiles de sites.
- Nouveau venu : les quatre grandes tuiles prennent les couleurs des actions (dégradé, texte blanc) au lieu du gris
  Android ; listes TV et fichiers en petites tuiles dessous.
- Vérifié par captures sur émulateur (habitué et nouveau venu, données d'essai sauvegardées puis remises).
- Tour des autres écrans : le navigateur (« Mes sites » en tuiles des favoris, titres de rubrique de l'accueil) et
  l'écran Réseau (« Sur ton réseau » au même titre) sont alignés. Laissés tels quels, volontairement : les réglages
  (liste classique, attendue pour des réglages) et la vidéothèque (déjà au style affiches).
- Retours de Guillaume : couleurs des actions plus franches (moins pastel) ; « Sites web » retiré de « Caster autre
  chose » chez l'habitué (l'onglet Navigateur fait la même chose ; gardé dans les grandes tuiles du nouveau venu) ;
  filtre de la liste des chaînes sans verre fumé : il redessine le fond d'ambiance de l'en-tête à sa place exacte,
  donc continuité parfaite (mesurée au pixel) ; « Pour commencer » en cartes plus larges avec la description des
  sites (et des chaînes gratuites), pour donner envie à qui ne les connaît pas. Vérifié par captures sur émulateur.
- Personnalisation des favoris (dossiers, NAS) : couleurs franches (rouge, orange, jaune, vert, cyan, bleu, violet,
  framboise, bleu acier + celle de l'appli) au lieu des pastels. « Reprendre » : même écart entre cartes que les
  autres rangées. Les favoris déjà colorés gardent leur ancienne couleur jusqu'à ce qu'on la change.

## 2026-11-28 (nuit) — Écran du début ; achat d'essai
- Nouveau venu : plus de rubrique « Favoris » vide (son texte ne collait pas aux favoris actuels). L'astuce « Depuis
  une autre appli » reste aussi en bas de l'accueil de l'habitué (elle reste utile après les premiers essais).
- Achat d'essai du pack soutien : une version construite avec `-PtestUnlock=true` ouvre le pack d'un clic sur
  « Soutenir », sans boutique, et ne le referme pas à la revérification Google (`BuildConfig.TEST_UNLOCK`). Les
  versions normales (et le Play Store) n'ont pas ce chemin. Installée ainsi sur le téléphone de Guillaume.

## 2026-11-28 (nuit) — Sauvegarde et restauration par fichier
- Réglages : « Sauvegarder mes données » (un fichier ZIP où l'on veut) et « Restaurer une sauvegarde » (confirmation,
  puis l'appli redémarre). Contenu : historique / Reprendre, favoris et leur ordre, appareils et dossiers du réseau,
  vu / avancement, listes de chaînes, personnalisation et photos de l'écran d'attente, réglages (`data/Backup.kt`).
  Hors fichier : caches, achat du pack (Google le revérifie), mots de passe du réseau (chiffrés par une clé propre au
  téléphone ; on les ressaisit). Pour les téléphones sans Google ; sans serveur.
- Vérifié sur émulateur : sauvegarde (25 Ko), effacement complet de l'appli, restauration → tout revient.
- Bug trouvé en route : après un changement d'icône, ouvrir un sélecteur d'Android (fichier, photos) posait la
  nouvelle icône, ce qui ferme l'appli (choix perdu). L'icône n'est plus posée qu'en quittant vraiment l'appli
  (Accueil, appli récente : `onUserLeaveHint`) ou à sa fermeture.

## 2026-11-28 (nuit) — Mode Ambiance (pack soutien)
- La télé devient un cadre vivant : photos en plein écran qui défilent sans fin (fondu lent adouci, zoom très doux
  façon Ken Burns), heure et date en bas à gauche, crédit de la photo en bas à droite, et une radio en fond. Le tout
  en une seule vidéo en direct (`SlideStream`, réutilisé : la télé la lit comme un film, DLNA ou Google Cast).
- Photos : « Mes photos » (celles de la Personnalisation, jusqu'à 30) ou des thèmes d'images de qualité de
  Wikimedia Commons, libres, créditées (auteur · licence · Wikimedia Commons) : Paysages, Montagnes, Lacs, Forêts,
  Villes, Espace ; seulement des photos en paysage ; liste d'une catégorie gardée une semaine en cache.
  (Unsplash écarté : clé d'accès et compte développeur obligatoires.)
- Musique : une radio par style (Chill, Jazz, Classique, Lo-fi, Ambient, Piano) trouvée dans l'annuaire libre Radio
  Browser (sans clé) ; son MP3 ou AAC glissé tel quel dans la vidéo (piste 0x101 du multiplexeur, sans réencodage),
  calé sur l'horloge de l'image (≈ 3 s d'avance au plus), reconnexion après coupure (`cast/Radio.kt`).
- Interface : tuile « Ambiance » dans « Caster autre chose » (et chez le nouveau venu), carte dans la
  Personnalisation, fenêtre de réglage (photos, musique, heure, durée de chaque photo 15 s / 30 s / 1 min, lancer ;
  sans le pack : invitation à soutenir), écran de lecture dédié (photo en cours, radio, crédit, Photo suivante,
  Arrêter). Réglages sauvegardés avec le reste (`Backup`).
- Personnalisation : trois accents plus vifs (corail vif, turquoise, or).
- Vérifié sur émulateur (fausse télé) : ambiance Paysages + SomaFM Groove Salad ; flux capturé : H.264 1080p + MP3
  44,1 kHz stéréo, son décodé sans erreur, image avec heure et crédit ; arrêt propre (écran d'attente).
- Pas vérifié : sur la vraie Philips et sur un appareil Cast ; la page de confidentialité devra citer Wikimedia
  Commons et Radio Browser (requêtes faites pour l'ambiance, sans donnée personnelle).

## 2026-11-28 (nuit) — Nettoyage
- Code mort retiré (restes des évolutions) : ancienne page « tous les sites », interrupteur d'animations remplacé,
  sites masqués (les sites n'entrent plus tout seuls dans les favoris), fonctions sans appel ; 5 textes inutilisés
  retirés des 23 langues ; avertissements du compilateur corrigés (restent 2 avertissements Android sur les widgets,
  sans remplaçant simple).
- Taille : l'APK passe de 7,5 à 6,3 Mo en excluant des fichiers de BouncyCastle (venu avec la bibliothèque SMB) dont
  l'appli ne se sert pas (chiffrement post-quantique, messages de certificats). Comparé avec/sans sur émulateur : même
  comportement SMB (le serveur SMB d'essai, réinstallé après le plantage du PC, ne répond plus aux négociations :
  défaut connu du serveur d'essai, pas de l'appli).
- Caches : chacun a son plafond (images 30 Mo, affiches 25 Mo, catalogue 600 titres, guide des programmes nettoyé,
  enregistrements du direct effacés au démarrage) ; ménage au démarrage pour celui du navigateur intégré (vidé si le
  cache dépasse 150 Mo en tout).
- Traductions : 38 nouveaux textes (sauvegarde, ambiance) dans les 16 autres langues ; plus aucun texte manquant.

## 2026-11-28 (nuit) — Fiches Play Store, captures, corrections trouvées en route
- Fiche du store dans `store/` (format fastlane, comme Ruban LED) : titre « Universal TV Cast », description courte et
  longue en 24 langues (les 23 de l'appli + espagnol d'Amérique latine), même discours que Ruban LED (« Gratuite. Sans
  pub. Sans compte. Open source. », rubriques ★, Questions, signature, mention d'indépendance), aucun nom de service
  tiers (les services payants protégés sont évoqués sans les nommer). Longueurs contrôlées (courte ≤ 80, longue ≤ 4000).
- Captures fr-FR et en-US (7-8 chacune), icône 512 et bannière 1024 × 500 ; faites sur émulateur avec des films libres
  de la Blender Foundation servis par un vrai serveur DLNA (rygel) et la fausse télé. Détails et crédits :
  `store/README.md`.
- Corrigé en préparant la démo :
  - affiches posées à côté des films (« Film.jpg », « poster.jpg ») : prises aussi sur un serveur multimédia DLNA
    (avant : seulement dans les dossiers partagés SMB) ; elles suivent le film dans le lecteur et « Reprendre » ;
  - annuaire des affiches : un fichier de film daté n'accepte plus un résultat d'une autre année (ni sans année,
    sauf titre identique) : « Big Buck Bunny 2008 » donnait « Big Buck Massacre » (2026) ou « The Big Bunny » ;
  - lecteur : sans image large, l'affiche du film sert de visuel (au lieu du cadre vide).
- Pas fait : registre des fiches cs / ro / ru / uk (vouvoiement, l'appli tutoie) à trancher ; produit `pack_soutien`
  à créer dans la Console ; page de confidentialité à compléter (achat Google Play, Wikimedia Commons, Radio Browser).

## 2026-11-28 (nuit, suite) — Pubs, reprise des animés, barres du navigateur, films et séries IPTV
- **Pubs** (constat sur Anime-sama : le site a peu de pubs ; elles viennent des lecteurs intégrés, qui ouvrent une
  pub « pop-under » au premier toucher de la vidéo et l'ouvraient dans notre onglet, à la place de l'épisode) :
  - règle « anti pop-under » : une nouvelle fenêtre ou une page qui part vers un autre site n'est acceptée que si
    l'on a touché un lien vers ce site (redirections du serveur et liens du même site toujours acceptés) ; sinon
    bloquée, avec le bandeau « Fenêtre de pub bloquée · Ouvrir quand même » (6 s) ;
  - liste EasyList + Liste FR (celles de Brave / uBlock / Adblock Plus, GPL-3.0) ramenée à ~54 000 domaines,
    embarquée (`assets/adblock-hosts.txt.gz`, 448 Ko ; refaite par `python3 -I tools/adblock.py`), chargée en
    arrière-plan ; ce qui vient du site visité lui-même n'est jamais bloqué. Pas de règles cosmétiques (trop lourd).
- **Reprise d'un épisode** : le « coup de pouce » qui lance la vidéo passe maintenant dans tous les cadres, y compris
  les lecteurs venant d'un autre site (message relayé de cadre en cadre ; avant, il n'atteignait que la page), plus
  tôt et plus souvent ; jamais sur un vrai lien. Filet demandé par Guillaume : rien après ~6 s → la page s'affiche avec
  « Touche la vidéo pour la lancer », et l'attente continue (la vidéo part seule vers le lecteur dès qu'elle est là).
- **Navigateur** : la barre d'adresse suit le doigt comme l'en-tête des autres écrans (même modèle : elle rétrécit et
  s'efface au fil du défilement), et la barre d'onglets part et revient avec elle (toute la place au site).
- **IPTV, films et séries** : pour une liste Xtream, puces Chaînes / Films / Séries ; mur d'affiches, catégories du
  fournisseur, recherche, note ; une série ouvre ses saisons et épisodes ; « Épisode suivant » et « Reprendre »
  (y compris après redémarrage). Catalogues lus au fil de l'eau, 12 h en cache. Les films et séries mêlés à la liste
  M3U sont retirés de la mosaïque des chaînes. L'appli reste un lecteur : rien n'est fourni, seulement ce que sert le
  fournisseur de l'utilisateur avec ses identifiants (comme les lecteurs IPTV du Store).
- Vérifié sur émulateur avec une page d'essai (lecteur intégré d'un autre site, lancé au toucher, pub pop-under) et un
  faux fournisseur Xtream : pub bloquée (fenêtre + redirection), vrai lien vers un autre site ouvert, reprise à froid
  lancée seule en 4,5 s, lecteur qui exige un vrai toucher → page montrée à 5 s puis lecture dès le toucher ; barres ;
  films, séries, épisode, épisode suivant. 68 tests, 0 échec.
- Pas vérifié : sur Anime-sama même (Cloudflare bloque les essais automatiques) et sur un vrai abonnement Xtream.

## 2026-11-28 — Films et séries sur l'accueil, onglet Rechercher, Films libres
- Accueil (abonnement Xtream ou catalogue libre) : Reprendre, Favoris, Chaînes, **Caster autre chose**, puis les rangées
  d'affiches (Films, Séries, puis une par catégorie du fournisseur, comme Netflix) : « Caster autre chose » reste en
  haut, les rangées peuvent défiler sans fin. Un toucher lance le film (pas de page de détail) ; une série ouvre ses
  saisons et épisodes. « Tout voir » ouvre le mur complet sur la bonne catégorie. Les images tirées du film (pas de
  vraie affiche) portent leur titre en bas. Avec un abonnement, « Pour commencer » et l'astuce du bas disparaissent.
- **Onglet Rechercher** (4ᵉ onglet, seulement pour qui a un abonnement ou le catalogue libre) : recherche par titre en
  pilule, puces Tous / Films / Séries et catégories, mur d'affiches. Tout vient des listes de l'utilisateur.
- **Recherche dans les dossiers du réseau** (dossier de plus de 12 éléments), même pilule.
- **Films libres** : 125 films (5 films ouverts Blender, 120 longs métrages du domaine public d'Internet Archive,
  sujets douteux écartés) par genre, en 23 langues ; affiches Wikimedia Commons (21) ou image déposée / tirée du film
  (les PNG d'Internet Archive sont des spectres du son : écartés). Carte « Films libres » dans « Pour commencer ».
  Pas de serveur Xtream libre et légal : un catalogue intégré, présenté pareil, est la bonne réponse.
- Images : 3 téléchargements à la fois par serveur au plus (Wikimedia refusait en « trop de demandes ») et un échec
  passager (429, 5xx, réseau) n'est plus retenu comme « image absente ».
- Vérifié sur émulateur : carte Films libres → mur ; accueil (ordre, rangées, titres) ; Rechercher (« house » → 2
  films) ; un film libre lu (1 h 14, Internet Archive) ; Tout voir ; NAS : recherche ; abonnement de démo + films libres
  ensemble (catégories de même nom fusionnées, rangée Séries, fiche série depuis l'accueil). 68 tests, 0 échec.
- Pas vérifié : sur un vrai abonnement (gros catalogue : 12 h de cache, lecture au fil de l'eau) et sur la télé.

## 2026-11-28 — Sources ouvertes et recherche mêlée
- Écran **Sources** : Films libres, PeerTube, Internet Archive d'un interrupteur (rien d'activé au départ) ; rappel des
  abonnements IPTV (→ Chaînes) et du réseau (→ Réseau). Ouvert depuis l'onglet Rechercher (icône réglages), les
  Réglages et la carte « Vidéos libres » de « Pour commencer » (qui remplace « Films libres »).
- **PeerTube** : recherche par Sepia Search (Framasoft, instances modérées ; nsfw exclu), lecture par l'API de
  l'instance (liste HLS, sinon meilleur fichier). **Internet Archive** : seulement feature_films, short_films,
  prelinger, silent_films, classic_cartoons, animationandcartoons, sous licence domaine public ou Creative Commons
  (« opensource_movies », dépôts libres non vérifiés, écarté) ; MP4 h.264 léger. Titres douteux écartés. Aucune clé,
  aucun compte, aucune donnée personnelle envoyée (seulement le texte cherché).
- **Recherche mêlée** : une rangée par source, chacune à son rythme (attente de 450 ms après la frappe) ; « Sur ton
  réseau » = recherche UPnP « Search » des serveurs multimédias (+ affiche voisine du même nom) et index des dossiers
  partagés suivis (★), jusqu'à 4 niveaux, refait toutes les 30 min. L'onglet Rechercher apparaît aussi pour qui n'a
  qu'un NAS ; sans catalogue, il dit où il cherche et propose « Ajouter une source ».
- Arte et les sites commerciaux : volontairement pas intégrés (pas de catalogue ouvert, risque Play Store).
- Vérifié sur émulateur : NAS seul → onglet Rechercher, « sintel » trouvé sur le NAS ; Sources activées → « night » :
  rangées Films libres, PeerTube, Internet Archive ; un dessin animé Archive (8 min) et une vidéo PeerTube HLS (2 h 12)
  lus. 68 tests, 0 échec.
- Pas vérifié : index des dossiers partagés SMB (pas de serveur SMB d'essai qui répond) ; lecture de ces sources sur
  la télé.

## 2026-11-28 — Cartes communes, sources ouvertes sur l'accueil, « À la télé », « À découvrir »
- **Un seul composant de carte** (`ui/MediaCard.kt`) pour tout film, série ou vidéo (accueil, Rechercher, catalogues,
  sources) : l'affiche seule, comme Netflix ; le titre seulement sans image (au centre) ou quand l'image n'est pas une
  affiche (vignette de vidéo, image du film : posé dans l'image, en bas).
- **Résultats de recherche** : une grille qui défile verticalement (plus de carrousels), un titre par source ; le
  clavier se ferme dès qu'on fait défiler ; vignettes larges en pleine largeur sur téléphone.
- **« À la télé »** dans la recherche : chaînes des listes dont le nom, ou le programme en cours, contient le texte
  (par le nom tout de suite, par le guide en 8 s au plus) ; programme en cours sous la tuile.
- **Sources ouvertes sur l'accueil** (avant, seulement en recherche : « rien ne se passe » en les activant) :
  PeerTube → rangée « Blender Studio » (instance officielle) ; Internet Archive → films du domaine public, dessins
  animés d'antan, films muets, archives Prelinger (6 h de cache).
- **PeerTube plus sûr** : licence libre obligatoire (CC ou domaine public) et catégorie « Films » écartée (les tests
  montraient « Le voyage de Chihiro », « Star Wars »… mis en ligne sans droits) ; pas de rangées par thème
  (pseudo-science, piratage mal étiqueté) ; langue du téléphone d'abord.
- Écran « Chaînes » appelé **« Sources »** quand il contient des films ou séries ; « Abonnement IPTV » (écran
  Sources) ouvre « Colle un lien ».
- **« Pour commencer » → « À découvrir »**, gardé en bas de l'accueil même avec des sources (plus de contenu).
- Vérifié sur émulateur : rangées Archive et Blender Studio, « À découvrir » en bas, « night » / « tom » / « info »
  (chaînes franceinfo, TV5Monde Info, Africa 24, Puissance TV par son programme) ; 68 tests, 0 échec.

## 2026-11-28 — Retours de Guillaume : sources plus faciles, horloges, Ambiance
- Écran « Sources » : menu « Mes sources » (au lieu de « Mes listes ») et « Sources libres » (ouvre l'écran des
  sources) ; lien « Changer mes sources » sous les rangées de l'accueil ; phrase « Tu retrouves cet écran dans
  Rechercher (en haut à droite) et dans les Réglages » en bas de l'écran Sources. Rangée PeerTube nommée « PeerTube ».
- Recherche Internet Archive : licence libre déclarée **ou** collection du domaine public par nature (Prelinger,
  films muets, dessins animés anciens) : beaucoup de films n'avaient pas le champ licence (« chaplin » 11 → 16,
  « popeye » 50, « betty boop » 70).
- « Caster autre chose » : Album, Réseau, Lien, puis **Ambiance** (avec un petit cadenas tant que le pack n'est pas
  pris) ; idem chez le nouveau venu.
- Prix du pack : déjà prévu (« Soutenir · <prix> ») ; il apparaîtra quand le produit `pack_soutien` existera dans la
  Play Console (le prix vient de Google, dans la monnaie de chaque pays).
- **Horloge** (écran d'attente, pack) : plus de « by Rollando Studio » ; 4 styles (Géante, Fine, Aiguilles, Rétro) et
  3 fonds (Lueur, Dégradé, Noir), toujours à la couleur d'accent.
- **Ambiance** : durées 30 s, 1 min, 2 min, 5 min ou « Autre… » (curseur de 10 s à 1 h) ; crédit de la photo plus
  discret ; photos Wikimedia plus « fond d'écran » (JPEG seulement, larges 1,4:1 à 2,2:1, 2400 px au moins, pas de
  cartes ni de panoramas). Unsplash / Pexels écartés : clé et compte développeur obligatoires.
- Vérifié sur émulateur : ordre des tuiles, 4 horloges et 3 fonds dans l'aperçu ; 68 tests, 0 échec.
- Pas vérifié : la nouvelle sélection de photos Ambiance (assez de photos par thème ?) et le cadenas (version de
  débogage = pack ouvert).
- Fenêtre « Source ajoutée » (une seule fois) : à la première source ouverte activée ou au premier abonnement
  importé, elle dit où voir le contenu (accueil, Rechercher) et où retrouver ses sources (Rechercher, Réglages ›
  Sources). Vérifié sur émulateur.
- Prix du pack soutien décidé : 2,99 € (noté dans `store/README.md`).
- Ambiance en 2ᵉ dans « Caster autre chose » une fois le pack pris (Album, Ambiance, Réseau, Lien, Fichiers) ; en
  dernier avec cadenas sinon. Radios Hip-hop (hiphop, hip-hop, rap) et Électro (electronic, electro).
- Barre à 4 onglets : texte plus petit (11 sp) et moins de marge : « Rechercher », « Przeglądarka »,
  « Reproducción » en entier (vérifié en fr, pl, es).

## 2026-11-28 — Ambiance : morceau en cours, Ma radio, Ma musique, préparation claire
- **Morceau en cours** : lu dans le flux de la radio (protocole ICY, « StreamTitle », que presque toutes les radios
  en ligne envoient ; retiré du son au passage). Sur le téléphone : ♪ Artiste - Titre sous l'image. Sur la télé :
  en bas à droite, titre en blanc, artiste plus pâle, petite note à la couleur de l'appli ; rien si la radio ne le
  dit pas (FIP) ou si c'est juste le nom de la radio.
- **Ma radio** : chercher une radio par son nom dans l'annuaire Radio Browser (ex. « FIP » → FIP, FIP Jazz, FIP
  Reggae…), ou coller l'adresse d'un flux ; « Mes radios » garde les 12 dernières choisies (retirables).
- **Ma musique** : choisir des morceaux du téléphone (sélecteur Android), lus dans le désordre et en boucle, glissés
  tels quels dans la vidéo (MP3, ou AAC des .m4a avec en-tête ADTS) ; titre et artiste lus dans les balises ; les
  morceaux d'un autre format que la majorité sont laissés de côté (la vidéo n'a qu'une piste son).
- **Préparation claire** : dès « Lancer sur la télé », l'écran de lecture montre « Préparation de l'ambiance… » avec
  un indicateur (avant : « Rien en cours » pendant quelques secondes) ; sans télé choisie, le bouton ouvre le choix
  de la télé.
- Vérifié sur émulateur (fausse télé) : SomaFM → « Saru - Sweet Dreams (Remix) » sur le téléphone et sur l'image
  de la télé ; recherche « FIP » et lecture de FIP Jazz ; Ma musique (2 MP3) : titre affiché, son MP3 44,1 kHz
  stéréo dans le flux, décodé sans erreur ; préparation affichée tout de suite. 68 tests, 0 échec.
- Pas vérifié : le sélecteur de morceaux de bout en bout (test fait en posant les morceaux directement) ; des .m4a ;
  sur la vraie télé.
- **Mes radios** en un toucher dans l'Ambiance : chaque radio gardée est une puce (20 au plus), « + Ajouter ma
  radio » ; **Gérer** : retirer des radios, masquer les styles qu'on n'écoute pas (cases à cocher).
- Recherche de radios : celles du pays du téléphone d'abord, et seulement celles dont le nom contient vraiment le texte
  (« reggae » : La Grosse Radio Reggae, FIP Reggae, OUI FM Reggae… au lieu de « TOP 100 DJ CHARTS » allemands).
- **Mes ambiances** : « Garder cette ambiance » (photos, musique et radio, heure, durée) sous un nom proposé
  (« Paysages · FIP Reggae ») ; toucher la lance sur la télé, appui long pour la retirer (12 au plus).
- Vérifié sur émulateur : recherche « reggae », enregistrement d'une ambiance ; 68 tests, 0 échec.
- Ambiances favorites aussi sur l'accueil : une tuile chacune dans « Caster autre chose », juste après Ambiance (nom sur deux lignes ; toucher = lancer sur la télé, appui long = retirer).
- Ambiances favorites rangées dans **Mes favoris** (avec dossiers, chaînes, sites : même ordre, déplaçables), plus dans
  « Caster autre chose ». Appui long : **Personnaliser** (nom, icône, couleur : même fenêtre que les favoris du réseau,
  couleur d'Ambiance par défaut ; icônes Ambiance et Radio ajoutées), déplacer, retirer.
- « Styles » → « Radios par style » (les styles sont des radios aussi).
- Écouter une radio avant de la choisir : bouton ▶ / ■ dans « Choisir une radio » et dans « Gérer » (lu sur le téléphone, une seule à la fois, arrêté en fermant la fenêtre). Vérifié sur émulateur (FIP).

## 2026-11-28 — Visualiseurs de musique (Ambiance, pack soutien)
- Nouveau thème de l'Ambiance : **Visualiseur**. Le son de la radio (ou de « Ma musique ») est décodé sur le téléphone
  (`cast/Spectrum.kt` : MediaCodec MP3 / AAC → PCM, FFT 2048 points, 48 bandes logarithmiques 40 Hz–16 kHz, gain
  automatique, forme d'onde recentrée), chaque mesure rangée à l'heure du flux (PTS) : l'image de l'instant t prend
  le son de l'instant t, donc image et musique restent calées sur la télé.
- 7 visualiseurs (`cast/Visualizer.kt`), du plus vif au plus calme : Barres (avec crêtes et reflet), Cercle (rayons
  autour d'un disque qui bat), Onde (oscilloscope lumineux), Étoiles (voyage plus rapide sur les basses), Anneaux,
  Collines, Lumières (taches de lumière qui dérivent) ; + « Tour à tour » (un nouveau à chaque durée de photo).
  Couleurs : celle de l'appli et sa complémentaire. Heure, date et morceau restent par-dessus.
- « Suivant » passe au visualiseur suivant ; avertissement batterie dans la fenêtre ; sans musique : message clair.
- Vérifié sur émulateur (fausse télé, radio « Dance ») : les 7 dessinés et réactifs (planche
  `docs/visualiseurs/apercu.png`) ; 25 images/s tenues (200 images en 8 s) même sans carte graphique.
- Pas vérifié : sur un vrai téléphone (consommation réelle) et sur la vraie télé.
- Écouter aussi un **style** avant de lancer : « ▶ Écouter Chill » à côté de « Radios par style » (la première radio du style qui répond, sur le téléphone ; arrêt en changeant de style ou en fermant). Vérifié sur émulateur.
- Visualiseur Onde refait : des rubans lumineux qui ondulent (un par partie du spectre), effilés aux bords, au lieu de l'onde brute du son qui sautait dans tous les sens (retour de Guillaume). Vérifié en suite d'images.
- Écoute des radios (aperçu) passée de MediaPlayer à ExoPlayer (plus sûr avec les flux radio), délai de 15 s puis message « Cette radio ne répond pas » au lieu d'un bouton muet. Sur le téléphone de Guillaume (Xiaomi, HyperOS), l'aperçu ne donnait rien ; non reproduit sur émulateur (MediaPlayer marchait), journal du téléphone sans trace. Vérifié sur émulateur avec la version du téléphone : son réellement joué (piste audio « started ») pour un style et pour FIP.
- Visualiseurs plus colorés : palette vivante qui part de la couleur de l'appli, dérive (~4°/s), saute à chaque battement (détection du « kick » sur les basses) et penche chaud/froid selon le son ; Cercle et Anneaux réagissent bien plus (battements, amplitude) ; Onde : 6 rubans plus vifs et amples (retours de Guillaume). Aperçu : docs/visualiseurs/couleurs.png.
- Visualiseur qui « s'arrête au bout d'un moment » (Guillaume ; journal du téléphone déjà effacé) : l'analyse du son refait son décodeur s'il bute (trame abîmée après une coupure) au lieu de s'arrêter pour de bon ; la radio de l'Ambiance coupée pour de bon est remplacée (même radio, puis d'autres du style, même format). Test d'endurance sur émulateur : l'image bouge encore après 7 min.
- **Arrêt du visualiseur après ~30 min, cause trouvée dans le code** : la file vers la télé (400 entrées ≈ 6 s, images
  et trames son) débordait quand la télé lit un peu moins vite que le temps réel (l'écart d'horloge s'accumule) ; on
  coupait alors la télé. Avec les photos, images légères, la télé encaissait des heures ; le visualiseur, images
  lourdes, débordait en une demi-heure. Désormais : file de 2000 (~30 s) et, si elle déborde, on vide le retard et on
  reprend à la prochaine image clé (petit saut) au lieu de couper. Testé : client limité à 250 ko/s pendant 70 s →
  « on rattrape le direct », reste connecté, vidéo lisible (2 erreurs au saut seulement).
- Cercle : cœur adouci (battement lissé). Deux nouveaux visualiseurs : **Tunnel** (anneaux hexagonaux qui foncent vers
  soi, plus vite sur les basses) et **Mandala** (rosace à 8 branches qui s'ouvre avec la musique, pétales interpolés).

## 2026-11-29 — Visualiseurs : tri, Vitrail à faisceaux, début du choix multiple
**Fait** (poussé sur main, installé sur le téléphone)
- Tri de Guillaume : 10 visualiseurs retirés (ville en pixels, néons, hi-fi, aurore, lucioles, nuages, pompons, feu de
  camp, slimes, slime qui dégouline). Méduses vues de plus loin, flammes magiques sans traits et aux couleurs qui changent.
- « Changer de visualiseur : Jamais / 30 s / 1 min… » ; corrigé : une durée changée en cours d'ambiance est prise en compte.
- Nouveau Vitrail (f78d45e) : rosace plus petite qui projette de grands faisceaux colorés dans une pièce brumeuse,
  plus forts sur les basses, qui éclatent au battement, avec des poussières qui scintillent. Vérifié sur émulateur.
- Essais refusés : peintures qui se mélangent (coulée, papier marbré, aquarelle) ; fractales. Scripts gardés dans
  `tools/visualiseurs-essais/`.
- Place : les 24 visualiseurs pèsent moins de 0,1 Mo (APK release 7,02 → 7,11 Mo) ; pas besoin de trier pour la place.

**En cours (terminé le 2026-11-30, voir plus bas)** (modifs dans `cast/Visualizer.kt` et `cast/Ambiance.kt`)
Demande de Guillaume : une interface plus simple pour les visualiseurs, en choisir plusieurs qui s'alternent, et des
ambiances suggérées (ex. ambient + forêt, hip-hop + visualiseurs qui vont bien) pour montrer ce qui est possible.
- Fait : `Visualizer` prend une liste `playlist` (un seul style : fixe ; plusieurs : à tour de rôle toutes les
  `autoMs`), `current`, `next()` ; `Style.AUTO` supprimé ; constructeur avec une source de son `(Long) -> Frame?`
  (pour des aperçus avec un faux son). `Ambiance` : `vizSet` / `setVizSet` / `toggleViz` (réglage `viz_set` ; l'ancien
  `viz` = AUTO devient « tous »), les favoris gardent leurs visualiseurs (`v`), « Suivant » avance dans la liste.
- Reste :
  1. `ui/AmbianceSheet.kt` utilise encore `vizStyle` / `setVizStyle` / `lastFixedViz` / `Style.AUTO` (lignes ~180-300) :
     le remplacer par une grille de tuiles avec aperçu animé en direct (un `Visualizer` par tuile, faux son au tempo
     commun, `Canvas` Compose mis à l'échelle de 1920 × 1080 ; seulement les rangées visibles, une rangée par item du
     LazyColumn), case cochée pour chaque visualiseur, boutons « Tous » / « Aucun ». Durée « Changer toutes les… »
     seulement quand plusieurs sont cochés (plus de « Jamais »).
  2. Ambiances suggérées en haut de la fenêtre : cartes d'un toucher (thème + style de musique + visualiseurs), ex.
     Forêt + Ambient, Villes + Jazz, Montagnes + Classique, Soirée hip-hop (Synthwave, Disco, Memphis, Barres),
     Lounge rétro (Groovy, Lampe à lave, Mer japonaise), Lo-fi (Papiers découpés, Mer japonaise, Lampe à lave, Méduses),
     Électro (Tunnel, Kaléidoscope, Flammes magiques, Lumières dansantes, Nébuleuse). Sans le pack : elles règlent
     sans lancer.
  3. Textes dans les 23 langues (`tools/strings.py`, `tools/i18n/*.json`) ; retirer `viz_auto` / `viz_auto_desc`.
  4. Vérifier sur émulateur (fausse télé : `tools/test-tele/faketv.py` ; musique de démo à pousser dans
     `files/test/` de l'appli), pousser, installer avec `-PtestUnlock=true`.

## 2026-11-30 — Radios qui répondent toujours, fenêtre Ambiance refaite, choix multiple des visualiseurs
**Fait** (poussé sur main le 2026-11-30 ; APK sur le Drive `Projets/Universal TV Cast/`)
- Retour de Guillaume : « la radio électro ne répond pas ». Depuis le PC, les radios électro de l'annuaire répondaient
  toutes ; causes possibles sur le téléphone : serveur de l'annuaire en panne (« all » en tire un au hasard), radio qui
  répond « 200 » sans son, attente de 20 s par radio muette. Désormais :
  - chaque style a 2 ou 3 radios sûres choisies à la main (Radio France : FIP Electro, FIP Jazz, FIP Hip-Hop, Mouv',
    France Musique ; SomaFM : Groove Salad, Drone Zone, Beat Blender…), MP3 128 kb/s en https, vérifiées le 30/11,
    essayées en premier et toujours là si l'annuaire ne répond pas (`Ambiance.Mood.safe`) ;
  - l'annuaire essaie plusieurs serveurs (all, de1, de2, fi1) et garde ses réponses 6 h ;
  - `Radio.openFirst` : trois radios essayées à la fois, gardée la première qui envoie vraiment du MP3/AAC ;
  - aperçu « ▶ Écouter le style » : même choix, et si le téléphone n'arrive pas à la lire, il passe à la suivante.
- Fenêtre Ambiance refaite, même allure partout : 4 cartes (pastille d'icône à la couleur de l'ambiance + titre) :
  Mes ambiances (cartes en dégradé, comme l'accueil) + « Idées à essayer » (Forêts + Ambient, Villes + Jazz,
  Montagnes + Classique, Lacs + Piano, Espace + Lounge, Visualiseur + Hip-hop / Lo-fi / Électro avec leurs
  visualiseurs) ; Photos (et les visualiseurs) ; Musique ; Affichage (heure + durée). « Garder cette ambiance » est
  passé sous « Lancer sur la télé ».
- Durée : seulement le curseur (10 s à 1 h) qui était dans « Autre… », directement dans la fenêtre (demande de Guillaume).
- Visualiseurs : en cocher un (fixe) ou plusieurs (à tour de rôle), « Tous » / « Un seul » ; la durée n'apparaît que
  quand plusieurs sont cochés. « Tour à tour » et « Jamais » retirés. 5 textes nouveaux dans les 23 langues.

**Pas fait / pas vérifié**
- Pas d'essai sur émulateur ni sur le téléphone (pas d'émulateur sans accord) : compilation et APK seulement.
  À regarder : l'allure de la fenêtre, et l'aperçu radio électro sur le Xiaomi.
- Aperçus animés des visualiseurs dans la fenêtre (idée d'hier) : pas faits, la liste reste en puces.
- Retours de Guillaume après essai sur son téléphone (« ça fonctionne très bien ») :
  - les fenêtres glissantes (Ambiance, Réglages…) se fermaient en faisant défiler : la `ModalBottomSheet` de
    Material 3 passe à la fenêtre l'élan d'un défilement qui arrive en haut de la page (défaut présent jusqu'à la
    1.5.0), et un glissement après un appui sur un bouton peut tirer la fenêtre. Corrigé par `ui/SheetScroll.kt`
    (`Modifier.sheetScroll(list)` sur la liste de chaque fenêtre qui défile : Ambiance, Réglages, Personnalisation,
    Aide, Sources) : la fenêtre ne descend que pour un geste vers le bas commencé page tout en haut (ou par la poignée).
    Fenêtre glissante standard gardée, pas de croix (demande de Guillaume ; un essai en écran plein a été refusé).
    Vérifié sur émulateur avec des coups de doigt vifs (input swipe de 40-60 ms) : l'élan s'arrête en haut, la
    fenêtre reste ; un glissement vers le bas depuis le haut la ferme.
  - Version de test : `versionName` = `1.0.0-test-<jour.mois-heure>` (réglages, « À propos ») pour savoir quel APK
    est sur le téléphone.
  - « je ne vois plus l'ambiance électro » : les 3 idées « Visualiseur » se ressemblaient ; leur titre est maintenant
    le style (« Électro », « Hip-hop », « Lo-fi »), « Visualiseur » en petit.
  - « Retour » hors de l'accueil (lecture, recherche, navigateur sans page précédente) ramène à l'accueil ; le cast
    continue. Vérifié sur émulateur.
  - Description du visualiseur : « Barres · Très vif : … » (plus de double deux-points).
  - APK de test : un seul fichier sur le Drive, `Projets/Universal TV Cast/UniversalTVCast.apk`, remplacé à chaque version.
- Guillaume, après essai : « c'est beaucoup mieux franchement ». Tout poussé sur main avec son accord.

## 2026-11-30 (fin d'après-midi) — Préparation de la publication
**Fait** (commité ; site légal commité dans `~/Dev/site`, pas encore poussé)
- Clé d'envoi Google Play créée (`~/Dev/Utils/keystore/universal-tv-cast-upload.{jks,env}`, fiche
  `~/Dev/Infra/projets/universal-tv-cast.md` avec les empreintes) ; `build.gradle.kts` signe la version Play avec elle
  quand l'environnement la donne (les versions de test restent sur la clé de debug). AAB construit et signé (vérifié).
- Politique de confidentialité et conditions FR + EN (`~/Dev/site/universal-tv-cast/`), d'après le code : rien vers
  l'éditeur, services publics listés, sauvegarde Android, navigateur, Google Cast, pack soutien ; conditions : aucun
  contenu fourni, code libre GPL v3 (pas d'interdiction de copier), pack soutien et rétractation.
- Fiches store cs / ro / ru / uk passées au tutoiement ; capture 5 (fenêtre Ambiance) refaite en fr et en, sur la
  version du jour (vérifiée sur l'émulateur avant capture).
- « torrent » retiré du texte d'aide `help_freeze_body` (23 langues), par prudence pour l'examen Google.
**Pas fait** : pousser le site (accord de Guillaume) ; actions Console (Guillaume) ; harmoniser le registre de
quelques chaînes cs / ro / ru / uk de l'interface.
- Captures du store : l'Ambiance (fonction payante) n'en garde qu'une, l'écran de la télé, en dernier (décision de
  Guillaume) ; les captures 4 (Ambiance en cours) et 5 (réglages) sont retirées, les autres renumérotées 1 à 6.
- Fiche store : accroche « Reprends le contrôle de ta télé » (choisie par Guillaume) en tête de la description
  courte et de la description longue, en 24 langues ; « Tout est gratuit » / « rien de payant » corrigés en « tout
  l'essentiel est gratuit » / « rien de payant pour caster » (l'Ambiance est payante). Pages légales en ligne :
  https://guillaumerollando.github.io/universal-tv-cast/confidentialite (+ /privacy, /conditions, /terms).

## 2026-12-03 — Ambiance coupée au bout d'~1 h, retours de Guillaume
**Constat** : sur la Philips 55OLED760, après ~1 h d'ambiance, la télé était à l'arrêt (STOPPED, l'adresse du flux encore
chargée), plus aucune connexion vers le téléphone, alors que le téléphone dessinait toujours et se disait « en
diffusion ». Relevé de l'appli : « rattrapages 6 » (sauts au direct). Journaux d'Android perdus : sur ce Xiaomi, le
système écrit une ligne par image dessinée (D/Surface lockHardwareCanvas) et ne garde que ~6 min.
**Mesure** (14 h 14 → 15 h 08, visualiseurs + FIP Electro, écran parfois éteint, autres applis utilisées) : aucun
retard (file télé 0-1), aucun saut, aucune coupure. Les hypothèses « télé plus lente que le temps réel » et « écran
éteint » sont fausses. Cause de la coupure : **inconnue** ; piste : les 6 sauts (le flux bloqué un moment).
**Fait**
- Journal de l'Ambiance gardé par l'appli (`cast/AmbLog.kt`) : `adb shell cat /sdcard/Android/data/com.rollandostudio.universaltvcast/files/ambiance-journal.txt`
  (départ, télé branchée/débranchée, sauts, radio coupée, relances, relevé toutes les 10 min). **À lire en premier à la
  prochaine coupure.**
- Veilleur (DLNA) : télé qui ne lit plus le flux depuis 20 s (arrêtée ou coincée en TRANSITIONING) → Stop puis relance
  (3 fois au plus en 2 min) ; télé injoignable 1 min → ambiance arrêtée proprement (plus de faux « en diffusion »).
  Vu en vrai : la Philips peut rester en TRANSITIONING sans jamais lire ; Stop puis Play la débloque.
- « Appliquer sur la télé » pendant une ambiance ; titre du morceau animé (télé et téléphone).
- Visualiseurs : Encre de lumière retirée ; Nébuleuse → Aurore boréale (rideaux de lumière, nouveau nom en 23 langues,
  « très stylé ») ; Lumières dansantes : tourbillons qui se promènent, force lissée (`env`, sans saut : la 1re version
  sautait à chaque battement) ; Anneaux lissés ; idée Hip-hop = Barres, Cercle, Groovy, Synthwave, Memphis.
- Rangées qui défilent jusqu'au bord (`Modifier.bleed`) : Ambiance, Personnalisation, vidéothèque, sites du navigateur.
- Navigateur : la page passe sous la barre d'onglets (fond plein), plus de bande noire ni de page redimensionnée.
- Version de test 1.0.0-test-03.12-15h13 installée sur le téléphone et sur le Drive.
**Pas fait** : cause de la coupure (attendre la prochaine, avec le journal) ; fluidité du retour des barres du
navigateur pas vérifiée en mouvement ; pas poussé.
- **Ambiance gratuite** (décision de Guillaume, 2026-12-03 : « trop bien pour être seulement payante ») : sans le pack,
  les « Idées à essayer » (photos + musique + visualiseurs choisis par nous), 1 min par photo ou visualiseur, l'heure
  toujours affichée ; Photos, Musique et Affichage se voient, grisés avec « 🔒 Pack soutien » (un toucher présente le
  pack), « Garder cette ambiance » réservé au pack. Tuile Ambiance toujours en 2e place sur l'accueil, sans cadenas.
  Fiche du store (24 langues) et conditions / confidentialité (site, commité) mises à jour.
- Style **Reggae** + idée Paysages + Reggae (La Grosse Radio Reggae, puis FIP Reggae).
- Radios : retour aux radios d'avant pour tous les styles (les plus écoutées de l'annuaire), sauf des listes triées
  sur le volet (sans pub, avec titre) : Hip-hop = 90s90s HipHop & Rap (celle que Guillaume aimait), West Coast G-Funk,
  181.FM Old School, FIP Hip-Hop, 215god's Classic Mixtape ; Électro = FIP Electro, SomaFM Beat Blender, Space Station ;
  Reggae. « Autre radio » sur l'écran de lecture passe à la suivante sans couper l'image (même format son).
  Titre du morceau des radios Radio France lu sur api.radiofrance.fr/livemeta (FIP 65 jazz, 71 reggae, 74 électro,
  95 hip-hop ; France Musique 408 baroque, 410 piano zen) : leurs flux n'envoient pas le titre.
- Erreur à ne pas refaire : changer les radios de tous les styles alors que seule l'électro posait problème.
- Saccades des visualiseurs après une quinzaine de changements de radio (Guillaume) : côté téléphone tout allait bien
  (25 im/s, dessin 2-3 ms, aucun saut). Cause trouvée : chaque nouvelle radio (choisie, ou reprise après une coupure)
  repartait avec un horodatage du son ~1 s en arrière de la précédente ; la télé cale l'image sur le son → saccades.
  Corrigé : le son ne recule jamais (`SlideStream.audioEnd`, la radio suivante reprend de là). Piste possible aussi
  pour la coupure d'~1 h (une radio coupée et reprise fait reculer le son).
- Radios du même format mais pas de la même fréquence (FIP 44,1 kHz ; 90s90s, West Coast, 181.FM, La Grosse Radio,
  SomaFM 48 kHz) : on ne passe de l'une à l'autre dans le même flux que si codage ET fréquence sont identiques
  (`Feed.sameFormat`) ; sinon l'ambiance repart proprement sur la radio choisie.
- « Choisir une radio » : la liste des radios du style (celle qui joue cochée), au lieu de « Autre radio » à l'aveugle.
- **Vérifié sur émulateur + fausse télé** avec un lecteur de contrôle (`ptscheck.py`, horodatages du flux reçu) :
  3 changements sans coupure (90s90s → West Coast → 181.FM → 215god → 90s90s) : 0 recul, 0 trou > 300 ms, son
  comme image ; vers FIP Hip-Hop (autre fréquence) : ancien flux fini proprement, nouveau flux sain, titre FIP affiché.
- **Radios choisies pour chaque style** (demande de Guillaume : une proposition de qualité, lisible partout) : 2 à 6
  radios par style, vérifiées (réponse, titre du morceau, joignables dans le monde, pas de pub en 5 min d'écoute,
  ≥ 128 kb/s) ; « Choisir une radio » ne montre plus qu'elles (l'annuaire ne sert qu'en secours). Écartées : 181.FM
  (pubs : « THIS STATION WILL CONTINUE AFTER THIS BREAK »), laut.fm et zeno.fm (pubs), Radio Art / Whisperings (pubs,
  96 kb/s), Radio Paradise (refuse plusieurs connexions depuis une même adresse), BBC (bloquée hors du Royaume-Uni)…
  Piano : seulement 2 radios passent tous les critères. Scripts de test : `tools/` non ; voir la recherche du 3/12.
- Titres nettoyés (`cleanTitle`) : codes de fin retirés (« [48] », « {+info…} »), « "Titre" - Compositeur - » remis
  dans l'ordre, indicatifs ignorés (« -- ID… », « SomaFM - … ID », adresses web) en gardant le titre d'avant.
- Retours de Guillaume (fin d'après-midi) : une durée par idée (calme 2-3 min, rap 30 s, électro 45 s, lo-fi 90 s,
  reggae 90 s ; sans le pack, c'est la durée de l'idée) ; idée Électro = Onde, Tunnel, Mandala, Cœur lumineux ;
  Vitrail sans « retour à zéro » à chaque basse (vague et éclat remplacés par `env` lissé + ondulation continue) ;
  Lumières dansantes : aigus lissés (`hi`) et vitesse du courant lissée pour toutes les scènes GPU (`spd`) ; Mer
  japonaise finie (ciel bokashi, Fuji, reflet du soleil sur les vagues, houle lissée) : vérifiée en vidéo du flux
  (émulateur + fausse télé). Vitrail et Lumières dansantes (AGSL) : pas vérifiables sur émulateur, à voir sur le téléphone.
- « 100% Acid Jazz » au piano et une radio parlée au classique : c'était la version 16h24 encore installée (annuaire) ;
  la 16h39 a des listes choisies pour ces styles.
- Notification pendant l'Ambiance (double logo : sans image, Android mettait l'icône de l'appli en grand et en petit) :
  image = photo affichée sur la télé, ou vignette dégradé + ondes pour les visualiseurs (sans texte : Android écrit le
  titre par-dessus) ; titre = morceau (sinon radio), « Ambiance · Sur <télé> » ; boutons « Suivant » et « Arrêter »
  seulement, sans position. Vérifié sur émulateur (dumpsys + carte du lecteur Android).
- Veilleur : télé « PLAYING » mais pas branchée → 1 min avant relance (fausse télé : arrêt à tort) ; arrêtée ou
  coincée → 20 s. Durées d'idées alignées sur les crans du curseur (reggae 1 min, lo-fi 2 min).
- Électro (retour de Guillaume : Beat Blender trop funk, Space Station trop ambient) : FIP Electro, Jungletrain.net
  (jungle/dnb), DnBRadio, SomaFM cliqhop, Radio Caprice Dark Techno, PsyStream (psytrance), écoutées 18 min chacune
  sans pub ni voix. Jungletrain et Caprice répondent « ICY 200 OK » (Shoutcast v1) : accepté par la pile HTTP d'Android
  (OkHttp), pas vérifié sur appareil. Idées : rangées par intérêt (Lo-fi, Classique, Hip-hop, Jazz, Électro, Reggae,
  Piano, Ambient, Lounge), 1 min au moins.
- **Pub au lancement de FIP** (Guillaume) : mon test ne pouvait pas la voir (FIP n'envoie aucun titre). Vrai test
  écrit : deux connexions à 12-15 s d'écart ; une radio en direct commence différemment, une séquence glissée au
  début commence pareil. FIP Electro : 30 premières secondes identiques (corrélation 1,0) → séquence insérée à
  chaque connexion. Toutes les radios Radio France retirées. Les 35 autres radios des listes : 0,01 à 0,68 (musique
  répétitive), aucune séquence insérée. Plus de recours à l'annuaire pour les styles qui ont une liste.
  Piano : une seule radio (YourClassical Peaceful Piano). Classique : Linn, Venice Classic, YourClassical Relax.
- Guillaume : une pub de temps en temps sur une radio, « c'est la vie » → Radio France remise dans les listes, jamais
  en premier (piano : Peaceful Piano puis Piano Zen). Tunnel : flashs sur la drum and bass → spectre, taille, éclat et
  vitesse avec inertie, écart clair/sombre resserré ; teinte de tous les visualiseurs lissée (elle suivait la brillance
  du son image par image).
- Tunnel trop sage après l'adoucissement (Guillaume : « on se fait un peu chier ») : jeu de lumière local ajouté —
  18 étincelles au hasard à chaque battement (halo + cœur blanc chaud, ~0,7 s), anneau de lumière né au fond sur une
  basse qui file vers soi, teintes qui varient avec la profondeur, rotation qui accélère en douceur avec les aigus.
  Vérifié en vidéo du flux (émulateur, Jungletrain). Jungletrain (« ICY 200 OK ») marche bien dans l'appli, titre compris.

## 2026-12-03 — Décision : Spotify / Deezer dans l'Ambiance, non
- Étudié : faire réagir les visualiseurs à Spotify, Deezer ou toute appli du téléphone. Les applis LED qui annoncent
  « synchro Spotify » écoutent en fait au micro ; l'accès de Spotify au rythme des morceaux est fermé aux nouvelles
  applis depuis fin 2024, Deezer n'ouvre plus son API. Seule voie : capter le son joué par le téléphone (fenêtre
  d'accord Android, téléphone à baisser à cause de l'écho, volume 0 incertain, décalage de la télé si la musique
  sort d'une enceinte Bluetooth).
- **Décision de Guillaume** : trop de bidouille pour une appli de qualité. L'Ambiance reste aux radios et à
  « Ma musique » (son dans la vidéo, toujours calé). Ça fait aussi découvrir de nouvelles musiques. Ne pas reproposer.

## 2026-12-03 (soir) — Appli télé : fiche, maquettes, moteur sorti dans `core/`
**Fait** (commité, pas poussé)
- Fiche de conception de l'appli Android TV / Google TV validée par Guillaume (`docs/appli-tele.md`) et 6 maquettes
  1920 × 1080 (`docs/appli-tele/*.jpg` : accueil, menu, réseau, lecteur, liaison par code, erreur de reprise).
- **Découpage en modules, étape 1** : le moteur (`cast/`, `data/`, `dlna/`, `lan/`, `net/`, `proxy/`, `subs/`, et les
  utilitaires de titres `PageTitle` / `Episodes`) passe dans le module `core/` (bibliothèque Android, versions play /
  libre). `app/` garde les écrans, le navigateur, les widgets. Aucun changement pour l'utilisateur.
  - Liens défaits : le service de diffusion ouvre l'appli par l'intention de lancement du paquet (plus de
    `MainActivity`) ; chargeur d'images (`net/Images`), couleurs de logos (`cast/ChannelArtColors`) et idées
    d'ambiance (`cast/AmbianceIdeas`) sortis des écrans ; adresse des fichiers NAS donnée au démarrage
    (`Smb.init`, appelé par `SmbProvider.onCreate` et `TvCast.init`) au lieu de `BuildConfig.APPLICATION_ID`.
  - Ressources du moteur dans `core/src/main/res` (textes, polices, icônes de notification) ; `tools/strings.py`
    range tout seul dans `core/` les clés citées par le code du moteur. Écrans : `CoreR` pour ces ressources.
  - Permissions, `CastService`, `SmbProvider` et réglages Cast déclarés dans le manifeste du moteur ; règles R8
    du moteur dans `core/consumer-rules.pro`.
- Vérifié : 68 tests avant et après (65 moteur + 3 appli), versions play et libre ; 4 APK (debug et publication) ;
  manifeste et ressources des APK publiés contrôlés (service, NAS, Cast seulement en play, textes en 23 langues) ;
  lancement sur émulateur : accueil et fenêtre Ambiance sans erreur.
- Image Google TV (Android 16, x86_64) téléchargée pour les essais de l'appli télé ; aucun émulateur télé lancé.

**Pas fait**
- Pas vérifié sur la vraie télé ni le téléphone : une diffusion complète (notification, NAS) après le découpage.
- Étape suivante : modules `:ui-common` (thème, lueur) et `:tv` (premiers écrans : liaison, réception, lecteur).

## 2026-12-03 (soir) → 2026-12-04 — Ambiance finie, vidéothèque du réseau, accueil façon Canal+, fiches, recherche
**Fait** (commité, pas poussé ; installé sur le téléphone de Guillaume)
- Ambiance : couleur par idée (accueil, lecture, notification) ; radios électro dance/house/techno d'abord ; lo-fi sans
  SomaFM Fluid ; Tunnel sans clignotement (la lueur du fond prenait la transparence du dernier point dessiné) ;
  analyse du son AAC réparée (NIA, Caprice) et relancée à chaque changement de radio ; renvoi du flux si la télé ne
  vient pas le chercher en 8 s ; Arrêter pendant le départ annule ; écran couché (aperçu à gauche, commandes à droite) ;
  thèmes Art (peinture, sculpture, vitraux, photo d'art, plein écran 16/9) et Textures (ambientCG, aplats écartés),
  Aléatoire (un thème par tour), Espace enrichi (galaxies, aurores, Voie lactée, Lune) ; images triées d'après leur
  taille, doublons écartés par empreinte ; crédit qui suit « Photo suivante ». Vitrail : version d'avant gardée.
- Écran d'attente fixe : plus d'« écran vivant » ni d'horloge (la Philips refuse une nouvelle image par minute) ;
  écran « Message » guidé (7 thèmes de deux couleurs, fond, écriture, place, motif, petite ligne, image ronde).
- Textes : plus de « IPTV », « Xtream », « M3U », abonnement ni fournisseur dans l'interface (23 langues).
- Vidéothèque du réseau (`core/lan/Videotheque.kt`) : dossiers « sur l'accueil » (maison dans le navigateur du réseau,
  « Mes vidéos » dans Sources), inventaire en arrière-plan gardé sur le téléphone, films/séries/autres vidéos.
- Accueil : Reprendre, Favoris, Chaînes, puis le contenu toutes sources mêlées (`core/data/HomeFeed.kt`) : récents,
  films, séries, genres fusionnés, catégories, au hasard, autres ; « Tout voir » en grille ; « Changer mes sources ».
- Fiche demi-écran (`app/ui/DetailSheet.kt`) : image, titre, année, durée, note IMDb, genres, résumé, grand bouton Lire
  (reprise, vu) ; séries : lance le bon épisode, saisons/épisodes/durée moyenne, bouton Épisodes.
- Titres et synopsis dans la langue du téléphone (`core/lan/Localized.kt` : Wikidata + section Synopsis de Wikipédia).
- Recherche : vidéothèque incluse ; filtre à cases à côté de la barre (Mes vidéos, Films libres, services, télé,
  PeerTube, Internet Archive), immédiat, y compris sur la page avant de taper ; plus de réglage des sources dedans.
- Barre d'onglets escamotable partout. Outil `tools/test-tele/fakenas.py` (faux NAS DLNA).

**Pas fait**
- **Page de confidentialité** à mettre à jour avant publication : titres envoyés à Cinemeta, Wikidata, Wikipédia.
- TMDB (affiches dans la langue, synopsis officiels) : compte dédié à créer par Guillaume, noté dans A-faire.md.
- Séries d'un service de chaînes : la fiche lance toujours le 1er épisode (pas de reprise). Tuiles des films libres
  non traduites. Certains films mal reconnus par l'annuaire (« Bienvenue chez les Ch'tis » → un autre film).
- Pas vérifié sur la vraie télé : la vidéothèque après le découpage en modules (testée sur émulateur et faux NAS).
- Rien poussé (≈ 35 commits) : attend l'accord de Guillaume.

## 2026-12-04 (nuit) — TMDB
**Fait** (commit d0b5dc4, pas poussé ; installé sur le téléphone)
- `core/lan/Tmdb.kt` : affiches, logos, fonds, titres, synopsis, durée, genres, note dans la langue du téléphone ;
  séries (saisons, épisodes, titres et images d'épisodes). Clé de Contrechamp (décision de Guillaume, provisoire), lue
  dans `local.properties` (`tmdb.key`) ou `TMDB_API_KEY` → `BuildConfig.TMDB_KEY` de core ; jamais dans le dépôt. Sans
  clé : Cinemeta + Wikidata/Wikipédia comme avant. Réseau coupé : `Tmdb.Unreachable`, rien n'est écrasé, réessai plus tard.
- Inventaire : tout est refait une fois avec TMDB (marque `tmdb2-<langue>`) ; un même film en plusieurs fichiers = une tuile.
- Fiche : note « ★ x TMDB ». Mention TMDB (texte officiel) dans « À propos ». Vérifié sur émulateur + faux NAS :
  « Les Évadés », « Le Voyage de Chihiro », « Dune : Deuxième partie », Breaking Bad en français.

**Pas fait**
- Logo TMDB dans « À propos » (texte seulement) ; page de confidentialité à écrire (TMDB) avant publication.
- Compte TMDB propre à Contrechamp, à créer plus tard (noté dans A-faire.md).

## 2026-12-04 (nuit, suite) — TMDB public, recherche, fiche
**Fait** (commits d7142b2, 0871e3e, 41a12cf ; pas poussé ; installé sur le téléphone)
- Clé TMDB du compte de développement Rollando Studio dans `gradle.properties` (publique, décision de Guillaume ; remplaçable par local.properties / TMDB_API_KEY). Logo TMDB dans « À propos » ; politique de confidentialité du site mise à jour (commit d43a930 du dépôt site, pas poussé).
- Fiche : série entière d'après TMDB (« 8 saisons · 73 épisodes (3 disponibles) ») ; note dans un encadré sur l'image (sans « TMDB »), année et durée sous le titre.
- Films libres : durée (Internet Archive, champ `dur`), titre/affiche/note/résumé TMDB en français (±1 an).
- Recherche (téléphone) : trier (par source, ajout, nom, année, note), genres toutes sources, masquer les vus, au hasard.
- Télé : écran Rechercher (mêmes réglages) et fiche (image encadrée, pas de fond ; « Lire » sélectionné). Vérifié sur l'émulateur tvcast-tv.
- Année entre parenthèses reconnue avant 1930 (Caligari (1919)).

**Pas fait**
- Fiche du téléphone pas vue à l'écran (émulateur pris par l'appli télé, même paquet).
- Télé : série d'un service (liste des épisodes), aura autour de l'image de la fiche (attend Aura.kt de dev-6c).

## 2026-12-04 (nuit) — Appli télé : premiers écrans, liaison avec le téléphone, aura (session dev-6c)
**Fait** (commité, pas poussé)
- Modules `ui-common` (thème partagé, textes de la télé) et `tv` (Android TV / Google TV, même identifiant,
  versions 100001+) ; ressources visibles des modules dépendants (`nonTransitiveRClass=false`) ; `tools/strings.py`
  répartit les textes entre core, ui-common et app.
- Télé : menu de gauche à 5 entrées (s'ouvre sur l'entrée en cours), accueil comme le téléphone (Reprendre, Mes
  favoris, Chaînes + Tout voir, films et séries de toutes sources), sélection animée (agrandie, liseré), **aura** de la
  vignette sélectionnée (ses couleurs floutées qui débordent, demande de Guillaume à la place de l'image en fond, jugée
  très moche), lecteur plein écran (commandes qui s'effacent, « Passer le générique » au-dessus de la barre et
  sélectionné d'office, message « je n'arrive pas à lire cette vidéo ici » après 10 s), dossiers du NAS depuis les
  favoris (dossiers techniques cachés), toutes les chaînes, réglages, accueil vide (relier / films libres).
- Liaison téléphone ↔ télé sans serveur (`core/link`) : mDNS, code à 4 chiffres (ECDH + HMAC, 5 essais), puis AES-GCM ;
  recopie des réglages (favoris, historique, NAS avec mots de passe rechiffrés, listes de chaînes M3U, sources,
  ambiances, style, pack soutien), appliquée au démarrage de la télé (redémarrage éclair, pas pendant la lecture,
  recopie identique ignorée) ; envoi d'une vidéo. Téléphone : « Relier une télé » dans les réglages, télés reliées en
  tête de la fenêtre « Télés » (la vidéo ouverte part à l'appli de la télé, sinon envoi habituel).
- Moteur : `HomeModel.kt` (Reprendre, sites, ordre des favoris partagés), `TvCast.thisDevice` / `appRoute`,
  `Videotheque.technicalFolder`, catalogue des films libres dans `core/src/main/assets`.
- Essais : émulateur Google TV (`tvcast-tv`, sans fenêtre), faux téléphone `tools/test-tele/fakephone.py` (liaison,
  mauvais code refusé, envoi de Sintel, recopie d'un favori NAS et d'Arte), faux NAS ; versions de publication play et
  libre (R8) construites, play lancée sur l'émulateur ; 68 tests verts.

**Pas fait / pas vérifié**
- Pas essayé avec un vrai téléphone et une vraie télé ensemble (un seul émulateur à la fois) ; la fenêtre « Relier une
  télé » du téléphone n'a pas été vue à l'écran.
- À faire : Ambiance dessinée par la télé, reprise des vidéos de sites qui retrouve la vidéo de la page, commandes du
  téléphone pendant que la télé lit, recopie dans l'autre sens (où on en est), micro pour la recherche, reçu d'achat
  signé pour le pack (aujourd'hui : « pack pris » recopié tel quel depuis le téléphone relié).

## 2026-12-04 (nuit, suite) — Appli télé : propositions de sélection, télécommande du téléphone, Ambiance, recherche vocale (session dev-6c)
**Fait** (commité, pas poussé)
- 10 propositions filmées de sélection (A à J) : `docs/appli-tele/propositions-selection.md` (étude du marché et des
  avis, recommandation **H** avec repli **A**) ; vidéos dans `docs/appli-tele/propositions/` (hors dépôt).
  En version de débogage : `--es aura H`.
- Téléphone → appli de la télé : quand la télé reliée lit, la page de lecture du téléphone la pilote (pause, avance,
  arrêt, position suivie chaque seconde) ; « Sur le téléphone » reprend au même endroit.
- Historique recopié dans les deux sens (le plus récent gagne) ; 2 tests.
- Télé : retour sur la vignette quittée, défilement calé en haut, fondu en haut des rangées.
- Télé : **Ambiance** jouée par la télé elle-même (grille des idées, préréglages avec le pack, plein écran avec
  « Suivant » et « Arrêter » en haut à droite). Le titre des œuvres Wikimedia n'affiche plus « title QS:… » (aussi
  sur le téléphone).
- Télé : recherche vocale (« Dicter ») ; le champ de recherche n'ouvre plus le clavier quand on passe dessus.
- Essais sur l'émulateur télé : lecture, Suivant, Arrêter, recherche au clavier et à la voix ; 71 tests verts ;
  version de publication télé construite.

**Incident** : `./gradlew install…` a installé la version télé sur le téléphone de Guillaume (connecté sans fil,
même identifiant d'appli). Remis aussitôt en version téléphone (`adb install -r -d`, données gardées). Désormais
`ANDROID_SERIAL` fixé.

**Pas fait / pas vérifié**
- Choix du style de sélection (Guillaume) : ensuite, retirer les autres de `tv/Look.kt` et `tv/Aura.kt`.
- Vrai téléphone + vraie télé ensemble ; reprise des vidéos de sites qui retrouve la vidéo de la page ; reçu d'achat
  signé pour le pack. L'Ambiance « Art » met ~30 s à démarrer sur l'émulateur (encodage logiciel ; à mesurer sur une
  vraie télé).

## 2026-12-04 (matin) — Ce qu'on prend à Kodi et Jellyfin
**Fait**
- Fiches `.nfo` (Kodi, Jellyfin, tinyMediaManager) lues dans la vidéothèque : `Film.nfo`, `movie.nfo` (film seul dans
  son dossier), `tvshow.nfo` (dossier de la série), ou simple lien TMDB/IMDb. L'identifiant donne le bon film même
  au titre ambigu (`Tmdb.pin`) ; le titre et l'année de la fiche passent avant ceux du nom du fichier.
- Images posées à côté sur le NAS (`poster.jpg`, `Film-poster.jpg`, `folder.jpg`, `fanart.jpg`, `clearlogo.png`…)
  avant celles de TMDB. Partages SMB seulement (pas les serveurs DLNA).
- Reprise d'un appareil à l'autre : « vu » et la position étaient recopiés du téléphone vers la télé seulement, et
  la recopie écrasait ce que la télé avait vu. Désormais datés et fusionnés dans les deux sens, le plus récent gagne.
- Tests : `NfoTest`, `WatchedMergeTest`. Installé sur le téléphone, Drive à jour. Commit 0ff6721, rien de poussé.

**Pas fait / à faire**
- Essai réel des `.nfo` et images locales sur un NAS (pas de faux serveur SMB sur le PC).
- Nom de l'appli : à voir plus tard avec Guillaume (nom propre + description dans le titre du store).

## 2026-12-04 (journée) — Appli télé : bandeau cinéma, fiche, séries, sons (session dev-6c)
**Fait** (commité, pas poussé), chaque point vu et validé par Guillaume en vidéo :
- Sélection : **bandeau cinéma** (F) choisi ; auras et styles d'essai retirés ; liseré en dégradé de la couleur de l'appli.
- Bandeau : note, année, durée ou saisons, deux genres, **logo du titre** (TMDB), préchargés sans animation.
- Rangées : plus de petit saut pendant l'agrandissement des vignettes (vérifié image par image).
- **Fiche** : s'ouvre depuis le bandeau (les rangées descendent, l'image ne bouge pas) ; même ligne d'infos que le
  bandeau plus une seconde ligne (âge conseillé, épisodes) ; accroche, résumé, distribution (sans noms de personnages),
  bouton « Bande-annonce » (appli YouTube, masqué si absente ; ouverture non testée faute de YouTube sur l'émulateur).
- **Page de série** façon Netflix : saisons, épisodes (image, titre, durée, avancement), résumé de l'épisode, lecture
  enchaînée (NAS et services) ; défilement minimal.
- **Sons** de l'interface, ambiance « accord » (choix de Guillaume), coupables dans les réglages.
- Recherche : « Dicter » (voix), champ qui n'ouvre le clavier qu'à l'appui sur OK.
- Ambiance jouée par la télé ; Wikimedia : titre des œuvres sans codes « QS: ».
- Bug corrigé : la télé ne faisait jamais l'inventaire de la vidéothèque du NAS.

**Pas fait / pas vérifié**
- Essai sur une vraie télé (perf. des petits boîtiers, liaison téléphone ↔ télé sur un vrai Wi-Fi, bande-annonce).
- Play Console : facteur de forme Android TV, captures télé, examen manuel de Google pour les applis télé.
- Achat du pack directement sur la télé ; reprise des vidéos de sites qui retrouve la vidéo de la page.

## 2026-12-04 (après-midi) — Appli télé : reprise des sites, Continuer à regarder, À propos, pack, publication (session dev-6c)
**Fait** (commité, pas poussé)
- **Reprise des vidéos de sites sur la télé** : la vidéo est retrouvée dans sa page (WebView invisible, son coupé,
  `core/browser/PageResolver.kt`), reprise à la bonne position ; sinon l'adresse gardée puis « Réessayer » qui relance
  la recherche. Détecteur de vidéos (`VideoSniffer`) déplacé de app vers core (relu par la session TVcast).
- **Continuer à regarder** de l'accueil Android TV (Watch Next) ; l'accueil Google TV ne l'affiche pas aux applis
  non partenaires (programme Engage : 100 000 utilisateurs/jour, lecteurs exclus).
- Réglages : **À propos** (partager, noter, signaler un problème par QR code ; signature ; TMDB), **pack soutien**
  (merci, ou achat sur la télé). Chaînes : favorites et déjà regardées, écran vide qui explique.
- Bugs corrigés : une reprise ratée effaçait la position (téléphone aussi) ; le lecteur ne signalait jamais l'échec
  d'une reprise ; le pack n'était jamais ouvert sur la télé ; un dossier de NAS reçu n'était lu qu'au lancement
  suivant ; titre de la première rangée à moitié effacé.
- Publication préparée (`store/tv/`) : bannière 1280 × 720, 4 captures fr/en (films libres), Wi-Fi facultatif.

**Pas fait / bloquant**
- **`librtmp-jni.so` n'est pas aligné sur 16 Ko** : Google refuse la mise en ligne (téléphone et télé). Décision de
  Guillaume : retirer la lecture RTMP ou recompiler la bibliothèque.
- Pas d'essai sur une vraie télé ; bande-annonce (YouTube) non testée.

## 2026-12-04 (midi) — Téléchargement et profils de la famille
**Fait**
- Télécharger un film ou des épisodes du NAS (fiche → bouton ↓) : qualité d'origine (copie par blocs de 1 Mo, reprise
  après coupure) ou « plus léger » (converti sur le téléphone par Media3 Transformer : 720p, H.265 sinon H.264, AAC
  stéréo, langue du téléphone). Tailles et place libre affichées avant. Service au premier plan (dataSync), rangée
  « Téléchargés » en tête de l'accueil. La copie est lue à la place du NAS ; reprise, « vu » et « Reprendre » restent
  ceux de l'original. Essayé sur émulateur avec le faux NAS : version légère (1080p 80 Mo → 720p 33 Mo), copie
  d'origine, saison de 7 épisodes, lecture NAS coupé, retrait. Commit e16223f.
- Profils (Réglages → Profil) : chacun son « Reprendre » et ses « vu », fusionnés par profil avec la télé. Profil
  enfant (6/10/12/16 ans) : vidéothèque de son âge seulement, le plus strict des classifications du pays et des
  États-Unis (la française met presque tout en « tous publics »), âge inconnu caché ; ni favoris, ni chaînes, ni
  services. Essayé sur émulateur. Commit 166c0b9.
- Appli Play : 7,3 → 7,5 Mo.

**Pas fait / à faire**
- Télé : ligne « Profil » et accueil enfant (demandé à la session télé, API donnée).
- Version légère : sans les sous-titres intégrés (le convertisseur ne les garde pas).
- Profil enfant sans code : on peut repasser au profil principal librement.
- Play Console : déclarer le service au premier plan « dataSync » (téléchargement lancé par l'utilisateur).
- RTMP (bibliothèque refusée par Play, pages de 16 Ko) : retrait conseillé, en attente de l'accord de Guillaume.

## 2026-12-04 (après-midi) — Téléphone : retours de Guillaume

**Fait**
- Téléchargement : **réservé au NAS** (décision de Guillaume : « tu télécharges ce que tu détiens toi-même »). Pas de téléchargement pour les films libres, PeerTube ni les services.
- « Marquer vu » marche pour tout (NAS, films libres, services) ; retoucher « Vu » le retire.
- Recherche : le tri et le filtre ne font plus qu'**un bouton** (la recherche tient sur une ligne) ; le menu montre « Trier », « Masquer les vus », puis « Chercher dans ».
- Fiche d'un film : le bouton de lecture n'affiche plus que ▶ (« Lire » était coupé à côté de « Marquer vu » et du téléchargement) ; un film commencé a une petite barre de reprise sous ▶.
- « Tout voir » d'une rangée : trois colonnes comme la recherche (au lieu de deux) ; la fiche s'ouvre par-dessus la grille, le retour y ramène, « Lire » ferme la grille.
- Essayé sur l'émulateur, installé sur le téléphone, Drive à jour (commit 987d2c2, pas poussé).

**Pas fait**
- Rien de poussé.
- **Une seule règle d'écarts pour toutes les vignettes** (`Tiles` dans `MediaCard.kt`) : marge de 16 dp sur les côtés (alignée sur les titres), 4 dp entre deux vignettes en largeur comme en hauteur, 8 dp en hauteur quand un nom est écrit sous la vignette, affiches en grille de 104 dp minimum. Appliquée à l'accueil (rangées, tuiles d'actions, tous les favoris, tout « Reprendre »), « Tout voir », la recherche, le catalogue d'un service, les dossiers du réseau, les favoris et sites, la mosaïque des chaînes (80 dp minimum pour garder quatre colonnes) et le navigateur. Toute nouvelle grille ou rangée de vignettes doit prendre ces valeurs.

## 2026-12-04 (fin d'après-midi) — Grande relecture du code : une règle commune partout

Demande de Guillaume : des règles communes pour les composants semblables, sur le téléphone comme sur la télé, et un code relu en entier (doublons, organisation, efficacité) pour qu'il dure.

**Fait** (tout est fusionné dans main, rien n'est poussé)
- Aides communes : `util/Text` (fold, key, words, clock) dans core, `Labels` (genre, durée, note) dans ui-common.
- Profil enfant : les vidéos dont l'âge est inconnu sont cachées par défaut. L'interrupteur « Montrer aussi les vidéos sans âge connu » est dans la fiche du profil.
- Données du moteur (fusion a9b0801) :
  - caches sur fichier (`JsonFileCache`), écrits par lots, avec éviction des plus anciens ; migration des anciens caches au premier lancement ;
  - écritures regroupées pendant la lecture et les téléchargements (au plus 30 s) ;
  - sauvegarde complète : vidéothèque, profils, sources, films libres ;
  - filtre Xtream appliqué dès l'import ;
  - `Engine.init` comme point de départ unique ; `update {}` pour les mises à jour d'état.
- Média et réseau (fusion 2171c3e) :
  - une seule sonde par vidéo (`net/Probe`) ;
  - cache d'images rangé par taille ;
  - la grande liste de pubs est réparée (elle ne se chargeait jamais) et la télé l'a aussi ;
  - `net/Upnp` et `net/Parallel` ; code mort retiré ; mémoire bornée pendant un long direct.
- Téléphone (fusion 21d385b) :
  - système de design : `Radius`, `AppShapes`, `AppColors`, `Palette`, `AppType` dans le thème ; `Design.kt` ; `Components.kt` (SectionTitle, ScreenHeader, AppSheet, BigButton, SettingRow, InfoCard, EmptyState, LoadingBlock, Pill…) ;
  - découpage des gros fichiers ;
  - fluidité : le cadre ne se redessine plus chaque seconde, et les classes du moteur sont déclarées stables ;
  - catalogue `gradle/libs.versions.toml` ; 716 imports ; code et textes morts retirés.
- Tuiles de chaînes à 80 dp partout (4 colonnes sur 375 dp).
- Écran vide compact dans les fenêtres du bas : le choix de télé garde ses boutons visibles.
- Logique commune (fusion be523be) :
  - `Resume.at` : une seule règle de reprise, 5 s avant l'arrêt, du début si l'arrêt est avant 30 s ; elle vaut pour toutes les sources ;
  - `Details` (fiche), `Browse` (recherche), `LanBrowser` (dossiers du réseau), `IptvStore.channelsWith`, `Skips.current`, `Resolver.mediaFor`, `Channel.toMedia`.
- Vérifié sur l'émulateur :
  - envoi d'un film du NAS vers la fausse Philips (ajoutée par IP) ;
  - reprise, pause, avance, arrêt ;
  - une seule sonde par vidéo, liste de pubs chargée ;
  - accueil, recherche, fiche d'un film et d'une série.
- Installé sur le téléphone de Guillaume ; Drive à jour.
- Télé (session télé) : TvDims, TvColors et un seul bouton (766887e) ; code mort et clés (529c788) ; bascule en cours sur la logique commune, avec « Épisode suivant » sur la télé.

**Pas fait / à vérifier sur les vrais appareils**
- Sur la vraie Philips :
  - MKV distant (voix, sous-titres, Dolby Vision) ;
  - direct HLS long relayé ;
  - flux à image et son séparés ;
  - recherche automatique des télés ;
  - dossiers SMB.
- Premier lancement après mise à jour : vérifier que les affiches et « Reprendre » sont toujours là (migration des caches).
- Fenêtre d'une série Xtream (« Réessayer ») : garde son propre chargement.
- Nouveau format de sauvegarde (2) : une ancienne version de l'appli le refuse proprement.

## 2026-12-04 (soir) — Lien avec Contrechamp, et reprise à l'arrêt

**Fait**
- **Reprise.** La dernière position est notée à l'arrêt et au changement de vidéo, puis écrite tout de suite (edcde0b). Le défaut a été signalé par la session télé.
- **Lien Contrechamp, côté UTC** (fusion 76da6dd). Contrat v1 dans `~/Dev/Gestion de projet/lien-contrechamp-universal-tv-cast.md`.
  - `data/Available.kt` : liste des titres disponibles (Xtream par identifiant TMDB, ou titre et année ; films libres ; vidéothèque gardée sans expiration).
  - `data/TitlesProvider.kt` : `/info`, `/titles`, `/titles/{type}/{id}`.
  - `data/Callers.kt` : contrôle de l'empreinte de l'appelant. La clé de debug de Contrechamp n'est acceptée qu'en debug, comme le shell.
  - Lien `universaltvcast://title/{type}/{tmdbId}`.
  - « Voir dans Contrechamp » sur la fiche et à la fin d'une vidéo.
  - 3 textes dans les 23 langues.
  - Paragraphe de confidentialité dans ~/Dev/site (e8e4227, pas poussé).
- **Essai croisé avec Contrechamp réussi** sur l'émulateur (session dev-f6) :
  - « Où regarder » ouvre UTC, et « Voir dans Contrechamp » revient vers Contrechamp ;
  - « Trouver pour ce soir » propose le catalogue UTC ;
  - avec UTC absent, aucun plantage.
- Installé sur le téléphone, Drive à jour.

**Pas fait**
- `CONTRECHAMP_PLAY` et `CONTRECHAMP_EAS` sont à remplir dans `Callers.kt` à la publication de Contrechamp. D'ici là, aucune version release de Contrechamp ne peut lire la liste.
- Les données de test d'UTC sur l'AVD tiiz-recent ont été effacées pendant l'essai : il faut remettre les racines du faux NAS au prochain essai.
- Rien n'est poussé (UTC ni site).

## 2026-12-04 (nuit) — Fiche Play Store et Play Console

**Fait**
- Fiche réécrite pour la version actuelle (fr, en, puis 22 langues), captures refaites, AAB 1.0.0 signé (commits d7f0257, 3a362bb).
- Play Console (compte Rollando Studio, appli id 4973735118447527960) :
  - appli créée (com.rollandostudio.universaltvcast, appli, sans frais) ;
  - déclarations : confidentialité (…/universal-tv-cast/privacy), accès sans restriction, pas d'annonces, public 13 ans et plus, pas d'identifiant publicitaire, pas d'appli gouvernementale, ni financière, ni santé, sécurité des données « aucune donnée collectée ni partagée » ;
  - paramètres : catégorie « Lecteurs et éditeurs vidéo », contact rollandostudio@gmail.com, site rollandostudio.com ;
  - fiche par défaut (en-US) + 23 langues, relues après rechargement ; icône, bannière, 7 captures en-US, 6 captures fr-FR ; déclaration IA « ne pas signaler » ; fiche enregistrée ;
  - production : 178 pays ciblés ; version 1 ouverte (brouillon), nom « 1.0.0 » tapé, pas encore d'AAB.

**Pas fait**
- Classification du contenu (IARC) : la remplir vaut acceptation des conditions de l'IARC, attend l'accord de Guillaume.
- AAB à glisser par Guillaume (12 Mo > limite de 10 Mo de l'outil) : `app/build/outputs/bundle/playRelease/app-play-release.aab`.
- Pack soutien `pack_soutien` 2,99 € : demain, après le profil de paiement.
- Statut de professionnel à déclarer avant février 2027 (bandeau de la Console).
- Envoi à l'examen.
