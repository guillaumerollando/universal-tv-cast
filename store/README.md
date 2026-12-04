# Publication sur Google Play

Tout ce qu'il faut pour la fiche Play Store de **Universal TV Cast** (même nom dans toutes les langues).

## Contenu de ce dossier

- `metadata/android/<langue>/` : titre (≤ 30 car.), description courte (≤ 80) et longue (≤ 4000) au format fastlane
  `supply` (`title.txt`, `short_description.txt`, `full_description.txt`), en **24 langues** : les 23 de l'appli, plus
  `es-419` (espagnol d'Amérique latine). Référence : `fr-FR` et `en-US` ; les autres sont traduites depuis `en-US`
  avec les mots de l'appli (« Reprendre », « Ambiance », « Pack soutien »…).
- `screenshots/<langue>/` : captures téléphone 1080 × 2400 (`fr-FR`, `en-US` ; les autres langues reprennent
  `en-US`), plus `06-tele-ambiance.png` en 1920 × 1080 : ce que la télé affiche en mode Ambiance.
  1. accueil (Reprendre, favoris, Caster autre chose) ; 2. vidéothèque du réseau en affiches ; 3. lecture sur la télé ;
  4. Personnalisation ; 5. page d'accueil d'un nouveau venu (en seulement) ; 6. l'écran de la télé en Ambiance.
  Une seule capture pour l'Ambiance, en dernier : c'est la fonction payante (pack soutien), l'appli gratuite fait le
  reste (décision de Guillaume, 2026-11-30 : avant, 3 captures sur 8 lui étaient consacrées).
- `icon-512.png` : icône haute résolution (512 × 512) ; `feature-graphic.png` : bannière (1024 × 500), sans texte.

## Comment les captures ont été faites

Émulateur (barre d'état en mode démo, 20:30), fausse télé DLNA `tools/test-tele/faketv.py` (renommée « TV du salon » /
« Living Room ») et un vrai serveur multimédia DLNA (rygel) qui sert des **films libres de la Blender Foundation**
(Big Buck Bunny, Sintel, Tears of Steel, Elephants Dream, Cosmos Laundromat, Spring, Sprite Fright) avec leurs
affiches posées à côté des fichiers. Aucune marque ni contenu protégé à l'écran ; les sites suggérés de « Pour
commencer » ont été retirés (« Ne plus proposer ») pour ne montrer aucune marque tierce.

## Crédits des images visibles

- Affiches des films : Blender Foundation (durian / mango / gooseberry / spring / sprite fright…), licences
  CC BY 3.0 et CC BY 4.0, via Wikimedia Commons.
- Photos de l'Ambiance (captures 4 et 8) : Dietmar Rabich, Michal Klajban, « Rhododendrites », CC BY-SA 4.0,
  Wikimedia Commons — le crédit est affiché sur l'image par l'appli.

## Réglages de la console Play

- **Catégorie** : Vidéo (Video Players & Editors). Tags : cast, DLNA, TV
- **Gratuite**, sans pub. **Un produit intégré** : `pack_soutien` (achat unique, non consommable, « Pack soutien »),
  à créer dans la Console avant la sortie, **prix décidé : 2,99 €** (Guillaume, 2026-11-28 ; Google le convertit pour les autres pays). Le bouton « Soutenir · <prix> » l'affiche tout seul une fois le produit créé. Rien d'utile n'en dépend.
- **Sécurité des données** : aucune donnée collectée ni partagée par l'appli (pas de SDK tiers, pas de compte, pas de
  mesure d'audience). Les achats passent par Google Play (déclaré par Google). Requêtes sortantes sans donnée
  personnelle : titres ou identifiants de films vers des annuaires publics (Cinemeta et Kitsu pour les affiches,
  sous-titres OpenSubtitles via Stremio, TheIntroDB / AniSkip pour sauter les génériques), listes de chaînes gratuites (iptv-org)
  et guide des programmes, photos de Wikimedia Commons et radios de Radio Browser (mode Ambiance). Suppression : les données locales partent avec la
  désinstallation.
- **Pages légales** : la politique de confidentialité doit citer Google Play (achat du pack) et les services
  ci-dessus, dont les nouveaux Wikimedia Commons et Radio Browser (Ambiance) — skill `pages-legales`.
- **Classification du contenu** : questionnaire IARC → tout public (l'appli ne fournit aucun contenu ; navigateur
  intégré : répondre « oui » à l'accès à Internet non filtré).
- **Public cible** : 13 ans et plus.
- **Annonces** : non.
- **Service au premier plan** : déclarer `dataSync` (téléchargement d'un film du NAS lancé par l'utilisateur, avec
  sa notification) et `mediaPlayback` (lecture et relais vers la télé). Vidéo de démonstration possible demandée.

## Encore à faire avant la publication

Fait le 2026-12-04 : fiche réécrite (fr-FR, en-US, puis les 22 autres langues) pour la version actuelle : films libres,
PeerTube et Internet Archive, recherche unique, téléchargement depuis le NAS, profils et profil enfant, listes Xtream
avec films et séries (« l'appli ne fournit aucune chaîne ni aucun film payant »), génériques à sauter. Plus de mot de
prix dans la description courte (« Gratuite / Free » est signalé par la Console). Captures refaites sur l'interface
actuelle. Pages légales en ligne (vérifié : https://guillaumerollando.github.io/universal-tv-cast/confidentialite répond).
Lecture RTMP retirée : plus de bibliothèque native non alignée sur 16 Ko.

Fait le 2026-11-30 : fiches cs, ro, ru, uk au tutoiement (comme l'appli) ; captures Ambiance réduites à une seule (la télé) ; pages légales écrites (`~/Dev/site/universal-tv-cast/`, à mettre en ligne) ; clé d'envoi créée
(`~/Dev/Infra/projets/universal-tv-cast.md`) ; mot « torrent » retiré de l'interface (examen Google).

- **AAB à envoyer** : `source ~/Dev/Utils/keystore/universal-tv-cast-upload.env && ./gradlew :app:bundlePlayRelease`
  → `app/build/outputs/bundle/playRelease/app-play-release.aab` (signé par la clé d'envoi ; activer Play App Signing).
- **Pages légales** (une fois le site poussé) : https://guillaumerollando.github.io/universal-tv-cast/confidentialite
  (et `/privacy`, `/conditions`, `/terms`) ; l'URL de confidentialité va dans la Console.
- **Guillaume** : profil de paiement (IBAN), créer l'appli dans la Console (compte Organisation : pas de test fermé),
  créer `pack_soutien` (2,99 €), remplir les formulaires ci-dessus, envoyer l'AAB en production.
- Interface : certaines chaînes cs / ro / ru / uk vouvoient encore (ex. `amb_failed`) alors que d'autres tutoient ;
  à harmoniser un jour (relevé le 2026-11-30).
