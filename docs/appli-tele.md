# Universal TV Cast sur la télé (Android TV / Google TV) — fiche de conception

État (2026-12-04) : **validée, en construction**. Fait : modules `ui-common` et `tv`, accueil (Reprendre, favoris,
chaînes + Tout voir, films et séries de toutes sources, effet cinéma, animations), lecteur (Passer le générique
sélectionné d'office, message si rien ne démarre), dossiers du NAS depuis les favoris, toutes les chaînes, liaison par
code, recopie des réglages, envoi d'une vidéo du téléphone, réglages ; recherche et fiche (session TVcast).
Fait aussi (nuit du 4) : Ambiance jouée par la télé, commandes du téléphone pendant que la télé lit, historique
recopié dans les deux sens, recherche vocale, 10 propositions de sélection ; **choix : bandeau cinéma (F)**, sans aura (`appli-tele/propositions-selection.md`).
À faire : reprise des vidéos de sites qui retrouve la vidéo de la page,
reçu d'achat signé pour le pack.
Date : 2026-12-03.

## 1. Principe

- **Le téléphone reste le cœur.** Il marche avec toutes les télés, y compris les capricieuses (Philips Titan OS…).
  L'appli télé est un **bonus** pour ceux qui ont Google TV, Android TV ou un boîtier (Chromecast avec Google TV,
  Freebox Pop, décodeurs, Fire TV…).
- **Même appli, même fiche Play**, avec une interface pensée pour la télécommande.
- **Aucun serveur, aucun compte** : le téléphone et la télé se parlent directement par le Wi-Fi de la maison.
- **Rien à taper sur la télé** : tout ce qui demande du texte se fait sur le téléphone.

Pourquoi : la place est libre (étude du 2026-12-03 : aucune appli télé ne réunit chaînes gratuites, films libres,
PeerTube, NAS et ambiance ; les navigateurs télé sont mal notés ; la saisie à la télécommande est la plainte
n° 1). Google TV / Android TV : ~300 M d'appareils actifs, premier système de télé connectée en Europe (~1/3).

## 2. Ce qui va sur la télé, ce qui n'y va pas

| Sur la télé | Pas sur la télé (téléphone seulement) |
|---|---|
| Accueil, Reprendre, favoris | **Navigateur** (trouver une vidéo dans un site) |
| NAS et dossiers du réseau | **Réglages compliqués** : ajouter une source, un NAS, un service de chaînes, une radio… |
| Chaînes gratuites, guide des programmes | Toute saisie de texte (adresses, identifiants, recherche longue) |
| Films libres, PeerTube | |
| Photos (albums envoyés du téléphone) | |
| Ambiance (plein écran, dessinée par la télé) | |
| Lecteur complet (sous-titres, langue audio, sauts de générique) | |
| Personnalisation simple (couleur, horloge) | |

Quand une action demande un réglage absent de la télé, l'écran le dit simplement : « Pour régler ça, ouvre
Universal TV Cast sur ton téléphone. »

**Vidéos de sites web** : le téléphone les trouve et les envoie, et la télé les joue. Elles ont **aussi** leur place
dans « Reprendre » sur la télé (décision de Guillaume : une fonction qui ne marche pas à tous les coups se fait
quand même, avec une bonne gestion d'erreur).
- Pour reprendre, la télé garde l'adresse de la **page** (l'adresse de la vidéo expire souvent) et y retrouve
  la vidéo elle-même, sans rien afficher, avec le même moteur de détection que le téléphone.
- Problème connu sur le téléphone : la reprise d'un site ne marche pas toujours du premier coup, et il faut
  parfois toucher la vidéo dans la page pour qu'elle démarre. La télé fait la même tentative (y compris ce
  « toucher » automatique quand c'est possible).
- **Si rien ne démarre au bout d'environ 10 s** : message clair, sans jargon, « Je n'arrive pas à reprendre
  cette vidéo ici. Essaie depuis ton téléphone. », avec un bouton « Réessayer ». Jamais d'écran noir muet.

## 3. Le téléphone et la télé ensemble

1. **Liaison, une seule fois** : la télé affiche un code à 4 chiffres, on le tape sur le téléphone. Ce code sert
   à créer une clé partagée : tout ce qui passe ensuite est chiffré, et aucun autre appareil du Wi-Fi ne peut
   envoyer à la télé.
2. **Recopie automatique** dès que les deux sont sur le même Wi-Fi : sources, favoris, accès au NAS (mot de passe
   chiffré sur la télé), radios, ambiances, personnalisation. La télé garde tout et marche ensuite seule.
3. **Dans l'autre sens** : la position de lecture (« Reprendre ») revient au téléphone.
4. **Envoyer vers l'appli télé** : le téléphone voit que la télé a l'appli et l'envoie là plutôt qu'au lecteur
   DLNA / Cast de la télé. Pour l'utilisateur, rien ne change (« Envoyer »), mais c'est mieux : démarrage
   rapide, avance précise, sous-titres toujours affichés, photos sans noir, Ambiance sans vider la batterie
   du téléphone.
