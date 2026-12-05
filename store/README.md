# Publication sur Google Play

Tout ce qu'il faut pour la fiche Play Store de **Universal TV Cast** (même nom dans toutes les langues).

## Contenu de ce dossier

- `metadata/android/<langue>/` : titre (≤ 30 car.), description courte (≤ 80) et longue (≤ 4000) au format fastlane
  `supply` (`title.txt`, `short_description.txt`, `full_description.txt`), en **24 langues** : les 23 de l'appli, plus
  `es-419` (espagnol d'Amérique latine). Référence : `fr-FR` et `en-US` ; les autres sont traduites depuis `en-US`
  avec les mots de l'appli (« Reprendre », « Ambiance », « Pack soutien »…).
- `screenshots/<langue>/` : captures téléphone 1080 × 2400 (`fr-FR`, `en-US` ; les autres langues reprennent
  `en-US`), plus la capture de la télé en Ambiance (1920 × 1080, toujours en dernier : `06-` en fr, `07-` en en).
  1. accueil (télé choisie, Reprendre avec avancement, rangées en affiches) ; 2. fiche d'un film ; 3. onglet Rechercher
  (mur d'affiches) ; 4. lecture sur la télé (télécommande) ; 5. Personnalisation (pack soutien) ; 6. page d'accueil
  d'un nouveau venu (en seulement) ; puis l'écran de la télé en Ambiance. Refaites le 2026-12-04 (nouvelle interface).
  Une seule capture pour l'Ambiance, en dernier : c'est la fonction payante (pack soutien), l'appli gratuite fait le
  reste.
- `icon-512.png` : icône haute résolution (512 × 512) ; `feature-graphic.png` : bannière (1024 × 500), sans texte.

## Comment les captures ont été faites

Émulateur (barre d'état en mode démo, 20:30), APK `assemblePlayRelease -PtestUnlock=true` (pack soutien ouvert d'un
clic), fausse télé DLNA `tools/test-tele/faketv.py` (copie avec le nom « TV du salon » / « Living Room » dans la
description, port 49153) et le faux NAS en mode films libres (`FAKE_STORE=1 tools/test-tele/fakenas.py`, ajouté dans
Réseau › Ajouter un ordinateur, puis « Afficher sur l'accueil ») : seulement des **films libres de la Blender
Foundation** (Big Buck Bunny, Sintel, Tears of Steel, Elephants Dream, Cosmos Laundromat, Sprite Fright, Agent 327),
affiches et résumés venus de l'annuaire. « Reprendre » : trois films lancés sur la télé puis arrêtés en cours.
Aucune marque ni contenu protégé à l'écran. Le faux NAS n'a pas de série en mode films libres : pas de rangée Séries.

## Crédits des images visibles

- Affiches des films : Blender Foundation (durian / mango / gooseberry / spring / sprite fright…), licences
  CC BY 3.0 et CC BY 4.0, via Wikimedia Commons.
- Photos de l'Ambiance (capture de la télé, en dernier) : Dietmar Rabich, Michal Klajban, « Rhododendrites », CC BY-SA 4.0,
  Wikimedia Commons — le crédit est affiché sur l'image par l'appli.
