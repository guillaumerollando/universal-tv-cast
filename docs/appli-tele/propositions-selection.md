# Sélection à la télécommande : 10 propositions

**Choix de Guillaume (2026-12-04, matin) : F, le bandeau cinéma**, « de très très loin » : cohérent, pertinent, prenant.
Les auras (A à E, H, J) : jugées très moches (il les imaginait bien plus diffuses) ; H : animation pas réussie. D était
la moins mauvaise des auras. Les autres styles et toute l'aura ont été retirés du code (`tv/Card.kt` : liseré blanc
net ; `Cinema` dans `tv/Home.kt` : le bandeau). Vidéo du résultat : `propositions/F-choisie.mp4`.

2026-12-04 (nuit). Vidéos (sur le PC, pas dans le dépôt) : `docs/appli-tele/propositions/A.mp4` … `J.mp4`, et
`toutes-les-propositions.mp4` qui les enchaîne. Même parcours pour toutes : on descend sur la rangée « Films », on
passe d'affiche en affiche, on remonte, on revient. Essayer sur l'émulateur : `adb shell am start -n
com.rollandostudio.universaltvcast/.tv.TvActivity --es aura H` (version de débogage).

| | Nom | Ce qu'on voit |
|---|---|---|
| **A** | Aura douce | L'affiche grandit un peu (×1,08), fin liseré ambre (couleur de l'appli), ses couleurs débordent doucement autour. |
| **B** | Aura seule | Pas de liseré : l'affiche grandit (×1,10) et sa lumière, plus ample et plus forte, suffit à la désigner. |
| **C** | Liseré de l'affiche | Le liseré prend la couleur la plus vive de l'affiche (éclaircie), aura un peu plus discrète. |
| **D** | Lumière d'ambiance | Comme A, et le haut de l'écran se teinte doucement de la couleur de l'affiche sélectionnée (couleur seule, jamais d'image), comme le mode ambiant de YouTube. |
| **E** | Relief | Façon Apple TV : l'affiche se soulève (×1,12) avec une ombre portée, un reflet lumineux la traverse une fois, liseré blanc, aura légère. |
| **F** | Bandeau cinéma | Façon Netflix / Google « immersive list » : l'image horizontale du film (TMDB, jamais l'affiche étirée) en grand en haut à droite, fondue dans le fond ; liseré blanc net. |
| **G** | Fond plein écran | Façon habillages Kodi (Arctic Zephyr, Aeon) : l'image du film en fond de tout l'écran, assombrie ; les rangées par-dessus ; liseré blanc. |
| **H** | Affiche qui s'ouvre | Façon Netflix 2025 : sélectionnée, l'affiche s'élargit en format cinéma et montre l'image du film avec son titre ; les voisines se poussent. |
| **I** | Projecteur | La rangée en cours s'assombrit, seule l'affiche sélectionnée reste en pleine lumière (×1,10, liseré blanc). |
| **J** | Néon | Un liseré lumineux aux couleurs de l'affiche (et blanc) tourne lentement autour d'elle, avec une lueur douce. |

## Ce que font les autres (étude du 2026-12-04, sources dans la session)

- **Google** (Android TV, Compose for TV) : agrandissement ×1,1 et liseré de 3 dp par défaut ; la lueur et le liseré
  peuvent prendre la couleur de l'image. **Apple** : pas de liseré, l'élément se soulève (parallaxe, reflet).
  **Netflix** (2025) et le modèle « immersive list » de Google : le fond change avec la sélection. **Plex, Emby,
  Kodi** : liseré (blanc, vert, couleur du thème).
- **Avis des utilisateurs** : la plainte n° 1 (Plex, 2020 à 2026) est « on ne voit pas ce qui est sélectionné » avec un
  liseré blanc fin, surtout sur les affiches claires, et pour les personnes qui voient mal. L'agrandissement seul est
  jugé trop discret. Les fonds qui changent plaisent s'ils restent discrets, agacent s'ils sont lents ou chargés
  (mode ambiant de YouTube : des extensions existent pour le couper).
- **Accessibilité** : ne jamais compter sur la couleur seule (daltonisme) ; un indicateur net et contrasté
  (3 à 4 dp à 3 m de distance).

## Ma recommandation

**H** (l'affiche qui s'ouvre), la plus « appli de cinéma » et la plus parlante : on voit l'image du film et son titre
sans quitter la rangée, avec un liseré net. Pour les vignettes sans image horizontale (chaînes, favoris, vidéos non
reconnues), elle retomberait sur **A** (lueur douce + liseré). Les combinaisons sont possibles (ex. H + le haut de
l'écran de D).

Les autres en bref :
- **A / C** : sûres et dans l'esprit « lumière » de l'appli ; elles cochent les trois points de l'étude (agrandissement,
  liseré net, lueur aux couleurs du contenu).
- **F / G** : très cinéma, mais elles dépendent d'une bonne image horizontale (certaines contiennent le titre écrit en
  gros) et font bouger tout l'écran à chaque déplacement.
- **B** : spectaculaire, mais sans repère net sur les affiches claires (plainte n° 1 des utilisateurs de Plex).
- **D** : jolie, le haut de l'écran change de couleur à chaque déplacement.
- **E** : très Apple, moins dans l'esprit de l'appli (son reflet en dégradé animé faisait planter l'émulateur : remplacé
  par une bande simple ; à surveiller sur les petites télés).
- **I** : très lisible, un peu austère.
- **J** : la plus originale, à doser (une animation permanente peut lasser).

Une fois choisi, les autres styles sont retirés du code (`tv/Look.kt`, `tv/Aura.kt`).