5. **Clavier** : si un champ texte apparaît malgré tout sur la télé (recherche), le téléphone propose « Taper ici ».

Découverte sur le réseau : la télé s'annonce (mDNS / NSD, comme le reste de l'appli trouve déjà les télés).
Fonctionne aussi dans la version libre (sans Google).

## 4. Navigation à la télécommande

- **Même accueil et même logique que le téléphone** (Guillaume, 2026-12-04) : Reprendre, Favoris (qui mélangent
  dossiers du NAS, ambiances, chaînes…), Chaînes, puis les films. Le NAS s'ouvre depuis ses favoris, pas depuis
  le menu. On adapte l'appli à la télécommande, on ne la repense pas.
- **Rangée Chaînes de l'accueil** : finit par une tuile « Toutes les chaînes », comme sur le téléphone.
- **Aura de la sélection** (Guillaume, 2026-12-04, à la place du premier « effet cinéma », jugé très moche : une
  affiche verticale étalée sur un écran horizontal ne marche pas) : autour de la vignette sélectionnée, ses propres
  couleurs très floutées débordent doucement, comme le fond flouté de la lecture verticale sur le téléphone. Aucune
  image en fond d'écran ; en haut, seulement le titre et les infos de l'élément sélectionné.
- **Recherche** : au micro de la télécommande, ou tapée sur le téléphone relié ; jamais au clavier de la télé.
- **Animations soignées, priorité haute** (Guillaume : « c'est ce qui apporte le dynamisme et le côté fini ») :
  sélection qui grandit et s'allume en douceur, défilement des rangées qui suit la sélection, menu qui glisse,
  fondus entre écrans et fonds. Vérifiées en mouvement (enregistrement vidéo de l'émulateur), pas sur des images figées.
- **Barre latérale à gauche, cinq entrées seulement** : Accueil, Rechercher, Chaînes, Ambiance, Réglages. Repliée
  en icônes, elle s'ouvre quand on va à gauche.
- **Élément sélectionné bien visible** : légèrement agrandi (~1,08×) et entouré d'une **lueur à la couleur
  d'accent** (dans l'esprit de l'appli), jamais seulement un changement de couleur.
- **Écran en largeur**, rangées horizontales de grandes tuiles lisibles à 3 m, marges de sécurité sur les bords.
- **Lecteur** : OK = pause, gauche / droite = reculer / avancer, haut / bas = sous-titres, langue, épisode suivant.
  « Passer le générique » comme dans toutes les applis : au-dessus de la barre d'avancement, à droite, et
  **sélectionné d'office** quand un générique est trouvé (OK suffit). Pas de rappel des touches à l'écran.
- **Retour** toujours prévisible : il revient à l'écran précédent, puis à l'accueil, puis quitte.
- Aucun geste tactile (glisser, appui long) : tout est accessible aux flèches et à OK.

**Maquettes** (1920 × 1080, à valider) : `docs/appli-tele/*.jpg` — accueil, menu ouvert, réseau (NAS), lecteur,
liaison par code, erreur de reprise. Sources HTML dans `docs/appli-tele/maquettes-src/` (`python3 gen.py`, puis
pour chaque page : `google-chrome --headless=new --window-size=1920,1080 --screenshot=<nom>.png file://…/<nom>.html`).

## 5. Écrans et ordre de construction

Chaque écran n'apparaît sur la télé qu'une fois **propre à la télécommande** (la relecture de Google refuse
l'appli si un seul écran ne l'est pas). On peut donc publier tôt et ajouter au fil des versions.

1. **Socle** : liaison par code, réception de ce que le téléphone envoie, lecteur télé, écran d'attente.
2. **Accueil** : même ordre que le téléphone (choix de Guillaume) : Reprendre, Favoris, Chaînes, puis les rangées
   de contenu de `core/…/data/HomeFeed.kt` (récents, films, séries, genres, catégories, au hasard, autres ; NAS et
   services mêlés). La télé ne fait que dessiner ces rangées ; barre latérale.
3. **NAS et dossiers** : parcours, affiches, reprise.
4. **Photos et Ambiance** (Ambiance dessinée sur la télé, visualiseurs compris).
5. **Chaînes gratuites** et guide des programmes.
6. **Films libres et PeerTube.**
7. **Personnalisation simple, réglages minimaux** (et renvoi vers le téléphone pour le reste).

## 6. Organisation du code : bien séparé

Aujourd'hui l'appli est **un seul module** (`:app`, ~27 000 lignes : ~17 000 de « moteur », ~10 000 d'écrans,
déjà en Compose, la technique recommandée par Google pour la télé).

Proposition :

| Module | Contenu |
|---|---|
| `:core` | le moteur, sans écran : sources, NAS / DLNA, chaînes, lecture, sous-titres, Ambiance (dessin des visualiseurs), réseau, liaison téléphone ↔ télé |
| `:ui-common` | identité visuelle partagée : couleurs, thème, images, lueur, textes traduits communs |
| `:app` | les écrans du **téléphone** (inchangés) |
| `:tv` | les écrans de la **télé** (Compose for TV), son propre point d'entrée télé |

- Le code du téléphone et celui de la télé **ne se mélangent pas** : chacun a son module d'écrans, et ils
  partagent le même moteur.
- **Deux builds**, même identifiant d'appli et même fiche Play : celui du téléphone et celui de la télé (piste
  « Android TV » de la Play Console). Le téléphone ne transporte pas le code de la télé, et inversement.
- Les versions `play` / `libre` existantes restent valables pour les deux.
- **Documentation nécessaire et suffisante** (demande de Guillaume) : le code s'explique de lui-même ; on écrit
  seulement les choix d'architecture (découpage en modules, qui dépend de quoi, comment ajouter un écran télé,
  liaison téléphone ↔ télé) dans le README et AGENTS.md, pour qu'ils durent et soient reproduits par un futur
  agent. Un commentaire dans le code seulement quand un choix ne se devine pas. Pas de surcharge.
- **Première étape, faite le 2026-12-03** : le moteur est sorti de `:app` vers `:core` (aucun changement pour
  l'utilisateur ; 68 tests passent avant et après, versions Play et libre, debug et publication). Règles de la
  séparation : README, « Où est quoi ». `:ui-common` et `:tv` viendront avec les premiers écrans télé.

## 7. Publication

- Même fiche Play, inscrire le format « Android TV » (Play Console > Configuration > Paramètres avancés > Facteurs
  de forme), piste de publication télé séparée.
- Bannière 320 × 180 avec le nom écrit dedans (par langue), captures d'écran télé, **mention d'Android TV dans
  la description** (sinon refus).
- Manifeste télé : `leanback` non obligatoire, écran tactile non requis, point d'entrée `LEANBACK_LAUNCHER`.
- Fiche : mettre en avant NAS, photos, Ambiance, chaînes gratuites, films libres. **Jamais** IPTV, Xtream, M3U,
  ni de nom de site de vidéos.
- Rangées sur l'écran d'accueil de Google TV (« Continuer à regarder ») : plus tard, accès à demander à Google
  (Engage SDK). Écran de veille système : impossible pour le grand public sur Google TV, donc l'Ambiance reste
  un mode de l'appli.
- Aucun coût supplémentaire (compte Play existant, pas de récepteur Cast payant).

## 8. Tests

- **Émulateur Android TV / Google TV sur le PC : l'outil principal** (choix de Guillaume ; les vrais boîtiers sont
  modestes, l'émulateur les représente bien). Image `google-tv` x86_64, profil léger. Un seul émulateur à la fois
  pour toutes les sessions, et seulement avec l'accord de Guillaume.
- Ce qu'il couvre : interface aux flèches, lecteur, Ambiance, chaînes, films libres, reprise des sites. Le NAS par
  son adresse (l'émulateur sort sur le réseau de la maison à travers le PC).
- Ce qu'il ne fait pas tout seul : être **trouvé** sur le Wi-Fi (l'annonce mDNS ne traverse pas le réseau
  interne de l'émulateur). Pour tester la liaison : redirection d'un port du PC vers l'émulateur, et sur le
  téléphone (ou un faux téléphone sur le PC) un ajout de la télé par adresse, réservé aux tests.
- Un vrai appareil (prêté par un proche) seulement pour une vérification finale avant publication, si possible.
- Suite de tests du moteur inchangée ; tests de la liaison avec un faux téléphone, comme la « fausse télé » actuelle.

## 9. Pack soutien

- **Pris sur le téléphone, il vaut sur la télé.** Sans le pack, la télé verrouille exactement ce que verrouille
  le téléphone (même liste, définie une seule fois dans `:core`) : jamais de fonction payante offerte sur la télé.
- Si la télé utilise le même compte Google : elle retrouve l'achat elle-même (Google Play).
- Sinon : à la liaison, le téléphone transmet le reçu d'achat **signé par Google** ; la télé vérifie cette
  signature sur place (clé publique de l'appli), sans serveur. Un reçu falsifié est refusé.
- Achat possible aussi depuis la télé (Google Play y fonctionne).

## 10. Décisions prises (2026-12-03)

- Navigateur : sur le téléphone seulement. Reprise des vidéos de sites : **oui** sur la télé, avec message
  « essaie depuis ton téléphone » après ~10 s d'échec.
- Réglages compliqués et saisie : téléphone seulement, renvoi clair depuis la télé.
- Code séparé en modules (`:core`, `:ui-common`, `:app`, `:tv`), documentation juste nécessaire.
- Tests sur émulateur Android TV.
- Pack soutien partagé, fonctions payantes verrouillées pareil sur la télé.
- Nom : « Universal TV Cast », comme sur le téléphone (le nom moins parlant sur la télé est accepté).
